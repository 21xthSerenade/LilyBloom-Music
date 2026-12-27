@file:OptIn(androidx.media3.common.util.UnstableApi::class)
package com.lilybloom.music.ui.player

import android.net.Uri
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.okhttp.OkHttpDataSource
import com.lilybloom.music.data.Http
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
        if (!entry.used) entry.ready = false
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

internal fun MusicVideoEngine.oneTimeIdentity(
    stream: InnerTubeXResolver.VideoStream,
    cap: Int,
): String = "$cap:${stream.height}:${stream.profileId}:${stream.mimeType}"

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

/** After a consumed generation lands its first frame, warm its successor immediately. */
internal fun MusicVideoEngine.oneTimeFirstFrame() {
    val wasConsumed = oneTime.active?.used == true
    oneTime.firstFrame()
    val fresh = oneTime.ready ?: return
    val stream = loadedStream ?: return
    if (!wasConsumed || fresh.videoId != stream.videoId) return
    if (loadedCap > maxOf(videoModeCeiling(currentVideoQualityMode()), _quality.value.held ?: 0)) return
    when (currentVideoQualityMode()) {
        VideoQualityMode.DATA_SAVER, VideoQualityMode.OFF -> return
        VideoQualityMode.MEDIUM ->
            warmOneTime(fresh, stream, small = true)
        VideoQualityMode.HIGH ->
            warmOneTime(fresh, stream)
    }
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

internal fun MusicVideoEngine.warmOneTime(
    entry: OneTimeVideoEntry,
    stream: InnerTubeXResolver.VideoStream,
    headOnly: Boolean = false,
    small: Boolean = false,
) {
    oneTimeWarmJob?.cancel()
    val warmToken = oneTime.claimWarm(entry.key)
    val contentLength = Uri.parse(stream.url).getQueryParameter("clen")?.toLongOrNull() ?: 0L
    val position = if (headOnly) 0L else audioPositionMs()
    val duration = if (headOnly) 0L else audioDurationMs()
    val ranges = oneTimeWarmRanges(
        contentLength,
        position,
        duration,
        headBytes = if (small) MEDIUM_HEAD_BYTES else ONE_TIME_HEAD_BYTES,
        rangeBytes = if (small) MEDIUM_RANGE_BYTES else ONE_TIME_RANGE_BYTES,
    )
    oneTimeWarmJob = scope.launch(Dispatchers.IO) {
        val warmStartedAt = android.os.SystemClock.elapsedRealtime()
        val networkBytes = WarmNetworkBytes()
        try {
            runOneTimeWarm(
                warm = {
                    val shared = AudioCache.sharedCache() ?: return@runOneTimeWarm false
                    val upstream = OkHttpDataSource.Factory(Http.client)
                        .setDefaultRequestProperties(stream.headers)
                    val factory = CacheDataSource.Factory()
                        .setCache(shared)
                        .setUpstreamDataSourceFactory(
                            ChunkedDataSource.Factory(upstream, CHUNK_BYTES),
                        )
                        .setCacheKeyFactory { entry.key }
                        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
                    for ((start, length) in ranges) {
                        if (shared.getCachedBytes(entry.key, start, length) >= length) continue
                        val spec = DataSpec.Builder()
                            .setUri(stream.url)
                            .setPosition(start)
                            .setLength(length)
                            .setKey(entry.key)
                            .build()
                        networkBytes.nextRange()
                        val writer = CacheWriter(
                            factory.createDataSource(),
                            spec,
                            null,
                            CacheWriter.ProgressListener { _, _, newBytesCached ->
                                networkBytes.onProgress(newBytesCached)
                            },
                        )
                        val handle = coroutineContext[Job]?.invokeOnCompletion { writer.cancel() }
                        try {
                            writer.cache()
                        } finally {
                            handle?.dispose()
                        }
                    }
                    true
                },
                finished = { outcome ->
                    val success = outcome == WarmOutcome.SUCCESS
                    val elapsed = android.os.SystemClock.elapsedRealtime() - warmStartedAt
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
                    val wasHeld = oneTime.ready?.key == entry.key
                    if (outcome == WarmOutcome.SUSPENDED) {
                        oneTime.warmSuspended(entry.key, warmToken)
                    } else {
                        oneTime.warmFinished(entry.key, success, warmToken)
                        if (!success && wasHeld &&
                            oneTime.ready?.key != entry.key
                        ) {
                            pruneOneTime(listOf(entry.key))
                        }
                    }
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
    pruneOneTime(oneTime.songChanged(videoId))
}

internal fun MusicVideoEngine.oneTimeUnload() {
    pruneOneTime(oneTime.unload() + oneTimePendingPrune.toList())
}

internal fun MusicVideoEngine.oneTimeFailed() {
    pruneOneTime(oneTime.failed())
}

/** Progressive bytes are the only kind the one-time cache can hold. */
internal fun isProgressiveVideoStream(stream: InnerTubeXResolver.VideoStream): Boolean =
    !stream.mimeType.contains("mpegurl", ignoreCase = true) &&
        !stream.url.contains(".m3u8") &&
        !stream.mimeType.contains("dash", ignoreCase = true) &&
        !stream.url.contains(".mpd")

/**
 * Warms [stream]'s head bytes into a fresh one-time generation, through
 * the same lifecycle a load consumes. No generation is allocated when
 * one already owns the cache.
 */
internal fun MusicVideoEngine.warmStreamHead(
    stream: InnerTubeXResolver.VideoStream,
    cap: Int,
    small: Boolean = false,
) {
    if (!isProgressiveVideoStream(stream)) return
    if (cap > maxOf(videoModeCeiling(currentVideoQualityMode()), _quality.value.held ?: 0)) return
    if (currentVideoQualityMode() == VideoQualityMode.OFF) return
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
    ) { nextOneTimeKey(stream.videoId, cap) } ?: return
    if (entry.ready) return
    TrackLog.d(TAG, "one-time video cache warming head", about = stream.videoId)
    warmOneTime(entry, stream, headOnly = !small, small = small)
}


/** Warms head plus the current Audio neighbourhood into the active generation. */
internal fun MusicVideoEngine.warmPreparedRange(
    stream: InnerTubeXResolver.VideoStream,
    cap: Int,
    force: Boolean,
) {
    if (!isProgressiveVideoStream(stream)) return
    val mode = currentVideoQualityMode()
    if (cap > maxOf(videoModeCeiling(mode), _quality.value.held ?: 0)) return
    if (mode == VideoQualityMode.OFF) return
    if (mode == VideoQualityMode.DATA_SAVER &&
        surfaces.isEmpty()
    ) return
    val entry = oneTime.active?.takeIf {
        it.videoId == stream.videoId && it.identity == oneTimeIdentity(stream, cap)
    } ?: return
    recordPreparation(
        VideoReadiness.BUFFERING,
        "warm-range-start",
        "positionMs=${audioPositionMs()} force=$force",
        officialVideoId = stream.videoId,
        cap = cap,
    )
    warmOneTime(
        entry,
        stream,
        headOnly = false,
        small = mode == VideoQualityMode.MEDIUM,
    )
}
