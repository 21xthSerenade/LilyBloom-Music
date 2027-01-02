package com.lilybloom.music.playback

import android.content.Context
import android.media.MediaDataSource
import android.net.Uri
import com.lilybloom.music.data.TrackLog
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheKeyFactory
import androidx.media3.datasource.cache.SimpleCache
import com.lilybloom.music.data.innertube.StreamResolver
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.sources.SourceRegistry
import com.lilybloom.music.data.sources.SourceResolver
import com.lilybloom.music.data.sources.SourceStream
import com.lilybloom.music.data.sources.TrackMatcher
import com.lilybloom.music.download.Downloads
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** On-disk cache of the audio itself, and the read-ahead that fills it. */
@UnstableApi
object AudioCache {

    internal const val TAG = "LilyBloom Music"

    /** The disk budget, straight from [AppSettings]. */
    private val evictor = DynamicLruCacheEvictor(AppSettings.DEFAULT_CACHE_LIMIT_BYTES)

    /** How much of the next track to fetch. */
    private const val PRELOAD_BYTES = 1L * 1024 * 1024

    /** Size of each range the whole-track fetch asks for. */
    internal const val CHUNK_BYTES = 2L * 1024 * 1024

    /** What [cacheWholeOnce] risks before committing to a whole [CHUNK_BYTES]. */
    internal const val LOCK_PROBE_BYTES = 64L * 1024

    /** How far into a rendition [cachedPrefixBytes] looks when its real length isn't known yet. */
    internal const val HEAD_PROBE_BYTES = 8L * 1024 * 1024

    /** What [requestAnalysisHead] asks for when the track's real size can't be had. */
    internal const val MAX_ANALYSIS_HEAD_BYTES = 4L * 1024 * 1024

    /** The most [requestAnalysisHead] will pull for one track when its size *is* known. */
    internal const val MAX_ANALYSIS_TRACK_BYTES = 16L * 1024 * 1024

    /** How long [renditionKeysFor]'s answer is reused. */
    internal const val RENDITION_KEYS_TTL_MS = 5_000L

    /** Grace period before reading ahead. */
    private const val PREFETCH_DELAY_MS = 8_000L

    /** How long to leave the player alone with an entry before trying again. */
    internal const val RETRY_DELAY_MS = 5_000L

    /** Enough to cover a hand-over, not enough to keep chasing a lost race. */
    internal const val MAX_ATTEMPTS = 4

    /** How many tracks past the immediate next one get their stream URL warmed ahead of time. */
    private const val QUEUE_LOOKAHEAD = 1

    /** Spacing between queued resolves, so warming the queue never competes with the track. */
    private const val QUEUE_RESOLVE_STAGGER_MS = 500L

    /** How many upcoming tracks are worth gathering for [prefetchQueue]. */
    const val QUEUE_DEPTH = QUEUE_LOOKAHEAD + 1

    internal lateinit var cache: SimpleCache

    internal val isCacheInitialized: Boolean get() = ::cache.isInitialized

    internal lateinit var appContext: Context

    internal val isAppContextInitialized: Boolean get() = ::appContext.isInitialized

    internal val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    /** Kept in the app's no-backup files directory, not its cache directory. */
    fun init(context: Context) {
        appContext = context.applicationContext
        evictor.maxBytes = AppSettings.audioCacheLimitBytes.value
        val dir = File(context.noBackupFilesDir, CACHE_DIR_NAME)
        val databaseProvider = StandaloneDatabaseProvider(context)
        migrateFromCacheDir(File(context.cacheDir, LEGACY_CACHE_DIR_NAME), dir, databaseProvider)
        cache = SimpleCache(dir, evictor, databaseProvider)
        val state = context.getSharedPreferences(CACHE_STATE_PREFS, Context.MODE_PRIVATE)
        val format = state.getInt(KEY_CACHE_FORMAT, -1)
        if (format in 0 until CACHE_FORMAT) {
            cache.keys.toList().forEach { runCatching { cache.removeResource(it) } }
            TrackLog.d(TAG, "cleared the song cache for cache format $CACHE_FORMAT")
        }
        if (format != CACHE_FORMAT) state.edit().putInt(KEY_CACHE_FORMAT, CACHE_FORMAT).apply()
        if (state.getInt(KEY_MATCHING_SCHEMA, 0) < MATCHING_SCHEMA) {
            val stale = cache.keys.filter { it.endsWith(ALT_SUFFIX) }
            stale.forEach { runCatching { cache.removeResource(it) } }
            state.edit().putInt(KEY_MATCHING_SCHEMA, MATCHING_SCHEMA).apply()
            TrackLog.d(TAG, "invalidated ${stale.size} source cache entries after matcher upgrade")
        }
        dropForeignEntries(keep = emptySet())
        scope.launch {
            AppSettings.audioCacheLimitBytes.collect { maxBytes ->
                evictor.maxBytes = maxBytes
                evictor.applyNow(cache)
            }
        }
    }

