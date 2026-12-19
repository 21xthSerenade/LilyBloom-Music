package com.lilybloom.music.ui.lyricvideo

import android.content.Context
import com.lilybloom.music.data.lyrics.EmbeddedLyrics
import com.lilybloom.music.data.lyrics.LyricsRepository
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.player.LyricsShareLine
import com.lilybloom.music.ui.player.LyricsShareRequest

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
 * sources), with the passage around the current position already picked so
 * the studio opens on something watchable. Every line stays listed in the
 * studio, so the pick can be changed there. There is no gate on any of this.
 *
 * Suspends on the fetch; the studio route is already on screen behind its
 * loading popup while this runs, so nothing here blocks the interface.
 */
internal suspend fun loadLyricVideo(
    context: Context,
    song: Song,
    durationMs: Long,
    positionMs: Long,
): LyricVideoLoad {
    val found = try {
        val embedded = song.localUri?.let { EmbeddedLyrics.forUri(context, it) }
        when {
            embedded != null && EmbeddedLyrics.isSynced(embedded) -> embedded
            !AppSettings.syncedLyrics.value -> embedded
            durationMs <= 0L -> embedded
            else -> LyricsRepository.lyrics(
                videoId = song.videoId,
                title = song.title,
                artist = song.artist,
                durationMs = durationMs,
                album = song.albumName,
                sources = AppSettings.lyricsSources.value,
                order = AppSettings.lyricsSourceOrder.value,
                prioritizeSyllableSync = AppSettings.prioritizeSyllableSync.value,
            )?.lines ?: embedded
        }
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (error: Throwable) {
        return LyricVideoLoad.Failed
    }.orEmpty().filter { it.text.isNotBlank() }
    if (found.isEmpty()) return LyricVideoLoad.NoLyrics

    val synced = found.any { it.timeMs > 0L }
    val lines = found.mapIndexed { index, line ->
        val start = line.timeMs.coerceAtLeast(0L)
        val nextStart = found.getOrNull(index + 1)?.timeMs?.takeIf { it > start }
        val end = minOf(nextStart ?: (start + FALLBACK_LINE_MS), start + MAX_LINE_MS)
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
        song = song,
        artworkUrl = song.thumbnailUrl,
        lines = lines,
    )
    return LyricVideoLoad.Loaded(request, selected)
}

private const val PRESELECTED_LINES = 4
private const val FALLBACK_LINE_MS = 5_000L
private const val MAX_LINE_MS = 9_000L
