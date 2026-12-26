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

/** Jumping within a playing queue, executed against the fake player. */
class QueueJumpTest : QueueCoordinatorTestBase() {

    @Test
    fun `jumpToQueueItem to final context track seeks directly preserving complete collection in timeline`() {
        val songs = (0..4).map { testSong("c$it", tier = QueueTier.CONTEXT, entryId = "entry-c$it") }
        val items = songs.mapIndexed { idx, s ->
            QueueShuffle.withQueueMetadata(s.toMediaItem(), newEntryId = s.queueEntryId, newCanonicalIndex = idx, newTier = QueueTier.CONTEXT)
        }.toMutableList()
        val testPlayer = TestPlayer(items, activeIndex = 0)

        QueueCoordinator.jumpToQueueItem(testPlayer.player, targetIndex = 4, cachedTimeline = songs)

        assertEquals(1, testPlayer.seekCallCount)
        assertEquals(0, testPlayer.queueEditCallCount)
        assertEquals(4, testPlayer.activeIndex)
        assertEquals(5, testPlayer.items.size)
        assertEquals(listOf("c0", "c1", "c2", "c3", "c4"), testPlayer.items.map { it.mediaId })
        val history = (0 until testPlayer.activeIndex).map { testPlayer.items[it].mediaId }
        val upcoming = (testPlayer.activeIndex + 1 until testPlayer.items.size).map { testPlayer.items[it].mediaId }
        assertEquals(listOf("c0", "c1", "c2", "c3"), history)
        assertEquals(emptyList<String>(), upcoming)
    }

    @Test
    fun `jumpToQueueItem to middle context track seeks directly preserving history and upcoming context`() {
        val songs = (0..4).map { testSong("c$it", tier = QueueTier.CONTEXT, entryId = "entry-c$it") }
        val items = songs.mapIndexed { idx, s ->
            QueueShuffle.withQueueMetadata(s.toMediaItem(), newEntryId = s.queueEntryId, newCanonicalIndex = idx, newTier = QueueTier.CONTEXT)
        }.toMutableList()
        val testPlayer = TestPlayer(items, activeIndex = 0)

        QueueCoordinator.jumpToQueueItem(testPlayer.player, targetIndex = 2, cachedTimeline = songs)

        assertEquals(1, testPlayer.seekCallCount)
        assertEquals(0, testPlayer.queueEditCallCount)
        assertEquals(2, testPlayer.activeIndex)
        assertEquals(5, testPlayer.items.size)
        assertEquals(listOf("c0", "c1", "c2", "c3", "c4"), testPlayer.items.map { it.mediaId })
        val history = (0 until testPlayer.activeIndex).map { testPlayer.items[it].mediaId }
        val upcoming = (testPlayer.activeIndex + 1 until testPlayer.items.size).map { testPlayer.items[it].mediaId }
        assertEquals(listOf("c0", "c1"), history)
        assertEquals(listOf("c3", "c4"), upcoming)
    }

    @Test
    fun `replayFromHistory plays the row at the playhead and keeps later history behind it`() {
        val tiers = listOf(
            "s1" to QueueTier.CONTEXT,
            "a1" to QueueTier.AUTOPLAY,
            "s2" to QueueTier.CONTEXT,
            "a2" to QueueTier.AUTOPLAY,
            "s3" to QueueTier.CONTEXT,
            "u1" to QueueTier.USER_QUEUE,
            "a3" to QueueTier.AUTOPLAY,
        )
        val items = tiers.map { (id, tier) ->
            QueueShuffle.withQueueMetadata(testSong(id, tier = tier, entryId = "entry-$id").toMediaItem(), newTier = tier)
        }.toMutableList()
        val testPlayer = TestPlayer(items, activeIndex = 4)

        assertTrue(QueueCoordinator.replayFromHistory(testPlayer.player, targetIndex = 0))

        assertEquals(listOf("a1", "s2", "a2", "s3", "s1", "u1", "a3"), testPlayer.items.map { it.mediaId })
        assertEquals(4, testPlayer.activeIndex)
        assertEquals("s1", testPlayer.items[testPlayer.activeIndex].mediaId)
        assertEquals(1, testPlayer.seekCallCount)
    }

    @Test
    fun `replayFromHistory of the row just before the playhead leaves the order unchanged`() {
        val items = (0..3).map { testSong("c$it", tier = QueueTier.CONTEXT, entryId = "entry-c$it").toMediaItem() }.toMutableList()
        val testPlayer = TestPlayer(items, activeIndex = 2)

        assertTrue(QueueCoordinator.replayFromHistory(testPlayer.player, targetIndex = 1))

        assertEquals(listOf("c0", "c2", "c1", "c3"), testPlayer.items.map { it.mediaId })
        assertEquals("c1", testPlayer.items[testPlayer.activeIndex].mediaId)
    }

