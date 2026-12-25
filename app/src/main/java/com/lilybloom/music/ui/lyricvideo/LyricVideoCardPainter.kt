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
import com.lilybloom.music.ui.lyricvideo.LyricVideoPainter.Layer
import com.lilybloom.music.ui.lyricvideo.LyricVideoPainter.Companion.LINE_HEIGHT
import com.lilybloom.music.ui.lyricvideo.LyricVideoPainter.Companion.LYRICS_WINDOW_LINES


internal fun LyricVideoPainter.drawFocus(
    canvas: Canvas,
    active: Int,
    positionMs: Float?,
    layer: Layer,
) {
    val centreY = height * 0.52f
    if (layer == Layer.DYNAMIC) {
        drawLineRows(canvas, active, focusRows.getOrElse(active) { emptyList() }, focusSize,
            centreX = width / 2f, bottomY = centreY, positionMs = positionMs,
            alphaScale = 1f, anchorBottom = false, centreBlock = true,
            colourOverride = cardInk())
        return
    }
    if (layer == Layer.CHROME) {
        drawHeader(canvas)
        val panel = scratchRect.apply {
            set(margin * 0.55f, height * 0.16f, width - margin * 0.55f, height * 0.88f)
        }
        drawCardPanel(canvas, panel)
        return
    }
    val panel = scratchRect.apply {
        set(margin * 0.55f, height * 0.16f, width - margin * 0.55f, height * 0.88f)
    }
    lines.getOrNull(active - 1)?.let {
        val neighbourBottom = centreY - focusBlockHeight(active) / 2f - unit * 0.05f
        val neighbourHeight = neighbourRows[active - 1].size *
            neighbourSize * LINE_HEIGHT
        if (neighbourBottom - neighbourHeight >= panel.top + unit * 0.03f) {
            drawLineRows(canvas, active - 1, neighbourRows[active - 1], neighbourSize,
                centreX = width / 2f, bottomY = neighbourBottom,
                positionMs = null, alphaScale = 0.80f, anchorBottom = true,
                colourOverride = cardInk())
        }
    }
    lines.getOrNull(active)?.subText?.takeIf { it.isNotBlank() }?.let { sub ->
        drawCentredText(canvas, sub, unit * 0.032f,
            centreY + focusBlockHeight(active) / 2f + unit * 0.045f, alpha = 0.62f,
            colour = cardInk())
    }
    lines.getOrNull(active + 1)?.let {
        val neighbourTop = centreY + focusBlockHeight(active) / 2f + unit * 0.11f
        val neighbourHeight = neighbourRows[active + 1].size *
            neighbourSize * LINE_HEIGHT
        if (neighbourTop + neighbourHeight <= panel.bottom - unit * 0.03f) {
            drawLineRows(canvas, active + 1, neighbourRows[active + 1], neighbourSize,
                centreX = width / 2f, bottomY = neighbourTop,
                positionMs = null, alphaScale = 0.80f, anchorBottom = false,
                colourOverride = cardInk())
        }
    }
    drawFooter(canvas)
}

internal fun LyricVideoPainter.drawLyrics(
    canvas: Canvas,
    active: Int,
    positionMs: Float?,
    layer: Layer,
) {
    val panel = scratchRect.apply {
        set(margin * 0.55f, height * 0.14f, width - margin * 0.55f, height * 0.90f)
    }
    val windowSize = min(lines.size, LYRICS_WINDOW_LINES)
    val first = (active - windowSize / 2).coerceIn(0, (lines.size - windowSize).coerceAtLeast(0))
    val last = min(lines.size, first + windowSize)
    val gap = lyricsSize * 0.85f
    var total = gap * (last - first - 1).coerceAtLeast(0)
    for (index in first until last) {
        total += lyricsRows[index].size * lyricsSize * LINE_HEIGHT
    }
    var y = panel.centerY() - total / 2f
    if (layer == Layer.CHROME) {
        drawHeader(canvas)
        drawCardPanel(canvas, panel)
        return
    }
    canvas.save()
    canvas.clipRect(
        panel.left + unit * 0.02f, panel.top + unit * 0.02f,
        panel.right - unit * 0.02f, panel.bottom - unit * 0.02f,
    )
    for (index in first until last) {
        val blockHeight = lyricsRows[index].size * lyricsSize * LINE_HEIGHT
        val isActive = index == active
        if ((layer == Layer.DYNAMIC) == isActive) {
            val distance = kotlin.math.abs(index - active)
            val alpha = when {
                positionMs == null -> 1f
                isActive -> 1f
                distance == 1 -> 0.86f
                else -> 0.70f
            }
            val at = when {
                isActive || positionMs == null -> positionMs
                index < active -> Float.POSITIVE_INFINITY
                else -> Float.NEGATIVE_INFINITY
            }
            drawLineRows(canvas, index, lyricsRows[index], lyricsSize,
                centreX = width / 2f, bottomY = y, positionMs = at,
                alphaScale = alpha, anchorBottom = false, colourOverride = cardInk())
        }
        y += blockHeight + gap
    }
    canvas.restore()
    if (layer == Layer.NEIGHBOURS) drawFooter(canvas)
}

