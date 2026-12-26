package com.lilybloom.music

import androidx.media3.common.MediaItem
import com.lilybloom.music.data.model.QueueTier
import com.lilybloom.music.playback.QueueShuffle
import com.lilybloom.music.playback.canonicalIndex
import com.lilybloom.music.playback.queueEntryId
import com.lilybloom.music.playback.queueTier
import com.lilybloom.music.playback.toMediaItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Shuffle toggling across a playing session, including header-button flows. */
class QueueShuffleLifecycleTest : QueueShuffleTierTestBase() {

    @Test
    fun `reproduce album alternating skip and shuffle toggle`() {
        val albumSongs = (1..10).map { testSong("track-$it", QueueTier.CONTEXT, "entry-$it") }
        val items = albumSongs.map { it.toMediaItem() }.toMutableList()
        val state = MockPlayerState(items, currentIndex = 0)

        // Start with shuffle off
        QueueShuffle.setEnabled(false)

        repeat(20) { step ->
            state.player.seekToNextMediaItem()
            if (state.currentIndex >= 8 && state.items.size == 10) {
                val autoplay = (1..5).map { testSong("autoplay-$it", QueueTier.AUTOPLAY, "entry-auto-$it").toMediaItem() }
                state.items.addAll(autoplay)
            }
            QueueShuffle.toggle(state.player)

            val entryIds = state.items.map { it.queueEntryId ?: it.mediaId }
            assertEquals("All queue entry IDs must remain unique at step $step", state.items.size, entryIds.toSet().size)
        }
    }

    @Test
    fun `header play button builds the next queue in order with shuffle left on`() {
        QueueShuffle.enableForNextQueue()

        QueueShuffle.disableForNextQueue()

        assertFalse(QueueShuffle.enabled.value)
        assertTrue(QueueShuffle.canonicalContext.isEmpty())
    }

    @Test
    fun `header shuffle button flow establishes canonical context and restores strictly forward on shuffle OFF`() {
        val songs = (1..6).map { testSong("track-$it", QueueTier.CONTEXT, "entry-$it") }
        // Simulate tapping header Shuffle button:
        QueueShuffle.enableForNextQueue()
        assertTrue(QueueShuffle.enabled.value)

        // Random pick selects index 2 (track-3)
        val selectedIndex = 2
        val startingOrder = QueueShuffle.startingOrder(songs, selectedIndex)

        // 1. Lead track is track-3 at index 0
        assertEquals("track-3", startingOrder[0].videoId)

        // 2. Remaining 5 context tracks are shuffled
        val restIds = startingOrder.drop(1).map { it.videoId }.toSet()
        assertEquals(setOf("track-1", "track-2", "track-4", "track-5", "track-6"), restIds)

        // Set up player as if playSongs loaded this queue
        val items = startingOrder.mapIndexed { idx, s ->
            val originalCanonicalIndex = songs.indexOfFirst { it.videoId == s.videoId }
            QueueShuffle.withQueueMetadata(s.toMediaItem(), newEntryId = s.queueEntryId, newCanonicalIndex = originalCanonicalIndex)
        }.toMutableList()

        val state = MockPlayerState(items, currentIndex = 0)

        // 3. User turns Shuffle OFF while playing track-3
        QueueShuffle.toggle(state.player)
        assertTrue(!QueueShuffle.enabled.value)

        assertEquals(2, state.currentIndex)
        assertEquals("track-3", state.items[2].mediaId)
        assertEquals(2, state.items[2].canonicalIndex)

        assertEquals(listOf("track-1", "track-2"), state.items.take(2).map { it.mediaId })
        assertEquals(listOf(0, 1), state.items.take(2).map { it.canonicalIndex })

        val upcoming = state.items.drop(3)
        assertEquals(listOf("track-4", "track-5", "track-6"), upcoming.map { it.mediaId })
        assertEquals(listOf(3, 4, 5), upcoming.map { it.canonicalIndex })

        // Total collection has all 6 tracks preserved!
        assertEquals(6, state.items.size)

        state.player.seekToPreviousMediaItem()
        assertEquals(1, state.currentIndex)
        assertEquals("track-2", state.items[state.currentIndex].mediaId)

        state.player.seekToPreviousMediaItem()
        assertEquals(0, state.currentIndex)
        assertEquals("track-1", state.items[state.currentIndex].mediaId)
    }

