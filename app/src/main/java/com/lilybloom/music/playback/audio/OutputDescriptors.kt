/*
 * Copyright (C) 2026 LilyBloom Music Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 */
package com.lilybloom.music.playback.audio

import android.media.AudioFormat
import com.lilybloom.music.data.settings.OutputPcmMode
import com.lilybloom.music.playback.AudioOutputPolicy
import com.lilybloom.music.playback.AudioRouting
import com.lilybloom.music.playback.audio.bluetooth.BluetoothTelemetry

/** Descriptors of each layer of the audio pipeline, as negotiated. */
/** Output transport mechanism selected by the universal best-path engine. */
enum class TransportType(val label: String) {
    AUDIO_TRACK("AudioTrack"),
    AUDIO_TRACK_DIRECT("AudioTrack (Direct)"),
}

/** Authoritative rationale when the audio pipeline falls back from the listener's. */
enum class FallbackReason(val label: String) {
    NONE("None"),
    UNSUPPORTED_FORMAT("Unsupported source format"),
    ROUTE_LIMITATION("Route limitation (device profile)"),
    OS_LIMITATION("OS limitation (system audio policy)"),
    DECODER_LIMITATION("Decoder limitation"),
    USER_PREFERENCE("User selected output depth"),
}

data class SourceDescriptor(
    val encoding: String,
    val sampleRateHz: Int,
    val channelCount: Int,
    val bitDepth: Int?,
)

data class DecoderDescriptor(
    val name: String?,
    val encoding: String = "Float32",
    val sampleRateHz: Int,
    val channelCount: Int,
)

data class DspDescriptor(
    val format: String = "Float32",
    val sampleRateHz: Int,
    val channelCount: Int,
)

data class RouteDescriptor(
    val kind: AudioRouting.Kind,
    val deviceName: String,
    val advertisedEncodings: List<Int> = emptyList(),
    val advertisedSampleRates: List<Int> = emptyList(),
    val directSupport: DirectAudioProbe.DirectSupport = DirectAudioProbe.DirectSupport.NONE,
    val bluetoothTelemetry: BluetoothTelemetry? = null,
)

data class OutputDescriptor(
    val transport: TransportType,
    val encoding: PcmEncoding,
    val sampleRateHz: Int,
    val channelCount: Int,
    val isDirect: Boolean = false,
    val systemMixerRateHz: Int? = null,
    val fallbackReason: FallbackReason = FallbackReason.NONE,
    val fallbackDetail: String? = null,
)

/** Complete, authoritative snapshot of the 6-layer audio pipeline state. */
data class OutputNegotiationResult(
    val source: SourceDescriptor,
    val decoder: DecoderDescriptor,
    val dsp: DspDescriptor,
    val route: RouteDescriptor,
    val output: OutputDescriptor,
) {
    /** True if end-to-end sample rate was preserved without downstream mixer conversion. */
    val isSampleRatePreserved: Boolean
        get() = output.isDirect || output.systemMixerRateHz == null || output.sampleRateHz == output.systemMixerRateHz
}

