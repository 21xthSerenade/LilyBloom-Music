@file:OptIn(androidx.media3.common.util.UnstableApi::class)
package com.lilybloom.music.ui.player

import android.net.Uri
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.datasource.okhttp.OkHttpDataSource
import com.lilybloom.music.data.Http
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.innertube.InnerTubeXResolver
import com.lilybloom.music.data.settings.VideoQualityMode
import com.lilybloom.music.playback.AudioCache
import com.lilybloom.music.playback.ChunkedDataSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One generation of progressive-video bytes in the shared song-cache pool. */
internal data class OneTimeVideoEntry(
    val videoId: String,
    val identity: String,
    val key: String,
    val createdAtMs: Long,
    var ready: Boolean = false,
    var used: Boolean = false,
    var warmToken: Int = 0,
    /** Verified resource size; zero while the stream has not told us. */
    var contentLength: Long = 0L,
    var cachedBytes: Long = 0L,
    /** Only a completed, verified whole-resource write sets this. */
    var fullFileCached: Boolean = false,
)

internal data class OneTimeVideoDecision(
    val entry: OneTimeVideoEntry,
    val consumed: Boolean,
    val fresh: OneTimeVideoEntry?,
    val pruneKeys: List<String>,
)

/**
 * Pure lifecycle for the one-time picture cache.
 *
 * A first load writes [ready] as it plays. The next load consumes that
 * generation, marks it stale, and immediately allocates the fresh generation
 * that background warming fills. A song change prunes every generation.
 */
internal class OneTimeVideoLifecycle(private val ttlMs: Long) {
    var ready: OneTimeVideoEntry? = null
        private set
    var active: OneTimeVideoEntry? = null
        private set
    private val staleKeys = LinkedHashSet<String>()

    fun begin(
        videoId: String,
        identity: String,
        nowMs: Long,
        nextKey: () -> String,
    ): OneTimeVideoDecision {
        val held = ready
        if (held != null && held.videoId == videoId && held.identity == identity &&
            !held.ready && !held.used && nowMs - held.createdAtMs <= ttlMs
        ) {
            // Preparation warming is still in flight: adopt its generation
            // so the warmed head bytes serve this load, not the bin.
            active = held
            ready = null
            return OneTimeVideoDecision(
                held, consumed = false, fresh = null, pruneKeys = emptyList(),
            )
        }
        if (held != null && held.videoId == videoId && held.identity == identity &&
            held.ready && !held.used && nowMs - held.createdAtMs <= ttlMs
        ) {
            held.used = true
            active = held
            staleKeys += held.key
            val fresh = OneTimeVideoEntry(videoId, identity, nextKey(), nowMs, ready = true)
            ready = fresh
            return OneTimeVideoDecision(held, consumed = true, fresh = fresh, pruneKeys = emptyList())
        }

        val prune = ArrayList<String>()
        if (held != null) prune += held.key
        active?.let { prune += it.key }
        prune += staleKeys
        staleKeys.clear()
        val created = OneTimeVideoEntry(videoId, identity, nextKey(), nowMs)
        active = created
        ready = null
        return OneTimeVideoDecision(created, consumed = false, fresh = null, pruneKeys = prune)
    }

    /** First frame proves the active generation; a consumed one already has its fresh successor. */
    fun firstFrame() {
        val current = active ?: return
        if (!current.used) {
            current.ready = true
            ready = current
        }
    }

    /**
     * Drops held generations that no longer match the current mode/cap
     * identity. A consumed active generation is never dropped here; only
     * its stale successor can be replaced. A speculative active generation
     * is dropped only when the caller proves it is not on screen.
     */
    fun invalidateMismatched(
        videoId: String,
        identity: String,
        includeActive: Boolean,
    ): List<String> {
        val prune = LinkedHashSet<String>()
        val held = ready
        if (held != null && held !== active &&
            (held.videoId != videoId || held.identity != identity)
        ) {
            prune += held.key
            ready = null
        }
        val current = active
        if (includeActive && current != null && !current.used &&
            (current.videoId != videoId || current.identity != identity)
        ) {
            prune += current.key
            active = null
            if (ready === current) ready = null
        }
        staleKeys.removeAll(prune)
        return prune.toList()
    }

    /**
     * Acquires the generation preparation warms head bytes into: the same
     * unfinished generation resumes, a fresh successor can warm beside a
     * consumed active generation, and mismatched generations must be
     * invalidated by the caller first.
     */
    fun warmEntry(
        videoId: String,
        identity: String,
        nowMs: Long,
        nextKey: () -> String,
    ): OneTimeVideoEntry? {
        val held = ready
        if (held != null) {
            return held.takeIf {
                it.videoId == videoId && it.identity == identity &&
                    !it.ready && !it.used
            }
        }
        val current = active
        if (current != null && !current.used) {
            return current.takeIf {
                it.videoId == videoId && it.identity == identity
            }
        }
        val created = OneTimeVideoEntry(videoId, identity, nextKey(), nowMs)
        ready = created
        return created
    }

