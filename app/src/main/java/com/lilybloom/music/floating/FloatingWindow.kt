package com.lilybloom.music.floating

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.ComponentName
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.Spannable
import android.text.SpannableString
import android.text.TextPaint
import android.text.TextUtils
import android.text.style.BackgroundColorSpan
import android.text.style.CharacterStyle
import android.text.style.MaskFilterSpan
import android.text.style.RelativeSizeSpan
import android.text.style.TypefaceSpan
import android.text.style.UnderlineSpan
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.lilybloom.music.AppIcon
import com.lilybloom.music.AppLocale
import android.content.Intent
import com.lilybloom.music.MainActivity
import com.lilybloom.music.R
import com.lilybloom.music.data.lyrics.LYRIC_LINE_LEAD_BEYOND_WORD_MS
import com.lilybloom.music.data.lyrics.lyricLineActivationMs
import com.lilybloom.music.data.lyrics.lyricWordPositionMs
import com.lilybloom.music.data.lyrics.lyricSweepPositionMs
import com.lilybloom.music.data.lyrics.EmbeddedLyrics
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricMotionStyle
import com.lilybloom.music.data.lyrics.lyricMotionWordColor
import com.lilybloom.music.data.lyrics.rustTokenColor
import com.lilybloom.music.data.lyrics.rustTokens
import com.lilybloom.music.data.lyrics.sampleLyricMotion
import com.lilybloom.music.data.lyrics.sampleLyricMotionChar
import com.lilybloom.music.data.lyrics.syntheticLyricLineEndMs
import com.lilybloom.music.data.lyrics.syntheticLyricWords
import com.lilybloom.music.data.lyrics.LyricsRepository
import com.lilybloom.music.data.lyrics.LyricsTranslation
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.model.durationMillis
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.ThemeMode
import com.lilybloom.music.lockscreen.AmbientLyricMode
import com.lilybloom.music.lockscreen.AmbientPreferences
import com.lilybloom.music.playback.PlaybackService
import com.lilybloom.music.playback.StableSessionPlayer
import com.lilybloom.music.playback.toSong
import com.lilybloom.music.ui.fonts.ImportedFonts
import com.lilybloom.music.ui.fonts.globalTypeface
import com.lilybloom.music.widget.MediaWidgetSnapshot
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext


internal fun FloatingLyricsEngine.connectController() {
    val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
    val future = MediaController.Builder(context, token).buildAsync()
    controllerFuture = future
    future.addListener(
        {
            val connected = runCatching { future.get() }.getOrNull()
            if (connected != null && !destroyed) {
                controller = connected
                connected.addListener(playerListener)
                refresh()
            }
        },
        ContextCompat.getMainExecutor(context),
    )
}

internal fun FloatingLyricsEngine.overlayParams(width: Int, height: Int): WindowManager.LayoutParams =
    WindowManager.LayoutParams(
        width,
        height,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
        PixelFormat.TRANSLUCENT,
    ).apply { gravity = Gravity.TOP or Gravity.START }

internal fun FloatingLyricsEngine.addWindow(view: View?, params: WindowManager.LayoutParams?): Boolean {
    if (view == null || params == null) return false
    return runCatching { windowManager.addView(view, params) }.isSuccess
}

internal fun FloatingLyricsEngine.removeWindow(
    view: View?,
    added: Boolean,
    immediate: Boolean = false,
) {
    if (view != null && added) {
        runCatching {
            if (immediate) {
                windowManager.removeViewImmediate(view)
            } else {
                windowManager.removeView(view)
            }
        }
    }
}

internal fun FloatingLyricsEngine.updateWindow(view: View?, params: WindowManager.LayoutParams?, added: Boolean) {
    if (view != null && params != null && added) {
        runCatching { windowManager.updateViewLayout(view, params) }
    }
}

internal fun FloatingLyricsEngine.screenWidthPx(): Int = context.resources.displayMetrics.widthPixels

internal fun FloatingLyricsEngine.screenHeightPx(): Int = context.resources.displayMetrics.heightPixels

internal fun FloatingLyricsEngine.dp(value: Float): Int =
    (value * context.resources.displayMetrics.density).roundToInt()

/** A window's height for placement; the popup may wrap its content. */
internal fun FloatingLyricsEngine.effectiveHeight(params: WindowManager.LayoutParams): Int = when {
    params.height > 0 -> params.height
    (popupRoot?.height ?: 0) > 0 -> popupRoot!!.height
    else -> dp(430f)
}

internal fun FloatingLyricsEngine.pxToDp(px: Int): Int =
    (px / context.resources.displayMetrics.density).roundToInt()

/** Places a window by its centre fraction, kept wholly on screen. */
internal fun FloatingLyricsEngine.placeByCentre(
    params: WindowManager.LayoutParams,
    xFraction: Float,
    yFraction: Float,
) {
    val height = effectiveHeight(params)
    val maxX = (screenWidthPx() - params.width).coerceAtLeast(0)
    val maxY = (screenHeightPx() - height).coerceAtLeast(0)
    params.x = (xFraction * screenWidthPx() - params.width / 2f)
        .roundToInt().coerceIn(0, maxX)
    params.y = (yFraction * screenHeightPx() - height / 2f)
        .roundToInt().coerceIn(0, maxY)
}

internal fun FloatingLyricsEngine.centreFraction(params: WindowManager.LayoutParams): Pair<Float, Float> =
    (params.x + params.width / 2f) / screenWidthPx().coerceAtLeast(1) to
        (params.y + effectiveHeight(params) / 2f) /
        screenHeightPx().coerceAtLeast(1)
