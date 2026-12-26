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

/** The download queue, and the record of what came out of it. */
object Downloads {

    internal const val TAG = "LilyBloom Music"
    internal const val KEY_SAVED_METADATA = "downloaded_tracks_metadata"
    internal const val KEY_SAVED_COLLECTIONS = "downloaded_collections"
    internal const val KEY_PENDING_JOBS = "pending_download_jobs_v1"
    internal const val RECOVERY_WORK = "download-recovery"
    internal const val RECOVERY_PERIODIC_WORK = "download-recovery-periodic"

    internal lateinit var prefs: SharedPreferences
    internal val json = Json { ignoreUnknownKeys = true }
    internal val serializer = MapSerializer(String.serializer(), String.serializer())
    internal val metadataSerializer = MapSerializer(String.serializer(), SavedSongMetadata.serializer())
    internal val collectionSerializer = MapSerializer(String.serializer(), SavedCollection.serializer())

    internal val _active = MutableStateFlow<Map<String, DownloadState>>(emptyMap())
    val active: StateFlow<Map<String, DownloadState>> = _active.asStateFlow()

    /** Ids asked for as part of a release's own download tap, by the browseId that was tapped. */
    private val _requested = MutableStateFlow<Map<String, Set<String>>>(emptyMap())
    val requested: StateFlow<Map<String, Set<String>>> = _requested.asStateFlow()

    /** Record that [videoIds] were asked for as [browseId]'s own release. */
    fun markRequested(browseId: String, videoIds: Collection<String>) {
        if (videoIds.isEmpty()) return
        _requested.update { it + (browseId to (it[browseId].orEmpty() + videoIds)) }
    }

    internal val pendingJobs = LinkedHashMap<String, PendingDownload>()

    internal val _saved = MutableStateFlow<Map<String, String>>(emptyMap())

    /** videoId to the uri of the file saved for it. */
    val saved: StateFlow<Map<String, String>> = _saved.asStateFlow()

    internal val _savedMetadata = MutableStateFlow<Map<String, SavedSongMetadata>>(emptyMap())

    internal val _collections = MutableStateFlow<Map<String, SavedCollection>>(emptyMap())

    /** The releases that were downloaded *as* releases, by the id they were asked for under. */
    val collections: StateFlow<Map<String, SavedCollection>> = _collections.asStateFlow()

    /** Waiting, in the order asked for. */
    internal val pending = LinkedHashMap<String, Song>()

    internal val lock = Any()

    /** The tracks taken off the queue and not yet finished, to the job fetching each. */
    internal val running = LinkedHashMap<String, Job?>()

    /** Where the decision to accept a download is made. */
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
    internal var serviceStartRequestedAtMs = 0L

    /** Whether this process is already draining the queue, or has just asked to. */
    internal fun serviceDrainingHere(now: Long = SystemClock.elapsedRealtime()): Boolean =
        shouldSkipRecovery(serviceAlive, serviceStartRequestedAtMs, now)

    /** The service is going away: nothing in this process drains the queue now. */
    internal fun onServiceGone() {
        serviceAlive = false
        serviceStartRequestedAtMs = 0L
    }

    internal var appContext: Context? = null

    /** Queue [song], and make sure something is draining the queue. */
    fun enqueue(context: Context, song: Song, from: String? = null) {
        val app = context.applicationContext
        enqueueScope.launch { enqueueNow(app, song, from) }
    }

    /** Tracks asked for from the Cached songs folder. */
    private val fromCache = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /** Marks [videoIds] as wanted from the song cache; see [fromCache]. */
    fun preferCachedCopy(videoIds: Collection<String>) {
        fromCache += videoIds
    }

