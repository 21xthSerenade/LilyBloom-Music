package com.lilybloom.music.data

import android.util.Log
import coil3.Extras
import coil3.SingletonImageLoader
import coil3.decode.DataSource
import coil3.intercept.Interceptor
import coil3.memory.MemoryCache
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.ImageResult
import coil3.request.SuccessResult
import coil3.size.Dimension
import coil3.size.Size
import com.lilybloom.music.data.model.artworkAt
import coil3.getExtra
import com.lilybloom.music.ui.player.ArtworkTelemetry
import java.util.ArrayDeque
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Load classes for [ArtworkGate]: what is on screen first, warming last. */
internal object ArtworkPriority {
    const val CHROME = -1
    const val VISIBLE = 0

    /** A full-screen cover nobody is looking at yet, such as the ambient page. */
    const val AMBIENT = 1

    /** Neighbour covers warmed before they are drawn. */
    const val PREFETCH = 2

    /** Marks a request's class for [ArtworkGateInterceptor]. */
    val KEY = Extras.Key<Int>(default = VISIBLE)
}

/** The drawn size rounded up to a 32px step, never below what is drawn. */
internal fun quantizedArtworkPx(drawnPx: Int): Int =
    if (drawnPx <= 0) 0 else ((drawnPx + 31) / 32) * 32

/**
 * The same cover at the size actually drawn, or null to keep [url] as asked.
 *
 * Surfaces ask by fixed rung (a row asks 320px for a 144px slot), so on a
 * weak signal every thumbnail paid for pixels nobody sees, and the same
 * cover was fetched again at each rung it appeared on. The rewrite only
 * ever shrinks a stated size toward the drawn size, quantized so nearby
 * slots share one cache entry; it never upsizes a stated size, so a
 * fallback that already stepped down is left alone. A raw Google URL with
 * no size stated gets the drawn size stated, since the server default
 * there is smaller than the slot and would draw blurred.
 */
internal fun downsizedArtworkUrl(url: String, drawnPx: Int): String? {
    if (!url.startsWith("http://") && !url.startsWith("https://")) return null
    val quantized = quantizedArtworkPx(drawnPx)
    if (quantized <= 0) return null
    val candidate = url.artworkAt(quantized) ?: return null
    if (candidate == url) return null
    val stated = statedArtworkPx(url)
    if (stated != null && stated <= quantized) return null
    val candidateStated = statedArtworkPx(candidate)
    if (candidateStated != null && candidateStated < drawnPx) return null
    if (stated != null && candidateStated != null && candidateStated >= stated) return null
    return candidate
}

/** The sharp side a URL states, in px: a cropped still's height, else its smaller side. */
internal fun statedArtworkPx(url: String): Int? {
    YT_RENDITION_PX.entries.firstOrNull { "/${it.key}." in url }?.let { return it.value }
    GOOGLE_WH.find(url)?.let {
        return minOf(it.groupValues[1].toInt(), it.groupValues[2].toInt())
    }
    GOOGLE_S.find(url)?.let { return it.groupValues[1].toInt() }
    SPOTIFY_CODE.find(url)?.let { return SPOTIFY_PX[it.groupValues[1]] }
    SEGMENT_WH.find(url)?.let {
        return minOf(it.groupValues[1].toInt(), it.groupValues[2].toInt())
    }
    return null
}

/** YouTube still heights, the side a square crop keeps. */
private val YT_RENDITION_PX = mapOf(
    "maxresdefault" to 720,
    "hq720" to 720,
    "sddefault" to 480,
    "hqdefault" to 360,
    "mqdefault" to 180,
    "default" to 90,
)

private val GOOGLE_WH = Regex("""[=]w(\d+)-h(\d+)""")
private val GOOGLE_S = Regex("""=s(\d+)""")
private val SPOTIFY_CODE = Regex("""ab67616d([0-9a-fA-F]{8})""")
private val SPOTIFY_PX = mapOf("00001e02" to 64, "00004851" to 300, "0000b273" to 640)
private val SEGMENT_WH = Regex("""/(\d+)x(\d+)(?=[/.?#]|$)""")

/** Total Coil time for tagged player surfaces, including retry and gate wait. */
class ArtworkTelemetryInterceptor : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val surface = chain.request.getExtra(ArtworkTelemetry.SURFACE_KEY)
            ?: return chain.proceed()
        val startedNs = System.nanoTime()
        val url = chain.request.data as? String
        return try {
            val result = chain.proceed()
            val elapsedMs = (System.nanoTime() - startedNs) / 1_000_000L
            val source = (result as? SuccessResult)?.dataSource
            Log.d(
                "ArtworkTelemetry",
                "surface=$surface outcome=${if (result is SuccessResult) "success" else "error"} " +
                    "source=$source elapsedMs=$elapsedMs statedPx=${url?.let(::statedArtworkPx)} " +
                    "placeholder=${chain.request.placeholderMemoryCacheKey != null} " +
                    "priority=${chain.request.getExtra(ArtworkPriority.KEY)} urlHash=${url?.hashCode()}",
            )
            result
        } catch (cancelled: CancellationException) {
            val elapsedMs = (System.nanoTime() - startedNs) / 1_000_000L
            Log.d(
                "ArtworkTelemetry",
                "surface=$surface outcome=cancelled elapsedMs=$elapsedMs urlHash=${url?.hashCode()}",
            )
            throw cancelled
        }
    }
}

