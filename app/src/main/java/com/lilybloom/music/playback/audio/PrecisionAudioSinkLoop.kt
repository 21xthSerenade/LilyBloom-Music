@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.lilybloom.music.playback.audio

import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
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
import com.lilybloom.music.playback.audio.PrecisionAudioSink.Companion.TAG
import com.lilybloom.music.playback.audio.PrecisionAudioSink.Companion.DEFAULT_CAPACITY_FRAMES
import com.lilybloom.music.playback.audio.PrecisionAudioSink.Companion.HANDOVER_SECONDS
import com.lilybloom.music.playback.audio.PrecisionAudioSink.Companion.GENERATED_FRAMES
import com.lilybloom.music.playback.audio.PrecisionAudioSink.Companion.MAX_GENERATED_BLOCKS
import com.lilybloom.music.playback.audio.PrecisionAudioSink.Companion.SHIFT_MARGIN_US
import com.lilybloom.music.playback.audio.PrecisionAudioSink.Companion.MAX_CHANNELS
import com.lilybloom.music.playback.audio.PrecisionAudioSink.Companion.encodingLabel
import com.lilybloom.music.playback.audio.PrecisionAudioSink.Companion.mapToPcmEncoding
import com.lilybloom.music.playback.audio.PrecisionAudioSink.Companion.mapFromPcmEncoding

/** The loop-mix splice and the output-format decisions of the precision sink. */
internal fun PrecisionAudioSink.publishLoopFormat(sampleRate: Int, channelCount: Int, precision: Boolean) {
    loop.sampleRate = sampleRate
    loop.channelCount = channelCount
    loop.precision = precision
}

/** A new arm (or a disarm): whatever the sink was doing for the last one is dropped. */
internal fun PrecisionAudioSink.adoptLoopGeneration(port: LoopMixPort) {
    loopGeneration = port.generation
    loopGenerating = false
    loopRendering = false
    loopInStarted = false
    port.tookOver = false
    port.interrupted = false
    port.resetSplice()
}

/** The outgoing side, block by block until the loop start. */
internal fun PrecisionAudioSink.spliceLoop(arm: LoopMixPort.OutArm, blockUs: Long, frames: Int): Boolean {
    if (blockUs == C.TIME_UNSET || frames <= 0 || audioBlock.channelCount != 2) return false
    val trackUs = blockUs - loop.streamOffsetUs
    val start = Math.round((trackUs - arm.takeoverUs) * arm.sampleRate / 1_000_000.0)
    val end = start + frames
    if (end <= arm.firstFrame) return false
    if (!loopRendering && start > arm.firstFrame + frames) {
        loop.interrupted = true
        return false
    }
    loopRendering = true
    arm.renderer.render(start, loopScratch, 0, frames)
    val handover = (HANDOVER_SECONDS * arm.sampleRate).toLong()
    val samples = audioBlock.samples
    val port = loop
    val capture = LoopMixPort.SPLICE_CAPTURE
    for (i in 0 until frames) {
        val frame = start + i
        if (frame >= -capture && frame < 0) {
            val at = (frame + capture).toInt()
            port.spliceSong[at] = (samples[2 * i] + samples[2 * i + 1]) * 0.5f
            port.spliceDeck[at] = (loopScratch[2 * i] + loopScratch[2 * i + 1]) * 0.5f
        }
        if (frame < -handover) continue
        val keep = if (frame < 0) (-frame).toFloat() / handover else 0f
        val l = 2 * i
        samples[l] = samples[l] * keep + loopScratch[l]
        samples[l + 1] = samples[l + 1] * keep + loopScratch[l + 1]
    }
    if (end >= 0) {
        loopNextFrame = end
        port.spliceCaptured = true
        return true
    }
    return false
}

