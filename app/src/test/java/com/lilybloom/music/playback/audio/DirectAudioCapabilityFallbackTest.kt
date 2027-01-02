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
import com.lilybloom.music.playback.AudioOutputStatus
import com.lilybloom.music.playback.AudioRouting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Exact capability checks, truthful fallback, PCM preference, DSP, and telemetry. */
class DirectAudioCapabilityFallbackTest : DirectAudioStreamingRegressionTestBase() {

    @Test
    fun exactSampleRateEncodingCombinationChecked() {
        val rates = listOf(44100, 48000, 88200, 96000, 176400, 192000)
        rates.forEach { rate ->
            val directSupport = DirectAudioProbe.DirectSupport(
                isDirectSupported = true,
                isOffloadSupported = false,
                supportsFloat = false,
                supportsPcm24 = rate != 176400,
                supportsPcm16 = true,
                description = "Direct support for $rate",
            )
            val result = OutputNegotiator.negotiate(
                source = streamingSource(rate),
                decoderName = "c2.android.flac.decoder",
                sampleRateHz = rate,
                channelCount = 2,
                routeKind = AudioRouting.Kind.USB,
                deviceName = "Test DAC",
                advertisedEncodings = listOf(AudioFormat.ENCODING_PCM_16BIT, AudioFormat.ENCODING_PCM_24BIT_PACKED),
                advertisedSampleRates = listOf(rate),
                requestedMode = OutputPcmMode.FLOAT_32,
                directSupport = directSupport,
            )
            assertTrue("Rate $rate must be direct", result.output.isDirect)
            if (rate == 176400) {
                assertEquals(PcmEncoding.PCM_16BIT, result.output.encoding)
                assertEquals(FallbackReason.ROUTE_LIMITATION, result.output.fallbackReason)
            } else {
                assertEquals(PcmEncoding.PCM_24BIT_PACKED, result.output.encoding)
                assertEquals(FallbackReason.ROUTE_LIMITATION, result.output.fallbackReason)
            }
        }
    }

    @Test
    fun unsupportedCombinationsFallBackTruthfully() {
        val directSupport = DirectAudioProbe.DirectSupport.NONE

        val result = OutputNegotiator.negotiate(
            source = streamingSource(384000),
            decoderName = "c2.android.flac.decoder",
            sampleRateHz = 384000,
            channelCount = 2,
            routeKind = AudioRouting.Kind.USB,
            deviceName = "Basic USB Dongle",
            advertisedEncodings = listOf(AudioFormat.ENCODING_PCM_16BIT),
            advertisedSampleRates = listOf(48000),
            requestedMode = OutputPcmMode.FLOAT_32,
            directSupport = directSupport,
            knownSystemMixerRateHz = 48000,
        )

        assertFalse(result.output.isDirect)
        assertEquals(TransportType.AUDIO_TRACK, result.output.transport)
        assertEquals(PcmEncoding.PCM_16BIT, result.output.encoding)
        assertEquals(48000, result.output.systemMixerRateHz)
        assertEquals(FallbackReason.ROUTE_LIMITATION, result.output.fallbackReason)
    }

    @Test
    fun pcm16OutputPreferenceStrictlyHonored() {
        val rates = listOf(44100, 48000, 88200, 96000, 176400, 192000)
        rates.forEach { rate ->
            val directSupport = DirectAudioProbe.DirectSupport(
                isDirectSupported = true,
                isOffloadSupported = false,
                supportsFloat = true,
                supportsPcm24 = true,
                supportsPcm16 = true,
                description = "All formats direct at $rate",
            )
            val result = OutputNegotiator.negotiate(
                source = streamingSource(rate, bitDepth = 24),
                decoderName = "c2.android.flac.decoder",
                sampleRateHz = rate,
                channelCount = 2,
                routeKind = AudioRouting.Kind.USB,
                deviceName = "High-End DAC",
                advertisedEncodings = listOf(AudioFormat.ENCODING_PCM_16BIT, AudioFormat.ENCODING_PCM_24BIT_PACKED, AudioFormat.ENCODING_PCM_FLOAT),
                advertisedSampleRates = listOf(rate),
                requestedMode = OutputPcmMode.PCM_16,
                directSupport = directSupport,
            )
            assertEquals("DSP must be Float32", "Float32", result.dsp.format)
            assertEquals("Output must strictly be PCM16 at $rate", PcmEncoding.PCM_16BIT, result.output.encoding)
            assertTrue("Direct must be active at $rate", result.output.isDirect)
            assertEquals(FallbackReason.USER_PREFERENCE, result.output.fallbackReason)
        }
    }

