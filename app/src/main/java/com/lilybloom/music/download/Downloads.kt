package com.lilybloom.music.download

import android.os.SystemClock
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.lilybloom.music.data.DebugLog as Log
import androidx.core.content.ContextCompat
import androidx.work.BackoffPolicy
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.lilybloom.music.data.innertube.StreamResolver
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.DownloadQuality
import com.lilybloom.music.data.sources.SourceRegistry
import com.lilybloom.music.data.sources.SourceResolver
import com.lilybloom.music.data.sources.SourceStream
import com.lilybloom.music.data.sources.StreamFormat
import com.lilybloom.music.data.sources.TrackMatcher
import com.lilybloom.music.playback.AudioCache
import kotlin.coroutines.ContinuationInterceptor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.OutputStream
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Where a track is between "not on this device" and "on it". */
sealed interface DownloadState {

    /** Accepted, waiting for the one in front of it. */
    data object Queued : DownloadState

    /** [fraction] is 0f until the length is known, which is the first thing asked for. */
    data class Running(val fraction: Float) : DownloadState

    data class Failed(val reason: String) : DownloadState
}

/** The download queue, and the record of what came out of it. Split deliberately into two pieces of
 * state that look similar and behave nothing alike. */
object Downloads {

    private const val TAG = "LilyBloom Music"
    private const val KEY_SAVED_METADATA = "downloaded_tracks_metadata"
    private const val KEY_SAVED_COLLECTIONS = "downloaded_collections"
    private const val KEY_PENDING_JOBS = "pending_download_jobs_v1"
    private const val RECOVERY_WORK = "download-recovery"
    private const val RECOVERY_PERIODIC_WORK = "download-recovery-periodic"

    private lateinit var prefs: SharedPreferences
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = MapSerializer(String.serializer(), String.serializer())
    private val metadataSerializer = MapSerializer(String.serializer(), SavedSongMetadata.serializer())
    private val collectionSerializer = MapSerializer(String.serializer(), SavedCollection.serializer())

    private val _active = MutableStateFlow<Map<String, DownloadState>>(emptyMap())
    val active: StateFlow<Map<String, DownloadState>> = _active.asStateFlow()

    /** Ids asked for as part of a release's own download tap, by the browseId that was tapped.
     * [active] is one flat map for the whole app — a track queued from one release is still the
     * same row if it happens to sit in another release too, and correctly so. */
    private val _requested = MutableStateFlow<Map<String, Set<String>>>(emptyMap())
    val requested: StateFlow<Map<String, Set<String>>> = _requested.asStateFlow()

    /** Record that [videoIds] were asked for as [browseId]'s own release. */
    fun markRequested(browseId: String, videoIds: Collection<String>) {
        if (videoIds.isEmpty()) return
        _requested.update { it + (browseId to (it[browseId].orEmpty() + videoIds)) }
    }

    private val pendingJobs = LinkedHashMap<String, PendingDownload>()

    private val _saved = MutableStateFlow<Map<String, String>>(emptyMap())

    /** videoId to the uri of the file saved for it. */
    val saved: StateFlow<Map<String, String>> = _saved.asStateFlow()

    private val _savedMetadata = MutableStateFlow<Map<String, SavedSongMetadata>>(emptyMap())

    private val _collections = MutableStateFlow<Map<String, SavedCollection>>(emptyMap())

    /** The releases that were downloaded *as* releases, by the id they were asked for under. Read
     * by the Downloads page so a batch download reads back as the thing that was tapped. */
    val collections: StateFlow<Map<String, SavedCollection>> = _collections.asStateFlow()

    /** Waiting, in the order asked for. Guarded by [lock]. */
    private val pending = LinkedHashMap<String, Song>()

    private val lock = Any()

    /** The tracks taken off the queue and not yet finished, to the job fetching each — null in the
     * gap between a worker claiming a track and its job existing. */
    private val running = LinkedHashMap<String, Job?>()

    /** Where the decision to accept a download is made. Deliberately not the caller's thread, which
     * is the UI thread for every tap. */
    private val enqueueScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Exposed so a regression test can prove enqueue never moves work back to Main. */
    internal val enqueueDispatcher: CoroutineDispatcher
        get() = enqueueScope.coroutineContext[ContinuationInterceptor] as CoroutineDispatcher

    fun init(context: Context) {
        appContext = context.applicationContext
        prefs = context.getSharedPreferences("lilybloom_settings", Context.MODE_PRIVATE)
        _saved.value = runCatching {
            json.decodeFromString(serializer, prefs.getString(KEY_SAVED, null) ?: "{}")
        }.getOrDefault(emptyMap())
        _savedMetadata.value = runCatching {
            json.decodeFromString(metadataSerializer, prefs.getString(KEY_SAVED_METADATA, null) ?: "{}")
        }.getOrDefault(emptyMap())
        _collections.value = runCatching {
            json.decodeFromString(collectionSerializer, prefs.getString(KEY_SAVED_COLLECTIONS, null) ?: "{}")
        }.getOrDefault(emptyMap())

        val restored = DownloadJobCodec.decode(prefs.getString(KEY_PENDING_JOBS, null))
        if (restored.isNotEmpty()) {
            synchronized(lock) {
                pendingJobs.clear()
                pending.clear()
                restored.forEach { job ->
                    pendingJobs[job.videoId] = job
                    pending[job.videoId] = job.toSong()
                }
            }
            _active.update { active -> active + restored.associate { it.videoId to DownloadState.Queued } }
            restored.forEach { DownloadSession.queued(it.toSong(), it.from) }
            scheduleRecovery(context.applicationContext)
            Log.d(TAG, "restored ${restored.size} pending download job(s)")
        }
    }

    internal fun hasPersistedJobs(): Boolean = synchronized(lock) { pendingJobs.isNotEmpty() }

    /** Set by [DownloadService] for its lifetime. */
    @Volatile
    internal var serviceAlive = false

    /** When this process last asked for the service; 0 when that ask failed. */
    @Volatile
    private var serviceStartRequestedAtMs = 0L

    /** Whether this process is already draining the queue, or has just asked to. The recovery
     * worker exists for a queue that outlived its process. */
    internal fun serviceDrainingHere(now: Long = SystemClock.elapsedRealtime()): Boolean =
        shouldSkipRecovery(serviceAlive, serviceStartRequestedAtMs, now)

    /** The service is going away: nothing in this process drains the queue now. */
    internal fun onServiceGone() {
        serviceAlive = false
        serviceStartRequestedAtMs = 0L
    }

    private var appContext: Context? = null

    private fun persistPendingLocked() {
        if (!::prefs.isInitialized) return
        prefs.edit()
            .putString(KEY_PENDING_JOBS, DownloadJobCodec.encode(pendingJobs.values))
            .commit()
        // Nothing left to recover: stop the 15-minute safety net, or it would
        // wake the app for the rest of the install after the first download.
        if (pendingJobs.isEmpty()) {
            appContext?.let { context ->
                runCatching { WorkManager.getInstance(context).cancelUniqueWork(RECOVERY_PERIODIC_WORK) }
            }
        }
    }

