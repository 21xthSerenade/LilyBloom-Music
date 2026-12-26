package com.lilybloom.music.playback.audio

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import com.lilybloom.music.playback.EqualizerProcessor
import com.lilybloom.music.playback.SpatialAudioProcessor
import com.lilybloom.music.playback.TransitionFilterProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Format-support reporting, DSP execution, and output-encoding preference. */
@androidx.annotation.OptIn(UnstableApi::class)
class PrecisionAudioSinkSupportTest : PrecisionAudioSinkTestBase() {

    @Test
    fun `getFormatSupport reports SINK_FORMAT_SUPPORTED_DIRECTLY for all linear PCM encodings with float output enabled`() {
        val fakeDelegate = FakeAudioSink()
        fakeDelegate.formatSupportReturn = AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY
        val sink = createSink(fakeDelegate, enableFloatOutput = true)

        val floatFormat = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setPcmEncoding(C.ENCODING_PCM_FLOAT)
            .setChannelCount(2)
            .setSampleRate(48000)
            .build()
        assertEquals(AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY, sink.getFormatSupport(floatFormat))

        val pcm16Format = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setPcmEncoding(C.ENCODING_PCM_16BIT)
            .setChannelCount(2)
            .setSampleRate(48000)
            .build()
        assertEquals(AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY, sink.getFormatSupport(pcm16Format))

        val pcm24Format = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setPcmEncoding(C.ENCODING_PCM_24BIT)
            .setChannelCount(2)
            .setSampleRate(96000)
            .build()
        assertEquals(AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY, sink.getFormatSupport(pcm24Format))

        val pcm32Format = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setPcmEncoding(C.ENCODING_PCM_32BIT)
            .setChannelCount(2)
            .setSampleRate(192000)
            .build()
        assertEquals(AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY, sink.getFormatSupport(pcm32Format))
    }

    /** With float output off, every *integer* PCM input is still consumed natively. */
    @Test
    fun `getFormatSupport with float output disabled reports integer PCM directly and float as transcoding`() {
        val fakeDelegate = FakeAudioSink()
        fakeDelegate.formatSupportReturn = AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY
        val sink = createSink(fakeDelegate, enableFloatOutput = false)

        val floatFormat = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setPcmEncoding(C.ENCODING_PCM_FLOAT)
            .setChannelCount(2)
            .setSampleRate(96000)
            .build()
        assertEquals(
            AudioSink.SINK_FORMAT_SUPPORTED_WITH_TRANSCODING,
            sink.getFormatSupport(floatFormat),
        )

        val pcm16Format = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setPcmEncoding(C.ENCODING_PCM_16BIT)
            .setChannelCount(2)
            .setSampleRate(44100)
            .build()
        assertEquals(AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY, sink.getFormatSupport(pcm16Format))

        val pcm24Format = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setPcmEncoding(C.ENCODING_PCM_24BIT)
            .setChannelCount(2)
            .setSampleRate(96000)
            .build()
        assertEquals(AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY, sink.getFormatSupport(pcm24Format))

        val pcm32Format = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setPcmEncoding(C.ENCODING_PCM_32BIT)
            .setChannelCount(2)
            .setSampleRate(192000)
            .build()
        assertEquals(AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY, sink.getFormatSupport(pcm32Format))
    }

    @Test
    fun `supportsFormat returns true when precision path can transcode to supported output`() {
        val fakeDelegate = FakeAudioSink()
        // Delegate only supports PCM16
        fakeDelegate.supportsFormatPredicate = { format ->
            format.pcmEncoding == C.ENCODING_PCM_16BIT
        }
        val sink = createSink(fakeDelegate, enableFloatOutput = false)

        val pcm24Format = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setPcmEncoding(C.ENCODING_PCM_24BIT)
            .setChannelCount(2)
            .setSampleRate(96000)
            .build()

        assertTrue("Precision path must report format supported when delegate accepts PCM16 output", sink.supportsFormat(pcm24Format))

        val floatFormat = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setPcmEncoding(C.ENCODING_PCM_FLOAT)
            .setChannelCount(2)
            .setSampleRate(96000)
            .build()

        assertTrue("Precision path must report float supported when delegate accepts PCM16 output", sink.supportsFormat(floatFormat))
    }

    @Test
    fun `large input buffer processed in chunks`() {
        val fakeDelegate = FakeAudioSink()
        val sink = createSink(fakeDelegate, enableFloatOutput = true)

        val format = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setPcmEncoding(C.ENCODING_PCM_16BIT)
            .setChannelCount(2)
            .setSampleRate(44100)
            .build()
        sink.configure(AudioSink.AudioSinkConfig.Builder(format).build())

        // 8192 frames > DEFAULT_CAPACITY_FRAMES (4096)
        val totalFrames = 8192
        val inputBuffer = ByteBuffer.allocateDirect(totalFrames * 2 * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until totalFrames * 2) {
            inputBuffer.putShort(1000.toShort())
        }
        inputBuffer.flip()

        val handled = sink.handleBuffer(inputBuffer, 0L, 1)
        assertTrue(handled)
        assertFalse(inputBuffer.hasRemaining())
        // Should have called delegate twice (4096 + 4096)
        assertEquals(2, fakeDelegate.handleBufferCallCount)
    }

