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
import com.lilybloom.music.floating.FloatingLyricsEngine.Companion.BUBBLE_SIZE_DP
import com.lilybloom.music.floating.FloatingLyricsEngine.Companion.WRAP

/** Dragging the header moves the popup; the place is remembered. */
internal fun FloatingLyricsEngine.attachPopupDrag(header: LinearLayout) {
    val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    var downRawX = 0f
    var downRawY = 0f
    var startX = 0
    var startY = 0
    var dragging = false
    header.setOnTouchListener { _, event ->
        val params = popupParams ?: return@setOnTouchListener false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (popupClosing) return@setOnTouchListener false
                downRawX = event.rawX
                downRawY = event.rawY
                startX = params.x
                startY = params.y
                dragging = false
                true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - downRawX
                val dy = event.rawY - downRawY
                if (!dragging && abs(dx) + abs(dy) > touchSlop) dragging = true
                if (dragging) {
                    params.x = (startX + dx).roundToInt()
                    params.y = (startY + dy).roundToInt()
                    clampPopupOnScreen(params)
                    updateWindow(popupRoot, params, popupAdded)
                    placeBubbleAtPopupCorner()
                }
                dragging
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragging) {
                    val (xFraction, yFraction) = centreFraction(params)
                    val bubble = bubbleParams
                    val (bubbleX, bubbleY) = if (bubble != null) {
                        centreFraction(bubble)
                    } else {
                        xFraction to yFraction
                    }
                    FloatingLyricsPreferences.updateStyle(context) {
                        it.copy(
                            popupXFraction = xFraction,
                            popupYFraction = yFraction,
                            bubbleXFraction = bubbleX,
                            bubbleYFraction = bubbleY,
                        )
                    }
                }
                dragging = false
                true
            }
            else -> false
        }
    }
}

/** Sizes the popup window from the saved style and switches the inside between wrapping. */
internal fun FloatingLyricsEngine.applyPopupSize(style: FloatingStyle): Boolean {
    val params = popupParams ?: return false
    val maxWidthPx = (screenWidthPx() - dp(38f)).coerceAtLeast(dp(200f))
    val widthPx = dp(style.widthDp.toFloat()).coerceAtMost(maxWidthPx)
    val heightPx = if (style.heightDp > 0) {
        dp(style.heightDp.toFloat())
            .coerceAtMost((screenHeightPx() - dp(38f)).coerceAtLeast(dp(200f)))
    } else {
        WRAP
    }
    val widthChanged = abs(params.width - widthPx) > 1
    val heightChanged = if (heightPx == WRAP || params.height == WRAP) {
        params.height != heightPx
    } else {
        abs(params.height - heightPx) > 1
    }
    if (widthChanged) params.width = widthPx
    if (heightChanged) params.height = heightPx
    val changed = widthChanged || heightChanged
    applyPopupLayoutMode(explicitHeight = heightPx != WRAP)
    return changed
}

/** Explicit height: content and panel fill the window and the lyric column absorbs the. */
internal fun FloatingLyricsEngine.applyPopupLayoutMode(explicitHeight: Boolean) {
    popupContent?.let { content ->
        val target = if (explicitHeight) {
            ViewGroup.LayoutParams.MATCH_PARENT
        } else {
            ViewGroup.LayoutParams.WRAP_CONTENT
        }
        val params = content.layoutParams as? FrameLayout.LayoutParams
        if (params != null && params.height != target) {
            params.height = target
            content.requestLayout()
        }
    }
    for (panel in listOf(playerPanel)) {
        val params = panel?.layoutParams as? LinearLayout.LayoutParams
            ?: continue
        val target = if (explicitHeight) {
            ViewGroup.LayoutParams.MATCH_PARENT
        } else {
            ViewGroup.LayoutParams.WRAP_CONTENT
        }
        if (params.height != target) {
            params.height = target
            panel.requestLayout()
        }
    }
    lyricContainer?.let { lyrics ->
        val params = lyrics.layoutParams as? LinearLayout.LayoutParams
        val targetHeight = if (explicitHeight) {
            0
        } else {
            ViewGroup.LayoutParams.WRAP_CONTENT
        }
        val weight = if (explicitHeight) 1f else 0f
        if (params != null &&
            (params.height != targetHeight || params.weight != weight)
        ) {
            params.height = targetHeight
            params.weight = weight
            lyrics.requestLayout()
        }
    }
}

