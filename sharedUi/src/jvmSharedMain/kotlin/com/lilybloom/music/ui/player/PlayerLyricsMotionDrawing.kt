package com.lilybloom.music.ui.player

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextLayoutResult
import com.lilybloom.music.sharedui.resources.*
import com.lilybloom.music.data.lyrics.CharGrowth
import com.lilybloom.music.data.lyrics.GrowingWord
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricMotionStyle
import com.lilybloom.music.data.lyrics.lyricMotionParticles
import com.lilybloom.music.data.lyrics.sampleLyricMotion
import com.lilybloom.music.data.lyrics.sampleLyricMotionChar
import kotlin.math.abs
import kotlin.math.ceil
import kotlinx.coroutines.flow.first

/** Draws this text clipped to the letters of the words being held. */
internal fun ContentDrawScope.glowGrown(
    layout: TextLayoutResult,
    line: LyricLine,
    positionMs: Long,
    inset: Float,
    peak: Float,
    growth: CharGrowth,
) {
    if (!line.isGrowing(positionMs)) return
    val em = layout.layoutInput.style.fontSize.toPx()
    val length = layout.layoutInput.text.length
    for (word in line.growingWords) {
        if (positionMs < word.startMs || positionMs > word.restsAtMs) continue
        val span = line.wordSpans[word.index]
        val fall = line.wordFall(word.index, positionMs)
        for (char in span.first..minOf(span.last, length - 1)) {
            word.sampleInto(char - span.first, positionMs, growth)
            if (growth.bloom <= 0.01f) continue
            val visualLine = layout.getLineForOffset(char)
            val from = layout.xOn(char, visualLine, inset)
            val to = layout.xOn(char + 1, visualLine, inset)
            if (to <= from) continue
            val dx = growth.shift * em
            val dy = -growth.rise * peak * fall
            val rowTop = layout.getLineTop(visualLine) + inset
            val bottom = layout.getLineBottom(visualLine) + inset
            val overhang = (to - from) * (growth.scale - 1f) / 2f
            clipRect(
                left = from - overhang + dx,
                top = rowTop - peak * GROW_HEADROOM,
                right = to + overhang + dx,
                bottom = bottom,
            ) {
                translate(left = dx, top = dy) {
                    scale(
                        growth.scale,
                        growth.scale,
                        Offset((from + to) / 2f, (rowTop + bottom) / 2f),
                    ) {
                        this@glowGrown.drawContent()
                    }
                }
                drawRect(
                    color = Color.White.copy(alpha = growth.bloom),
                    blendMode = BlendMode.DstIn,
                )
            }
        }
    }
}

/** Redraws this row with the word being sung lifted off the line. */
internal fun ContentDrawScope.riseWith(
    layout: TextLayoutResult,
    line: LyricLine,
    positionMs: Long,
    inset: Float,
    peak: Float,
    growth: CharGrowth,
) {
    if (!line.isLifted(positionMs)) {
        drawContent()
        return
    }
    val em = layout.layoutInput.style.fontSize.toPx()
    for (visualLine in 0 until layout.lineCount) {
        val lineStart = layout.getLineStart(visualLine)
        val lineEnd = layout.getLineEnd(visualLine, visibleEnd = true)
        val top = layout.getLineTop(visualLine) + inset
        val bottom = layout.getLineBottom(visualLine) + inset
        var at = lineStart
        var edge = layout.getLineLeft(visualLine) + inset
        for (index in line.words.indices) {
            val span = line.wordSpans[index]
            val start = maxOf(span.first, lineStart)
            val end = minOf(span.last + 1, lineEnd)
            if (start >= end) continue
            val held = line.growingAt(index)?.takeIf { positionMs in it.startMs..it.restsAtMs }
            val lift = line.wordLift(index, positionMs)
            if (held == null && lift <= 0.01f) continue
            val from = layout.xOn(start, visualLine, inset)
            val to = layout.xOn(end, visualLine, inset)
            if (to <= from) continue
            if (start > at) sliceRisen(edge, top, from, bottom, 0f)
            if (held != null) {
                growEach(
                    layout, held, line, positionMs, visualLine,
                    start, end, top, bottom, inset, peak, em, growth,
                )
            } else {
                sliceRisen(from, top - peak, to, bottom, -lift * peak)
            }
            at = end
            edge = to
        }
        if (at < lineEnd) {
            sliceRisen(edge, top, layout.getLineRight(visualLine) + inset, bottom, 0f)
        }
    }
}

