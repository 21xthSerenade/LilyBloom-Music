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
import com.lilybloom.music.floating.FloatingLyricsEngine.Companion.KARAOKE_POLL_MS
import com.lilybloom.music.floating.FloatingLyricsEngine.Companion.LYRIC_BOUNDARY_REARM_TOLERANCE_MS

/** System font scale, bounded the way the card's measure is. */
internal fun FloatingLyricsEngine.lyricFontScale(): Float {
    val metrics = context.resources.displayMetrics
    return if (metrics.density > 0f) {
        (metrics.scaledDensity / metrics.density).coerceIn(0.85f, 1.6f)
    } else {
        1f
    }
}

/** Height of one context row, scaled by the system font size: 36dp for the 18sp words. */
internal fun FloatingLyricsEngine.lyricRowHeightDp(): Float = 36f * lyricFontScale()

/** The sung line's fixed row: two lines of 24sp at the 1.18 leading the view is set with. */
internal fun FloatingLyricsEngine.activeRowHeightDp(): Float = 72f * lyricFontScale()

/** The conversion line's fixed row under the sung line: 26dp for the 13sp words. */
internal fun FloatingLyricsEngine.subRowHeightDp(): Float = 26f * lyricFontScale()

/** Clear space held above and below the conversion row. */
internal fun FloatingLyricsEngine.subGapDp(): Float = 6f * lyricFontScale()

/** Everything the conversion line occupies under the sung line, row and gaps together. */
internal fun FloatingLyricsEngine.subBlockHeightDp(): Float =
    subRowHeightDp() + 2f * subGapDp()

/** Everything in the card that is not a context row, in dp. */
internal fun FloatingLyricsEngine.lyricChromeHeightDp(): Float {
    val conversion = if (lyricMode == AmbientLyricMode.ORIGINAL) {
        0f
    } else {
        2f * subBlockHeightDp()
    }
    return 197f + activeRowHeightDp() + conversion
}

/** How many original lines the card shows at its current height. */
internal fun FloatingLyricsEngine.lyricLineCount(): Int {
    val params = popupParams
    val heightDp = if (params != null && params.height > 0) {
        pxToDp(params.height)
    } else {
        FloatingLyricsPreferences.style.value.heightDp
    }
    if (heightDp <= 0) return 3
    val availableDp = heightDp - lyricChromeHeightDp()
    val contextRows = floor(availableDp / lyricRowHeightDp()).toInt()
    return (contextRows + 1).coerceAtLeast(1)
}

/** Repaints the lyric window for the size the drag just set. */
internal fun FloatingLyricsEngine.refreshLyricsForSize() {
    if (!popupOpen || popupClosing) return
    val count = lyricLineCount()
    if (count == lastLyricLineCount) return
    lastLyricLineCount = count
    lyricRenderKey = ""
    val positionMs = livePositionMs()
    anchorLyricPosition(positionMs, song?.videoId)
    updateLyricWindow(
        positionMs,
        palette(FloatingLyricsPreferences.style.value),
    )
}

/** While a conversion hangs under the sung line. */
internal fun FloatingLyricsEngine.applyLyricConversionPadding() {
    val top = if (lyricMode == AmbientLyricMode.ORIGINAL) {
        0
    } else {
        dp(subBlockHeightDp())
    }
    lyricContainer?.let { container ->
        if (container.paddingTop != top) {
            container.setPadding(0, top, 0, 0)
        }
    }
}

