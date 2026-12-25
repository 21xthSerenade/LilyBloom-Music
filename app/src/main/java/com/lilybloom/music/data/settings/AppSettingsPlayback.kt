package com.lilybloom.music.data.settings

import com.lilybloom.music.data.model.HomeLayout
import com.lilybloom.music.data.webdav.update
import com.lilybloom.music.ui.components.VideoThumbnails
import com.lilybloom.music.ui.haptics.HapticsSettings
import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.media3.common.Player
import com.lilybloom.music.BuildConfig
import com.lilybloom.music.auth.AuthStore
import com.lilybloom.music.data.Http
import com.lilybloom.music.data.scrobbling.ScrobbleRetry
import com.lilybloom.music.data.canvas.SpotifyToken
import com.lilybloom.music.data.innertube.StreamResolver
import com.lilybloom.music.data.proxy.ProxyConfig
import com.lilybloom.music.data.proxy.ProxyProtocol
import com.lilybloom.music.data.lyrics.LyricMotionStyle
import com.lilybloom.music.data.lyrics.LyricsSource
import com.lilybloom.music.data.proxy.ProxyRouter
import com.lilybloom.music.data.sources.SourceKind
import com.lilybloom.music.playback.AutoMixVisualFeed
import com.lilybloom.music.playback.EqLayout
import com.lilybloom.music.playback.EqualizerPreset
import com.lilybloom.music.ui.player.AutoMixArtworkPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json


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
