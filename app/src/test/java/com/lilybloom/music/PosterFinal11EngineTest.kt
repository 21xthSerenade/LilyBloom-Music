package com.lilybloom.music

import com.lilybloom.music.ui.poster.PosterCardEffect
import com.lilybloom.music.ui.poster.PosterCardStyle
import com.lilybloom.music.ui.poster.PosterCardTransform
import com.lilybloom.music.ui.poster.PosterDesign
import com.lilybloom.music.ui.poster.applyCardLookToAll
import com.lilybloom.music.ui.poster.applyCardLookToCards
import com.lilybloom.music.ui.poster.clearCardLookOverrides
import com.lilybloom.music.ui.poster.featheredAlpha
import com.lilybloom.music.ui.poster.motionPhotoXmp
import com.lilybloom.music.ui.poster.resolvedEffect
import com.lilybloom.music.ui.poster.resolvedStyle
import com.lilybloom.music.ui.poster.wrapMotionPhoto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The final11 poster engine's pure halves: the motion photo container
 * bytes, bulk style and effect apply with per-card overrides preserved,
 * and the subject blend feather. Drawing itself is the renderer's, on
 * the same clock for preview and every export.
 */
class PosterFinal11EngineTest {

    private fun fakeJpeg(): ByteArray = byteArrayOf(
        0xFF.toByte(), 0xD8.toByte(), // start of image
        0xFF.toByte(), 0xE0.toByte(), 0x00, 0x10, // JFIF APP0 header start
        0x4A, 0x46, 0x49, 0x46, 0x00,
        0x11, 0x22, 0x33,
        0xFF.toByte(), 0xD9.toByte(), // end of image
    )

    private fun fakeMp4(): ByteArray =
        byteArrayOf(0x00, 0x00, 0x00, 0x18) + "ftypmp42".toByteArray() +
            ByteArray(64) { it.toByte() }

    @Test
    fun motionPhoto_wrapsJpegXmpAndMp4InSpecOrder() {
        val jpeg = fakeJpeg()
        val mp4 = fakeMp4()
        val wrapped = wrapMotionPhoto(jpeg, mp4, presentationTimestampUs = 0L)

        // Start of image, then the APP1 XMP segment immediately after.
        assertEquals(0xFF.toByte(), wrapped[0])
        assertEquals(0xD8.toByte(), wrapped[1])
        assertEquals(0xFF.toByte(), wrapped[2])
        assertEquals(0xE1.toByte(), wrapped[3])
        val segmentLength = ((wrapped[4].toInt() and 0xFF) shl 8) or
            (wrapped[5].toInt() and 0xFF)
        val identifier = "http://ns.adobe.com/xap/1.0/\u0000"
        assertEquals(
            identifier,
            String(wrapped, 6, identifier.length, Charsets.US_ASCII),
        )
        val xmp = String(
            wrapped, 6 + identifier.length,
            segmentLength - 2 - identifier.length, Charsets.UTF_8,
        )
        assertTrue(xmp.contains("GCamera:MotionPhoto=\"1\""))
        assertTrue(xmp.contains("GCamera:MotionPhotoVersion=\"1\""))
        assertTrue(xmp.contains("GCamera:MotionPhotoPresentationTimestampUs=\"0\""))
        assertTrue(xmp.contains("Item:Mime=\"image/jpeg\""))
        assertTrue(xmp.contains("Item:Semantic=\"Primary\""))
        assertTrue(xmp.contains("Item:Mime=\"video/mp4\""))
        assertTrue(xmp.contains("Item:Semantic=\"MotionPhoto\""))
        assertTrue(xmp.contains("Item:Length=\"${mp4.size}\""))

        // The original JPEG follows the segment whole, end marker
        // included, and the MP4 sits directly behind it to end of file.
        val jpegStart = 2 + 2 + segmentLength
        assertTrue(wrapped.copyOfRange(jpegStart, jpegStart + jpeg.size - 2)
            .contentEquals(jpeg.copyOfRange(2, jpeg.size)))
        val mp4Start = wrapped.size - mp4.size
        assertEquals(0xFF.toByte(), wrapped[mp4Start - 2])
        assertEquals(0xD9.toByte(), wrapped[mp4Start - 1])
        assertTrue(wrapped.copyOfRange(mp4Start, wrapped.size).contentEquals(mp4))
    }

