package com.lilybloom.music.data.lyrics

/** The player's lyric-offset semantics, shared by every lyric surface. A positive offset delays the
 * lyrics: at a given audio position the lyric clock reads earlier, so a line stamped at 10 seconds
 * appears when the song reaches 10 seconds plus the offset. */
internal fun adjustedLyricsPositionMs(positionMs: Long, offsetMs: Int): Long =
    (positionMs - offsetMs.toLong()).coerceAtLeast(0L)
