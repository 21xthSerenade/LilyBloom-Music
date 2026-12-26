@file:OptIn(androidx.media3.common.util.UnstableApi::class)
package com.lilybloom.music.playback

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import com.lilybloom.music.R
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.playback.smart.AutomixAnalysisSource
import androidx.media3.common.C
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.ContentMetadataMutations
import java.io.IOException
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.sources.SourceKind
import com.lilybloom.music.data.sources.SourceRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Remembers [songs]' metadata for the cache entries they are about to fill. */
internal fun AudioCache.noteSongsImpl(songs: List<Song>) {
    val playable = songs.filter { it.localUri == null && it.videoId.isNotBlank() }
    if (playable.isEmpty()) return
    if (notedSongs.size > MAX_NOTED_SONGS) notedSongs.clear()
    playable.forEach { notedSongs[it.videoId] = it }
    if (!this::cache.isInitialized) return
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

/** The track [song] just became current, playing from [uri]. */
internal fun AudioCache.notePlayedImpl(song: Song, uri: Uri?) {
    if (song.localUri != null || song.videoId.isBlank()) return
    if (playedIds.size > MAX_NOTED_SONGS) playedIds.clear()
    playedIds += song.videoId
    noteSongs(listOf(song))
    if (!this::cache.isInitialized || uri?.scheme != "lilybloom") return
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

/** Tags the cache entry [spec] is filling with who is serving it. */
internal fun AudioCache.recordServedImpl(spec: DataSpec, servedUrl: String) {
    if (!this::cache.isInitialized) return
    if (spec.uri.scheme != "lilybloom") return
    val mediaId = mediaIdIn(spec.uri) ?: return
    val key = spec.key ?: keyFactory.buildCacheKey(spec)
    val origin = originOf(spec.uri, mediaId, servedUrl)
    val song = notedSongs[mediaId]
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

/** Every track the player has played from YouTube or JioSaavn audio that is still on disk. */
internal suspend fun AudioCache.cachedSongsImpl(): List<AudioCache.CachedSong> = withContext(Dispatchers.IO) {
    if (!this::cache.isInitialized) return@withContext emptyList()
    class Entry(
        val origin: AudioCache.Origin,
        val meta: ContentMetadata,
        val bytes: Long,
        val touched: Long,
        val complete: Boolean,
    )
    val byTrack = LinkedHashMap<String, MutableList<Entry>>()
    for (key in cache.keys) {
        val meta = runCatching { cache.getContentMetadata(key) }.getOrNull() ?: continue
        val origin = meta.get(META_ORIGIN, null as String?)
            ?.let { runCatching { AudioCache.Origin.valueOf(it) }.getOrNull() }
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
        AudioCache.CachedSong(
            song = Song(
                videoId = mediaId,
                title = field(META_TITLE) ?: noted?.title?.takeIf(String::isNotBlank) ?: mediaId,
                artist = field(META_ARTIST) ?: noted?.artist.orEmpty(),
                thumbnailUrl = art,
                durationText = field(META_DURATION) ?: noted?.durationText,
                albumName = field(META_ALBUM) ?: noted?.albumName,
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

/** Tags music-video bytes in the shared pool for the Video tab. */
internal fun AudioCache.noteVideoImpl(song: Song) {
    if (song.videoId.isBlank()) return
    notedSongs[song.videoId] = song
    if (!this::cache.isInitialized) return
    scope.launch {
        cache.keys.filter { it.startsWith("music-video:${song.videoId}:") }.forEach { key ->
            runCatching {
                cache.applyContentMetadataMutations(
                    key,
                    ContentMetadataMutations().also { describe(it, song, null) },
                )
            }
        }
    }
}

/** Music videos held in the shared pool, newest first. */
internal suspend fun AudioCache.cachedVideosImpl(): List<AudioCache.CachedSong> = withContext(Dispatchers.IO) {
    if (!this::cache.isInitialized) return@withContext emptyList()
    val byVideo = LinkedHashMap<String, MutableList<String>>()
    cache.keys.filter { it.startsWith("music-video:") }.forEach { key ->
        val videoId = key.removePrefix("music-video:").substringBefore(':')
        if (videoId.isNotBlank()) byVideo.getOrPut(videoId) { mutableListOf() } += key
    }
    byVideo.mapNotNull { (videoId, keys) ->
        val spans = keys.flatMap { cache.getCachedSpans(it) }
            .filter { it.isCached && it.file?.exists() == true }
        val bytes = spans.sumOf { it.length }
        if (bytes <= 0L) return@mapNotNull null
        val touched = spans.maxOf { it.lastTouchTimestamp }
        fun field(name: String): String? = keys.firstNotNullOfOrNull { key ->
            runCatching { cache.getContentMetadata(key).get(name, null as String?) }
                .getOrNull()?.takeIf(String::isNotBlank)
        }
        val noted = notedSongs[videoId]
        AudioCache.CachedSong(
            song = Song(
                videoId = videoId,
                title = field(META_TITLE) ?: noted?.title?.takeIf(String::isNotBlank) ?: videoId,
                artist = field(META_ARTIST) ?: noted?.artist.orEmpty(),
                thumbnailUrl = field(META_ART) ?: noted?.thumbnailUrl
                    ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
                durationText = field(META_DURATION) ?: noted?.durationText,
                albumName = field(META_ALBUM) ?: noted?.albumName,
                downloadFormat = formatBytes(bytes),
                localDateAddedSeconds = touched / 1000,
                isVideo = true,
                isOfficialMusicVideo = true,
            ),
            origin = AudioCache.Origin.YOUTUBE,
            bytes = bytes,
            lastUsedMs = touched,
            complete = false,
        )
    }.sortedByDescending { it.lastUsedMs }
}

/** Whether the cache holds any bytes of [mediaId]. */
internal fun AudioCache.holdsImpl(mediaId: String): Boolean {
    if (!this::cache.isInitialized || mediaId.isBlank()) return false
    return keysOf(mediaId).any { key -> cache.getCachedSpans(key).any { it.isCached } }
}

/** Takes every rendition of [mediaId] off disk. */
internal suspend fun AudioCache.removeImpl(mediaId: String): Int = withContext(Dispatchers.IO) {
    if (!this::cache.isInitialized || mediaId.isBlank()) return@withContext 0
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

/** The best complete copy of [mediaId] the cache holds. */
internal fun AudioCache.completeCopyOfImpl(mediaId: String): AudioCache.CompleteCopy? {
    if (!this::cache.isInitialized || mediaId.isBlank()) return null
    return keysOf(mediaId)
        .filterNot { it.endsWith("#watch") }
        .filterNot { key ->
            runCatching { cache.getContentMetadata(key).get(META_ORIGIN, null as String?) }
                .getOrNull() == AudioCache.Origin.OTHER.name
        }
        .mapNotNull { key ->
            val length = runCatching { ContentMetadata.getContentLength(cache.getContentMetadata(key)) }
                .getOrDefault(C.LENGTH_UNSET.toLong())
            if (length <= 0 || !cache.isCached(key, 0, length)) return@mapNotNull null
            val (extension, mime) = containerOf(key) ?: return@mapNotNull null
            AudioCache.CompleteCopy(key, length, extension, mime)
        }
        .maxByOrNull { it.length }
}


/** Writes [copy] to [sink] from disk alone, never the network. */
internal suspend fun AudioCache.copyOutImpl(
    copy: AudioCache.CompleteCopy,
    sink: java.io.OutputStream,
    onProgress: (written: Long, total: Long) -> Unit,
) = withContext(Dispatchers.IO) {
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

/** Drops every entry an addon or module filled ([AudioCache.Origin.OTHER]) that cannot be kept. */
internal fun AudioCache.dropForeignEntriesImpl(keep: Set<String>, keepAnalysis: Boolean = false) {
    if (!this::cache.isInitialized) return
    scope.launch {
        var dropped = 0
        cache.keys.toList().forEach { key ->
            val meta = runCatching { cache.getContentMetadata(key) }.getOrNull() ?: return@forEach
            val foreign = meta.get(META_ORIGIN, null as String?) == AudioCache.Origin.OTHER.name &&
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

internal val AudioCache.Origin.label: String
    get() = when (this) {
        AudioCache.Origin.YOUTUBE -> SourceKind.YOUTUBE.label
        AudioCache.Origin.JIOSAAVN -> SourceKind.JIOSAAVN.label
        AudioCache.Origin.OTHER -> "Addon"
    }

/** Who filled the entry the player reads [uri] from, as [recordServed] tagged it. */
internal fun AudioCache.originOfImpl(uri: Uri): AudioCache.Origin? {
    if (!this::cache.isInitialized || uri.scheme != "lilybloom") return null
    val key = keyFactory.buildCacheKey(DataSpec(uri))
    return runCatching { cache.getContentMetadata(key).get(META_ORIGIN, null as String?) }
        .getOrNull()
        ?.let { name -> AudioCache.Origin.values().firstOrNull { it.name == name } }
}

/** Whether [key] already holds bytes of YouTube's own stream. */
internal fun AudioCache.heldByYouTubeImpl(key: String?): Boolean {
    if (key == null || !this::cache.isInitialized) return false
    return runCatching {
        cache.getCachedSpans(key).isNotEmpty() &&
            cache.getContentMetadata(key).get(META_ORIGIN, null as String?) == AudioCache.Origin.YOUTUBE.name
    }.getOrDefault(false)
}

/** Whether the device has no usable connection right now. */
internal fun AudioCache.isOfflineImpl(): Boolean {
    if (!this::appContext.isInitialized) return false
    val connectivity = appContext.getSystemService(ConnectivityManager::class.java) ?: return false
    val capabilities = runCatching { connectivity.getNetworkCapabilities(connectivity.activeNetwork) }
        .getOrNull()
    return capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) != true
}

