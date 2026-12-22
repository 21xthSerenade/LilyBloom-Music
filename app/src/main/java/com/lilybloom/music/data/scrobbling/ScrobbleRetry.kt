package com.lilybloom.music.data.scrobbling

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.lilybloom.music.data.DebugLog as Log
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.settings.AppSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.TimeUnit

/** The Android half of durable scrobbling. */
object ScrobbleRetry {
    private const val TAG = "ScrobbleRetry"
    private const val PREFS_NAME = "lilybloom_scrobble_outbox"
    private const val PREF_KEY = "pending"
    private const val WORK_NAME = "scrobble-outbox"
    private const val RETRY_BACKOFF_SECONDS = 30L

    /** Its own scope: delivery must outlive a service being torn down. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var outbox: ScrobbleOutbox? = null

    @Volatile
    private var appContext: Context? = null

    /** Called once from [com.lilybloom.music.LilyBloomApplication]. */
    fun install(context: Context) {
        appContext = context.applicationContext
        if (outbox == null) {
            synchronized(this) {
                if (outbox == null) outbox = ScrobbleOutbox(SharedPreferencesStore(context.applicationContext))
            }
        }
    }

    private fun requireOutbox(): ScrobbleOutbox? {
        val existing = outbox
        if (existing != null) return existing
        val context = appContext ?: return null
        install(context)
        return outbox
    }

    /** The account a queued Last.fm listen belongs to, or "" when signed out. */
    fun lastFmAccount(): String {
        val username = AppSettings.lastfmUsername.value.trim()
        if (username.isNotEmpty()) return "lastfm:$username"
        val sessionKey = AppSettings.lastfmSessionKey.value
        return if (sessionKey.isBlank()) "" else "lastfm:${ScrobbleOutbox.fingerprint(sessionKey)}"
    }

    /** The account a queued ListenBrainz listen belongs to, or "" when signed out. */
    fun listenBrainzAccount(): String {
        val token = AppSettings.listenBrainzToken.value
        return if (token.isBlank()) "" else "listenbrainz:${ScrobbleOutbox.fingerprint(token)}"
    }

    /** The account a queued Resonance listen belongs to, or "" when unconfigured. */
    fun resonanceAccount(): String {
        val server = ResonanceManager.normalizeServer(AppSettings.resonanceServer.value)
        val username = AppSettings.resonanceUsername.value.trim()
        val apiKey = AppSettings.resonanceApiKey.value
        if (server.isEmpty() || username.isEmpty() || apiKey.isBlank()) return ""
        return "resonance:${ScrobbleOutbox.fingerprint("$server\u0000$username\u0000$apiKey")}"
    }

    /** Queues one Last.fm scrobble, then starts delivery. */
    suspend fun submitLastFm(
        artist: String,
        track: String,
        album: String?,
        durationSeconds: Int?,
        timestampSeconds: Long,
    ) {
        val account = lastFmAccount()
        val box = requireOutbox()
        if (account.isBlank() || box == null) return
        val queued =
            withContext(Dispatchers.IO) {
                box.enqueue(
                    PendingScrobble(
                        provider = ScrobbleProvider.LASTFM,
                        account = account,
                        artist = artist,
                        track = track,
                        album = album,
                        durationSeconds = durationSeconds,
                        timestampSeconds = timestampSeconds,
                        listenedAtSeconds = timestampSeconds,
                        startMs = timestampSeconds * 1000L,
                        endMs = timestampSeconds * 1000L,
                    ),
                )
            }
        if (queued) flushAsync() else scheduleRetry()
    }

    /** Queues one finished ListenBrainz listen, then starts delivery. */
    suspend fun submitListenBrainz(
        song: Song,
        startMs: Long,
        endMs: Long,
        durationMs: Long?,
        primaryArtistOnly: Boolean,
    ) {
        val account = listenBrainzAccount()
        val box = requireOutbox()
        if (account.isBlank() || box == null) return
        val artist = if (primaryArtistOnly) song.artist.primaryArtist() else song.artist
        val durationSeconds = durationMs?.takeIf { it > 0 }?.div(1000)?.toInt()
        val listenedAt = clampListenedAt(startMs / 1000L)
        val queued =
            withContext(Dispatchers.IO) {
                box.enqueue(
                    PendingScrobble(
                        provider = ScrobbleProvider.LISTENBRAINZ,
                        account = account,
                        artist = artist,
                        track = song.title,
                        album = song.albumName,
                        durationSeconds = durationSeconds,
                        timestampSeconds = listenedAt,
                        listenedAtSeconds = listenedAt,
                        startMs = startMs,
                        endMs = endMs,
                    ),
                )
            }
        if (queued) flushAsync() else scheduleRetry()
    }

