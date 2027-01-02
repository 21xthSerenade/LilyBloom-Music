package com.lilybloom.music.playback.audio

import androidx.media3.common.AudioAttributes
import androidx.media3.common.AuxEffectInfo
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.audio.AudioSink
import com.lilybloom.music.playback.AudioOutputStatus
import com.lilybloom.music.playback.EqualizerProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

@androidx.annotation.OptIn(UnstableApi::class)
class PrecisionAudioSinkTest : PrecisionAudioSinkTestBase() {

    /** Internal rather than private: the routing sink's handover tests drive the same fake. */
    internal class FakeAudioSink : AudioSink {
        var configuredConfig: AudioSink.AudioSinkConfig? = null
        private var sinkListener: AudioSink.Listener? = null
        var flushed: Boolean = false
        var resetCount: Int = 0
        var discontinuityHandled: Boolean = false
        var playedToEndOfStream: Boolean = false
        var isEndedReturn: Boolean = false
        var hasPendingDataReturn: Boolean = false

        var bytesToConsumePerCall: Int = Int.MAX_VALUE
        var lastHandledBuffer: ByteBuffer? = null

        /** Bytes still unread in the buffer this sink was last handed. */
        var lastHandledRemaining: Int = -1
        var handleBufferCallCount: Int = 0
        var lastPresentationTimeUs: Long = C.TIME_UNSET
        var lastEncodedAccessUnitCount: Int = 0

        var formatSupportReturn: Int = AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY
        var supportsFormatReturn: Boolean = true
        var supportsFormatPredicate: ((Format) -> Boolean)? = null

        /** Per-format support level, for delegates that accept some encodings natively and not. */
        var formatSupportPredicate: ((Format) -> Int)? = null

        override fun setListener(listener: AudioSink.Listener) {
            this.sinkListener = listener
        }

        override fun supportsFormat(format: Format): Boolean {
            return supportsFormatPredicate?.invoke(format) ?: supportsFormatReturn
        }

        override fun getFormatSupport(format: Format): Int =
            formatSupportPredicate?.invoke(format) ?: formatSupportReturn

        override fun getCurrentPositionUs(sourceEnded: Boolean): Long = 0L

        override fun configure(audioSinkConfig: AudioSink.AudioSinkConfig) {
            this.configuredConfig = audioSinkConfig
        }

        override fun play() {}

        override fun handleDiscontinuity() {
            discontinuityHandled = true
        }

        override fun handleBuffer(
            buffer: ByteBuffer,
            presentationTimeUs: Long,
            encodedAccessUnitCount: Int,
        ): Boolean {
            handleBufferCallCount++
            lastHandledBuffer = buffer
            lastPresentationTimeUs = presentationTimeUs
            lastEncodedAccessUnitCount = encodedAccessUnitCount

            val remaining = buffer.remaining()
            lastHandledRemaining = remaining
            val consume = minOf(remaining, bytesToConsumePerCall)
            buffer.position(buffer.position() + consume)

            return !buffer.hasRemaining()
        }

        override fun playToEndOfStream() {
            playedToEndOfStream = true
        }

        override fun isEnded(): Boolean = isEndedReturn

        override fun hasPendingData(): Boolean = hasPendingDataReturn

        override fun setPlaybackParameters(playbackParameters: PlaybackParameters) {}

        override fun getPlaybackParameters(): PlaybackParameters = PlaybackParameters.DEFAULT

        override fun setSkipSilenceEnabled(skipSilenceEnabled: Boolean) {}

        override fun getSkipSilenceEnabled(): Boolean = false

        override fun setAudioAttributes(audioAttributes: AudioAttributes) {}

        override fun getAudioAttributes(): AudioAttributes? = null

        override fun setAudioSessionId(audioSessionId: Int) {}

        override fun setAuxEffectInfo(auxEffectInfo: AuxEffectInfo) {}

        override fun getAudioTrackBufferSizeUs(): Long = 0L

        override fun enableTunnelingV21() {}

        override fun disableTunneling() {}

        override fun setVolume(volume: Float) {}

        override fun pause() {}

        override fun flush() {
            flushed = true
        }

        override fun reset() {
            resetCount++
            configuredConfig = null
        }

        override fun release() {}
    }

