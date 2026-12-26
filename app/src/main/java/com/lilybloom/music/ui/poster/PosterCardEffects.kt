package com.lilybloom.music.ui.poster

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.core.graphics.ColorUtils
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/** Soft bubbles rising inside the card and looping back to the foot. */
internal fun PosterRenderer.drawCardBubbles(
    canvas: Canvas,
    cardW: Float,
    cardH: Float,
    t: Float,
    intensity: Float,
    index: Int,
) {
    val count = (10 + 14 * intensity).roundToInt()
    val fill = effectPaint.apply { style = Paint.Style.FILL; shader = null }
    val rim = effectPaint2.apply { style = Paint.Style.STROKE; shader = null }
    for (i in 0 until count) {
        val seedA = fract(sin((i * 127.1f + index * 311.7f)) * 43758.547f)
        val seedB = fract(sin((i * 269.5f + index * 183.3f)) * 28001.838f)
        val seedC = fract(sin((i * 113.5f + index * 271.9f)) * 12543.123f)
        val radius = cardW * (0.016f + seedC * 0.042f)
        val riseRate = 0.05f + seedB * 0.075f
        val yShare = 1f - fract(seedA + t * riseRate)
        val wobble = sin(t * (1.1f + seedB) + i * 1.7f) * cardW * 0.012f
        val x = cardW * (0.08f + seedB * 0.84f) + wobble
        val y = cardH * yShare
        val fade = sin(yShare * PI.toFloat()).coerceIn(0f, 1f)
        val alpha = ((36 + 90 * seedC) * intensity * fade).roundToInt()
            .coerceIn(0, 255)
        if (alpha <= 0) continue
        fill.shader = RadialGradient(
            x - radius * 0.35f, y - radius * 0.35f, radius * 1.25f,
            intArrayOf(
                ColorUtils.setAlphaComponent(Color.WHITE, alpha / 2),
                ColorUtils.setAlphaComponent(accent, alpha / 3),
                ColorUtils.setAlphaComponent(Color.WHITE, 0),
            ),
            floatArrayOf(0f, 0.72f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(x, y, radius, fill)
        rim.color = ColorUtils.setAlphaComponent(Color.WHITE, alpha)
        rim.strokeWidth = (cardW * 0.0035f).coerceAtLeast(1f)
        canvas.drawCircle(x, y, radius, rim)
        fill.shader = null
        fill.color = ColorUtils.setAlphaComponent(Color.WHITE, (alpha * 1.4f).roundToInt().coerceIn(0, 255))
        canvas.drawCircle(
            x - radius * 0.38f, y - radius * 0.42f,
            (radius * 0.20f).coerceAtLeast(1f), fill,
        )
    }
}

/** Iridescent foil: a rainbow wash whose hues travel with time under fine diagonal lines. */
internal fun PosterRenderer.drawHologram(
    canvas: Canvas,
    cardW: Float,
    cardH: Float,
    t: Float,
    intensity: Float,
) {
    val alpha = (64 * intensity).roundToInt().coerceIn(0, 255)
    val hueBase = (t * 36f) % 360f
    val colours = IntArray(6) { step ->
        val hsl = floatArrayOf((hueBase + step * 60f) % 360f, 0.85f, 0.68f)
        ColorUtils.setAlphaComponent(ColorUtils.HSLToColor(hsl), alpha)
    }
    val paint = effectPaint.apply {
        style = Paint.Style.FILL
        shader = LinearGradient(
            -cardW * 0.4f + (0.5f + 0.5f * sin(t * 0.35f)) * cardW * 0.8f, 0f,
            cardW * 1.2f, cardH,
            colours,
            floatArrayOf(0f, 0.2f, 0.4f, 0.6f, 0.8f, 1f),
            Shader.TileMode.CLAMP,
        )
    }
    canvas.drawRect(0f, 0f, cardW, cardH, paint)
    val linePaint = effectPaint2.apply {
        style = Paint.Style.STROKE
        shader = null
        color = ColorUtils.setAlphaComponent(
            Color.WHITE, (34 * intensity).roundToInt().coerceIn(0, 255),
        )
        strokeWidth = (cardW * 0.004f).coerceAtLeast(1f)
    }
    val spacing = cardW * 0.09f
    val drift = (t * cardW * 0.03f) % spacing
    var x = -cardH * 0.5f + drift
    while (x < cardW + cardH * 0.5f) {
        canvas.drawLine(x, cardH, x + cardH * 0.5f, 0f, linePaint)
        x += spacing
    }
    val streakX = cardW * (0.5f + 0.34f * sin(t * 0.7f))
    val streak = effectPaint.apply {
        style = Paint.Style.FILL
        shader = LinearGradient(
            streakX - cardW * 0.22f, 0f, streakX + cardW * 0.22f, 0f,
            intArrayOf(
                0x00FFFFFF,
                ColorUtils.setAlphaComponent(
                    Color.WHITE, (52 * intensity).roundToInt().coerceIn(0, 255),
                ),
                0x00FFFFFF,
            ),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP,
        )
    }
    canvas.drawRect(0f, 0f, cardW, cardH, streak)
    streak.shader = null
}

/** The bright inner rim: accent light running around the edge. */
internal fun PosterRenderer.drawRimLight(
    canvas: Canvas,
    rect: RectF,
    radius: Float,
    cardW: Float,
    t: Float,
    intensity: Float,
) {
    val pulse = 0.78f + 0.22f * sin(t * 1.9f)
    val paint = effectPaint.apply {
        style = Paint.Style.STROKE
        shader = LinearGradient(
            0f, 0f, rect.width(), rect.height(),
            intArrayOf(
                ColorUtils.setAlphaComponent(
                    Color.WHITE, (200 * intensity * pulse).roundToInt().coerceIn(0, 255),
                ),
                ColorUtils.setAlphaComponent(
                    accent, (170 * intensity * pulse).roundToInt().coerceIn(0, 255),
                ),
                ColorUtils.setAlphaComponent(
                    Color.WHITE, (90 * intensity * pulse).roundToInt().coerceIn(0, 255),
                ),
                ColorUtils.setAlphaComponent(
                    accent, (190 * intensity * pulse).roundToInt().coerceIn(0, 255),
                ),
            ),
            floatArrayOf(0f, 0.38f, 0.68f, 1f),
            Shader.TileMode.CLAMP,
        )
    }
    val inset = cardW * 0.008f
    paint.strokeWidth = (cardW * 0.010f).coerceAtLeast(1.5f)
    canvas.drawRoundRect(
        RectF(inset, inset, rect.width() - inset, rect.height() - inset),
        radius - inset, radius - inset, paint,
    )
    val innerInset = cardW * 0.026f
    paint.strokeWidth = (cardW * 0.004f).coerceAtLeast(1f)
    canvas.drawRoundRect(
        RectF(innerInset, innerInset, rect.width() - innerInset, rect.height() - innerInset),
        radius - innerInset, radius - innerInset, paint,
    )
}

/** The rim's outer glow, feathered layers hugging the silhouette. */
internal fun PosterRenderer.drawRimGlow(
    canvas: Canvas,
    rect: RectF,
    radius: Float,
    cardW: Float,
    t: Float,
    intensity: Float,
) {
    val pulse = 0.78f + 0.22f * sin(t * 1.9f)
    val paint = effectPaint.apply {
        style = Paint.Style.STROKE
        shader = null
    }
    val layers = listOf(0.030f to 26, 0.020f to 44, 0.011f to 74)
    for ((grow, alpha) in layers) {
        val expand = cardW * grow
        paint.color = ColorUtils.setAlphaComponent(
            accent, (alpha * intensity * pulse).roundToInt().coerceIn(0, 255),
        )
        paint.strokeWidth = (cardW * 0.012f).coerceAtLeast(1.5f)
        canvas.drawRoundRect(
            RectF(-expand, -expand, rect.width() + expand, rect.height() + expand),
            radius + expand, radius + expand, paint,
        )
    }
}

/** A matte laminate over the whole card: a flat soft veil that takes the gloss down. */
internal fun PosterRenderer.drawMatte(
    canvas: Canvas,
    rect: RectF,
    radius: Float,
    cardW: Float,
    cardH: Float,
    intensity: Float,
) {
    // The matte finish never moves: only its intensity speaks, and
    // that in fortieths. Held as an overlay per card size bucket
    // and blitted, instead of a full-card gradient and two stroked
    // rims re-rasterised on every preview and export frame.
    val bucketW = ((cardW / 8f).roundToInt() * 8).coerceAtLeast(8)
    val bucketH = ((cardH / 8f).roundToInt() * 8).coerceAtLeast(8)
    val key = listOf<Any?>(bucketW, bucketH, (intensity * 40f).roundToInt())
    var layer = matteCache[key]
    if (layer == null) {
        layer = Bitmap.createBitmap(bucketW, bucketH, Bitmap.Config.ARGB_8888)
        drawMatteLayer(
            Canvas(layer),
            RectF(0f, 0f, bucketW.toFloat(), bucketH.toFloat()),
            bucketW * 0.075f,
            bucketW.toFloat(),
            bucketH.toFloat(),
            (intensity * 40f).roundToInt() / 40f,
        )
        matteCache[key] = layer
        while (matteCache.size > 4) {
            val eldest = matteCache.entries.iterator()
            if (!eldest.hasNext()) break
            eldest.next()
            eldest.remove()
        }
    }
    cardRect.set(0f, 0f, cardW, cardH)
    canvas.drawBitmap(layer, null, cardRect, blitPaint)
}

internal fun PosterRenderer.drawMatteLayer(
    canvas: Canvas,
    rect: RectF,
    radius: Float,
    cardW: Float,
    cardH: Float,
    intensity: Float,
) {
    val veil = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(
            0f, 0f, cardW * 0.3f, cardH,
            intArrayOf(
                ColorUtils.setAlphaComponent(
                    0xFFF2EDE4.toInt(),
                    (52 * intensity).roundToInt().coerceIn(0, 255),
                ),
                ColorUtils.setAlphaComponent(
                    0xFFD8D2C8.toInt(),
                    (30 * intensity).roundToInt().coerceIn(0, 255),
                ),
                ColorUtils.setAlphaComponent(
                    0xFF8E8A84.toInt(),
                    (44 * intensity).roundToInt().coerceIn(0, 255),
                ),
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
    }
    canvas.drawRoundRect(rect, radius, radius, veil)
    val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = ColorUtils.setAlphaComponent(
            Color.BLACK, (58 * intensity).roundToInt().coerceIn(0, 255),
        )
        strokeWidth = (cardW * 0.020f).coerceAtLeast(2f)
    }
    val inset = cardW * 0.010f
    canvas.drawRoundRect(
        RectF(inset, inset, cardW - inset, cardH - inset),
        radius - inset, radius - inset, edge,
    )
    val topLight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = ColorUtils.setAlphaComponent(
            Color.WHITE, (36 * intensity).roundToInt().coerceIn(0, 255),
        )
        strokeWidth = (cardW * 0.004f).coerceAtLeast(1f)
    }
    val topInset = cardW * 0.024f
    canvas.drawRoundRect(
        RectF(topInset, topInset, cardW - topInset, cardH - topInset),
        radius - topInset, radius - topInset, topLight,
    )
}
