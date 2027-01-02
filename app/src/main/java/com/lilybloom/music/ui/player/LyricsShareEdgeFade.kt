package com.lilybloom.music.ui.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder


/** Fades the exported song in over its first [EDGE_FADE_IN_MS] and out over its last. */
@androidx.annotation.OptIn(UnstableApi::class)
internal class EdgeFadeAudioProcessor(private val durationMs: Long) : BaseAudioProcessor() {

    private var channelCount = 0
    private var encoding = C.ENCODING_INVALID
    private var fadeInFrames = 0L
    private var fadeOutStartFrame = Long.MAX_VALUE
    private var fadeOutFrames = 1L
    private var frame = 0L

    override fun onConfigure(
        inputAudioFormat: AudioProcessor.AudioFormat,
    ): AudioProcessor.AudioFormat {
        if (inputAudioFormat.channelCount < 1 || inputAudioFormat.sampleRate <= 0 ||
            (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT &&
                inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT)
        ) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        channelCount = inputAudioFormat.channelCount
        encoding = inputAudioFormat.encoding
        val rate = inputAudioFormat.sampleRate.toLong()
        fadeInFrames = (minOf(EDGE_FADE_IN_MS, durationMs / 4) * rate / 1000).coerceAtLeast(1L)
        fadeOutFrames = (minOf(EDGE_FADE_OUT_MS, durationMs / 2) * rate / 1000).coerceAtLeast(1L)
        fadeOutStartFrame = (durationMs * rate / 1000 - fadeOutFrames).coerceAtLeast(0L)
        frame = 0L
        return inputAudioFormat
    }

    private fun gainAt(frameIndex: Long): Float {
        var gain = 1f
        if (frameIndex < fadeInFrames) {
            gain = minOf(gain, frameIndex.toFloat() / fadeInFrames)
        }
        if (frameIndex >= fadeOutStartFrame) {
            gain = minOf(
                gain,
                1f - (frameIndex - fadeOutStartFrame).toFloat() / fadeOutFrames,
            )
        }
        return gain.coerceIn(0f, 1f)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val bytesPerSample = if (encoding == C.ENCODING_PCM_FLOAT) 4 else 2
        val bytesPerFrame = bytesPerSample * channelCount
        if (bytesPerFrame == 0) return
        val frameCount = inputBuffer.remaining() / bytesPerFrame
        if (frameCount == 0) return
        if (frame >= fadeInFrames && frame + frameCount <= fadeOutStartFrame) {
            val output = replaceOutputBuffer(frameCount * bytesPerFrame)
            val limit = inputBuffer.limit()
            inputBuffer.limit(inputBuffer.position() + frameCount * bytesPerFrame)
            output.put(inputBuffer)
            inputBuffer.limit(limit)
            output.flip()
            frame += frameCount
            return
        }
        inputBuffer.order(ByteOrder.nativeOrder())
        val output = replaceOutputBuffer(frameCount * bytesPerFrame)
        output.order(ByteOrder.nativeOrder())
        repeat(frameCount) {
            val gain = gainAt(frame)
            repeat(channelCount) {
                if (encoding == C.ENCODING_PCM_FLOAT) {
                    output.putFloat(inputBuffer.float * gain)
                } else {
                    val sample = (inputBuffer.short * gain).toInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    output.putShort(sample.toShort())
                }
            }
            frame++
        }
        output.flip()
    }

    override fun onFlush() {
        frame = 0L
    }

    override fun onReset() {
        frame = 0L
        channelCount = 0
        encoding = C.ENCODING_INVALID
    }
}
