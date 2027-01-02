package com.lilybloom.music

import com.lilybloom.music.island.IslandGlassFinishing
import com.lilybloom.music.island.islandGlassFinishing
import com.lilybloom.music.ui.components.LiquidGlassMaterialMode
import com.lilybloom.music.ui.components.LiquidGlassMaterialPolicy
import com.lilybloom.music.ui.components.LiquidGlassReach
import org.junit.Assert.assertEquals
import org.junit.Test

class LiquidGlassMaterialPolicyTest {
    private fun resolve(
        requested: LiquidGlassMaterialMode = LiquidGlassMaterialMode.FULL_LENS,
        reach: LiquidGlassReach = LiquidGlassReach.FULL_REFRACTION,
        glassEnabled: Boolean = true,
        sdkInt: Int = 35,
        reduceDynamicBlur: Boolean = false,
        glassPerformance: Boolean = false,
        weakTier: Boolean = false,
        governorQuality: Int = 2,
        hasBackdrop: Boolean = true,
        pressLensClaimedByOther: Boolean = false,
    ) = LiquidGlassMaterialPolicy.resolve(
        requested, reach, glassEnabled, sdkInt, reduceDynamicBlur,
        glassPerformance, weakTier, governorQuality, hasBackdrop,
        pressLensClaimedByOther,
    )

    @Test
    fun fallbackModesAreExplicit() {
        assertEquals(LiquidGlassMaterialMode.SOLID, resolve(glassEnabled = false))
        assertEquals(LiquidGlassMaterialMode.SOLID, resolve(sdkInt = 30))
        assertEquals(LiquidGlassMaterialMode.SOLID, resolve(hasBackdrop = false))
        assertEquals(LiquidGlassMaterialMode.BLURRED, resolve(sdkInt = 32))
        assertEquals(LiquidGlassMaterialMode.BLURRED, resolve(glassPerformance = true))
        assertEquals(LiquidGlassMaterialMode.BLURRED, resolve(governorQuality = 0))
        assertEquals(
            LiquidGlassMaterialMode.BLURRED,
            resolve(
                requested = LiquidGlassMaterialMode.BLURRED,
                reach = LiquidGlassReach.BACKDROP_BLUR,
            ),
        )
    }

    @Test
    fun lensModesDowngradeWithoutStacking() {
        assertEquals(LiquidGlassMaterialMode.FULL_LENS, resolve())
        assertEquals(LiquidGlassMaterialMode.LIGHT_LENS, resolve(weakTier = true))
        assertEquals(
            LiquidGlassMaterialMode.LIGHT_LENS,
            resolve(
                reach = LiquidGlassReach.PRESS_LENS,
                pressLensClaimedByOther = true,
            ),
        )
        assertEquals(
            LiquidGlassMaterialMode.LIGHT_LENS,
            resolve(
                requested = LiquidGlassMaterialMode.LIGHT_LENS,
                reach = LiquidGlassReach.LIGHT_REFRACTION,
            ),
        )
    }

    @Test
    fun islandFinishingMapsExistingStyle() {
        assertEquals(IslandGlassFinishing.MATTE, islandGlassFinishing(0f, 1f))
        assertEquals(IslandGlassFinishing.GLOSS, islandGlassFinishing(1f, 0f))
        assertEquals(IslandGlassFinishing.AURORA, islandGlassFinishing(1f, 0.5f))
    }
}
