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

/** Which small line, if any, hangs under the ambient window's sung line. */

/** The player's lyric settle, shared by the ambient roll. */
private const val LYRIC_LINE_CHANGE_MS = 400L

/** Fastest settle, for lines that follow each other closely. */
private const val LYRIC_LINE_CHANGE_MIN_MS = 240L

/** How far each row from the centre trails the roll. */
private const val LYRIC_FAN_STEP_MS = 16L
private const val LYRIC_BOUNDARY_LEAD_MS = 8L

/** Whether a converted line says anything the original did not already say. */
private fun String.differsFrom(original: String): Boolean =
    trim().lowercase(Locale.ROOT) != original.trim().lowercase(Locale.ROOT)

// ---- lyric window, translate and the globe ----

/** The displayed track's original lines. */
internal fun AmbientActivity.originalLines(): List<LyricLine>? =
    displayedMediaId?.let { linesByTrack[it] }

/** The converted lines for the chosen mode, index-aligned with [originalLines] by the. */
internal fun AmbientActivity.subLines(): List<LyricLine>? {
    val id = displayedMediaId ?: return null
    return when (lyricMode) {
        AmbientLyricMode.ORIGINAL -> null
        AmbientLyricMode.ROMANIZED -> romanizedByTrack[id]
        AmbientLyricMode.TRANSLATED -> translatedByTrack[id]
    }
}

/** Fills the slots around the line being sung. */
internal fun AmbientActivity.updateLyricWindow() {
    if (!this::lyricViews.isInitialized || lyricViews.isEmpty()) return
    val centre = lyricViews.size / 2
    val now = SystemClock.elapsedRealtime()
    val lines = originalLines()
        ?.withIndex()
        ?.filter { it.value.text.isNotBlank() }
        .orEmpty()
    if (lines.isEmpty() || lines.none { it.value.timeMs > 0L }) {
        cancelLyricBoundary()
        lastSungMediaId = null
        lastSungIndex = -1
        karaokeActive = false
        val line = if (displayedMediaId == snapshot.mediaId) {
            snapshot.lyricLine
        } else {
            displayed.lyricLine
        }
        val key = "single|$displayedMediaId|${lyricViews.size}|$line"
        if (key == lyricWindowKey) return
        lyricWindowKey = key
        lyricViews.forEachIndexed { slot, view ->
            view.text = if (slot == centre) styledLyricText(line) else ""
        }
        setSubLyric(null, sweep = false, revealed = -1f)
        return
    }
    val positionMs = lyricWordPositionMs(
        displayed.positionAt(now), AppSettings.lyricsOffsetMs.value,
    )
    val lineAtMs = positionMs + LYRIC_LINE_LEAD_BEYOND_WORD_MS
    var current = lyricActiveLineIndex(lines, positionMs, { it.value.timeMs })
    if (current < 0) current = 0
    val sung = lines[current].value
    scheduleLyricBoundary(lines, current, positionMs)
    val sub = subLines()
        ?.getOrNull(lines[current].index)
        ?.takeIf { it.text.isNotBlank() && it.text.differsFrom(sung.text) }
    val sweep = style.karaoke &&
        (sung.isWordSynced || sung.timingSource?.isWordSynced == true)
    karaokeActive = sweep && snapshot.isPlaying
    val sweepAtMs = lyricSweepPositionMs(
        positionMs, sung.timeMs,
        sung.words.lastOrNull()?.endMs ?: sung.endMs,
        sung.words.lastOrNull()?.startMs ?: sung.timeMs,
        lines.getOrNull(current + 1)?.value?.timeMs,
    )
    val revealed = if (sweep) sung.revealedChars(sweepAtMs) else -1f
    val subRevealed = if (sweep && sub != null) {
        sub.revealedChars(sweepAtMs)
    } else {
        -1f
    }
    val key = "window|$displayedMediaId|$lyricMode|$current|" +
        "${lyricViews.size}|${sung.text}|${revealed.toInt()}|" +
        "${((revealed % 1f) * 4f).toInt()}|${sub?.text}|" +
        "${subRevealed.toInt()}|${((subRevealed % 1f) * 4f).toInt()}"
    if (key == lyricWindowKey) return
    lyricWindowKey = key
    lyricViews.forEachIndexed { slot, view ->
        val index = current + (slot - centre)
        val line = lines.getOrNull(index)?.value
        view.text = when {
            line == null -> ""
            slot == centre && sweep -> karaokeText(line, revealed)
            else -> styledLyricText(line.text)
        }
    }
    setSubLyric(sub, sweep, subRevealed)
    val naturalStep = displayed.isPlaying &&
        lineAtMs >= sung.timeMs &&
        lastSungMediaId == displayedMediaId &&
        current == lastSungIndex + 1
    lastSungMediaId = displayedMediaId
    lastSungIndex = if (lineAtMs < lines.first().value.timeMs) {
        -1
    } else {
        current
    }
    if (naturalStep) {
        val nextGapMs = lines.getOrNull(current + 1)?.value?.timeMs
            ?.minus(lineAtMs)
        animateLyricLineChange(nextGapMs)
    }
}

