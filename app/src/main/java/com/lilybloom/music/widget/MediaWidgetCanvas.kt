package com.lilybloom.music.widget

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.roundToInt
import kotlin.math.sqrt


/** Fills the canvas with [src], cropped from its centre rather than squashed. */
internal fun Canvas.fillCentreCropped(src: Bitmap) {
    val scale = maxOf(width.toFloat() / src.width, height.toFloat() / src.height)
    val sampleW = (width / scale).coerceAtMost(src.width.toFloat())
    val sampleH = (height / scale).coerceAtMost(src.height.toFloat())
    val left = (src.width - sampleW) / 2f
    val top = (src.height - sampleH) / 2f
    drawBitmap(
        src,
        Rect(
            left.toInt(),
            top.toInt(),
            (left + sampleW).toInt(),
            (top + sampleH).toInt(),
        ),
        Rect(0, 0, width, height),
        Paint().apply { isFilterBitmap = true },
    )
}

/** What stands in for a cover there isn't one of: a track with no artwork. */
internal fun Canvas.fillPlaceholder(darkMode: Boolean = true) {
    val stops = if (darkMode) {
        intArrayOf(0xFF2E3446.toInt(), 0xFF1B2130.toInt(), 0xFF07090E.toInt())
    } else {
        intArrayOf(0xFFD8DEEA.toInt(), 0xFFB9C2D6.toInt(), 0xFF8E9BB8.toInt())
    }
    drawRect(
        0f,
        0f,
        width.toFloat(),
        height.toFloat(),
        Paint().apply {
            shader = LinearGradient(
                0f, 0f, 0f, height.toFloat(),
                stops,
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP,
            )
        },
    )
}

// ---- the blur ----

/** Blurs the bottom [regionPx] of [source], accelerating downwards. */
internal fun Canvas.blurBottom(source: Bitmap, regionPx: Int, bandPx: Int) {
    val top = source.height - regionPx
    val region = runCatching {
        Bitmap.createBitmap(source, 0, top, source.width, regionPx)
    }.getOrNull() ?: return

    val floorPx = regionPx * MediaWidgetArt.MIN_WORKING_SIGMA / (MediaWidgetArt.BLUR_SIGMAS.first() * bandPx)
    val small = region.halvedTo(floorPx)
    val w = small.width
    val h = small.height
    val pixels = IntArray(w * h)
    if (w >= 2 && h >= 2) small.getPixels(pixels, 0, w, 0, 0, w, h)
    if (small !== region) small.recycle()
    if (region !== source) region.recycle()
    if (w < 2 || h < 2) return

    val toWorking = h.toFloat() / regionPx

    val scratch = IntArray(pixels.size)
    val level = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val paint = Paint().apply { isFilterBitmap = true }

    var applied = 0f
    for (index in MediaWidgetArt.BLUR_SIGMAS.indices) {
        val target = MediaWidgetArt.BLUR_SIGMAS[index] * bandPx * toWorking
        val radius = boxRadiusFor(sqrt((target * target - applied * applied).coerceAtLeast(0f)))
        if (radius >= 1) {
            blurInPlace(pixels, scratch, w, h, radius)
            val step = sigmaOf(radius)
            applied = sqrt(applied * applied + step * step)
        }
        level.setPixels(pixels, 0, w, 0, 0, w, h)

        val soft = BitmapShader(level, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(
                Matrix().apply {
                    setScale(
                        source.width.toFloat() / w,
                        regionPx.toFloat() / h,
                    )
                    postTranslate(0f, top.toFloat())
                },
            )
        }
        val start = top + MediaWidgetArt.STOPS[index] * regionPx
        val end = top + (MediaWidgetArt.STOPS[index] + MediaWidgetArt.STOP_FEATHER).coerceAtMost(1f) * regionPx
        val mask = LinearGradient(
            0f, start, 0f, maxOf(end, start + 1f),
            Color.TRANSPARENT, Color.WHITE, Shader.TileMode.CLAMP,
        )
        paint.shader = ComposeShader(soft, mask, PorterDuff.Mode.DST_IN)
        drawRect(0f, top.toFloat(), source.width.toFloat(), source.height.toFloat(), paint)
    }
    level.recycle()
}

/** [this] halved until another halving would take it below [target] pixels tall. */
internal fun Bitmap.halvedTo(target: Float): Bitmap {
    var current = this
    while (current.height / 2 >= target && current.width / 2 >= 2) {
        val next = Bitmap.createScaledBitmap(
            current,
            current.width / 2,
            current.height / 2,
            true,
        )
        if (current !== this) current.recycle()
        current = next
    }
    return current
}

