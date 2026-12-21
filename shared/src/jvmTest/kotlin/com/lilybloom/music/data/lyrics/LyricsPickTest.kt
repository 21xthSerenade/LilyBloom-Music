package com.lilybloom.music.data.lyrics

import kotlinx.coroutines.runBlocking
import kotlin.test.assertEquals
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

    @Test
    fun `plain lyrics found first do not shadow line-synced ones when syllable sync is preferred`() = runBlocking {
        val picked = LyricsRepository.pick(
            listOf(
                LyricsSource.YOUTUBE_MUSIC to suspend { result(LyricsSource.YOUTUBE_MUSIC, 0L) },
                LyricsSource.LRCLIB to suspend { result(LyricsSource.LRCLIB, 1_000L) },
            ),
            prioritizeSyllableSync = true,
        )

        assertEquals(LyricsSource.LRCLIB, picked?.source)
    }

    @Test
    fun `plain lyrics are still the answer when nothing is timed`() = runBlocking {
        val picked = LyricsRepository.pick(
            listOf(LyricsSource.YOUTUBE_MUSIC to suspend { result(LyricsSource.YOUTUBE_MUSIC, 0L) }),
            prioritizeSyllableSync = true,
        )

        assertEquals(LyricsSource.YOUTUBE_MUSIC, picked?.source)
    }

    @Test
    fun `timed lyrics for a longer edit do not shadow ones that fit the track`() = runBlocking {
        // A cover or longer edit: stamps run a minute past the track's end.
        val picked = LyricsRepository.pick(
            listOf(
                LyricsSource.LRCLIB to suspend { timed(LyricsSource.LRCLIB, 300_000L) },
                LyricsSource.NETEASE to suspend { timed(LyricsSource.NETEASE, 230_000L) },
            ),
            prioritizeSyllableSync = false,
            durationMs = 240_000L,
        )

        assertEquals(LyricsSource.NETEASE, picked?.source)
    }

    @Test
    fun `implausible timed lyrics are kept only as a last resort`() = runBlocking {
        val picked = LyricsRepository.pick(
            listOf(
                LyricsSource.KUGOU to suspend { timed(LyricsSource.KUGOU, 60_000L) },
                LyricsSource.GENIUS to suspend { result(LyricsSource.GENIUS, 0L) },
            ),
            prioritizeSyllableSync = false,
            durationMs = 240_000L,
        )

        // Genius is still asked behind an implausible timed answer, and the
        // implausible answer is kept only behind everything that fits. Here
        // nothing timed fits, so the timed fallback still beats plain text.
        assertEquals(LyricsSource.KUGOU, picked?.source)
    }

    @Test
    fun `plain lyrics never shadow synced ones further down the order`() = runBlocking {
        val picked = LyricsRepository.pick(
            listOf(
                LyricsSource.YOUTUBE_MUSIC to suspend { result(LyricsSource.YOUTUBE_MUSIC, 0L) },
                LyricsSource.NETEASE to suspend { timed(LyricsSource.NETEASE, 230_000L) },
            ),
            prioritizeSyllableSync = false,
            durationMs = 240_000L,
        )

        assertEquals(LyricsSource.NETEASE, picked?.source)
    }
}
