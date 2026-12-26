package com.lilybloom.music.lockscreen

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.BatteryManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.Space
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import coil3.SingletonImageLoader
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.lilybloom.music.R
import com.lilybloom.music.data.ArtworkSharpen
import com.lilybloom.music.data.lyrics.LYRIC_LINE_LEAD_BEYOND_WORD_MS
import com.lilybloom.music.data.lyrics.lyricActiveLineIndex
import com.lilybloom.music.data.lyrics.lyricLineActivationMs
import com.lilybloom.music.data.lyrics.lyricWordPositionMs
import com.lilybloom.music.data.lyrics.lyricSweepPositionMs
import com.lilybloom.music.data.lyrics.EmbeddedLyrics
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricsRepository
import com.lilybloom.music.data.lyrics.LyricsTranslation
import com.lilybloom.music.data.model.PLAYER_ART_MEMORY_CACHE_KEY_EXTRA
import com.lilybloom.music.data.model.PLAYER_ART_PX
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.widget.MediaWidgetActions
import com.lilybloom.music.widget.MediaWidgetSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Date
import java.util.Locale

/** One of the two lyric buttons tapped: translate or the romanization globe. */
internal fun AmbientActivity.toggleLyricMode(mode: AmbientLyricMode) {
    lyricMode = if (lyricMode == mode) AmbientLyricMode.ORIGINAL else mode
    AmbientPreferences.setLyricMode(this, lyricMode)
    modeAttempted.removeAll { it.endsWith("|$displayedMediaId") }
    lyricWindowKey = null
    updateLyricWindow()
    ensureModeLines()
    updateLyricButtons()
}

/** Romanized or translated lines for the displayed track. */
internal fun AmbientActivity.ensureModeLines() {
    if (lyricMode == AmbientLyricMode.ORIGINAL) {
        modeLoading = false
        updateLyricButtons()
        return
    }
    val id = displayedMediaId ?: return
    val cache = if (lyricMode == AmbientLyricMode.ROMANIZED) {
        romanizedByTrack
    } else {
        translatedByTrack
    }
    if (cache.containsKey(id)) {
        modeLoading = false
        lyricWindowKey = null
        updateLyricWindow()
        updateLyricButtons()
        return
    }
    val original = linesByTrack[id]
    if (original.isNullOrEmpty()) {
        modeLoading = false
        fetchLyricsIfNeeded(displayed, forceRetry = true)
        updateLyricButtons()
        return
    }
    val attemptKey = "$lyricMode|$id"
    if (attemptKey in modeAttempted) {
        modeLoading = false
        updateLyricButtons()
        return
    }
    modeAttempted += attemptKey
    modeLoading = true
    updateLyricButtons()
    val mode = lyricMode
    val target = AppSettings.translationLanguage.value
        .ifBlank { Locale.getDefault().toLanguageTag() }
    scope.launch {
        val converted: List<LyricLine>? = withContext(Dispatchers.IO) {
            runCatching {
                when (mode) {
                    AmbientLyricMode.ROMANIZED ->
                        when (val result = LyricsTranslation.romanize(id, original, target)) {
                            is LyricsTranslation.RomanizationResult.Romanized -> result.lines
                            LyricsTranslation.RomanizationResult.AlreadyRomanized -> null
                            LyricsTranslation.RomanizationResult.Unavailable -> null
                        }
                    AmbientLyricMode.TRANSLATED ->
                        when (val result = LyricsTranslation.translate(id, original, target)) {
                            is LyricsTranslation.Result.Translated -> result.lines
                            is LyricsTranslation.Result.SameLanguage -> null
                            LyricsTranslation.Result.Unavailable -> null
                        }
                    AmbientLyricMode.ORIGINAL -> null
                }
            }.getOrNull()
        }
        if (converted != null) {
            trimCache(cache)
            cache[id] = converted
        }
        if (displayedMediaId != id || lyricMode != mode) return@launch
        modeLoading = false
        if (converted == null) {
            lyricMode = AmbientLyricMode.ORIGINAL
            AmbientPreferences.setLyricMode(this@ensureModeLines, lyricMode)
        }
        lyricWindowKey = null
        updateLyricWindow()
        ensureModeLines()
        updateLyricButtons()
    }
}

/** Both lyric buttons' lit state and spoken labels follow the mode. */
internal fun AmbientActivity.updateLyricButtons() {
    if (!globeInitialized || !translateInitialized) return
    val loading = modeLoading
    translate.background = AmbientStyleRender.transportBackground(
        this, style, lit = lyricMode == AmbientLyricMode.TRANSLATED,
    )
    translate.alpha = if (loading && lyricMode == AmbientLyricMode.TRANSLATED) {
        0.55f
    } else {
        1f
    }
    translate.contentDescription = getString(
        when {
            loading && lyricMode == AmbientLyricMode.TRANSLATED ->
                R.string.ambient_lyrics_loading
            lyricMode == AmbientLyricMode.TRANSLATED ->
                R.string.ambient_lyrics_translated_on
            else -> R.string.ambient_lyrics_translated_off
        },
    )
    globe.background = AmbientStyleRender.transportBackground(
        this, style, lit = lyricMode == AmbientLyricMode.ROMANIZED,
    )
    globe.alpha = if (loading && lyricMode == AmbientLyricMode.ROMANIZED) {
        0.55f
    } else {
        1f
    }
    globe.contentDescription = getString(
        when {
            loading && lyricMode == AmbientLyricMode.ROMANIZED ->
                R.string.ambient_lyrics_loading
            lyricMode == AmbientLyricMode.ROMANIZED ->
                R.string.ambient_lyrics_romanized_on
            else -> R.string.ambient_lyrics_romanized_off
        },
    )
}
