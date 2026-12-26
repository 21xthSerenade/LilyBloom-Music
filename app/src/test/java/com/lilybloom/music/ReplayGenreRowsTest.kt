package com.lilybloom.music

import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.stats.RankedEntry
import com.lilybloom.music.data.stats.RankedSong
import com.lilybloom.music.data.stats.ReplayPeriod
import com.lilybloom.music.data.stats.ReplaySummary
import com.lilybloom.music.ui.replay.artistRows
import com.lilybloom.music.ui.replay.genreRows
import com.lilybloom.music.ui.replay.hourBarHeightDp
import com.lilybloom.music.ui.replay.songRows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Rows past Top genres must survive empty, sparse and corrupt listening data. */
class ReplayGenreRowsTest {

    private fun entry(title: String, artwork: String? = null, ms: Long = 60_000, plays: Int = 1) =
        RankedEntry(title, null, artwork, null, ms, plays)

    private fun summary(
        genres: List<RankedEntry> = emptyList(),
        artists: List<RankedEntry> = emptyList(),
        songs: List<RankedSong> = emptyList(),
        hours: List<Long> = List(24) { 0L },
    ) = ReplaySummary(
        period = ReplayPeriod.ALL_TIME,
        label = "All time",
        totalMs = 3_803 * 60_000L,
        totalPlays = 858,
        songs = songs,
        artists = artists,
        albums = emptyList(),
        genres = genres,
        hourOfDay = hours,
        busiestDay = null,
        busiestDayMs = 0L,
        distinctSongs = songs.size,
        distinctArtists = artists.size,
        distinctAlbums = 0,
        since = "2026-12",
    )

    @Test
    fun `empty genres stay empty`() {
        assertTrue(summary().genreRows(5).isEmpty())
    }

    @Test
    fun `single genre keeps rank and drops artwork`() {
        val rows = summary(genres = listOf(entry("Pop", artwork = "https://example.invalid/a.jpg")))
            .genreRows(5)
        assertEquals(1, rows.size)
        assertEquals(1, rows[0].rank)
        assertEquals("Pop", rows[0].title)
        assertNull(rows[0].artworkUrl)
    }

    @Test
    fun `many genres are capped with unique keys`() {
        val genres = (1..40).map { entry("Genre $it", ms = it * 1_000L, plays = it) }
        val rows = summary(genres = genres).genreRows(5)
        assertEquals(5, rows.size)
        assertEquals(rows.size, rows.map { it.key }.distinct().size)
        assertEquals((1..5).toList(), rows.map { it.rank })
    }

    @Test
    fun `blank and duplicate genres do not reach the chart`() {
        val rows = summary(
            genres = listOf(entry(""), entry("  "), entry("Rock"), entry("rock"), entry("Jazz")),
        ).genreRows(5)
        assertEquals(listOf("Rock", "Jazz"), rows.map { it.title })
        assertEquals(listOf(1, 2), rows.map { it.rank })
    }

    @Test
    fun `missing artist artwork stays null for the initial tile`() {
        val rows = summary(artists = listOf(entry("TWICE", artwork = null))).artistRows(5)
        assertEquals("TWICE", rows[0].title)
        assertNull(rows[0].artworkUrl)
    }

    @Test
    fun `missing song artist and artwork stay null`() {
        val song = Song(videoId = "v1", title = "High Hopes", artist = "", thumbnailUrl = null)
        val rows = summary(songs = listOf(RankedSong(song, ms = 60_000, plays = 22))).songRows(5)
        assertNull(rows[0].subtitle)
        assertNull(rows[0].artworkUrl)
    }

    @Test
    fun `hour bars clamp empty negative and oversized totals`() {
        assertEquals(4, hourBarHeightDp(ms = 0, peak = 0))
        assertEquals(4, hourBarHeightDp(ms = -5_000, peak = 10_000))
        assertEquals(72, hourBarHeightDp(ms = Long.MAX_VALUE, peak = 10_000))
        assertEquals(38, hourBarHeightDp(ms = 5_000, peak = 10_000))
        assertNull(summary(hours = emptyList()).peakHour)
        assertNull(summary().peakHour)
    }
}
