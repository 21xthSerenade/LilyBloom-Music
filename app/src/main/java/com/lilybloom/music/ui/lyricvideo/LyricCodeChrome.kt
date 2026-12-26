package com.lilybloom.music.ui.lyricvideo

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.core.graphics.ColorUtils
import kotlin.math.min
import kotlin.math.roundToInt
import com.lilybloom.music.ui.lyricvideo.LyricVideoPainter.Layer
import com.lilybloom.music.ui.lyricvideo.LyricVideoPainter.Companion.LINE_HEIGHT

/** The upright header over the staged screen: sleeve, title, artist. */
internal fun LyricVideoPainter.drawCodeHeaderPill(canvas: Canvas, positionMs: Float?) {
    val pill = codePillRect
    val layer = codeHeaderLayer ?: Bitmap.createBitmap(
        pill.width().roundToInt().coerceAtLeast(1),
        (pill.height() + unit * 0.012f).roundToInt().coerceAtLeast(1),
        Bitmap.Config.ARGB_8888,
    ).also { bitmap ->
        val layerCanvas = Canvas(bitmap)
        layerCanvas.translate(-pill.left, -pill.top)
        drawCodeHeaderPillStill(layerCanvas)
        codeHeaderLayer = bitmap
    }
    canvas.drawBitmap(layer, pill.left, pill.top, bitmapPaint)
    plainPaint.setShadowLayer(
        unit * 0.006f, 0f, unit * 0.002f, 0x99000000.toInt(),
    )
    drawCardProgress(
        canvas, codeProgressX, codeProgressY, codeProgressWidth,
        positionMs, 0.75f, Layer.DYNAMIC, ink = Color.WHITE,
    )
    plainPaint.clearShadowLayer()
}

/** The header without its progress: rounded sleeve and words, no card. */
internal fun LyricVideoPainter.drawCodeHeaderPillStill(canvas: Canvas) {
    val pill = codePillRect
    drawCoverArtwork(
        canvas,
        pill.left + codePillPad,
        pill.top + (pill.height() - codePillArt) / 2f,
        codePillArt,
    )
    plainPaint.typeface = face
    plainPaint.textAlign = Paint.Align.LEFT
    plainPaint.setShadowLayer(
        unit * 0.006f, 0f, unit * 0.002f, 0x99000000.toInt(),
    )
    plainPaint.isFakeBoldText = true
    plainPaint.textSize = codePillTitleSize
    plainPaint.color = Color.WHITE
    canvas.drawText(
        ellipsisedCached(request.song.title, plainPaint, codeProgressWidth),
        codePillTextX, pill.top + codePillPad + codePillTitleSize,
        plainPaint,
    )
    plainPaint.isFakeBoldText = false
    plainPaint.textSize = codePillArtistSize
    plainPaint.color = ColorUtils.setAlphaComponent(Color.WHITE, 205)
    canvas.drawText(
        ellipsisedCached(request.song.artist, plainPaint, codeProgressWidth),
        codePillTextX,
        pill.top + codePillPad + codePillTitleSize +
            codePillArtistSize * 1.35f,
        plainPaint,
    )
    plainPaint.clearShadowLayer()
    val barH = (unit * 0.009f * 0.75f).coerceAtLeast(3f)
    shapePaint.style = Paint.Style.FILL
    shapePaint.color = ColorUtils.setAlphaComponent(Color.WHITE, 77)
    scratchRect.set(
        codeProgressX, codeProgressY,
        codeProgressX + codeProgressWidth, codeProgressY + barH,
    )
    canvas.drawRoundRect(scratchRect, barH / 2f, barH / 2f, shapePaint)
}

