package com.lilybloom.music

import androidx.media3.common.C
import com.lilybloom.music.playback.ChunkedRangePolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChunkedRangePolicyTest {
    @Test
    fun `normal range is accepted`() {
        assertNull(
            ChunkedRangePolicy.validateOpened(
                position = 1_048_576,
                requested = 1_048_576,
                opened = 1_048_576,
                headers = mapOf(
                    "Content-Length" to listOf("1048576"),
                    "Content-Range" to listOf("bytes 1048576-2097151/8388608"),
                ),
            ),
        )
    }

    @Test
    fun `truncated opened range is an error`() {
        assertTrue(
            ChunkedRangePolicy.validateOpened(
                position = 0,
                requested = 1_048_576,
                opened = 512,
                headers = emptyMap(),
            )!!.contains("Truncated range"),
        )
        assertTrue(
            ChunkedRangePolicy.validateOpened(
                position = 0,
                requested = 1_048_576,
                opened = C.LENGTH_UNSET.toLong(),
                headers = mapOf("Content-Length" to listOf("512")),
            )!!.contains("Content-Length"),
        )
    }

    @Test
    fun `wrong content range is an error`() {
        assertTrue(
            ChunkedRangePolicy.validateOpened(
                position = 1_048_576,
                requested = 1_048_576,
                opened = 1_048_576,
                headers = mapOf(
                    "Content-Range" to listOf("bytes 0-1048575/8388608"),
                ),
            )!!.contains("Wrong Content-Range"),
        )
    }

    @Test
    fun `empty response retries only while bytes remain`() {
        assertTrue(ChunkedRangePolicy.shouldRetryEmpty(1, 1_048_576))
        assertTrue(ChunkedRangePolicy.shouldRetryEmpty(2, 1_048_576))
        assertFalse(ChunkedRangePolicy.shouldRetryEmpty(3, 1_048_576))
        assertFalse(ChunkedRangePolicy.shouldRetryEmpty(1, 0))
    }
}
