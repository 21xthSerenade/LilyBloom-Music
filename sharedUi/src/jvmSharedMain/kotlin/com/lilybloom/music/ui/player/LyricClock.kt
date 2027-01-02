package com.lilybloom.music.ui.player

import kotlin.math.abs

/** One reading and its transport state, consumed identically by the observer and the frame. */
internal data class LyricClockReading(
    val positionMs: Long,
    val sampledAtMs: Double,
    val discontinuity: Long,
    val isPlaying: Boolean,
)

/** The lyric playhead: a clock that runs on its own frames and is *steered* by the. */
internal class LyricClock(startMs: Long) {
    /** Where the lyrics are drawn, in song milliseconds. */
    var displayedMs: Double = startMs.toDouble()
        private set

    private var lastNowMs = Double.NaN

    private var lastReportMs = Long.MIN_VALUE
    private var lastSampledAtMs = Double.NaN

    /** When playback was last seen stopped; a reading taken before then was taken standing. */
    private var heldAtMs = Double.NEGATIVE_INFINITY
    private var heldDiscontinuity: Long? = null

    private var lastDiscontinuity: Long? = null
    private var jumpPending = false

    private var anchorAtMs = Double.NaN
    private var anchorMs = 0.0

    /** The playback rate, learned from how far the song moves between readings. */
    private var rate = 1.0

    private val historyAt = DoubleArray(HISTORY)
    private val historyMs = DoubleArray(HISTORY)
    private var historySize = 0

    /** Whether the rate has been measured across a long enough stretch to be trusted. */
    private var rateSettled = false

    private var suspectAtMs = Double.NaN
    private var suspectMs = 0L
    private var rejections = 0

    private var glideStartMs = Double.NaN
    private var glideOffsetMs = 0.0
    private var correctionGlide = false

    /** Forget the run so far: frames stopped arriving. */
    fun restart() {
        lastNowMs = Double.NaN
        jumpPending = false
        glideStartMs = Double.NaN
        clearSuspect()
    }

    /** Playback is not moving as of [nowMs]. */
    fun hold(
        positionMs: Long,
        nowMs: Double,
        discontinuity: Long? = lastDiscontinuity,
        preserveDisplay: Boolean = false,
    ) {
        restart()
        if (!preserveDisplay) displayedMs = positionMs.toDouble()
        heldAtMs = nowMs
        heldDiscontinuity = discontinuity
    }

    /** Freeze an active stopped display, except for initialization and announced jumps. */
    fun observe(reading: LyricClockReading, nowMs: Double, active: Boolean = true): Long? {
        if (reading.isPlaying) {
            if (active) return null
            restart()
            displayedMs = reading.positionMs.toDouble()
            heldAtMs = Double.NEGATIVE_INFINITY
            heldDiscontinuity = null
        } else {
            val sameDiscontinuity = (heldDiscontinuity ?: lastDiscontinuity) == reading.discontinuity
            hold(reading.positionMs, nowMs, reading.discontinuity, preserveDisplay = active && sameDiscontinuity)
        }
        return displayedMs.toLong()
    }

    /** An obsolete running effect must also stop as soon as a stopped transport sample arrives. */
    fun frame(nowMs: Double, reading: LyricClockReading): Long {
        observe(reading, nowMs)?.let { return it }
        return frame(nowMs, reading.positionMs, reading.sampledAtMs, reading.discontinuity)
    }

