package com.lilybloom.music.ui.poster

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.core.graphics.ColorUtils
import kotlin.math.roundToInt
import com.lilybloom.music.ui.poster.PosterRenderer.CardFrame

/** The glass card inside thick glass: a deep bevelled rim the content sits within, drawn once
 * into the cached card face so the preview and every export blit it for free. */
internal fun PosterRenderer.drawThickGlass(canvas: Canvas, cardW: Float, cardH: Float, radius: Float) {
    val rect = RectF(0f, 0f, cardW, cardH)
    val clip = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }
    canvas.save()
    canvas.clipPath(clip)
    val band = cardW * 0.030f
    val bandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = band * 2f
        shader = LinearGradient(
            0f, 0f, cardW * 0.4f, cardH,
            intArrayOf(0x66FFFFFF, 0x1AFFFFFF, 0x14000000, 0x40000000),
            floatArrayOf(0f, 0.35f, 0.72f, 1f),
            Shader.TileMode.CLAMP,
        )
    }
    canvas.drawRoundRect(rect, radius, radius, bandPaint)
    val inner = band
    val refract = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = (cardW * 0.004f).coerceAtLeast(1f)
        shader = LinearGradient(
            0f, 0f, cardW, cardH,
            intArrayOf(0xCCFFFFFF.toInt(), 0x33FFFFFF, 0x59FFFFFF),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
    }
    canvas.drawRoundRect(
        RectF(inner, inner, cardW - inner, cardH - inner),
        (radius - inner).coerceAtLeast(1f), (radius - inner).coerceAtLeast(1f),
        refract,
    )
    val innerShade = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = (cardW * 0.010f).coerceAtLeast(1f)
        color = 0x26000000
    }
    val shadeInset = inner + cardW * 0.008f
    canvas.drawRoundRect(
        RectF(shadeInset, shadeInset, cardW - shadeInset, cardH - shadeInset),
        (radius - shadeInset).coerceAtLeast(1f),
        (radius - shadeInset).coerceAtLeast(1f),
        innerShade,
    )
    val specular = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(
            0f, 0f, cardW * 0.85f, cardH * 0.42f,
            intArrayOf(0x59FFFFFF, 0x14FFFFFF, 0x00FFFFFF),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP,
        )
    }
    canvas.drawRect(0f, 0f, cardW, cardH * 0.42f, specular)
    val caustic = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(
            cardW * 0.5f, cardH * 1.02f, cardW * 0.62f,
            intArrayOf(0x2EFFFFFF, 0x00FFFFFF),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP,
        )
    }
    canvas.drawCircle(cardW * 0.5f, cardH * 1.02f, cardW * 0.62f, caustic)
    canvas.restore()
    val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = (cardW * 0.006f).coerceAtLeast(1f)
        shader = LinearGradient(
            0f, 0f, 0f, cardH,
            intArrayOf(0xE6FFFFFF.toInt(), 0x4DFFFFFF, 0x80FFFFFF.toInt()),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP,
        )
    }
    val rimInset = rim.strokeWidth / 2f
    canvas.drawRoundRect(
        RectF(rimInset, rimInset, cardW - rimInset, cardH - rimInset),
        radius - rimInset, radius - rimInset, rim,
    )
}

/** One card's animated finish over its face, clipped to the card's own rounded shape and. */
internal fun PosterRenderer.drawCardEffect(
    canvas: Canvas,
    frame: CardFrame,
    index: Int,
    timeSeconds: Float,
) {
    val transform = scene.cardTransforms[frame.videoId] ?: PosterCardTransform()
    val effect = transform.resolvedEffect(scene.design)
    if (effect == PosterCardEffect.NONE) return
    val intensity = transform.resolvedEffectIntensity(scene.design)
    if (intensity <= 0f) return
    val speed = transform.resolvedEffectSpeed(scene.design)
    val cardW = frame.width
    val cardH = frame.height
    val radius = cardW * 0.075f
    val rect = RectF(0f, 0f, cardW, cardH)
    val t = timeSeconds * speed + index * 0.83f
    canvas.save()
    clipPath.reset()
    clipPath.addRoundRect(rect, radius, radius, Path.Direction.CW)
    canvas.clipPath(clipPath)
    when (effect) {
        PosterCardEffect.NONE -> Unit
        PosterCardEffect.GLASS_SHINE -> drawGlassShine(canvas, cardW, cardH, t, intensity)
        PosterCardEffect.BUBBLES -> drawCardBubbles(canvas, cardW, cardH, t, intensity, index)
        PosterCardEffect.HOLOGRAM -> drawHologram(canvas, cardW, cardH, t, intensity)
        PosterCardEffect.RIM -> drawRimLight(canvas, rect, radius, cardW, t, intensity)
        PosterCardEffect.MATTE -> drawMatte(canvas, rect, radius, cardW, cardH, intensity)
    }
    canvas.restore()
    if (effect == PosterCardEffect.RIM) {
        drawRimGlow(canvas, rect, radius, cardW, t, intensity)
    }
}

/** A band of light looping diagonally across the card. */
internal fun PosterRenderer.drawGlassShine(
    canvas: Canvas,
    cardW: Float,
    cardH: Float,
    t: Float,
    intensity: Float,
) {
    val phase = ((t / 3.2f + 0.35f) % 1f + 1f) % 1f
    val travel = -0.55f + phase * 2.1f
    val centerX = cardW * travel
    val band = cardW * 0.34f
    val peak = (120 * intensity).roundToInt().coerceIn(0, 255)
    canvas.save()
    canvas.rotate(-16f, cardW / 2f, cardH / 2f)
    val paint = effectPaint.apply {
        style = Paint.Style.FILL
        shader = LinearGradient(
            centerX - band, 0f, centerX + band, 0f,
            intArrayOf(
                0x00FFFFFF,
                ColorUtils.setAlphaComponent(Color.WHITE, peak / 3),
                ColorUtils.setAlphaComponent(Color.WHITE, peak),
                ColorUtils.setAlphaComponent(Color.WHITE, peak / 3),
                0x00FFFFFF,
            ),
            floatArrayOf(0f, 0.34f, 0.5f, 0.66f, 1f),
            Shader.TileMode.CLAMP,
        )
    }
    canvas.drawRect(centerX - band, -cardH * 0.35f, centerX + band, cardH * 1.35f, paint)
    val thinBand = cardW * 0.07f
    val thinX = centerX + band * 1.25f
    paint.shader = LinearGradient(
        thinX - thinBand, 0f, thinX + thinBand, 0f,
        intArrayOf(
            0x00FFFFFF,
            ColorUtils.setAlphaComponent(Color.WHITE, peak / 2),
            0x00FFFFFF,
        ),
        floatArrayOf(0f, 0.5f, 1f),
        Shader.TileMode.CLAMP,
    )
    canvas.drawRect(thinX - thinBand, -cardH * 0.35f, thinX + thinBand, cardH * 1.35f, paint)
    paint.shader = null
    canvas.restore()
}
