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
import com.lilybloom.music.floating.FloatingLyricsEngine.FloatingPalette
import com.lilybloom.music.floating.FloatingLyricsEngine.Companion.LYRIC_SCROLL_IDLE_MS
import com.lilybloom.music.floating.FloatingLyricsEngine.Companion.WRAP


internal fun FloatingLyricsEngine.buildPopup() {
    val style = FloatingLyricsPreferences.style.value
    val palette = palette(style)

    val art = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        visibility = View.GONE
        layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
    }
    backgroundArt = art

    val content = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16f), dp(14f), dp(16f), dp(12f))
        layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )
    }

    popupContent = content
    val player = buildPlayerPanel(palette)
    playerPanel = player
    content.addView(player)

    val handle = FloatingResizeHandleView(context).apply {
        contentDescription = context.getString(R.string.floating_resize)
        layoutParams = FrameLayout.LayoutParams(
            dp(40f), dp(40f), Gravity.BOTTOM or Gravity.END,
        ).apply {
            marginEnd = dp(16f)
            bottomMargin = dp(12f)
        }
    }
    resizeHandle = handle
    attachResizeHandle(handle)

    val root = FrameLayout(context).apply {
        clipToOutline = true
        outlineProvider = roundedOutline(dp(26f).toFloat())
        addView(art)
        addView(content)
        addView(handle)
    }
    popupRoot = root
    val params = overlayParams(dp(style.widthDp.toFloat()), WRAP)
    popupParams = params
    applyPopupSize(style)
    placeByCentre(params, style.popupXFraction, style.popupYFraction)
    applyPopupBackground()
    applyFonts()
    updateLyricButtons()
}

/** The player half of the popup, in the order the listener laid out. */
internal fun FloatingLyricsEngine.buildPlayerPanel(palette: FloatingPalette): LinearLayout {
    val panel = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
    }

    val header = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    coverView = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(12f).toFloat()
            setColor(0xFF2A2D34.toInt())
        }
        clipToOutline = true
        outlineProvider = roundedOutline(dp(12f).toFloat())
        layoutParams = LinearLayout.LayoutParams(dp(52f), dp(52f))
    }
    header.addView(coverView)

    val texts = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f,
        ).apply { marginStart = dp(12f) }
    }
    titleView = TextView(context).apply {
        setTextColor(palette.onBackground)
        textSize = 16f
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    }
    artistView = TextView(context).apply {
        setTextColor(palette.muted)
        textSize = 13f
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    }
    texts.addView(titleView)
    texts.addView(artistView)
    header.addView(texts)

    previousButton = iconButton(
        R.drawable.ic_widget_previous, palette, 40f,
        R.string.floating_previous,
    ) { controller?.seekToPreviousMediaItem(); prepareIfIdle() }
    playPauseButton = iconButton(
        R.drawable.ic_widget_play, palette, 46f, R.string.widget_play,
    ) { togglePlayPause() }
    nextButton = iconButton(
        R.drawable.ic_widget_next, palette, 40f, R.string.floating_next,
    ) { controller?.seekToNextMediaItem(); prepareIfIdle() }
    header.addView(previousButton)
    header.addView(playPauseButton)
    header.addView(nextButton)
    attachPopupDrag(header)
    panel.addView(header)

    seekView = FloatingSeekView(context).apply {
        trackColor = ColorUtils.setAlphaComponent(palette.onBackground, 64)
        progressColor = palette.onBackground
        contentDescription = context.getString(R.string.floating_seek)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(28f),
        ).apply { topMargin = dp(8f) }
        onScrub = { fraction, finished ->
            scrubbing = !finished
            scrubFraction = fraction
            if (finished && durationMs > 0L) {
                controller?.seekTo((fraction * durationMs).toLong())
            }
            paintTimes()
        }
    }
    panel.addView(seekView)

    val times = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
    }
    elapsedView = TextView(context).apply {
        setTextColor(palette.muted)
        textSize = 11f
        layoutParams = LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f,
        )
    }
    remainingView = TextView(context).apply {
        setTextColor(palette.muted)
        textSize = 11f
        gravity = Gravity.END
        layoutParams = LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f,
        )
    }
    times.addView(elapsedView)
    times.addView(remainingView)
    panel.addView(times)

    val lyrics = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_VERTICAL
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(10f) }
    }
    lyricContainer = lyrics
    lyricView = lyricText(palette, 24f, muted = false).apply {
        setPadding(dp(8f), 0, dp(8f), 0)
        setAutoSizeTextTypeUniformWithConfiguration(
            15, 24, 1, android.util.TypedValue.COMPLEX_UNIT_SP,
        )
        setLineSpacing(0f, 1.18f)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(activeRowHeightDp()),
        )
    }
    subLyricView = lyricText(palette, 13f, muted = true, maxLines = 1).apply {
        visibility = View.GONE
        setPadding(dp(8f), 0, dp(8f), 0)
        setAutoSizeTextTypeUniformWithConfiguration(
            10, 13, 1, android.util.TypedValue.COMPLEX_UNIT_SP,
        )
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(subRowHeightDp()),
        ).apply {
            topMargin = dp(subGapDp())
            bottomMargin = dp(subGapDp())
        }
    }
    lyrics.addView(lyricView)
    lyrics.addView(subLyricView)
    panel.addView(lyrics)
    previousLyricViews.clear()
    nextLyricViews.clear()
    laidOutTotalLines = -1
    paintedCentre = Int.MIN_VALUE
    layoutLyricRows(3)
    attachLyricScroll(lyrics)

    val corner = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            topMargin = dp(8f)
            marginEnd = dp(44f)
        }
    }
    closeButton = iconButton(
        R.drawable.ic_island_close, palette, 40f,
        R.string.floating_close_popup,
    ) {
        closePopup()
    }
    corner.addView(closeButton)
    corner.addView(
        View(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                0, dp(1f), 1f,
            )
        },
    )
    translateButton = iconButton(
        R.drawable.ic_widget_translate, palette, 40f,
        R.string.floating_translate_off,
    ) { toggleLyricMode(AmbientLyricMode.TRANSLATED) }
    romanizeButton = iconButton(
        R.drawable.ic_widget_globe, palette, 40f,
        R.string.floating_romanize_off,
    ) { toggleLyricMode(AmbientLyricMode.ROMANIZED) }
    settingsButton = iconButton(
        R.drawable.ic_floating_settings, palette, 40f,
        R.string.floating_settings,
    ) { openFloatingSettings() }
    corner.addView(translateButton)
    corner.addView(romanizeButton)
    corner.addView(settingsButton)
    panel.addView(corner)
    return panel
}

