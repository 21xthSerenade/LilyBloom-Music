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

/** Shared source descriptors for the direct-audio regression tests. */
abstract class DirectAudioStreamingRegressionTestBase {

    internal fun flacSource(sampleRate: Int, bitDepth: Int = 24) = SourceDescriptor(
        encoding = "FLAC",
        sampleRateHz = sampleRate,
        channelCount = 2,
        bitDepth = bitDepth,
    )

    internal fun streamingSource(sampleRate: Int, bitDepth: Int = 24) = SourceDescriptor(
        encoding = "audio/flac",
        sampleRateHz = sampleRate,
        channelCount = 2,
        bitDepth = bitDepth,
    )
}
