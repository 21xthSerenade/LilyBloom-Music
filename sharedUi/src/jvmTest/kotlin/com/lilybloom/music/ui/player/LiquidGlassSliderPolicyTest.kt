package com.lilybloom.music.ui.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LiquidGlassSliderPolicyTest {
    @Test
    fun dispersionOnlyWhilePressedGlassEnabledAndControlEnabled() {
        assertEquals(0f, LiquidGlassSliderPolicy.dispersionAlpha(0f, true, true, 0))
        assertEquals(0f, LiquidGlassSliderPolicy.dispersionAlpha(1f, false, true, 0))
        assertEquals(0f, LiquidGlassSliderPolicy.dispersionAlpha(1f, true, false, 0))
        assertTrue(LiquidGlassSliderPolicy.dispersionAlpha(1f, true, true, 0) > 0.9f)
        assertTrue(
            LiquidGlassSliderPolicy.dispersionAlpha(1f, true, true, 6) <
                LiquidGlassSliderPolicy.dispersionAlpha(1f, true, true, 0),
        )
    }

    @Test
    fun dispersionStaysAtTopRightEdge() {
        assertEquals(-82f, LiquidGlassSliderPolicy.dispersionStartAngle(0))
        assertTrue(LiquidGlassSliderPolicy.dispersionStartAngle(6) in -82f..-68f)
    }
}
