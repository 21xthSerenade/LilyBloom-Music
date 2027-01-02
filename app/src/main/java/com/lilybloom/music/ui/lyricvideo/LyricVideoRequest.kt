package com.lilybloom.music.ui.lyricvideo

import android.content.Context
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.lyrics.EmbeddedLyrics
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricsRepository
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.model.audioArtworkAt
import com.lilybloom.music.data.model.durationMillis
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.player.LyricsShareLine
import com.lilybloom.music.ui.player.LyricsShareRequest
import kotlinx.coroutines.withTimeoutOrNull

/** How loading the studio's lyrics ended. */
internal sealed interface LyricVideoLoad {
    data class Loaded(
        val request: LyricsShareRequest,
        val selected: Set<Int>,
    ) : LyricVideoLoad

    data object NoLyrics : LyricVideoLoad
    data object Failed : LyricVideoLoad
}

/** Builds the lyric video studio's request for one song. */
internal suspend fun loadLyricVideo(
    context: Context,
    song: Song,
    durationMs: Long,
    positionMs: Long,
    onSource: (String?) -> Unit = {},
): LyricVideoLoad {
    val staged = lyricVideoSongWithMetadata(
        song,
        durationMs.takeIf { it > 0L } ?: song.durationMillis(),
    )
    val (title, artist) = lyricVideoIdentity(staged)
    val lengthMs = durationMs.takeIf { it > 0L } ?: staged.durationMillis()

    val found = try {
        val embedded = staged.localUri?.let { EmbeddedLyrics.forUri(context, it) }
        when {
            embedded != null && EmbeddedLyrics.isSynced(embedded) -> embedded
            title.isBlank() -> embedded
            else -> fetchAndCacheLyricVideoLyrics(context, staged, title, artist, lengthMs, onSource)
                ?: embedded
        }
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (error: Throwable) {
        return LyricVideoLoad.Failed
    }.orEmpty().filter { it.text.isNotBlank() }
    if (found.isEmpty()) return LyricVideoLoad.NoLyrics

    val synced = found.any { it.timeMs > 0L }
    val bounds = lyricVideoLineBounds(found)
    val lines = found.mapIndexed { index, line ->
        val (start, end) = bounds[index]
        LyricsShareLine(
            text = line.text,
            subText = null,
            startMs = if (synced) start else null,
            endMs = if (synced) end else null,
            timing = line.takeIf { synced },
        )
    }

    val current = if (synced) {
        found.indexOfLast { it.timeMs <= positionMs }.coerceAtLeast(0)
    } else {
        0
    }
    val first = current.coerceAtMost((lines.size - PRESELECTED_LINES).coerceAtLeast(0))
    val selected = (first until minOf(lines.size, first + PRESELECTED_LINES)).toSet()

    val request = LyricsShareRequest(
        song = staged,
        artworkUrl = staged.audioArtworkAt(COVER_PX) ?: staged.artworkAt(COVER_PX),
        lines = lines,
    )
    return LyricVideoLoad.Loaded(request, selected)
}

/** The name the lyrics sources are asked by: the title as stated, and the artist. */
internal fun lyricVideoIdentity(song: Song): Pair<String, String> {
    val title = song.title.trim()
    val artist = song.artist.trim().ifBlank {
        song.artists.joinToString(", ") { it.name.trim() }.trim()
    }
    return title to artist
}

/** [song] completed from its own catalogue metadata. */
internal suspend fun lyricVideoSongWithMetadata(song: Song, lengthMs: Long): Song {
    if (song.localUri != null || song.videoId.isBlank()) return song
    val (_, artist) = lyricVideoIdentity(song)
    if (artist.isNotBlank() && lengthMs > 0L && song.thumbnailUrl != null) {
        return song
    }
    synchronized(metadataCache) { metadataCache[song.videoId] }?.let { cached ->
        return song.completedBy(cached)
    }
    val fetched = withTimeoutOrNull(METADATA_TIMEOUT_MS) {
        YtMusicRepository.trackLinks(song.videoId).getOrNull()
    } ?: return song
    synchronized(metadataCache) { metadataCache[song.videoId] = fetched }
    return song.completedBy(fetched)
}

/** This row's gaps filled from [metadata]; what the row stated stands. */
private fun Song.completedBy(metadata: Song): Song = copy(
    title = title.ifBlank { metadata.title },
    artist = artist.ifBlank { metadata.artist },
    artists = artists.ifEmpty { metadata.artists },
    thumbnailUrl = thumbnailUrl ?: metadata.thumbnailUrl,
    durationText = durationText ?: metadata.durationText,
    albumId = albumId ?: metadata.albumId,
    albumName = albumName ?: metadata.albumName,
)

/** Completed metadata by video id, newest kept; see [lyricVideoSongWithMetadata]. */
private val metadataCache = object : LinkedHashMap<String, Song>(32, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Song>): Boolean =
        size > 32
}

/** How long a metadata answer may hold the lyrics fetch; past it, search as-is. */
private const val METADATA_TIMEOUT_MS = 4_000L

/** The network half of [loadLyricVideo]: every source the listener left enabled. */
internal suspend fun fetchLyricVideoLyrics(
    song: Song,
    title: String,
    artist: String,
    lengthMs: Long,
    onSource: (String?) -> Unit,
): List<LyricLine>? {
    val sources = AppSettings.lyricsSources.value
    if (sources.isEmpty()) return null
    val order = AppSettings.lyricsSourceOrder.value
    suspend fun pass(durationMs: Long): List<LyricLine>? =
        LyricsRepository.lyrics(
            videoId = song.videoId,
            title = title,
            artist = artist,
            durationMs = durationMs,
            album = song.albumName,
            sources = sources,
            order = order,
            prioritizeSyllableSync = AppSettings.prioritizeSyllableSync.value,
            onSourceStarted = { source -> onSource(source.label) },
        )?.lines?.takeIf { lines -> lines.any { it.text.isNotBlank() } }

    pass(lengthMs)?.let { return it }
    onSource(null)
    return pass(0L)
}

private const val PRESELECTED_LINES = 4
private const val FALLBACK_LINE_MS = 5_000L
private const val MAX_LINE_MS = 9_000L

/** The longest a line's own stated end may hold it for. */
private const val MAX_SUNG_LINE_MS = 30_000L

/** Each line's stretch of the track, start to end, for the timeline the preview and the export both
 * cut from. */
internal fun lyricVideoLineBounds(lines: List<LyricLine>): List<Pair<Long, Long>> =
    lines.mapIndexed { index, line ->
        val start = line.earliestMs().coerceAtLeast(0L)
        val nextStart = lines.getOrNull(index + 1)?.earliestMs()?.takeIf { it > start }
        val continuous = minOf(nextStart ?: (start + FALLBACK_LINE_MS), start + MAX_LINE_MS)
        val sung = line.sungEndMs()?.coerceAtMost(start + MAX_SUNG_LINE_MS)
        start to maxOf(continuous, sung ?: continuous).coerceAtLeast(start + 1L)
    }

/** The first moment anything on this line is sung, background included. */
private fun LyricLine.earliestMs(): Long = minOf(
    timeMs,
    words.minOfOrNull { it.startMs } ?: timeMs,
    background?.earliestMs() ?: timeMs,
)

/** The last moment anything on this line is sung, background included. */
private fun LyricLine.sungEndMs(): Long? = listOfNotNull(
    sungUntilMs,
    words.maxOfOrNull { it.endMs },
    background?.sungEndMs(),
).maxOrNull()?.takeIf { it > timeMs }
