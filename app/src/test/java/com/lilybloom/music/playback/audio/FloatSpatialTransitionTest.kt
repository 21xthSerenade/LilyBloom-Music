package com.lilybloom.music.playback.audio

import com.lilybloom.music.playback.SpatialAudioProcessor
import com.lilybloom.music.playback.TransitionFilterProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** Spatial crossfeed and transition-filter behaviour, including bypass. */
class FloatSpatialTransitionTest : FloatDspChainTestBase() {

    @Test
    fun `spatial crossfeed leaks delayed and low-passed signal to opposite channel`() {
        val spatial = SpatialAudioProcessor()
        spatial.configure(sampleRate, 2)
        spatial.enabled = true

        // 15ms delay at 44.1kHz is ~661 frames
        val frames = 1000
        val block = AudioBlock(channelCount = 2, capacityFrames = frames)
        // Feed only Left channel with a 500 Hz sine
        for (f in 0 until frames) {
            block.samples[f * 2] = (0.5 * sin(2.0 * PI * 500.0 * f / sampleRate)).toFloat()
            block.samples[f * 2 + 1] = 0.0f
        }
        block.reset(frames)

        spatial.process(block)

        var rightEnergy = 0.0
        for (f in 700 until frames) {
            rightEnergy += abs(block.samples[f * 2 + 1].toDouble())
        }
        assertTrue("Crossfeed must produce non-zero signal on right channel", rightEnergy > 1.0)
    }

    @Test
    fun `spatial bypass passes samples through untouched when disabled`() {
        val spatial = SpatialAudioProcessor()
        spatial.configure(sampleRate, 2)
        spatial.enabled = false

        val frames = 64
        val block = AudioBlock(channelCount = 2, capacityFrames = frames)
        for (i in 0 until frames * 2) {
            block.samples[i] = (i + 1) * 0.01f
        }
        block.reset(frames)

        spatial.process(block)

        for (i in 0 until frames * 2) {
            assertEquals((i + 1) * 0.01f, block.samples[i], 0.0f)
        }
    }

    @Test
    fun `transition low pass attenuates high frequency signal`() {
        val transition = TransitionFilterProcessor()
        transition.configure(sampleRate, 2)
        transition.setCutoffs(lowPassHz = 500f, highPassHz = TransitionFilterProcessor.OFF_HZ)
        transition.flush()

        // Feed 5 kHz sine wave
        val frames = 1024
        val block = AudioBlock(channelCount = 2, capacityFrames = frames)
        val freq = 5000.0
        for (f in 0 until frames) {
            val s = sin(2.0 * PI * freq * f / sampleRate).toFloat()
            block.samples[f * 2] = s
            block.samples[f * 2 + 1] = s
        }
        block.reset(frames)

        transition.process(block)

        var peakOut = 0f
        for (f in 512 until frames) {
            val amp = abs(block.samples[f * 2])
            if (amp > peakOut) peakOut = amp
        }
        assertTrue("5 kHz through 500 Hz low-pass must be attenuated (got peak $peakOut)", peakOut < 0.1f)
    }

    @Test
    fun `transition high pass attenuates low frequency signal`() {
        val transition = TransitionFilterProcessor()
        transition.configure(sampleRate, 2)
        transition.setCutoffs(lowPassHz = TransitionFilterProcessor.OPEN_HZ, highPassHz = 2000f)
        transition.flush()

        // Feed 100 Hz sine wave
        val frames = 1024
        val block = AudioBlock(channelCount = 2, capacityFrames = frames)
        val freq = 100.0
        for (f in 0 until frames) {
            val s = sin(2.0 * PI * freq * f / sampleRate).toFloat()
            block.samples[f * 2] = s
            block.samples[f * 2 + 1] = s
        }
        block.reset(frames)

        transition.process(block)

        var peakOut = 0f
        for (f in 512 until frames) {
            val amp = abs(block.samples[f * 2])
            if (amp > peakOut) peakOut = amp
        }
        assertTrue("100 Hz through 2000 Hz high-pass must be attenuated (got peak $peakOut)", peakOut < 0.1f)
    }

    @Test
    fun `transition bypass passes samples through untouched when open`() {
        val transition = TransitionFilterProcessor()
        transition.configure(sampleRate, 2)
        transition.open()
        transition.flush()

        val frames = 64
        val block = AudioBlock(channelCount = 2, capacityFrames = frames)
        for (i in 0 until frames * 2) {
            block.samples[i] = (i + 1) * 0.01f
        }
        block.reset(frames)

        transition.process(block)

        for (i in 0 until frames * 2) {
            assertEquals((i + 1) * 0.01f, block.samples[i], 0.0f)
        }
    }
}
