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
import com.lilybloom.music.playback.AudioRouting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Regression tests for Direct AudioTrack negotiation across sample rates and sources. */
class DirectAudioStreamingRegressionTest : DirectAudioStreamingRegressionTestBase() {

    // 1. Streaming 88.2 kHz direct-capable route
    @Test
    fun streaming88200HzDirectCapableRoute() {
        val directSupport = DirectAudioProbe.DirectSupport(
            isDirectSupported = true,
            isOffloadSupported = false,
            supportsFloat = false,
            supportsPcm24 = true,
            supportsPcm16 = true,
            description = "Direct PCM supported: 24-bit/16-bit @ 88200 Hz",
        )

        val result = OutputNegotiator.negotiate(
            source = streamingSource(88200),
            decoderName = "c2.android.flac.decoder",
            sampleRateHz = 88200,
            channelCount = 2,
            routeKind = AudioRouting.Kind.USB,
            deviceName = "Chu2 DSP",
            advertisedEncodings = listOf(AudioFormat.ENCODING_PCM_16BIT, AudioFormat.ENCODING_PCM_24BIT_PACKED),
            advertisedSampleRates = listOf(44100, 48000, 88200, 96000),
            requestedMode = OutputPcmMode.FLOAT_32,
            directSupport = directSupport,
        )

        assertEquals(TransportType.AUDIO_TRACK_DIRECT, result.output.transport)
        assertTrue(result.output.isDirect)
        assertEquals(PcmEncoding.PCM_24BIT_PACKED, result.output.encoding)
        assertNull(result.output.systemMixerRateHz)
        assertEquals(FallbackReason.ROUTE_LIMITATION, result.output.fallbackReason)
        assertEquals("Float32", result.dsp.format)
    }

    @Test
    fun streaming176400HzDirectCapableRouteFallsToDirectPcm16WhenPcm24Unavailable() {
        val directSupportPcm16Only = DirectAudioProbe.DirectSupport(
            isDirectSupported = true,
            isOffloadSupported = false,
            supportsFloat = false,
            supportsPcm24 = false,
            supportsPcm16 = true,
            description = "Direct PCM supported: 16-bit @ 176400 Hz",
        )

        val result = OutputNegotiator.negotiate(
            source = streamingSource(176400, bitDepth = 24),
            decoderName = "c2.android.flac.decoder",
            sampleRateHz = 176400,
            channelCount = 2,
            routeKind = AudioRouting.Kind.USB,
            deviceName = "Chu2 DSP",
            advertisedEncodings = listOf(AudioFormat.ENCODING_PCM_16BIT, AudioFormat.ENCODING_PCM_24BIT_PACKED),
            advertisedSampleRates = listOf(44100, 48000, 88200, 96000),
            requestedMode = OutputPcmMode.FLOAT_32,
            directSupport = directSupportPcm16Only,
        )

        assertEquals(TransportType.AUDIO_TRACK_DIRECT, result.output.transport)
        assertTrue(result.output.isDirect)
        assertEquals(PcmEncoding.PCM_16BIT, result.output.encoding)
        assertNull(result.output.systemMixerRateHz)
        assertEquals(FallbackReason.ROUTE_LIMITATION, result.output.fallbackReason)
        assertEquals("Route does not expose direct Float32 or 24-bit PCM (using direct 16-bit PCM)", result.output.fallbackDetail)
        assertEquals("Float32", result.dsp.format)
    }

    // 3. Streaming 192 kHz direct-capable route
    @Test
    fun streaming192000HzDirectCapableRoute() {
        val directSupport192 = DirectAudioProbe.DirectSupport(
            isDirectSupported = true,
            isOffloadSupported = false,
            supportsFloat = false,
            supportsPcm24 = true,
            supportsPcm16 = true,
            description = "Direct PCM supported: 24-bit/16-bit @ 192000 Hz",
        )

        val result = OutputNegotiator.negotiate(
            source = streamingSource(192000, bitDepth = 24),
            decoderName = "c2.android.flac.decoder",
            sampleRateHz = 192000,
            channelCount = 2,
            routeKind = AudioRouting.Kind.USB,
            deviceName = "Chu2 DSP",
            advertisedEncodings = listOf(AudioFormat.ENCODING_PCM_16BIT, AudioFormat.ENCODING_PCM_24BIT_PACKED),
            advertisedSampleRates = listOf(44100, 48000, 88200, 96000, 192000),
            requestedMode = OutputPcmMode.FLOAT_32,
            directSupport = directSupport192,
        )

        assertEquals(TransportType.AUDIO_TRACK_DIRECT, result.output.transport)
        assertTrue(result.output.isDirect)
        assertEquals(PcmEncoding.PCM_24BIT_PACKED, result.output.encoding)
        assertNull(result.output.systemMixerRateHz)
        assertEquals(FallbackReason.ROUTE_LIMITATION, result.output.fallbackReason)
        assertEquals("Float32", result.dsp.format)
    }