    /** 16-bit in, 16-bit out, every sample identical. */
    @Test
    fun `16-bit round trip is exact with an idle chain`() {
        val fakeDelegate = FakeAudioSink()
        val sink = createSink(fakeDelegate, enableFloatOutput = false)
        sink.configure(AudioSink.AudioSinkConfig.Builder(rawFormat(C.ENCODING_PCM_16BIT)).build())

        assertEquals(PcmEncoding.PCM_16BIT, sink.targetOutputEncoding)
        assertTrue(AudioOutputStatus.current.value.outputExact)

        val samples = shortArrayOf(
            0, 1, -1, 1000, -1000, 32767, -32768, 12345, -12345, 255, -256, 4096,
        )
        val input = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.nativeOrder())
        samples.forEach(input::putShort)
        input.flip()

        sink.handleBuffer(input, 0L, 1)

        val handed = fakeDelegate.lastHandledBuffer!!.order(ByteOrder.nativeOrder())
        handed.rewind()
        samples.forEachIndexed { i, expected ->
            assertEquals("sample $i altered", expected, handed.getShort())
        }
    }

    /** 24-bit in, float out, and the float carries the original integer exactly. */
    @Test
    fun `24-bit goes to float and survives exactly`() {
        val fakeDelegate = FakeAudioSink()
        val sink = createSink(fakeDelegate)
        sink.configure(AudioSink.AudioSinkConfig.Builder(rawFormat(C.ENCODING_PCM_24BIT)).build())

        assertEquals(PcmEncoding.PCM_24BIT_PACKED, sink.inputPcmEncoding)
        assertEquals(PcmEncoding.PCM_FLOAT, sink.targetOutputEncoding)
        assertEquals(C.ENCODING_PCM_FLOAT, fakeDelegate.configuredConfig!!.format.pcmEncoding)
        assertTrue(AudioOutputStatus.current.value.outputExact)

        val samples = intArrayOf(0, 1, -1, 8388607, -8388608, 0x0000FF, 0x7FFFFF, -0x7FFFFF)
        val input = ByteBuffer.allocate(samples.size * 3).order(ByteOrder.nativeOrder())
        samples.forEach {
            input.put((it and 0xFF).toByte())
            input.put(((it shr 8) and 0xFF).toByte())
            input.put(((it shr 16) and 0xFF).toByte())
        }
        input.flip()

        sink.handleBuffer(input, 0L, 1)

        val handed = fakeDelegate.lastHandledBuffer!!.order(ByteOrder.nativeOrder())
        handed.rewind()
        samples.forEachIndexed { i, expected ->
            val recovered = Math.round(handed.getFloat() * 8388608.0f)
            assertEquals("sample $i altered", expected, recovered)
        }
    }

    /** On a route that will not open a float track. */
    @Test
    fun `reports inexact when the route refuses float`() {
        val fakeDelegate = FakeAudioSink()
        fakeDelegate.formatSupportReturn = AudioSink.SINK_FORMAT_SUPPORTED_WITH_TRANSCODING
        val sink = createSink(fakeDelegate)
        sink.configure(AudioSink.AudioSinkConfig.Builder(rawFormat(C.ENCODING_PCM_24BIT)).build())

        assertEquals(PcmEncoding.PCM_16BIT, sink.targetOutputEncoding)
        assertFalse(AudioOutputStatus.current.value.outputExact)
    }

    /** `supportsFormat` is not a strong enough gate to pick float on. */
    @Test
    fun `float is taken only when the delegate supports it directly`() {
        val transcoding = FakeAudioSink().apply {
            formatSupportReturn = AudioSink.SINK_FORMAT_SUPPORTED_WITH_TRANSCODING
            supportsFormatReturn = true
        }
        val direct = FakeAudioSink().apply {
            formatSupportReturn = AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY
        }

        createSink(transcoding).also {
            it.configure(AudioSink.AudioSinkConfig.Builder(rawFormat(C.ENCODING_PCM_24BIT)).build())
            assertEquals(PcmEncoding.PCM_16BIT, it.targetOutputEncoding)
        }
        createSink(direct).also {
            it.configure(AudioSink.AudioSinkConfig.Builder(rawFormat(C.ENCODING_PCM_24BIT)).build())
            assertEquals(PcmEncoding.PCM_FLOAT, it.targetOutputEncoding)
        }
    }

    /** With float output off, the sink must not tell Media3 that a float format is supported. */
    @Test
    fun `float input is not claimed as direct when float output is off`() {
        val floatOff = createSink(FakeAudioSink(), enableFloatOutput = false)
        assertEquals(
            AudioSink.SINK_FORMAT_SUPPORTED_WITH_TRANSCODING,
            floatOff.getFormatSupport(rawFormat(C.ENCODING_PCM_FLOAT)),
        )
        assertTrue(floatOff.supportsFormat(rawFormat(C.ENCODING_PCM_FLOAT)))

        val floatOn = createSink(FakeAudioSink(), enableFloatOutput = true)
        assertEquals(
            AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY,
            floatOn.getFormatSupport(rawFormat(C.ENCODING_PCM_FLOAT)),
        )
    }

    /** 32-bit integer PCM is reported as inexact, because it is. */
    @Test
    fun `32-bit PCM is admitted to be inexact`() {
        val fakeDelegate = FakeAudioSink()
        val sink = createSink(fakeDelegate)
        sink.configure(AudioSink.AudioSinkConfig.Builder(rawFormat(C.ENCODING_PCM_32BIT)).build())

        assertFalse(AudioOutputStatus.current.value.outputExact)
        assertTrue(
            AudioOutputStatus.current.value.outputExactDetail.orEmpty().contains("8 bits lost"),
        )
    }

    /** A multichannel stream still gets the DSP chain. */
    @Test
    fun `precision stays active for a 5 point 1 stream`() {
        val fakeDelegate = FakeAudioSink()
        val equalizer = EqualizerProcessor().apply {
            setTuning(enabled = true, curve = com.lilybloom.music.playback.EqCurve.FLAT, balance = 0f)
        }
        val sink = createSink(
            fakeDelegate,
            enableFloatOutput = false,
            dspChain = DspChain(equalizer = equalizer),
        )
        sink.configure(
            AudioSink.AudioSinkConfig.Builder(
                rawFormat(C.ENCODING_PCM_16BIT, channelCount = 6),
            ).build(),
        )

        assertTrue(sink.isPrecisionActive)
        assertTrue(AudioOutputStatus.current.value.dspAvailable)
        assertEquals(6, fakeDelegate.configuredConfig!!.format.channelCount)
    }

    /** A bitstream the sink cannot decode is reported as having no DSP at all. */
    @Test
    fun `a passthrough bitstream reports the DSP chain as unavailable`() {
        val fakeDelegate = FakeAudioSink()
        val sink = createSink(fakeDelegate)
        val eac3 = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_E_AC3_JOC)
            .setChannelCount(6)
            .setSampleRate(48000)
            .build()

        sink.configure(AudioSink.AudioSinkConfig.Builder(eac3).build())

        assertFalse(sink.isPrecisionActive)
        assertFalse(AudioOutputStatus.current.value.dspAvailable)
    }

    /** A decoder buffer bigger than one block is split. */
    @Test
    fun `split sub-blocks advance the presentation timestamp`() {
        val fakeDelegate = FakeAudioSink()
        val sink = createSink(fakeDelegate, enableFloatOutput = false)
        sink.configure(AudioSink.AudioSinkConfig.Builder(rawFormat(C.ENCODING_PCM_16BIT)).build())

        val frames = PrecisionAudioSink.DEFAULT_CAPACITY_FRAMES * 2
        val input = ByteBuffer.allocate(frames * 2 * 2).order(ByteOrder.nativeOrder())
        repeat(frames * 2) { input.putShort(0) }
        input.flip()

        sink.handleBuffer(input, 1_000_000L, 1)

        val expected = 1_000_000L + Util.sampleCountToDurationUs(
            PrecisionAudioSink.DEFAULT_CAPACITY_FRAMES.toLong(),
            48000,
        )
        assertEquals(2, fakeDelegate.handleBufferCallCount)
        assertEquals(expected, fakeDelegate.lastPresentationTimeUs)
    }

    /** Switched on, the chain is reached and does colour the audio. */
    @Test
    fun `the DSP chain is reached when it is switched on`() {
        val equalizer = EqualizerProcessor().apply {
            setTuning(enabled = true, curve = com.lilybloom.music.playback.EqCurve.FLAT, balance = 1f)
        }
        val fakeDelegate = FakeAudioSink()
        val sink = createSink(
            fakeDelegate,
            enableFloatOutput = false,
            dspChain = DspChain(equalizer = equalizer),
        )
        sink.configure(AudioSink.AudioSinkConfig.Builder(rawFormat(C.ENCODING_PCM_16BIT)).build())

        val input = ByteBuffer.allocate(8).order(ByteOrder.nativeOrder())
        shortArrayOf(8000, 8000, 8000, 8000).forEach(input::putShort)
        input.flip()

        sink.handleBuffer(input, 0L, 1)

        val handed = fakeDelegate.lastHandledBuffer!!.order(ByteOrder.nativeOrder())
        handed.rewind()
        assertEquals(0.toShort(), handed.getShort())
    }
}
