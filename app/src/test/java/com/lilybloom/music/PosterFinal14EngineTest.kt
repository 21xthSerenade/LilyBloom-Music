package com.lilybloom.music

import com.lilybloom.music.ui.poster.MOTION_PHOTO_BUDGET_BYTES
import com.lilybloom.music.ui.poster.PosterArrangement
import com.lilybloom.music.ui.poster.PosterCardTransform
import com.lilybloom.music.ui.poster.PosterRatio
import com.lilybloom.music.ui.poster.applyTo
import com.lilybloom.music.ui.poster.motionPhotoRetryBitrate
import com.lilybloom.music.ui.poster.posterExportEstimateBytes
import com.lilybloom.music.ui.poster.posterVideoBitrate
import com.lilybloom.music.ui.poster.resetPosterPlacementKeepingLayer
import com.lilybloom.music.ui.poster.resolvedFrontOfPhoto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The final14 poster rules: the layer choice starts unmade with both buttons off and no. */
class PosterFinal14EngineTest {

    @Test
    fun layerStartsUnchosenWithBothButtonsOff() {
        val transform = PosterCardTransform()
        assertFalse(transform.frontOfPhoto == false)
        assertFalse(transform.frontOfPhoto == true)
        assertFalse(transform.resolvedFrontOfPhoto())
        assertTrue(PosterCardTransform(frontOfPhoto = true).resolvedFrontOfPhoto())
        assertFalse(PosterCardTransform(frontOfPhoto = false).resolvedFrontOfPhoto())
    }

    @Test
    fun noPresetResetsTheLayer() {
        val existing = mapOf(
            "front" to PosterCardTransform(frontOfPhoto = true, offsetX = 0.2f),
            "behind" to PosterCardTransform(frontOfPhoto = false, offsetX = -0.2f),
            "unchosen" to PosterCardTransform(offsetY = 0.1f),
        )
        for (preset in PosterArrangement.entries) {
            val applied = preset.applyTo(
                songIds = listOf("front", "behind", "unchosen"),
                existing = existing,
                ratio = PosterRatio.STORY,
                anchorX = 0.5f,
                anchorY = 0.47f,
                seed = 7L,
            )
            assertEquals("$preset front", true, applied.getValue("front").frontOfPhoto)
            assertEquals("$preset behind", false, applied.getValue("behind").frontOfPhoto)
            assertEquals("$preset unchosen", null, applied.getValue("unchosen").frontOfPhoto)
        }
    }

    @Test
    fun shuffleKeepsLayerAndResetsPlacement() {
        val reset = resetPosterPlacementKeepingLayer(
            mapOf(
                "a" to PosterCardTransform(
                    offsetX = 0.3f, scale = 1.4f, tilt3d = 20f,
                    frontOfPhoto = true,
                ),
                "b" to PosterCardTransform(offsetY = -0.2f),
            ),
        )
        assertEquals(true, reset.getValue("a").frontOfPhoto)
        assertEquals(0f, reset.getValue("a").offsetX)
        assertEquals(1f, reset.getValue("a").scale)
        assertEquals(null, reset.getValue("b").frontOfPhoto)
    }

    @Test
    fun motionPhotoEstimateNeverExceedsTheHardBudget() {
        for ((width, height) in listOf(1080 to 1920, 720 to 1280, 1080 to 1080, 1920 to 1080)) {
            for (fps in listOf(24, 30, 60, 90, 120)) {
                for (seconds in listOf(1, 5, 10, 15, 30, 60, 120, 180)) {
                    for (silent in listOf(false, true)) {
                        val estimate = posterExportEstimateBytes(
                            width, height, fps, seconds,
                            motionPhoto = true, silent = silent,
                        )
                        assertTrue(
                            "${width}x$height $fps fps ${seconds}s silent=$silent: $estimate",
                            estimate <= MOTION_PHOTO_BUDGET_BYTES,
                        )
                    }
                }
            }
        }
    }

    @Test
    fun exactStillSizeTightensTheBitrate() {
        val estimated = posterVideoBitrate(
            1080, 1920, 30, 30, motionPhoto = true, stillBytes = 400_000L,
        )
        val heavyStill = posterVideoBitrate(
            1080, 1920, 30, 30, motionPhoto = true, stillBytes = 2_000_000L,
        )
        assertTrue(heavyStill < estimated)
        val silent = posterVideoBitrate(
            1080, 1920, 30, 120, motionPhoto = true, silent = true,
        )
        val withSong = posterVideoBitrate(
            1080, 1920, 30, 120, motionPhoto = true, silent = false,
        )
        assertTrue(silent > withSong)
    }

    @Test
    fun retryBitrateScalesDownFromTheOvershoot() {
        val retry = motionPhotoRetryBitrate(
            currentBitrate = 3_000_000,
            actualFileBytes = 12_000_000L,
            stillBytes = 450_000L,
            durationSeconds = 10,
            silent = false,
        )
        assertTrue("retry $retry", retry in 1_500_000..2_100_000)
        val floored = motionPhotoRetryBitrate(
            currentBitrate = 250_000,
            actualFileBytes = 40_000_000L,
            stillBytes = 450_000L,
            durationSeconds = 120,
            silent = false,
        )
        assertEquals(200_000, floored)
    }
}