    // 4. Local 176.4 kHz direct-capable route
    @Test
    fun local176400HzDirectCapableRoute() {
        val directSupport = DirectAudioProbe.DirectSupport(
            isDirectSupported = true,
            isOffloadSupported = false,
            supportsFloat = false,
            supportsPcm24 = false,
            supportsPcm16 = true,
            description = "Direct PCM supported: 16-bit @ 176400 Hz",
        )

        val result = OutputNegotiator.negotiate(
            source = flacSource(176400, bitDepth = 24),
            decoderName = "c2.android.flac.decoder",
            sampleRateHz = 176400,
            channelCount = 2,
            routeKind = AudioRouting.Kind.USB,
            deviceName = "Chu2 DSP",
            advertisedEncodings = listOf(AudioFormat.ENCODING_PCM_16BIT, AudioFormat.ENCODING_PCM_24BIT_PACKED),
            advertisedSampleRates = listOf(44100, 48000, 88200, 96000),
            requestedMode = OutputPcmMode.FLOAT_32,
            directSupport = directSupport,
        )

        assertEquals(TransportType.AUDIO_TRACK_DIRECT, result.output.transport)
        assertTrue(result.output.isDirect)
        assertEquals(PcmEncoding.PCM_16BIT, result.output.encoding)
        assertNull(result.output.systemMixerRateHz)
        assertEquals(FallbackReason.ROUTE_LIMITATION, result.output.fallbackReason)
    }

    // 5. Local 192 kHz direct-capable route
    @Test
    fun local192000HzDirectCapableRoute() {
        val directSupport = DirectAudioProbe.DirectSupport(
            isDirectSupported = true,
            isOffloadSupported = false,
            supportsFloat = false,
            supportsPcm24 = true,
            supportsPcm16 = true,
            description = "Direct PCM supported: 24-bit/16-bit @ 192000 Hz",
        )

        val result = OutputNegotiator.negotiate(
            source = flacSource(192000, bitDepth = 24),
            decoderName = "c2.android.flac.decoder",
            sampleRateHz = 192000,
            channelCount = 2,
            routeKind = AudioRouting.Kind.USB,
            deviceName = "Chu2 DSP",
            advertisedEncodings = listOf(AudioFormat.ENCODING_PCM_16BIT, AudioFormat.ENCODING_PCM_24BIT_PACKED),
            advertisedSampleRates = listOf(44100, 48000, 88200, 96000, 192000),
            requestedMode = OutputPcmMode.FLOAT_32,
            directSupport = directSupport,
        )

        assertEquals(TransportType.AUDIO_TRACK_DIRECT, result.output.transport)
        assertTrue(result.output.isDirect)
        assertEquals(PcmEncoding.PCM_24BIT_PACKED, result.output.encoding)
        assertNull(result.output.systemMixerRateHz)
        assertEquals(FallbackReason.ROUTE_LIMITATION, result.output.fallbackReason)
    }

