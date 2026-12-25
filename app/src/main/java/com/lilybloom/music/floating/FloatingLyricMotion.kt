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
import com.lilybloom.music.floating.FloatingLyricsEngine.BaselineShiftSpan
import com.lilybloom.music.floating.FloatingLyricsEngine.ShadowSpan
import com.lilybloom.music.floating.FloatingLyricsEngine.Companion.LYRIC_LINE_CHANGE_MS
import com.lilybloom.music.floating.FloatingLyricsEngine.Companion.LYRIC_LINE_CHANGE_MIN_MS
import com.lilybloom.music.floating.FloatingLyricsEngine.Companion.LYRIC_FAN_STEP_MS
import com.lilybloom.music.floating.FloatingLyricsEngine.Companion.SpannedFlag

/** The line change as one continuous roll, ambient's own, precise rather than approximate. */
internal fun FloatingLyricsEngine.animateLyricLineChange(nextGapMs: Long?) {
    val container = lyricContainer ?: return
    val sung = lyricView ?: return
    val slots = mutableListOf<View>()
    for (view in previousLyricViews) {
        if (view.visibility == View.VISIBLE) slots += view
    }
    val centre = slots.size
    slots += sung
    for (view in nextLyricViews) {
        if (view.visibility == View.VISIBLE) slots += view
    }
    if (slots.isEmpty()) return
    val sub = subLyricView?.takeIf { it.visibility == View.VISIBLE }

    val laidOut = slots.all { it.height > 0 }
    val centres = if (laidOut) {
        slots.map { it.top + it.height / 2f }
    } else {
        var top = 0f
        slots.mapIndexed { slot, view ->
            val height = view.layoutParams?.height
                ?.takeIf { it > 0 }?.toFloat()
                ?: dp(lyricRowHeightDp()).toFloat()
            (top + height / 2f).also {
                top += height
                if (slot == centre && sub != null) {
                    top += dp(subBlockHeightDp()).toFloat()
                }
            }
        }
    }

    val prevTranslation = slots.map { it.translationY }
    val prevScale = slots.map { it.scaleX }
    val prevAlpha = slots.map { it.alpha }
    lyricLineAnimator?.let { previous ->
        previous.removeAllUpdateListeners()
        previous.removeAllListeners()
        previous.cancel()
    }
    lyricLineAnimator = null
    container.translationY = 0f

    fun colourAlpha(slot: Int): Float =
        when (abs(slot - centre)) {
            0 -> 1f
            1 -> 0.75f
            else -> 0.55f
        }
    fun textSizeOf(view: View): Float =
        (view as? TextView)?.textSize?.takeIf { it > 0f } ?: 1f

    val count = slots.size
    val startY = FloatArray(count)
    val startScale = FloatArray(count)
    val startAlpha = FloatArray(count)
    val delays = LongArray(count)
    for (slot in 0 until count) {
        val source = slot + 1
        if (source < count) {
            startY[slot] = centres[source] +
                prevTranslation[source] - centres[slot]
            startScale[slot] = (
                textSizeOf(slots[source]) * prevScale[source] /
                    textSizeOf(slots[slot])
                ).coerceIn(0.55f, 1.55f)
            startAlpha[slot] = (
                colourAlpha(source) * prevAlpha[source] /
                    colourAlpha(slot)
                ).coerceIn(0f, 1f)
        } else {
            val pitch = if (count > 1) {
                centres[count - 1] - centres[count - 2]
            } else {
                (slots[slot].height.takeIf { it > 0 }
                    ?: dp(activeRowHeightDp())) * 0.55f
            }
            startY[slot] = pitch + prevTranslation[slot]
            startScale[slot] = 1f
            startAlpha[slot] = 0f
        }
        delays[slot] = abs(slot - centre) * LYRIC_FAN_STEP_MS
        val view = slots[slot]
        view.pivotX = view.width / 2f
        view.pivotY = view.height / 2f
        view.translationY = startY[slot]
        view.scaleX = startScale[slot]
        view.scaleY = startScale[slot]
        view.alpha = startAlpha[slot]
    }
    sub?.apply {
        pivotX = width / 2f
        pivotY = height / 2f
        translationY = startY[centre]
        scaleX = startScale[centre]
        scaleY = startScale[centre]
        alpha = startAlpha[centre]
    }

    val settleMs = if (nextGapMs == null) {
        LYRIC_LINE_CHANGE_MS
    } else {
        (nextGapMs * 0.45f).toLong().coerceIn(
            LYRIC_LINE_CHANGE_MIN_MS,
            LYRIC_LINE_CHANGE_MS,
        )
    }
    val totalMs = settleMs + (delays.maxOrNull() ?: 0L)
    val easing = PathInterpolator(0.41f, 0f, 0.12f, 0.99f)
    lyricLineAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = totalMs
        interpolator = LinearInterpolator()
        addUpdateListener { animator ->
            val elapsedMs = animator.currentPlayTime.toFloat()
            for (slot in 0 until count) {
                val local = (
                    (elapsedMs - delays[slot]) / settleMs
                    ).coerceIn(0f, 1f)
                val fraction = easing.getInterpolation(local)
                val view = slots[slot]
                view.translationY = startY[slot] * (1f - fraction)
                val scale = startScale[slot] +
                    (1f - startScale[slot]) * fraction
                view.scaleX = scale
                view.scaleY = scale
                view.alpha = startAlpha[slot] +
                    (1f - startAlpha[slot]) * fraction
            }
            sub?.let { view ->
                val local = (elapsedMs / settleMs).coerceIn(0f, 1f)
                val fraction = easing.getInterpolation(local)
                view.translationY = startY[centre] * (1f - fraction)
                val scale = startScale[centre] +
                    (1f - startScale[centre]) * fraction
                view.scaleX = scale
                view.scaleY = scale
                view.alpha = startAlpha[centre] +
                    (1f - startAlpha[centre]) * fraction
            }
        }
        addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                resetLyricSlotTransforms()
                if (lyricLineAnimator === animation) {
                    lyricLineAnimator = null
                }
            }
        })
        start()
    }
}

