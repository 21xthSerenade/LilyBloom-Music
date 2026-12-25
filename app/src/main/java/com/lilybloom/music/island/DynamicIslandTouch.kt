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

/** Gestures, all on the island window itself: a tap opens the capsule. */
internal fun DynamicIslandEngine.attachTouch(view: View) {
    val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    var downRawX = 0f
    var downRawY = 0f
    var downTime = 0L
    var startProgress = 0f
    var dragging = false
    var flicked = false
    var shadePulled = false
    var velocityTracker: VelocityTracker? = null
    var dragStartDy = 0f
    var dragStartProgress = 0f

    view.setOnTouchListener { _, event ->
        when (event.actionMasked) {
            MotionEvent.ACTION_OUTSIDE -> {
                if (expanded || progress > 0.001f) animateTo(0f)
                true
            }
            MotionEvent.ACTION_DOWN -> {
                if (idleSinceMs != null) {
                    idleSinceMs = android.os.SystemClock.elapsedRealtime()
                }
                cancelAnimation()
                downRawX = event.rawX
                downRawY = event.rawY
                downTime = event.eventTime
                startProgress = progress
                dragging = false
                flicked = false
                shadePulled = false
                scrubbing = false
                velocityTracker?.recycle()
                velocityTracker = VelocityTracker.obtain().also { it.addMovement(event) }
                if (expanded && progress > 0.9f) {
                    val seekBounds = controlBounds(seekView)
                    if (seekBounds != null &&
                        seekBounds.contains(event.x, event.y)
                    ) {
                        scrubbing = true
                        scrubFraction = seekFractionAt(event.x) ?: 0f
                        seekView?.fraction = scrubFraction
                        paintTimes(scrubFraction)
                    }
                }
                true
            }
            MotionEvent.ACTION_MOVE -> {
                velocityTracker?.addMovement(event)
                val dx = event.rawX - downRawX
                val dy = event.rawY - downRawY
                if (scrubbing && abs(dy) <= abs(dx) + touchSlop) {
                    scrubFraction = seekFractionAt(event.x) ?: scrubFraction
                    seekView?.fraction = scrubFraction
                    paintTimes(scrubFraction)
                    return@setOnTouchListener true
                }
                if (scrubbing && abs(dy) > dp(28f)) {
                    scrubbing = false
                    refresh()
                }
                if (!flicked && abs(dx) > dp(56f) && abs(dx) > abs(dy) * 1.4f) {
                    flicked = true
                    dragging = false
                    when (DynamicIslandPreferences.settings.value.flickAction) {
                        IslandFlickAction.CHANGE_TRACK -> {
                            if (dx < 0) {
                                controller?.seekToNextMediaItem()
                            } else {
                                controller?.seekToPreviousMediaItem()
                            }
                            prepareIfIdle()
                        }
                        IslandFlickAction.EXPAND_COLLAPSE -> {
                            animateTo(if (expanded) 0f else 1f)
                        }
                        IslandFlickAction.PLAY_PAUSE -> togglePlayPause()
                        IslandFlickAction.NONE -> Unit
                    }
                    view.performHapticFeedback(
                        android.view.HapticFeedbackConstants.KEYBOARD_TAP,
                    )
                    return@setOnTouchListener true
                }
                val dragAction = DynamicIslandPreferences.settings.value.dragAction
                if (!shadePulled && !scrubbing && dy > dp(190f) &&
                    abs(dy) > abs(dx) &&
                    dragAction != IslandDragAction.NONE
                ) {
                    shadePulled = true
                    dragging = false
                    if (shadeSupported) {
                        hideForShade()
                        openShade()
                    } else {
                        animateTo(0f)
                    }
                    return@setOnTouchListener true
                }
                if (!dragging && abs(dy) > touchSlop && abs(dy) > abs(dx) &&
                    DynamicIslandPreferences.settings.value.dragAction ==
                    IslandDragAction.EXPAND_COLLAPSE
                ) {
                    dragging = true
                    setMorphLayers(true)
                    dragStartDy = dy
                    dragStartProgress = progress
                }
                if (dragging) {
                    progress = (dragStartProgress +
                        (dy - dragStartDy) / dp(140f)).coerceIn(0f, 1f)
                    expanded = progress > 0.5f
                    if (!dragApplyPending) {
                        dragApplyPending = true
                        Choreographer.getInstance()
                            .postFrameCallback(dragApplyCallback)
                    }
                }
                true
            }
            MotionEvent.ACTION_UP -> {
                velocityTracker?.apply {
                    addMovement(event)
                    computeCurrentVelocity(1000)
                }
                val velocityY = velocityTracker?.yVelocity ?: 0f
                velocityTracker?.recycle()
                velocityTracker = null
                val dx = event.rawX - downRawX
                val dy = event.rawY - downRawY
                val isTap = abs(dx) <= touchSlop && abs(dy) <= touchSlop &&
                    event.eventTime - downTime < 500L
                if (dragApplyPending) {
                    Choreographer.getInstance()
                        .removeFrameCallback(dragApplyCallback)
                    dragApplyPending = false
                    applyProgress()
                }
                when {
                    shadePulled -> Unit
                    scrubbing -> {
                        scrubbing = false
                        if (lastDurationMs > 0L) {
                            controller?.seekTo(
                                (scrubFraction * lastDurationMs).toLong(),
                            )
                        }
                        animateTo(1f)
                    }
                    flicked -> {
                        if (DynamicIslandPreferences.settings.value.flickAction !=
                            IslandFlickAction.EXPAND_COLLAPSE
                        ) {
                            animateTo(if (startProgress > 0.5f) 1f else 0f)
                        }
                    }
                    dragging -> {
                        val target = when {
                            velocityY > dp(420f) -> 1f
                            velocityY < -dp(420f) -> 0f
                            progress > 0.45f -> 1f
                            else -> 0f
                        }
                        animateTo(target)
                    }
                    isTap && !expanded && progress <= 0.5f -> performTapAction()
                    isTap -> handleCardTap(event.x, event.y)
                    else -> animateTo(if (expanded) 1f else 0f)
                }
                true
            }
            MotionEvent.ACTION_CANCEL -> {
                velocityTracker?.recycle()
                velocityTracker = null
                scrubbing = false
                animateTo(if (startProgress > 0.5f) 1f else 0f)
                true
            }
            else -> true
        }
    }
}

