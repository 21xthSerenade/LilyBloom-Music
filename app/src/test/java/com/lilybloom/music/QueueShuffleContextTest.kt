package com.lilybloom.music

import androidx.media3.common.Player
import com.lilybloom.music.data.model.QueueTier
import com.lilybloom.music.playback.QueueShuffle
import com.lilybloom.music.playback.queueEntryId
import com.lilybloom.music.playback.queueTier
import com.lilybloom.music.playback.toMediaItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Canonical-context validity, in-place replacement, and the imminent-next gate. */
class QueueShuffleContextTest : QueueShuffleTierTestBase() {

    @Test
    fun `stale canonicalContext from album A is discarded when playing different queue with overlapping song`() {
        // 1. User played Album A with 4 tracks
        val albumASongs = (0..3).map { testSong("albumA-$it", QueueTier.CONTEXT, "id-A-$it") }
        val albumAItems = albumASongs.mapIndexed { idx, s ->
            QueueShuffle.withQueueMetadata(s.toMediaItem(), newEntryId = s.queueEntryId, newCanonicalIndex = idx)
        }
        QueueShuffle.setCanonicalContext(albumAItems)

        val radioSongs = listOf(
            testSong("radio-0", QueueTier.CONTEXT, "id-R-0"),
            testSong("albumA-2", QueueTier.CONTEXT, "id-R-overlap"),
            testSong("radio-2", QueueTier.CONTEXT, "id-R-2"),
            testSong("radio-3", QueueTier.CONTEXT, "id-R-3"),
        )
        val radioItems = radioSongs.map { it.toMediaItem() }.toMutableList()
        val state = MockPlayerState(radioItems, currentIndex = 1)
        QueueShuffle.setEnabled(false)

        // 3. Toggle Shuffle ON
        QueueShuffle.toggle(state.player)
        assertEquals(true, QueueShuffle.enabled.value)

        // 4. Toggle Shuffle OFF (restore)
        QueueShuffle.toggle(state.player)
        assertEquals(false, QueueShuffle.enabled.value)

        val currentMediaIds = state.items.map { it.mediaId }
        val expectedMediaIds = radioSongs.map { it.videoId }
        assertEquals(expectedMediaIds, currentMediaIds)

        assertFalse(currentMediaIds.contains("albumA-0"))
        assertFalse(currentMediaIds.contains("albumA-1"))
        assertFalse(currentMediaIds.contains("albumA-3"))
    }

    @Test
    fun `replaceChanged preserves unchanged prefix and suffix without replacing next preloaded item`() {
        val uq1 = testSong("uq-1", QueueTier.USER_QUEUE, "id-uq-1").toMediaItem()
        val uq2 = testSong("uq-2", QueueTier.USER_QUEUE, "id-uq-2").toMediaItem()
        val c1 = testSong("c-1", QueueTier.CONTEXT, "id-c-1").toMediaItem()
        val c2 = testSong("c-2", QueueTier.CONTEXT, "id-c-2").toMediaItem()
        val auto1 = testSong("auto-1", QueueTier.AUTOPLAY, "id-auto-1").toMediaItem()

        val curTrack = testSong("cur", QueueTier.CONTEXT, "id-cur").toMediaItem()
        val items = mutableListOf(curTrack, uq1, uq2, c1, c2, auto1)
        val state = MockPlayerState(items, currentIndex = 0)

        val target = listOf(uq1, uq2, c2, c1, auto1)

        val replaced = QueueShuffle.replaceChanged(state.player, from = 1, to = 6, new = target)
        assertTrue(replaced)

        assertEquals(1, state.replaceCalls.size)
        val call = state.replaceCalls.first()
        assertEquals(3, call.first)
        assertEquals(5, call.second)
        assertEquals(listOf("c-2", "c-1"), call.third.map { it.mediaId })

        assertEquals("uq-1", state.items[1].mediaId)
        assertEquals("uq-2", state.items[2].mediaId)
        assertEquals("c-2", state.items[3].mediaId)
        assertEquals("c-1", state.items[4].mediaId)
        assertEquals("auto-1", state.items[5].mediaId)

        state.replaceCalls.clear()
        val noOp = QueueShuffle.replaceChanged(state.player, from = 1, to = 6, new = target)
        assertFalse(noOp)
        assertEquals(0, state.replaceCalls.size)
    }

