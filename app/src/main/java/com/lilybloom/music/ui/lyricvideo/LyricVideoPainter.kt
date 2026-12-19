package com.lilybloom.music.ui.lyricvideo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import com.lilybloom.music.R
import com.lilybloom.music.ui.player.LyricsShareLine
import com.lilybloom.music.ui.player.LyricsShareRequest
import com.lilybloom.music.ui.player.ShareFramePainter
import com.lilybloom.music.ui.replay.drawArtwork
import com.lilybloom.music.ui.replay.ellipsised
import com.lilybloom.music.ui.replay.loadBitmap
import com.lilybloom.music.ui.replay.paletteOf
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A lyric video frame, drawn on a software canvas at the export's own size.
 *
 * The same reasoning as the lyrics share card: a bitmap canvas draws
 * identically on every device from API 26 up, and the preview and the export
 * run this very painter, so what is seen in the studio is what lands in the
 * MP4. Everything that never moves (the background, the sleeve's colours) is
 * rendered once into a base picture; each frame then only lays the words over
 * it, lit word by word on the song's clock.
 *
 * Not thread-safe: it reuses its paints. One instance per thread that draws,
 * exactly like the share card painter it sits beside.
 */
internal class LyricVideoPainter(
    private val context: Context,
    private val request: LyricsShareRequest,
    /** The sung lines only, in the order they play. Gap markers never reach here. */
    private val lines: List<LyricsShareLine>,
    private val options: LyricVideoOptions,
    /** Follows the app's theme, so a light-mode video is not a dark card. */
    private val darkTheme: Boolean,
    cover: Bitmap?,
    /** The stretches of the track that play, for the player card's progress. */
    private val segments: List<Pair<Long, Long>>,
) : ShareFramePainter {

    override val width: Int = options.width
    override val height: Int = options.height

    private val unit = min(width, height).toFloat()
    private val margin = width * 0.08f
    private val contentWidth = width - margin * 2

    private val palette = paletteOf(cover)
    private val accent: Int = run {
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(palette.first(), hsl)
        hsl[1] = hsl[1].coerceIn(0.45f, 0.9f)
        hsl[2] = if (darkTheme) hsl[2].coerceIn(0.68f, 0.8f) else hsl[2].coerceIn(0.32f, 0.45f)
        ColorUtils.HSLToColor(hsl)
    }
    private val ink: Int = if (darkTheme) Color.WHITE else 0xFF141414.toInt()
    private val onArtwork: Boolean = options.background == LyricVideoBackground.BLUR ||
        options.background == LyricVideoBackground.GLASS
    // Words over a blurred sleeve stay white in both themes, under a scrim
    // dark enough to read on; plain and gradient follow the theme instead.
    private val wordInk: Int = if (onArtwork) Color.WHITE else ink
    private val wordAccent: Int = if (onArtwork && !darkTheme) {
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(accent, hsl)
        hsl[2] = hsl[2].coerceIn(0.68f, 0.8f)
        ColorUtils.HSLToColor(hsl)
    } else {
        accent
    }

    private val face: Typeface
    private val fakeBold: Boolean

    init {
        val (resolved, fake) = resolveTypeface(context, options.font, options.weight)
        face = resolved
        fakeBold = fake
    }

    private val wordPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = face
        isFakeBoldText = fakeBold
    }
    private val plainPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = face
    }
    private val shapePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    /** Each line's words on the song's clock, word stamps or interpolated. */
    private val timed: List<List<TimedWord>> = lines.map(::timedWords)

    // Type sizes per staging, shrunk on a ladder until the longest line fits
    // the rows its staging allows. The floor keeps type readable; a line that
    // still overflows wraps to one more row rather than shrinking further.
    private val focusSize = fittedSize(unit * 0.082f, maxRows = 4)
    private val neighbourSize = focusSize * 0.52f
    private val lyricsSize = fittedSize(unit * 0.058f, maxRows = 3, fitAllLines = true)
    private val cardSize = fittedSize(unit * 0.052f, maxRows = 3)

    /** Wrapped rows per line at each staging's size, laid out once. */
    private val focusRows = lines.indices.map { wrap(it, focusSize, contentWidth) }
    private val neighbourRows = lines.indices.map { wrap(it, neighbourSize, contentWidth) }
    private val lyricsRows = lines.indices.map { wrap(it, lyricsSize, contentWidth) }
    private val cardRows = lines.indices.map { wrap(it, cardSize, contentWidth * 0.86f) }

    private val base: Bitmap = renderBase(cover)
    private val coverBitmap: Bitmap? = cover

    override fun render(positionMs: Long?, into: Bitmap?): Bitmap {
        val bitmap = into ?: Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawBitmap(base, 0f, 0f, bitmapPaint)
        val active = if (positionMs == null) 0 else activeLineIndex(lines, positionMs)
        when (options.style) {
            LyricVideoStyle.FOCUS -> drawFocus(canvas, active, positionMs)
            LyricVideoStyle.LYRICS -> drawLyrics(canvas, active, positionMs)
            LyricVideoStyle.PLAYER_CARD -> drawPlayerCard(canvas, active, positionMs)
        }
        return bitmap
    }

    // ── Stagings ─────────────────────────────────────────────────────────────

    private fun drawFocus(canvas: Canvas, active: Int, positionMs: Long?) {
        drawHeader(canvas)
        if (options.background == LyricVideoBackground.GLASS) {
            val panel = RectF(margin * 0.55f, height * 0.16f, width - margin * 0.55f, height * 0.88f)
            drawGlassPanel(canvas, panel)
        }
        val centreY = height * 0.52f
        // The line before, small above; the line after, small below. Both dim,
        // so the eye stays on the line being sung.
        lines.getOrNull(active - 1)?.let {
            drawLineRows(canvas, active - 1, neighbourRows[active - 1], neighbourSize,
                centreX = width / 2f, bottomY = centreY - focusBlockHeight(active) / 2f - unit * 0.05f,
                positionMs = null, alphaScale = 0.52f, anchorBottom = true)
        }
        drawLineRows(canvas, active, focusRows.getOrElse(active) { emptyList() }, focusSize,
            centreX = width / 2f, bottomY = centreY, positionMs = positionMs,
            alphaScale = 1f, anchorBottom = false, centreBlock = true)
        lines.getOrNull(active)?.subText?.takeIf { it.isNotBlank() }?.let { sub ->
            drawCentredText(canvas, sub, unit * 0.032f,
                centreY + focusBlockHeight(active) / 2f + unit * 0.045f, alpha = 0.62f)
        }
        lines.getOrNull(active + 1)?.let {
            drawLineRows(canvas, active + 1, neighbourRows[active + 1], neighbourSize,
                centreX = width / 2f, bottomY = centreY + focusBlockHeight(active) / 2f + unit * 0.11f,
                positionMs = null, alphaScale = 0.52f, anchorBottom = false)
        }
        drawFooter(canvas)
    }

    private fun drawLyrics(canvas: Canvas, active: Int, positionMs: Long?) {
        drawHeader(canvas)
        if (options.background == LyricVideoBackground.GLASS) {
            val panel = RectF(margin * 0.55f, height * 0.14f, width - margin * 0.55f, height * 0.90f)
            drawGlassPanel(canvas, panel)
        }
        val gap = lyricsSize * 0.85f
        val blockHeights = lyricsRows.map { it.size * lyricsSize * LINE_HEIGHT }
        val total = blockHeights.sum() + gap * (lines.size - 1).coerceAtLeast(0)
        var y = (height - total) / 2f
        lines.indices.forEach { index ->
            val distance = kotlin.math.abs(index - active)
            val alpha = when {
                positionMs == null -> 1f
                index == active -> 1f
                distance == 1 -> 0.68f
                else -> 0.46f
            }
            drawLineRows(canvas, index, lyricsRows[index], lyricsSize,
                centreX = width / 2f, bottomY = y, positionMs = positionMs,
                alphaScale = alpha, anchorBottom = false)
            y += blockHeights[index] + gap
        }
        drawFooter(canvas)
    }

    private fun drawPlayerCard(canvas: Canvas, active: Int, positionMs: Long?) {
        val cardWidth = min(contentWidth, unit * 0.92f)
        val left = (width - cardWidth) / 2f
        val pad = cardWidth * 0.07f
        val art = min(cardWidth - pad * 2, height * 0.30f)
        val titleSize = unit * 0.042f
        val artistSize = unit * 0.034f
        val lyricsBlock = cardSize * LINE_HEIGHT * 3 + cardSize * 0.7f
        val cardHeight = pad + art + titleSize * 1.5f + artistSize * 1.5f +
            unit * 0.055f + lyricsBlock + pad
        val top = ((height - cardHeight) / 2f).coerceAtLeast(height * 0.04f)
        val card = RectF(left, top, left + cardWidth, top + cardHeight)
        // The card itself is the glass when that background is picked, and a
        // solid theme surface otherwise, so it reads as a player either way.
        if (options.background == LyricVideoBackground.GLASS) {
            drawGlassPanel(canvas, card)
        } else {
            shapePaint.color = if (darkTheme) 0xE61C1C1E.toInt() else 0xF2FFFFFF.toInt()
            shapePaint.style = Paint.Style.FILL
            canvas.drawRoundRect(card, unit * 0.045f, unit * 0.045f, shapePaint)
        }
        val cardInk = if (options.background == LyricVideoBackground.GLASS) wordInk else ink
        val artX = left + (cardWidth - art) / 2f
        drawArtwork(canvas, coverBitmap, request.song.title, artX, top + pad, art, circular = false)
        var y = top + pad + art + titleSize * 1.35f
        drawCentredText(canvas, request.song.title, titleSize, y, alpha = 1f,
            colour = cardInk, maxWidth = cardWidth - pad * 2, bold = true)
        y += artistSize * 1.45f
        drawCentredText(canvas, request.song.artist, artistSize, y, alpha = 0.65f,
            colour = cardInk, maxWidth = cardWidth - pad * 2)
        // Progress over the picked stretch, with its elapsed and total times.
        y += unit * 0.045f
        val barLeft = left + pad
        val barRight = left + cardWidth - pad
        val (elapsed, total) = progressAt(positionMs)
        shapePaint.style = Paint.Style.FILL
        shapePaint.color = ColorUtils.setAlphaComponent(cardInk, 46)
        canvas.drawRoundRect(RectF(barLeft, y, barRight, y + unit * 0.008f),
            unit * 0.004f, unit * 0.004f, shapePaint)
        val through = if (total > 0) (elapsed.toFloat() / total).coerceIn(0f, 1f) else 0f
        shapePaint.color = wordAccent
        if (through > 0f) {
            canvas.drawRoundRect(RectF(barLeft, y, barLeft + (barRight - barLeft) * through,
                y + unit * 0.008f), unit * 0.004f, unit * 0.004f, shapePaint)
        }
        val timeSize = unit * 0.026f
        plainPaint.textSize = timeSize
        plainPaint.color = ColorUtils.setAlphaComponent(cardInk, 150)
        plainPaint.textAlign = Paint.Align.LEFT
        canvas.drawText(formatTime(elapsed), barLeft, y + timeSize * 1.5f, plainPaint)
        plainPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText(formatTime(total), barRight, y + timeSize * 1.5f, plainPaint)
        plainPaint.textAlign = Paint.Align.LEFT
        // The sung line, then the next one waiting underneath.
        val lyricsTop = y + unit * 0.075f
        drawLineRows(canvas, active, cardRows.getOrElse(active) { emptyList() }, cardSize,
            centreX = width / 2f, bottomY = lyricsTop, positionMs = positionMs,
            alphaScale = 1f, anchorBottom = false, colourOverride = cardInk)
        lines.getOrNull(active + 1)?.let {
            val nextTop = lyricsTop + cardRows[active].size * cardSize * LINE_HEIGHT + cardSize * 0.55f
            val nextBottom = nextTop + cardRows[active + 1].size * cardSize * 0.82f * LINE_HEIGHT
            if (nextBottom > top + cardHeight - pad * 0.5f) return@let
            drawLineRows(canvas, active + 1, cardRows[active + 1], cardSize * 0.82f,
                centreX = width / 2f, bottomY = nextTop, positionMs = null,
                alphaScale = 0.42f, anchorBottom = false, colourOverride = cardInk)
        }
        drawFooter(canvas)
    }

    // ── Words ────────────────────────────────────────────────────────────────

    /** One wrapped row: word indices into the line, with each word's x offset. */
    private class Row(val words: List<Int>, val offsets: List<Float>, val width: Float)

    private fun wrap(lineIndex: Int, size: Float, maxWidth: Float): List<Row> {
        val words = timed.getOrElse(lineIndex) { emptyList() }
        if (words.isEmpty()) return emptyList()
        wordPaint.textSize = size
        val space = wordPaint.measureText(" ")
        val rows = mutableListOf<Row>()
        var current = mutableListOf<Int>()
        var offsets = mutableListOf<Float>()
        var x = 0f
        words.forEachIndexed { index, word ->
            val w = wordPaint.measureText(word.text)
            if (current.isNotEmpty() && x + w > maxWidth) {
                rows += Row(current, offsets, x - space)
                current = mutableListOf()
                offsets = mutableListOf()
                x = 0f
            }
            current += index
            offsets += x
            x += w + space
        }
        if (current.isNotEmpty()) rows += Row(current, offsets, x - space)
        return rows
    }

    private fun fittedSize(start: Float, maxRows: Int, fitAllLines: Boolean = false): Float {
        var size = start
        val floor = start * 0.55f
        while (size > floor) {
            val fits = lines.indices.all { wrap(it, size, contentWidth).size <= maxRows }
            val heightFits = !fitAllLines || run {
                val totalRows = lines.indices.sumOf { wrap(it, size, contentWidth).size }
                totalRows * size * LINE_HEIGHT + (lines.size - 1).coerceAtLeast(0) * size * 0.85f <=
                    height * 0.68f
            }
            if (fits && heightFits) return size
            size *= 0.92f
        }
        return floor
    }

    private fun focusBlockHeight(active: Int): Float =
        (focusRows.getOrElse(active) { emptyList() }.size.coerceAtLeast(1)) * focusSize * LINE_HEIGHT

    /**
     * [lineIndex]'s rows centred on [centreX]. [bottomY] is the block's top
     * unless [anchorBottom] (then its bottom) or [centreBlock] (then its
     * middle). Words light in turn at [positionMs]; with no position the whole
     * line is lit, which is the still frame and the neighbours' treatment.
     */
    private fun drawLineRows(
        canvas: Canvas,
        lineIndex: Int,
        rows: List<Row>,
        size: Float,
        centreX: Float,
        bottomY: Float,
        positionMs: Long?,
        alphaScale: Float,
        anchorBottom: Boolean,
        centreBlock: Boolean = false,
        colourOverride: Int? = null,
    ) {
        if (rows.isEmpty()) return
        val lineHeight = size * LINE_HEIGHT
        val blockHeight = rows.size * lineHeight
        var baseline = when {
            anchorBottom -> bottomY - blockHeight + size
            centreBlock -> bottomY - blockHeight / 2f + size
            else -> bottomY + size
        }
        val words = timed.getOrElse(lineIndex) { emptyList() }
        wordPaint.textSize = size
        rows.forEach { row ->
            val startX = centreX - row.width / 2f
            row.words.forEachIndexed { position, wordIndex ->
                val word = words[wordIndex]
                val (colour, alpha, rise) = wordState(word, positionMs, colourOverride)
                wordPaint.color = colour
                wordPaint.alpha = (alpha * alphaScale * 255).roundToInt().coerceIn(0, 255)
                if (rise > 0f) {
                    wordPaint.setShadowLayer(size * 0.14f, 0f, 0f,
                        ColorUtils.setAlphaComponent(wordAccent, 160))
                } else if (onArtwork) {
                    // White words over a sleeve keep a dark edge, so a bright
                    // cover can never swallow them.
                    wordPaint.setShadowLayer(size * 0.055f, 0f, size * 0.022f,
                        0x8C000000.toInt())
                } else {
                    wordPaint.clearShadowLayer()
                }
                canvas.drawText(word.text, startX + row.offsets[position],
                    baseline - rise * size * 0.05f, wordPaint)
            }
            baseline += lineHeight
        }
        wordPaint.clearShadowLayer()
        wordPaint.alpha = 255
    }

    /**
     * A word's colour, alpha and lift at [positionMs]: dim before it is sung,
     * accent and lifted while it is, full ink once it has landed. The alpha
     * eases across the word's own span, so lines appear word by word rather
     * than switching on whole.
     */
    private fun wordState(
        word: TimedWord,
        positionMs: Long?,
        colourOverride: Int?,
    ): Triple<Int, Float, Float> {
        val base = colourOverride ?: wordInk
        if (positionMs == null || (word.startMs == 0L && word.endMs == 0L)) {
            return Triple(base, 1f, 0f)
        }
        return when {
            positionMs < word.startMs -> Triple(base, DIM_ALPHA, 0f)
            positionMs >= word.endMs -> Triple(base, 1f, 0f)
            else -> {
                val span = (word.endMs - word.startMs).coerceAtLeast(1L)
                val through = ((positionMs - word.startMs).toFloat() / span).coerceIn(0f, 1f)
                val eased = through * through * (3f - 2f * through)
                Triple(
                    wordAccent,
                    DIM_ALPHA + (1f - DIM_ALPHA) * eased,
                    sin(through * Math.PI.toFloat()),
                )
            }
        }
    }

    // ── Chrome ───────────────────────────────────────────────────────────────

    private fun drawHeader(canvas: Canvas) {
        val artSize = unit * 0.085f
        val top = height * 0.045f
        drawArtwork(canvas, coverBitmap, request.song.title, margin, top, artSize, circular = false)
        val titleSize = unit * 0.034f
        val artistSize = unit * 0.029f
        val textX = margin + artSize + unit * 0.03f
        val maxWidth = width - textX - margin
        plainPaint.textAlign = Paint.Align.LEFT
        plainPaint.isFakeBoldText = true
        plainPaint.textSize = titleSize
        plainPaint.color = ColorUtils.setAlphaComponent(wordInk, 255)
        canvas.drawText(ellipsised(request.song.title, plainPaint, maxWidth),
            textX, top + titleSize, plainPaint)
        plainPaint.isFakeBoldText = false
        plainPaint.textSize = artistSize
        plainPaint.color = ColorUtils.setAlphaComponent(wordInk, 205)
        canvas.drawText(ellipsised(request.song.artist, plainPaint, maxWidth),
            textX, top + titleSize + artistSize * 1.35f, plainPaint)
    }

    /**
     * The LilyBloom mark at the foot, centred and large enough to read after
     * a social app recompresses the video. Over artwork it sits on a dark
     * pill, so it reads the same on a bright sleeve as on a dark one.
     */
    private fun drawFooter(canvas: Canvas) {
        val textSize = unit * 0.033f
        plainPaint.textSize = textSize
        plainPaint.isFakeBoldText = true
        plainPaint.textAlign = Paint.Align.LEFT
        val label = "LilyBloom Music"
        val textW = plainPaint.measureText(label)
        val logoH = textSize * 1.28f
        val logoW = logoH * 1.5f
        val gap = textSize * 0.42f
        val baseline = height - height * 0.032f
        val left = (width - logoW - gap - textW) / 2f
        if (onArtwork) {
            val padX = textSize * 0.78f
            val padY = textSize * 0.48f
            shapePaint.style = Paint.Style.FILL
            shapePaint.color = 0x8C0B0B12.toInt()
            val pill = RectF(
                left - padX, baseline - logoH - padY + textSize * 0.36f,
                left + logoW + gap + textW + padX, baseline + padY,
            )
            canvas.drawRoundRect(pill, pill.height() / 2f, pill.height() / 2f, shapePaint)
            shapePaint.style = Paint.Style.STROKE
            shapePaint.strokeWidth = (textSize * 0.045f).coerceAtLeast(1f)
            shapePaint.color = 0x40FFFFFF
            canvas.drawRoundRect(pill, pill.height() / 2f, pill.height() / 2f, shapePaint)
            shapePaint.style = Paint.Style.FILL
        }
        val logo = runCatching {
            ResourcesCompat.getDrawable(
                context.resources,
                if (onArtwork || darkTheme) R.drawable.ic_lily_white else R.drawable.ic_lily_black,
                null,
            )
        }.getOrNull()
        logo?.let {
            it.alpha = 255
            it.setBounds(
                left.roundToInt(), (baseline - logoH + textSize * 0.36f).roundToInt(),
                (left + logoW).roundToInt(), (baseline + textSize * 0.36f).roundToInt(),
            )
            it.draw(canvas)
        }
        plainPaint.color = ColorUtils.setAlphaComponent(wordInk, 242)
        if (onArtwork) plainPaint.clearShadowLayer()
        canvas.drawText(label, left + logoW + gap, baseline, plainPaint)
        plainPaint.isFakeBoldText = false
    }

    private fun drawCentredText(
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
        canvas.drawText(ellipsised(text, plainPaint, maxWidth), width / 2f, baseline, plainPaint)
        plainPaint.textAlign = Paint.Align.LEFT
        plainPaint.isFakeBoldText = false
    }

    private fun drawGlassPanel(canvas: Canvas, panel: RectF) {
        val radius = unit * 0.05f
        // Dark-tinted glass in both themes: the sleeve glows through, and
        // the white words on it stay readable over a bright cover.
        shapePaint.style = Paint.Style.FILL
        shapePaint.color = 0x590B0B12.toInt()
        canvas.drawRoundRect(panel, radius, radius, shapePaint)
        shapePaint.style = Paint.Style.STROKE
        shapePaint.strokeWidth = (unit * 0.0022f).coerceAtLeast(1f)
        shapePaint.color = 0x66FFFFFF
        canvas.drawRoundRect(panel, radius, radius, shapePaint)
        shapePaint.style = Paint.Style.FILL
    }

    /** Elapsed and total output milliseconds at [positionMs] on the track clock. */
    private fun progressAt(positionMs: Long?): Pair<Long, Long> {
        val total = segments.sumOf { it.second - it.first }
        if (positionMs == null) return 0L to total
        var elapsed = 0L
        for ((start, end) in segments) {
            when {
                positionMs >= end -> elapsed += end - start
                positionMs > start -> {
                    elapsed += positionMs - start
                    return elapsed to total
                }
                else -> return elapsed to total
            }
        }
        return elapsed to total
    }

    private fun formatTime(ms: Long): String {
        val seconds = (ms / 1000).coerceAtLeast(0)
        return "%d:%02d".format(seconds / 60, seconds % 60)
    }

    // ── Background ───────────────────────────────────────────────────────────

    private fun renderBase(cover: Bitmap?): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        when (options.background) {
            LyricVideoBackground.PLAIN -> {
                canvas.drawColor(if (darkTheme) 0xFF0B0B0D.toInt() else 0xFFF4F4F6.toInt())
                // A whisper of the sleeve's accent at the foot, so plain is
                // still this song's plain rather than a blank sheet.
                shapePaint.shader = LinearGradient(0f, height * 0.55f, 0f, height.toFloat(),
                    intArrayOf(Color.TRANSPARENT, ColorUtils.setAlphaComponent(accent, 38)),
                    null, Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), shapePaint)
                shapePaint.shader = null
            }
            LyricVideoBackground.GRADIENT -> drawGradient(canvas)
            LyricVideoBackground.BLUR -> {
                drawBlurredCover(canvas, cover)
                canvas.drawColor(0x8C000000.toInt())
            }
            LyricVideoBackground.GLASS -> {
                if (cover != null) {
                    drawBlurredCover(canvas, cover)
                    canvas.drawColor(0x73000000)
                } else {
                    drawGradient(canvas)
                }
            }
        }
        return bitmap
    }

    private fun drawGradient(canvas: Canvas) {
        val colours = palette.map { colour ->
            val hsl = FloatArray(3)
            ColorUtils.colorToHSL(colour, hsl)
            hsl[2] = if (darkTheme) hsl[2].coerceIn(0.10f, 0.30f) else hsl[2].coerceIn(0.72f, 0.88f)
            ColorUtils.HSLToColor(hsl)
        }
        shapePaint.shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(),
            intArrayOf(colours[0], colours[2], colours[1]), null, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), shapePaint)
        shapePaint.shader = null
        // Two soft pools of the remaining palette colours, as the player's
        // backdrop does, so the gradient has somewhere for the eye to rest.
        val anchors = listOf(0.18f to 0.14f, 0.86f to 0.82f)
        anchors.forEachIndexed { index, (fx, fy) ->
            val colour = colours[(index + 1) % colours.size]
            shapePaint.shader = RadialGradient(width * fx, height * fy, unit * 0.85f,
                intArrayOf(ColorUtils.setAlphaComponent(colour, 150), Color.TRANSPARENT),
                null, Shader.TileMode.CLAMP)
            canvas.drawCircle(width * fx, height * fy, unit * 0.85f, shapePaint)
        }
        shapePaint.shader = null
    }

    /**
     * The sleeve blurred by being shrunk to a thumbnail and stretched back:
     * the same picture a heavy Gaussian gives, at a fraction of the cost, and
     * rendered once into the base rather than per frame.
     */
    private fun drawBlurredCover(canvas: Canvas, cover: Bitmap?) {
        if (cover == null) {
            drawGradient(canvas)
            return
        }
        val side = min(cover.width, cover.height)
        val crop = Bitmap.createBitmap(cover, (cover.width - side) / 2,
            (cover.height - side) / 2, side, side)
        val tiny = Bitmap.createScaledBitmap(crop, 40, 40, true)
        // Centre-crop the square thumbnail to the frame's shape.
        val scale = maxOf(width / 40f, height / 40f)
        val drawnW = 40f * scale
        val drawnH = 40f * scale
        val dest = RectF((width - drawnW) / 2f, (height - drawnH) / 2f,
            (width + drawnW) / 2f, (height + drawnH) / 2f)
        canvas.drawBitmap(tiny, Rect(0, 0, 40, 40), dest, bitmapPaint)
    }

    private companion object {
        const val LINE_HEIGHT = 1.28f
        const val DIM_ALPHA = 0.44f
    }
}

