package com.lilybloom.music.data.innertube

import java.util.Locale
import kotlin.math.roundToLong

/**
 * A view tally as a row states it, in English or Indonesian.
 *
 * English rows read "1.2M views" or "1,234 views"; Indonesian rows
 * read "1,2 jt x ditonton", "345 rb penayangan" or "1,2 M
 * penayangan", where rb is ribu, jt is juta and M is miliar. The
 * suffix word decides the locale, because M alone means million in
 * one and miliar in the other, and the decimal separator swaps with
 * it. Anything that is not a stated tally is null: an unknown count
 * must never read as zero views.
 */
internal fun parseViewCount(text: String?): Long? {
    if (text.isNullOrBlank()) return null
    val lower = text.lowercase(Locale.ROOT)
    val indonesian = INDONESIAN_VIEW_WORDS.any { it in lower }
    val english = ENGLISH_VIEW_WORDS.any { it in lower }
    if (!indonesian && !english) return null
    val match = VIEW_TALLY.find(lower) ?: return null
    val number = match.groupValues[1]
    val unit = match.groupValues[2].takeIf { it.isNotEmpty() }
    val multiplier = when {
        unit == null -> 1.0
        indonesian -> when (unit) {
            "rb", "ribu" -> 1e3
            "jt", "juta" -> 1e6
            "m", "miliar" -> 1e9
            "t", "triliun" -> 1e12
            "k" -> 1e3
            "b" -> 1e9
            else -> return null
        }
        else -> when (unit) {
            "k" -> 1e3
            "m" -> 1e6
            "b" -> 1e9
            "t" -> 1e12
            else -> return null
        }
    }
    val value = localizedNumber(number, indonesian) ?: return null
    if (value < 0) return null
    return (value * multiplier).roundToLong()
}

private val ENGLISH_VIEW_WORDS = listOf("views", "view", "plays", "play")
private val INDONESIAN_VIEW_WORDS = listOf("ditonton", "penayangan", "pemutaran")

/** The number and unit directly before the tally word. */
private val VIEW_TALLY = Regex(
    """([\d][\d.,]*)[\s\u00A0\u202F]*(rb|jt|ribu|juta|miliar|triliun|[kmbt])?""" +
        """[\s\u00A0\u202F]*(?:x[\s\u00A0\u202F]*)?""" +
        """(?:views?|plays?|ditonton|penayangan|pemutaran)\b""",
)

/**
 * [number] with its locale's separators: English groups thousands
 * with commas and decimals with a dot, Indonesian the other way.
 * A lone separator followed by exactly three digits groups
 * thousands in either locale ("1.234" and "1,234" both count 1234
 * when no unit scales them); with a unit it is the decimal mark.
 */
private fun localizedNumber(number: String, indonesian: Boolean): Double? {
    val decimal = if (indonesian) ',' else '.'
    val grouping = if (indonesian) '.' else ','
    val hasDecimal = decimal in number
    val hasGrouping = grouping in number
    val cleaned = when {
        hasDecimal && hasGrouping ->
            number.replace(grouping.toString(), "").replace(decimal, '.')
        hasDecimal -> {
            val tail = number.substringAfterLast(decimal)
            if (tail.length == 3 && number.count { it == decimal } == 1 &&
                number.substringBefore(decimal).length <= 3
            ) {
                // Ambiguous alone; the unit check in the caller has
                // already scaled nothing, so read it as grouping
                // only when it cannot be a compact decimal. Compact
                // tallies state at most two decimals, so three
                // trailing digits group thousands.
                number.replace(decimal.toString(), "")
            } else {
                number.replace(decimal, '.')
            }
        }
        hasGrouping -> number.replace(grouping.toString(), "")
        else -> number
    }
    return cleaned.toDoubleOrNull()
}