/** Every lyric slot back at rest: no offset, scale or fade. */
internal fun FloatingLyricsEngine.resetLyricSlotTransforms() {
    lyricContainer?.translationY = 0f
    for (view in previousLyricViews) view.resetSlotTransform()
    lyricView?.resetSlotTransform()
    subLyricView?.resetSlotTransform()
    for (view in nextLyricViews) view.resetSlotTransform()
}

/** Stops a line roll and its timers and leaves the window at rest. */
internal fun FloatingLyricsEngine.cancelLyricLineTransition() {
    cancelLyricBoundary()
    lyricLineAnimator?.let { animator ->
        animator.removeAllUpdateListeners()
        animator.removeAllListeners()
        animator.cancel()
    }
    lyricLineAnimator = null
    resetLyricSlotTransforms()
}

/** A line mid-sweep: sung characters in full white, the rest held back. */
internal fun FloatingLyricsEngine.setKaraokeText(
    view: TextView,
    line: LyricLine,
    revealed: Float,
    palette: FloatingPalette,
    isSub: Boolean,
    positionMs: Long,
    motionStyle: LyricMotionStyle,
) {
    val cached = if (isSub) subSpannable else sungSpannable
    val cachedText = if (isSub) subSpannableText else sungSpannableText
    val styleStands = isSub || sungSpannableStyle == motionStyle
    if (cached != null && cachedText == line.text && styleStands &&
        view.text === cached
    ) {
        cached.getSpans(0, cached.length, Any::class.java)
            .forEach { cached.removeSpan(it) }
        applyMotionSpans(
            cached, line, revealed, palette,
            motionStyle, positionMs, view.textSize,
        )
        view.invalidate()
        return
    }
    val spannable = SpannableString(line.text)
    applyMotionSpans(
        spannable, line, revealed, palette,
        motionStyle, positionMs, view.textSize,
    )
    if (isSub) {
        subSpannable = spannable
        subSpannableText = line.text
    } else {
        sungSpannable = spannable
        sungSpannableText = line.text
        sungSpannableStyle = motionStyle
    }
    view.text = spannable
}

