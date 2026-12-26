package com.lilybloom.music.playback.audio.bitperfect

import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Bit-perfect sink fakes and the playback/write lifecycle. */
@androidx.annotation.OptIn(UnstableApi::class)
class BitPerfectAudioSinkTest : BitPerfectAudioSinkTestBase() {

    /** A DAC that plays only when the test says so, holding [capacityFrames]. */
    internal class FakeTransport(
        override val sampleRate: Int,
        override val channelCount: Int,
        override val outputBits: Int,
        override val validBits: Int = outputBits,
        private val capacityFrames: Int = 8192,
        override val driver: BitPerfectDriver = BitPerfectDriver.ANDROID_MIXER,
    ) : BitPerfectTransport {
        override val deviceName = "Fake DAC"
        override val bufferSizeFrames = capacityFrames.toLong()
        val frameBytes = channelCount * outputBits / 8
        val bytes = java.io.ByteArrayOutputStream()
        var written = 0L
        var played = 0L
        var playing = false
        var stopped = false
        var released = false
        var failOnWrite = false

        /** Accept this many bytes, then fail in the same call. */
        var acceptBytesThenFail = -1

        override fun write(buffer: ByteBuffer): Int {
            if (failOnWrite) throw BitPerfectTransportException("route_changed")
            if (acceptBytesThenFail >= 0) {
                val count = minOf(acceptBytesThenFail, buffer.remaining()) / frameBytes * frameBytes
                repeat(count) { bytes.write(buffer.get().toInt()) }
                written += count / frameBytes
                acceptBytesThenFail = -1
                throw BitPerfectTransportException("route_changed")
            }
            val room = ((capacityFrames - (written - played)) * frameBytes).toInt()
            val count = minOf(room, buffer.remaining()) / frameBytes * frameBytes
            repeat(count) { bytes.write(buffer.get().toInt()) }
            written += count / frameBytes
            return count
        }

        override fun play() { playing = true }
        override fun pause() { playing = false }
        override fun flush() { written = 0; played = 0; bytes.reset() }
        override fun stop() { stopped = true }
        override fun playedFrames() = played
        override fun release() { released = true }

        fun advance(frames: Long) {
            played = minOf(written, played + frames)
        }
    }

    internal class FakeOutputs : BitPerfectOutputs {
        val opened = mutableListOf<FakeTransport>()
        val statuses = mutableListOf<BitPerfectOutput.Status>()
        var available = true
        var failOpen = false
        var failures = 0

        /** A DAC that stops here, as one on a capped USB-C dongle does. */
        var dacRate: Int? = null
        var dacBits: Int? = null
        var dacValidBits: Int? = null
        var driver = BitPerfectDriver.ANDROID_MIXER
        var releases = 0

        override fun canOpen(sampleRate: Int, channels: Int, sourceBits: Int, requester: Any) = available

        override fun open(sampleRate: Int, channels: Int, sourceBits: Int, requester: Any): BitPerfectTransport {
            if (failOpen) throw BitPerfectTransportException("unsupported")
            val bits = dacBits ?: maxOf(sourceBits, 24)
            return FakeTransport(
                sampleRate = dacRate ?: sampleRate,
                channelCount = channels,
                outputBits = bits,
                validBits = dacValidBits ?: bits,
                driver = driver,
            ).also(opened::add)
        }

        override fun release(requester: Any) { releases++ }
        override fun markFailed(sampleRate: Int, channels: Int, sourceBits: Int, reason: String) { failures++ }
        override fun publish(status: BitPerfectOutput.Status) { statuses += status }
        override fun publishIdle() = Unit
        var pendingNormal = false
        override fun normalOutputPending() = pendingNormal
    }

    internal class FakeIdleScheduler : IdleReleaseScheduler {
        var scheduledDelayMs = -1L
        var cancelled = false
        private var task: (() -> Unit)? = null

        override fun schedule(delayMs: Long, task: () -> Unit): () -> Unit {
            scheduledDelayMs = delayMs
            this.task = task
            return { cancelled = true }
        }

        fun fire() {
            task?.invoke()
        }
    }

