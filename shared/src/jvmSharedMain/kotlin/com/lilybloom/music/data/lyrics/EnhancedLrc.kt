package com.lilybloom.music.data.lyrics

/** Enhanced ("A2") LRC — a normal LRC line with a stamp in front of each word. */
object EnhancedLrc {

    private val LINE = Regex("""^\[(\d{1,3}):(\d{2})[.:](\d{2,3})](.*)$""")
    private val WORD = Regex("""<(\d{1,3}):(\d{2})[.:](\d{2,3})>([^<]*)""")

    /** Empty when [lrc] carries no word stamps — the caller can then fall back. */
    fun parse(lrc: String): List<LyricLine> {
        val rows = lrc.lineSequence()
            .mapNotNull { rawLine ->
                val tagged = stripBackgroundTag(rawLine.trim())
                LINE.matchEntire(tagged.line)?.let { match -> match to tagged.isBackground }
            }
            .map { (match, isBackground) ->
                Row(
                    timeMs = stamp(match.groupValues[1], match.groupValues[2], match.groupValues[3]),
                    words = WORD.findAll(match.groupValues[4]).toList(),
                    plain = match.groupValues[4].trim(),
                    isBackground = isBackground,
                )
            }
            .sortedBy { it.timeMs }
            .toList()
        if (rows.none { it.words.isNotEmpty() }) return emptyList()

        return rows.mapIndexedNotNull { index, row ->
            if (row.words.isEmpty()) {
                val text = decodeEntities(row.plain)
                return@mapIndexedNotNull if (text.isEmpty()) null else LyricLine(row.timeMs, text) to row.isBackground
            }
            val lineEnd = rows.getOrNull(index + 1)?.timeMs
                ?: (stamp(row.words.last()) + TAIL_MS)

            val runs = row.words.mapIndexed { i, match ->
                val wordStart = stamp(match)
                val wordEnd = row.words.getOrNull(i + 1)?.let { stamp(it) } ?: lineEnd
                TimedRun(wordStart, wordEnd, decodeEntities(match.groupValues[4]))
            }
            val words = wordsFromRuns(runs)
            if (words.isEmpty()) return@mapIndexedNotNull null
            LyricLine(
                timeMs = minOf(row.timeMs, words.first().startMs),
                text = words.joinToString(" ") { it.text },
                words = words,
            ) to row.isBackground
        }.foldTaggedBackground().withInstrumentalGaps()
    }

    private class Row(
        val timeMs: Long,
        val words: List<MatchResult>,
        val plain: String,
        val isBackground: Boolean,
    )

    private fun stamp(match: MatchResult): Long =
        stamp(match.groupValues[1], match.groupValues[2], match.groupValues[3])

    private fun stamp(minutes: String, seconds: String, fraction: String): Long {
        val fractionMs = if (fraction.length == 3) fraction.toLong() else fraction.toLong() * 10
        return minutes.toLong() * 60_000 + seconds.toLong() * 1_000 + fractionMs
    }

    /** SimpMusic serves its rich sync HTML-escaped. */
    fun decodeEntities(text: String): String {
        if ('&' !in text) return text
        return text
            .replace(Regex("&#x([0-9a-fA-F]+);")) { codePoint(it, 16) }
            .replace(Regex("&#(\\d+);")) { codePoint(it, 10) }
            .replace("&apos;", "'")
            .replace("&quot;", "\"")
            .replace("&nbsp;", " ")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&amp;", "&")
    }

    /** The character a numeric entity names, emoji included (a Char holds only half of one). */
    private fun codePoint(match: MatchResult, radix: Int): String {
        val value = match.groupValues[1].toIntOrNull(radix)
        return if (value != null && Character.isValidCodePoint(value)) String(Character.toChars(value)) else match.value
    }

    private const val TAIL_MS = 800L
}
