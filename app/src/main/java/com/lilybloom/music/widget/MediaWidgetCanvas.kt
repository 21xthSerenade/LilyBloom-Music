package com.lilybloom.music.widget

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader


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

// ---- scrim and corners ----

/** The darkening under the track text, so white type reads on any cover. */
internal fun Canvas.scrimBottom(bandPx: Int) {
    val top = (height - bandPx * MediaWidgetArt.SCRIM_SCALE).coerceAtLeast(0f)
    val stops = intArrayOf(Color.TRANSPARENT, 0x40000000.toInt(), 0xB8000000.toInt())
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
