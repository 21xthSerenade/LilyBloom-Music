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

internal fun AppSettings.setLyricsBlurImpl(value: Boolean) {
    lyricsBlur.value = value
    prefs.edit().putBoolean(KEY_LYRICS_BLUR, value).apply()
}

internal fun AppSettings.setLyricsOffsetMsImpl(value: Int) {
    val normalized = value.coerceIn(MIN_LYRICS_OFFSET_MS, MAX_LYRICS_OFFSET_MS)
    if (lyricsOffsetMs.value == normalized) return
    lyricsOffsetMs.value = normalized
    prefs.edit().putInt(KEY_LYRICS_OFFSET_MS, normalized).apply()
}

internal fun AppSettings.setLyricMotionStyleImpl(value: LyricMotionStyle) {
    if (lyricMotionStyle.value == value) return
    lyricMotionStyle.value = value
    prefs.edit().putString(KEY_LYRIC_MOTION_STYLE, value.name).apply()
}

internal fun AppSettings.setLyricCodeTiltPercentImpl(value: Int) {
    val normalized = value.coerceIn(-100, 100)
    if (lyricCodeTiltPercent.value == normalized) return
    lyricCodeTiltPercent.value = normalized
    prefs.edit().putInt(KEY_LYRIC_CODE_TILT_PERCENT, normalized).apply()
}

internal fun AppSettings.setLyricCodeDepthPercentImpl(value: Int) {
    val normalized = value.coerceIn(-100, 100)
    if (lyricCodeDepthPercent.value == normalized) return
    lyricCodeDepthPercent.value = normalized
    prefs.edit().putInt(KEY_LYRIC_CODE_DEPTH_PERCENT, normalized).apply()
}

internal fun AppSettings.setLyricCodeCameraImpl(
    value: com.lilybloom.music.ui.lyricvideo.LyricCodeCamera,
) {
    if (lyricCodeCamera.value == value) return
    lyricCodeCamera.value = value
    prefs.edit().putString(KEY_LYRIC_CODE_CAMERA, value.name).apply()
}

internal fun AppSettings.setTranslationLanguageImpl(value: String) {
    val kept = value.takeUnless { it == "iw" || it == "he" }.orEmpty()
    translationLanguage.value = kept
    prefs.edit().putString(KEY_TRANSLATION_LANGUAGE, kept).apply()
}

internal fun AppSettings.setSyncedLyricsImpl(value: Boolean) {
    syncedLyrics.value = value
    prefs.edit().putBoolean(KEY_SYNCED_LYRICS, value).apply()
}

internal fun AppSettings.setLyricsSourcesImpl(value: Set<LyricsSource>) {
    lyricsSources.value = value
    prefs.edit()
        .putString(KEY_LYRICS_SOURCES, value.joinToString(",") { it.name })
        .putString(KEY_LYRICS_SOURCES_SEEN, LyricsSource.offered.joinToString(",") { it.name })
        .apply()
}

/** Stored as a joined list of names rather than a string set. */
internal fun AppSettings.readLyricsSources(): Set<LyricsSource> {
    val stored = prefs.getString(KEY_LYRICS_SOURCES, null)
        ?: return LyricsSource.offered.toSet()
    val chosen = stored.split(",").toSources()
    val seen = prefs.getString(KEY_LYRICS_SOURCES_SEEN, null)
        ?.split(",")?.toSources()
        ?: LEGACY_SOURCES
    return (chosen + LyricsSource.entries.filter { it !in seen }).filterNot { it.hidden }.toSet()
}

internal fun AppSettings.setLyricsSourceOrderImpl(value: List<LyricsSource>) {
    lyricsSourceOrder.value = value
    prefs.edit().putString(KEY_LYRICS_SOURCE_ORDER, value.joinToString(",") { it.name }).apply()
}

/** A named source dropped from the stored order. */
internal fun AppSettings.readLyricsSourceOrder(): List<LyricsSource> {
    val stored = prefs.getString(KEY_LYRICS_SOURCE_ORDER, null)
        ?: return LyricsSource.offered
    val saved = stored.split(",")
        .mapNotNull { name -> LyricsSource.entries.firstOrNull { it.name == name } }
    return LyricsSource.ordered(saved)
}

internal fun AppSettings.setPrioritizeSyllableSyncImpl(value: Boolean) {
    prioritizeSyllableSync.value = value
    prefs.edit().putBoolean(KEY_PRIORITIZE_SYLLABLE_SYNC, value).apply()
}

internal fun AppSettings.resetLyricsSourceSettingsImpl() {
    setLyricsSources(LyricsSource.offered.toSet())
    setLyricsSourceOrder(LyricsSource.offered)
    setPrioritizeSyllableSync(false)
}

internal fun AppSettings.setAnimatedCanvasImpl(value: Boolean) {
    animatedCanvas.value = value
    prefs.edit().putBoolean(KEY_ANIMATED_CANVAS, value).apply()
}

internal fun AppSettings.setDisableArtistVideoImpl(value: Boolean) {
    disableArtistVideo.value = value
    prefs.edit().putBoolean(KEY_DISABLE_ARTIST_VIDEO, value).apply()
}

internal fun AppSettings.setCanvasOverCellularImpl(value: Boolean) {
    canvasOverCellular.value = value
    prefs.edit().putBoolean(KEY_CANVAS_OVER_CELLULAR, value).apply()
}

internal fun AppSettings.setDisableSpotifyCanvasImpl(value: Boolean) {
    disableSpotifyCanvas.value = value
    updateEffectiveSpotifyCanvasSettings()
    prefs.edit().putBoolean(KEY_DISABLE_SPOTIFY_CANVAS, value).apply()
}

internal fun AppSettings.setSpotifyCanvasAutoHideImpl(value: Boolean) {
    spotifyCanvasAutoHide.value = value
    updateEffectiveSpotifyCanvasSettings()
    prefs.edit().putBoolean(KEY_SPOTIFY_CANVAS_AUTO_HIDE, value).apply()
}

internal fun AppSettings.setPrioritizeSpotifyCanvasImpl(value: Boolean) {
    prioritizeSpotifyCanvas.value = value
    updateEffectiveSpotifyCanvasSettings()
    prefs.edit().putBoolean(KEY_PRIORITIZE_SPOTIFY_CANVAS, value).apply()
}

internal fun AppSettings.setSignatureApiEnabledImpl(value: Boolean) {
    signatureApiEnabled.value = value
    prefs.edit().putBoolean(KEY_SIGNATURE_API_ENABLED, value).apply()
}

internal fun AppSettings.setSignatureApiUrlImpl(value: String) {
    val normalized = normalizeSignatureApiUrl(value)
    signatureApiUrl.value = normalized
    prefs.edit().putString(KEY_SIGNATURE_API_URL, normalized).apply()
}

internal fun AppSettings.normalizeSignatureApiUrlImpl(raw: String): String =
    raw.trim().trimEnd('/').take(500)
