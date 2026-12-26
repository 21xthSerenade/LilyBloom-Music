/*
 * Copyright (C) 2026 LilyBloom Music Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 */
@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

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
import com.lilybloom.music.playback.audio.bitperfect.BitPerfectAudioSink.Companion.TAG
import com.lilybloom.music.playback.audio.bitperfect.BitPerfectAudioSink.Companion.MAX_TIMESTAMP_DRIFT_US
import com.lilybloom.music.playback.audio.bitperfect.BitPerfectAudioSink.Input
import com.lilybloom.music.playback.audio.bitperfect.BitPerfectAudioSink.Wire

/** Suspend, resume and drain handling for the bit-perfect sink, and its recent-bytes ring. */
/** Hands the device back during a long pause. */
internal fun BitPerfectAudioSink.suspend() {
    val active = transport ?: return
    val history = recent ?: return
    cancelScheduledIdleRelease()
    val played = runCatching { active.playedFrames() }.getOrDefault(0L).coerceIn(0L, transportFrames)
    val keptBytes = minOf((transportFrames - played) * outputFrameBytes, history.size.toLong()).toInt()
    val unwritten = resumeTail
    val tail = ByteBuffer.allocateDirect(keptBytes + (unwritten?.remaining() ?: 0)).order(ByteOrder.LITTLE_ENDIAN)
    history.copyLast(keptBytes, tail)
    unwritten?.let(tail::put)
    tail.flip()
    framesBase = writtenFrames - tail.remaining() / outputFrameBytes
    resumeTail = tail.takeIf { it.hasRemaining() }
    suspendedWire = Wire(active)
    suspended = true
    Log.i(TAG, "Released ${active.driver.label} after a long pause, keeping ${tail.remaining() / outputFrameBytes} frames")
    runCatching { active.release() }
    outputs.release(this)
    outputs.publishIdle()
    transport = null
    transportStarted = false
}

/** Reopens what [suspend] released. */
internal fun BitPerfectAudioSink.resume() {
    val wire = suspendedWire
    suspended = false
    suspendedWire = null
    if (resumeTail == null && !output.hasRemaining()) {
        current = null
        converter = null
        return
    }
    val previous = requireNotNull(current)
    val opened = outputs.open(previous.sampleRate, previous.channelCount, previous.sourceBits, this)
    if (Wire(opened) != wire) {
        runCatching { opened.release() }
        outputs.release(this)
        current = null
        converter = null
        throw BitPerfectTransportException("device_changed")
    }
    transport = opened
    transportFrames = 0
    recent?.clear()
    stopped = false
    Log.i(TAG, "Reopened ${opened.driver.label} on ${opened.deviceName} after a long pause")
    publishStatus()
}

/** Gives the reopened device what [suspend] kept; true once all of it is in. */
internal fun BitPerfectAudioSink.writeResumeTail(): Boolean {
    val tail = resumeTail ?: return true
    val active = transport ?: return false
    handOver(active, tail, countAsWritten = false)
    startIfReady()
    if (tail.hasRemaining()) return false
    resumeTail = null
    return true
}

/** Stream frames played so far, on this device and the ones before it. */
internal fun BitPerfectAudioSink.playedFrames(active: BitPerfectTransport): Long = framesBase + active.playedFrames()

/** Hands the transport the final chunk once it has room, then ends it. */
internal fun BitPerfectAudioSink.finishEndOfStream(active: BitPerfectTransport): Boolean {
    if (!flushOutput()) return false
    if (!stopped) {
        active.stop()
        stopped = true
    }
    return true
}

/** Plays out the stream the transport was opened for, so a new format can reopen it. */
internal fun BitPerfectAudioSink.drainForReconfiguration(): Boolean {
    val active = transport ?: return true
    try {
        if (!flushOutput()) return false
        if (!stopped) {
            active.stop()
            stopped = true
        }
    } catch (error: BitPerfectTransportException) {
        throw writeException(error)
    }
    return playedFrames(active) >= writtenFrames
}

/** Hands the transport everything still held on this side of it. */
internal fun BitPerfectAudioSink.flushOutput(): Boolean {
    if (!writeResumeTail()) return false
    while (true) {
        if (output.hasRemaining()) writeOutput()
        if (output.hasRemaining()) return false
        val converter = converter ?: return true
        output.clear()
        val done = converter.drain(output)
        output.flip()
        if (done && !output.hasRemaining()) return true
    }
}

internal fun BitPerfectAudioSink.writeOutput() {
    val active = transport ?: return
    handOver(active, output)
    startIfReady()
}