/** Redraws one held word a letter at a time, each at its own swell and height. */
@Suppress("LongParameterList")
private fun ContentDrawScope.growEach(
    layout: TextLayoutResult,
    word: GrowingWord,
    line: LyricLine,
    positionMs: Long,
    visualLine: Int,
    start: Int,
    end: Int,
    top: Float,
    bottom: Float,
    inset: Float,
    peak: Float,
    em: Float,
    growth: CharGrowth,
) {
    val fall = line.wordFall(word.index, positionMs)
    val first = line.wordSpans[word.index].first
    val ceiling = top - peak * GROW_HEADROOM
    val middle = (top + bottom) / 2f
    for (char in start until end) {
        word.sampleInto(char - first, positionMs, growth)
        val from = layout.xOn(char, visualLine, inset)
        val to = layout.xOn(char + 1, visualLine, inset)
        if (to <= from) continue
        val dx = growth.shift * em
        val dy = -growth.rise * peak * fall
        val overhang = (to - from) * (growth.scale - 1f) / 2f
        clipShiftedDown(
            left = from - overhang + dx,
            top = ceiling,
            right = to + overhang + dx,
            bottom = bottom,
            dy = dy,
        ) {
            translate(left = dx) {
                scale(growth.scale, growth.scale, Offset((from + to) / 2f, middle)) {
                    this@growEach.drawContent()
                }
            }
        }
    }
}


/** Redraws this row with every word staged by [style] at [positionMs]: the rise's slicing. */
internal fun ContentDrawScope.motionWith(
    layout: TextLayoutResult,
    line: LyricLine,
    style: LyricMotionStyle,
    positionMs: Long,
    inset: Float,
) {
    val em = layout.layoutInput.style.fontSize.toPx()
    val lineStart = line.words.firstOrNull()?.startMs ?: line.timeMs
    val lineEnd = line.words.lastOrNull()?.endMs ?: line.endMs
    val position = positionMs.toFloat()
    for (visualLine in 0 until layout.lineCount) {
        val lineStartOffset = layout.getLineStart(visualLine)
        val lineEndOffset = layout.getLineEnd(visualLine, visibleEnd = true)
        val top = layout.getLineTop(visualLine) + inset
        val bottom = layout.getLineBottom(visualLine) + inset
        var at = lineStartOffset
        var edge = layout.getLineLeft(visualLine) + inset
        for (index in line.words.indices) {
            val word = line.words[index]
            val span = line.wordSpans[index]
            val start = maxOf(span.first, lineStartOffset)
            val end = minOf(span.last + 1, lineEndOffset)
            if (start >= end) continue
            val sample = sampleLyricMotion(
                style, index, word.startMs, word.endMs,
                lineStart, lineEnd, position,
                wordCharCount = (span.last + 1 - span.first).coerceAtLeast(1),
            )
            val alpha = if (style == LyricMotionStyle.Blur || style.isReveal) {
                1f
            } else {
                sample.alpha
            }
            val splitActive = style == LyricMotionStyle.SplitLetters &&
                positionMs >= word.startMs &&
                positionMs <= word.endMs + 700L
            val resting = !splitActive &&
                abs(sample.dxEm) < 0.001f && abs(sample.dyEm) < 0.001f &&
                abs(sample.scaleX - 1f) < 0.001f &&
                abs(sample.scaleY - 1f) < 0.001f &&
                abs(sample.rotationDeg) < 0.01f && alpha > 0.999f
            if (resting) continue
            val from = layout.xOn(start, visualLine, inset)
            val to = layout.xOn(end, visualLine, inset)
            if (to <= from && !splitActive) continue
            if (start > at) sliceRisen(edge, top, from, bottom, 0f)
            if (splitActive) {
                for (char in start until end) {
                    val charSample = sampleLyricMotionChar(
                        style, index, char - span.first,
                        (span.last + 1 - span.first).coerceAtLeast(1),
                        word.startMs, word.endMs, position,
                    )
                    val charFrom = layout.xOn(char, visualLine, inset)
                    val charTo = layout.xOn(char + 1, visualLine, inset)
                    if (charTo <= charFrom) continue
                    sliceMotion(
                        from = charFrom, to = charTo, top = top, bottom = bottom,
                        em = em,
                        dxEm = charSample.dxEm, dyEm = charSample.dyEm,
                        scaleX = charSample.scaleX, scaleY = charSample.scaleY,
                        rotationDeg = charSample.rotationDeg,
                        alpha = charSample.alpha,
                    )
                }
            } else {
                sliceMotion(
                    from = from, to = to, top = top, bottom = bottom, em = em,
                    dxEm = sample.dxEm, dyEm = sample.dyEm,
                    scaleX = sample.scaleX, scaleY = sample.scaleY,
                    rotationDeg = sample.rotationDeg, alpha = alpha,
                )
            }
            at = end
            edge = to
        }
        if (at < lineEndOffset) {
            sliceRisen(edge, top, layout.getLineRight(visualLine) + inset, bottom, 0f)
        }
    }
}

