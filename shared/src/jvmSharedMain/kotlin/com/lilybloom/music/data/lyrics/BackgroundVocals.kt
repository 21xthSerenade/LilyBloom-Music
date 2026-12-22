package com.lilybloom.music.data.lyrics

/** Pulls the answering vocal out of a line and hangs it underneath. */
fun List<LyricLine>.withBackgroundVocals(): List<LyricLine> =
    map { it.splitTrailingBracket() }

private fun LyricLine.splitTrailingBracket(): LyricLine {
    if (background != null || isGap) return this

    val open = bracketStart(text) ?: return this
    val lead = text.substring(0, open).trimEnd()
    val backing = text.substring(open).trim()
    if (lead.isEmpty() || !backing.any { it.isLetterOrDigit() }) return this

    if (words.isEmpty()) {
        return copy(
            text = lead,
            background = LyricLine(timeMs, backing, sungUntilMs = sungUntilMs),
        )
    }

    val split = words.indexOfFirstStartingAt(open) ?: return this
    if (split <= 0) return this

    val backingWords = words.drop(split)
    return copy(
        text = lead,
        words = words.take(split),
        background = LyricLine(
            timeMs = backingWords.first().startMs,
            text = backing,
            words = backingWords,
        ),
    )
}

/** Index of the word starting at character [offset] in the joined text. */
private fun List<LyricWord>.indexOfFirstStartingAt(offset: Int): Int? {
    var at = 0
    forEachIndexed { index, word ->
        if (at == offset) return index
        if (at > offset) return null
        at += word.text.length + 1
    }
    return null
}

/** Where the bracket that closes the line opens, or null if the line does not end in one. */
private fun bracketStart(text: String): Int? {
    if (!text.endsWith(')')) return null
    var depth = 0
    for (index in text.indices.reversed()) {
        when (text[index]) {
            ')' -> depth++
            '(' -> {
                depth--
                if (depth == 0) return index.takeIf { it > 0 }
            }
        }
    }
    return null
}

/** The `[bg:]` tag some LRC writers put on the answering vocal's own line. */
internal class BackgroundTag(val line: String, val isBackground: Boolean)

private val LEADING_TAGS = Regex("""^(\s*\[[^\]]*])+\s*""")
private val BACKGROUND_TAG = Regex("""\[\s*bg\s*:\s*([^\]]*)\]""", RegexOption.IGNORE_CASE)

/** [raw] with a leading `[bg:]` tag taken out of its tag run, and whether one was there. */
internal fun stripBackgroundTag(raw: String): BackgroundTag {
    val run = LEADING_TAGS.find(raw) ?: return BackgroundTag(raw, false)
    val tag = BACKGROUND_TAG.find(run.value) ?: return BackgroundTag(raw, false)
    val carried = tag.groupValues[1].trim()
    val rest = raw.removeRange(run.range)
    val stamps = run.value.removeRange(tag.range).trim()
    val body = when {
        carried.isEmpty() -> rest
        rest.isBlank() -> carried
        else -> "$carried $rest"
    }
    return BackgroundTag(if (stamps.isEmpty()) body else stamps + body, true)
}

/** Folds `[bg:]`-tagged lines into the lead they answer, as [LyricLine.background]. */
internal fun List<Pair<LyricLine, Boolean>>.foldTaggedBackground(): List<LyricLine> {
    if (none { it.second }) return map { it.first }
    val folded = mutableListOf<LyricLine>()
    for ((line, tagged) in this) {
        if (!tagged) {
            folded += line
            continue
        }
        if (line.text.isBlank()) continue
        val leadIndex = folded.indices.lastOrNull { index ->
            !folded[index].isGap && folded[index].timeMs <= line.timeMs
        }
        if (leadIndex == null) {
            folded += line.copy(background = null)
            continue
        }
        val lead = folded[leadIndex]
        val answering = line.copy(background = null, alignment = lead.alignment)
        folded[leadIndex] = lead.copy(
            background = lead.background?.mergedWith(answering) ?: answering,
        )
    }
    return folded
}

/** This answering vocal with [other], the next row of the same voice, joined on. */
private fun LyricLine.mergedWith(other: LyricLine): LyricLine = copy(
    timeMs = minOf(timeMs, other.timeMs),
    text = listOf(text, other.text).filter { it.isNotBlank() }.joinToString(" "),
    words = (words + other.words).sortedBy { it.startMs },
    sungUntilMs = listOfNotNull(sungUntilMs, other.sungUntilMs).maxOrNull(),
)
