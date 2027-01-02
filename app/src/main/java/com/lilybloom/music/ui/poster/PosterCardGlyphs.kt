package com.lilybloom.music.ui.poster

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import androidx.core.graphics.ColorUtils

/** The fractional part, always in 0 to 1, for hash layouts. */
internal fun PosterRenderer.fract(value: Float): Float = value - kotlin.math.floor(value)

/** A skip glyph: a bar and a triangle pointing the way it skips. */
internal fun PosterRenderer.drawSkip(canvas: Canvas, centerX: Float, centerY: Float, size: Float, forward: Boolean) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xF2FFFFFF.toInt() }
    val direction = if (forward) 1f else -1f
    val barX = centerX + direction * size * 0.72f
    canvas.drawRoundRect(
        RectF(barX - size * 0.13f, centerY - size * 0.78f,
            barX + size * 0.13f, centerY + size * 0.78f),
        size * 0.10f, size * 0.10f, paint,
    )
    val path = Path().apply {
        moveTo(centerX - direction * size * 0.62f, centerY - size * 0.78f)
        lineTo(centerX + direction * size * 0.48f, centerY)
        lineTo(centerX - direction * size * 0.62f, centerY + size * 0.78f)
        close()
    }
    canvas.drawPath(path, paint)
}

/** The sleeve cropped to a wide rounded frame, or a lettered tile. */
internal fun PosterRenderer.drawArtworkRect(
    canvas: Canvas,
    bitmap: Bitmap?,
    fallback: String,
    x: Float,
    y: Float,
    width: Float,
    height: Float,
) {
    val bounds = RectF(x, y, x + width, y + height)
    val radius = width * 0.055f
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    if (bitmap != null) {
        val scale = maxOf(width / bitmap.width, height / bitmap.height)
        val matrix = Matrix().apply {
            setScale(scale, scale)
            postTranslate(
                x - (bitmap.width * scale - width) / 2f,
                y - (bitmap.height * scale - height) / 2f,
            )
        }
        paint.shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            .apply { setLocalMatrix(matrix) }
        canvas.drawRoundRect(bounds, radius, radius, paint)
        paint.shader = null
    } else {
        val hue = (fallback.hashCode().toFloat() % 360f + 360f) % 360f
        paint.color = ColorUtils.HSLToColor(floatArrayOf(hue, 0.5f, 0.34f))
        canvas.drawRoundRect(bounds, radius, radius, paint)
        val letter = fallback.trim().firstOrNull()?.uppercase(java.util.Locale.getDefault()) ?: "L"
        val letterPaint = textPaint(height * 0.42f, Color.WHITE, bold = true)
        canvas.drawText(
            letter,
            x + (width - letterPaint.measureText(letter)) / 2f,
            y + height * 0.66f,
            letterPaint,
        )
    }
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = (width * 0.0035f).coerceAtLeast(1f)
    paint.color = 0x33FFFFFF
    canvas.drawRoundRect(bounds, radius, radius, paint)
    paint.style = Paint.Style.FILL
}