    private fun scheduleRecovery(context: Context) {
        runCatching {
            val work = WorkManager.getInstance(context)
            work.enqueueUniqueWork(
                RECOVERY_WORK,
                // REPLACE resets a stale backoff left by a previous process.
                // KEEP would let a background start that Android refused keep
                // the work delayed after the app is visible and able to start
                // the download service again.
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<DownloadRecoveryWorker>()
                    // Recovery starts a foreground service. Expedited work is
                    // allowed to do that on Android 12+; ordinary background
                    // work is not. If the expedited quota is exhausted, the
                    // OS falls back rather than dropping the job.
                    .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                    .setBackoffCriteria(BackoffPolicy.LINEAR, 10, TimeUnit.SECONDS)
                    .build(),
            )
            work.enqueueUniquePeriodicWork(
                RECOVERY_PERIODIC_WORK,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<DownloadRecoveryWorker>(15, TimeUnit.MINUTES).build(),
            )
        }.onFailure { Log.w(TAG, "could not schedule download recovery: ${it.message}") }
    }

    // ---- Asking -------------------------------------------------------------

    /** Queue [song], and make sure something is draining the queue. A track already saved, queued
     * or running is left alone rather than doubled — the menu row shows which of those it is, but
     * a second tap before the sheet updates should still be a no-op. */
    fun enqueue(context: Context, song: Song, from: String? = null) {
        // Returns before anything is decided, so a tap can never wait on the
        // disk. Everything that decides is below, on [enqueueScope]; the queue
        // itself is still mutated under [lock], so two fast taps for one track
        // still resolve to one download.
        val app = context.applicationContext
        enqueueScope.launch { enqueueNow(app, song, from) }
    }

    private fun enqueueNow(app: Context, song: Song, from: String?) {
        val id = song.videoId
        // A track already on disk is never re-queued: re-tapping Download is a
        // no-op, not a second file with a second format or a second row.
        if (alreadyDownloaded(_saved.value, id) { DownloadStore.exists(app, it.toUri()) }) return
        // A copy straight out of the song cache spends no data, so the Wi-Fi
        // rule has nothing to say about it.
        if (!AppSettings.downloadsAllowedNow && !servableFromCache(id)) {
            // Distinct from the duplicate-tap no-op below: nothing is in flight
            // here to leave alone, and a refusal nobody is told about reads as a
            // dead button. A download already queued or running started on a
            // connection that allowed it and is none of this check's business.
            val inFlight = _active.value[id]
            if (inFlight !is DownloadState.Queued && inFlight !is DownloadState.Running) {
                DownloadSession.queued(song, from)
                fail(id, WIFI_ONLY_REFUSAL)
            }
            return
        }
        synchronized(lock) {
            if (id in pending || id in running) return
            pending[id] = song
            // Persist before scheduling. A process death between these two
            // operations leaves recoverable work, never an invisible queued row.
            pendingJobs[id] = PendingDownload.from(song, from)
            persistPendingLocked()
        }
        _active.update { it + (id to DownloadState.Queued) }
        DownloadSession.queued(song, from)
        // Marked before the recovery work is enqueued, so the worker it starts
        // sees this process already starting the service (see
        // [serviceDrainingHere]) instead of racing onCreate with a second,
        // "Resuming downloads" foreground notification on every tap.
        serviceStartRequestedAtMs = SystemClock.elapsedRealtime()
        scheduleRecovery(app)

        runCatching {
            ContextCompat.startForegroundService(app, Intent(app, DownloadService::class.java))
        }.onFailure {
            serviceStartRequestedAtMs = 0L
            // Refused only when the app has no window and no exemption, which
            // means the queue has nothing to drain it and would sit there
            // looking accepted forever.
            Log.w(TAG, "could not start the download service: ${it.message}")
            synchronized(lock) {
                pending.remove(id)
                pendingJobs.remove(id)
                persistPendingLocked()
            }
            fail(id, "Downloads can't start right now")
        }
    }

    /** Tracks asked for from the Cached songs folder, which are saved from the cache's own complete
     * copy when it holds one — see [AudioCache.completeCopyOf]. */
    private val fromCache = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /** Marks [videoIds] as wanted from the song cache; see [fromCache]. Call before [enqueue]. */
    fun preferCachedCopy(videoIds: Collection<String>) {
        fromCache += videoIds
    }

    /** Whether [videoId] was asked for from the cache and the cache can serve it whole — a download
     * that needs no network at all. Reads the cache's index and the first bytes of one file. */
    fun servableFromCache(videoId: String): Boolean =
        videoId in fromCache && AudioCache.completeCopyOf(videoId)?.let(::cachedRoute) != null

    /** Drop [videoId] from the queue, or stop it if it is one of the ones running. */
    fun cancel(videoId: String) {
        val job = synchronized(lock) {
            pending.remove(videoId)
            if (videoId !in running) return@synchronized null
            running.remove(videoId)
        }
        job?.cancel()
        clear(videoId)
        // A download the user called off is not something they need reminding to
        // check on, so it leaves the manager rather than sitting in it as a
        // permanent "cancelled" row.
        DownloadSession.forget(videoId)
    }

    /** Fetch [songs] here and now, for a caller with no window to start [DownloadService] from:
     * Android refuses a background job that, so [PlaylistSync] does the work inside the job itself
     * instead. */
    internal suspend fun downloadNow(context: Context, songs: List<Song>, from: String?): Set<String> {
        val handled = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
        val claimed = synchronized(lock) {
            songs.filter { song ->
                val id = song.videoId
                if (id in pending || id in running) {
                    handled += id
                    false
                } else {
                    running[id] = null
                    true
                }
            }
        }
        claimed.forEach { song ->
            _active.update { it + (song.videoId to DownloadState.Queued) }
            DownloadSession.queued(song, from)
        }
        val slots = Semaphore(BATCH_WORKERS)
        try {
            coroutineScope {
                claimed.forEach { song ->
                    launch {
                        slots.withPermit {
                            val id = song.videoId
                            if (synchronized(lock) { id !in running }) {
                                handled += id
                                return@withPermit
                            }
                            if (!AppSettings.downloadsAllowedNow) return@withPermit
                            val job = launch { run(context, song) }
                            onRunning(id, job)
                            job.join()
                            val calledOff = synchronized(lock) { id !in running }
                            if (calledOff || id in _saved.value) handled += id
                        }
                    }
                }
            }
        } finally {
            claimed.forEach { song ->
                val id = song.videoId
                onIdle(id)
                // A failure stays up to be read; a track this batch never got
                // to the end of has nothing to report.
                val state = _active.value[id]
                if (state is DownloadState.Queued || state is DownloadState.Running) {
                    clear(id)
                    DownloadSession.forget(id)
                }
            }
        }
        return handled
    }

    // ---- The record ---------------------------------------------------------

    /** The file saved for [videoId], or null — pruning the record if the file has been deleted from
     * under it. */
    suspend fun savedUri(context: Context, videoId: String): Uri? = withContext(Dispatchers.IO) {
        val recorded = _saved.value[videoId] ?: return@withContext null
        val uri = recorded.toUri()
        if (DownloadStore.exists(context, uri)) return@withContext uri
        Log.d(TAG, "$videoId was downloaded but the file is gone; forgetting it")
        forget(videoId)
        null
    }

    /** True when [uriString] names a `file://` path that is not there. Deliberately answers only
     * for `file://`, and deliberately cheaply: this is called from [Song.toMediaItem], which runs
     * on the main thread once per item for a whole queue. */
    fun isMissingLocalFile(uriString: String): Boolean {
        if (!uriString.startsWith("file://")) return false
        val path = runCatching { uriString.toUri().path }.getOrNull() ?: return false
        return !File(path).exists()
    }

