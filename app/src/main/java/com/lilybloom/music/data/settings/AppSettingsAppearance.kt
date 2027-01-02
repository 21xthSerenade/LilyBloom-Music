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


internal fun artworkCutoff(previous: Long): Long =
    maxOf(previous, AutoMixVisualFeed.state.value?.generation ?: 0L)

internal const val DEFAULT_PERFORMANCE_REFRESH_RATE = 120

internal fun normalizePerformanceRefreshRate(value: Int): Int =
    value.takeIf { it in 50..240 } ?: DEFAULT_PERFORMANCE_REFRESH_RATE

internal fun AppSettings.updateEffectiveSpotifyCanvasSettings() {
    effectiveSpotifyCanvasAutoHide.value = spotifyCanvasAutoHide.value && !disableSpotifyCanvas.value
    effectivePrioritizeSpotifyCanvas.value = prioritizeSpotifyCanvas.value && !disableSpotifyCanvas.value
}

internal fun AppSettings.setThemeModeImpl(value: ThemeMode) {
    themeMode.value = value
    prefs.edit().putString(KEY_THEME, value.name).apply()
}

internal fun AppSettings.setAppFontImpl(value: AppFont) {
    appFont.value = value
    prefs.edit().putString(KEY_APP_FONT, value.name).apply()
}

internal fun AppSettings.setReduceAnimationImpl(value: Boolean) {
    reduceAnimation.value = value
    if (value) highPerformanceMode.value = false
    val editor = prefs.edit().putBoolean(KEY_REDUCE_ANIMATION, value)
    if (value) editor.putBoolean(KEY_HIGH_PERFORMANCE_MODE, false)
    editor.apply()
}

internal fun AppSettings.setOnboardingCompleteImpl() {
    onboardingComplete.value = true
    prefs.edit().putBoolean(KEY_ONBOARDING_COMPLETE, true).apply()
}

internal fun AppSettings.setStopOnTaskRemovedImpl(value: Boolean) {
    stopOnTaskRemoved.value = value
    prefs.edit().putBoolean(KEY_STOP_ON_TASK_REMOVED, value).apply()
}

internal fun AppSettings.setHidePlayerHandleImpl(value: Boolean) {
    hidePlayerHandle.value = value
    prefs.edit().putBoolean(KEY_HIDE_PLAYER_HANDLE, value).apply()
}

internal fun AppSettings.setHideStatusBarInPlayerImpl(value: Boolean) {
    hideStatusBarInPlayer.value = value
    prefs.edit().putBoolean(KEY_HIDE_STATUS_BAR_IN_PLAYER, value).apply()
}

internal fun AppSettings.setHideSongStatusImpl(value: Boolean) {
    hideSongStatus.value = value
    prefs.edit().putBoolean(KEY_HIDE_SONG_STATUS, value).apply()
}

internal fun AppSettings.setHideLyricsPreviewImpl(value: Boolean) {
    hideLyricsPreview.value = value
    prefs.edit().putBoolean(KEY_HIDE_LYRICS_PREVIEW, value).apply()
}

internal fun AppSettings.setShowPlayerVolumeImpl(value: Boolean) {
    showPlayerVolume.value = value
    prefs.edit().putBoolean(KEY_SHOW_PLAYER_VOLUME, value).apply()
}

internal fun AppSettings.setLyricsCardLogoImpl(value: Boolean) {
    lyricsCardLogo.value = value
    prefs.edit().putBoolean(KEY_LYRICS_CARD_LOGO, value).apply()
}

internal fun AppSettings.setShowQueueHistoryImpl(value: Boolean) {
    showQueueHistory.value = value
    prefs.edit().putBoolean(KEY_SHOW_QUEUE_HISTORY, value).apply()
}

internal fun AppSettings.setSwipeToPlayNextImpl(value: Boolean) {
    swipeToPlayNext.value = value
    prefs.edit().putBoolean(KEY_SWIPE_TO_PLAY_NEXT, value).apply()
}

