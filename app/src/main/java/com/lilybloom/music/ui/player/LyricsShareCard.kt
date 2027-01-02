package com.lilybloom.music.ui.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.BlurMaskFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import com.lilybloom.music.data.lyrics.CharGrowth
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.ui.replay.Fonts
import com.lilybloom.music.ui.replay.loadBitmap
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The picked lines as one picture, drawn to a bitmap you can send. */
internal suspend fun renderLyricsShareCard(
    context: Context,
    card: LyricsShareRequest,
    /** The 1080×1920 story layout instead: see [layoutStory]. */
    story: Boolean = false,
    /** The LilyBloom Music mark at the top right. */
    showLogo: Boolean = true,
    /** No backdrop: the card alone, to lay over a video of one. */
    transparent: Boolean = false,
): Bitmap = lyricsCardPainter(context, card, story, showLogo, transparent).render(null, null)

/** The card laid out once, ready to be drawn at any moment of the song. */
internal suspend fun lyricsCardPainter(
    context: Context,
    card: LyricsShareRequest,
    story: Boolean = false,
    showLogo: Boolean = true,
    transparent: Boolean = false,
): LyricsCardPainter = withContext(Dispatchers.Default) {
    val type = Fonts(context)
    val cover = card.artworkUrl?.let { loadBitmap(context, it) }
    val layout = if (story) {
        layoutStory(context, type, card, cover, showLogo, transparent)
    } else {
        layoutCard(context, type, card, cover, showLogo, transparent)
    }
    LyricsCardPainter(layout, card.lines)
}

/** A row of the passage, and where it sits on the card. */
internal class PlacedRow internal constructor(val row: Row, val x: Float, val baseline: Float)

internal class CardLayout internal constructor(val width: Int, val height: Int, val base: Bitmap, val rows: List<PlacedRow>)