    @Test
    fun `replayFromHistory ignores rows that are not history`() {
        val items = (0..3).map { testSong("c$it", tier = QueueTier.CONTEXT, entryId = "entry-c$it").toMediaItem() }.toMutableList()
        val testPlayer = TestPlayer(items, activeIndex = 1)

        assertFalse(QueueCoordinator.replayFromHistory(testPlayer.player, targetIndex = 1))
        assertFalse(QueueCoordinator.replayFromHistory(testPlayer.player, targetIndex = 3))

        assertEquals(listOf("c0", "c1", "c2", "c3"), testPlayer.items.map { it.mediaId })
        assertEquals(0, testPlayer.seekCallCount)
        assertEquals(0, testPlayer.queueEditCallCount)
    }

    @Test
    fun `jumpToQueueItem backward seeks directly within history without modifying timeline`() {
        val songs = (0..4).map { testSong("c$it", tier = QueueTier.CONTEXT, entryId = "entry-c$it") }
        val items = songs.mapIndexed { idx, s ->
            QueueShuffle.withQueueMetadata(s.toMediaItem(), newEntryId = s.queueEntryId, newCanonicalIndex = idx, newTier = QueueTier.CONTEXT)
        }.toMutableList()
        val testPlayer = TestPlayer(items, activeIndex = 3)

        QueueCoordinator.jumpToQueueItem(testPlayer.player, targetIndex = 1, cachedTimeline = songs)

        assertEquals(1, testPlayer.seekCallCount)
        assertEquals(0, testPlayer.queueEditCallCount)
        assertEquals(1, testPlayer.activeIndex)
        assertEquals(5, testPlayer.items.size)
        assertEquals(listOf("c0", "c1", "c2", "c3", "c4"), testPlayer.items.map { it.mediaId })
    }

