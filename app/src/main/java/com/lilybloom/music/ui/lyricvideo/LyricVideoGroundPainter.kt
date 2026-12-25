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

/** The ground outside the card. */
internal fun LyricVideoPainter.renderBase(): Bitmap {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    when (options.background) {
        LyricVideoBackground.GLASS -> {
            canvas.drawColor(tuned(palette.first(), dark = darkTheme, deep = true))
            drawPalettePools(canvas, alpha = if (darkTheme) 165 else 120)
            drawVignette(canvas)
        }
        LyricVideoBackground.DOMINANT -> {
            val dominant = tuned(palette.first(), dark = darkTheme, deep = false)
            shapePaint.shader = LinearGradient(
                0f, 0f, 0f, height.toFloat(),
                intArrayOf(
                    dominant,
                    ColorUtils.blendARGB(dominant, Color.BLACK, if (darkTheme) 0.34f else 0.10f),
                ),
                null, Shader.TileMode.CLAMP,
            )
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), shapePaint)
            shapePaint.shader = null
            drawVignette(canvas)
        }
        LyricVideoBackground.CUSTOM -> {
            shapePaint.shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                intArrayOf(
                    options.customColor,
                    ColorUtils.blendARGB(options.customColor, Color.BLACK, 0.30f),
                ),
                null, Shader.TileMode.CLAMP,
            )
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), shapePaint)
            shapePaint.shader = null
            drawVignette(canvas)
        }
        LyricVideoBackground.PLAIN -> {
            canvas.drawColor(if (darkTheme) 0xFF0B0B0D.toInt() else 0xFFF4F4F6.toInt())
            shapePaint.shader = LinearGradient(0f, height * 0.55f, 0f, height.toFloat(),
                intArrayOf(Color.TRANSPARENT, ColorUtils.setAlphaComponent(accent, 38)),
                null, Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), shapePaint)
            shapePaint.shader = null
        }
        LyricVideoBackground.GRADIENT -> drawGradient(canvas)
        LyricVideoBackground.ARTWORK_BLUR ->
            drawArtworkGround(canvas, blur = true, mono = false)
        LyricVideoBackground.ARTWORK_SHARP ->
            drawArtworkGround(canvas, blur = false, mono = false)
        LyricVideoBackground.ARTWORK_MONO ->
            drawArtworkGround(canvas, blur = false, mono = true)
        LyricVideoBackground.CUSTOM_IMAGE -> when (options.customImageStyle) {
            LyricVideoCustomImageStyle.BLUR ->
                drawImageGround(canvas, options.customImage, blur = true, mono = false)
            LyricVideoCustomImageStyle.SHARP ->
                drawImageGround(canvas, options.customImage, blur = false, mono = false)
            LyricVideoCustomImageStyle.MONO ->
                drawImageGround(canvas, options.customImage, blur = false, mono = true)
            null -> drawImageGround(canvas, null, blur = false, mono = false)
        }
        LyricVideoBackground.NOIR -> {
            canvas.drawColor(0xFF0A0A0C.toInt())
            drawPalettePools(canvas, alpha = 52)
            drawVignette(canvas)
        }
        LyricVideoBackground.PORCELAIN -> {
            canvas.drawColor(0xFFF7F5F0.toInt())
            shapePaint.shader = LinearGradient(0f, height * 0.55f, 0f, height.toFloat(),
                intArrayOf(Color.TRANSPARENT, ColorUtils.setAlphaComponent(accent, 26)),
                null, Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), shapePaint)
            shapePaint.shader = null
        }
        LyricVideoBackground.MESH -> {
            canvas.drawColor(0xFFF2F0EB.toInt())
            val anchors = listOf(0.16f to 0.12f, 0.88f to 0.30f, 0.24f to 0.88f, 0.84f to 0.92f)
            anchors.forEachIndexed { index, (fx, fy) ->
                val colour = tuned(palette[index % palette.size], dark = false, deep = false)
                shapePaint.shader = RadialGradient(
                    width * fx, height * fy, unit * 0.78f,
                    intArrayOf(ColorUtils.setAlphaComponent(colour, 120), Color.TRANSPARENT),
                    null, Shader.TileMode.CLAMP,
                )
                canvas.drawCircle(width * fx, height * fy, unit * 0.78f, shapePaint)
            }
            shapePaint.shader = null
        }
    }
    return bitmap
}

/** The sleeve across the whole frame, centre-cropped to the frame's shape. */
internal fun LyricVideoPainter.drawArtworkGround(canvas: Canvas, blur: Boolean, mono: Boolean) =
    drawImageGround(canvas, coverBitmap, blur, mono)

