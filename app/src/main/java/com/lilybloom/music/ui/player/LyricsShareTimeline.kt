package com.lilybloom.music.ui.player

import kotlin.math.roundToLong


/** The picked lines on the share video's clock: which stretches of the track play. */
internal class ShareTimeline(
    /** Start and end of each stretch of the track, in track milliseconds. */
    val segments: List<Pair<Long, Long>>,
    /** Each sung line — its index in the request — and when it is lit, in output μs. */
    val windows: List<LineWindow>,
    val durationMs: Long,
) {
    /** Where in the track the video is at [outputUs]: the stretches laid end to end. */
    fun trackMsAt(outputUs: Long): Long = trackMsAtFloat(outputUs).roundToLong()

    /** The same, keeping the sub-millisecond part of [outputUs]. */
    fun trackMsAtFloat(outputUs: Long): Float {
        var leftUs = outputUs.coerceAtLeast(0L)
        for ((start, end) in segments) {
            val lengthUs = (end - start) * 1000L
            if (leftUs < lengthUs) return start + leftUs / 1000f
            leftUs -= lengthUs
        }
        return (segments.lastOrNull()?.second ?: 0L).toFloat()
    }
}

internal class LineWindow(val line: Int, val fromUs: Long, val toUs: Long)

/** The timeline for [lines], or null when they carry no timing (unsynced lyrics). */
internal fun shareTimeline(
    lines: List<LyricsShareLine>,
    /** The safety stop; the lyric video studio lifts it, its length is chosen. */
    maxMs: Long = MAX_SHARE_MS,
    /** Keep instrumental gaps whole instead of cutting them. */
    keepGapsWhole: Boolean = false,
    /** Keep the intro before the first line whole; defaults to [keepGapsWhole]. */
    keepIntroWhole: Boolean = keepGapsWhole,
): ShareTimeline? {
    val segments = mutableListOf<Pair<Long, Long>>()
    val windows = mutableListOf<LineWindow>()
    var cursor = 0L
    lines.forEachIndexed { index, line ->
        val start: Long = line.startMs
            ?: (if (line.isGap) lines.take(index).lastOrNull { !it.isGap && (it.endMs != null || it.startMs != null) }?.let { it.endMs ?: it.startMs } else null)
            ?: return@forEachIndexed

        val rawEnd: Long = line.endMs
            ?: (if (line.isGap) lines.drop(index + 1).firstOrNull { !it.isGap && it.startMs != null }?.startMs else null)
            ?: return@forEachIndexed

        val room = maxMs - cursor
        if (room <= 0L) return@forEachIndexed
        var end = minOf(rawEnd, start + room)
        if (end - start < MIN_LINE_MS) {
            end = maxOf(end, minOf(start + MIN_LINE_MS, start + room))
        }
        if (end <= start) return@forEachIndexed
        val last = segments.lastOrNull()
        if (last != null && start <= last.second) {
            val mergedEnd = maxOf(last.second, end)
            val windowFrom = cursor - (last.second - start)
            windows += LineWindow(
                index,
                windowFrom * 1000,
                (windowFrom + (end - start)) * 1000,
            )
            cursor += mergedEnd - last.second
            segments[segments.lastIndex] = last.first to mergedEnd
        } else {
            segments += start to end
            windows += LineWindow(index, cursor * 1000, (cursor + end - start) * 1000)
            cursor += end - start
        }
    }
    if (windows.isEmpty()) return null
    return paddedTimeline(segments, windows, cursor, maxMs, keepGapsWhole, keepIntroWhole)
}

/** Air around every stretch the timeline cuts. */
private fun paddedTimeline(
    segmentsIn: List<Pair<Long, Long>>,
    windowsIn: List<LineWindow>,
    durationMs: Long,
    maxMs: Long,
    keepGapsWhole: Boolean = false,
    keepIntroWhole: Boolean = keepGapsWhole,
): ShareTimeline {
    val count = segmentsIn.size
    val headPad = LongArray(count)
    val tailPad = LongArray(count)
    val mergeGap = LongArray(count)
    var budget = (maxMs - durationMs).coerceAtLeast(0L)
    fun take(want: Long): Long {
        val got = minOf(want, budget).coerceAtLeast(0L)
        budget -= got
        return got
    }
    tailPad[count - 1] = take(TAIL_PAD_MS)
    // The intro before the first line is kept whole when gaps are, so
    // the opening plays from second zero instead of jumping in.
    headPad[0] = take(
        if (keepIntroWhole) {
            segmentsIn[0].first.coerceAtLeast(0L)
        } else {
            minOf(HEAD_PAD_MS, segmentsIn[0].first.coerceAtLeast(0L))
        },
    )
    for (i in 0 until count - 1) {
        val gap = segmentsIn[i + 1].first - segmentsIn[i].second
        if ((keepGapsWhole || gap <= HEAD_PAD_MS + TAIL_PAD_MS) && gap <= budget) {
            mergeGap[i] = gap
            budget -= gap
        } else {
            tailPad[i] = take(minOf(TAIL_PAD_MS, gap))
            headPad[i + 1] = take(minOf(HEAD_PAD_MS, gap - tailPad[i]))
        }
    }

    val segmentOutStart = LongArray(count)
    val shiftBefore = LongArray(count)
    var outCursor = 0L
    var inserted = 0L
    for (i in 0 until count) {
        segmentOutStart[i] = outCursor
        shiftBefore[i] = inserted
        outCursor += (segmentsIn[i].second - segmentsIn[i].first).coerceAtLeast(0L)
        inserted += headPad[i] + tailPad[i] + mergeGap[i]
    }
    val windows = windowsIn.map { window ->
        var segment = 0
        for (i in 0 until count) {
            if (segmentOutStart[i] * 1000 <= window.fromUs) segment = i
        }
        val shiftUs = (shiftBefore[segment] + headPad[segment]) * 1000
        val segmentOutEndUs = segmentOutStart[segment] * 1000 +
            (segmentsIn[segment].second - segmentsIn[segment].first)
                .coerceAtLeast(0L) * 1000
        val heldUs = if (window.toUs >= segmentOutEndUs) {
            (tailPad[segment] + mergeGap[segment]) * 1000
        } else {
            0L
        }
        LineWindow(window.line, window.fromUs + shiftUs, window.toUs + shiftUs + heldUs)
    }

    val segments = mutableListOf<Pair<Long, Long>>()
    var openStart: Long? = null
    for (i in 0 until count) {
        if (openStart == null) openStart = segmentsIn[i].first - headPad[i]
        if (mergeGap[i] == 0L || i == count - 1) {
            segments += openStart to (segmentsIn[i].second + tailPad[i])
            openStart = null
        }
    }
    return ShareTimeline(segments, windows, durationMs + inserted)
}