    /** Advance to the frame at [nowMs] and return where the lyrics should be drawn. */
    fun frame(nowMs: Double, reportedMs: Long, sampledAtMs: Double, discontinuity: Long): Long {
        val firstOfRun = lastNowMs.isNaN()
        if (discontinuity != lastDiscontinuity) {
            if (lastDiscontinuity != null && !firstOfRun) jumpPending = true
            lastDiscontinuity = discontinuity
        }
        val isNew = reportedMs != lastReportMs ||
            (!sampledAtMs.isNaN() && sampledAtMs != lastSampledAtMs)
        lastReportMs = reportedMs
        lastSampledAtMs = sampledAtMs

        if (firstOfRun) {
            lastNowMs = nowMs
            val resuming = heldDiscontinuity == discontinuity
            heldDiscontinuity = null
            val takenAt = when {
                sampledAtMs.isNaN() || sampledAtMs <= heldAtMs -> nowMs
                else -> minOf(sampledAtMs, nowMs)
            }
            anchor(takenAt, reportedMs)
            val target = targetAt(nowMs)
            if (!resuming || target >= displayedMs) displayedMs = target
            return displayedMs.toLong()
        }

        val dt = (nowMs - lastNowMs).coerceAtLeast(0.0)
        lastNowMs = nowMs
        advance(nowMs, dt)

        if (isNew) {
            val takenAt = if (sampledAtMs.isNaN()) nowMs else minOf(sampledAtMs, nowMs)
            val previousTarget = targetAt(nowMs)
            if (takenAt >= anchorAtMs || jumpPending) take(nowMs, takenAt, reportedMs)
            if (correctionGlide && !glideStartMs.isNaN() && targetAt(nowMs) < previousTarget) {
                glideStartMs = Double.NaN
            }
        }
        return displayedMs.toLong()
    }

    /** Folds one new reading in — or holds it back, if it disagrees with the song so far. */
    private fun take(nowMs: Double, takenAt: Double, reportedMs: Long) {
        if (jumpPending) {
            jumpPending = false
            clearSuspect()
            anchor(takenAt, reportedMs)
            jumpTo(nowMs)
            return
        }
        val elapsed = takenAt - anchorAtMs
        if (abs(reportedMs - (anchorMs + elapsed * rate)) <= tolerance(elapsed)) {
            clearSuspect()
            anchor(takenAt, reportedMs, continues = true)
            return
        }
        val sinceSuspect = takenAt - suspectAtMs
        val agrees = !suspectAtMs.isNaN() && sinceSuspect >= 0 &&
            abs(reportedMs - (suspectMs + sinceSuspect * rate)) <= tolerance(sinceSuspect)
        rejections++
        if (agrees) {
            val firstAt = suspectAtMs
            val first = suspectMs
            clearSuspect()
            anchor(firstAt, first)
            anchor(takenAt, reportedMs, continues = true)
        } else if (rejections > MAX_REJECTIONS) {
            clearSuspect()
            anchor(takenAt, reportedMs)
        } else {
            suspectAtMs = takenAt
            suspectMs = reportedMs
        }
    }

    /** How far a reading [elapsedMs] after the last may stray before it is doubted. */
    private fun tolerance(elapsedMs: Double): Double =
        OUTLIER_MS + abs(elapsedMs) * if (rateSettled) RATE_SLACK else UNSETTLED_RATE_SLACK

    /** Believes a reading. */
    private fun anchor(atMs: Double, positionMs: Long, continues: Boolean = false) {
        anchorAtMs = atMs
        anchorMs = positionMs.toDouble()
        if (!continues) {
            // A jump starts a new run: a rate learned on the old stretch
            // must not steer the new one.
            historySize = 0
            rate = 1.0
            rateSettled = false
        }
        if (historySize == HISTORY) {
            historyAt.copyInto(historyAt, 0, 1, HISTORY)
            historyMs.copyInto(historyMs, 0, 1, HISTORY)
            historySize--
        }
        historyAt[historySize] = atMs
        historyMs[historySize] = anchorMs
        historySize++
        learnRate()
    }

    /** The rate, measured from the oldest reading within [RATE_WINDOW_MS] to the newest. */
    private fun learnRate() {
        val newest = historySize - 1
        if (newest < 1) return
        var oldest = 0
        while (oldest < newest && historyAt[newest] - historyAt[oldest] > RATE_WINDOW_MS) oldest++
        val span = historyAt[newest] - historyAt[oldest]
        if (span >= MIN_RATE_SPAN_MS) {
            rate = ((historyMs[newest] - historyMs[oldest]) / span).coerceIn(MIN_RATE, MAX_RATE)
            rateSettled = true
            return
        }
        val pairSpan = historyAt[newest] - historyAt[newest - 1]
        if (!rateSettled && pairSpan >= MIN_PAIR_SPAN_MS) {
            val measured = ((historyMs[newest] - historyMs[newest - 1]) / pairSpan)
                .coerceIn(MIN_RATE, MAX_RATE)
            rate += (measured - rate) * PAIR_LEARNING
        }
    }

