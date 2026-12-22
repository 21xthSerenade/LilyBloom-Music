package com.lilybloom.music.data.lyrics

/** The player's lyric-offset semantics, shared by every lyric surface. */
internal fun adjustedLyricsPositionMs(positionMs: Long, offsetMs: Int): Long =
    (positionMs - offsetMs.toLong()).coerceAtLeast(0L)