/**
 * Shrinks a cover request to the pixels its surface draws.
 *
 * Skipped when the size is original or unstated, when the model is local,
 * and when the asked-for copy is already in memory or on disk: refetching
 * a smaller copy of a cover already on the phone would cost the very
 * signal this saves, and Coil decodes the cached copy down to the slot.
 */
class ArtworkSizingInterceptor : Interceptor {

    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val request = chain.request
        val url = request.data as? String ?: return chain.proceed()
        if (chain.size == Size.ORIGINAL) return chain.proceed()
        val drawnPx = listOf(chain.size.width, chain.size.height)
            .filterIsInstance<Dimension.Pixels>()
            .maxOfOrNull { it.px } ?: return chain.proceed()
        val downsized = downsizedArtworkUrl(url, drawnPx) ?: return chain.proceed()
        if (isCached(request, url)) return chain.proceed()
        request.getExtra(ArtworkTelemetry.SURFACE_KEY)?.let { surface ->
            Log.d(
                "ArtworkTelemetry",
                "surface=$surface sizingRewrite=${statedArtworkPx(url)}->${statedArtworkPx(downsized)}",
            )
        }
        return chain.withRequest(request.newBuilder().data(downsized).build()).proceed()
    }

    private fun isCached(request: ImageRequest, url: String): Boolean =
        runCatching {
            val loader = SingletonImageLoader.get(request.context)
            loader.memoryCache?.get(MemoryCache.Key(url, request.memoryCacheKeyExtras)) != null ||
                loader.diskCache?.openSnapshot(url)?.also { it.close() } != null
        }.getOrDefault(false)
}

/** How artwork loads are paced, so a sharp cover never costs more than the surface drawing. */
class ArtworkGateInterceptor : Interceptor {

    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val request = chain.request
        val url = request.data as? String
        if (url != null && (isInMemoryCache(request, url) || isInDiskCache(request, url))) {
            return record(chain)
        }
        val priority = when {
            request.getExtra(ArtworkPrefetch.PREFETCH_KEY) == true -> ArtworkPriority.PREFETCH
            else -> request.getExtra(ArtworkPriority.KEY)
        }
        val queuedNs = System.nanoTime()
        return gate.withPermit(priority) {
            val waitMs = (System.nanoTime() - queuedNs) / 1_000_000L
            request.getExtra(ArtworkTelemetry.SURFACE_KEY)?.let { surface ->
                val depth = gate.depth()
                Log.d(
                    "ArtworkTelemetry",
                    "surface=$surface gateWaitMs=$waitMs priority=$priority running=${depth.first} queued=${depth.second}",
                )
            }
            record(chain)
        }
    }

    private fun isInMemoryCache(request: ImageRequest, url: String): Boolean =
        runCatching {
            SingletonImageLoader.get(request.context).memoryCache
                ?.get(MemoryCache.Key(url, request.memoryCacheKeyExtras)) != null
        }.getOrDefault(false)

    private fun isInDiskCache(request: ImageRequest, url: String): Boolean =
        runCatching {
            SingletonImageLoader.get(request.context).diskCache
                ?.openSnapshot(url)?.also { it.close() } != null
        }.getOrDefault(false)

    private suspend fun record(chain: Interceptor.Chain): ImageResult {
        val startedNs = System.nanoTime()
        val result = chain.proceed()
        val elapsedMs = (System.nanoTime() - startedNs) / 1_000_000L
        when (result) {
            is SuccessResult -> ArtworkPerf.record(result.dataSource, elapsedMs)
            is ErrorResult -> ArtworkPerf.recordError(elapsedMs)
            else -> Unit
        }
        return result
    }

    private companion object {
        /** Shared across every cover; see the class doc. */
        val gate = ArtworkGate(MAX_CONCURRENT)
    }
}

/** Artwork loads allowed in flight at once; see [ArtworkGateInterceptor]. */
internal const val MAX_CONCURRENT_ARTWORK = 6

private const val MAX_CONCURRENT = MAX_CONCURRENT_ARTWORK

/** A counting gate by load class: visible first, then ambient, then prefetch. */
internal class ArtworkGate(private val maxConcurrent: Int) {

    private class Waiter(val priority: Int) {
        val granted = CompletableDeferred<Unit>()

