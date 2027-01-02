package com.lilybloom.music

import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricsRepository
import com.lilybloom.music.data.lyrics.LyricsSource
import com.lilybloom.music.ui.lyricsLookupKey
import com.lilybloom.music.ui.lyricsLookupKeysSameExceptDurationBucket
import com.lilybloom.music.ui.shouldPublishEarlyLyrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The player's lyrics are looked up again when a setting that picks the answer changes. */
class LyricsLookupKeyTest {
    private val sources = setOf(LyricsSource.LRCLIB, LyricsSource.GENIUS)
    private val order = listOf(LyricsSource.LRCLIB, LyricsSource.GENIUS)

    private fun key(order: List<LyricsSource> = this.order, prioritize: Boolean = false) =
        lyricsLookupKey("abcdefghijk", sources, order, prioritize)

    @Test
    fun `the same track under the same settings is not looked up twice`() {
        assertEquals(key(), key())
    }

    @Test
    fun `reordering sources or switching syllable sync is a new lookup`() {
        assertNotEquals(key(), key(order = order.reversed()))
        assertNotEquals(key(), key(prioritize = true))
    }

    private fun fullKey(
        videoId: String = "abcdefghijk",
        title: String = "Title",
        durationMs: Long = 180_000L,
        sources: Set<LyricsSource> = this.sources,
        order: List<LyricsSource> = this.order,
        prioritize: Boolean = false,
    ) = lyricsLookupKey(videoId, title, "Artist", durationMs, sources, order, prioritize)

    @Test
    fun `a duration tick across a bucket is the same in-flight lookup`() {
        assertTrue(
            lyricsLookupKeysSameExceptDurationBucket(
                fullKey(durationMs = 180_000L),
                fullKey(durationMs = 240_000L),
            ),
        )
        assertTrue(lyricsLookupKeysSameExceptDurationBucket(fullKey(), fullKey()))
    }

    @Test
    fun `owner metadata or settings changes are not a duration tick`() {
        val base = fullKey()
        assertFalse(lyricsLookupKeysSameExceptDurationBucket(base, fullKey(videoId = "other")))
        assertFalse(lyricsLookupKeysSameExceptDurationBucket(base, fullKey(title = "Other")))
        assertFalse(
            lyricsLookupKeysSameExceptDurationBucket(
                base, fullKey(sources = setOf(LyricsSource.LRCLIB)),
            ),
        )
        assertFalse(
            lyricsLookupKeysSameExceptDurationBucket(base, fullKey(order = order.reversed())),
        )
        assertFalse(lyricsLookupKeysSameExceptDurationBucket(base, fullKey(prioritize = true)))
        assertFalse(lyricsLookupKeysSameExceptDurationBucket(base, key()))
    }

    private fun providerResult(lastMs: Long) = LyricsRepository.Result(
        LyricsSource.LRCLIB,
        listOf(
            LyricLine(timeMs = 1_000L, text = "first"),
            LyricLine(timeMs = lastMs, text = "last"),
        ),
    )

    @Test
    fun `a synced fit publishes early into an empty snapshot`() {
        assertTrue(
            shouldPublishEarlyLyrics(null, null, providerResult(170_000L), 180_000L),
        )
    }

    @Test
    fun `plain or implausible results never publish early`() {
        val plain = LyricsRepository.Result(
            LyricsSource.GENIUS,
            listOf(LyricLine(timeMs = 0L, text = "plain")),
        )
        assertFalse(shouldPublishEarlyLyrics(null, null, plain, 180_000L))
        // Timed for a much longer edit than the playing track.
        assertFalse(
            shouldPublishEarlyLyrics(null, null, providerResult(300_000L), 180_000L),
        )
        // Timed lines that end far too early for a long track.
        assertFalse(
            shouldPublishEarlyLyrics(null, null, providerResult(60_000L), 240_000L),
        )
    }

    @Test
    fun `early publish never displaces held lines or a manual choice`() {
        val held = listOf(LyricLine(timeMs = 0L, text = "embedded"))
        assertFalse(
            shouldPublishEarlyLyrics(held, null, providerResult(170_000L), 180_000L),
        )
        assertFalse(
            shouldPublishEarlyLyrics(
                null, LyricsSource.GENIUS, providerResult(170_000L), 180_000L,
            ),
        )
    }
}
