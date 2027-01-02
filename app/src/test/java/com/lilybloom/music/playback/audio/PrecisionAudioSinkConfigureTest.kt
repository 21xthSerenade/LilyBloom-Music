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
import org.junit.Assert.assertTrue
import org.junit.Test

/** How configure chooses precision mode or falls back. */
@androidx.annotation.OptIn(UnstableApi::class)
class PrecisionAudioSinkConfigureTest : PrecisionAudioSinkTestBase() {

    @Test
    fun `configure activates precision mode with Float32 output when float output enabled`() {
        val fakeDelegate = FakeAudioSink()
        val sink = createSink(fakeDelegate, enableFloatOutput = true)

        val inputFormat = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setPcmEncoding(C.ENCODING_PCM_16BIT)
            .setChannelCount(2)
            .setSampleRate(48000)
            .build()

        val config = AudioSink.AudioSinkConfig.Builder(inputFormat).build()
        sink.configure(config)

        assertTrue(sink.isPrecisionActive)
        assertEquals(PcmEncoding.PCM_16BIT, sink.inputPcmEncoding)
        assertEquals(PcmEncoding.PCM_FLOAT, sink.targetOutputEncoding)
        assertEquals(inputFormat, sink.activeFormat)

        // Delegate must receive Float32 format
        assertNotNull(fakeDelegate.configuredConfig)
        val delegateFormat = fakeDelegate.configuredConfig!!.format
        assertEquals(C.ENCODING_PCM_FLOAT, delegateFormat.pcmEncoding)
        assertEquals(2, delegateFormat.channelCount)
        assertEquals(48000, delegateFormat.sampleRate)
    }

    @Test
    fun `configure activates precision mode with PCM16 output when float output disabled`() {
        val fakeDelegate = FakeAudioSink()
        val sink = createSink(fakeDelegate, enableFloatOutput = false)

        val inputFormat = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setPcmEncoding(C.ENCODING_PCM_16BIT)
            .setChannelCount(2)
            .setSampleRate(44100)
            .build()

        val config = AudioSink.AudioSinkConfig.Builder(inputFormat).build()
        sink.configure(config)

        assertTrue(sink.isPrecisionActive)
        assertEquals(PcmEncoding.PCM_16BIT, sink.inputPcmEncoding)
        assertEquals(PcmEncoding.PCM_16BIT, sink.targetOutputEncoding)
        assertEquals(C.ENCODING_PCM_16BIT, fakeDelegate.configuredConfig!!.format.pcmEncoding)
    }

    @Test
    fun `configure activates precision mode with PCM16 output when delegate rejects float`() {
        val fakeDelegate = FakeAudioSink()
        fakeDelegate.formatSupportPredicate = { format ->
            if (format.pcmEncoding == C.ENCODING_PCM_16BIT) {
                AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY
            } else {
                AudioSink.SINK_FORMAT_SUPPORTED_WITH_TRANSCODING
            }
        }

        val sink = createSink(fakeDelegate, enableFloatOutput = true)

        val inputFormat = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setPcmEncoding(C.ENCODING_PCM_24BIT)
            .setChannelCount(2)
            .setSampleRate(96000)
            .build()

        val config = AudioSink.AudioSinkConfig.Builder(inputFormat).build()
        sink.configure(config)

        assertTrue(sink.isPrecisionActive)
        assertEquals(PcmEncoding.PCM_24BIT_PACKED, sink.inputPcmEncoding)
        assertEquals(PcmEncoding.PCM_16BIT, sink.targetOutputEncoding)
        assertEquals(C.ENCODING_PCM_16BIT, fakeDelegate.configuredConfig!!.format.pcmEncoding)
    }

    @Test
    fun `configure falls back for non-raw audio mime types`() {
        val fakeDelegate = FakeAudioSink()
        val sink = createSink(fakeDelegate, enableFloatOutput = true)

        val inputFormat = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_AAC)
            .setChannelCount(2)
            .setSampleRate(44100)
            .build()

        val config = AudioSink.AudioSinkConfig.Builder(inputFormat).build()
        sink.configure(config)

        assertFalse(sink.isPrecisionActive)
        assertNull(sink.inputPcmEncoding)
        assertNull(sink.targetOutputEncoding)
        assertEquals(MimeTypes.AUDIO_AAC, fakeDelegate.configuredConfig!!.format.sampleMimeType)
    }

    /** Past 7.1 the precision path steps aside rather than sizing a buffer off a channel count. */
    @Test
    fun `configure falls back beyond the channel ceiling`() {
        val fakeDelegate = FakeAudioSink()
        val sink = createSink(fakeDelegate, enableFloatOutput = true)

        val inputFormat = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setPcmEncoding(C.ENCODING_PCM_16BIT)
            .setChannelCount(PrecisionAudioSink.MAX_CHANNELS + 1)
            .setSampleRate(48000)
            .build()

        val config = AudioSink.AudioSinkConfig.Builder(inputFormat).build()
        sink.configure(config)

        assertFalse(sink.isPrecisionActive)
        assertNull(sink.inputPcmEncoding)
        assertNull(sink.targetOutputEncoding)
        assertEquals(
            PrecisionAudioSink.MAX_CHANNELS + 1,
            fakeDelegate.configuredConfig!!.format.channelCount,
        )
    }

    @Test
    fun `configure activates for PCM 16bit, 24bit, 32bit, and Float32`() {
        val encodings = listOf(
            C.ENCODING_PCM_16BIT to PcmEncoding.PCM_16BIT,
            C.ENCODING_PCM_24BIT to PcmEncoding.PCM_24BIT_PACKED,
            C.ENCODING_PCM_32BIT to PcmEncoding.PCM_32BIT,
            C.ENCODING_PCM_FLOAT to PcmEncoding.PCM_FLOAT,
        )

        for ((pcmEncoding, expectedEncoding) in encodings) {
            val fakeDelegate = FakeAudioSink()
            val sink = createSink(fakeDelegate, enableFloatOutput = true)
            val format = Format.Builder()
                .setSampleMimeType(MimeTypes.AUDIO_RAW)
                .setPcmEncoding(pcmEncoding)
                .setChannelCount(2)
                .setSampleRate(96000)
                .build()

            sink.configure(AudioSink.AudioSinkConfig.Builder(format).build())
            assertTrue("Expected precision active for encoding $pcmEncoding", sink.isPrecisionActive)
            assertEquals(expectedEncoding, sink.inputPcmEncoding)
            assertEquals(PcmEncoding.PCM_FLOAT, sink.targetOutputEncoding)
            assertEquals(C.ENCODING_PCM_FLOAT, fakeDelegate.configuredConfig!!.format.pcmEncoding)
        }
    }
}