/** Writes what [active] takes of [buffer], keeping a copy in [recent] for a later. */
internal fun BitPerfectAudioSink.handOver(
    active: BitPerfectTransport,
    buffer: ByteBuffer,
    countAsWritten: Boolean = true,
): Int {
    val start = buffer.position()
    val taken = active.write(buffer)
    if (taken > 0) {
        recent?.record(buffer, start, taken)
        transportFrames += taken / outputFrameBytes
        if (countAsWritten) writtenFrames += taken / outputFrameBytes
    }
    return taken
}

/** Starts the device once it is both wanted and has something to play. */
internal fun BitPerfectAudioSink.startIfReady() {
    val active = transport ?: return
    if (!playing || transportStarted || transportFrames == 0L) return
    try {
        active.play()
        transportStarted = true
    } catch (error: BitPerfectTransportException) {
        pendingFailure = error
    }
}

/** Keeps [startMediaTimeUs] in step with the renderer's timestamps. */
internal fun BitPerfectAudioSink.syncTimestamp(input: Input, presentationTimeUs: Long) {
    if (startMediaTimeUs == C.TIME_UNSET) {
        startMediaTimeUs = presentationTimeUs
        needsResync = false
        return
    }
    val expectedUs = startMediaTimeUs + Util.sampleCountToDurationUs(submittedFrames, input.sampleRate)
    if (needsResync || abs(expectedUs - presentationTimeUs) > MAX_TIMESTAMP_DRIFT_US) {
        if (expectedUs != presentationTimeUs) {
            startMediaTimeUs += presentationTimeUs - expectedUs
            listener?.onPositionDiscontinuity()
        }
        needsResync = false
    }
}

internal fun BitPerfectAudioSink.markInexact() {
    if (!exact) return
    exact = false
    Log.i(TAG, "Source is not integer PCM; samples are rounded to the DAC's depth")
    publishStatus()
}

internal fun BitPerfectAudioSink.publishStatus() {
    val active = transport ?: return
    outputs.publish(
        BitPerfectOutput.Status(
            active = true,
            driver = active.driver.label,
            deviceName = active.deviceName,
            sampleRateHz = active.sampleRate,
            outputBits = active.validBits,
            sourceBits = current?.sourceBits ?: 0,
            sourceRateHz = current?.sampleRate ?: 0,
            exact = exact && converter == null,
            verified = driverIsIndependentlyVerified(active.driver),
            dacLimited = converter != null,
        ),
    )
}

internal fun BitPerfectAudioSink.resetCounters() {
    converter?.reset()
    output.clear().limit(0)
    writtenFrames = 0
    transportFrames = 0
    framesBase = 0
    recent?.clear()
    resumeTail = null
    submittedFrames = 0
    startMediaTimeUs = C.TIME_UNSET
    needsResync = false
    currentInput = null
    endOfStream = false
    stopped = false
    advancingReported = false
}

internal fun BitPerfectAudioSink.writeException(error: BitPerfectTransportException): AudioSink.WriteException {
    Log.w(TAG, "Bit-perfect output stopped: ${error.message}")
    return AudioSink.WriteException(
        AudioTrack.ERROR_DEAD_OBJECT,
        current?.format ?: configured?.format ?: Format.Builder().build(),
        true,
    )
}

/** The last [capacity] bytes recorded, the oldest dropped first. */
internal class RecentBytes(val capacity: Int) {
    private val ring = ByteBuffer.allocateDirect(capacity)
    private var end = 0

    var size = 0
        private set

    fun clear() {
        end = 0
        size = 0
    }

    /** Records [count] bytes of [source] from index [from], leaving its position as it is. */
    fun record(source: ByteBuffer, from: Int, count: Int) {
        if (capacity == 0) return
        var left = minOf(count, capacity)
        var at = from + count - left
        size = minOf(capacity, size + left)
        val view = source.duplicate()
        while (left > 0) {
            val n = minOf(left, capacity - end)
            view.limit(at + n)
            view.position(at)
            ring.position(end)
            ring.put(view)
            end = (end + n) % capacity
            at += n
            left -= n
        }
    }

    /** Appends the newest [count] recorded bytes to [target], oldest first. */
    fun copyLast(count: Int, target: ByteBuffer) {
        require(count in 0..size) { "Only $size bytes recorded" }
        if (count == 0) return
        var at = (end - count + capacity) % capacity
        var left = count
        val view = ring.duplicate()
        while (left > 0) {
            val n = minOf(left, capacity - at)
            view.limit(at + n)
            view.position(at)
            target.put(view)
            at = (at + n) % capacity
            left -= n
        }
    }
}
