package com.lilybloom.music.refactor

import com.lilybloom.music.playback.cachedContainerOf
import com.lilybloom.music.playback.queueStartIndex
import com.lilybloom.music.playback.shouldReadDuration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Characterization of pure playback helpers whose files moved in lane B. */
class LaneBPlaybackPureTest {

    @Test
    fun queueStartIndexClampsUnlessShuffled() {
        assertEquals(0, queueStartIndex(requestedIndex = 3, itemCount = 5, shuffled = true))
        assertEquals(3, queueStartIndex(requestedIndex = 3, itemCount = 5, shuffled = false))
        assertEquals(4, queueStartIndex(requestedIndex = 9, itemCount = 5, shuffled = false))
        assertEquals(0, queueStartIndex(requestedIndex = -2, itemCount = 5, shuffled = false))
    }

    @Test
    fun shouldReadDurationUntilSettledThenEveryTenthTick() {
        assertTrue(shouldReadDuration(tick = 1, durationMs = 0L, settledForSong = true))
        assertTrue(shouldReadDuration(tick = 1, durationMs = 1_000L, settledForSong = false))
        assertTrue(shouldReadDuration(tick = 10, durationMs = 1_000L, settledForSong = true))
        assertFalse(shouldReadDuration(tick = 11, durationMs = 1_000L, settledForSong = true))
    }

    @Test
    fun cachedContainerOfReadsMagicBytes() {
        fun head(vararg bytes: Int): ByteArray {
            val out = ByteArray(12)
            bytes.forEachIndexed { index, value -> out[index] = value.toByte() }
            return out
        }
        assertEquals("webm" to "audio/webm", cachedContainerOf(head(0x1A, 0x45, 0xDF, 0xA3)))
        assertEquals("flac" to "audio/flac", cachedContainerOf("fLaC".toByteArray() + ByteArray(8)))
        val mp4 = ByteArray(12)
        "ftyp".toByteArray().copyInto(mp4, destinationOffset = 4)
        assertEquals("m4a" to "audio/mp4", cachedContainerOf(mp4))
        assertNull(cachedContainerOf(ByteArray(12)))
        assertNull(cachedContainerOf(byteArrayOf(0x1A, 0x45)))
    }
}
