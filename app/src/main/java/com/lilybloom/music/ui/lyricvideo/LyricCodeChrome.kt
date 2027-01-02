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

/** The ghost hint's face: the editor's monospace, slanted. */
private val codeGhostTypeface: Typeface by lazy {
    Typeface.create(Typeface.MONOSPACE, Typeface.ITALIC)
}

/**
 * The editor's error squiggle: a red wavy underline under the active
 * line's flagged word (see [codeSquiggleWordIndex]), drawn once that
 * word starts typing and clipped to the caret while it types.
 */
internal fun LyricVideoPainter.drawCodeSquiggle(
    canvas: Canvas,
    active: Int,
    activeTop: Float,
    positionMs: Float?,
) {
    if (!CODE_SQUIGGLE_ENABLED) return
    val rows = codeRows.getOrElse(active) { emptyList() }
    val atoms = codeAtoms.getOrElse(active) { emptyList() }
    if (rows.isEmpty() || atoms.isEmpty()) return
    val lyricAtomIndices = atoms.indices.filter {
        atoms[it].lyricWordIndex >= 0
    }
    val flagged = codeSquiggleWordIndex(
        lyricAtomIndices.map { atoms[it].segment.text },
    )
    if (flagged < 0) return
    val atomIndex = lyricAtomIndices[flagged]
    val atom = atoms[atomIndex]
    if (positionMs != null && positionMs < atom.word.startMs) return
    var rowIndex = -1
    var position = -1
    rows.forEachIndexed { index, row ->
        val at = row.words.indexOf(atomIndex)
        if (at >= 0) {
            rowIndex = index
            position = at
        }
    }
    if (rowIndex < 0) return
    val row = rows[rowIndex]
    val text = atom.segment.text
    val charWidth = if (text.isEmpty()) {
        0f
    } else {
        row.widths[position] / text.length
    }
    // The squiggle sits under the word itself, not the string quotes
    // or connectors the generated syntax wraps it in.
    val leading = text.takeWhile { !it.isLetterOrDigit() }.length
    val trailing = text.takeLastWhile { !it.isLetterOrDigit() }.length
    val startX = codeLineLeftX(active) + row.offsets[position] +
        leading * charWidth
    var endX = codeLineLeftX(active) + row.offsets[position] +
        row.widths[position] - trailing * charWidth
    if (rowIndex == codeCaretRowIndex && !codeCaretX.isNaN()) {
        endX = min(endX, codeCaretX)
    }
    if (endX - startX < codeSize * 0.3f) return
    val baseline = activeTop + codeSize +
        rowIndex * codeSize * LINE_HEIGHT
    val waveY = baseline + codeSize * 0.20f
    val amplitude = codeSize * 0.045f
    val halfWave = codeSize * 0.17f
    shapePaint.style = Paint.Style.STROKE
    shapePaint.strokeWidth = (codeSize * 0.05f).coerceAtLeast(1.5f)
    shapePaint.strokeCap = Paint.Cap.ROUND
    shapePaint.color = ColorUtils.setAlphaComponent(
        0xFFE5534B.toInt(), CODE_SQUIGGLE_ALPHA,
    )
    scratchPath.reset()
    scratchPath.moveTo(startX, waveY)
    var x = startX
    var up = true
    while (x < endX) {
        val nextX = min(endX, x + halfWave)
        scratchPath.quadTo(
            (x + nextX) / 2f,
            waveY + if (up) -amplitude * 2f else amplitude * 2f,
            nextX, waveY,
        )
        x = nextX
        up = !up
    }
    canvas.drawPath(scratchPath, shapePaint)
    shapePaint.strokeCap = Paint.Cap.BUTT
    shapePaint.style = Paint.Style.FILL
}

/**
 * The ghost hint after the active lyric line: once the line is fully
 * typed, a faint italic comment suggesting the next line's first
 * word, the way an editor completes inline. It never shows while
 * the line is still typing, and it gives up when the typed line
 * already fills the panel.
 */
internal fun LyricVideoPainter.drawCodeGhostHint(
    canvas: Canvas,
    active: Int,
    activeTop: Float,
    positionMs: Float?,
) {
    if (!CODE_GHOST_HINT_ENABLED) return
    val rows = codeRows.getOrElse(active) { emptyList() }
    val atoms = codeAtoms.getOrElse(active) { emptyList() }
    val lyricAtoms = atoms.filter { it.lyricWordIndex >= 0 }
    if (rows.isEmpty() || lyricAtoms.isEmpty()) return
    val fade = codeGhostHintAlpha(
        positionMs, lyricAtoms.maxOf { it.word.endMs },
    )
    if (fade <= 0f) return
    val lyricRowIndex = codeLyricRowIndex.getOrElse(active) { 0 }
    val row = rows.getOrNull(lyricRowIndex) ?: return
    var x = codeLineLeftX(active) + row.width + codeSize * 0.55f
    if (lyricRowIndex == codeCaretRowIndex && !codeCaretX.isNaN()) {
        // Clear of the block caret standing at the line's end.
        x = maxOf(x, codeCaretX + codeSize * 0.75f)
    }
    val available = codePanelRect.right - codePad - x
    if (available < codeSize * 2.2f) return
    val text = codeGhostHintText(
        options.codeLanguage,
        timed.getOrNull(active + 1)?.firstOrNull()?.text,
    )
    plainPaint.typeface = codeGhostTypeface
    plainPaint.isFakeBoldText = false
    plainPaint.textAlign = Paint.Align.LEFT
    plainPaint.textSize = codeSize
    val shown = ellipsisedCached(text, plainPaint, available)
    if (shown.isNotBlank()) {
        plainPaint.color = ColorUtils.setAlphaComponent(
            0xFF8B949E.toInt(),
            (CODE_GHOST_HINT_MAX_ALPHA * fade).roundToInt(),
        )
        val baseline = activeTop + codeSize +
            lyricRowIndex * codeSize * LINE_HEIGHT
        canvas.drawText(shown, x, baseline, plainPaint)
    }
    plainPaint.alpha = 255
    plainPaint.typeface = face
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