/** Scrolling the lyric window by hand: a vertical drag shifts the window line by line away. */
internal fun FloatingLyricsEngine.attachLyricScroll(container: LinearLayout) {
    var downY = 0f
    var startOffset = 0f
    var dragging = false
    container.setOnTouchListener { _, event ->
        if (!popupOpen || popupClosing) return@setOnTouchListener false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lyricTouchDown = true
                handler.removeCallbacks(lyricScrollReturn)
                cancelLyricLineTransition()
                lyricScrollAnimator?.cancel()
                lyricScrollAnimator = null
                downY = event.rawY
                startOffset = lyricScrollOffsetLines
                dragging = false
                true
            }
            MotionEvent.ACTION_MOVE -> {
                val rowPx = dp(lyricRowHeightDp()).toFloat().coerceAtLeast(1f)
                val deltaLines = (downY - event.rawY) / rowPx
                if (!dragging && abs(deltaLines) < 0.35f) {
                    return@setOnTouchListener true
                }
                dragging = true
                lyricScrollOffsetLines = (startOffset + deltaLines)
                    .coerceIn(-120f, 120f)
                lyricRenderKey = ""
                refresh()
                true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                lyricTouchDown = false
                if (dragging || lyricScrollOffsetLines != 0f) {
                    handler.removeCallbacks(lyricScrollReturn)
                    handler.postDelayed(
                        lyricScrollReturn,
                        LYRIC_SCROLL_IDLE_MS,
                    )
                }
                dragging = false
                true
            }
            else -> false
        }
    }
}

/** Eases a browsed lyric window back onto the sung line. */
internal fun FloatingLyricsEngine.animateLyricScrollHome() {
    val from = lyricScrollOffsetLines
    if (from == 0f) return
    lyricScrollAnimator?.cancel()
    lyricScrollAnimator = ValueAnimator.ofFloat(from, 0f).apply {
        duration = 380L
        interpolator = DecelerateInterpolator()
        addUpdateListener { animator ->
            lyricScrollOffsetLines = animator.animatedValue as Float
            lyricRenderKey = ""
            refresh()
        }
        addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                lyricScrollOffsetLines = 0f
                lyricScrollAnimator = null
                lyricRenderKey = ""
                refresh()
            }
        })
        start()
    }
}