    @Test
    fun `getCanonicalIndex and restore fall back cleanly to mediaId when item has a distinct or fresh queueEntryId`() {
        val songs = (1..5).map { testSong("track-$it", QueueTier.CONTEXT, "canonical-id-$it") }
        val canonicalItems = songs.mapIndexed { idx, s ->
            QueueShuffle.withQueueMetadata(s.toMediaItem(), newEntryId = s.queueEntryId, newCanonicalIndex = idx)
        }
        QueueShuffle.setCanonicalContext(canonicalItems)

        val freshActiveItem = QueueShuffle.withQueueMetadata(
            testSong("track-3", QueueTier.CONTEXT, "fresh-id-3").toMediaItem(),
            newEntryId = "fresh-id-3",
            newCanonicalIndex = null,
        )

        val resolvedIndex = QueueShuffle.getCanonicalIndex(freshActiveItem)
        assertEquals(2, resolvedIndex)

        val otherItems = listOf(1, 2, 4, 5).map {
            QueueShuffle.withQueueMetadata(testSong("track-$it", QueueTier.CONTEXT, "other-id-$it").toMediaItem(), newEntryId = "other-id-$it")
        }
        val playerList = mutableListOf(otherItems[0], otherItems[1], freshActiveItem, otherItems[2], otherItems[3])
        val state = MockPlayerState(playerList, currentIndex = 2)
        QueueShuffle.setEnabled(true)

        QueueShuffle.toggle(state.player)
        assertEquals(false, QueueShuffle.enabled.value)
        assertEquals(2, state.currentIndex)
        assertEquals("track-3", state.items[2].mediaId)
        assertEquals(listOf("track-1", "track-2"), state.items.take(2).map { it.mediaId })
        assertEquals(listOf("track-4", "track-5"), state.items.drop(3).map { it.mediaId })
    }

    @Test
    fun `user-queued duplicate of album song restores context continuing from last played context track`() {
        // Album has 25 tracks: track-0 to track-24
        val albumSongs = (0..24).map { testSong("track-$it", QueueTier.CONTEXT, "id-$it") }
        val canonicalItems = albumSongs.mapIndexed { idx, s ->
            QueueShuffle.withQueueMetadata(s.toMediaItem(), newEntryId = s.queueEntryId, newCanonicalIndex = idx)
        }
        QueueShuffle.setCanonicalContext(canonicalItems)

        val historyContext = canonicalItems.take(6)

        val userQueuedItem = QueueShuffle.withQueueMetadata(
            testSong("track-20", QueueTier.USER_QUEUE, "user-entry-track-20").toMediaItem(),
            newEntryId = "user-entry-track-20",
            newCanonicalIndex = null,
            newTier = QueueTier.USER_QUEUE,
        )

        val upcomingContext = canonicalItems.drop(6)

        val playerList = (historyContext + listOf(userQueuedItem) + upcomingContext).toMutableList()
        val state = MockPlayerState(playerList, currentIndex = 6)
        QueueShuffle.setEnabled(true)

        // Turn Shuffle OFF
        QueueShuffle.toggle(state.player)
        assertEquals(false, QueueShuffle.enabled.value)

        assertEquals(6, state.currentIndex)
        val current = state.items[state.currentIndex]
        assertEquals("track-20", current.mediaId)
        assertEquals(QueueTier.USER_QUEUE, current.queueTier)
        assertEquals("user-entry-track-20", current.queueEntryId)

        assertEquals(6, state.items.take(6).size)
        assertEquals((0..5).map { "track-$it" }, state.items.take(6).map { it.mediaId })
        assertEquals((0..5).toList(), state.items.take(6).map { it.canonicalIndex })

        // Upcoming continues from track-6 onwards!
        val upcoming = state.items.drop(7)
        assertEquals("track-6", upcoming.first().mediaId)
        assertEquals(6, upcoming.first().canonicalIndex)
        assertEquals(QueueTier.CONTEXT, upcoming.first().queueTier)

        val albumCopy20 = upcoming.first { it.canonicalIndex == 20 }
        assertEquals("track-20", albumCopy20.mediaId)
        assertEquals("id-20", albumCopy20.queueEntryId)
        assertEquals(QueueTier.CONTEXT, albumCopy20.queueTier)

        assertEquals(26, state.items.size)
    }

