package com.lilybloom.music.data.settings

import com.lilybloom.music.ui.haptics.HapticsSettings
import com.lilybloom.music.data.innertube.StreamResolver
import com.lilybloom.music.data.lyrics.LyricsSource

internal fun List<String>.toSources(): Set<LyricsSource> =
    mapNotNull { name -> LyricsSource.entries.firstOrNull { it.name == name } }.toSet()

/** The sources that existed before [KEY_LYRICS_SOURCES_SEEN] was written. */
internal val LEGACY_SOURCES = setOf(
    LyricsSource.LYRICS_PLUS,
    LyricsSource.BETTER_LYRICS,
    LyricsSource.SIMP_MUSIC,
    LyricsSource.KUGOU,
    LyricsSource.LRCLIB,
    LyricsSource.GENIUS,
)

internal fun AppSettings.setAutoplayImpl(value: Boolean) {
    autoplay.value = value
    prefs.edit().putBoolean(KEY_AUTOPLAY, value).apply()
}

internal fun AppSettings.setAutoPlayOnBluetoothConnectionImpl(value: Boolean) {
    autoPlayOnBluetoothConnection.value = value
    prefs.edit().putBoolean(KEY_AUTO_PLAY_ON_BLUETOOTH_CONNECTION, value).apply()
}

internal fun AppSettings.setShuffleEnabledImpl(value: Boolean) {
    shuffleEnabled.value = value
    prefs.edit().putBoolean(KEY_SHUFFLE_ENABLED, value).apply()
}

internal fun AppSettings.setRepeatModeImpl(value: Int) {
    repeatMode.value = value
    prefs.edit().putInt(KEY_REPEAT_MODE, value).apply()
}

internal fun AppSettings.setAudioQualityWifiImpl(value: AudioQuality) {
    audioQualityWifi.value = value
    prefs.edit().putString(KEY_QUALITY_WIFI, value.name).apply()
}

internal fun AppSettings.setAudioQualityCellularImpl(value: AudioQuality) {
    audioQualityCellular.value = value
    prefs.edit().putString(KEY_QUALITY_CELLULAR, value.name).apply()
}

/** Either prompt button dismisses it permanently; the choice lives in Settings. */
internal fun AppSettings.markVideoQualityPromptSeenImpl() {
    videoQualityPromptChosen.value = true
    prefs.edit().putBoolean(KEY_VIDEO_QUALITY_PROMPT_CHOSEN, true).apply()
}

internal fun AppSettings.setVideoQualityWifiImpl(value: VideoQualityMode) {
    videoQualityWifi.value = value
    prefs.edit().putString(KEY_VIDEO_QUALITY_WIFI, value.name).apply()
}

internal fun AppSettings.setVideoQualityCellularImpl(value: VideoQualityMode) {
    videoQualityCellular.value = value
    videoQualityPromptChosen.value = true
    prefs.edit()
        .putString(KEY_VIDEO_QUALITY_CELLULAR, value.name)
        .putBoolean(KEY_VIDEO_QUALITY_PROMPT_CHOSEN, true)
        .apply()
}

internal fun AppSettings.setUpgradeLengthSlackSecondsImpl(value: Int) {
    val normalized = value.coerceIn(
        MIN_UPGRADE_LENGTH_SLACK_SECONDS,
        MAX_UPGRADE_LENGTH_SLACK_SECONDS,
    )
    upgradeLengthSlackSeconds.value = normalized
    prefs.edit().putInt(KEY_UPGRADE_LENGTH_SLACK_SECONDS, normalized).apply()
}

internal fun AppSettings.setDownloadQualityImpl(value: DownloadQuality) {
    downloadQuality.value = value
    prefs.edit().putString(KEY_QUALITY_DOWNLOAD, value.name).apply()
}

internal fun AppSettings.setWifiOnlyDownloadsImpl(value: Boolean) {
    wifiOnlyDownloads.value = value
    prefs.edit().putBoolean(KEY_WIFI_ONLY_DOWNLOADS, value).apply()
}

internal fun AppSettings.setCrossfadeSecondsImpl(value: Int) {
    crossfadeSeconds.value = value
    prefs.edit().putInt(KEY_CROSSFADE, value).apply()
}

internal fun AppSettings.setCampurEnabledImpl(value: Boolean) {
    campurEnabled.value = value
    prefs.edit().putBoolean(KEY_CAMPUR_ENABLED, value).apply()
}

internal fun AppSettings.setCampurModeImpl(value: CampurMode) {
    campurMode.value = value
    prefs.edit().putString(KEY_CAMPUR_MODE, value.name).apply()
}

internal fun AppSettings.setCampurDurationSecondsImpl(value: Int) {
    val snapped = value.takeIf { it in setOf(3, 5, 8, 12) } ?: 5
    campurDurationSeconds.value = snapped
    prefs.edit().putInt(KEY_CAMPUR_DURATION, snapped).apply()
}

internal fun AppSettings.setSmartFadeEnabledImpl(value: Boolean) {
    if (smartFadeEnabled.value != value) {
        val previous = _autoMixArtwork.value
        _autoMixArtwork.value = previous.copy(
            skipArtworkThrough = artworkCutoff(previous.skipArtworkThrough),
            skipMiniThrough = artworkCutoff(previous.skipMiniThrough),
        )
    }
    smartFadeEnabled.value = value
    prefs.edit().putBoolean(KEY_SMART_FADE, value).apply()
}

