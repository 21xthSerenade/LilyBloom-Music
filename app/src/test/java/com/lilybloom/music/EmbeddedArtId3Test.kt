package com.lilybloom.music

import com.lilybloom.music.data.remote.EmbeddedArt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** ID3 embedded-art extraction. */
class EmbeddedArtId3Test : EmbeddedArtTestBase() {

    private fun id3File(version: Int, vararg frames: ByteArray, unsync: Boolean = false): ByteArray {
        val tag = frames.fold(byteArrayOf()) { acc, b -> acc + b }
        val flags = if (unsync) 0x80 else 0x00
        return "ID3".toByteArray() + byteArrayOf(version.toByte(), 0, flags.toByte()) +
            syncsafe(tag.size) + tag
    }

    private fun apicFrame(payload: ByteArray, v24: Boolean): ByteArray {
        val size = if (v24) syncsafe(payload.size) else u32be(payload.size)
        return "APIC".toByteArray() + size + byteArrayOf(0, 0) + payload
    }

    private fun apicPayload(mime: String, art: ByteArray): ByteArray =
        byteArrayOf(0) + "$mime\u0000".toByteArray() + byteArrayOf(3) + "d\u0000".toByteArray() + art

    @Test
    fun `id3v23 apic extracts`() {
        val file = id3File(3, apicFrame(apicPayload("image/jpeg", jpeg), v24 = false)) + ByteArray(100)
        val pic = EmbeddedArt.extract(MemReader(file))
        assertEquals("image/jpeg", pic?.mime)
        assertTrue(pic?.bytes?.contentEquals(jpeg) == true)
    }

    @Test
    fun `id3v24 apic extracts`() {
        val file = id3File(4, apicFrame(apicPayload("image/png", png), v24 = true)) + ByteArray(100)
        val pic = EmbeddedArt.extract(MemReader(file))
        assertEquals("image/png", pic?.mime)
        assertTrue(pic?.bytes?.contentEquals(png) == true)
    }

    @Test
    fun `id3v22 pic extracts`() {
        val payload = byteArrayOf(0) + "JPG".toByteArray() + byteArrayOf(0, 0) + jpeg
        val frame = "PIC".toByteArray() + byteArrayOf(0, 0, payload.size.toByte()) + payload
        val file = id3File(2, frame) + ByteArray(100)
        val pic = EmbeddedArt.extract(MemReader(file))
        assertEquals("image/jpeg", pic?.mime)
        assertTrue(pic?.bytes?.contentEquals(jpeg) == true)
    }

    @Test
    fun `id3 unsynchronised payload still extracts`() {
        val stored = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0x00.toByte(), 0xE0.toByte(), 9)
        val decoded = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 9)
        val file = id3File(3, apicFrame(apicPayload("image/jpeg", stored), v24 = false), unsync = true) +
            ByteArray(100)
        val pic = EmbeddedArt.extract(MemReader(file))
        assertTrue(pic?.bytes?.contentEquals(decoded) == true)
    }

    @Test
    fun `id3 without picture returns null`() {
        val frame = "TIT2".toByteArray() + u32be(5) + byteArrayOf(0, 0) + byteArrayOf(0) + "hi\u0000".toByteArray()
        val file = id3File(3, frame) + ByteArray(100)
        assertNull(EmbeddedArt.extract(MemReader(file)))
    }

    @Test
    fun `garbage and empties return null`() {
        assertNull(EmbeddedArt.extract(MemReader(ByteArray(0))))
        assertNull(EmbeddedArt.extract(MemReader(ByteArray(11))))
        assertNull(EmbeddedArt.extract(MemReader("hello world!".toByteArray())))
    }

    @Test
    fun `mime falls back to sniffed bytes`() {
        val payload = byteArrayOf(0) + "\u0000".toByteArray() + byteArrayOf(3) + "d\u0000".toByteArray() + jpeg
        val file = id3File(3, apicFrame(payload, v24 = false)) + ByteArray(64)
        assertEquals("image/jpeg", EmbeddedArt.extract(MemReader(file))?.mime)
    }
}
