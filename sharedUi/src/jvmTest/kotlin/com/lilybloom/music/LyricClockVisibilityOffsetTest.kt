package com.lilybloom.music

import androidx.compose.runtime.mutableStateOf
import com.lilybloom.music.playback.PlaybackPosition
import com.lilybloom.music.ui.player.LyricClock
import com.lilybloom.music.ui.player.LyricPlayhead
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Hidden/background clocks, offset changes, and repeated pause/resume. */
class LyricClockVisibilityOffsetTest : LyricClockTestBase() {

    @Test fun hiddenRunningClockExtrapolatesWhenShownAgain() {
        val position = PlaybackPosition()
        val playhead = LyricPlayhead(position, mutableStateOf(0))
        val clock = LyricClock(10_000)
        position.report(10_000, sampledAtNanos = 1_000_000_000L, isPlaying = false)
        clock.observe(playhead.reading(isPlaying = false), 1_000.0)
        position.report(10_000, sampledAtNanos = 2_000_000_000L, isPlaying = true)
        assertEquals(10_000L, clock.observe(playhead.reading(isPlaying = false), 2_000.0, active = false))
        clock.restart()
        assertEquals(40_000L, clock.frame(32_000.0, playhead.reading(isPlaying = true)))
    }

    @Test fun backgroundReturnDoesNotKeepAnObsoletePausedDisplay() {
        val position = PlaybackPosition()
        val playhead = LyricPlayhead(position, mutableStateOf(0))
        val clock = LyricClock(10_000)
        position.report(10_000, sampledAtNanos = 1_000_000_000L, isPlaying = false)
        clock.observe(playhead.reading(isPlaying = false), 1_000.0)
        position.report(40_000, sampledAtNanos = 32_000_000_000L, isPlaying = true)
        clock.restart()
        assertEquals(40_000L, clock.frame(32_000.0, playhead.reading(isPlaying = true)))
    }

    @Test fun pausedOffsetChangeIsAppliedWithoutANewPositionReport() {
        val position = PlaybackPosition()
        val offset = mutableStateOf(0)
        val playhead = LyricPlayhead(position, offset)
        val clock = LyricClock(30_867)
        position.report(30_867, sampledAtNanos = 1_000_000_000L, isPlaying = false)
        clock.observe(playhead.reading(isPlaying = false), 1_000.0)
        offset.value = 500
        val adjusted = position.positionMs - offset.value
        assertEquals(adjusted, clock.observe(playhead.reading(isPlaying = false), 2_000.0))
        position.report(30_867, sampledAtNanos = 5_000_000_000L, isPlaying = true)
        clock.restart()
        assertEquals(adjusted, clock.frame(5_000.0, playhead.reading(isPlaying = true)))
    }

    @Test fun repeatedLongPausesDoNotAccumulateElapsedTimeOnResume() {
        val position = PlaybackPosition()
        val playhead = LyricPlayhead(position, mutableStateOf(0))
        val clock = LyricClock(30_867)
        for (cycle in 1..5) {
            val stopped = 30_867L + cycle * 1_000L
            val stoppedAt = cycle * 60_000_000_000L
            position.seeks++
            position.report(stopped, sampledAtNanos = stoppedAt, isPlaying = false)
            clock.observe(playhead.reading(isPlaying = true), stoppedAt / 1_000_000.0)
            val resumedAt = stoppedAt + 30_000_000_000L
            position.report(stopped - 121, sampledAtNanos = resumedAt, isPlaying = true)
            assertTrue(clock.observe(playhead.reading(isPlaying = false), resumedAt / 1_000_000.0) == null)
            clock.restart()
            assertEquals(stopped, clock.frame(resumedAt / 1_000_000.0, playhead.reading(isPlaying = true)))
        }
    }

    @Test fun rapidPauseResumeReadsTransportEvenWhenThePositionDoesNotChange() {
        val position = PlaybackPosition()
        val playhead = LyricPlayhead(position, mutableStateOf(0))
        val clock = LyricClock(30_867)
        position.report(30_867, sampledAtNanos = 1_000_000_000L, isPlaying = false)
        clock.observe(playhead.reading(isPlaying = false), 1_000.0)
        position.report(30_867, sampledAtNanos = 1_001_000_000L, isPlaying = true)
        assertTrue(playhead.reading(isPlaying = false).isPlaying)
        assertTrue(clock.observe(playhead.reading(isPlaying = false), 1_001.0) == null)
        clock.restart()
        clock.frame(1_001.0, playhead.reading(isPlaying = true))
        position.report(30_867, sampledAtNanos = 1_002_000_000L, isPlaying = false)
        assertEquals(30_867L, clock.frame(1_002.0, playhead.reading(isPlaying = true)))
        position.report(30_746, sampledAtNanos = 1_003_000_000L, isPlaying = true)
        assertTrue(clock.observe(playhead.reading(isPlaying = false), 1_003.0) == null)
        clock.restart()
        assertEquals(30_867L, clock.frame(1_003.0, playhead.reading(isPlaying = true)))
    }

    @Test fun unstatedTransportFallsBackToUiStateAndRespectsAdvancing() {
        val position = PlaybackPosition()
        val playhead = LyricPlayhead(position, mutableStateOf(0))
        position.report(30_867, sampledAtNanos = 1_000_000_000L)
        assertTrue(!playhead.reading(isPlaying = false).isPlaying)
        assertTrue(playhead.reading(isPlaying = true).isPlaying)
        position.advancing = false
        assertTrue(!playhead.reading(isPlaying = true).isPlaying)
    }

    /** Coming back to the app while it played on: the last reading has moved on by its age. */
    @Test fun returningToTheAppExtrapolatesFromTheLastReading() {
        val clock = LyricClock(10_000)
        clock.frame(0.0, 10_000, 0.0, 0)
        clock.restart()
        assertEquals(40_000L, clock.frame(30_000.0, 10_000, 0.0, 0))
    }

    /** Moving the lyrics offset shifts every reading at once. */
    @Test fun movingTheOffsetIsFollowed() {
        val last = steady(
            until = 5_000.0,
            discontinuity = { if (it >= 3_000) 1L else 0L },
            readingAt = { taken -> 10_000 + taken.toLong() - if (taken >= 3_000) 1_500 else 0 },
        )
        assertTrue(abs(last - (15_000 - 1_500)) < 40)
    }
}
