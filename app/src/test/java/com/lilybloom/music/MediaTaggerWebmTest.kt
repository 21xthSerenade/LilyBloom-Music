package com.lilybloom.music

import com.lilybloom.music.download.FlacTagger
import com.lilybloom.music.download.Mp4Tagger
import com.lilybloom.music.download.WebmTagger
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** WebM tagging: raw bytes of a file a user will actually try to play. */
class MediaTaggerWebmTest : MediaTaggerTestBase() {

    private val ebmlHeaderId = byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte())
    private val segmentId = byteArrayOf(0x18, 0x53.toByte(), 0x80.toByte(), 0x67)

    /** A one-byte-vint EBML header (4 bytes of dummy payload) followed by a `Segment` of. */

    private fun buildFakeWebm(segmentBody: ByteArray, segmentSize: ByteArray): ByteArray {
        val header = ebmlHeaderId + byteArrayOf(0x84.toByte()) + ByteArray(4)
        return header + segmentId + segmentSize + segmentBody
    }

    @Test
    fun `webm tagging appends after an unknown-size segment untouched`() {
        val unknownSize = byteArrayOf(0x01) + ByteArray(7) { 0xFF.toByte() }
        val segmentBody = ByteArray(10) { (it + 1).toByte() }
        val original = buildFakeWebm(segmentBody, unknownSize)

        val cover = byteArrayOf(3, 1, 4, 1, 5)
        val tagged = WebmTagger.tag(original, "T", "A", "Al", null, cover, "image/jpeg")

        assertNotSame(original, tagged)
        assertArrayEquals(original, tagged.copyOfRange(0, original.size))
        assertTrue(tagged.indexOfBytes("TITLE".toByteArray(Charsets.US_ASCII)) >= 0)
        assertTrue(tagged.indexOfBytes("ARTIST".toByteArray(Charsets.US_ASCII)) >= 0)
        assertTrue(tagged.indexOfBytes("ALBUM".toByteArray(Charsets.US_ASCII)) >= 0)
        assertTrue(tagged.indexOfBytes("Cover (front)".toByteArray(Charsets.UTF_8)) >= 0)
        assertTrue(tagged.indexOfBytes(cover) >= 0)
    }

    @Test
    fun `webm tagging widens a definite segment size in place`() {
        val segmentBody = ByteArray(20) { it.toByte() }
        val declaredSize = segmentBody.size.toLong()
        val sizeField = byteArrayOf(
            (0x40 or ((declaredSize ushr 8).toInt() and 0x3F)).toByte(),
            (declaredSize and 0xFF).toByte(),
        )
        val original = buildFakeWebm(segmentBody, sizeField)

        val tagged = WebmTagger.tag(original, "T", "", null, null, null, "image/jpeg")

        assertNotSame(original, tagged)
        val sizeFieldOffset = ebmlHeaderId.size + 1 + 4 + segmentId.size
        assertArrayEquals(original.copyOfRange(0, sizeFieldOffset), tagged.copyOfRange(0, sizeFieldOffset))
        assertArrayEquals(
            original.copyOfRange(sizeFieldOffset + 2, original.size),
            tagged.copyOfRange(sizeFieldOffset + 2, sizeFieldOffset + 2 + segmentBody.size),
        )

        val b0 = tagged[sizeFieldOffset].toInt() and 0xFF
        val b1 = tagged[sizeFieldOffset + 1].toInt() and 0xFF
        val decoded = ((b0 and 0x3F) shl 8) or b1
        val newBodyLength = tagged.size - (sizeFieldOffset + 2)
        assertEquals(newBodyLength.toLong(), decoded.toLong())
    }

    @Test
    fun `webm tagging is a no-op without a recognisable ebml header`() {
        val bytes = ByteArray(20) { it.toByte() }
        val tagged = WebmTagger.tag(bytes, "Title", "Artist", null, null, null, "image/jpeg")
        assertSame(bytes, tagged)
    }

    /** As for MP4: lyrics alone have to be reason enough to append a `Tags` element. */

    @Test
    fun `webm tagging writes lyrics into a LYRICS simpletag on their own`() {
        val unknownSize = byteArrayOf(0x01) + ByteArray(7) { 0xFF.toByte() }
        val original = buildFakeWebm(ByteArray(10) { (it + 1).toByte() }, unknownSize)

        val tagged = WebmTagger.tag(original, "", "", null, LRC, null, "image/jpeg")

        assertNotSame(original, tagged)
        assertArrayEquals(original, tagged.copyOfRange(0, original.size))
        assertTrue(tagged.indexOfBytes("LYRICS".toByteArray(Charsets.US_ASCII)) >= 0)
        assertTrue(tagged.indexOfBytes(LRC.toByteArray(Charsets.UTF_8)) >= 0)
    }
}
