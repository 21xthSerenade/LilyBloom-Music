package com.lilybloom.music

import androidx.media3.common.Player
import com.lilybloom.music.data.model.QueueTier
import com.lilybloom.music.playback.QueueCoordinator
import com.lilybloom.music.playback.QueueShuffle
import com.lilybloom.music.playback.queueEntryId
import com.lilybloom.music.playback.toMediaItem
import com.lilybloom.music.playback.canonicalIndex
import org.junit.Assert.assertEquals
import org.junit.Test

/** Jump semantics across collections, and shuffle toggles after a jump. */
class QueueJumpShuffleTest : QueueCoordinatorTestBase() {

    @Test
    fun `Album and Playlist produce identical jump semantics`() {
        val albumTracks = (0..4).map {
            testSong("track-$it", QueueTier.CONTEXT, "alb-$it", source = "Album A")
        }
        val playlistTracks = (0..4).map {
            testSong("track-$it", QueueTier.CONTEXT, "pl-$it", source = "Playlist P")
        }

        val albumItems = albumTracks.mapIndexed { idx, s ->
            QueueShuffle.withQueueMetadata(s.toMediaItem(), newEntryId = s.queueEntryId, newCanonicalIndex = idx, newTier = QueueTier.CONTEXT)
        }.toMutableList()
        val playlistItems = playlistTracks.mapIndexed { idx, s ->
            QueueShuffle.withQueueMetadata(s.toMediaItem(), newEntryId = s.queueEntryId, newCanonicalIndex = idx, newTier = QueueTier.CONTEXT)
        }.toMutableList()

        val albumPlayer = TestPlayer(albumItems, activeIndex = 0)
        val playlistPlayer = TestPlayer(playlistItems, activeIndex = 0)

        QueueCoordinator.jumpToQueueItem(albumPlayer.player, targetIndex = 4, cachedTimeline = albumTracks)
        QueueCoordinator.jumpToQueueItem(playlistPlayer.player, targetIndex = 4, cachedTimeline = playlistTracks)

        assertEquals(albumPlayer.seekCallCount, playlistPlayer.seekCallCount)
        assertEquals(albumPlayer.queueEditCallCount, playlistPlayer.queueEditCallCount)
        assertEquals(albumPlayer.activeIndex, playlistPlayer.activeIndex)
        assertEquals(albumPlayer.items.map { it.mediaId }, playlistPlayer.items.map { it.mediaId })
    }

    @Test
    fun `start with shuffle and loop all on in album then toggle OFF restores preceding tracks and allows previous without wrapping to album end`() {
        val albumTracks = (0..9).map { testSong("track-$it", QueueTier.CONTEXT, "id-$it", source = "Album A") }
        val canonicalItems = albumTracks.mapIndexed { idx, s ->
            QueueShuffle.withQueueMetadata(s.toMediaItem(), newEntryId = s.queueEntryId, newCanonicalIndex = idx)
        }
        QueueShuffle.setCanonicalContext(canonicalItems)

        val selectedIndex = 4
        val startingOrder = QueueShuffle.startingOrder(albumTracks, selectedIndex)
        assertEquals("track-4", startingOrder[0].videoId)

        val playerItems = startingOrder.map { s ->
            val cIdx = albumTracks.indexOfFirst { it.videoId == s.videoId }
            QueueShuffle.withQueueMetadata(s.toMediaItem(), newEntryId = s.queueEntryId, newCanonicalIndex = cIdx)
        }.toMutableList()

        val testPlayer = TestPlayer(playerItems, activeIndex = 0, repeatMode = Player.REPEAT_MODE_ALL)
        QueueShuffle.setEnabled(true)

        // Turn Shuffle OFF while playing track-4
        QueueShuffle.toggle(testPlayer.player)
        assertEquals(false, QueueShuffle.enabled.value)

        // The entire album must be restored: 10 items
        assertEquals(10, testPlayer.items.size)
        // Current index must be 4 (track-4)
        assertEquals(4, testPlayer.activeIndex)
        assertEquals("track-4", testPlayer.items[testPlayer.activeIndex].mediaId)

        // History contains track-0..3 in canonical order
        assertEquals(listOf("track-0", "track-1", "track-2", "track-3"), testPlayer.items.take(4).map { it.mediaId })
        // Upcoming contains track-5..9 in canonical order
        assertEquals(listOf("track-5", "track-6", "track-7", "track-8", "track-9"), testPlayer.items.drop(5).map { it.mediaId })

        testPlayer.player.seekToPreviousMediaItem()
        assertEquals(3, testPlayer.activeIndex)
        assertEquals("track-3", testPlayer.items[testPlayer.activeIndex].mediaId)

        testPlayer.player.seekToPreviousMediaItem()
        assertEquals(2, testPlayer.activeIndex)
        assertEquals("track-2", testPlayer.items[testPlayer.activeIndex].mediaId)

        testPlayer.player.seekToPreviousMediaItem()
        assertEquals(1, testPlayer.activeIndex)
        assertEquals("track-1", testPlayer.items[testPlayer.activeIndex].mediaId)

        testPlayer.player.seekToPreviousMediaItem()
        assertEquals(0, testPlayer.activeIndex)
        assertEquals("track-0", testPlayer.items[testPlayer.activeIndex].mediaId)
    }