/** The editor's status bar at the frame's foot. */
internal fun LyricVideoPainter.drawCodeStatusBar(canvas: Canvas) {
    val language = options.codeLanguage
    shapePaint.style = Paint.Style.FILL
    shapePaint.color = 0x8C11161D.toInt()
    canvas.drawRect(
        -width * 2f, height - codeStatusH,
        width * 3f, height.toFloat(), shapePaint,
    )
    shapePaint.color = 0xFF21262D.toInt()
    val ruleH = (unit * 0.0018f).coerceAtLeast(1.5f)
    canvas.drawRect(
        -width * 2f, height - codeStatusH - ruleH,
        width * 3f, height - codeStatusH, shapePaint,
    )
    plainPaint.typeface = Typeface.MONOSPACE
    plainPaint.isFakeBoldText = false
    plainPaint.textAlign = Paint.Align.LEFT
    shapePaint.color = ColorUtils.setAlphaComponent(
        codeTokenColor(language, CodeTokenKind.FUNCTION), 210,
    )
    canvas.drawRect(
        0f, height - codeStatusH,
        (unit * 0.010f).coerceAtLeast(3f),
        height.toFloat(), shapePaint,
    )
    plainPaint.textSize = unit * 0.023f
    plainPaint.color = 0xFF8B949E.toInt()
    val statusBaseline = height - codeStatusH / 2f + unit * 0.008f
    canvas.drawText(language.label, codePad, statusBaseline, plainPaint)
    val branchX = codePad +
        plainPaint.measureText(language.label) + unit * 0.034f
    plainPaint.color = 0xFF697098.toInt()
    canvas.drawText("main*", branchX, statusBaseline, plainPaint)
    plainPaint.textAlign = Paint.Align.RIGHT
    plainPaint.color = 0xFF8B949E.toInt()
    canvas.drawText("UTF-8", width - codePad, statusBaseline, plainPaint)
    plainPaint.textAlign = Paint.Align.LEFT
    plainPaint.typeface = face
    shapePaint.style = Paint.Style.FILL
}

/** The caret's line and column in the status bar, as editors report it. */
internal fun LyricVideoPainter.drawCodeStatusPosition(
    canvas: Canvas,
    active: Int,
    positionMs: Float?,
) {
    var column = 1 + codeIndentLevel(options.codeLanguage, active) * 4
    for (atom in codeAtoms.getOrElse(active) { emptyList() }) {
        val word = atom.word
        val typed = when {
            positionMs == null || positionMs >= word.endMs -> 1f
            positionMs <= word.startMs -> 0f
            else -> ((positionMs - word.startMs) /
                (word.endMs - word.startMs).coerceAtLeast(1L))
                .coerceIn(0f, 1f)
        }
        if (typed <= 0f) break
        if (atom.segment.spaceBefore && column > 1) column += 1
        column += maxOf(
            1,
            (atom.segment.text.length * typed).roundToInt(),
        ).coerceAtMost(atom.segment.text.length)
        if (typed < 1f) break
    }
    plainPaint.typeface = Typeface.MONOSPACE
    plainPaint.textSize = unit * 0.023f
    plainPaint.isFakeBoldText = false
    plainPaint.textAlign = Paint.Align.RIGHT
    plainPaint.color = 0xFF8B949E.toInt()
    canvas.drawText(
        ("Ln " + (codeRowNumbers.getOrElse(active) { emptyList() }
            .getOrElse(codeLyricRowIndex.getOrElse(active) { 0 }) { active + 1 }) +
            ", Col $column"),
        width - codePad - unit * 0.088f,
        height - codeStatusH / 2f + unit * 0.008f,
        plainPaint,
    )
    plainPaint.textAlign = Paint.Align.LEFT
    plainPaint.typeface = face
}

/** The editor's red wavy underline under the sung line's lyric string. */
internal fun LyricVideoPainter.drawCodeWavyUnderline(canvas: Canvas, active: Int, activeTop: Float) {
    val rows = codeRows.getOrElse(active) { emptyList() }
    val atoms = codeAtoms.getOrElse(active) { emptyList() }
    if (rows.isEmpty() || atoms.isEmpty()) return
    val leftX = codeLineLeftX(active)
    val lineHeight = codeSize * LINE_HEIGHT
    shapePaint.style = Paint.Style.STROKE
    shapePaint.strokeWidth = (codeSize * 0.05f).coerceAtLeast(1.5f)
    shapePaint.strokeCap = Paint.Cap.ROUND
    shapePaint.color = ColorUtils.setAlphaComponent(0xFFE5534B.toInt(), 225)
    rows.forEachIndexed { rowIndex, row ->
        if (codeCaretRowIndex >= 0 && rowIndex > codeCaretRowIndex) {
            return@forEachIndexed
        }
        var startX = Float.NaN
        var endX = Float.NaN
        row.words.forEachIndexed { position, wordIndex ->
            val atom = atoms.getOrNull(wordIndex) ?: return@forEachIndexed
            if (atom.lyricWordIndex < 0) return@forEachIndexed
            val x = leftX + row.offsets[position]
            if (startX.isNaN()) startX = x
            endX = x + row.widths[position]
        }
        if (startX.isNaN()) return@forEachIndexed
        if (rowIndex == codeCaretRowIndex && !codeCaretX.isNaN()) {
            endX = min(endX, codeCaretX)
        }
        if (endX - startX < codeSize * 0.3f) return@forEachIndexed
        val baseline = activeTop + codeSize + rowIndex * lineHeight
        val waveY = baseline + codeSize * 0.20f
        val amplitude = codeSize * 0.045f
        val halfWave = codeSize * 0.17f
        scratchPath.reset()
        scratchPath.moveTo(startX, waveY)
        var x = startX
        var up = true
        while (x < endX) {
            val nextX = min(endX, x + halfWave)
            scratchPath.lineTo(nextX, waveY + if (up) -amplitude else amplitude)
            x = nextX
            up = !up
        }
        canvas.drawPath(scratchPath, shapePaint)
    }
    shapePaint.strokeCap = Paint.Cap.BUTT
    shapePaint.style = Paint.Style.FILL
}