    @Test
    fun motionPhoto_dropsBytesTrailingTheJpegEnd() {
        val jpeg = fakeJpeg() + byteArrayOf(0x01, 0x02, 0x03)
        val mp4 = fakeMp4()
        val wrapped = wrapMotionPhoto(jpeg, mp4, presentationTimestampUs = 500_000L)
        val xmp = motionPhotoXmp(mp4.size.toLong(), 500_000L)
        assertTrue(xmp.contains("MotionPhotoPresentationTimestampUs=\"500000\""))
        // No trailing junk between the still and the video.
        val mp4Start = wrapped.size - mp4.size
        assertEquals(0xD9.toByte(), wrapped[mp4Start - 1])
    }

    @Test
    fun bulkApplyToAll_preservesPerCardOverrides() {
        val design = PosterDesign(
            cardStyle = PosterCardStyle.PLAYER,
            cardEffect = PosterCardEffect.NONE,
        )
        val transforms = mapOf(
            "a" to PosterCardTransform(
                style = PosterCardStyle.OUTLINE,
                effect = PosterCardEffect.RIM,
                frontOfPhoto = true,
            ),
            "b" to PosterCardTransform(offsetX = 0.2f),
        )
        val next = applyCardLookToAll(
            design, PosterCardStyle.GLASS, PosterCardEffect.BUBBLES, 0.9f, 1.5f,
        )
        // The shared look moved; the override card kept its own, and the
        // following card picked the new look up.
        assertEquals(PosterCardStyle.OUTLINE, transforms.getValue("a").resolvedStyle(next))
        assertEquals(PosterCardEffect.RIM, transforms.getValue("a").resolvedEffect(next))
        assertEquals(PosterCardStyle.GLASS, transforms.getValue("b").resolvedStyle(next))
        assertEquals(PosterCardEffect.BUBBLES, transforms.getValue("b").resolvedEffect(next))
    }

    @Test
    fun bulkApplyToSelected_writesOnlySelectedAndKeepsPlacement() {
        val transforms = mapOf(
            "a" to PosterCardTransform(offsetX = 0.3f, tilt3d = 20f, frontOfPhoto = true),
            "b" to PosterCardTransform(style = PosterCardStyle.SOLID),
        )
        val next = applyCardLookToCards(
            transforms, listOf("a", "c"),
            PosterCardStyle.MINIMAL, PosterCardEffect.HOLOGRAM, 0.5f, 2f,
        )
        val a = next.getValue("a")
        assertEquals(PosterCardStyle.MINIMAL, a.style)
        assertEquals(PosterCardEffect.HOLOGRAM, a.effect)
        assertEquals(0.3f, a.offsetX)
        assertEquals(20f, a.tilt3d)
        assertEquals(true, a.frontOfPhoto)
        // A selected card with no transform yet gains one; the
        // unselected card is untouched.
        assertEquals(PosterCardStyle.MINIMAL, next.getValue("c").style)
        assertEquals(transforms.getValue("b"), next.getValue("b"))
    }

    @Test
    fun clearOverrides_returnsCardToSharedLook() {
        val transforms = mapOf(
            "a" to PosterCardTransform(
                offsetY = -0.1f,
                style = PosterCardStyle.OUTLINE,
                effect = PosterCardEffect.MATTE,
                effectIntensity = 0.4f,
                effectSpeed = 0.5f,
            ),
        )
        val next = clearCardLookOverrides(transforms, listOf("a")).getValue("a")
        assertEquals(null, next.style)
        assertEquals(null, next.effect)
        assertEquals(-0.1f, next.offsetY)
        val design = PosterDesign(cardStyle = PosterCardStyle.GLASS)
        assertEquals(PosterCardStyle.GLASS, next.resolvedStyle(design))
    }

    @Test
    fun subjectBlendDefaultsOffAndFeatherKeepsInterior() {
        assertEquals(false, PosterDesign().subjectBlend)
        // Deep inside the subject the alpha is untouched; at the edge
        // it fades; outside stays outside.
        assertEquals(255, featheredAlpha(255, 255, 1f))
        assertTrue(featheredAlpha(255, 128, 1f) in 1..200)
        assertEquals(0, featheredAlpha(0, 128, 1f))
        assertTrue(featheredAlpha(255, 128, 1f) < featheredAlpha(255, 128, 0.2f))
    }
}