/**
 * The face for [font] at [weight], with whether bold must be faked because
 * the family has no true cut that heavy (the serif ships two weights, and
 * older systems only know normal and bold).
 */
private fun resolveTypeface(
    context: Context,
    font: LyricVideoFont,
    weight: LyricVideoWeight,
): Pair<Typeface, Boolean> {
    fun bundled(id: Int): Typeface? =
        runCatching { ResourcesCompat.getFont(context, id) }.getOrNull()
    return when (font) {
        LyricVideoFont.APP -> {
            val id = when (weight) {
                LyricVideoWeight.REGULAR -> R.font.sf_pro_display_regular
                LyricVideoWeight.MEDIUM -> R.font.sf_pro_display_medium
                LyricVideoWeight.SEMIBOLD -> R.font.sf_pro_display_semibold
                LyricVideoWeight.BOLD -> R.font.sf_pro_display_bold
                LyricVideoWeight.HEAVY -> R.font.sf_pro_display_heavy
            }
            (bundled(id) ?: Typeface.DEFAULT_BOLD) to false
        }
        LyricVideoFont.SERIF -> when (weight) {
            LyricVideoWeight.REGULAR -> (bundled(R.font.cormorant_garamond_regular)
                ?: Typeface.SERIF) to false
            LyricVideoWeight.MEDIUM -> (bundled(R.font.cormorant_garamond_regular)
                ?: Typeface.SERIF) to true
            LyricVideoWeight.SEMIBOLD, LyricVideoWeight.BOLD ->
                (bundled(R.font.cormorant_garamond_bold) ?: Typeface.SERIF) to false
            LyricVideoWeight.HEAVY -> (bundled(R.font.cormorant_garamond_bold)
                ?: Typeface.SERIF) to true
        }
        LyricVideoFont.SYSTEM -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Typeface.create(Typeface.SANS_SERIF, weight.cssWeight, false) to false
        } else {
            val bold = weight.cssWeight >= 600
            Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL) to
                (weight == LyricVideoWeight.HEAVY)
        }
    }
}

/**
 * A painter ready to draw, sleeve loaded. [cover] may be handed in when the
 * caller already has it (the studio loads it once and repaints on every
 * option change); otherwise it is fetched the way the share card fetches it.
 */
internal suspend fun lyricVideoPainter(
    context: Context,
    request: LyricsShareRequest,
    lines: List<LyricsShareLine>,
    options: LyricVideoOptions,
    darkTheme: Boolean,
    segments: List<Pair<Long, Long>>,
    cover: Bitmap? = null,
    coverLoaded: Boolean = false,
): LyricVideoPainter = withContext(Dispatchers.Default) {
    val sleeve = if (coverLoaded) cover else request.artworkUrl?.let { loadBitmap(context, it) }
    LyricVideoPainter(context, request, lines, options, darkTheme, sleeve, segments)
}