/** The autocomplete popup hanging from the caret. */
internal fun LyricVideoPainter.drawCodeAutocomplete(
    canvas: Canvas,
    active: Int,
    positionMs: Float?,
) {
    if (positionMs == null || codeCaretX.isNaN()) return
    val next = codeAtoms.getOrElse(active) { emptyList() }
        .firstOrNull { it.lyricWordIndex >= 0 && it.word.startMs > positionMs }
        ?: return
    val suggestion = next.segment.text.trim('"')
    if (suggestion.isBlank()) return
    val panel = codePanelRect
    plainPaint.typeface = Typeface.MONOSPACE
    plainPaint.isFakeBoldText = false
    plainPaint.textAlign = Paint.Align.LEFT
    val kind = "lyric"
    plainPaint.textSize = codeSize * 0.68f
    val kindW = measureCached(plainPaint, kind)
    plainPaint.textSize = codeSize * 0.80f
    val maxSuggestionW = (panel.width() - codePad * 2 - kindW -
        codeSize * 1.7f).coerceAtLeast(codeSize)
    val shown = ellipsisedCached(suggestion, plainPaint, maxSuggestionW)
    val popupW = measureCached(plainPaint, shown) + kindW + codeSize * 1.7f
    val popupH = codeSize * 1.6f
    val x = (codeCaretX + codeSize * 0.35f).coerceIn(
        panel.left + codePad,
        maxOf(panel.left + codePad, panel.right - codePad - popupW),
    )
    var y = codeCaretY + codeSize * 0.5f
    if (y + popupH > codeAreaBottom) y = codeCaretY - codeSize * 2.3f
    y = y.coerceAtLeast(codeAreaTop + codeSize * 0.1f)
    val radius = codeSize * 0.18f
    shapePaint.style = Paint.Style.FILL
    shapePaint.color = 0x66000000
    scratchRect.set(x, y + codeSize * 0.08f, x + popupW, y + popupH + codeSize * 0.08f)
    canvas.drawRoundRect(scratchRect, radius, radius, shapePaint)
    shapePaint.color = 0xF21C2128.toInt()
    scratchRect.set(x, y, x + popupW, y + popupH)
    canvas.drawRoundRect(scratchRect, radius, radius, shapePaint)
    shapePaint.style = Paint.Style.STROKE
    shapePaint.strokeWidth = (unit * 0.002f).coerceAtLeast(1f)
    shapePaint.color = 0xFF30363D.toInt()
    canvas.drawRoundRect(scratchRect, radius, radius, shapePaint)
    shapePaint.style = Paint.Style.FILL
    shapePaint.color = codeTokenColor(
        options.codeLanguage, CodeTokenKind.STRING,
    )
    canvas.drawRect(
        x, y + radius * 0.6f,
        x + (codeSize * 0.09f).coerceAtLeast(2f), y + popupH - radius * 0.6f,
        shapePaint,
    )
    plainPaint.textSize = codeSize * 0.80f
    plainPaint.color = codeTokenColor(
        options.codeLanguage, CodeTokenKind.STRING,
    )
    canvas.drawText(
        shown, x + codeSize * 0.45f,
        y + popupH / 2f + codeSize * 0.28f, plainPaint,
    )
    plainPaint.textSize = codeSize * 0.68f
    plainPaint.textAlign = Paint.Align.RIGHT
    plainPaint.color = 0xFF697098.toInt()
    canvas.drawText(
        kind, x + popupW - codeSize * 0.35f,
        y + popupH / 2f + codeSize * 0.24f, plainPaint,
    )
    plainPaint.textAlign = Paint.Align.LEFT
    plainPaint.typeface = face
}