    /** Claims one warm attempt; stale finalizers from a replaced job are ignored. */
    fun claimWarm(key: String): Int {
        val entry = listOfNotNull(active, ready).firstOrNull { it.key == key }
            ?: return 0
        entry.warmToken++
        return entry.warmToken
    }

    private fun warmEntryFor(key: String, token: Int): OneTimeVideoEntry? =
        listOfNotNull(active, ready).firstOrNull {
            it.key == key && it.warmToken == token
        }

    /** Warming may finish after the picture has moved on; only its generation is promoted. */
    fun warmFinished(key: String, success: Boolean, token: Int = 0) {
        val entry = if (token == 0) {
            listOfNotNull(active, ready).firstOrNull { it.key == key }
        } else {
            warmEntryFor(key, token)
        } ?: return
        if (entry.fullFileCached) {
            // A later partial pass can neither unwrite nor demote it.
            if (!entry.used) entry.ready = true
            return
        }
        if (active === entry) {
            // Adopted by a load mid-warm: success proves its bytes; a
            // failed warm leaves playback to write the generation itself.
            if (success && !entry.used) entry.ready = true
            return
        }
        if (ready !== entry) return
        entry.ready = success
        if (!success) {
            ready = null
            staleKeys += key
        }
    }

    /**
     * Pause suspends warming without discarding partial bytes: the same
     * generation resumes on the next warm or load.
     */
    fun warmSuspended(key: String, token: Int = 0) {
        val entry = if (token == 0) {
            listOfNotNull(active, ready).firstOrNull { it.key == key }
        } else {
            warmEntryFor(key, token)
        } ?: return
        // A verified full file stays ready however its writer ended.
        if (!entry.used && !entry.fullFileCached) entry.ready = false
    }

    /**
     * Drops speculative generations for a skip, supersede, or mode
     * downgrade. The generation on screen ([exceptKey]) is never
     * speculative and always survives.
     */
    fun pruneSpeculative(exceptKey: String? = null): List<String> {
        val prune = LinkedHashSet<String>()
        ready?.let { if (it.key != exceptKey) prune += it.key }
        active?.let {
            if (it.key != exceptKey && !it.used) prune += it.key
        }
        prune += staleKeys.filter { it != exceptKey }
        if (ready?.key in prune) ready = null
        if (active?.key in prune) active = null
        staleKeys.removeAll(prune)
        return prune.toList()
    }

    /** Playback failure falls back to the network on the next load, never to the failed bytes. */
    fun failed(): List<String> {
        val current = active ?: return emptyList()
        active = null
        if (ready === current) ready = null
        staleKeys += current.key
        return listOf(current.key)
    }

    /**
     * Engine unload keeps the fresh or partial unconsumed generation for
     * resume and prunes only the consumed one.
     */
    fun unload(): List<String> {
        val current = active
        if (current != null && !current.used && ready == null) {
            ready = current
        } else if (current != null && ready !== current) {
            staleKeys += current.key
        }
        active = null
        val keep = ready?.key
        val prune = staleKeys.filter { it != keep }
        staleKeys.clear()
        return prune
    }

    /** Song change: prune old generations before the new song creates its own. */
    fun songChanged(videoId: String?): List<String> {
        if (heldVideoId() == videoId) return emptyList()
        val prune = LinkedHashSet<String>()
        ready?.let { prune += it.key }
        active?.let { prune += it.key }
        prune += staleKeys
        ready = null
        active = null
        staleKeys.clear()
        return prune.toList()
    }

    fun heldVideoId(): String? = active?.videoId ?: ready?.videoId
}

/** Byte ranges worth warming: container head plus the listener's current neighbourhood. */
internal fun oneTimeWarmRanges(
    contentLength: Long,
    positionMs: Long,
    durationMs: Long,
    headBytes: Long = ONE_TIME_HEAD_BYTES,
    rangeBytes: Long = ONE_TIME_RANGE_BYTES,
): List<Pair<Long, Long>> {
    if (contentLength <= 0L) return listOf(0L to headBytes)
    val ranges = ArrayList<Pair<Long, Long>>()
    ranges += 0L to minOf(headBytes, contentLength)
    if (durationMs > 0L && positionMs > 0L) {
        val estimated = (contentLength.toDouble() * positionMs / durationMs).toLong()
        val start = (estimated - rangeBytes / 4)
            .coerceIn(0L, maxOf(0L, contentLength - 1L))
            .let { it - it % ONE_TIME_ALIGN_BYTES }
        val length = minOf(rangeBytes, contentLength - start)
        if (length > 0L && ranges.none { start < it.first + it.second && it.first < start + length }) {
            ranges += start to length
        }
    }
    return ranges
}

internal const val ONE_TIME_HEAD_BYTES = 2L * 1024 * 1024
internal const val ONE_TIME_RANGE_BYTES = 4L * 1024 * 1024
internal const val ONE_TIME_ALIGN_BYTES = 1024L * 1024
internal const val MEDIUM_HEAD_BYTES = 512L * 1024
internal const val MEDIUM_RANGE_BYTES = 1024L * 1024

