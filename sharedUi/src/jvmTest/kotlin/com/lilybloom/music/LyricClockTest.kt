package com.lilybloom.music

import com.lilybloom.music.ui.player.LyricClock
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Late/unstamped readings, playback-rate learning, wrong readings, and seeks. */
class LyricClockTest : LyricClockTestBase() {

    /** The bug: readings held up behind a busy main thread rolled the words back. */
    @Test fun lateReadingsNeverMoveTheWordsBack() {
        val run = run(LyricClockPlayback(maxDelayMs = 800.0), seconds = 90.0, maxStallMs = 600.0)
        assertNeverBack(run)
    }

    @Test fun lateReadingsDoNotPullTheWordsOffTheSong() {
        val run = run(LyricClockPlayback(maxDelayMs = 800.0), seconds = 60.0, maxStallMs = 600.0)
        for (i in run.frames.indices) {
            if (run.frames[i] < 2_000) continue
            val error = run.shown[i] - run.truth[i]
            assertTrue("off by $error at ${run.frames[i]}", abs(error) < 40.0)
        }
    }

    /** The earlier bug: a `maxOf` ratchet froze the words for up to a second. */
    @Test fun lateReadingsNeverStallTheWords() {
        val run = run(LyricClockPlayback(maxDelayMs = 800.0), seconds = 60.0)
        val window = 15
        for (i in window until run.shown.size) {
            val moved = run.shown[i] - run.shown[i - window]
            val elapsed = run.frames[i] - run.frames[i - window]
            assertTrue("stalled near ${run.frames[i]}: $moved ms in $elapsed", moved >= elapsed * 0.5)
        }
    }

    /** A source that cannot stamp its readings still never goes backwards. */
    @Test fun unstampedReadingsNeverMoveTheWordsBack() {
        val run = run(LyricClockPlayback(maxDelayMs = 800.0, stamped = false), seconds = 60.0, maxStallMs = 600.0)
        assertNeverBack(run)
    }

    @Test fun learnsAFasterPlaybackRate() {
        val run = run(LyricClockPlayback(rate = 1.25, maxDelayMs = 300.0), seconds = 30.0)
        for (i in run.frames.indices) {
            if (run.frames[i] < 4_000) continue
            val error = run.shown[i] - run.truth[i]
            assertTrue("off by $error at ${run.frames[i]}", abs(error) < 40.0)
        }
        assertNeverBack(run)
    }

    @Test fun oneWrongReadingIsIgnored() {
        var previous = Long.MIN_VALUE
        val last = steady(until = 8_000.0, readingAt = { taken ->
            10_000 + taken.toLong() + when (taken) {
                3_000.0 -> 1_500
                5_000.0 -> -1_500
                else -> 0
            }
        }) { now, shown ->
            assertTrue("went back at $now", shown >= previous)
            if (now > 1_000) assertTrue("followed the bad reading at $now", abs(shown - (10_000 + now)) < 40)
            previous = shown
        }
        assertTrue(abs(last - 18_000) < 40)
    }

    /** Tapping the line before this one: an announced jump, rolled back to rather than cut. */
    @Test fun announcedBackwardSeekGlidesBackAndLands() {
        var shown = 0L
        var largestStep = 0L
        val seekAt = 4_000.0
        steady(
            until = 5_000.0,
            discontinuity = { if (it >= seekAt) 1L else 0L },
            readingAt = { taken -> 10_000 + taken.toLong() - if (taken >= seekAt) 1_000 else 0 },
        ) { now, next ->
            if (now > seekAt) largestStep = maxOf(largestStep, abs(next - shown))
            shown = next
        }
        assertTrue("cut rather than glided: $largestStep ms in a frame", largestStep < 150)
        assertTrue("never landed: $shown", abs(shown - 14_000) < 40)
    }

    @Test fun announcedFarSeekJumpsAtOnce() {
        val clock = LyricClock(30_000)
        clock.frame(0.0, 30_000, 0.0, 0)
        clock.frame(16.0, 30_000, 0.0, 0)
        assertEquals(4_003L, clock.frame(33.0, 4_000, 30.0, 1))
    }