/** Dragging the corner handle resizes the card. */
internal fun FloatingLyricsEngine.attachResizeHandle(handle: FloatingResizeHandleView) {
    var downRawX = 0f
    var downRawY = 0f
    var startX = 0
    var startY = 0
    var startWidth = 0
    var startHeight = 0
    var moved = false
    handle.setOnTouchListener { _, event ->
        val params = popupParams ?: return@setOnTouchListener false
        val root = popupRoot ?: return@setOnTouchListener false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!popupOpen || popupClosing) {
                    return@setOnTouchListener false
                }
                popupResizing = true
                moved = false
                handle.dragging = true
                handle.parent?.requestDisallowInterceptTouchEvent(true)
                downRawX = event.rawX
                downRawY = event.rawY
                startX = params.x
                startY = params.y
                startWidth = params.width
                startHeight = if (params.height > 0) {
                    params.height
                } else {
                    root.height
                }
                true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!popupResizing) return@setOnTouchListener false
                val margin = dp(6f)
                val cornerRoom = dp(BUBBLE_SIZE_DP / 2f)
                val maxWidth = minOf(
                    dp(FloatingStyle.MAX_WIDTH_DP.toFloat()),
                    (screenWidthPx() - cornerRoom - margin)
                        .coerceAtLeast(dp(200f)),
                )
                val minWidth = dp(FloatingStyle.MIN_WIDTH_DP.toFloat())
                    .coerceAtMost(maxWidth)
                val maxHeight = minOf(
                    dp(FloatingStyle.MAX_HEIGHT_DP.toFloat()),
                    (screenHeightPx() - cornerRoom - margin)
                        .coerceAtLeast(dp(200f)),
                )
                val targetRight = startX + startWidth +
                    (event.rawX - downRawX)
                val width = (targetRight - startX).roundToInt()
                    .coerceIn(minWidth, maxWidth)
                val x = (targetRight - width).roundToInt().coerceIn(
                    cornerRoom,
                    (screenWidthPx() - margin - width)
                        .coerceAtLeast(cornerRoom),
                )
                val minHeight = dp(FloatingStyle.MIN_HEIGHT_DP.toFloat())
                    .coerceAtMost(maxHeight)
                val targetBottom = startY + startHeight +
                    (event.rawY - downRawY)
                val height = (targetBottom - startY).roundToInt()
                    .coerceIn(minHeight, maxHeight)
                val y = (targetBottom - height).roundToInt().coerceIn(
                    cornerRoom,
                    (screenHeightPx() - margin - height)
                        .coerceAtLeast(cornerRoom),
                )
                if (x != params.x || y != params.y ||
                    width != params.width || height != params.height
                ) {
                    if (!moved) {
                        applyPopupLayoutMode(explicitHeight = true)
                    }
                    moved = true
                    params.x = x
                    params.y = y
                    params.width = width
                    params.height = height
                    updateWindow(root, params, popupAdded)
                    placeBubbleAtPopupCorner()
                    refreshLyricsForSize()
                }
                true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val wasResizing = popupResizing
                popupResizing = false
                handle.dragging = false
                if (wasResizing && moved) {
                    val (xFraction, yFraction) = centreFraction(params)
                    val bubble = bubbleParams
                    val (bubbleX, bubbleY) = if (bubble != null) {
                        centreFraction(bubble)
                    } else {
                        xFraction to yFraction
                    }
                    FloatingLyricsPreferences.updateStyle(context) {
                        it.copy(
                            widthDp = pxToDp(params.width),
                            heightDp = pxToDp(params.height),
                            popupXFraction = xFraction,
                            popupYFraction = yFraction,
                            bubbleXFraction = bubbleX,
                            bubbleYFraction = bubbleY,
                        )
                    }
                }
                moved = false
                true
            }
            else -> false
        }
    }
}

internal fun FloatingLyricsEngine.togglePopup() {
    if (popupOpen && !popupClosing) closePopup() else openPopup()
}