    private fun clearSuspect() {
        suspectAtMs = Double.NaN
        rejections = 0
    }

    private fun advance(nowMs: Double, dt: Double) {
        val target = targetAt(nowMs)
        val step = dt * rate
        val error = target - (displayedMs + step)
        when {
            !glideStartMs.isNaN() -> {
                val progress = (nowMs - glideStartMs) / GLIDE_MS
                if (progress >= 1.0) {
                    displayedMs = target
                    glideStartMs = Double.NaN
                } else {
                    displayedMs = target + glideOffsetMs * (1.0 - smoothstep(progress))
                }
            }
            error <= -LOST_MS || error >= LOST_MS -> displayedMs = target
            error >= GLIDE_FROM_MS -> {
                startGlide(nowMs - dt, displayedMs - (target - step), correction = true)
                displayedMs = target + glideOffsetMs * (1.0 - smoothstep(dt / GLIDE_MS))
            }
            else -> {
                val closing = error * (dt / (dt + CORRECTION_MS))
                displayedMs += step + closing.coerceIn(-MAX_SLOW * step, MAX_SLEW * step)
            }
        }
    }

    /** An announced jump: rolled to over [GLIDE_MS] when it is near. */
    private fun jumpTo(nowMs: Double) {
        val offset = displayedMs - targetAt(nowMs)
        if (abs(offset) > GLIDE_MAX_MS) {
            displayedMs = targetAt(nowMs)
            glideStartMs = Double.NaN
        } else {
            startGlide(nowMs, offset)
        }
    }

    private fun startGlide(startMs: Double, offsetMs: Double, correction: Boolean = false) {
        glideStartMs = startMs
        glideOffsetMs = offsetMs
        correctionGlide = correction
    }

    /** Where the song is at [atMs]: the newest reading believed, carried forward. */
    private fun targetAt(atMs: Double): Double = anchorMs + (atMs - anchorAtMs) * rate
}

private fun smoothstep(fraction: Double): Double {
    val t = fraction.coerceIn(0.0, 1.0)
    return t * t * (3.0 - 2.0 * t)
}

/** A dated reading this far off where the song should be is not noise. */
private const val OUTLIER_MS = 250.0

/** Extra allowance per millisecond between readings, for a rate not known exactly. */
private const val RATE_SLACK = 0.2
private const val UNSETTLED_RATE_SLACK = 0.75

/** Readings refused in a row before the next is taken whatever it says. */
private const val MAX_REJECTIONS = 2

/** The rate is measured across readings at least [MIN_RATE_SPAN_MS] and at most. */
private const val MIN_RATE_SPAN_MS = 900.0
private const val RATE_WINDOW_MS = 4_000.0
private const val HISTORY = 16

/** Before then, a rough step from each pair at least this far apart. */
private const val MIN_PAIR_SPAN_MS = 300.0
private const val PAIR_LEARNING = 0.5

/** Playback rates the clock is allowed to conclude; a measurement outside these is noise. */
private const val MIN_RATE = 0.25
private const val MAX_RATE = 4.0

/** The gap closes with a time constant of [CORRECTION_MS]. */
private const val CORRECTION_MS = 600.0
private const val MAX_SLEW = 0.25
private const val MAX_SLOW = 0.5

/** Behind by this much, the words catch up over [GLIDE_MS] rather than by running fast. */
private const val GLIDE_FROM_MS = 300.0

/** am-lyrics eases its rewinds over 260 ms with the same smoothstep. */
private const val GLIDE_MS = 260.0

/** An announced jump further than this is taken at once rather than rolled through. */
private const val GLIDE_MAX_MS = 2_000.0

/** A confirmed gap this wide either way is another part of the song, and is jumped to. */
private const val LOST_MS = 3_000.0
