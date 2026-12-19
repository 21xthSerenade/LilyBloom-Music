package com.lilybloom.music.ui.lyricvideo

import android.content.Context
import com.lilybloom.music.data.lyrics.EmbeddedLyrics
import com.lilybloom.music.data.lyrics.LyricsRepository
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.player.LyricsShareLine
import com.lilybloom.music.ui.player.LyricsShareRequest

/**
 * Builds the lyric video studio's request for the track playing now, for the
 * player's menu: the same lines the lyrics share flow would hand it, fetched
 * the same way the island fetches them (embedded first for a device file,
 * then the listener's chosen sources), with the passage around the current
 * position already picked so the studio opens on something watchable. Every
 * line stays listed in the studio, so the pick can be changed there.
 *
 * Null when the track has no lyrics to stage; the caller says so and nothing
 * else changes. There is no gate on any of this.
 */
internal suspend fun lyricVideoRequestFor(
    context: Context,
    song: Song,
    durationMs: Long,
    positionMs: Long,
): Pair<LyricsShareRequest, Set<Int>>? {
    val found = runCatching {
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
    }.getOrNull().orEmpty().filter { it.text.isNotBlank() }
    if (found.isEmpty()) return null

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
    return request to selected
}

private const val PRESELECTED_LINES = 4
private const val FALLBACK_LINE_MS = 5_000L
private const val MAX_LINE_MS = 9_000L
