package com.lilybloom.music

import com.lilybloom.music.data.model.PlaybackSourceType
import com.lilybloom.music.data.model.QueueTier
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.playback.QueueCoordinator
import com.lilybloom.music.playback.QueueCoordinator.asQueueEntry
import com.lilybloom.music.playback.QueueSource
import com.lilybloom.music.playback.queueEntryId
import com.lilybloom.music.playback.queueTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/** Entry identity and context/one-off queue construction. */
class QueueCoordinatorTest : QueueCoordinatorTestBase() {

    @Test
    fun `asQueueEntry generates unique immutable entryId if null`() {
        val song = testSong("song1")
        val entry = song.asQueueEntry(QueueTier.USER_QUEUE)

        assertNotNull(entry.queueEntryId)
        assertEquals(QueueTier.USER_QUEUE, entry.queueTier)
    }

    @Test
    fun `asQueueEntry preserves existing entryId immutably`() {
        val song = testSong("song1", entryId = "entry-123")
        val entry = song.asQueueEntry(QueueTier.CONTEXT)

        assertEquals("entry-123", entry.queueEntryId)
        assertEquals(QueueTier.CONTEXT, entry.queueTier)
    }

    @Test
    fun `buildContextQueue preserves sequential order, user queue behind selected, and sets correct startIndex`() {
        val userQ1 = testSong("u1", tier = QueueTier.USER_QUEUE, entryId = "entry-u1")
        val userQ2 = testSong("u2", tier = QueueTier.USER_QUEUE, entryId = "entry-u2")
        val currentTimeline = listOf(
            testSong("now", tier = QueueTier.CONTEXT),
            userQ1,
            userQ2,
            testSong("old-auto", tier = QueueTier.AUTOPLAY),
        )

        val albumSongs = listOf(
            testSong("album-1"),
            testSong("album-2"),
            testSong("album-3"),
        )

        val result = QueueCoordinator.buildContextQueue(
            currentTimeline = currentTimeline,
            currentIndex = 0,
            newContextSongs = albumSongs,
            selectedIndex = 1,
            contextSource = QueueSource("Abbey Road", PlaybackSourceType.BROWSE, "album-id"),
        )

        assertEquals(1, result.startIndex)
        assertEquals(5, result.timeline.size)

        assertEquals("album-1", result.timeline[0].videoId)
        assertEquals(QueueTier.CONTEXT, result.timeline[0].queueTier)
        assertEquals("Abbey Road", result.timeline[0].playbackSource)

        assertEquals("album-2", result.timeline[1].videoId)
        assertEquals(QueueTier.CONTEXT, result.timeline[1].queueTier)
        assertEquals("Abbey Road", result.timeline[1].playbackSource)

        assertEquals("u1", result.timeline[2].videoId)
        assertEquals("entry-u1", result.timeline[2].queueEntryId)
        assertEquals(QueueTier.USER_QUEUE, result.timeline[2].queueTier)

        assertEquals("u2", result.timeline[3].videoId)
        assertEquals("entry-u2", result.timeline[3].queueEntryId)
        assertEquals(QueueTier.USER_QUEUE, result.timeline[3].queueTier)

        assertEquals("album-3", result.timeline[4].videoId)
        assertEquals(QueueTier.CONTEXT, result.timeline[4].queueTier)
        assertEquals("Abbey Road", result.timeline[4].playbackSource)
    }

    @Test
    fun `buildContextQueue starting from first track has startIndex 0 and empty preceding context`() {
        val userQ = testSong("u1", tier = QueueTier.USER_QUEUE, entryId = "entry-u1")
        val currentTimeline = listOf(testSong("now"), userQ)
        val albumSongs = listOf(testSong("album-1"), testSong("album-2"), testSong("album-3"))

        val result = QueueCoordinator.buildContextQueue(
            currentTimeline = currentTimeline,
            currentIndex = 0,
            newContextSongs = albumSongs,
            selectedIndex = 0,
            contextSource = QueueSource("Abbey Road", PlaybackSourceType.BROWSE, "album-id"),
        )

        assertEquals(0, result.startIndex)
        assertEquals(listOf("album-1", "u1", "album-2", "album-3"), result.timeline.map { it.videoId })
    }

