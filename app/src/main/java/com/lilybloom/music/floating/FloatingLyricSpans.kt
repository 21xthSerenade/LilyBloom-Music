package com.lilybloom.music.floating

import android.graphics.BlurMaskFilter
import android.text.Spannable
import android.text.style.BackgroundColorSpan
import android.text.style.MaskFilterSpan
import android.text.style.RelativeSizeSpan
import android.text.style.TypefaceSpan
import android.text.style.UnderlineSpan
import android.text.style.ForegroundColorSpan
import androidx.core.graphics.ColorUtils
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricMotionStyle
import com.lilybloom.music.data.lyrics.lyricMotionWordColor
import com.lilybloom.music.data.lyrics.rustTokenColor
import com.lilybloom.music.data.lyrics.rustTokens
import com.lilybloom.music.data.lyrics.sampleLyricMotion
import com.lilybloom.music.data.lyrics.sampleLyricMotionChar
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import com.lilybloom.music.floating.FloatingLyricsEngine.FloatingPalette
import com.lilybloom.music.floating.FloatingLyricsEngine.BaselineShiftSpan
import com.lilybloom.music.floating.FloatingLyricsEngine.ShadowSpan
import com.lilybloom.music.floating.FloatingLyricsEngine.Companion.SpannedFlag

