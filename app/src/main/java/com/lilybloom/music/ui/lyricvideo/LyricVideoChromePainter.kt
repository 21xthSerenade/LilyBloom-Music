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


internal fun LyricVideoPainter.drawHeader(canvas: Canvas) {
    val artSize = unit * 0.105f
    val top = height * 0.045f
    drawCoverArtwork(canvas, margin, top, artSize)
    val titleSize = unit * 0.034f
    val artistSize = unit * 0.029f
    val textX = margin + artSize + unit * 0.03f
    val maxWidth = width - textX - margin
    plainPaint.textAlign = Paint.Align.LEFT
    plainPaint.isFakeBoldText = true
    plainPaint.textSize = titleSize
    plainPaint.color = ColorUtils.setAlphaComponent(wordInk, 255)
    plainPaint.setShadowLayer(
        titleSize * 0.14f, 0f, titleSize * 0.05f,
        if (groundDark) 0x73000000 else 0x59FFFFFF,
    )
    canvas.drawText(ellipsisedCached(request.song.title, plainPaint, maxWidth),
        textX, top + titleSize, plainPaint)
    plainPaint.isFakeBoldText = false
    plainPaint.textSize = artistSize
    plainPaint.color = ColorUtils.setAlphaComponent(wordInk, 220)
    canvas.drawText(ellipsisedCached(request.song.artist, plainPaint, maxWidth),
        textX, top + titleSize + artistSize * 1.35f, plainPaint)
    plainPaint.clearShadowLayer()
}

/** The LilyBloom mark, mandatory on every lyric video and large enough to read after a. */
internal fun LyricVideoPainter.drawFooter(
    target: Canvas,
    forcePill: Boolean = false,
    inkOverride: Int? = null,
    baselineOverride: Float? = null,
) {
    var canvas = target
    val footerInk = Color.WHITE
    val textSize = footerTextSize
    plainPaint.textSize = textSize
    plainPaint.isFakeBoldText = true
    plainPaint.textAlign = Paint.Align.LEFT
    val label = "LilyBloom Music"
    val textW = plainPaint.measureText(label)
    val logoW = footerLogoW
    val logoH = footerLogoH
    val gap = textSize * 0.42f
    val padX = textSize * 0.78f
    val padY = textSize * 0.48f
    val pillW = padX * 2f + logoW + gap + textW
    val pillH = logoH + padY * 2f
    val (pillLeft, pillTop) = watermarkPillOrigin(
        frameWidth = width.toFloat(),
        frameHeight = height.toFloat(),
        pillWidth = pillW,
        pillHeight = pillH,
        position = options.watermarkPosition,
        bottomCenterBottom =
            (baselineOverride ?: (height - height * 0.032f)) + padY,
    )
    val left = pillLeft + padX
    val pillBottom = pillTop + pillH
    val centreY = (pillTop + pillBottom) / 2f
    val cacheable = !forcePill && inkOverride == null &&
        baselineOverride == null
    var caching: Bitmap? = null
    if (cacheable) {
        footerLayer?.let { layer ->
            target.drawBitmap(
                layer, footerLayerLeft, footerLayerTop, bitmapPaint,
            )
            return
        }
        caching = Bitmap.createBitmap(
            pillW.roundToInt().coerceAtLeast(1),
            pillH.roundToInt().coerceAtLeast(1),
            Bitmap.Config.ARGB_8888,
        )
        canvas = Canvas(caching).apply {
            translate(-pillLeft, -pillTop)
        }
        footerLayerLeft = pillLeft
        footerLayerTop = pillTop
    }
    shapePaint.style = Paint.Style.FILL
    shapePaint.color = 0x8C0B0B12.toInt()
    scratchRect2.set(
        left - padX, pillTop,
        left + logoW + gap + textW + padX, pillBottom,
    )
    val pillRadius = scratchRect2.height() / 2f
    canvas.drawRoundRect(scratchRect2, pillRadius, pillRadius, shapePaint)
    shapePaint.style = Paint.Style.STROKE
    shapePaint.strokeWidth = (textSize * 0.045f).coerceAtLeast(1f)
    shapePaint.color = 0x40FFFFFF
    canvas.drawRoundRect(scratchRect2, pillRadius, pillRadius, shapePaint)
    shapePaint.style = Paint.Style.FILL
    footerLogo?.let { logo ->
        scratchRect.set(
            left, centreY - logoH / 2f,
            left + logoW, centreY + logoH / 2f,
        )
        canvas.drawBitmap(logo, null, scratchRect, footerLogoPaint)
    }
    plainPaint.color = ColorUtils.setAlphaComponent(footerInk, 242)
    plainPaint.clearShadowLayer()
    val metrics = plainPaint.fontMetrics
    val baseline = centreY - (metrics.ascent + metrics.descent) / 2f
    canvas.drawText(label, left + logoW + gap, baseline, plainPaint)
    plainPaint.isFakeBoldText = false
    caching?.let { layer ->
        footerLayer = layer
        target.drawBitmap(
            layer, footerLayerLeft, footerLayerTop, bitmapPaint,
        )
    }
}

