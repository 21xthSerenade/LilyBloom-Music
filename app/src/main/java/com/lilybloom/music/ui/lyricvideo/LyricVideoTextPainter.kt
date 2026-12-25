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
import com.lilybloom.music.ui.lyricvideo.LyricVideoPainter.CodeAtom
import com.lilybloom.music.ui.lyricvideo.LyricVideoPainter.Row
import com.lilybloom.music.ui.lyricvideo.LyricVideoPainter.Companion.LINE_HEIGHT
import com.lilybloom.music.ui.lyricvideo.LyricVideoPainter.Companion.DIM_ALPHA
import com.lilybloom.music.ui.lyricvideo.LyricVideoPainter.Companion.SPOTLIGHT_DIM_ALPHA


internal fun LyricVideoPainter.wrap(
    lineIndex: Int,
    size: Float,
    maxWidth: Float,
    mono: Boolean = false,
    /** Words other than the lyric's own: the generated code line. */
    wordsOverride: List<TimedWord>? = null,
    /** Whether a space stands before each word, for generated code whose brackets close. */
    spaceBefore: List<Boolean>? = null,
    /** The indent wrapped continuation rows start at, code only. */
    continuationIndent: Float = 0f,
    /** Token spacing multiplier; code breathes wider than prose. */
    spaceScale: Float = 1f,
): List<Row> {
    val maxWidth = maxWidth * 0.96f
    val words = wordsOverride ?: timed.getOrElse(lineIndex) { emptyList() }
    if (words.isEmpty()) return emptyList()
    if (mono) wordPaint.typeface = Typeface.MONOSPACE
    wordPaint.textSize = size
    val space = (wordPaint.measureText("x x") -
        wordPaint.measureText("xx")).coerceAtLeast(size * 0.18f) *
        spaceScale
    val rows = mutableListOf<Row>()
    var current = mutableListOf<Int>()
    var offsets = mutableListOf<Float>()
    var widths = mutableListOf<Float>()
    var x = 0f
    words.forEachIndexed { index, word ->
        val w = wordPaint.measureText(word.text)
        val spaced = spaceBefore?.getOrNull(index) ?: true
        var gapBefore = if (current.isEmpty() || !spaced) 0f else space
        if (current.isNotEmpty() && spaced && x + gapBefore + w > maxWidth) {
            rows += Row(current, offsets, widths, x)
            current = mutableListOf()
            offsets = mutableListOf()
            widths = mutableListOf()
            x = continuationIndent
            gapBefore = 0f
        }
        current += index
        offsets += x + gapBefore
        widths += w
        x += gapBefore + w
    }
    if (current.isNotEmpty()) rows += Row(current, offsets, widths, x)
    if (mono) wordPaint.typeface = face
    return rows
}

/** The largest size at or under [start] where every line wraps inside [width] in at most. */
internal fun LyricVideoPainter.fittedSize(
    start: Float,
    maxRows: Int,
    fitWindowLines: Int = 0,
    width: Float = contentWidth,
    maxBlockHeight: Float = Float.MAX_VALUE,
    mono: Boolean = false,
): Float {
    var size = start
    val floor = start * 0.16f
    while (size > floor) {
        val rowsPerLine = lines.indices.map { wrap(it, size, width, mono) }
        val fits = rowsPerLine.all { rows ->
            rows.size <= maxRows &&
                rows.all { it.width <= width * 0.96f } &&
                rows.size * size * LINE_HEIGHT <= maxBlockHeight
        }
        val heightFits = fitWindowLines <= 0 || run {
            val rows = rowsPerLine.map { it.size }
            val tallest = (0..(rows.size - fitWindowLines).coerceAtLeast(0)).maxOf { from ->
                rows.subList(from, min(rows.size, from + fitWindowLines)).sum()
            }
            tallest * size * LINE_HEIGHT +
                (fitWindowLines - 1).coerceAtLeast(0) * size * 0.85f <= height * 0.66f
        }
        if (fits && heightFits) return size
        size *= 0.92f
    }
    return floor
}

