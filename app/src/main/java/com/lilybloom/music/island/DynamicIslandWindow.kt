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
import com.lilybloom.music.island.DynamicIslandEngine.Companion.ACTION_TOGGLE_EXPANDED
import com.lilybloom.music.island.DynamicIslandEngine.Companion.ACTION_PLAY_PAUSE
import com.lilybloom.music.island.DynamicIslandEngine.Companion.ACTION_PREVIOUS
import com.lilybloom.music.island.DynamicIslandEngine.Companion.ACTION_NEXT

/** The one island window's parameters: exactly the island's current bounds on the camera. */
internal fun DynamicIslandEngine.islandWindowParams(): WindowManager.LayoutParams =
    WindowManager.LayoutParams(
        islandWidthPx.coerceAtLeast(1),
        islandHeightPx.coerceAtLeast(1),
        windowType,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_LAYOUT_ATTACHED_IN_DECOR or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        x = islandLeft
        y = islandTop
        title = "LilyBloom island"
        applyCutoutMode()
    }

/** The 1x1 probe window: touch-through, only there so the system reports the cutout and. */
internal fun DynamicIslandEngine.probeWindowParams(): WindowManager.LayoutParams =
    WindowManager.LayoutParams(
        1,
        1,
        windowType,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        x = 0
        y = 0
        title = "LilyBloom island probe"
        applyCutoutMode()
    }

internal fun DynamicIslandEngine.addWindows() {
    if (windowAdded || destroyed) return
    if (windowType == WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY &&
        !DynamicIslandHost.canDrawSystemOverlay(context)
    ) {
        return
    }
    try {
        val root = windowRoot ?: run { rebuild(); windowRoot } ?: return
        probeView?.let { probe ->
            probeAdded = runCatching {
                windowManager.addView(probe, probeWindowParams())
            }.isSuccess
        }
        val params = islandWindowParams()
        windowParams = params
        windowAdded = runCatching { windowManager.addView(root, params) }.isSuccess
        if (!windowAdded) {
            removeWindows()
            return
        }
        applyProgress()
    } catch (_: Exception) {
        runCatching { removeWindows() }
    }
}

internal fun DynamicIslandEngine.removeWindows() {
    runCatching { stopAurora() }
    if (morphRunning) {
        runCatching { cancelAnimation() }
        progress = if (expanded) 1f else 0f
    }
    setMorphLayers(false)
    Choreographer.getInstance().removeFrameCallback(dragApplyCallback)
    dragApplyPending = false
    lastAppliedWindowAdded = null
    windowRoot?.let { if (windowAdded) runCatching { windowManager.removeView(it) } }
    windowAdded = false
    probeView?.let { if (probeAdded) runCatching { windowManager.removeView(it) } }
    probeAdded = false
}

/** Moves and resizes the one island window to the island's current bounds. */
internal fun DynamicIslandEngine.syncIslandWindow() {
    if (!windowAdded) return
    val root = windowRoot ?: return
    val params = windowParams ?: return
    if (params.x == islandLeft && params.y == islandTop &&
        params.width == islandWidthPx && params.height == islandHeightPx
    ) {
        return
    }
    params.x = islandLeft
    params.y = islandTop
    params.width = islandWidthPx
    params.height = islandHeightPx
    runCatching { windowManager.updateViewLayout(root, params) }
}

/** The island window's accessibility actions: the drawn controls are not clickable. */
internal fun DynamicIslandEngine.attachAccessibility(view: View) {
    view.accessibilityDelegate = object : View.AccessibilityDelegate() {
        override fun onInitializeAccessibilityNodeInfo(
            host: View,
            info: android.view.accessibility.AccessibilityNodeInfo,
        ) {
            super.onInitializeAccessibilityNodeInfo(host, info)
            info.addAction(
                android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(
                    ACTION_TOGGLE_EXPANDED,
                    context.getString(
                        if (expanded) {
                            R.string.dynamic_island_collapse
                        } else {
                            R.string.dynamic_island_expand
                        },
                    ),
                ),
            )
            info.addAction(
                android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(
                    ACTION_PLAY_PAUSE,
                    context.getString(
                        if (lastPlaying == true) R.string.pause else R.string.play,
                    ),
                ),
            )
            info.addAction(
                android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(
                    ACTION_PREVIOUS,
                    context.getString(R.string.dynamic_island_previous),
                ),
            )
            info.addAction(
                android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(
                    ACTION_NEXT,
                    context.getString(R.string.dynamic_island_next),
                ),
            )
        }

        override fun performAccessibilityAction(
            host: View,
            action: Int,
            args: Bundle?,
        ): Boolean = when (action) {
            ACTION_TOGGLE_EXPANDED -> {
                animateTo(if (expanded) 0f else 1f)
                true
            }
            ACTION_PLAY_PAUSE -> {
                togglePlayPause()
                true
            }
            ACTION_PREVIOUS -> {
                controller?.seekToPreviousMediaItem()
                prepareIfIdle()
                true
            }
            ACTION_NEXT -> {
                controller?.seekToNextMediaItem()
                prepareIfIdle()
                true
            }
            else -> super.performAccessibilityAction(host, action, args)
        }
    }
}

/** Bounds of a drawn control in island coordinates, for tap forwarding. */
internal fun DynamicIslandEngine.controlBounds(view: View?): RectF? {
    val island = islandBox ?: return null
    val target = view ?: return null
    if (target.width == 0 || target.height == 0) return null
    val islandLoc = IntArray(2)
    val targetLoc = IntArray(2)
    island.getLocationInWindow(islandLoc)
    target.getLocationInWindow(targetLoc)
    val left = (targetLoc[0] - islandLoc[0]).toFloat()
    val top = (targetLoc[1] - islandLoc[1]).toFloat()
    return RectF(left, top, left + target.width, top + target.height)
}

internal fun DynamicIslandEngine.seekFractionAt(x: Float): Float? {
    val bounds = controlBounds(seekView) ?: return null
    if (bounds.width() <= 0f) return null
    return ((x - bounds.left) / bounds.width()).coerceIn(0f, 1f)
}
