@file:OptIn(androidx.media3.common.util.UnstableApi::class)
package com.lilybloom.music.playback

import android.media.MediaDataSource
import android.net.Uri
import android.os.SystemClock
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.ContentMetadata
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.innertube.StreamResolver
import com.lilybloom.music.playback.smart.AutomixAnalysisSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Pulls [length] bytes of whatever [uri] names into the cache. */
internal suspend fun AudioCache.warmRangeImpl(uri: Uri, position: Long, length: Long) {
    val key = keyFactory.buildCacheKey(DataSpec(uri))
    fetch(key, uri, position, length)
}

/** Pulls the analysis head for [uri] if needed and waits until enough of the opening is on. */
internal suspend fun AudioCache.awaitAnalysisHeadImpl(uri: Uri, timeoutMs: Long = 20_000L): Boolean {
    if (!this::cache.isInitialized) return false
    val videoId = uri.getQueryParameter("v") ?: return false
    if (alignmentHeadComplete(videoId)) return true
    val opus = Uri.parse(AutomixAnalysisSource.opusUri(videoId))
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

internal fun AudioCache.requestAnalysisHeadImpl(uri: Uri) {
    if (!this::cache.isInitialized) {
        TrackLog.w(TAG, "analysis head for $uri not started: cache is not initialised")
        return
    }
    if (upstreamFactory == null) {
        TrackLog.w(TAG, "analysis head for $uri not started: no upstream yet")
        return
    }
    val videoId = uri.getQueryParameter("v") ?: return
    if (analysisHeads.putIfAbsent(videoId, true) != null) return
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
                uri = Uri.parse(AutomixAnalysisSource.opusUri(videoId)),
                position = 0,
                length = want,
                pinKey = true,
            )
            if (alignmentPrefixBytes(videoId) < MIN_ALIGNMENT_PREFIX_BYTES) {
                pull(
                    videoId,
                    Uri.parse("lilybloom://watch?v=$videoId"),
                    0,
                    want,
                    false,
                )
            }
            if (total > 0) recordContentLength(videoId, total)
            val held = alignmentPrefixBytes(videoId)
            if (held < MIN_ALIGNMENT_PREFIX_BYTES) {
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

/** True once every byte of [uri]'s rendition is on disk. */
internal fun AudioCache.isFullyCachedImpl(uri: Uri): Boolean {
    val contentLength = contentLengthOf(uri)
    if (contentLength <= 0) return false
    return cachedPrefixBytes(uri) >= contentLength
}

/** The full size of [uri]'s rendition in bytes, or 0 when it isn't known yet. */
internal fun AudioCache.contentLengthOfImpl(uri: Uri): Long {
    if (!this::cache.isInitialized) return 0L
    val key = keyFactory.buildCacheKey(DataSpec(uri))
    return ContentMetadata.getContentLength(cache.getContentMetadata(key)).coerceAtLeast(0L)
}

/** How many bytes of [uri]'s rendition are on disk *contiguously from the start*. */
internal fun AudioCache.cachedPrefixBytesImpl(uri: Uri): Long {
    if (!this::cache.isInitialized) return 0L
    val key = keyFactory.buildCacheKey(DataSpec(uri))
    val probe = contentLengthOf(uri).takeIf { it > 0 } ?: HEAD_PROBE_BYTES
    return cache.getCachedLength(key, 0, probe).coerceAtLeast(0L)
}

/** Every rendition of [uri]'s recording that is on disk, cheapest first. */
internal fun AudioCache.renditionsOfImpl(uri: Uri): List<AudioCache.Rendition> {
    if (!this::cache.isInitialized) return emptyList()
    val videoId = uri.getQueryParameter("v")
        ?: return listOfNotNull(renditionFor(keyFactory.buildCacheKey(DataSpec(uri))))
    return renditionKeysFor(videoId)
        .mapNotNull(this::renditionFor)
        .sortedBy { it.contentLength }
}

/** A reader over one named [AudioCache.Rendition], whatever the player is currently using. */
internal fun AudioCache.renditionDataSourceImpl(uri: Uri, rendition: AudioCache.Rendition): MediaDataSource =
    CacheMediaDataSource(
        CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(NoUpstream)
            .setCacheKeyFactory { rendition.key }
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
            .createDataSource(),
        uri,
    )

/** A random-access reader over [uri]'s cached bytes. */
internal fun AudioCache.mediaDataSourceImpl(uri: Uri): MediaDataSource? {
    if (!isFullyCached(uri)) return null
    return CacheMediaDataSource(cacheFactory(NoUpstream).createDataSource(), uri)
}

/** The same reader over a rendition that is still downloading. */
internal fun AudioCache.headMediaDataSourceImpl(uri: Uri): MediaDataSource? {
    if (cachedPrefixBytes(uri) <= 0L) return null
    return CacheMediaDataSource(cacheFactory(NoUpstream).createDataSource(), uri)
}

/** How many leading bytes [cachedContainerOf] needs to tell the containers apart. */
internal const val CONTAINER_MAGIC_BYTES = 12

/** The file extension and MIME type a download of a cached file is filed under. */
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

/** What is actually on disk for [uri]'s rendition, as a log line. */
internal fun AudioCache.cachedSummaryImpl(uri: Uri): String {
    val key = keyFactory.buildCacheKey(DataSpec(uri))
    val spans = cache.getCachedSpans(key).filter { it.isCached }
    if (spans.isEmpty()) return "$key holds nothing"
    val total = spans.sumOf { it.length }
    val ranges = spans.sortedBy { it.position }
        .joinToString(" ") { "[${it.position},${it.position + it.length})" }
    return "$key holds ${total / 1024}kB in ${spans.size} spans: $ranges"
}