    @Test
    fun opensAtTheFirstBufferAndWritesSamplesUnchanged() {
        val outputs = FakeOutputs()
        val sink = BitPerfectAudioSink(outputs)
        sink.configure(config(format()))
        assertTrue("nothing opens before audio arrives", outputs.opened.isEmpty())

        sink.play()
        assertTrue(sink.handleBuffer(pcm16(4), 1_000_000, 1))
        val transport = outputs.opened.single()
        assertTrue(transport.playing)
        val out = ByteBuffer.wrap(transport.bytes.toByteArray()).order(ByteOrder.LITTLE_ENDIAN)
        repeat(8) { index ->
            val sample = (out.get().toInt() and 255) or ((out.get().toInt() and 255) shl 8) or (out.get().toInt() shl 16)
            assertEquals(index shl 8, sample)
        }
        assertTrue(outputs.statuses.last().active)
        assertTrue(outputs.statuses.last().exact)
    }

    @Test
    fun positionFollowsFramesTheDeviceActuallyPlayed() {
        val outputs = FakeOutputs()
        val sink = BitPerfectAudioSink(outputs)
        sink.configure(config(format(rate = 48000)))
        sink.play()
        assertEquals(AudioSink.CURRENT_POSITION_NOT_SET, sink.getCurrentPositionUs(false))
        sink.handleBuffer(pcm16(4800), 2_000_000, 1)
        assertEquals(2_000_000, sink.getCurrentPositionUs(false))
        outputs.opened.single().advance(2400)
        assertEquals(2_050_000, sink.getCurrentPositionUs(false))
    }

    @Test
    fun sameFormatContinuesGaplesslyOnOneTransport() {
        val outputs = FakeOutputs()
        val sink = BitPerfectAudioSink(outputs)
        sink.play()
        sink.configure(config(format()))
        assertTrue(sink.handleBuffer(pcm16(441), 0, 1))
        sink.configure(config(format().buildUpon().setId("next").build()))
        assertTrue(sink.handleBuffer(pcm16(441), 10_000, 1))
        assertEquals(1, outputs.opened.size)
        assertFalse(outputs.opened.single().stopped)
    }

    @Test
    fun formatChangeDrainsTheOldStreamBeforeReopening() {
        val outputs = FakeOutputs()
        val sink = BitPerfectAudioSink(outputs)
        sink.play()
        sink.configure(config(format(rate = 44100)))
        assertTrue(sink.handleBuffer(pcm16(441), 0, 1))
        val first = outputs.opened.single()

        sink.configure(config(format(rate = 96000)))
        val next = pcm16(960)
        assertFalse("must wait for the 44.1 kHz tail", sink.handleBuffer(next, 10_000, 1))
        assertTrue(first.stopped)
        assertEquals(1, outputs.opened.size)

        first.advance(441)
        assertTrue(sink.handleBuffer(next, 10_000, 1))
        assertTrue(first.released)
        assertEquals(96000, outputs.opened.last().sampleRate)
        assertEquals(10_000, sink.getCurrentPositionUs(false))
    }

    @Test
    fun endsOnlyOnceTheDeviceHasPlayedEverything() {
        val outputs = FakeOutputs()
        val sink = BitPerfectAudioSink(outputs)
        sink.play()
        sink.configure(config(format()))
        sink.handleBuffer(pcm16(100), 0, 1)
        sink.playToEndOfStream()
        val transport = outputs.opened.single()
        assertTrue(transport.stopped)
        assertFalse(sink.isEnded())
        assertTrue(sink.hasPendingData())
        transport.advance(100)
        assertTrue(sink.isEnded())
    }

    @Test
    fun backpressureKeepsTheRemainderForTheNextCall() {
        val outputs = FakeOutputs()
        val sink = BitPerfectAudioSink(outputs)
        sink.play()
        sink.configure(config(format()))
        val big = pcm16(20_000)
        assertFalse(sink.handleBuffer(big, 0, 1))
        val transport = outputs.opened.single()
        assertEquals(8192, transport.written)
        transport.advance(8192)
        while (!sink.handleBuffer(big, 0, 1)) transport.advance(8192)
        assertEquals(20_000L, transport.written)
        assertFalse(big.hasRemaining())
    }

    @Test
    fun flushKeepsTheDeviceOpenAndRestartsTheClock() {
        val outputs = FakeOutputs()
        val sink = BitPerfectAudioSink(outputs)
        sink.play()
        sink.configure(config(format()))
        sink.handleBuffer(pcm16(441), 0, 1)
        sink.flush()
        assertEquals(AudioSink.CURRENT_POSITION_NOT_SET, sink.getCurrentPositionUs(false))
        sink.handleBuffer(pcm16(441), 30_000_000, 1)
        assertEquals(1, outputs.opened.size)
        assertEquals(30_000_000, sink.getCurrentPositionUs(false))
    }
}
