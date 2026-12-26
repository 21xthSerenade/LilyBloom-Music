package com.lilybloom.music.ui.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import androidx.core.content.res.ResourcesCompat
import com.lilybloom.music.R
import com.lilybloom.music.data.lyrics.lyricSweepPositionMs
import com.lilybloom.music.ui.replay.Fonts
import com.lilybloom.music.ui.replay.drawArtwork
import com.lilybloom.music.ui.replay.drawLogo
import com.lilybloom.music.ui.replay.ellipsised
import kotlin.math.roundToInt

/** Places [plan]'s rows from [top] down, starting at [x], right-aligning RTL lines. */
internal fun place(plan: Plan, x: Float, top: Float): List<PlacedRow> {
    var y = top
    return plan.rows.map { row ->
        val baseline = y + row.gapBefore - row.paint.ascent() +
            if (row.isGap) row.paint.textSize * GAP_MARKER_OFFSET else 0f
        y += row.gapBefore + row.height
        val rowW = row.paint.measureText(row.text)
        val rowX = if (row.rtl) x + plan.width - rowW else x
        PlacedRow(row, rowX, baseline)
    }
}

internal fun layoutCard(
    context: Context,
    type: Fonts,
    card: LyricsShareRequest,
    cover: Bitmap?,
    showLogo: Boolean,
    transparent: Boolean,
): CardLayout {
    val headTop = if (showLogo) HEADER_BOTTOM + GAP_ABOVE_BODY else FOOTER_PAD
    val frameRoom = MAX_CARD_H - FOOTER_THUMB - FOOTER_PAD - GAP_BELOW_BODY - headTop
    val plan = fittestPlan(type, card.lines, frameRoom)
    val bodyTop = headTop
    val bodyBottom = bodyTop + plan.content
    val cardH = bodyBottom + GAP_BELOW_BODY + FOOTER_THUMB + FOOTER_PAD

    val bitmap = Bitmap.createBitmap(CARD_W, cardH.roundToInt(), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    if (!transparent) drawPlayerBackdrop(canvas, card.backdrop, cardH)

    if (showLogo) {
        val brand = type.heading(46f, 0xE6FFFFFF.toInt()).apply {
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText(BRAND, CARD_W - CARD_MARGIN, HEADER_BASELINE, brand)
        drawLogo(
            canvas,
            context,
            CARD_W - CARD_MARGIN - brand.measureText(BRAND) - LOGO_GAP,
            HEADER_BASELINE,
        )
    }

    val thumbY = cardH - FOOTER_PAD - FOOTER_THUMB
    drawArtwork(canvas, cover, card.song.title, CARD_MARGIN, thumbY, FOOTER_THUMB, false)
    val textX = CARD_MARGIN + FOOTER_THUMB + 34f
    val room = CARD_W - CARD_MARGIN - textX
    val title = type.body(50f, Color.WHITE, bold = true)
    canvas.drawText(ellipsised(card.song.title, title, room), textX, thumbY + 74f, title)
    val artist = type.body(42f, 0x99FFFFFF.toInt())
    canvas.drawText(ellipsised(card.song.artist, artist, room), textX, thumbY + 132f, artist)

    return CardLayout(bitmap.width, bitmap.height, bitmap, place(plan, CARD_MARGIN, bodyTop))
}

/** The story: the whole 9:16 frame is the song's blurred colours. */
internal fun layoutStory(
    context: Context,
    type: Fonts,
    card: LyricsShareRequest,
    cover: Bitmap?,
    showLogo: Boolean,
    transparent: Boolean,
): CardLayout {
    val height = MAX_CARD_H
    val bitmap = Bitmap.createBitmap(CARD_W, height.roundToInt(), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    if (!transparent) drawPlayerBackdrop(canvas, card.backdrop, height)

    val left = (CARD_W - STORY_PANEL_W) / 2f
    val contentW = STORY_PANEL_W - STORY_PAD * 2
    val bandH = STORY_BAND_PAD * 2 + STORY_THUMB
    val lyricRoom = STORY_PANEL_MAX_H - STORY_PAD * 2 - bandH
    val plan = fittestPlan(type, card.lines, lyricRoom, contentW, STORY_LADDER)
    val panelH = STORY_PAD + plan.content + STORY_PAD + bandH
    val top = (height - panelH) / 2f
    val panel = RectF(left, top, left + STORY_PANEL_W, top + panelH)

    val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    fill.color = 0x12000000
    canvas.drawRoundRect(panel, STORY_RADIUS, STORY_RADIUS, fill)
    fill.color = 0x1FFFFFFF
    canvas.drawRoundRect(panel, STORY_RADIUS, STORY_RADIUS, fill)
    val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
        color = 0x1FFFFFFF
    }
    val bandTop = panel.bottom - bandH
    canvas.save()
    canvas.clipPath(Path().apply { addRoundRect(panel, STORY_RADIUS, STORY_RADIUS, Path.Direction.CW) })
    fill.color = 0x1AFFFFFF
    canvas.drawRect(panel.left, bandTop, panel.right, panel.bottom, fill)
    canvas.restore()
    canvas.drawRoundRect(panel, STORY_RADIUS, STORY_RADIUS, rim)

    val x = left + STORY_PAD

    val thumbY = bandTop + STORY_BAND_PAD
    drawArtwork(canvas, cover, card.song.title, x, thumbY, STORY_THUMB, false)
    val textX = x + STORY_THUMB + 28f
    val room = left + STORY_PANEL_W - STORY_PAD - textX
    val title = type.body(36f, Color.WHITE, bold = true)
    val artist = type.body(36f, 0xE6FFFFFF.toInt())
    val lines = if (showLogo) 3 else 2
    val lineH = 44f
    var baseline = thumbY + (STORY_THUMB - lineH * lines) / 2f + lineH - 10f
    canvas.drawText(ellipsised(card.song.title, title, room), textX, baseline, title)
    baseline += lineH
    canvas.drawText(ellipsised(card.song.artist, artist, room), textX, baseline, artist)
    if (showLogo) {
        baseline += lineH
        val brand = type.body(30f, 0x99FFFFFF.toInt(), bold = true)
        val mark = runCatching { ResourcesCompat.getDrawable(context.resources, R.drawable.ic_lily_white, null) }.getOrNull()
        var brandX = textX
        if (mark != null) {
            val markH = 22f
            val markW = markH * mark.intrinsicWidth / mark.intrinsicHeight.coerceAtLeast(1)
            mark.setTint(0x99FFFFFF.toInt())
            mark.setBounds(
                brandX.toInt(), (baseline - markH).toInt(),
                (brandX + markW).toInt(), baseline.toInt(),
            )
            mark.draw(canvas)
            brandX += markW + 8f
        }
        canvas.drawText(BRAND, brandX, baseline, brand)
    }
    return CardLayout(bitmap.width, bitmap.height, bitmap, place(plan, x, top + STORY_PAD))
}


internal fun LyricsCardPainter.drawRowImpl(canvas: Canvas, placed: PlacedRow, positionMs: Long?, activeRank: Float) {
    val row = placed.row
    val line = lines.getOrNull(row.line)
    val lineRank = rank.getOrNull(row.line) ?: -1
    if (row.isGap) {
        drawGapDots(canvas, placed, line, positionMs)
        return
    }
    if (positionMs == null || line == null || activeRank < 0f || lineRank < 0) {
        canvas.drawText(row.text, placed.x, placed.baseline, row.paint)
        return
    }
    val timing = line.timing
    val distance = kotlin.math.abs(lineRank.toFloat() - activeRank)
    val alpha = row.paint.alpha * falloffAt(distance)
    val start = line.startMs ?: timing?.timeMs ?: 0L
    val swept = timing != null && timing.isWordSynced

    if (!swept) {
        val lineEnd = line.endMs
            ?: lines.getOrNull(row.line + 1)?.let { it.startMs ?: it.timing?.timeMs }
            ?: (start + LINE_CROSSFADE_MS * 4).toLong()

        val lit = when {
            positionMs < start -> {
                val before = start - positionMs
                if (before <= LINE_CROSSFADE_MS) {
                    val p = 1f - (before.toFloat() / LINE_CROSSFADE_MS).coerceIn(0f, 1f)
                    UNSUNG_ALPHA + (1f - UNSUNG_ALPHA) * smootherstep(p)
                } else {
                    UNSUNG_ALPHA
                }
            }
            positionMs <= lineEnd -> {
                1f
            }
            else -> {
                val fadeOut = ((positionMs - lineEnd).toFloat() / LINE_CROSSFADE_MS).coerceIn(0f, 1f)
                UNSUNG_ALPHA + (1f - UNSUNG_ALPHA) * (1f - smootherstep(fadeOut))
            }
        }

        scratch.set(row.paint)
        scratch.alpha = (alpha * lit).roundToInt()
        if (lit > 0.6f && !row.isSub) {
            val glowAlpha = (alpha * (lit - 0.6f) / 0.4f * 0.4f).roundToInt().coerceIn(0, 255)
            if (glowAlpha > 0) {
                glow.set(row.paint)
                glow.alpha = glowAlpha
                glow.maskFilter = blurFilterFor(row.paint.textSize * GLOW_RATIO)
                canvas.drawText(row.text, placed.x, placed.baseline, glow)
            }
        }
        canvas.drawText(row.text, placed.x, placed.baseline, scratch)
        return
    }

    val sweepAtMs = lyricSweepPositionMs(
        positionMs,
        timing.timeMs,
        timing.words.lastOrNull()?.endMs ?: timing.endMs,
        timing.words.lastOrNull()?.startMs ?: timing.timeMs,
        lines.drop(row.line + 1).firstOrNull { !it.isGap }
            ?.let { it.startMs ?: it.timing?.timeMs },
    )
    val revealedInLine = if (row.isSub) {
        val lead = timing.text.length.coerceAtLeast(1)
        (timing.revealedChars(sweepAtMs) / lead).coerceIn(0f, 1f) * (line.subText?.length ?: 0)
    } else {
        timing.revealedChars(sweepAtMs)
    }
    val revealed = (revealedInLine - row.start).coerceIn(0f, row.text.length.toFloat())
    val sung = positionMs >= timing.endMs

    val fadeOut = if (sung) {
        ((positionMs - timing.endMs).toFloat() / LINE_CROSSFADE_MS).coerceIn(0f, 1f)
    } else {
        0f
    }
    val overlayFactor = if (sung) 1f - smootherstep(fadeOut) else 1f
    val lifts = !row.isSub

    val leadInProgress = if (positionMs < start) {
        val before = start - positionMs
        if (before <= LINE_CROSSFADE_MS) 1f - (before.toFloat() / LINE_CROSSFADE_MS).coerceIn(0f, 1f) else 0f
    } else {
        1f
    }
    val baseAlphaFactor = UNSUNG_ALPHA + (1f - UNSUNG_ALPHA) * 0.45f * smootherstep(leadInProgress)

    if (revealed <= 0f || (sung && overlayFactor <= 0.001f)) {
        scratch.set(row.paint)
        scratch.alpha = (alpha * baseAlphaFactor).roundToInt()
        drawPieces(canvas, placed, scratch, sweepAtMs, timing, lifts, bloom = false)
        return
    }

    val size = row.paint.textSize
    val rowW = row.paint.measureText(row.text)
    val textW = sweepX(row, revealed, if (row.isSub) emptyList() else timing.sweepSpans)
    val top = placed.baseline + row.paint.ascent() - size * HEADROOM_RATIO
    val bottom = placed.baseline + row.paint.descent() + size * HEADROOM_RATIO

    scratch.set(row.paint)
    scratch.alpha = (alpha * baseAlphaFactor).roundToInt()
    drawPieces(canvas, placed, scratch, sweepAtMs, timing, lifts, bloom = false)

    val overlayAlpha = alpha * overlayFactor
    if (overlayAlpha > 0.001f) {
        if (row.rtl) {
            val edge = placed.x + rowW - textW
            val feather = minOf(size * FEATHER_RATIO, (placed.x + rowW - edge).coerceAtLeast(0f))
            val clipLeft = (edge - feather).coerceAtLeast(0f)
            val clipRight = layout.width.toFloat()
            if (clipRight > clipLeft && placed.x + rowW > edge - feather) {
                val save = canvas.saveLayer(clipLeft, top, clipRight, bottom, null)
                canvas.clipRect(clipLeft, top, clipRight, bottom)
                scratch.set(row.paint)
                scratch.alpha = overlayAlpha.roundToInt().coerceIn(0, 255)
                drawPieces(canvas, placed, scratch, sweepAtMs, timing, lifts, bloom = true)
                if (feather > 0.5f) {
                    fade.shader = LinearGradient(
                        edge - feather, 0f, edge, 0f,
                        Color.TRANSPARENT, Color.WHITE, Shader.TileMode.CLAMP,
                    )
                    canvas.drawRect(clipLeft, top, clipRight, bottom, fade)
                }
                canvas.restoreToCount(save)
            }
        } else {
            val edge = placed.x + textW
            val feather = minOf(size * FEATHER_RATIO, (edge - placed.x).coerceAtLeast(0f))
            if (edge + feather > placed.x) {
                val save = canvas.saveLayer(0f, top, edge + feather + 1f, bottom, null)
                canvas.clipRect(0f, top, edge + feather, bottom)
                scratch.set(row.paint)
                scratch.alpha = overlayAlpha.roundToInt().coerceIn(0, 255)
                drawPieces(canvas, placed, scratch, sweepAtMs, timing, lifts, bloom = true)
                if (feather > 0.5f) {
                    fade.shader = LinearGradient(
                        edge, 0f, edge + feather, 0f,
                        Color.WHITE, Color.TRANSPARENT, Shader.TileMode.CLAMP,
                    )
                    canvas.drawRect(0f, top, edge + feather + 1f, bottom, fade)
                }
                canvas.restoreToCount(save)
            }
        }
    }
}
