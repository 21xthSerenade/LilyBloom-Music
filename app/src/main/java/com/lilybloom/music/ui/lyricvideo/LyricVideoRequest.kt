package com.lilybloom.music.ui.lyricvideo

import android.content.Context
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.lyrics.EmbeddedLyrics
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricsRepository
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.durationMillis
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.player.LyricsShareLine
import com.lilybloom.music.ui.player.LyricsShareRequest
import kotlinx.coroutines.withTimeoutOrNull

/**
 * How loading the studio's lyrics ended. [NoLyrics] and [Failed] are kept
 * apart so the loading popup can say which one happened — a song with no
 * lyrics anywhere is not a failure, and a failed fetch is worth a retry
 * where a song without lyrics is not.
 */
internal sealed interface LyricVideoLoad {
    data class Loaded(
        val request: LyricsShareRequest,
        val selected: Set<Int>,
    ) : LyricVideoLoad

    data object NoLyrics : LyricVideoLoad
    data object Failed : LyricVideoLoad
}

/**
 * Builds the lyric video studio's request for one song: the same lines the
 * lyrics share flow would hand it, fetched the same way the island fetches
 * them (embedded first for a device file, then the listener's chosen
 * sources in the listener's order), with the passage around the current
 * position already picked so the studio opens on something watchable.
 * Every line stays listed in the studio, so the pick can be changed there.
 * There is no gate on any of this.
 *
 * Opening the studio is itself the request for lyrics, so the fetch always
 * runs: neither the player's synced-lyrics switch nor a missing duration
 * may short-circuit it. That short-circuit was the playlist bug — a
 * playlist row often carries no duration text, the route handed over 0,
 * and the studio answered "no lyrics" without asking a single source.
 * The duration is therefore settled here from the song itself when the
 * caller could not state one, and a first pass that finds nothing is
 * retried once with the duration left unstated, so a wrong or
 * different-edit length cannot make every source refuse the match. Only
 * after every enabled source has missed on both passes does the studio
 * say there are no lyrics. Which sources may be contacted at all stays
 * the listener's Settings choice; a source switched off there is never
 * asked, retry or not.
 *
 * [onSource] names the source being asked, for the loading popup, so the
 * wait shows the fetch working through the listener's order instead of a
 * bare spinner. Suspends on the fetch; the studio route is already on
 * screen behind its loading popup while this runs, so nothing here blocks
 * the interface.
 */
internal suspend fun loadLyricVideo(
    context: Context,
    song: Song,
    durationMs: Long,
    positionMs: Long,
    onSource: (String?) -> Unit = {},
): LyricVideoLoad {
    // The request's identity, settled once: the video id the id-keyed
    // sources match on, the title and artist the name-keyed ones search
    // by (the credited artists when the row's byline came back blank, as
    // playlist rows sometimes do), and the length from the caller or,
    // failing that, from the song's own stated duration. A row that
    // cannot state its artist, length or sleeve is completed from the
    // track's own metadata first — searching by a blank artist or a
    // missing length is how sources refuse a song that has lyrics.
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

    // The passage being sung now, or the opening lines before the first
    // stamp: four lines is a verse worth staging, and the studio's own line
    // list is where it gets trimmed or extended.
    val current = if (synced) {
        found.indexOfLast { it.timeMs <= positionMs }.coerceAtLeast(0)
    } else {
        0
    }
    val first = current.coerceAtMost((lines.size - PRESELECTED_LINES).coerceAtLeast(0))
    val selected = (first until minOf(lines.size, first + PRESELECTED_LINES)).toSet()

    val request = LyricsShareRequest(
        song = staged,
        artworkUrl = staged.thumbnailUrl,
        lines = lines,
    )
    return LyricVideoLoad.Loaded(request, selected)
}

/**
 * The name the lyrics sources are asked by: the title as stated, and
 * the artist — the credited artists when the row's byline came back
 * blank, as playlist rows sometimes do. Settled once here so the
 * studio, its cache key and the neighbour prefetch all ask by the
 * same name.
 */
internal fun lyricVideoIdentity(song: Song): Pair<String, String> {
    val title = song.title.trim()
    val artist = song.artist.trim().ifBlank {
        song.artists.joinToString(", ") { it.name.trim() }.trim()
    }
    return title to artist
}

/**
 * [song] completed from its own catalogue metadata, but only where
 * the row that led here left a gap the fetch feels: no artist to
 * search by, no length to match against, or no sleeve to draw. A
 * complete row — the player's, most of the time — is returned as it
 * stands and nothing is fetched. The completed copy is cached per
 * video id, so the prefetch and the studio opening on top of it ask
 * once between them, and a reopened studio asks not at all. Local
 * files keep their own tags; a metadata miss or a slow answer
 * leaves the row as it was rather than holding the studio open.
 */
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

/**
 * The network half of [loadLyricVideo]: every source the listener left
 * enabled, in their order, first against the stated length and then —
 * only if that found nothing — once more with no length stated. The
 * second pass is the retry that matters: several sources refuse
 * candidates whose filed length drifts from the stated one, so a
 * playlist row carrying a different edit's duration (or a rounded one)
 * can miss everywhere on the first pass and match on the second. When
 * no length was known to begin with, the retry is a plain second ask,
 * which still covers a source that was briefly unreachable. Null only
 * when every enabled source missed on both passes.
 */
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
    // The popup names sources in the listener's order as the race reaches
    // them; the repository reports each start, and the latest name is
    // the one still being waited on.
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

/**
 * The longest a line's own stated end may hold it for. A held final
 * note is real; a provider stamp minutes past the line is a glitch,
 * and the video must not play silence chasing it.
 */
private const val MAX_SUNG_LINE_MS = 30_000L

/**
 * Each line's stretch of the track, start to end, for the timeline
 * the preview and the export both cut from.
 *
 * The end used to be simply the next line's stamp, capped at
 * [MAX_LINE_MS] — which cut the song whenever the vocal outlived
 * that arithmetic: a background vocal answering past the next line's
 * stamp, a last word whose own end stamp runs past it, a held note
 * longer than the cap. Those are the cuts that came and went with
 * the song ("kadang kepotong"). The line's own sung end — its stated
 * end, its last word's end, its background vocal's end, whichever
 * runs latest — now holds the stretch open past the next stamp and
 * past the cap, and the timeline merges the overlap into one take.
 * Where nothing states an end, the old rule stands: play through to
 * the next line so a verse is continuous, but no more than
 * [MAX_LINE_MS] of interlude rides along with a line picked alone.
 * The start likewise takes the earliest stamp the line carries, so
 * a first word timed before the line stamp is not beheaded.
 */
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
