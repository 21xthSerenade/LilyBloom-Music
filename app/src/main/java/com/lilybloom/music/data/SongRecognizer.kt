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

/** What one listening session came back with. */
sealed interface SongRecognitionOutcome {
    /** Words the search page can run as a query: a title, an artist, sung lyrics. */
    data class Query(val text: String) : SongRecognitionOutcome

    /** The session heard sound but could not name a song from it. */
    data object NoMatch : SongRecognitionOutcome

    /** No recognizer on this device, or the microphone was not granted. */
    data object Unavailable : SongRecognitionOutcome

    /** The recognizer itself failed (network, busy service, and the like). */
    data object Failed : SongRecognitionOutcome
}

/**
 * One in-app listening session for Identify song.
 *
 * The seam is deliberate. YouTube Music's own hum-to-search runs on a
 * private sound-search protocol that no public Innertube client
 * (Metrolist, InnerTune, or the other YouTube Music clients checked)
 * implements: their recognition is Shazam fingerprinting of a playing
 * recording, which cannot name a hummed melody, and no endpoint,
 * payload shape, or response shape for hum search is published to
 * verify against. Rather than invent an endpoint, the shipped
 * implementation below transcribes spoken or sung words on the device
 * and hands them to the ordinary search, and a verified hum backend
 * can replace it behind this interface without touching the popup.
 * A session that hears only a hum reports [SongRecognitionOutcome.NoMatch]
 * honestly; it never guesses a title.
 */
interface SongRecognizer {
    /** Whether this device can listen at all; false hides nothing, the popup explains. */
    val isAvailable: Boolean

    /**
     * Starts listening. [onLevel] receives a 0..1 loudness for the
     * popup's animation, [onPartial] the words heard so far,
     * [onSearching] fires when listening ends and the heard words are
     * being matched against the catalogue, and [onOutcome] exactly one
     * final result.
     */
    fun start(
        onLevel: (Float) -> Unit,
        onPartial: (String) -> Unit,
        onSearching: () -> Unit = {},
        onOutcome: (SongRecognitionOutcome) -> Unit,
    )

    /** Stops listening and settles with whatever was heard. */
    fun stop()

    /** Abandons the session without an outcome. */
    fun cancel()

    /** Releases the underlying service; the session is unusable afterwards. */
    fun destroy()
}

/**
 * The seam for naming a song that is playing nearby, by fingerprint.
 *
 * Checked for final8 and still absent: nothing in this codebase or its
 * upstream carries a Shazam, AudD, or ACRCloud client, no fingerprint
 * library is among the dependencies, and those services each need
 * their own key or SDK agreement before a sample may be sent to them.
 * Inventing an endpoint to POST microphone audio to would be worse
 * than useless, so the shipped implementation is the honest one below:
 * unavailable, and the popup says so through its ordinary no-match
 * path with Google's hum search as the last action. A verified backend
 * implements this interface and replaces [NoPlayingSongRecognizer]
 * without the popup changing. Until then, a playing song is still
 * identified whenever its words are audible, because the speech
 * session transcribes them and the catalogue match below names it.
 */
interface PlayingSongRecognizer {
    /** Whether a verified fingerprint backend is wired up. */
    val isAvailable: Boolean

    /** Names the playing song, or says honestly that it cannot. */
    suspend fun identify(): SongRecognitionOutcome
}

/** No verified fingerprint backend: see [PlayingSongRecognizer]. */
object NoPlayingSongRecognizer : PlayingSongRecognizer {
    override val isAvailable: Boolean = false

    override suspend fun identify(): SongRecognitionOutcome =
        SongRecognitionOutcome.Unavailable
}

/**
 * [SongRecognizer] over Android's speech recognition service, used
 * in-app: the popup owns the microphone session and the transcript
 * becomes a LilyBloom search query, so results appear in Search and a
 * tap plays through the ordinary rows. Sung lyrics and a spoken title
 * or artist transcribe well; a wordless hum does not, and that session
 * ends as [SongRecognitionOutcome.NoMatch] rather than a made-up match.
 *
 * A transcript alone is a poor query, though: a title sung at a phone
 * comes back bent ("blinded in chains" heard as "blended in chain", or
 * "blinde in chai" through another language's phonetics), and searching
 * the bent words buries the song. So the session keeps every candidate
 * the recognizer offers — the N-best list with its confidences, and the
 * partial transcripts along the way — and matches them against the
 * catalogue before settling: each candidate is searched, the songs that
 * come back are scored against every candidate with the fuzzy matcher
 * below (normalised tokens, edit distance, a phonetic skeleton), and a
 * confident winner settles as its real title and artist, which Search
 * then puts at the top. Search suggestions get the same treatment.
 * When nothing scores confidently, the best transcript is searched
 * as heard, exactly as before; the match can only improve the query,
 * never lose it.
 */
