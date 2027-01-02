package com.lilybloom.music

import coil3.network.HttpException
import coil3.network.NetworkHeaders
import coil3.network.NetworkResponse
import com.lilybloom.music.data.MAX_RETRIES
import com.lilybloom.music.data.RetryBudget
import com.lilybloom.music.data.thumbnailRetryDelayMs
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A cover that fails to download on a weak connection is asked for again at the same. */
class ThumbnailRetryTest {

    private val url = "https://i.ytimg.com/vi/jNQXAC9IVRw/maxresdefault.jpg"

    private fun http(code: Int, retryAfter: String? = null): HttpException =
        HttpException(
            NetworkResponse(
                code = code,
                headers = NetworkHeaders.Builder()
                    .apply { if (retryAfter != null) add("Retry-After", retryAfter) }
                    .build(),
            ),
        )

    @Test
    fun `a dropped connection is retried with a growing wait`() {
        val waits = (0 until MAX_RETRIES).map { attempt ->
            thumbnailRetryDelayMs(attempt, SocketTimeoutException(), url)
        }
        assertTrue(waits.all { it != null })
        val values = waits.filterNotNull()
        assertTrue(values[0] in 250L..450L)
        assertTrue(values[1] in 600L..800L)
        assertTrue(values[2] in 1_200L..1_400L)
        assertTrue(values[3] in 2_500L..2_700L)
    }

    @Test
    fun `no network at all is retried the same way`() {
        assertNotNull(thumbnailRetryDelayMs(0, UnknownHostException(), url))
        assertNotNull(thumbnailRetryDelayMs(0, IOException("reset"), url))
    }

    @Test
    fun `bounded retries stop after the bound`() {
        assertNull(thumbnailRetryDelayMs(MAX_RETRIES, IOException(), url))
        assertNull(thumbnailRetryDelayMs(MAX_RETRIES + 5, http(503), url))
    }

    @Test
    fun `visible artwork keeps a five second retry chance`() {
        val wait = thumbnailRetryDelayMs(
            attempt = 20,
            throwable = IOException(),
            url = url,
            persistent = true,
        )
        assertTrue(wait != null && wait in 5_000L..5_200L)
    }

    @Test
    fun `visible artwork still stops on permanent errors`() {
        assertNull(
            thumbnailRetryDelayMs(
                attempt = 20,
                throwable = http(404),
                url = url,
                persistent = true,
            ),
        )
    }

    @Test
    fun `a missing copy is never retried`() {
        assertNull(thumbnailRetryDelayMs(0, http(404), url))
        assertNull(thumbnailRetryDelayMs(0, http(403), url))
        assertNull(thumbnailRetryDelayMs(0, http(401), url))
    }

    @Test
    fun `server errors and throttling are retried`() {
        for (code in listOf(408, 425, 429, 500, 502, 503, 504)) {
            assertNotNull("HTTP $code", thumbnailRetryDelayMs(0, http(code), url))
        }
    }

    @Test
    fun `retry-after is honoured up to a cap`() {
        assertEquals(3_000L, thumbnailRetryDelayMs(0, http(429, retryAfter = "3"), url))
        assertEquals(10_000L, thumbnailRetryDelayMs(0, http(503, retryAfter = "120"), url))
    }

    @Test
    fun `cancellation and non-network failures are not retried`() {
        assertNull(thumbnailRetryDelayMs(0, CancellationException(), url))
        assertNull(thumbnailRetryDelayMs(0, IllegalStateException("decode"), url))
    }

    @Test
    fun `the shared budget bounds a screenful of failures`() {
        val budget = RetryBudget(maxRetries = 3, windowMs = 15_000L)
        assertTrue(budget.tryAcquire(1_000L))
        assertTrue(budget.tryAcquire(1_100L))
        assertTrue(budget.tryAcquire(1_200L))
        assertFalse(budget.tryAcquire(1_300L))
        assertTrue(budget.tryAcquire(16_000L))
    }
}