    /** As [savedUri], but synchronous and without a [Context] parameter — for [Song.toMediaItem],
     * which builds a [MediaItem] on whatever thread that happens to run on and has neither a
     * suspend context nor a [Context] in hand to reach [DownloadStore.exists]. */
    fun verifiedSavedUri(videoId: String): String? {
        val recorded = _saved.value[videoId] ?: return null
        if (!isMissingLocalFile(recorded)) return recorded
        Log.d(TAG, "$videoId was downloaded but the file is gone; forgetting it")
        forget(videoId)
        return null
    }

    /** Delete the file saved for [videoId] and forget it. */
    suspend fun delete(context: Context, videoId: String): Boolean = withContext(Dispatchers.IO) {
        val uri = _saved.value[videoId]?.toUri() ?: return@withContext false
        val deleted = DownloadStore.delete(context, uri)
        forget(videoId)
        deleted
    }

    private fun forget(videoId: String) {
        record(saved = { it - videoId }, meta = { it - videoId })
    }

    /** Drop the record for [videoId] because a read of the file it names has just failed. */
    fun forgetMissing(videoId: String) {
        if (videoId !in _saved.value) return
        Log.d(TAG, "$videoId could not be opened; forgetting the download")
        forget(videoId)
    }

    // ---- Releases -----------------------------------------------------------

    /** Remember that [songs] were asked for as one release rather than one at a time. The reason
     * this exists at all: a batch download used to be indistinguishable from forty separate ones
     * the moment it finished. */
    fun rememberCollection(target: DownloadTarget, songs: List<Song>) {
        if (songs.isEmpty()) return
        val ids = songs.map { it.videoId }.distinct()
        recordCollections { current ->
            val existing = current[target.id]
            val record = SavedCollection(
                id = target.id,
                title = target.title,
                subtitle = target.subtitle,
                // Once the remote cover has been cached, do not replace it with
                // the YouTube URL when the same collection is downloaded again.
                thumbnailUrl = existing?.thumbnailUrl?.takeIf(::isLocalArtwork)
                    ?: target.thumbnailUrl
                    ?: existing?.thumbnailUrl,
                playlist = target.playlist,
                // A release fetched in pages can be downloaded twice from two
                // different depths of the same page, so the two asks are merged
                // rather than the second replacing the first — but the new order
                // leads, since it is the one just seen on screen.
                videoIds = (ids + (existing?.videoIds ?: emptyList())).distinct(),
            )
            current + (target.id to record)
        }
    }

    /** Replace a collection's remote artwork URL with its durable local copy. */
    fun rememberCollectionArtwork(id: String, thumbnailUrl: String) {
        recordCollections { current ->
            val existing = current[id] ?: return@recordCollections current
            if (existing.thumbnailUrl == thumbnailUrl) current
            else current + (id to existing.copy(thumbnailUrl = thumbnailUrl))
        }
    }

    private fun isLocalArtwork(url: String): Boolean =
        url.startsWith("file:") || url.startsWith("content:")

    /** Drop a release from the record without touching the files under it. */
    fun forgetCollection(id: String) {
        if (id !in _collections.value) return
        recordCollections { it - id }
    }

    /** Delete every file downloaded for release [id] and drop the record of it. */
    suspend fun deleteCollection(context: Context, id: String): Boolean {
        // Deleting the liked songs while they are kept downloaded would have
        // the next check fetch every one of them again. Taking them off the
        // device says the listener no longer wants that, so it ends here.
        if (id == com.lilybloom.music.data.YtMusicRepository.LIKED_MUSIC) AppSettings.setDownloadLikedSongs(false)
        var any = false
        tracksOnlyIn(id, _collections.value, _saved.value)
            .forEach { videoId -> if (delete(context, videoId)) any = true }
        forgetCollection(id)
        return any
    }

    /** The tracks of release [id] whose file no other release lists. Compared by file as well as by
     * id, because one file answers to two ids when a music video was swapped for its catalogue
     * track — see [remember]. */
    internal fun tracksOnlyIn(
        id: String,
        collections: Map<String, SavedCollection>,
        saved: Map<String, String>,
    ): List<String> {
        val record = collections[id] ?: return emptyList()
        val others = collections.values.filter { it.id != id }.flatMapTo(HashSet()) { it.videoIds }
        val otherFiles = others.mapNotNullTo(HashSet()) { saved[it] }
        return record.videoIds.filter { it !in others && saved[it] !in otherFiles }
    }

    /** How one downloaded playlist is addressed as a page of its own. */
    const val PLAYLIST_PREFIX = "local:playlist:"

    /** The page id for the release recorded under [id]. */
    fun pageIdFor(id: String): String = PLAYLIST_PREFIX + id

    /** The release [pageIdFor] built [browseId] from, or null if it didn't. */
    fun recordIdOf(browseId: String): String? =
        browseId.removePrefix(PLAYLIST_PREFIX).takeIf { it != browseId && it.isNotEmpty() && !it.startsWith("sp_local_") }

    /** The playlists and albums downloaded whole, in name order, without their tracks. What the
     * Library page's On Device shelf draws a card from. */
    fun savedReleases(onDisk: Map<String, String> = _saved.value): List<SavedCollection> {
        if (_collections.value.isEmpty()) return emptyList()
        return _collections.value.values
            .filter { record -> record.videoIds.any { it in onDisk } }
            .sortedBy { it.title.lowercase(Locale.ROOT) }
    }

    /** The releases at least one of [songs] belongs to, each with its own tracks picked out of that
     * list. */
    fun collectionsAmong(songs: List<Song>): List<DownloadedCollection> {
        if (songs.isEmpty() || _collections.value.isEmpty()) return emptyList()
        val byId = songs.associateBy { it.videoId }
        val byUri = songs.mapNotNull { song -> song.localUri?.let { it to song } }.toMap()
        val uris = _saved.value
        return _collections.value.values
            .mapNotNull { record ->
                val tracks = record.videoIds
                    .mapNotNull { id -> byId[id] ?: uris[id]?.let(byUri::get) }
                    .distinctBy { it.localUri ?: it.videoId }
                if (tracks.isEmpty()) {
                    null
                } else {
                    DownloadedCollection(
                        id = record.id,
                        title = record.title,
                        subtitle = record.subtitle,
                        thumbnailUrl = record.thumbnailUrl ?: tracks.firstNotNullOfOrNull { it.thumbnailUrl },
                        playlist = record.playlist,
                        songs = tracks,
                    )
                }
            }
            .sortedBy { it.title.lowercase(Locale.ROOT) }
    }

    private fun recordCollections(update: (Map<String, SavedCollection>) -> Map<String, SavedCollection>) {
        synchronized(collectionLock) {
            val map = update(_collections.value)
            _collections.value = map
            if (::prefs.isInitialized) {
                prefs.edit()
                    .putString(KEY_SAVED_COLLECTIONS, json.encodeToString(collectionSerializer, map))
                    .apply()
            }
        }
    }

    private val collectionLock = Any()

