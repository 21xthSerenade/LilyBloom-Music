package com.lilybloom.music.data.lyrics

/**
 * The player's lyric-offset semantics, shared by every lyric surface.
 *
 * A positive offset delays the lyrics: at a given audio position the
 * lyric clock reads earlier, so a line stamped at 10 seconds appears
 * when the song reaches 10 seconds plus the offset. A negative offset
 * advances them by the same rule. Floating lyrics, ambient, Dynamic
 * Island and lyric video must all read the clock this way; the old
 * surfaces added the offset instead, so one correction moved them in
 * the opposite direction from the player.
 */
internal fun adjustedLyricsPositionMs(positionMs: Long, offsetMs: Int): Long =
    (positionMs - offsetMs.toLong()).coerceAtLeast(0L)