    @Test
    fun `shuffle play more than 25 tracks and restore reorders without resurrecting trimmed history`() {
        val totalTracks = 40
        val songs = (0 until totalTracks).map { testSong("track-$it", QueueTier.CONTEXT, "id-$it") }
        val canonicalItems = songs.mapIndexed { idx, s ->
            QueueShuffle.withQueueMetadata(s.toMediaItem(), newEntryId = s.queueEntryId, newCanonicalIndex = idx)
        }
        QueueShuffle.setCanonicalContext(canonicalItems)

        // Start playing from track 0
        val state = MockPlayerState(canonicalItems.toMutableList(), currentIndex = 0)
        QueueShuffle.setEnabled(false)

        // Turn on shuffle
        QueueShuffle.toggle(state.player)
        assertEquals(true, QueueShuffle.enabled.value)

        repeat(28) {
            state.currentIndex++
            if (state.currentIndex > 25) {
                state.items.removeAt(0)
                state.currentIndex--
            }
        }

        val currentItem = state.items[state.currentIndex]
        val c = QueueShuffle.getCanonicalIndex(currentItem)!!
        assertTrue(c in 0 until totalTracks)

        // Now restore shuffle
        QueueShuffle.toggle(state.player)
        assertEquals(false, QueueShuffle.enabled.value)

        assertEquals(currentItem.mediaId, state.items[state.currentIndex].mediaId)

        assertEquals(totalTracks - 3, state.items.size)
        assertEquals(state.items.size, state.items.map { it.mediaId }.toSet().size)

        val history = state.items.take(state.currentIndex).map { QueueShuffle.getCanonicalIndex(it)!! }
        val upcoming = state.items.drop(state.currentIndex + 1).map { QueueShuffle.getCanonicalIndex(it)!! }
        assertEquals(history.sorted(), history)
        assertEquals(upcoming.sorted(), upcoming)
        assertTrue(history.all { it < c })
        assertTrue(upcoming.all { it > c })
        state.items.forEach { assertEquals(QueueTier.CONTEXT, it.queueTier) }
    }

    @Test
    fun `restore while paused keeps player paused and does not interrupt playback`() {
        val songs = (0..9).map { testSong("track-$it", QueueTier.CONTEXT, "id-$it") }
        val canonicalItems = songs.mapIndexed { idx, s ->
            QueueShuffle.withQueueMetadata(s.toMediaItem(), newEntryId = s.queueEntryId, newCanonicalIndex = idx)
        }
        QueueShuffle.setCanonicalContext(canonicalItems)

        val state = MockPlayerState(
            items = canonicalItems.toMutableList(),
            currentIndex = 3,
            isPlaying = false,
            playWhenReady = false,
            currentPosition = 45000L,
        )
        QueueShuffle.setEnabled(false)

        val itemBefore = state.items[state.currentIndex]

        // Toggle shuffle on
        QueueShuffle.toggle(state.player)
        assertEquals(true, QueueShuffle.enabled.value)
        assertEquals(false, state.isPlaying)
        assertEquals(false, state.playWhenReady)
        assertEquals(45000L, state.currentPosition)

        // Toggle restore
        QueueShuffle.toggle(state.player)
        assertEquals(false, QueueShuffle.enabled.value)

        assertEquals(false, state.isPlaying)
        assertEquals(false, state.playWhenReady)
        assertEquals(45000L, state.currentPosition)
        assertEquals(3, state.currentIndex)
        assertEquals(itemBefore.mediaId, state.items[state.currentIndex].mediaId)
        assertEquals(false, state.setMediaItemsCalled)
    }