internal fun AppSettings.setDontRepeatSuggestionsImpl(value: Boolean) {
    dontRepeatSuggestions.value = value
    prefs.edit().putBoolean(KEY_DONT_REPEAT_SUGGESTIONS, value).apply()
}

internal fun AppSettings.setPreferMusicOnlyImpl(value: Boolean) {
    preferMusicOnly.value = value
    prefs.edit().putBoolean(KEY_PREFER_MUSIC_ONLY, value).apply()
}

internal fun AppSettings.setHideRecentsImpl(value: Boolean) {
    hideRecents.value = value
    prefs.edit().putBoolean(KEY_HIDE_RECENTS, value).apply()
}

internal fun AppSettings.setHideHomeVideosImpl(value: Boolean) {
    hideHomeVideos.value = value
    prefs.edit().putBoolean(KEY_HIDE_HOME_VIDEOS, value).apply()
}

internal fun AppSettings.setKaraokeFeatureImpl(value: Boolean) {
    karaokeFeature.value = value
    if (!value) karaokeEnabled.value = false
    prefs.edit().putBoolean(KEY_KARAOKE_FEATURE, value).apply()
}

internal fun AppSettings.setHomeSpeedDialImpl(value: Boolean) {
    homeSpeedDial.value = value
    prefs.edit().putBoolean(KEY_HOME_SPEED_DIAL, value).apply()
}

internal fun AppSettings.setHideTopPicksImpl(value: Boolean) {
    hideTopPicks.value = value
    prefs.edit().putBoolean(KEY_HIDE_TOP_PICKS, value).apply()
}

internal fun AppSettings.setHideHomeChipsImpl(value: Boolean) {
    hideHomeChips.value = value
    prefs.edit().putBoolean(KEY_HIDE_HOME_CHIPS, value).apply()
}

internal fun AppSettings.setHideHomeMoodsImpl(value: Boolean) {
    hideHomeMoods.value = value
    prefs.edit().putBoolean(KEY_HIDE_HOME_MOODS, value).apply()
}

internal fun AppSettings.setHomeLayoutImpl(layout: HomeLayout) {
    homeLayout.value = layout
    prefs.edit()
        .putString(KEY_HOME_LAYOUT, homeLayoutJson.encodeToString(HomeLayout.serializer(), layout))
        .apply()
}

internal fun AppSettings.setSquareVideoThumbnailsImpl(value: Boolean) {
    squareVideoThumbnails.value = value
    VideoThumbnails.square = value
    prefs.edit().putBoolean(KEY_SQUARE_VIDEO_THUMBNAILS, value).apply()
}

internal fun AppSettings.setFullBleedArtworkImpl(value: Boolean) {
    fullBleedArtwork.value = value
    prefs.edit().putBoolean(KEY_FULL_BLEED_ARTWORK, value).apply()
}

internal fun AppSettings.setVinylArtworkImpl(value: Boolean) {
    vinylArtwork.value = value
    prefs.edit().putBoolean(KEY_VINYL_ARTWORK, value).apply()
}

internal fun AppSettings.setVinylBeatPulseImpl(value: Boolean) {
    vinylBeatPulse.value = value
    prefs.edit().putBoolean(KEY_VINYL_BEAT_PULSE, value).apply()
}

internal fun AppSettings.setVinylRingShineImpl(value: Boolean) {
    vinylRingShine.value = value
    prefs.edit().putBoolean(KEY_VINYL_RING_SHINE, value).apply()
}

internal fun AppSettings.setVinylArtworkGlowImpl(value: Boolean) {
    vinylArtworkGlow.value = value
    prefs.edit().putBoolean(KEY_VINYL_ARTWORK_GLOW, value).apply()
}

internal fun AppSettings.setVinylRippleRingsImpl(value: Boolean) {
    vinylRippleRings.value = value
    prefs.edit().putBoolean(KEY_VINYL_RIPPLE_RINGS, value).apply()
}

