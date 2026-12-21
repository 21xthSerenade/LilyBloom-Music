package com.lilybloom.music

import com.lilybloom.music.data.settings.EqualizerMode
import com.lilybloom.music.playback.toneFactors
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * What the Tone tab asks the players for.
 *
 * The failure this guards against is a quiet one: tempo and pitch swapped,
 * or the sample-rate knob moving only one of them, still plays music and
 * still responds to every control — it just is not the control it claims
 * to be. So the composition is measured, not eyeballed.
 */
class TonePlaybackTest {

    @Test
    fun `tempo moves speed only and pitch moves pitch only`() {
        val (speed, pitch) = toneFactors(
            enabled = true,
            mode = EqualizerMode.TONE,
            tempoPercent = 10,
            pitchPercent = -20,
            sampleRatePercent = 0,
        )
        assertEquals(1.10f, speed, EPSILON)
        assertEquals(0.80f, pitch, EPSILON)
    }

    @Test
    fun `sample rate moves speed and pitch together`() {
        val (speed, pitch) = toneFactors(
            enabled = true,
            mode = EqualizerMode.TONE,
            tempoPercent = 0,
            pitchPercent = 0,
            sampleRatePercent = 25,
        )
        assertEquals(1.25f, speed, EPSILON)
        assertEquals(1.25f, pitch, EPSILON)
    }

    @Test
    fun `the three controls compose multiplicatively`() {
        val (speed, pitch) = toneFactors(
            enabled = true,
            mode = EqualizerMode.TONE,
            tempoPercent = 50,
            pitchPercent = 50,
            sampleRatePercent = -50,
        )
        assertEquals(1.5f * 0.5f, speed, EPSILON)
        assertEquals(1.5f * 0.5f, pitch, EPSILON)
    }

    @Test
    fun `off or another tab is unity, whatever the controls say`() {
        for ((enabled, mode) in listOf(
            false to EqualizerMode.TONE,
            true to EqualizerMode.DYNAMIC,
            true to EqualizerMode.MANUAL,
        )) {
            val (speed, pitch) = toneFactors(
                enabled = enabled,
                mode = mode,
                tempoPercent = 50,
                pitchPercent = 50,
                sampleRatePercent = 50,
            )
            assertEquals(1f, speed, EPSILON)
            assertEquals(1f, pitch, EPSILON)
        }
    }

    @Test
    fun `percentages are clamped to the slider range`() {
        val (speed, pitch) = toneFactors(
            enabled = true,
            mode = EqualizerMode.TONE,
            tempoPercent = 500,
            pitchPercent = -500,
            sampleRatePercent = 0,
        )
        assertEquals(1.5f, speed, EPSILON)
        assertEquals(0.5f, pitch, EPSILON)
    }

    private companion object {
        const val EPSILON = 0.0001f
    }
}
