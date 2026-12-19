package com.lilybloom.music.data

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.util.Locale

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
     * popup's animation, [onPartial] the words heard so far, and
     * [onOutcome] exactly one final result.
     */
    fun start(
        onLevel: (Float) -> Unit,
        onPartial: (String) -> Unit,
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
 * [SongRecognizer] over Android's speech recognition service, used
 * in-app: the popup owns the microphone session and the transcript
 * becomes a LilyBloom search query, so results appear in Search and a
 * tap plays through the ordinary rows. Sung lyrics and a spoken title
 * or artist transcribe well; a wordless hum does not, and that session
 * ends as [SongRecognitionOutcome.NoMatch] rather than a made-up match.
 */
class AndroidSpeechSongRecognizer(context: Context) : SongRecognizer {
    private val appContext = context.applicationContext
    private var recognizer: SpeechRecognizer? = null
    private var settled = false

    override val isAvailable: Boolean
        get() = SpeechRecognizer.isRecognitionAvailable(appContext)

    override fun start(
        onLevel: (Float) -> Unit,
        onPartial: (String) -> Unit,
        onOutcome: (SongRecognitionOutcome) -> Unit,
    ) {
        if (!isAvailable) {
            onOutcome(SongRecognitionOutcome.Unavailable)
            return
        }
        settled = false
        fun settle(outcome: SongRecognitionOutcome) {
            if (settled) return
            settled = true
            onOutcome(outcome)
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
                val heard = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull { it.isNotBlank() }
                    ?.trim()
                settle(
                    if (heard.isNullOrEmpty()) {
                        SongRecognitionOutcome.NoMatch
                    } else {
                        SongRecognitionOutcome.Query(heard)
                    },
                )
            }

            override fun onPartialResults(partialResults: Bundle?) {
                partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull { it.isNotBlank() }
                    ?.let(onPartial)
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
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
        runCatching { recognizer?.cancel() }
    }

    override fun destroy() {
        settled = true
        runCatching { recognizer?.destroy() }
        recognizer = null
    }
}
