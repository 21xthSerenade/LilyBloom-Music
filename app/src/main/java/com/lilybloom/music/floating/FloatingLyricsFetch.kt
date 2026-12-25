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

/** The ask's sung lines, blank gaps dropped and each line's original index kept for the. */
internal fun FloatingLyricsEngine.filteredLines(
    askKey: String?,
): List<IndexedValue<LyricLine>> {
    val source = askKey?.let { linesByAsk[it] }
    if (askKey == filteredLinesAskKey &&
        source === filteredLinesSource
    ) {
        return filteredLines
    }
    val filtered = source
        ?.withIndex()
        ?.filter { it.value.text.isNotBlank() }
        .orEmpty()
    filteredLinesAskKey = askKey
    filteredLinesSource = source
    filteredLines = filtered
    filteredLinesTimed = filtered.any { it.value.timeMs > 0L }
    filteredLinesSorted = filtered.zipWithNext().all { (a, b) ->
        a.value.timeMs <= b.value.timeMs
    }
    return filtered
}

/** The last line whose timestamp the song has reached. */
internal fun FloatingLyricsEngine.currentLineIndex(
    lines: List<IndexedValue<LyricLine>>,
    sungAtMs: Long,
): Int {
    fun activation(index: Int): Long = lyricLineActivationMs(
        lines.getOrNull(index - 1)?.value?.timeMs,
        lines[index].value.timeMs,
    )
    if (!filteredLinesSorted) {
        return lines.indices.lastOrNull { activation(it) <= sungAtMs } ?: -1
    }
    var low = 0
    var high = lines.size
    while (low < high) {
        val mid = (low + high) / 2
        if (activation(mid) <= sungAtMs) {
            low = mid + 1
        } else {
            high = mid
        }
    }
    return low - 1
}

/** Where a conversion is going, the player's target rule. */
internal fun FloatingLyricsEngine.conversionTarget(): String =
    AppSettings.translationLanguage.value
        .ifBlank { Locale.getDefault().toLanguageTag() }

/** A conversion's cache key: the ask its original was made under, plus the target. */
internal fun FloatingLyricsEngine.conversionKey(askKey: String): String =
    "$askKey|${conversionTarget()}"

/** A lyric setting changed: the playing track is re-asked. */
internal fun FloatingLyricsEngine.onLyricsSettingsChanged() {
    if (destroyed) return
    lyricRenderKey = ""
    fetchLyricsIfNeeded(song)
    ensureModeLines()
    refresh()
}

/** The player's lookup, asked from here only when the player has not already answered it. */
internal fun FloatingLyricsEngine.fetchLyricsIfNeeded(forSong: Song?, forceRetry: Boolean = false) {
    val id = forSong?.videoId ?: return
    val sources = if (AppSettings.syncedLyrics.value) {
        AppSettings.lyricsSources.value
    } else {
        emptySet()
    }
    if (sources.isEmpty()) return
    val askKey = lyricsAskKey(id)
    if (askKey in lyricsInFlight) return
    val duration = (if (song?.videoId == id) {
        controller?.duration?.takeIf { it > 0L }
    } else {
        null
    }) ?: forSong.durationMillis().takeIf { it > 0L } ?: 0L
    val missedUnder = lyricsMissedUnder[askKey]
    if (missedUnder == null && linesByAsk.containsKey(askKey)) return
    if (!forceRetry && missedUnder != null &&
        (duration <= 0L || duration == missedUnder)
    ) {
        return
    }
    if (duration <= 0L && forSong.localUri == null) return
    lyricsInFlight += askKey
    val localUri = forSong.localUri
    lyricsJob = scope.launch {
        var embeddedPlain: List<LyricLine>? = null
        if (localUri != null) {
            EmbeddedLyrics.forUri(context, localUri)
                ?.let { embedded ->
                    linesByAsk[askKey] = embedded
                    if (EmbeddedLyrics.isSynced(embedded)) {
                        lyricsInFlight -= askKey
                        lyricsMissedUnder.remove(askKey)
                        if (song?.videoId == id) {
                            lyricRenderKey = ""
                            ensureModeLines()
                            refresh()
                        }
                        return@launch
                    }
                    embeddedPlain = embedded
                }
            if (embeddedPlain != null && song?.videoId == id) {
                lyricRenderKey = ""
                refresh()
            }
        }
        if (duration <= 0L) {
            lyricsInFlight -= askKey
            lyricsMissedUnder[askKey] = duration
            if (song?.videoId == id) {
                lyricRenderKey = ""
                ensureModeLines()
                refresh()
            }
            return@launch
        }
        val found = withContext(Dispatchers.IO) {
            runCatching {
                LyricsRepository.lyrics(
                    videoId = id,
                    title = forSong.title,
                    artist = forSong.artist,
                    durationMs = duration,
                    album = forSong.albumName,
                    sources = sources,
                    order = AppSettings.lyricsSourceOrder.value,
                    prioritizeSyllableSync =
                        AppSettings.prioritizeSyllableSync.value,
                )?.lines
            }.getOrNull()
        }
        lyricsInFlight -= askKey
        val selected = found?.takeIf {
            embeddedPlain == null || EmbeddedLyrics.isSynced(it)
        } ?: embeddedPlain
        when {
            selected == null -> {
                linesByAsk.remove(askKey)
                lyricsMissedUnder[askKey] = duration
            }
            !EmbeddedLyrics.isSynced(selected) -> {
                linesByAsk[askKey] = selected
                lyricsMissedUnder[askKey] = duration
            }
            else -> {
                linesByAsk[askKey] = selected
                lyricsMissedUnder.remove(askKey)
            }
        }
        if (song?.videoId == id) {
            lyricRenderKey = ""
            ensureModeLines()
            refresh()
        }
    }
}

