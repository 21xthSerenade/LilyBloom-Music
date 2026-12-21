package com.lilybloom.music.playback

import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.EqualizerMode
import kotlin.math.abs

/**
 * The Tone tab, as playback parameters.
 *
 * Tempo, pitch and sample rate are not filters, so they do not belong in
 * [EqualizerProcessor]: they are the two numbers Media3 already carries on
 * every player, [PlaybackParameters.speed] and [PlaybackParameters.pitch].
 * On the 16-bit branch Sonic time-stretches and pitch-shifts them; on the
 * float branch the same pair goes to the AudioTrack's own playback params
 * (see the sink setup in PlaybackService, which enables those precisely so
 * speed works on either branch). Either way the position clock scales by
 * speed alone, which is what keeps lyrics and the seek bar honest.
 *
 * The three controls compose multiplicatively:
 *
 * - tempo scales speed only, so the track runs faster or slower at pitch;
 * - pitch scales pitch only, so it rises or falls at the same tempo;
 * - sample rate scales both by the same factor. That is the honest version
 *   of the knob: it is a resample factor, and playing samples back at a
 *   different rate is exactly tempo and pitch moving together. It makes no
 *   claim about the rate the output device finally runs at.
 *
 * All of it is in force only while the equaliser is on and the Tone tab is
 * the tab driving, the same one-at-a-time rule the curve tabs follow.
 * Balance is not here: it stays an output trim in [EqualizerProcessor],
 * where the channel gains already are.
 */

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

/**
 * Sets this player's speed to [baseSpeed] with the Tone tab stacked on top.
 *
 * Every speed write in the service and the crossfade goes through here,
 * because the plain `setPlaybackSpeed` builds `PlaybackParameters(speed)`
 * and would silently reset the pitch to 1 — the first beatmatch nudge of a
 * blend would drop a pitch shift the listener had set, and nothing would
 * put it back. [baseSpeed] is whatever the caller already meant: the
 * listener's own playback speed, times any crossfade stretch.
 *
 * A write that changes nothing is skipped: on the float branch a fresh
 * AudioTrack playback-params write can click, and the crossfade ramps call
 * this a step at a time.
 */
@UnstableApi
fun ExoPlayer.setToneAwareSpeed(baseSpeed: Float) {
    val (speedFactor, pitchFactor) = currentToneFactors()
    val speed = baseSpeed * speedFactor
    val current = playbackParameters
    if (abs(current.speed - speed) < SPEED_EPSILON && abs(current.pitch - pitchFactor) < SPEED_EPSILON) {
        return
    }
    playbackParameters = PlaybackParameters(speed, pitchFactor)
}

private const val SPEED_EPSILON = 0.0005f