internal fun AppSettings.setFullBleedDetailArtworkImpl(value: Boolean) {
    fullBleedDetailArtwork.value = value
    prefs.edit().putBoolean(KEY_FULL_BLEED_DETAIL_ARTWORK, value).apply()
}

internal fun AppSettings.setShowTotalDurationImpl(value: Boolean) {
    showTotalDuration.value = value
    prefs.edit().putBoolean(KEY_SHOW_TOTAL_DURATION, value).apply()
}

internal fun AppSettings.setPlayerThemeImpl(value: PlayerTheme) {
    playerTheme.value = value
    prefs.edit().putString(KEY_PLAYER_THEME, value.name).apply()
}

internal fun AppSettings.setLastPlayerScreenImpl(value: LastPlayerScreen) {
    if (lastPlayerScreen.value == value) return
    lastPlayerScreen.value = value
    prefs.edit().putString(KEY_LAST_PLAYER_SCREEN, value.name).apply()
}

internal fun AppSettings.setAudioCacheLimitBytesImpl(value: Long) {
    val clamped = clampCacheLimit(value)
    audioCacheLimitBytes.value = clamped
    prefs.edit().putLong(KEY_CACHE_LIMIT, clamped).apply()
}

internal fun AppSettings.setCoverSizeImpl(value: CoverSize) {
    coverSize.value = value
    prefs.edit().putString(KEY_COVER_SIZE, value.name).apply()
}

internal fun AppSettings.setCustomArtworkEnabledImpl(value: Boolean) {
    customArtworkEnabled.value = value
    prefs.edit().putBoolean(KEY_CUSTOM_ARTWORK_ENABLED, value).apply()
}

internal fun AppSettings.setCustomArtworkPathImpl(value: String) {
    customArtworkPath.value = value
    prefs.edit().putString(KEY_CUSTOM_ARTWORK_PATH, value).apply()
}

internal fun AppSettings.setSeekBarStyleImpl(value: SeekBarStyle) {
    seekBarStyle.value = value
    prefs.edit().putString(KEY_SEEK_BAR_STYLE, value.name).apply()
}

internal fun AppSettings.setVolumeBarStyleImpl(value: VolumeBarStyle) {
    volumeBarStyle.value = value
    prefs.edit().putString(KEY_VOLUME_BAR_STYLE, value.name).apply()
}

internal fun AppSettings.setTransportIconStyleImpl(value: TransportIconStyle) {
    transportIconStyle.value = value
    prefs.edit().putString(KEY_TRANSPORT_ICON_STYLE, value.name).apply()
}

internal fun AppSettings.setPlayerTitleAlignmentImpl(value: PlayerTitleAlignment) {
    playerTitleAlignment.value = value
    prefs.edit().putString(KEY_PLAYER_TITLE_ALIGNMENT, value.name).apply()
}

internal fun AppSettings.setPlayerTitleSizeImpl(value: PlayerTitleSize) {
    playerTitleSize.value = value
    prefs.edit().putString(KEY_PLAYER_TITLE_SIZE, value.name).apply()
}

internal fun AppSettings.setArtworkCornerStyleImpl(value: ArtworkCornerStyle) {
    artworkCornerStyle.value = value
    prefs.edit().putString(KEY_ARTWORK_CORNER_STYLE, value.name).apply()
}

internal fun AppSettings.setShowShuffleRepeatButtonsImpl(value: Boolean) {
    showShuffleRepeatButtons.value = value
    prefs.edit().putBoolean(KEY_SHOW_SHUFFLE_REPEAT_BUTTONS, value).apply()
}

internal fun AppSettings.setShowPlayerStatsImpl(value: Boolean) {
    showPlayerStats.value = value
    prefs.edit().putBoolean(KEY_SHOW_PLAYER_STATS, value).apply()
}
