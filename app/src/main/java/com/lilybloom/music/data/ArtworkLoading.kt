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

/** How artwork loads are paced, so a sharp cover never costs more than the surface drawing. */
class ArtworkGateInterceptor : Interceptor {

    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val request = chain.request
        val url = request.data as? String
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

/** A counting gate with two queues: visible loads first. */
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

    /** Hands free slots to waiters, visible first. */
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
