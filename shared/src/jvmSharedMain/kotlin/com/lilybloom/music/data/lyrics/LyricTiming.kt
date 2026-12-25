package com.lilybloom.music.data.lyrics

import com.lilybloom.music.data.model.VersionTimeMap

/**
 * How a position in the playing cut reads on the lyric document's timeline.
 * Identity is only claimed when the document was fetched for this cut or a
 * measured/official mapping says the timelines line up; [Unknown] keeps the
 * text but makes no synchronization claim.
 */
sealed interface LyricTimelineMapping {
    data object Identity : LyricTimelineMapping
    data object Unknown : LyricTimelineMapping

    /** Lyric time is playing time plus [offsetMs] (a longer video intro is negative). */
    data class Offset(val offsetMs: Long) : LyricTimelineMapping

    /** Segment mapping from the playing cut into the lyric document's cut. */
    data class Segments(val timeMap: VersionTimeMap) : LyricTimelineMapping
}

/** Position on the lyric document's timeline for [positionMs] in the playing cut. */
fun lyricTimelinePositionMs(positionMs: Long, mapping: LyricTimelineMapping): Long =
    when (mapping) {
        LyricTimelineMapping.Identity, LyricTimelineMapping.Unknown ->
            positionMs.coerceAtLeast(0L)
        is LyricTimelineMapping.Offset ->
            (positionMs + mapping.offsetMs).coerceAtLeast(0L)
        is LyricTimelineMapping.Segments ->
            mapping.timeMap.map(positionMs).coerceAtLeast(0L)
    }

/** Whether [mapping] is evidence the lyric timestamps fit the playing cut. */
fun LyricTimelineMapping.isAligned(): Boolean = this !is LyricTimelineMapping.Unknown

/** The house lyric timing, shared by every surface. */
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

/** How early [startMs] may take over from the line before it. */
fun lyricLineLeadMs(previousStartMs: Long?, startMs: Long): Long {
    if (previousStartMs == null) return LYRIC_LINE_LEAD_MS
    val room = startMs - previousStartMs - LYRIC_WORD_LEAD_MS
    return room.coerceIn(0L, LYRIC_LINE_LEAD_MS)
}

/** The word-clock position at which the line starting at [startMs] becomes the active. */
fun lyricLineActivationMs(previousStartMs: Long?, startMs: Long): Long =
    startMs - (lyricLineLeadMs(previousStartMs, startMs) - LYRIC_WORD_LEAD_MS)

/** The last eligible line whose activation [positionMs] has reached, on the word clock. */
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

/** The position the sweep reads for a line, with its tail compressed so the last word. */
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
    if (positionMs >= takeover) return lineEndMs.toFloat()
    val tailStart = minOf(lastWordStartMs, takeover - SWEEP_TAIL_RUNWAY_MS)
        .coerceIn(lineStartMs, takeover - 1L)
    if (positionMs <= tailStart) return positionMs
    val window = (takeover - tailStart).toFloat()
    val span = (lineEndMs - tailStart).toFloat()
    val ratio = window / span
    val through = ((positionMs - tailStart) / window).coerceIn(0f, 1f)
    val a = ratio * (SWEEP_LANDING_SPEED + 1f) - 2f
    val b = 3f - ratio * (SWEEP_LANDING_SPEED + 2f)
    val rushed = ((a * through + b) * through + ratio) * through
    return tailStart + rushed * span
}
