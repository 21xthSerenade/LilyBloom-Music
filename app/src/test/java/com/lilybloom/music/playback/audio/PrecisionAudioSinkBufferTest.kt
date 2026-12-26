package com.lilybloom.music.playback.audio

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Buffer conversion, backpressure, and lifecycle forwarding. */
@androidx.annotation.OptIn(UnstableApi::class)
class PrecisionAudioSinkBufferTest : PrecisionAudioSinkTestBase() {

    @Test
    fun `handleBuffer converts PCM16 to Float32 and passes to delegate`() {
        val fakeDelegate = FakeAudioSink()
        val sink = createSink(fakeDelegate, enableFloatOutput = true)

        val format = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setPcmEncoding(C.ENCODING_PCM_16BIT)
            .setChannelCount(2)
            .setSampleRate(48000)
            .build()
        sink.configure(AudioSink.AudioSinkConfig.Builder(format).build())

        val frameCount = 128
        val inputBuffer = ByteBuffer.allocateDirect(frameCount * 2 * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until frameCount) {
            // Half scale = 16384 (approx 0.5f)
            inputBuffer.putShort(16384.toShort())
            inputBuffer.putShort((-16384).toShort())
        }
        inputBuffer.flip()

        val handled = sink.handleBuffer(inputBuffer, 123456L, 1)
        assertTrue(handled)
        assertFalse(inputBuffer.hasRemaining())

        val delegateBuffer = fakeDelegate.lastHandledBuffer
        assertNotNull(delegateBuffer)
        assertEquals(123456L, fakeDelegate.lastPresentationTimeUs)
        assertEquals(1, fakeDelegate.lastEncodedAccessUnitCount)

        assertEquals(frameCount * 2 * 4, delegateBuffer!!.limit())
        delegateBuffer.position(0)
        val leftSample = delegateBuffer.getFloat()
        val rightSample = delegateBuffer.getFloat()
        assertEquals(0.5f, leftSample, 0.01f)
        assertEquals(-0.5f, rightSample, 0.01f)
    }

    @Test
    fun `handleBuffer converts PCM16 in to Float32 DSP to PCM16 out when float disabled`() {
        val fakeDelegate = FakeAudioSink()
        val sink = createSink(fakeDelegate, enableFloatOutput = false)

        val format = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setPcmEncoding(C.ENCODING_PCM_16BIT)
            .setChannelCount(2)
            .setSampleRate(44100)
            .build()
        sink.configure(AudioSink.AudioSinkConfig.Builder(format).build())

        val frameCount = 128
        val inputBuffer = ByteBuffer.allocateDirect(frameCount * 2 * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until frameCount) {
            inputBuffer.putShort(16384.toShort())
            inputBuffer.putShort((-16384).toShort())
        }
        inputBuffer.flip()

        val handled = sink.handleBuffer(inputBuffer, 555L, 1)
        assertTrue(handled)
        assertFalse(inputBuffer.hasRemaining())

        val delegateBuffer = fakeDelegate.lastHandledBuffer
        assertNotNull(delegateBuffer)
        assertEquals(frameCount * 2 * 2, delegateBuffer!!.limit())
        delegateBuffer.position(0)
        val leftSample = delegateBuffer.getShort()
        val rightSample = delegateBuffer.getShort()
        assertEquals(16384, leftSample.toInt())
        assertEquals(-16384, rightSample.toInt())
    }

    @Test
    fun `handleBuffer converts PCM24 in to Float32 DSP to PCM16 out`() {
        val fakeDelegate = FakeAudioSink()
        val sink = createSink(fakeDelegate, enableFloatOutput = false)

        val format = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setPcmEncoding(C.ENCODING_PCM_24BIT)
            .setChannelCount(2)
            .setSampleRate(96000)
            .build()
        sink.configure(AudioSink.AudioSinkConfig.Builder(format).build())

        val frameCount = 64
        val inputBuffer = ByteBuffer.allocateDirect(frameCount * 2 * 3).order(ByteOrder.LITTLE_ENDIAN)
        // 4194304 = 0x00400000 -> approx 0.5f in 24-bit
        for (i in 0 until frameCount) {
            // Left: +0.5f
            inputBuffer.put(0x00.toByte())
            inputBuffer.put(0x00.toByte())
            inputBuffer.put(0x40.toByte())
            // Right: -0.5f (-4194304 = 0xFFC00000)
            inputBuffer.put(0x00.toByte())
            inputBuffer.put(0x00.toByte())
            inputBuffer.put(0xC0.toByte())
        }
        inputBuffer.flip()

        val handled = sink.handleBuffer(inputBuffer, 100L, 1)
        assertTrue(handled)
        assertFalse(inputBuffer.hasRemaining())

        val delegateBuffer = fakeDelegate.lastHandledBuffer
        assertNotNull(delegateBuffer)
        // PCM16 output size: 64 * 2 * 2 = 256 bytes
        assertEquals(frameCount * 2 * 2, delegateBuffer!!.limit())
        delegateBuffer.position(0)
        val leftSample = delegateBuffer.getShort()
        val rightSample = delegateBuffer.getShort()
        assertTrue(kotlin.math.abs(leftSample.toInt() - 16384) <= 1)
        assertTrue(kotlin.math.abs(rightSample.toInt() + 16384) <= 1)
    }

