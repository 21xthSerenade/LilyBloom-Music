package com.lilybloom.music.data.settings

import com.lilybloom.music.playback.EqLayout
import com.lilybloom.music.playback.EqualizerPreset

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
    playbackSpeed.value = value
    prefs.edit().putFloat(KEY_SPEED, value).apply()
}
