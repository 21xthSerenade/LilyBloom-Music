@file:OptIn(androidx.media3.common.util.UnstableApi::class)
package com.lilybloom.music.playback

import android.net.Uri
import android.os.SystemClock
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.playback.smart.AutomixAnalysisSource
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.ContentMetadataMutations
import com.lilybloom.music.data.innertube.StreamResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/** Gets the whole of [videoId] onto disk, a range at a time. */
internal suspend fun AudioCache.fetchWhole(videoId: String) {
    repeat(MAX_ATTEMPTS) {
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
internal suspend fun AudioCache.cacheWholeOnce(videoId: String): Boolean {
    val total = runCatching { StreamResolver.contentLength(videoId) }.getOrNull()
        ?: return false

    var position = 0L
    while (position < total) {
        if (pendingQueue.firstOrNull() != videoId) return false
        val length = minOf(CHUNK_BYTES, total - position)
        if (cache.getCachedBytes(videoId, position, length) < length) {
            fetch(videoId, position, length)
            if (cache.getCachedBytes(videoId, position, length) < length) return false
        }
        position += length
    }
    return true
}

/** Whether [videoId]'s opening is as complete as it is ever going to be. */
internal fun AudioCache.alignmentHeadComplete(videoId: String): Boolean {
    val held = alignmentPrefixBytes(videoId)
    if (held >= MIN_ALIGNMENT_PREFIX_BYTES) return true
    val want = analysisHeadWant[videoId] ?: return false
    if (videoId in analysisHeadsInFlight) return false
    return held >= want
}

/** The figure [VersionAudioAligner] opens by. */
internal fun AudioCache.alignmentPrefixBytes(videoId: String): Long {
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

/** How much of a track to pull for the analyzer, decided once from its real size. */
internal fun AudioCache.analysisHeadSize(total: Long): Long =
    if (total > 0) minOf(total, MAX_ANALYSIS_TRACK_BYTES) else MAX_ANALYSIS_HEAD_BYTES

/** Makes sure [videoId]'s entry is either empty or already covers [want] before anything. */
internal fun AudioCache.clearPartialHead(videoId: String, want: Long): Boolean {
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

/** Writes [videoId]'s real size into its cache metadata, which a bounded fetch does not. */
internal fun AudioCache.recordContentLength(videoId: String, total: Long) {
    if (ContentMetadata.getContentLength(cache.getContentMetadata(videoId)) > 0) return
    if (total <= 0) return
    runCatching {
        cache.applyContentMetadataMutations(
            videoId,
            ContentMetadataMutations().apply { ContentMetadataMutations.setContentLength(this, total) },
        )
    }.onFailure { TrackLog.d(TAG, "could not record length for $videoId: ${it.message}", about = videoId) }
}

/** Pulls [length] bytes of [videoId] from [position] into the cache. */
internal suspend fun AudioCache.fetch(videoId: String, position: Long, length: Long) =
    fetch(videoId, Uri.parse("lilybloom://watch?v=$videoId"), position, length)

/** [pinKey] forces the write to land under [cacheKey] instead of wherever [keyFactory]. */
internal suspend fun AudioCache.fetch(
    cacheKey: String,
    uri: Uri,
    position: Long,
    length: Long,
    pinKey: Boolean = false,
) {
    if (upstreamFactory == null) return
    if (cache.getCachedBytes(cacheKey, position, length) >= length) return

    if (length > LOCK_PROBE_BYTES) {
        pull(cacheKey, uri, position, LOCK_PROBE_BYTES, pinKey)
        if (cache.getCachedBytes(cacheKey, position, LOCK_PROBE_BYTES) < LOCK_PROBE_BYTES) return
    }
    pull(cacheKey, uri, position, length, pinKey)
}

/** The actual network pull behind [fetch], unconditional and unchecked. */
internal suspend fun AudioCache.pull(cacheKey: String, uri: Uri, position: Long, length: Long, pinKey: Boolean) {
    val upstream = upstreamFactory ?: return

    val about = mediaIdIn(uri)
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
    val writer = CacheWriter(source, spec, null, null)

    runCatching {
        withContext(Dispatchers.IO) {
            val handle = coroutineContext.job.invokeOnCompletion { writer.cancel() }
            try {
                writer.cache()
            } finally {
                handle.dispose()
            }
        }
    }.onFailure {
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