/** Keeps the card where its corner bubble stays whole on screen. */
internal fun FloatingLyricsEngine.clampPopupOnScreen(params: WindowManager.LayoutParams) {
    val cornerRoom = dp(BUBBLE_SIZE_DP / 2f)
    val maxX = (screenWidthPx() - params.width - dp(6f))
        .coerceAtLeast(cornerRoom)
    params.x = params.x.coerceIn(cornerRoom, maxX)
    val maxY = (screenHeightPx() - dp(120f)).coerceAtLeast(cornerRoom)
    params.y = params.y.coerceIn(cornerRoom, maxY)
}

/** Rests the bubble with its centre on the popup's top-left corner. */
internal fun FloatingLyricsEngine.placeBubbleAtPopupCorner() {
    val bubble = bubbleParams ?: return
    val popup = popupParams ?: return
    val targetX = (popup.x - bubble.width / 2).coerceIn(
        0, (screenWidthPx() - bubble.width).coerceAtLeast(0),
    )
    val targetY = (popup.y - bubble.height / 2).coerceIn(
        0, (screenHeightPx() - bubble.height).coerceAtLeast(0),
    )
    if (bubble.x == targetX && bubble.y == targetY) return
    bubble.x = targetX
    bubble.y = targetY
    updateWindow(bubbleRoot, bubble, bubbleAdded)
}

/** Stops the transition animator without letting its end listener act. */
internal fun FloatingLyricsEngine.cancelPopupAnimator() {
    popupAnimator?.apply {
        removeAllUpdateListeners()
        removeAllListeners()
        cancel()
    }
    popupAnimator = null
}

/** The one smooth motion, opening or folding. */
internal fun FloatingLyricsEngine.animatePopupTransition(opening: Boolean, generation: Int) {
    val root = popupRoot ?: return
    val bubble = bubbleParams
    val popup = popupParams
    val startAlpha = root.alpha
    val targetAlpha = if (opening) 1f else 0f
    val cornerX = if (bubble != null && popup != null) {
        (popup.x - bubble.width / 2).coerceIn(
            0, (screenWidthPx() - bubble.width).coerceAtLeast(0),
        )
    } else {
        0
    }
    val cornerY = if (bubble != null && popup != null) {
        (popup.y - bubble.height / 2).coerceIn(
            0, (screenHeightPx() - bubble.height).coerceAtLeast(0),
        )
    } else {
        0
    }
    val offsetX = if (bubble != null) bubble.x - cornerX else 0
    val offsetY = if (bubble != null) bubble.y - cornerY else 0
    root.setLayerType(View.LAYER_TYPE_HARDWARE, null)
    val baseDurationMs = 240L
    val distance = abs(targetAlpha - startAlpha).coerceIn(0f, 1f)
    cancelPopupAnimator()
    popupAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = (baseDurationMs * distance).roundToInt()
            .toLong().coerceIn(100L, baseDurationMs)
        interpolator = LinearInterpolator()
        addUpdateListener { animator ->
            if (generation != popupTransition) return@addUpdateListener
            val fraction = animator.animatedValue as Float
            root.alpha = startAlpha + (targetAlpha - startAlpha) * fraction
            if (bubble != null && popup != null && bubbleAdded &&
                (offsetX != 0 || offsetY != 0)
            ) {
                val eased = (cos((fraction + 1f) * PI.toFloat()) / 2f + 0.5f)
                val nowCornerX = (popup.x - bubble.width / 2).coerceIn(
                    0, (screenWidthPx() - bubble.width).coerceAtLeast(0),
                )
                val nowCornerY = (popup.y - bubble.height / 2).coerceIn(
                    0, (screenHeightPx() - bubble.height).coerceAtLeast(0),
                )
                val x = (nowCornerX + offsetX * (1f - eased))
                    .roundToInt()
                val y = (nowCornerY + offsetY * (1f - eased))
                    .roundToInt()
                if (x != bubble.x || y != bubble.y) {
                    bubble.x = x
                    bubble.y = y
                    updateWindow(bubbleRoot, bubble, bubbleAdded)
                }
            }
        }
        addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                if (generation != popupTransition) return
                popupAnimator = null
                root.alpha = targetAlpha
                if (opening) {
                    root.setLayerType(View.LAYER_TYPE_NONE, null)
                }
                if (!opening) {
                    removeWindow(popupRoot, popupAdded, immediate = true)
                    popupAdded = false
                    popupClosing = false
                    root.setLayerType(View.LAYER_TYPE_NONE, null)
                    placeBubbleAtPopupCorner()
                    if (popupStyleDirty) {
                        popupStyleDirty = false
                        applyStyle()
                    }
                }
            }
        })
        start()
    }
}