    @Test
    fun `replaceChanged key distinguishes items with identical ids but differing queueTier`() {
        val cItem = testSong("song-1", QueueTier.CONTEXT, "entry-1").toMediaItem()
        val uqItem = testSong("song-1", QueueTier.USER_QUEUE, "entry-1").toMediaItem()

        val items = mutableListOf(cItem)
        val state = MockPlayerState(items, currentIndex = 0)

        val replaced = QueueShuffle.replaceChanged(state.player, from = 0, to = 1, new = listOf(uqItem))
        assertTrue("replaceChanged should detect difference because key includes queueTier", replaced)
        assertEquals(1, state.replaceCalls.size)
        assertEquals(QueueTier.USER_QUEUE, state.items[0].queueTier)
    }

    @Test
    fun `original snapshot updates unconditionally on shuffle and clears on every restore`() {
        val s0 = testSong("s0", QueueTier.CONTEXT, "e0").toMediaItem()
        val s1 = testSong("s1", QueueTier.CONTEXT, "e1").toMediaItem()
        val s2 = testSong("s2", QueueTier.CONTEXT, "e2").toMediaItem()
        val s3 = testSong("s3", QueueTier.CONTEXT, "e3").toMediaItem()
        val canonicalItems = listOf(s0, s1, s2, s3)
        QueueShuffle.setCanonicalContext(canonicalItems)

        val items = mutableListOf(s0, s1, s2, s3)
        val state = MockPlayerState(items, currentIndex = 0)

        // 1. First shuffle on
        QueueShuffle.toggle(state.player)
        assertTrue(QueueShuffle.enabled.value)
        assertEquals(4, QueueShuffle.originalOrder.size)
        val firstSnapshot = QueueShuffle.originalOrder

        // 2. Canonical restore
        QueueShuffle.toggle(state.player)
        assertFalse(QueueShuffle.enabled.value)
        assertTrue("original must be cleared after canonical restore", QueueShuffle.originalOrder.isEmpty())

        // 3. User modifies queue (e.g. appends s4)
        val s4 = testSong("s4", QueueTier.CONTEXT, "e4").toMediaItem()
        state.items.add(s4)

        // 4. Second shuffle on
        QueueShuffle.toggle(state.player)
        assertTrue(QueueShuffle.enabled.value)
        assertEquals("original must be updated unconditionally with fresh queue snapshot", 5, QueueShuffle.originalOrder.size)
        assertNotEquals(firstSnapshot, QueueShuffle.originalOrder)

        // 5. Clear context to force fallback restore
        QueueShuffle.clearCanonicalContext()
        QueueShuffle.toggle(state.player)
        assertFalse(QueueShuffle.enabled.value)
        assertTrue("original must be cleared after fallback restore", QueueShuffle.originalOrder.isEmpty())
    }

    @Test
    fun `isCanonicalContextValid does not clear context when playing USER_QUEUE or player is empty`() {
        val s0 = testSong("s0", QueueTier.CONTEXT, "e0").toMediaItem()
        val s1 = testSong("s1", QueueTier.CONTEXT, "e1").toMediaItem()
        QueueShuffle.setCanonicalContext(listOf(s0, s1))

        val emptyState = MockPlayerState(mutableListOf(), currentIndex = -1)
        assertTrue("Context must not be wiped when player is empty", QueueShuffle.isCanonicalContextValid(emptyState.player))

        // Player is playing a USER_QUEUE track
        val uq0 = testSong("uq0", QueueTier.USER_QUEUE, "uq-e0").toMediaItem()
        val userQueueState = MockPlayerState(mutableListOf(uq0, s0, s1), currentIndex = 0)
        assertTrue("Context must not be wiped when active track is USER_QUEUE", QueueShuffle.isCanonicalContextValid(userQueueState.player))

        // Player is playing an alien CONTEXT track
        val alienCtx = testSong("alien", QueueTier.CONTEXT, "alien-e").toMediaItem()
        val alienState = MockPlayerState(mutableListOf(alienCtx), currentIndex = 0)
        assertFalse("Context must be invalidated when active track is a foreign CONTEXT track", QueueShuffle.isCanonicalContextValid(alienState.player))
    }