    @Test
    fun streamingAndLocalProduceIdenticalDirectDecision() {
        val directSupport = DirectAudioProbe.DirectSupport(
            isDirectSupported = true,
            isOffloadSupported = false,
            supportsFloat = false,
            supportsPcm24 = false,
            supportsPcm16 = true,
            description = "Direct PCM supported: 16-bit @ 176400 Hz",
        )

        val streamingResult = OutputNegotiator.negotiate(
            source = streamingSource(176400, bitDepth = 24),
            decoderName = "c2.android.flac.decoder",
            sampleRateHz = 176400,
            channelCount = 2,
            routeKind = AudioRouting.Kind.USB,
            deviceName = "Chu2 DSP",
            advertisedEncodings = listOf(AudioFormat.ENCODING_PCM_16BIT),
            advertisedSampleRates = listOf(44100, 48000, 88200, 96000),
            requestedMode = OutputPcmMode.FLOAT_32,
            directSupport = directSupport,
        )

        val localResult = OutputNegotiator.negotiate(
            source = flacSource(176400, bitDepth = 24),
            decoderName = "c2.android.flac.decoder",
            sampleRateHz = 176400,
            channelCount = 2,
            routeKind = AudioRouting.Kind.USB,
            deviceName = "Chu2 DSP",
            advertisedEncodings = listOf(AudioFormat.ENCODING_PCM_16BIT),
            advertisedSampleRates = listOf(44100, 48000, 88200, 96000),
            requestedMode = OutputPcmMode.FLOAT_32,
            directSupport = directSupport,
        )

        assertEquals(streamingResult.output.transport, localResult.output.transport)
        assertEquals(streamingResult.output.encoding, localResult.output.encoding)
        assertEquals(streamingResult.output.isDirect, localResult.output.isDirect)
        assertEquals(streamingResult.output.systemMixerRateHz, localResult.output.systemMixerRateHz)
        assertEquals(streamingResult.output.fallbackReason, localResult.output.fallbackReason)
    }

    @Test
    fun sourceTypeAloneDoesNotDisableDirectOutput() {
        val directSupport = DirectAudioProbe.DirectSupport(
            isDirectSupported = true,
            isOffloadSupported = false,
            supportsFloat = false,
            supportsPcm24 = true,
            supportsPcm16 = true,
            description = "Direct PCM supported",
        )

        listOf("local", "Unified", "JioSaavn", "Addon").forEach { providerName ->
            val source = SourceDescriptor(
                encoding = "audio/flac",
                sampleRateHz = 96000,
                channelCount = 2,
                bitDepth = 24,
            )
            val result = OutputNegotiator.negotiate(
                source = source,
                decoderName = "c2.android.flac.decoder",
                sampleRateHz = 96000,
                channelCount = 2,
                routeKind = AudioRouting.Kind.USB,
                deviceName = "USB DAC ($providerName)",
                advertisedEncodings = listOf(AudioFormat.ENCODING_PCM_16BIT, AudioFormat.ENCODING_PCM_24BIT_PACKED),
                advertisedSampleRates = listOf(96000),
                requestedMode = OutputPcmMode.FLOAT_32,
                directSupport = directSupport,
            )
            assertTrue("Provider $providerName must achieve direct output", result.output.isDirect)
            assertEquals(TransportType.AUDIO_TRACK_DIRECT, result.output.transport)
        }
    }

    @Test
    fun routeCapabilityDeterminesDirectAvailability() {
        val capableRoute = DirectAudioProbe.DirectSupport(
            isDirectSupported = true,
            isOffloadSupported = false,
            supportsFloat = false,
            supportsPcm24 = true,
            supportsPcm16 = true,
            description = "Direct supported",
        )
        val incapableRoute = DirectAudioProbe.DirectSupport.NONE

        val directResult = OutputNegotiator.negotiate(
            source = streamingSource(96000),
            decoderName = "c2.android.flac.decoder",
            sampleRateHz = 96000,
            channelCount = 2,
            routeKind = AudioRouting.Kind.USB,
            deviceName = "Capable DAC",
            advertisedEncodings = listOf(AudioFormat.ENCODING_PCM_16BIT, AudioFormat.ENCODING_PCM_24BIT_PACKED),
            advertisedSampleRates = listOf(96000),
            requestedMode = OutputPcmMode.FLOAT_32,
            directSupport = capableRoute,
        )
        assertTrue(directResult.output.isDirect)

        val fallbackResult = OutputNegotiator.negotiate(
            source = streamingSource(96000),
            decoderName = "c2.android.flac.decoder",
            sampleRateHz = 96000,
            channelCount = 2,
            routeKind = AudioRouting.Kind.USB,
            deviceName = "Incapable DAC",
            advertisedEncodings = listOf(AudioFormat.ENCODING_PCM_16BIT),
            advertisedSampleRates = listOf(48000),
            requestedMode = OutputPcmMode.FLOAT_32,
            directSupport = incapableRoute,
            knownSystemMixerRateHz = 48000,
        )
        assertFalse(fallbackResult.output.isDirect)
        assertEquals(TransportType.AUDIO_TRACK, fallbackResult.output.transport)
        assertEquals(48000, fallbackResult.output.systemMixerRateHz)
    }
}
