package com.lilybloom.music

import com.lilybloom.music.ui.player.glassStageMotionEnabled
import com.lilybloom.music.ui.player.pruneGlassStageCache
import com.lilybloom.music.ui.player.shouldShowGlassStageFallbackNotice
import com.lilybloom.music.ui.player.writeFileAtomically
import com.lilybloom.music.ui.poster.MiGanInpainter
import com.lilybloom.music.ui.poster.OrmbgSegmenter
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Depth pipeline regressions: alpha noise, hole seed, cache, motion. */
class DepthPipelineTest {

    @Test
    fun `alpha noise floor is subtracted and strong alpha stays strong`() {
        assertEquals(0, OrmbgSegmenter.sanitizedAlpha(0f))
        assertEquals(0, OrmbgSegmenter.sanitizedAlpha(12f / 255f))
        assertEquals(255, OrmbgSegmenter.sanitizedAlpha(1f))
        // Sky wisps around 25/255 must not become strong subject.
        assertTrue(OrmbgSegmenter.sanitizedAlpha(25f / 255f) <= 64)
        assertTrue(OrmbgSegmenter.sanitizedAlpha(200f / 255f) > 64)
    }

    @Test
    fun `dilate mask matches the naive window maximum`() {
        val width = 17
        val height = 13
        val radius = 5
        val alpha = ByteArray(width * height)
        alpha[3 * width + 4] = 255.toByte()
        alpha[10 * width + 14] = 40
        val horizontal = ByteArray(alpha.size)
        val out = ByteArray(alpha.size)
        MiGanInpainter.dilateMask(alpha, horizontal, out, width, height, radius)
        for (y in 0 until height) {
            for (x in 0 until width) {
                var expected = 0
                for (dy in -radius..radius) {
                    for (dx in -radius..radius) {
                        val sx = (x + dx).coerceIn(0, width - 1)
                        val sy = (y + dy).coerceIn(0, height - 1)
                        expected = maxOf(
                            expected, alpha[sy * width + sx].toInt() and 0xFF,
                        )
                    }
                }
                assertEquals(
                    "at $x,$y", expected, out[y * width + x].toInt() and 0xFF,
                )
            }
        }
    }

    @Test
    fun `hole cover guard rejects only above sixty five percent`() {
        assertEquals(0f, MiGanInpainter.holeCover(ByteArray(0)), 0f)
        assertEquals(0.5f, MiGanInpainter.holeCover(byteArrayOf(1, 0)), 0f)
        assertFalse(MiGanInpainter.holeTooLarge(0.65f))
        assertTrue(MiGanInpainter.holeTooLarge(0.6501f))
        assertTrue(MiGanInpainter.holeTooLarge(1f))
    }

    @Test
    fun `motion needs models or a cutout only for the photo source`() {
        // Cover: no models needed.
        assertTrue(glassStageMotionEnabled(true, false, false, false))
        // Photo without models still moves as a single-plane gyro window.
        assertTrue(glassStageMotionEnabled(true, true, false, false))
        // Photo with models, or with a cached cutout: allowed.
        assertTrue(glassStageMotionEnabled(true, true, true, false))
        assertTrue(glassStageMotionEnabled(true, true, false, true))
        // Preference off always wins.
        assertFalse(glassStageMotionEnabled(false, false, true, true))
    }

    @Test
    fun `cache prune keeps newest sets and drops stale temp files`() {
        val dir = Files.createTempDirectory("glass-stage-cache").toFile()
        try {
            fun entry(name: String, modified: Long): File =
                File(dir, name).apply {
                    writeText("x")
                    setLastModified(modified)
                }
            entry("oldkey-v10-person.png", 1_000)
            entry("oldkey-v10-bounds.txt", 1_000)
            entry("midkey-v11-person.png", 2_000)
            entry("midkey-v11-bounds.txt", 2_000)
            entry("newkey-v12-person.png", 3_000)
            entry("newkey-v12-bounds.txt", 3_000)
            entry("newkey-v12-person.png.tmp", 3_000)
            entry("stray.txt", 3_000)
            pruneGlassStageCache(dir, keepKey = "newkey", maxSets = 2)
            val names = dir.list()?.sorted().orEmpty()
            assertEquals(
                listOf(
                    "midkey-v11-bounds.txt", "midkey-v11-person.png",
                    "newkey-v12-bounds.txt", "newkey-v12-person.png",
                ),
                names,
            )
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `fallback notice shows once per photo`() {
        assertTrue(shouldShowGlassStageFallbackNotice("photo", null, null))
        assertFalse(shouldShowGlassStageFallbackNotice("photo", "photo", null))
        assertFalse(shouldShowGlassStageFallbackNotice("photo", null, "photo"))
        assertTrue(shouldShowGlassStageFallbackNotice("other", "photo", "photo"))
        assertFalse(shouldShowGlassStageFallbackNotice(null, null, null))
    }

    @Test
    fun `atomic write replaces the final file and leaves no temp`() {
        val dir = Files.createTempDirectory("glass-stage-atomic").toFile()
        try {
            val file = File(dir, "photo.jpg")
            file.writeText("old")
            writeFileAtomically(file) { it.write("new".toByteArray()) }
            assertEquals("new", file.readText())
            assertFalse(File(dir, "photo.jpg.tmp").exists())
        } finally {
            dir.deleteRecursively()
        }
    }
}