    /** The song really moved back without saying so: the words slow down to meet it. */
    @Test fun unannouncedSmallRewindSlowsDownInsteadOfReversing() {
        var previous = Long.MIN_VALUE
        val last = steady(
            until = 12_000.0,
            readingAt = { taken -> 10_000 + taken.toLong() - if (taken >= 4_000) 800 else 0 },
        ) { now, shown ->
            assertTrue("went back at $now", shown >= previous)
            previous = shown
        }
        assertTrue("never met the song: $last", abs(last - (22_000 - 800)) < 40)
    }

    @Test fun laterResumeAnchorCannotReverseAnAutomaticCatchUpGlide() {
        val clock = LyricClock(10_000)
        clock.hold(10_000, 0.0, discontinuity = 0)
        clock.restart()
        assertEquals(10_000L, clock.frame(1_000.0, 9_900, 1_000.0, 0))
        clock.frame(1_016.0, 10_800, 1_016.0, 0)
        clock.frame(1_032.0, 10_816, 1_032.0, 0)
        clock.frame(1_048.0, 10_816, 1_032.0, 0)
        var previous = clock.frame(1_064.0, 10_700, 1_064.0, 0)
        val after = clock.frame(1_080.0, 10_700, 1_064.0, 0)
        assertTrue("later resumed frame reused an obsolete glide offset", after >= previous)
        previous = after
        for (step in 6..40) {
            val now = 1_000.0 + step * 16.0
            val next = clock.frame(now, 10_700 + (step - 4) * 16L, now, 0)
            assertTrue("catch-up regressed at $now", next >= previous)
            previous = next
        }
        assertTrue("catch-up did not converge", abs(previous - (10_700 + 36 * 16L)) < 40)
    }

    @Test fun announcedNearSeeksKeepTheirGlideWhenANormalSampleLowersTheTarget() {
        for (landing in listOf(9_000L, 11_000L)) {
            val clock = LyricClock(10_000)
            clock.frame(0.0, 10_000, 0.0, 0)
            clock.frame(16.0, landing, 16.0, 1)
            clock.frame(32.0, landing, 16.0, 1)
            clock.frame(48.0, landing - 20, 48.0, 1)
            assertEquals(landing - 20 + 252, clock.frame(300.0, landing - 20, 48.0, 1))
        }
    }

    @Test fun unannouncedFarJumpIsFollowed() {
        val last = steady(
            until = 8_000.0,
            readingAt = { taken -> 10_000 + taken.toLong() - if (taken >= 4_000) 20_000 else 0 },
        )
        assertTrue("stayed lost: $last", abs(last - (18_000 - 20_000)) < 40)
    }

    @Test fun unannouncedForwardJumpCatchesUp() {
        var previous = Long.MIN_VALUE
        val last = steady(
            until = 8_000.0,
            readingAt = { taken -> 10_000 + taken.toLong() + if (taken >= 4_000) 1_000 else 0 },
        ) { now, shown ->
            assertTrue("went back at $now", shown >= previous)
            previous = shown
        }
        assertTrue(abs(last - 19_000) < 40)
    }

    /** A jump anchor is a new run: a learned 2x rate must not carry over. */
    @Test fun jumpAnchorResetsLearnedRate() {
        var at4500 = 0L
        val last = steady(
            until = 6_000.0,
            discontinuity = { if (it >= 4_000.0) 1L else 0L },
            readingAt = { taken ->
                if (taken < 4_000.0) 10_000 + (taken * 2).toLong()
                else 50_000 + (taken - 4_000.0).toLong()
            },
        ) { now, shown -> if (now in 4_490.0..4_510.0) at4500 = shown }
        assertTrue("ran at the old rate after the jump: $at4500", abs(at4500 - 50_500) < 60)
        assertTrue("never settled at 1x: $last", abs(last - 52_000) < 40)
    }
}
