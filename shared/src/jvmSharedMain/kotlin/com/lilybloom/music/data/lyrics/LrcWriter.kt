package com.lilybloom.music.data.lyrics

/** Turns parsed lines back into the text of an LRC file. */
fun List<LyricLine>.toLrc(): String {
    if (isEmpty()) return ""
    if (none { it.timeMs > 0L }) {
        return joinToString("\n") { it.flattened() }
    }
    return sortedBy { it.timeMs }.joinToString("\n") { line -> stamp(line.timeMs) + line.flattened() }
}

/** The line as one row of text, answering vocal and all. */
private fun LyricLine.flattened(): String =
    background?.let { (text + " " + it.text).trim() } ?: text

/** The same lines as [toLrc], with the word timings kept. */
const val WORD_LYRICS_FIELD = "LILYBLOOM_LYRICS"

fun List<LyricLine>.toEnhancedLrc(): String {
    if (isEmpty()) return ""
    if (none { it.isWordSynced || it.background?.text?.isNotBlank() == true }) return ""
    return sortedBy { it.timeMs }.flatMap { line ->
        val rows = mutableListOf(stamp(line.timeMs) + line.enhancedBody())
        line.background?.takeIf { it.text.isNotBlank() }?.let { answering ->
            rows += stamp(answering.timeMs) + "[bg:]" + answering.enhancedBody()
        }
        rows
    }.joinToString("\n")
}

/** Marker that survives round-trip through file tags and signals RTL (End) alignment. */
private const val ALIGNMENT_MARKER = "<R>"

/** One line as stamped word runs, or its plain text when it has none. */
private fun LyricLine.enhancedBody(): String {
    val runs = timedRuns()
    if (runs.isEmpty()) return text
    val out = StringBuilder()
    if (alignment == LyricAlignment.End) out.append(ALIGNMENT_MARKER)
    var previous = timeMs
    runs.forEachIndexed { index, word ->
        if (word.syllables.isEmpty()) {
            val start = maxOf(word.startMs, previous)
            out.append(wordStamp(start)).append(word.text)
            previous = start
        } else {
            word.syllables.forEach { syllable ->
                val start = maxOf(syllable.startMs, previous)
                out.append(wordStamp(start)).append(word.text, syllable.startChar, syllable.endChar)
                previous = start
            }
        }
        if (index != runs.lastIndex) out.append(' ')
    }
    if (runs.any { it.syllables.isNotEmpty() }) out.append(' ')
    out.append(wordStamp(maxOf(runs.maxOf { it.endMs }, previous)))
    return out.toString()
}

/** The line's own words — or nothing, when it has no timings to write. */
private fun LyricLine.timedRuns(): List<LyricWord> = words

/** `[mm:ss.xx]`, in centiseconds — the two-digit fraction. */
private fun stamp(timeMs: Long): String = "[" + clock(timeMs) + "]"

/** The same clock inside angle brackets — one word's start, in A2. */
private fun wordStamp(timeMs: Long): String = "<" + clock(timeMs) + ">"

private fun clock(timeMs: Long): String {
    val total = timeMs.coerceAtLeast(0L)
    val minutes = (total / 60_000).toString().padStart(2, '0')
    val seconds = (total % 60_000 / 1_000).toString().padStart(2, '0')
    val centiseconds = (total % 1_000 / 10).toString().padStart(2, '0')
    return "$minutes:$seconds.$centiseconds"
}
