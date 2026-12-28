package com.lilybloom.music.data.innertube

import java.util.Locale
import kotlin.math.roundToLong

/**
 * A view tally as a row states it, in the app's target languages.
 *
 * English rows read "1.2M views"; Indonesian rows read
 * "1,2 jt x ditonton" with a non-breaking space before the unit.
 * The other locales below were read off anonymous WEB_REMIX search
 * rows per hl (2026-12-29): each tally word and unit is only what
 * those rows stated, so an unproven format stays unknown rather
 * than guessed. Anything that is not a stated tally is null: an
 * unknown count must never read as zero views.
 */
internal fun parseViewCount(text: String?): Long? {
    if (text.isNullOrBlank()) return null
    // Rows state tallies with non-breaking spaces ("248\u00A0jt");
    // normalize them to plain spaces so the tally patterns below
    // see the same shape in every locale.
    val lower = text.lowercase(Locale.ROOT)
        .replace('\u00A0', ' ')
        .replace('\u202F', ' ')
    parseEnglishOrIndonesian(lower)?.let { return it }
    return parseLocalizedTally(lower)
}

private fun parseEnglishOrIndonesian(lower: String): Long? {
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
    """([\d][\d.,]*)\s*(rb|jt|ribu|juta|miliar|triliun|[kmbt])?\s*(?:x\s*)?""" +
        """(?:views?|plays?|ditonton|penayangan|pemutaran)\b""",
)

/**
 * One locale's stated tally shape: the words that mark a tally
 * after the number ([suffixes], each with an optional word that
 * must precede the number) or before it ([prefixes]), the compact
 * units that locale states, and whether its decimal mark is a
 * comma. Units are matched longest first.
 */
private class TallySpec(
    val suffixes: List<Pair<String, String?>>,
    val prefixes: List<String>,
    val units: List<Pair<String, Double>>,
    val decimalComma: Boolean,
)

private fun spec(
    suffixes: List<String>,
    units: List<Pair<String, Double>>,
    decimalComma: Boolean,
    prefixes: List<String> = emptyList(),
    requiredPrefix: Map<String, String> = emptyMap(),
) = TallySpec(
    suffixes.map { it to requiredPrefix[it] },
    prefixes,
    units.sortedByDescending { it.first.length },
    decimalComma,
)

/** Tally shapes read off real WEB_REMIX rows, one entry per locale. */
private val TALLY_SPECS = listOf(
    // ar: "248 مليون مشاهدة", "26 ألف مشاهدة", "66 مليون عملية تشغيل"
    spec(
        listOf("مشاهدة", "عملية تشغيل"),
        listOf("ألف" to 1e3, "مليون" to 1e6),
        decimalComma = false,
    ),
    // de: "248 Mio. Aufrufe", "26.264 Aufrufe", "66 Mio. Wiedergaben"
    spec(
        listOf("aufrufe", "wiedergaben"),
        listOf("mio." to 1e6),
        decimalComma = true,
    ),
    // es: "248 M de visualizaciones", "39 K visualizaciones",
    // "21 mil M reproducciones"
    spec(
        listOf("visualizaciones", "reproducciones"),
        listOf("mil m" to 1e9, "k" to 1e3, "m" to 1e6),
        decimalComma = true,
    ),
    // fr: "248 M de vues", "39 k vues", "21 Md lectures"
    spec(
        listOf("vues", "lectures"),
        listOf("md" to 1e9, "k" to 1e3, "m" to 1e6),
        decimalComma = true,
    ),
    // hi: "24 क॰ व्यू", "39 हज़ार व्यू", "6 लाख व्यू",
    // "6.6 क॰ बार चलाया गया"
    spec(
        listOf("व्यू", "बार चलाया गया"),
        listOf("हज़ार" to 1e3, "लाख" to 1e5, "क॰" to 1e7),
        decimalComma = false,
    ),
    // it: "248 Mln di visualizzazioni", "39K visualizzazioni",
    // "21 Mld riproduzioni"
    spec(
        listOf("visualizzazioni", "riproduzioni"),
        listOf("mld" to 1e9, "mln" to 1e6, "k" to 1e3),
        decimalComma = true,
    ),
    // ja: "2.4億回視聴", "3.9万回視聴", "再生回数 6665万 回"
    spec(
        listOf("回視聴"),
        listOf("万" to 1e4, "億" to 1e8),
        decimalComma = false,
        prefixes = listOf("再生回数"),
    ),
    // ko: "조회수 2.4억회", "조회수 3.9만회", "6665만회 재생"
    spec(
        listOf("회 재생"),
        listOf("천" to 1e3, "만" to 1e4, "억" to 1e8),
        decimalComma = false,
        prefixes = listOf("조회수"),
    ),
    // nl: "357 mln. weergaven", "16K weergaven",
    // "66 mln. keer afgespeeld"
    spec(
        listOf("weergaven", "keer afgespeeld"),
        listOf("mln." to 1e6, "k" to 1e3),
        decimalComma = true,
    ),
    // pl: "248 mln wyświetleń", "39 tys. wyświetleń",
    // "66 mln odtworzeń"
    spec(
        listOf("wyświetleń", "odtworzeń"),
        listOf("tys." to 1e3, "mln" to 1e6),
        decimalComma = true,
    ),
    // pt: "248 mi de visualizações", "26 mil visualizações",
    // "Tocou 66 mi vezes", "Tocou 21 bi vezes"
    spec(
        listOf("visualizações", "vezes"),
        listOf("mil" to 1e3, "mi" to 1e6, "bi" to 1e9),
        decimalComma = true,
        requiredPrefix = mapOf("vezes" to "tocou"),
    ),
    // ru: "248 млн просмотров", "39 тыс. просмотров",
    // "66 млн прослушиваний"
    spec(
        listOf("просмотров", "прослушиваний"),
        listOf("тыс." to 1e3, "млн" to 1e6),
        decimalComma = true,
    ),
    // sv: "248 mn visningar", "39 166 visningar",
    // "66 mn uppspelningar"
    spec(
        listOf("visningar", "uppspelningar"),
        listOf("mn" to 1e6),
        decimalComma = true,
    ),
    // th: "การดู 3.9 ล้าน ครั้ง", "การดู 3.9 หมื่น ครั้ง",
    // "เล่น 66 ล้าน ครั้ง", "การดู 4.7 พัน ครั้ง"
    spec(
        listOf("ครั้ง"),
        listOf("พัน" to 1e3, "หมื่น" to 1e4, "แสน" to 1e5, "ล้าน" to 1e6),
        decimalComma = false,
        requiredPrefix = mapOf("ครั้ง" to "การดู"),
    ),
    // th plays state the same suffix behind เล่น instead.
    spec(
        listOf("ครั้ง"),
        listOf("พัน" to 1e3, "หมื่น" to 1e4, "แสน" to 1e5, "ล้าน" to 1e6),
        decimalComma = false,
        requiredPrefix = mapOf("ครั้ง" to "เล่น"),
    ),
    // tr: "248 Mn görüntüleme", "39 B görüntüleme",
    // "66 Mn dinlenme"
    spec(
        listOf("görüntüleme", "dinlenme"),
        listOf("b" to 1e3, "mn" to 1e6),
        decimalComma = true,
    ),
    // vi: "248 Tr lượt xem", "39 N lượt xem", "21 T lượt phát"
    spec(
        listOf("lượt xem", "lượt phát"),
        listOf("n" to 1e3, "tr" to 1e6, "t" to 1e9),
        decimalComma = true,
    ),
    // zh / zh-Hant: "2.4亿次观看", "播放次数：6665万",
    // "觀看次數：2.4億次", "收看次數：248M 次", "66M 次播放"
    spec(
        listOf("次观看", "次播放"),
        listOf("万" to 1e4, "萬" to 1e4, "亿" to 1e8, "億" to 1e8, "k" to 1e3, "m" to 1e6),
        decimalComma = false,
        prefixes = listOf("播放次数", "播放次數", "觀看次數", "收看次數"),
    ),
)

