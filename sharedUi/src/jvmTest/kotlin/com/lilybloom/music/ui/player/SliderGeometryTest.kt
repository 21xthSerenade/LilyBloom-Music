package com.lilybloom.music.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SliderGeometryTest {
    private val knob = SliderGeometry.KNOB_DIAMETER_DP
    private val width = 218f

    @Test
    fun knobIs18WithRadius9() {
        assertEquals(18f, SliderGeometry.KNOB_DIAMETER_DP, 0f)
        assertEquals(9f, SliderGeometry.KNOB_RADIUS_DP, 0f)
    }

    @Test
    fun centreTravelsFrom9ToWidthMinus9() {
        assertEquals(9f, SliderGeometry.centre(width, 0f, knob), 0.001f)
        assertEquals(width - 9f, SliderGeometry.centre(width, 1f, knob), 0.001f)
        assertEquals(9f + 0.25f * (width - 18f), SliderGeometry.centre(width, 0.25f, knob), 0.001f)
        // Out-of-range fractions clamp to the same endpoints.
        assertEquals(9f, SliderGeometry.centre(width, -1f, knob), 0.001f)
        assertEquals(width - 9f, SliderGeometry.centre(width, 2f, knob), 0.001f)
    }

    @Test
    fun trackSpansExactlyTheCentreTravel() {
        assertEquals(9f, SliderGeometry.trackStart(knob), 0.001f)
        assertEquals(width - 9f, SliderGeometry.trackEnd(width, knob), 0.001f)
        assertEquals(
            SliderGeometry.centre(width, 0f, knob),
            SliderGeometry.trackStart(knob),
            0.001f,
        )
        assertEquals(
            SliderGeometry.centre(width, 1f, knob),
            SliderGeometry.trackEnd(width, knob),
            0.001f,
        )
    }

    @Test
    fun fillEndsAtCentreWithNoneAtMinimumAndFullAtMaximum() {
        assertTrue(SliderGeometry.fillSpan(width, 0f, knob).isEmpty)
        val full = SliderGeometry.fillSpan(width, 1f, knob)
        assertEquals(9f, full.start, 0.001f)
        assertEquals(width - 9f, full.end, 0.001f)
        val mid = SliderGeometry.fillSpan(width, 0.4f, knob)
        assertEquals(9f, mid.start, 0.001f)
        assertEquals(SliderGeometry.centre(width, 0.4f, knob), mid.end, 0.001f)
    }

    @Test
    fun touchFractionInvertsCentre() {
        for (fraction in listOf(0f, 0.1f, 0.5f, 0.9f, 1f)) {
            val centre = SliderGeometry.centre(width, fraction, knob)
            assertEquals(fraction, SliderGeometry.fractionAt(width, centre, knob), 0.001f)
        }
        assertEquals(0f, SliderGeometry.fractionAt(width, 0f, knob), 0.001f)
        assertEquals(1f, SliderGeometry.fractionAt(width, width, knob), 0.001f)
    }

    @Test
    fun centreZeroFillsBetweenZeroAndCentre() {
        // Asymmetric range: zero is not the geometric centre.
        val zero = SliderGeometry.zeroFraction(0f, -12f, 6f)
        assertEquals(12f / 18f, zero!!, 0.001f)
        val zeroX = SliderGeometry.centre(width, zero, knob)
        assertTrue(zeroX > width / 2f)
        // At zero there is no fill.
        assertTrue(SliderGeometry.fillSpan(width, zero, knob, zero).isEmpty)
        // Below zero the fill runs centre to zero; above, zero to centre.
        val below = SliderGeometry.fillSpan(width, 0f, knob, zero)
        assertEquals(9f, below.start, 0.001f)
        assertEquals(zeroX, below.end, 0.001f)
        val above = SliderGeometry.fillSpan(width, 1f, knob, zero)
        assertEquals(zeroX, above.start, 0.001f)
        assertEquals(width - 9f, above.end, 0.001f)
    }

    @Test
    fun zeroOutsideOrAtRangeEndsIsAnOrdinarySlider() {
        assertNull(SliderGeometry.zeroFraction(null, -1f, 1f))
        assertNull(SliderGeometry.zeroFraction(0f, 0f, 1f))
        assertNull(SliderGeometry.zeroFraction(0f, -1f, 0f))
        assertNull(SliderGeometry.zeroFraction(0f, 1f, 2f))
        assertNull(SliderGeometry.zeroFraction(0f, 1f, 1f))
    }

    @Test
    fun fractionClampsAndHandlesDegenerateRanges() {
        assertEquals(0f, SliderGeometry.fraction(-5f, 0f, 10f), 0.001f)
        assertEquals(1f, SliderGeometry.fraction(15f, 0f, 10f), 0.001f)
        assertEquals(0.5f, SliderGeometry.fraction(5f, 0f, 10f), 0.001f)
        assertEquals(0f, SliderGeometry.fraction(5f, 5f, 5f), 0.001f)
    }

    @Test
    fun narrowWidthNeverInvertsTravel() {
        assertEquals(9f, SliderGeometry.centre(10f, 1f, knob), 0.001f)
        assertEquals(9f, SliderGeometry.trackEnd(10f, knob), 0.001f)
        assertTrue(SliderGeometry.fillSpan(10f, 1f, knob).isEmpty)
    }

    @Test
    fun wavyDividerIsSlimVerticalAtFillEnd() {
        assertEquals(3.5f, SliderGeometry.WAVY_DIVIDER_WIDTH_DP, 0f)
        assertEquals(16f, SliderGeometry.WAVY_DIVIDER_MAX_HEIGHT_DP, 0f)
        val mid = SliderGeometry.wavyDivider(
            fillEnd = 109f, width = width, height = 16f,
            dividerWidth = 3.5f, maxDividerHeight = 16f,
        )
        assertEquals(109f, mid.centreX, 0.001f)
        assertEquals(109f - 1.75f, mid.left, 0.001f)
        assertEquals(3.5f, mid.width, 0.001f)
        assertEquals(16f, mid.height, 0.001f)
        assertEquals(0f, mid.top, 0.001f)
        assertEquals(1.75f, mid.cornerRadius, 0.001f)
    }

    @Test
    fun wavyDividerClampsAtEndsAndCapsHeight() {
        val start = SliderGeometry.wavyDivider(0f, width, 24f, 3.5f, 16f)
        assertEquals(1.75f, start.centreX, 0.001f)
        assertEquals(0f, start.left, 0.001f)
        assertEquals(16f, start.height, 0.001f)
        assertEquals(4f, start.top, 0.001f)
        val end = SliderGeometry.wavyDivider(width, width, 14f, 3.5f, 16f)
        assertEquals(width - 1.75f, end.centreX, 0.001f)
        assertEquals(width, end.left + end.width, 0.001f)
        assertEquals(14f, end.height, 0.001f)
        assertEquals(0f, end.top, 0.001f)
    }
}
