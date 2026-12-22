package com.lilybloom.music.data.lyrics

/** Turns parsed lines back into the text of an LRC file. The counterpart to [LrcLib.parseLrc], and
 * the only writer in this package — everything else here reads. */
fun List<LyricLine>.toLrc(): String {
    if (isEmpty()) return ""
    // Plain unsynced lyrics have no timestamps — emit clean text rows
    if (none { it.timeMs > 0L }) {
        return joinToString("\n") { it.flattened() }
    }
    // Sorted here rather than assumed: the providers each sort their own output,
    // but this is one line of insurance against a file whose stamps run
    // backwards — which every reader renders as lyrics that jump about.
    return sortedBy { it.timeMs }.joinToString("\n") { line -> stamp(line.timeMs) + line.flattened() }
}

/** The line as one row of text, answering vocal and all. [LyricLine.background] is a display split
 * — the backing voice drawn under the lead rather than run into it, see [withBackgroundVocals]. */
private fun LyricLine.flattened(): String =
    background?.let { (text + " " + it.text).trim() } ?: text

/** The same lines as [toLrc], with the word timings kept — the "enhanced" A2 extension,
 * `<mm:ss.xx>` runs inside each line. */
const val WORD_LYRICS_FIELD = "LILYBLOOM_LYRICS"

fun List<LyricLine>.toEnhancedLrc(): String {
    if (isEmpty()) return ""
    // An answering vocal is worth this field on its own: flattened into the
    // plain field it loses its stamp, and read back it is lead text again.
    if (none { it.isWordSynced || it.background?.text?.isNotBlank() == true }) return ""
    return sortedBy { it.timeMs }.flatMap { line ->
        val rows = mutableListOf(stamp(line.timeMs) + line.enhancedBody())
        line.background?.takeIf { it.text.isNotBlank() }?.let { answering ->
            // Its own row, tagged `[bg:]` and stamped when it is actually
            // sung, which is the form [LrcLib.parseLrc] folds back under
            // this lead. Riding on the end of the lead's runs instead made
            // the split depend on the bracket heuristic finding it again.
            rows += stamp(answering.timeMs) + "[bg:]" + answering.enhancedBody()
        }
        rows
    }.joinToString("\n")
}

/** Marker that survives round-trip through file tags and signals RTL (End) alignment. */
private const val ALIGNMENT_MARKER = "<R>"

/** One line as stamped word runs, or its plain text when it has none. The answering vocal is not in
 * here: [toEnhancedLrc] writes it as its own `[bg:]` row, so this body is one voice only. */
private fun LyricLine.enhancedBody(): String {
    val runs = timedRuns()
    // Plain text, not flattened(): the answering vocal has its own row.
    if (runs.isEmpty()) return text
    val out = StringBuilder()
    // Emit an RTL marker so the offline reader can restore vocal alignment.
    if (alignment == LyricAlignment.End) out.append(ALIGNMENT_MARKER)
    // Clamped to run forwards. A background vocal legitimately starts partway through the lead it
    // answers, so concatenating the two can hand us a stamp earlier than the one before it.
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
    // A line that is one split word has no space in it anywhere, and a line
    // with none is read back as one word per stamp; the space before the
    // closing stamp is what says the spacing is real.
    if (runs.any { it.syllables.isNotEmpty() }) out.append(' ')
    out.append(wordStamp(maxOf(runs.maxOf { it.endMs }, previous)))
    return out.toString()
}

/**
 * The line's own words — or nothing, when it has no timings to write. The
 * answering vocal's words are written on its `[bg:]` row, not here.
 */
private fun LyricLine.timedRuns(): List<LyricWord> = words

/** `[mm:ss.xx]`, in centiseconds — the two-digit fraction, which is the form with the widest
 * support. [LrcLib.parseLrc] reads three digits too, but writing them is a millisecond of
 * precision bought at the cost of the readers that only accept two. */
private fun stamp(timeMs: Long): String = "[" + clock(timeMs) + "]"

/** The same clock inside angle brackets — one word's start, in A2. */
private fun wordStamp(timeMs: Long): String = "<" + clock(timeMs) + ">"

private fun clock(timeMs: Long): String {
    // A negative stamp is not something to sort or write; nothing produces one,
    // and clamping is cheaper than a parser somewhere deciding what "[-1:.." is.
    val total = timeMs.coerceAtLeast(0L)
    val minutes = (total / 60_000).toString().padStart(2, '0')
    val seconds = (total % 60_000 / 1_000).toString().padStart(2, '0')
    val centiseconds = (total % 1_000 / 10).toString().padStart(2, '0')
    return "$minutes:$seconds.$centiseconds"
}