private val NUMBER_TOKEN = Regex("""\d[\d.,]*(?: \d{3})*""")

/** Connector words a locale states between unit and tally word. */
private val TALLY_CONNECTORS = listOf("de ", "di ")

private fun parseLocalizedTally(lower: String): Long? {
    for (match in NUMBER_TOKEN.findAll(lower)) {
        val number = match.value.trimEnd('.', ',')
        if (number.isEmpty()) continue
        val afterNumber = match.range.first + number.length
        for (tally in TALLY_SPECS) {
            val parsed = parseWithSpec(lower, match.range.first, afterNumber, number, tally)
            if (parsed != null) return parsed
        }
    }
    return null
}

private fun parseWithSpec(
    lower: String,
    numberStart: Int,
    afterNumber: Int,
    number: String,
    tally: TallySpec,
): Long? {
    var cursor = afterNumber
    while (cursor < lower.length && lower[cursor] == ' ') cursor++
    var multiplier = 1.0
    var unitEnd = cursor
    for ((unit, scale) in tally.units) {
        if (!lower.startsWith(unit, cursor)) continue
        val end = cursor + unit.length
        // A latin unit must not run into a longer word.
        if (unit.last().isLetter() && unit.last().code < 128 &&
            end < lower.length && lower[end].isLetter()
        ) {
            continue
        }
        multiplier = scale
        unitEnd = end
        break
    }
    val before = lower.substring(0, numberStart).trimEnd(' ', ':', '：')
    val prefixHit = tally.prefixes.any { before.endsWith(it) }
    var suffixHit = false
    var suffixCursor = unitEnd
    while (suffixCursor < lower.length && lower[suffixCursor] == ' ') suffixCursor++
    for (connector in TALLY_CONNECTORS) {
        if (lower.startsWith(connector, suffixCursor)) {
            suffixCursor += connector.length
            break
        }
    }
    for ((word, required) in tally.suffixes) {
        if (!lower.startsWith(word, suffixCursor)) continue
        val end = suffixCursor + word.length
        if (word.last().code < 128 && end < lower.length && lower[end].isLetter()) continue
        if (required != null && !before.endsWith(required)) continue
        suffixHit = true
        break
    }
    if (!prefixHit && !suffixHit) return null
    val value = localizedNumber(number.replace(" ", ""), tally.decimalComma) ?: return null
    if (value < 0) return null
    return (value * multiplier).roundToLong()
}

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
