package com.lilybloom.music

import com.lilybloom.music.ui.poster.GifLzw
import com.lilybloom.music.ui.poster.PosterArrangement
import com.lilybloom.music.ui.poster.PosterCardTransform
import com.lilybloom.music.ui.poster.PosterRatio
import com.lilybloom.music.ui.poster.applyTo
import com.lilybloom.music.ui.poster.isHardwareEncoderName
import com.lilybloom.music.ui.poster.motionPhotoHeader
import com.lilybloom.music.ui.poster.posterFrameRateAttempts
import com.lilybloom.music.ui.poster.slots
import kotlin.math.abs
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The final12 poster engine's pure halves: the layer default, the
 * arrangement presets' 3D star effect, the encoder and frame rate
 * choices, the GIF LZW table and the streamed motion photo header.
 * Drawing and encoding themselves run on the device.
 */
class PosterFinal12EngineTest {

    @Test
    fun cardLayerDefaultsInFrontOfPhoto() {
        // A card the user just picked must never open hidden behind
        // the subject; behind is an explicit layer choice.
        assertTrue(PosterCardTransform().frontOfPhoto)
        for (preset in PosterArrangement.entries) {
            assertTrue(
                "$preset single card layer",
                preset.slots(1).single().frontOfPhoto,
            )
        }
    }

    @Test
    fun everyPresetTurnsCardsIn3d() {
        for (preset in PosterArrangement.entries) {
            for (count in 1..5) {
                val places = preset.slots(count, seed = 7L)
                assertEquals(count, places.size)
                assertTrue(
                    "$preset with $count cards has a 3D turn",
                    places.any { abs(it.tilt3d) >= 8f },
                )
                assertTrue(
                    "$preset turns stay in a sane range",
                    places.all { abs(it.tilt3d) <= 45f },
                )
            }
        }
    }

    @Test
    fun applyingPresetSetsThe3dTurn() {
        val existing = mapOf(
            "a" to PosterCardTransform(tilt3d = 0f),
            "b" to PosterCardTransform(tilt3d = 3f),
        )
        val applied = PosterArrangement.CAROUSEL.applyTo(
            listOf("a", "b"), existing, PosterRatio.STORY,
            anchorX = 0.5f, anchorY = 0.47f,
        )
        // The preset's turn lands even over an earlier flat edit, and
        // the side card turns further than the centre one.
        val places = PosterArrangement.CAROUSEL.slots(2)
        assertEquals(places[0].tilt3d, applied.getValue("a").tilt3d)
        assertEquals(places[1].tilt3d, applied.getValue("b").tilt3d)
        assertTrue(abs(applied.getValue("b").tilt3d) > abs(applied.getValue("a").tilt3d))
    }

    @Test
    fun frameRateAttemptsStepDownOnly() {
        assertEquals(listOf(30, 24), posterFrameRateAttempts(30))
        assertEquals(listOf(120, 90, 60, 30, 24), posterFrameRateAttempts(120))
        assertEquals(listOf(24), posterFrameRateAttempts(24))
    }

    @Test
    fun hardwareEncoderNamesAreRecognised() {
        assertTrue(isHardwareEncoderName("c2.qti.avc.encoder"))
        assertTrue(isHardwareEncoderName("OMX.MTK.VIDEO.ENCODER.AVC"))
        assertTrue(isHardwareEncoderName("c2.exynos.h264.encoder"))
        assertFalse(isHardwareEncoderName("OMX.google.h264.encoder"))
        assertFalse(isHardwareEncoderName("c2.android.avc.encoder"))
    }

    @Test
    fun gifLzwRoundTripsThroughASecondFrame() {
        val random = Random(42)
        val first = ByteArray(540 * 960) { random.nextInt(256).toByte() }
        val second = ByteArray(540 * 960) { (it % 251).toByte() }
        val lzw = GifLzw()
        // The stamped table is reused across frames; the second frame
        // must not see the first frame's dictionary.
        assertTrue(decodeGifLzw(lzw.compress(first)).contentEquals(first))
        assertTrue(decodeGifLzw(lzw.compress(second)).contentEquals(second))
        assertTrue(decodeGifLzw(lzw.compress(first)).contentEquals(first))
    }

    @Test
    fun motionPhotoHeaderDeclaresTheStreamedVideoLength() {
        val jpeg = byteArrayOf(
            0xFF.toByte(), 0xD8.toByte(),
            0xFF.toByte(), 0xE0.toByte(), 0x00, 0x10,
            0x4A, 0x46, 0x49, 0x46, 0x00,
            0xFF.toByte(), 0xD9.toByte(),
            0x01, 0x02,
        )
        val header = motionPhotoHeader(jpeg, videoLength = 123456L, 0L)
        val text = String(header, Charsets.UTF_8)
        assertTrue(text.contains("Item:Length=\"123456\""))
        assertTrue(text.contains("GCamera:MotionPhoto=\"1\""))
        // The still ends at its end marker; trailing bytes are dropped
        // so the MP4 lands directly behind it.
        assertEquals(0xFF.toByte(), header[header.size - 2])
        assertEquals(0xD9.toByte(), header[header.size - 1])
    }

    /** A plain GIF LZW decoder, the mirror of the writer under test. */
    private fun decodeGifLzw(data: ByteArray): ByteArray {
        var bitBuffer = 0
        var bitCount = 0
        var position = 0
        var codeSize = 9
        fun readCode(): Int {
            while (bitCount < codeSize) {
                bitBuffer = bitBuffer or ((data[position++].toInt() and 0xFF) shl bitCount)
                bitCount += 8
            }
            val code = bitBuffer and ((1 shl codeSize) - 1)
            bitBuffer = bitBuffer ushr codeSize
            bitCount -= codeSize
            return code
        }
        val out = mutableListOf<Byte>()
        var table = mutableListOf<ByteArray>()
        fun resetTable() {
            table = MutableList(258) { index ->
                if (index < 256) byteArrayOf(index.toByte()) else ByteArray(0)
            }
            codeSize = 9
        }
        resetTable()
        var previous: ByteArray? = null
        while (true) {
            val code = readCode()
            when {
                code == 256 -> {
                    resetTable()
                    previous = null
                }
                code == 257 -> return out.toByteArray()
                else -> {
                    val entry = if (code < table.size) {
                        table[code]
                    } else {
                        previous!! + previous[0]
                    }
                    entry.forEach { out.add(it) }
                    if (previous != null) {
                        table.add(previous + entry[0])
                        if (table.size >= (1 shl codeSize) && codeSize < 12) codeSize++
                    }
                    previous = entry
                }
            }
        }
    }

    private fun MutableList<Byte>.toByteArray(): ByteArray =
        ByteArray(size) { this[it] }
}