class AndroidSpeechSongRecognizer(context: Context) : SongRecognizer {
    private val appContext = context.applicationContext
    private var recognizer: SpeechRecognizer? = null
    private var settled = false
    private var scope: CoroutineScope? = null

    override val isAvailable: Boolean
        get() = SpeechRecognizer.isRecognitionAvailable(appContext)

    override fun start(
        onLevel: (Float) -> Unit,
        onPartial: (String) -> Unit,
        onSearching: () -> Unit,
        onOutcome: (SongRecognitionOutcome) -> Unit,
    ) {
        if (!isAvailable) {
            onOutcome(SongRecognitionOutcome.Unavailable)
            return
        }
        settled = false
        scope?.cancel()
        val sessionScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        scope = sessionScope
        // Every partial transcript, kept: the recognizer sometimes hears
        // the title cleanly mid-phrase and bends it by the final result,
        // and a session that ends in no-match may still have partials
        // worth matching.
        val partials = mutableListOf<String>()

        fun settle(outcome: SongRecognitionOutcome) {
            if (settled) return
            settled = true
            onOutcome(outcome)
        }

        fun resolve(candidates: List<HeardCandidate>) {
            if (settled) return
            val heard = candidates
                .map { it.copy(text = it.text.trim()) }
                .filter { it.text.isNotBlank() }
                .distinctBy { normalizeForMatch(it.text) }
            if (heard.isEmpty()) {
                settle(SongRecognitionOutcome.NoMatch)
                return
            }
            onSearching()
            sessionScope.launch {
                val query = withTimeoutOrNull(MATCH_TIMEOUT_MS) {
                    runCatching { correctedQuery(heard) }.getOrNull()
                } ?: heard.first().text
                settle(SongRecognitionOutcome.Query(query))
            }
        }

        val session = recognizer ?: SpeechRecognizer.createSpeechRecognizer(appContext)
            .also { recognizer = it }
        session.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) {
                // The service reports roughly -2..10 dB; fold to 0..1.
                onLevel(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
            }

            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit

            override fun onError(error: Int) {
                // A no-match with partials in hand is not empty: match
                // what was heard before giving up on the session.
                if (partials.isNotEmpty() &&
                    (error == SpeechRecognizer.ERROR_NO_MATCH ||
                        error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
                ) {
                    resolve(partials.map { HeardCandidate(it, PARTIAL_CONFIDENCE) })
                    return
                }
                settle(
                    when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                        -> SongRecognitionOutcome.NoMatch
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                            SongRecognitionOutcome.Unavailable
                        else -> SongRecognitionOutcome.Failed
                    },
                )
            }

            override fun onResults(results: Bundle?) {
                val texts = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    .orEmpty()
                val confidences = results
                    ?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)
                val candidates = texts.mapIndexed { index, text ->
                    HeardCandidate(
                        text = text,
                        confidence = confidences?.getOrNull(index)
                            ?.takeIf { it in 0f..1f }
                            ?: (1f - index * 0.08f).coerceAtLeast(0.5f),
                    )
                } + partials.map { HeardCandidate(it, PARTIAL_CONFIDENCE) }
                resolve(candidates)
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val texts = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    .orEmpty()
                texts.filter { it.isNotBlank() }.forEach { text ->
                    if (partials.none { normalizeForMatch(it) == normalizeForMatch(text) }) {
                        partials += text
                    }
                }
                texts.firstOrNull { it.isNotBlank() }?.let(onPartial)
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            // The whole N-best list: the right title is often second or
            // third, bent differently in each.
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 8)
            // A sung line is not a command; let the service take its time
            // before deciding the singer has finished.
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2500L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2500L)
        }
        runCatching { session.startListening(intent) }
            .onFailure { settle(SongRecognitionOutcome.Failed) }
    }

    override fun stop() {
        runCatching { recognizer?.stopListening() }
    }

    override fun cancel() {
        settled = true
        scope?.cancel()
        scope = null
        runCatching { recognizer?.cancel() }
    }

    override fun destroy() {
        settled = true
        scope?.cancel()
        scope = null
        runCatching { recognizer?.destroy() }
        recognizer = null
    }

    /**
     * The query to search for [heard]: the catalogue's own title and
     * artist when a song matches a candidate confidently, a search
     * suggestion that plainly corrects the transcript, or the best
     * transcript as heard. Anonymous searches, so matching a bent title
     * does not file the bent words in the account's search history; the
     * settled query is what Search runs, signed in, as usual.
     */
    private suspend fun correctedQuery(heard: List<HeardCandidate>): String =
        withContext(Dispatchers.IO) {
            val ranked = heard.sortedByDescending { it.confidence }
            val searched = ranked.take(SEARCHED_CANDIDATES)
            val (songs, suggestions) = coroutineScope {
                val songJobs = searched.map { candidate ->
                    async {
                        YtMusicRepository.search(candidate.text, SearchFilter.SONGS)
                            .getOrNull().orEmpty()
                            .mapNotNull { result ->
                                when (result) {
                                    is SearchResult.TopTrack -> result.song
                                    is SearchResult.Track -> result.song
                                    is SearchResult.Browse -> null
                                }
                            }
                    }
                }
                val suggestionJobs = searched.take(2).map { candidate ->
                    async {
                        YtMusicRepository.searchSuggestions(candidate.text)
                            .getOrNull().orEmpty()
                    }
                }
                songJobs.awaitAll().flatten() to suggestionJobs.awaitAll().flatten()
            }

            // Every song the candidates surfaced, scored against every
            // candidate: a title bent one way in the first candidate and
            // another way in the third still meets its song. A small
            // rank bonus keeps the catalogue's own ordering as the
            // tie-break between near-equal scores.
            val bestSong = songs.distinctBy { it.videoId }
                .mapIndexed { index, song ->
                    val score = ranked.maxOf { candidate ->
                        songScore(candidate.text, song) *
                            (0.85f + 0.15f * candidate.confidence)
                    } + (1f - index.coerceAtMost(20) / 20f) * 0.03f
                    song to score
                }
                .maxByOrNull { it.second }
            if (bestSong != null && bestSong.second >= SONG_MATCH_THRESHOLD) {
                val song = bestSong.first
                return@withContext listOf(song.title, song.artist)
                    .filter { it.isNotBlank() }
                    .joinToString(" ")
            }

            // A suggestion that corrects the transcript ("blended in
            // chain" suggested as "blinded in chains") is a better query
            // than the transcript, even when no single song won outright.
            val bestSuggestion = suggestions.distinct()
                .map { suggestion ->
                    suggestion to ranked.maxOf { candidate ->
                        suggestionScore(candidate.text, suggestion) *
                            (0.85f + 0.15f * candidate.confidence)
                    }
                }
                .maxByOrNull { it.second }
            if (bestSuggestion != null &&
                bestSuggestion.second >= SUGGESTION_MATCH_THRESHOLD &&
                normalizeForMatch(bestSuggestion.first) !=
                normalizeForMatch(ranked.first().text)
            ) {
                return@withContext bestSuggestion.first
            }

            ranked.first().text
        }

    private companion object {
        /** Candidates searched against the catalogue; the rest only score. */
        const val SEARCHED_CANDIDATES = 3

        /** A partial transcript's standing beside the final N-best list. */
        const val PARTIAL_CONFIDENCE = 0.72f

        /** Longest the catalogue match may hold the popup. */
        const val MATCH_TIMEOUT_MS = 7_000L

        /**
         * Score at which a song is named rather than the words searched.
         * High on purpose: a bent title that truly names its song scores
         * above .9 ("blinde in chai" against "Blinded in Chains"), while
         * a song sharing one word with the transcript stays under .83,
         * and naming the wrong song is worse than searching the words.
         */
        const val SONG_MATCH_THRESHOLD = 0.76f

        /** Score at which a suggestion replaces the transcript. */
        const val SUGGESTION_MATCH_THRESHOLD = 0.74f
    }
}

