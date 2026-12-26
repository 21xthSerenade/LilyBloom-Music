package com.lilybloom.music.data.lyrics

import java.util.Locale

/** The language a dominant non-Latin script points at, if it clearly does. */
internal fun LyricsTranslation.scriptLanguageHint(
    slots: List<LyricsTranslation.TextSlot>,
): String? {
    val counts = mutableMapOf<Character.UnicodeScript, Int>()
    var latin = 0
    slots.forEach { slot ->
        slot.text.codePoints().forEach { codePoint ->
            if (Character.isLetter(codePoint)) {
                val script = Character.UnicodeScript.of(codePoint)
                if (script == Character.UnicodeScript.LATIN) {
                    latin++
                } else {
                    counts[script] = (counts[script] ?: 0) + 1
                }
            }
        }
    }
    val kana = (counts[Character.UnicodeScript.HIRAGANA] ?: 0) +
        (counts[Character.UnicodeScript.KATAKANA] ?: 0)
    if (kana >= 2 && kana + (counts[Character.UnicodeScript.HAN] ?: 0) >= latin) return "ja"
    val (script, count) = counts.maxByOrNull { it.value } ?: return null
    if (count < 4 || count < latin) return null
    return when (script) {
        Character.UnicodeScript.HAN -> "zh"
        Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA -> "ja"
        Character.UnicodeScript.HANGUL -> "ko"
        Character.UnicodeScript.CYRILLIC -> "ru"
        Character.UnicodeScript.ARABIC -> "ar"
        Character.UnicodeScript.HEBREW -> "he"
        Character.UnicodeScript.THAI -> "th"
        Character.UnicodeScript.DEVANAGARI -> "hi"
        Character.UnicodeScript.GREEK -> "el"
        Character.UnicodeScript.ARMENIAN -> "hy"
        Character.UnicodeScript.GEORGIAN -> "ka"
        Character.UnicodeScript.BENGALI -> "bn"
        Character.UnicodeScript.TAMIL -> "ta"
        Character.UnicodeScript.TELUGU -> "te"
        Character.UnicodeScript.KANNADA -> "kn"
        Character.UnicodeScript.MALAYALAM -> "ml"
        Character.UnicodeScript.GUJARATI -> "gu"
        Character.UnicodeScript.GURMUKHI -> "pa"
        Character.UnicodeScript.MYANMAR -> "my"
        Character.UnicodeScript.KHMER -> "km"
        Character.UnicodeScript.LAO -> "lo"
        Character.UnicodeScript.ETHIOPIC -> "am"
        Character.UnicodeScript.MONGOLIAN -> "mn"
        else -> null
    }
}

/** A quarter or more of the text came back as unchanged non-Latin script. */
internal fun LyricsTranslation.hasSubstantialUnchangedNonLatin(
    slots: List<LyricsTranslation.TextSlot>,
    translated: List<String>,
    source: String,
    target: String,
): Boolean {
    if (sameLanguage(source, target) || slots.size != translated.size) return false
    val total = slots.sumOf { it.text.length }
    if (total == 0) return false
    val unchangedNonLatin = slots.zip(translated).sumOf { (slot, text) ->
        val nonLatin = slot.text.codePoints().anyMatch { codePoint ->
            Character.isLetter(codePoint) &&
                Character.UnicodeScript.of(codePoint) != Character.UnicodeScript.LATIN
        }
        if (nonLatin && comparable(slot.text) == comparable(text)) slot.text.length else 0
    }
    return unchangedNonLatin * 4 >= total
}

internal fun LyricsTranslation.predominantlyLatin(slots: List<LyricsTranslation.TextSlot>): Boolean {
    var latin = 0
    var other = 0
    slots.forEach { slot ->
        slot.text.codePoints().forEach { codePoint ->
            if (Character.isLetter(codePoint)) {
                if (Character.UnicodeScript.of(codePoint) == Character.UnicodeScript.LATIN) latin++
                else other++
            }
        }
    }
    return latin > 0 && latin >= other * 4
}

internal fun LyricsTranslation.hasNonLatinLetters(slots: List<LyricsTranslation.TextSlot>): Boolean = slots.any { slot ->
    slot.text.codePoints().anyMatch { codePoint ->
        Character.isLetter(codePoint) &&
            Character.UnicodeScript.of(codePoint) != Character.UnicodeScript.LATIN
    }
}

internal fun LyricsTranslation.unchangedWeight(slots: List<LyricsTranslation.TextSlot>, transformed: List<String>): Int =
    slots.zip(transformed).sumOf { (slot, text) ->
        if (comparable(slot.text) == comparable(text)) slot.text.length else 0
    }

internal fun LyricsTranslation.comparable(text: String): String = text
    .trim()
    .lowercase(Locale.ROOT)
    .replace(Regex("\\s+"), " ")

internal fun LyricsTranslation.isUnchangedTranslation(
    slots: List<LyricsTranslation.TextSlot>,
    translated: List<String>,
): Boolean {
    if (slots.size != translated.size || slots.isEmpty()) return false
    val total = slots.sumOf { it.text.length }
    return total > 0 && unchangedWeight(slots, translated) * 3 >= total * 2
}
