package com.lilybloom.music

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.lilybloom.music.data.model.QueueTier
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.playback.QueueCoordinator
import com.lilybloom.music.playback.QueueShuffle
import com.lilybloom.music.playback.queueEntryId
import com.lilybloom.music.playback.queueTier
import com.lilybloom.music.playback.toMediaItem
import com.lilybloom.music.playback.canonicalIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Item identity preserved across a queue jump, split out of QueueJumpTest. */
class QueueJumpIdentityTest : QueueCoordinatorTestBase() {

    @Test
    fun `jumpToQueueItem with duplicate context tracks preserves respective canonical occurrences`() {
        val songs = listOf(
            testSong("song-A", QueueTier.CONTEXT, "id-1"),
            testSong("song-B", QueueTier.CONTEXT, "id-2"),
            testSong("song-A", QueueTier.CONTEXT, "id-3"),
        )
        val items = songs.mapIndexed { idx, s ->
            QueueShuffle.withQueueMetadata(s.toMediaItem(), newEntryId = s.queueEntryId, newCanonicalIndex = idx, newTier = QueueTier.CONTEXT)
        }.toMutableList()

        val testPlayer = TestPlayer(items, activeIndex = 0)
        QueueCoordinator.jumpToQueueItem(testPlayer.player, targetIndex = 2, cachedTimeline = songs)

        assertEquals(2, testPlayer.activeIndex)
        val active = testPlayer.items[testPlayer.activeIndex]
        assertEquals("id-3", active.queueEntryId)
        assertEquals(2, active.canonicalIndex)
        assertEquals("song-A", active.mediaId)

        val historyOccurrence = testPlayer.items[0]
        assertEquals("id-1", historyOccurrence.queueEntryId)
        assertEquals(0, historyOccurrence.canonicalIndex)
        assertEquals("song-A", historyOccurrence.mediaId)
    }

    @Test
    fun `jumpToQueueItem preserves canonicalIndex on all retained context items`() {
        val songs = listOf(
            testSong("c0", QueueTier.CONTEXT, "e-c0"),
            testSong("u1", QueueTier.USER_QUEUE, "e-u1"),
            testSong("c1", QueueTier.CONTEXT, "e-c1"),
            testSong("c2", QueueTier.CONTEXT, "e-c2"),
        )
        val items = songs.mapIndexed { idx, s ->
            QueueShuffle.withQueueMetadata(s.toMediaItem(), newEntryId = s.queueEntryId, newCanonicalIndex = if (s.queueTier == QueueTier.CONTEXT) idx else null, newTier = s.queueTier)
        }.toMutableList()

        val testPlayer = TestPlayer(items, activeIndex = 0)
        QueueCoordinator.jumpToQueueItem(testPlayer.player, targetIndex = 3, cachedTimeline = songs)

        val c0 = testPlayer.items.first { it.mediaId == "c0" }
        val c1 = testPlayer.items.first { it.mediaId == "c1" }
        val c2 = testPlayer.items.first { it.mediaId == "c2" }

        assertEquals(0, c0.canonicalIndex)
        assertEquals(2, c1.canonicalIndex)
        assertEquals(3, c2.canonicalIndex)
    }

    @Test
    fun `jumpToQueueItem preserves queueEntryId on all retained items`() {
        val songs = listOf(
            testSong("c0", QueueTier.CONTEXT, "id-c0"),
            testSong("u1", QueueTier.USER_QUEUE, "id-u1"),
            testSong("c1", QueueTier.CONTEXT, "id-c1"),
            testSong("u2", QueueTier.USER_QUEUE, "id-u2"),
            testSong("c2", QueueTier.CONTEXT, "id-c2"),
        )
        val items = songs.mapIndexed { idx, s ->
            QueueShuffle.withQueueMetadata(s.toMediaItem(), newEntryId = s.queueEntryId, newCanonicalIndex = idx, newTier = s.queueTier)
        }.toMutableList()

        val testPlayer = TestPlayer(items, activeIndex = 0)
        QueueCoordinator.jumpToQueueItem(testPlayer.player, targetIndex = 4, cachedTimeline = songs)

        for (item in testPlayer.items) {
            val originalSong = songs.first { it.videoId == item.mediaId }
            assertEquals(originalSong.queueEntryId, item.queueEntryId)
        }
    }

    @Test
    fun `jumpToQueueItem preserves queueTier on all retained items`() {
        val songs = listOf(
            testSong("c0", QueueTier.CONTEXT, "id-c0"),
            testSong("u1", QueueTier.USER_QUEUE, "id-u1"),
            testSong("c1", QueueTier.CONTEXT, "id-c1"),
            testSong("u2", QueueTier.USER_QUEUE, "id-u2"),
            testSong("c2", QueueTier.CONTEXT, "id-c2"),
        )
        val items = songs.mapIndexed { idx, s ->
            QueueShuffle.withQueueMetadata(s.toMediaItem(), newEntryId = s.queueEntryId, newCanonicalIndex = idx, newTier = s.queueTier)
        }.toMutableList()

        val testPlayer = TestPlayer(items, activeIndex = 0)
        QueueCoordinator.jumpToQueueItem(testPlayer.player, targetIndex = 4, cachedTimeline = songs)

        assertEquals(QueueTier.CONTEXT, testPlayer.items[0].queueTier)
        assertEquals(QueueTier.CONTEXT, testPlayer.items[1].queueTier)
        assertEquals(QueueTier.CONTEXT, testPlayer.items[2].queueTier)
        assertEquals(QueueTier.USER_QUEUE, testPlayer.items[3].queueTier)
        assertEquals(QueueTier.USER_QUEUE, testPlayer.items[4].queueTier)
    }
}
