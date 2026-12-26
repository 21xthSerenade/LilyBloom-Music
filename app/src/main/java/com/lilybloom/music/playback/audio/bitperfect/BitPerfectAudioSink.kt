/*
 * Copyright (C) 2026 LilyBloom Music Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 */
package com.lilybloom.music.playback.audio.bitperfect

import android.media.AudioTrack
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.AuxEffectInfo
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.audio.AudioSink
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/** Writes decoded PCM to a [BitPerfectTransport] untouched. */
@OptIn(UnstableApi::class)
internal class BitPerfectAudioSink(
    internal val outputs: BitPerfectOutputs,
    private val idleScheduler: IdleReleaseScheduler = IdleReleaseScheduler.NONE,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
) : AudioSink {

    internal data class Input(val format: Format) {
        val encoding = format.pcmEncoding
        val sampleRate = format.sampleRate
        val channelCount = format.channelCount
        val sourceBits = BitPerfectPcm.sourceBits(encoding) ?: 0
        val frameBytes = BitPerfectPcm.bytesPerSample(encoding) * channelCount

        fun sameStream(other: Input?) = other != null && encoding == other.encoding &&
            sampleRate == other.sampleRate && channelCount == other.channelCount
    }

    /** What a reopened transport must match for audio kept from the old one to play on it. */
    internal data class Wire(
        val driver: BitPerfectDriver,
        val sampleRate: Int,
        val channelCount: Int,
        val outputBits: Int,
        val validBits: Int,
    ) {
        constructor(transport: BitPerfectTransport) : this(
            transport.driver,
            transport.sampleRate,
            transport.channelCount,
            transport.outputBits,
            transport.validBits,
        )
    }

    internal var listener: AudioSink.Listener? = null
    private var audioAttributes = AudioAttributes.DEFAULT

    /** The most recent [configure]; opened lazily, at its first buffer. */
    internal var configured: Input? = null

    /** What [transport] is carrying. */
    internal var current: Input? = null
    internal var transport: BitPerfectTransport? = null
    internal var transportStarted = false

    /** Set only while [transport] could not be opened at the track's own format. */
    internal var converter: DacFormatConverter? = null

    internal var output: ByteBuffer = ByteBuffer.allocateDirect(0)
    internal var outputFrameBytes = 0

    /** Output frames of the stream handed to a transport since the last open or flush. */
    internal var writtenFrames = 0L

    /** Frames [transport] itself has accepted, a resumed tail included. */
    internal var transportFrames = 0L

    /** Stream frames played before [transport] was opened, on the one a [suspend] released. */
    internal var framesBase = 0L

    /** The last bytes [transport] accepted, for [suspend]. */
    internal var recent: RecentBytes? = null

    /** When playing last stopped, or [NOT_PAUSED]. */
    private var pausedAtMs = NOT_PAUSED

    /** Cancels the scheduled idle check, if one is pending. */
    private var cancelIdleRelease: (() -> Unit)? = null

    /** The device was handed back during a long pause; [resume] reopens it. */
    internal var suspended = false
    internal var suspendedWire: Wire? = null

    /** What the released device had accepted but not played, to go to the reopened one first. */
    internal var resumeTail: ByteBuffer? = null

    /** Input frames converted since it was opened or flushed, for timestamp checks. */
    internal var submittedFrames = 0L
    internal var startMediaTimeUs = C.TIME_UNSET
    internal var needsResync = false
    internal var currentInput: ByteBuffer? = null

    internal var playing = false
    internal var endOfStream = false
    internal var stopped = false
    internal var exact = true
    internal var advancingReported = false

    /** A transport failure raised where Media3 allows no exception. */
    internal var pendingFailure: BitPerfectTransportException? = null

    /** Whether this exact stream could be opened now. */
    fun canAccept(format: Format): Boolean {
        if (format.sampleMimeType != MimeTypes.AUDIO_RAW) return false
        if (format.encoderDelay > 0 || format.encoderPadding > 0) return false
        val bits = BitPerfectPcm.sourceBits(format.pcmEncoding) ?: return false
        if (format.channelCount !in 1..2 || format.sampleRate <= 0) return false
        return outputs.canOpen(format.sampleRate, format.channelCount, bits, this)
    }

    /** Whether normal output must wait for the DAC to come back to Android. */
    fun holdsNormalOutput(): Boolean = outputs.normalOutputPending()

    override fun setListener(listener: AudioSink.Listener) {
        this.listener = listener
    }

    override fun supportsFormat(format: Format): Boolean =
        getFormatSupport(format) == AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY

    override fun getFormatSupport(format: Format): Int =
        if (canAccept(format)) AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY else AudioSink.SINK_FORMAT_UNSUPPORTED

    override fun configure(audioSinkConfig: AudioSink.AudioSinkConfig) {
        val format = audioSinkConfig.format
        val mapping = audioSinkConfig.outputChannelMapping
        if (mapping != null && (0 until mapping.length()).any { mapping[it] != it }) {
            throw AudioSink.ConfigurationException("Channel remapping is not bit-perfect", format)
        }
        if (!canAccept(format)) {
            throw AudioSink.ConfigurationException("Bit-perfect output unavailable", format)
        }
        configured = Input(format)
    }

    override fun handleBuffer(
        buffer: ByteBuffer,
        presentationTimeUs: Long,
        encodedAccessUnitCount: Int,
    ): Boolean {
        pendingFailure?.let { pendingFailure = null; throw writeException(it) }
        releaseIfIdle()
        val input = configured ?: return true
        if (suspended) {
            if (!playing) return false
            try {
                resume()
            } catch (error: BitPerfectTransportException) {
                throw AudioSink.InitializationException(
                    "Bit-perfect output could not resume: ${error.message}",
                    AudioTrack.STATE_UNINITIALIZED,
                    input.format,
                    true,
                    error,
                )
            }
        }
        if (transport != null && !input.sameStream(current)) {
            if (!drainForReconfiguration()) return false
            closeTransport()
        }
        if (transport == null) open(input)

        if (buffer !== currentInput) {
            currentInput = buffer
            syncTimestamp(input, presentationTimeUs)
        }
        try {
            if (!writeResumeTail()) return false
            if (output.hasRemaining()) {
                writeOutput()
                if (output.hasRemaining()) return false
            }
            while (buffer.remaining() >= input.frameBytes) {
                output.clear()
                val before = buffer.position()
                val converter = converter
                if (converter != null) {
                    converter.process(buffer, output)
                } else if (!BitPerfectPcm.convert(buffer, input.encoding, input.channelCount, requireNotNull(transport).outputBits, output)) {
                    markInexact()
                }
                submittedFrames += (buffer.position() - before) / input.frameBytes
                val blockEnd = buffer.position()
                output.flip()
                try {
                    writeOutput()
                } catch (error: BitPerfectTransportException) {
                    val taken = output.position()
                    val blockFrames = (blockEnd - before) / input.frameBytes
                    val blockOutputFrames = output.limit() / outputFrameBytes
                    val rewoundTo = if (
                        taken > 0 &&
                        converter == null &&
                        blockFrames == blockOutputFrames
                    ) {
                        before + (taken / outputFrameBytes) * input.frameBytes
                    } else {
                        if (converter != null) {
                            markInexact()
                            Log.w(
                                TAG,
                                "Direct route failed after a resampled block was partly accepted; " +
                                    "replaying up to ${blockFrames} source frames on the fallback",
                            )
                        }
                        before
                    }
                    submittedFrames -= (blockEnd - rewoundTo) / input.frameBytes
                    buffer.position(rewoundTo)
                    throw writeException(error)
                }
                if (output.hasRemaining()) return false
            }
        } catch (error: BitPerfectTransportException) {
            throw writeException(error)
        }
        buffer.position(buffer.limit())
        currentInput = null
        return true
    }

    override fun play() {
        cancelScheduledIdleRelease()
        playing = true
        pausedAtMs = NOT_PAUSED
        startIfReady()
    }

    override fun pause() {
        playing = false
        transportStarted = false
        pausedAtMs = clock()
        runCatching { transport?.pause() }
        scheduleIdleRelease()
    }

    override fun handleDiscontinuity() {
        needsResync = true
    }

    override fun playToEndOfStream() {
        endOfStream = true
        releaseIfIdle()
        if (suspended) {
            if (!playing) return
            try {
                resume()
            } catch (error: BitPerfectTransportException) {
                throw writeException(error)
            }
        }
        val active = transport ?: return
        try {
            finishEndOfStream(active)
        } catch (error: BitPerfectTransportException) {
            throw writeException(error)
        }
    }

    override fun isEnded(): Boolean {
        if (endOfStream && !stopped) {
            transport?.let { active ->
                runCatching { finishEndOfStream(active) }
                    .onFailure { error ->
                        if (error is BitPerfectTransportException) {
                            pendingFailure = error
                        } else {
                            Log.w(TAG, "end-of-stream drain failed", error)
                        }
                    }
            }
        }
        return (transport == null && !suspended) || (endOfStream && stopped && !hasPendingData())
    }

    override fun hasPendingData(): Boolean {
        val held = output.hasRemaining() || resumeTail != null
        if (suspended) return held
        val active = transport ?: return false
        return held || playedFrames(active) < writtenFrames
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        val active = transport ?: return AudioSink.CURRENT_POSITION_NOT_SET
        if (current == null || startMediaTimeUs == C.TIME_UNSET) return AudioSink.CURRENT_POSITION_NOT_SET
        val played = minOf(playedFrames(active), writtenFrames)
        val playedUs = Util.sampleCountToDurationUs(played, active.sampleRate)
        if (!advancingReported && playing && played > 0) {
            advancingReported = true
            listener?.onPositionAdvancing(System.currentTimeMillis() - playedUs / 1000)
        }
        return startMediaTimeUs + playedUs
    }

    override fun flush() {
        runCatching { transport?.flush() }
        transportStarted = false
        resetCounters()
    }

    override fun reset() {
        flush()
        closeTransport()
    }

    override fun release() {
        reset()
    }

    override fun getAudioTrackBufferSizeUs(): Long {
        val active = transport ?: return C.TIME_UNSET
        return Util.sampleCountToDurationUs(active.bufferSizeFrames, active.sampleRate)
    }

    override fun setPlaybackParameters(playbackParameters: PlaybackParameters) = Unit
    override fun getPlaybackParameters(): PlaybackParameters = PlaybackParameters.DEFAULT
    override fun setSkipSilenceEnabled(skipSilenceEnabled: Boolean) = Unit
    override fun getSkipSilenceEnabled(): Boolean = false
    override fun setVolume(volume: Float) = Unit
    override fun setAuxEffectInfo(auxEffectInfo: AuxEffectInfo) = Unit
    override fun setAudioSessionId(audioSessionId: Int) = Unit

    override fun setAudioAttributes(audioAttributes: AudioAttributes) {
        this.audioAttributes = audioAttributes
    }

    override fun getAudioAttributes(): AudioAttributes = audioAttributes

    override fun enableTunnelingV21() = Unit
    override fun disableTunneling() = Unit

    internal fun open(input: Input) {
        val opened = try {
            outputs.open(input.sampleRate, input.channelCount, input.sourceBits, this)
        } catch (error: BitPerfectTransportException) {
            outputs.markFailed(
                input.sampleRate,
                input.channelCount,
                input.sourceBits,
                error.message.orEmpty(),
            )
            throw AudioSink.InitializationException(
                "Bit-perfect output unavailable: ${error.message}",
                AudioTrack.STATE_UNINITIALIZED,
                input.format,
                true,
                error,
            )
        }
        transport = opened
        current = input
        converter = if (opened.sampleRate != input.sampleRate || opened.validBits < input.sourceBits) {
            DacFormatConverter(
                encoding = input.encoding,
                channels = input.channelCount,
                inputRate = input.sampleRate,
                outputRate = opened.sampleRate,
                validBits = opened.validBits,
                containerBits = opened.outputBits,
            )
        } else {
            null
        }
        outputFrameBytes = opened.channelCount * (opened.outputBits / 8)
        val capacity = OUTPUT_CHUNK_FRAMES * outputFrameBytes
        if (output.capacity() < capacity) {
            output = ByteBuffer.allocateDirect(capacity).order(ByteOrder.LITTLE_ENDIAN)
        }
        output.clear().limit(0)
        recent = if (opened.driver.releasesWhenIdle) {
            val bytes = (opened.bufferSizeFrames * 2).coerceAtMost(Int.MAX_VALUE.toLong() / outputFrameBytes).toInt() * outputFrameBytes
            recent?.takeIf { it.capacity == bytes } ?: RecentBytes(bytes)
        } else {
            null
        }
        exact = true
        resetCounters()
        Log.i(
            TAG,
            "Opened ${opened.driver.label} on ${opened.deviceName}: ${opened.sampleRate} Hz, " +
                "${input.sourceBits}-bit source as ${opened.outputBits}-bit" +
                if (converter != null) " (DAC limit, source ${input.sampleRate} Hz)" else "",
        )
        publishStatus()
        startIfReady()
    }

    private fun closeTransport() {
        cancelScheduledIdleRelease()
        suspended = false
        suspendedWire = null
        resumeTail = null
        val active = transport ?: return
        runCatching { active.release() }
        outputs.release(this)
        outputs.publishIdle()
        transport = null
        current = null
        converter = null
        transportStarted = false
        output.clear().limit(0)
    }

    /** Releases the device once playing has been stopped for [IDLE_RELEASE_MS]. */
    private fun releaseIfIdle() {
        val active = transport ?: return
        if (playing || !active.driver.releasesWhenIdle) return
        if (pausedAtMs == NOT_PAUSED) pausedAtMs = clock()
        if (clock() - pausedAtMs >= IDLE_RELEASE_MS) suspend()
    }

    private fun scheduleIdleRelease() {
        cancelScheduledIdleRelease()
        val active = transport ?: return
        if (playing || !active.driver.releasesWhenIdle) return
        val pausedAt = pausedAtMs.takeIf { it != NOT_PAUSED } ?: clock().also { pausedAtMs = it }
        val remaining = (IDLE_RELEASE_MS - (clock() - pausedAt)).coerceAtLeast(0L)
        cancelIdleRelease = idleScheduler.schedule(remaining + 1) {
            cancelIdleRelease = null
            if (!playing) releaseIfIdle()
        }
    }

    internal fun cancelScheduledIdleRelease() {
        cancelIdleRelease?.invoke()
        cancelIdleRelease = null
    }

    companion object {
        internal const val TAG = "BitPerfectAudioSink"
        private const val OUTPUT_CHUNK_FRAMES = 4096
        internal const val MAX_TIMESTAMP_DRIFT_US = 200_000L

        /** A pause this long releases a direct USB or AAudio exclusive device. */
        const val IDLE_RELEASE_MS = 30_000L
        private const val NOT_PAUSED = -1L
    }
}