internal fun LyricVideoPainter.drawPlayerCard(
    canvas: Canvas,
    active: Int,
    positionMs: Float?,
    layer: Layer,
) {
    val cardWidth = min(contentWidth, unit * 0.92f)
    val left = (width - cardWidth) / 2f
    val pad = cardWidth * 0.07f
    val titleSize = unit * 0.042f
    val artistSize = unit * 0.034f
    val lyricsBlock = cardSize * LINE_HEIGHT * 3 + cardSize * 0.7f
    val fixedHeight = pad + titleSize * 1.5f + artistSize * 1.5f +
        unit * 0.055f + lyricsBlock + pad
    val art = min(
        cardWidth - pad * 2,
        (height * 0.92f - fixedHeight).coerceAtLeast(unit * 0.20f),
    )
    val cardHeight = fixedHeight + art
    val top = ((height - cardHeight) / 2f).coerceAtLeast(height * 0.03f)
    val cardInk = cardInk()
    val barLeft = left + pad
    val barRight = left + cardWidth - pad
    val progressY = top + pad + art + titleSize * 1.35f + artistSize * 1.45f +
        unit * 0.045f
    val lyricsTop = progressY + unit * 0.075f
    if (layer == Layer.DYNAMIC) {
        val elapsed = progressElapsedMs(positionMs)
        val through = if (segmentsTotalMs > 0) {
            (elapsed / segmentsTotalMs).coerceIn(0f, 1f)
        } else {
            0f
        }
        shapePaint.style = Paint.Style.FILL
        shapePaint.color = cardInk
        if (through > 0f) {
            scratchRect.set(
                barLeft, progressY,
                barLeft + (barRight - barLeft) * through,
                progressY + unit * 0.008f,
            )
            canvas.drawRoundRect(
                scratchRect, unit * 0.004f, unit * 0.004f, shapePaint,
            )
        }
        val timeSize = unit * 0.026f
        plainPaint.textSize = timeSize
        plainPaint.color = ColorUtils.setAlphaComponent(cardInk, 150)
        plainPaint.textAlign = Paint.Align.LEFT
        canvas.drawText(
            formatTime(elapsed.roundToLong()), barLeft, progressY + timeSize * 1.5f, plainPaint,
        )
        drawLineRows(canvas, active, cardRows.getOrElse(active) { emptyList() }, cardSize,
            centreX = width / 2f, bottomY = lyricsTop, positionMs = positionMs,
            alphaScale = 1f, anchorBottom = false, colourOverride = cardInk)
        return
    }
    if (layer == Layer.CHROME) {
        val card = scratchRect.apply {
            set(left, top, left + cardWidth, top + cardHeight)
        }
        drawCardPanel(canvas, card, radius = unit * 0.055f)
        val artX = left + (cardWidth - art) / 2f
        drawCoverArtwork(canvas, artX, top + pad, art)
        var y = top + pad + art + titleSize * 1.35f
        drawCentredText(canvas, request.song.title, titleSize, y, alpha = 1f,
            colour = cardInk, maxWidth = cardWidth - pad * 2, bold = true)
        y += artistSize * 1.45f
        drawCentredText(canvas, request.song.artist, artistSize, y, alpha = 0.65f,
            colour = cardInk, maxWidth = cardWidth - pad * 2)
        y += unit * 0.045f
        shapePaint.style = Paint.Style.FILL
        shapePaint.color = ColorUtils.setAlphaComponent(cardInk, 46)
        scratchRect.set(barLeft, y, barRight, y + unit * 0.008f)
        canvas.drawRoundRect(scratchRect, unit * 0.004f, unit * 0.004f, shapePaint)
        val timeSize = unit * 0.026f
        plainPaint.textSize = timeSize
        plainPaint.color = ColorUtils.setAlphaComponent(cardInk, 150)
        plainPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText(formatTime(segmentsTotalMs), barRight, y + timeSize * 1.5f, plainPaint)
        plainPaint.textAlign = Paint.Align.LEFT
        return
    }
    lines.getOrNull(active + 1)?.let {
        val nextTop = lyricsTop + cardRows[active].size * cardSize * LINE_HEIGHT + cardSize * 0.55f
        val nextBottom = nextTop + cardNextRows[active + 1].size * cardSize * 0.82f * LINE_HEIGHT
        if (nextBottom > top + cardHeight - pad * 0.5f) return@let
        drawLineRows(canvas, active + 1, cardNextRows[active + 1], cardSize * 0.82f,
            centreX = width / 2f, bottomY = nextTop, positionMs = null,
            alphaScale = 0.76f, anchorBottom = false, colourOverride = cardInk)
    }
    drawFooter(canvas)
}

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