    /** Whether [videoId] was asked for from the cache and the cache can serve it whole. */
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
        DownloadSession.forget(videoId)
    }

    /** Fetch [songs] here and now, for a caller with no window to start [DownloadService]. */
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
                val state = _active.value[id]
                if (state is DownloadState.Queued || state is DownloadState.Running) {
                    clear(id)
                    DownloadSession.forget(id)
                }
            }
        }
        return handled
    }

    /** The file saved for [videoId], or null — pruning the record if the file has been deleted. */
    suspend fun savedUri(context: Context, videoId: String): Uri? = withContext(Dispatchers.IO) {
        val recorded = _saved.value[videoId] ?: return@withContext null
        val uri = recorded.toUri()
        if (DownloadStore.exists(context, uri)) return@withContext uri
        Log.d(TAG, "$videoId was downloaded but the file is gone; forgetting it")
        forget(videoId)
        null
    }

    /** True when [uriString] names a `file://` path that is not there. */
    fun isMissingLocalFile(uriString: String): Boolean {
        if (!uriString.startsWith("file://")) return false
        val path = runCatching { uriString.toUri().path }.getOrNull() ?: return false
        return !File(path).exists()
    }

    /** As [savedUri], but synchronous and without a [Context] parameter. */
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

    /** Drop the record for [videoId] because a read of the file it names has just failed. */
    fun forgetMissing(videoId: String) {
        if (videoId !in _saved.value) return
        Log.d(TAG, "$videoId could not be opened; forgetting the download")
        forget(videoId)
    }

    /** Remember that [songs] were asked for as one release rather than one at a time. */
    fun rememberCollection(target: DownloadTarget, songs: List<Song>) {
        if (songs.isEmpty()) return
        val ids = songs.map { it.videoId }.distinct()
        recordCollections { current ->
            val existing = current[target.id]
            val record = SavedCollection(
                id = target.id,
                title = target.title,
                subtitle = target.subtitle,
                thumbnailUrl = existing?.thumbnailUrl?.takeIf(::isLocalArtwork)
                    ?: target.thumbnailUrl
                    ?: existing?.thumbnailUrl,
                playlist = target.playlist,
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

    /** Drop a release from the record without touching the files under it. */
    fun forgetCollection(id: String) {
        if (id !in _collections.value) return
        recordCollections { it - id }
    }

    /** Delete every file downloaded for release [id] and drop the record of it. */
    suspend fun deleteCollection(context: Context, id: String): Boolean {
        if (id == com.lilybloom.music.data.YtMusicRepository.LIKED_MUSIC) AppSettings.setDownloadLikedSongs(false)
        var any = false
        tracksOnlyIn(id, _collections.value, _saved.value)
            .forEach { videoId -> if (delete(context, videoId)) any = true }
        forgetCollection(id)
        return any
    }

    /** The tracks of release [id] whose file no other release lists. */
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

    /** The playlists and albums downloaded whole, in name order, without their tracks. */
    fun savedReleases(onDisk: Map<String, String> = _saved.value): List<SavedCollection> {
        if (_collections.value.isEmpty()) return emptyList()
        return _collections.value.values
            .filter { record -> record.videoIds.any { it in onDisk } }
            .sortedBy { it.title.lowercase(Locale.ROOT) }
    }

    /** The releases at least one of [songs] belongs to. */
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

    internal val collectionLock = Any()

    internal val recordLock = Any()

    /** Returns all downloaded songs whose files still exist on disk. */
    suspend fun getDownloadedSongs(context: Context): List<Song> = withContext(Dispatchers.IO) {
        val metaMap = _savedMetadata.value
        val result = mutableListOf<Song>()
        val seenUris = mutableSetOf<String>()
        val migratedAddedByUri = mutableMapOf<String, Long>()
        val migratedFormatByUri = mutableMapOf<String, String>()

        for ((_, meta) in metaMap) {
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

    /** Returns the available files for one downloaded collection, in its saved running order. */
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

    /** The offline package directories the records point at. */
    internal fun referencedPackageNames(saved: Map<String, String> = _saved.value): Set<String> {
        val names = HashSet<String>()
        for (uri in saved.values) {
            if (!uri.endsWith("/playlist.m3u8")) continue
            val name = uri.substringBeforeLast('/').substringAfterLast('/')
            if (name.isNotEmpty()) names += name
        }
        return names
    }

    /** Delete packages nothing points at; see [DownloadStore.orphanedPackages]. */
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

    internal fun String.toUri(): Uri = Uri.parse(this)

    /** The next track to fetch, or null when the queue is empty. */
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

    /** The service is gone, so nothing is running any more. */
    internal fun onStopped(context: Context) {
        val (recoverable, abandoned) = synchronized(lock) {
            val ids = LinkedHashSet(pending.keys)
            ids += running.keys
            pending.clear()
            running.clear()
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

    /** Fetch one track, start to finish. */
    internal suspend fun run(context: Context, song: Song) = withContext(Dispatchers.IO) {
        val id = song.videoId
        _active.update { it + (id to DownloadState.Running(0f)) }
        DownloadSession.running(id, 0f)

        try {
            val plan = prepare(context, song)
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

    /** Everything that has to be known before a byte can be asked for. */
    internal suspend fun prepare(context: Context, song: Song): Prepared = withContext(Dispatchers.IO) {
        val track = song
        val quality = AppSettings.downloadQuality.value

        LOSSLESS_EXTENSIONS.firstNotNullOfOrNull { extension ->
            DownloadStore.existing(context, DownloadStore.fileNameFor(track, extension))
        }?.takeIf { uri -> isOwnedDownload(song.videoId, uri.toString(), _saved.value) }?.let { uri ->
            return@withContext Prepared(song.videoId, track, route = null, alreadyAt = uri)
        }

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

    /** Fetch the bytes [plan] points at and publish them. */
    /** How many bytes apart the mid-transfer storage check runs. */
    internal const val SPACE_RECHECK_BYTES = 8L * 1024 * 1024

    /** One resolved download: what to call the file, what to tell the store it is. */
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

    /** A stream that arrived as an index rather than as audio. */
    internal class Manifest(
        val url: String,
        val headers: Map<String, String>,
        val dash: Boolean = false,
    )

    /** A source's stream, with what [Downloader.probe] found at the end of it. */
    internal class Kept(val stream: SourceStream, val probe: Downloader.Probe)

    /** A file's average bitrate from its size and running time, when both are known. */
    internal fun estimatedKbps(totalBytes: Long?, durationSec: Int?): Int? {
        if (totalBytes == null || durationSec == null || durationSec <= 0) return null
        return (totalBytes * 8 / 1000 / durationSec).toInt().takeIf { it > 0 }
    }

    /** A failure a user can read. */
    private fun Exception.friendly(): String = storageFailureMessage(this) ?: when {
        (this is IllegalStateException || this is IllegalArgumentException) &&
            !message.isNullOrBlank() -> message!!
        else -> "Download failed — check your connection"
    }

    /** How long the source lookup may hold a download up before it goes to YouTube regardless. */
    internal const val SOURCE_LOOKUP_MS = 85_000L

    /** How far past [SOURCE_LOOKUP_MS] the outer backstop in [fromSources] waits. */
    internal const val LOOKUP_BACKSTOP_MS = 15_000L

    /** The extensions a file in Music can carry that say, on their own. */
    private val LOSSLESS_EXTENSIONS = listOf("flac", "wav")

    /** Why a download didn't start, when the reason is a setting rather than a fault. */
    internal const val WIFI_ONLY_REFUSAL = "Downloads are set to Wi-Fi only"

    /** As `DownloadService.WORKERS`, whose reasoning is the same here. */
    private const val BATCH_WORKERS = 4

    /** Dropped when the sheet is reopened; a failure is worth showing once. */
    fun dismissFailure(videoId: String) {
        if (_active.value[videoId] is DownloadState.Failed) clear(videoId)
    }

    internal const val KEY_SAVED = "downloaded_tracks"
}