        /** Set under the lock when a slot has been handed to this waiter. */
        var holdsSlot = false
    }

    private val mutex = Mutex()
    private var running = 0
    private val runningByPriority = mutableMapOf<Int, Int>()
    private val waiters = ArrayDeque<Waiter>()

    private fun limitFor(priority: Int): Int = if (priority <= ArtworkPriority.VISIBLE) {
        maxConcurrent
    } else {
        // Keep slots free for artwork entering the screen.
        (maxConcurrent - 2).coerceAtLeast(1)
    }

    private fun canRunLocked(priority: Int): Boolean =
        running < maxConcurrent &&
            (runningByPriority[priority] ?: 0) < limitFor(priority)

    suspend fun <T> withPermit(prefetch: Boolean, block: suspend () -> T): T =
        withPermit(if (prefetch) ArtworkPriority.PREFETCH else ArtworkPriority.VISIBLE, block)

    suspend fun <T> withPermit(priority: Int, block: suspend () -> T): T {
        acquire(priority)
        try {
            return block()
        } finally {
            release(priority)
        }
    }

    private suspend fun acquire(priority: Int) {
        val waiter = Waiter(priority)
        mutex.withLock {
            // A free slot is taken at once unless an equal or higher class
            // is already queued; a lower class never blocks a higher one.
            if (canRunLocked(priority) && waiters.none { it.priority <= priority }) {
                running++
                runningByPriority[priority] = (runningByPriority[priority] ?: 0) + 1
                waiter.holdsSlot = true
                return
            }
            waiters.addLast(waiter)
        }
        try {
            waiter.granted.await()
        } catch (cancelled: CancellationException) {
            mutex.withLock {
                if (waiter.holdsSlot) {
                    running--
                    runningByPriority[priority] =
                        ((runningByPriority[priority] ?: 1) - 1).coerceAtLeast(0)
                    grantNextLocked()
                } else {
                    waiters.remove(waiter)
                }
            }
            throw cancelled
        }
    }

    private suspend fun release(priority: Int) {
        mutex.withLock {
            running--
            runningByPriority[priority] =
                ((runningByPriority[priority] ?: 1) - 1).coerceAtLeast(0)
            grantNextLocked()
        }
    }

    /** Hands free slots to waiters, highest class first, oldest first within it. */
    private fun grantNextLocked() {
        while (running < maxConcurrent && waiters.isNotEmpty()) {
            val next = waiters
                .filter { canRunLocked(it.priority) }
                .minByOrNull { it.priority } ?: break
            waiters.remove(next)
            next.holdsSlot = true
            running++
            runningByPriority[next.priority] =
                (runningByPriority[next.priority] ?: 0) + 1
            next.granted.complete(Unit)
        }
    }

    /** Loads in flight plus loads queued; for tests and the perf log. */
    internal suspend fun depth(): Pair<Int, Int> = mutex.withLock { running to waiters.size }
}

/** Where artwork time actually goes, counted on the phone. */
internal object ArtworkPerf {

    private var memoryHits = 0L
    private var diskHits = 0L
    private var networkLoads = 0L
    private var errors = 0L
    private var memoryMs = 0L
    private var diskMs = 0L
    private var networkMs = 0L
    private var slowestNetworkMs = 0L

    @Synchronized
    fun record(source: DataSource, elapsedMs: Long) {
        when (source) {
            DataSource.MEMORY_CACHE, DataSource.MEMORY -> {
                memoryHits++
                memoryMs += elapsedMs
            }
            DataSource.DISK -> {
                diskHits++
                diskMs += elapsedMs
            }
            DataSource.NETWORK -> {
                networkLoads++
                networkMs += elapsedMs
                if (elapsedMs > slowestNetworkMs) slowestNetworkMs = elapsedMs
                if (networkLoads % LOG_EVERY == 0L) Log.d(TAG, summary())
            }
        }
    }

    @Synchronized
    fun recordError(elapsedMs: Long) {
        errors++
    }

    @Synchronized
    fun summary(): String {
        fun avg(totalMs: Long, count: Long) = if (count == 0L) 0L else totalMs / count
        return "artwork loads: memory=$memoryHits (avg ${avg(memoryMs, memoryHits)}ms) " +
            "disk=$diskHits (avg ${avg(diskMs, diskHits)}ms) " +
            "network=$networkLoads (avg ${avg(networkMs, networkLoads)}ms, " +
            "slowest ${slowestNetworkMs}ms) errors=$errors"
    }

    @Synchronized
    internal fun resetForTest() {
        memoryHits = 0; diskHits = 0; networkLoads = 0; errors = 0
        memoryMs = 0; diskMs = 0; networkMs = 0; slowestNetworkMs = 0
    }

    private const val TAG = "ArtworkPerf"
    private const val LOG_EVERY = 50L
}