internal fun oneTimeStreamIdentity(
    cap: Int,
    height: Int,
    profileId: String,
    mimeType: String,
    url: String,
): String {
    val query = url.substringAfter('?', "").substringBefore('#')
    val params = query.split('&').mapNotNull { part ->
        val split = part.indexOf('=')
        if (split <= 0) null else part.substring(0, split) to part.substring(split + 1)
    }.toMap()
    return "$cap:$height:$profileId:$mimeType:" +
        "${params["itag"].orEmpty()}:${params["clen"].orEmpty()}"
}

internal fun MusicVideoEngine.oneTimeIdentity(
    stream: InnerTubeXResolver.VideoStream,
    cap: Int,
): String = oneTimeStreamIdentity(
    cap = cap,
    height = stream.height,
    profileId = stream.profileId,
    mimeType = stream.mimeType,
    url = stream.url,
)

internal fun MusicVideoEngine.nextOneTimeKey(videoId: String, cap: Int): String {
    oneTimeGeneration++
    return "music-video:$videoId:once:$oneTimeGeneration:$cap"
}

/**
 * Wraps the stable Chunked network path in the shared pool. Cache hits serve
 * the re-entry frame; misses and cache errors fall through to the same
 * bounded-range network source the main engine uses.
 */
internal fun MusicVideoEngine.oneTimeDataSourceFactory(
    upstream: OkHttpDataSource.Factory,
): DataSource.Factory {
    val chunked = ChunkedDataSource.Factory(upstream, CHUNK_BYTES)
    val shared = AudioCache.sharedCache() ?: return chunked
    return CacheDataSource.Factory()
        .setCache(shared)
        .setUpstreamDataSourceFactory(chunked)
        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
}

internal fun MusicVideoEngine.beginOneTime(
    stream: InnerTubeXResolver.VideoStream,
    cap: Int,
): OneTimeVideoDecision {
    val decision = oneTime.begin(
        videoId = stream.videoId,
        identity = oneTimeIdentity(stream, cap),
        nowMs = System.currentTimeMillis(),
    ) { nextOneTimeKey(stream.videoId, cap) }
    pruneOneTime(decision.pruneKeys)
    TrackLog.d(
        TAG,
        if (decision.consumed) "one-time video cache consumed; fresh generation allocated"
        else "one-time video cache created",
        about = stream.videoId,
    )
    return decision
}

/** Publishes the tracker session; the flow is its only mirror. */
internal fun MusicVideoEngine.publishVideoPrefetch() {
    _videoPrefetch.value = videoPrefetch.session
}

/** The prefetch decision for [stream] at its resolved [cap]. */
internal fun MusicVideoEngine.prefetchDecisionFor(
    stream: InnerTubeXResolver.VideoStream,
    cap: Int,
): VideoPrefetchDecision = videoPrefetchDecision(
    mode = currentVideoQualityMode(),
    heldCap = _quality.value.held,
    stepDownCeiling = stepDown[stream.videoId],
    streamKind = videoStreamKind(stream.mimeType, stream.url),
).copy(cap = cap)

/**
 * Stops the running prefetch now. Pause/trim suspend and keep partial
 * bytes for resume; a skip, supersede, or mode downgrade cancels and
 * prunes the speculative generation, never the picture on screen.
 */
internal fun MusicVideoEngine.cancelVideoPrefetch(
    reason: String,
    suspend: Boolean = false,
    pruneSpeculative: Boolean = false,
) {
    val wasRunning = oneTimeWarmJob?.isActive == true || videoPrefetch.session.isRunning
    oneTimeWarmJob?.cancel()
    oneTimeWarmJob = null
    if (suspend) {
        videoPrefetch.suspend(reason)
    } else {
        videoPrefetch.cancel(reason)
    }
    if (pruneSpeculative) {
        val shownKey = oneTime.active
            ?.takeIf { surfaces.isNotEmpty() && it.videoId == loadedId }
            ?.key
        pruneOneTime(oneTime.pruneSpeculative(exceptKey = shownKey))
    }
    publishVideoPrefetch()
    if (wasRunning || pruneSpeculative) {
        recordPreparation(
            VideoReadiness.CANCELLED,
            if (suspend) "video-prefetch-suspended" else "video-prefetch-cancelled",
            "reason=$reason state=${videoPrefetch.session.state} " +
                "kind=${videoPrefetch.session.kind} cap=${videoPrefetch.session.cap}p " +
                "cachedBytes=${videoPrefetch.session.cachedBytes} " +
                "contentLength=${videoPrefetch.session.contentLength}",
            officialVideoId = videoPrefetch.session.videoId ?: loadedId,
            cap = videoPrefetch.session.cap,
        )
    }
}

