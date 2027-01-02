package com.lilybloom.music

import com.lilybloom.music.playback.EqCurve
import com.lilybloom.music.playback.RoomReverbProcessor
import com.lilybloom.music.playback.SoundOctave
import com.lilybloom.music.playback.SoundRoom
import com.lilybloom.music.playback.SoundStyle
import com.lilybloom.music.playback.audio.AudioBlock
import com.lilybloom.music.playback.clampSoundSpeed
import com.lilybloom.music.playback.combinedEqCurve
import com.lilybloom.music.playback.manualCurve
import com.lilybloom.music.playback.soundEffectsActive
import com.lilybloom.music.playback.soundPitchFactor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** The player sheet's sound effects, as values and as a room. */
class SoundEffectsTest {

    @Test
    fun `original everything is inactive and unity`() {
        assertFalse(
            soundEffectsActive(1f, SoundStyle.ORIGINAL, 0, SoundOctave.ORIGINAL, SoundRoom.HENING),
        )
        assertEquals(1f, soundPitchFactor(0, SoundOctave.ORIGINAL), EPSILON)
    }

    @Test
    fun `any single effect away from original is active`() {
        assertTrue(soundEffectsActive(1.05f, SoundStyle.ORIGINAL, 0, SoundOctave.ORIGINAL, SoundRoom.HENING))
        assertTrue(soundEffectsActive(1f, SoundStyle.WARM, 0, SoundOctave.ORIGINAL, SoundRoom.HENING))
        assertTrue(soundEffectsActive(1f, SoundStyle.ORIGINAL, -1, SoundOctave.ORIGINAL, SoundRoom.HENING))
        assertTrue(soundEffectsActive(1f, SoundStyle.ORIGINAL, 0, SoundOctave.HIGHER, SoundRoom.HENING))
        assertTrue(soundEffectsActive(1f, SoundStyle.ORIGINAL, 0, SoundOctave.ORIGINAL, SoundRoom.BILIK))
    }

    @Test
    fun `semitones and octave compose as pitch factors`() {
        assertEquals(2f, soundPitchFactor(0, SoundOctave.HIGHER), EPSILON)
        assertEquals(0.5f, soundPitchFactor(0, SoundOctave.LOWER), EPSILON)
        assertEquals(2.828f, soundPitchFactor(6, SoundOctave.HIGHER), 0.001f)
        assertEquals(0.354f, soundPitchFactor(-6, SoundOctave.LOWER), 0.001f)
        // Out-of-range semitones are held at the slider's edge.
        assertEquals(soundPitchFactor(6, SoundOctave.ORIGINAL), soundPitchFactor(99, SoundOctave.ORIGINAL), EPSILON)
    }

    @Test
    fun `speed is held inside the sheet range`() {
        assertEquals(0.5f, clampSoundSpeed(0.1f), EPSILON)
        assertEquals(2f, clampSoundSpeed(4f), EPSILON)
        assertEquals(1f, clampSoundSpeed(Float.NaN), EPSILON)
    }

    @Test
    fun `style curve adds to the equaliser curve and saturates`() {
        val boosted = manualCurve(listOf(12f, 0f, 0f, 0f, 0f, 0f, 0f))
        val combined = combinedEqCurve(boosted, SoundStyle.BASS)
        assertEquals(12f, combined.gainsDb[0], EPSILON)
        assertEquals(4f, combined.gainsDb[1], EPSILON)
        // The equaliser's own curve object is not mutated.
        assertEquals(0f, boosted.gainsDb[1], EPSILON)
        // Original style is the equaliser curve untouched.
        assertTrue(combinedEqCurve(boosted, SoundStyle.ORIGINAL) === boosted)
        assertTrue(combinedEqCurve(EqCurve.FLAT, SoundStyle.VOCAL).gainsDb.any { it != 0f })
    }

    @Test
    fun `hening is a true bypass`() {
        val room = RoomReverbProcessor()
        room.configure(48_000, 2)
        room.room = SoundRoom.HENING
        val block = blockOf(512) { 0.25f }
        room.process(block)
        assertTrue(block.samples.all { it == 0.25f })
        assertFalse(room.isEngaged)
    }

    @Test
    fun `room adds a decaying tail after an impulse and stays bounded`() {
        val room = RoomReverbProcessor()
        room.configure(48_000, 2)
        room.room = SoundRoom.AULA
        // Let the wet glide settle on silence first.
        repeat(40) { room.process(blockOf(512) { 0f }) }
        val impulse = blockOf(512) { frame -> if (frame == 0) 0.8f else 0f }
        room.process(impulse)
        var tailEnergy = 0f
        var peak = 0f
        repeat(60) {
            val block = blockOf(512) { 0f }
            room.process(block)
            block.samples.forEach { sample ->
                assertTrue(sample.isFinite())
                tailEnergy += abs(sample)
                peak = maxOf(peak, abs(sample))
            }
        }
        assertTrue("expected an audible tail, energy=$tailEnergy", tailEnergy > 0.01f)
        assertTrue("tail must stay bounded, peak=$peak", peak < 1f)
        assertTrue(room.isEngaged)
    }

    @Test
    fun `flush clears the tail`() {
        val room = RoomReverbProcessor()
        room.configure(48_000, 2)
        room.room = SoundRoom.LANGIT
        repeat(40) { room.process(blockOf(512) { 0f }) }
        room.process(blockOf(512) { frame -> if (frame == 0) 0.8f else 0f })
        room.flush()
        val block = blockOf(512) { 0f }
        room.process(block)
        assertTrue(block.samples.all { it == 0f })
    }

    private fun blockOf(frames: Int, sample: (Int) -> Float): AudioBlock {
        val block = AudioBlock(channelCount = 2, capacityFrames = frames)
        for (frame in 0 until frames) {
            block.samples[frame * 2] = sample(frame)
            block.samples[frame * 2 + 1] = sample(frame)
        }
        block.reset(frames)
        return block
    }

    private companion object {
        const val EPSILON = 0.0001f
    }
}
