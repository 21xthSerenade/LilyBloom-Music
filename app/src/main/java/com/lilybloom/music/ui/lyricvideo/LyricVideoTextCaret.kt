package com.lilybloom.music.ui.lyricvideo

import android.graphics.Canvas
import android.graphics.Paint
import androidx.core.graphics.ColorUtils
import com.lilybloom.music.ui.lyricvideo.LyricVideoPainter.CodeAtom

internal fun LyricVideoPainter.drawLineCaret(
    canvas: Canvas,
    caretX: Float,
    caretY: Float,
    positionMs: Float?,
    codeAtoms: List<CodeAtom>?,
    syntax: Boolean,
    colour: Int,
    drawSize: Float,
    codeCaretOverlay: Boolean,
) {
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
}