/** Segmented streams prepare and buffer; they never claim a full file. */
internal fun MusicVideoEngine.recordSegmentedPrefetch(
    stream: InnerTubeXResolver.VideoStream,
    cap: Int,
) {
    val streamKind = videoStreamKind(stream.mimeType, stream.url)
    videoPrefetch.segmented(stream.videoId, cap, streamKind)
    publishVideoPrefetch()
    recordPreparation(
        VideoReadiness.SEGMENTED_STREAM,
        "segmented-prefetch-honest",
        "kind=$streamKind cap=${cap}p prepared and buffered only; no full file",
        officialVideoId = stream.videoId,
        cap = cap,
    )
}

/**
 * After a consumed generation lands its first frame, its successor is
 * prefetched under the same mode policy: whole file for Medium/High,
 * nothing speculative for Low/Off.
 */
internal fun MusicVideoEngine.oneTimeFirstFrame() {
    val wasConsumed = oneTime.active?.used == true
    oneTime.firstFrame()
    val fresh = oneTime.ready ?: return
    val stream = loadedStream ?: return
    if (!wasConsumed || fresh.videoId != stream.videoId) return
    val decision = prefetchDecisionFor(stream, loadedCap)
    if (decision.kind != VideoPrefetchKind.FULL_FILE) return
    warmOneTime(fresh, stream, cap = loadedCap, kind = decision.kind, force = true)
}

/** Actual upstream bytes reported by CacheWriter, never requested length. */
internal class WarmNetworkBytes {
    var total: Long = 0L
        private set
    private var lastNewBytesCached: Long = 0L

    fun onProgress(newBytesCached: Long) {
        if (newBytesCached > lastNewBytesCached) {
            total += newBytesCached - lastNewBytesCached
            lastNewBytesCached = newBytesCached
        }
    }

    fun nextRange() {
        lastNewBytesCached = 0L
    }
}

internal fun warmThroughputKbps(actualNetworkBytes: Long, elapsedMs: Long): Long? =
    if (actualNetworkBytes > 0L && elapsedMs > 0L) {
        actualNetworkBytes * 8L / elapsedMs
    } else {
        null
    }

internal const val WARM_THROUGHPUT_TTL_MS = 10L * 60L * 1_000L

internal fun freshWarmThroughputKbps(
    throughputKbps: Long?,
    measuredAtMs: Long,
    nowMs: Long,
    ttlMs: Long = WARM_THROUGHPUT_TTL_MS,
): Long? = throughputKbps?.takeIf {
    measuredAtMs > 0L && nowMs >= measuredAtMs && nowMs - measuredAtMs <= ttlMs
}

internal enum class WarmOutcome {
    SUCCESS,
    FAILED,
    SUSPENDED,
}

/** Cancellation suspends warming for resume; failure discards the generation. */
internal suspend fun runOneTimeWarm(
    finalizerDispatcher: CoroutineDispatcher = Dispatchers.Main,
    warm: suspend () -> Boolean,
    finished: (WarmOutcome) -> Unit,
) {
    var outcome = WarmOutcome.SUCCESS
    try {
        if (!warm()) outcome = WarmOutcome.FAILED
    } catch (e: CancellationException) {
        outcome = WarmOutcome.SUSPENDED
        throw e
    } catch (e: Exception) {
        outcome = WarmOutcome.FAILED
        throw e
    } finally {
        withContext(NonCancellable + finalizerDispatcher) {
            finished(outcome)
        }
    }
}

/**
 * Re-verifies a claimed full file against live cache spans and
 * metadata. Eviction or a stale flag clears the claim; only a
 * contiguous span covering the known total returns its byte count.
 */
internal fun MusicVideoEngine.verifiedFullFileCache(
    entry: OneTimeVideoEntry,
): Pair<Long, Long>? {
    val shared = AudioCache.sharedCache()
    val spans = shared?.getCachedSpans(entry.key)
        ?.filter { it.isCached }
        ?.map { it.position to it.length }
        .orEmpty()
    val metadataLength = shared?.let {
        ContentMetadata.getContentLength(it.getContentMetadata(entry.key))
    }?.coerceAtLeast(0L) ?: 0L
    val total = fullFileSpanVerifiedTotal(
        spans = spans,
        contentLength = entry.contentLength,
        metadataLength = metadataLength,
        requireKnownTotal = true,
    )
    if (total == null) {
        entry.fullFileCached = false
        return null
    }
    entry.contentLength = total
    entry.cachedBytes = total
    entry.fullFileCached = true
    return total to total
}

/**
 * Writes [entry] under the mode policy. FULL_FILE is one
 * whole-resource CacheWriter over the progressive stream (bounded
 * ranges underneath via ChunkedDataSource), verified byte-for-byte
 * in cache before it may claim readiness; PARTIAL is the Low head
 * plus neighbourhood. The writer is bounded, joins instead of
 * duplicating, and its finalizer cannot touch a replacement
 * generation.
 */