    @Test
    fun `handleBuffer converts PCM32 in to Float32 DSP to PCM16 out`() {
        val fakeDelegate = FakeAudioSink()
        val sink = createSink(fakeDelegate, enableFloatOutput = false)

        val format = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setPcmEncoding(C.ENCODING_PCM_32BIT)
            .setChannelCount(2)
            .setSampleRate(48000)
            .build()
        sink.configure(AudioSink.AudioSinkConfig.Builder(format).build())

        val frameCount = 64
        val inputBuffer = ByteBuffer.allocateDirect(frameCount * 2 * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until frameCount) {
            inputBuffer.putInt(1073741824)
            inputBuffer.putInt(-1073741824)
        }
        inputBuffer.flip()

        val handled = sink.handleBuffer(inputBuffer, 200L, 1)
        assertTrue(handled)

        val delegateBuffer = fakeDelegate.lastHandledBuffer
        assertNotNull(delegateBuffer)
        assertEquals(frameCount * 2 * 2, delegateBuffer!!.limit())
        delegateBuffer.position(0)
        val leftSample = delegateBuffer.getShort()
        val rightSample = delegateBuffer.getShort()
        assertTrue(kotlin.math.abs(leftSample.toInt() - 16384) <= 1)
        assertTrue(kotlin.math.abs(rightSample.toInt() + 16384) <= 1)
    }

    @Test
    fun `handleBuffer converts Float32 in to Float32 DSP to PCM16 out`() {
        val fakeDelegate = FakeAudioSink()
        val sink = createSink(fakeDelegate, enableFloatOutput = false)

        val format = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setPcmEncoding(C.ENCODING_PCM_FLOAT)
            .setChannelCount(2)
            .setSampleRate(48000)
            .build()
        sink.configure(AudioSink.AudioSinkConfig.Builder(format).build())

        val frameCount = 64
        val inputBuffer = ByteBuffer.allocateDirect(frameCount * 2 * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until frameCount) {
            inputBuffer.putFloat(0.5f)
            inputBuffer.putFloat(-0.5f)
        }
        inputBuffer.flip()

        val handled = sink.handleBuffer(inputBuffer, 300L, 1)
        assertTrue(handled)

        val delegateBuffer = fakeDelegate.lastHandledBuffer
        assertNotNull(delegateBuffer)
        assertEquals(frameCount * 2 * 2, delegateBuffer!!.limit())
        delegateBuffer.position(0)
        val leftSample = delegateBuffer.getShort()
        val rightSample = delegateBuffer.getShort()
        assertTrue(kotlin.math.abs(leftSample.toInt() - 16384) <= 1)
        assertTrue(kotlin.math.abs(rightSample.toInt() + 16384) <= 1)
    }

    @Test
    fun `handleBuffer respects backpressure and reuses identical buffer instance with Float32 output`() {
        val fakeDelegate = FakeAudioSink()
        fakeDelegate.bytesToConsumePerCall = 256

        val sink = createSink(fakeDelegate, enableFloatOutput = true)
        val format = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setPcmEncoding(C.ENCODING_PCM_16BIT)
            .setChannelCount(2)
            .setSampleRate(44100)
            .build()
        sink.configure(AudioSink.AudioSinkConfig.Builder(format).build())

        val frameCount = 128
        val inputBuffer = ByteBuffer.allocateDirect(frameCount * 2 * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until frameCount * 2) {
            inputBuffer.putShort(8000.toShort())
        }
        inputBuffer.flip()

        val result1 = sink.handleBuffer(inputBuffer, 1000L, 1)
        assertFalse("Must return false when delegate has backpressure", result1)
        val firstBufferRef = fakeDelegate.lastHandledBuffer
        assertNotNull(firstBufferRef)
        assertEquals(256, firstBufferRef!!.position())
        assertEquals(1024, firstBufferRef.limit())

        // Pass 2: Now allow delegate to consume everything
        fakeDelegate.bytesToConsumePerCall = Int.MAX_VALUE
        val result2 = sink.handleBuffer(inputBuffer, 1000L, 1)
        assertTrue("Must return true once delegate fully consumes", result2)
        val secondBufferRef = fakeDelegate.lastHandledBuffer

        assertSame("Must reuse exact same ByteBuffer instance across backpressure ticks", firstBufferRef, secondBufferRef)
        assertEquals(1024, secondBufferRef!!.position())
    }

