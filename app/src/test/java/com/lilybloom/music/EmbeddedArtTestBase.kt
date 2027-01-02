package com.lilybloom.music

import com.lilybloom.music.data.remote.EmbeddedArt

/** Shared reader/byte fixtures for the per-container embedded-art tests split out of EmbeddedArtTest. */
abstract class EmbeddedArtTestBase {

    internal class MemReader(val bytes: ByteArray) : EmbeddedArt.Reader {
        override val size: Long get() = bytes.size.toLong()
        override fun read(offset: Long, length: Int): ByteArray {
            if (offset < 0 || offset >= bytes.size || length <= 0) return ByteArray(0)
            val end = minOf(offset + length, bytes.size.toLong()).toInt()
            return bytes.copyOfRange(offset.toInt(), end)
        }
    }

    internal val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3, 4)
    internal val png = byteArrayOf(0x89.toByte(), 0x50.toByte(), 0x4E.toByte(), 0x47.toByte(), 5, 6, 7, 8)

    internal fun u32be(v: Int): ByteArray = byteArrayOf(
        (v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte(),
    )

    internal fun syncsafe(v: Int): ByteArray = byteArrayOf(
        ((v ushr 21) and 0x7F).toByte(), ((v ushr 14) and 0x7F).toByte(),
        ((v ushr 7) and 0x7F).toByte(), (v and 0x7F).toByte(),
    )

    internal fun flacPicturePayload(mime: String, art: ByteArray): ByteArray =
        u32be(3) + u32be(mime.length) + mime.toByteArray() + u32be(0) +
            ByteArray(16) + u32be(art.size) + art

    internal fun box(type: String, vararg payloads: ByteArray): ByteArray {
        val body = payloads.fold(byteArrayOf()) { acc, b -> acc + b }
        return u32be(8 + body.size) + type.toByteArray() + body
    }
}
