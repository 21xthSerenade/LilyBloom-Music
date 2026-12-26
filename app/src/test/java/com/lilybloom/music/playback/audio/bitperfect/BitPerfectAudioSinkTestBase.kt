package com.lilybloom.music.playback.audio.bitperfect

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The fakes stay nested in BitPerfectAudioSinkTest for the routing-sink tests. */
internal typealias FakeTransport = BitPerfectAudioSinkTest.FakeTransport
internal typealias FakeOutputs = BitPerfectAudioSinkTest.FakeOutputs
internal typealias FakeIdleScheduler = BitPerfectAudioSinkTest.FakeIdleScheduler

/** Shared format/buffer fixture for the bit-perfect sink tests. */
@androidx.annotation.OptIn(UnstableApi::class)
abstract class BitPerfectAudioSinkTestBase {

    internal fun format(rate: Int = 44100, encoding: Int = C.ENCODING_PCM_16BIT, delay: Int = 0): Format =
        Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setPcmEncoding(encoding)
            .setSampleRate(rate)
            .setChannelCount(2)
            .setEncoderDelay(delay)
            .build()

    internal fun config(format: Format) = AudioSink.AudioSinkConfig.Builder(format).build()

    /** [frames] stereo 16-bit frames whose samples count up from [start]. */
    internal fun pcm16(frames: Int, start: Int = 0): ByteBuffer {
        val buffer = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.LITTLE_ENDIAN)
        repeat(frames * 2) { buffer.putShort((start + it).toShort()) }
        buffer.flip()
        return buffer
    }
}