    @Test
    fun `jumpToQueueItem to context track crossing user queue reorders user queue after target and preserves preceding context in history (Timelines A, B, C, D)`() {
        fun makeItem(song: Song, cIdx: Int?): MediaItem =
            QueueShuffle.withQueueMetadata(song.toMediaItem(), newEntryId = song.queueEntryId, newCanonicalIndex = cIdx, newTier = song.queueTier)

        // Timeline A: [C0, U1, C1, U2, C2] -> tap C2
        run {
            val songs = listOf(
                testSong("c0", QueueTier.CONTEXT, "e-c0"),
                testSong("u1", QueueTier.USER_QUEUE, "e-u1"),
                testSong("c1", QueueTier.CONTEXT, "e-c1"),
                testSong("u2", QueueTier.USER_QUEUE, "e-u2"),
                testSong("c2", QueueTier.CONTEXT, "e-c2"),
            )
            val items = mutableListOf(
                makeItem(songs[0], 0),
                makeItem(songs[1], null),
                makeItem(songs[2], 1),
                makeItem(songs[3], null),
                makeItem(songs[4], 2),
            )
            val p = TestPlayer(items, activeIndex = 0)
            QueueCoordinator.jumpToQueueItem(p.player, targetIndex = 4, cachedTimeline = songs)

            assertEquals(1, p.queueEditCallCount)
            assertEquals(2, p.activeIndex)
            assertEquals(listOf("c0", "c1", "c2", "u1", "u2"), p.items.map { it.mediaId })
            assertEquals("e-u1", p.items[3].queueEntryId)
            assertEquals(QueueTier.USER_QUEUE, p.items[3].queueTier)
            assertEquals("e-u2", p.items[4].queueEntryId)
            assertEquals(QueueTier.USER_QUEUE, p.items[4].queueTier)
        }

        // Timeline B: [C0, U1, U2, C1, C2] -> tap C2
        run {
            val songs = listOf(
                testSong("c0", QueueTier.CONTEXT, "e-c0"),
                testSong("u1", QueueTier.USER_QUEUE, "e-u1"),
                testSong("u2", QueueTier.USER_QUEUE, "e-u2"),
                testSong("c1", QueueTier.CONTEXT, "e-c1"),
                testSong("c2", QueueTier.CONTEXT, "e-c2"),
            )
            val items = mutableListOf(
                makeItem(songs[0], 0),
                makeItem(songs[1], null),
                makeItem(songs[2], null),
                makeItem(songs[3], 1),
                makeItem(songs[4], 2),
            )
            val p = TestPlayer(items, activeIndex = 0)
            QueueCoordinator.jumpToQueueItem(p.player, targetIndex = 4, cachedTimeline = songs)

            assertEquals(1, p.queueEditCallCount)
            assertEquals(2, p.activeIndex)
            assertEquals(listOf("c0", "c1", "c2", "u1", "u2"), p.items.map { it.mediaId })
            assertEquals("e-u1", p.items[3].queueEntryId)
            assertEquals(QueueTier.USER_QUEUE, p.items[3].queueTier)
            assertEquals("e-u2", p.items[4].queueEntryId)
            assertEquals(QueueTier.USER_QUEUE, p.items[4].queueTier)
        }

        // Timeline C: [C0, C1, U1, U2, C2, C3] -> tap C2
        run {
            val songs = listOf(
                testSong("c0", QueueTier.CONTEXT, "e-c0"),
                testSong("c1", QueueTier.CONTEXT, "e-c1"),
                testSong("u1", QueueTier.USER_QUEUE, "e-u1"),
                testSong("u2", QueueTier.USER_QUEUE, "e-u2"),
                testSong("c2", QueueTier.CONTEXT, "e-c2"),
                testSong("c3", QueueTier.CONTEXT, "e-c3"),
            )
            val items = mutableListOf(
                makeItem(songs[0], 0),
                makeItem(songs[1], 1),
                makeItem(songs[2], null),
                makeItem(songs[3], null),
                makeItem(songs[4], 2),
                makeItem(songs[5], 3),
            )
            val p = TestPlayer(items, activeIndex = 0)
            QueueCoordinator.jumpToQueueItem(p.player, targetIndex = 4, cachedTimeline = songs)

            assertEquals(1, p.queueEditCallCount)
            assertEquals(2, p.activeIndex)
            assertEquals(listOf("c0", "c1", "c2", "u1", "u2", "c3"), p.items.map { it.mediaId })
            assertEquals("e-u1", p.items[3].queueEntryId)
            assertEquals(QueueTier.USER_QUEUE, p.items[3].queueTier)
            assertEquals("e-u2", p.items[4].queueEntryId)
            assertEquals(QueueTier.USER_QUEUE, p.items[4].queueTier)
            assertEquals(QueueTier.CONTEXT, p.items[5].queueTier)
        }

        // Timeline D: [C0, U1, C1, C2, U2, C3] -> tap C1
        run {
            val songs = listOf(
                testSong("c0", QueueTier.CONTEXT, "e-c0"),
                testSong("u1", QueueTier.USER_QUEUE, "e-u1"),
                testSong("c1", QueueTier.CONTEXT, "e-c1"),
                testSong("c2", QueueTier.CONTEXT, "e-c2"),
                testSong("u2", QueueTier.USER_QUEUE, "e-u2"),
                testSong("c3", QueueTier.CONTEXT, "e-c3"),
            )
            val items = mutableListOf(
                makeItem(songs[0], 0),
                makeItem(songs[1], null),
                makeItem(songs[2], 1),
                makeItem(songs[3], 2),
                makeItem(songs[4], null),
                makeItem(songs[5], 3),
            )
            val p = TestPlayer(items, activeIndex = 0)
            QueueCoordinator.jumpToQueueItem(p.player, targetIndex = 2, cachedTimeline = songs)

            assertEquals(1, p.queueEditCallCount)
            assertEquals(1, p.activeIndex)
            assertEquals(listOf("c0", "c1", "u1", "u2", "c2", "c3"), p.items.map { it.mediaId })
            assertEquals("e-u1", p.items[2].queueEntryId)
            assertEquals(QueueTier.USER_QUEUE, p.items[2].queueTier)
            assertEquals("e-u2", p.items[3].queueEntryId)
            assertEquals(QueueTier.USER_QUEUE, p.items[3].queueTier)
            assertEquals(listOf("c2", "c3"), p.items.drop(4).map { it.mediaId })
        }
    }

    @Test
    fun `jumpToQueueItem to user queue track consumes bypassed user queue items and preserves following context`() {
        val songs = listOf(
            testSong("c0", QueueTier.CONTEXT, "e-c0"),
            testSong("u1", QueueTier.USER_QUEUE, "e-u1"),
            testSong("u2", QueueTier.USER_QUEUE, "e-u2"),
            testSong("u3", QueueTier.USER_QUEUE, "e-u3"),
            testSong("c1", QueueTier.CONTEXT, "e-c1"),
        )
        val items = songs.mapIndexed { idx, s ->
            QueueShuffle.withQueueMetadata(s.toMediaItem(), newEntryId = s.queueEntryId, newCanonicalIndex = if (s.queueTier == QueueTier.CONTEXT) idx else null, newTier = s.queueTier)
        }.toMutableList()
        val testPlayer = TestPlayer(items, activeIndex = 0)

        // Tap U2 (index 2)
        QueueCoordinator.jumpToQueueItem(testPlayer.player, targetIndex = 2, cachedTimeline = songs)

        assertEquals(1, testPlayer.queueEditCallCount)
        assertEquals(1, testPlayer.activeIndex)
        assertEquals(listOf("c0", "u2", "u3", "c1"), testPlayer.items.map { it.mediaId })
        assertEquals("e-u2", testPlayer.items[1].queueEntryId)
        assertEquals("e-u3", testPlayer.items[2].queueEntryId)
        assertEquals(QueueTier.USER_QUEUE, testPlayer.items[1].queueTier)
        assertEquals(QueueTier.USER_QUEUE, testPlayer.items[2].queueTier)
        assertEquals(QueueTier.CONTEXT, testPlayer.items[3].queueTier)
    }

