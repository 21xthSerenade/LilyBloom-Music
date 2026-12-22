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

import java.nio.ByteBuffer

/** One exclusive, mixer-free output opened at a track's own rate and channel count. */
internal interface BitPerfectTransport {
    /** Which of the three output paths this is, for status and logs. */
    val driver: BitPerfectDriver
    val deviceName: String
    val sampleRate: Int
    val channelCount: Int

    /** Integer precision on the wire: 16, 24 or 32. */
    val outputBits: Int

    /** How many of [outputBits] the DAC actually resolves: 24 of a 32-bit USB slot, say. */
    val validBits: Int get() = outputBits

    /** How much audio the transport itself buffers, in frames. */
    val bufferSizeFrames: Long

    /** Copies as much of [buffer] as fits without blocking; returns the byte count taken. */
    fun write(buffer: ByteBuffer): Int

    fun play()

    fun pause()

    /** Drops buffered audio and resets [playedFrames] to zero. */
    fun flush()

    /** No more audio follows: play out what is buffered. */
    fun stop()

    /** Frames the device has actually played since the last [flush]. */
    fun playedFrames(): Long

    fun release()
}

/** [releasesWhenIdle]: whether a long pause should hand the device back. */
internal enum class BitPerfectDriver(val label: String, val releasesWhenIdle: Boolean) {
    ANDROID_MIXER("Android bit-perfect mixer", releasesWhenIdle = false),
    USB_DIRECT("Direct USB", releasesWhenIdle = true),
    AAUDIO_EXCLUSIVE("AAudio exclusive", releasesWhenIdle = true),
}

/** Direct USB and AAudio read back the granted format/rate/sharing mode. */
internal fun driverIsIndependentlyVerified(driver: BitPerfectDriver): Boolean =
    driver == BitPerfectDriver.USB_DIRECT || driver == BitPerfectDriver.AAUDIO_EXCLUSIVE

internal class BitPerfectTransportException(message: String, cause: Throwable? = null) : Exception(message, cause)
