package com.lilybloom.music.ui.player

import android.graphics.Color
import android.graphics.Paint
import com.lilybloom.music.ui.replay.Fonts

internal class Row internal constructor(
    val text: String,
    val paint: Paint,
    val height: Float,
    val gapBefore: Float,
    /** Drawn centred rather than off the left edge — the gap marker. */
    val centered: Boolean = false,
    val isGap: Boolean = false,
    /** Which of the request's lines this row belongs to. */
    val line: Int = -1,
    /** Where the row starts in its line's text (or in its sub-line's, for [isSub]). */
    val start: Int = 0,
    /** The translation or romanization under the line, rather than the line itself. */
    val isSub: Boolean = false,
    /** Right-to-left text, which lights whole rather than sweeping. */
    val rtl: Boolean = false,
)

/** The rows at one size, with everything needed to place them. */
internal class Plan(val rows: List<Row>, val ascent: Float, val width: Float = CARD_CONTENT_W) {
    /** Distance from the top of the first line to the bottom of the last. */
    val content: Float
        get() = ascent + rows.fold(0f) { total, row -> total + row.gapBefore + row.height }
}

/** The largest size on [FIT_LADDER] whose rows still fit in [room]. */
internal fun fittestPlan(
    type: Fonts,
    lines: List<LyricsShareLine>,
    room: Float,
    width: Float = CARD_CONTENT_W,
    ladder: FloatArray = FIT_LADDER,
): Plan {
    for (size in ladder) {
        val plan = planAt(type, lines, size, width)
        if (plan.content <= room) return plan
    }
    return planAt(type, lines, ladder.last(), width)
}

/** The rows at one [size], set in the face the lyrics panel draws with. */
internal fun planAt(type: Fonts, lines: List<LyricsShareLine>, size: Float, width: Float): Plan {
    val primary = type.heading(size, Color.WHITE).apply { letterSpacing = TRACKING }
    val subSize = (size * SUB_RATIO).coerceAtLeast(SUB_FLOOR)
    val secondary = type.heading(subSize, SUB_COLOR).apply { letterSpacing = SUB_TRACKING }

    fun paintFor(base: Paint, text: String, rtl: Boolean): Paint =
        if ((rtl || text.hasComplexScript()) && base.letterSpacing != 0f) {
            Paint(base).apply { letterSpacing = 0f }
        } else {
            base
        }

    val cardIsRtl = lines.any { !it.isGap && isRtl(it.text) }
    val rows = mutableListOf<Row>()
    lines.forEachIndexed { index, line ->
        if (line.isGap) {
            val marker = type.body(size * 0.65f, 0x66FFFFFF.toInt())
            val markerHeight = marker.descent() - marker.ascent()
            val gapRtl = lines.getOrNull(index - 1)?.text?.let(::isRtl)
                ?: lines.getOrNull(index + 1)?.text?.let(::isRtl)
                ?: cardIsRtl
            rows += Row("(...)", marker, markerHeight, 0f, isGap = true, line = index, rtl = gapRtl)
            return@forEachIndexed
        }
        var firstOfLine = true
        fun add(text: String, paint: Paint, height: Float, start: Int, isSub: Boolean, rtl: Boolean) {
            val gap = when {
                rows.isEmpty() -> 0f
                firstOfLine && index > 0 -> size * 0.55f
                else -> 0f
            }
            rows += Row(text, paint, height, gap, line = index, start = start, isSub = isSub, rtl = rtl)
            firstOfLine = false
        }
        val lineRtl = isRtl(line.text)
        fun rows(source: String, paint: Paint, height: Float, isSub: Boolean) {
            val rtl = isRtl(source)
            val effectivePaint = paintFor(paint, source, rtl)
            var cursor = 0
            wrap(source, effectivePaint, width).forEach { piece ->
                val at = source.indexOf(piece, cursor).takeIf { it >= 0 } ?: cursor
                cursor = at + piece.length
                add(piece, effectivePaint, height, at, isSub, rtl)
            }
        }
        val lead = if (lineRtl || line.text.hasComplexScript()) size * 1.30f else size * LEAD
        rows(line.text, primary, lead, isSub = false)
        val sub = line.subText
        if (!sub.isNullOrBlank() && sub != line.text) {
            val subLead = if (isRtl(sub) || sub.hasComplexScript()) subSize * 1.30f else subSize * SUB_LEAD
            rows(sub, secondary, subLead, isSub = true)
        }
    }
    return Plan(rows, -primary.ascent(), width)
}

/** Greedy wrap at [width], breaking wherever the line has to. */
internal fun wrap(text: String, paint: Paint, width: Float): List<String> {
    val source = text.trim()
    if (source.isEmpty()) return listOf("")

    val out = mutableListOf<String>()
    var rest = source
    while (rest.isNotEmpty()) {
        val fit = paint.breakText(rest, true, width, null)
        if (fit <= 0) {
            out += rest
            break
        }
        val space = rest.lastIndexOf(' ', fit - 1)
        val take = if (space > 0 && fit < rest.length) space else fit
        if (take <= 0) {
            out += rest
            break
        }
        out += rest.substring(0, take).trimEnd()
        rest = rest.substring(take).trimStart()
    }
    return out.filter { it.isNotEmpty() }.ifEmpty { listOf("") }
}


/** 9:16 — a ceiling on the height, not the height itself. */
internal const val MAX_CARD_H = 1920f

internal const val CARD_MARGIN = 72f
internal const val CARD_CONTENT_W = CARD_W - CARD_MARGIN * 2

