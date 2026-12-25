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
import com.lilybloom.music.floating.FloatingLyricsEngine.Companion.DISMISS_SIZE_DP
import com.lilybloom.music.floating.FloatingLyricsEngine.Companion.LONG_PRESS_MS
import com.lilybloom.music.floating.FloatingLyricsEngine.Companion.TAP_MAX_MS


internal fun FloatingLyricsEngine.buildBubble() {
    val size = dp(BUBBLE_SIZE_DP)
    val icon = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        setImageResource(AppIcon.current(context).iconRes)
        clipToOutline = true
        outlineProvider = circleOutline()
        contentDescription = context.getString(R.string.floating_lyrics)
        layoutParams = FrameLayout.LayoutParams(dp(48f), dp(48f), Gravity.CENTER)
    }
    bubbleIcon = icon
    val root = FrameLayout(context).apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0xE61C1E24.toInt())
            setStroke(dp(1f), 0x33FFFFFF)
        }
        elevation = dp(6f).toFloat()
        addView(icon)
    }
    bubbleRoot = root
    val params = overlayParams(size, size)
    val style = FloatingLyricsPreferences.style.value
    placeByCentre(params, style.bubbleXFraction, style.bubbleYFraction)
    bubbleParams = params
    attachBubbleTouch(root)
}

internal fun FloatingLyricsEngine.circleOutline() = object : android.view.ViewOutlineProvider() {
    override fun getOutline(view: View, outline: android.graphics.Outline) {
        outline.setOval(0, 0, view.width, view.height)
    }
}

internal fun FloatingLyricsEngine.roundedOutline(radiusPx: Float) =
    object : android.view.ViewOutlineProvider() {
        override fun getOutline(view: View, outline: android.graphics.Outline) {
            outline.setRoundRect(0, 0, view.width, view.height, radiusPx)
        }
    }

internal fun FloatingLyricsEngine.attachBubbleTouch(root: FrameLayout) {
    val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    var downRawX = 0f
    var downRawY = 0f
    var startX = 0
    var startY = 0
    var startPopupX = 0
    var startPopupY = 0
    var downAtMs = 0L
    var dragging = false
    var longPressed = false
    val longPress = Runnable {
        longPressed = true
        if (FloatingLyricsPreferences.style.value.lockTouchThrough) {
            FloatingLyricsPreferences.updateStyle(context) {
                it.copy(lockTouchThrough = false)
            }
            root.animate().scaleX(1.12f).scaleY(1.12f).setDuration(120L)
                .withEndAction {
                    root.animate().scaleX(1f).scaleY(1f).setDuration(160L).start()
                }.start()
        }
    }
    root.setOnTouchListener { _, event ->
        val params = bubbleParams ?: return@setOnTouchListener false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                snapAnimator?.cancel()
                downRawX = event.rawX
                downRawY = event.rawY
                startX = params.x
                startY = params.y
                startPopupX = popupParams?.x ?: params.x
                startPopupY = popupParams?.y ?: params.y
                downAtMs = SystemClock.elapsedRealtime()
                dragging = false
                longPressed = false
                handler.postDelayed(longPress, LONG_PRESS_MS)
                true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - downRawX
                val dy = event.rawY - downRawY
                if (!dragging && abs(dx) + abs(dy) > touchSlop) {
                    dragging = true
                    handler.removeCallbacks(longPress)
                    if (!popupAdded) showDismissTarget()
                }
                if (dragging && popupAdded) {
                    val popup = popupParams
                    if (popup != null) {
                        popup.x = (startPopupX + dx).roundToInt()
                        popup.y = (startPopupY + dy).roundToInt()
                        clampPopupOnScreen(popup)
                        updateWindow(popupRoot, popup, popupAdded)
                        placeBubbleAtPopupCorner()
                    }
                } else if (dragging) {
                    params.x = (startX + dx).roundToInt()
                        .coerceIn(0, (screenWidthPx() - params.width).coerceAtLeast(0))
                    params.y = (startY + dy).roundToInt()
                        .coerceIn(0, (screenHeightPx() - params.height).coerceAtLeast(0))
                    updateWindow(bubbleRoot, params, bubbleAdded)
                    updateDismissHot()
                }
                true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                handler.removeCallbacks(longPress)
                val wasDragging = dragging
                dragging = false
                hideDismissTarget()
                when {
                    wasDragging && popupAdded -> {
                        val popup = popupParams
                        if (popup != null) {
                            val (xFraction, yFraction) = centreFraction(popup)
                            val (bubbleX, bubbleY) = centreFraction(params)
                            FloatingLyricsPreferences.updateStyle(context) {
                                it.copy(
                                    popupXFraction = xFraction,
                                    popupYFraction = yFraction,
                                    bubbleXFraction = bubbleX,
                                    bubbleYFraction = bubbleY,
                                )
                            }
                        }
                    }
                    wasDragging && dismissHot -> {
                        dismissHot = false
                        FloatingLyricsController.setEnabled(context, false)
                    }
                    wasDragging -> snapBubbleToEdge()
                    longPressed -> Unit
                    SystemClock.elapsedRealtime() - downAtMs < TAP_MAX_MS ->
                        togglePopup()
                }
                dismissHot = false
                true
            }
            else -> false
        }
    }
}