internal fun MusicVideoEngine.warmOneTime(
    entry: OneTimeVideoEntry,
    stream: InnerTubeXResolver.VideoStream,
    cap: Int,
    kind: VideoPrefetchKind,
    headOnly: Boolean = false,
    small: Boolean = false,
    force: Boolean = false,
) {
    if (kind != VideoPrefetchKind.FULL_FILE && kind != VideoPrefetchKind.PARTIAL) return
    val contentLength = Uri.parse(stream.url).getQueryParameter("clen")?.toLongOrNull() ?: 0L
    if (contentLength > 0L) entry.contentLength = contentLength
    val boundBytes = videoPrefetchBoundBytes(AppSettings.audioCacheLimitBytes.value)
    val boundExceededAtStart = kind == VideoPrefetchKind.FULL_FILE &&
        contentLength > boundBytes
    val effectiveKind = if (boundExceededAtStart) VideoPrefetchKind.PARTIAL else kind
    val claimed = videoPrefetch.begin(
        videoId = entry.videoId,
        cap = cap,
        kind = effectiveKind,
        cacheKey = entry.key,
        contentLength = contentLength,
        cachedBytes = entry.cachedBytes,
        force = force,
    )
    publishVideoPrefetch()
    if (!claimed) {
        if (videoPrefetch.session.isFullFileCached &&
            videoPrefetch.session.cacheKey == entry.key
        ) {
            val verified = verifiedFullFileCache(entry)
            if (verified == null) {
                videoPrefetch.fail(entry.key, "full-file cache verification failed")
                publishVideoPrefetch()
            } else {
                recordPreparation(
                    VideoReadiness.FULL_FILE_CACHED,
                    "full-file-cache-hit",
                    "cap=${cap}p cachedBytes=${verified.first} " +
                        "contentLength=${verified.second} spansVerified=true",
                    officialVideoId = entry.videoId,
                    cap = cap,
                )
            }
        }
        return
    }
    // A different generation's writer is superseded by this claim.
    oneTimeWarmJob?.cancel()
    val warmToken = oneTime.claimWarm(entry.key)
    val position = if (headOnly) 0L else audioPositionMs()
    val duration = if (headOnly) 0L else audioDurationMs()
    val ranges: List<Pair<Long, Long>> = when {
        effectiveKind == VideoPrefetchKind.FULL_FILE && contentLength > 0L ->
            listOf(0L to contentLength)
        effectiveKind == VideoPrefetchKind.FULL_FILE ->
            // No clen: one open-ended whole-resource spec; the bound
            // is enforced from writer progress and the total is
            // verified from cache spans and metadata at EOF.
            listOf(0L to -1L)
        else -> oneTimeWarmRanges(
            contentLength,
            position,
            duration,
            headBytes = if (small) MEDIUM_HEAD_BYTES else ONE_TIME_HEAD_BYTES,
            rangeBytes = if (small) MEDIUM_RANGE_BYTES else ONE_TIME_RANGE_BYTES,
        )
    }
    recordPreparation(
        if (effectiveKind == VideoPrefetchKind.FULL_FILE) {
            VideoReadiness.FULL_FILE_PREFETCHING
        } else {
            VideoReadiness.PARTIAL_PREFETCHING
        },
        if (effectiveKind == VideoPrefetchKind.FULL_FILE) {
            "full-file-prefetch-start"
        } else {
            "partial-prefetch-start"
        },
        "mode=${currentVideoQualityMode()} cap=${cap}p contentLength=$contentLength " +
            "boundBytes=$boundBytes boundExceeded=$boundExceededAtStart force=$force",
        officialVideoId = entry.videoId,
        cap = cap,
    )
    var verifiedTotal = 0L
    var verifiedCached = 0L
    var partialCached = 0L
    var boundExceeded = boundExceededAtStart
    oneTimeWarmJob = scope.launch(Dispatchers.IO) {
        val warmStartedAt = android.os.SystemClock.elapsedRealtime()
        val networkBytes = WarmNetworkBytes()
        try {
            runOneTimeWarm(
                warm = {
                    val shared = AudioCache.sharedCache() ?: return@runOneTimeWarm false
                    // Prune orphaned picture generations from older
                    // songs, caps, and processes; keepers are the
                    // lifecycle's own active and ready generations.
                    val keep = listOfNotNull(entry.key, oneTime.active?.key, oneTime.ready?.key)
                    videoPrefetchPruneKeys(shared.keys, keep).forEach { orphan ->
                        runCatching { shared.removeResource(orphan) }
                    }
                    if (effectiveKind == VideoPrefetchKind.FULL_FILE &&
                        contentLength > 0L &&
                        shared.getCachedBytes(entry.key, 0L, contentLength) >= contentLength
                    ) {
                        // Playback or an earlier writer already holds
                        // every byte: a cache hit, not a download.
                        verifiedTotal = contentLength
                        verifiedCached = contentLength
                        entry.fullFileCached = true
                        entry.cachedBytes = contentLength
                        return@runOneTimeWarm true
                    }
                    val upstream = OkHttpDataSource.Factory(Http.client)
                        .setDefaultRequestProperties(stream.headers)
                    val factory = CacheDataSource.Factory()
                        .setCache(shared)
                        .setUpstreamDataSourceFactory(
                            ChunkedDataSource.Factory(upstream, CHUNK_BYTES),
                        )
                        .setCacheKeyFactory { entry.key }
                        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
                    var completedRangeBytes = 0L
                    var lastReportedBytes = 0L
                    for ((start, length) in ranges) {
                        if (length > 0L &&
                            shared.getCachedBytes(entry.key, start, length) >= length
                        ) {
                            completedRangeBytes += length
                            continue
                        }
                        val spec = DataSpec.Builder()
                            .setUri(stream.url)
                            .setPosition(start)
                            .apply { if (length > 0L) setLength(length) }
                            .setKey(entry.key)
                            .build()
                        networkBytes.nextRange()
                        var writerRef: CacheWriter? = null
                        val writer = CacheWriter(
                            factory.createDataSource(),
                            spec,
                            null,
                            CacheWriter.ProgressListener { _, bytesCached, newBytesCached ->
                                networkBytes.onProgress(newBytesCached)
                                val held = completedRangeBytes + bytesCached
                                if (effectiveKind == VideoPrefetchKind.FULL_FILE &&
                                    held > boundBytes
                                ) {
                                    boundExceeded = true
                                    writerRef?.cancel()
                                }
                                if (held - lastReportedBytes >= 4L * 1024 * 1024) {
                                    lastReportedBytes = held
                                    entry.cachedBytes = held
                                    videoPrefetch.progress(entry.key, held, contentLength)
                                    publishVideoPrefetch()
                                }
                            },
                        )
                        writerRef = writer
                        val handle = coroutineContext[Job]?.invokeOnCompletion { writer.cancel() }
                        try {
                            writer.cache()
                        } finally {
                            handle?.dispose()
                        }
                        if (length > 0L) completedRangeBytes += length
                    }
                    if (boundExceeded && effectiveKind == VideoPrefetchKind.FULL_FILE) {
                        partialCached = entry.cachedBytes
                        return@runOneTimeWarm false
                    }
                    if (effectiveKind == VideoPrefetchKind.FULL_FILE) {
                        val spans = shared.getCachedSpans(entry.key)
                            .filter { it.isCached }
                            .map { it.position to it.length }
                        val metadataLength = ContentMetadata
                            .getContentLength(shared.getContentMetadata(entry.key))
                            .coerceAtLeast(0L)
                        // Writer EOF is known here, so an unknown
                        // clen may take the contiguous span as total.
                        val total = fullFileSpanVerifiedTotal(
                            spans = spans,
                            contentLength = contentLength,
                            metadataLength = metadataLength,
                        )
                        if (total == null) {
                            TrackLog.d(
                                TAG,
                                "full-file prefetch unverified spans=$spans " +
                                    "contentLength=$contentLength metadataLength=$metadataLength",
                                about = entry.videoId,
                            )
                            return@runOneTimeWarm false
                        }
                        val cached = total
                        runCatching {
                            shared.applyContentMetadataMutations(
                                entry.key,
                                ContentMetadataMutations().apply {
                                    ContentMetadataMutations.setContentLength(this, total)
                                },
                            )
                        }
                        verifiedTotal = total
                        verifiedCached = cached
                        entry.contentLength = total
                        entry.cachedBytes = cached
                        entry.fullFileCached = true
                        true
                    } else {
                        partialCached = ranges.sumOf { (start, length) ->
                            if (length > 0L) {
                                shared.getCachedBytes(entry.key, start, length)
                            } else {
                                0L
                            }
                        }
                        entry.cachedBytes = partialCached
                        true
                    }
                },
                finished = { outcome ->
                    val elapsed = android.os.SystemClock.elapsedRealtime() - warmStartedAt
                    val success = outcome == WarmOutcome.SUCCESS
                    val throughput = if (success) {
                        warmThroughputKbps(networkBytes.total, elapsed)
                    } else {
                        null
                    }
                    if (throughput != null) {
                        lastWarmThroughputKbps = throughput
                        lastWarmThroughputAtMs = android.os.SystemClock.elapsedRealtime()
                        recordPreparation(
                            _preparation.value.readiness,
                            "warm-throughput",
                            "kbps=$lastWarmThroughputKbps networkBytes=${networkBytes.total} elapsedMs=$elapsed",
                            officialVideoId = entry.videoId,
                        )
                    }
                    val ownsSession = videoPrefetch.session.cacheKey == entry.key
                    when {
                        boundExceeded -> {
                            // Partial bytes stay for playback and
                            // resume; the bound, not readiness, ended it.
                            oneTime.warmSuspended(entry.key, warmToken)
                            if (ownsSession) {
                                videoPrefetch.boundExceeded(
                                    entry.key,
                                    maxOf(partialCached, entry.cachedBytes),
                                    contentLength,
                                )
                                recordPreparation(
                                    VideoReadiness.PARTIAL_PREFETCH_CACHED,
                                    "full-file-prefetch-bound",
                                    "cap=${cap}p cachedBytes=${entry.cachedBytes} " +
                                        "contentLength=$contentLength boundBytes=$boundBytes; " +
                                        "partial only, no full file",
                                    officialVideoId = entry.videoId,
                                    cap = cap,
                                )
                            }
                        }
                        outcome == WarmOutcome.SUSPENDED -> {
                            oneTime.warmSuspended(entry.key, warmToken)
                            if (ownsSession && videoPrefetch.session.isRunning) {
                                videoPrefetch.suspend("writer cancelled")
                            }
                        }
                        success && effectiveKind == VideoPrefetchKind.FULL_FILE -> {
                            oneTime.warmFinished(entry.key, true, warmToken)
                            if (ownsSession) {
                                videoPrefetch.completeFullFile(
                                    entry.key,
                                    verifiedCached,
                                    verifiedTotal,
                                )
                                recordPreparation(
                                    VideoReadiness.FULL_FILE_CACHED,
                                    "full-file-prefetch-complete",
                                    "cap=${cap}p cachedBytes=$verifiedCached " +
                                        "contentLength=$verifiedTotal " +
                                        "cacheHit=${networkBytes.total == 0L} elapsedMs=$elapsed",
                                    officialVideoId = entry.videoId,
                                    cap = cap,
                                )
                            }
                        }
                        success -> {
                            oneTime.warmFinished(entry.key, true, warmToken)
                            if (ownsSession) {
                                videoPrefetch.completePartial(
                                    entry.key,
                                    partialCached,
                                    contentLength,
                                )
                                recordPreparation(
                                    VideoReadiness.PARTIAL_PREFETCH_CACHED,
                                    "partial-prefetch-cached",
                                    "cap=${cap}p cachedBytes=$partialCached " +
                                        "contentLength=$contentLength; partial only",
                                    officialVideoId = entry.videoId,
                                    cap = cap,
                                )
                            }
                        }
                        else -> {
                            val wasHeld = oneTime.ready?.key == entry.key
                            oneTime.warmFinished(entry.key, false, warmToken)
                            if (wasHeld && oneTime.ready?.key != entry.key) {
                                pruneOneTime(listOf(entry.key))
                            }
                            if (ownsSession) {
                                videoPrefetch.fail(entry.key, "prefetch writer failed")
                                recordPreparation(
                                    VideoReadiness.FAILED,
                                    "video-prefetch-failed",
                                    "kind=$effectiveKind cap=${cap}p " +
                                        "contentLength=$contentLength",
                                    officialVideoId = entry.videoId,
                                    cap = cap,
                                )
                            }
                        }
                    }
                    publishVideoPrefetch()
                },
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TrackLog.d(TAG, "one-time video cache warm failed: ${e.message}", about = entry.videoId)
        }
    }
}

internal fun MusicVideoEngine.pruneOneTime(keys: Collection<String>) {
    val distinct = keys.distinct().filter { it.isNotBlank() }
    if (distinct.isEmpty()) return
    videoPrefetch.pruned(distinct)
    publishVideoPrefetch()
    oneTimePendingPrune += distinct
    scope.launch(Dispatchers.IO) {
        val shared = AudioCache.sharedCache() ?: return@launch
        distinct.forEach { key ->
            runCatching { shared.removeResource(key) }
                .onSuccess {
                    withContext(Dispatchers.Main) { oneTimePendingPrune.remove(key) }
                }
                .onFailure { TrackLog.d(TAG, "one-time prune deferred for $key: ${it.message}") }
        }
    }
}

internal fun MusicVideoEngine.oneTimeSongChanged(videoId: String?) {
    if (oneTime.heldVideoId() == videoId) return
    oneTimeWarmJob?.cancel()
    oneTimeWarmJob = null
    videoPrefetch.cancel("song changed")
    pruneOneTime(oneTime.songChanged(videoId))
    publishVideoPrefetch()
}

internal fun MusicVideoEngine.oneTimeUnload() {
    pruneOneTime(oneTime.unload() + oneTimePendingPrune.toList())
}

internal fun MusicVideoEngine.oneTimeFailed() {
    // The failed generation's writer stops before its bytes are
    // pruned, so it cannot recreate them under the dead key.
    if (videoPrefetch.session.cacheKey != null &&
        videoPrefetch.session.cacheKey == oneTime.active?.key
    ) {
        cancelVideoPrefetch("playback failed")
    }
    pruneOneTime(oneTime.failed())
}

/** Progressive bytes are the only kind the one-time cache can hold. */
internal fun isProgressiveVideoStream(stream: InnerTubeXResolver.VideoStream): Boolean =
    videoStreamKind(stream.mimeType, stream.url) == VideoStreamKind.PROGRESSIVE

/**
 * Prefetches [stream] into a one-time generation before any Video
 * tap, under the mode policy: Off nothing, Low a partial 480p head,
 * Medium the whole 480p file, High the whole 720p file (manual cap
 * exact). Segmented streams are recorded honestly and left to the
 * prepared player's buffer.
 */
internal fun MusicVideoEngine.warmStreamHead(
    stream: InnerTubeXResolver.VideoStream,
    cap: Int,
    small: Boolean = false,
) {
    val decision = prefetchDecisionFor(stream, cap)
    when (decision.kind) {
        VideoPrefetchKind.NONE -> {
            if (videoPrefetch.session.videoId == stream.videoId) {
                cancelVideoPrefetch("mode off", pruneSpeculative = true)
            }
            return
        }
        VideoPrefetchKind.SEGMENTED -> {
            recordSegmentedPrefetch(stream, cap)
            return
        }
        VideoPrefetchKind.PARTIAL, VideoPrefetchKind.FULL_FILE -> Unit
    }
    if (cap > maxOf(videoModeCeiling(currentVideoQualityMode()), _quality.value.held ?: 0)) return
    // A held generation from a previous song is stale; song change
    // prunes it through the same lifecycle a load would.
    if (oneTime.active == null && oneTime.heldVideoId() != stream.videoId) {
        oneTimeSongChanged(stream.videoId)
    }
    val identity = oneTimeIdentity(stream, cap)
    pruneOneTime(
        oneTime.invalidateMismatched(
            stream.videoId,
            identity,
            includeActive = !preparationForeground && surfaces.isEmpty(),
        ),
    )
    val entry = oneTime.warmEntry(
        videoId = stream.videoId,
        identity = identity,
        nowMs = System.currentTimeMillis(),
    ) { nextOneTimeKey(stream.videoId, cap) } ?: run {
        // A ready generation already owns the cache; if it is the
        // verified full file, say so instead of warming again.
        oneTime.ready?.takeIf { it.fullFileCached && it.videoId == stream.videoId }?.let {
            val verified = verifiedFullFileCache(it)
            if (verified != null) {
                videoPrefetch.begin(
                    it.videoId, cap, VideoPrefetchKind.FULL_FILE, it.key, verified.second,
                    cachedBytes = verified.first, force = true,
                )
                videoPrefetch.completeFullFile(it.key, verified.first, verified.second)
                publishVideoPrefetch()
                recordPreparation(
                    VideoReadiness.FULL_FILE_CACHED,
                    "full-file-cache-hit",
                    "cap=${cap}p cachedBytes=${verified.first} " +
                        "contentLength=${verified.second} spansVerified=true",
                    officialVideoId = stream.videoId,
                    cap = cap,
                )
            }
        }
        return
    }
    if (entry.ready && !entry.fullFileCached &&
        decision.kind == VideoPrefetchKind.PARTIAL
    ) {
        return
    }
    TrackLog.d(TAG, "one-time video cache prefetching ${decision.kind}", about = stream.videoId)
    warmOneTime(
        entry,
        stream,
        cap = cap,
        kind = decision.kind,
        headOnly = decision.kind == VideoPrefetchKind.PARTIAL && !small,
        small = small,
        force = false,
    )
}

/**
 * Prefetch for the installed prepared source: Medium/High complete
 * the whole file before the tap, Low keeps its partial head, Off
 * fetches nothing, segmented stays a buffered player only. Joining
 * a running writer of the same generation is a no-op.
 */
internal fun MusicVideoEngine.warmPreparedRange(
    stream: InnerTubeXResolver.VideoStream,
    cap: Int,
    force: Boolean,
) {
    val mode = currentVideoQualityMode()
    val decision = prefetchDecisionFor(stream, cap)
    when (decision.kind) {
        VideoPrefetchKind.NONE -> {
            if (videoPrefetch.session.videoId == stream.videoId) {
                cancelVideoPrefetch("mode off", pruneSpeculative = true)
            }
            return
        }
        VideoPrefetchKind.SEGMENTED -> {
            recordSegmentedPrefetch(stream, cap)
            return
        }
        VideoPrefetchKind.PARTIAL, VideoPrefetchKind.FULL_FILE -> Unit
    }
    if (cap > maxOf(videoModeCeiling(mode), _quality.value.held ?: 0)) return
    // Low partial warming is pre-tap only; foreground playback itself
    // is the fetch once the picture is on screen.
    if (mode == VideoQualityMode.DATA_SAVER && surfaces.isNotEmpty()) return
    // The active generation is the installed source's own; its
    // identity label carries the asked cap, which can differ from
    // the stream height the player reports as loaded.
    val entry = oneTime.active?.takeIf {
        it.videoId == stream.videoId && loadedId == stream.videoId
    } ?: return
    warmOneTime(
        entry,
        stream,
        cap = cap,
        kind = decision.kind,
        headOnly = false,
        small = mode == VideoQualityMode.DATA_SAVER,
        force = force,
    )
}
