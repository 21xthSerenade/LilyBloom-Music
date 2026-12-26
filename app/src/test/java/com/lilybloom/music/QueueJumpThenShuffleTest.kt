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

/** Shuffle toggled after a queue jump, split out of QueueJumpTest. */
class QueueJumpThenShuffleTest : QueueCoordinatorTestBase() {

    @Test
    fun `jumpToQueueItem followed by Shuffle OFF restores strictly forward canonical tracks`() {
        val songs = (0..4).map { testSong("c$it", tier = QueueTier.CONTEXT, entryId = "entry-c$it") }
        val items = songs.mapIndexed { idx, s ->
            QueueShuffle.withQueueMetadata(s.toMediaItem(), newEntryId = s.queueEntryId, newCanonicalIndex = idx, newTier = QueueTier.CONTEXT)
        }.toMutableList()
        QueueShuffle.setCanonicalContext(items.toList())
        QueueShuffle.setEnabled(true)

        val testPlayer = TestPlayer(items, activeIndex = 0)
        QueueCoordinator.jumpToQueueItem(testPlayer.player, targetIndex = 4, cachedTimeline = songs)
        assertEquals(4, testPlayer.activeIndex)

        QueueShuffle.toggle(testPlayer.player)
        assertEquals(false, QueueShuffle.enabled.value)

        val upcoming = testPlayer.items.drop(testPlayer.activeIndex + 1)
        assertEquals(emptyList<MediaItem>(), upcoming)
        assertEquals("c4", testPlayer.items[testPlayer.activeIndex].mediaId)
    }

    @Test
    fun `jumpToQueueItem followed by Shuffle ON shuffles remaining context tracks without duplicating history`() {
        val songs = (0..4).map { testSong("c$it", tier = QueueTier.CONTEXT, entryId = "entry-c$it") }
        val items = songs.mapIndexed { idx, s ->
            QueueShuffle.withQueueMetadata(s.toMediaItem(), newEntryId = s.queueEntryId, newCanonicalIndex = idx, newTier = QueueTier.CONTEXT)
        }.toMutableList()
        QueueShuffle.setCanonicalContext(items.toList())
        QueueShuffle.setEnabled(false)

        val testPlayer = TestPlayer(items, activeIndex = 0)
        QueueCoordinator.jumpToQueueItem(testPlayer.player, targetIndex = 2, cachedTimeline = songs)
        assertEquals(2, testPlayer.activeIndex)

        QueueShuffle.toggle(testPlayer.player)
        assertEquals(true, QueueShuffle.enabled.value)

        val upcoming = testPlayer.items.drop(testPlayer.activeIndex + 1)
        assertEquals(2, upcoming.size)
        assertEquals(setOf(3, 4), upcoming.map { it.canonicalIndex }.toSet())

        assertEquals(5, testPlayer.items.size)
    }
}
