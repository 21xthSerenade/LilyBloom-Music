package com.lilybloom.music

import com.lilybloom.music.data.remote.EmbeddedArt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ogg Vorbis/Opus embedded-art extraction. */
class EmbeddedArtOggTest : EmbeddedArtTestBase() {

    private fun oggPage(body: ByteArray, serial: Int = 1, seq: Int = 0, continued: Boolean = false): ByteArray {
        val segs = ArrayList<Byte>()
        var rest = body.size
        while (rest >= 255) {
            segs.add(255.toByte())
            rest -= 255
        }
        segs.add(rest.toByte())
        val type = if (continued) 0x01 else 0x00
        var head = "OggS".toByteArray() + byteArrayOf(0, type.toByte()) +
            ByteArray(8) + u32be(serial) + u32be(seq) + u32be(0) + byteArrayOf(segs.size.toByte())
        head += segs.toByteArray()
        return head + body
    }

    private fun u32le(v: Int): ByteArray = byteArrayOf(
        v.toByte(), (v ushr 8).toByte(), (v ushr 16).toByte(), (v ushr 24).toByte(),
    )

    private fun vorbisCommentPacket(opus: Boolean, artB64: String): ByteArray {
        val field = "METADATA_BLOCK_PICTURE=$artB64".toByteArray()
        val vendor = "X".toByteArray()
        var packet = if (opus) {
            "OpusTags".toByteArray()
        } else {
            byteArrayOf(3) + "vorbis".toByteArray()
        }
        packet += u32le(vendor.size) + vendor + u32le(1) + u32le(field.size) + field
        return packet
    }

    private fun oggFile(opus: Boolean, artB64: String?): ByteArray {
        val ident = if (opus) {
            "OpusHead".toByteArray() + ByteArray(11)
        } else {
            byteArrayOf(1) + "vorbis".toByteArray() + ByteArray(23)
        }
        var out = oggPage(ident, seq = 0)
        if (artB64 != null) {
            out += oggPage(vorbisCommentPacket(opus, artB64), seq = 1)
        }
        return out + oggPage(ByteArray(100), seq = 2, continued = false)
    }

    private fun b64FlacPicture(mime: String, art: ByteArray): String =
        java.util.Base64.getEncoder().encodeToString(flacPicturePayload(mime, art))

    @Test
    fun `vorbis comment picture extracts`() {
        val file = oggFile(opus = false, artB64 = b64FlacPicture("image/jpeg", jpeg))
        val pic = EmbeddedArt.extract(MemReader(file))
        assertEquals("image/jpeg", pic?.mime)
        assertTrue(pic?.bytes?.contentEquals(jpeg) == true)
    }

    @Test
    fun `opus tags picture extracts`() {
        val file = oggFile(opus = true, artB64 = b64FlacPicture("image/png", png))
        val pic = EmbeddedArt.extract(MemReader(file))
        assertEquals("image/png", pic?.mime)
        assertTrue(pic?.bytes?.contentEquals(png) == true)
    }

    @Test
    fun `ogg without picture returns null`() {
        assertNull(EmbeddedArt.extract(MemReader(oggFile(opus = false, artB64 = null))))
    }
}