internal fun LyricVideoPainter.drawCentredText(
    canvas: Canvas,
    text: String,
    size: Float,
    baseline: Float,
    alpha: Float,
    colour: Int = wordInk,
    maxWidth: Float = contentWidth,
    bold: Boolean = false,
) {
    plainPaint.textSize = size
    plainPaint.isFakeBoldText = bold
    plainPaint.color = ColorUtils.setAlphaComponent(colour, (alpha * 255).roundToInt())
    plainPaint.textAlign = Paint.Align.CENTER
    canvas.drawText(ellipsisedCached(text, plainPaint, maxWidth), width / 2f, baseline, plainPaint)
    plainPaint.textAlign = Paint.Align.LEFT
    plainPaint.isFakeBoldText = false
}

/** The card or panel the words sit in, surfaced as the chosen card style says. */
internal fun LyricVideoPainter.drawCardPanel(canvas: Canvas, panel: RectF, radius: Float = unit * 0.05f) {
    shapePaint.style = Paint.Style.FILL
    shapePaint.color = 0x38000000
    scratchRect2.set(
        panel.left, panel.top + unit * 0.014f,
        panel.right, panel.bottom + unit * 0.014f,
    )
    canvas.drawRoundRect(scratchRect2, radius, radius, shapePaint)
    val translucent = options.cardStyle == LyricVideoCardStyle.GLASS ||
        options.cardStyle == LyricVideoCardStyle.TINTED ||
        options.cardStyle == LyricVideoCardStyle.OUTLINE ||
        options.cardStyle == LyricVideoCardStyle.FROST ||
        options.cardStyle == LyricVideoCardStyle.SMOKE
    if (groundBusy && translucent) {
        shapePaint.color = if (groundDark) 0x59000000 else 0x59FFFFFF
        canvas.drawRoundRect(panel, radius, radius, shapePaint)
    }
    shapePaint.color = when (options.cardStyle) {
        LyricVideoCardStyle.GLASS ->
            if (groundDark) 0x33FFFFFF else 0x59FFFFFF
        LyricVideoCardStyle.SOLID ->
            if (darkTheme) 0xFF1C1C1E.toInt() else 0xFFFFFFFF.toInt()
        LyricVideoCardStyle.PORCELAIN -> 0xFFFBFAF7.toInt()
        LyricVideoCardStyle.NOIR -> 0xFF0C0C0F.toInt()
        LyricVideoCardStyle.FROST -> 0xD9FFFFFF.toInt()
        LyricVideoCardStyle.SMOKE -> 0xA60B0B0E.toInt()
        LyricVideoCardStyle.TINTED ->
            ColorUtils.setAlphaComponent(accent, if (groundDark) 92 else 70)
        LyricVideoCardStyle.OUTLINE ->
            if (groundDark) 0x14FFFFFF else 0x14000000
    }
    canvas.drawRoundRect(panel, radius, radius, shapePaint)
    if (options.cardStyle == LyricVideoCardStyle.GLASS ||
        options.cardStyle == LyricVideoCardStyle.FROST
    ) {
        drawGlassSheen(canvas, panel, radius)
    }
    shapePaint.style = Paint.Style.STROKE
    shapePaint.strokeWidth = (unit * 0.0024f).coerceAtLeast(1f)
    shapePaint.color = when (options.cardStyle) {
        LyricVideoCardStyle.OUTLINE ->
            ColorUtils.setAlphaComponent(wordInk, 150)
        LyricVideoCardStyle.PORCELAIN, LyricVideoCardStyle.FROST -> 0x1F000000
        LyricVideoCardStyle.NOIR, LyricVideoCardStyle.SMOKE -> 0x33FFFFFF
        LyricVideoCardStyle.SOLID ->
            if (darkTheme) 0x33FFFFFF else 0x1F000000
        else -> if (groundDark) 0x66FFFFFF else 0x59FFFFFF
    }
    canvas.drawRoundRect(panel, radius, radius, shapePaint)
    shapePaint.style = Paint.Style.FILL
}

