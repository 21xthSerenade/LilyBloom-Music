package com.lilybloom.music

import com.lilybloom.music.ui.poster.MOTION_PHOTO_JPEG_QUALITY
import com.lilybloom.music.ui.poster.posterExportEstimateBytes
import com.lilybloom.music.ui.poster.posterVideoBitrate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The final13 poster export budget: a motion photo stays a few
 * megabytes however long or fast the chosen stretch is, a plain video
 * keeps its richer rate, and the estimate the editor shows is built
 * from the same numbers the encoder is handed.
 */
class PosterFinal13EngineTest {

    @Test
    fun motionPhotoBitrateIsBudgetedByDuration() {
        // The 91 MB case: 1080 by 1920, thirty seconds, 60 fps. The
        // old ladder asked 24 Mbps; the budget asks near 2 Mbps, so
        // the moving half lands near six megabytes whole.
        val bitrate = posterVideoBitrate(1080, 1920, 60, 30, motionPhoto = true)
        assertTrue("bitrate $bitrate", bitrate in 1_500_000..2_200_000)
        val estimate = posterExportEstimateBytes(
            1080, 1920, 60, 30, motionPhoto = true, silent = false,
        )
        assertTrue("estimate $estimate", estimate in 5_000_000L..9_000_000L)
    }

    @Test
    fun defaultMotionPhotoStaysAFewMegabytes() {
        // The studio defaults: 1080 by 1920, ten seconds, 30 fps,
        // with the song.
        val bitrate = posterVideoBitrate(1080, 1920, 30, 10, motionPhoto = true)
        assertTrue("bitrate $bitrate", bitrate in 3_000_000..4_200_000)
        val estimate = posterExportEstimateBytes(
            1080, 1920, 30, 10, motionPhoto = true, silent = false,
        )
        assertTrue("estimate $estimate", estimate in 4_000_000L..6_500_000L)
    }

    @Test
    fun frameRateGrowsSublinearly() {
        // Neighbouring frames at 120 fps differ far less than at 30,
        // so quadrupling the rate must not quadruple the bits.
        val at30 = posterVideoBitrate(1080, 1920, 30, 10, motionPhoto = false)
        val at120 = posterVideoBitrate(1080, 1920, 120, 10, motionPhoto = false)
        assertTrue(at120 > at30)
        assertTrue("120 fps $at120 vs 30 fps $at30", at120 < at30 * 2.2)
    }

    @Test
    fun plainVideoKeepsTheRicherRate() {
        val motion = posterVideoBitrate(1080, 1920, 30, 10, motionPhoto = true)
        val video = posterVideoBitrate(1080, 1920, 30, 10, motionPhoto = false)
        assertTrue(video > motion)
        assertTrue("video $video", video in 5_500_000..7_000_000)
        // 720p scales with the frame, not with a fixed ladder.
        val small = posterVideoBitrate(720, 1280, 30, 10, motionPhoto = true)
        assertTrue("720p motion $small", small in 1_300_000..2_000_000)
    }

    @Test
    fun veryLongMotionPhotoSoftensInsteadOfCollapsing() {
        // A two minute custom duration hits the quality floor rather
        // than the budget, so the file grows past the budget instead
        // of dissolving into blocks.
        val bitrate = posterVideoBitrate(1080, 1920, 30, 120, motionPhoto = true)
        assertTrue("bitrate $bitrate", bitrate in 1_200_000..1_600_000)
    }

    @Test
    fun silentEstimateDropsTheAudioShare() {
        val withSong = posterExportEstimateBytes(
            1080, 1920, 30, 10, motionPhoto = true, silent = false,
        )
        val silent = posterExportEstimateBytes(
            1080, 1920, 30, 10, motionPhoto = true, silent = true,
        )
        assertTrue(silent < withSong)
        assertEquals(88, MOTION_PHOTO_JPEG_QUALITY)
    }
}