    /** One pool for song audio and music-video bytes. */
    fun sharedCache(): SimpleCache? = if (::cache.isInitialized) cache else null

    /** Bytes currently held in the shared song/video cache. */
    fun sizeBytes(): Long = if (::cache.isInitialized) cache.cacheSpace else 0L

    /** Drops everything on disk. */
    fun clear(onComplete: () -> Unit = {}) {
        cancel()
        analysisHeads.clear()
        analysisHeadsInFlight.clear()
        analysisHeadWant.clear()
        renditionKeys.clear()
        scope.launch {
            cache.keys.toList().forEach { runCatching { cache.removeResource(it) } }
            _contentsChanged.value++
            withContext(Dispatchers.Main) { onComplete() }
        }
    }

    /** Throws away everything held for the track [uri] plays. */
    fun discard(uri: Uri, keepComplete: Boolean = false) {
        val exact = keyFactory.buildCacheKey(DataSpec(uri))
        val about = mediaIdIn(uri)
        val family = uri.getQueryParameter("v")?.let { videoId ->
            cache.keys.filter { it == videoId || it.startsWith("$videoId#") }
        } ?: emptyList()
        (family + exact).distinct().forEach { key ->
            if (keepComplete && isComplete(key)) {
                TrackLog.d(TAG, "kept complete cache entry $key through a network failure", about = about)
                return@forEach
            }
            runCatching { cache.removeResource(key) }
                .onSuccess { TrackLog.d(TAG, "discarded cache entry $key", about = about) }
                .onFailure { TrackLog.d(TAG, "cache entry $key still in use: ${it.message}", about = about) }
        }
    }

    /** Throws away only the rendition [uri] names. */
    fun discardRendition(uri: Uri) {
        val key = keyFactory.buildCacheKey(DataSpec(uri))
        runCatching { cache.removeResource(key) }
            .onSuccess { TrackLog.d(TAG, "discarded unused rendition $key", about = mediaIdIn(uri)) }
            .onFailure { TrackLog.d(TAG, "rendition $key still in use: ${it.message}", about = mediaIdIn(uri)) }
    }

    /** Throws away one named rendition of [uri] because its bytes cannot be decoded. */
    fun discardBadRendition(uri: Uri, key: String): Boolean {
        if (!::cache.isInitialized) return false
        val about = mediaIdIn(uri)
        if (key == keyFactory.buildCacheKey(DataSpec(uri))) {
            TrackLog.d(TAG, "keeping undecodable rendition $key: it is the one playing", about = about)
            return false
        }
        return runCatching { cache.removeResource(key) }
            .onSuccess {
                TrackLog.d(TAG, "discarded undecodable rendition $key", about = about)
                uri.getQueryParameter("v")?.let(analysisHeads::remove)
            }
            .onFailure {
                TrackLog.d(TAG, "undecodable rendition $key still in use: ${it.message}", about = about)
            }
            .isSuccess
    }

    /** The videoId behind a request. */
    /** Marks a read made for the LilyBloom Music watch app. */
    const val WATCH_READ_PARAM = "watch_read"

    internal val keyFactory = CacheKeyFactory { spec ->
        val key = phoneKey(spec)
        if (spec.uri.getQueryParameter(WATCH_READ_PARAM) != null) "$key#watch" else key
    }

    /** Who filled the entry the player reads [uri] from, as [recordServed] tagged it. */
    fun originOf(uri: Uri): Origin? = originOfImpl(uri)

    /** Whether [key] already holds bytes of YouTube's own stream. */
    fun heldByYouTube(key: String?): Boolean = heldByYouTubeImpl(key)

    /** Whether the device has no usable connection right now. */
    fun isOffline(): Boolean = isOfflineImpl()
    /** Which kind of server a cache entry's bytes came from, as recorded by [recordServed]. */
    enum class Origin { YOUTUBE, JIOSAAVN, OTHER }

