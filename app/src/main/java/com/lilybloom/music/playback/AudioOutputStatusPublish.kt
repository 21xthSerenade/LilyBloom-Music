/*
 * Copyright (C) 2026 LilyBloom Music Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 */

package com.lilybloom.music.playback

import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import com.lilybloom.music.data.settings.OutputPcmMode
import com.lilybloom.music.playback.audio.DirectAudioProbe
import com.lilybloom.music.playback.audio.FallbackReason
import com.lilybloom.music.playback.audio.OutputNegotiationResult
import com.lilybloom.music.playback.audio.PcmEncoding
import com.lilybloom.music.playback.audio.TransportType
import com.lilybloom.music.playback.audio.bluetooth.BluetoothTelemetry
import kotlinx.coroutines.flow.MutableStateFlow

internal fun AudioOutputStatus.publishNegotiationImpl(result: OutputNegotiationResult) {
    val baseSnapshot = current.value.copy(
        negotiationResult = result,
        routeKind = result.route.kind,
        requestedTransportType = result.output.transport,
        transportType = result.output.transport,
        directPlaybackSupported = result.route.directSupport.isDirectSupported,
        directPlaybackSelected = result.output.isDirect,
        directPlaybackDetail = result.route.directSupport.description,
        directSupport = result.route.directSupport,
        deviceName = if (result.route.deviceName.isNotBlank()) result.route.deviceName else current.value.deviceName,
        isUsb = result.route.kind == AudioRouting.Kind.USB,
        sampleRatesHz = if (result.route.advertisedSampleRates.isNotEmpty()) {
            result.route.advertisedSampleRates.toIntArray()
        } else {
            current.value.sampleRatesHz
        },
        encodings = if (result.route.advertisedEncodings.isNotEmpty()) {
            result.route.advertisedEncodings.toIntArray()
        } else {
            current.value.encodings
        },
        bluetoothProfile = if (result.route.kind == AudioRouting.Kind.BLUETOOTH) current.value.bluetoothProfile else null,
        bluetoothTelemetry = if (result.route.kind == AudioRouting.Kind.BLUETOOTH) result.route.bluetoothTelemetry else null,
        fallbackReason = result.output.fallbackReason,
        fallbackDetail = result.output.fallbackDetail,
        systemMixerRateHz = result.output.systemMixerRateHz,
    )
    current.value = evaluateActualPath(baseSnapshot)
}

/** Resets track-specific statistics upon transition to a new track so the previous track's. */
internal fun AudioOutputStatus.onTrackTransitionImpl() {
    current.value = current.value.copy(
        decoderName = null,
        decoderOutputEncoding = null,
        outputExact = false,
        outputExactDetail = null,
        loudnessGainDb = null,
        loudnessLufs = null,
    )
}

internal fun AudioOutputStatus.publishDecoderImpl(decoderName: String?) {
    current.value = current.value.copy(decoderName = decoderName)
}

internal fun AudioOutputStatus.publishDspImpl(
    decoderOutputEncoding: String?,
    dspFormat: String = "Float32",
    dspAvailable: Boolean = true,
) {
    current.value = current.value.copy(
        decoderOutputEncoding = decoderOutputEncoding,
        dspFormat = dspFormat,
        dspAvailable = dspAvailable,
    )
}

/** Whether the output encoding carries the decoder's samples intact. */
internal fun AudioOutputStatus.publishOutputExactnessImpl(exact: Boolean, detail: String?) {
    current.value = current.value.copy(
        outputExact = exact,
        outputExactDetail = detail,
    )
}

internal fun AudioOutputStatus.publishLoudnessImpl(gainDb: Float?, lufs: Float?) {
    val snapshot = current.value
    if (snapshot.loudnessGainDb == gainDb && snapshot.loudnessLufs == lufs) return
    current.value = snapshot.copy(loudnessGainDb = gainDb, loudnessLufs = lufs)
}

internal fun AudioOutputStatus.publishAudioTrackImpl(encoding: Int, sampleRateHz: Int, bufferSize: Int? = null) {
    val isFloat = encoding == AudioFormat.ENCODING_PCM_FLOAT
    val baseSnapshot = current.value.copy(
        actualEncoding = encoding,
        actualSampleRateHz = sampleRateHz,
        bufferSize = bufferSize ?: current.value.bufferSize,
        floatFallback = current.value.requestedPcmMode == OutputPcmMode.FLOAT_32 && !isFloat,
    )
    current.value = evaluateActualPath(baseSnapshot)
}