/** Wakes the lyric window at the next line's own timestamp. */
internal fun AmbientActivity.scheduleLyricBoundary(
    lines: List<IndexedValue<LyricLine>>,
    current: Int,
    positionMs: Long,
) {
    val nextIndex = if (
        positionMs < lyricLineActivationMs(null, lines.first().value.timeMs)
    ) {
        0
    } else {
        current + 1
    }
    val next = lines.getOrNull(nextIndex)?.value
    if (!displayed.isPlaying || next == null) {
        cancelLyricBoundary()
        return
    }
    val key = "$displayedMediaId|$nextIndex|${next.timeMs}"
    if (key == lyricBoundaryKey) return
    val delayMs = lyricLineActivationMs(
        lines.getOrNull(nextIndex - 1)?.value?.timeMs, next.timeMs,
    ) - positionMs
    if (delayMs <= 0L) {
        cancelLyricBoundary()
        return
    }
    handler.removeCallbacks(lyricBoundary)
    lyricBoundaryKey = key
    val wakeMs = if (delayMs > LYRIC_BOUNDARY_LEAD_MS * 2) {
        delayMs - LYRIC_BOUNDARY_LEAD_MS
    } else {
        delayMs
    }
    handler.postDelayed(lyricBoundary, wakeMs)
}

internal fun AmbientActivity.cancelLyricBoundary() {
    handler.removeCallbacks(lyricBoundary)
    lyricBoundaryKey = null
}