internal fun LyricVideoPainter.drawImageGround(
    canvas: Canvas,
    image: Bitmap?,
    blur: Boolean,
    mono: Boolean,
) {
    val cover = image
    if (cover == null || cover.width <= 0 || cover.height <= 0) {
        val dominant = tuned(palette.first(), dark = darkTheme, deep = false)
        canvas.drawColor(dominant)
        drawPalettePools(canvas, alpha = if (darkTheme) 140 else 110)
        drawVignette(canvas)
        return
    }
    val frameAspect = width.toFloat() / height.toFloat()
    val coverAspect = cover.width.toFloat() / cover.height.toFloat()
    val src = if (coverAspect > frameAspect) {
        val cropWidth = (cover.height * frameAspect).toInt().coerceAtLeast(1)
        Rect((cover.width - cropWidth) / 2, 0, (cover.width + cropWidth) / 2, cover.height)
    } else {
        val cropHeight = (cover.width / frameAspect).toInt().coerceAtLeast(1)
        Rect(0, (cover.height - cropHeight) / 2, cover.width, (cover.height + cropHeight) / 2)
    }
    val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    if (mono) {
        paint.colorFilter = ColorMatrixColorFilter(
            ColorMatrix().apply { setSaturation(0f) },
        )
    } else if (blur) {
        paint.colorFilter = ColorMatrixColorFilter(
            ColorMatrix().apply { setSaturation(1.18f) },
        )
    }
    scratchRect.set(0f, 0f, width.toFloat(), height.toFloat())
    if (blur) {
        val softened = smoothBlurredCrop(cover, src, width, height)
        canvas.drawBitmap(softened, null, scratchRect, paint)
        softened.recycle()
    } else {
        canvas.drawBitmap(cover, src, scratchRect, paint)
    }
    shapePaint.style = Paint.Style.FILL
    shapePaint.color = if (blur) 0x2E000000 else 0x40000000
    canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), shapePaint)
    shapePaint.shader = LinearGradient(
        0f, 0f, 0f, height.toFloat(),
        intArrayOf(0x59000000, Color.TRANSPARENT, Color.TRANSPARENT, 0x73000000),
        floatArrayOf(0f, 0.30f, 0.68f, 1f), Shader.TileMode.CLAMP,
    )
    canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), shapePaint)
    shapePaint.shader = null
}

/** The mean luminance of [bitmap], sampled on a grid. */
internal fun LyricVideoPainter.sampleLuminance(bitmap: Bitmap): Double {
    val steps = 24
    var total = 0.0
    var count = 0
    for (iy in 0 until steps) {
        val y = (bitmap.height * (iy + 0.5f) / steps).toInt()
            .coerceIn(0, bitmap.height - 1)
        for (ix in 0 until steps) {
            val x = (bitmap.width * (ix + 0.5f) / steps).toInt()
                .coerceIn(0, bitmap.width - 1)
            total += ColorUtils.calculateLuminance(bitmap.getPixel(x, y))
            count++
        }
    }
    return if (count == 0) 0.0 else total / count
}

/** [colour] at a lightness that reads as a ground in the theme. */
internal fun LyricVideoPainter.tuned(colour: Int, dark: Boolean, deep: Boolean): Int {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(colour, hsl)
    hsl[1] = hsl[1].coerceIn(0.28f, 0.85f)
    hsl[2] = when {
        dark && deep -> hsl[2].coerceIn(0.07f, 0.16f)
        dark -> hsl[2].coerceIn(0.14f, 0.26f)
        deep -> hsl[2].coerceIn(0.84f, 0.92f)
        else -> hsl[2].coerceIn(0.78f, 0.88f)
    }
    return ColorUtils.HSLToColor(hsl)
}

/** Soft pools of the palette colours, for the liquid glass ground. */
internal fun LyricVideoPainter.drawPalettePools(canvas: Canvas, alpha: Int) {
    val anchors = listOf(0.16f to 0.12f, 0.88f to 0.30f, 0.24f to 0.88f, 0.84f to 0.92f)
    anchors.forEachIndexed { index, (fx, fy) ->
        val colour = tuned(palette[index % palette.size], dark = darkTheme, deep = false)
        shapePaint.shader = RadialGradient(
            width * fx, height * fy, unit * 0.78f,
            intArrayOf(ColorUtils.setAlphaComponent(colour, alpha), Color.TRANSPARENT),
            null, Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(width * fx, height * fy, unit * 0.78f, shapePaint)
    }
    shapePaint.shader = null
}

/** A gentle darkening at the foot, where the watermark sits. */
internal fun LyricVideoPainter.drawVignette(canvas: Canvas) {
    shapePaint.shader = LinearGradient(
        0f, height * 0.72f, 0f, height.toFloat(),
        intArrayOf(Color.TRANSPARENT, 0x38000000),
        null, Shader.TileMode.CLAMP,
    )
    canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), shapePaint)
    shapePaint.shader = null
}

internal fun LyricVideoPainter.drawGradient(canvas: Canvas) {
    val colours = palette.map { colour ->
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(colour, hsl)
        hsl[2] = if (darkTheme) hsl[2].coerceIn(0.10f, 0.30f) else hsl[2].coerceIn(0.72f, 0.88f)
        ColorUtils.HSLToColor(hsl)
    }
    shapePaint.shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(),
        intArrayOf(colours[0], colours[2], colours[1]), null, Shader.TileMode.CLAMP)
    canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), shapePaint)
    shapePaint.shader = null
    drawPalettePools(canvas, alpha = 130)
}
