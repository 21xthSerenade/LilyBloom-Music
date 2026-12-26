package com.lilybloom.music.data

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.lilybloom.music.data.model.SearchFilter
import com.lilybloom.music.data.model.SearchResult
import com.lilybloom.music.data.model.Song
import java.text.Normalizer
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Scoring a heard transcript against catalogue titles and suggestions. */
/** One transcript the recognizer offered, and how sure it was. */
internal data class HeardCandidate(val text: String, val confidence: Float)

/** How well [heard] names [song]: the title's words found in what was heard. */
internal fun songScore(heard: String, song: Song): Float {
    val heardTokens = matchTokens(heard)
    if (heardTokens.isEmpty()) return 0f
    val titleTokens = matchTokens(song.title)
    val artistTokens = matchTokens(song.artist)
    if (titleTokens.isEmpty()) return 0f
    val titleCoverage = coverage(titleTokens, heardTokens)
    val heardCoverage = coverage(heardTokens, titleTokens + artistTokens)
    return 0.62f * titleCoverage + 0.38f * heardCoverage
}

/** How well [suggestion] corrects [heard], weighted toward the heard words. */
internal fun suggestionScore(heard: String, suggestion: String): Float {
    val heardTokens = matchTokens(heard)
    val suggestionTokens = matchTokens(suggestion)
    if (heardTokens.isEmpty() || suggestionTokens.isEmpty()) return 0f
    return 0.45f * coverage(suggestionTokens, heardTokens) +
        0.55f * coverage(heardTokens, suggestionTokens)
}

/** How much of [wanted] is present in [heard]: each wanted word's best fuzzy match. */
private fun coverage(wanted: List<String>, heard: List<String>): Float {
    if (wanted.isEmpty() || heard.isEmpty()) return 0f
    var weighted = 0f
    var weights = 0f
    for (word in wanted) {
        val weight = if (word in MATCH_STOPWORDS) 0.35f else 1f
        weighted += weight * heard.maxOf { tokenSimilarity(word, it) }
        weights += weight
    }
    return if (weights == 0f) 0f else weighted / weights
}

/** Two words' likeness, 0..1: exact, phonetically the same skeleton. */
private fun tokenSimilarity(a: String, b: String): Float {
    if (a == b) return 1f
    if (a.isEmpty() || b.isEmpty()) return 0f
    val skeletonA = phoneticSkeleton(a)
    val skeletonB = phoneticSkeleton(b)
    if (skeletonA.isNotEmpty() && skeletonA == skeletonB) return 0.94f
    var best = 1f - editDistance(a, b).toFloat() / maxOf(a.length, b.length)
    val shorter = minOf(a.length, b.length)
    val longer = maxOf(a.length, b.length)
    if (shorter >= 3 && (a.startsWith(b) || b.startsWith(a))) {
        best = maxOf(best, 0.70f + 0.26f * shorter / longer)
    }
    if (skeletonA.isNotEmpty() && skeletonB.isNotEmpty()) {
        val skeletonEdit = 1f - editDistance(skeletonA, skeletonB).toFloat() /
            maxOf(skeletonA.length, skeletonB.length)
        best = maxOf(best, skeletonEdit * 0.92f)
        val skeletonShorter = minOf(skeletonA.length, skeletonB.length)
        if (skeletonShorter >= 2 &&
            (skeletonA.startsWith(skeletonB) || skeletonB.startsWith(skeletonA))
        ) {
            best = maxOf(
                best,
                0.62f + 0.30f * skeletonShorter /
                    maxOf(skeletonA.length, skeletonB.length),
            )
        }
    }
    return best.coerceIn(0f, 1f)
}

/** A word's consonant skeleton with the usual sound folds: vowels drop. */
private fun phoneticSkeleton(word: String): String {
    var folded = word
        .replace("ph", "f")
        .replace("th", "t")
        .replace("sh", "s")
        .replace("ch", "c")
        .replace("ck", "k")
        .replace("qu", "kw")
        .replace("x", "ks")
    folded = buildString {
        for (char in folded) {
            append(
                when (char) {
                    'c', 'q' -> 'k'
                    'z' -> 's'
                    'v' -> 'f'
                    'j' -> 'y'
                    else -> char
                },
            )
        }
    }
    val skeleton = buildString {
        for ((index, char) in folded.withIndex()) {
            if (char in "aeiou" && index > 0) continue
            if (isNotEmpty() && last() == char) continue
            append(char)
        }
    }
    return skeleton.removeSuffix("s").ifEmpty { skeleton }
}

/** Levenshtein distance, for the short words titles are made of. */
private fun editDistance(a: String, b: String): Int {
    if (a == b) return 0
    if (a.isEmpty()) return b.length
    if (b.isEmpty()) return a.length
    var previous = IntArray(b.length + 1) { it }
    var current = IntArray(b.length + 1)
    for (i in 1..a.length) {
        current[0] = i
        for (j in 1..b.length) {
            val substitution = previous[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1
            current[j] = minOf(previous[j] + 1, current[j - 1] + 1, substitution)
        }
        val swap = previous
        previous = current
        current = swap
    }
    return previous[b.length]
}

/** The words a phrase is matched on: lowercased, accents folded, punctuation gone. */
private fun matchTokens(phrase: String): List<String> {
    val withoutBrackets = phrase
        .replace(Regex("\\([^)]*\\)"), " ")
        .replace(Regex("\\[[^]]*]"), " ")
    val tokens = normalizeForMatch(withoutBrackets).split(' ')
        .filter { it.isNotBlank() }
    val featuring = tokens.indexOfFirst { it == "feat" || it == "ft" || it == "featuring" }
    return if (featuring > 0) tokens.take(featuring) else tokens
}

/** Lowercase, accent-folded, punctuation-free form for matching. */
private fun normalizeForMatch(phrase: String): String {
    val folded = Normalizer.normalize(phrase.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .replace("&", " and ")
        .replace(Regex("[^\\p{L}\\p{N} ]"), " ")
    return folded.replace(Regex("\\s+"), " ").trim()
}

private val MATCH_STOPWORDS = setOf(
    "the", "a", "an", "in", "on", "of", "to", "and", "or", "is", "it",
    "di", "ke", "dan", "yang",
)