internal fun LyricVideoPainter.focusBlockHeight(active: Int): Float =
    (focusRows.getOrElse(active) { emptyList() }.size.coerceAtLeast(1)) * focusSize * LINE_HEIGHT

/** [lineIndex]'s rows centred on [centreX]. */
internal fun LyricVideoPainter.drawLineRows(
    canvas: Canvas,
    lineIndex: Int,
    rows: List<Row>,
    size: Float,
    centreX: Float,
    bottomY: Float,
    positionMs: Float?,
    alphaScale: Float,
    anchorBottom: Boolean,
    centreBlock: Boolean = false,
    colourOverride: Int? = null,
    leftX: Float? = null,
    /** The motion style for this line, or null for the options' shared choice. */
    motionOverride: LyricMotionStyle? = null,
    /** Set in monospace with syntax colours, the code editor's type. */
    mono: Boolean = false,
    /** Typed styles reveal this line whole whatever the clock says. */
    forceReveal: Boolean = false,
    /** The generated code line's atoms, parallel to its rows' indices. */
    codeAtoms: List<CodeAtom>? = null,
    /** A soft blur over the whole line, the code editor's depth of field for its neighbouring. */
    codeBlurRadius: Float = 0f,
    /** Whether this draw owns the caret: the sung code line does. */
    codeCaretOverlay: Boolean = true,
) {
    if (codeAtoms != null && codeCaretOverlay) {
        codeCaretX = Float.NaN
        codeCaretRowIndex = -1
    }
    if (rows.isEmpty()) return
    val motion = motionOverride ?: options.motionStyle
    val syntax = mono || motion == LyricMotionStyle.CodeEditor
    val lineHeight = size * LINE_HEIGHT
    val blockHeight = rows.size * lineHeight
    var baseline = when {
        anchorBottom -> bottomY - blockHeight + size
        centreBlock -> bottomY - blockHeight / 2f + size
        else -> bottomY + size
    }
    val words = if (codeAtoms != null) {
        codeWords.getOrElse(lineIndex) { emptyList() }
    } else {
        timed.getOrElse(lineIndex) { emptyList() }
    }
    val rowScale = if (options.motionStyle == LyricMotionStyle.CodeEditor &&
        codeAtoms == null
    ) {
        0.82f
    } else {
        1f
    }
    val drawSize = if (syntax && !mono) size * 0.82f else size
    if (syntax) wordPaint.typeface = Typeface.MONOSPACE
    wordPaint.textSize = drawSize
    val strength = effectIntensity.coerceIn(0f, 2f)
    val colour = colourOverride ?: wordInk
    val colourIsLight = ColorUtils.calculateLuminance(colour) > 0.4
    val dim = if (options.effect == LyricVideoEffect.SPOTLIGHT) {
        SPOTLIGHT_DIM_ALPHA
    } else {
        DIM_ALPHA
    }
    var lyricStart: Long? = null
    var lyricEnd: Long? = null
    codeAtoms?.forEach { atom ->
        if (atom.lyricWordIndex >= 0) {
            if (lyricStart == null) lyricStart = atom.word.startMs
            lyricEnd = atom.word.endMs
        }
    }
    val lineStart = lyricStart ?: words.firstOrNull()?.startMs ?: 0L
    val lineEnd = lyricEnd ?: words.lastOrNull()?.endMs ?: 0L
    val lineSung = positionMs != null && lineEnd > lineStart &&
        positionMs >= lineStart && positionMs < lineEnd
    val codeStart = codeAtoms?.minOfOrNull { it.word.startMs }
    val motionFloor = minOf(lineStart - 1_000L, codeStart ?: lineStart)
    val motionPosition = when {
        positionMs == null || forceReveal -> lineEnd.toFloat()
        else -> positionMs.coerceIn(
            motionFloor.toFloat(), (lineEnd + 1_000L).toFloat(),
        )
    }
    var shadowMode = -1
    fun restingShadow() {
        if (shadowMode == 0) return
        shadowMode = 0
        if (syntax) {
            wordPaint.clearShadowLayer()
            return
        }
        if (previewLite) {
            wordPaint.clearShadowLayer()
            return
        }
        wordPaint.setShadowLayer(
            size * 0.025f, 0f, size * 0.012f,
            if (colourIsLight) 0x40000000 else 0x33FFFFFF,
        )
    }
    var currentSyntaxColour: Int? = null
    fun drawWord(
        text: String,
        x: Float,
        y: Float,
        wordAlpha: Int,
        inkColour: Int = colour,
    ) {
        if (syntax) {
            currentSyntaxColour?.let { syntaxColour ->
                wordPaint.color = syntaxColour
                wordPaint.alpha = wordAlpha
                canvas.drawText(text, x, y, wordPaint)
                return
            }
            val tokens = rustTokens(text)
            if (tokens.isEmpty()) {
                wordPaint.color = inkColour
                wordPaint.alpha = wordAlpha
                canvas.drawText(text, x, y, wordPaint)
                return
            }
            for (token in tokens) {
                wordPaint.color = rustTokenColor(token.kind)
                wordPaint.alpha = wordAlpha
                canvas.drawText(
                    text.substring(token.start, token.end),
                    x + measureCached(wordPaint, text.substring(0, token.start)),
                    y, wordPaint,
                )
            }
            return
        }
        wordPaint.color = inkColour
        wordPaint.alpha = wordAlpha
        canvas.drawText(text, x, y, wordPaint)
    }
    var caretX = Float.NaN
    var caretY = 0f
    rows.forEachIndexed { rowIndex, row ->
        val startX = leftX ?: (centreX - row.width * rowScale / 2f)
        row.words.forEachIndexed { position, wordIndex ->
            val word = words[wordIndex]
            val atom = codeAtoms?.getOrNull(wordIndex)
            val scaffold = atom != null && atom.lyricWordIndex < 0
            var alpha = 1f
            var rise = 0f
            if (!scaffold && positionMs != null &&
                !(word.startMs == 0L && word.endMs == 0L)
            ) {
                when {
                    positionMs < word.startMs -> alpha = dim
                    positionMs >= word.endMs -> alpha =
                        if (options.effect == LyricVideoEffect.SPOTLIGHT) 0.62f else 1f
                    else -> {
                        val span = (word.endMs - word.startMs).coerceAtLeast(1L)
                        val through = ((positionMs - word.startMs) / span)
                            .coerceIn(0f, 1f)
                        val easedThrough = ((positionMs - word.startMs) /
                            span.coerceIn(150L, 250L)).coerceIn(0f, 1f)
                        val eased = easedThrough * easedThrough *
                            (3f - 2f * easedThrough)
                        alpha = dim + (1f - dim) * eased
                        rise = when (options.effect) {
                            LyricVideoEffect.GLOW -> sin(through * Math.PI.toFloat())
                            LyricVideoEffect.RISE -> -(1f - eased) * 2.2f
                            else -> 0f
                        }
                    }
                }
            }
            if (codeAtoms != null && motion.isReveal) alpha = 1f
            val x = startX + row.offsets[position] * rowScale
            val wordWidth = row.widths[position] * rowScale
            var y = baseline - rise * size * 0.05f * strength
            if (!scaffold && options.effect == LyricVideoEffect.WAVE && lineSung) {
                y += sin(positionMs!! / 170f + wordIndex * 0.85f) *
                    size * 0.055f * strength
            }
            val singing = positionMs != null && word.endMs > word.startMs &&
                positionMs >= word.startMs && positionMs < word.endMs
            val through = if (singing) {
                ((positionMs!! - word.startMs) /
                    (word.endMs - word.startMs).coerceAtLeast(1L)).coerceIn(0f, 1f)
            } else {
                0f
            }
            val motionWordIndex = atom?.lyricWordIndex?.takeIf { it >= 0 }
                ?: wordIndex
            val sample = if (scaffold &&
                (!motion.isReveal || forceReveal || positionMs == null)
            ) {
                LyricMotionSample()
            } else {
                sampleLyricMotion(
                    motion, motionWordIndex, word.startMs, word.endMs,
                    lineStart, lineEnd, motionPosition, strength,
                    wordCharCount = word.text.length,
                )
            }
            currentSyntaxColour = atom?.let {
                if (!scaffold && sample.colorArgb != null) {
                    sample.colorArgb
                } else {
                    codeTokenColor(options.codeLanguage, it.segment.kind)
                }
            }
            val reveal = if (forceReveal || positionMs == null) {
                1f
            } else {
                sample.reveal
            }
            if (motion.isReveal && reveal <= 0f) {
                return@forEachIndexed
            }
            if ((motion.isReveal || codeAtoms != null) &&
                codeCaretOverlay && !forceReveal && positionMs != null
            ) {
                when {
                    singing -> {
                        val chars = (floor(through * word.text.length).toInt() + 1)
                            .coerceAtMost(word.text.length)
                        caretX = x + wordWidth *
                            (chars / word.text.length.coerceAtLeast(1))
                        caretY = y
                        codeCaretRowIndex = rowIndex
                    }
                    positionMs >= word.endMs &&
                        (words.getOrNull(wordIndex + 1)?.startMs
                            ?: Long.MAX_VALUE) > positionMs &&
                        positionMs < lineEnd + 600L -> {
                        caretX = x + wordWidth
                        caretY = y
                        codeCaretRowIndex = rowIndex
                    }
                }
            }
            wordPaint.isFakeBoldText = fakeBold || singing
            when {
                !scaffold && singing && options.effect == LyricVideoEffect.GLOW -> {
                    shadowMode = 1
                    wordPaint.setShadowLayer(size * 0.16f * strength, 0f, 0f,
                        ColorUtils.setAlphaComponent(
                            colour,
                            (175f * strength).roundToInt().coerceIn(0, 255),
                        ))
                }
                !scaffold && singing && options.effect == LyricVideoEffect.SHIMMER -> {
                    shadowMode = 2
                    val sheen = 0.5f + 0.5f * sin(positionMs!! / 90f + wordIndex)
                    wordPaint.setShadowLayer(
                        size * (0.08f + 0.09f * sheen) * strength, 0f, 0f,
                        ColorUtils.setAlphaComponent(
                            colour,
                            ((110f + 90f * sheen) * strength).roundToInt()
                                .coerceIn(0, 255),
                        ),
                    )
                }
                else -> restingShadow()
            }
            val motionAlpha = if (motion == LyricMotionStyle.Blur) {
                sample.alpha
            } else {
                alpha * sample.alpha
            }
            val wordAlpha = (motionAlpha * alphaScale * 255).roundToInt()
                .coerceIn(0, 255)
            val inkColour = sample.colorArgb ?: colour
            // The blur style's unsung tail, blurred in the paint
            // itself; the radius is capped, because a mask filter
            // over a whole line at export size is the one motion
            // cost that is not a handful of multiplies.
            wordPaint.maskFilter = when {
                sample.blurEm > 0.001f -> blurFilterFor(
                    (drawSize * sample.blurEm).coerceIn(
                        1f,
                        drawSize * if (previewLite) 0.07f else 0.12f,
                    ),
                )
                codeBlurRadius > 0.001f -> blurFilterFor(
                    codeBlurRadius.coerceIn(1f, drawSize * 0.16f),
                )
                else -> null
            }
            canvas.save()
            val pivotX = x + wordWidth / 2f
            val pivotY = y - drawSize * 0.35f
            canvas.translate(sample.dxEm * drawSize, sample.dyEm * drawSize)
            if (sample.rotationDeg != 0f) {
                canvas.rotate(sample.rotationDeg, pivotX, pivotY)
            }
            if (sample.scaleX != 1f || sample.scaleY != 1f) {
                canvas.scale(sample.scaleX, sample.scaleY, pivotX, pivotY)
            }
            if (motion.isReveal && reveal < 1f) {
                val chars = floor(reveal * word.text.length)
                val shown = chars / word.text.length.coerceAtLeast(1)
                canvas.clipRect(
                    x - drawSize * 0.04f, y - drawSize * 1.15f,
                    x + wordWidth * shown, y + drawSize * 0.35f,
                )
            }
            if (!scaffold && sample.glitch > 0.001f && singing) {
                val split = drawSize * 0.055f * sample.glitch
                val ghostAlpha = (wordAlpha * 0.55f).roundToInt()
                    .coerceIn(0, 255)
                wordPaint.color = 0xFFFF3B5C.toInt()
                wordPaint.alpha = ghostAlpha
                canvas.drawText(word.text, x - split, y, wordPaint)
                wordPaint.color = 0xFF2DD4FF.toInt()
                canvas.drawText(word.text, x + split, y, wordPaint)
            }
            when {
                !scaffold && motion == LyricMotionStyle.SplitLetters && singing -> {
                    var charX = x
                    word.text.forEachIndexed { charIndex, char ->
                        val piece = char.toString()
                        val charWidth = measureCached(wordPaint, piece)
                        val charSample = sampleLyricMotionChar(
                            motion, wordIndex, charIndex,
                            word.text.length.coerceAtLeast(1),
                            word.startMs, word.endMs,
                            motionPosition, strength,
                        )
                        canvas.save()
                        canvas.translate(
                            charSample.dxEm * drawSize,
                            charSample.dyEm * drawSize,
                        )
                        canvas.scale(
                            charSample.scaleX, charSample.scaleY,
                            charX + charWidth / 2f, pivotY,
                        )
                        drawWord(
                            piece, charX, y,
                            (wordAlpha * charSample.alpha).roundToInt()
                                .coerceIn(0, 255),
                            inkColour,
                        )
                        canvas.restore()
                        charX += charWidth
                    }
                }
                !scaffold && options.effect == LyricVideoEffect.KARAOKE && singing -> {
                    drawWord(
                        word.text, x, y,
                        (DIM_ALPHA * alphaScale * 255).roundToInt()
                            .coerceIn(0, 255),
                        inkColour,
                    )
                    canvas.save()
                    val sweepAge = ((positionMs!! - word.startMs) / 200f)
                        .coerceIn(0f, 1f)
                    val sweep = (sweepAge * (0.5f + 0.5f * strength))
                        .coerceIn(0f, 1f)
                    canvas.clipRect(
                        x - size * 0.04f, y - size * 1.15f,
                        x + wordWidth * sweep, y + size * 0.35f,
                    )
                    drawWord(
                        word.text, x, y,
                        (alphaScale * (0.6f + 0.4f * strength)
                            .coerceAtMost(1f) * 255).roundToInt()
                            .coerceIn(0, 255),
                        inkColour,
                    )
                    canvas.restore()
                }
                !scaffold && options.effect == LyricVideoEffect.PULSE && singing -> {
                    val swell = 1f + 0.16f * strength *
                        sin(through * Math.PI.toFloat())
                    canvas.save()
                    canvas.scale(swell, swell, x + wordWidth / 2f, y - size * 0.35f)
                    drawWord(word.text, x, y, wordAlpha, inkColour)
                    canvas.restore()
                }
                !scaffold && options.effect == LyricVideoEffect.HIGHLIGHT && singing -> {
                    val padX = size * 0.10f * strength.coerceAtLeast(0.4f)
                    shapePaint.style = Paint.Style.FILL
                    shapePaint.color = ColorUtils.setAlphaComponent(
                        colour,
                        (88f * strength).roundToInt().coerceIn(0, 200),
                    )
                    scratchRect2.set(
                        x - padX, y - size * 0.92f,
                        x + wordWidth + padX, y + size * 0.30f,
                    )
                    canvas.drawRoundRect(
                        scratchRect2, size * 0.20f, size * 0.20f, shapePaint,
                    )
                    drawWord(word.text, x, y, wordAlpha, inkColour)
                }
                !scaffold && options.effect == LyricVideoEffect.UNDERLINE && singing -> {
                    drawWord(word.text, x, y, wordAlpha, inkColour)
                    val ruleH = (size * 0.055f * strength).coerceAtLeast(2f)
                    shapePaint.style = Paint.Style.FILL
                    shapePaint.color = ColorUtils.setAlphaComponent(
                        colour,
                        (alphaScale * 255).roundToInt().coerceIn(0, 255),
                    )
                    scratchRect2.set(
                        x, y + size * 0.16f,
                        x + wordWidth * through, y + size * 0.16f + ruleH,
                    )
                    canvas.drawRoundRect(
                        scratchRect2, ruleH / 2f, ruleH / 2f, shapePaint,
                    )
                }
                else -> drawWord(word.text, x, y, wordAlpha, inkColour)
            }
            if (!scaffold && sample.underline > 0.001f && singing) {
                val ruleH = (drawSize * 0.055f * strength).coerceAtLeast(2f)
                shapePaint.style = Paint.Style.FILL
                shapePaint.color = ColorUtils.setAlphaComponent(
                    inkColour,
                    (alphaScale * 255).roundToInt().coerceIn(0, 255),
                )
                scratchRect2.set(
                    x, y + drawSize * 0.16f,
                    x + wordWidth * sample.underline,
                    y + drawSize * 0.16f + ruleH,
                )
                canvas.drawRoundRect(
                    scratchRect2, ruleH / 2f, ruleH / 2f, shapePaint,
                )
            }
            if (!scaffold && motion == LyricMotionStyle.Particles && singing) {
                // Capped, deterministic sparks off the sung word:
                // the same field in the preview, the export and a
                // seek back to this moment.
                val seed = (lineStart / 1000L).toInt() + wordIndex * 131
                shapePaint.style = Paint.Style.FILL
                for (particle in lyricMotionParticles(seed, motionPosition - word.startMs, count = if (previewLite) 6 else 18)) {
                    shapePaint.color = ColorUtils.setAlphaComponent(
                        particle.colorArgb,
                        (particle.alpha * alphaScale * 255).roundToInt()
                            .coerceIn(0, 255),
                    )
                    canvas.drawCircle(
                        pivotX + particle.dxEm * drawSize,
                        y - drawSize * 0.65f + particle.dyEm * drawSize,
                        (particle.radiusEm * drawSize).coerceAtLeast(1.5f),
                        shapePaint,
                    )
                }
            }
            canvas.restore()
            wordPaint.maskFilter = null
        }
        baseline += lineHeight
    }
    if (codeAtoms != null && codeCaretOverlay) {
        codeCaretX = caretX
        codeCaretY = caretY
        if (caretX.isNaN()) codeCaretRowIndex = -1
    }
    if (!caretX.isNaN() && positionMs != null) {
        val blink = (positionMs / 530f).toLong() % 2L == 0L
        shapePaint.style = Paint.Style.FILL
        shapePaint.color = ColorUtils.setAlphaComponent(
            when {
                codeAtoms != null -> codeTokenColor(
                    options.codeLanguage, CodeTokenKind.FUNCTION,
                )
                syntax -> 0xFF6EE7B7.toInt()
                else -> colour
            },
            if (codeAtoms != null) {
                if (blink) 205 else 46
            } else {
                if (blink) 242 else 64
            },
        )
        val caretWidth = if (codeAtoms != null) {
            drawSize * 0.58f
        } else {
            (drawSize * 0.065f).coerceAtLeast(2f)
        }
        scratchRect2.set(
            caretX + drawSize * 0.03f, caretY - drawSize * 0.92f,
            caretX + drawSize * 0.03f + caretWidth,
            caretY + drawSize * 0.12f,
        )
        canvas.drawRect(scratchRect2, shapePaint)
    }
    wordPaint.clearShadowLayer()
    wordPaint.maskFilter = null
    wordPaint.alpha = 255
    wordPaint.isFakeBoldText = fakeBold
    if (syntax) wordPaint.typeface = face
}