    /** Record one file under every id it could be asked about. [asked] is the row the user tapped
     * and [fetched] is what was actually downloaded, and for a music video those are two different
     * tracks. */
    private fun remember(
        asked: Song,
        fetched: Song,
        uri: Uri,
        downloadFormat: String? = null,
        artworkUri: String? = null,
    ) {
        val ids = setOf(asked.videoId, fetched.videoId)
        // MediaStore supplies this for exported downloads, but app-private and legacy file://
        // downloads never pass through that index.
        val fileModifiedMillis = uri.takeIf { it.scheme == "file" }
            ?.path
            ?.let(::File)
            ?.lastModified()
            ?.takeIf { it > 0 }
        val existingAdded = ids.firstNotNullOfOrNull { _savedMetadata.value[it]?.dateAddedSeconds }
        val dateAddedSeconds = resolvedDownloadDates(existingAdded, fileModifiedMillis).first
            ?: System.currentTimeMillis() / 1_000
        // HLS packages cannot carry MP4 tags. Point the app's own metadata at
        // the cover saved beside their playlist so Downloads remains fully
        // offline even though another player cannot open that package.
        val savedArtwork = uri.takeIf { it.scheme == "file" && it.lastPathSegment == "playlist.m3u8" }
            ?.path?.let(::File)?.parentFile
            ?.listFiles()?.firstOrNull { it.nameWithoutExtension == "cover" }
            ?.let(Uri::fromFile)?.toString()
        // Either row may be the one that knew the release: a music video is
        // swapped for the catalogue track before this, and it is the catalogue
        // row that usually carries the album — but a search hit tapped directly
        // is both, and an album page's rows are neither.
        val album = fetched.albumName?.takeIf { it.isNotBlank() }
            ?: asked.albumName?.takeIf { it.isNotBlank() }
        val metaAsked = SavedSongMetadata(
            videoId = asked.videoId,
            title = asked.title,
            artist = asked.artist,
            thumbnailUrl = savedArtwork ?: artworkUri ?: asked.thumbnailUrl,
            durationText = asked.durationText,
            albumName = album,
            uri = uri.toString(),
            downloadFormat = downloadFormat,
            dateAddedSeconds = dateAddedSeconds,
        )
        val metaFetched = SavedSongMetadata(
            videoId = fetched.videoId,
            title = fetched.title,
            artist = fetched.artist,
            thumbnailUrl = savedArtwork ?: artworkUri ?: fetched.thumbnailUrl,
            durationText = fetched.durationText,
            albumName = album,
            uri = uri.toString(),
            downloadFormat = downloadFormat,
            dateAddedSeconds = dateAddedSeconds,
        )
        record(
            saved = { it + ids.associateWith { id -> uri.toString() } },
            meta = {
                it + mapOf(asked.videoId to metaAsked, fetched.videoId to metaFetched)
            },
        )
    }

    /** Apply [saved] and [meta] to the two records and write the result down. */
    private fun record(
        saved: (Map<String, String>) -> Map<String, String>,
        meta: (Map<String, SavedSongMetadata>) -> Map<String, SavedSongMetadata>,
    ) {
        val savedMap = _saved.updateAndGet(saved)
        val metaMap = _savedMetadata.updateAndGet(meta)
        if (!::prefs.isInitialized) return
        synchronized(recordLock) {
            prefs.edit()
                .putString(KEY_SAVED, json.encodeToString(serializer, savedMap))
                .putString(KEY_SAVED_METADATA, json.encodeToString(metadataSerializer, metaMap))
                .apply()
        }
    }

    private val recordLock = Any()

    /** Returns all downloaded songs whose files still exist on disk. */
    suspend fun getDownloadedSongs(context: Context): List<Song> = withContext(Dispatchers.IO) {
        val metaMap = _savedMetadata.value
        val result = mutableListOf<Song>()
        val seenUris = mutableSetOf<String>()
        val migratedAddedByUri = mutableMapOf<String, Long>()
        val migratedFormatByUri = mutableMapOf<String, String>()

        for ((_, meta) in metaMap) {
            // A downloaded music video and the catalogue track it resolved to
            // are deliberately recorded as two ids for one file. Verify and
            // materialise that file once, not once per alias.
            if (!seenUris.add(meta.uri)) continue
            val uri = meta.uri.toUri()
            if (DownloadStore.exists(context, uri)) {
                val fileModifiedMillis = uri.takeIf { it.scheme == "file" }
                    ?.path
                    ?.let(::File)
                    ?.lastModified()
                    ?.takeIf { it > 0 }
                val (dateAddedSeconds, dateModifiedSeconds) = resolvedDownloadDates(
                    persistedAddedSeconds = meta.dateAddedSeconds,
                    fileModifiedMillis = fileModifiedMillis,
                )
                if (meta.dateAddedSeconds == null && dateAddedSeconds != null) {
                    migratedAddedByUri[meta.uri] = dateAddedSeconds
                }
                val downloadFormat = meta.downloadFormat
                    ?: legacyYoutubeDownloadBadge(context, uri)?.also {
                        migratedFormatByUri[meta.uri] = it
                    }
                result.add(
                    Song(
                        videoId = meta.videoId,
                        title = meta.title,
                        artist = meta.artist,
                        thumbnailUrl = meta.thumbnailUrl,
                        durationText = meta.durationText,
                        albumName = meta.albumName,
                        localUri = meta.uri,
                        downloadFormat = downloadFormat,
                        localDateAddedSeconds = dateAddedSeconds,
                        localDateModifiedSeconds = dateModifiedSeconds,
                    )
                )
            } else {
                // Clear every id for the shared file. Leaving its second alias
                // behind would make a later menu claim the missing download
                // still exists.
                metaMap.filterValues { it.uri == meta.uri }.keys.forEach(::forget)
            }
        }
        if (migratedAddedByUri.isNotEmpty() || migratedFormatByUri.isNotEmpty()) {
            record(
                saved = { it },
                meta = { current ->
                    current.mapValues { (_, saved) ->
                        saved.copy(
                            dateAddedSeconds = saved.dateAddedSeconds
                                ?: migratedAddedByUri[saved.uri],
                            downloadFormat = saved.downloadFormat
                                ?: migratedFormatByUri[saved.uri],
                        )
                    }
                },
            )
        }
        result
    }

    /** Returns the available files for one downloaded collection, in its saved running order.
     * Opening one downloaded playlist used to call [getDownloadedSongs] and then build every saved
     * collection merely to discard all but this one. */
    suspend fun getCollectionSongs(context: Context, collectionId: String): List<Song> =
        withContext(Dispatchers.IO) {
            val record = _collections.value[collectionId] ?: return@withContext emptyList()
            val metadata = _savedMetadata.value
            val saved = _saved.value
            val metadataByUri = metadata.values.associateBy { it.uri }
            val seenUris = HashSet<String>()

            record.videoIds.mapNotNull { videoId ->
                val uriString = saved[videoId] ?: metadata[videoId]?.uri ?: return@mapNotNull null
                if (!seenUris.add(uriString)) return@mapNotNull null
                val uri = uriString.toUri()
                if (!DownloadStore.exists(context, uri)) {
                    // Both a video id and its catalogue replacement can name
                    // this file. Prune every alias now that the one disk check
                    // has established that the shared file is gone.
                    saved.filterValues { it == uriString }.keys.forEach(::forget)
                    return@mapNotNull null
                }

                val meta = metadata[videoId] ?: metadataByUri[uriString] ?: return@mapNotNull null
                val fileModifiedMillis = uri.takeIf { it.scheme == "file" }
                    ?.path
                    ?.let(::File)
                    ?.lastModified()
                    ?.takeIf { it > 0 }
                val (dateAddedSeconds, dateModifiedSeconds) = resolvedDownloadDates(
                    persistedAddedSeconds = meta.dateAddedSeconds,
                    fileModifiedMillis = fileModifiedMillis,
                )
                Song(
                    videoId = videoId,
                    title = meta.title,
                    artist = meta.artist,
                    thumbnailUrl = meta.thumbnailUrl,
                    durationText = meta.durationText,
                    albumName = meta.albumName,
                    localUri = uriString,
                    downloadFormat = meta.downloadFormat ?: legacyYoutubeDownloadBadge(context, uri),
                    localDateAddedSeconds = dateAddedSeconds,
                    localDateModifiedSeconds = dateModifiedSeconds,
                )
            }
        }

