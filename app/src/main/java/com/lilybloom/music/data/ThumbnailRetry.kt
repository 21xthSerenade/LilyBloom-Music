package com.lilybloom.music.data

import coil3.getExtra
import coil3.intercept.Interceptor
import coil3.network.HttpException
import coil3.request.ErrorResult
import coil3.request.ImageResult
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.selects.select

/** Wakes artwork waiting to retry when the default network changes. */
object ArtworkRetrySignal {
    private val _generation = MutableStateFlow(0L)
    val generation: StateFlow<Long> = _generation.asStateFlow()

    fun networkChanged() {
        _generation.value += 1L
    }
}

/**
 * Retries failed artwork quickly while its request is still alive.
 *
 * Visible artwork keeps receiving chances every five seconds until it loads,
 * leaves composition, or fails permanently. Prefetch and ambient work stay
 * bounded so background warming cannot retry forever.
 */
class ThumbnailRetry : Interceptor {

    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val url = chain.request.data as? String ?: return chain.proceed()
        if (!url.startsWith("http://") && !url.startsWith("https://")) return chain.proceed()

        val priority = if (chain.request.getExtra(ArtworkPrefetch.PREFETCH_KEY) == true) {
            ArtworkPriority.PREFETCH
        } else {
            chain.request.getExtra(ArtworkPriority.KEY)
        }
        val persistent = priority <= ArtworkPriority.VISIBLE

        var result = chain.proceed()
        var attempt = 0
        while (result is ErrorResult) {
            val waitMs = thumbnailRetryDelayMs(
                attempt = attempt,
                throwable = result.throwable,
                url = url,
                persistent = persistent,
            ) ?: break
            if (!budget.tryAcquire(System.currentTimeMillis())) {
                if (!persistent) break
                waitForRetry(BUDGET_WAIT_MS)
                continue
            }
            waitForRetry(waitMs)
            attempt++
            val retryRequest = chain.request.newBuilder()
                .apply {
                    if (persistent) {
                        extras.set(ArtworkPriority.KEY, ArtworkPriority.AMBIENT)
                    }
                }
                .build()
            result = chain.withRequest(retryRequest).proceed()
        }
        return result
    }

    private suspend fun waitForRetry(waitMs: Long) {
        if (waitMs <= 0L) return
        val generation = ArtworkRetrySignal.generation.value
        coroutineScope {
            val timer = async { delay(waitMs) }
            val network = async {
                ArtworkRetrySignal.generation.first { it != generation }
            }
            select<Unit> {
                timer.onAwait { }
                network.onAwait { }
            }
            timer.cancel()
            network.cancel()
        }
    }

    private companion object {
        /** Shared across every cover on screen; see the class doc. */
        val budget = RetryBudget(maxRetries = 90, windowMs = 15_000L)
        const val BUDGET_WAIT_MS = 1_000L
    }
}

/** Bounded retries for prefetch and ambient artwork. */
internal const val MAX_RETRIES = 4

private val RETRY_WAITS_MS = longArrayOf(250L, 600L, 1_200L, 2_500L, 5_000L)
private const val MAX_RETRY_AFTER_MS = 10_000L
private val RETRYABLE_HTTP_CODES = setOf(408, 425, 429, 500, 502, 503, 504)

/** How long to wait before retry number [attempt] (0-based) of [url] after it failed. */
internal fun thumbnailRetryDelayMs(
    attempt: Int,
    throwable: Throwable,
    url: String,
    persistent: Boolean = false,
): Long? {
    if (!persistent && attempt >= MAX_RETRIES) return null
    if (throwable is CancellationException) return null
    val retryAfterMs = when (throwable) {
        is HttpException -> {
            if (throwable.response.code !in RETRYABLE_HTTP_CODES) return null
            throwable.response.headers.asMap().entries
                .firstOrNull { it.key.equals("Retry-After", ignoreCase = true) }
                ?.value?.firstOrNull()?.toLongOrNull()
                ?.times(1_000L)
                ?.coerceIn(0L, MAX_RETRY_AFTER_MS)
        }
        is IOException -> null
        else -> return null
    }
    if (retryAfterMs != null) return retryAfterMs
    val baseWaitMs = RETRY_WAITS_MS[minOf(attempt, RETRY_WAITS_MS.lastIndex)]
    val jitterMs = ((url.hashCode() * 31 + attempt * 131) and 0x7fffffff) % 201L
    return baseWaitMs + jitterMs
}

/** A shared allowance of [maxRetries] retries per [windowMs]. */
internal class RetryBudget(
    private val maxRetries: Int,
    private val windowMs: Long,
) {
    private var windowStartMs: Long? = null
    private var used = 0

    @Synchronized
    fun tryAcquire(nowMs: Long): Boolean {
        val start = windowStartMs
        if (start == null || nowMs - start >= windowMs) {
            windowStartMs = nowMs
            used = 0
        }
        if (used >= maxRetries) return false
        used++
        return true
    }
}
