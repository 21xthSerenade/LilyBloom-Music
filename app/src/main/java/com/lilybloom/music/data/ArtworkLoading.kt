package com.lilybloom.music.data

import android.content.Context
import android.util.Log
import coil3.Extras
import coil3.SingletonImageLoader
import coil3.decode.DataSource
import coil3.getExtra
import coil3.intercept.Interceptor
import coil3.memory.MemoryCache
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.ImageResult
import coil3.request.SuccessResult
import com.lilybloom.music.data.model.PLAYER_ART_MEMORY_CACHE_KEY_EXTRA
import com.lilybloom.music.data.model.PLAYER_ART_PX
import java.util.ArrayDeque
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** How artwork loads are paced, so a sharp cover never costs more than the surface drawing it
 * needs. */
class ArtworkGateInterceptor : Interceptor {

    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val request = chain.request
        val url = request.data as? String
        // Already decoded and in memory: drawing it must not queue
        // behind downloads. The key is the one Coil itself builds for
        // a URL request; a miss here only means the load is gated as
        // usual, never that it is skipped.
        if (url != null && isInMemoryCache(request, url)) {
            return record(chain)
        }
        val prefetch = request.getExtra(ArtworkPrefetch.PREFETCH_KEY) == true
        return gate.withPermit(prefetch) { record(chain) }
    }

    private fun isInMemoryCache(request: ImageRequest, url: String): Boolean =
        runCatching {
            SingletonImageLoader.get(request.context).memoryCache
                ?.get(MemoryCache.Key(url, request.memoryCacheKeyExtras)) != null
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

/** A counting gate with two queues: visible loads first, prefetches only into slots nothing visible
 * is waiting for. FIFO within each queue. */
internal class ArtworkGate(private val maxConcurrent: Int) {

    private class Waiter(val prefetch: Boolean) {
        val granted = CompletableDeferred<Unit>()

        /** Set under the lock when a slot has been handed to this waiter. */
        var holdsSlot = false
    }

    private val mutex = Mutex()
    private var running = 0
    private val waiters = ArrayDeque<Waiter>()

    suspend fun <T> withPermit(prefetch: Boolean, block: suspend () -> T): T {
        acquire(prefetch)
        try {
            return block()
        } finally {
            release()
        }
    }

    private suspend fun acquire(prefetch: Boolean) {
        val waiter = Waiter(prefetch)
        mutex.withLock {
            val visibleWaiting = waiters.any { !it.prefetch }
            if (running < maxConcurrent && !visibleWaiting && (waiters.isEmpty() || !prefetch)) {
                running++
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
                    // Granted and cancelled in the same instant: pass
                    // the slot on instead of leaking it.
                    running--
                    grantNextLocked()
                } else {
                    waiters.remove(waiter)
                }
            }
            throw cancelled
        }
    }

    private suspend fun release() {
        mutex.withLock {
            running--
            grantNextLocked()
        }
    }

    /** Hands free slots to waiters, visible first. Caller holds [mutex]. */
    private fun grantNextLocked() {
        while (running < maxConcurrent && waiters.isNotEmpty()) {
            val next = waiters.firstOrNull { !it.prefetch } ?: waiters.first()
            waiters.remove(next)
            next.holdsSlot = true
            running++
            next.granted.complete(Unit)
        }
    }

    /** Loads in flight plus loads queued; for tests and the perf log. */
    internal suspend fun depth(): Pair<Int, Int> = mutex.withLock { running to waiters.size }
}

/** Where artwork time actually goes, counted on the phone: how many covers came from memory, from
 * disk and from the network, and how long each kind took. */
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

/** Neighbour artwork, fetched before it is drawn: the next track's cover while this one plays, the
 * rows below the fold while a list is read. */
object ArtworkPrefetch {

    /** Marks a request as a prefetch for [ArtworkGateInterceptor]. */
    internal val PREFETCH_KEY = Extras.Key<Boolean>(default = false)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** `url|px` already fetched or in flight, oldest first. */
    private val seen = LinkedHashSet<String>()

    /**
     * Warms [urls] (already sized by the caller through the artwork
     * ladder) at [px]. Nulls and blanks are skipped.
     */
    fun enqueue(context: Context, urls: List<String?>, px: Int): Job {
        val wanted = urls.filterNotNull().filter { it.isNotBlank() }.distinct()
        return scope.launch {
            val loader = SingletonImageLoader.get(context)
            for (url in wanted) {
                val key = "$url|$px"
                val fresh = synchronized(seen) {
                    if (!seen.add(key)) {
                        false
                    } else {
                        while (seen.size > MAX_REMEMBERED) {
                            seen.remove(seen.first())
                        }
                        true
                    }
                }
                if (!fresh) continue
                val request = ImageRequest.Builder(context)
                    .data(url)
                    .size(px)
                    .apply {
                        extras.set(PREFETCH_KEY, true)
                        // The player's own slot, so a prefetched next
                        // cover is the decode the player then draws,
                        // not a second decode of the same bytes.
                        if (px == PLAYER_ART_PX) {
                            memoryCacheKeyExtra(
                                PLAYER_ART_MEMORY_CACHE_KEY_EXTRA,
                                px.toString(),
                            )
                        }
                    }
                    .build()
                val result = runCatching { loader.execute(request) }.getOrNull()
                if (result !is SuccessResult) {
                    synchronized(seen) { seen.remove(key) }
                }
            }
        }
    }

    private const val MAX_REMEMBERED = 512
}