/** Draws the card at a moment of the song, the way the player's lyrics panel draws the. */
internal class LyricsCardPainter internal constructor(
    internal val layout: CardLayout,
    internal val lines: List<LyricsShareLine>,
) : ShareFramePainter {
    override val width: Int get() = layout.width
    override val height: Int get() = layout.height

    private val basePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    internal val scratch = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    internal val glow = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    internal val fade = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    private val growth = CharGrowth()
    private var cachedCanvas: Canvas? = null
    private var cachedCanvasTarget: Bitmap? = null
    private var cachedBlurRadius: Float = -1f
    private var cachedBlurFilter: BlurMaskFilter? = null

    internal fun blurFilterFor(radius: Float): BlurMaskFilter {
        if (radius != cachedBlurRadius || cachedBlurFilter == null) {
            cachedBlurRadius = radius
            cachedBlurFilter = BlurMaskFilter(radius, BlurMaskFilter.Blur.NORMAL)
        }
        return cachedBlurFilter!!
    }

    /** Each line's place among the sung lines (gaps don't count), for the falloff. */
    internal val rank = IntArray(lines.size).also { ranks ->
        var next = 0
        lines.forEachIndexed { index, line -> ranks[index] = if (line.isGap) -1 else next++ }
    }

    /** Start timestamps of all sung lines (in order of rank), for smooth line handovers. */
    private val sungStarts = LongArray(lines.count { !it.isGap }).also { starts ->
        var next = 0
        lines.forEach { line ->
            if (!line.isGap) {
                starts[next++] = line.startMs ?: line.timing?.timeMs ?: 0L
            }
        }
    }

    /** The card at [positionMs] (track time; null for the still card), into [into] when given. */
    override fun render(positionMs: Long?, into: Bitmap?): Bitmap {
        val bitmap = into ?: Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.TRANSPARENT)
        val canvas = if (cachedCanvasTarget === bitmap) {
            cachedCanvas!!
        } else {
            Canvas(bitmap).also {
                cachedCanvas = it
                cachedCanvasTarget = bitmap
            }
        }
        drawOn(canvas, positionMs)
        return bitmap
    }

    /** Draws the card onto [canvas] at the card's own pixel size. */
    fun drawOn(canvas: Canvas, positionMs: Long?) {
        canvas.drawBitmap(layout.base, 0f, 0f, basePaint)
        val activeRank = positionMs?.let(::activeRank) ?: -1f
        for (placed in layout.rows) drawRow(canvas, placed, positionMs, activeRank)
    }

    /** Continuous cursor rank across the sung lines, easing smoothly during line changes. */
    private fun activeRank(positionMs: Long): Float {
        if (sungStarts.isEmpty()) return -1f
        val lastIndex = sungStarts.lastIndex
        if (lastIndex == 0) return 0f

        val sFirst = sungStarts[0]
        if (positionMs <= sFirst) return 0f

        for (i in 1..lastIndex) {
            val sPrev = sungStarts[i - 1]
            val sCurr = sungStarts[i]
            val seg = (sCurr - sPrev).coerceAtLeast(1L)
            val handover = minOf(LINE_CROSSFADE_MS * 1.5f, seg * 0.5f).coerceAtLeast(1f)
            val hStart = sCurr - handover * 0.75f
            val hEnd = sCurr + handover * 0.25f

            if (positionMs < hStart) {
                return (i - 1).toFloat()
            }
            if (positionMs <= hEnd) {
                val p = ((positionMs - hStart) / (hEnd - hStart)).coerceIn(0f, 1f)
                return (i - 1).toFloat() + smootherstep(p)
            }
        }

        return lastIndex.toFloat()
    }

    private fun drawRow(canvas: Canvas, placed: PlacedRow, positionMs: Long?, activeRank: Float) =
        drawRowImpl(canvas, placed, positionMs, activeRank)

    /** Three dots lighting in turn across an instrumental break. */
    internal fun drawGapDots(
        canvas: Canvas,
        placed: PlacedRow,
        line: LyricsShareLine?,
        positionMs: Long?,
    ) {
        val row = placed.row

        if (positionMs == null) {
            canvas.drawText(row.text, placed.x, placed.baseline, row.paint)
            return
        }

        val size = row.paint.textSize
        val dotSize = (size * DOT_TO_TYPE).coerceAtLeast(8f)
        val dotGap = (size * DOT_GAP_TO_TYPE).coerceAtLeast(4f)
        val radius = dotSize / 2f
        val stride = dotSize + dotGap
        val totalWidth = GAP_DOTS * dotSize + (GAP_DOTS - 1) * dotGap
        val startX = if (row.centered) {
            placed.x - totalWidth / 2f + radius
        } else if (row.rtl) {
            (placed.x + row.paint.measureText(row.text)) - totalWidth + radius
        } else {
            placed.x + radius
        }
        val centerY = placed.baseline - size * 0.65f * 0.30f

        val start = line?.startMs
            ?: lines.take(row.line).lastOrNull { !it.isGap && (it.endMs != null || it.startMs != null) }?.let { it.endMs ?: it.startMs }
        val end = line?.endMs
            ?: lines.drop(row.line + 1).firstOrNull { !it.isGap && it.startMs != null }?.startMs

        scratch.set(row.paint)
        scratch.color = Color.WHITE

        if (start == null || end == null || end <= start) {
            scratch.alpha = (255f * GAP_DOT_REST).roundToInt().coerceIn(0, 255)
            for (dot in 0 until GAP_DOTS) {
                canvas.drawCircle(startX + dot * stride, centerY, radius, scratch)
            }
            return
        }

        val through = when {
            positionMs <= start -> 0f
            positionMs >= end -> 1f
            else -> ((positionMs - start).toFloat() / (end - start)).coerceIn(0f, 1f)
        }

        val standDown = if (positionMs >= end) {
            val fade = ((positionMs - end).toFloat() / LINE_CROSSFADE_MS).coerceIn(0f, 1f)
            1f - smootherstep(fade)
        } else {
            1f
        }

        val blurFilter = blurFilterFor(size * GLOW_RATIO)

        for (dot in 0 until GAP_DOTS) {
            val dotOrder = if (row.rtl) (GAP_DOTS - 1 - dot) else dot
            val lit = ((through * GAP_DOTS - dotOrder).coerceIn(0f, 1f) * standDown).coerceIn(0f, 1f)
            val dotAlpha = GAP_DOT_REST + (1f - GAP_DOT_REST) * lit
            val alphaInt = (255f * dotAlpha).roundToInt().coerceIn(0, 255)
            val cx = startX + dot * stride

            val scale = 0.88f + 0.12f * lit
            val dotRadius = radius * scale

            // Glowing bloom behind active/filling dot
            if (lit > 0.05f) {
                glow.set(row.paint)
                glow.color = Color.WHITE
                glow.alpha = (alphaInt * 0.55f * lit).roundToInt().coerceIn(0, 255)
                glow.maskFilter = blurFilter
                canvas.drawCircle(cx, centerY, dotRadius, glow)
            }

            // Crisp anti-aliased white dot
            scratch.alpha = alphaInt
            canvas.drawCircle(cx, centerY, dotRadius, scratch)
        }
    }

    /** The row's text with each word at its lift. */
    internal fun drawPieces(
        canvas: Canvas,
        placed: PlacedRow,
        paint: Paint,
        positionMs: Long,
        timing: LyricLine,
        lifts: Boolean,
        bloom: Boolean,
    ) {
        val row = placed.row
        val text = row.text
        if (row.rtl) {
            if (bloom) {
                glow.set(paint)
                glow.alpha = (paint.alpha * 0.45f).roundToInt().coerceIn(0, 255)
                glow.maskFilter = blurFilterFor(paint.textSize * GLOW_RATIO)
                canvas.drawText(text, placed.x, placed.baseline, glow)
            }
            canvas.drawText(text, placed.x, placed.baseline, paint)
            return
        }
        if (!lifts || !timing.isLifted(positionMs)) {
            canvas.drawText(text, placed.x, placed.baseline, paint)
            return
        }
        val size = paint.textSize
        val rise = size * RISE_RATIO
        val rowStart = row.start
        val rowEnd = rowStart + text.length

        val hasMotion = timing.wordSpans.indices.any { index ->
            val span = timing.wordSpans[index]
            val from = maxOf(span.first, rowStart) - rowStart
            val to = minOf(span.last + 1, rowEnd) - rowStart
            if (to <= from) return@any false
            val grow = timing.growingAt(index)
            val isGrown = grow != null && positionMs >= grow.startMs && positionMs <= grow.restsAtMs
            isGrown || timing.wordLift(index, positionMs) > 0.001f
        }
        if (!hasMotion) {
            canvas.drawText(text, placed.x, placed.baseline, paint)
            return
        }

        val top = placed.baseline + paint.ascent() - size * HEADROOM_RATIO
        val bottom = placed.baseline + paint.descent() + size * HEADROOM_RATIO

        fun splitAt(k: Int): Float {
            if (k <= 0) return placed.x - 4f
            if (k >= text.length) return layout.width.toFloat()
            val here = placed.x + paint.measureText(text, 0, k)
            if (text[k - 1].isWhitespace()) {
                val prev = placed.x + paint.measureText(text, 0, k - 1)
                return (prev + here) / 2f
            } else if (text[k].isWhitespace()) {
                val next = placed.x + paint.measureText(text, 0, (k + 1).coerceAtMost(text.length))
                return (here + next) / 2f
            }
            return here
        }

        fun run(from: Int, to: Int, dy: Float) {
            if (to <= from) return
            val clipLeft = splitAt(from)
            val clipRight = splitAt(to)
            if (clipLeft >= clipRight) return
            canvas.save()
            canvas.clipRect(clipLeft, top + minOf(0f, dy), clipRight, bottom + maxOf(0f, dy))
            canvas.drawText(text, placed.x, placed.baseline + dy, paint)
            canvas.restore()
        }

        val blurFilter = if (bloom) blurFilterFor(size * GLOW_RATIO) else null
        val centerY = placed.baseline + (paint.ascent() + paint.descent()) / 2f

        val hasComplex = text.hasComplexScript()
        var cursor = 0
        timing.wordSpans.forEachIndexed { index, span ->
            val from = maxOf(span.first, rowStart) - rowStart
            val to = minOf(span.last + 1, rowEnd) - rowStart
            if (to <= from) return@forEachIndexed

            val grow = if (hasComplex) null else timing.growingAt(index)
            val isGrown = grow != null && positionMs >= grow.startMs && positionMs <= grow.restsAtMs
            val lift = timing.wordLift(index, positionMs)

            if (!isGrown && lift <= 0.001f) {
                return@forEachIndexed
            }

            // Flush preceding flat run
            run(cursor, from, 0f)

            if (isGrown && grow != null) {
                for (k in from until to) {
                    val letter = rowStart + k - span.first
                    grow.sampleInto(letter, positionMs, growth)
                    val charLeft = placed.x + paint.measureText(text, 0, k)
                    val charRight = placed.x + paint.measureText(text, 0, k + 1)
                    val charW = charRight - charLeft
                    val dx = growth.shift * size
                    val dy = -growth.rise * rise
                    val overhang = (charW * (growth.scale - 1f)) / 2f
                    canvas.save()
                    canvas.translate(dx, dy)
                    canvas.clipRect(charLeft - overhang, top, charRight + overhang, bottom)
                    canvas.scale(growth.scale, growth.scale, charLeft + charW / 2f, centerY)
                    if (bloom && growth.bloom > 0.01f && blurFilter != null) {
                        glow.set(paint)
                        glow.alpha = (paint.alpha * growth.bloom.coerceAtMost(1f)).roundToInt()
                        glow.maskFilter = blurFilter
                        canvas.drawText(text, placed.x, placed.baseline, glow)
                    }
                    canvas.drawText(text, placed.x, placed.baseline, paint)
                    canvas.restore()
                }
            } else {
                run(from, to, -lift * rise)
            }
            cursor = to
        }
        run(cursor, text.length, 0f)
    }

    /** Where [chars] characters into [row] falls, from the row's left edge. */
    internal fun sweepX(row: Row, chars: Float, spans: List<IntRange>): Float {
        val text = row.text
        val paint = row.paint
        if (text.isEmpty() || chars <= 0f) return 0f
        if (chars >= text.length) return paint.measureText(text)

        val rowStart = row.start
        val rowEnd = rowStart + text.length

        val rowSpans: List<IntRange> = if (spans.isNotEmpty()) {
            spans.mapNotNull { span ->
                val s = maxOf(span.first, rowStart) - rowStart
                val e = minOf(span.last + 1, rowEnd) - rowStart
                if (e > s) s until e else null
            }
        } else {
            wordRangesOf(text)
        }

        if (rowSpans.isEmpty()) {
            val totalW = paint.measureText(text)
            return totalW * (chars / text.length.toFloat()).coerceIn(0f, 1f)
        }

        val at = chars.coerceIn(0f, text.length.toFloat())

        // 1. Check if 'at' is inside a timed span
        for (span in rowSpans) {
            val s = span.first
            val e = span.last + 1
            if (at in s.toFloat()..e.toFloat()) {
                val fromX = paint.measureText(text, 0, s)
                val toX = paint.measureText(text, 0, e)
                val p = if (e > s) (at - s) / (e - s).toFloat() else 0f
                return fromX + (toX - fromX) * p
            }
        }

        for (i in 0 until rowSpans.size - 1) {
            val endPrev = rowSpans[i].last + 1
            val startNext = rowSpans[i + 1].first
            if (at in endPrev.toFloat()..startNext.toFloat()) {
                val fromX = paint.measureText(text, 0, endPrev)
                val toX = paint.measureText(text, 0, startNext)
                val p = if (startNext > endPrev) (at - endPrev) / (startNext - endPrev).toFloat() else 0f
                return fromX + (toX - fromX) * p
            }
        }

        // 3. Before first span
        val firstStart = rowSpans.first().first
        if (at < firstStart) {
            val toX = paint.measureText(text, 0, firstStart)
            val p = if (firstStart > 0) at / firstStart.toFloat() else 0f
            return toX * p
        }

        // 4. After last span
        val lastEnd = rowSpans.last().last + 1
        val fromX = paint.measureText(text, 0, lastEnd)
        val toX = paint.measureText(text)
        val p = if (text.length > lastEnd) (at - lastEnd) / (text.length - lastEnd).toFloat() else 0f
        return fromX + (toX - fromX) * p
    }
}

