package com.lilybloom.music.playback.audio.bitperfect

import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

/** Long-pause and idle device release, seek during pause, and recent-bytes wrap. */
@androidx.annotation.OptIn(UnstableApi::class)
class BitPerfectPauseIdleTest : BitPerfectAudioSinkTestBase() {

    @Test
    fun longPauseReleasesTheDeviceAndResumesAtTheSameFrame() {
        var now = 0L
        val outputs = FakeOutputs().apply { driver = BitPerfectDriver.USB_DIRECT }
        val sink = BitPerfectAudioSink(outputs) { now }
        sink.configure(config(format(rate = 48000)))
        sink.play()
        assertTrue(sink.handleBuffer(pcm16(4800), 0, 1))
        val first = outputs.opened.single()
        first.advance(1200)
        sink.pause()

        now = BitPerfectAudioSink.IDLE_RELEASE_MS - 1
        val more = pcm16(4800, start = 9600)
        assertFalse(sink.handleBuffer(more, 100_000, 1))
        assertFalse(first.released)

        now = BitPerfectAudioSink.IDLE_RELEASE_MS
        assertFalse(sink.handleBuffer(more, 100_000, 1))
        assertTrue(first.released)
        assertEquals(1, outputs.releases)
        assertEquals(1, outputs.opened.size)
        assertTrue(sink.hasPendingData())
        assertFalse(sink.isEnded())

        sink.play()
        assertFalse(sink.handleBuffer(more, 100_000, 1))
        val second = outputs.opened.last()
        assertEquals(2, outputs.opened.size)
        assertTrue(second.playing)
        assertEquals(25_000, sink.getCurrentPositionUs(false))
        val kept = first.bytes.toByteArray().copyOfRange(1200 * first.frameBytes, first.bytes.size())
        assertTrue(kept.contentEquals(second.bytes.toByteArray()))

        second.advance(2400)
        assertTrue(sink.handleBuffer(more, 100_000, 1))
        assertEquals(8192L + 208, second.written)
        assertEquals(75_000, sink.getCurrentPositionUs(false))
        second.advance(6000)
        assertFalse("the resumed tail must not be counted as new frames", sink.hasPendingData())
        sink.playToEndOfStream()
        assertTrue(sink.isEnded())
    }

    @Test
    fun endOfStreamDrainRetriesAsTheTransportPlays() {
        val outputs = FakeOutputs().apply { driver = BitPerfectDriver.USB_DIRECT }
        val sink = BitPerfectAudioSink(outputs) { 0L }
        sink.configure(config(format(rate = 48000)))
        sink.play()

        assertFalse(sink.handleBuffer(pcm16(10_000), 0, 1))
        val transport = outputs.opened.single()
        assertEquals(8192L, transport.written)

        sink.playToEndOfStream()
        assertFalse(sink.isEnded())
        assertFalse(transport.stopped)

        transport.advance(8192)
        assertFalse(sink.isEnded())
        assertTrue("the tail is accepted once the queue has room", transport.stopped)

        transport.advance(1808)
        assertTrue(sink.isEnded())
    }

    @Test
    fun idleReleaseDoesNotWaitForAnotherBuffer() {
        var now = 0L
        val outputs = FakeOutputs().apply { driver = BitPerfectDriver.USB_DIRECT }
        val scheduler = FakeIdleScheduler()
        val sink = BitPerfectAudioSink(outputs, idleScheduler = scheduler, clock = { now })
        sink.configure(config(format(rate = 48000)))
        sink.play()
        assertTrue(sink.handleBuffer(pcm16(4800), 0, 1))
        val transport = outputs.opened.single()
        sink.pause()

        now = BitPerfectAudioSink.IDLE_RELEASE_MS
        scheduler.fire()

        assertTrue("the DAC is handed back without a later buffer", transport.released)
        assertTrue(sink.hasPendingData())
    }

    @Test
    fun playCancelsTheScheduledIdleRelease() {
        val outputs = FakeOutputs().apply { driver = BitPerfectDriver.USB_DIRECT }
        val scheduler = FakeIdleScheduler()
        val sink = BitPerfectAudioSink(outputs, idleScheduler = scheduler, clock = { 0L })
        sink.configure(config(format(rate = 48000)))
        sink.play()
        sink.handleBuffer(pcm16(4800), 0, 1)
        sink.pause()
        assertTrue(scheduler.scheduledDelayMs >= 0)

        sink.play()
        assertTrue(scheduler.cancelled)
    }

    @Test
    fun mixerOutputIsNeverReleasedIdle() {
        var now = 0L
        val outputs = FakeOutputs()
        val sink = BitPerfectAudioSink(outputs) { now }
        sink.configure(config(format()))
        sink.play()
        sink.handleBuffer(pcm16(441), 0, 1)
        sink.pause()
        now = 10 * BitPerfectAudioSink.IDLE_RELEASE_MS
        sink.handleBuffer(pcm16(441), 10_000, 1)
        assertFalse(outputs.opened.single().released)
    }

    @Test
    fun seekDuringALongPauseReopensOnlyAtPlay() {
        var now = 0L
        val outputs = FakeOutputs().apply { driver = BitPerfectDriver.AAUDIO_EXCLUSIVE }
        val sink = BitPerfectAudioSink(outputs) { now }
        sink.configure(config(format()))
        sink.play()
        sink.handleBuffer(pcm16(441), 0, 1)
        sink.pause()
        now = BitPerfectAudioSink.IDLE_RELEASE_MS
        sink.handleBuffer(pcm16(441), 10_000, 1)
        assertTrue(outputs.opened.single().released)

        sink.flush()
        val seeked = pcm16(441)
        assertFalse(sink.handleBuffer(seeked, 60_000_000, 1))
        assertEquals(1, outputs.opened.size)

        sink.play()
        assertTrue(sink.handleBuffer(seeked, 60_000_000, 1))
        assertEquals(2, outputs.opened.size)
        assertEquals(441L, outputs.opened.last().written)
        assertEquals(60_000_000, sink.getCurrentPositionUs(false))
    }

    @Test
    fun recentBytesKeepsTheNewestAcrossTheWrap() {
        val recent = RecentBytes(8)
        val source = ByteBuffer.allocateDirect(12)
        repeat(12) { source.put(it.toByte()) }
        recent.record(source, 0, 5)
        recent.record(source, 5, 7)
        assertEquals(8, recent.size)
        val out = ByteBuffer.allocate(6)
        recent.copyLast(6, out)
        assertTrue(byteArrayOf(6, 7, 8, 9, 10, 11).contentEquals(out.array()))
    }
}
