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
import com.lilybloom.music.island.DynamicIslandEngine.Companion.COVER_PX
import com.lilybloom.music.island.DynamicIslandEngine.Companion.COVER_RETRY_MS

/** Decodes [song]'s cover at the exact rung the island draws, into [coverCache]. */
internal fun DynamicIslandEngine.loadCoverIfNeeded(song: Song) {
    val cached = coverCache[song.videoId]
    if (cached != null) {
        if (lastMediaId == song.videoId && coverForMediaId != song.videoId) {
            coverBitmap = cached.bitmap
            artworkColor = cached.color
            artworkPalette = cached.palette
            coverForMediaId = song.videoId
            lastPaintedCoverBitmap = cached.bitmap
            coverView?.setImageBitmap(cached.bitmap)
            headerCover?.setImageBitmap(cached.bitmap)
            setCoverTransitionBlur(false)
            applyProgress()
            waveformView?.barColor = artworkColor
            expandedWaveformView?.barColor = artworkColor
        }
        return
    }
    if (song.videoId in coverInFlight) return
    val now = android.os.SystemClock.elapsedRealtime()
    val lastAttempt = coverAttemptAtMs[song.videoId] ?: 0L
    if (now - lastAttempt < COVER_RETRY_MS &&
        lastAttempt >= lastTrackChangeAtMs
    ) {
        return
    }
    val url = song.artworkAt(COVER_PX) ?: song.thumbnailUrl ?: return
    coverAttemptAtMs[song.videoId] = now
    coverInFlight += song.videoId
    scope.launch {
        try {
            val request = ImageRequest.Builder(context)
                .data(url)
                .size(COVER_PX)
                .allowHardware(false)
                .build()
            val result = runCatching {
                SingletonImageLoader.get(context).execute(request)
            }.getOrNull()
            val bitmap = (result as? SuccessResult)?.image?.toBitmap()
            if (bitmap != null) {
                val (colour, palette) = artworkColours(bitmap)
                coverCache[song.videoId] = CachedCover(bitmap, colour, palette)
                if (lastMediaId == song.videoId) {
                    coverBitmap = bitmap
                    artworkColor = colour
                    artworkPalette = palette
                    coverForMediaId = song.videoId
                    lastPaintedCoverBitmap = bitmap
                    coverView?.setImageBitmap(bitmap)
                    headerCover?.setImageBitmap(bitmap)
                    setCoverTransitionBlur(false)
                    applyProgress()
                    waveformView?.barColor = colour
                    expandedWaveformView?.barColor = colour
                }
            }
        } finally {
            coverInFlight -= song.videoId
        }
    }
}

/** Blurs the previous track's cover while the new one loads. */
internal fun DynamicIslandEngine.setCoverTransitionBlur(blurred: Boolean) {
    for (view in listOfNotNull(coverView, headerCover)) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            view.setRenderEffect(
                if (blurred) {
                    RenderEffect.createBlurEffect(18f, 18f, Shader.TileMode.CLAMP)
                } else {
                    null
                },
            )
        } else {
            view.alpha = if (blurred) 0.55f else 1f
        }
    }
}

/** The cover's colours: a representative colour for the waveform and up to three palette. */
internal fun DynamicIslandEngine.artworkColours(bitmap: Bitmap): Pair<Int, List<Int>> {
    val sample = runCatching {
        Bitmap.createScaledBitmap(bitmap, 24, 24, true)
    }.getOrNull() ?: return Color.WHITE to emptyList()
    val sectors = 8
    val vivid = Array(sectors) { LongArray(4) }
    val dominant = Array(sectors) { LongArray(4) }
    val grey = LongArray(4)
    val hsl = FloatArray(3)
    for (x in 0 until sample.width) {
        for (y in 0 until sample.height) {
            val pixel = sample.getPixel(x, y)
            if (Color.alpha(pixel) < 128) continue
            ColorUtils.colorToHSL(pixel, hsl)
            val sector = ((hsl[0] / 360f * sectors).toInt()) % sectors
            fun add(bucket: LongArray) {
                bucket[0] += Color.red(pixel)
                bucket[1] += Color.green(pixel)
                bucket[2] += Color.blue(pixel)
                bucket[3]++
            }
            if (hsl[1] > 0.25f && hsl[2] in 0.18f..0.85f) add(vivid[sector])
            if (hsl[1] > 0.08f && hsl[2] in 0.03f..0.97f) {
                add(dominant[sector])
            } else {
                add(grey)
            }
        }
    }
    if (sample !== bitmap) sample.recycle()
    fun ranked(buckets: Array<LongArray>): List<LongArray> {
        val sorted = buckets.filter { it[3] > 0L }
            .sortedByDescending { it[3] }
        if (sorted.isEmpty()) return emptyList()
        val strongest = sorted.first()[3]
        return sorted.filter { it[3] >= strongest * 0.15f }.take(3)
    }
    val chosen = ranked(vivid).ifEmpty { ranked(dominant) }
        .ifEmpty { listOf(grey).filter { it[3] > 0L } }
    if (chosen.isEmpty()) return Color.WHITE to emptyList()
    val palette = chosen.map { sum ->
        val average = Color.rgb(
            (sum[0] / sum[3]).toInt(),
            (sum[1] / sum[3]).toInt(),
            (sum[2] / sum[3]).toInt(),
        )
        ColorUtils.colorToHSL(average, hsl)
        if (hsl[1] > 0.08f) hsl[1] = hsl[1].coerceAtLeast(0.5f)
        hsl[2] = hsl[2].coerceIn(0.5f, 0.7f)
        ColorUtils.HSLToColor(hsl)
    }
    return palette.first() to palette
}

