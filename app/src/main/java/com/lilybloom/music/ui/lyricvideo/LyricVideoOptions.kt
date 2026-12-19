package com.lilybloom.music.ui.lyricvideo

import com.lilybloom.music.ui.player.LyricsShareLine

/**
 * The choices a lyric video is made from, gathered in one value so the sheet,
 * the preview painter and the exporter cannot disagree about what was picked.
 *
 * This feature sits beside the animated lyrics share rather than inside it:
 * the share card is one fixed composition, while a lyric video is a small
 * studio (style, ratio, background, type, quality) over the same picked lines
 * and the same song segment. Nothing here gates rendering by device or plan;
 * every option is offered to everyone, and the exporter simply does the work.
 */

/** How the words are staged in the frame. */
internal enum class LyricVideoStyle {
    /** One line large in the middle, its neighbours small and dim around it. */
    FOCUS,

    /** Every picked line on screen, the sung one lit word by word. */
    LYRICS,

    /** A player card (sleeve, title, progress) with the words beneath it. */
    PLAYER_CARD,

    /**
     * One song as a single player card filling the frame, the way a pressed
     * control bar opens: large sleeve, title, the words scrolling inside the
     * card, progress and transport glyphs, all on one dark scrim.
     */
    CARD,
}

/** The frame's shape, as width to height. */
internal enum class LyricVideoRatio(val widthParts: Int, val heightParts: Int, val label: String) {
    SQUARE(1, 1, "1:1"),
    PORTRAIT(4, 5, "4:5"),
    STORY(9, 16, "9:16"),
    WIDE(16, 9, "16:9"),
}

/** What the words sit on. */
internal enum class LyricVideoBackground {
    /** Frosted panel over the sleeve's colours. */
    GLASS,

    /** One flat colour, following the app's light or dark theme. */
    PLAIN,

    /** The sleeve itself, blurred hard and dimmed for legibility. */
    BLUR,

    /** The sleeve's palette as a soft gradient. */
    GRADIENT,
}

/** The face the words are set in. All three ship with the app or the system. */
internal enum class LyricVideoFont {
    /** The app's own display face. */
    APP,

    /** The bundled serif, for a quieter card. */
    SERIF,

    /** Whatever sans the device ships. */
    SYSTEM,
}

/** How heavy the words are set. */
internal enum class LyricVideoWeight(val cssWeight: Int) {
    REGULAR(400),
    MEDIUM(500),
    SEMIBOLD(600),
    BOLD(700),
    HEAVY(800),
}

/** Output size, named by its short side the way story tools name it. */
internal enum class LyricVideoQuality(val shortSide: Int, val label: String, val bitrate: Int) {
    P720(720, "720p", 6_000_000),
    P1080(1080, "1080p", 12_000_000),
}

internal data class LyricVideoOptions(
    val style: LyricVideoStyle = LyricVideoStyle.FOCUS,
    val ratio: LyricVideoRatio = LyricVideoRatio.STORY,
    val background: LyricVideoBackground = LyricVideoBackground.GLASS,
    val font: LyricVideoFont = LyricVideoFont.APP,
    val weight: LyricVideoWeight = LyricVideoWeight.BOLD,
    val quality: LyricVideoQuality = LyricVideoQuality.P1080,
) {
    /** Frame width in pixels for [quality] (even, as H.264 requires). */
    val width: Int get() = frameSize().first

    /** Frame height in pixels for [quality] (even, as H.264 requires). */
    val height: Int get() = frameSize().second

    private fun frameSize(): Pair<Int, Int> {
        val short = quality.shortSide
        val w: Int
        val h: Int
        if (ratio.widthParts <= ratio.heightParts) {
            w = short
            h = short * ratio.heightParts / ratio.widthParts
        } else {
            h = short
            w = short * ratio.widthParts / ratio.heightParts
        }
        return (w and 1.inv()) to (h and 1.inv())
    }
}

/** One word of a line and the stretch of the track it is sung over. */
internal data class TimedWord(val text: String, val startMs: Long, val endMs: Long)

/**
 * [line]'s words with a time for each, so the highlight can travel word by
 * word.
 *
 * Providers with word sync (Apple TTML, BetterLyrics, rich sync) already say
 * when every word lands, and those stamps are used as they are. A line-synced
 * provider only stamps the line, so the line's span is shared out between its
 * words in proportion to their length: a long word holds the highlight longer
 * than a short one, which reads close to how the line is actually sung. An
 * unsynced line has no span to share, so its words all sit at zero and the
 * painter draws the line lit rather than pretending to follow a vocal.
 */
internal fun timedWords(line: LyricsShareLine): List<TimedWord> {
    val synced = line.timing?.words.orEmpty().filter { it.text.isNotBlank() }
    if (synced.isNotEmpty()) {
        return synced.map { TimedWord(it.text, it.startMs, maxOf(it.endMs, it.startMs + 1)) }
    }
    val words = line.text.split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return emptyList()
    val start = line.startMs ?: line.timing?.timeMs ?: return words.map { TimedWord(it, 0L, 0L) }
    val end = (line.endMs ?: line.timing?.sungUntilMs ?: (start + words.size * 400L))
        .coerceAtLeast(start + words.size)
    // One extra unit per word for the breath between words, so the last word
    // does not swallow the whole tail of the line.
    val weights = words.map { it.length + 1 }
    val total = weights.sum().coerceAtLeast(1)
    var cursor = start
    return words.mapIndexed { index, word ->
        val span = if (index == words.lastIndex) {
            end - cursor
        } else {
            (end - start) * weights[index] / total
        }.coerceAtLeast(1L)
        TimedWord(word, cursor, cursor + span).also { cursor += span }
    }
}

/**
 * Which of [lines] is being sung at [positionMs]: the last one that has
 * started, or the first when the vocal has not reached any of them yet.
 * Gap markers are not in [lines] here; the studio works on sung lines only.
 */
internal fun activeLineIndex(lines: List<LyricsShareLine>, positionMs: Long): Int {
    if (lines.isEmpty()) return -1
    var active = 0
    lines.forEachIndexed { index, line ->
        val start = line.startMs ?: line.timing?.timeMs ?: return@forEachIndexed
        if (positionMs >= start) active = index
    }
    return active
}
