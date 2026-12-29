package com.lilybloom.music.playback

import kotlin.math.abs
import kotlin.math.pow

/**
 * The player sheet's sound effects ("Offset suara & lirik"), as values.
 *
 * These sit beside the equaliser rather than inside it: a style is a curve
 * added to whatever the equaliser is already doing, pitch is a semitone
 * shift stacked on the Tone tab's pitch, and the room is its own reverb
 * stage. Nothing here writes the equaliser's bands, so choosing a style
 * never destroys a curve the listener built by hand.
 */

/** "Gaya suara": a named curve, added to the equaliser's own. */
enum class SoundStyle(val bandsDb: List<Float>) {
    /** No curve of its own; the equaliser alone shapes the sound. */
    ORIGINAL(List(EqLayout.MANUAL_COUNT) { 0f }),
    WARM(listOf(3f, 2f, 0.5f, 0f, -0.5f, -1.5f, -2.5f)),
    BRIGHT(EqualizerPreset.TREBLE_BOOST.bands),
    VOCAL(EqualizerPreset.VOCAL.bands),
    BASS(EqualizerPreset.BASS_BOOST.bands),
    ACOUSTIC(EqualizerPreset.ACOUSTIC.bands),
}

/** "Oktaf": a whole-octave shift under the semitone control. */
enum class SoundOctave(val semitones: Int) {
    LOWER(-12),
    ORIGINAL(0),
    HIGHER(12),
}

/**
 * "Ruang": how much room the reverb stage adds, smallest first.
 *
 * [wet] is the reverb mix and [feedback] the comb feedback that sets how
 * long the tail rings; both are read by the Android room processor.
 */
enum class SoundRoom(val wet: Float, val feedback: Float, val damping: Float) {
    HENING(0f, 0f, 0f),
    BILIK(0.10f, 0.68f, 0.55f),
    KAMAR(0.16f, 0.78f, 0.45f),
    AULA(0.24f, 0.84f, 0.35f),
    LANGIT(0.32f, 0.90f, 0.25f),
}

/** The speed slider's travel, and the tick it snaps to. */
const val SOUND_SPEED_MIN = 0.5f
const val SOUND_SPEED_MAX = 2.0f
const val SOUND_SPEED_STEP = 0.05f

/** The "Nada" slider's travel, in semitones either way. */
const val SOUND_PITCH_SEMITONES = 6

/** [speed] held inside the sheet's range; a stored value outside it reads as its edge. */
fun clampSoundSpeed(speed: Float): Float =
    if (speed.isFinite()) speed.coerceIn(SOUND_SPEED_MIN, SOUND_SPEED_MAX) else 1f

/** The pitch factor [semitones] plus [octave] ask the player for; 1 when both are original. */
fun soundPitchFactor(semitones: Int, octave: SoundOctave): Float {
    val total = semitones.coerceIn(-SOUND_PITCH_SEMITONES, SOUND_PITCH_SEMITONES) + octave.semitones
    return 2.0.pow(total / 12.0).toFloat()
}

/**
 * Whether any sheet effect is away from its original value.
 *
 * This is the one predicate behind the sheet's active indicator, the
 * bit-perfect pause and the reset row, so the three can never disagree
 * about whether effects are on. Lyric offset is not an effect: it moves
 * text, not sound, and never pauses bit-perfect output.
 */
fun soundEffectsActive(
    speed: Float,
    style: SoundStyle,
    semitones: Int,
    octave: SoundOctave,
    room: SoundRoom,
): Boolean =
    abs(clampSoundSpeed(speed) - 1f) > 0.001f ||
        style != SoundStyle.ORIGINAL ||
        semitones.coerceIn(-SOUND_PITCH_SEMITONES, SOUND_PITCH_SEMITONES) != 0 ||
        octave != SoundOctave.ORIGINAL ||
        room != SoundRoom.HENING

/**
 * The equaliser curve and the style curve as one tuning.
 *
 * Gains add per slot and are held inside the manual range, so a style on
 * top of an already boosted band saturates instead of stacking without
 * limit. Q values keep the equaliser's own.
 */
fun combinedEqCurve(equalizer: EqCurve, style: SoundStyle): EqCurve {
    if (style == SoundStyle.ORIGINAL) return equalizer
    val gains = equalizer.gainsDb.copyOf()
    for (band in 0 until EqLayout.MANUAL_COUNT) {
        val slot = EqLayout.MANUAL_FIRST + band
        gains[slot] = (gains[slot] + style.bandsDb.getOrElse(band) { 0f })
            .coerceIn(-EqLayout.MANUAL_RANGE_DB, EqLayout.MANUAL_RANGE_DB)
    }
    return EqCurve.of(gains, equalizer.qs.copyOf())
}
