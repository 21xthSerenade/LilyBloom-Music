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

/** The full-screen customizer over the ambient screen, built once. */
internal fun AmbientActivity.openCustomize() {
    val view = customizeView ?: AmbientCustomizeView(this).also { created ->
        created.visibility = View.GONE
        created.onDone = { closeCustomize() }
        created.onStyleChanged = { next -> style = next }
        rootLayout.addView(
            created,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        customizeView = created
    }
    hintView.visibility = View.GONE
    view.show(
        current = style,
        artworkBitmap = artworkBitmap,
        title = displayed.title,
        artist = displayed.artist,
        currentLyricLine = snapshot.lyricLine,
    )
    view.alpha = 0f
    view.translationY = dp(28).toFloat()
    view.animate().alpha(1f).translationY(0f).setDuration(260L).start()
}

internal fun AmbientActivity.closeCustomize() {
    val view = customizeView ?: return
    applyStyle()
    updateKenBurns()
    view.animate().alpha(0f).translationY(dp(28).toFloat())
        .setDuration(200L)
        .withEndAction { view.hide() }
        .start()
}

/** How ambient arrives, when the style asks for an entrance. */
internal fun AmbientActivity.playEntrance() {
    when (style.entranceStyle) {
        AmbientEntranceStyle.NONE -> Unit
        AmbientEntranceStyle.FADE -> {
            rootLayout.alpha = 0f
            rootLayout.animate().alpha(1f).setDuration(420L).start()
        }
        AmbientEntranceStyle.RISE -> {
            rootLayout.alpha = 0f
            rootLayout.translationY = dp(36).toFloat()
            rootLayout.animate().alpha(1f).translationY(0f)
                .setDuration(460L).start()
        }
    }
}

/** The gesture hint, shown on the first few appearances only. */
internal fun AmbientActivity.showGestureHint() {
    if (!style.longPressCustomize ||
        AmbientPreferences.hintShownCount(this) >= AmbientActivity.HINT_MAX_SHOWS
    ) {
        hintView.visibility = View.GONE
        return
    }
    AmbientPreferences.markHintShown(this)
    hintView.visibility = View.VISIBLE
    hintView.alpha = 0f
    hintView.animate().alpha(1f).setDuration(400L).start()
    handler.postDelayed({
        if (!isFinishing && !isDestroyed) {
            hintView.animate().alpha(0f).setDuration(600L)
                .withEndAction { hintView.visibility = View.GONE }
                .start()
        }
    }, AmbientActivity.HINT_VISIBLE_MS)
}

/** Leaves without a trace: the alert is cancelled and the whole ambient task removed. */
internal fun AmbientActivity.closeCleanly() {
    AmbientFullScreen.isShowing = false
    AmbientFullScreen.cancel(this)
    if (android.os.Build.VERSION.SDK_INT >= 21) {
        finishAndRemoveTask()
    } else {
        finish()
    }
}

// ---- layout ----

internal fun AmbientActivity.dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

/**
 * Ambient is the whole display: the status bar's clock and battery
 * duplicated the ambient clock and battery readout and collided
 * with the date and close button. Bars hide; a swipe reveals them
 * transiently, and the insets listener keeps content clear then.
 */
internal fun AmbientActivity.hideSystemBars() {
    WindowCompat.getInsetsController(window, window.decorView).apply {
        systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        hide(WindowInsetsCompat.Type.systemBars())
    }
}

/** Column padding that always clears the bars and the cutout. */
internal fun AmbientActivity.applyColumnPadding() {
    if (!::column.isInitialized) return
    val side = dp((28 * style.scale(style.edgePaddingPercent)).toInt())
    column.setPadding(
        side, topInsetPx + dp(28), side, bottomInsetPx + dp(26),
    )
    if (::closeButton.isInitialized) {
        (closeButton.layoutParams as FrameLayout.LayoutParams).apply {
            topMargin = topInsetPx + dp(12)
        }
        closeButton.requestLayout()
    }
    if (::batteryView.isInitialized) {
        (batteryView.layoutParams as FrameLayout.LayoutParams).apply {
            topMargin = topInsetPx + dp(16)
        }
        batteryView.requestLayout()
    }
}

/**
 * Sizes the transport row to the screen: seven fixed buttons at
 * design size total 344dp and overlapped each other inside the
 * glass pill on a 360dp phone. Buttons shrink together instead.
 */
internal fun AmbientActivity.fitTransport() {
    if (!::transportPanel.isInitialized) return
    val visible = transportButtons.filter { it.visibility != View.GONE }
    if (visible.isEmpty()) return
    val designPx = visible.sumOf { dp((it.tag as? Int) ?: 44) }
    val sidePx = dp((28 * style.scale(style.edgePaddingPercent)).toInt())
    val panelPadPx = if (style.glassEnabled) dp(28) else 0
    val availablePx = resources.displayMetrics.widthPixels -
        sidePx * 2 - panelPadPx
    val fit = AmbientStyleRender.fittedTransportScale(availablePx, designPx)
    for (button in visible) {
        val designDp = (button.tag as? Int) ?: 44
        val fittedDp = (designDp * fit).toInt().coerceAtLeast(32)
        button.layoutParams = LinearLayout.LayoutParams(
            dp(fittedDp), dp(fittedDp),
        )
        val pad = dp(fittedDp / 4)
        button.setPadding(pad, pad, pad, pad)
    }
}
