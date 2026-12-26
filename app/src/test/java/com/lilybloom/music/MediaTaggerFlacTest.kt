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

/** FLAC tagging: raw bytes of a file a user will actually try to play. */
class MediaTaggerFlacTest : MediaTaggerTestBase() {

    private val flacMagic = "fLaC".toByteArray(Charsets.US_ASCII)


    private fun flacBlock(type: Int, payload: ByteArray, last: Boolean = false): ByteArray =
        byteArrayOf(
            (type or if (last) 0x80 else 0).toByte(),
            (payload.size ushr 16).toByte(),
            (payload.size ushr 8).toByte(),
            payload.size.toByte(),
        ) + payload

    /** The metadata chain of [bytes] as (type, payload), and where the audio frames begin. */

    private fun flacChain(bytes: ByteArray): Pair<List<Pair<Int, ByteArray>>, Int> {
        assertArrayEquals(flacMagic, bytes.copyOfRange(0, 4))
        val blocks = mutableListOf<Pair<Int, ByteArray>>()
        var offset = 4
        while (true) {
            val flags = bytes[offset].toInt() and 0xFF
            val length = ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
                ((bytes[offset + 2].toInt() and 0xFF) shl 8) or (bytes[offset + 3].toInt() and 0xFF)
            blocks += (flags and 0x7F) to bytes.copyOfRange(offset + 4, offset + 4 + length)
            offset += 4 + length
            if (flags and 0x80 != 0) return blocks to offset
        }
    }

    private fun le32(value: Int): ByteArray = byteArrayOf(
        value.toByte(),
        (value ushr 8).toByte(),
        (value ushr 16).toByte(),
        (value ushr 24).toByte(),
    )

    private fun readU32Le(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 16) or ((bytes[offset + 3].toInt() and 0xFF) shl 24)

    private fun vorbisComment(vendor: String, fields: List<String>): ByteArray {
        val vendorBytes = vendor.toByteArray(Charsets.UTF_8)
        var out = le32(vendorBytes.size) + vendorBytes + le32(fields.size)
        for (field in fields) {
            val encoded = field.toByteArray(Charsets.UTF_8)
            out += le32(encoded.size) + encoded
        }
        return out
    }

    @Test
    fun `flac tagging keeps the frames, carries other blocks and spends the padding`() {
        val streamInfo = ByteArray(34) { it.toByte() }
        val seekTable = ByteArray(18) { (it + 100).toByte() }
        val frames = ByteArray(64) { (it + 1).toByte() }
        val original = flacMagic +
            flacBlock(TYPE_STREAMINFO, streamInfo) +
            flacBlock(TYPE_SEEKTABLE, seekTable) +
            flacBlock(TYPE_PADDING, ByteArray(200), last = true) +
            frames
        val cover = byteArrayOf(9, 8, 7, 6, 5)

        val tagged = FlacTagger.tag(original, "My Title", "My Artist", "My Album", null, cover, "image/jpeg")

        assertNotSame(original, tagged)
        val (blocks, framesAt) = flacChain(tagged)
        assertEquals(
            listOf(TYPE_STREAMINFO, TYPE_SEEKTABLE, TYPE_VORBIS_COMMENT, TYPE_PICTURE),
            blocks.map { it.first },
        )
        assertArrayEquals(streamInfo, blocks[0].second)
        assertArrayEquals(seekTable, blocks[1].second)
        assertArrayEquals(frames, tagged.copyOfRange(framesAt, tagged.size))

        val comment = blocks[2].second
        val vendorLength = readU32Le(comment, 0)
        assertEquals("LilyBloom Music", String(comment, 4, vendorLength, Charsets.UTF_8))
        var at = 4 + vendorLength
        val count = readU32Le(comment, at)
        at += 4
        assertEquals(3L, count.toLong())
        val fields = buildList {
            repeat(count) {
                val length = readU32Le(comment, at)
                at += 4
                add(String(comment, at, length, Charsets.UTF_8))
                at += length
            }
        }
        assertEquals(listOf("TITLE=My Title", "ARTIST=My Artist", "ALBUM=My Album"), fields)
        assertEquals(comment.size.toLong(), at.toLong())

        val picture = blocks[3].second
        assertEquals(3L, readU32(picture, 0))
        val mimeLength = readU32(picture, 4).toInt()
        assertEquals("image/jpeg", String(picture, 8, mimeLength, Charsets.US_ASCII))
        var pat = 8 + mimeLength
        repeat(5) {
            assertEquals(0L, readU32(picture, pat))
            pat += 4
        }
        assertEquals(cover.size.toLong(), readU32(picture, pat))
        pat += 4
        assertArrayEquals(cover, picture.copyOfRange(pat, picture.size))
    }