/** The sleeve, lifted off the scrim by its own soft shadow. */
internal fun LyricVideoPainter.drawCardArtwork(canvas: Canvas, x: Float, y: Float, size: Float) {
    shapePaint.style = Paint.Style.FILL
    shapePaint.color = 0x66000000
    scratchRect.set(x, y + unit * 0.012f, x + size, y + size + unit * 0.012f)
    canvas.drawRoundRect(scratchRect, size * 0.10f, size * 0.10f, shapePaint)
    drawCoverArtwork(canvas, x, y, size)
}

/** Title over artist, left aligned as a player sets them; returns the foot. */
internal fun LyricVideoPainter.drawCardTitle(
    canvas: Canvas,
    x: Float,
    top: Float,
    maxWidth: Float,
    titleSize: Float,
    artistSize: Float,
    draw: Boolean = true,
): Float {
    val artistBaseline = top + titleSize + artistSize * 1.4f
    if (!draw) return artistBaseline + artistSize * 0.35f
    plainPaint.textAlign = Paint.Align.LEFT
    plainPaint.isFakeBoldText = true
    plainPaint.textSize = titleSize
    plainPaint.color = fullCardInk
    canvas.drawText(
        ellipsisedCached(request.song.title, plainPaint, maxWidth),
        x, top + titleSize, plainPaint,
    )
    plainPaint.isFakeBoldText = false
    plainPaint.textSize = artistSize
    plainPaint.color = ColorUtils.setAlphaComponent(ink, 178)
    canvas.drawText(
        ellipsisedCached(request.song.artist, plainPaint, maxWidth),
        x, artistBaseline, plainPaint,
    )
    return artistBaseline + artistSize * 0.35f
}

/** The words scrolling inside the card: the sung line centred in [area] and lit word by. */
internal fun LyricVideoPainter.drawCardLyrics(
    canvas: Canvas,
    area: RectF,
    active: Int,
    positionMs: Float?,
    layer: Layer,
) {
    if (area.height() <= 0f || lines.isEmpty()) return
    val activeH = fullCardRows.getOrElse(active) { emptyList() }.size
        .coerceAtLeast(1) * fullCardSize * LINE_HEIGHT
    val activeTop = area.centerY() - activeH / 2f
    canvas.save()
    canvas.clipRect(area)
    if (layer == Layer.NEIGHBOURS) lines.getOrNull(active - 1)?.let {
        val neighbourH = fullCardNeighbourRows[active - 1].size *
            fullCardNeighbourSize * LINE_HEIGHT
        drawLineRows(
            canvas, active - 1, fullCardNeighbourRows[active - 1],
            fullCardNeighbourSize, centreX = area.centerX(),
            bottomY = activeTop - fullCardSize * 0.45f - neighbourH,
            positionMs = null, alphaScale = 0.76f, anchorBottom = false,
            colourOverride = fullCardInk,
            leftX = area.left,
        )
    }
    if (layer == Layer.DYNAMIC) drawLineRows(
        canvas, active, fullCardRows.getOrElse(active) { emptyList() },
        fullCardSize, centreX = area.centerX(), bottomY = activeTop,
        positionMs = positionMs, alphaScale = 1f, anchorBottom = false,
        colourOverride = fullCardInk,
        leftX = area.left,
    )
    if (layer == Layer.NEIGHBOURS) lines.getOrNull(active + 1)?.let {
        drawLineRows(
            canvas, active + 1, fullCardNeighbourRows[active + 1],
            fullCardNeighbourSize, centreX = area.centerX(),
            bottomY = activeTop + activeH + fullCardSize * 0.45f,
            positionMs = null, alphaScale = 0.76f, anchorBottom = false,
            colourOverride = fullCardInk,
            leftX = area.left,
        )
    }
    canvas.restore()
}

