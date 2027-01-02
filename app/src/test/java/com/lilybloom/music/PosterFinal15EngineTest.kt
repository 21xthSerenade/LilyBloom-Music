package com.lilybloom.music

import com.lilybloom.music.ui.poster.PosterBitrateMode
import com.lilybloom.music.ui.poster.gifAdaptivePalette
import com.lilybloom.music.ui.poster.gifDitherFrame
import com.lilybloom.music.ui.poster.motionPhotoBudgetBitrate
import com.lilybloom.music.ui.poster.posterCqQuality
import com.lilybloom.music.ui.poster.posterEncodeLadder
import com.lilybloom.music.ui.poster.posterGifPlan
import com.lilybloom.music.ui.poster.posterVideoBitrate
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The final15 poster export rules: a motion photo's hard budget must not kill the encoder, so the
 * encode ladder changes the mode, the rate and the frame in that order instead of carrying one
 * rejected configuration down every frame rate. */
class PosterFinal15EngineTest {

    @Test
    fun motionLadderChangesModeBeforeRateOrFrame() {
        val ladder = posterEncodeLadder(
            width = 1080, height = 1920, frameRate = 90,
            bitrate = 4_800_000, constantBitrate = true,
        )
        assertEquals(PosterBitrateMode.CBR, ladder[0].mode)
        assertEquals(1080, ladder[0].width)
        assertEquals(90, ladder[0].frameRate)
        assertEquals(PosterBitrateMode.VBR, ladder[1].mode)
        assertEquals(1080, ladder[1].width)
        assertEquals(90, ladder[1].frameRate)
        val fullFrameRates = ladder
            .filter { it.width == 1080 && it.mode == PosterBitrateMode.VBR }
            .map { it.frameRate }
        assertEquals(listOf(90, 60, 30, 24), fullFrameRates)
        val widths = ladder.map { it.width }.distinct()
        assertEquals(listOf(1080, 720, 540), widths)
        assertTrue(ladder.all { it.width % 2 == 0 && it.height % 2 == 0 })
        val cqIndex = ladder.indexOfFirst { it.mode == PosterBitrateMode.CQ }
        assertTrue(cqIndex > 0 && cqIndex < ladder.size - 1)
        val last = ladder.last()
        assertEquals(540, last.width)
        assertEquals(24, last.frameRate)
        assertEquals(PosterBitrateMode.VBR, last.mode)
        assertTrue(
            ladder.dropLast(1).all { it.bitrate == 4_800_000 },
        )
        assertEquals(ladder.size, ladder.distinct().size)
    }

    @Test
    fun motionLadderAtLowRateAndLeanBitrate() {
        val ladder = posterEncodeLadder(1080, 1920, 30, 3_732_480, true)
        assertEquals(PosterBitrateMode.CBR, ladder[0].mode)
        assertEquals(30, ladder[1].frameRate)
        assertEquals(PosterBitrateMode.VBR, ladder[1].mode)
        val budgeted = ladder.dropLast(1)
            .filter { it.mode != PosterBitrateMode.CQ }
        val bitsPerPixel = budgeted.map {
            it.bitrate.toDouble() / (it.width * it.height * it.frameRate)
        }
        assertTrue(
            bitsPerPixel.zipWithNext().all { (a, b) -> b >= a - 1e-9 },
        )
        assertEquals(1_500_000, posterEncodeLadder(1080, 1920, 30, 400_000, true).last().bitrate)
    }

    @Test
    fun plainVideoLadderKeepsTheOldBehaviour() {
        val ladder = posterEncodeLadder(1080, 1920, 60, 8_000_000, false)
        assertEquals(listOf(60, 30, 24), ladder.map { it.frameRate })
        assertTrue(ladder.all { it.mode == PosterBitrateMode.VBR })
        assertTrue(ladder.all { it.width == 1080 && it.height == 1920 })
    }

    @Test
    fun budgetCeilingLeavesHeadroomOverTheStartingBitrate() {
        val starting = posterVideoBitrate(
            1080, 1920, 30, 10, motionPhoto = true,
        )
        val ceiling = motionPhotoBudgetBitrate(1080, 1920, 10)
        assertEquals(4_800_000, ceiling)
        assertTrue("starting $starting ceiling $ceiling", starting < ceiling)
        for (seconds in listOf(1, 5, 10, 30, 60, 120)) {
            for (fps in listOf(24, 30, 60, 90, 120)) {
                val bitrate = posterVideoBitrate(
                    1080, 1920, fps, seconds, motionPhoto = true,
                )
                val cap = motionPhotoBudgetBitrate(1080, 1920, seconds)
                assertTrue(
                    "${seconds}s $fps fps: $bitrate over ceiling $cap",
                    bitrate <= maxOf(cap, 200_000),
                )
            }
        }
    }

