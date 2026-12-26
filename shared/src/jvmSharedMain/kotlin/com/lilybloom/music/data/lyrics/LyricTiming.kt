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

/** Inverse of [lyricTimelinePositionMs]: where a lyric time falls in the playing cut. */
fun lyricPlayingPositionMs(lyricPositionMs: Long, mapping: LyricTimelineMapping): Long =
    when (mapping) {
        LyricTimelineMapping.Identity, LyricTimelineMapping.Unknown ->
            lyricPositionMs.coerceAtLeast(0L)
        is LyricTimelineMapping.Offset ->
            (lyricPositionMs - mapping.offsetMs).coerceAtLeast(0L)
        is LyricTimelineMapping.Segments ->
            mapping.timeMap.inverted().map(lyricPositionMs).coerceAtLeast(0L)
    }

/**
 * Source timestamps as-is: no house lead on lines, words, or sublyrics.
 * Only the listener's own offset shifts anything.
 */
const val LYRIC_LINE_LEAD_MS = 0L
const val LYRIC_WORD_LEAD_MS = 0L

/** Extra line lead beyond the word clock, for line selection. */
const val LYRIC_LINE_LEAD_BEYOND_WORD_MS = LYRIC_LINE_LEAD_MS - LYRIC_WORD_LEAD_MS

/** Position the word sweep and motion staging read. */
fun lyricWordPositionMs(positionMs: Long, offsetMs: Int): Long =
    (positionMs - offsetMs.toLong()).coerceAtLeast(0L)

/** Position line selection reads. */
fun lyricLinePositionMs(positionMs: Long, offsetMs: Int): Long =
    (positionMs - offsetMs.toLong()).coerceAtLeast(0L)

/** A line takes over at its own start, never early. */
fun lyricLineLeadMs(previousStartMs: Long?, startMs: Long): Long = 0L

/** The word-clock position at which the line starting at [startMs] becomes the active. */
fun lyricLineActivationMs(previousStartMs: Long?, startMs: Long): Long = startMs

/** The last eligible line whose start [positionMs] has reached, on the word clock. */
inline fun <T> lyricActiveLineIndex(
    lines: List<T>,
    positionMs: Long,
    startMs: (T) -> Long,
    eligible: (T) -> Boolean = { true },
): Int {
    var active = -1
    lines.forEachIndexed { index, line ->
        if (eligible(line) && positionMs >= startMs(line)) active = index
    }
    return active
}

/**
 * The position the sweep and motion staging read for a line.
 *
 * Identity by default: Dynamic Island, Floating Lyrics, Ambient, lyric
 * video, share cards, and Listen Together already sweep whole on the
 * source timestamps. Only Portrait/full lyrics, Classic, and Glass
 * Stage opt into [completeTail]. There, source timestamps stay as-is
 * through the body of the line and only the tail is compressed, enough
 * for the last word to land whole one frame before the line ends or
 * the next line takes over, whichever comes first.
 */
fun lyricSweepPositionMs(
    positionMs: Long,
    lineStartMs: Long,
    lineEndMs: Long,
    lastWordStartMs: Long,
    nextStartMs: Long?,
    completeTail: Boolean = false,
): Long {
    if (!completeTail || nextStartMs == null || lineEndMs <= lineStartMs) return positionMs
    val deadline = minOf(nextStartMs, lineEndMs)
    if (deadline <= lineStartMs) {
        return if (positionMs >= deadline) lineEndMs else positionMs
    }
    val completionMs = deadline - SWEEP_COMPLETION_FRAME_MS
    if (positionMs >= completionMs) return lineEndMs
    if (positionMs <= lineStartMs) return positionMs
    val tailStartMs = minOf(lastWordStartMs, completionMs - SWEEP_TAIL_MS)
        .coerceIn(lineStartMs, completionMs - 1L)
    if (positionMs <= tailStartMs) return positionMs
    val through = (positionMs - tailStartMs).toFloat() /
        (completionMs - tailStartMs).coerceAtLeast(1L)
    return tailStartMs + (through * (lineEndMs - tailStartMs)).toLong()
}

/** The same tail compression at sub-millisecond precision, for the painter. */
fun lyricSweepPositionMs(
    positionMs: Float,
    lineStartMs: Long,
    lineEndMs: Long,
    lastWordStartMs: Long,
    nextStartMs: Long?,
    completeTail: Boolean = false,
): Float {
    if (!completeTail || nextStartMs == null || lineEndMs <= lineStartMs) return positionMs
    val deadline = minOf(nextStartMs, lineEndMs)
    if (deadline <= lineStartMs) {
        return if (positionMs >= deadline) lineEndMs.toFloat() else positionMs
    }
    val completionMs = deadline - SWEEP_COMPLETION_FRAME_MS
    if (positionMs >= completionMs) return lineEndMs.toFloat()
    if (positionMs <= lineStartMs) return positionMs
    val tailStartMs = minOf(lastWordStartMs, completionMs - SWEEP_TAIL_MS)
        .coerceIn(lineStartMs, completionMs - 1L)
    if (positionMs <= tailStartMs) return positionMs
    val through = (positionMs - tailStartMs) /
        (completionMs - tailStartMs).coerceAtLeast(1L)
    return tailStartMs + through * (lineEndMs - tailStartMs)
}

/** The sweep lands whole this long before the line ends or hands over. */
private const val SWEEP_COMPLETION_FRAME_MS = 24L

/** The shortest runway the tail compression spreads itself over. */
private const val SWEEP_TAIL_MS = 350L
