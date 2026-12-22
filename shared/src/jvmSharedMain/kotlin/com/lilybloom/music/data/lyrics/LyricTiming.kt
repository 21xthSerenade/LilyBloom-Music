package com.lilybloom.music.data.lyrics

/**
 * The house lyric timing, shared by every surface.
 *
 * A line is shown [LYRIC_LINE_LEAD_MS] before its stamp so it can be
 * read before the vocal arrives: the curator's rule that lyrics are
 * early, never late. The karaoke sweep itself only leads by
 * [LYRIC_WORD_LEAD_MS], enough to cover the clock's own lateness
 * without lighting a word well before it is sung. The user's offset
 * is applied once, underneath both leads, with the player's
 * semantics: positive delays, negative advances.
 */
const val LYRIC_LINE_LEAD_MS = 600L
const val LYRIC_WORD_LEAD_MS = 200L

/** Extra line lead beyond the word clock, for line selection. */
const val LYRIC_LINE_LEAD_BEYOND_WORD_MS = LYRIC_LINE_LEAD_MS - LYRIC_WORD_LEAD_MS

/** Position the word sweep and motion staging read. */
fun lyricWordPositionMs(positionMs: Long, offsetMs: Int): Long =
    (positionMs - offsetMs.toLong() + LYRIC_WORD_LEAD_MS).coerceAtLeast(0L)

/** Position line selection reads: the whole line, early. */
fun lyricLinePositionMs(positionMs: Long, offsetMs: Int): Long =
    (positionMs - offsetMs.toLong() + LYRIC_LINE_LEAD_MS).coerceAtLeast(0L)