    /** Queues one finished Resonance listen, then starts delivery. */
    suspend fun submitResonance(
        song: Song,
        startMs: Long,
        endMs: Long,
        durationMs: Long?,
        primaryArtistOnly: Boolean,
    ) {
        val account = resonanceAccount()
        val box = requireOutbox()
        if (account.isBlank() || box == null) return
        val artist = if (primaryArtistOnly) song.artist.primaryArtist() else song.artist
        val durationSeconds = durationMs?.takeIf { it > 0 }?.div(1000)?.toInt()
        val listenedAt = clampListenedAt(startMs / 1000L)
        val queued =
            withContext(Dispatchers.IO) {
                box.enqueue(
                    PendingScrobble(
                        provider = ScrobbleProvider.RESONANCE,
                        account = account,
                        artist = artist,
                        track = song.title,
                        album = song.albumName,
                        durationSeconds = durationSeconds,
                        timestampSeconds = listenedAt,
                        listenedAtSeconds = listenedAt,
                        startMs = startMs,
                        endMs = endMs,
                    ),
                )
            }
        if (queued) flushAsync() else scheduleRetry()
    }

    /** Starts a delivery pass without blocking the caller. */
    fun flushAsync() {
        scope.launch { flush() }
    }

    /** Delivers everything that is due, then schedules whatever is left. */
    suspend fun flush() {
        val box = requireOutbox() ?: return
        val scrobblingAvailable = AppSettings.scrobblingAvailable
        val lastFm =
            if (scrobblingAvailable && AppSettings.lastfmScrobbleEnabled.value) lastFmAccount() else ""
        val listenBrainz =
            if (scrobblingAvailable && AppSettings.listenBrainzEnabled.value) listenBrainzAccount() else ""
        val resonance =
            if (scrobblingAvailable && AppSettings.resonanceEnabled.value) resonanceAccount() else ""
        val accounts =
            buildSet {
                if (lastFm.isNotBlank()) add(lastFm)
                if (listenBrainz.isNotBlank()) add(listenBrainz)
                if (resonance.isNotBlank()) add(resonance)
            }

        withContext(Dispatchers.IO) { box.retainAccounts(accounts) }
        if (accounts.isEmpty()) return

        val result =
            box.drain(accounts) { event ->
                deliver(event)
            }
        if (result.sent > 0 || result.dropped > 0) {
            Log.d(TAG, "scrobble drain: sent=${result.sent} dropped=${result.dropped} retrying=${result.retrying}")
        }
        if (result.remaining > 0) scheduleRetry()
    }

    /** Number of listens still waiting, for diagnostics. */
    fun pendingCount(): Int = requireOutbox()?.pendingCount() ?: 0

    /** Sign-out: the listens belong to the account that just left. */
    fun clearLastFm() {
        requireOutbox()?.clearProvider(ScrobbleProvider.LASTFM)
    }

    fun clearListenBrainz() {
        requireOutbox()?.clearProvider(ScrobbleProvider.LISTENBRAINZ)
    }

    fun clearResonance() {
        requireOutbox()?.clearProvider(ScrobbleProvider.RESONANCE)
    }

    fun clearAll() {
        requireOutbox()?.let {
            it.clearProvider(ScrobbleProvider.LASTFM)
            it.clearProvider(ScrobbleProvider.LISTENBRAINZ)
            it.clearProvider(ScrobbleProvider.RESONANCE)
        }
    }

    private suspend fun deliver(event: PendingScrobble): ScrobbleDelivery =
        when (event.provider) {
            ScrobbleProvider.LASTFM ->
                LastFM
                    .scrobble(
                        artist = event.artist,
                        track = event.track,
                        timestamp = event.timestampSeconds,
                        album = event.album,
                        duration = event.durationSeconds,
                    ).fold(
                        onSuccess = { ScrobbleDelivery.Sent },
                        onFailure = { classifyLastFm(it) },
                    )

            ScrobbleProvider.LISTENBRAINZ -> {
                val token = AppSettings.listenBrainzToken.value
                if (token.isBlank()) {
                    ScrobbleDelivery.Permanent("signed out")
                } else {
                    val code =
                        ListenBrainzManager.submitListen(
                            token = token,
                            artist = event.artist,
                            track = event.track,
                            album = event.album,
                            durationSeconds = event.durationSeconds,
                            startMs = event.startMs,
                            endMs = event.endMs,
                            listenedAtSeconds = event.listenedAtSeconds,
                        )
                    classifyListenBrainz(code)
                }
            }

            ScrobbleProvider.RESONANCE -> {
                val server = AppSettings.resonanceServer.value
                val username = AppSettings.resonanceUsername.value
                val apiKey = AppSettings.resonanceApiKey.value
                if (!ResonanceManager.isConfigured(server, username, apiKey)) {
                    ScrobbleDelivery.Permanent("signed out")
                } else {
                    val code =
                        ResonanceManager.submitListen(
                            server = server,
                            username = username,
                            apiKey = apiKey,
                            artist = event.artist,
                            track = event.track,
                            album = event.album,
                            durationMs = (event.durationSeconds ?: 0).coerceAtLeast(0) * 1000L,
                            listenedAtSeconds = event.listenedAtSeconds,
                        )
                    classifyResonance(code)
                }
            }
        }