/** Blurs [pixels] in place, using [scratch] as the intermediate. */
internal fun blurInPlace(pixels: IntArray, scratch: IntArray, w: Int, h: Int, radius: Int) {
    val r = radius.coerceAtMost(maxOf(1, minOf(w, h) - 1))
    repeat(MediaWidgetArt.BLUR_PASSES) {
        boxPass(pixels, scratch, lines = h, lineStride = w, span = w, step = 1, radius = r)
        boxPass(scratch, pixels, lines = w, lineStride = 1, span = h, step = w, radius = r)
    }
}

/** One box-filter pass from [src] to [dst], along whichever axis the strides describe. */
internal fun boxPass(
    src: IntArray,
    dst: IntArray,
    lines: Int,
    lineStride: Int,
    span: Int,
    step: Int,
    radius: Int,
) {
    val window = radius * 2 + 1
    for (line in 0 until lines) {
        val base = line * lineStride
        var r = 0
        var g = 0
        var b = 0
        for (i in -radius..radius) {
            val c = src[base + i.coerceIn(0, span - 1) * step]
            r += (c shr 16) and 0xFF
            g += (c shr 8) and 0xFF
            b += c and 0xFF
        }
        for (i in 0 until span) {
            dst[base + i * step] =
                MediaWidgetArt.OPAQUE or ((r / window) shl 16) or ((g / window) shl 8) or (b / window)
            val gone = src[base + (i - radius).coerceIn(0, span - 1) * step]
            val come = src[base + (i + radius + 1).coerceIn(0, span - 1) * step]
            r += ((come shr 16) and 0xFF) - ((gone shr 16) and 0xFF)
            g += ((come shr 8) and 0xFF) - ((gone shr 8) and 0xFF)
            b += (come and 0xFF) - (gone and 0xFF)
        }
    }
}

/** The Gaussian sigma that [MediaWidgetArt.BLUR_PASSES] box passes of this radius add up to. */
internal fun sigmaOf(radius: Int): Float =
    sqrt(MediaWidgetArt.BLUR_PASSES * (radius.toFloat() * radius + radius) / 3f)

/** [sigmaOf] backwards: the radius to pass to reach this sigma. */
internal fun boxRadiusFor(sigma: Float): Int =
    ((-1f + sqrt(1f + 12f * sigma * sigma / MediaWidgetArt.BLUR_PASSES)) / 2f).roundToInt()

/** Poster edges: a radial falloff so the sleeve reads as a print. */
internal fun Canvas.posterVignette() {
    val radius = maxOf(width, height) * 0.72f
    drawRect(0f, 0f, width.toFloat(), height.toFloat(), Paint().apply {
        shader = RadialGradient(
            width / 2f, height * 0.42f, radius,
            intArrayOf(Color.TRANSPARENT, 0x59000000.toInt()),
            floatArrayOf(0.55f, 1f), Shader.TileMode.CLAMP,
        )
    })
}

// ---- scrim and corners ----

/** The darkening under the transport. */
internal fun Canvas.scrimBottom(bandPx: Int, darkMode: Boolean = true, clearGlass: Boolean = false) {
    val top = (height - bandPx * MediaWidgetArt.SCRIM_SCALE).coerceAtLeast(0f)
    val stops = when {
        clearGlass && darkMode ->
            intArrayOf(Color.TRANSPARENT, 0x14000000.toInt(), 0x47000000)
        clearGlass ->
            intArrayOf(Color.TRANSPARENT, 0x14FFFFFF.toInt(), 0x47FFFFFF)
        darkMode ->
            intArrayOf(Color.TRANSPARENT, 0x40000000.toInt(), 0xB8000000.toInt())
        else ->
            intArrayOf(Color.TRANSPARENT, 0x40FFFFFF, 0xC7FFFFFF.toInt())
    }
    drawRect(
        0f,
        top,
        width.toFloat(),
        height.toFloat(),
        Paint().apply {
            shader = LinearGradient(
                0f, top, 0f, height.toFloat(),
                stops,
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP,
            )
        },
    )
}

/** The same bitmap with its corners rounded off. */
internal fun Bitmap.withRoundedCorners(radiusPx: Float, alpha: Int = 255): Bitmap {
    if (radiusPx <= 0f && alpha == 255) return this
    val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    Canvas(out).drawRoundRect(
        RectF(0f, 0f, width.toFloat(), height.toFloat()),
        radiusPx,
        radiusPx,
        Paint().apply {
            isAntiAlias = true
            this.alpha = alpha
            shader = BitmapShader(this@withRoundedCorners, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        },
    )
    return out
}
