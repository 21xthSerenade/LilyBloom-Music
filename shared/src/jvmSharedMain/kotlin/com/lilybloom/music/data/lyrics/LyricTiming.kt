package com.lilybloom.music.data.lyrics

/** The house lyric timing, shared by every surface. A line is shown [LYRIC_LINE_LEAD_MS] before its
 * stamp so it can be read before the vocal arrives: the curator's rule that lyrics are early,
 * never late. */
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

/** How early [startMs] may take over from the line before it. The full [LYRIC_LINE_LEAD_MS] stands
 * whenever the previous line has room for it. */
fun lyricLineLeadMs(previousStartMs: Long?, startMs: Long): Long {
    if (previousStartMs == null) return LYRIC_LINE_LEAD_MS
    val room = startMs - previousStartMs - LYRIC_WORD_LEAD_MS
    return room.coerceIn(0L, LYRIC_LINE_LEAD_MS)
}

/** The word-clock position at which the line starting at [startMs] becomes the active line: its
 * stamp less the lead beyond the word sweep. */
fun lyricLineActivationMs(previousStartMs: Long?, startMs: Long): Long =
    startMs - (lyricLineLeadMs(previousStartMs, startMs) - LYRIC_WORD_LEAD_MS)

/** The last eligible line whose activation [positionMs] has reached, on the word clock, or -1
 * before the first. Ineligible lines neither activate nor count as the predecessor a lead is
 * measured from. */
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

/** The position the sweep reads for a line, with its tail compressed so the last word finishes
 * whole exactly as the next line takes over. */
private const val SWEEP_TAIL_RUNWAY_MS = 550L

/** Sweep speed at the landing, as a fraction of the song's clock. */
private const val SWEEP_LANDING_SPEED = 0.35f

fun lyricSweepPositionMs(
    positionMs: Long,
    lineStartMs: Long,
    lineEndMs: Long,
    lastWordStartMs: Long,
    nextStartMs: Long?,
): Long = lyricSweepPositionMs(
    positionMs.toFloat(), lineStartMs, lineEndMs, lastWordStartMs, nextStartMs,
).let { swept ->
    // Untouched outside the tail, so motion sampling past a roomy
    // line's end keeps the song's clock; inside it, whole at the
    // landing and never past the line's end.
    if (swept == positionMs.toFloat()) {
        positionMs
    } else {
        kotlin.math.round(swept).toLong().coerceAtMost(lineEndMs)
    }
}

/** The same tail compression at sub-millisecond precision, for the painter. */
fun lyricSweepPositionMs(
    positionMs: Float,
    lineStartMs: Long,
    lineEndMs: Long,
    lastWordStartMs: Long,
    nextStartMs: Long?,
): Float {
    if (nextStartMs == null || lineEndMs <= lineStartMs) return positionMs
    val takeover = lyricLineActivationMs(lineStartMs, nextStartMs)
    if (takeover >= lineEndMs || positionMs <= lineStartMs) {
        return positionMs
    }
    // The landing is the takeover: whole in the instant the next
    // line activates, with no finished-line hold before it.
    if (positionMs >= takeover) return lineEndMs.toFloat()
    val tailStart = minOf(lastWordStartMs, takeover - SWEEP_TAIL_RUNWAY_MS)
        .coerceIn(lineStartMs, takeover - 1L)
    if (positionMs <= tailStart) return positionMs
    val window = (takeover - tailStart).toFloat()
    val span = (lineEndMs - tailStart).toFloat()
    val ratio = window / span
    val through = ((positionMs - tailStart) / window).coerceIn(0f, 1f)
    // Cubic Hermite from the runway to the landing: value 0 to 1,
    // slope [ratio] at the runway (sweep speed exactly the song's
    // clock, since slope over [ratio] is the speed) and slope
    // [SWEEP_LANDING_SPEED] times [ratio] at the landing.
    val a = ratio * (SWEEP_LANDING_SPEED + 1f) - 2f
    val b = 3f - ratio * (SWEEP_LANDING_SPEED + 2f)
    val rushed = ((a * through + b) * through + ratio) * through
    return tailStart + rushed * span
}
