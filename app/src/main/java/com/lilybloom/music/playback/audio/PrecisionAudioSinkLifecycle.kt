@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.lilybloom.music.playback.audio

import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import com.lilybloom.music.BuildConfig
import com.lilybloom.music.playback.AudioOutputStatus
import com.lilybloom.music.playback.loopmix.LoopMixPort
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal fun PrecisionAudioSink.flushImpl() {
    processedEndUs = C.TIME_UNSET
    dspChain.transition.leadUs = 0L
    loopInterrupted()
    streaming = false
    outputByteBuffer.clear()
    outputByteBuffer.flip()
    audioBlock.clear()
    pendingPresentationTimeUs = C.TIME_UNSET
    pendingAccessUnitCount = 0
    timestampedInputTimeUs = C.TIME_UNSET
    framesEmittedForInput = 0L
    if (isPrecisionActive) {
        dspChain.flush()
    }
    delegate.flush()
}

internal fun PrecisionAudioSink.resetImpl() {
    processedEndUs = C.TIME_UNSET
    dspChain.transition.leadUs = 0L
    loopInterrupted()
    streaming = false
    processCounter = 0L
    outputByteBuffer.clear()
    outputByteBuffer.flip()
    audioBlock.clear()
    pendingPresentationTimeUs = C.TIME_UNSET
    pendingAccessUnitCount = 0
    timestampedInputTimeUs = C.TIME_UNSET
    framesEmittedForInput = 0L
    if (isPrecisionActive) {
        dspChain.reset()
    }
    isPrecisionActive = false
    inputPcmEncoding = null
    targetOutputEncoding = null
    activeFormat = null
    configuredSampleRate = 0
    if (isAudible()) {
        AudioOutputStatus.publishOutputExactness(exact = false, detail = null)
        AudioOutputStatus.publishDsp(
            decoderOutputEncoding = null,
            dspFormat = "Float32",
            dspAvailable = true,
        )
    }
    delegate.reset()
}

/** How well this sink can carry [format], which Media3 reads for more than a yes/no. */
internal fun PrecisionAudioSink.getFormatSupportImpl(format: Format): Int {
    if (shouldActivatePrecision(format)) {
        val pcm16Format = format.buildUpon()
            .setPcmEncoding(C.ENCODING_PCM_16BIT)
            .build()
        val floatFormat = format.buildUpon()
            .setPcmEncoding(C.ENCODING_PCM_FLOAT)
            .build()
        val pcm16Playable =
            delegate.getFormatSupport(pcm16Format) != AudioSink.SINK_FORMAT_UNSUPPORTED
        val floatIsNative = floatIsNative(floatFormat)

        if (format.pcmEncoding == C.ENCODING_PCM_FLOAT) {
            return when {
                floatIsNative -> AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY
                pcm16Playable -> AudioSink.SINK_FORMAT_SUPPORTED_WITH_TRANSCODING
                else -> AudioSink.SINK_FORMAT_UNSUPPORTED
            }
        }
        if (floatIsNative || pcm16Playable) {
            return AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY
        }
    }
    return delegate.getFormatSupport(format)
}

