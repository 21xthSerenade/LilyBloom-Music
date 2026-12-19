package com.lilybloom.music

import coil3.network.HttpException
import com.lilybloom.music.data.MAX_RETRIES
import com.lilybloom.music.data.RetryBudget
import com.lilybloom.music.data.thumbnailRetryDelayMs
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlinx.coroutines.CancellationException
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A cover that fails to download on a weak connection is asked for again
 * at the same resolution, a bounded number of times; a cover the server
 * says does not exist is not.
 */
class ThumbnailRetryTest {

    private val url = "https://i.ytimg.com/vi/jNQXAC9IVRw/maxresdefault.jpg"

    private fun http(code: Int, retryAfter: String? = null): HttpException {
        val builder = Response.Builder()
            .request(Request.Builder().url(url).build())
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("test")
        if (retryAfter != null) builder.header("Retry-After", retryAfter)
        return HttpException(builder.build())
    }

    @Test
    fun `a dropped connection is retried with a growing wait`() {
        val waits = (0 until MAX_RETRIES).map { attempt ->
            thumbnailRetryDelayMs(attempt, SocketTimeoutException(), url)
        }
        assertTrue(waits.all { it != null })
        val values = waits.filterNotNull()
        assertTrue(values[0] in 700L..1_050L)
        assertTrue(values[1] in 1_800L..2_150L)
        assertTrue(values[2] in 4_000L..4_350L)
    }

    @Test
    fun `no network at all is retried the same way`() {
        assertNotNull(thumbnailRetryDelayMs(0, UnknownHostException(), url))
        assertNotNull(thumbnailRetryDelayMs(0, IOException("reset"), url))
    }

    @Test
    fun `retries stop after the bound`() {
        assertNull(thumbnailRetryDelayMs(MAX_RETRIES, IOException(), url))
        assertNull(thumbnailRetryDelayMs(MAX_RETRIES + 5, http(503), url))
    }

    @Test
    fun `a missing copy is never retried`() {
        // 404 is the fallback interceptor's business, not a retry's.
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
        // The next window starts fresh, as reopening the screen does.
        assertTrue(budget.tryAcquire(16_000L))
    }
}