    @Test
    fun `handleBuffer executes DspChain modifying samples before passing to delegate`() {
        val fakeDelegate = FakeAudioSink()
        val eq = EqualizerProcessor()
        val dspChain = DspChain(equalizer = eq)
        val sink = createSink(fakeDelegate, enableFloatOutput = true, dspChain = dspChain)

        val format = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setPcmEncoding(C.ENCODING_PCM_FLOAT)
            .setChannelCount(2)
            .setSampleRate(48000)
            .build()
        sink.configure(AudioSink.AudioSinkConfig.Builder(format).build())

        // Set high preamp (+6 dB ~= 2x gain)
        eq.setTuning(enabled = true, com.lilybloom.music.playback.EqCurve(FloatArray(10), FloatArray(10), 6.0f), balance = 0f)

        val frameCount = 2048
        val inputBuffer = ByteBuffer.allocateDirect(frameCount * 2 * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until frameCount * 2) {
            inputBuffer.putFloat(0.25f)
        }
        inputBuffer.flip()

        sink.handleBuffer(inputBuffer, 0L, 1)

        val delegateBuffer = fakeDelegate.lastHandledBuffer
        assertNotNull(delegateBuffer)
        delegateBuffer!!.position((frameCount - 1) * 2 * 4)
        val leftSample = delegateBuffer.getFloat()
        val rightSample = delegateBuffer.getFloat()
        // With +6dB preamp (~1.995x), 0.25f becomes ~0.50f
        assertEquals(0.5f, leftSample, 0.05f)
        assertEquals(0.5f, rightSample, 0.05f)
    }

    @Test
    fun `handleBuffer executes DspChain modifying samples with PCM16 output`() {
        val fakeDelegate = FakeAudioSink()
        val eq = EqualizerProcessor()
        val dspChain = DspChain(equalizer = eq)
        val sink = createSink(fakeDelegate, enableFloatOutput = false, dspChain = dspChain)

        val format = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setPcmEncoding(C.ENCODING_PCM_16BIT)
            .setChannelCount(2)
            .setSampleRate(48000)
            .build()
        sink.configure(AudioSink.AudioSinkConfig.Builder(format).build())

        // Set high preamp (+6 dB ~= 2x gain)
        eq.setTuning(enabled = true, com.lilybloom.music.playback.EqCurve(FloatArray(10), FloatArray(10), 6.0f), balance = 0f)

        val frameCount = 2048
        val inputBuffer = ByteBuffer.allocateDirect(frameCount * 2 * 2).order(ByteOrder.LITTLE_ENDIAN)
        // 8192 = 0.25f in PCM16
        for (i in 0 until frameCount * 2) {
            inputBuffer.putShort(8192.toShort())
        }
        inputBuffer.flip()

        sink.handleBuffer(inputBuffer, 0L, 1)

        val delegateBuffer = fakeDelegate.lastHandledBuffer
        assertNotNull(delegateBuffer)
        delegateBuffer!!.position((frameCount - 1) * 2 * 2)
        val leftSample = delegateBuffer.getShort()
        val rightSample = delegateBuffer.getShort()
        assertEquals(16384f, leftSample.toFloat(), 1500f)
        assertEquals(16384f, rightSample.toFloat(), 1500f)
    }

    @Test
    fun `playToEndOfStream, isEnded, and hasPendingData reflect pending buffer state`() {
        val fakeDelegate = FakeAudioSink()
        fakeDelegate.bytesToConsumePerCall = 100

        val sink = createSink(fakeDelegate, enableFloatOutput = true)
        val format = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setPcmEncoding(C.ENCODING_PCM_FLOAT)
            .setChannelCount(2)
            .setSampleRate(48000)
            .build()
        sink.configure(AudioSink.AudioSinkConfig.Builder(format).build())

        val inputBuffer = ByteBuffer.allocateDirect(1000).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until 250) inputBuffer.putFloat(0.1f)
        inputBuffer.flip()

        sink.handleBuffer(inputBuffer, 0L, 1)

        // Delegate only took 100 bytes, so 900 remain
        assertTrue("Sink must report pending data when output buffer has remaining bytes", sink.hasPendingData())
        assertFalse("Sink cannot report ended when output buffer has remaining bytes", sink.isEnded())

