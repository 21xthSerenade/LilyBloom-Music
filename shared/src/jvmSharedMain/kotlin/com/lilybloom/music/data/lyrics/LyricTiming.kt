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

/**
 * How early [startMs] may take over from the line before it. The full
 * [LYRIC_LINE_LEAD_MS] stands whenever the previous line has room for
 * it; dense lines cap the lead so the outgoing line keeps at least
 * [LYRIC_WORD_LEAD_MS] as the active line before its successor demotes
 * it. Without the cap a line 400ms after its predecessor took over
 * 200ms before that predecessor was even sung.
 */
fun lyricLineLeadMs(previousStartMs: Long?, startMs: Long): Long {
    if (previousStartMs == null) return LYRIC_LINE_LEAD_MS
    val room = startMs - previousStartMs - LYRIC_WORD_LEAD_MS
    return room.coerceIn(0L, LYRIC_LINE_LEAD_MS)
}

/**
 * The word-clock position at which the line starting at [startMs]
 * becomes the active line: its stamp less the lead beyond the word
 * sweep. The same arithmetic serves the lyric video, whose stamps
 * already carry the word lead and the user offset, read against the
 * track position.
 */
fun lyricLineActivationMs(previousStartMs: Long?, startMs: Long): Long =
    startMs - (lyricLineLeadMs(previousStartMs, startMs) - LYRIC_WORD_LEAD_MS)

/**
 * The last eligible line whose activation [positionMs] has reached, on
 * the word clock, or -1 before the first. Ineligible lines neither
 * activate nor count as the predecessor a lead is measured from.
 */
inline fun <T> lyricActiveLineIndex(
    lines: List<T>,
    positionMs: Long,
    startMs: (T) -> Long,
    eligible: (T) -> Boolean = { true },
): Int {
    var active = -1
    var previousStartMs: Long? = null
    lines.forEachIndexed { index, line ->
        if (!eligible(line)) return@forEachIndexed
        val start = startMs(line)
        if (positionMs >= lyricLineActivationMs(previousStartMs, start)) {
            active = index
        }
        previousStartMs = start
    }
    return active
}

/**
 * The position the sweep reads for a line, with its tail compressed
 * so the last word finishes before the next line takes over. The
 * next line activates [LYRIC_LINE_LEAD_BEYOND_WORD_MS] before its
 * stamp, which used to demote the outgoing line mid-word on fast
 * songs: the last word lit one or two letters and the line jumped.
 * Only the tail moves: the sweep runs on the song's own clock until
 * the last word (or a short runway before the takeover, whichever
 * starts earlier), then accelerates so it lands whole exactly as
 * the successor activates.
 */
fun lyricSweepPositionMs(
    positionMs: Long,
    lineStartMs: Long,
    lineEndMs: Long,
    lastWordStartMs: Long,
    nextStartMs: Long?,
): Long {
    if (nextStartMs == null || lineEndMs <= lineStartMs) return positionMs
    val takeover = lyricLineActivationMs(lineStartMs, nextStartMs)
    if (takeover >= lineEndMs || positionMs <= lineStartMs) return positionMs
    if (positionMs >= takeover) return lineEndMs
    val tailStart = minOf(lastWordStartMs, takeover - 350L)
        .coerceIn(lineStartMs, takeover - 1L)
    if (positionMs <= tailStart) return positionMs
    val through = (positionMs - tailStart).toFloat() /
        (takeover - tailStart).coerceAtLeast(1L)
    return tailStart + (through * (lineEndMs - tailStart)).toLong()
}

/** The same tail compression at sub-millisecond precision, for the painter. */
fun lyricSweepPositionMs(
    positionMs: Float,
    lineStartMs: Long,
    lineEndMs: Long,
    lastWordStartMs: Long,
    nextStartMs: Long?,
): Float = lyricSweepPositionMs(
    positionMs.toLong(), lineStartMs, lineEndMs, lastWordStartMs, nextStartMs,
).toFloat() + (positionMs - positionMs.toLong())