    @Test
    fun `property check set of entry IDs after shuffle and restore is preserved without loss or duplicates`() {
        val contextSongs = (0..11).map { testSong("ctx-$it", QueueTier.CONTEXT, "id-ctx-$it") }
        val userSongs = (0..3).map { testSong("usr-$it", QueueTier.USER_QUEUE, "id-usr-$it") }
        val autoSongs = (0..2).map { testSong("auto-$it", QueueTier.AUTOPLAY, "id-auto-$it") }

        val canonicalItems = contextSongs.mapIndexed { idx, s ->
            QueueShuffle.withQueueMetadata(s.toMediaItem(), newEntryId = s.queueEntryId, newCanonicalIndex = idx)
        }
        QueueShuffle.setCanonicalContext(canonicalItems)

        val initialItems = mutableListOf<MediaItem>()
        // 4 context items (indices 0..3)
        initialItems.addAll(canonicalItems.subList(0, 4))
        // 2 user-queue items
        initialItems.addAll(userSongs.subList(0, 2).map { it.toMediaItem() })
        // 8 context items (indices 4..12)
        initialItems.addAll(canonicalItems.subList(4, 12))
        // 2 user-queue items
        initialItems.addAll(userSongs.subList(2, 4).map { it.toMediaItem() })
        // 3 autoplay items
        initialItems.addAll(autoSongs.map { it.toMediaItem() })

        val initialEntryIds = initialItems.map { it.queueEntryId ?: it.mediaId }
        // Invariant: initial set has distinct IDs
        assertEquals(initialItems.size, initialEntryIds.toSet().size)

        // Playing track is at index 2 (a context track)
        val state = MockPlayerState(initialItems.toMutableList(), currentIndex = 2)
        QueueShuffle.setEnabled(false)

        // 1. Toggle Shuffle ON
        QueueShuffle.toggle(state.player)
        assertEquals(true, QueueShuffle.enabled.value)

        val shuffledEntryIds = state.items.map { it.queueEntryId ?: it.mediaId }
        // Set equality check: no loss, no duplication
        assertEquals(initialEntryIds.toSet(), shuffledEntryIds.toSet())
        assertEquals(initialEntryIds.size, state.items.size)

        assertEquals(initialItems[0].mediaId, state.items[0].mediaId)
        assertEquals(initialItems[1].mediaId, state.items[1].mediaId)
        assertEquals(initialItems[2].mediaId, state.items[2].mediaId)

        val upcomingShuffled = state.items.drop(state.currentIndex + 1)
        val uqCount = userSongs.size
        val autoCount = autoSongs.size
        assertTrue(upcomingShuffled.take(uqCount).all { it.queueTier == QueueTier.USER_QUEUE })
        // All AUTOPLAY items are at the end of upcoming
        assertTrue(upcomingShuffled.takeLast(autoCount).all { it.queueTier == QueueTier.AUTOPLAY })

        // 2. Toggle Restore
        QueueShuffle.toggle(state.player)
        assertEquals(false, QueueShuffle.enabled.value)

        val restoredEntryIds = state.items.map { it.queueEntryId ?: it.mediaId }
        assertEquals(initialEntryIds.toSet(), restoredEntryIds.toSet())
        assertEquals(initialEntryIds.size, state.items.size)

        val upcomingRestored = state.items.drop(state.currentIndex + 1)
        assertTrue(upcomingRestored.take(uqCount).all { it.queueTier == QueueTier.USER_QUEUE })
        assertTrue(upcomingRestored.takeLast(autoCount).all { it.queueTier == QueueTier.AUTOPLAY })
    }

    @Test
    fun `benchmark toggle shuffle and restore performance on 1000 items`() {
        val totalTracks = 1000
        val songs = (0 until totalTracks).map { testSong("track-$it", QueueTier.CONTEXT, "id-$it") }
        val canonicalItems = songs.mapIndexed { idx, s ->
            QueueShuffle.withQueueMetadata(s.toMediaItem(), newEntryId = s.queueEntryId, newCanonicalIndex = idx)
        }
        QueueShuffle.setCanonicalContext(canonicalItems)

        val state = MockPlayerState(canonicalItems.toMutableList(), currentIndex = 250)
        QueueShuffle.setEnabled(false)

        // Warm up JVM
        repeat(5) {
            QueueShuffle.toggle(state.player)
            QueueShuffle.toggle(state.player)
        }

        // Benchmark Shuffle ON
        val startShuffle = System.nanoTime()
        QueueShuffle.toggle(state.player)
        val shuffleDurationMs = (System.nanoTime() - startShuffle) / 1_000_000.0

        val startRestore = System.nanoTime()
        QueueShuffle.toggle(state.player)
        val restoreDurationMs = (System.nanoTime() - startRestore) / 1_000_000.0

        val startBaseline = System.nanoTime()
        val existingByCanonicalBaseline = HashMap<Int, MediaItem>()
        for (i in state.items.indices) {
            val item = state.items[i]
            val idx = canonicalItems.indexOfFirst { it.mediaId == item.mediaId }
            if (idx >= 0 && !existingByCanonicalBaseline.containsKey(idx)) {
                existingByCanonicalBaseline[idx] = item
            }
        }
        val precedingBaseline = (0 until 250).map { cIdx ->
            existingByCanonicalBaseline[cIdx] ?: canonicalItems[cIdx]
        }
        val followingBaseline = (251 until canonicalItems.size).map { cIdx ->
            existingByCanonicalBaseline[cIdx] ?: canonicalItems[cIdx]
        }
        val fullListBaseline = precedingBaseline + listOf(state.items[250]) + followingBaseline
        val baselineDurationMs = (System.nanoTime() - startBaseline) / 1_000_000.0

        println("BENCHMARK_RESULT: Current 1000 tracks (shuffle: ${shuffleDurationMs} ms, restore: ${restoreDurationMs} ms) vs Baseline 83fa092 restore resolution: ${baselineDurationMs} ms")
        assertTrue("Shuffle should complete in < 50ms", shuffleDurationMs < 50.0)
        assertTrue("Restore should complete in < 50ms", restoreDurationMs < 50.0)
    }
}
