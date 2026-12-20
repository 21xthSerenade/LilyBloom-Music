package com.lilybloom.music.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class WidgetEmptyStateTest {

    @Test
    fun `empty snapshot hides the track and disables transport`() {
        val empty = MediaWidgetSnapshot.EMPTY
        assertFalse(empty.hasTrack)
        assertNull(empty.mediaId)
        assertFalse(empty.isPlaying)
        assertFalse(empty.hasPrevious)
        assertFalse(empty.hasNext)
        assertFalse(empty.isLiked)
        assertFalse(empty.canLike)
        assertEquals("", empty.lyricLine)
        assertEquals(0, empty.progressAt(60_000L))
    }

    private fun snapshot(playing: Boolean) = MediaWidgetSnapshot(
        mediaId = "track",
        title = "Title",
        artist = "Artist",
        artworkUrl = null,
        isPlaying = playing,
        hasPrevious = false,
        hasNext = true,
        positionMs = 30_000L,
        positionAtElapsedMs = 100_000L,
        durationMs = 120_000L,
    )

    @Test
    fun `playing snapshot extrapolates the playhead and clamps at the end`() {
        val playing = snapshot(playing = true)
        assertEquals(30_000L, playing.positionAt(100_000L))
        assertEquals(45_000L, playing.positionAt(115_000L))
        assertEquals(120_000L, playing.positionAt(999_000L))
        assertEquals(375, playing.progressAt(115_000L))
    }

    @Test
    fun `paused snapshot freezes the playhead`() {
        val paused = snapshot(playing = false)
        assertEquals(30_000L, paused.positionAt(999_000L))
        assertEquals(250, paused.progressAt(999_000L))
    }

    @Test
    fun `time format matches the player`() {
        assertEquals("0:00", MediaWidgetSnapshot.formatTime(0L))
        assertEquals("3:07", MediaWidgetSnapshot.formatTime(187_000L))
        assertEquals("1:02:03", MediaWidgetSnapshot.formatTime(3_723_000L))
    }
}