    @Test
    fun `start with shuffle and loop all on in playlist then toggle OFF restores preceding tracks and allows previous without wrapping to playlist end`() {
        val playlistTracks = (0..9).map { testSong("pl-$it", QueueTier.CONTEXT, "id-$it", source = "Playlist P") }
        val canonicalItems = playlistTracks.mapIndexed { idx, s ->
            QueueShuffle.withQueueMetadata(s.toMediaItem(), newEntryId = s.queueEntryId, newCanonicalIndex = idx)
        }
        QueueShuffle.setCanonicalContext(canonicalItems)

        // Starting with shuffle ON picking pl-6 (index 6)
        val selectedIndex = 6
        val startingOrder = QueueShuffle.startingOrder(playlistTracks, selectedIndex)
        assertEquals("pl-6", startingOrder[0].videoId)

        val playerItems = startingOrder.map { s ->
            val cIdx = playlistTracks.indexOfFirst { it.videoId == s.videoId }
            QueueShuffle.withQueueMetadata(s.toMediaItem(), newEntryId = s.queueEntryId, newCanonicalIndex = cIdx)
        }.toMutableList()

        val testPlayer = TestPlayer(playerItems, activeIndex = 0, repeatMode = Player.REPEAT_MODE_ALL)
        QueueShuffle.setEnabled(true)

        // Turn Shuffle OFF
        QueueShuffle.toggle(testPlayer.player)
        assertEquals(false, QueueShuffle.enabled.value)

        assertEquals(10, testPlayer.items.size)
        assertEquals(6, testPlayer.activeIndex)
        assertEquals("pl-6", testPlayer.items[testPlayer.activeIndex].mediaId)

        // History: pl-0..5
        assertEquals((0..5).map { "pl-$it" }, testPlayer.items.take(6).map { it.mediaId })
        // Upcoming: pl-7..9
        assertEquals((7..9).map { "pl-$it" }, testPlayer.items.drop(7).map { it.mediaId })

        // Hitting Prev steps back to pl-5
        testPlayer.player.seekToPreviousMediaItem()
        assertEquals(5, testPlayer.activeIndex)
        assertEquals("pl-5", testPlayer.items[testPlayer.activeIndex].mediaId)
    }

    @Test
    fun `jumping forward in context queue after shuffle OFF preserves entire collection for backward navigation`() {
        val songs = (0..9).map { testSong("c$it", QueueTier.CONTEXT, "id-$it") }
        val canonicalItems = songs.mapIndexed { idx, s ->
            QueueShuffle.withQueueMetadata(s.toMediaItem(), newEntryId = s.queueEntryId, newCanonicalIndex = idx)
        }
        QueueShuffle.setCanonicalContext(canonicalItems)

        // Started shuffled at c3
        val startingOrder = QueueShuffle.startingOrder(songs, 3)
        val playerItems = startingOrder.map { s ->
            val cIdx = songs.indexOfFirst { it.videoId == s.videoId }
            QueueShuffle.withQueueMetadata(s.toMediaItem(), newEntryId = s.queueEntryId, newCanonicalIndex = cIdx)
        }.toMutableList()

        val testPlayer = TestPlayer(playerItems, activeIndex = 0)
        QueueShuffle.setEnabled(true)

        QueueShuffle.toggle(testPlayer.player)
        assertEquals(3, testPlayer.activeIndex)
        assertEquals("c3", testPlayer.items[testPlayer.activeIndex].mediaId)

        QueueCoordinator.jumpToQueueItem(testPlayer.player, targetIndex = 7, cachedTimeline = songs)
        assertEquals(7, testPlayer.activeIndex)
        assertEquals("c7", testPlayer.items[testPlayer.activeIndex].mediaId)
        assertEquals(10, testPlayer.items.size)

        assertEquals((0..6).map { "c$it" }, testPlayer.items.take(7).map { it.mediaId })

        for (expectedIdx in 6 downTo 0) {
            testPlayer.player.seekToPreviousMediaItem()
            assertEquals(expectedIdx, testPlayer.activeIndex)
            assertEquals("c$expectedIdx", testPlayer.items[testPlayer.activeIndex].mediaId)
        }
    }

    @Test
    fun `jumping forward in queue while shuffle ON then turning shuffle OFF restores full canonical collection around jumped track`() {
        val songs = (0..9).map { testSong("c$it", QueueTier.CONTEXT, "id-$it") }
        val canonicalItems = songs.mapIndexed { idx, s ->
            QueueShuffle.withQueueMetadata(s.toMediaItem(), newEntryId = s.queueEntryId, newCanonicalIndex = idx)
        }
        QueueShuffle.setCanonicalContext(canonicalItems)

        // Started shuffled at c2 (index 0 in player)
        val startingOrder = QueueShuffle.startingOrder(songs, 2)
        val playerItems = startingOrder.map { s ->
            val cIdx = songs.indexOfFirst { it.videoId == s.videoId }
            QueueShuffle.withQueueMetadata(s.toMediaItem(), newEntryId = s.queueEntryId, newCanonicalIndex = cIdx)
        }.toMutableList()

        val testPlayer = TestPlayer(playerItems, activeIndex = 0)
        QueueShuffle.setEnabled(true)

        val targetItem = testPlayer.items[4]
        val targetCanonicalIdx = targetItem.canonicalIndex!!
        QueueCoordinator.jumpToQueueItem(testPlayer.player, targetIndex = 4)
        assertEquals(4, testPlayer.activeIndex)
        assertEquals(targetItem.mediaId, testPlayer.items[testPlayer.activeIndex].mediaId)

        // Now user turns shuffle OFF
        QueueShuffle.toggle(testPlayer.player)
        assertEquals(false, QueueShuffle.enabled.value)

        assertEquals(10, testPlayer.items.size)
        assertEquals(targetCanonicalIdx, testPlayer.activeIndex)
        assertEquals(targetItem.mediaId, testPlayer.items[testPlayer.activeIndex].mediaId)

        // All canonical tracks are in order 0..9
        assertEquals((0..9).map { "c$it" }, testPlayer.items.map { it.mediaId })
    }
}
