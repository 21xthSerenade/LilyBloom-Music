package com.lilybloom.music.data.model

import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** Folds a name to the form two spellings of one artist have in common. */
fun normalizedArtistName(raw: String): String =
    Normalizer.normalize(raw, Normalizer.Form.NFD)
        .replace(COMBINING_MARKS, "")
        .lowercase(Locale.ROOT)
        .replace(REPEATED_SPACE, " ")
        .trim()

/** The marks a locale puts on its letters, which do not change who wrote them. */
private val COMBINING_MARKS = Regex("\\p{InCombiningDiacriticalMarks}+")

private val REPEATED_SPACE = Regex("\\s+")

/** Whether a search result is the artist that was asked for, exactly. */
fun isExactArtistMatch(answer: String, wanted: String): Boolean {
    val name = normalizedArtistName(wanted)
    if (name.isEmpty()) return false
    return normalizedArtistName(answer) == name
}

/** One name in a credit line. */
data class ArtistCredit(
    val name: String,
    val browseId: String? = null,
)

/** One stretch of the credit line as it will be drawn: either a credit. */
data class CreditSegment(
    val text: String,
    val credit: ArtistCredit? = null,
)

/** Cuts [text] into the stretches it is drawn from. */
fun creditSegments(text: String, credits: List<ArtistCredit>): List<CreditSegment> {
    val names = credits
        .filter { it.name.isNotBlank() }
        .distinctBy { normalizedArtistName(it.name) }
        .sortedByDescending { it.name.length }
    if (text.isEmpty()) return emptyList()
    if (names.isEmpty()) return listOf(CreditSegment(text))

    val out = mutableListOf<CreditSegment>()
    val plain = StringBuilder()
    var index = 0
    while (index < text.length) {
        val hit = names.firstOrNull { text.startsWithIgnoringCase(it.name, index) }
        if (hit == null) {
            plain.append(text[index])
            index++
            continue
        }
        if (plain.isNotEmpty()) {
            out += CreditSegment(plain.toString())
            plain.clear()
        }
        out += CreditSegment(text.substring(index, index + hit.name.length), hit)
        index += hit.name.length
    }
    if (plain.isNotEmpty()) out += CreditSegment(plain.toString())
    return out
}

private fun String.startsWithIgnoringCase(prefix: String, at: Int): Boolean =
    regionMatches(at, prefix, 0, prefix.length, ignoreCase = true)

/** What the app has learned about artists, from rows YouTube has already linked. */
object ArtistNameIndex {
    private val channels = ConcurrentHashMap<String, MutableSet<String>>()
    private val joiners = ConcurrentHashMap.newKeySet<String>()
    private val joinerTexts = ConcurrentHashMap.newKeySet<String>()
    private val joinerSightings = ConcurrentHashMap<String, Int>()

    /** Notes an artist YouTube linked, under the name it wrote. */
    fun record(refs: List<ArtistRef>) {
        refs.forEach { ref ->
            val name = normalizedArtistName(ref.name)
            val id = ref.browseId
            if (name.isEmpty() || id.isNullOrBlank()) return@forEach
            channels.computeIfAbsent(name) { ConcurrentHashMap.newKeySet() }.add(id)
        }
    }

    /** Notes the text that separated two credited artists on a line. */
    fun recordJoiners(segments: List<CreditSegment>) {
        val creditAt = segments.withIndex().filter { it.value.credit != null }.map { it.index }
        if (creditAt.size < 2) return
        val first = creditAt.first()
        val last = creditAt.last()
        for (index in first + 1..last) {
            val segment = segments[index]
            if (segment.credit != null) continue
            val key = normalizedArtistName(segment.text)
            if (key.isEmpty()) continue
            if (segment.text.any { it.isLetterOrDigit() }) {
                if (key.any { it.isWhitespace() } || key.any { it.isDigit() }) continue
                val seen = joinerSightings.merge(key, 1, Int::plus) ?: 1
                if (seen < JOINER_WORD_SIGHTINGS) continue
            }
            joiners.add(key)
            joinerTexts.add(segment.text.trim())
        }
    }

