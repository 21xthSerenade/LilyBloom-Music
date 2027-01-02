package com.lilybloom.music.floating

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.text.SpannableString
import android.view.View
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import android.widget.TextView
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricMotionStyle
import kotlin.math.abs
import kotlinx.coroutines.cancel
import com.lilybloom.music.floating.FloatingLyricsEngine.FloatingPalette
import com.lilybloom.music.floating.FloatingLyricsEngine.Companion.LYRIC_LINE_CHANGE_MS
import com.lilybloom.music.floating.FloatingLyricsEngine.Companion.LYRIC_LINE_CHANGE_MIN_MS
import com.lilybloom.music.floating.FloatingLyricsEngine.Companion.LYRIC_FAN_STEP_MS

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

