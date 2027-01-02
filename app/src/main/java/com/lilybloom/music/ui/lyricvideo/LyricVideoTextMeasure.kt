package com.lilybloom.music.ui.lyricvideo

import android.graphics.Typeface
import kotlin.math.floor
import kotlin.math.min
import com.lilybloom.music.ui.lyricvideo.LyricVideoPainter.Row
import com.lilybloom.music.ui.lyricvideo.LyricVideoPainter.Companion.LINE_HEIGHT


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