/** The line change in the style's motion: roll, fade, slide, scale or still. */
internal fun AmbientActivity.animateLyricLineChange(nextGapMs: Long?) {
    if (!this::lyricWindow.isInitialized || lyricViews.isEmpty()) return
    when (style.motionStyle) {
        AmbientMotionStyle.NONE -> return
        AmbientMotionStyle.FADE,
        AmbientMotionStyle.SLIDE,
        AmbientMotionStyle.SCALE -> {
            animateLyricLineSimple(nextGapMs)
            return
        }
        AmbientMotionStyle.ROLL -> Unit
    }
    val containers = (0 until lyricWindow.childCount)
        .map { lyricWindow.getChildAt(it) }
    if (containers.size != lyricViews.size) return
    val centre = lyricViews.size / 2

    val laidOut = containers.all { it.height > 0 } &&
        lyricViews.all { it.height > 0 }
    val centres = if (laidOut) {
        containers.mapIndexed { slot, container ->
            container.top + lyricViews[slot].top +
                lyricViews[slot].height / 2f
        }
    } else {
        var top = 0f
        containers.map { container ->
            val height = container.layoutParams?.height
                ?.takeIf { it > 0 }?.toFloat() ?: dp(38).toFloat()
            (top + height / 2f).also { top += height }
        }
    }

    val prevTranslation = containers.map { it.translationY }
    val prevScale = containers.map { it.scaleX }
    val prevAlpha = containers.map { it.alpha }
    lyricLineAnimator?.let { previous ->
        previous.removeAllUpdateListeners()
        previous.removeAllListeners()
        previous.cancel()
    }
    lyricLineAnimator = null
    lyricWindow.translationY = 0f

    fun colourAlpha(slot: Int): Float =
        when (kotlin.math.abs(slot - centre)) {
            0 -> 1f
            1 -> 0.70f
            else -> 0.45f
        }

    val count = containers.size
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
                lyricViews[source].textSize * prevScale[source] /
                    lyricViews[slot].textSize
                ).coerceIn(0.55f, 1.55f)
            startAlpha[slot] = (
                colourAlpha(source) * prevAlpha[source] /
                    colourAlpha(slot)
                ).coerceIn(0f, 1f)
        } else {
            val pitch = if (count > 1) {
                centres[count - 1] - centres[count - 2]
            } else {
                (containers[slot].height.takeIf { it > 0 }
                    ?: dp(72)) * 0.55f
            }
            startY[slot] = pitch + prevTranslation[slot]
            startScale[slot] = 1f
            startAlpha[slot] = 0f
        }
        delays[slot] = kotlin.math.abs(slot - centre) *
            LYRIC_FAN_STEP_MS
        val container = containers[slot]
        container.pivotX = container.width / 2f
        container.pivotY = if (laidOut) {
            lyricViews[slot].top + lyricViews[slot].height / 2f
        } else {
            container.height / 2f
        }
        container.translationY = startY[slot]
        container.scaleX = startScale[slot]
        container.scaleY = startScale[slot]
        container.alpha = startAlpha[slot]
    }
    lyricViews.getOrNull(centre)?.alpha = 1f
    if (this::subLyricView.isInitialized) subLyricView.alpha = 1f

    val settleMs = (if (nextGapMs == null) {
        LYRIC_LINE_CHANGE_MS
    } else {
        (nextGapMs * 0.45f).toLong().coerceIn(
            LYRIC_LINE_CHANGE_MIN_MS,
            LYRIC_LINE_CHANGE_MS,
        )
    } / style.scale(style.motionSpeedPercent)).toLong()
        .coerceAtLeast(80L)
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
                val container = containers[slot]
                container.translationY = startY[slot] * (1f - fraction)
                val scale = startScale[slot] +
                    (1f - startScale[slot]) * fraction
                container.scaleX = scale
                container.scaleY = scale
                container.alpha = startAlpha[slot] +
                    (1f - startAlpha[slot]) * fraction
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

/** Fade, slide or scale: the whole window moves as one. */
internal fun AmbientActivity.animateLyricLineSimple(nextGapMs: Long?) {
    cancelLyricLineTransition()
    val durationMs = (if (nextGapMs == null) {
        LYRIC_LINE_CHANGE_MS
    } else {
        (nextGapMs * 0.45f).toLong().coerceIn(
            LYRIC_LINE_CHANGE_MIN_MS,
            LYRIC_LINE_CHANGE_MS,
        )
    } / style.scale(style.motionSpeedPercent)).toLong()
        .coerceAtLeast(80L)
    when (style.motionStyle) {
        AmbientMotionStyle.FADE -> {
            lyricWindow.alpha = 0.25f
            lyricWindow.animate().alpha(1f).setDuration(durationMs).start()
        }
        AmbientMotionStyle.SLIDE -> {
            lyricWindow.translationX = dp(28).toFloat()
            lyricWindow.alpha = 0.4f
            lyricWindow.animate().translationX(0f).alpha(1f)
                .setDuration(durationMs).start()
        }
        AmbientMotionStyle.SCALE -> {
            lyricWindow.scaleX = 0.94f
            lyricWindow.scaleY = 0.94f
            lyricWindow.alpha = 0.5f
            lyricWindow.animate().scaleX(1f).scaleY(1f).alpha(1f)
                .setDuration(durationMs).start()
        }
        else -> Unit
    }
}

