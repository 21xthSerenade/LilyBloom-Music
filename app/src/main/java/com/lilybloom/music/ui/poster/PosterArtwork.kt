package com.lilybloom.music.ui.poster

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.graphics.ColorUtils
import com.lilybloom.music.R
import com.lilybloom.music.ui.replay.Fonts
import com.lilybloom.music.ui.replay.ellipsised
import com.lilybloom.music.ui.replay.loadBitmap
import com.lilybloom.music.ui.watermark.WatermarkPosition
import com.lilybloom.music.ui.watermark.watermarkPillOrigin
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** Sleeves for [songs], loaded side by side and shared by preview and export. */
internal suspend fun loadPosterArtwork(
    context: Context,
    songs: List<com.lilybloom.music.data.model.Song>,
    px: Int = com.lilybloom.music.data.model.POSTER_ART_PX,
): Map<String, Bitmap> = coroutineScope {
    songs.map { song ->
        async {
            val url = song.thumbnailUrl ?: return@async null
            loadBitmap(context, url, px)?.let { song.videoId to it }
        }
    }.awaitAll().filterNotNull().toMap()
}

/** A soft placeholder from a sleeve already in hand. */
internal fun blurredPlaceholder(source: Bitmap): Bitmap {
    val smallSide = 40
    val scale = smallSide.toFloat() / maxOf(source.width, source.height)
    val smallW = (source.width * scale).roundToInt().coerceAtLeast(1)
    val smallH = (source.height * scale).roundToInt().coerceAtLeast(1)
    var current = source
    while (current.width > smallW * 2 || current.height > smallH * 2) {
        current = Bitmap.createScaledBitmap(
            current,
            (current.width / 2).coerceAtLeast(smallW),
            (current.height / 2).coerceAtLeast(smallH),
            true,
        )
    }
    val small = Bitmap.createScaledBitmap(current, smallW, smallH, true)
    var up = small
    while (up.width < source.width / 2 || up.height < source.height / 2) {
        up = Bitmap.createScaledBitmap(
            up,
            (up.width * 2).coerceAtMost(source.width),
            (up.height * 2).coerceAtMost(source.height),
            true,
        )
    }
    return Bitmap.createScaledBitmap(up, source.width, source.height, true)
}

/** The user's photo with the chosen enhancement applied, on device. */
internal fun enhancePhoto(source: Bitmap, enhance: PosterEnhance): Bitmap {
    if (enhance == PosterEnhance.OFF) return source
    var bitmap = source
    if (enhance == PosterEnhance.HD) {
        val scale = minOf(1.5f, 2400f / maxOf(source.width, source.height).toFloat())
        if (scale > 1.02f) {
            bitmap = Bitmap.createScaledBitmap(
                source,
                (source.width * scale).roundToInt().coerceAtLeast(1),
                (source.height * scale).roundToInt().coerceAtLeast(1),
                true,
            )
        }
    }
    val sharpened = sharpen(bitmap, if (enhance == PosterEnhance.HD) 0.55f else 0.8f)
    return if (enhance == PosterEnhance.HD) liftColour(sharpened) else sharpened
}

private fun sharpen(source: Bitmap, amount: Float): Bitmap {
    val width = source.width
    val height = source.height
    if (width < 3 || height < 3) return source
    val pixels = IntArray(width * height)
    source.getPixels(pixels, 0, width, 0, 0, width, height)
    val out = pixels.copyOf()
    val centre = 1f + 4f * amount
    for (y in 1 until height - 1) {
        for (x in 1 until width - 1) {
            val i = y * width + x
            val c = pixels[i]
            val alpha = Color.alpha(c)
            if (alpha == 0) continue
            fun channel(shift: Int): Int {
                val value = centre * ((c shr shift) and 0xFF) -
                    amount * (((pixels[i - 1] shr shift) and 0xFF) + ((pixels[i + 1] shr shift) and 0xFF) +
                        ((pixels[i - width] shr shift) and 0xFF) + ((pixels[i + width] shr shift) and 0xFF))
                return value.roundToInt().coerceIn(0, 255)
            }
            out[i] = Color.argb(alpha, channel(16), channel(8), channel(0))
        }
    }
    return Bitmap.createBitmap(out, width, height, Bitmap.Config.ARGB_8888)
}

private fun liftColour(source: Bitmap): Bitmap {
    val result = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
    val matrix = android.graphics.ColorMatrix().apply { setSaturation(1.12f) }
    val paint = Paint().apply { colorFilter = android.graphics.ColorMatrixColorFilter(matrix) }
    Canvas(result).drawBitmap(source, 0f, 0f, paint)
    return result
}