/** One word's slice, clipped to its room and drawn staged. */
@Suppress("LongParameterList")
private fun ContentDrawScope.sliceMotion(
    from: Float,
    to: Float,
    top: Float,
    bottom: Float,
    em: Float,
    dxEm: Float,
    dyEm: Float,
    scaleX: Float,
    scaleY: Float,
    rotationDeg: Float,
    alpha: Float,
) {
    if (to <= from) return
    val expandX = if (abs(scaleX - 1f) > 0.02f || abs(rotationDeg) > 0.5f ||
        abs(dxEm) > 0.01f
    ) {
        em * 0.20f
    } else {
        0f
    }
    val left = from - expandX
    val right = to + expandX
    val ceiling = top - em * 0.42f
    val floorY = bottom + em * 0.24f
    val pivot = Offset((from + to) / 2f, (top + bottom) / 2f)
    clipRect(left = left, top = ceiling, right = right, bottom = floorY) {
        translate(left = dxEm * em, top = dyEm * em) {
            rotate(rotationDeg, pivot) {
                scale(scaleX, scaleY, pivot) {
                    if (alpha > 0.999f) {
                        this@sliceMotion.drawContent()
                    } else {
                        val paint = Paint()
                        paint.alpha = alpha.coerceIn(0f, 1f)
                        val canvas = drawContext.canvas
                        canvas.saveLayer(
                            Rect(left, ceiling, right, floorY), paint,
                        )
                        try {
                            this@sliceMotion.drawContent()
                        } finally {
                            canvas.restore()
                        }
                    }
                }
            }
        }
    }
}