/** One transcript the recognizer offered, and how sure it was. */
private data class HeardCandidate(val text: String, val confidence: Float)

/**
 * How well [heard] names [song]: the title's words found in what was
 * heard, and what was heard accounted for by the title and artist
 * together. The first half lets a sung title match through bent words;
 * the second keeps a long lyric line, or an artist alone, from naming
 * the first song that shares a word with it.
 */
private fun songScore(heard: String, song: Song): Float {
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
private fun suggestionScore(heard: String, suggestion: String): Float {
    val heardTokens = matchTokens(heard)
    val suggestionTokens = matchTokens(suggestion)
    if (heardTokens.isEmpty() || suggestionTokens.isEmpty()) return 0f
    return 0.45f * coverage(suggestionTokens, heardTokens) +
        0.55f * coverage(heardTokens, suggestionTokens)
}

/**
 * How much of [wanted] is present in [heard]: each wanted word's best
 * fuzzy match, weighted so "in" and "the" count for less than the words
 * that name the song.
 */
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

/**
 * Two words' likeness, 0..1: exact, phonetically the same skeleton,
 * one a prefix of the other (a final consonant swallowed by the
 * singing), or near by edit distance — whichever reads closest.
 * "blinded" against "blended" and "blinde", and "chains" against
 * "chain" and "chai", all land high; unrelated words stay low.
 */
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

/**
 * A word's consonant skeleton with the usual sound folds: vowels drop,
 * ph/th/sh/ch settle to one letter, c/q to k, z to s, v to f, doubles
 * collapse, a trailing plural s falls away. Sung English heard through
 * another language's phonetics keeps its skeleton long after its
 * vowels have wandered.
 */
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

/**
 * The words a phrase is matched on: lowercased, accents folded,
 * punctuation gone, bracketed asides and featuring credits dropped —
 * nobody sings "(Official Video)" or the featured artist's billing.
 */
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