    /** The offline package directories the records point at. A saved uri for an HLS or DASH
     * download is `…/offline-hls/<name>/playlist.m3u8`, and its `<name>` is what must survive
     * reclamation. */
    internal fun referencedPackageNames(saved: Map<String, String> = _saved.value): Set<String> {
        val names = HashSet<String>()
        for (uri in saved.values) {
            if (!uri.endsWith("/playlist.m3u8")) continue
            val name = uri.substringBeforeLast('/').substringAfterLast('/')
            if (name.isNotEmpty()) names += name
        }
        return names
    }

    /** Delete packages nothing points at; see [DownloadStore.orphanedPackages]. Touches the
     * filesystem, so it is called from a background thread at startup rather than from [init],
     * which runs on the main thread. */
    internal suspend fun reclaimOrphanedPackages(context: Context) = withContext(Dispatchers.IO) {
        runCatching { DownloadStore.reclaimOrphanedPackages(context, referencedPackageNames()) }
            .onFailure { Log.w(TAG, "could not reclaim orphaned download packages: ${it.message}") }
        Unit
    }

    /** Artwork sidecars the track and collection records still name. */
    internal fun referencedArtworkNames(
        metadata: Map<String, SavedSongMetadata> = _savedMetadata.value,
        collections: Map<String, SavedCollection> = _collections.value,
    ): Set<String> = (metadata.values.mapNotNull { it.thumbnailUrl } +
        collections.values.mapNotNull { it.thumbnailUrl })
        .asSequence()
        .filter { it.startsWith("file:") }
        .map { it.substringAfterLast('/') }
        .filter { it.isNotBlank() }
        .toSet()

    internal suspend fun reclaimOrphanedArtwork(context: Context) = withContext(Dispatchers.IO) {
        runCatching { MediaTagger.reclaimOrphanedArtwork(context, referencedArtworkNames()) }
            .onFailure { Log.w(TAG, "could not reclaim orphaned artwork: ${it.message}") }
        Unit
    }

    private fun String.toUri(): Uri = Uri.parse(this)

    // ---- Driven by DownloadService -----------------------------------------

    /** The next track to fetch, or null when the queue is empty. Claims it as running under the
     * same lock that removed it, so there is no instant where a track is in neither the queue nor
     * the running slot and a [cancel] for it would quietly do nothing. */
    internal fun takeNext(): Song? = synchronized(lock) {
        val entry = pending.entries.firstOrNull() ?: return null
        pending.remove(entry.key)
        running[entry.key] = null
        entry.value
    }

    /** Attach the job fetching [videoId], unless it has been cancelled meanwhile. */
    internal fun onRunning(videoId: String, job: Job) {
        val cancelled = synchronized(lock) {
            if (videoId !in running) return@synchronized true
            running[videoId] = job
            false
        }
        if (cancelled) job.cancel()
    }

    /** [videoId] is finished, one way or another, and no longer holds a worker. */
    internal fun onIdle(videoId: String) {
        synchronized(lock) { running.remove(videoId) }
    }

    /** Whether anything is still queued or in flight — see [DownloadService]'s workers. */
    internal fun busy(): Boolean = synchronized(lock) { pending.isNotEmpty() || running.isNotEmpty() }

    /** The service is gone, so nothing is running any more. Distinct from [onIdle], which is one
     * worker reporting one finished track. */
    internal fun onStopped(context: Context) {
        val (recoverable, abandoned) = synchronized(lock) {
            val ids = LinkedHashSet(pending.keys)
            ids += running.keys
            pending.clear()
            running.clear()
            // Restore the queue in the journal's order. pendingJobs is a
            // LinkedHashMap and survives both this call and process death, so
            // the restarted drain picks up where this one stopped rather than
            // in whatever order the old workers happened to be holding.
            val durable = recoverableDownloads(ids, pendingJobs)
            durable.forEach { job -> pending[job.videoId] = job.toSong() }
            durable to (ids - durable.map { it.videoId }.toSet())
        }
        if (recoverable.isNotEmpty()) {
            recoverable.forEach { job ->
                _active.update { it + (job.videoId to DownloadState.Queued) }
                DownloadSession.queued(job.toSong(), job.from)
            }
            scheduleRecovery(context.applicationContext)
            Log.d(TAG, "kept ${recoverable.size} interrupted download(s) for recovery")
        }
        abandoned.forEach { fail(it, "Download stopped — tap to retry") }
    }