    @Test
    fun `handleBuffer respects backpressure and reuses identical buffer instance with PCM16 output`() {
        val fakeDelegate = FakeAudioSink()
        fakeDelegate.bytesToConsumePerCall = 100

        val sink = createSink(fakeDelegate, enableFloatOutput = false)
        val format = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setPcmEncoding(C.ENCODING_PCM_16BIT)
            .setChannelCount(2)
            .setSampleRate(44100)
            .build()
        sink.configure(AudioSink.AudioSinkConfig.Builder(format).build())

        val frameCount = 128
        val inputBuffer = ByteBuffer.allocateDirect(frameCount * 2 * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until frameCount * 2) {
            inputBuffer.putShort(4000.toShort())
        }
        inputBuffer.flip()

        val result1 = sink.handleBuffer(inputBuffer, 2000L, 1)
        assertFalse("Must return false when delegate has backpressure", result1)
        val firstBufferRef = fakeDelegate.lastHandledBuffer
        assertNotNull(firstBufferRef)
        assertEquals(100, firstBufferRef!!.position())
        assertEquals(512, firstBufferRef.limit())

        // Pass 2: Allow delegate to consume remainder
        fakeDelegate.bytesToConsumePerCall = Int.MAX_VALUE
        val result2 = sink.handleBuffer(inputBuffer, 2000L, 1)
        assertTrue("Must return true once delegate fully consumes", result2)
        val secondBufferRef = fakeDelegate.lastHandledBuffer

        assertSame("Must reuse exact same ByteBuffer instance across backpressure ticks", firstBufferRef, secondBufferRef)
        assertEquals(512, secondBufferRef!!.position())
    }

    @Test
    fun `handleBuffer in fallback mode forwards untouched to delegate`() {
        val fakeDelegate = FakeAudioSink()
        val sink = createSink(fakeDelegate, enableFloatOutput = false)

        // Non-raw audio format -> fallback mode
        val format = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_AAC)
            .setChannelCount(2)
            .setSampleRate(44100)
            .build()
        sink.configure(AudioSink.AudioSinkConfig.Builder(format).build())

        val inputBuffer = ByteBuffer.allocateDirect(64).order(ByteOrder.LITTLE_ENDIAN)
        inputBuffer.putInt(0x12345678)
        inputBuffer.flip()

        val handled = sink.handleBuffer(inputBuffer, 5000L, 0)
        assertTrue(handled)
        assertSame("Fallback mode forwards inputBuffer directly without copy", inputBuffer, fakeDelegate.lastHandledBuffer)
    }

    @Test
    fun `flush and reset clear state and propagate to delegate`() {
        val fakeDelegate = FakeAudioSink()
        val sink = createSink(fakeDelegate, enableFloatOutput = true)

        val format = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setPcmEncoding(C.ENCODING_PCM_16BIT)
            .setChannelCount(2)
            .setSampleRate(44100)
            .build()
        sink.configure(AudioSink.AudioSinkConfig.Builder(format).build())

        // Flush
        sink.flush()
        assertTrue(fakeDelegate.flushed)
        assertTrue(sink.isPrecisionActive)

        // Reset
        sink.reset()
        assertEquals(1, fakeDelegate.resetCount)
        assertFalse(sink.isPrecisionActive)
        assertNull(sink.inputPcmEncoding)
        assertNull(sink.targetOutputEncoding)
        assertNull(sink.activeFormat)
    }

    @Test
    fun `handleDiscontinuity forwards to delegate without resetting precision state`() {
        val fakeDelegate = FakeAudioSink()
        val sink = createSink(fakeDelegate, enableFloatOutput = true)

        val format = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setPcmEncoding(C.ENCODING_PCM_16BIT)
            .setChannelCount(2)
            .setSampleRate(44100)
            .build()
        sink.configure(AudioSink.AudioSinkConfig.Builder(format).build())

        sink.handleDiscontinuity()
        assertTrue(fakeDelegate.discontinuityHandled)
        assertTrue(sink.isPrecisionActive)
    }
}
