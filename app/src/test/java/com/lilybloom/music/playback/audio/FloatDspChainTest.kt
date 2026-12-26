package com.lilybloom.music.playback.audio

import com.lilybloom.music.playback.EqCurve
import com.lilybloom.music.playback.EqLayout
import com.lilybloom.music.playback.PeakLimiter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** Comprehensive verification of the Float32 DSP processors. */
class FloatDspChainTest : FloatDspChainTestBase() {

    @Test
    fun `dsp chain preserves float32 precision across all three processors without intermediate quantization`() {
        val chain = DspChain()
        chain.configure(sampleRate, 2)

        // Enable spatial, set flat EQ, open transition
        chain.spatial.enabled = true
        chain.equalizer.setTuning(enabled = true, EqCurve.FLAT, balance = 0f)
        chain.transition.open()
        chain.flush()

        // Feed tiny sub-LSB float (1.0e-7)
        val tinyVal = 1.0e-7f
        val frames = 128
        val block = AudioBlock(channelCount = 2, capacityFrames = frames)
        for (f in 0 until frames) {
            block.samples[f * 2] = tinyVal
            block.samples[f * 2 + 1] = tinyVal
        }
        block.reset(frames)

        chain.process(block)

        // Must remain non-zero through all 3 stages
        var hasNonZero = false
        for (f in 0 until frames) {
            if (block.samples[f * 2] != 0.0f) hasNonZero = true
        }
        assertTrue("Sub-LSB Float32 signal must survive entire DSP chain", hasNonZero)
    }

    /** The equaliser hands its overs on rather than clamping them. */
    @Test
    fun `eq stage preserves headroom without clipping above 1_0`() {
        val chain = DspChain()
        chain.configure(sampleRate, 2)

        chain.spatial.enabled = false
        // Flat EQ with +3 dB preamp
        val gains = FloatArray(EqLayout.SLOTS)
        val qs = FloatArray(EqLayout.SLOTS) { 0.707f }
        chain.equalizer.setTuning(enabled = true, EqCurve(gains, qs, preampDb = 3.0f), balance = 0f)
        chain.flush()

        val frames = 64
        val block = AudioBlock(channelCount = 2, capacityFrames = frames)
        for (i in 0 until frames * 2) {
            block.samples[i] = 0.9f
        }
        block.reset(frames)

        chain.equalizer.process(block)

        // Must NOT be clipped to 1.0f
        val sample = block.samples[frames * 2 - 2]
        assertTrue("Headroom must be preserved above 1.0f (got $sample)", sample > 1.1f)
    }

    /** ...and the end of the chain catches whatever is still over, with normalization off. */
    @Test
    fun `dsp chain limits an equalised over at the end`() {
        val chain = DspChain()
        chain.configure(sampleRate, 2)

        chain.spatial.enabled = false
        val gains = FloatArray(EqLayout.SLOTS)
        val qs = FloatArray(EqLayout.SLOTS) { 0.707f }
        chain.equalizer.setTuning(enabled = true, EqCurve(gains, qs, preampDb = 3.0f), balance = 0f)
        chain.transition.open()
        chain.flush()

        val frames = 512
        val block = AudioBlock(channelCount = 2, capacityFrames = frames)
        for (f in 0 until frames) {
            val s = 0.9f * sin(2.0 * PI * 100.0 * f / sampleRate).toFloat()
            block.samples[f * 2] = s
            block.samples[f * 2 + 1] = s
        }
        block.reset(frames)

        chain.process(block)

        var peak = 0f
        for (i in 0 until frames * 2) peak = maxOf(peak, abs(block.samples[i]))
        assertTrue("Chain output must stay under the limiter ceiling (got $peak)", peak <= PeakLimiter.CEILING + 1e-5f)
        assertTrue("The limiter should turn the over down, not mute it (got $peak)", peak > 0.9f)
    }