    /** Fetch one track, start to finish. Two halves, and the split is what lets a queue go at any
     * speed: [prepare] decides where the bytes come from and [transfer] moves them. */
    internal suspend fun run(context: Context, song: Song) = withContext(Dispatchers.IO) {
        val id = song.videoId
        // Set before the lookup, not after it. Resolving where a lossless track
        // comes from is the long part of a download, and leaving the row on
        // "Queued" for all of it reads as a queue that has stopped rather than
        // one that is working.
        _active.update { it + (id to DownloadState.Running(0f)) }
        DownloadSession.running(id, 0f)

        try {
            val plan = prepare(context, song)
            // The manager is showing the row that was tapped, which for a music
            // video is the wrong title and the wrong cover for the file actually
            // being written. Corrected here rather than left to disagree with
            // the notification and with the Downloads page afterwards.
            DownloadSession.retitle(id, plan.track)
            transfer(context, song, plan)
        } catch (e: CancellationException) {
            clear(id)
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "download failed for $id: ${e.message}", e)
            fail(id, e.friendly())
        }
    }

    /** Everything that has to be known before a byte can be asked for, and nothing that touches the
     * destination. */
    internal suspend fun prepare(context: Context, song: Song): Prepared = withContext(Dispatchers.IO) {
        // Downloads preserve the exact item the listener picked. Catalogue
        // matching is a manual playback action and must not silently change a
        // download or its filename.
        val track = song
        // Read once, here, for the whole of this track. Both routes below and the re-resolve
        // inside [Downloader.fetch] have to agree on which rung they are fetching.
        val quality = AppSettings.downloadQuality.value

        // Asked before the lookup rather than after it, unlike the check on the route's own
        // filename below.
        LOSSLESS_EXTENSIONS.firstNotNullOfOrNull { extension ->
            DownloadStore.existing(context, DownloadStore.fileNameFor(track, extension))
        }?.takeIf { uri -> isOwnedDownload(song.videoId, uri.toString(), _saved.value) }?.let { uri ->
            return@withContext Prepared(song.videoId, track, route = null, alreadyAt = uri)
        }

        // Asked for from the Cached songs folder: the copy already on disk is
        // the answer, if it is whole. See [fromCache].
        if (fromCache.remove(song.videoId)) {
            AudioCache.completeCopyOf(song.videoId)?.let(::cachedRoute)?.let { route ->
                Log.d(TAG, "downloading ${song.videoId} from the song cache as .${route.extension}")
                return@withContext Prepared(song.videoId, track, route = route, alreadyAt = null)
            }
        }
        DownloadTestRoute.routeFor(context, track)?.let { route ->
            return@withContext Prepared(song.videoId, track, route = route, alreadyAt = null)
        }
        val route = try {
            routeFor(context, track, quality)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // No connection, or nothing would resolve. A complete copy in the
            // song cache is still the song, and better saved than refused.
            AudioCache.completeCopyOf(song.videoId)?.let(::cachedRoute)
                ?.also { Log.w(TAG, "${song.videoId} could not be fetched (${e.message}); saving the cached copy") }
                ?: throw e
        }
        Log.d(TAG, "downloading ${song.videoId} as .${route.extension} (${route.describe}, ${quality.label})")
        Prepared(song.videoId, track, route = route, alreadyAt = null)
    }

    /** What [prepare] worked out, ready for a transfer to be run against it. */
    internal class Prepared(
        val videoId: String,
        /** The catalogue track behind the row, which may not be the row. */
        val track: Song,
        /** Null when [alreadyAt] answered the question instead. */
        val route: Route?,
        /** A file already in Music that is this download, if there is one. */
        val alreadyAt: Uri?,
    )

    /** Fetch the bytes [plan] points at and publish them. Owns the destination from end to end:
     * every exit out of here either commits or aborts. */
    /** How many bytes apart the mid-transfer storage check runs. Frequent enough that a doomed
     * album fails after megabytes rather than gigabytes, rare enough that a `StatFs` per write
     * chunk is not the cost of the download. */
    private const val SPACE_RECHECK_BYTES = 8L * 1024 * 1024

    private suspend fun transfer(context: Context, song: Song, plan: Prepared) {
        val id = song.videoId
        val track = plan.track

        // Already there from a previous run the record lost track of — adopt it
        // rather than writing a second copy beside it.
        plan.alreadyAt?.let { uri ->
            remember(song, track, uri)
            DownloadSession.done(id)
            clear(id)
            return
        }
        val route = plan.route ?: error("Nothing to download")

        var pending: DownloadStore.Pending? = null
        var lyrics: Deferred<LyricsTag.Embeddable?>? = null
        var artwork: Deferred<MediaTagger.Artwork?>? = null
        try {
            coroutineScope {
                // Started before the transfer rather than after it, so four lyric services are
                // being raced while the bytes are already moving.
                if (route.taggable && (route.offlineHls != null || MediaTagger.carriesTags(route.extension))) {
                    lyrics = async { LyricsTag.forTrack(track) }
                    artwork = async { MediaTagger.artworkFor(context, track) }
                }

                val name = DownloadStore.fileNameFor(track, route.extension)
                val alreadyThere = DownloadStore.existing(context, name)
                if (alreadyThere != null && isOwnedDownload(id, alreadyThere.toString(), _saved.value)) {
                    // Only this song's own earlier file may be adopted. Two
                    // different recordings can sanitise to the same name.
                    Log.d(TAG, "$name is already in Music; adopting it")
                    remember(song, track, alreadyThere)
                    DownloadSession.done(id)
                    clear(id)
                    return@coroutineScope
                }

                val manifest = route.offlineHls
                if (manifest != null) {
                    val onSegment: (Long, Long) -> Unit = { written, total ->
                        val fraction = written.toFloat() / total
                        _active.update { it + (id to DownloadState.Running(fraction)) }
                        DownloadSession.running(id, fraction)
                    }
                    val savedUri = if (manifest.dash) {
                        OfflineDash.save(
                            context = context,
                            id = id,
                            url = manifest.url,
                            headers = manifest.headers,
                            onProgress = onSegment,
                            lyrics = lyrics?.await(),
                            artwork = artwork?.await(),
                        )
                    } else {
                        OfflineHls.save(
                            context = context,
                            id = id,
                            url = manifest.url,
                            headers = manifest.headers,
                            onProgress = onSegment,
                            lyrics = lyrics?.await(),
                            artwork = artwork?.await(),
                        )
                    }
                    remember(song, track, savedUri, route.downloadFormat)
                    DownloadSession.done(id)
                    clear(id)
                    Log.d(TAG, "saved offline ${if (manifest.dash) "DASH" else "HLS"} package for $name")
                    return@coroutineScope
                }

                // Reservation and allocation happen together, so two workers
                // finishing the same artist/title cannot choose one name.
                val destination = DownloadStore.reserveAndBegin(context, name, route.mimeType)
                pending = destination
                destination.openStream().use { sink ->
                    var checkedAt = 0L
                    route.write(sink) { written, total ->
                        val fraction = written.toFloat() / total
                        _active.update { it + (id to DownloadState.Running(fraction)) }
                        DownloadSession.running(id, fraction)
                        // The length is known here, so the remainder is exact
                        // rather than estimated: this is the one place a doomed
                        // transfer can be stopped with a real number to report.
                        if (written - checkedAt >= SPACE_RECHECK_BYTES) {
                            checkedAt = written
                            DownloadStore.requireTransferSpace(
                                context,
                                (total - written).takeIf { it > 0 },
                            )
                        }
                    }
                }
                val words = lyrics?.await()
                val cover = artwork?.await()
                // Publish only after metadata is part of the file. This keeps
                // concurrent album workers from exposing untagged tracks.
                MediaTagger.embed(context, destination.tagUri, track, route.extension, words, cover)
                val artworkUri = MediaTagger.persistArtwork(context, track.thumbnailUrl, cover)
                val savedUri = destination.commit()
                pending = null
                remember(song, track, savedUri, route.downloadFormat, artworkUri)
                DownloadSession.done(id)
                clear(id)
                Log.d(TAG, "saved $name")
            }
        } catch (e: Throwable) {
            pending?.abort()
            throw e
        } finally {
            // Every exit needs this, not just the failing ones: the adopt-it path above returns
            // with the lookup still in flight, and [coroutineScope] does not return while a child
            // of it is running.
            lyrics?.cancel()
            artwork?.cancel()
        }
    }

    /** One resolved download: what to call the file, what to tell the store it is, and how to fill
     * it. */
    internal class Route(
        val extension: String,
        val mimeType: String,
        /** For the log line, so a download's provenance is on the record. */
        val describe: String,
        /** Short premium-rendition badge shown only in LilyBloom Music's Downloads list. */
        val downloadFormat: String? = null,
        val taggable: Boolean = true,
        val offlineHls: Manifest? = null,
        val write: suspend (OutputStream, (written: Long, total: Long) -> Unit) -> Unit,
    )

    /** A stream that arrived as an index rather than as audio, and which of the two index formats
     * it is. Both are saved into the same offline package — see [OfflineDash] — so [dash] only
     * decides who does the parsing. */
    internal class Manifest(
        val url: String,
        val headers: Map<String, String>,
        val dash: Boolean = false,
    )

    /** Where this download's bytes are coming from. A row picked from a source — the Addons search,
     * or anything queued from one — is fetched from that source first, as the row it is. */
    private suspend fun routeFor(context: Context, track: Song, quality: DownloadQuality): Route {
        val row = SourceRegistry.parseTrackKey(track.videoId)
        row?.let { (configId, trackId) ->
            fromRow(track, configId, trackId, quality)?.let { kept ->
                sourceRoute(context, track, kept)?.let { return it }
            }
        }
        fromSources(track, quality)?.let { kept ->
            sourceRoute(context, track, kept)?.let { return it }
        }
        if (row != null) {
            val name = SourceRegistry.config(row.first)?.displayName ?: "its source"
            error("Couldn't download this song from $name — check that it's still connected")
        }
        // MediaStore.Audio refuses audio/webm on affected Android versions.
        // Keep Opus for app-private downloads, but pin exported downloads to
        // AAC-in-MP4 for both the initial resolve and any mid-transfer retry.
        val requireM4a = AppSettings.exportDownloads.value
        val stream = StreamResolver.resolveForDownload(track.videoId, quality.maxKbps, requireM4a)
        return Route(
            extension = stream.downloadExtension,
            mimeType = stream.downloadMimeType,
            describe = "${stream.kbps}kbps ${stream.mimeType}",
            downloadFormat = youtubeDownloadBadge(stream.downloadExtension, stream.kbps),
            write = { sink, onProgress ->
                Downloader.fetch(track.videoId, stream, quality.maxKbps, requireM4a, sink, onProgress)
            },
        )
    }

    /** A source's stream, with what [Downloader.probe] found at the end of it. The two travel
     * together because the probe is what names the file. */
    private class Kept(val stream: SourceStream, val probe: Downloader.Probe)

    /** How to write [kept], or null when it can't be filed where downloads go. */
    private fun sourceRoute(context: Context, track: Song, kept: Kept): Route? {
        val stream = kept.stream
        return when (val probe = kept.probe) {
            is Downloader.Probe.File -> Route(
                extension = probe.container.extension,
                mimeType = probe.container.mimeType,
                describe = stream.format.summary,
                downloadFormat = stream.format.downloadBadge(),
                write = { sink, onProgress ->
                    Downloader.fetchDirect(stream.url, stream.headers, sink, onProgress)
                },
            )
            is Downloader.Probe.Manifest -> {
                val dash = probe.dash
                val assembled = DownloadStore.storable(stream.format.codec)
                    ?.takeIf { it.extension in ManifestFile.EXTENSIONS }
                when {
                    // A manifest's segments are joined back into one ordinary file — see
                    // [ManifestFile] — exported or not, so a lossless download is a `.flac`
                    // wherever it lands.
                    assembled != null -> Route(
                        extension = assembled.extension,
                        mimeType = assembled.mimeType,
                        describe = "${stream.format.summary} (assembled from ${if (dash) "DASH" else "HLS"})",
                        downloadFormat = stream.format.downloadBadge(),
                        write = { sink, onProgress ->
                            ManifestFile.write(
                                context.cacheDir, stream.url, stream.headers, dash,
                                assembled.extension, sink, onProgress,
                            )
                        },
                    )
                    // Only a codec the assembler can't file gets this far, and
                    // [keepable] has already kept it out of an export.
                    AppSettings.exportDownloads.value -> {
                        Log.d(TAG, "can't export a ${stream.format.summary} manifest for ${track.videoId}")
                        null
                    }
                    // DASH is saved *as* HLS — see [OfflineDash] for why — so
                    // both kinds land as the same package and are named for
                    // what was written rather than for what was fetched.
                    else -> Route(
                        extension = "m3u8",
                        mimeType = "application/vnd.apple.mpegurl",
                        describe = stream.format.summary,
                        downloadFormat = offlinePackageBadge(dash),
                        offlineHls = Manifest(stream.url, stream.headers, dash = dash),
                        write = { sink, onProgress ->
                            Downloader.fetchDirect(stream.url, stream.headers, sink, onProgress)
                        },
                    )
                }
            }
        }
    }

    /** A route that copies [copy] out of the song cache instead of fetching anything, or null when
     * it cannot be filed where downloads go: exported downloads are pinned away from WebM for the
     * same MediaStore reason [routeFor] gives. */
    private fun cachedRoute(copy: AudioCache.CompleteCopy): Route? {
        if (copy.extension == "webm" && AppSettings.exportDownloads.value) return null
        return Route(
            extension = copy.extension,
            mimeType = copy.mimeType,
            describe = "song cache, ${copy.length} bytes",
            downloadFormat = if (copy.extension == "flac") "FLAC" else null,
            write = { sink, onProgress -> AudioCache.copyOut(copy, sink, onProgress) },
        )
    }

    /** The stream to keep for [track] from a configured source, with how to file it — or null,
     * which is not a failure, just YouTube's turn. */
    private suspend fun fromSources(track: Song, quality: DownloadQuality): Kept? {
        val target = TrackMatcher.targetOf(track)
        val probes = java.util.concurrent.ConcurrentHashMap<String, Downloader.Probe>()
        // The resolver keeps to [SOURCE_LOOKUP_MS] on its own. This outer bound
        // is only the backstop for a request that ignores cancellation, and
        // landing on it is worth a line in the log, because it means the
        // inner one didn't hold.
        var timedOut = true
        val stream = withTimeoutOrNull(SOURCE_LOOKUP_MS + LOOKUP_BACKSTOP_MS) {
            try {
                SourceResolver.forDownload(
                    target,
                    SourceResolver.requestForDownload(quality),
                    keep = { candidate ->
                        keepable(candidate, target.durationSec)
                            ?.also { probes[it.stream.url] = it.probe }
                            ?.stream
                    },
                    budgetMs = SOURCE_LOOKUP_MS,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "source lookup failed for ${track.videoId}: ${e.message}")
                null
            }.also { timedOut = false }
        }
        if (timedOut) {
            Log.w(TAG, "source lookup for ${track.videoId} overran its own budget; downloading it from YouTube")
        }
        stream ?: return null
        return probes[stream.url]?.let { Kept(stream, it) }
    }

    /**
     * [track] from the source it is a row of, as itself — see
     * [SourceResolver.forDownloadOfRow] — or null to match it elsewhere.
     */
    private suspend fun fromRow(track: Song, configId: String, trackId: String, quality: DownloadQuality): Kept? {
        val stream = try {
            SourceResolver.forDownloadOfRow(
                configId,
                trackId,
                track.sourceQuality,
                SourceResolver.requestForDownload(quality),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "row lookup failed for ${track.videoId}: ${e.message}")
            null
        }
        if (stream == null) {
            Log.d(TAG, "${track.videoId}: its own source has nothing to download; matching it elsewhere")
            return null
        }
        return keepable(stream, TrackMatcher.targetOf(track).durationSec)
    }

    /** [stream] as something a download can keep, described by its bytes — or null when it can't be
     * kept. */
    private suspend fun keepable(stream: SourceStream, durationSec: Int?): Kept? {
        val probe = Downloader.probe(stream.url, stream.headers, stream.format.codec)
        if (probe == null) {
            Log.d(TAG, "${stream.format.summary}: not a file a download can keep; passing")
            return null
        }
        val export = AppSettings.exportDownloads.value
        return when (probe) {
            is Downloader.Probe.Manifest -> {
                val assembles = DownloadStore.storable(stream.format.codec)?.extension in ManifestFile.EXTENSIONS
                if (export && !assembles) {
                    Log.d(TAG, "${stream.format.summary}: a manifest an export can't file; passing")
                    return null
                }
                Kept(stream, probe)
            }
            is Downloader.Probe.File -> {
                val container = probe.container
                // MediaStore.Audio refuses audio/webm on affected Android
                // versions — the same reason YouTube's route pins exports to AAC.
                if (export && container == Downloader.Container.WEBM) {
                    Log.d(TAG, "${stream.format.summary}: WebM can't be exported; passing")
                    return null
                }
                val described = stream.format.copy(
                    codec = container.codec ?: stream.format.codec ?: container.extension,
                )
                val measured = estimatedKbps(probe.totalBytes, stream.durationSec ?: durationSec)
                    ?.takeIf { described.kbps == null && described.isLossless != true }
                val format = if (measured != null) {
                    described.copy(kbps = measured, kbpsInferred = true)
                } else {
                    described
                }
                Kept(stream.copy(format = format), probe)
            }
        }
    }

    /** A file's average bitrate from its size and running time, when both are known. */
    internal fun estimatedKbps(totalBytes: Long?, durationSec: Int?): Int? {
        if (totalBytes == null || durationSec == null || durationSec <= 0) return null
        return (totalBytes * 8 / 1000 / durationSec).toInt().takeIf { it > 0 }
    }

    /** Back to "not downloaded" — used for success, where [saved] takes over, and for cancellation. */
    private fun clear(videoId: String) {
        synchronized(lock) {
            pendingJobs.remove(videoId)
            persistPendingLocked()
        }
        _active.update { it - videoId }
    }

    private fun fail(videoId: String, reason: String) {
        synchronized(lock) {
            pendingJobs.remove(videoId)
            persistPendingLocked()
        }
        _active.update { it + (videoId to DownloadState.Failed(reason)) }
        DownloadSession.failed(videoId, reason)
    }

    /** A failure a user can read. The message on an [error] raised in this package is already
     * written for them; anything else is a network fault with a class name for a message. */
    private fun Exception.friendly(): String = storageFailureMessage(this) ?: when {
        (this is IllegalStateException || this is IllegalArgumentException) &&
            !message.isNullOrBlank() -> message!!
        else -> "Download failed — check your connection"
    }

    /** How long the source lookup may hold a download up before it goes to YouTube regardless. This
     * has to clear `ModuleSource.SEARCH_PATIENT_MS`, and for a long time it didn't. */
    private const val SOURCE_LOOKUP_MS = 85_000L

    /** How far past [SOURCE_LOOKUP_MS] the outer backstop in [fromSources] waits. */
    private const val LOOKUP_BACKSTOP_MS = 15_000L

    /** The extensions a file in Music can carry that say, on their own, that a lossless request has
     * already been answered. */
    private val LOSSLESS_EXTENSIONS = listOf("flac", "wav")

    /** Why a download didn't start, when the reason is a setting rather than a fault. Names the
     * switch, because a refusal that only says no leaves the user looking for a network problem
     * that isn't there. */
    internal const val WIFI_ONLY_REFUSAL = "Downloads are set to Wi-Fi only"

    /** As `DownloadService.WORKERS`, whose reasoning is the same here. */
    private const val BATCH_WORKERS = 4

    /** Dropped when the sheet is reopened; a failure is worth showing once. */
    fun dismissFailure(videoId: String) {
        if (_active.value[videoId] is DownloadState.Failed) clear(videoId)
    }

    private const val KEY_SAVED = "downloaded_tracks"
}