/** Every lyric slot back at rest: no offset, scale or fade. */
internal fun AmbientActivity.resetLyricSlotTransforms() {
    if (this::lyricWindow.isInitialized) {
        lyricWindow.animate().cancel()
        lyricWindow.translationY = 0f
        lyricWindow.translationX = 0f
        lyricWindow.scaleX = 1f
        lyricWindow.scaleY = 1f
        lyricWindow.alpha = 1f
        for (slot in 0 until lyricWindow.childCount) {
            lyricWindow.getChildAt(slot).apply {
                translationY = 0f
                scaleX = 1f
                scaleY = 1f
                alpha = 1f
            }
        }
    }
    if (this::lyricViews.isInitialized) {
        lyricViews.getOrNull(lyricViews.size / 2)?.alpha = 1f
    }
    if (this::subLyricView.isInitialized) subLyricView.alpha = 1f
}

/** Stops a line roll and leaves the window at rest. */
internal fun AmbientActivity.cancelLyricLineTransition() {
    lyricLineAnimator?.cancel()
    lyricLineAnimator = null
    resetLyricSlotTransforms()
}

/** The small line under the sung one: shown only while a conversion for the sung line is. */
internal fun AmbientActivity.setSubLyric(sub: LyricLine?, sweep: Boolean, revealed: Float) {
    if (!this::subLyricView.isInitialized || !this::centreLyricSlot.isInitialized) return
    val shown = sub != null
    if (shown != subLyricShown) {
        subLyricShown = shown
        subLyricView.visibility = if (shown) View.VISIBLE else View.GONE
        centreLyricSlot.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            centreSlotBaseHeightPx + if (shown) centreSubHeightPx else 0,
        )
        lyricViews.getOrNull(lyricViews.size / 2)?.gravity = if (shown) {
            Gravity.BOTTOM or
                AmbientStyleRender.gravityOf(style.lyricAlign)
        } else {
            AmbientStyleRender.textGravityOf(style.lyricAlign)
        }
    }
    subLyricView.text = when {
        sub == null -> ""
        sweep -> karaokeText(sub, revealed)
        else -> styledLyricText(sub.text)
    }
}

/** A line mid-sweep — the sung line, or the small converted line under it at its. */
/** Lyric text in the style's case. */
internal fun AmbientActivity.styledLyricText(text: String): String =
    if (style.uppercaseLyrics) text.uppercase(Locale.getDefault()) else text

internal fun AmbientActivity.karaokeText(line: LyricLine, revealed: Float): CharSequence {
    val text = styledLyricText(line.text)
    val sung = revealed.coerceIn(0f, text.length.toFloat())
    val whole = sung.toInt()
    val spannable = SpannableString(text)
    spannable.setSpan(
        ForegroundColorSpan(withAlpha(style.textColorArgb, 0.42f)),
        0,
        text.length,
        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
    )
    if (whole > 0) {
        spannable.setSpan(
            ForegroundColorSpan(style.accentColorArgb),
            0,
            whole,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
        )
    }
    val partial = sung - whole
    if (partial > 0f && whole < text.length) {
        spannable.setSpan(
            ForegroundColorSpan(
                blendColors(
                    withAlpha(style.textColorArgb, 0.42f),
                    style.accentColorArgb,
                    partial,
                ),
            ),
            whole,
            whole + 1,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
        )
    }
    return spannable
}

/** [from] moved [fraction] of the way to [to], channel by channel. */
internal fun AmbientActivity.blendColors(from: Int, to: Int, fraction: Float): Int {
    fun channel(a: Int, b: Int): Int =
        (a + (b - a) * fraction.coerceIn(0f, 1f)).toInt().coerceIn(0, 255)
    return Color.argb(
        channel(Color.alpha(from), Color.alpha(to)),
        channel(Color.red(from), Color.red(to)),
        channel(Color.green(from), Color.green(to)),
        channel(Color.blue(from), Color.blue(to)),
    )
}

/** One of the two lyric buttons tapped: translate or the romanization globe. */
internal fun AmbientActivity.toggleLyricMode(mode: AmbientLyricMode) {
    lyricMode = if (lyricMode == mode) AmbientLyricMode.ORIGINAL else mode
    AmbientPreferences.setLyricMode(this, lyricMode)
    modeAttempted.removeAll { it.endsWith("|$displayedMediaId") }
    lyricWindowKey = null
    updateLyricWindow()
    ensureModeLines()
    updateLyricButtons()
}