    @Test
    fun float32DspRemainsActiveAcrossAllDirectAndFallbackTransports() {
        // Case A: Direct PCM24
        val directPcm24 = OutputNegotiator.negotiate(
            source = streamingSource(96000),
            decoderName = "c2.android.flac.decoder",
            sampleRateHz = 96000,
            channelCount = 2,
            routeKind = AudioRouting.Kind.USB,
            deviceName = "DAC",
            advertisedEncodings = listOf(AudioFormat.ENCODING_PCM_24BIT_PACKED),
            advertisedSampleRates = listOf(96000),
            requestedMode = OutputPcmMode.FLOAT_32,
            directSupport = DirectAudioProbe.DirectSupport(true, false, false, true, true, emptyList(), ""),
        )
        assertEquals("Float32", directPcm24.dsp.format)

        // Case B: Direct PCM16
        val directPcm16 = OutputNegotiator.negotiate(
            source = streamingSource(176400),
            decoderName = "c2.android.flac.decoder",
            sampleRateHz = 176400,
            channelCount = 2,
            routeKind = AudioRouting.Kind.USB,
            deviceName = "DAC",
            advertisedEncodings = listOf(AudioFormat.ENCODING_PCM_16BIT),
            advertisedSampleRates = listOf(176400),
            requestedMode = OutputPcmMode.FLOAT_32,
            directSupport = DirectAudioProbe.DirectSupport(true, false, false, false, true, emptyList(), ""),
        )
        assertEquals("Float32", directPcm16.dsp.format)

        // Case C: Mixer fallback PCM16
        val mixerFallback = OutputNegotiator.negotiate(
            source = streamingSource(176400),
            decoderName = "c2.android.flac.decoder",
            sampleRateHz = 176400,
            channelCount = 2,
            routeKind = AudioRouting.Kind.USB,
            deviceName = "DAC",
            advertisedEncodings = listOf(AudioFormat.ENCODING_PCM_16BIT),
            advertisedSampleRates = listOf(48000),
            requestedMode = OutputPcmMode.FLOAT_32,
            directSupport = DirectAudioProbe.DirectSupport.NONE,
        )
        assertEquals("Float32", mixerFallback.dsp.format)
    }

    @Test
    fun telemetryEvaluationTruthfullyReportsDirectActiveWhenRuntimeDirectSupported() {
        val snapshot = AudioOutputStatus.Snapshot(
            deviceName = "Chu2 DSP",
            routeKind = AudioRouting.Kind.USB,
            encodings = intArrayOf(AudioFormat.ENCODING_PCM_16BIT, AudioFormat.ENCODING_PCM_24BIT_PACKED),
            sampleRatesHz = intArrayOf(44100, 48000, 88200, 96000),
            requestedTransportType = TransportType.AUDIO_TRACK_DIRECT,
            directPlaybackSelected = true,
            directSupport = DirectAudioProbe.DirectSupport(
                isDirectSupported = true,
                isOffloadSupported = false,
                supportsFloat = false,
                supportsPcm24 = false,
                supportsPcm16 = true,
                description = "Direct PCM supported: 16-bit @ 176400 Hz",
            ),
            actualEncoding = AudioFormat.ENCODING_PCM_16BIT,
            actualSampleRateHz = 176400,
        )

        val evaluated = AudioOutputStatus.evaluateActualPath(snapshot)

        assertTrue("Direct playback must be actual", evaluated.directPlaybackActual)
        assertFalse("Direct playback must not be rejected", evaluated.directPlaybackRejected)
        assertEquals(TransportType.AUDIO_TRACK_DIRECT, evaluated.transportType)
        assertNull("System mixer must be bypassed", evaluated.systemMixerRateHz)
        assertNull("HAL format must be null on direct bypass", evaluated.halFormat)
        assertEquals("PCM24 / 96000 Hz", evaluated.usbEndpointFormat)
    }
}