/** The badge of the stored offline package, not of the manifest it was fetched as. */
internal fun offlinePackageBadge(dash: Boolean): String {
    @Suppress("UNUSED_PARAMETER")
    val sourceWasDash = dash
    return "HLS"
}

/** True when the id has a saved record whose file still exists. */
internal fun alreadyDownloaded(saved: Map<String, String>, id: String, exists: (String) -> Boolean): Boolean =
    saved[id]?.let(exists) == true

/** True only when [uri] is the file already recorded for [videoId]. A file with the same sanitised
 * artist/title but no record for this id belongs to a different recording until proven otherwise. */
internal fun isOwnedDownload(videoId: String, uri: String, saved: Map<String, String>): Boolean =
    saved[videoId] == uri

@kotlinx.serialization.Serializable
internal data class SavedSongMetadata(
    val videoId: String,
    val title: String,
    val artist: String,
    val thumbnailUrl: String? = null,
    val durationText: String? = null,
    /** What release this track is off, when the row it was downloaded from knew. */
    val albumName: String? = null,
    val uri: String,
    val downloadFormat: String? = null,
    /** Stable creation time for downloads that MediaStore does not index. */
    val dateAddedSeconds: Long? = null,
)

/** Dates for a downloaded file-backed row. Old metadata has no persisted creation time, so the file
 * timestamp is the only honest migration value. From then on the persisted value stays fixed,
 * while modified time continues to follow the file on disk. */
