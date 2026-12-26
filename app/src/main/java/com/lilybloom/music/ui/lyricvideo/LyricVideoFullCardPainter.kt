package com.lilybloom.music.ui.lyricvideo

import android.graphics.Canvas
import android.graphics.Paint
import androidx.core.graphics.ColorUtils
import kotlin.math.min
import com.lilybloom.music.ui.lyricvideo.LyricVideoPainter.Layer

/** One song, one card filling the frame: the pressed control bar opened up. */
internal fun LyricVideoPainter.drawFullCard(canvas: Canvas, active: Int, positionMs: Float?, layer: Layer) {
    if (layer != Layer.CHROME) {
        if (cardStacked) {
            drawFullCardStacked(canvas, active, positionMs, layer)
        } else {
            drawFullCardColumns(canvas, active, positionMs, layer)
        }
        if (layer == Layer.NEIGHBOURS) {
            drawFooter(
                canvas,
                forcePill = true,
                inkOverride = fullCardInk,
                baselineOverride = cardRect.bottom - unit * 0.03f,
            )
        }
        return
    }
    val radius = unit * 0.07f
    shapePaint.style = Paint.Style.FILL
    when (options.cardStyle) {
        LyricVideoCardStyle.SOLID -> {
            shapePaint.color = if (darkTheme) 0xFF17171C.toInt() else 0xFFFFFFFF.toInt()
            canvas.drawRoundRect(cardRect, radius, radius, shapePaint)
        }
        LyricVideoCardStyle.PORCELAIN -> {
            shapePaint.color = 0xFFFBFAF7.toInt()
            canvas.drawRoundRect(cardRect, radius, radius, shapePaint)
        }
        LyricVideoCardStyle.NOIR -> {
            shapePaint.color = 0xFF0C0C0F.toInt()
            canvas.drawRoundRect(cardRect, radius, radius, shapePaint)
        }
        LyricVideoCardStyle.FROST -> {
            shapePaint.color = 0xE6FFFFFF.toInt()
            canvas.drawRoundRect(cardRect, radius, radius, shapePaint)
            drawGlassSheen(canvas, cardRect, radius)
        }
        LyricVideoCardStyle.SMOKE -> {
            shapePaint.color = 0xB80B0B0E.toInt()
            canvas.drawRoundRect(cardRect, radius, radius, shapePaint)
        }
        LyricVideoCardStyle.TINTED -> {
            shapePaint.color = ColorUtils.setAlphaComponent(
                ColorUtils.blendARGB(0xFF0B0B12.toInt(), accent, 0.38f), 235,
            )
            canvas.drawRoundRect(cardRect, radius, radius, shapePaint)
        }
        LyricVideoCardStyle.OUTLINE -> {
            shapePaint.color = if (groundBusy) 0x990B0B12.toInt() else 0x660B0B12
            canvas.drawRoundRect(cardRect, radius, radius, shapePaint)
        }
        LyricVideoCardStyle.GLASS -> {
            shapePaint.color = if (darkTheme) 0xE60B0B12.toInt() else 0xD91A1A22.toInt()
            canvas.drawRoundRect(cardRect, radius, radius, shapePaint)
            drawGlassSheen(canvas, cardRect, radius)
        }
    }
    shapePaint.style = Paint.Style.STROKE
    shapePaint.strokeWidth = (unit * 0.0022f).coerceAtLeast(1f)
    shapePaint.color = when (options.cardStyle) {
        LyricVideoCardStyle.PORCELAIN, LyricVideoCardStyle.FROST -> 0x33000000
        LyricVideoCardStyle.SOLID -> if (darkTheme) 0x59FFFFFF else 0x33000000
        else -> 0x59FFFFFF
    }
    canvas.drawRoundRect(cardRect, radius, radius, shapePaint)
    shapePaint.style = Paint.Style.FILL
    val grabberW = unit * 0.11f
    val grabberH = (unit * 0.011f).coerceAtLeast(3f)
    shapePaint.color = ColorUtils.setAlphaComponent(fullCardInk, 102)
    scratchRect.set(
        (width - grabberW) / 2f, cardRect.top + cardRect.height() * 0.02f,
        (width + grabberW) / 2f, cardRect.top + cardRect.height() * 0.02f + grabberH,
    )
    canvas.drawRoundRect(scratchRect, grabberH / 2f, grabberH / 2f, shapePaint)
    if (cardStacked) {
        drawFullCardStacked(canvas, active, positionMs, layer)
    } else {
        drawFullCardColumns(canvas, active, positionMs, layer)
    }
}

