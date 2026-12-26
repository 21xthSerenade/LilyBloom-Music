package com.lilybloom.music

import androidx.compose.runtime.mutableStateOf
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricWord
import com.lilybloom.music.playback.PlaybackPosition
import com.lilybloom.music.ui.player.LyricClock
import com.lilybloom.music.ui.player.LyricPlayhead
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Hold, pause/resume handoff, paused seeks, and stopped/buffering states. */
class LyricClockTransportStateTest : LyricClockTestBase() {

    @Test fun holdSettlesAtOnce() {
        val clock = LyricClock(10_000)
        clock.frame(0.0, 10_000, 0.0, 0)
        clock.frame(400.0, 10_400, 400.0, 0)
        clock.hold(10_380, 420.0)
        assertEquals(10_380.0, clock.displayedMs, 0.0)
    }

    /** A reading taken before a pause is where the song still is when it resumes. */
    @Test fun resumingAfterAPauseStartsWhereItStopped() {
        val clock = LyricClock(10_000)
        clock.frame(0.0, 10_000, 0.0, 0)
        clock.hold(10_000, 5.0)
        clock.restart()
        assertEquals(10_000L, clock.frame(60_000.0, 10_000, 0.0, 0))
        assertEquals(10_016L, clock.frame(60_016.0, 10_000, 0.0, 0))
    }

    /** The captured resume sample reached the old paused callback before recomposition removed. */
    @Test fun resumedSampleCannotOverwriteThePausedClockBeforeRecomposition() {
        val position = PlaybackPosition()
        val playhead = LyricPlayhead(position, mutableStateOf(0))
        val clock = LyricClock(30_867)
        var shown = 30_867L
        fun pausedObserver(nowMs: Double) {
            clock.observe(playhead.reading(isPlaying = false), nowMs)?.let { shown = it }
        }

        position.report(30_867, sampledAtNanos = 1_000_000_000L, isPlaying = false)
        pausedObserver(1_000.0)
        position.report(30_746, sampledAtNanos = 5_000_000_000L, isPlaying = true)
        pausedObserver(5_001.0)
        assertEquals(30_867L, shown)
        assertEquals(30_867.0, clock.displayedMs, 0.0)

        clock.restart()
        assertEquals(30_867L, clock.frame(5_002.0, playhead.reading(isPlaying = false)))
        position.report(30_992, sampledAtNanos = 5_034_000_000L, isPlaying = true)
        pausedObserver(5_035.0)
        assertEquals(30_867L, shown)
        var previous = clock.frame(5_035.0, playhead.reading(isPlaying = false))
        assertTrue(previous >= shown)
        for (step in 1..600) {
            val now = 5_034.0 + step * frameMs
            val reported = 30_992 + (step * frameMs).toLong()
            position.report(reported, sampledAtNanos = (now * 1_000_000).toLong(), isPlaying = true)
            val next = clock.frame(now, playhead.reading(isPlaying = false))
            assertTrue("went back after resume at $now", next >= previous)
            previous = next
        }
        assertTrue(abs(previous - position.positionMs) < 40)
    }

    @Test fun pausedSeeksStillLandBeforeResuming() {
        val position = PlaybackPosition()
        val playhead = LyricPlayhead(position, mutableStateOf(0))
        val clock = LyricClock(30_867)
        position.report(30_867, sampledAtNanos = 1_000_000_000L, isPlaying = false)
        clock.observe(playhead.reading(isPlaying = false), 1_000.0)

        position.seeks++
        position.report(20_000, sampledAtNanos = 2_000_000_000L, isPlaying = false)
        assertEquals(20_000L, clock.observe(playhead.reading(isPlaying = false), 2_000.0))
        position.seeks++
        position.report(35_000, sampledAtNanos = 3_000_000_000L, isPlaying = false)
        assertEquals(35_000L, clock.observe(playhead.reading(isPlaying = false), 3_000.0))

        position.report(34_990, sampledAtNanos = 5_000_000_000L, isPlaying = true)
        assertTrue(clock.observe(playhead.reading(isPlaying = false), 5_000.0) == null)
        clock.restart()
        assertEquals(35_000L, clock.frame(5_000.0, playhead.reading(isPlaying = true)))
    }

    /** A seek can land after the last paused callback, immediately before the resumed frame. */
    @Test fun seekDuringTheResumeHandoffIsNotSuppressed() {
        val position = PlaybackPosition()
        val playhead = LyricPlayhead(position, mutableStateOf(0))
        val clock = LyricClock(30_867)
        position.report(30_867, sampledAtNanos = 1_000_000_000L, isPlaying = false)
        clock.observe(playhead.reading(isPlaying = false), 1_000.0)

        position.seeks++
        position.report(20_000, sampledAtNanos = 5_000_000_000L, isPlaying = true)
        assertTrue(clock.observe(playhead.reading(isPlaying = false), 5_000.0) == null)
        clock.restart()
        assertEquals(20_000L, clock.frame(5_000.0, playhead.reading(isPlaying = true)))
    }

