package com.lilybloom.music

import com.lilybloom.music.island.DynamicIslandController
import com.lilybloom.music.island.dynamicIslandShouldShow
import com.lilybloom.music.island.islandPlayerSuppressed
import com.lilybloom.music.playback.pendingSwapLanded
import com.lilybloom.music.playback.versionAlignmentBlocksSwap
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Behaviour of the landed-swap and island fixes. */
class VideoFetchFrameIslandTest {

    @Test
    fun `pending swap lands only on its target row`() {
        assertTrue(pendingSwapLanded("video", true, "video", true))
        assertFalse(pendingSwapLanded("video", true, "audio", true))
        // Same id, direction not landed yet: not landed.
        assertFalse(pendingSwapLanded("same", false, "same", true))
        assertTrue(pendingSwapLanded("same", false, "same", false))
        assertFalse(pendingSwapLanded("video", true, null, null))
        assertFalse(pendingSwapLanded(null, true, "video", true))
        assertFalse(pendingSwapLanded(null, null, null, null))
    }




    @Test
    fun `glass stage and landscape classic suppress, portrait does not`() {
        assertTrue(islandPlayerSuppressed(showGlassStage = true, playerLandscape = true))
        assertTrue(islandPlayerSuppressed(showGlassStage = true, playerLandscape = false))
        assertTrue(islandPlayerSuppressed(showGlassStage = false, playerLandscape = true))
        assertFalse(islandPlayerSuppressed(showGlassStage = false, playerLandscape = false))
    }

    @Test
    fun `suppression hides the island even when foreground raced false`() {
        fun show(foreground: Boolean, suppressed: Boolean) = dynamicIslandShouldShow(
            songPresent = true,
            stopped = false,
            idleEligible = false,
            idleHidden = false,
            shadeHidden = false,
            foreground = foreground,
            playerSuppressed = suppressed,
        )
        // Outside the app, portrait: the island shows as before.
        assertTrue(show(foreground = false, suppressed = false))
        // Glass/Classic with the foreground flag momentarily false: hidden.
        assertFalse(show(foreground = false, suppressed = true))
        assertFalse(show(foreground = true, suppressed = false))
    }

    @Test
    fun `suppression state sets and clears`() {
        try {
            DynamicIslandController.setPlayerSuppressed(true)
            assertTrue(DynamicIslandController.playerSuppressed.value)
            DynamicIslandController.setPlayerSuppressed(false)
            assertFalse(DynamicIslandController.playerSuppressed.value)
        } finally {
            DynamicIslandController.setPlayerSuppressed(false)
        }
    }







    @Test
    fun `first video swap does not wait on unmeasured alignment`() {
        assertFalse(versionAlignmentBlocksSwap(
            toVideo = true, smartAlignment = true,
            hasOfficialMap = false, hasCachedOffset = false,
        ))
        // Measured or mapped alignment still applies exactly.
        assertTrue(versionAlignmentBlocksSwap(
            toVideo = true, smartAlignment = true,
            hasOfficialMap = false, hasCachedOffset = true,
        ))
        assertFalse(versionAlignmentBlocksSwap(
            toVideo = true, smartAlignment = true,
            hasOfficialMap = true, hasCachedOffset = false,
        ))
        // Audio keeps the measured-or-wait behaviour.
        assertTrue(versionAlignmentBlocksSwap(
            toVideo = false, smartAlignment = true,
            hasOfficialMap = false, hasCachedOffset = false,
        ))
        assertFalse(versionAlignmentBlocksSwap(
            toVideo = false, smartAlignment = false,
            hasOfficialMap = false, hasCachedOffset = false,
        ))
    }
}
