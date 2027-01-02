package com.lilybloom.music

import com.lilybloom.music.ui.performance.PerformanceDisplayMode
import com.lilybloom.music.ui.performance.resolvePerformanceDisplayMode
import com.lilybloom.music.ui.performance.supportedPerformanceRefreshRates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DisplayRefreshRatesTest {

    private fun mode(
        id: Int,
        width: Int,
        height: Int,
        rate: Float,
        alternatives: List<Float> = emptyList(),
    ) = PerformanceDisplayMode(id, width, height, rate, alternatives)

    // Typical phone: 60/90/120 at the native resolution, plus a lower
    // resolution that also reaches 120 and a higher one capped at 60.
    private val phoneModes = listOf(
        mode(1, 1080, 2400, 60f),
        mode(2, 1080, 2400, 90f),
        mode(3, 1080, 2400, 120f),
        mode(4, 720, 1600, 120f),
        mode(5, 1440, 3200, 60f),
    )

    @Test
    fun `exact rate resolves to its mode at the current resolution`() {
        assertEquals(1, resolvePerformanceDisplayMode(phoneModes, 3, 60)?.modeId)
        assertEquals(2, resolvePerformanceDisplayMode(phoneModes, 3, 90)?.modeId)
        assertEquals(3, resolvePerformanceDisplayMode(phoneModes, 1, 120)?.modeId)
    }

    @Test
    fun `rate only offered at another resolution never changes resolution`() {
        // Current mode is the 1440p 60 Hz one; 120 exists elsewhere but
        // the request must stay at 1440p and settle for its 60 Hz mode.
        val resolved = resolvePerformanceDisplayMode(phoneModes, 5, 120)
        assertEquals(5, resolved?.modeId)
        assertEquals(60, resolved?.refreshRateLabel)
        assertEquals(listOf(60), supportedPerformanceRefreshRates(phoneModes, 5))
    }

    @Test
    fun `supported rates are the current resolution rates only`() {
        assertEquals(
            listOf(60, 90, 120),
            supportedPerformanceRefreshRates(phoneModes, 2),
        )
    }

    @Test
    fun `alternative rate of the current mode needs no mode switch`() {
        // LTPO panel: one 120 Hz mode whose seamless alternatives are
        // 60 and 90, plus a separate primary 60 Hz mode.
        val ltpo = listOf(
            mode(1, 1080, 2400, 120f, alternatives = listOf(60f, 90f)),
            mode(2, 1080, 2400, 60f),
        )
        val resolved = resolvePerformanceDisplayMode(ltpo, 1, 60)
        assertEquals(1, resolved?.modeId)
        assertEquals(60f, resolved?.refreshRateHz)
        // Marked alternative: requested as a preferred refresh rate,
        // not by mode id, which would ignore the rate and stay at 120.
        assertTrue(resolved?.alternativeRate == true)
        assertTrue(resolvePerformanceDisplayMode(ltpo, 1, 90)?.alternativeRate == true)
        assertFalse(resolvePerformanceDisplayMode(ltpo, 1, 120)?.alternativeRate == true)
        assertEquals(90, resolvePerformanceDisplayMode(ltpo, 1, 90)?.refreshRateLabel)
        assertEquals(listOf(60, 90, 120), supportedPerformanceRefreshRates(ltpo, 1))
    }

    @Test
    fun `primary rate of another mode is not an alternative rate`() {
        // From the 90 mode, 60 is reachable both as the 120 mode's
        // seamless alternative and as its own primary mode; whichever
        // is picked, the flag must say how it has to be requested.
        val modes = listOf(
            mode(1, 1080, 2400, 120f, alternatives = listOf(60f)),
            mode(2, 1080, 2400, 90f),
            mode(3, 1080, 2400, 60f),
        )
        val resolved = resolvePerformanceDisplayMode(modes, 2, 60)
        assertEquals(60, resolved?.refreshRateLabel)
        assertEquals(1, resolved?.modeId)
        assertTrue(resolved?.alternativeRate == true)
        // And a primary-only panel never flags its rates alternative.
        assertFalse(resolvePerformanceDisplayMode(phoneModes, 3, 60)?.alternativeRate == true)
    }

    @Test
    fun `fractional panel rates round to their label and keep exact value`() {
        val modes = listOf(
            mode(1, 1080, 2400, 59.94f),
            mode(2, 1080, 2400, 119.88f),
        )
        assertEquals(listOf(60, 120), supportedPerformanceRefreshRates(modes, 1))
        val resolved = resolvePerformanceDisplayMode(modes, 1, 120)
        assertEquals(2, resolved?.modeId)
        assertEquals(119.88f, resolved?.refreshRateHz)
    }

    @Test
    fun `nearest rate wins and a tie prefers the lower rate`() {
        // Restored 100 Hz preference on a 60/90/120 panel lands on 90.
        assertEquals(90, resolvePerformanceDisplayMode(phoneModes, 1, 100)?.refreshRateLabel)
        // 105 is equidistant from 90 and 120; battery wins the tie.
        assertEquals(90, resolvePerformanceDisplayMode(phoneModes, 1, 105)?.refreshRateLabel)
        // A preference above everything the panel can do caps at its max.
        assertEquals(120, resolvePerformanceDisplayMode(phoneModes, 1, 240)?.refreshRateLabel)
    }

    @Test
    fun `unknown current mode prefers exact rate at the largest resolution`() {
        val resolved = resolvePerformanceDisplayMode(phoneModes, null, 120)
        assertEquals(3, resolved?.modeId)
        assertEquals(
            listOf(60, 90, 120),
            supportedPerformanceRefreshRates(phoneModes, null),
        )
    }

    @Test
    fun `rates outside the sane range are not offered`() {
        val modes = listOf(
            mode(1, 1080, 2400, 120f, alternatives = listOf(1f, 24f, 60f)),
            mode(2, 1080, 2400, 480f),
        )
        assertEquals(listOf(60, 120), supportedPerformanceRefreshRates(modes, 1))
    }

    @Test
    fun `no usable mode at the current resolution resolves to null`() {
        assertNull(resolvePerformanceDisplayMode(emptyList(), null, 120))
        assertEquals(emptyList<Int>(), supportedPerformanceRefreshRates(emptyList(), null))
        // Current resolution only runs below the sane floor; another
        // resolution could do 120 but must not be switched to.
        val modes = listOf(
            mode(1, 1440, 3200, 48f),
            mode(2, 1080, 2400, 120f),
        )
        assertNull(resolvePerformanceDisplayMode(modes, 1, 120))
        assertEquals(emptyList<Int>(), supportedPerformanceRefreshRates(modes, 1))
    }
}