/** The picked stretch's progress: bar, knob, elapsed and time remaining. */
internal fun LyricVideoPainter.drawCardProgress(
    canvas: Canvas,
    x: Float,
    y: Float,
    barWidth: Float,
    positionMs: Float?,
    scale: Float,
    layer: Layer,
    /** The bar's ink; the code staging's bar stands on the ground. */
    ink: Int = fullCardInk,
) {
    val barH = (unit * 0.009f * scale).coerceAtLeast(3f)
    if (layer == Layer.NEIGHBOURS) return
    if (layer == Layer.CHROME) {
        shapePaint.style = Paint.Style.FILL
        shapePaint.color = ColorUtils.setAlphaComponent(ink, 77)
        scratchRect.set(x, y, x + barWidth, y + barH)
        canvas.drawRoundRect(scratchRect, barH / 2f, barH / 2f, shapePaint)
        return
    }
    val elapsed = progressElapsedMs(positionMs)
    val through = if (segmentsTotalMs > 0) {
        (elapsed / segmentsTotalMs).coerceIn(0f, 1f)
    } else {
        0f
    }
    shapePaint.style = Paint.Style.FILL
    shapePaint.color = ink
    if (through > 0f) {
        scratchRect.set(x, y, x + barWidth * through, y + barH)
        canvas.drawRoundRect(scratchRect, barH / 2f, barH / 2f, shapePaint)
    }
    canvas.drawCircle(x + barWidth * through, y + barH / 2f, unit * 0.014f * scale, shapePaint)
    val timeSize = unit * 0.026f * scale
    plainPaint.textSize = timeSize
    plainPaint.isFakeBoldText = false
    plainPaint.color = ColorUtils.setAlphaComponent(ink, 178)
    plainPaint.textAlign = Paint.Align.LEFT
    canvas.drawText(formatTime(elapsed.roundToLong()), x, y + barH + timeSize * 1.45f, plainPaint)
    plainPaint.textAlign = Paint.Align.RIGHT
    canvas.drawText(
        "-" + formatTime((segmentsTotalMs - elapsed).roundToLong().coerceAtLeast(0L)),
        x + barWidth, y + barH + timeSize * 1.45f, plainPaint,
    )
    plainPaint.textAlign = Paint.Align.LEFT
}

/** Previous, play or pause, next, drawn as glyphs rather than set in type: visual only. */
internal fun LyricVideoPainter.drawCardControls(
    canvas: Canvas,
    centreX: Float,
    centreY: Float,
    scale: Float,
    playing: Boolean,
) {
    val spacing = unit * 0.17f * scale
    drawSkipGlyph(canvas, centreX - spacing, centreY, unit * 0.058f * scale, forward = false)
    drawSkipGlyph(canvas, centreX + spacing, centreY, unit * 0.058f * scale, forward = true)
    shapePaint.style = Paint.Style.FILL
    shapePaint.color = fullCardInk
    val glyph = unit * 0.075f * scale
    if (playing) {
        val barW = glyph * 0.30f
        val gap = glyph * 0.22f
        scratchRect.set(
            centreX - gap / 2f - barW, centreY - glyph / 2f,
            centreX - gap / 2f, centreY + glyph / 2f,
        )
        canvas.drawRoundRect(scratchRect, barW * 0.35f, barW * 0.35f, shapePaint)
        scratchRect.set(
            centreX + gap / 2f, centreY - glyph / 2f,
            centreX + gap / 2f + barW, centreY + glyph / 2f,
        )
        canvas.drawRoundRect(scratchRect, barW * 0.35f, barW * 0.35f, shapePaint)
    } else {
        scratchPath.reset()
        scratchPath.moveTo(centreX - glyph * 0.36f, centreY - glyph / 2f)
        scratchPath.lineTo(centreX + glyph * 0.46f, centreY)
        scratchPath.lineTo(centreX - glyph * 0.36f, centreY + glyph / 2f)
        scratchPath.close()
        canvas.drawPath(scratchPath, shapePaint)
    }
}

/** A skip glyph: a bar and a triangle pointing the way it skips. */
internal fun LyricVideoPainter.drawSkipGlyph(
    canvas: Canvas,
    centreX: Float,
    centreY: Float,
    glyph: Float,
    forward: Boolean,
) {
    val direction = if (forward) 1f else -1f
    shapePaint.style = Paint.Style.FILL
    shapePaint.color = ColorUtils.setAlphaComponent(fullCardInk, 230)
    val barW = glyph * 0.20f
    val barX = centreX + direction * glyph * 0.34f
    scratchRect.set(
        barX - barW / 2f, centreY - glyph / 2f, barX + barW / 2f, centreY + glyph / 2f,
    )
    canvas.drawRoundRect(scratchRect, barW * 0.35f, barW * 0.35f, shapePaint)
    scratchPath.reset()
    scratchPath.moveTo(centreX - direction * glyph * 0.42f, centreY - glyph / 2f)
    scratchPath.lineTo(centreX + direction * glyph * 0.16f, centreY)
    scratchPath.lineTo(centreX - direction * glyph * 0.42f, centreY + glyph / 2f)
    scratchPath.close()
    canvas.drawPath(scratchPath, shapePaint)
}
