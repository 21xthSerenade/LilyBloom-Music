package com.lilybloom.music.ui.lyricvideo

import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LYRIC_WORD_LEAD_MS
import com.lilybloom.music.data.lyrics.lyricLineActivationMs
import com.lilybloom.music.ui.player.LineWindow
import com.lilybloom.music.ui.player.LyricsShareLine
import com.lilybloom.music.ui.player.ShareTimeline
import com.lilybloom.music.ui.player.shareTimeline

/** One word of a line and the stretch of the track it is sung over. */
internal data class TimedWord(val text: String, val startMs: Long, val endMs: Long)

/** [line]'s words with a time for each, so the highlight can travel word by word. */
internal fun timedWords(line: LyricsShareLine): List<TimedWord> {
    val synced = line.timing?.words.orEmpty().filter { it.text.isNotBlank() }
    if (synced.isNotEmpty()) {
        return synced.map {
            TimedWord(
                it.text.trim().replace(Regex("\\s+"), " "),
                it.startMs,
                maxOf(it.endMs, it.startMs + 1),
            )
        }
    }
    val words = line.text.split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return emptyList()
    val start = line.startMs ?: line.timing?.timeMs ?: return words.map { TimedWord(it, 0L, 0L) }
    // The line's own sung end wins over its continuous bound: the bound
    // runs on to the next line, and sharing the words out to it would
    // stretch the last line through the instrumental after it.
    val sungEnd = line.timing?.sungUntilMs?.takeIf { it > start }
    val end = (sungEnd ?: line.endMs ?: (start + words.size * 400L))
        .coerceAtLeast(start + words.size)
    val weights = words.map { it.length + 1 }
    val total = weights.sum().coerceAtLeast(1)
    var cursor = start
    return words.mapIndexed { index, word ->
        val span = if (index == words.lastIndex) {
            end - cursor
        } else {
            (end - start) * weights[index] / total
        }.coerceAtLeast(1L)
        TimedWord(word, cursor, cursor + span).also { cursor += span }
    }
}

/** [lines] on the video's own lyric-offset timeline. */
internal fun shiftedLyricsShareLines(
    lines: List<LyricsShareLine>,
    offsetMs: Int,
): List<LyricsShareLine> {
    val shift = -offsetMs.toLong() - LYRIC_WORD_LEAD_MS
    fun LyricLine.shifted(): LyricLine = copy(
        timeMs = timeMs + shift,
        words = words.map { word ->
            word.copy(
                startMs = word.startMs + shift,
                endMs = word.endMs + shift,
                syllables = word.syllables.map { syllable ->
                    syllable.copy(
                        startMs = syllable.startMs + shift,
                        endMs = syllable.endMs + shift,
                    )
                },
            )
        },
        sungUntilMs = sungUntilMs?.plus(shift),
        background = background?.shifted(),
        timingSource = timingSource?.shifted(),
    )
    return lines.map { line ->
        line.copy(
            startMs = line.startMs?.plus(shift),
            endMs = line.endMs?.plus(shift),
            timing = line.timing?.shifted(),
        )
    }
}

/** Which of [lines] is active at track [positionMs]: the last one whose lead has landed. */
internal fun activeLineIndex(lines: List<LyricsShareLine>, positionMs: Long): Int =
    activeLineIndex(lines, positionMs.toFloat())

/** The same, at sub-millisecond precision: a line becomes active on the first frame whose. */
internal fun activeLineIndex(lines: List<LyricsShareLine>, positionMs: Float): Int {
    if (lines.isEmpty()) return -1
    var active = 0
    var previousStartMs: Long? = null
    lines.forEachIndexed { index, line ->
        val start = line.startMs ?: line.timing?.timeMs ?: return@forEachIndexed
        if (positionMs >= lyricLineActivationMs(previousStartMs, start)) {
            active = index
        }
        previousStartMs = start
    }
    return active
}

/**
 * Which line the code screen shows at [positionMs].
 *
 * The sung line stays active while it is sung. The moment it ends, if
 * an instrumental follows, the screen moves to the next line so its
 * non-lyric code can be typed through the gap instead of the caret
 * idling at the previous line's end.
 */
internal fun codeDisplayLineIndex(
    sungActive: Int,
    timed: List<List<TimedWord>>,
    positionMs: Float?,
): Int {
    if (positionMs == null || sungActive !in timed.indices) {
        return sungActive
    }
    val previousEnd = timed[sungActive].lastOrNull()?.endMs
        ?: return sungActive
    val nextStart = timed.getOrNull(sungActive + 1)
        ?.firstOrNull()?.startMs ?: return sungActive
    val instrumental = nextStart - previousEnd >
        CODE_INSTRUMENTAL_MIN_GAP_MS
    return if (
        instrumental &&
        positionMs >= previousEnd &&
        positionMs < nextStart
    ) {
        sungActive + 1
    } else {
        sungActive
    }
}

