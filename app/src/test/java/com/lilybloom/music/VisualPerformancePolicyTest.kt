package com.lilybloom.music

import com.lilybloom.music.ui.components.FrameGovernorLogic
import com.lilybloom.music.ui.components.GlassTiltFilter
import com.lilybloom.music.ui.components.glassSharedBlurCadenceMs
import com.lilybloom.music.ui.components.VisualQuality
import com.lilybloom.music.ui.components.visualPerformancePolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VisualPerformancePolicyTest {

    @Test
    fun `default settings keep high quality`() {
        val policy = visualPerformancePolicy(
            glassPerformance = false,
            weakTier = false,
            governorQuality = 2,
            reduceDynamicBlur = false,
        )
        assertEquals(VisualQuality.High, policy.quality)
        assertEquals(160L, policy.backdropRecordCadenceMs)
    }

    @Test
    fun `glass performance or weak tier is balanced`() {
        assertEquals(
            VisualQuality.Balanced,
            visualPerformancePolicy(true, false, 2, false).quality,
        )
        assertEquals(
            VisualQuality.Balanced,
            visualPerformancePolicy(false, true, 2, false).quality,
        )
        assertEquals(
            VisualQuality.Balanced,
            visualPerformancePolicy(false, false, 1, false).quality,
        )
    }

    @Test
    fun `reduce blur governor floor and weak frost are performance`() {
        assertEquals(
            VisualQuality.Performance,
            visualPerformancePolicy(false, false, 2, true).quality,
        )
        assertEquals(
            VisualQuality.Performance,
            visualPerformancePolicy(false, false, 0, false).quality,
        )
        assertEquals(
            VisualQuality.Performance,
            visualPerformancePolicy(true, true, 2, false).quality,
        )
    }

    @Test
    fun `gyro parallax is not reduced by device tier`() {
        val policies = listOf(
            visualPerformancePolicy(false, false, 2, false),
            visualPerformancePolicy(true, false, 2, false),
            visualPerformancePolicy(true, true, 0, true),
        )
        policies.forEach {
            assertEquals(1f, it.parallaxScale)
            assertEquals(16L, it.sensorMinIntervalMs)
        }
    }

    @Test
    fun `governor uses refresh budget at 120hz`() {
        val logic = FrameGovernorLogic(120f)
        // 16.7ms misses a 120Hz vsync; sustained slow frames drop a tier.
        repeat(5) { assertEquals(2, logic.onFrame(16.7f)) }
        assertEquals(1, logic.onFrame(16.7f))
    }

    @Test
    fun `governor ignores a lone hitch`() {
        val logic = FrameGovernorLogic(60f)
        assertEquals(2, logic.onFrame(40f))
        repeat(10) { assertEquals(2, logic.onFrame(16.7f)) }
        assertEquals(2, logic.onFrame(40f))
    }

    @Test
    fun `governor keeps 60hz behavior and ignores idle gaps`() {
        val logic = FrameGovernorLogic(60f)
        assertEquals(2, logic.onFrame(16.7f))
        assertEquals(2, logic.onFrame(500f))
        assertEquals(2, logic.onFrame(40f))
        assertEquals(2, logic.onFrame(40f))
        assertEquals(1, logic.onFrame(40f))
    }

    @Test
    fun `governor recovers after four clean seconds`() {
        val logic = FrameGovernorLogic(90f)
        repeat(3) { logic.onFrame(30f) }
        assertEquals(1, logic.quality)
        repeat(359) { logic.onFrame(11.1f) }
        assertEquals(1, logic.quality)
        assertEquals(2, logic.onFrame(11.1f))
    }

    @Test
    fun `governor follows refresh rate changes`() {
        val logic = FrameGovernorLogic(120f)
        logic.refreshRateHz = 60f
        repeat(4) { assertEquals(2, logic.onFrame(16.7f)) }
        logic.refreshRateHz = 120f
        repeat(5) { assertEquals(2, logic.onFrame(16.7f)) }
        assertEquals(1, logic.onFrame(16.7f))
    }

    @Test
    fun `shared blur cadence matches root capture and never stacks penalties`() {
        // Weak tier, frost and governor floor used to multiply into
        // 768-1024ms shared-blur lag while the root recorded at 384ms.
        for (glassPerformance in listOf(false, true)) {
            for (weakTier in listOf(false, true)) {
                for (governorQuality in 0..2) {
                    val cadence = glassSharedBlurCadenceMs(
                        glassPerformance, weakTier, governorQuality,
                    )
                    assertEquals(
                        visualPerformancePolicy(
                            glassPerformance, weakTier, governorQuality, false,
                        ).backdropRecordCadenceMs,
                        cadence,
                    )
                    assertTrue(cadence in 160L..384L)
                }
            }
        }
        assertEquals(160L, glassSharedBlurCadenceMs(false, false, 2))
        assertEquals(256L, glassSharedBlurCadenceMs(false, true, 2))
        assertEquals(384L, glassSharedBlurCadenceMs(true, true, 0))
    }

    @Test
    fun `tilt filter covers most of a tilt within 100ms`() {
        val filter = GlassTiltFilter()
        var published = filter.onSample(-1f, 0f, 0L, 33L)
        for (step in 1..5) {
            filter.onSample(-1f, 0f, step * 20L, 33L)?.let { published = it }
        }
        assertNotNull(published)
        // Old fixed-step smoothing was still near the start here.
        assertTrue(published!!.x < -0.8f)
    }

    @Test
    fun `tilt filter throttles publishing and ignores deadband moves`() {
        val filter = GlassTiltFilter()
        assertNotNull(filter.onSample(-1f, 0f, 0L, 33L))
        assertNull(filter.onSample(-1f, 0f, 10L, 33L))
        assertNull(filter.onSample(-1f, 0f, 20L, 33L))
        assertNotNull(filter.onSample(-1f, 0f, 40L, 33L))

        val still = GlassTiltFilter()
        assertNull(still.onSample(0.87f, 0.5f, 0L, 33L))
        assertNull(still.onSample(0.866f, 0.5f, 100L, 33L))
    }
}
