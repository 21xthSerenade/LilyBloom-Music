package com.lilybloom.music.data

import kotlinx.coroutines.cancel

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