        // Drain remainder
        fakeDelegate.bytesToConsumePerCall = Int.MAX_VALUE
        sink.playToEndOfStream()
        assertTrue(fakeDelegate.playedToEndOfStream)
    }

    @Test
    fun `trailing incomplete frame bytes are dropped without hanging`() {
        val fakeDelegate = FakeAudioSink()
        val sink = createSink(fakeDelegate, enableFloatOutput = true)

        val format = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setPcmEncoding(C.ENCODING_PCM_16BIT)
            .setChannelCount(2)
            .setSampleRate(44100)
            .build()
        sink.configure(AudioSink.AudioSinkConfig.Builder(format).build())

        val inputBuffer = ByteBuffer.allocateDirect(6).order(ByteOrder.LITTLE_ENDIAN)
        inputBuffer.putShort(100)
        inputBuffer.putShort(200)
        inputBuffer.put(0x12)
        inputBuffer.put(0x34)
        inputBuffer.flip()

        val handled = sink.handleBuffer(inputBuffer, 0L, 1)
        assertTrue(handled)
        assertFalse("Trailing incomplete frame bytes must be consumed so buffer finishes", inputBuffer.hasRemaining())
    }

    /** A 24-bit preference is read as "more than 16 bits, please" and answered with float. */
    @Test
    fun `a 24-bit preference is honoured as float, since Media3 has no 24-bit track`() {
        val fakeDelegate = FakeAudioSink()
        val sink = PrecisionAudioSink(
            delegate = fakeDelegate,
            dspChain = DspChain(spatial = SpatialAudioProcessor(), equalizer = EqualizerProcessor(), transition = TransitionFilterProcessor()),
            enableFloatOutput = true,
            preferredOutputEncodingProvider = { PcmEncoding.PCM_24BIT_PACKED },
        )

        val inputFormat = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setPcmEncoding(C.ENCODING_PCM_FLOAT)
            .setChannelCount(2)
            .setSampleRate(96000)
            .build()
        sink.configure(AudioSink.AudioSinkConfig.Builder(inputFormat).build())

        assertTrue(sink.isPrecisionActive)
        assertEquals(PcmEncoding.PCM_FLOAT, sink.inputPcmEncoding)
        assertEquals(PcmEncoding.PCM_FLOAT, sink.targetOutputEncoding)
        assertEquals(C.ENCODING_PCM_FLOAT, fakeDelegate.configuredConfig?.format?.pcmEncoding)
    }

    /** ...and falls back to 16-bit, not 24-bit, when the route has no float track. */
    @Test
    fun `a 24-bit preference falls back to 16-bit without a float track`() {
        val fakeDelegate = FakeAudioSink().apply {
            formatSupportReturn = AudioSink.SINK_FORMAT_SUPPORTED_WITH_TRANSCODING
        }
        val sink = PrecisionAudioSink(
            delegate = fakeDelegate,
            dspChain = DspChain(spatial = SpatialAudioProcessor(), equalizer = EqualizerProcessor(), transition = TransitionFilterProcessor()),
            enableFloatOutput = true,
            preferredOutputEncodingProvider = { PcmEncoding.PCM_24BIT_PACKED },
        )

        val inputFormat = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setPcmEncoding(C.ENCODING_PCM_24BIT)
            .setChannelCount(2)
            .setSampleRate(96000)
            .build()
        sink.configure(AudioSink.AudioSinkConfig.Builder(inputFormat).build())

        assertEquals(PcmEncoding.PCM_16BIT, sink.targetOutputEncoding)
        assertEquals(C.ENCODING_PCM_16BIT, fakeDelegate.configuredConfig?.format?.pcmEncoding)
    }

    @Test
    fun `preferredOutputEncodingProvider directs target encoding to 16-bit PCM on phone speaker`() {
        val fakeDelegate = FakeAudioSink()
        val sink = PrecisionAudioSink(
            delegate = fakeDelegate,
            dspChain = DspChain(spatial = SpatialAudioProcessor(), equalizer = EqualizerProcessor(), transition = TransitionFilterProcessor()),
            enableFloatOutput = true,
            preferredOutputEncodingProvider = { format -> PcmEncoding.PCM_16BIT },
        )

        val inputFormat = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setPcmEncoding(C.ENCODING_PCM_FLOAT)
            .setChannelCount(2)
            .setSampleRate(96000)
            .build()
        sink.configure(AudioSink.AudioSinkConfig.Builder(inputFormat).build())

        assertTrue(sink.isPrecisionActive)
        assertEquals(PcmEncoding.PCM_FLOAT, sink.inputPcmEncoding)
        assertEquals(PcmEncoding.PCM_16BIT, sink.targetOutputEncoding)
        assertEquals(C.ENCODING_PCM_16BIT, fakeDelegate.configuredConfig?.format?.pcmEncoding)
    }
}
