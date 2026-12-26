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

/** One in-app listening session for Identify song. */
interface SongRecognizer {
    /** Whether this device can listen at all; false hides nothing, the popup explains. */
    val isAvailable: Boolean

    /** Starts listening. */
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

/** The seam for naming a song that is playing nearby, by fingerprint. */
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

/** [SongRecognizer] over Android's speech recognition service. */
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
                onLevel(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
            }

            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit

            override fun onError(error: Int) {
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
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 8)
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

    /** The query to search for [heard]: the catalogue's own title and artist when a song. */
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

        /** Score at which a song is named rather than the words searched. */
        const val SONG_MATCH_THRESHOLD = 0.76f

        /** Score at which a suggestion replaces the transcript. */
        const val SUGGESTION_MATCH_THRESHOLD = 0.74f
    }
}
