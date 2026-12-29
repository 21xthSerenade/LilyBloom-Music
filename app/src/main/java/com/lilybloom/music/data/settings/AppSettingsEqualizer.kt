package com.lilybloom.music.data.settings

import com.lilybloom.music.playback.EqLayout
import com.lilybloom.music.playback.EqualizerPreset
import com.lilybloom.music.playback.SOUND_PITCH_SEMITONES
import com.lilybloom.music.playback.SoundOctave
import com.lilybloom.music.playback.SoundRoom
import com.lilybloom.music.playback.SoundStyle
import com.lilybloom.music.playback.clampSoundSpeed

internal fun AppSettings.setEqualizerEnabledImpl(value: Boolean) {
    equalizerEnabled.value = value
    prefs.edit().putBoolean(KEY_EQ_ENABLED, value).apply()
}

internal fun AppSettings.setEqualizerModeImpl(value: EqualizerMode) {
    equalizerMode.value = value
    prefs.edit().putString(KEY_EQ_MODE, value.name).apply()
}

internal fun AppSettings.setEqualizerToneImpl(x: Int, y: Int) {
    val steps = EqLayout.TONE_STEPS
    val clampedX = x.coerceIn(-steps, steps)
    val clampedY = y.coerceIn(-steps, steps)
    equalizerToneX.value = clampedX
    equalizerToneY.value = clampedY
    prefs.edit().putInt(KEY_EQ_TONE_X, clampedX).putInt(KEY_EQ_TONE_Y, clampedY).apply()
}

internal fun AppSettings.setEqualizerFocusedImpl(value: Boolean) {
    equalizerFocused.value = value
    prefs.edit().putBoolean(KEY_EQ_FOCUSED, value).apply()
}

internal fun AppSettings.setEqualizerBalanceImpl(value: Float) {
    val clamped = value.coerceIn(-1f, 1f)
    equalizerBalance.value = clamped
    prefs.edit().putFloat(KEY_EQ_BALANCE, clamped).apply()
}

internal fun AppSettings.setEqualizerTempoPercentImpl(value: Int) {
    val clamped = value.coerceIn(-EqLayout.TONE_PERCENT_RANGE, EqLayout.TONE_PERCENT_RANGE)
    equalizerTempoPercent.value = clamped
    prefs.edit().putInt(KEY_EQ_TEMPO_PERCENT, clamped).apply()
}

internal fun AppSettings.setEqualizerPitchPercentImpl(value: Int) {
    val clamped = value.coerceIn(-EqLayout.TONE_PERCENT_RANGE, EqLayout.TONE_PERCENT_RANGE)
    equalizerPitchPercent.value = clamped
    prefs.edit().putInt(KEY_EQ_PITCH_PERCENT, clamped).apply()
}

internal fun AppSettings.setEqualizerSampleRatePercentImpl(value: Int) {
    val clamped = value.coerceIn(-EqLayout.TONE_PERCENT_RANGE, EqLayout.TONE_PERCENT_RANGE)
    equalizerSampleRatePercent.value = clamped
    prefs.edit().putInt(KEY_EQ_SAMPLE_RATE_PERCENT, clamped).apply()
}

internal fun AppSettings.resetEqualizerToneControlsImpl() {
    equalizerTempoPercent.value = 0
    equalizerPitchPercent.value = 0
    equalizerSampleRatePercent.value = 0
    equalizerBalance.value = 0f
    prefs.edit()
        .putInt(KEY_EQ_TEMPO_PERCENT, 0)
        .putInt(KEY_EQ_PITCH_PERCENT, 0)
        .putInt(KEY_EQ_SAMPLE_RATE_PERCENT, 0)
        .putFloat(KEY_EQ_BALANCE, 0f)
        .apply()
}