    @Test
    fun `jumpToQueueItem to autoplay track promotes target to context, drops old context, and preserves user queue`() {
        val songs = listOf(
            testSong("c0", QueueTier.CONTEXT, "e-c0"),
            testSong("u1", QueueTier.USER_QUEUE, "e-u1"),
            testSong("c1", QueueTier.CONTEXT, "e-c1"),
            testSong("a1", QueueTier.AUTOPLAY, "e-a1"),
            testSong("a2", QueueTier.AUTOPLAY, "e-a2"),
        )
        val items = songs.mapIndexed { idx, s ->
            QueueShuffle.withQueueMetadata(s.toMediaItem(), newEntryId = s.queueEntryId, newCanonicalIndex = if (s.queueTier == QueueTier.CONTEXT) idx else null, newTier = s.queueTier)
        }.toMutableList()
        val testPlayer = TestPlayer(items, activeIndex = 0)

        // Tap A2 (index 4)
        QueueCoordinator.jumpToQueueItem(testPlayer.player, targetIndex = 4, cachedTimeline = songs)

        assertEquals(1, testPlayer.queueEditCallCount)
        assertEquals(1, testPlayer.activeIndex)
        assertEquals(listOf("c0", "a2", "u1"), testPlayer.items.map { it.mediaId })
        assertEquals(QueueTier.CONTEXT, testPlayer.items[1].queueTier)
        assertEquals("e-a2", testPlayer.items[1].queueEntryId)
        assertEquals(QueueTier.USER_QUEUE, testPlayer.items[2].queueTier)
        assertEquals("e-u1", testPlayer.items[2].queueEntryId)
    }

    @Test
    fun `jumpToQueueItem to final context track allows backward navigation through all preceding tracks`() {
        val songs = (0..4).map { testSong("c$it", tier = QueueTier.CONTEXT, entryId = "entry-c$it") }
        val items = songs.mapIndexed { idx, s ->
            QueueShuffle.withQueueMetadata(s.toMediaItem(), newEntryId = s.queueEntryId, newCanonicalIndex = idx, newTier = QueueTier.CONTEXT)
        }.toMutableList()
        val testPlayer = TestPlayer(items, activeIndex = 0)

        QueueCoordinator.jumpToQueueItem(testPlayer.player, targetIndex = 4, cachedTimeline = songs)
        assertEquals(4, testPlayer.activeIndex)

        assertTrue(testPlayer.player.hasPreviousMediaItem())
        testPlayer.player.seekToPreviousMediaItem()
        assertEquals(3, testPlayer.activeIndex)
        testPlayer.player.seekToPreviousMediaItem()
        assertEquals(2, testPlayer.activeIndex)
        testPlayer.player.seekToPreviousMediaItem()
        assertEquals(1, testPlayer.activeIndex)
        testPlayer.player.seekToPreviousMediaItem()
        assertEquals(0, testPlayer.activeIndex)
        assertEquals("c0", testPlayer.items[testPlayer.activeIndex].mediaId)
    }

    @Test
    fun `jumpToQueueItem to final context track enables REPEAT_MODE_ALL to loop complete collection`() {
        val songs = (0..4).map { testSong("c$it", tier = QueueTier.CONTEXT, entryId = "entry-c$it") }
        val items = songs.mapIndexed { idx, s ->
            QueueShuffle.withQueueMetadata(s.toMediaItem(), newEntryId = s.queueEntryId, newCanonicalIndex = idx, newTier = QueueTier.CONTEXT)
        }.toMutableList()
        val testPlayer = TestPlayer(items, activeIndex = 0, repeatMode = Player.REPEAT_MODE_ALL)

        QueueCoordinator.jumpToQueueItem(testPlayer.player, targetIndex = 4, cachedTimeline = songs)
        assertEquals(4, testPlayer.activeIndex)

        assertTrue(testPlayer.player.hasNextMediaItem())
        testPlayer.player.seekToNextMediaItem()
        assertEquals(0, testPlayer.activeIndex)
        assertEquals("c0", testPlayer.items[testPlayer.activeIndex].mediaId)
    }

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