    @Test
    fun cqQualityFollowsTheBudgetedRate() {
        val lean = posterCqQuality(720, 1280, 30, 800_000)
        val rich = posterCqQuality(720, 1280, 30, 4_800_000)
        assertTrue(lean < rich)
        assertTrue(lean in 40..100 && rich in 40..100)
    }

    @Test
    fun gifPlanCapsSizeAsDurationGrows() {
        // Final16 plans inside a hard budget with a global palette
        // and diff frames, so a typical poster keeps more frame
        // than the per-frame palette export could afford.
        assertEquals(720 to 12, posterGifPlan(5))
        assertEquals(720 to 12, posterGifPlan(10))
        assertEquals(640 to 10, posterGifPlan(20))
        assertEquals(400 to 10, posterGifPlan(60))
        val plans = listOf(1, 5, 10, 20, 60, 180).map { posterGifPlan(it) }
        assertTrue(plans.zipWithNext().all { (a, b) -> b.first <= a.first })
        assertTrue(plans.zipWithNext().all { (a, b) -> b.second <= a.second })
    }

    @Test
    fun adaptivePaletteSpendsColoursWhereTheFrameIs() {
        val width = 256
        val height = 256
        val pixels = IntArray(width * height) { i ->
            val x = i % width
            val y = i / width
            (x shl 16) or (y shl 8) or ((x + y) / 2)
        }
        val palette = gifAdaptivePalette(pixels)
        assertEquals(256, palette.size)
        assertTrue(palette.distinct().size > 200)
        val few = intArrayOf(
            0x112233, 0x445566, 0x778899, 0x112233, 0x445566, 0x112233,
        )
        assertEquals(
            setOf(0x112233, 0x445566, 0x778899),
            gifAdaptivePalette(few).toSet(),
        )
        val solid = IntArray(1024) { 0x3A7BD5 }
        assertEquals(listOf(0x3A7BD5), gifAdaptivePalette(solid).toList())
    }

    @Test
    fun ditheringKeepsLocalToneWhereBandingLostIt() {
        val width = 256
        val height = 64
        val pixels = IntArray(width * height) { i ->
            val x = i % width
            val r = 90 + x * 60 / (width - 1)
            val g = 60 + x * 40 / (width - 1)
            val b = 120 + x * 30 / (width - 1)
            (r shl 16) or (g shl 8) or b
        }
        val palette = gifAdaptivePalette(pixels)
        val indices = gifDitherFrame(pixels, width, height, palette)
        assertTrue(indices.all { (it.toInt() and 0xFF) < palette.size })
        val dithered = IntArray(pixels.size) {
            palette[indices[it].toInt() and 0xFF]
        }
        val cubed = IntArray(pixels.size) {
            val pixel = pixels[it]
            val r = ((pixel shr 16) and 0xFF) shr 5
            val g = ((pixel shr 8) and 0xFF) shr 5
            val b = (pixel and 0xFF) shr 6
            ((r * 255 / 7) shl 16) or ((g * 255 / 7) shl 8) or (b * 255 / 3)
        }
        val ditherError = blockAverageError(pixels, dithered, width, height)
        val cubeError = blockAverageError(pixels, cubed, width, height)
        assertTrue(
            "dithered $ditherError should beat cubed $cubeError",
            ditherError < cubeError / 2,
        )
    }

    /** Mean absolute per-channel error of 8 by 8 block averages. */
    private fun blockAverageError(
        original: IntArray,
        rendered: IntArray,
        width: Int,
        height: Int,
    ): Double {
        var total = 0.0
        var blocks = 0
        for (by in 0 until height step 8) {
            for (bx in 0 until width step 8) {
                for (shift in listOf(16, 8, 0)) {
                    var originalSum = 0
                    var renderedSum = 0
                    for (y in by until minOf(by + 8, height)) {
                        for (x in bx until minOf(bx + 8, width)) {
                            originalSum += (original[y * width + x] shr shift) and 0xFF
                            renderedSum += (rendered[y * width + x] shr shift) and 0xFF
                        }
                    }
                    total += abs(originalSum - renderedSum) / 64.0
                }
                blocks++
            }
        }
        return total / (blocks * 3)
    }
}