    /** One track in the Cached songs folder. */
    data class CachedSong(
        val song: Song,
        val origin: Origin,
        /** Bytes on disk across every kept rendition of the track. */
        val bytes: Long,
        /** When any of those bytes were last read or written, epoch millis. */
        val lastUsedMs: Long,
        /** Whether one of those renditions is on disk from first byte to last. */
        val complete: Boolean,
    )

    internal val _contentsChanged = MutableStateFlow(0)

    /** Bumped whenever the cache is emptied, so an open Cached songs folder can re-read itself. */
    val contentsChanged: StateFlow<Int> = _contentsChanged.asStateFlow()

    /** What the queue said about the tracks the cache is about to hold. */
    internal val notedSongs = ConcurrentHashMap<String, Song>()

    /** Tracks that have become current this session — the ones playback has really played. */
    internal val playedIds = ConcurrentHashMap.newKeySet<String>()

    /** Remembers [songs]' metadata for the cache entries they are about to fill. */
    fun noteSongs(songs: List<Song>) = noteSongsImpl(songs)

    /** The track [song] just became current, playing from [uri]. */
    fun notePlayed(song: Song, uri: Uri?) = notePlayedImpl(song, uri)

    /** Tags the cache entry [spec] is filling with who is serving it. */
    fun recordServed(spec: DataSpec, servedUrl: String) = recordServedImpl(spec, servedUrl)

    /** Every track the player has played from YouTube or JioSaavn audio that is still on disk. */
    suspend fun cachedSongs(): List<CachedSong> = cachedSongsImpl()

    /** Tags music-video bytes in the shared pool for the Video tab. */
    fun noteVideo(song: Song) = noteVideoImpl(song)

    /** Music videos held in the shared pool, newest first. */
    suspend fun cachedVideos(): List<CachedSong> = cachedVideosImpl()

    /** Whether the cache holds any bytes of [mediaId]. */
    fun holds(mediaId: String): Boolean = holdsImpl(mediaId)

    /** Takes every rendition of [mediaId] off disk. */
    suspend fun remove(mediaId: String): Int = removeImpl(mediaId)

    /** One rendition of a track that is on disk in full, ready to be copied out by [copyOut]. */
    class CompleteCopy(
        internal val key: String,
        val length: Long,
        /** The file extension its container is saved under: `webm`, `m4a` or `flac`. */
        val extension: String,
        val mimeType: String,
    )

    /** The best complete copy of [mediaId] the cache holds. */
    fun completeCopyOf(mediaId: String): CompleteCopy? = completeCopyOfImpl(mediaId)
    /** Writes [copy] to [sink] from disk alone, never the network. */
    suspend fun copyOut(
        copy: CompleteCopy,
        sink: java.io.OutputStream,
        onProgress: (written: Long, total: Long) -> Unit,
    ) = copyOutImpl(copy, sink, onProgress)

    /** Drops every entry an addon or module filled ([Origin.OTHER]) that cannot be kept. */
    fun dropForeignEntries(keep: Set<String>, keepAnalysis: Boolean = false) =
        dropForeignEntriesImpl(keep, keepAnalysis)


    internal const val META_ORIGIN = "bc_origin"
    internal const val META_MEDIA_ID = "bc_media_id"
    internal const val META_TITLE = "bc_title"
    internal const val META_ARTIST = "bc_artist"
    internal const val META_ALBUM = "bc_album"
    internal const val META_DURATION = "bc_duration"
    internal const val META_ART = "bc_art"

    /** Set once a non-analysis request — the player or its read-ahead — has read this entry. */
    internal const val META_PLAYBACK = "bc_playback"

    /** Set on an entry Automix's analysis-only YouTube Opus fetch filled. */
    internal const val META_ANALYSIS = "bc_analysis"

    /** Set once the player has played the track from this entry. */
    internal const val META_PLAYED = "bc_played"
    internal const val MAX_NOTED_SONGS = 256
    internal const val COPY_BUFFER_BYTES = 64 * 1024

    private const val CACHE_DIR_NAME = "audio_cache"
    private const val LEGACY_CACHE_DIR_NAME = "audio"
    private const val CACHE_STATE_PREFS = "audio_cache_state"
    private const val KEY_CACHE_FORMAT = "cache_format"

