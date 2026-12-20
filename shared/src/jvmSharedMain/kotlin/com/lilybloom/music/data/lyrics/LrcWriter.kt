package com.lilybloom.music.data.lyrics

/**
 * Turns parsed lines back into the text of an LRC file.
 *
 * The counterpart to [LrcLib.parseLrc], and the only writer in this package —
 * everything else here reads. It exists for the download path, which embeds
 * what it gets into the saved file's own metadata (see
 * `com.lilybloom.music.download.LyricsTag`), and LRC is what that field is read
 * as: whatever a track's lyrics arrived as, they leave here as `[mm:ss.xx]`
 * stamps, which is the one synced-lyric syntax every other player understands.
 *
 * **Word timings are deliberately dropped.** Three of the four providers carry
 * them and the player uses them, but the way to keep them in a file is the
 * "enhanced" A2 extension — `<mm:ss.xx>` runs inside the line — and a reader
 * that doesn't implement it does not ignore those stamps, it *shows* them, so
 * every line reads as angle-bracket noise with words scattered through it.
 * Line stamps degrade to plain text in the same reader; word stamps corrupt it.
 * The file is for other players, so it gets the syntax they all read.
 *
 * Nothing writes the `[ti:]`/`[ar:]`/`[al:]` header tags either. The container's
 * own title, artist and album atoms sit beside this field and already say all
 * three; repeating them here would only be visible in the readers that *don't*
 * parse LRC, which are exactly the ones that can least afford three more lines
 * of markup at the top.
 */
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

/**
 * The line as one row of text, answering vocal and all.
 *
 * [LyricLine.background] is a display split — the backing voice drawn under the
 * lead rather than run into it, see [withBackgroundVocals]. The `[bg:]` tag
 * says it in LRC (and [toEnhancedLrc] writes it that way), but this plain
 * field is for other players, and one that doesn't know the tag shows it as
 * words. So here the answering vocal goes back where every provider that
 * doesn't mark it structurally had it: on the end of the lead.
 */
private fun LyricLine.flattened(): String =
    background?.let { (text + " " + it.text).trim() } ?: text

/**
 * The same lines as [toLrc], with the word timings kept — the "enhanced" A2
 * extension, `<mm:ss.xx>` runs inside each line.
 *
 * This does **not** replace [toLrc], and the reason is the one that function
 * documents: a reader without A2 does not ignore a word stamp, it shows it, so
 * a file carrying only this reads as angle-bracket noise everywhere else. The
 * two are written to different fields — plain LRC to the container's own lyrics
 * atom, where every other player looks, and this to a LilyBloom Music-specific one
 * they don't read (see `Mp4Tagger`, `FlacTagger`, `WebmTagger`). Other players
 * are unaffected; this app gets the timings back off the file instead of the
 * network, which is what lets a downloaded song light up word by word offline.
 *
 * Empty when nothing here is word-synced: the plain field already says
 * everything a line-synced source had, and a second copy of it would be bytes
 * spent to learn nothing.
 *
 * Each line closes with a bare `<stamp>` at its end, which is what carries
 * [LyricLine.endMs] across — without it the last word of every line would come
 * back with no end, and the player reads a silence out of that.
 */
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

/**
 * One line as stamped word runs, or its plain text when it has none.
 *
 * The answering vocal is not in here: [toEnhancedLrc] writes it as its own
 * `[bg:]` row, so this body is one voice only. A line with text but no
 * timings of its own is its plain text, which is the most that can be said
 * about it truthfully.
 */
private fun LyricLine.enhancedBody(): String {
    val runs = timedRuns()
    // Plain text, not flattened(): the answering vocal has its own row.
    if (runs.isEmpty()) return text
    val out = StringBuilder()
    // Emit an RTL marker so the offline reader can restore vocal alignment.
    if (alignment == LyricAlignment.End) out.append(ALIGNMENT_MARKER)
    // Clamped to run forwards. A background vocal legitimately starts partway
    // through the lead it answers, so concatenating the two can hand us a stamp
    // earlier than the one before it — and a reader taking each run's end from
    // the next one's start would read that as a negative-length word.
    //
    // A word timed by syllable is written one stamp per syllable with no space
    // between them, which is how A2 says they are one word; [LrcLib.parseLrc]
    // glues them back together on the way in.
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

/**
 * `[mm:ss.xx]`, in centiseconds — the two-digit fraction, which is the form
 * with the widest support. [LrcLib.parseLrc] reads three digits too, but
 * writing them is a millisecond of precision bought at the cost of the readers
 * that only accept two.
 *
 * Assembled with [padStart] rather than `String.format`, which is not a style
 * preference: `%02d` formats through the default locale, and under a locale
 * with its own numerals — Arabic, Bengali, several Indic ones — that emits
 * digits no LRC parser on earth matches, including this package's own. The
 * output has to be ASCII wherever the device is.
 *
 * Minutes are not wrapped at 99. A stamp that long is a DJ set rather than a
 * song, but truncating it would silently move the line to the wrong place,
 * where overflowing to three digits at worst loses one reader the timing.
 */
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
