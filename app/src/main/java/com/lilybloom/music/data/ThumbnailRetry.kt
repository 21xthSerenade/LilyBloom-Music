package com.lilybloom.music.data

import coil3.intercept.Interceptor
import coil3.network.HttpException
import coil3.request.ErrorResult
import coil3.request.ImageResult
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * Retries a failed artwork or thumbnail download a few times, with a
 * growing wait between tries, instead of leaving a blank hole where the
 * cover should be.
 *
 * On a weak connection — a village signal that drops mid-download — a
 * screen of covers used to come up with holes in it: the first attempt
 * failed, Coil reported the error, and nothing asked again until the
 * screen was reopened. The same URL at the same resolution is retried
 * here; nothing is ever swapped for a smaller copy to make it load, so a
 * cover that does arrive is the full-quality one, and one already in the
 * cache is untouched.
 *
 * Only failures that can plausibly heal are retried: a dropped or timed
 * out connection, and the server answering 408, 425, 429 or 5xx. A 404
 * is the server saying the copy does not exist — that is
 * [YouTubeThumbnailFallback]'s business, and this interceptor sits
 * inside it, so the full-resolution copy gets its retries before the
 * fallback copy is asked for. Any other 4xx, and anything that is not a
 * network failure at all, is returned as it came.
 *
 * Politeness bounds, so a dead network is not hammered by a whole screen
 * of covers at once: at most [MAX_RETRIES] retries per cover, waits of
 * roughly 0.7s, 1.8s and 4s with a little per-URL jitter so a screenful
 * does not retry in lockstep, a server's `Retry-After` honoured up to a
 * cap, and a shared budget of retries per time window across every
 * cover. When the budget is spent the error is returned as before, and
 * reopening the screen (or the network recovering and the cover being
 * asked for again) starts fresh, because Coil does not cache errors.
 */
class ThumbnailRetry : Interceptor {

    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val url = chain.request.data as? String ?: return chain.proceed()
        if (!url.startsWith("http://") && !url.startsWith("https://")) return chain.proceed()

        var result = chain.proceed()
        var attempt = 0
        while (result is ErrorResult) {
            val waitMs = thumbnailRetryDelayMs(attempt, result.throwable, url) ?: break
            if (!budget.tryAcquire(System.currentTimeMillis())) break
            delay(waitMs)
            attempt++
            result = chain.proceed()
        }
        return result
    }

    private companion object {
        /** Shared across every cover on screen; see the class doc. */
        val budget = RetryBudget(maxRetries = 30, windowMs = 15_000L)
    }
}

/** Retries after the first attempt, so a cover is asked for at most four times. */
internal const val MAX_RETRIES = 3

private val RETRY_WAITS_MS = longArrayOf(700L, 1_800L, 4_000L)
private const val MAX_RETRY_AFTER_MS = 10_000L
private val RETRYABLE_HTTP_CODES = setOf(408, 425, 429, 500, 502, 503, 504)

/**
 * How long to wait before retry number [attempt] (0-based) of [url] after
 * it failed with [throwable], or null when the failure should not be
 * retried at all.
 */
internal fun thumbnailRetryDelayMs(attempt: Int, throwable: Throwable, url: String): Long? {
    if (attempt >= MAX_RETRIES) return null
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
    // Jitter from the URL, so covers that failed together do not all
    // retry in the same instant, while one cover's waits stay stable.
    val jitterMs = ((url.hashCode() * 31 + attempt * 131) and 0x7fffffff) % 351L
    return RETRY_WAITS_MS[attempt] + jitterMs
}

/**
 * A shared allowance of [maxRetries] retries per [windowMs], so a whole
 * screen of covers failing at once on a dead network cannot turn into a
 * retry storm. The window restarts once it has fully passed.
 */
internal class RetryBudget(
    private val maxRetries: Int,
    private val windowMs: Long,
) {
    private var windowStartMs = Long.MIN_VALUE
    private var used = 0

    @Synchronized
    fun tryAcquire(nowMs: Long): Boolean {
        if (nowMs - windowStartMs >= windowMs) {
            windowStartMs = nowMs
            used = 0
        }
        if (used >= maxRetries) return false
        used++
        return true
    }
}