/** The shared motion style as spans on the sung row. */
internal fun FloatingLyricsEngine.applyMotionSpans(
    spannable: Spannable,
    line: LyricLine,
    revealed: Float,
    palette: FloatingPalette,
    style: LyricMotionStyle,
    positionMs: Long,
    textSizePx: Float,
) {
    val textLength = line.text.length
    if (textLength == 0) return
    fun span(what: Any, start: Int, end: Int) {
        val from = start.coerceIn(0, textLength)
        val to = end.coerceIn(from, textLength)
        if (to > from) spannable.setSpan(what, from, to, SpannedFlag)
    }
    val typed = ceil(revealed.coerceIn(0f, textLength.toFloat())).toInt()
    when (style) {
        LyricMotionStyle.Typewriter, LyricMotionStyle.CodeEditor -> {
            if (style == LyricMotionStyle.CodeEditor) {
                span(TypefaceSpan("monospace"), 0, textLength)
                for (token in rustTokens(line.text)) {
                    val colour = rustTokenColor(token.kind)
                    span(
                        ForegroundColorSpan(colour),
                        token.start, minOf(token.end, typed),
                    )
                    span(
                        ForegroundColorSpan(
                            ColorUtils.setAlphaComponent(colour, 0)
                        ),
                        maxOf(token.start, typed), token.end,
                    )
                }
                span(
                    ForegroundColorSpan(
                        ColorUtils.setAlphaComponent(palette.onBackground, 0)
                    ),
                    typed, textLength,
                )
            } else {
                span(ForegroundColorSpan(palette.onBackground), 0, typed)
                span(
                    ForegroundColorSpan(
                        ColorUtils.setAlphaComponent(palette.onBackground, 0)
                    ),
                    typed, textLength,
                )
            }
            if (positionMs < line.endMs + 600L &&
                (positionMs / 530L) % 2L == 0L
            ) {
                val caret = typed.coerceAtMost(textLength - 1)
                span(
                    BackgroundColorSpan(0xFF8FE3C0.toInt()),
                    caret, caret + 1,
                )
                if (typed < textLength) {
                    span(
                        ForegroundColorSpan(0xFF0D1117.toInt()),
                        caret, caret + 1,
                    )
                }
            }
            return
        }
        LyricMotionStyle.WordColor -> {
            var char = 0
            for ((index, word) in line.words.withIndex()) {
                val start = line.text.indexOf(word.text, char)
                    .takeIf { it >= 0 } ?: char
                val end = start + word.text.length
                val sungWord = positionMs >= word.startMs
                span(
                    ForegroundColorSpan(
                        ColorUtils.setAlphaComponent(
                            lyricMotionWordColor(index),
                            if (sungWord) 255 else 120,
                        )
                    ),
                    start, end,
                )
                char = end
            }
            return
        }
        else -> applyKaraokeSpans(spannable, textLength, revealed, palette)
    }
    if (style == LyricMotionStyle.KaraokeSweep) return
    var char = 0
    for ((index, word) in line.words.withIndex()) {
        val start = line.text.indexOf(word.text, char)
            .takeIf { it >= 0 } ?: char
        val end = (start + word.text.length).coerceAtMost(textLength)
        char = end
        if (end <= start) continue
        val sample = sampleLyricMotion(
            style, index, word.startMs, word.endMs,
            line.timeMs, line.endMs, positionMs.toFloat(),
            wordCharCount = word.text.length,
        )
        val singing = positionMs in word.startMs until word.endMs
        when (style) {
            LyricMotionStyle.Blur -> {
                if (sample.blurEm > 0.01f) {
                    span(
                        MaskFilterSpan(
                            BlurMaskFilter(
                                (sample.blurEm * textSizePx)
                                    .coerceIn(1f, textSizePx * 0.35f),
                                BlurMaskFilter.Blur.NORMAL,
                            )
                        ),
                        start, end,
                    )
                }
            }
            LyricMotionStyle.Zoom, LyricMotionStyle.WordScale,
            LyricMotionStyle.Flip -> {
                val size = abs(sample.scaleY).coerceIn(0.55f, 1.16f)
                if (abs(size - 1f) > 0.01f) {
                    span(RelativeSizeSpan(size), start, end)
                }
                if (sample.alpha < 0.98f) {
                    span(
                        ForegroundColorSpan(
                            ColorUtils.setAlphaComponent(
                                palette.onBackground,
                                (sample.alpha * 255).roundToInt(),
                            )
                        ),
                        start, end,
                    )
                }
                val shift = (sample.dyEm * textSizePx).roundToInt()
                if (shift != 0) span(BaselineShiftSpan(shift), start, end)
            }
            LyricMotionStyle.SplitLetters, LyricMotionStyle.Wave -> {
                if (singing || style == LyricMotionStyle.Wave) {
                    for (offset in 0 until word.text.length) {
                        val charSample = sampleLyricMotionChar(
                            style, index, offset, word.text.length,
                            word.startMs, word.endMs,
                            positionMs.toFloat(),
                        )
                        val shift = (charSample.dyEm * textSizePx)
                            .roundToInt()
                        if (shift != 0) {
                            span(
                                BaselineShiftSpan(shift),
                                start + offset, start + offset + 1,
                            )
                        }
                    }
                }
            }
            LyricMotionStyle.Rotate -> {
                val slope = sample.rotationDeg / 10f
                for (offset in 0 until word.text.length) {
                    val centred = offset - (word.text.length - 1) / 2f
                    val shift = (centred * slope * textSizePx * 0.08f)
                        .roundToInt()
                    if (shift != 0) {
                        span(
                            BaselineShiftSpan(shift),
                            start + offset, start + offset + 1,
                        )
                    }
                }
            }
            LyricMotionStyle.Glitch -> {
                val shift = (sample.dyEm * textSizePx).roundToInt()
                if (shift != 0) span(BaselineShiftSpan(shift), start, end)
                if (sample.glitch > 0.02f) {
                    span(
                        ShadowSpan(
                            textSizePx * 0.10f * sample.glitch,
                            0xFFFF3B5C.toInt(),
                        ),
                        start, end,
                    )
                }
            }
            LyricMotionStyle.Particles -> {
                if (singing) {
                    span(
                        ShadowSpan(
                            textSizePx * 0.16f,
                            lyricMotionWordColor(index),
                        ),
                        start, end,
                    )
                }
                val shift = (sample.dyEm * textSizePx).roundToInt()
                if (shift != 0) span(BaselineShiftSpan(shift), start, end)
            }
            LyricMotionStyle.Underline -> {
                if (singing && sample.underline > 0f) {
                    val upto = start + (word.text.length *
                        sample.underline).roundToInt()
                    span(UnderlineSpan(), start, upto.coerceAtLeast(start + 1))
                }
            }
            else -> {
                val shift = (sample.dyEm * textSizePx).roundToInt()
                if (shift != 0) span(BaselineShiftSpan(shift), start, end)
                if (sample.alpha < 0.98f) {
                    span(
                        ForegroundColorSpan(
                            ColorUtils.setAlphaComponent(
                                palette.onBackground,
                                (sample.alpha * 255).roundToInt(),
                            )
                        ),
                        start, end,
                    )
                }
            }
        }
    }
}

/** The sweep's three spans, ambient's shape in this card's ink. */
internal fun FloatingLyricsEngine.applyKaraokeSpans(
    spannable: Spannable,
    textLength: Int,
    revealed: Float,
    palette: FloatingPalette,
) {
    val sung = revealed.coerceIn(0f, textLength.toFloat())
    val whole = sung.toInt()
    spannable.setSpan(
        ForegroundColorSpan(
            ColorUtils.setAlphaComponent(palette.onBackground, 107),
        ),
        0,
        textLength,
        SpannedFlag,
    )
    if (whole > 0) {
        spannable.setSpan(
            ForegroundColorSpan(palette.onBackground),
            0,
            whole,
            SpannedFlag,
        )
    }
    val partial = sung - whole
    if (partial > 0f && whole < textLength) {
        val alpha = (107 + (255 - 107) * partial).roundToInt()
        spannable.setSpan(
            ForegroundColorSpan(
                ColorUtils.setAlphaComponent(palette.onBackground, alpha),
            ),
            whole,
            whole + 1,
            SpannedFlag,
        )
    }
}
