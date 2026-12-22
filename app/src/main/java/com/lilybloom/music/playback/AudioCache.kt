package com.lilybloom.music.playback

import android.content.Context
import android.media.MediaDataSource
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.SystemClock
import com.lilybloom.music.R
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.playback.smart.AutomixAnalysisSource
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheKeyFactory
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.datasource.cache.SimpleCache
import java.io.IOException
import com.lilybloom.music.data.innertube.StreamResolver
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.sources.DeviceCodecs
import com.lilybloom.music.data.sources.SourceKind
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
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext

/** On-disk cache of the audio itself, and the read-ahead that fills it. Two problems, one cache. */
@UnstableApi
object AudioCache {

    private const val TAG = "LilyBloom Music"

    /** The disk budget, straight from [AppSettings] — 512MB by default, roughly 150 tracks at the
     * highest bitrate offered, adjustable up to 10GB — or unlimited — from Settings. */
    private val evictor = DynamicLruCacheEvictor(AppSettings.DEFAULT_CACHE_LIMIT_BYTES)

    /** How much of the next track to fetch. About 50 seconds at 160kbps — long enough that playback
     * starts instantly and keeps going while the rest streams, without spending the listener's
     * data on a track they may well skip past. */
    private const val PRELOAD_BYTES = 1L * 1024 * 1024

    /** Size of each range the whole-track fetch asks for. Ranges, not one long read, because
     * googlevideo paces a continuous response down to roughly playback speed after the first
     * megabyte or so. */
    private const val CHUNK_BYTES = 2L * 1024 * 1024

    /** What [cacheWholeOnce] risks before committing to a whole [CHUNK_BYTES]. Sized to answer one
     * question — did this write land at all — as cheaply as that question can be asked, not to be
     * worth anything on its own. */
    private const val LOCK_PROBE_BYTES = 64L * 1024

    /** How far into a rendition [cachedPrefixBytes] looks when its real length isn't known yet. */
    private const val HEAD_PROBE_BYTES = 8L * 1024 * 1024

    /** What [requestAnalysisHead] asks for when the track's real size can't be had. Twelve seconds
     * of audio is what the head pass needs and four megabytes clears that for anything short of
     * lossless. */
    private const val MAX_ANALYSIS_HEAD_BYTES = 4L * 1024 * 1024

    /** The most [requestAnalysisHead] will pull for one track when its size *is* known. A bound
     * rather than "the whole file, always": a substituted lossless rendition runs to thirty or
     * forty megabytes, and the analyzer only ever reads the head and the tail. */
    private const val MAX_ANALYSIS_TRACK_BYTES = 16L * 1024 * 1024

    /** How long [renditionKeysFor]'s answer is reused. Short enough that a rendition which just
     * started downloading is picked up well inside the several seconds an analysis takes anyway. */
    private const val RENDITION_KEYS_TTL_MS = 5_000L

    /** Grace period before reading ahead. The seconds just after a track starts are when the player
     * is filling its own buffer and the listener is waiting on sound. */
    private const val PREFETCH_DELAY_MS = 8_000L

    /** How long to leave the player alone with an entry before trying again. */
    private const val RETRY_DELAY_MS = 5_000L

    /** Enough to cover a hand-over, not enough to keep chasing a lost race. */
    private const val MAX_ATTEMPTS = 4

    /** How many tracks past the immediate next one get their stream URL warmed ahead of time. */
    private const val QUEUE_LOOKAHEAD = 1

    /** Spacing between queued resolves, so warming the queue never competes with the track actually playing. */
    private const val QUEUE_RESOLVE_STAGGER_MS = 500L

    /** How many upcoming tracks are worth gathering for [prefetchQueue] — the caller doesn't need to know why. */
    const val QUEUE_DEPTH = QUEUE_LOOKAHEAD + 1

    private lateinit var cache: SimpleCache

    private lateinit var appContext: Context

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    /** Kept in the app's no-backup files directory, not its cache directory. It used to live in
     * `cacheDir`, on the reasoning that it is disposable. */
    fun init(context: Context) {
        appContext = context.applicationContext
        evictor.maxBytes = AppSettings.audioCacheLimitBytes.value
        val dir = File(context.noBackupFilesDir, CACHE_DIR_NAME)
        val databaseProvider = StandaloneDatabaseProvider(context)
        migrateFromCacheDir(File(context.cacheDir, LEGACY_CACHE_DIR_NAME), dir, databaseProvider)
        cache = SimpleCache(dir, evictor, databaseProvider)
        // Builds before album/explicit/video-aware and credit-aware matching may have cached a
        // completely different recording under a YouTube track's `#alt` key.
        val state = context.getSharedPreferences(CACHE_STATE_PREFS, Context.MODE_PRIVATE)
        // Replaces wiping the whole cache on every app update, which emptied the Cached songs
        // folder each time a new build was installed. Only a build that actually changes what a
        // key means, or how its bytes are laid out, bumps [CACHE_FORMAT].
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
        // Nothing is playing yet, so a partial addon file has nobody to finish
        // it — see [dropForeignEntries]. Whole ones stay.
        dropForeignEntries(keep = emptySet())
        // A SimpleCache can only be opened once per process, so the ceiling
        // moves by mutating this evictor rather than reopening the cache —
        // see [DynamicLruCacheEvictor].
        scope.launch {
            AppSettings.audioCacheLimitBytes.collect { maxBytes ->
                evictor.maxBytes = maxBytes
                evictor.applyNow(cache)
            }
        }
    }

    /** Moves a cache left in `cacheDir` by an older build to [dir], keeping every track in it. A
     * rename within app storage, so instant and free; the index survives with it, because
     * [SimpleCache] keys its database tables on the uid file inside the directory. */
    private fun migrateFromCacheDir(legacy: File, dir: File, databaseProvider: StandaloneDatabaseProvider) {
        if (!legacy.isDirectory) return
        if (!dir.exists()) {
            dir.parentFile?.mkdirs()
            if (legacy.renameTo(dir)) {
                TrackLog.d(TAG, "moved the song cache out of the system-clearable cache directory")
                return
            }
        }
        runCatching { SimpleCache.delete(legacy, databaseProvider) }
            .onFailure { legacy.deleteRecursively() }
    }

