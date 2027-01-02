package com.lilybloom.music.data.lyrics

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.Test

class LyricsPickTest {

    private fun result(source: LyricsSource, timeMs: Long) =
        LyricsRepository.Result(source, listOf(LyricLine(timeMs = timeMs, text = "line")))

    private fun timed(source: LyricsSource, lastMs: Long) =
        LyricsRepository.Result(
            source,
            listOf(
                LyricLine(timeMs = 1_000L, text = "first"),
                LyricLine(timeMs = lastMs, text = "last"),
            ),
        )

    private fun wordTimed(source: LyricsSource, lastMs: Long) =
        LyricsRepository.Result(
            source,
            listOf(
                LyricLine(
                    timeMs = 1_000L,
                    text = "first",
                    words = listOf(LyricWord(1_000L, 1_500L, "first")),
                ),
                LyricLine(
                    timeMs = lastMs,
                    text = "last",
                    words = listOf(LyricWord(lastMs, lastMs + 500L, "last")),
                ),
            ),
        )

    private fun done(result: LyricsRepository.Result?): Deferred<LyricsRepository.Result?> =
        CompletableDeferred(result)

    /** A source that never answers; a pick that waits on it times out. */
    private fun never(): Deferred<LyricsRepository.Result?> = CompletableDeferred()

    @Test
    fun `plain lyrics found first do not shadow line-synced ones when syllable sync is preferred`() = runBlocking {
        val picked = LyricsRepository.pick(
            listOf(
                LyricsSource.YOUTUBE_MUSIC to done(result(LyricsSource.YOUTUBE_MUSIC, 0L)),
                LyricsSource.LRCLIB to done(result(LyricsSource.LRCLIB, 1_000L)),
            ),
            prioritizeSyllableSync = true,
        )

        assertEquals(LyricsSource.LRCLIB, picked?.source)
    }

    @Test
    fun `plain lyrics are still the answer when nothing is timed`() = runBlocking {
        val picked = LyricsRepository.pick(
            listOf(LyricsSource.YOUTUBE_MUSIC to done(result(LyricsSource.YOUTUBE_MUSIC, 0L))),
            prioritizeSyllableSync = true,
        )

        assertEquals(LyricsSource.YOUTUBE_MUSIC, picked?.source)
    }

    @Test
    fun `timed lyrics for a longer edit do not shadow ones that fit the track`() = runBlocking {
        val picked = LyricsRepository.pick(
            listOf(
                LyricsSource.LRCLIB to done(timed(LyricsSource.LRCLIB, 300_000L)),
                LyricsSource.NETEASE to done(timed(LyricsSource.NETEASE, 230_000L)),
            ),
            prioritizeSyllableSync = false,
            durationMs = 240_000L,
        )

        assertEquals(LyricsSource.NETEASE, picked?.source)
    }