/** The configured tap action, from the capsule. */
internal fun DynamicIslandEngine.performTapAction() {
    when (DynamicIslandPreferences.settings.value.tapAction) {
        IslandTapAction.EXPAND_COLLAPSE -> animateTo(1f)
        IslandTapAction.PLAY_PAUSE -> togglePlayPause()
        IslandTapAction.NEXT -> {
            controller?.seekToNextMediaItem()
            prepareIfIdle()
        }
        IslandTapAction.PREVIOUS -> {
            controller?.seekToPreviousMediaItem()
            prepareIfIdle()
        }
        IslandTapAction.OPEN_APP -> openApp()
        IslandTapAction.NONE -> Unit
    }
    if (!morphRunning) refresh()
}

/** Forwards a tap on the open card to the control drawn under it. */
internal fun DynamicIslandEngine.handleCardTap(x: Float, y: Float) {
    when {
        controlBounds(floatingButton)?.contains(x, y) == true -> {
            val result = FloatingLyricsController.toggle(context)
            if (result == FloatingToggleResult.NEEDS_PERMISSION) {
                FloatingGuideRequest.request()
                openApp()
            }
        }
        controlBounds(closeButton)?.contains(x, y) == true -> animateTo(0f)
        controlBounds(previousButton)?.contains(x, y) == true -> {
            controller?.seekToPreviousMediaItem()
            prepareIfIdle()
        }
        controlBounds(bigPlayPauseButton)?.contains(x, y) == true -> togglePlayPause()
        controlBounds(nextButton)?.contains(x, y) == true -> {
            controller?.seekToNextMediaItem()
            prepareIfIdle()
        }
        controlBounds(headerCover)?.contains(x, y) == true -> openApp()
        DynamicIslandPreferences.settings.value.tapAction ==
            IslandTapAction.EXPAND_COLLAPSE -> animateTo(0f)
        else -> performTapAction()
    }
    if (!morphRunning) refresh()
}

internal fun DynamicIslandEngine.openApp() {
    runCatching {
        context.startActivity(
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
        )
    }
}

internal fun DynamicIslandEngine.togglePlayPause() {
    val player = controller ?: return
    if (player.playWhenReady) {
        player.pause()
    } else {
        if (player.playbackState == Player.STATE_ENDED) player.seekTo(0L)
        prepareIfIdle()
        player.play()
    }
    refresh()
}

internal fun DynamicIslandEngine.prepareIfIdle() {
    val player = controller ?: return
    if (player.playbackState == Player.STATE_IDLE) player.prepare()
}