internal fun resolvedDownloadDates(
    persistedAddedSeconds: Long?,
    fileModifiedMillis: Long?,
): Pair<Long?, Long?> {
    val modifiedSeconds = fileModifiedMillis?.takeIf { it > 0 }?.div(1_000)
    return (persistedAddedSeconds ?: modifiedSeconds) to modifiedSeconds
}

/** Premium source labels used in LilyBloom Music's Downloads list. */
private fun StreamFormat.downloadBadge(): String? = when {
    isDolbyAtmos -> "DOLBY"
    codec.equals("flac", ignoreCase = true) || codec.equals("x-flac", ignoreCase = true) -> "FLAC"
    else -> null
}

/** YouTube does not expose a named quality tier once the resolved file has been saved, so retain
 * the concrete codec/container choice and bitrate alongside the download. */
internal fun youtubeDownloadBadge(extension: String, kbps: Int): String? {
    if (kbps <= 0) return null
    val codec = if (extension.equals("m4a", ignoreCase = true)) "AAC" else "OPUS"
    return "$codec · $kbps kbps"
}

/** Recover display metadata for private YouTube downloads made before it was persisted. */
private fun legacyYoutubeDownloadBadge(context: Context, uri: Uri): String? {
    if (!uri.lastPathSegment.orEmpty().substringBefore('?').endsWith(".webm", ignoreCase = true)) {
        return null
    }
    val bitsPerSecond = runCatching {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull()
        } finally {
            retriever.release()
        }
    }.getOrNull() ?: return null
    val kbps = ((bitsPerSecond + 500L) / 1_000L).toInt()
    return youtubeDownloadBadge("webm", kbps)
}

/** What a batch download was asked for as a whole. Built by whichever surface the tap came from — a
 * release page's own download button, a shelf card's menu — because that surface is the only thing
 * that knows the answer. */
data class DownloadTarget(
    /**
     * What this release is filed under: its browse id where it has one, so the
     * same album downloaded twice is one entry rather than two.
     */
    val id: String,
    val title: String,
    val subtitle: String = "",
    val thumbnailUrl: String? = null,
    /** Playlists and albums are grouped alike but not billed alike. */
    val playlist: Boolean = false,
)

/** A release the record says was downloaded whole, as it is written down. */
@kotlinx.serialization.Serializable
data class SavedCollection(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val thumbnailUrl: String? = null,
    val playlist: Boolean = false,
    /** In the order the page listed them, which is the order to play them in. */
    val videoIds: List<String> = emptyList(),
)

/** A [SavedCollection] with its surviving tracks attached, ready to draw. */
data class DownloadedCollection(
    val id: String,
    val title: String,
    val subtitle: String,
    val thumbnailUrl: String?,
    val playlist: Boolean,
    val songs: List<Song>,
)


/** Whether [this], or anything it was caused by, is the filesystem saying the destination is full. */
internal fun Throwable.isOutOfSpace(): Boolean {
    var cause: Throwable? = this
    val seen = HashSet<Throwable>()
    while (cause != null && seen.add(cause)) {
        val message = cause.message?.lowercase(Locale.ROOT).orEmpty()
        if (message.contains("enospc") ||
            message.contains("no space left") ||
            message.contains("not enough space")
        ) {
            return true
        }
        cause = cause.cause
    }
    return false
}

/** What to tell the listener about [failure], or null when it is not a storage fault. */
internal fun storageFailureMessage(failure: Throwable): String? =
    if (failure.isOutOfSpace()) "Not enough free storage to finish this download" else null

/** How long after asking for the service a recovery run still treats it as starting. */
internal const val SERVICE_START_GRACE_MS = 15_000L

/** Whether a recovery run should stand down: the service is alive in this process, or this process
 * asked for it within [SERVICE_START_GRACE_MS] (its onCreate may simply not have run yet). */
internal fun shouldSkipRecovery(serviceAlive: Boolean, requestedAtMs: Long, nowMs: Long): Boolean =
    serviceAlive || (requestedAtMs > 0L && nowMs - requestedAtMs in 0 until SERVICE_START_GRACE_MS)