/** Rests the bubble against the nearer edge and remembers the place. */
internal fun FloatingLyricsEngine.snapBubbleToEdge() {
    val params = bubbleParams ?: return
    val maxX = (screenWidthPx() - params.width).coerceAtLeast(0)
    val targetX = if (params.x + params.width / 2 < screenWidthPx() / 2) {
        dp(6f)
    } else {
        (maxX - dp(6f)).coerceAtLeast(0)
    }
    val fromX = params.x
    snapAnimator?.cancel()
    snapAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 220L
        interpolator = DecelerateInterpolator()
        addUpdateListener { animator ->
            val fraction = animator.animatedValue as Float
            params.x = (fromX + (targetX - fromX) * fraction).roundToInt()
            updateWindow(bubbleRoot, params, bubbleAdded)
        }
        start()
    }
    val (_, yFraction) = centreFraction(params)
    val xFraction = (targetX + params.width / 2f) / screenWidthPx().coerceAtLeast(1)
    FloatingLyricsPreferences.updateStyle(context) {
        it.copy(bubbleXFraction = xFraction, bubbleYFraction = yFraction)
    }
}

internal fun FloatingLyricsEngine.buildDismissTarget() {
    val size = dp(DISMISS_SIZE_DP)
    val label = TextView(context).apply {
        text = "×"
        textSize = 30f
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
    }
    val root = FrameLayout(context).apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0xCC1C1E24.toInt())
            setStroke(dp(1f), 0x55FFFFFF)
        }
        elevation = dp(8f).toFloat()
        contentDescription = context.getString(R.string.floating_turn_off)
        addView(label)
    }
    dismissRoot = root
    val params = overlayParams(size, size)
    params.x = (screenWidthPx() - size) / 2
    params.y = screenHeightPx() - size - dp(72f)
    dismissParams = params
}

internal fun FloatingLyricsEngine.showDismissTarget() {
    val params = dismissParams ?: return
    params.x = (screenWidthPx() - params.width) / 2
    params.y = screenHeightPx() - params.height - dp(72f)
    if (!dismissAdded) {
        dismissAdded = addWindow(dismissRoot, params)
    } else {
        updateWindow(dismissRoot, params, dismissAdded)
    }
    dismissRoot?.apply {
        alpha = 0f
        scaleX = 0.7f
        scaleY = 0.7f
        animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(180L).start()
    }
}

internal fun FloatingLyricsEngine.hideDismissTarget() {
    if (!dismissAdded) return
    removeWindow(dismissRoot, dismissAdded)
    dismissAdded = false
}

/** Lights the target while the bubble's centre is over it. */
internal fun FloatingLyricsEngine.updateDismissHot() {
    val bubble = bubbleParams ?: return
    val dismiss = dismissParams ?: return
    val bubbleCentreX = bubble.x + bubble.width / 2f
    val bubbleCentreY = bubble.y + bubble.height / 2f
    val dismissCentreX = dismiss.x + dismiss.width / 2f
    val dismissCentreY = dismiss.y + dismiss.height / 2f
    val dx = bubbleCentreX - dismissCentreX
    val dy = bubbleCentreY - dismissCentreY
    val reach = dismiss.width * 0.85f
    val hot = dx * dx + dy * dy < reach * reach
    if (hot == dismissHot) return
    dismissHot = hot
    dismissRoot?.apply {
        (background as? GradientDrawable)?.setColor(
            if (hot) 0xE6C62828.toInt() else 0xCC1C1E24.toInt(),
        )
        animate().scaleX(if (hot) 1.18f else 1f)
            .scaleY(if (hot) 1.18f else 1f).setDuration(140L).start()
    }
}
