@file:OptIn(androidx.media3.common.util.UnstableApi::class)
package com.lilybloom.music.playback

import android.media.MediaDataSource
import android.net.Uri
import android.os.SystemClock
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.playback.smart.AutomixAnalysisSource
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.ContentMetadata
import java.io.IOException
import com.lilybloom.music.data.innertube.StreamResolver
import com.lilybloom.music.data.sources.SourceResolver
import com.lilybloom.music.data.sources.SourceStream
import kotlinx.coroutines.runBlocking

/** Direct Source Stream's half of [heldByYouTube]. */
internal fun AudioCache.settleDirectEntry(uri: Uri) {
    if (uri.scheme != "lilybloom" || uri.authority != "watch") return
    val videoId = uri.getQueryParameter("v") ?: return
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
            DirectSourceGate.awaitOpen(videoId)
            val addon = runCatching { DirectSourceGate.lookup(videoId, SourceResolver.targetIn(uri)) }
                .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                .getOrNull()
            if (StreamChoice.of(videoId) != null) return@runBlocking
            if (addon != null) {
                dropYouTubeEntry(key, videoId)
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
        throw java.io.InterruptedIOException("direct lookup for $videoId interrupted")
    }
}

/** Clears [key]'s YouTube bytes so an addon's file can fill it from the top. */
internal fun AudioCache.dropYouTubeEntry(key: String, videoId: String) {
    runCatching { cache.removeResource(key) }
        .onSuccess { TrackLog.d(TAG, "dropped cached YouTube copy $key for the addon's", about = videoId) }
        .onFailure { TrackLog.d(TAG, "cache entry $key still in use: ${it.message}", about = videoId) }
}

internal fun AudioCache.cacheFactory(upstream: DataSource.Factory) = CacheDataSource.Factory()
    .setCache(cache)
    .setUpstreamDataSourceFactory(upstream)
    .setCacheKeyFactory(keyFactory)
    .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

/** As [cacheFactory], minus [CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR]. */
internal fun AudioCache.readAheadCacheFactory(upstream: DataSource.Factory) = CacheDataSource.Factory()
    .setCache(cache)
    .setUpstreamDataSourceFactory(upstream)
    .setCacheKeyFactory(keyFactory)

/** Which cache keys belong to [videoId], memoized. */
internal fun AudioCache.renditionKeysFor(videoId: String): List<String> {
    val now = SystemClock.elapsedRealtime()
    renditionKeys[videoId]?.let { (at, keys) ->
        if (now - at < RENDITION_KEYS_TTL_MS) return keys
    }
    val keys = cache.keys.filter { it == videoId || it.startsWith("$videoId#") }
    if (keys.isNotEmpty()) {
        renditionKeys[videoId] = now to keys
    } else {
        renditionKeys.remove(videoId)
    }
    return keys
}

internal fun AudioCache.renditionFor(key: String): AudioCache.Rendition? {
    val contentLength =
        ContentMetadata.getContentLength(cache.getContentMetadata(key)).coerceAtLeast(0L)
    val probe = contentLength.takeIf { it > 0 } ?: HEAD_PROBE_BYTES
    val prefix = cache.getCachedLength(key, 0, probe).coerceAtLeast(0L)
    return if (prefix <= 0L) null else AudioCache.Rendition(key, contentLength, prefix)
}

/** Never fetches. */
internal object NoUpstream : DataSource.Factory {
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

/** Adapts a Media3 [DataSource] (reading only from [cache]) to the [MediaDataSource]. */
internal class CacheMediaDataSource(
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
