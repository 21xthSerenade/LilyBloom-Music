package com.lilybloom.music.ui.poster

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import androidx.core.graphics.ColorUtils
import com.lilybloom.music.R
import com.lilybloom.music.ui.watermark.watermarkPillOrigin
import kotlin.math.roundToInt


/** The LilyBloom mark as a small dark pill, mandatory on every poster. */
internal fun PosterRenderer.drawWatermark(canvas: Canvas, w: Float, h: Float) {
    val position = scene.watermarkPosition
    val cacheW = w.roundToInt().coerceAtLeast(1)
    val cacheH = h.roundToInt().coerceAtLeast(1)
    val cached = watermarkCache
    if (cached != null && watermarkCacheW == cacheW && watermarkCacheH == cacheH &&
        watermarkCachePosition == position
    ) {
        canvas.drawBitmap(cached, watermarkCacheLeft, watermarkCacheTop, blitPaint)
        return
    }
    val textSize = minOf(w * 0.037f, h * 0.052f).coerceAtLeast(10f)
    val paint = textPaint(textSize, Color.WHITE, bold = true)
    val label = "LilyBloom Music"
    val textW = paint.measureText(label)
    val logoH = textSize * 1.28f
    val logoW = logoH * (512f / 440f)
    val gap = textSize * 0.42f
    val padX = textSize * 0.78f
    val padY = textSize * 0.48f
    val pillW = padX * 2f + logoW + gap + textW
    val pillH = logoH + padY * 2f
    // The shared placement: bottom centre keeps this poster's own
    // settled bottom, every other template hugs the frame with the
    // same safe margin in every ratio. Preview and every export
    // run this renderer, so they place the pill identically.
    val (left, top) = watermarkPillOrigin(
        frameWidth = w,
        frameHeight = h,
        pillWidth = pillW,
        pillHeight = pillH,
        position = position,
        bottomCenterBottom = h - h * 0.026f,
    )
    val margin = textSize * 0.16f
    val pill = Bitmap.createBitmap(
        (pillW + margin * 2f).roundToInt().coerceAtLeast(1),
        (pillH + margin * 2f).roundToInt().coerceAtLeast(1),
        Bitmap.Config.ARGB_8888,
    )
    drawWatermarkPill(
        Canvas(pill), RectF(margin, margin, margin + pillW, margin + pillH),
        textSize, paint, label, logoW, logoH, gap, padX,
    )
    watermarkCache = pill
    watermarkCacheW = cacheW
    watermarkCacheH = cacheH
    watermarkCachePosition = position
    watermarkCacheLeft = left - margin
    watermarkCacheTop = top - margin
    canvas.drawBitmap(pill, watermarkCacheLeft, watermarkCacheTop, blitPaint)
}

internal fun PosterRenderer.drawWatermarkPill(
    canvas: Canvas,
    pill: RectF,
    textSize: Float,
    paint: Paint,
    label: String,
    logoW: Float,
    logoH: Float,
    gap: Float,
    padX: Float,
) {
    val pillH = pill.height()
    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x33000000 }
    canvas.drawRoundRect(
        RectF(pill.left, pill.top + textSize * 0.10f, pill.right, pill.bottom + textSize * 0.10f),
        pillH / 2f, pillH / 2f, fill,
    )
    fill.color = 0x8C0B0B12.toInt()
    canvas.drawRoundRect(pill, pillH / 2f, pillH / 2f, fill)
    fill.style = Paint.Style.STROKE
    fill.strokeWidth = (textSize * 0.045f).coerceAtLeast(1f)
    fill.color = 0x40FFFFFF
    canvas.drawRoundRect(pill, pillH / 2f, pillH / 2f, fill)
    val logoLeft = pill.left + padX
    watermarkLogoBitmap(logoW, logoH)?.let { logo ->
        canvas.drawBitmap(
            logo, null,
            RectF(
                logoLeft, pill.centerY() - logoH / 2f,
                logoLeft + logoW, pill.centerY() + logoH / 2f,
            ),
            watermarkLogoPaint,
        )
    }
    val metrics = paint.fontMetrics
    canvas.drawText(
        label,
        logoLeft + logoW + gap,
        pill.centerY() - (metrics.ascent + metrics.descent) / 2f,
        paint,
    )
}

/** The watermark mark, pre-rendered once at four times its drawn size for exactly this. */
internal fun PosterRenderer.watermarkLogoBitmap(logoW: Float, logoH: Float): Bitmap? {
    val targetW = (logoW * 4f).roundToInt().coerceAtLeast(1)
    val targetH = (logoH * 4f).roundToInt().coerceAtLeast(1)
    if (watermarkLogoW == targetW && watermarkLogoH == targetH) {
        return watermarkLogo
    }
    watermarkLogoW = targetW
    watermarkLogoH = targetH
    watermarkLogo = runCatching {
        val source = BitmapFactory.decodeResource(
            context.resources,
            R.drawable.ic_lily_white,
            BitmapFactory.Options().apply {
                inScaled = false
                inPreferredConfig = Bitmap.Config.ARGB_8888
            },
        ) ?: return@runCatching null
        var current = source
        while (current.width > targetW * 2 || current.height > targetH * 2) {
            val next = Bitmap.createScaledBitmap(
                current,
                (current.width / 2).coerceAtLeast(targetW),
                (current.height / 2).coerceAtLeast(targetH),
                true,
            )
            if (current !== source) current.recycle()
            current = next
        }
        if (current.width != targetW || current.height != targetH) {
            val next = Bitmap.createScaledBitmap(current, targetW, targetH, true)
            if (current !== source) current.recycle()
            current = next
        }
        if (current !== source) source.recycle()
        current.apply { setHasMipMap(true) }
    }.getOrNull()
    return watermarkLogo
}

/** Type in the chosen face. */
internal fun PosterRenderer.textPaint(size: Float, color: Int, bold: Boolean = false): Paint {
    if (scene.design.font == PosterFont.APP) return fonts.body(size, color, bold)
    resolveFace()
    val face = (if (bold) faceBold else faceRegular) ?: faceRegular ?: faceBold
        ?: return fonts.body(size, color, bold)
    return Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = face
        textSize = size
        this.color = color
        isFakeBoldText = bold && !face.isBold
    }
}

internal fun PosterRenderer.resolveFace() {
    val key = scene.design.font to scene.importedFontPath
    if (faceKey == key) return
    faceKey = key
    faceRegular = posterTypeface(context, key.first, key.second, bold = false)
    faceBold = posterTypeface(context, key.first, key.second, bold = true)
        ?: faceRegular
}

internal fun PosterRenderer.rotateHue(color: Int, degrees: Float): Int {
    if (degrees == 0f) return color
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(color, hsl)
    hsl[0] = (hsl[0] + degrees) % 360f
    return ColorUtils.HSLToColor(hsl)
}

internal fun PosterRenderer.dim(color: Int, factor: Float): Int {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(color, hsl)
    hsl[2] = (hsl[2] * factor).coerceIn(0f, 1f)
    return ColorUtils.HSLToColor(hsl)
}

internal fun PosterRenderer.lighten(color: Int, factor: Float): Int {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(color, hsl)
    hsl[2] = (hsl[2] * factor).coerceIn(0f, 1f)
    return ColorUtils.HSLToColor(hsl)
}