    /** Bumped only by a build whose keys or bytes the previous one's cache cannot be read. */
    private const val CACHE_FORMAT = 1
    private const val KEY_MATCHING_SCHEMA = "matching_schema"
    private const val MATCHING_SCHEMA = 2
    internal const val ALT_SUFFIX = "#alt"

    /** Wraps [upstream] so everything played is written to disk on the way through. */
    fun playbackFactory(upstream: DataSource.Factory): DataSource.Factory =
        playbackFactoryImpl(upstream)

    /** Set once the player exists; read-ahead resolves streams the same way. */
    internal var upstreamFactory: DataSource.Factory? = null

    fun setUpstream(factory: DataSource.Factory) {
        upstreamFactory = factory
    }

    /** A reader over [videoId]'s YouTube Opus, for the lyrics share video to cut the song's. */
    fun opusShareSource(videoId: String): Pair<DataSource.Factory, Uri>? =
        opusShareSourceImpl(videoId)

    internal var job: Job? = null
    internal var pendingQueue: List<String> = emptyList()

    /** Gets the queue ahead of the one playing warmed up, in play order. */
    fun prefetchQueue(upcoming: List<Upcoming>) {
        val mediaIds = upcoming.map { it.mediaId }
        if (mediaIds == pendingQueue) return
        android.util.Log.d("BCFetchDebug", "prefetchQueue: head ${pendingQueue.firstOrNull()} -> ${mediaIds.firstOrNull()}")
        pendingQueue = mediaIds
        job?.cancel()
        val videoIds = mediaIds.filter { SourceRegistry.parseTrackKey(it) == null }
            .filter { it !in Downloads.saved.value }
        val substitutable = SourceResolver.canSubstituteForYouTube()
        job = videoIds.firstOrNull()?.let { next ->
            val target = upcoming.firstOrNull { it.mediaId == next }?.target
            val pinnedToYouTube = OriginalVersion.isPinned(next)
            scope.launch {
                val youTubeFilled = heldByYouTube(cacheKeyOf(Uri.parse("lilybloom://watch?v=$next")))
                val warmed = if (substitutable && target != null && !pinnedToYouTube && !youTubeFilled) {
                    runCatching { SourceResolver.prefetchSubstitute(target) }
                        .onFailure { TrackLog.d(TAG, "warm-up substitute failed for $next: ${it.message}", about = next) }
                        .getOrNull()
                        ?.also { StreamChoice.remember(next, it, substituted = true) }
                } else {
                    null
                }
                val cacheBytes = (!substitutable || warmed != null) && !pinnedToYouTube
                if (cacheBytes) {
                    launch(TrackLog.about(next)) {
                        delay(PREFETCH_DELAY_MS)
                        fetch(next, 0, PRELOAD_BYTES)
                        fetchWhole(next)
                    }
                }
                launch {
                    delay(PREFETCH_DELAY_MS)
                    for (id in videoIds.take(QUEUE_LOOKAHEAD + 1).let { if (cacheBytes) it.drop(1) else it }) {
                        if (id == next && warmed != null) continue
                        runCatching { StreamResolver.resolve(id) }
                            .onFailure { TrackLog.d(TAG, "queue warm-up skipped $id: ${it.message}", about = id) }
                        delay(QUEUE_RESOLVE_STAGGER_MS)
                    }
                }
            }
        }
    }

    private var directJob: Job? = null

    /** Direct Source Stream's read-ahead: one track, the next. */
    fun prefetchDirect(upcoming: Upcoming) {
        directJob?.cancel()
        val id = upcoming.mediaId
        if (SourceRegistry.parseTrackKey(id) != null || id in Downloads.saved.value || OriginalVersion.isPinned(id)) {
            directJob = null
            return
        }
        directJob = scope.launch(TrackLog.about(id)) {
            if (StreamChoice.of(id) == null) {
                val addon = runCatching { DirectSourceGate.lookup(id, upcoming.target) }
                    .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                    .getOrNull()
                val stream = addon ?: runCatching {
                    val url = StreamResolver.resolve(id)
                    SourceStream(url, headers = StreamResolver.mediaHeadersFor(url))
                }
                    .onFailure {
                        if (it is kotlinx.coroutines.CancellationException) throw it
                        TrackLog.d(TAG, "direct read-ahead could not resolve $id: ${it.message}", about = id)
                    }
                    .getOrNull()
                    ?: return@launch
                if (StreamChoice.of(id) == null) {
                    val key = cacheKeyOf(Uri.parse("lilybloom://watch?v=$id"))
                    if (addon != null && heldByYouTube(key)) dropYouTubeEntry(key, id)
                    if (addon != null && heldByYouTube(key)) return@launch
                    StreamChoice.remember(id, stream, substituted = addon != null)
                    if (addon == null) DirectSourceGate.startedOnYouTube(id, upcoming.target)
                }
            }
            fetch(id, 0, PRELOAD_BYTES)
        }
    }

