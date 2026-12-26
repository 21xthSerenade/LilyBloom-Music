@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.lilybloom.music.playback.audio

import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.audio.AudioSink
import com.lilybloom.music.playback.EqualizerProcessor
import com.lilybloom.music.playback.SpatialAudioProcessor
import com.lilybloom.music.playback.TransitionFilterProcessor

/** The fake delegate stays nested in PrecisionAudioSinkTest for the routing-sink tests. */
internal typealias FakeAudioSink = PrecisionAudioSinkTest.FakeAudioSink

/** Shared sink-construction fixture for the precision-sink tests split out of PrecisionAudioSinkTest. */
abstract class PrecisionAudioSinkTestBase {

    internal fun createSink(
        delegate: AudioSink,
        enableFloatOutput: Boolean = true,
        dspChain: DspChain = idleDspChain(),
    ): PrecisionAudioSink {
        return PrecisionAudioSink(
            delegate = delegate,
            dspChain = dspChain,
            enableFloatOutput = enableFloatOutput,
        )
    }

    internal fun rawFormat(pcmEncoding: Int, channelCount: Int = 2): Format = Format.Builder()
        .setSampleMimeType(MimeTypes.AUDIO_RAW)
        .setPcmEncoding(pcmEncoding)
        .setChannelCount(channelCount)
        .setSampleRate(48000)
        .build()

    /** Every stage present but switched off, which is the shipping default. */
    internal fun idleDspChain(): DspChain = DspChain(
        spatial = SpatialAudioProcessor(),
        equalizer = EqualizerProcessor(),
        transition = TransitionFilterProcessor(),
    )
}
