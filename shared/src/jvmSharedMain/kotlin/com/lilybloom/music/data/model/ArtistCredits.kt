package com.lilybloom.music.data.model

import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** Folds a name to the form two spellings of one artist have in common. Why this is not
 * [com.lilybloom.music.data.canvas.normalizeForMatch] */
fun normalizedArtistName(raw: String): String =
    Normalizer.normalize(raw, Normalizer.Form.NFD)
        .replace(COMBINING_MARKS, "")
        .lowercase(Locale.ROOT)
        .replace(REPEATED_SPACE, " ")
        .trim()

/** The marks a locale puts on its letters, which do not change who wrote them. */
private val COMBINING_MARKS = Regex("\\p{InCombiningDiacriticalMarks}+")

private val REPEATED_SPACE = Regex("\\s+")

/** Whether a search result is the artist that was asked for, exactly. The rule
 * [YtMusicRepository.findArtistPageId] applies, kept here so it can be read and tested on its own
 * rather than only through a network call. */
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

/** One stretch of the credit line as it will be drawn: either a credit, which can be tapped, or
 * plain text — the punctuation between credits — which cannot. */
data class CreditSegment(
    val text: String,
    val credit: ArtistCredit? = null,
)

/** Cuts [text] into the stretches it is drawn from, marking each place where a credited name
 * begins. */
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
        // The line's own spelling of the name, not the credit's: matching
        // ignores case so that two spellings of one artist are one artist, but
        // what is drawn is still what the line said.
        out += CreditSegment(text.substring(index, index + hit.name.length), hit)
        index += hit.name.length
    }
    if (plain.isNotEmpty()) out += CreditSegment(plain.toString())
    return out
}

private fun String.startsWithIgnoringCase(prefix: String, at: Int): Boolean =
    regionMatches(at, prefix, 0, prefix.length, ignoreCase = true)

/** What the app has learned about artists, from rows YouTube has already linked. Why this exists */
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

    /** Notes the text that separated two credited artists on a line. Only ever called with the
     * stretches [creditSegments] left plain *between* two credits. A mark is believed on sight. */
    fun recordJoiners(segments: List<CreditSegment>) {
        val creditAt = segments.withIndex().filter { it.value.credit != null }.map { it.index }
        if (creditAt.size < 2) return
        val first = creditAt.first()
        val last = creditAt.last()
        for (index in first + 1..last) {
            val segment = segments[index]
            if (segment.credit != null) continue
            // Only what could be punctuation. A stretch holding an unlinked name
            // arrives wrapped in whatever sits around it — `", White 2115, "`,
            // `・中島美嘉・` — and learning that as a joiner would rule out the
            // very name it is meant to let through.
            val key = normalizedArtistName(segment.text)
            if (key.isEmpty()) continue
            // Punctuation is a joiner on sight. A *word* is not, because one unlinked name sitting
            // between two linked credits looks exactly like one — in any script, not only in the
            // Latin one. `White 2115` is excluded by its digit and a space.
            if (segment.text.any { it.isLetterOrDigit() }) {
                // More than one word is a phrase, not a joiner: `and Mata`
                // has a name in it and must never be learned as punctuation.
                if (key.any { it.isWhitespace() } || key.any { it.isDigit() }) continue
                val seen = joinerSightings.merge(key, 1, Int::plus) ?: 1
                if (seen < JOINER_WORD_SIGHTINGS) continue
            }
            joiners.add(key)
            joinerTexts.add(segment.text.trim())
        }
    }

    /**
     * The channel YouTube stated for [name], or null when it has never stated
     * one or has stated more than one.
     */
    fun lookup(name: String): String? {
        val ids = channels[normalizedArtistName(name)] ?: return null
        return ids.singleOrNull()
    }

    /** Whether [text] has been seen joining two credited names. */
    fun isJoiner(text: String): Boolean = normalizedArtistName(text) in joiners

    /** The joiners as they were written, for cutting a line up on them. [joiners] is keyed by the
     * folded form, which has lost the punctuation, so it cannot be used to split a line - the word
     * has to be cut on as written. */
    fun joinerTexts(): Set<String> = joinerTexts

    /** Forgets everything learned. A test seam, so that one test cannot lean on rows another one
     * happened to parse first. Nothing in the app needs it: what is learnt is who an artist is,
     * which does not change with the account signed in. */
    fun forget() {
        channels.clear()
        joiners.clear()
        joinerTexts.clear()
        joinerSightings.clear()
    }
}

/** Completes a byline's credits from what the app already knows. A name the source mentioned but
 * did not link gets the channel another row stated for that same name — and nothing else. */
fun completeArtistCredits(
    line: String,
    stated: List<ArtistRef>,
): List<ArtistRef> {
    if (line.isBlank() || stated.isEmpty()) return stated
    val named = stated.filter { it.name.isNotBlank() }
    val segments = creditSegments(line, named.map { ArtistCredit(it.name, it.browseId) })
    ArtistNameIndex.recordJoiners(segments)

    // A channel already spent, so two names resolving to one artist is not
    // printed as two credits pointing at the same page.
    val used = mutableSetOf<String>()
    named.forEach { ref -> ref.browseId?.let(used::add) }
    val cutter = fragmentCutter()
    val out = mutableListOf<ArtistRef>()
    val placed = mutableSetOf<String>()

    // Walked in the order the line reads, not in the order the source linked the
    // names: a credit recovered from an earlier row has to land where the reader
    // sees it, between the credits either side of it.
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

    // A credit the line never mentioned is still a credit the source stated, so
    // it is kept rather than dropped — there is nowhere in the line to put it.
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

/**
 * Everything a line is known to be joined by: the punctuation, plus the words
 * [ArtistNameIndex] has watched sit between two credited names.
 */
private fun fragmentCutter(): Regex {
    val words = ArtistNameIndex.joinerTexts().filter { it.isNotBlank() }
    if (words.isEmpty()) return JOINER
    // A learned word is only ever a joiner when it stands alone between two
    // spaces, so the cut has to be anchored there. Cutting on the bare letters
    // would cut names in half — a learned `et` splits `Beta` into `B` and `a`,
    // and a learned `a` splits every name it appears in.
    val anchored = words.map { word -> "(?:^|(?<=\\s))\\s*${Regex.escape(word)}\\s*(?=\\s|\$)" }
    return Regex((anchored + listOf(JOINER.pattern)).joinToString("|"), RegexOption.IGNORE_CASE)
}

/** The marks a byline joins credits and sections with, in every script. The comma and its
 * full-width form, both ampersands, the bullet and the middle dot, and the three marks Japanese
 * and Chinese bylines use: `・`, `、` and `，`. */
private val JOINER = Regex("""\s*,\s*|\s*，\s*|\s+&\s+|\s+＆\s+|\s*•\s*|\s*·\s*|\s*・\s*|\s*、\s*""")

/** The marks a byline joins credits and sections with, for callers that cut a credit line
 * themselves. */
val CreditJoiner = JOINER

/** How many times a single unbroken word has to be seen between two credited names before it is
 * believed to be what joins them. */
private const val JOINER_WORD_SIGHTINGS = 2

/** Every credited artist whose own page this track can open, in byline order. [Song.artists]
 * carries a channel per name where the row stated one, which is what lets a collaboration offer
 * each credit rather than only the lead. */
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
    // The lead is often the only credit a row states, and the only one with a
    // channel. It comes last so a complete credit list keeps its own order.
    artistId?.let { add(artist, it) }
    return out.values.toList()
}