/** Overlay windows stack in the order they were added, and the bubble was added first. */
internal fun FloatingLyricsEngine.raiseBubbleAbovePopup() {
    if (!bubbleAdded) return
    removeWindow(bubbleRoot, bubbleAdded, immediate = true)
    bubbleAdded = addWindow(bubbleRoot, bubbleParams)
}

internal fun FloatingLyricsEngine.openPopup() {
    val root = popupRoot ?: return
    val params = popupParams ?: return
    val generation = ++popupTransition
    val reopening = popupAdded
    popupClosing = false
    cancelPopupAnimator()
    val style = FloatingLyricsPreferences.style.value
    if (reopening) {
        if (popupStyleDirty) {
            popupStyleDirty = false
            if (applyPopupSize(style)) {
                clampPopupOnScreen(params)
                updateWindow(root, params, popupAdded)
                placeBubbleAtPopupCorner()
            }
            artworkBitmap?.let { coverView?.setImageBitmap(it) }
            applyPopupBackground()
            applyFonts()
            lyricRenderKey = ""
        }
        applyTouchThrough()
    } else {
        cancelLyricLineTransition()
        playerPanel?.visibility = View.VISIBLE
        applyPopupSize(style)
        placeByCentre(params, style.popupXFraction, style.popupYFraction)
        clampPopupOnScreen(params)
        popupStyleDirty = false
        artworkBitmap?.let { coverView?.setImageBitmap(it) }
        applyPopupBackground()
        applyFonts()
        applyTouchThrough()
        root.alpha = 0f
        root.scaleX = 1f
        root.scaleY = 1f
        popupAdded = addWindow(root, params)
        if (popupAdded) raiseBubbleAbovePopup()
    }
    popupOpen = popupAdded
    if (!popupOpen) return
    bubbleIcon?.setImageResource(AppIcon.current(context).iconRes)
    animatePopupTransition(opening = true, generation = generation)
    if (!reopening) lyricRenderKey = ""
    fetchLyricsIfNeeded(song, forceRetry = true)
    refresh()
}

internal fun FloatingLyricsEngine.closePopup() {
    if (!popupAdded) {
        popupOpen = false
        popupClosing = false
        return
    }
    if (popupClosing) return
    val generation = ++popupTransition
    popupOpen = false
    popupClosing = true
    resetLyricScroll()
    scrubbing = false
    popupResizing = false
    resizeHandle?.dragging = false
    animatePopupTransition(opening = false, generation = generation)
}

/** Removes the popup at once, leaving no transition behind. */
internal fun FloatingLyricsEngine.finishPopupImmediately() {
    popupTransition++
    popupOpen = false
    popupClosing = false
    popupResizing = false
    resizeHandle?.dragging = false
    cancelPopupAnimator()
    cancelLyricLineTransition()
    removeWindow(popupRoot, popupAdded, immediate = true)
    popupAdded = false
    popupRoot?.setLayerType(View.LAYER_TYPE_NONE, null)
}

/** The gear: Floating lyrics settings live in the app's Settings page alone. */
internal fun FloatingLyricsEngine.openFloatingSettings() {
    FloatingSettingsRequest.request()
    closePopup()
    runCatching {
        context.startActivity(
            Intent(context, MainActivity::class.java)
                .addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP,
                )
                .putExtra(FloatingSettingsRequest.EXTRA_OPEN_SETTINGS, true),
        )
    }
}

/** Touch-through lock rides the window flags, nothing else moves. */
internal fun FloatingLyricsEngine.applyTouchThrough() {
    val params = popupParams ?: return
    val locked = FloatingLyricsPreferences.style.value.lockTouchThrough
    val target = if (locked) {
        params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
    } else {
        params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
    }
    if (target == params.flags) return
    params.flags = target
    updateWindow(popupRoot, params, popupAdded)
}
