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

/** Format support, DAC conversion/depth reporting, and recoverable open/route failures. */
@androidx.annotation.OptIn(UnstableApi::class)
class BitPerfectFormatSupportTest : BitPerfectAudioSinkTestBase() {

    @Test
    fun lossyPrimedStreamsAreLeftToTheOrdinaryPath() {
        val sink = BitPerfectAudioSink(FakeOutputs())
        assertFalse(sink.canAccept(format(delay = 1105)))
        assertEquals(AudioSink.SINK_FORMAT_UNSUPPORTED, sink.getFormatSupport(format(delay = 1105)))
        assertTrue(sink.canAccept(format()))
    }

    @Test
    fun floatThatIsNotIntegerPcmIsReportedNotExact() {
        val outputs = FakeOutputs()
        val sink = BitPerfectAudioSink(outputs)
        sink.play()
        sink.configure(config(format(encoding = C.ENCODING_PCM_FLOAT)))
        val buffer = ByteBuffer.allocateDirect(8).order(ByteOrder.LITTLE_ENDIAN).putFloat(0.1234567f).putFloat(-0.3f)
        buffer.flip()
        sink.handleBuffer(buffer, 0, 1)
        assertFalse(outputs.statuses.last().exact)
    }

    @Test
    fun trackBeyondTheDacIsConvertedAndNotCalledBitPerfect() {
        val outputs = FakeOutputs().apply { dacRate = 48000; dacBits = 16 }
        val sink = BitPerfectAudioSink(outputs)
        sink.play()
        sink.configure(config(format(rate = 96000, encoding = C.ENCODING_PCM_24BIT)))
        val frames = 9600
        val buffer = ByteBuffer.allocateDirect(frames * 6).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put(ByteArray(frames * 6))
        buffer.flip()
        assertTrue(sink.handleBuffer(buffer, 0, 1))
        sink.playToEndOfStream()

        val transport = outputs.opened.single()
        assertEquals(frames / 2L, transport.written)
        val status = outputs.statuses.last()
        assertTrue(status.dacLimited)
        assertFalse(status.exact)
        assertEquals(48000, status.sampleRateHz)
        assertEquals(16, status.outputBits)
        assertEquals(96000, status.sourceRateHz)
        assertEquals(24, status.sourceBits)

        transport.advance(2400)
        assertEquals(50_000, sink.getCurrentPositionUs(false))
        assertFalse(sink.isEnded())
        transport.advance(2400)
        assertTrue(sink.isEnded())
    }

    @Test
    fun trackTheDacCanTakeIsNotConverted() {
        val outputs = FakeOutputs().apply { dacRate = 44100; dacBits = 24 }
        val sink = BitPerfectAudioSink(outputs)
        sink.play()
        sink.configure(config(format(rate = 44100)))
        sink.handleBuffer(pcm16(4), 0, 1)
        assertFalse(outputs.statuses.last().dacLimited)
        assertTrue(outputs.statuses.last().exact)
    }

    @Test
    fun reportedDepthIsTheDacsValidBitsNotTheContainerWidth() {
        val outputs = FakeOutputs().apply { dacBits = 32; dacValidBits = 24 }
        val sink = BitPerfectAudioSink(outputs)
        sink.play()
        sink.configure(config(format(encoding = C.ENCODING_PCM_24BIT)))
        val frames = 64
        val buffer = ByteBuffer.allocateDirect(frames * 6).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put(ByteArray(frames * 6))
        buffer.flip()
        assertTrue(sink.handleBuffer(buffer, 0, 1))

        val status = outputs.statuses.last()
        assertEquals(24, status.outputBits)
        assertTrue(status.exact)
    }

    @Test
    fun failedOpenIsRecordedAndRaisedAsRecoverable() {
        val outputs = FakeOutputs().apply { failOpen = true }
        val sink = BitPerfectAudioSink(outputs)
        sink.configure(config(format()))
        try {
            sink.handleBuffer(pcm16(10), 0, 1)
            fail("expected an initialization failure")
        } catch (error: AudioSink.InitializationException) {
            assertTrue(error.isRecoverable)
        }
        assertEquals(1, outputs.failures)
    }

    @Test
    fun routeLossSurfacesAsRecoverableWriteError() {
        val outputs = FakeOutputs()
        val sink = BitPerfectAudioSink(outputs)
        sink.play()
        sink.configure(config(format()))
        sink.handleBuffer(pcm16(10), 0, 1)
        outputs.opened.single().failOnWrite = true
        try {
            sink.handleBuffer(pcm16(10), 226, 1)
            fail("expected a write failure")
        } catch (error: AudioSink.WriteException) {
            assertTrue(error.isRecoverable)
        }
    }
}