    @Test
    fun `flac tagging replaces an existing comment rather than adding a second`() {
        val stale = vorbisComment("Somebody Else", listOf("TITLE=Old Title", "COMMENT=stale"))
        val frames = ByteArray(16) { 7 }
        val original = flacMagic +
            flacBlock(TYPE_STREAMINFO, ByteArray(34)) +
            flacBlock(TYPE_VORBIS_COMMENT, stale, last = true) +
            frames

        val tagged = FlacTagger.tag(original, "New Title", "New Artist", null, null, null, "image/jpeg")

        val (blocks, framesAt) = flacChain(tagged)
        assertEquals(1L, blocks.count { it.first == TYPE_VORBIS_COMMENT }.toLong())
        assertArrayEquals(frames, tagged.copyOfRange(framesAt, tagged.size))
        assertTrue(tagged.indexOfBytes("TITLE=New Title".toByteArray(Charsets.UTF_8)) >= 0)
        assertEquals(-1, tagged.indexOfBytes("Old Title".toByteArray(Charsets.UTF_8)))
        assertEquals(-1, tagged.indexOfBytes("stale".toByteArray(Charsets.UTF_8)))
    }

    /** The streaming rewrite has to produce the same file as the in-memory one. */

    @Test
    fun `flac header plus a stream copy of the frames is the whole tagged file`() {
        val streamInfo = ByteArray(34) { it.toByte() }
        val seekTable = ByteArray(18) { (it + 100).toByte() }
        val frames = ByteArray(4096) { (it * 31).toByte() }
        val original = flacMagic +
            flacBlock(TYPE_STREAMINFO, streamInfo) +
            flacBlock(TYPE_SEEKTABLE, seekTable) +
            flacBlock(TYPE_PADDING, ByteArray(200), last = true) +
            frames
        val cover = ByteArray(512) { (it + 3).toByte() }

        val whole = FlacTagger.tag(original, "T", "A", "Alb", LRC, cover, "image/jpeg")
        val rewrite = requireNotNull(
            FlacTagger.header(original, "T", "A", "Alb", LRC, cover, "image/jpeg"),
        )

        val streamed = rewrite.metadata + original.copyOfRange(rewrite.audioStart, original.size)
        assertArrayEquals(whole, streamed)
        assertArrayEquals(frames, original.copyOfRange(rewrite.audioStart, original.size))
    }

    /** Null means "leave the file alone", which is what tells the caller not to rewrite it. */

    @Test
    fun `flac header refuses a chain that runs past the bytes it was given`() {
        val frames = ByteArray(64) { 7 }
        val original = flacMagic +
            flacBlock(TYPE_STREAMINFO, ByteArray(34)) +
            flacBlock(TYPE_SEEKTABLE, ByteArray(4_000), last = true) +
            frames
        val short = original.copyOfRange(0, 100)
        assertNull(FlacTagger.header(short, "T", "A", null, null, null, "image/jpeg"))
        assertNotNull(FlacTagger.header(original, "T", "A", null, null, null, "image/jpeg"))
    }

    @Test
    fun `flac tagging is a no-op without the fLaC magic`() {
        val bytes = ByteArray(64) { it.toByte() }
        assertSame(bytes, FlacTagger.tag(bytes, "Title", "Artist", null, null, null, "image/jpeg"))
    }

    @Test
    fun `flac tagging is a no-op when a block claims more bytes than the file has`() {
        val original = flacMagic +
            byteArrayOf(TYPE_STREAMINFO.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte()) +
            ByteArray(34)
        assertSame(original, FlacTagger.tag(original, "Title", "Artist", null, null, null, "image/jpeg"))
    }

    @Test
    fun `flac tagging is a no-op with nothing to write`() {
        val original = flacMagic + flacBlock(TYPE_STREAMINFO, ByteArray(34), last = true) + ByteArray(16)
        assertSame(original, FlacTagger.tag(original, "   ", "", null, null, null, "image/jpeg"))
    }

    /** As for the other two: lyrics alone have to produce a `VORBIS_COMMENT`. */

    @Test
    fun `flac tagging writes multi-line lyrics into a LYRICS field on their own`() {
        val frames = ByteArray(16) { 7 }
        val original = flacMagic + flacBlock(TYPE_STREAMINFO, ByteArray(34), last = true) + frames

        val tagged = FlacTagger.tag(original, "", "", null, LRC, null, "image/jpeg")

        assertNotSame(original, tagged)
        val (blocks, framesAt) = flacChain(tagged)
        assertEquals(listOf(TYPE_STREAMINFO, TYPE_VORBIS_COMMENT), blocks.map { it.first })
        assertArrayEquals(frames, tagged.copyOfRange(framesAt, tagged.size))
        assertTrue(tagged.indexOfBytes("LYRICS=$LRC".toByteArray(Charsets.UTF_8)) >= 0)
    }

    private companion object {
        const val TYPE_STREAMINFO = 0
        const val TYPE_PADDING = 1
        const val TYPE_SEEKTABLE = 3
        const val TYPE_VORBIS_COMMENT = 4
        const val TYPE_PICTURE = 6

    }
}