/** The outgoing side after the takeover: the renderer's mix, block after block. */
internal fun PrecisionAudioSink.generateLoop(arm: LoopMixPort.OutArm, outEncoding: PcmEncoding): Boolean {
    if (outputByteBuffer.hasRemaining()) {
        val consumed = delegate.handleBuffer(outputByteBuffer, pendingPresentationTimeUs, 0)
        if (!consumed || outputByteBuffer.hasRemaining()) return false
    }
    repeat(MAX_GENERATED_BLOCKS) {
        val frames = minOf(GENERATED_FRAMES, audioBlock.capacityFrames)
        audioBlock.reset(frames)
        arm.renderer.render(loopNextFrame, audioBlock.samples, 0, frames)
        loopNextFrame += frames
        dspChain.process(audioBlock)
        outputByteBuffer.clear()
        PcmBoundary.encode(sourceBlock = audioBlock, encoding = outEncoding, outputBuffer = outputByteBuffer)
        outputByteBuffer.flip()
        val blockUs = loopNextUs
        loopNextUs += Util.sampleCountToDurationUs(frames.toLong(), configuredSampleRate)
        processedEndUs = loopNextUs
        pendingPresentationTimeUs = blockUs
        pendingAccessUnitCount = 0
        val consumed = delegate.handleBuffer(outputByteBuffer, blockUs, 0)
        if (!consumed || outputByteBuffer.hasRemaining()) return false
    }
    return false
}

/** The incoming side: nothing heard before the handover, then 25 ms up to full. */
internal fun PrecisionAudioSink.silenceUntilHandover(arm: LoopMixPort.InArm, blockUs: Long, frames: Int) {
    if (blockUs == C.TIME_UNSET || frames <= 0) return
    loopInStarted = true
    val rate = configuredSampleRate
    val start = blockUs - loop.streamOffsetUs
    val handoverFrames = HANDOVER_SECONDS * rate
    val past = (start - arm.handoverUs) * rate / 1_000_000.0
    if (past >= handoverFrames) return
    val channels = audioBlock.channelCount
    val samples = audioBlock.samples
    for (i in 0 until frames) {
        val into = past + i
        val gain = when {
            into <= 0 -> 0f
            into >= handoverFrames -> 1f
            else -> (into / handoverFrames).toFloat()
        }
        if (gain >= 1f) break
        val base = i * channels
        for (c in 0 until channels) samples[base + c] *= gain
    }
}

/** Shifts are applied only while this player is silent with time to spare. */
internal fun PrecisionAudioSink.canShift(arm: LoopMixPort.InArm, presentationTimeUs: Long): Boolean {
    if (presentationTimeUs == C.TIME_UNSET) return false
    val trackUs = advanceTimestamp(presentationTimeUs, framesEmittedForInput) - loop.streamOffsetUs
    return trackUs < arm.handoverUs - SHIFT_MARGIN_US
}

/** [frames] of silence, timed as the next frames on the delegate's clock. */
internal fun PrecisionAudioSink.writeSilence(frames: Int, trackBlockUs: Long, outEncoding: PcmEncoding): Boolean {
    if (outputByteBuffer.hasRemaining()) {
        val consumed = delegate.handleBuffer(outputByteBuffer, pendingPresentationTimeUs, 0)
        if (!consumed || outputByteBuffer.hasRemaining()) return false
    }
    audioBlock.reset(frames)
    audioBlock.samples.fill(0f, 0, frames * audioBlock.channelCount)
    outputByteBuffer.clear()
    PcmBoundary.encode(sourceBlock = audioBlock, encoding = outEncoding, outputBuffer = outputByteBuffer)
    outputByteBuffer.flip()
    val blockUs = trackBlockUs + delegateOffsetUs
    delegateOffsetUs += Util.sampleCountToDurationUs(frames.toLong(), configuredSampleRate)
    pendingPresentationTimeUs = blockUs
    pendingAccessUnitCount = 0
    delegate.handleBuffer(outputByteBuffer, blockUs, 0)
    return true
}

/** Whether the delegate will open a genuine float AudioTrack for [floatFormat]. */
internal fun PrecisionAudioSink.floatIsNative(floatFormat: Format): Boolean =
    enableFloatOutput &&
        delegate.getFormatSupport(floatFormat) == AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY

/** The encoding handed to the delegate, which is only ever float or 16-bit. */
internal fun PrecisionAudioSink.resolveTargetEncoding(preferred: PcmEncoding?, floatFormat: Format): PcmEncoding {
    val wantsAbove16Bit = when (preferred) {
        PcmEncoding.PCM_16BIT -> return PcmEncoding.PCM_16BIT
        PcmEncoding.PCM_FLOAT, PcmEncoding.PCM_24BIT_PACKED, PcmEncoding.PCM_32BIT -> true
        null -> enableFloatOutput
    }
    return if (wantsAbove16Bit && floatIsNative(floatFormat)) {
        PcmEncoding.PCM_FLOAT
    } else {
        PcmEncoding.PCM_16BIT
    }
}

internal fun PrecisionAudioSink.shouldActivatePrecision(format: Format): Boolean {
    val sampleMimeType = format.sampleMimeType
    if (sampleMimeType != null && sampleMimeType != MimeTypes.AUDIO_RAW) return false
    if (!Util.isEncodingLinearPcm(format.pcmEncoding)) return false
    if (mapToPcmEncoding(format.pcmEncoding) == null) return false
    if (format.channelCount !in 1..MAX_CHANNELS) return false
    if (format.sampleRate <= 0) return false
    return true
}

internal fun PrecisionAudioSink.ensureBuffers(channelCount: Int) {
    if (audioBlock.channelCount != channelCount) {
        audioBlock = AudioBlock(channelCount = channelCount, capacityFrames = DEFAULT_CAPACITY_FRAMES)
    } else {
        audioBlock.reset(0)
    }

    val requiredCapacity = audioBlock.capacityFrames * channelCount * PcmEncoding.PCM_FLOAT.bytesPerSample
    if (outputByteBuffer.capacity() < requiredCapacity) {
        outputByteBuffer = ByteBuffer.allocateDirect(requiredCapacity).order(ByteOrder.nativeOrder())
    }
    outputByteBuffer.clear()
    outputByteBuffer.flip()
}

/** Reports whether the decoder's samples survive the trip to AudioTrack. */
internal fun PrecisionAudioSink.publishOutputExactness(source: PcmEncoding, target: PcmEncoding) {
    val exact = when (source) {
        PcmEncoding.PCM_16BIT -> target == PcmEncoding.PCM_16BIT
        PcmEncoding.PCM_24BIT_PACKED -> target == PcmEncoding.PCM_FLOAT
        PcmEncoding.PCM_FLOAT -> target == PcmEncoding.PCM_FLOAT
        PcmEncoding.PCM_32BIT -> false
    }
    val sourceLabel = encodingLabel(mapFromPcmEncoding(source))
    val detail = when {
        exact -> "$sourceLabel → ${encodingLabel(mapFromPcmEncoding(target))}"
        source == PcmEncoding.PCM_32BIT ->
            "32-bit PCM exceeds what AudioTrack can carry; 8 bits lost"
        else -> "$sourceLabel → 16-bit; this route cannot open a float track"
    }
    AudioOutputStatus.publishOutputExactness(exact = exact, detail = detail)
}

internal fun PrecisionAudioSink.publishTelemetry(inEncoding: PcmEncoding, outEncoding: PcmEncoding) {
    if (!isAudible()) return
    publishOutputExactness(inEncoding, outEncoding)
    AudioOutputStatus.publishDsp(
        decoderOutputEncoding = encodingLabel(mapFromPcmEncoding(inEncoding)),
        dspFormat = "Float32",
        dspAvailable = true,
    )
}

internal fun PrecisionAudioSink.logConfig(
    precisionActive: Boolean,
    inputEncoding: String,
    sampleRate: Int,
    channelCount: Int,
    targetOutputEncoding: String,
    enableFloatOutput: Boolean,
    delegateEncoding: Int,
) {
    if (BuildConfig.DEBUG) {
        try {
            Log.d(
                TAG,
                "configure() precisionActive=$precisionActive inputEncoding=$inputEncoding sr=$sampleRate ch=$channelCount targetOutputEncoding=$targetOutputEncoding enableFloatOutput=$enableFloatOutput delegateEncoding=$delegateEncoding",
            )
        } catch (_: Throwable) {
        }
    }
}
