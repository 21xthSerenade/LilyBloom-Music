package com.lilybloom.music.playback

import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.BitPerfectMode
import com.lilybloom.music.data.settings.EqualizerMode
import kotlin.math.abs

/** The Tone tab, as playback parameters. */

/** Speed and pitch factors the Tone tab currently asks for; 1 and 1 when idle. */
fun toneFactors(
    enabled: Boolean,
    mode: EqualizerMode,
    tempoPercent: Int,
    pitchPercent: Int,
    sampleRatePercent: Int,
): Pair<Float, Float> {
    if (!enabled || mode != EqualizerMode.TONE) return 1f to 1f
    val range = EqLayout.TONE_PERCENT_RANGE
    val tempo = 1f + tempoPercent.coerceIn(-range, range) / 100f
    val pitch = 1f + pitchPercent.coerceIn(-range, range) / 100f
    val sampleRate = 1f + sampleRatePercent.coerceIn(-range, range) / 100f
    return (tempo * sampleRate) to (pitch * sampleRate)
}

/** [toneFactors] read from the settings as they stand. */
fun currentToneFactors(): Pair<Float, Float> = toneFactors(
    enabled = AppSettings.equalizerEnabled.value,
    mode = AppSettings.equalizerMode.value,
    tempoPercent = AppSettings.equalizerTempoPercent.value,
    pitchPercent = AppSettings.equalizerPitchPercent.value,
    sampleRatePercent = AppSettings.equalizerSampleRatePercent.value,
)

/** Whether any player-sheet effect is away from its original value right now. */
fun soundEffectsActiveNow(): Boolean = soundEffectsActive(
    speed = AppSettings.playbackSpeed.value,
    style = AppSettings.soundStyle.value,
    semitones = AppSettings.soundPitchSemitones.value,
    octave = AppSettings.soundOctave.value,
    room = AppSettings.soundRoom.value,
)

/** Whether sheet effects are holding bit-perfect output paused. */
fun bitPerfectPausedBySoundEffects(): Boolean =
    AppSettings.bitPerfectMode.value != BitPerfectMode.OFF &&
        !ListenTogether.state.value.inParty &&
        soundEffectsActiveNow()

/** Sets this player's speed to [baseSpeed] with the Tone tab stacked on top. */
@UnstableApi
fun ExoPlayer.setToneAwareSpeed(baseSpeed: Float) {
    val (speedFactor, tonePitch) = currentToneFactors()
    val inParty = ListenTogether.state.value.inParty
    val speed = (if (inParty) 1f else baseSpeed) * speedFactor
    val pitchFactor = tonePitch * if (inParty) {
        1f
    } else {
        soundPitchFactor(AppSettings.soundPitchSemitones.value, AppSettings.soundOctave.value)
    }
    val current = playbackParameters
    if (abs(current.speed - speed) < SPEED_EPSILON && abs(current.pitch - pitchFactor) < SPEED_EPSILON) {
        return
    }
    playbackParameters = PlaybackParameters(speed, pitchFactor)
}

private const val SPEED_EPSILON = 0.0005f