/** Browsing never survives the card closing or the engine dying. */
internal fun FloatingLyricsEngine.resetLyricScroll() {
    handler.removeCallbacks(lyricScrollReturn)
    lyricScrollAnimator?.cancel()
    lyricScrollAnimator = null
    lyricScrollOffsetLines = 0f
    lyricTouchDown = false
}

internal fun FloatingLyricsEngine.lyricText(
    palette: FloatingPalette,
    sizeSp: Float,
    muted: Boolean,
    maxLines: Int = 2,
): TextView = TextView(context).apply {
    setTextColor(if (muted) palette.muted else palette.onBackground)
    textSize = sizeSp
    includeFontPadding = false
    gravity = Gravity.CENTER
    minLines = 1
    this.maxLines = maxLines
    ellipsize = TextUtils.TruncateAt.END
    layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT,
    )
}

/** One blurred context row, before or after the sung line. */
internal fun FloatingLyricsEngine.contextLyricText(palette: FloatingPalette): TextView =
    lyricText(palette, 18f, muted = true, maxLines = 1).apply {
        setAutoSizeTextTypeUniformWithConfiguration(
            12, 18, 1, android.util.TypedValue.COMPLEX_UNIT_SP,
        )
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(lyricRowHeightDp()),
        )
        setPadding(dp(8f), 0, dp(8f), 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val radius = dp(1.2f).toFloat()
            setRenderEffect(
                RenderEffect.createBlurEffect(
                    radius, radius, Shader.TileMode.CLAMP,
                ),
            )
        } else {
            alpha = 0.55f
        }
    }

/** Grows the context pools to hold [before] rows above the sung line and [after] below it. */
internal fun FloatingLyricsEngine.ensureLyricPools(before: Int, after: Int) {
    val container = lyricContainer ?: return
    if (previousLyricViews.size >= before &&
        nextLyricViews.size >= after
    ) {
        return
    }
    val palette = palette(FloatingLyricsPreferences.style.value)
    val (bodyFace, _) = ImportedFonts.globalTypeface(context, 400)
    while (previousLyricViews.size < before) {
        val view = contextLyricText(palette).apply { typeface = bodyFace }
        container.addView(view, 0)
        previousLyricViews.add(0, view)
    }
    while (nextLyricViews.size < after) {
        val view = contextLyricText(palette).apply { typeface = bodyFace }
        container.addView(view)
        nextLyricViews += view
    }
}

/** Splits [totalLines] around the sung line with four more rows after it than before it. */
internal fun FloatingLyricsEngine.layoutLyricRows(totalLines: Int): Pair<Int, Int> {
    if (totalLines == laidOutTotalLines) return laidOutCounts
    val context = (totalLines - 1).coerceAtLeast(0)
    val before = when {
        context <= 2 -> context / 2
        else -> (context / 2 - 2).coerceAtLeast(1)
    }
    val after = context - before
    ensureLyricPools(before, after)
    val firstShown = previousLyricViews.size - before
    for ((index, view) in previousLyricViews.withIndex()) {
        view.visibility = if (index >= firstShown) {
            View.VISIBLE
        } else {
            View.GONE
        }
    }
    for ((index, view) in nextLyricViews.withIndex()) {
        view.visibility = if (index < after) View.VISIBLE else View.GONE
    }
    laidOutTotalLines = totalLines
    laidOutCounts = before to after
    return laidOutCounts
}

internal fun FloatingLyricsEngine.iconButton(
    iconRes: Int,
    palette: FloatingPalette,
    sizeDp: Float,
    labelRes: Int,
    onClick: () -> Unit,
): ImageButton = ImageButton(context).apply {
    setImageResource(iconRes)
    setColorFilter(palette.onBackground)
    background = null
    scaleType = ImageView.ScaleType.CENTER_INSIDE
    val pad = dp(sizeDp * 0.24f)
    setPadding(pad, pad, pad, pad)
    contentDescription = context.getString(labelRes)
    layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
    setOnClickListener { onClick() }
}