/** The karaoke window: the card's rows split around the sung line by [layoutLyricRows]. */
internal fun FloatingLyricsEngine.updateLyricWindow(positionMs: Long, palette: FloatingPalette) {
    if (popupClosing) return
    val id = song?.videoId
    val askKey = currentAskKey()
    val lines = filteredLines(askKey)
    if (lines.isEmpty() || !filteredLinesTimed) {
        cancelLyricLineTransition()
        lastSungAskKey = null
        lastSungIndex = -1
        val snapshotLine = MediaWidgetSnapshot.load(context)
            .takeIf { it.mediaId == id }
            ?.lyricLine
            .orEmpty()
        val text = snapshotLine.ifBlank {
            context.getString(
                if (askKey != null && askKey in lyricsInFlight) {
                    R.string.floating_lyrics_loading
                } else {
                    R.string.floating_no_lyrics
                },
            )
        }
        val totalLines = lyricLineCount()
        lastLyricLineCount = totalLines
        val key = "single|$askKey|$text|$totalLines"
        if (key == lyricRenderKey) return
        lyricRenderKey = key
        layoutLyricRows(totalLines)
        for (view in previousLyricViews) view.setContextText("")
        lyricView?.apply {
            setTextColor(palette.onBackground)
            this.text = text
        }
        subLyricView?.visibility = if (
            lyricMode == AmbientLyricMode.ORIGINAL
        ) {
            View.GONE
        } else {
            View.VISIBLE
        }
        if (lyricMode != AmbientLyricMode.ORIGINAL) {
            subLyricView?.text = ""
        }
        applyLyricConversionPadding()
        for (view in nextLyricViews) view.setContextText("")
        paintedCentre = Int.MIN_VALUE
        return
    }
    val sungAtMs = lyricWordPositionMs(positionMs, AppSettings.lyricsOffsetMs.value)
    val lineAtMs = sungAtMs + LYRIC_LINE_LEAD_BEYOND_WORD_MS
    var current = currentLineIndex(lines, sungAtMs)
    if (current < 0) current = 0
    val sung = lines[current].value
    scheduleLyricBoundary(
        askKey,
        lines,
        current,
        sungAtMs,
        eligible = lyricScrollOffsetLines == 0f && !lyricTouchDown,
    )
    val subLines = when (lyricMode) {
        AmbientLyricMode.ORIGINAL -> null
        AmbientLyricMode.ROMANIZED ->
            askKey?.let { romanizedByAsk[conversionKey(it)] }
        AmbientLyricMode.TRANSLATED ->
            askKey?.let { translatedByAsk[conversionKey(it)] }
    }
    val sub = subLines
        ?.getOrNull(lines[current].index)
        ?.takeIf { it.text.isNotBlank() && it.text.differsFrom(sung.text) }
        ?.takeIf {
            (current + lyricScrollOffsetLines.roundToInt())
                .coerceIn(0, lines.lastIndex) == current
        }
    val motionStyle = AppSettings.lyricMotionStyle.value
    val sweep = sung.isWordSynced || sung.timingSource?.isWordSynced == true
    val sungEffective = if (
        motionStyle != LyricMotionStyle.KaraokeSweep && sung.words.isEmpty()
    ) {
        val statedEnd = sung.sungUntilMs?.takeIf { it > sung.timeMs }
        val inferredEnd = lines.getOrNull(current + 1)?.value?.timeMs
            ?.takeIf { it > sung.timeMs }
            ?: (sung.timeMs + 4_000L)
        val end = statedEnd ?: minOf(
            inferredEnd,
            syntheticLyricLineEndMs(sung.text, sung.timeMs, null),
        )
        sung.copy(words = syntheticLyricWords(sung.text, sung.timeMs, end))
    } else {
        sung
    }
    scheduleMotionWordOnset(askKey, sungEffective, motionStyle, sungAtMs)
    val motionSweep = sweep || motionStyle != LyricMotionStyle.KaraokeSweep
    val nextStartMs = lines.getOrNull(current + 1)?.value?.timeMs
    val sweepAtMs = lyricSweepPositionMs(
        sungAtMs, sungEffective.timeMs,
        sungEffective.words.lastOrNull()?.endMs ?: sungEffective.endMs,
        sungEffective.words.lastOrNull()?.startMs ?: sungEffective.timeMs,
        nextStartMs,
    )
    val revealed = if (motionSweep) {
        sungEffective.revealedChars(sweepAtMs)
    } else {
        -1f
    }
    val subRevealed = if (sweep && sub != null) {
        sub.revealedChars(sweepAtMs)
    } else {
        -1f
    }
    val totalLines = lyricLineCount()
    lastLyricLineCount = totalLines
    val centre = (current + lyricScrollOffsetLines.roundToInt())
        .coerceIn(0, lines.lastIndex)
    val centreLine = lines[centre].value
    val forced = lyricRenderKey.isEmpty()
    val motionBucket = if (
        motionStyle != LyricMotionStyle.KaraokeSweep &&
        sungAtMs >= sung.timeMs && sungAtMs < sungEffective.endMs + 700L
    ) {
        sungAtMs / KARAOKE_POLL_MS
    } else {
        -1L
    }
    val wordsStarted = sungEffective.words.count { sungAtMs >= it.startMs }
    val key = "window|$askKey|$lyricMode|$current|$centre|$totalLines|${sung.text}|" +
        "$motionStyle|$motionBucket|$wordsStarted|" +
        "${revealed.toInt()}|${((revealed % 1f) * 4f).toInt()}|" +
        "${sub?.text}|${subRevealed.toInt()}|" +
        "${((subRevealed % 1f) * 4f).toInt()}"
    if (key == lyricRenderKey) return
    lyricRenderKey = key
    val windowMoved = forced || centre != paintedCentre ||
        totalLines != paintedTotalLines || askKey != paintedAskKey
    if (windowMoved) {
        val (beforeCount, afterCount) = layoutLyricRows(totalLines)
        val firstShown = previousLyricViews.size - beforeCount
        for (index in 0 until beforeCount) {
            previousLyricViews[firstShown + index].setContextText(
                lines.getOrNull(centre - beforeCount + index)
                    ?.value?.text.orEmpty(),
            )
        }
        for (index in 0 until afterCount) {
            nextLyricViews[index].setContextText(
                lines.getOrNull(centre + 1 + index)
                    ?.value?.text.orEmpty(),
            )
        }
        paintedCentre = centre
        paintedTotalLines = totalLines
        paintedAskKey = askKey
    }
    lyricView?.let { view ->
        when {
            centre != current -> view.setPlainText(
                centreLine.text, sungSpannable,
            )
            motionSweep -> setKaraokeText(
                view, sungEffective, revealed, palette, isSub = false,
                positionMs = sungAtMs, motionStyle = motionStyle,
            )
            else -> view.setPlainText(sung.text, sungSpannable)
        }
        if (view.currentTextColor != palette.onBackground) {
            view.setTextColor(palette.onBackground)
        }
    }
    applyLyricConversionPadding()
    subLyricView?.apply {
        val targetVisibility = if (
            lyricMode == AmbientLyricMode.ORIGINAL
        ) {
            View.GONE
        } else {
            View.VISIBLE
        }
        if (visibility != targetVisibility) {
            visibility = targetVisibility
        }
        when {
            sub == null -> setPlainText("", subSpannable)
            sweep -> setKaraokeText(
                this, sub, subRevealed, palette, isSub = true,
                positionMs = sungAtMs,
                motionStyle = LyricMotionStyle.KaraokeSweep,
            )
            else -> setPlainText(sub.text, subSpannable)
        }
        if (currentTextColor != palette.muted) {
            setTextColor(palette.muted)
        }
    }
    val naturalStep = playing && !scrubbing && popupOpen &&
        centre == current && lyricScrollOffsetLines == 0f &&
        !lyricTouchDown &&
        lineAtMs >= sung.timeMs &&
        lastSungAskKey == askKey && current == lastSungIndex + 1
    lastSungAskKey = askKey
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

/** Arms the next line change on its own timestamp, ambient's boundary wake. */
internal fun FloatingLyricsEngine.scheduleLyricBoundary(
    askKey: String?,
    lines: List<IndexedValue<LyricLine>>,
    current: Int,
    sungAtMs: Long,
    eligible: Boolean,
) {
    val nextIndex = if (
        sungAtMs < lyricLineActivationMs(null, lines.first().value.timeMs)
    ) {
        0
    } else {
        current + 1
    }
    val next = lines.getOrNull(nextIndex)?.value
    if (!playing || !popupOpen || scrubbing || next == null) {
        cancelLyricBoundary()
        if (scrubbing || !popupOpen) cancelLyricLineTransition()
        return
    }
    val speed = playbackSpeed()
    val now = SystemClock.uptimeMillis()
    val sungAtNow = extrapolatedSungAtMs(sungAtMs, now, speed)
    val activationMs = lyricLineActivationMs(
        lines.getOrNull(nextIndex - 1)?.value?.timeMs, next.timeMs,
    )
    val remainingMs = ((activationMs - sungAtNow) / speed).roundToLong()
    if (remainingMs <= 0L) {
        cancelLyricBoundary()
        return
    }
    val key = "$askKey|$nextIndex|${next.timeMs}"
    val boundaryUptimeMs = now + remainingMs
    if (key == lyricBoundaryKey &&
        eligible == boundaryArmedEligible &&
        abs(boundaryUptimeMs - lyricBoundaryUptimeMs) <=
        LYRIC_BOUNDARY_REARM_TOLERANCE_MS
    ) {
        return
    }
    lyricBoundaryKey = key
    lyricBoundaryAskKey = askKey
    lyricBoundaryNextIndex = nextIndex
    lyricBoundaryUptimeMs = boundaryUptimeMs
    handler.removeCallbacks(lyricBoundary)
    handler.postAtTime(lyricBoundary, boundaryUptimeMs)
    boundaryArmedEligible = eligible
}

/** Arms the next word onset under a motion style on its own timestamp. */
internal fun FloatingLyricsEngine.scheduleMotionWordOnset(
    askKey: String?,
    line: LyricLine,
    motionStyle: LyricMotionStyle,
    sungAtMs: Long,
) {
    val next = if (
        motionStyle == LyricMotionStyle.KaraokeSweep ||
        !playing || !popupOpen || scrubbing
    ) {
        null
    } else {
        line.words.firstOrNull { it.startMs + 90L > sungAtMs }
    }
    if (next == null) {
        cancelMotionWordOnset()
        return
    }
    val speed = playbackSpeed()
    val now = SystemClock.uptimeMillis()
    val sungAtNow = extrapolatedSungAtMs(sungAtMs, now, speed)
    val remainingMs = ((next.startMs - 90L - sungAtNow) / speed).roundToLong()
    if (remainingMs <= 0L) {
        cancelMotionWordOnset()
        return
    }
    val key = "$askKey|${line.timeMs}|${next.startMs}|$motionStyle"
    val onsetUptimeMs = now + remainingMs + 1L
    if (key == motionOnsetKey &&
        abs(onsetUptimeMs - motionOnsetUptimeMs) <=
        LYRIC_BOUNDARY_REARM_TOLERANCE_MS
    ) {
        return
    }
    motionOnsetKey = key
    motionOnsetUptimeMs = onsetUptimeMs
    handler.removeCallbacks(motionWordOnset)
    handler.postAtTime(motionWordOnset, onsetUptimeMs)
}

internal fun FloatingLyricsEngine.cancelMotionWordOnset() {
    handler.removeCallbacks(motionWordOnset)
    motionOnsetKey = null
    motionOnsetUptimeMs = 0L
}

/** The sung time extrapolated from the anchored sample to now. */
internal fun FloatingLyricsEngine.extrapolatedSungAtMs(
    sungAtMs: Long,
    nowUptimeMs: Long,
    speed: Float,
): Long {
    if (lyricAnchorPositionMs < 0L || lyricClockStalled ||
        lyricAnchorMediaId != song?.videoId
    ) {
        return sungAtMs
    }
    val ageMs = nowUptimeMs - lyricAnchorUptimeMs
    if (ageMs < 0L) return sungAtMs
    return lyricWordPositionMs(
        lyricAnchorPositionMs + (ageMs * speed).roundToLong(),
        AppSettings.lyricsOffsetMs.value,
    )
}

internal fun FloatingLyricsEngine.cancelLyricBoundary() {
    handler.removeCallbacks(lyricBoundary)
    lyricBoundaryKey = null
    lyricBoundaryAskKey = null
    lyricBoundaryNextIndex = -1
    lyricBoundaryUptimeMs = 0L
    boundaryArmedEligible = null
}