/** The line being sung at [positionMs] and the next sung line after it. */
internal fun DynamicIslandEngine.currentLyricLines(positionMs: Long): Pair<LyricLine?, LyricLine?> {
    val lines = lyrics ?: return null to null
    if (lines.none { it.timeMs > 0L }) return null to null
    val at = lyricWordPositionMs(positionMs, AppSettings.lyricsOffsetMs.value)
    val currentIndex = lyricActiveLineIndex(
        lines, at, { it.timeMs }, { it.text.isNotBlank() },
    )
    if (currentIndex < 0) {
        return null to lines.firstOrNull { it.text.isNotBlank() }
    }
    val next = lines.drop(currentIndex + 1).firstOrNull { it.text.isNotBlank() }
    return lines[currentIndex] to next
}

/** [line] as karaoke at [positionMs]: the sung part lit, the rest muted. */
internal fun DynamicIslandEngine.karaokeText(
    line: LyricLine,
    nextLine: LyricLine?,
    positionMs: Long,
    palette: IslandPalette,
): Pair<CharSequence, Int> {
    val at = lyricWordPositionMs(positionMs, AppSettings.lyricsOffsetMs.value)
    val text = line.text
    val sungChars: Float = if (line.words.isNotEmpty()) {
        line.revealedChars(
            lyricSweepPositionMs(
                at, line.timeMs,
                line.words.lastOrNull()?.endMs ?: line.endMs,
                line.words.lastOrNull()?.startMs ?: line.timeMs,
                nextLine?.timeMs,
            ),
        )
    } else {
        val start = line.timeMs
        val statedEnd = line.sungUntilMs ?: nextLine?.timeMs ?: (start + 4_000L)
        val end = statedEnd.coerceIn(start + 800L, start + 8_000L)
        val through = (at - start).toFloat() / (end - start).toFloat()
        through.coerceIn(0f, 1f) * text.length
    }
    val sung = sungChars.toInt().coerceIn(0, text.length)
    val spannable = SpannableString(text)
    spannable.setSpan(
        ForegroundColorSpan(palette.muted),
        0, text.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE,
    )
    if (sung > 0) {
        spannable.setSpan(
            ForegroundColorSpan(palette.accent),
            0, sung, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE,
        )
    }
    val fraction = (sungChars - sung).coerceIn(0f, 1f)
    if (sung < text.length && fraction > 0f) {
        spannable.setSpan(
            ForegroundColorSpan(
                ColorUtils.blendARGB(palette.muted, palette.accent, fraction),
            ),
            sung, sung + 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE,
        )
    }
    val currentWord: IntRange? = if (line.words.isNotEmpty()) {
        val index = line.words.indexOfFirst { at in it.startMs until it.endMs }
        if (index >= 0) line.wordSpans.getOrNull(index) else null
    } else if (sung in 1 until text.length) {
        val start = text.lastIndexOf(' ', sung - 1) + 1
        val end = text.indexOf(' ', sung).takeIf { it >= 0 } ?: text.length
        if (end > start) start until end else null
    } else {
        null
    }
    if (currentWord != null && !currentWord.isEmpty()) {
        spannable.setSpan(
            StyleSpan(Typeface.BOLD),
            currentWord.first,
            (currentWord.last + 1).coerceAtMost(text.length),
            Spannable.SPAN_EXCLUSIVE_EXCLUSIVE,
        )
    }
    return spannable to (sungChars * 20f).toInt()
}

internal fun DynamicIslandEngine.fetchLyricsIfNeeded(song: Song, durationMs: Long) {
    if (lyricsCheckedFor == song.videoId) return
    if (lyricsCache.containsKey(song.videoId)) {
        lyrics = lyricsCache[song.videoId]
        lyricsCheckedFor = song.videoId
        return
    }
    fetchLyrics(song, maxOf(durationMs, song.durationMillis()), prefetch = false)
}

/** Fetches one track's lyrics into [lyricsCache]. */
internal fun DynamicIslandEngine.fetchLyrics(song: Song, durationMs: Long, prefetch: Boolean) {
    val videoId = song.videoId
    if (lyricsCache.containsKey(videoId)) return
    if (lyricsJobs[videoId]?.isActive == true) return
    if (durationMs <= 0L && song.localUri == null) return
    lyricsJobs[videoId] = scope.launch {
        try {
            val found = runCatching {
                val embedded = song.localUri?.let { EmbeddedLyrics.forUri(context, it) }
                when {
                    embedded != null && EmbeddedLyrics.isSynced(embedded) -> embedded
                    !AppSettings.syncedLyrics.value -> embedded
                    durationMs <= 0L -> embedded
                    else -> LyricsRepository.lyrics(
                        videoId = videoId,
                        title = song.title,
                        artist = song.artist,
                        durationMs = durationMs,
                        album = song.albumName,
                        sources = AppSettings.lyricsSources.value,
                        order = AppSettings.lyricsSourceOrder.value,
                        prioritizeSyllableSync = AppSettings.prioritizeSyllableSync.value,
                    )?.lines ?: embedded
                }
            }.getOrNull()
            if (found != null || !prefetch) {
                lyricsCache[videoId] = found
            }
            if (lastMediaId == videoId && (found != null || !prefetch)) {
                lyrics = found
                lyricsCheckedFor = videoId
                lastLyricKey = ""
                lastNextLyric = ""
                refresh()
            }
        } finally {
            lyricsJobs.remove(videoId)
        }
    }
}
