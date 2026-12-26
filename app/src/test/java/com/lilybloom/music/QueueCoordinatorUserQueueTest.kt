package com.lilybloom.music

import com.lilybloom.music.data.model.QueueTier
import com.lilybloom.music.playback.QueueCoordinator
import com.lilybloom.music.playback.toMediaItem
import org.junit.Assert.assertEquals
import org.junit.Test

/** User-queue insertion, clearing, and consumption of played items. */
class QueueCoordinatorUserQueueTest : QueueCoordinatorTestBase() {

    @Test
    fun `findUserQueueInsertionIndex for playNext inserts at currentIndex + 1`() {
        val timeline = listOf(
            testSong("song0"),
            testSong("u1", tier = QueueTier.USER_QUEUE),
            testSong("c1", tier = QueueTier.CONTEXT),
        )

        val index = QueueCoordinator.findUserQueueInsertionIndex(timeline, currentIndex = 0, isNext = true)
        assertEquals(1, index)
    }

    @Test
    fun `findUserQueueInsertionIndex for addToQueue inserts after last user queue item`() {
        val timeline = listOf(
            testSong("song0"),
            testSong("u1", tier = QueueTier.USER_QUEUE),
            testSong("u2", tier = QueueTier.USER_QUEUE),
            testSong("c1", tier = QueueTier.CONTEXT),
            testSong("a1", tier = QueueTier.AUTOPLAY),
        )

        val index = QueueCoordinator.findUserQueueInsertionIndex(timeline, currentIndex = 0, isNext = false)
        assertEquals(3, index)
    }

    @Test
    fun `findUserQueueInsertionIndex for addToQueue with no user queue inserts ahead of context`() {
        val timeline = listOf(
            testSong("song0"),
            testSong("c1", tier = QueueTier.CONTEXT),
            testSong("c2", tier = QueueTier.CONTEXT),
        )

        val index = QueueCoordinator.findUserQueueInsertionIndex(timeline, currentIndex = 0, isNext = false)
        assertEquals(1, index)
    }

    @Test
    fun `clearUserQueue removes only USER_QUEUE items after currentIndex`() {
        val songs = listOf(
            testSong("playing", tier = QueueTier.CONTEXT),
            testSong("u1", tier = QueueTier.USER_QUEUE),
            testSong("u2", tier = QueueTier.USER_QUEUE),
            testSong("c1", tier = QueueTier.CONTEXT),
            testSong("a1", tier = QueueTier.AUTOPLAY),
        )
        val items = songs.map { it.toMediaItem() }.toMutableList()
        val player = createFakePlayer(items, currentIndex = { 0 })

        QueueCoordinator.clearUserQueue(player, tierAt(songs, items))

        assertEquals(3, items.size)
        assertEquals("playing", items[0].mediaId)
        assertEquals("c1", items[1].mediaId)
        assertEquals("a1", items[2].mediaId)
    }

    @Test
    fun `clearUserQueue edits the queue once per contiguous run`() {
        val songs = listOf(
            testSong("playing", tier = QueueTier.CONTEXT),
            testSong("u1", tier = QueueTier.USER_QUEUE),
            testSong("u2", tier = QueueTier.USER_QUEUE),
            testSong("u3", tier = QueueTier.USER_QUEUE),
            testSong("c1", tier = QueueTier.CONTEXT),
            testSong("u4", tier = QueueTier.USER_QUEUE),
            testSong("u5", tier = QueueTier.USER_QUEUE),
            testSong("a1", tier = QueueTier.AUTOPLAY),
            testSong("u6", tier = QueueTier.USER_QUEUE),
        )
        val items = songs.map { it.toMediaItem() }.toMutableList()
        var edits = 0
        val player = createFakePlayer(items, currentIndex = { 0 }, onRemoval = { edits++ })

        QueueCoordinator.clearUserQueue(player, tierAt(songs, items))

        assertEquals(3, edits)
        assertEquals(listOf("playing", "c1", "a1"), items.map { it.mediaId })
    }

    @Test
    fun `consumePlayedUserQueue prunes user queue items when entering context`() {
        var currentIndex = 2
        val songs = listOf(
            testSong("u1", tier = QueueTier.USER_QUEUE),
            testSong("u2", tier = QueueTier.USER_QUEUE),
            testSong("c1", tier = QueueTier.CONTEXT),
            testSong("c2", tier = QueueTier.CONTEXT),
        )
        val items = songs.map { it.toMediaItem() }.toMutableList()
        val player = createFakePlayer(items, currentIndex = { currentIndex })

        QueueCoordinator.consumePlayedUserQueue(player, tierAt(songs, items))

        assertEquals(2, items.size)
        assertEquals("c1", items[0].mediaId)
        assertEquals("c2", items[1].mediaId)
    }
}
