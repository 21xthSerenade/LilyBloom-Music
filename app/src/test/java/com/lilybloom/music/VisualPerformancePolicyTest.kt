package com.lilybloom.music

import com.lilybloom.music.ui.components.FrameGovernorLogic
import com.lilybloom.music.ui.components.VisualQuality
import com.lilybloom.music.ui.components.visualPerformancePolicy
import org.junit.Assert.assertEquals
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
        assertEquals(64L, policy.backdropRecordCadenceMs)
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
}
