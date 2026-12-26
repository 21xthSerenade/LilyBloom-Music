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

/** Universal Best-Path Output Selection Engine. */
object OutputNegotiator {

    fun negotiate(
        source: SourceDescriptor,
        decoderName: String?,
        decoderEncoding: String = "Float32",
        sampleRateHz: Int,
        channelCount: Int,
        routeKind: AudioRouting.Kind,
        deviceName: String,
        advertisedEncodings: List<Int>,
        advertisedSampleRates: List<Int>,
        requestedMode: OutputPcmMode,
        directSupport: DirectAudioProbe.DirectSupport = DirectAudioProbe.DirectSupport.NONE,
        bluetoothTelemetry: BluetoothTelemetry? = null,
        delegateSupportsFloat: Boolean = true,
        delegateSupportsPcm24: Boolean = true,
        knownSystemMixerRateHz: Int? = null,
    ): OutputNegotiationResult {
        val decoder = DecoderDescriptor(
            name = decoderName,
            encoding = decoderEncoding,
            sampleRateHz = sampleRateHz,
            channelCount = channelCount,
        )

        val dsp = DspDescriptor(
            format = "Float32",
            sampleRateHz = sampleRateHz,
            channelCount = channelCount,
        )

        val route = RouteDescriptor(
            kind = routeKind,
            deviceName = deviceName,
            advertisedEncodings = advertisedEncodings,
            advertisedSampleRates = advertisedSampleRates,
            directSupport = directSupport,
            bluetoothTelemetry = bluetoothTelemetry,
        )

        // Evaluate Best Output
        val output = selectBestOutput(
            source = source,
            sampleRateHz = sampleRateHz,
            channelCount = channelCount,
            routeKind = routeKind,
            advertisedEncodings = advertisedEncodings,
            advertisedSampleRates = advertisedSampleRates,
            requestedMode = requestedMode,
            directSupport = directSupport,
            bluetoothTelemetry = bluetoothTelemetry,
            delegateSupportsFloat = delegateSupportsFloat,
            delegateSupportsPcm24 = delegateSupportsPcm24,
            knownSystemMixerRateHz = knownSystemMixerRateHz,
        )

        return OutputNegotiationResult(
            source = source,
            decoder = decoder,
            dsp = dsp,
            route = route,
            output = output,
        )
    }