/** The shared motion style as spans on the sung row. */
internal fun FloatingLyricsEngine.applyMotionSpans(
    spannable: Spannable,
    line: LyricLine,
    revealed: Float,
    palette: FloatingPalette,
    style: LyricMotionStyle,
    positionMs: Long,
    textSizePx: Float,
) {
    val textLength = line.text.length
    if (textLength == 0) return
    fun span(what: Any, start: Int, end: Int) {
        val from = start.coerceIn(0, textLength)
        val to = end.coerceIn(from, textLength)
        if (to > from) spannable.setSpan(what, from, to, SpannedFlag)
    }
    val typed = ceil(revealed.coerceIn(0f, textLength.toFloat())).toInt()
    when (style) {
        LyricMotionStyle.Typewriter, LyricMotionStyle.CodeEditor -> {
            if (style == LyricMotionStyle.CodeEditor) {
                span(TypefaceSpan("monospace"), 0, textLength)
                for (token in rustTokens(line.text)) {
                    val colour = rustTokenColor(token.kind)
                    span(
                        ForegroundColorSpan(colour),
                        token.start, minOf(token.end, typed),
                    )
                    span(
                        ForegroundColorSpan(
                            ColorUtils.setAlphaComponent(colour, 0)
                        ),
                        maxOf(token.start, typed), token.end,
                    )
                }
                span(
                    ForegroundColorSpan(
                        ColorUtils.setAlphaComponent(palette.onBackground, 0)
                    ),
                    typed, textLength,
                )
            } else {
                span(ForegroundColorSpan(palette.onBackground), 0, typed)
                span(
                    ForegroundColorSpan(
                        ColorUtils.setAlphaComponent(palette.onBackground, 0)
                    ),
                    typed, textLength,
                )
            }
            if (positionMs < line.endMs + 600L &&
                (positionMs / 530L) % 2L == 0L
            ) {
                val caret = typed.coerceAtMost(textLength - 1)
                span(
                    BackgroundColorSpan(0xFF8FE3C0.toInt()),
                    caret, caret + 1,
                )
                if (typed < textLength) {
                    span(
                        ForegroundColorSpan(0xFF0D1117.toInt()),
                        caret, caret + 1,
                    )
                }
            }
            return
        }
        LyricMotionStyle.WordColor -> {
            var char = 0
            for ((index, word) in line.words.withIndex()) {
                val start = line.text.indexOf(word.text, char)
                    .takeIf { it >= 0 } ?: char
                val end = start + word.text.length
                val sungWord = positionMs >= word.startMs
                span(
                    ForegroundColorSpan(
                        ColorUtils.setAlphaComponent(
                            lyricMotionWordColor(index),
                            if (sungWord) 255 else 120,
                        )
                    ),
                    start, end,
                )
                char = end
            }
            return
        }
        else -> applyKaraokeSpans(spannable, textLength, revealed, palette)
    }
    if (style == LyricMotionStyle.KaraokeSweep) return
    var char = 0
    for ((index, word) in line.words.withIndex()) {
        val start = line.text.indexOf(word.text, char)
            .takeIf { it >= 0 } ?: char
        val end = (start + word.text.length).coerceAtMost(textLength)
        char = end
        if (end <= start) continue
        val sample = sampleLyricMotion(
            style, index, word.startMs, word.endMs,
            line.timeMs, line.endMs, positionMs.toFloat(),
            wordCharCount = word.text.length,
        )
        val singing = positionMs in word.startMs until word.endMs
        when (style) {
            LyricMotionStyle.Blur -> {
                if (sample.blurEm > 0.01f) {
                    span(
                        MaskFilterSpan(
                            BlurMaskFilter(
                                (sample.blurEm * textSizePx)
                                    .coerceIn(1f, textSizePx * 0.35f),
                                BlurMaskFilter.Blur.NORMAL,
                            )
                        ),
                        start, end,
                    )
                }
            }
            LyricMotionStyle.Zoom, LyricMotionStyle.WordScale,
            LyricMotionStyle.Flip -> {
                val size = abs(sample.scaleY).coerceIn(0.55f, 1.16f)
                if (abs(size - 1f) > 0.01f) {
                    span(RelativeSizeSpan(size), start, end)
                }
                if (sample.alpha < 0.98f) {
                    span(
                        ForegroundColorSpan(
                            ColorUtils.setAlphaComponent(
                                palette.onBackground,
                                (sample.alpha * 255).roundToInt(),
                            )
                        ),
                        start, end,
                    )
                }
                val shift = (sample.dyEm * textSizePx).roundToInt()
                if (shift != 0) span(BaselineShiftSpan(shift), start, end)
            }
            LyricMotionStyle.SplitLetters, LyricMotionStyle.Wave -> {
                if (singing || style == LyricMotionStyle.Wave) {
                    for (offset in 0 until word.text.length) {
                        val charSample = sampleLyricMotionChar(
                            style, index, offset, word.text.length,
                            word.startMs, word.endMs,
                            positionMs.toFloat(),
                        )
                        val shift = (charSample.dyEm * textSizePx)
                            .roundToInt()
                        if (shift != 0) {
                            span(
                                BaselineShiftSpan(shift),
                                start + offset, start + offset + 1,
                            )
                        }
                    }
                }
            }
            LyricMotionStyle.Rotate -> {
                val slope = sample.rotationDeg / 10f
                for (offset in 0 until word.text.length) {
                    val centred = offset - (word.text.length - 1) / 2f
                    val shift = (centred * slope * textSizePx * 0.08f)
                        .roundToInt()
                    if (shift != 0) {
                        span(
                            BaselineShiftSpan(shift),
                            start + offset, start + offset + 1,
                        )
                    }
                }
            }
            LyricMotionStyle.Glitch -> {
                val shift = (sample.dyEm * textSizePx).roundToInt()
                if (shift != 0) span(BaselineShiftSpan(shift), start, end)
                if (sample.glitch > 0.02f) {
                    span(
                        ShadowSpan(
                            textSizePx * 0.10f * sample.glitch,
                            0xFFFF3B5C.toInt(),
                        ),
                        start, end,
                    )
                }
            }
            LyricMotionStyle.Particles -> {
                if (singing) {
                    span(
                        ShadowSpan(
                            textSizePx * 0.16f,
                            lyricMotionWordColor(index),
                        ),
                        start, end,
                    )
                }
                val shift = (sample.dyEm * textSizePx).roundToInt()
                if (shift != 0) span(BaselineShiftSpan(shift), start, end)
            }
            LyricMotionStyle.Underline -> {
                if (singing && sample.underline > 0f) {
                    val upto = start + (word.text.length *
                        sample.underline).roundToInt()
                    span(UnderlineSpan(), start, upto.coerceAtLeast(start + 1))
                }
            }
            else -> {
                val shift = (sample.dyEm * textSizePx).roundToInt()
                if (shift != 0) span(BaselineShiftSpan(shift), start, end)
                if (sample.alpha < 0.98f) {
                    span(
                        ForegroundColorSpan(
                            ColorUtils.setAlphaComponent(
                                palette.onBackground,
                                (sample.alpha * 255).roundToInt(),
                            )
                        ),
                        start, end,
                    )
                }
            }
        }
    }
}

/** The sweep's three spans, ambient's shape in this card's ink. */
internal fun FloatingLyricsEngine.applyKaraokeSpans(
    spannable: Spannable,
    textLength: Int,
    revealed: Float,
    palette: FloatingPalette,
) {
    val sung = revealed.coerceIn(0f, textLength.toFloat())
    val whole = sung.toInt()
    spannable.setSpan(
        ForegroundColorSpan(
            ColorUtils.setAlphaComponent(palette.onBackground, 107),
        ),
        0,
        textLength,
        SpannedFlag,
    )
    if (whole > 0) {
        spannable.setSpan(
            ForegroundColorSpan(palette.onBackground),
            0,
            whole,
            SpannedFlag,
        )
    }
    val partial = sung - whole
    if (partial > 0f && whole < textLength) {
        val alpha = (107 + (255 - 107) * partial).roundToInt()
        spannable.setSpan(
            ForegroundColorSpan(
                ColorUtils.setAlphaComponent(palette.onBackground, alpha),
            ),
            whole,
            whole + 1,
            SpannedFlag,
        )
    }
}