    /** Turns a Last.fm failure into a retry decision. */
    internal fun classifyLastFm(failure: Throwable): ScrobbleDelivery {
        val code = (failure as? LastFM.LastFmException)?.code
        val reason = failure.message ?: failure::class.java.simpleName
        return when {
            code == null -> ScrobbleDelivery.Transient(reason)
            code == 29 || code == 429 -> ScrobbleDelivery.Transient("rate limited", RETRY_AFTER_RATE_LIMIT_MS)
            code == 408 || code in 500..599 -> ScrobbleDelivery.Transient(reason)
            code == 8 || code == 11 || code == 16 -> ScrobbleDelivery.Transient(reason)
            code == 4 || code == 9 || code == 10 || code == 13 || code == 26 ->
                ScrobbleDelivery.Permanent(reason)
            code in 400..499 -> ScrobbleDelivery.Permanent(reason)
            else -> ScrobbleDelivery.Permanent(reason)
        }
    }

    /** Turns an HTTP status into a retry decision for ListenBrainz. */
    internal fun classifyListenBrainz(code: Int): ScrobbleDelivery =
        when {
            code in 200..299 -> ScrobbleDelivery.Sent
            code == ListenBrainzManager.HTTP_TRANSPORT_FAILURE -> ScrobbleDelivery.Transient("no response")
            code == 429 -> ScrobbleDelivery.Transient("rate limited", RETRY_AFTER_RATE_LIMIT_MS)
            code == 401 || code == 403 -> ScrobbleDelivery.Permanent("token rejected")
            code == 408 || code in 500..599 -> ScrobbleDelivery.Transient("HTTP $code")
            code in 400..499 -> ScrobbleDelivery.Permanent("HTTP $code")
            else -> ScrobbleDelivery.Transient("HTTP $code")
        }

    /** Turns a Resonance HTTP status into a retry decision. */
    internal fun classifyResonance(code: Int): ScrobbleDelivery =
        when {
            code in 200..299 -> ScrobbleDelivery.Sent
            code == ResonanceManager.HTTP_TRANSPORT_FAILURE -> ScrobbleDelivery.Transient("no response")
            code == 429 -> ScrobbleDelivery.Transient("rate limited", RETRY_AFTER_RATE_LIMIT_MS)
            code == 401 || code == 403 || code == 404 -> ScrobbleDelivery.Permanent("credential rejected")
            code == 408 || code in 500..599 -> ScrobbleDelivery.Transient("HTTP $code")
            code in 400..499 -> ScrobbleDelivery.Permanent("HTTP $code")
            else -> ScrobbleDelivery.Transient("HTTP $code")
        }

    private fun scheduleRetry() {
        val context = appContext ?: return
        val request =
            OneTimeWorkRequestBuilder<ScrobbleRetryWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, RETRY_BACKOFF_SECONDS, TimeUnit.SECONDS)
                .build()
        runCatching {
            WorkManager
                .getInstance(context)
                .enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.KEEP, request)
        }.onFailure { Log.w(TAG, "could not schedule scrobble retry: ${it.message}") }
    }

    /** Nothing before 2005 is a real listen start. */
    private fun clampListenedAt(seconds: Long): Long {
        if (seconds >= MIN_LISTEN_TIMESTAMP) return seconds
        return System.currentTimeMillis() / 1000L
    }

    private const val MIN_LISTEN_TIMESTAMP = 1_033_430_400L
    private const val RETRY_AFTER_RATE_LIMIT_MS = 15 * 60 * 1000L

    private class SharedPreferencesStore(
        context: Context,
    ) : ScrobbleStore {
        private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        override fun read(): String? = prefs.getString(PREF_KEY, null)

        override fun write(text: String) {
            prefs.edit().putString(PREF_KEY, text).commit()
        }
    }
}

/** WorkManager's wake-up call for a queue that still has listens in it. */
class ScrobbleRetryWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        ScrobbleRetry.install(applicationContext)
        return try {
            ScrobbleRetry.flush()
            if (ScrobbleRetry.pendingCount() > 0) Result.retry() else Result.success()
        } catch (cancellation: kotlinx.coroutines.CancellationException) {
            throw cancellation
        } catch (failure: IOException) {
            Result.retry()
        }
    }
}