internal const val LOGO_GAP = 20f
internal const val BRAND = "LilyBloom Music"

/** Baseline of the mark at the top right, and just under it where the gap starts. */
internal const val HEADER_BASELINE = 132f
internal const val HEADER_BOTTOM = 170f

/** Air kept between the fixed furniture and the passage, both ends alike. */
internal const val GAP_ABOVE_BODY = 20f
internal const val GAP_BELOW_BODY = 20f

/** The sleeve square in the footer, and the air kept under it. */
internal const val FOOTER_THUMB = 160f
internal const val FOOTER_PAD = 96f

/** Smallest the translation line is allowed to get before it stops being legible. */
internal const val SUB_FLOOR = 24f

/** The words not yet sung: the panel's UNSUNG_ALPHA. */
internal const val UNSUNG_ALPHA = 0.45f

/** Lines further from the one being sung: the panel's LINE_FALLOFF_ALPHA_PHONE. */
internal val LINE_FALLOFF = floatArrayOf(1f, 0.70f, 0.52f, 0.40f, 0.32f)

/** How long a line change takes to hand over: crossfade window in milliseconds. */
internal const val LINE_CROSSFADE_MS = 450f

/** Quintic polynomial with zero 1st and 2nd derivatives at endpoints for zero jerk. */
internal fun smootherstep(t: Float): Float {
    val p = t.coerceIn(0f, 1f)
    return p * p * p * (p * (p * 6f - 15f) + 10f)
}

/** Smoothly interpolate LINE_FALLOFF by distance from the active line cursor without slope. */
internal fun falloffAt(distance: Float): Float {
    val d = distance.coerceIn(0f, LINE_FALLOFF.lastIndex.toFloat())
    val i0 = d.toInt()
    val i1 = minOf(i0 + 1, LINE_FALLOFF.lastIndex)
    val frac = d - i0
    val smoothFrac = frac * frac * (3f - 2f * frac)
    return LINE_FALLOFF[i0] + (LINE_FALLOFF[i1] - LINE_FALLOFF[i0]) * smoothFrac
}

/** The sweep's soft leading edge: WIPE_FEATHER, 30dp. */
internal const val FEATHER_RATIO = 30f / 34f

/** A sung word's lift: WORD_RISE, 2dp. */
internal const val RISE_RATIO = 2f / 34f

/** Room above a row for a lifted, swelling letter: GROW_HEADROOM rises and the swell. */
internal const val HEADROOM_RATIO = 0.45f

/** Whether a character belongs to a complex or joined Indic / Southeast Asian / Middle. */
internal fun Char.isComplexScript(): Boolean =
    this in '֐'..'᯿' || this in '\u1CD0'..'\u1CFF' || this in '\uA8E0'..'\uA8FF' || this in '\u200C'..'\u200D' ||
    this.code in 0x0600..0x06FF || this.code in 0x0750..0x077F ||
    this.code in 0x08A0..0x08FF || this.code in 0xFB50..0xFDFF ||
    this.code in 0xFE70..0xFEFF

internal fun String.hasComplexScript(): Boolean =
    any { it.isComplexScript() }

internal fun wordRangesOf(text: String): List<IntRange> {
    val ranges = mutableListOf<IntRange>()
    var start = -1
    for (i in text.indices) {
        if (!text[i].isWhitespace()) {
            if (start < 0) start = i
        } else {
            if (start >= 0) {
                ranges += start until i
                start = -1
            }
        }
    }
    if (start >= 0) ranges += start until text.length
    return ranges
}

/** The bloom behind a held letter: GLOW_RADIUS, 6dp. */
internal const val GLOW_RATIO = 6f / 34f


/** Small visual correction so the omission marker sits below the line above. */
internal const val GAP_MARKER_OFFSET = 0.18f

/** A dot's diameter, and the air between dots, against the lyric's own size. */
internal const val DOT_TO_TYPE = 0.38f
internal const val DOT_GAP_TO_TYPE = 0.16f

/** How many dots a break fills, and how bright a dot rests before its turn. */
internal const val GAP_DOTS = 3
internal const val GAP_DOT_REST = 0.25f

/** The sizes tried, largest first. */
internal val FIT_LADDER = floatArrayOf(96f, 88f, 80f, 72f, 64f, 56f, 50f, 44f, 38f, 32f)

/** The card in the middle of the story: about 70% of the frame's width. */
internal const val STORY_PANEL_W = 760f

/** Tallest it grows, clear of a story app's header and reply bar. */
internal const val STORY_PANEL_MAX_H = 1280f
internal const val STORY_PAD = 52f
internal const val STORY_RADIUS = 44f
internal const val STORY_THUMB = 128f
/** Air above and below the sleeve inside the song's band. */
internal const val STORY_BAND_PAD = 40f

/** Smaller than the card's: the story is a quote in a frame, not a poster of it. */
internal val STORY_LADDER = floatArrayOf(60f, 56f, 52f, 48f, 44f, 40f, 36f, 32f)

/** Tracking of the panel's headline: -0.7sp against its 34sp. */
internal const val TRACKING = -0.7f / 34f

/** The same -0.7sp, against the 20sp it sets the line underneath in. */
internal const val SUB_TRACKING = -0.7f / 20f

/** Line advance: 41sp over 34sp for the words, 25sp over 20sp for the sub. */
internal const val LEAD = 41f / 34f
internal const val SUB_LEAD = 25f / 20f

/** The sub-line against the words above it, and the white it is drawn in. */
internal const val SUB_RATIO = 20f / 34f
internal val SUB_COLOR = 0xD9FFFFFF.toInt()