    /** Drops everything on disk. The listener asked; no grace period. */
    fun clear(onComplete: () -> Unit = {}) {
        cancel()
        // The bookkeeping describes bytes that are about to stop existing: a one-round-per-track
        // claim over an entry that just got deleted starts nothing on the next switch until the
        // wait's settle pass evicts it.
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

    /** Throws away everything held for the track [uri] plays, so the next open fetches it again
     * from the top. */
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

    /** Throws away only the rendition [uri] names, leaving the track's other entries where they
     * are. */
    fun discardRendition(uri: Uri) {
        val key = keyFactory.buildCacheKey(DataSpec(uri))
        runCatching { cache.removeResource(key) }
            .onSuccess { TrackLog.d(TAG, "discarded unused rendition $key", about = mediaIdIn(uri)) }
            .onFailure { TrackLog.d(TAG, "rendition $key still in use: ${it.message}", about = mediaIdIn(uri)) }
    }

    /** Throws away one named rendition of [uri] because its bytes cannot be decoded, so the next
     * attempt starts from a clean copy. */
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
                // Deleting the bytes is only half of it. The head fetch runs once
                // per track per session, so without this the entry it just made
                // room for is never refilled and the discard buys nothing.
                uri.getQueryParameter("v")?.let(analysisHeads::remove)
            }
            .onFailure {
                TrackLog.d(TAG, "undecodable rendition $key still in use: ${it.message}", about = about)
            }
            .isSuccess
    }

    /**
     * The videoId behind a request. Playback asks through the custom scheme;
     * read-ahead builds the same URI, so both land on one cache entry.
     */
    /** Marks a read made for the LilyBloom Music watch app. Its streams are capped below lossless —
     * see [AppSettings.streamCeilingOverride]. */
    const val WATCH_READ_PARAM = "watch_read"

    private val keyFactory = CacheKeyFactory { spec ->
        val key = phoneKey(spec)
        if (spec.uri.getQueryParameter(WATCH_READ_PARAM) != null) "$key#watch" else key
    }

    private fun phoneKey(spec: androidx.media3.datasource.DataSpec): String =
        spec.uri.getQueryParameter("v")
            // A YouTube id can name several different recordings on disk: the Opus rendition
            // YouTube serves, whatever a source ranked above it hands over instead — see
            // [SourceResolver.substituteForYouTube].
            ?.let { videoId ->
                val rendition = QualityUpgrade.cacheTag(spec.uri)
                when {
                    rendition != null -> "$videoId#$rendition"
                    SourceResolver.canSubstituteForYouTube() ->
                        "$videoId#alt${atmosKeySuffix()}".let { completeSibling(videoId, it) ?: it }
                    else -> completeSibling(videoId, videoId) ?: videoId
                }
            }
            // A source-backed track keys on the source and its track id alone.
            ?: spec.uri.takeIf { it.authority == "source" }?.let { uri ->
                val source = uri.getQueryParameter("s")
                val track = uri.getQueryParameter("t")
                if (source != null && track != null) {
                    // A stereo row picked by hand gets an entry of its own: the
                    // shared one may hold the Atmos mix the addon used to send
                    // for it — see [SourceResolver.MIX_PARAM].
                    val stereo = uri.getQueryParameter(SourceResolver.MIX_PARAM) == SourceResolver.MIX_STEREO
                    val base = if (stereo) "$source|$track#stereo" else "$source|$track"
                    QualityUpgrade.cacheTag(uri)?.let { "$base#$it" } ?: base
                } else {
                    null
                }
            }
            ?: spec.key
            ?: spec.uri.toString()

    /** The complete copy of [videoId] the cache holds under a sibling key, when [preferred] — the
     * key the current settings name — holds nothing at all. */
    private fun completeSibling(videoId: String, preferred: String): String? {
        if (!::cache.isInitialized) return null
        // Ahead of the connectivity check, which is a binder call: nearly every
        // open is of an entry that already holds something.
        if (cache.getCachedSpans(preferred).isNotEmpty()) return null
        val siblings = listOf(videoId, "$videoId$ALT_SUFFIX", "$videoId$ALT_SUFFIX-noatmos")
            .filter { it != preferred }
        if (isOffline()) return siblings.firstOrNull(::isComplete)
        if (preferred != videoId) return null
        return siblings.firstOrNull { key -> isComplete(key) && isKeptOrigin(key) }
    }

    /** Whether [key]'s bytes came from YouTube or JioSaavn — see [Origin]. */
    private fun isKeptOrigin(key: String): Boolean = runCatching {
        val origin = cache.getContentMetadata(key).get(META_ORIGIN, null as String?)
        origin == Origin.YOUTUBE.name || origin == Origin.JIOSAAVN.name
    }.getOrDefault(false)

    /** Who filled the entry the player reads [uri] from, as [recordServed] tagged it — null when
     * nothing is cached for it, or the tag is missing. */
    fun originOf(uri: Uri): Origin? {
        if (!::cache.isInitialized || uri.scheme != "lilybloom") return null
        val key = keyFactory.buildCacheKey(DataSpec(uri))
        return runCatching { cache.getContentMetadata(key).get(META_ORIGIN, null as String?) }
            .getOrNull()
            ?.let { name -> Origin.values().firstOrNull { it.name == name } }
    }

    /** Whether [key] already holds bytes of YouTube's own stream. Such an entry may only be
     * finished by YouTube. */
    fun heldByYouTube(key: String?): Boolean {
        if (key == null || !::cache.isInitialized) return false
        return runCatching {
            cache.getCachedSpans(key).isNotEmpty() &&
                cache.getContentMetadata(key).get(META_ORIGIN, null as String?) == Origin.YOUTUBE.name
        }.getOrDefault(false)
    }

    /** Whether every byte of the entry [key] is on disk. */
    private fun isComplete(key: String): Boolean = runCatching {
        val length = ContentMetadata.getContentLength(cache.getContentMetadata(key))
        length > 0 && cache.isCached(key, 0, length)
    }.getOrDefault(false)

    /** Whether the device has no usable connection right now. Asked by the places that must behave
     * differently offline — choosing a cache entry, and deciding whether a failed read means the
     * bytes on disk are bad. */
    fun isOffline(): Boolean {
        if (!::appContext.isInitialized) return false
        val connectivity = appContext.getSystemService(ConnectivityManager::class.java) ?: return false
        val capabilities = runCatching { connectivity.getNetworkCapabilities(connectivity.activeNetwork) }
            .getOrNull()
        return capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) != true
    }

    /** Splits the `#alt` bucket in two along whatever this process currently believes about Dolby
     * Atmos, so a listener who turns the setting off cannot be handed an Atmos file back out of
     * the cache. */
    private fun atmosKeySuffix(): String =
        if (DeviceCodecs.atmosWanted) "" else "-noatmos"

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
        /** Whether one of those renditions is on disk from first byte to last — what playing it
         * with no connection, and saving it to Downloads straight from the cache, both need. See
         * [completeCopyOf]. */
        val complete: Boolean,
    )

    private val _contentsChanged = MutableStateFlow(0)

    /** Bumped whenever the cache is emptied, so an open Cached songs folder can re-read itself. */
    val contentsChanged: StateFlow<Int> = _contentsChanged.asStateFlow()

    /** What the queue said about the tracks the cache is about to hold. */
    private val notedSongs = ConcurrentHashMap<String, Song>()

    /** Tracks that have become current this session — the ones playback has really played. Read by
     * [recordServed] for entries whose first bytes arrive after the track became current. */
    private val playedIds = ConcurrentHashMap.newKeySet<String>()

    /**
     * Remembers [songs]' metadata for the cache entries they are about to
     * fill, and backfills it into any entry already tagged without it.
     */
    fun noteSongs(songs: List<Song>) {
        val playable = songs.filter { it.localUri == null && it.videoId.isNotBlank() }
        if (playable.isEmpty()) return
        if (notedSongs.size > MAX_NOTED_SONGS) notedSongs.clear()
        playable.forEach { notedSongs[it.videoId] = it }
        if (!::cache.isInitialized) return
        scope.launch {
            val keys = cache.keys
            playable.forEach { song ->
                val base = cacheKeyBaseOf(song.videoId)
                keys.filter { it == base || it.startsWith("$base#") }.forEach { key ->
                    runCatching {
                        val meta = cache.getContentMetadata(key)
                        if (meta.get(META_ORIGIN, null as String?) == null) return@runCatching
                        if (meta.get(META_TITLE, null as String?) != null &&
                            meta.get(META_ART, null as String?) != null
                        ) {
                            return@runCatching
                        }
                        cache.applyContentMetadataMutations(
                            key,
                            ContentMetadataMutations().also { describe(it, song, null) },
                        )
                    }
                }
            }
        }
    }

    /** The track [song] just became current, playing from [uri]: marks the entry the player reads
     * it from as played — see [Origin]. */
    fun notePlayed(song: Song, uri: Uri?) {
        if (song.localUri != null || song.videoId.isBlank()) return
        if (playedIds.size > MAX_NOTED_SONGS) playedIds.clear()
        playedIds += song.videoId
        noteSongs(listOf(song))
        if (!::cache.isInitialized || uri?.scheme != "lilybloom") return
        scope.launch {
            val key = keyFactory.buildCacheKey(DataSpec(uri))
            runCatching {
                val meta = cache.getContentMetadata(key)
                if (meta.get(META_ORIGIN, null as String?) == null) return@runCatching
                if (meta.get(META_PLAYED, null as String?) != null) return@runCatching
                cache.applyContentMetadataMutations(
                    key,
                    ContentMetadataMutations().set(META_PLAYED, "1"),
                )
            }
        }
    }

    /** Tags the cache entry [spec] is filling with who is serving it. Called from the player's
     * resolving data source, the one place where the `lilybloom://` request and the real stream
     * URL it resolved to are both in hand — see PlaybackService. */
    fun recordServed(spec: DataSpec, servedUrl: String) {
        if (!::cache.isInitialized) return
        if (spec.uri.scheme != "lilybloom") return
        val mediaId = mediaIdIn(spec.uri) ?: return
        val key = spec.key ?: keyFactory.buildCacheKey(spec)
        val origin = originOf(spec.uri, mediaId, servedUrl)
        val song = notedSongs[mediaId]
        // Automix's analysis-only read: its own YouTube Opus download, made
        // whatever the track is actually playing from. Never playback.
        val analysis = AutomixAnalysisSource.requestsYouTubeOpus(
            spec.uri.getQueryParameter(AutomixAnalysisSource.OPUS_QUERY_PARAMETER),
        )
        runCatching {
            val meta = cache.getContentMetadata(key)
            fun has(name: String) = meta.get(name, null as String?) != null
            val usedByPlayback = has(META_PLAYBACK) || !analysis
            val played = has(META_PLAYED) || (!analysis && mediaId in playedIds)
            val tagged = meta.get(META_ORIGIN, null as String?) == origin.name &&
                meta.get(META_MEDIA_ID, null as String?) == mediaId &&
                has(META_PLAYBACK) == usedByPlayback &&
                (usedByPlayback || has(META_ANALYSIS)) &&
                has(META_PLAYED) == played
            // Every re-open — a seek, a continuation fetch — passes through
            // here. Only write when something would actually change.
            if (tagged && (song == null || has(META_TITLE))) return
            cache.applyContentMetadataMutations(
                key,
                ContentMetadataMutations().also { mutations ->
                    mutations.set(META_ORIGIN, origin.name)
                    mutations.set(META_MEDIA_ID, mediaId)
                    if (usedByPlayback) mutations.set(META_PLAYBACK, "1") else mutations.set(META_ANALYSIS, "1")
                    if (played) mutations.set(META_PLAYED, "1")
                    describe(mutations, song, spec.uri)
                },
            )
        }.onFailure {
            TrackLog.d(TAG, "could not tag cache entry $key: ${it.message}", about = mediaId)
        }
    }

    /** Whose file [servedUrl] is. The host settles it for the two kinds that are kept: YouTube only
     * ever hands out googlevideo URLs and JioSaavn its own CDN. */
    private fun originOf(uri: Uri, mediaId: String, servedUrl: String): Origin {
        val host = runCatching { Uri.parse(servedUrl).host }.getOrNull()?.lowercase(Locale.ROOT).orEmpty()
        if (host.endsWith("googlevideo.com") || host.endsWith("youtube.com")) return Origin.YOUTUBE
        if (host.endsWith("saavncdn.com") || host.endsWith("jiosaavn.com")) return Origin.JIOSAAVN
        val upgrade = QualityUpgrade.forcedStream(uri)
        val configId = when {
            upgrade != null -> upgrade.sourceConfigId
            uri.getQueryParameter("s") != null -> uri.getQueryParameter("s")
            else -> StreamChoice.of(mediaId)?.sourceConfigId
        }
        val kind = configId?.let { SourceRegistry.config(it)?.kind }
        return if (kind == SourceKind.JIOSAAVN) Origin.JIOSAAVN else Origin.OTHER
    }

    /** Writes what the folder shows about a track into [mutations]. */
    private fun describe(mutations: ContentMetadataMutations, song: Song?, uri: Uri?) {
        val title = song?.title?.takeIf { it.isNotBlank() } ?: uri?.getQueryParameter("n")
        val artist = song?.artist?.takeIf { it.isNotBlank() } ?: uri?.getQueryParameter("a")
        val album = song?.albumName?.takeIf { it.isNotBlank() } ?: uri?.getQueryParameter("l")
        val duration = song?.durationText
            ?: uri?.getQueryParameter("d")?.toIntOrNull()?.let { "%d:%02d".format(Locale.ROOT, it / 60, it % 60) }
        title?.takeIf { it.isNotBlank() }?.let { mutations.set(META_TITLE, it) }
        artist?.takeIf { it.isNotBlank() }?.let { mutations.set(META_ARTIST, it) }
        album?.takeIf { it.isNotBlank() }?.let { mutations.set(META_ALBUM, it) }
        duration?.takeIf { it.isNotBlank() }?.let { mutations.set(META_DURATION, it) }
        song?.thumbnailUrl?.takeIf { it.isNotBlank() }?.let { mutations.set(META_ART, it) }
    }

    /** Every track the player has played from YouTube or JioSaavn audio that is still on disk, most
     * recently used first — what the Cached songs folder lists. Only the entries playback read
     * from count; see [Origin]. */
    suspend fun cachedSongs(): List<CachedSong> = withContext(Dispatchers.IO) {
        if (!::cache.isInitialized) return@withContext emptyList()
        class Entry(
            val origin: Origin,
            val meta: ContentMetadata,
            val bytes: Long,
            val touched: Long,
            val complete: Boolean,
        )
        val byTrack = LinkedHashMap<String, MutableList<Entry>>()
        for (key in cache.keys) {
            val meta = runCatching { cache.getContentMetadata(key) }.getOrNull() ?: continue
            val origin = meta.get(META_ORIGIN, null as String?)
                ?.let { runCatching { Origin.valueOf(it) }.getOrNull() }
                ?: continue
            if (meta.get(META_PLAYED, null as String?) == null) continue
            val mediaId = meta.get(META_MEDIA_ID, null as String?) ?: continue
            val spans = cache.getCachedSpans(key).filter { it.isCached && it.file?.exists() == true }
            val bytes = spans.sumOf { it.length }
            if (bytes <= 0L) continue
            val touched = spans.maxOf { it.lastTouchTimestamp }
            val length = ContentMetadata.getContentLength(meta)
            val complete = length > 0 && bytes >= length && cache.isCached(key, 0, length)
            byTrack.getOrPut(mediaId) { mutableListOf() } += Entry(origin, meta, bytes, touched, complete)
        }
        byTrack.map { (mediaId, entries) ->
            fun field(name: String): String? =
                entries.firstNotNullOfOrNull { it.meta.get(name, null as String?)?.takeIf(String::isNotBlank) }
            val bytes = entries.sumOf { it.bytes }
            val lastUsed = entries.maxOf { it.touched }
            val origin = entries.maxBy { it.bytes }.origin
            val complete = entries.any { it.complete }
            val noted = notedSongs[mediaId]
            val art = field(META_ART) ?: noted?.thumbnailUrl
                ?: mediaId.takeIf { SourceRegistry.parseTrackKey(it) == null }
                    ?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }
            CachedSong(
                song = Song(
                    videoId = mediaId,
                    title = field(META_TITLE) ?: noted?.title?.takeIf(String::isNotBlank) ?: mediaId,
                    artist = field(META_ARTIST) ?: noted?.artist.orEmpty(),
                    thumbnailUrl = art,
                    durationText = field(META_DURATION) ?: noted?.durationText,
                    albumName = field(META_ALBUM) ?: noted?.albumName,
                    // The row's second line: where the copy came from, what
                    // it costs on disk, and — when only part of it is there —
                    // that it will need a connection to play to the end.
                    downloadFormat = listOfNotNull(
                        origin.label,
                        formatBytes(bytes),
                        appContext.getString(R.string.cached_song_partial).takeUnless { complete },
                    ).joinToString(" · "),
                    localDateAddedSeconds = lastUsed / 1000,
                ),
                origin = origin,
                bytes = bytes,
                lastUsedMs = lastUsed,
                complete = complete,
            )
        }.sortedByDescending { it.lastUsedMs }
    }

    /** Every cache key holding a rendition of [mediaId]; see [keyFactory]. */
    private fun keysOf(mediaId: String): List<String> {
        val base = cacheKeyBaseOf(mediaId)
        return cache.keys.filter { key ->
            key == base || key.startsWith("$base#") ||
                runCatching { cache.getContentMetadata(key).get(META_MEDIA_ID, null as String?) }
                    .getOrNull() == mediaId
        }
    }

    /** Whether the cache holds any bytes of [mediaId] — what decides whether a song's menu offers
     * to remove it from the cache. Reads the index, so call it off the main thread. */
    fun holds(mediaId: String): Boolean {
        if (!::cache.isInitialized || mediaId.isBlank()) return false
        return keysOf(mediaId).any { key -> cache.getCachedSpans(key).any { it.isCached } }
    }

    /** Takes every rendition of [mediaId] off disk, and with it the track's row in the Cached songs
     * folder. The listener asked, from a song's menu or the folder itself. */
    suspend fun remove(mediaId: String): Int = withContext(Dispatchers.IO) {
        if (!::cache.isInitialized || mediaId.isBlank()) return@withContext 0
        playedIds.remove(mediaId)
        analysisHeads.remove(mediaId)
        analysisHeadsInFlight.remove(mediaId)
        analysisHeadWant.remove(mediaId)
        renditionKeys.remove(mediaId)
        var removed = 0
        keysOf(mediaId).forEach { key ->
            runCatching { cache.removeResource(key) }
                .onSuccess { removed++ }
                .onFailure { TrackLog.d(TAG, "cache entry $key still in use: ${it.message}", about = mediaId) }
        }
        TrackLog.d(TAG, "removed $removed cache entries at the listener's request", about = mediaId)
        _contentsChanged.value++
        removed
    }

    /**
     * One rendition of a track that is on disk in full, ready to be copied out
     * by [copyOut] — see [completeCopyOf].
     */
    class CompleteCopy(
        internal val key: String,
        val length: Long,
        /** The file extension its container is saved under: `webm`, `m4a` or `flac`. */
        val extension: String,
        val mimeType: String,
    )

    /** The best complete copy of [mediaId] the cache holds, or null when none is whole or its
     * container is not one a download can be filed as. */
    fun completeCopyOf(mediaId: String): CompleteCopy? {
        if (!::cache.isInitialized || mediaId.isBlank()) return null
        return keysOf(mediaId)
            .filterNot { it.endsWith("#watch") }
            // Never an addon's own file. Those are kept to be *played* — see [keepsAddonCopy] —
            // and an addon whose manifest says `allowDownloads: 0` plays but does not download.
            .filterNot { key ->
                runCatching { cache.getContentMetadata(key).get(META_ORIGIN, null as String?) }
                    .getOrNull() == Origin.OTHER.name
            }
            .mapNotNull { key ->
                val length = runCatching { ContentMetadata.getContentLength(cache.getContentMetadata(key)) }
                    .getOrDefault(C.LENGTH_UNSET.toLong())
                if (length <= 0 || !cache.isCached(key, 0, length)) return@mapNotNull null
                val (extension, mime) = containerOf(key) ?: return@mapNotNull null
                CompleteCopy(key, length, extension, mime)
            }
            .maxByOrNull { it.length }
    }

    /** The container of the entry [key], from the magic at its very start. */
    private fun containerOf(key: String): Pair<String, String>? {
        val head = cache.getCachedSpans(key)
            .firstOrNull { it.position == 0L && it.isCached }
            ?.file
            ?.takeIf { it.exists() }
            ?: return null
        val magic = ByteArray(CONTAINER_MAGIC_BYTES)
        val read = runCatching { head.inputStream().use { it.read(magic) } }.getOrDefault(-1)
        if (read < magic.size) return null
        return cachedContainerOf(magic)
    }

    /** Writes [copy] to [sink] from disk alone, never the network. Read through a [CacheDataSource]
     * with no upstream at all, so a span that has gone missing since [completeCopyOf] looked fails
     * the copy instead of being quietly filled from a stream that may. */
    suspend fun copyOut(
        copy: CompleteCopy,
        sink: java.io.OutputStream,
        onProgress: (written: Long, total: Long) -> Unit,
    ) = withContext(Dispatchers.IO) {
        // No upstream factory, so anything not on disk fails rather than streams.
        val source = CacheDataSource.Factory().setCache(cache).createDataSource()
        val spec = DataSpec.Builder()
            .setUri(Uri.parse("lilybloom://cache"))
            .setKey(copy.key)
            .setPosition(0)
            .setLength(copy.length)
            .build()
        try {
            source.open(spec)
            val buffer = ByteArray(COPY_BUFFER_BYTES)
            var written = 0L
            while (written < copy.length) {
                ensureActive()
                val read = source.read(buffer, 0, buffer.size)
                if (read == C.RESULT_END_OF_INPUT) break
                sink.write(buffer, 0, read)
                written += read
                onProgress(written, copy.length)
            }
            if (written < copy.length) {
                throw IOException("cached copy ended at $written of ${copy.length} bytes")
            }
        } finally {
            source.close()
        }
    }

    /** Drops every entry an addon or module filled ([Origin.OTHER]) that cannot be kept — see
     * [keepsAddonCopy] — and every copy Automix downloaded for analysis alone that playback never
     * read. */
    fun dropForeignEntries(keep: Set<String>, keepAnalysis: Boolean = false) {
        if (!::cache.isInitialized) return
        scope.launch {
            var dropped = 0
            cache.keys.toList().forEach { key ->
                val meta = runCatching { cache.getContentMetadata(key) }.getOrNull() ?: return@forEach
                val foreign = meta.get(META_ORIGIN, null as String?) == Origin.OTHER.name &&
                    !keepsAddonCopy(key)
                val analysisOnly = !keepAnalysis &&
                    meta.get(META_ANALYSIS, null as String?) != null &&
                    meta.get(META_PLAYBACK, null as String?) == null &&
                    meta.get(META_PLAYED, null as String?) == null
                if (!foreign && !analysisOnly) return@forEach
                val mediaId = meta.get(META_MEDIA_ID, null as String?)
                if (mediaId != null && mediaId in keep) return@forEach
                runCatching { cache.removeResource(key) }
                    .onSuccess {
                        dropped++
                        mediaId?.let { id ->
                            analysisHeads.remove(id)
                            analysisHeadWant.remove(id)
                            renditionKeys.remove(id)
                        }
                    }
                    .onFailure { TrackLog.d(TAG, "unkept cache entry $key still in use: ${it.message}") }
            }
            if (dropped > 0) TrackLog.d(TAG, "dropped $dropped addon / analysis-only cache entries")
        }
    }

    /** Whether the addon or module file under [key] is worth keeping once the queue has moved past
     * it. Three things, each ruling out a copy that would do harm if it were read again. */
    private fun keepsAddonCopy(key: String): Boolean =
        !key.contains("#hifi") && isComplete(key) && containerOf(key) != null

    /** The part of a cache key that names the track, before any `#rendition`; see [keyFactory]. */
    private fun cacheKeyBaseOf(mediaId: String): String =
        SourceRegistry.parseTrackKey(mediaId)?.let { (source, track) -> "$source|$track" } ?: mediaId

    private val Origin.label: String
        get() = when (this) {
            Origin.YOUTUBE -> SourceKind.YOUTUBE.label
            Origin.JIOSAAVN -> SourceKind.JIOSAAVN.label
            Origin.OTHER -> "Addon"
        }

    private fun formatBytes(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1024) "%.1f GB".format(Locale.ROOT, mb / 1024) else "%.1f MB".format(Locale.ROOT, mb)
    }

    private const val META_ORIGIN = "bc_origin"
    private const val META_MEDIA_ID = "bc_media_id"
    private const val META_TITLE = "bc_title"
    private const val META_ARTIST = "bc_artist"
    private const val META_ALBUM = "bc_album"
    private const val META_DURATION = "bc_duration"
    private const val META_ART = "bc_art"

    /** Set once a non-analysis request — the player or its read-ahead — has read this entry. */
    private const val META_PLAYBACK = "bc_playback"

    /** Set on an entry Automix's analysis-only YouTube Opus fetch filled. */
    private const val META_ANALYSIS = "bc_analysis"

    /** Set once the player has played the track from this entry. */
    private const val META_PLAYED = "bc_played"
    private const val MAX_NOTED_SONGS = 256
    private const val COPY_BUFFER_BYTES = 64 * 1024

    private const val CACHE_DIR_NAME = "audio_cache"
    private const val LEGACY_CACHE_DIR_NAME = "audio"
    private const val CACHE_STATE_PREFS = "audio_cache_state"
    private const val KEY_CACHE_FORMAT = "cache_format"

    /** Bumped only by a build whose keys or bytes the previous one's cache cannot be read under.
     * Bumping it empties the Cached songs folder for everyone who updates, so it is not for
     * ordinary releases. */
    private const val CACHE_FORMAT = 1
    private const val KEY_MATCHING_SCHEMA = "matching_schema"
    private const val MATCHING_SCHEMA = 2
    private const val ALT_SUFFIX = "#alt"

    /** Wraps [upstream] so everything played is written to disk on the way through, and anything
     * already there is served without a request. Local file and content URIs bypass disk caching
     * to prevent redundant writes. */
    fun playbackFactory(upstream: DataSource.Factory): DataSource.Factory = DataSource.Factory {
        val cacheDs = cacheFactory(upstream).createDataSource()
        val upstreamDs = upstream.createDataSource()
        object : DataSource {
            private var activeDs: DataSource = cacheDs

            override fun addTransferListener(transferListener: androidx.media3.datasource.TransferListener) {
                cacheDs.addTransferListener(transferListener)
                upstreamDs.addTransferListener(transferListener)
            }

            override fun open(dataSpec: DataSpec): Long {
                val scheme = dataSpec.uri.scheme
                activeDs = if (scheme == "file" || scheme == "content") {
                    upstreamDs
                } else {
                    settleDirectEntry(dataSpec.uri)
                    cacheDs
                }
                return activeDs.open(dataSpec)
            }

            override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
                activeDs.read(buffer, offset, length)

            override fun getUri(): Uri? = activeDs.uri

            override fun close() {
                activeDs.close()
            }
        }
    }

    /** Direct Source Stream's half of [heldByYouTube]: a track whose entry holds YouTube's Opus
     * from an earlier play — one made before the setting was on, or one that started on YouTube
     * and swapped up mid-song. */
    private fun settleDirectEntry(uri: Uri) {
        if (uri.scheme != "lilybloom" || uri.authority != "watch") return
        val videoId = uri.getQueryParameter("v") ?: return
        // A rendition of its own (an upgrade, a revert), the watch's capped
        // copy and Automix's Opus are none of this: each has its own entry.
        if (QualityUpgrade.cacheTag(uri) != null ||
            uri.getQueryParameter(WATCH_READ_PARAM) != null ||
            AutomixAnalysisSource.requestsYouTubeOpus(
                uri.getQueryParameter(AutomixAnalysisSource.OPUS_QUERY_PARAMETER),
            )
        ) {
            return
        }
        if (!DirectSourceGate.isActive() || StreamChoice.of(videoId) != null) return
        val key = keyFactory.buildCacheKey(DataSpec(uri))
        if (!heldByYouTube(key) || isOffline()) return
        try {
            runBlocking<Unit>(TrackLog.about(videoId)) {
                // The same hold the resolver applies, so a track prepared early
                // for a gapless start is not searched for before its window.
                DirectSourceGate.awaitOpen(videoId)
                val addon = runCatching { DirectSourceGate.lookup(videoId, SourceResolver.targetIn(uri)) }
                    .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                    .getOrNull()
                // Read-ahead may have settled it while this waited.
                if (StreamChoice.of(videoId) != null) return@runBlocking
                if (addon != null) {
                    dropYouTubeEntry(key, videoId)
                    // Pinned only once the Opus is really gone. Otherwise the
                    // addon's file would continue it, and YouTube finishing its
                    // own entry is the lesser loss.
                    if (!heldByYouTube(key)) {
                        StreamChoice.remember(videoId, addon, substituted = true)
                        return@runBlocking
                    }
                }
                runCatching { StreamResolver.resolve(videoId) }
                    .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                    .getOrNull()
                    ?.let { url ->
                        StreamChoice.remember(
                            videoId,
                            SourceStream(url, headers = StreamResolver.mediaHeadersFor(url)),
                            substituted = false,
                        )
                        DirectSourceGate.startedOnYouTube(videoId, SourceResolver.targetIn(uri))
                    }
            }
        } catch (e: InterruptedException) {
            // A released media period interrupts its loader; that is a skip.
            throw java.io.InterruptedIOException("direct lookup for $videoId interrupted")
        }
    }

    /** Clears [key]'s YouTube bytes so an addon's file can fill it from the top. */
    private fun dropYouTubeEntry(key: String, videoId: String) {
        runCatching { cache.removeResource(key) }
            .onSuccess { TrackLog.d(TAG, "dropped cached YouTube copy $key for the addon's", about = videoId) }
            .onFailure { TrackLog.d(TAG, "cache entry $key still in use: ${it.message}", about = videoId) }
    }

    private fun cacheFactory(upstream: DataSource.Factory) = CacheDataSource.Factory()
        .setCache(cache)
        .setUpstreamDataSourceFactory(upstream)
        .setCacheKeyFactory(keyFactory)
        // A cache write that fails (full disk, evicted mid-write) should drop
        // to streaming, not surface as a playback error.
        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    /** As [cacheFactory], minus [CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR] — for [fetch] alone,
     * never for playback. */
    private fun readAheadCacheFactory(upstream: DataSource.Factory) = CacheDataSource.Factory()
        .setCache(cache)
        .setUpstreamDataSourceFactory(upstream)
        .setCacheKeyFactory(keyFactory)

    /** Set once the player exists; read-ahead resolves streams the same way. */
    private var upstreamFactory: DataSource.Factory? = null

    fun setUpstream(factory: DataSource.Factory) {
        upstreamFactory = factory
    }

    /** A reader over [videoId]'s YouTube Opus, for the lyrics share video to cut the song's audio
     * from — and the URI to open it with. */
    fun opusShareSource(videoId: String): Pair<DataSource.Factory, Uri>? {
        if (!::cache.isInitialized) return null
        val upstream = upstreamFactory ?: return null
        val factory = CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(upstream)
            .setCacheKeyFactory { videoId }
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        return factory to Uri.parse(AutomixAnalysisSource.opusUri(videoId))
    }

    private var job: Job? = null
    private var pendingQueue: List<String> = emptyList()

    /** Gets the queue ahead of the one playing warmed up, in play order. */
    fun prefetchQueue(upcoming: List<Upcoming>) {
        val mediaIds = upcoming.map { it.mediaId }
        if (mediaIds == pendingQueue) return
        android.util.Log.d("BCFetchDebug", "prefetchQueue: head ${pendingQueue.firstOrNull()} -> ${mediaIds.firstOrNull()}")
        pendingQueue = mediaIds
        job?.cancel()
        // Both halves of the read-ahead below go through [StreamResolver], which speaks YouTube
        // ids and nothing else.
        val videoIds = mediaIds.filter { SourceRegistry.parseTrackKey(it) == null }
            // A track already on disk needs no reading ahead, and read-ahead speaks only to
            // googlevideo: warming one would spend mobile data fetching a second copy of a file
            // the listener deliberately saved.
            .filter { it !in Downloads.saved.value }
        // With substitution possible, only the *bytes* half drops out.
        val substitutable = SourceResolver.canSubstituteForYouTube()
        job = videoIds.firstOrNull()?.let { next ->
            val target = upcoming.firstOrNull { it.mediaId == next }?.target
            // A track the listener reverted plays from its own `#original` rendition — see
            // [OriginalVersion] — while read-ahead builds its spec from an id alone and so writes
            // under the plain key.
            val pinnedToYouTube = OriginalVersion.isPinned(next)
            scope.launch {
                // With substitution on, the *bytes* half above used to be switched off outright,
                // and the paragraph explaining why is still correct as far as it goes: read-ahead
                // resolving to YouTube on its own would write Opus into the entry a higher-ranked
                val youTubeFilled = heldByYouTube(cacheKeyOf(Uri.parse("lilybloom://watch?v=$next")))
                val warmed = if (substitutable && target != null && !pinnedToYouTube && !youTubeFilled) {
                    runCatching { SourceResolver.prefetchSubstitute(target) }
                        .onFailure { TrackLog.d(TAG, "warm-up substitute failed for $next: ${it.message}", about = next) }
                        .getOrNull()
                        ?.also { StreamChoice.remember(next, it, substituted = true) }
                } else {
                    null
                }
                // Safe to fill for the same reason in both cases: either nothing
                // outranks YouTube and read-ahead is the only writer, or a
                // source has been pinned and every writer now resolves to it.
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
                        // A track already pinned to another source has no use
                        // for a YouTube URL: nothing will ask for one, and
                        // minting it spends a client walk to fill a cache entry
                        // that is never read.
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

    /** Direct Source Stream's read-ahead: one track, the next, started once the playing one is
     * inside [DirectSourceGate.WINDOW_MS] of its transition. */
    fun prefetchDirect(upcoming: Upcoming) {
        directJob?.cancel()
        val id = upcoming.mediaId
        // A source-backed row resolves through its own source when opened, and
        // a downloaded or reverted track never reads this entry at all.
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
                    // An addon pinned over YouTube's Opus from an earlier play would have its head
                    // read straight off that Opus and its rest streamed after it — see
                    // [settleDirectEntry].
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

    /** A queued track as read-ahead needs it. [target] is what a cross-source match is made on, and
     * read-ahead cannot reach it any other way: it runs for tracks that are not the current item,
     * so the session's metadata is the wrong track's. */
    data class Upcoming(val mediaId: String, val target: TrackMatcher.Target)

    /** Nothing to read ahead for once playback stops. The queue is cleared with the job, so
     * resuming starts the fetch again rather than being mistaken for one already in hand. */
    fun cancel() {
        pendingQueue = emptyList()
        job?.cancel()
        job = null
    }

    /** Gets the whole of [videoId] onto disk, a range at a time. Progress is measured rather than
     * assumed: a pass that caches nothing means the entry is held by another writer — the listener
     * has skipped ahead and the player now owns this track. */
    private suspend fun fetchWhole(videoId: String) {
        repeat(MAX_ATTEMPTS) {
            // The race this retry loop exists to cover is the *queue's own*: cancelling [job]
            // tells a blocking network read to stop, but that takes until its next checkpoint, not
            // instantly.
            if (pendingQueue.firstOrNull() != videoId) {
                TrackLog.d(TAG, "$videoId is no longer the read-ahead target; stopping", about = videoId)
                return
            }
            if (cacheWholeOnce(videoId)) return
            delay(RETRY_DELAY_MS)
        }
        TrackLog.d(TAG, "stopped short of caching $videoId in full", about = videoId)
    }

    /** @return true once every range of [videoId] is on disk. */
    private suspend fun cacheWholeOnce(videoId: String): Boolean {
        val total = runCatching { StreamResolver.contentLength(videoId) }.getOrNull()
            ?: return false

        var position = 0L
        while (position < total) {
            // Checked per chunk, not just once per pass: a track long enough
            // to need several chunks can lose the race partway through one,
            // and a queue change mid-pass is exactly the "the player has it
            // now" case the guard in [fetchWhole] exists for.
            if (pendingQueue.firstOrNull() != videoId) return false
            val length = minOf(CHUNK_BYTES, total - position)
            if (cache.getCachedBytes(videoId, position, length) < length) {
                fetch(videoId, position, length)
                // Written nowhere means the entry is held elsewhere; the rest
                // of this pass would be just as wasted. See [fetch] for why
                // this can be true even though the fetch just above returned
                // without error.
                if (cache.getCachedBytes(videoId, position, length) < length) return false
            }
            position += length
        }
        return true
    }

    /** Pulls [length] bytes of whatever [uri] names into the cache, under [uri]'s own key rather
     * than the plain videoId. */
    /** What is actually on disk for [uri]'s rendition, as a log line. */
    fun cachedSummary(uri: Uri): String {
        val key = keyFactory.buildCacheKey(DataSpec(uri))
        val spans = cache.getCachedSpans(key).filter { it.isCached }
        if (spans.isEmpty()) return "$key holds nothing"
        val total = spans.sumOf { it.length }
        val ranges = spans.sortedBy { it.position }
            .joinToString(" ") { "[${it.position},${it.position + it.length})" }
        return "$key holds ${total / 1024}kB in ${spans.size} spans: $ranges"
    }

    suspend fun warmRange(uri: Uri, position: Long, length: Long) {
        val key = keyFactory.buildCacheKey(DataSpec(uri))
        fetch(key, uri, position, length)
    }

    /** Video ids whose analysis copy has already been asked for this session. A set, not a size:
     * the fetch is sized once from the track's real length rather than grown into over several
     * rounds — see [analysisHeadSize]. */
    private val analysisHeads = ConcurrentHashMap<String, Boolean>()

    /** Video ids with a head fetch in the air, so a tick cannot stack another on top. */
    private val analysisHeadsInFlight = ConcurrentHashMap.newKeySet<String>()

    /** How many bytes each track's last round asked for — the only way for [awaitAnalysisHead] to
     * tell a finished head from one the round left part-written. See [alignmentHeadComplete]. */
    private val analysisHeadWant = ConcurrentHashMap<String, Long>()

    /** Pulls [uri]'s recording onto disk under the plain YouTube key, so Smart Fade has something
     * to measure; sized by [analysisHeadSize]. */
    /**
     * Enough of a YouTube Opus head to decode the opening window
     * [com.lilybloom.music.playback.smart.VersionAudioAligner] measures.
     */
    const val MIN_ALIGNMENT_PREFIX_BYTES = 800L * 1024

    /** How many passes [awaitAnalysisHead] may start at a head. One is the normal case; the rest
     * exist for a round that ends part-written, which is the failure worth spending a fetch on
     * again. */
    private const val MAX_ALIGNMENT_HEAD_ROUNDS = 3

    /** Gap kept before a retry claims the track again. Claiming and registering the claim are two
     * statements in [requestAnalysisHead]; without a gap. */
    private const val HEAD_ROUND_SETTLE_MS = 500L

    /** Pulls the analysis head for [uri] if needed and waits until enough of the opening is on disk
     * to align two versions of a track. */
    suspend fun awaitAnalysisHead(uri: Uri, timeoutMs: Long = 20_000L): Boolean {
        if (!::cache.isInitialized) return false
        val videoId = uri.getQueryParameter("v") ?: return false
        if (alignmentHeadComplete(videoId)) return true
        val opus = Uri.parse(AutomixAnalysisSource.opusUri(videoId))
        // A previous round that wrote nothing would otherwise block retries
        // for the rest of the session.
        if (videoId !in analysisHeadsInFlight) {
            analysisHeads.remove(videoId)
        }
        requestAnalysisHead(opus)
        var rounds = 1
        var askedAt = SystemClock.elapsedRealtime()
        val deadline = askedAt + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            if (alignmentHeadComplete(videoId)) return true
            if (videoId !in analysisHeadsInFlight) {
                if (rounds >= MAX_ALIGNMENT_HEAD_ROUNDS) return alignmentHeadComplete(videoId)
                val now = SystemClock.elapsedRealtime()
                if (now - askedAt >= HEAD_ROUND_SETTLE_MS) {
                    // A round that got as far as its lock probe — the few dozen kilobytes written
                    // before the stream underneath them was refused — used to count as bytes on
                    // disk and block every later attempt.
                    if (alignmentPrefixBytes(videoId) < MIN_ALIGNMENT_PREFIX_BYTES) {
                        analysisHeads.remove(videoId)
                        requestAnalysisHead(opus)
                        rounds++
                    }
                    askedAt = now
                }
            }
            delay(40)
        }
        return alignmentHeadComplete(videoId)
    }

    /** Whether [videoId]'s opening is as complete as it is ever going to be: past
     * [MIN_ALIGNMENT_PREFIX_BYTES], or as much as the round asked for once that round has stopped
     * writing. */
    private fun alignmentHeadComplete(videoId: String): Boolean {
        val held = alignmentPrefixBytes(videoId)
        if (held >= MIN_ALIGNMENT_PREFIX_BYTES) return true
        val want = analysisHeadWant[videoId] ?: return false
        if (videoId in analysisHeadsInFlight) return false
        return held >= want
    }

    /** The figure [VersionAudioAligner] opens by: the largest same-source (non-`#alt`) copy when it
     * is big enough to measure, and the largest copy of any kind otherwise. */
    private fun alignmentPrefixBytes(videoId: String): Long {
        val watch = Uri.parse("lilybloom://watch?v=$videoId")
        val opus = Uri.parse(AutomixAnalysisSource.opusUri(videoId))
        val renditions = renditionsOf(watch)
        val sameSource = renditions
            .filter { !it.key.endsWith("#alt") }
            .maxOfOrNull { it.cachedPrefix } ?: 0L
        if (sameSource >= MIN_ALIGNMENT_PREFIX_BYTES) return sameSource
        return maxOf(
            cachedPrefixBytes(opus),
            cachedPrefixBytes(watch),
            renditions.maxOfOrNull { it.cachedPrefix } ?: 0L,
        )
    }

    fun requestAnalysisHead(uri: Uri) {
        // Each of these gates used to stop a head dead with nothing in the
        // log to show for it: an unwired cache or upstream looked from the
        // outside exactly like a network that refuses everything.
        if (!::cache.isInitialized) {
            TrackLog.w(TAG, "analysis head for $uri not started: cache is not initialised")
            return
        }
        if (upstreamFactory == null) {
            TrackLog.w(TAG, "analysis head for $uri not started: no upstream yet")
            return
        }
        val videoId = uri.getQueryParameter("v") ?: return
        // One round per track per session, and it is sized correctly up front
        // rather than grown into. See [analysisHeadSize] for why growing it was
        // the wrong shape.
        if (analysisHeads.putIfAbsent(videoId, true) != null) return
        // Checked before the round is claimed, so the playback thread pays a set
        // lookup per tick rather than queueing coroutines four times a second on
        // top of a fetch that is still running.
        if (!analysisHeadsInFlight.add(videoId)) return
        scope.launch {
            try {
                val total = runCatching { StreamResolver.contentLength(videoId) }
                    .onFailure {
                        TrackLog.w(TAG, "contentLength failed for $videoId: ${it.message}", videoId)
                    }
                    .getOrNull() ?: 0L
                val want = analysisHeadSize(total)
                analysisHeadWant[videoId] = want
                TrackLog.w(
                    TAG,
                    "analysis head round for $videoId: total=$total want=$want " +
                        "held=${alignmentPrefixBytes(videoId)}",
                    videoId,
                )
                if (!clearPartialHead(videoId, want)) {
                    TrackLog.w(TAG, "analysis head round for $videoId skipped: partial is held elsewhere", videoId)
                    return@launch
                }
                fetch(
                    cacheKey = videoId,
                    // Do not inherit a JioSaavn/lossless StreamChoice from
                    // playback. The base key is reserved for the lightweight
                    // YouTube Opus copy used by Automix analysis.
                    uri = Uri.parse(AutomixAnalysisSource.opusUri(videoId)),
                    position = 0,
                    length = want,
                    pinKey = true,
                )
                if (alignmentPrefixBytes(videoId) < MIN_ALIGNMENT_PREFIX_BYTES) {
                    // The plain Opus copy would not come: on the networks where its googlevideo
                    // resolve fails it never does, while playback of the very same track is
                    // unbothered because it reads whichever source the substitution chose.
                    pull(
                        videoId,
                        Uri.parse("lilybloom://watch?v=$videoId"),
                        0,
                        want,
                        /* pinKey = */ false,
                    )
                }
                if (total > 0) recordContentLength(videoId, total)
                val held = alignmentPrefixBytes(videoId)
                if (held < MIN_ALIGNMENT_PREFIX_BYTES) {
                    // The one line that says *this* fetch failed, as opposed to
                    // the read-ahead chatter around it: every cause below
                    // already logs its own message at debug, but nothing said
                    // where a round ended or what it had to work with.
                    TrackLog.w(
                        TAG,
                        "analysis head for $videoId came up short: " +
                            "held=$held want=$want total=$total " +
                            "(cause in the read-ahead lines around this one)",
                        videoId,
                    )
                }
            } finally {
                analysisHeadsInFlight.remove(videoId)
            }
        }
    }

    /** How much of a track to pull for the analyzer, decided once from its real size. */
    private fun analysisHeadSize(total: Long): Long =
        if (total > 0) minOf(total, MAX_ANALYSIS_TRACK_BYTES) else MAX_ANALYSIS_HEAD_BYTES

    /** Makes sure [videoId]'s entry is either empty or already covers [want] before anything writes
     * to it. */
    private fun clearPartialHead(videoId: String, want: Long): Boolean {
        val held = cache.getCachedBytes(videoId, 0, want)
        if (held <= 0L) return true
        if (held >= want) return false
        return runCatching { cache.removeResource(videoId) }
            .onSuccess {
                TrackLog.d(TAG, "cleared partial analysis head for $videoId ($held of $want)", about = videoId)
            }
            .onFailure {
                TrackLog.d(TAG, "partial head for $videoId is in use: ${it.message}", about = videoId)
            }
            .isSuccess
    }

    /** Writes [videoId]'s real size into its cache metadata, which a bounded fetch does not. Media3
     * records a resource's length from a response that describes the whole resource. */
    private fun recordContentLength(videoId: String, total: Long) {
        if (ContentMetadata.getContentLength(cache.getContentMetadata(videoId)) > 0) return
        if (total <= 0) return
        runCatching {
            cache.applyContentMetadataMutations(
                videoId,
                ContentMetadataMutations().apply { ContentMetadataMutations.setContentLength(this, total) },
            )
        }.onFailure { TrackLog.d(TAG, "could not record length for $videoId: ${it.message}", about = videoId) }
    }

    /** True once every byte of [uri]'s rendition is on disk. Automix's analyzer needs this before
     * it can safely decode a track: a partially fetched file may not even have a parsable
     * container. */
    fun isFullyCached(uri: Uri): Boolean {
        val contentLength = contentLengthOf(uri)
        if (contentLength <= 0) return false
        // [Cache.getCachedLength], not [Cache.getCachedBytes]. The latter counts every cached byte
        // in the span *however it is scattered*, so a rendition with holes in it.
        return cachedPrefixBytes(uri) >= contentLength
    }

    /** The full size of [uri]'s rendition in bytes, or 0 when it isn't known yet. Read from the
     * content metadata Media3 recorded from the upstream response the first time anything opened
     * this rendition, so it is available well before the bytes are. */
    fun contentLengthOf(uri: Uri): Long {
        if (!::cache.isInitialized) return 0L
        val key = keyFactory.buildCacheKey(DataSpec(uri))
        return ContentMetadata.getContentLength(cache.getContentMetadata(key)).coerceAtLeast(0L)
    }

    /** How many bytes of [uri]'s rendition are on disk *contiguously from the start*, which is the
     * only measure a head-only decode can act on: a rendition holding its last megabyte and
     * nothing else has plenty of cached bytes and no parsable beginning. */
    fun cachedPrefixBytes(uri: Uri): Long {
        if (!::cache.isInitialized) return 0L
        val key = keyFactory.buildCacheKey(DataSpec(uri))
        // Probed over a fixed span rather than the content length. The length is only recorded
        // once something has *opened* the rendition, and the whole point of this measurement is a
        // track nothing has opened yet.
        val probe = contentLengthOf(uri).takeIf { it > 0 } ?: HEAD_PROBE_BYTES
        // Negative means "this many bytes of hole", i.e. position 0 isn't cached at all.
        return cache.getCachedLength(key, 0, probe).coerceAtLeast(0L)
    }

    /** One rendition of a recording, as Automix's analyzer sees it. [key] is a cache key, not a
     * URI: the point of this type is to name a rendition the *player* is not using, which no URI
     * in hand refers to. */
    data class Rendition(val key: String, val contentLength: Long, val cachedPrefix: Long) {
        val isComplete: Boolean get() = contentLength > 0 && cachedPrefix >= contentLength
    }

    /** Every rendition of [uri]'s recording that is on disk, cheapest first. One videoId owns up to
     * three cache entries — the Opus stream YouTube serves, a substituted source's copy (`#alt`),
     * and a quality upgrade (`#<rendition>`); see [keyFactory]. */
    fun renditionsOf(uri: Uri): List<Rendition> {
        if (!::cache.isInitialized) return emptyList()
        val videoId = uri.getQueryParameter("v")
            ?: return listOfNotNull(renditionFor(keyFactory.buildCacheKey(DataSpec(uri))))
        return renditionKeysFor(videoId)
            .mapNotNull(::renditionFor)
            .sortedBy { it.contentLength }
    }

    /** Which cache keys belong to [videoId], memoized. [SimpleCache.getKeys] copies the entire key
     * set on every call, and this runs on the main thread twice per crossfade tick — four times a
     * second, against a cache holding every track ever played. */
    private fun renditionKeysFor(videoId: String): List<String> {
        val now = SystemClock.elapsedRealtime()
        renditionKeys[videoId]?.let { (at, keys) ->
            if (now - at < RENDITION_KEYS_TTL_MS) return keys
        }
        val keys = cache.keys.filter { it == videoId || it.startsWith("$videoId#") }
        // An empty answer is never remembered. The head round asks this question a moment before
        // it starts writing — to log `held=` — and a five-second "no keys" memo taken then hides
        // the very bytes it is about to write from [renditionsOf].
        if (keys.isNotEmpty()) {
            renditionKeys[videoId] = now to keys
        } else {
            renditionKeys.remove(videoId)
        }
        return keys
    }

    private val renditionKeys = ConcurrentHashMap<String, Pair<Long, List<String>>>()

    /** The cache key [uri] itself resolves to right now — the rendition the player is using. */
    fun cacheKeyOf(uri: Uri): String = keyFactory.buildCacheKey(DataSpec(uri))

    private fun renditionFor(key: String): Rendition? {
        val contentLength =
            ContentMetadata.getContentLength(cache.getContentMetadata(key)).coerceAtLeast(0L)
        val probe = contentLength.takeIf { it > 0 } ?: HEAD_PROBE_BYTES
        val prefix = cache.getCachedLength(key, 0, probe).coerceAtLeast(0L)
        return if (prefix <= 0L) null else Rendition(key, contentLength, prefix)
    }

    /** A reader over one named [Rendition], whatever the player is currently using. */
    fun renditionDataSource(uri: Uri, rendition: Rendition): MediaDataSource =
        CacheMediaDataSource(
            CacheDataSource.Factory()
                .setCache(cache)
                .setUpstreamDataSourceFactory(NoUpstream)
                .setCacheKeyFactory { rendition.key }
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
                .createDataSource(),
            uri,
        )

    /** A random-access reader over [uri]'s cached bytes, for the analyzer to hand to
     * [android.media.MediaExtractor]. Null when the rendition isn't fully cached yet — analysis
     * always treats that as "not ready" rather than reading a partial file. */
    fun mediaDataSource(uri: Uri): MediaDataSource? {
        if (!isFullyCached(uri)) return null
        return CacheMediaDataSource(cacheFactory(NoUpstream).createDataSource(), uri)
    }

    /** The same reader over a rendition that is still downloading, for Smart Fade's head-only pass. */
    fun headMediaDataSource(uri: Uri): MediaDataSource? {
        if (cachedPrefixBytes(uri) <= 0L) return null
        return CacheMediaDataSource(cacheFactory(NoUpstream).createDataSource(), uri)
    }

    /** Never fetches. For a fully cached rendition nothing should reach this; for a partially
     * cached one, throwing is how a read past the cached prefix becomes an end-of-stream instead
     * of a download. */
    private object NoUpstream : DataSource.Factory {
        override fun createDataSource(): DataSource = object : DataSource {
            override fun addTransferListener(transferListener: TransferListener) {}
            override fun open(dataSpec: DataSpec): Long =
                throw IOException("Automix analysis reads only cached bytes; no upstream is wired up")
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
                throw IOException("Automix analysis reads only cached bytes; no upstream is wired up")
            override fun getUri(): Uri? = null
            override fun close() {}
        }
    }

    /** Adapts a Media3 [DataSource] (reading only from [cache]) to the [MediaDataSource] interface
     * [android.media.MediaExtractor] wants. */
    private class CacheMediaDataSource(
        private val dataSource: DataSource,
        private val uri: Uri,
    ) : MediaDataSource() {
        private var isOpen = false
        private var openPosition = -1L

        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
            if (size == 0) return 0
            if (!isOpen || position != openPosition) {
                closeUpstream()
                val available = try {
                    dataSource.open(DataSpec.Builder().setUri(uri).setPosition(position).build())
                } catch (error: IOException) {
                    return -1
                }
                isOpen = true
                openPosition = position
                if (available == 0L) return -1
            }
            val count = try {
                dataSource.read(buffer, offset, size)
            } catch (error: IOException) {
                closeUpstream()
                return -1
            }
            if (count == C.RESULT_END_OF_INPUT) {
                closeUpstream()
                return -1
            }
            openPosition += count
            return count
        }

        override fun getSize(): Long {
            closeUpstream()
            return try {
                dataSource.open(DataSpec(uri))
            } catch (error: IOException) {
                -1L
            } finally {
                closeUpstream()
            }
        }

        override fun close() {
            closeUpstream()
        }

        private fun closeUpstream() {
            if (isOpen) {
                runCatching { dataSource.close() }
                isOpen = false
            }
        }
    }

    /** Pulls [length] bytes of [videoId] from [position] into the cache. [CacheWriter] fetches only
     * the gaps, so a range already partly on disk — from a track played earlier, or skipped back
     * to — costs only the rest. */
    private suspend fun fetch(videoId: String, position: Long, length: Long) =
        fetch(videoId, Uri.parse("lilybloom://watch?v=$videoId"), position, length)

    /** [pinKey] forces the write to land under [cacheKey] instead of wherever [keyFactory] would
     * put it. */
    private suspend fun fetch(
        cacheKey: String,
        uri: Uri,
        position: Long,
        length: Long,
        pinKey: Boolean = false,
    ) {
        if (upstreamFactory == null) return
        if (cache.getCachedBytes(cacheKey, position, length) >= length) return

        // A cheap first knock rather than the whole range on the door.
        if (length > LOCK_PROBE_BYTES) {
            pull(cacheKey, uri, position, LOCK_PROBE_BYTES, pinKey)
            if (cache.getCachedBytes(cacheKey, position, LOCK_PROBE_BYTES) < LOCK_PROBE_BYTES) return
        }
        pull(cacheKey, uri, position, length, pinKey)
    }

    /** The actual network pull behind [fetch], unconditional and unchecked. */
    private suspend fun pull(cacheKey: String, uri: Uri, position: Long, length: Long, pinKey: Boolean) {
        val upstream = upstreamFactory ?: return

        // Whose track this is, taken off the URI rather than off [cacheKey]:
        // the key splits a track's renditions apart on purpose, and reading
        // ahead is the clearest case there is of work logged nowhere near the
        // track it is for. See [TrackLog.about].
        val about = mediaIdIn(uri)
        // Read-ahead is the app's largest consumer of bandwidth and, until this line existed, its
        // most invisible: whole tracks were pulled down while a listener waited on a resolve for
        // the track in front of them, and nothing in the log said so.
        val fetchStart = SystemClock.elapsedRealtime()
        TrackLog.d(TAG, "read-ahead fetching $cacheKey [$position, ${position + length})", about = about)

        val source = readAheadCacheFactory(upstream)
            .apply { if (pinKey) setCacheKeyFactory { cacheKey } }
            .createDataSource()
        val spec = DataSpec.Builder()
            .setUri(uri)
            .setPosition(position)
            .setLength(length)
            .build()
        val writer = CacheWriter(source, spec, /* temporaryBuffer = */ null, /* listener = */ null)

        runCatching {
            withContext(Dispatchers.IO) {
                // CacheWriter blocks in a read loop and checks this flag between
                // reads; cancelling the coroutine alone would leave it running.
                val handle = coroutineContext.job.invokeOnCompletion { writer.cancel() }
                try {
                    writer.cache()
                } finally {
                    handle.dispose()
                }
            }
        }.onFailure {
            // Expected on a skip, and never worth failing playback over — see
            // [readAheadCacheFactory] for why this is now also the ordinary
            // shape of losing the race to the player.
            TrackLog.d(TAG, "read-ahead stopped for $cacheKey: ${it.message}", about = about)
        }.onSuccess {
            TrackLog.d(
                TAG,
                "read-ahead fetched $cacheKey [$position, ${position + length}) in " +
                    "${SystemClock.elapsedRealtime() - fetchStart}ms",
                about = about,
            )
        }
    }
}

/** How many leading bytes [cachedContainerOf] needs to tell the containers apart. */
internal const val CONTAINER_MAGIC_BYTES = 12

/** The file extension and MIME type a download of a cached file is filed under, from the file's
 * first [CONTAINER_MAGIC_BYTES] — or null for anything that is not WebM, MP4 or FLAC, which a
 * download made from the cache refuses rather than misnames. */
internal fun cachedContainerOf(magic: ByteArray): Pair<String, String>? {
    if (magic.size < CONTAINER_MAGIC_BYTES) return null
    fun ascii(from: Int, to: Int) = String(magic, from, to - from, Charsets.US_ASCII)
    return when {
        magic[0] == 0x1A.toByte() && magic[1] == 0x45.toByte() &&
            magic[2] == 0xDF.toByte() && magic[3] == 0xA3.toByte() -> "webm" to "audio/webm"
        ascii(4, 8) == "ftyp" -> "m4a" to "audio/mp4"
        ascii(0, 4) == "fLaC" -> "flac" to "audio/flac"
        else -> null
    }
}
