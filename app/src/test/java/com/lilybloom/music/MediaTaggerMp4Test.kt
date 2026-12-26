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

/** MP4 tagging: raw bytes of a file a user will actually try to play. */
class MediaTaggerMp4Test : MediaTaggerTestBase() {

    private fun buildFakeMp4(mdatPayload: ByteArray): Triple<ByteArray, Int, Int> {
        val ftyp = box("ftyp", ByteArray(8))

        fun moovWithStcoOffset(offset: Int): ByteArray {
            val stcoPayload = ByteArray(12)
            stcoPayload[7] = 1
            u32(offset).copyInto(stcoPayload, 8)
            val stco = box("stco", stcoPayload)
            val stbl = box("stbl", stco)
            val minf = box("minf", stbl)
            val mdia = box("mdia", minf)
            val trak = box("trak", mdia)
            return box("moov", trak)
        }

        val moovPlaceholder = moovWithStcoOffset(0)
        val mdatPayloadOffset = ftyp.size + moovPlaceholder.size + 8
        val moov = moovWithStcoOffset(mdatPayloadOffset)
        check(moov.size == moovPlaceholder.size)

        val mdat = box("mdat", mdatPayload)
        return Triple(ftyp + moov + mdat, mdatPayloadOffset, ftyp.size)
    }

    @Test
    fun `mp4 tagging preserves mdat bytes and repoints stco at their new offset`() {
        val mdatPayload = ByteArray(24) { (it + 1).toByte() }
        val (original, mdatPayloadOffset, _) = buildFakeMp4(mdatPayload)
        val cover = byteArrayOf(9, 8, 7, 6, 5)

        val tagged = Mp4Tagger.tag(original, "My Title", "My Artist", "My Album", null, cover, coverIsPng = false)

        assertNotSame(original, tagged)
        val delta = tagged.size - original.size
        assertTrue("tagging should grow the file", delta > 0)

        val newOffset = mdatPayloadOffset + delta
        assertArrayEquals(mdatPayload, tagged.copyOfRange(newOffset, newOffset + mdatPayload.size))

        val stcoTypePos = tagged.indexOfBytes("stco".toByteArray(Charsets.US_ASCII))
        assertTrue(stcoTypePos >= 0)
        val entryOffsetPos = stcoTypePos + 4 + 4 + 4
        assertEquals(newOffset.toLong(), readU32(tagged, entryOffsetPos))

        assertTrue(tagged.indexOfBytes("My Title".toByteArray(Charsets.UTF_8)) >= 0)
        assertTrue(tagged.indexOfBytes("My Artist".toByteArray(Charsets.UTF_8)) >= 0)
        assertTrue(tagged.indexOfBytes("My Album".toByteArray(Charsets.UTF_8)) >= 0)
        assertTrue(tagged.indexOfBytes(cover) >= 0)
    }

    @Test
    fun `mp4 tagging is a no-op without a moov box`() {
        val bytes = box("ftyp", ByteArray(8)) + box("mdat", ByteArray(16))
        val tagged = Mp4Tagger.tag(bytes, "Title", "Artist", null, null, null, false)
        assertSame(bytes, tagged)
    }

    @Test
    fun `mp4 tagging is a no-op with nothing worth writing`() {
        val (original, _, _) = buildFakeMp4(ByteArray(4))
        val tagged = Mp4Tagger.tag(original, "", "", null, null, null, false)
        assertSame(original, tagged)
    }

    /** Lyrics on their own have to be enough to trigger a rewrite. */

    @Test
    fun `mp4 tagging writes lyrics into a lyr atom on their own`() {
        val (original, _, _) = buildFakeMp4(ByteArray(4))

        val tagged = Mp4Tagger.tag(original, "", "", null, LRC, null, false)

        assertNotSame(original, tagged)
        assertTrue(tagged.indexOfBytes("©lyr".toByteArray(Charsets.ISO_8859_1)) >= 0)
        assertTrue(tagged.indexOfBytes(LRC.toByteArray(Charsets.UTF_8)) >= 0)
    }
}