/** When line [index] takes over the code screen: at the instrumental. */
internal fun codeLineDisplayStartMs(
    index: Int,
    timed: List<List<TimedWord>>,
    lineStartMs: Long,
): Long {
    val previousEnd = timed.getOrNull(index - 1)
        ?.lastOrNull()?.endMs ?: return lineStartMs
    val start = timed.getOrNull(index)?.firstOrNull()?.startMs
        ?: lineStartMs
    return if (start - previousEnd > CODE_INSTRUMENTAL_MIN_GAP_MS) {
        previousEnd
    } else {
        lineStartMs
    }
}

/** The shortest custom length the stepper offers; there is no longest. */
internal const val MIN_CUSTOM_SECONDS = 3

/** A song's stated length ("3:45", "1:02:03") in milliseconds, or null. */
internal fun songDurationMs(durationText: String?): Long? {
    val parts = durationText?.trim()?.split(':')?.map { it.toLongOrNull() ?: return null }
        ?: return null
    if (parts.isEmpty() || parts.size > 3 || parts.any { it < 0L }) return null
    return parts.fold(0L) { total, part -> total * 60L + part } * 1000L
}

/** The picked passage on the video's clock, at the length asked for. */
internal fun lyricVideoTimeline(
    lines: List<LyricsShareLine>,
    targetDurationMs: Long?,
    songDurationMs: Long? = null,
    lyricsOffsetMs: Int = 0,
    firstLineSelected: Boolean = true,
): ShareTimeline? {
    // The whole intro only plays when the first line is picked; a
    // mid-song selection jumps straight to its first line instead of
    // singing from second zero through everything before it.
    val base = shareTimeline(
        lines, maxMs = Long.MAX_VALUE / 4L,
        keepGapsWhole = true,
        keepIntroWhole = firstLineSelected,
    ) ?: return null
    // Lyrics delayed by the offset still have to finish inside the
    // video, so the last stretch of track runs on by that much.
    val timeline = if (lyricsOffsetMs < 0 && targetDurationMs == null) {
        val last = base.segments.lastOrNull()
        val room = songDurationMs?.let { last?.let { seg -> (it - seg.second).coerceAtLeast(0L) } }
        val extension = minOf(-lyricsOffsetMs.toLong(), room ?: Long.MAX_VALUE)
        if (last == null || extension <= 0L) {
            base
        } else {
            ShareTimeline(
                base.segments.dropLast(1) + (last.first to last.second + extension),
                base.windows.mapIndexed { index, window ->
                    if (index == base.windows.lastIndex) {
                        LineWindow(window.line, window.fromUs, window.toUs + extension * 1000L)
                    } else {
                        window
                    }
                },
                base.durationMs + extension,
            )
        }
    } else {
        base
    }
    if (targetDurationMs == null || targetDurationMs == timeline.durationMs) return timeline
    if (targetDurationMs < timeline.durationMs) {
        val segments = mutableListOf<Pair<Long, Long>>()
        var left = targetDurationMs
        for ((start, end) in timeline.segments) {
            if (left <= 0L) break
            val kept = minOf(end - start, left)
            if (kept > 0L) segments += start to (start + kept)
            left -= kept
        }
        val limitUs = targetDurationMs * 1000L
        val windows = timeline.windows.mapNotNull { window ->
            if (window.fromUs >= limitUs) null
            else LineWindow(window.line, window.fromUs, minOf(window.toUs, limitUs))
        }
        return ShareTimeline(segments, windows, targetDurationMs)
    }
    val last = timeline.segments.lastOrNull() ?: return timeline
    val room = songDurationMs?.let { (it - last.second).coerceAtLeast(0L) }
    val extension = minOf(targetDurationMs - timeline.durationMs, room ?: Long.MAX_VALUE)
    if (extension <= 0L) return timeline
    val segments = timeline.segments.dropLast(1) + (last.first to last.second + extension)
    val windows = timeline.windows.mapIndexed { index, window ->
        if (index == timeline.windows.lastIndex) {
            LineWindow(window.line, window.fromUs, window.toUs + extension * 1000L)
        } else {
            window
        }
    }
    return ShareTimeline(segments, windows, timeline.durationMs + extension)
}

/** The code screen's opening lean, before the slider is touched. */
internal const val DEFAULT_CODE_TILT_PERCENT = 0

/** The code screen's opening depth, before the slider is touched. */
internal const val DEFAULT_CODE_DEPTH_PERCENT = 0

/** The lean a percent means, in degrees of screen rotation. */
internal fun codeTiltDegrees(percent: Int): Float =
    percent.coerceIn(-100, 100) / 100f * MAX_CODE_TILT_DEGREES

/** The fullest lean either end of the slider asks for. */
internal const val MAX_CODE_TILT_DEGREES = 16f