    /** The channel YouTube stated for [name], or null when it has never stated one or has. */
    fun lookup(name: String): String? {
        val ids = channels[normalizedArtistName(name)] ?: return null
        return ids.singleOrNull()
    }

    /** Whether [text] has been seen joining two credited names. */
    fun isJoiner(text: String): Boolean = normalizedArtistName(text) in joiners

    /** The joiners as they were written, for cutting a line up on them. */
    fun joinerTexts(): Set<String> = joinerTexts

    /** Forgets everything learned. */
    fun forget() {
        channels.clear()
        joiners.clear()
        joinerTexts.clear()
        joinerSightings.clear()
    }
}

/** Completes a byline's credits from what the app already knows. */
fun completeArtistCredits(
    line: String,
    stated: List<ArtistRef>,
): List<ArtistRef> {
    if (line.isBlank() || stated.isEmpty()) return stated
    val named = stated.filter { it.name.isNotBlank() }
    val segments = creditSegments(line, named.map { ArtistCredit(it.name, it.browseId) })
    ArtistNameIndex.recordJoiners(segments)

    val used = mutableSetOf<String>()
    named.forEach { ref -> ref.browseId?.let(used::add) }
    val cutter = fragmentCutter()
    val out = mutableListOf<ArtistRef>()
    val placed = mutableSetOf<String>()

    segments.forEach { segment ->
        val credit = segment.credit
        if (credit != null) {
            val ref = named.firstOrNull { it.name.equals(credit.name, ignoreCase = true) }
                ?: ArtistRef(credit.name, credit.browseId)
            if (placed.add(normalizedArtistName(ref.name))) out += ref
            return@forEach
        }
        fragmentsOf(segment.text, cutter).forEach { text ->
            if (ArtistNameIndex.isJoiner(text)) return@forEach
            val id = ArtistNameIndex.lookup(text) ?: return@forEach
            if (!used.add(id)) return@forEach
            if (placed.add(normalizedArtistName(text))) out += ArtistRef(name = text, browseId = id)
        }
    }

    named.forEach { ref ->
        if (placed.add(normalizedArtistName(ref.name))) out += ref
    }
    return out
}

/** The candidate names inside one stretch of a line that held no credit. */
private fun fragmentsOf(stretch: String, cutter: Regex): List<String> =
    stretch.split(cutter)
        .map { it.trim() }
        .filter { it.isNotEmpty() }

/** Everything a line is known to be joined by: the punctuation. */
private fun fragmentCutter(): Regex {
    val words = ArtistNameIndex.joinerTexts().filter { it.isNotBlank() }
    if (words.isEmpty()) return JOINER
    val anchored = words.map { word -> "(?:^|(?<=\\s))\\s*${Regex.escape(word)}\\s*(?=\\s|\$)" }
    return Regex((anchored + listOf(JOINER.pattern)).joinToString("|"), RegexOption.IGNORE_CASE)
}

/** The marks a byline joins credits and sections with, in every script. */
private val JOINER = Regex("""\s*,\s*|\s*，\s*|\s+&\s+|\s+＆\s+|\s*•\s*|\s*·\s*|\s*・\s*|\s*、\s*""")

/** The marks a byline joins credits and sections with. */
val CreditJoiner = JOINER

/** How many times a single unbroken word has to be seen between two credited names before. */
private const val JOINER_WORD_SIGHTINGS = 2

/** Every credited artist whose own page this track can open, in byline order. */
fun Song.openableArtists(): List<ArtistRef> {
    val out = LinkedHashMap<String, ArtistRef>()
    val names = HashSet<String>()

    fun add(name: String, browseId: String?) {
        val id = browseId?.takeIf { it.isNotBlank() } ?: return
        val key = normalizedArtistName(name).ifEmpty { id }
        if (out.containsKey(id) || !names.add(key)) return
        out[id] = ArtistRef(name = name, browseId = id)
    }

    artists.forEach { add(it.name, it.browseId) }
    artistId?.let { add(artist, it) }
    return out.values.toList()
}
