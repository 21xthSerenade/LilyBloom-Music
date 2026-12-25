package com.lilybloom.music.island

import android.animation.ValueAnimator
import android.app.Activity
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Layout
import android.text.Spannable
import android.text.SpannableString
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.Choreographer
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.lilybloom.music.MainActivity
import com.lilybloom.music.R
import com.lilybloom.music.data.ArtworkPrefetch
import com.lilybloom.music.data.lyrics.lyricActiveLineIndex
import com.lilybloom.music.data.lyrics.lyricWordPositionMs
import com.lilybloom.music.data.lyrics.lyricSweepPositionMs
import com.lilybloom.music.data.lyrics.EmbeddedLyrics
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricsRepository
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.model.durationMillis
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.ThemeMode
import com.lilybloom.music.floating.FloatingGuideRequest
import com.lilybloom.music.floating.FloatingLyricsController
import com.lilybloom.music.floating.FloatingToggleResult
import com.lilybloom.music.playback.PlaybackService
import com.lilybloom.music.playback.toSong
import com.lilybloom.music.widget.MediaWidgetSnapshot
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** The shade is opening: the island leaves the screen entirely. */
internal fun DynamicIslandEngine.hideForShade() {
    idleHidden = false
    idleSinceMs = null
    if (shadeHidden) return
    shadeHidden = true
    cancelAnimation()
    expanded = false
    progress = 0f
    removeWindows()
}

/** The shade closed: the capsule returns, paused or playing. */
internal fun DynamicIslandEngine.restoreFromShade() {
    if (!shadeHidden) return
    shadeHidden = false
    idleHidden = false
    idleSinceMs = null
    refresh()
}

internal fun DynamicIslandEngine.collapse() {
    if (expanded || progress > 0.001f) animateTo(0f)
}

/** Cancels any running morph without snapping. */
internal fun DynamicIslandEngine.cancelAnimation() {
    animationGeneration++
    handler.removeCallbacksAndMessages(settleToken)
    Choreographer.getInstance().removeFrameCallback(morphFrameCallback)
    morphRunning = false
}

/** The system animator duration scale, cached briefly. */
internal fun DynamicIslandEngine.animatorScale(): Float {
    val now = android.os.SystemClock.elapsedRealtime()
    if (now - cachedAnimatorScaleAtMs >= 500L) {
        cachedAnimatorScaleAtMs = now
        cachedAnimatorScale = runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            )
        }.getOrDefault(1f)
    }
    return cachedAnimatorScale
}

internal fun DynamicIslandEngine.connectController() {
    runCatching {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                if (!destroyed) {
                    runCatching {
                        val connected = runCatching { future.get() }.getOrNull()
                        if (connected != null) {
                            controller = connected
                            connected.addListener(playerListener)
                            refresh()
                        }
                    }
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }
}

/** True when only placement or animation settings moved. */
internal fun DynamicIslandEngine.isGeometryOnlyChange(settings: DynamicIslandSettings): Boolean {
    val built = lastBuiltSettings ?: return false
    fun IslandStateStyle.placementOnly(other: IslandStateStyle) = copy(
        offsetXDp = other.offsetXDp,
        offsetYDp = other.offsetYDp,
        opacity = other.opacity,
        animationDurationMs = other.animationDurationMs,
        animationElasticity = other.animationElasticity,
    ) == other
    return built.copy(
        calibrationOffsetXDp = settings.calibrationOffsetXDp,
        calibrationOffsetYDp = settings.calibrationOffsetYDp,
        edgeOffsetDp = settings.edgeOffsetDp,
        reduceAnimation = settings.reduceAnimation,
        mini = settings.mini,
        expanded = settings.expanded,
    ) == settings &&
        built.mini.placementOnly(settings.mini) &&
        built.expanded.placementOnly(settings.expanded)
}
