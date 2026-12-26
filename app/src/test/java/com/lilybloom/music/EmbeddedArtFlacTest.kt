package com.lilybloom.music

import com.lilybloom.music.data.remote.EmbeddedArt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** FLAC embedded-art extraction. */
class EmbeddedArtFlacTest : EmbeddedArtTestBase() {

    private fun flacBlock(type: Int, payload: ByteArray, last: Boolean): ByteArray {
        val head = ((if (last) 0x80 else 0) or type).toByte()
        val len = payload.size
        return byteArrayOf(head, (len ushr 16).toByte(), (len ushr 8).toByte(), len.toByte()) + payload
    }

    private fun flacPicturePayload(mime: String, art: ByteArray): ByteArray =
        u32be(3) + u32be(mime.length) + mime.toByteArray() + u32be(0) +
            ByteArray(16) + u32be(art.size) + art

    @Test
    fun `flac picture extracts`() {
        val file = "fLaC".toByteArray() +
            flacBlock(0, ByteArray(34), last = false) +
            flacBlock(6, flacPicturePayload("image/png", png), last = true) +
            ByteArray(64)
        val pic = EmbeddedArt.extract(MemReader(file))
        assertEquals("image/png", pic?.mime)
        assertTrue(pic?.bytes?.contentEquals(png) == true)
    }

    @Test
    fun `flac without picture returns null`() {
        val file = "fLaC".toByteArray() + flacBlock(0, ByteArray(34), last = true) + ByteArray(64)
        assertNull(EmbeddedArt.extract(MemReader(file)))
    }

    @Test
    fun `flac absurd picture size returns null without allocating`() {
        val evil = u32be(3) + u32be(3) + "jpg".toByteArray() + u32be(0) + ByteArray(16) +
            u32be(Int.MAX_VALUE) + byteArrayOf(1, 2, 3)
        val file = "fLaC".toByteArray() + flacBlock(6, evil, last = true)
        assertNull(EmbeddedArt.extract(MemReader(file)))
    }
}