/** Romanized or translated lines for the displayed track. */
internal fun AmbientActivity.ensureModeLines() {
    if (lyricMode == AmbientLyricMode.ORIGINAL) {
        modeLoading = false
        updateLyricButtons()
        return
    }
    val id = displayedMediaId ?: return
    val cache = if (lyricMode == AmbientLyricMode.ROMANIZED) {
        romanizedByTrack
    } else {
        translatedByTrack
    }
    if (cache.containsKey(id)) {
        modeLoading = false
        lyricWindowKey = null
        updateLyricWindow()
        updateLyricButtons()
        return
    }
    val original = linesByTrack[id]
    if (original.isNullOrEmpty()) {
        modeLoading = false
        fetchLyricsIfNeeded(displayed, forceRetry = true)
        updateLyricButtons()
        return
    }
    val attemptKey = "$lyricMode|$id"
    if (attemptKey in modeAttempted) {
        modeLoading = false
        updateLyricButtons()
        return
    }
    modeAttempted += attemptKey
    modeLoading = true
    updateLyricButtons()
    val mode = lyricMode
    val target = AppSettings.translationLanguage.value
        .ifBlank { Locale.getDefault().toLanguageTag() }
    scope.launch {
        val converted: List<LyricLine>? = withContext(Dispatchers.IO) {
            runCatching {
                when (mode) {
                    AmbientLyricMode.ROMANIZED ->
                        when (val result = LyricsTranslation.romanize(id, original, target)) {
                            is LyricsTranslation.RomanizationResult.Romanized -> result.lines
                            LyricsTranslation.RomanizationResult.AlreadyRomanized -> null
                            LyricsTranslation.RomanizationResult.Unavailable -> null
                        }
                    AmbientLyricMode.TRANSLATED ->
                        when (val result = LyricsTranslation.translate(id, original, target)) {
                            is LyricsTranslation.Result.Translated -> result.lines
                            is LyricsTranslation.Result.SameLanguage -> null
                            LyricsTranslation.Result.Unavailable -> null
                        }
                    AmbientLyricMode.ORIGINAL -> null
                }
            }.getOrNull()
        }
        if (converted != null) {
            trimCache(cache)
            cache[id] = converted
        }
        if (displayedMediaId != id || lyricMode != mode) return@launch
        modeLoading = false
        if (converted == null) {
            lyricMode = AmbientLyricMode.ORIGINAL
            AmbientPreferences.setLyricMode(this@ensureModeLines, lyricMode)
        }
        lyricWindowKey = null
        updateLyricWindow()
        ensureModeLines()
        updateLyricButtons()
    }
}

/** Both lyric buttons' lit state and spoken labels follow the mode. */
internal fun AmbientActivity.updateLyricButtons() {
    if (!this::globe.isInitialized || !this::translate.isInitialized) return
    val loading = modeLoading
    translate.background = AmbientStyleRender.transportBackground(
        this, style, lit = lyricMode == AmbientLyricMode.TRANSLATED,
    )
    translate.alpha = if (loading && lyricMode == AmbientLyricMode.TRANSLATED) {
        0.55f
    } else {
        1f
    }
    translate.contentDescription = getString(
        when {
            loading && lyricMode == AmbientLyricMode.TRANSLATED ->
                R.string.ambient_lyrics_loading
            lyricMode == AmbientLyricMode.TRANSLATED ->
                R.string.ambient_lyrics_translated_on
            else -> R.string.ambient_lyrics_translated_off
        },
    )
    globe.background = AmbientStyleRender.transportBackground(
        this, style, lit = lyricMode == AmbientLyricMode.ROMANIZED,
    )
    globe.alpha = if (loading && lyricMode == AmbientLyricMode.ROMANIZED) {
        0.55f
    } else {
        1f
    }
    globe.contentDescription = getString(
        when {
            loading && lyricMode == AmbientLyricMode.ROMANIZED ->
                R.string.ambient_lyrics_loading
            lyricMode == AmbientLyricMode.ROMANIZED ->
                R.string.ambient_lyrics_romanized_on
            else -> R.string.ambient_lyrics_romanized_off
        },
    )
}