    /** Drops [prefetchDirect]'s work for a track the queue has moved away from. */
    fun cancelDirect() {
        directJob?.cancel()
        directJob = null
    }

    /** A queued track as read-ahead needs it. */
    data class Upcoming(val mediaId: String, val target: TrackMatcher.Target)

    /** Nothing to read ahead for once playback stops. */
    fun cancel() {
        pendingQueue = emptyList()
        job?.cancel()
        job = null
    }

    /** What is actually on disk for [uri]'s rendition, as a log line. */
    fun cachedSummary(uri: Uri): String = cachedSummaryImpl(uri)

    /** Pulls [length] bytes of whatever [uri] names into the cache. */
    suspend fun warmRange(uri: Uri, position: Long, length: Long) = warmRangeImpl(uri, position, length)

    /** Video ids whose analysis copy has already been asked for this session. */
    internal val analysisHeads = ConcurrentHashMap<String, Boolean>()

    /** Video ids with a head fetch in the air, so a tick cannot stack another on top. */
    internal val analysisHeadsInFlight = ConcurrentHashMap.newKeySet<String>()

    /** How many bytes each track's last round asked for. */
    internal val analysisHeadWant = ConcurrentHashMap<String, Long>()

    /** Pulls [uri]'s recording onto disk under the plain YouTube key. */
    /** Enough of a YouTube Opus head to decode the opening window. */
    const val MIN_ALIGNMENT_PREFIX_BYTES = 800L * 1024

    /** How many passes [awaitAnalysisHead] may start at a head. */
    internal const val MAX_ALIGNMENT_HEAD_ROUNDS = 3

    /** Gap kept before a retry claims the track again. */
    internal const val HEAD_ROUND_SETTLE_MS = 500L

    /** Pulls the analysis head for [uri] if needed and waits until enough of the opening is on. */
    suspend fun awaitAnalysisHead(uri: Uri, timeoutMs: Long = 20_000L): Boolean =
        awaitAnalysisHeadImpl(uri, timeoutMs)

    fun requestAnalysisHead(uri: Uri) = requestAnalysisHeadImpl(uri)

    /** True once every byte of [uri]'s rendition is on disk. */
    fun isFullyCached(uri: Uri): Boolean = isFullyCachedImpl(uri)

    /** The full size of [uri]'s rendition in bytes, or 0 when it isn't known yet. */
    fun contentLengthOf(uri: Uri): Long = contentLengthOfImpl(uri)

    /** How many bytes of [uri]'s rendition are on disk *contiguously from the start*. */
    fun cachedPrefixBytes(uri: Uri): Long = cachedPrefixBytesImpl(uri)

    /** One rendition of a recording, as Automix's analyzer sees it. */
    data class Rendition(val key: String, val contentLength: Long, val cachedPrefix: Long) {
        val isComplete: Boolean get() = contentLength > 0 && cachedPrefix >= contentLength
    }

    /** Every rendition of [uri]'s recording that is on disk, cheapest first. */
    fun renditionsOf(uri: Uri): List<Rendition> = renditionsOfImpl(uri)

    internal val renditionKeys = ConcurrentHashMap<String, Pair<Long, List<String>>>()

    /** The cache key [uri] itself resolves to right now — the rendition the player is using. */
    fun cacheKeyOf(uri: Uri): String = keyFactory.buildCacheKey(DataSpec(uri))

    /** A reader over one named [Rendition], whatever the player is currently using. */
    fun renditionDataSource(uri: Uri, rendition: Rendition): MediaDataSource =
        renditionDataSourceImpl(uri, rendition)

    /** A random-access reader over [uri]'s cached bytes. */
    fun mediaDataSource(uri: Uri): MediaDataSource? = mediaDataSourceImpl(uri)

    /** The same reader over a rendition that is still downloading. */
    fun headMediaDataSource(uri: Uri): MediaDataSource? = headMediaDataSourceImpl(uri)

}
