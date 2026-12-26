package com.lilybloom.music

import com.lilybloom.music.ui.player.LyricClock
import kotlin.random.Random
import org.junit.Assert.assertTrue

/** A song playing at [rate] from [startMs], read every 500 ms. */
internal class LyricClockPlayback(
    val startMs: Long = 44_500L,
    val rate: Double = 1.0,
    val maxDelayMs: Double = 60.0,
    val stamped: Boolean = true,
    seed: Int = 7,
) {
    private val random = Random(seed)
    private var nextPollMs = 0.0
    private val inFlight = ArrayDeque<Pair<Double, Pair<Long, Double>>>()
    var report: Long = startMs
        private set
    var sampledAt: Double = if (stamped) 0.0 else Double.NaN
        private set

    fun trueAt(nowMs: Double) = startMs + nowMs * rate

    /** Advances deliveries to [nowMs]; afterwards [report] and [sampledAt] are what the frame. */
    fun deliver(nowMs: Double) {
        while (nextPollMs <= nowMs) {
            val reading = trueAt(nextPollMs).toLong()
            val arrives = nextPollMs + random.nextDouble() * maxDelayMs
            inFlight.addLast(arrives to (reading to nextPollMs))
            nextPollMs += 500.0
        }
        while (inFlight.isNotEmpty() && inFlight.first().first <= nowMs) {
            val (reading, at) = inFlight.removeFirst().second
            report = reading
            if (stamped) sampledAt = at
        }
    }
}

internal class LyricClockRun(val frames: List<Double>, val shown: List<Long>, val truth: List<Double>)

/** Shared frame drivers for the lyric-clock tests. */
abstract class LyricClockTestBase {

    internal val frameMs = 1000.0 / 60

    /** Frames at 60 Hz, with a stall of up to [maxStallMs] — no frames at all — now and then. */
    internal fun run(playback: LyricClockPlayback, seconds: Double, maxStallMs: Double = 0.0, seed: Int = 11): LyricClockRun {
        val random = Random(seed)
        val clock = LyricClock(playback.startMs)
        val frames = ArrayList<Double>()
        val shown = ArrayList<Long>()
        val truth = ArrayList<Double>()
        var now = 0.0
        while (now <= seconds * 1000) {
            playback.deliver(now)
            frames += now
            shown += clock.frame(now, playback.report, playback.sampledAt, discontinuity = 0)
            truth += playback.trueAt(now)
            now += frameMs
            if (maxStallMs > 0 && random.nextDouble() < 0.02) now += random.nextDouble() * maxStallMs
        }
        return LyricClockRun(frames, shown, truth)
    }

    internal fun assertNeverBack(run: LyricClockRun) {
        for (i in 1 until run.shown.size) {
            assertTrue("went back at ${run.frames[i]}", run.shown[i] >= run.shown[i - 1])
        }
    }

    /** Drives a clock on a song at 1x from 10 s, with [readingAt] deciding what each 500 ms. */
    internal fun steady(
        until: Double,
        clock: LyricClock = LyricClock(10_000),
        discontinuity: (Double) -> Long = { 0L },
        readingAt: (Double) -> Long = { 10_000 + it.toLong() },
        onFrame: (now: Double, shown: Long) -> Unit = { _, _ -> },
    ): Long {
        var now = 0.0
        var shown = 0L
        while (now <= until) {
            val taken = (now / 500).toLong() * 500.0
            shown = clock.frame(now, readingAt(taken), taken, discontinuity(now))
            onFrame(now, shown)
            now += frameMs
        }
        return shown
    }
}