/** Tall frames: sleeve, title, scrolling words, progress, transport. */
internal fun LyricVideoPainter.drawFullCardStacked(canvas: Canvas, active: Int, positionMs: Float?, layer: Layer) {
    val cardH = cardRect.height()
    val scale = min(1f, height / (unit * 1.6f))
    val art = min(
        cardRect.width() - cardPad * 2,
        cardH * if (height >= width * 1.5f) 0.42f else 0.40f,
    )
    val artTop = cardRect.top + cardH * 0.045f
    if (layer == Layer.CHROME) drawCardArtwork(canvas, (width - art) / 2f, artTop, art)
    val left = cardRect.left + cardPad
    val innerW = cardRect.width() - cardPad * 2
    val titleBottom = drawCardTitle(
        canvas, left, artTop + art + cardH * 0.028f, innerW,
        titleSize = unit * 0.046f * scale, artistSize = unit * 0.036f * scale,
        draw = layer == Layer.CHROME,
    )
    val lyricsTop = titleBottom + cardH * 0.018f
    val lyricsH = cardH * if (height >= width * 1.5f) 0.215f else 0.225f
    scratchRect.set(left, lyricsTop, left + innerW, lyricsTop + lyricsH)
    drawCardLyrics(canvas, scratchRect, active, positionMs, layer)
    val progressY = lyricsTop + lyricsH + cardH * 0.022f
    drawCardProgress(canvas, left, progressY, innerW, positionMs, scale, layer)
    if (layer == Layer.CHROME) {
        drawCardControls(
            canvas, width / 2f, progressY + unit * 0.085f * scale + cardH * 0.03f,
            scale, playing = positionMs != null,
        )
    }
}

/** Square and wide frames: the sleeve beside the words and transport. */
internal fun LyricVideoPainter.drawFullCardColumns(canvas: Canvas, active: Int, positionMs: Float?, layer: Layer) {
    val areaTop = cardRect.top + cardRect.height() * 0.055f
    val areaBottom = cardRect.bottom - unit * 0.085f
    val artY = areaTop + (areaBottom - areaTop - cardArtSize) / 2f
    if (layer == Layer.CHROME) {
        drawCardArtwork(canvas, cardRect.left + cardPad, artY, cardArtSize)
    }
    val rightX = cardRect.left + cardPad + cardArtSize + unit * 0.05f
    val titleBottom = drawCardTitle(
        canvas, rightX, areaTop, cardLyricsWidth,
        titleSize = unit * 0.044f, artistSize = unit * 0.035f,
        draw = layer == Layer.CHROME,
    )
    val progressY = areaBottom - unit * 0.155f
    val lyricsTop = titleBottom + unit * 0.04f
    scratchRect.set(
        rightX, lyricsTop, rightX + cardLyricsWidth, progressY - unit * 0.05f,
    )
    drawCardLyrics(canvas, scratchRect, active, positionMs, layer)
    drawCardProgress(canvas, rightX, progressY, cardLyricsWidth, positionMs, 1f, layer)
    if (layer == Layer.CHROME) {
        drawCardControls(
            canvas, rightX + cardLyricsWidth / 2f, areaBottom - unit * 0.055f,
            1f, playing = positionMs != null,
        )
    }
}