internal fun AppSettings.setHapticFeedbackEnabledImpl(value: Boolean) {
    hapticFeedbackEnabled.value = value
    HapticsSettings.enabled = value
    prefs.edit().putBoolean(KEY_HAPTIC_FEEDBACK, value).apply()
}

internal fun AppSettings.setAutoMixArtTransitionImpl(value: Boolean) {
    val previous = _autoMixArtwork.value
    if (previous.artTransition == value) return
    _autoMixArtwork.value = previous.copy(
        artTransition = value,
        skipArtworkThrough = artworkCutoff(previous.skipArtworkThrough),
    )
    prefs.edit().putBoolean(KEY_AUTOMIX_ART_TRANSITION, value).apply()
}

internal fun AppSettings.setAutoMixMiniPlayerTransitionImpl(value: Boolean) {
    val previous = _autoMixArtwork.value
    if (previous.miniPlayerTransition == value) return
    _autoMixArtwork.value = previous.copy(
        miniPlayerTransition = value,
        skipMiniThrough = artworkCutoff(previous.skipMiniThrough),
    )
    prefs.edit().putBoolean(KEY_AUTOMIX_MINI_ART_TRANSITION, value).apply()
}

internal fun AppSettings.setSleepTimerFadeOutImpl(value: Boolean) {
    sleepTimerFadeOut.value = value
    prefs.edit().putBoolean(KEY_SLEEP_TIMER_FADE_OUT, value).apply()
}

internal fun AppSettings.setAutomixPerformanceModeImpl(value: AutomixPerformanceMode) {
    automixPerformanceMode.value = value
    prefs.edit().putString(KEY_AUTOMIX_PERFORMANCE_MODE, value.name).apply()
}

internal fun AppSettings.setSkipSilenceImpl(value: Boolean) {
    skipSilence.value = value
    prefs.edit().putBoolean(KEY_SKIP_SILENCE, value).apply()
}

internal fun AppSettings.setDolbyAtmosImpl(value: Boolean) {
    dolbyAtmos.value = value
    prefs.edit().putBoolean(KEY_DOLBY_ATMOS, value).apply()
}

internal fun AppSettings.setDirectSourceStreamImpl(value: Boolean) {
    directSourceStream.value = value
    prefs.edit().putBoolean(KEY_DIRECT_SOURCE_STREAM, value).apply()
}

internal fun AppSettings.setYoutubePremiumAudioImpl(value: Boolean) {
    youtubePremiumAudio.value = value
    prefs.edit().putBoolean(KEY_YOUTUBE_PREMIUM_AUDIO, value).apply()
    StreamResolver.forgetResolved()
}

internal fun AppSettings.setSpatialAudioImpl(value: Boolean) {
    spatialAudio.value = value
    prefs.edit().putBoolean(KEY_SPATIAL_AUDIO, value).apply()
}

internal fun AppSettings.setShowNerdStatsImpl(value: Boolean) {
    showNerdStats.value = value
    prefs.edit().putBoolean(KEY_NERD_STATS, value).apply()
}

internal fun AppSettings.setShowBestPartImpl(value: Boolean) {
    showBestPart.value = value
    prefs.edit().putBoolean(KEY_BEST_PART, value).apply()
}

internal fun AppSettings.setShowListenTogetherButtonImpl(value: Boolean) {
    showListenTogetherButton.value = value
    prefs.edit().putBoolean(KEY_LISTEN_TOGETHER_BUTTON, value).apply()
}

internal fun AppSettings.setKeepScreenOnImpl(value: Boolean) {
    keepScreenOn.value = value
    prefs.edit().putBoolean(KEY_KEEP_SCREEN_ON, value).apply()
}

internal fun AppSettings.setOutputPcmModeImpl(value: OutputPcmMode) {
    outputPcmMode.value = value
    prefs.edit().putString(KEY_OUTPUT_PCM_MODE, value.name).apply()
}

internal fun AppSettings.setPreferUsbDacImpl(value: Boolean) {
    preferUsbDac.value = value
    prefs.edit().putBoolean(KEY_PREFER_USB_DAC, value).apply()
}

internal fun AppSettings.setBitPerfectModeImpl(value: BitPerfectMode) {
    bitPerfectMode.value = value
    prefs.edit().putString(KEY_BIT_PERFECT_MODE, value.name).apply()
}

internal fun AppSettings.setUsbAllowFixedVolumeImpl(value: Boolean) {
    usbAllowFixedVolume.value = value
    prefs.edit().putBoolean(KEY_USB_ALLOW_FIXED_VOLUME, value).apply()
}

internal fun AppSettings.setConvertForLimitedDacImpl(value: Boolean) {
    convertForLimitedDac.value = value
    prefs.edit().putBoolean(KEY_CONVERT_FOR_LIMITED_DAC, value).apply()
}

internal fun AppSettings.setLoudnessOffOnSpeakerImpl(value: Boolean) {
    loudnessOffOnSpeaker.value = value
    prefs.edit().putBoolean(KEY_LOUDNESS_OFF_ON_SPEAKER, value).apply()
}

internal fun AppSettings.setLoudnessNormalizationImpl(value: Boolean) {
    loudnessNormalization.value = value
    prefs.edit().putBoolean(KEY_LOUDNESS_NORMALIZATION, value).apply()
}