    @Test
    fun `loudness limiter catches overs produced by spatial audio when equaliser is disabled`() {
        val chain = DspChain()
        chain.configure(sampleRate, 2)
        chain.spatial.enabled = true
        chain.equalizer.setTuning(enabled = false, EqCurve.FLAT, balance = 0f)
        chain.transition.open()
        chain.flush()

        val frames = 512
        val block = AudioBlock(channelCount = 2, capacityFrames = frames)
        for (f in 0 until frames) {
            val s = 0.95f * sin(2.0 * PI * 100.0 * f / sampleRate).toFloat()
            block.samples[f * 2] = s
            block.samples[f * 2 + 1] = -s
        }
        block.reset(frames)

        chain.process(block)

        var peak = 0f
        for (i in 0 until frames * 2) peak = maxOf(peak, abs(block.samples[i]))
        assertTrue("Chain output with spatial enabled must stay under limiter ceiling (got $peak)", peak <= PeakLimiter.CEILING + 1e-5f)
        assertTrue("The limiter should preserve the widened signal without muting (got $peak)", peak > 0.8f)
    }

    /** Holding the limiter on for the equaliser must not outlive it. */
    @Test
    fun `dsp chain is bit exact again once the equaliser is switched off`() {
        val chain = DspChain()
        chain.configure(sampleRate, 2)
        chain.spatial.enabled = false
        chain.transition.open()
        val gains = FloatArray(EqLayout.SLOTS)
        val qs = FloatArray(EqLayout.SLOTS) { 0.707f }
        gains[0] = 6f
        chain.equalizer.setTuning(enabled = true, EqCurve(gains, qs, preampDb = -3f), balance = 0f)
        chain.flush()

        val frames = 1024
        val source = FloatArray(frames * 2)
        for (f in 0 until frames) {
            val s = 0.99f * sin(2.0 * PI * 60.0 * f / sampleRate).toFloat()
            source[f * 2] = s
            source[f * 2 + 1] = s
        }
        val block = AudioBlock(channelCount = 2, capacityFrames = frames)
        fun pass() {
            source.copyInto(block.samples)
            block.reset(frames)
            chain.process(block)
        }
        repeat(10) { pass() }
        chain.equalizer.setTuning(enabled = false, EqCurve.FLAT, balance = 0f)
        repeat(80) { pass() }

        pass()
        for (i in 0 until frames * 2) {
            assertEquals("sample $i", source[i], block.samples[i], 0f)
        }
    }

    @Test
    fun `zero length input is handled safely across entire chain`() {
        val chain = DspChain()
        chain.configure(sampleRate, 2)
        val block = AudioBlock(channelCount = 2, capacityFrames = 64)
        block.reset(0)

        // Must return without error
        chain.process(block)
        assertEquals(0, block.frameCount)
    }

    @Test
    fun `repeated block processing maintains filter continuity and stability`() {
        val chain = DspChain()
        chain.configure(sampleRate, 2)

        chain.spatial.enabled = true
        val gains = FloatArray(EqLayout.SLOTS)
        val qs = FloatArray(EqLayout.SLOTS) { 0.707f }
        gains[2] = 4.0f
        chain.equalizer.setTuning(enabled = true, EqCurve(gains, qs, 0f), balance = 0f)
        chain.transition.setCutoffs(lowPassHz = 8000f, highPassHz = 100f)

        val blockSize = 512
        val block = AudioBlock(channelCount = 2, capacityFrames = blockSize)

        // Run 50 consecutive blocks (1 second of audio)
        for (iteration in 0 until 50) {
            for (f in 0 until blockSize) {
                val totalFrame = iteration * blockSize + f
                val s = sin(2.0 * PI * 440.0 * totalFrame / sampleRate).toFloat()
                block.samples[f * 2] = s
                block.samples[f * 2 + 1] = s
            }
            block.reset(blockSize)
            chain.process(block)

            // Verify no NaN or Infinity emerged
            for (i in 0 until blockSize * 2) {
                val v = block.samples[i]
                assertFalse("Sample must not be NaN at block $iteration", v.isNaN())
                assertFalse("Sample must not be Infinite at block $iteration", v.isInfinite())
            }
        }
    }

    @Test
    fun `steady state processing reuses audio block samples array without allocation`() {
        val chain = DspChain()
        chain.configure(sampleRate, 2)

        val block = AudioBlock(channelCount = 2, capacityFrames = 128)
        val arrayRef = block.samples

        for (i in 0 until 10) {
            block.reset(128)
            chain.process(block)
            assertTrue("Array reference must be preserved across iterations", block.samples === arrayRef)
        }
    }
}
