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
