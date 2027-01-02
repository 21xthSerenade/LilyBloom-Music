package com.lilybloom.music.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A transition must never jerk mid-word: late, stalled, bailed, or skipped. */
class CrossfadeTransitionLogicTest {

    @Test
    fun `a late-ready fade rebases to what still fits`() {
        assertEquals(6_000L, rebasedFadeMs(plannedMs = 6_000L, remainingMs = 6_000L))
        assertEquals(6_000L, rebasedFadeMs(plannedMs = 6_000L, remainingMs = 9_000L))
        assertEquals(2_500L, rebasedFadeMs(plannedMs = 6_000L, remainingMs = 2_500L))
    }

    @Test
    fun `a fade with too little left bails instead of jumping`() {
        assertNull(rebasedFadeMs(plannedMs = 6_000L, remainingMs = 700L))
        assertNull(rebasedFadeMs(plannedMs = 12_000L, remainingMs = 1_200L))
        assertNull(rebasedFadeMs(plannedMs = 6_000L, remainingMs = -300L))
        assertNull(rebasedFadeMs(plannedMs = 0L, remainingMs = 6_000L))
    }

    @Test
    fun `gain slew caps every tick`() {
        assertEquals(0.58f, slewGain(0.5f, 1f, GAIN_SLEW_PER_TICK), 0.0001f)
        assertEquals(0.42f, slewGain(0.5f, 0f, GAIN_SLEW_PER_TICK), 0.0001f)
        assertEquals(0.51f, slewGain(0.5f, 0.51f, GAIN_SLEW_PER_TICK), 0.0001f)
        assertEquals(1f, slewGain(0.99f, 1f, GAIN_SLEW_PER_TICK), 0.0001f)
    }

    @Test
    fun `progress advances monotonically and never teleports`() {
        // A normal tick advances by about its own share.
        val normal = cappedFadeProgress(last = 0.5f, target = 0.505f, elapsedMs = 30L, spanMs = 6_000L)
        assertEquals(0.505f, normal, 0.0001f)
        // An end-driven jump is spread over ticks instead of landing at once.
        val jumped = cappedFadeProgress(last = 0.5f, target = 0.95f, elapsedMs = 30L, spanMs = 6_000L)
        assertTrue(jumped in 0.5f..0.53f)
        // Progress never runs backwards.
        assertEquals(0.5f, cappedFadeProgress(0.5f, 0.2f, 30L, 6_000L), 0.0001f)
        assertEquals(1f, cappedFadeProgress(0.99f, 1f, 30L, 6_000L), 0.0001f)
    }

    @Test
    fun `progress freezes while buffering unless the outgoing track ended`() {
        assertTrue(fadeProgressFrozen(buffering = true, outgoingEnded = false))
        assertFalse(fadeProgressFrozen(buffering = true, outgoingEnded = true))
        assertFalse(fadeProgressFrozen(buffering = false, outgoingEnded = false))
    }

    @Test
    fun `a bail ramps the session back to full without a snap`() {
        assertEquals(0.4f, bailSessionGain(from = 0.4f, progress = 0f), 0.0001f)
        assertEquals(0.7f, bailSessionGain(from = 0.4f, progress = 0.5f), 0.0001f)
        assertEquals(1f, bailSessionGain(from = 0.4f, progress = 1f), 0.0001f)
        var previous = bailSessionGain(0.1f, 0f)
        for (step in 1..20) {
            val gain = bailSessionGain(0.1f, step / 20f)
            assertTrue(gain >= previous)
            assertTrue(gain - previous <= GAIN_SLEW_PER_TICK + 0.001f)
            previous = gain
        }
    }

    @Test
    fun `skip to next completes a pre-handoff fade instead of seeking`() {
        assertTrue(shouldCompleteSkipToNext(fading = true, handedOff = false))
        assertFalse(shouldCompleteSkipToNext(fading = true, handedOff = true))
        assertFalse(shouldCompleteSkipToNext(fading = false, handedOff = false))
    }
}