internal fun AppSettings.setEqualizerBandsImpl(values: List<Float>) {
    val clamped = List(EqLayout.MANUAL_COUNT) {
        values.getOrElse(it) { 0f }.coerceIn(-EqLayout.MANUAL_RANGE_DB, EqLayout.MANUAL_RANGE_DB)
    }
    equalizerBands.value = clamped
    equalizerPreset.value = EqualizerPreset.matching(clamped)
    prefs.edit().putString(KEY_EQ_BANDS, clamped.joinToString(",")).apply()
}

internal fun AppSettings.setEqualizerPresetImpl(preset: EqualizerPreset) {
    if (preset == EqualizerPreset.CUSTOM) return
    setEqualizerBands(preset.bands)
}

internal fun AppSettings.readEqualizerBands(): List<Float> {
    val stored = prefs.getString(KEY_EQ_BANDS, null)
        ?.split(",")
        ?.mapNotNull { it.trim().toFloatOrNull() }
        .orEmpty()
    return List(EqLayout.MANUAL_COUNT) {
        stored.getOrElse(it) { 0f }.coerceIn(-EqLayout.MANUAL_RANGE_DB, EqLayout.MANUAL_RANGE_DB)
    }
}

internal fun AppSettings.setKaraokeLevelImpl(stem: com.lilybloom.music.ui.player.KaraokeStem, value: Float) {
    val clamped = value.coerceIn(0f, 1f)
    karaokeMix.value = karaokeMix.value.with(stem, clamped)
    val key = when (stem) {
        com.lilybloom.music.ui.player.KaraokeStem.Vocals -> KEY_KARAOKE_LEVEL
        com.lilybloom.music.ui.player.KaraokeStem.Drums -> KEY_KARAOKE_DRUMS
        com.lilybloom.music.ui.player.KaraokeStem.Bass -> KEY_KARAOKE_BASS
        com.lilybloom.music.ui.player.KaraokeStem.Other -> KEY_KARAOKE_OTHER
    }
    prefs.edit().putFloat(key, clamped).apply()
}

internal fun AppSettings.setPlaybackSpeedImpl(value: Float) {
    val clamped = clampSoundSpeed(value)
    playbackSpeed.value = clamped
    prefs.edit().putFloat(KEY_SPEED, clamped).apply()
}

internal fun AppSettings.setSoundStyleImpl(value: SoundStyle) {
    soundStyle.value = value
    prefs.edit().putString(KEY_SOUND_STYLE, value.name).apply()
}

internal fun AppSettings.setSoundPitchSemitonesImpl(value: Int) {
    val clamped = value.coerceIn(-SOUND_PITCH_SEMITONES, SOUND_PITCH_SEMITONES)
    soundPitchSemitones.value = clamped
    prefs.edit().putInt(KEY_SOUND_PITCH_SEMITONES, clamped).apply()
}

internal fun AppSettings.setSoundOctaveImpl(value: SoundOctave) {
    soundOctave.value = value
    prefs.edit().putString(KEY_SOUND_OCTAVE, value.name).apply()
}

internal fun AppSettings.setSoundRoomImpl(value: SoundRoom) {
    soundRoom.value = value
    prefs.edit().putString(KEY_SOUND_ROOM, value.name).apply()
}

/** Speed, style, pitch, octave and room back to original in one write. */
internal fun AppSettings.resetSoundEffectsImpl() {
    playbackSpeed.value = 1f
    soundStyle.value = SoundStyle.ORIGINAL
    soundPitchSemitones.value = 0
    soundOctave.value = SoundOctave.ORIGINAL
    soundRoom.value = SoundRoom.HENING
    prefs.edit()
        .putFloat(KEY_SPEED, 1f)
        .putString(KEY_SOUND_STYLE, SoundStyle.ORIGINAL.name)
        .putInt(KEY_SOUND_PITCH_SEMITONES, 0)
        .putString(KEY_SOUND_OCTAVE, SoundOctave.ORIGINAL.name)
        .putString(KEY_SOUND_ROOM, SoundRoom.HENING.name)
        .apply()
}
