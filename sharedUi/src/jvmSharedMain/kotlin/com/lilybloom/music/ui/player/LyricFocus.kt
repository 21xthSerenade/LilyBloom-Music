package com.lilybloom.music.ui.player

import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.lyricActiveLineIndex

/** Keep every unfinished vocal visible, including overlaps spanning more than two rows. */
internal fun activeLyricRows(lines: List<LyricLine>, positionMs: Long): List<Int> {
    val latest = lyricActiveLineIndex(lines, positionMs, { it.timeMs })
    if (latest < 0) return emptyList()
    return (0..latest).filter { index ->
        val line = lines[index]
        index == latest || (!line.isGap &&
            (line.hasKnownEnd || line.background?.hasKnownEnd == true) &&
            line.timeMs <= positionMs && positionMs < line.endMs)
    }
}
