package com.lilybloom.music.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The active strip line keeps a floor inside its interval, and only there. */
class StripLineAlphaTest {

    private val start = 10_000L
    private val end = 14_000L

    private fun alpha(
        clockMs: Long,
        isActive: Boolean = true,
        isInstrumental: Boolean = false,
    ) = stripLineAlpha(clockMs, start, end, isActive, isInstrumental)

    @Test fun activeLineKeepsFloorAcrossItsInterval() {
        assertTrue(alpha(start) >= 0.2f)
        assertTrue(alpha(12_000L) >= 0.2f)
        // Near the end the plain fade is below the floor; the floor holds.
        assertEquals(0.2f, alpha(end - 100L), 0.001f)
        assertEquals(0.2f, alpha(end - 1L), 0.001f)
    }

    @Test fun floorNeverLowersNormalAlpha() {
        assertEquals(0.78f, alpha(start), 0.001f)
        assertEquals(0.78f, alpha(12_000L), 0.001f)
    }

    @Test fun lineAtOrPastItsEndMayFadeToZero() {
        assertEquals(0f, alpha(end), 0.001f)
        assertEquals(0f, alpha(end + 1_000L), 0.001f)
    }

    @Test fun exitingLineGetsNoFloor() {
        assertTrue(alpha(end - 100L, isActive = false) < 0.2f)
        assertEquals(0f, alpha(end, isActive = false), 0.001f)
    }

    @Test fun instrumentalOrGapGetsNoFloor() {
        assertTrue(alpha(end - 100L, isInstrumental = true) < 0.2f)
        assertEquals(0f, alpha(end, isInstrumental = true), 0.001f)
    }
}