    @Test
    fun `buildContextQueue starting from last track has startIndex at last context item and empty following context`() {
        val userQ = testSong("u1", tier = QueueTier.USER_QUEUE, entryId = "entry-u1")
        val currentTimeline = listOf(testSong("now"), userQ)
        val albumSongs = listOf(testSong("album-1"), testSong("album-2"), testSong("album-3"))

        val result = QueueCoordinator.buildContextQueue(
            currentTimeline = currentTimeline,
            currentIndex = 0,
            newContextSongs = albumSongs,
            selectedIndex = 2,
            contextSource = QueueSource("Abbey Road", PlaybackSourceType.BROWSE, "album-id"),
        )

        assertEquals(2, result.startIndex)
        assertEquals(listOf("album-1", "album-2", "album-3", "u1"), result.timeline.map { it.videoId })
    }

    @Test
    fun `buildContextQueue with empty user queue preserves exact context order`() {
        val currentTimeline = listOf(testSong("now", tier = QueueTier.CONTEXT))
        val albumSongs = listOf(testSong("album-1"), testSong("album-2"), testSong("album-3"))

        val result = QueueCoordinator.buildContextQueue(
            currentTimeline = currentTimeline,
            currentIndex = 0,
            newContextSongs = albumSongs,
            selectedIndex = 1,
            contextSource = QueueSource("Abbey Road", PlaybackSourceType.BROWSE, "album-id"),
        )

        assertEquals(1, result.startIndex)
        assertEquals(listOf("album-1", "album-2", "album-3"), result.timeline.map { it.videoId })
    }

    @Test
    fun `buildContextQueue handles empty context and out of bounds selectedIndex safely`() {
        val emptyResult = QueueCoordinator.buildContextQueue(
            currentTimeline = emptyList(),
            currentIndex = -1,
            newContextSongs = emptyList(),
            selectedIndex = 0,
            contextSource = QueueSource("Empty", PlaybackSourceType.BROWSE),
        )
        assertEquals(0, emptyResult.startIndex)
        assertEquals(emptyList<Song>(), emptyResult.timeline)

        val albumSongs = listOf(testSong("album-1"), testSong("album-2"))
        val underflow = QueueCoordinator.buildContextQueue(
            currentTimeline = emptyList(),
            currentIndex = -1,
            newContextSongs = albumSongs,
            selectedIndex = -10,
            contextSource = QueueSource("Test", PlaybackSourceType.BROWSE),
        )
        assertEquals(0, underflow.startIndex)
        assertEquals("album-1", underflow.timeline[0].videoId)

        val overflow = QueueCoordinator.buildContextQueue(
            currentTimeline = emptyList(),
            currentIndex = -1,
            newContextSongs = albumSongs,
            selectedIndex = 50,
            contextSource = QueueSource("Test", PlaybackSourceType.BROWSE),
        )
        assertEquals(1, overflow.startIndex)
        assertEquals("album-2", overflow.timeline[1].videoId)
    }

    @Test
    fun `buildOneOffQueue preserves upcoming user queue behind tapped song`() {
        val userQ = testSong("u1", tier = QueueTier.USER_QUEUE, entryId = "entry-u1")
        val currentTimeline = listOf(
            testSong("now", tier = QueueTier.CONTEXT),
            userQ,
            testSong("old-auto", tier = QueueTier.AUTOPLAY),
        )

        val searchHit = testSong("search-song")
        val result = QueueCoordinator.buildOneOffQueue(
            currentTimeline = currentTimeline,
            currentIndex = 0,
            tappedSong = searchHit,
            source = QueueSource("Search", PlaybackSourceType.SEARCH),
        )

        assertEquals(2, result.size)
        assertEquals("search-song", result[0].videoId)
        assertEquals(QueueTier.CONTEXT, result[0].queueTier)
        assertEquals("Search", result[0].playbackSource)

        assertEquals("u1", result[1].videoId)
        assertEquals("entry-u1", result[1].queueEntryId)
        assertEquals(QueueTier.USER_QUEUE, result[1].queueTier)
    }
}