    @Test fun seekIdentityIsPublishedWithTheLandingPosition() {
        val position = PlaybackPosition()
        val playhead = LyricPlayhead(position, mutableStateOf(0))
        position.report(30_867, sampledAtNanos = 1_000_000_000L, isPlaying = false)
        val before = playhead.reading(isPlaying = false)
        position.seeks++
        val pending = playhead.reading(isPlaying = false)
        assertEquals(before, pending)

        position.report(20_000, sampledAtNanos = 2_000_000_000L, isPlaying = false)
        val landed = playhead.reading(isPlaying = false)
        assertEquals(20_000L, landed.positionMs)
        assertTrue(landed.discontinuity != before.discontinuity)
    }

    @Test fun stoppedSampleStopsAnObsoleteRunningFrameWithoutReplacingItsDisplay() {
        val position = PlaybackPosition()
        val playhead = LyricPlayhead(position, mutableStateOf(0))
        val clock = LyricClock(30_867)
        position.report(30_867, sampledAtNanos = 1_000_000_000L, isPlaying = true)
        clock.frame(1_000.0, playhead.reading(isPlaying = true))

        position.report(30_880, sampledAtNanos = 1_100_000_000L, isPlaying = false)
        assertEquals(30_867L, clock.frame(1_116.0, playhead.reading(isPlaying = true)))
        assertEquals(30_867L, clock.frame(1_132.0, playhead.reading(isPlaying = true)))
    }

    @Test fun stoppedReportsFreezeRenderedProgressUntilASeekOrResume() {
        val position = PlaybackPosition()
        val playhead = LyricPlayhead(position, mutableStateOf(0))
        val clock = LyricClock(30_000)
        val line = LyricLine(30_000, "abcdefghij", listOf(LyricWord(30_000, 50_000, "abcdefghij")))
        position.report(30_000, sampledAtNanos = 1_000_000_000L, isPlaying = true)
        clock.frame(1_000.0, playhead.reading(isPlaying = true))
        val beforePause = clock.frame(1_200.5, playhead.reading(isPlaying = true))
        val frozen = clock.displayedMs
        val revealed = line.revealedChars(beforePause)

        position.report(30_170, sampledAtNanos = 1_210_000_000L, isPlaying = false)
        assertEquals(beforePause, clock.observe(playhead.reading(isPlaying = true), 1_210.0))
        position.report(30_150, sampledAtNanos = 1_500_000_000L, isPlaying = false)
        assertEquals(beforePause, clock.observe(playhead.reading(isPlaying = false), 1_500.0))
        assertEquals(frozen, clock.displayedMs, 0.0)
        assertEquals(revealed, line.revealedChars(clock.displayedMs.toLong()), 0f)

        position.report(30_100, sampledAtNanos = 5_000_000_000L, isPlaying = true)
        assertTrue(clock.observe(playhead.reading(isPlaying = false), 5_000.0) == null)
        clock.restart()
        assertEquals(beforePause, clock.frame(5_000.0, playhead.reading(isPlaying = true)))
        var previous = beforePause
        for (step in 1..600) {
            val elapsed = step * frameMs
            val now = 5_000.0 + elapsed
            position.report(30_100 + elapsed.toLong(), sampledAtNanos = (now * 1_000_000).toLong(), isPlaying = true)
            val next = clock.frame(now, playhead.reading(isPlaying = true))
            assertTrue("regressed after a frozen pause at $now", next >= previous)
            previous = next
        }
        assertTrue("kept a permanent resume offset", abs(previous - position.positionMs) < 40)
    }

    @Test fun bufferingAfterTheFirstResumedFrameCannotLowerTheHeldDisplay() {
        val position = PlaybackPosition()
        val playhead = LyricPlayhead(position, mutableStateOf(0))
        val clock = LyricClock(30_867)
        position.report(30_867, sampledAtNanos = 1_000_000_000L, isPlaying = false)
        clock.observe(playhead.reading(isPlaying = false), 1_000.0)
        position.report(30_746, sampledAtNanos = 5_000_000_000L, isPlaying = true)
        clock.restart()
        assertEquals(30_867L, clock.frame(5_000.0, playhead.reading(isPlaying = true)))
        val resumed = clock.frame(5_016.0, playhead.reading(isPlaying = true))

        position.report(30_762, sampledAtNanos = 5_020_000_000L, isPlaying = false)
        assertEquals(resumed, clock.frame(5_032.0, playhead.reading(isPlaying = true)))
        assertEquals(resumed, clock.observe(playhead.reading(isPlaying = true), 5_033.0))
        position.report(30_992, sampledAtNanos = 5_048_000_000L, isPlaying = true)
        clock.restart()
        assertTrue(clock.frame(5_048.0, playhead.reading(isPlaying = true)) >= resumed)
    }

    @Test fun stoppedHiddenClockStillFollowsTheActualPosition() {
        val position = PlaybackPosition()
        val playhead = LyricPlayhead(position, mutableStateOf(0))
        val clock = LyricClock(30_000)
        position.report(30_000, sampledAtNanos = 1_000_000_000L, isPlaying = true)
        clock.frame(1_000.0, playhead.reading(isPlaying = true))
        clock.frame(1_200.0, playhead.reading(isPlaying = true))
        position.report(30_170, sampledAtNanos = 1_210_000_000L, isPlaying = false)
        assertEquals(30_170L, clock.observe(playhead.reading(isPlaying = false), 1_210.0, active = false))
    }
}