    private fun selectBestOutput(
        source: SourceDescriptor,
        sampleRateHz: Int,
        channelCount: Int,
        routeKind: AudioRouting.Kind,
        advertisedEncodings: List<Int>,
        advertisedSampleRates: List<Int>,
        requestedMode: OutputPcmMode,
        directSupport: DirectAudioProbe.DirectSupport,
        bluetoothTelemetry: BluetoothTelemetry?,
        delegateSupportsFloat: Boolean,
        delegateSupportsPcm24: Boolean,
        knownSystemMixerRateHz: Int?,
    ): OutputDescriptor {
        val advertisesFloat = advertisedEncodings.contains(AudioFormat.ENCODING_PCM_FLOAT)
        val advertisesPcm24 = advertisedEncodings.contains(AudioFormat.ENCODING_PCM_24BIT_PACKED)

        if (routeKind == AudioRouting.Kind.PHONE) {
            val fallbackReason = if (requestedMode == OutputPcmMode.FLOAT_32) {
                FallbackReason.ROUTE_LIMITATION
            } else {
                FallbackReason.NONE
            }
            val fallbackDetail = if (fallbackReason != FallbackReason.NONE) {
                "Speaker output capped at 16-bit PCM to prevent OEM mixer distortion"
            } else {
                null
            }
            return OutputDescriptor(
                transport = TransportType.AUDIO_TRACK,
                encoding = PcmEncoding.PCM_16BIT,
                sampleRateHz = sampleRateHz,
                channelCount = channelCount,
                isDirect = false,
                systemMixerRateHz = knownSystemMixerRateHz,
                fallbackReason = fallbackReason,
                fallbackDetail = fallbackDetail,
            )
        }

        if (requestedMode == OutputPcmMode.FLOAT_32 && directSupport.supportsFloat && delegateSupportsFloat) {
            return OutputDescriptor(
                transport = TransportType.AUDIO_TRACK_DIRECT,
                encoding = PcmEncoding.PCM_FLOAT,
                sampleRateHz = sampleRateHz,
                channelCount = channelCount,
                isDirect = true,
                systemMixerRateHz = null,
                fallbackReason = FallbackReason.NONE,
                fallbackDetail = null,
            )
        }

        // Priority 3B: Direct PCM24
        val isSourceHighRes = (source.bitDepth ?: 16) > 16
        if (requestedMode != OutputPcmMode.PCM_16 && isSourceHighRes && directSupport.supportsPcm24 && delegateSupportsPcm24) {
            val fallbackReason = if (requestedMode == OutputPcmMode.FLOAT_32 && !directSupport.supportsFloat) {
                FallbackReason.ROUTE_LIMITATION
            } else {
                FallbackReason.NONE
            }
            val fallbackDetail = if (fallbackReason != FallbackReason.NONE) {
                "Route exposes direct 24-bit PCM (Float32 converted to packed 24-bit)"
            } else {
                null
            }
            return OutputDescriptor(
                transport = TransportType.AUDIO_TRACK_DIRECT,
                encoding = PcmEncoding.PCM_24BIT_PACKED,
                sampleRateHz = sampleRateHz,
                channelCount = channelCount,
                isDirect = true,
                systemMixerRateHz = null,
                fallbackReason = fallbackReason,
                fallbackDetail = fallbackDetail,
            )
        }

        // Priority 3C: Direct PCM16
        if (directSupport.supportsPcm16) {
            val fallbackReason = when {
                requestedMode == OutputPcmMode.PCM_16 && isSourceHighRes -> FallbackReason.USER_PREFERENCE
                requestedMode == OutputPcmMode.PCM_16 -> FallbackReason.NONE
                requestedMode == OutputPcmMode.FLOAT_32 -> FallbackReason.ROUTE_LIMITATION
                isSourceHighRes -> FallbackReason.ROUTE_LIMITATION
                else -> FallbackReason.NONE
            }
            val fallbackDetail = when {
                requestedMode == OutputPcmMode.PCM_16 && isSourceHighRes ->
                    "${source.bitDepth ?: "High-res"}-bit source reduced to direct 16-bit by the output setting"
                requestedMode == OutputPcmMode.FLOAT_32 ->
                    "Route does not expose direct Float32 or 24-bit PCM (using direct 16-bit PCM)"
                isSourceHighRes ->
                    "Route does not expose direct 24-bit PCM (using direct 16-bit PCM)"
                else -> null
            }
            return OutputDescriptor(
                transport = TransportType.AUDIO_TRACK_DIRECT,
                encoding = PcmEncoding.PCM_16BIT,
                sampleRateHz = sampleRateHz,
                channelCount = channelCount,
                isDirect = true,
                systemMixerRateHz = null,
                fallbackReason = fallbackReason,
                fallbackDetail = fallbackDetail,
            )
        }

        val btCodecBitDepth = bluetoothTelemetry?.takeIf { it.isConnected && it.isAuthoritative }?.bitDepth
        val canUseFloat = AudioOutputPolicy.shouldUseFloatOutput(
            requestedMode,
            routeKind,
            advertisesFloat,
            bluetoothCodecBitDepth = btCodecBitDepth,
        ) && delegateSupportsFloat
        if (canUseFloat) {
            return OutputDescriptor(
                transport = TransportType.AUDIO_TRACK,
                encoding = PcmEncoding.PCM_FLOAT,
                sampleRateHz = sampleRateHz,
                channelCount = channelCount,
                isDirect = false,
                systemMixerRateHz = knownSystemMixerRateHz,
                fallbackReason = FallbackReason.NONE,
                fallbackDetail = null,
            )
        }

        // Check 24-bit advertised:
        if (requestedMode != OutputPcmMode.PCM_16 && isSourceHighRes && advertisesPcm24 && delegateSupportsPcm24) {
            val fallbackReason = if (requestedMode == OutputPcmMode.FLOAT_32) {
                FallbackReason.ROUTE_LIMITATION
            } else {
                FallbackReason.NONE
            }
            val fallbackDetail = if (fallbackReason != FallbackReason.NONE) {
                "${routeKind.name} route advertises 24-bit PCM (Float32 converted to packed 24-bit)"
            } else {
                null
            }
            return OutputDescriptor(
                transport = TransportType.AUDIO_TRACK,
                encoding = PcmEncoding.PCM_24BIT_PACKED,
                sampleRateHz = sampleRateHz,
                channelCount = channelCount,
                isDirect = false,
                systemMixerRateHz = knownSystemMixerRateHz,
                fallbackReason = fallbackReason,
                fallbackDetail = fallbackDetail,
            )
        }

        // 4. 16-bit PCM Fallback
        val (reason, detail) = when {
            isSourceHighRes && requestedMode == OutputPcmMode.PCM_16 -> {
                Pair(
                    FallbackReason.USER_PREFERENCE,
                    "${source.bitDepth ?: "High-res"}-bit source reduced to 16-bit by the output setting",
                )
            }
            routeKind == AudioRouting.Kind.USB ->
                Pair(FallbackReason.ROUTE_LIMITATION, "USB device advertises 16-bit PCM only")
            routeKind == AudioRouting.Kind.BLUETOOTH -> {
                val btSummary = bluetoothTelemetry?.codecName?.let { " ($it)" }.orEmpty()
                val detail = if ((btCodecBitDepth ?: 0) > 16) {
                    "Bluetooth route$btSummary runs at $btCodecBitDepth-bit, but float output is unavailable"
                } else {
                    "Bluetooth route$btSummary advertises 16-bit PCM only"
                }
                Pair(FallbackReason.ROUTE_LIMITATION, detail)
            }
            requestedMode == OutputPcmMode.FLOAT_32 -> {
                Pair(
                    FallbackReason.ROUTE_LIMITATION,
                    "${routeKind.name} route advertises 16-bit PCM only",
                )
            }
            isSourceHighRes && requestedMode != OutputPcmMode.PCM_16 -> {
                Pair(
                    FallbackReason.ROUTE_LIMITATION,
                    "${routeKind.name} route does not expose high-res output",
                )
            }
            else -> {
                Pair(FallbackReason.NONE, null)
            }
        }

        return OutputDescriptor(
            transport = TransportType.AUDIO_TRACK,
            encoding = PcmEncoding.PCM_16BIT,
            sampleRateHz = sampleRateHz,
            channelCount = channelCount,
            isDirect = false,
            systemMixerRateHz = knownSystemMixerRateHz,
            fallbackReason = reason,
            fallbackDetail = detail,
        )
    }
}
