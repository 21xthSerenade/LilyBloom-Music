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

internal fun AppSettings.setSmartVersionAlignmentImpl(value: Boolean) {
    smartVersionAlignment.value = value
    prefs.edit().putBoolean(KEY_SMART_VERSION_ALIGNMENT, value).apply()
}

internal fun AppSettings.setDisableBlendEffectsImpl(value: Boolean) {
    disableBlendEffects.value = value
    prefs.edit().putBoolean(KEY_DISABLE_BLEND_EFFECTS, value).apply()
}

internal fun AppSettings.setReduceDynamicBlurImpl(value: Boolean) {
    reduceDynamicBlur.value = value
    if (value) highPerformanceMode.value = false
    val editor = prefs.edit().putBoolean(KEY_REDUCE_BLUR, value)
    if (value) editor.putBoolean(KEY_HIGH_PERFORMANCE_MODE, false)
    editor.apply()
}

internal fun AppSettings.setReduceBlurBottomBarImpl(value: Boolean) {
    reduceBlurBottomBar.value = value
    prefs.edit().putBoolean(KEY_REDUCE_BLUR_BOTTOM_BAR, value).apply()
}

internal fun AppSettings.setBubbleGlassAliveImpl(value: Boolean) {
    bubbleGlassAlive.value = value
    prefs.edit().putBoolean(KEY_BUBBLE_GLASS_ALIVE, value).apply()
}

internal fun AppSettings.setReduceBlurDialogImpl(value: Boolean) {
    reduceBlurDialog.value = value
    prefs.edit().putBoolean(KEY_REDUCE_BLUR_DIALOG, value).apply()
}

internal fun AppSettings.setReduceBlurMenuImpl(value: Boolean) {
    reduceBlurMenu.value = value
    prefs.edit().putBoolean(KEY_REDUCE_BLUR_MENU, value).apply()
}

internal fun AppSettings.setReduceBlurTopBarImpl(value: Boolean) {
    reduceBlurTopBar.value = value
    prefs.edit().putBoolean(KEY_REDUCE_BLUR_TOP_BAR, value).apply()
}

internal fun AppSettings.setReduceBlurPopupImpl(value: Boolean) {
    reduceBlurPopup.value = value
    prefs.edit().putBoolean(KEY_REDUCE_BLUR_POPUP, value).apply()
}

internal fun AppSettings.setReduceBlurAuroraImpl(value: Boolean) {
    reduceBlurAurora.value = value
    prefs.edit().putBoolean(KEY_REDUCE_BLUR_AURORA, value).apply()
}

internal fun AppSettings.setLiquidGlassImpl(value: Boolean) {
    liquidGlass.value = value
    prefs.edit().putBoolean(KEY_LIQUID_GLASS, value).apply()
}

internal fun AppSettings.setGlassPerformanceImpl(value: Boolean) {
    glassPerformance.value = value
    prefs.edit().putBoolean(KEY_GLASS_PERFORMANCE, value).apply()
}

internal fun AppSettings.setProgressiveBlurImpl(value: Boolean) {
    progressiveBlur.value = value
    prefs.edit().putBoolean(KEY_PROGRESSIVE_BLUR, value).apply()
}

internal fun AppSettings.setHighPerformanceModeImpl(value: Boolean) {
    highPerformanceMode.value = value
    if (value) {
        reduceAnimation.value = false
        reduceDynamicBlur.value = false
    }
    val editor = prefs.edit().putBoolean(KEY_HIGH_PERFORMANCE_MODE, value)
    if (value) {
        editor.putBoolean(KEY_REDUCE_ANIMATION, false)
        editor.putBoolean(KEY_REDUCE_BLUR, false)
    }
    editor.apply()
}

internal fun AppSettings.setPerformanceRefreshRateImpl(value: Int) {
    val normalized = normalizePerformanceRefreshRate(value)
    performanceRefreshRate.value = normalized
    prefs.edit().putInt(KEY_PERFORMANCE_REFRESH_RATE, normalized).apply()
}


internal fun AppSettings.setGlassStageVideoBackgroundImpl(value: Boolean) {
    glassStageVideoBackground.value = value
    prefs.edit().putBoolean(KEY_GLASS_STAGE_VIDEO_BACKGROUND, value).apply()
}

internal fun AppSettings.setGlassStageLiquidPanelsImpl(value: Boolean) {
    glassStageLiquidPanels.value = value
    prefs.edit().putBoolean(KEY_GLASS_STAGE_LIQUID_PANELS, value).apply()
}