/** What the staged words cannot carry themselves. */
internal fun ContentDrawScope.motionOverlay(
    layout: TextLayoutResult,
    line: LyricLine,
    style: LyricMotionStyle,
    positionMs: Long,
    inset: Float,
    ink: Color,
) {
    val em = layout.layoutInput.style.fontSize.toPx()
    val position = positionMs.toFloat()
    val activeIndex = line.words.indexOfLast { positionMs >= it.startMs }
        .takeIf { it >= 0 && positionMs < line.words[it].endMs }
    val activeBounds: Rect? = activeIndex?.let { index ->
        val span = line.wordSpans[index]
        val visualLine = layout.getLineForOffset(
            span.first.coerceIn(0, (line.text.length - 1).coerceAtLeast(0)),
        )
        val from = layout.xOn(span.first, visualLine, inset)
        val to = layout.xOn(
            (span.last + 1).coerceAtMost(layout.getLineEnd(visualLine, visibleEnd = true)),
            visualLine, inset,
        )
        Rect(
            minOf(from, to),
            layout.getLineTop(visualLine) + inset,
            maxOf(from, to),
            layout.getLineBottom(visualLine) + inset,
        )
    }
    if (style == LyricMotionStyle.Glitch && activeIndex != null &&
        activeBounds != null
    ) {
        val word = line.words[activeIndex]
        val sample = sampleLyricMotion(
            style, activeIndex, word.startMs, word.endMs,
            line.words.first().startMs, line.words.last().endMs, position,
            wordCharCount = word.text.length,
        )
        val split = em * 0.055f * sample.glitch
        drawRect(
            color = Color(0xFFFF3B5C).copy(alpha = 0.34f * sample.glitch),
            topLeft = Offset(activeBounds.left - split, activeBounds.top + em * 0.08f),
            size = androidx.compose.ui.geometry.Size(
                activeBounds.width, activeBounds.height - em * 0.16f,
            ),
        )
        drawRect(
            color = Color(0xFF2DD4FF).copy(alpha = 0.34f * sample.glitch),
            topLeft = Offset(activeBounds.left + split, activeBounds.top + em * 0.08f),
            size = androidx.compose.ui.geometry.Size(
                activeBounds.width, activeBounds.height - em * 0.16f,
            ),
        )
    }
    drawContent()
    if (activeIndex != null && activeBounds != null) {
        val word = line.words[activeIndex]
        when (style) {
            LyricMotionStyle.Underline -> {
                val sample = sampleLyricMotion(
                    style, activeIndex, word.startMs, word.endMs,
                    line.words.first().startMs, line.words.last().endMs, position,
                    wordCharCount = word.text.length,
                )
                if (sample.underline > 0.001f) {
                    val ruleH = (em * 0.055f).coerceAtLeast(2f)
                    drawRect(
                        color = ink.copy(alpha = 0.92f),
                        topLeft = Offset(
                            activeBounds.left,
                            activeBounds.bottom + em * 0.06f,
                        ),
                        size = androidx.compose.ui.geometry.Size(
                            activeBounds.width * sample.underline, ruleH,
                        ),
                    )
                }
            }
            LyricMotionStyle.Particles -> {
                val centre = Offset(
                    activeBounds.center.x,
                    activeBounds.top + em * 0.30f,
                )
                val seed = (line.timeMs / 1000L).toInt() + activeIndex * 131
                val ageMs = position - word.startMs
                for (particle in lyricMotionParticles(seed, ageMs)) {
                    drawCircle(
                        color = Color(particle.colorArgb)
                            .copy(alpha = particle.alpha),
                        radius = (particle.radiusEm * em).coerceAtLeast(1f),
                        center = Offset(
                            centre.x + particle.dxEm * em,
                            centre.y + particle.dyEm * em,
                        ),
                    )
                }
            }
            else -> Unit
        }
    }
    if (style.isReveal && line.text.isNotEmpty()) {
        val revealed = ceil(line.revealedChars(positionMs))
            .coerceIn(0f, line.text.length.toFloat())
        val offset = revealed.toInt()
            .coerceIn(0, (line.text.length - 1).coerceAtLeast(0))
        val visualLine = layout.getLineForOffset(offset)
        val x = horizontalAt(layout, revealed, visualLine, line.sweepSpans) + inset
        val top = layout.getLineTop(visualLine) + inset
        val blink = (positionMs / 530L) % 2L == 0L
        drawRect(
            color = if (style == LyricMotionStyle.CodeEditor) {
                Color(0xFF6EE7B7)
            } else {
                ink
            }.copy(alpha = if (blink) 0.95f else 0.25f),
            topLeft = Offset(x + em * 0.03f, top + em * 0.10f),
            size = androidx.compose.ui.geometry.Size(
                (em * 0.065f).coerceAtLeast(2f), em * 0.92f,
            ),
        )
    }
}
