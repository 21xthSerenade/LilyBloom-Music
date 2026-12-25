package com.lilybloom.music.ui.lyricvideo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.graphics.ColorUtils
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.lilybloom.music.R
import com.lilybloom.music.data.lyrics.LyricMotionSample
import com.lilybloom.music.data.lyrics.LyricMotionStyle
import com.lilybloom.music.data.lyrics.lyricLineActivationMs
import com.lilybloom.music.data.lyrics.lyricMotionParticles
import com.lilybloom.music.data.lyrics.lyricMotionWordColor
import com.lilybloom.music.data.lyrics.lyricSweepPositionMs
import com.lilybloom.music.data.lyrics.rustTokenColor
import com.lilybloom.music.data.lyrics.rustTokens
import com.lilybloom.music.data.lyrics.sampleLyricMotion
import com.lilybloom.music.data.lyrics.sampleLyricMotionChar
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.fonts.BuiltInLyricFonts
import com.lilybloom.music.ui.fonts.ImportedFonts
import com.lilybloom.music.ui.fonts.builtInTypeface
import com.lilybloom.music.ui.player.LyricsShareLine
import com.lilybloom.music.ui.player.LyricsShareRequest
import com.lilybloom.music.ui.player.ShareFramePainter
import com.lilybloom.music.ui.replay.ellipsised
import com.lilybloom.music.ui.replay.loadBitmap
import com.lilybloom.music.ui.replay.paletteOf
import com.lilybloom.music.ui.watermark.watermarkPillOrigin
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The face for the options at [weight], with whether bold must be faked because the. */
internal fun resolveTypeface(
    context: Context,
    options: LyricVideoOptions,
): Pair<Typeface, Boolean> {
    if (options.font == LyricVideoFont.IMPORTED) {
        ImportedFonts.typefaceFor(options.importedFontPath, options.weight.cssWeight)
            ?.let { return it }
    }
    val font = BuiltInLyricFonts.firstOrNull { it.id == options.font.catalogId }
        ?: BuiltInLyricFonts.first()
    return builtInTypeface(context, font, options.weight.cssWeight)
}

/** A painter ready to draw, sleeve loaded. */
internal suspend fun lyricVideoPainter(
    context: Context,
    request: LyricsShareRequest,
    lines: List<LyricsShareLine>,
    options: LyricVideoOptions,
    darkTheme: Boolean,
    segments: List<Pair<Long, Long>>,
    cover: Bitmap? = null,
    coverLoaded: Boolean = false,
    preview: Boolean = false,
): LyricVideoPainter = withContext(Dispatchers.Default) {
    val sleeve = if (coverLoaded) cover else request.artworkUrl?.let {
        loadLyricVideoCover(context, it)
    }
    LyricVideoPainter(
        context, request, lines, options, darkTheme, sleeve, segments, preview,
        lyricsOffsetMs = AppSettings.lyricsOffsetMs.value,
    )
}

/** The sleeve for the lyric video, sharp first. */
internal suspend fun loadLyricVideoCover(context: Context, url: String): Bitmap? {
    val large = runCatching {
        val request = ImageRequest.Builder(context)
            .data(url.artworkAt(COVER_PX) ?: url)
            .size(COVER_PX)
            .allowHardware(false)
            .memoryCachePolicy(coil3.request.CachePolicy.ENABLED)
            .diskCachePolicy(coil3.request.CachePolicy.ENABLED)
            .build()
        (SingletonImageLoader.get(context).execute(request) as? SuccessResult)
            ?.image?.toBitmap()
    }.getOrNull()
    return large ?: loadBitmap(context, url, COVER_PX)
}

/** The sleeve size asked for: covers the card at 1080p and gives the full-frame grounds a. */
internal const val COVER_PX = 1600