    @Test
    fun `implausible timed lyrics are kept only as a last resort and Genius is not waited on`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        var geniusStarted = false
        val genius = scope.async(start = CoroutineStart.LAZY) {
            geniusStarted = true
            result(LyricsSource.GENIUS, 0L)
        }
        try {
            val picked = withTimeout(2_000L) {
                LyricsRepository.pick(
                    listOf(
                        LyricsSource.KUGOU to done(timed(LyricsSource.KUGOU, 60_000L)),
                        LyricsSource.GENIUS to genius,
                    ),
                    prioritizeSyllableSync = false,
                    durationMs = 240_000L,
                    geniusGraceMs = 10L,
                )
            }

            assertEquals(LyricsSource.KUGOU, picked?.source)
            assertFalse(geniusStarted, "a fallback in hand means Genius never starts")
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `plain lyrics never shadow synced ones further down the order`() = runBlocking {
        val picked = LyricsRepository.pick(
            listOf(
                LyricsSource.YOUTUBE_MUSIC to done(result(LyricsSource.YOUTUBE_MUSIC, 0L)),
                LyricsSource.NETEASE to done(timed(LyricsSource.NETEASE, 230_000L)),
            ),
            prioritizeSyllableSync = false,
            durationMs = 240_000L,
        )

        assertEquals(LyricsSource.NETEASE, picked?.source)
    }

    @Test
    fun `word-synced winner is taken in completion order not list order when prioritizing`() = runBlocking {
        // The first-listed source never answers; the finished word-synced
        // result behind it must not wait for it.
        val picked = withTimeout(2_000L) {
            LyricsRepository.pick(
                listOf(
                    LyricsSource.LRC_RED to never(),
                    LyricsSource.LRCLIB to done(timed(LyricsSource.LRCLIB, 230_000L)),
                    LyricsSource.BETTER_LYRICS to done(wordTimed(LyricsSource.BETTER_LYRICS, 230_000L)),
                ),
                prioritizeSyllableSync = true,
                durationMs = 240_000L,
            )
        }

        assertEquals(LyricsSource.BETTER_LYRICS, picked?.source)
    }

    @Test
    fun `line-synced fallback is upgraded by a later plausible word-synced result`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val word = scope.async {
                delay(50L)
                wordTimed(LyricsSource.BETTER_LYRICS, 230_000L)
            }
            val picked = withTimeout(2_000L) {
                LyricsRepository.pick(
                    listOf(
                        LyricsSource.LRCLIB to done(timed(LyricsSource.LRCLIB, 230_000L)),
                        LyricsSource.BETTER_LYRICS to word,
                    ),
                    prioritizeSyllableSync = true,
                    durationMs = 240_000L,
                )
            }

            assertEquals(LyricsSource.BETTER_LYRICS, picked?.source)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `implausible word-synced does not displace a plausible line-synced fallback`() = runBlocking {
        val picked = LyricsRepository.pick(
            listOf(
                LyricsSource.BETTER_LYRICS to done(wordTimed(LyricsSource.BETTER_LYRICS, 60_000L)),
                LyricsSource.LRCLIB to done(timed(LyricsSource.LRCLIB, 230_000L)),
            ),
            prioritizeSyllableSync = true,
            durationMs = 240_000L,
        )

        assertEquals(LyricsSource.LRCLIB, picked?.source)
    }

    @Test
    fun `without syllable priority the first plausible synced result wins at once`() = runBlocking {
        val picked = withTimeout(2_000L) {
            LyricsRepository.pick(
                listOf(
                    LyricsSource.LRCLIB to done(timed(LyricsSource.LRCLIB, 230_000L)),
                    LyricsSource.BETTER_LYRICS to never(),
                ),
                prioritizeSyllableSync = false,
                durationMs = 240_000L,
            )
        }

        assertEquals(LyricsSource.LRCLIB, picked?.source)
    }

    @Test
    fun `Genius grace-starts in parallel while slow sources are still pending`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val order = mutableListOf<String>()
        try {
            val slow = scope.async {
                delay(400L)
                synchronized(order) { order += "slow" }
                null
            }
            val genius = scope.async(start = CoroutineStart.LAZY) {
                synchronized(order) { order += "genius" }
                result(LyricsSource.GENIUS, 0L)
            }
            val picked = withTimeout(2_000L) {
                LyricsRepository.pick(
                    listOf(
                        LyricsSource.LRCLIB to slow,
                        LyricsSource.GENIUS to genius,
                    ),
                    prioritizeSyllableSync = false,
                    durationMs = 240_000L,
                    geniusGraceMs = 50L,
                )
            }

            assertEquals(LyricsSource.GENIUS, picked?.source)
            // Genius ran before the slow source settled, not serially after it.
            assertEquals(listOf("genius", "slow"), synchronized(order) { order.toList() })
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `Genius never starts when a synced winner lands inside the grace`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        var geniusStarted = false
        val genius = scope.async(start = CoroutineStart.LAZY) {
            geniusStarted = true
            result(LyricsSource.GENIUS, 0L)
        }
        try {
            val picked = withTimeout(2_000L) {
                LyricsRepository.pick(
                    listOf(
                        LyricsSource.LRCLIB to done(timed(LyricsSource.LRCLIB, 230_000L)),
                        LyricsSource.GENIUS to genius,
                    ),
                    prioritizeSyllableSync = false,
                    durationMs = 240_000L,
                    geniusGraceMs = 5_000L,
                )
            }

            assertEquals(LyricsSource.LRCLIB, picked?.source)
            assertFalse(geniusStarted)
            assertTrue(genius.isCancelled || !genius.isActive)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `Genius alone starts at once instead of waiting out the grace`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val genius = scope.async(start = CoroutineStart.LAZY) {
                result(LyricsSource.GENIUS, 0L)
            }
            val picked = withTimeout(2_000L) {
                LyricsRepository.pick(
                    listOf(LyricsSource.GENIUS to genius),
                    prioritizeSyllableSync = false,
                    durationMs = 240_000L,
                    geniusGraceMs = 60_000L,
                )
            }

            assertEquals(LyricsSource.GENIUS, picked?.source)
        } finally {
            scope.cancel()
        }
    }
}