/** The diagonal light liquid glass catches, clipped to [panel]. */
internal fun LyricVideoPainter.drawGlassSheen(canvas: Canvas, panel: RectF, radius: Float) {
    canvas.save()
    scratchPath.reset()
    scratchPath.addRoundRect(panel, radius, radius, Path.Direction.CW)
    canvas.clipPath(scratchPath)
    shapePaint.shader = LinearGradient(
        panel.left, panel.top, panel.right, panel.bottom,
        intArrayOf(0x2EFFFFFF, 0x0AFFFFFF, Color.TRANSPARENT),
        floatArrayOf(0f, 0.42f, 0.72f), Shader.TileMode.CLAMP,
    )
    canvas.drawRect(panel, shapePaint)
    shapePaint.shader = null
    shapePaint.color = 0x59FFFFFF
    canvas.drawRect(
        panel.left + radius * 0.6f, panel.top,
        panel.right - radius * 0.6f, panel.top + (unit * 0.0028f).coerceAtLeast(1.5f),
        shapePaint,
    )
    canvas.restore()
}

/** The sleeve inside the card, centre-cropped and filtered. */
internal fun LyricVideoPainter.drawCoverArtwork(canvas: Canvas, x: Float, y: Float, size: Float) {
    val bounds = scratchRect2.apply { set(x, y, x + size, y + size) }
    val radius = size * 0.10f
    val cover = coverBitmap
    if (cover == null || cover.width <= 0 || cover.height <= 0) {
        shapePaint.style = Paint.Style.FILL
        shapePaint.color = ColorUtils.setAlphaComponent(accent, 200)
        canvas.drawRoundRect(bounds, radius, radius, shapePaint)
        return
    }
    val side = min(cover.width, cover.height)
    scratchSrc.set(
        (cover.width - side) / 2, (cover.height - side) / 2,
        (cover.width + side) / 2, (cover.height + side) / 2,
    )
    canvas.save()
    scratchPath.reset()
    scratchPath.addRoundRect(bounds, radius, radius, Path.Direction.CW)
    canvas.clipPath(scratchPath)
    canvas.drawBitmap(cover, scratchSrc, bounds, bitmapPaint)
    canvas.restore()
    shapePaint.style = Paint.Style.STROKE
    shapePaint.strokeWidth = (unit * 0.0018f).coerceAtLeast(1f)
    shapePaint.color = 0x2EFFFFFF
    canvas.drawRoundRect(bounds, radius, radius, shapePaint)
    shapePaint.style = Paint.Style.FILL
}

/** Elapsed output milliseconds at [positionMs] on the track clock. */
internal fun LyricVideoPainter.progressElapsedMs(positionMs: Float?): Float {
    if (positionMs == null) return 0f
    var elapsed = 0f
    for ((start, end) in segments) {
        when {
            positionMs >= end -> elapsed += (end - start).toFloat()
            positionMs > start -> return elapsed + positionMs - start
            else -> return elapsed
        }
    }
    return elapsed
}

internal fun LyricVideoPainter.formatTime(ms: Long): String {
    val seconds = (ms / 1000).coerceAtLeast(0)
    if (seconds == clockCacheSecond) return clockCacheText
    clockCacheSecond = seconds
    clockCacheText = "%d:%02d".format(seconds / 60, seconds % 60)
    return clockCacheText
}
