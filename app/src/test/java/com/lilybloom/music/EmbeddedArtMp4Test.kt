package com.lilybloom.music

import com.lilybloom.music.data.remote.EmbeddedArt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** MP4 embedded-art extraction. */
class EmbeddedArtMp4Test : EmbeddedArtTestBase() {

    @Test
    fun `mp4 covr extracts`() {
        val data = u32be(13) + u32be(0) + jpeg
        val covr = box("covr", box("data", data))
        val ilst = box("ilst", covr)
        val meta = box("meta", byteArrayOf(0, 0, 0, 0) + ilst)
        val moov = box("moov", box("udta", meta))
        val file = box("ftyp", "isom".toByteArray() + u32be(0) + "isom".toByteArray()) + moov +
            ByteArray(64)
        val pic = EmbeddedArt.extract(MemReader(file))
        assertEquals("image/jpeg", pic?.mime)
        assertTrue(pic?.bytes?.contentEquals(jpeg) == true)
    }

    @Test
    fun `mp4 moov at end extracts`() {
        val data = u32be(14) + u32be(0) + png
        val moov = box("moov", box("udta", box("meta", byteArrayOf(0, 0, 0, 0) + box("ilst", box("covr", box("data", data))))))
        val file = box("ftyp", "isom".toByteArray()) + box("mdat", ByteArray(5000)) + moov
        val pic = EmbeddedArt.extract(MemReader(file))
        assertEquals("image/png", pic?.mime)
        assertTrue(pic?.bytes?.contentEquals(png) == true)
    }

    @Test
    fun `mp4 without covr returns null`() {
        val file = box("ftyp", "isom".toByteArray()) + box("moov", box("mvhd", ByteArray(16)))
        assertNull(EmbeddedArt.extract(MemReader(file)))
    }
}