internal fun FloatingLyricsEngine.toggleLyricMode(mode: AmbientLyricMode) {
    lyricMode = if (lyricMode == mode) AmbientLyricMode.ORIGINAL else mode
    AmbientPreferences.setLyricMode(context, lyricMode)
    val askKey = currentAskKey()
    if (askKey != null) {
        modeAttempted.removeAll { it.contains("|$askKey|") }
    }
    lyricRenderKey = ""
    updateLyricButtons()
    ensureModeLines()
    refresh()
}

/** Translated or romanized lines for the playing track. */
internal fun FloatingLyricsEngine.ensureModeLines() {
    if (lyricMode == AmbientLyricMode.ORIGINAL) {
        modeLoading = false
        updateLyricButtons()
        return
    }
    val id = song?.videoId ?: return
    val askKey = lyricsAskKey(id)
    val key = conversionKey(askKey)
    val cache = if (lyricMode == AmbientLyricMode.ROMANIZED) {
        romanizedByAsk
    } else {
        translatedByAsk
    }
    if (cache.containsKey(key)) {
        modeLoading = false
        lyricRenderKey = ""
        updateLyricButtons()
        return
    }
    val original = linesByAsk[askKey]
    if (original.isNullOrEmpty()) {
        modeLoading = false
        fetchLyricsIfNeeded(song)
        updateLyricButtons()
        return
    }
    if (!EmbeddedLyrics.isSynced(original)) {
        modeLoading = false
        updateLyricButtons()
        return
    }
    val attemptKey = "$lyricMode|$key"
    if (attemptKey in modeAttempted) {
        modeLoading = false
        updateLyricButtons()
        return
    }
    modeAttempted += attemptKey
    modeLoading = true
    updateLyricButtons()
    val mode = lyricMode
    val target = conversionTarget()
    modeJob?.cancel()
    modeJob = scope.launch {
        val converted: List<LyricLine>? = withContext(Dispatchers.IO) {
            runCatching {
                when (mode) {
                    AmbientLyricMode.ROMANIZED ->
                        when (val result =
                            LyricsTranslation.romanize(id, original, target)) {
                            is LyricsTranslation.RomanizationResult.Romanized ->
                                result.lines
                            else -> null
                        }
                    AmbientLyricMode.TRANSLATED ->
                        when (val result =
                            LyricsTranslation.translate(id, original, target)) {
                            is LyricsTranslation.Result.Translated -> result.lines
                            else -> null
                        }
                    AmbientLyricMode.ORIGINAL -> null
                }
            }.getOrNull()
        }
        if (converted != null) cache[key] = converted
        if (song?.videoId != id || lyricMode != mode ||
            currentAskKey() != askKey
        ) {
            return@launch
        }
        modeLoading = false
        if (converted == null) {
            lyricMode = AmbientLyricMode.ORIGINAL
            AmbientPreferences.setLyricMode(context, lyricMode)
        }
        lyricRenderKey = ""
        updateLyricButtons()
        refresh()
    }
}

/** Both lyric buttons' lit state and spoken labels follow the mode. */
internal fun FloatingLyricsEngine.updateLyricButtons() {
    if (popupClosing) {
        popupStyleDirty = true
        return
    }
    val palette = palette(FloatingLyricsPreferences.style.value)
    val key = "$lyricMode|$modeLoading|" +
        "${palette.onBackground}|${palette.muted}"
    if (key == lyricButtonsKey) return
    lyricButtonsKey = key
    translateButton?.apply {
        setColorFilter(
            if (lyricMode == AmbientLyricMode.TRANSLATED) {
                palette.onBackground
            } else {
                palette.muted
            },
        )
        alpha = if (modeLoading &&
            lyricMode == AmbientLyricMode.TRANSLATED
        ) {
            0.55f
        } else {
            1f
        }
        contentDescription = context.getString(
            when {
                modeLoading && lyricMode == AmbientLyricMode.TRANSLATED ->
                    R.string.floating_lyrics_loading
                lyricMode == AmbientLyricMode.TRANSLATED ->
                    R.string.floating_translate_on
                else -> R.string.floating_translate_off
            },
        )
    }
    romanizeButton?.apply {
        setColorFilter(
            if (lyricMode == AmbientLyricMode.ROMANIZED) {
                palette.onBackground
            } else {
                palette.muted
            },
        )
        alpha = if (modeLoading &&
            lyricMode == AmbientLyricMode.ROMANIZED
        ) {
            0.55f
        } else {
            1f
        }
        contentDescription = context.getString(
            when {
                modeLoading && lyricMode == AmbientLyricMode.ROMANIZED ->
                    R.string.floating_lyrics_loading
                lyricMode == AmbientLyricMode.ROMANIZED ->
                    R.string.floating_romanize_on
                else -> R.string.floating_romanize_off
            },
        )
    }
}