    @Test
    fun `imminent next track gate keeps cur + 1 in place and shuffles cur + 2 onward`() {
        val c0 = testSong("c0", QueueTier.CONTEXT, "e0").toMediaItem()
        val c1 = testSong("c1", QueueTier.CONTEXT, "e1").toMediaItem()
        val c2 = testSong("c2", QueueTier.CONTEXT, "e2").toMediaItem()
        val c3 = testSong("c3", QueueTier.CONTEXT, "e3").toMediaItem()
        val c4 = testSong("c4", QueueTier.CONTEXT, "e4").toMediaItem()
        val canonical = listOf(c0, c1, c2, c3, c4)
        QueueShuffle.setCanonicalContext(canonical)

        val items = mutableListOf(c0, c1, c2, c3, c4)
        val state = MockPlayerState(items, currentIndex = 0, currentPosition = 177000L, duration = 180000L)

        QueueShuffle.toggle(state.player)
        assertTrue(QueueShuffle.enabled.value)

        assertEquals("c0", state.items[0].mediaId)
        assertEquals("c1", state.items[1].mediaId)

        // Replace calls must only touch from index >= 2
        assertTrue(state.replaceCalls.all { it.first >= 2 })
    }

    @Test
    fun `imminent next track gate keeps cur + 1 in place during restore and restores remaining tracks`() {
        val c0 = testSong("c0", QueueTier.CONTEXT, "e0").toMediaItem()
        val c1 = testSong("c1", QueueTier.CONTEXT, "e1").toMediaItem()
        val c2 = testSong("c2", QueueTier.CONTEXT, "e2").toMediaItem()
        val c3 = testSong("c3", QueueTier.CONTEXT, "e3").toMediaItem()
        val canonical = listOf(c0, c1, c2, c3)
        QueueShuffle.setCanonicalContext(canonical)

        val items = mutableListOf(c0, c3, c1, c2)
        // 4s left before track end (imminent <= 5s)
        val state = MockPlayerState(items, currentIndex = 0, currentPosition = 176000L, duration = 180000L)
        QueueShuffle.setEnabled(true)

        QueueShuffle.toggle(state.player)
        assertFalse(QueueShuffle.enabled.value)

        assertEquals("c0", state.items[0].mediaId)
        assertEquals("c3", state.items[1].mediaId)

        assertEquals("c1", state.items[2].mediaId)
        assertEquals("c2", state.items[3].mediaId)

        // Replace calls must not touch index 0 or index 1
        assertTrue(state.replaceCalls.all { it.first >= 2 })
    }

    @Test
    fun `isCrossfadeTransitioning callback triggers imminent protection even with long remaining duration`() {
        val c0 = testSong("c0", QueueTier.CONTEXT, "e0").toMediaItem()
        val c1 = testSong("c1", QueueTier.CONTEXT, "e1").toMediaItem()
        val c2 = testSong("c2", QueueTier.CONTEXT, "e2").toMediaItem()
        val c3 = testSong("c3", QueueTier.CONTEXT, "e3").toMediaItem()
        QueueShuffle.setCanonicalContext(listOf(c0, c1, c2, c3))

        val items = mutableListOf(c0, c1, c2, c3)
        // 170 seconds remaining (not naturally imminent)
        val state = MockPlayerState(items, currentIndex = 0, currentPosition = 10000L, duration = 180000L)

        // Arming / transitioning in CrossfadeController
        QueueShuffle.isCrossfadeTransitioning = { true }

        QueueShuffle.toggle(state.player)
        assertTrue(QueueShuffle.enabled.value)

        // Index 1 (c1) must be preserved in place
        assertEquals("c1", state.items[1].mediaId)
        assertTrue(state.replaceCalls.all { it.first >= 2 })
    }
}
