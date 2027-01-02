package com.lilybloom.music

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.lilybloom.music.data.model.PlaybackSourceType
import com.lilybloom.music.data.model.QueueTier
import com.lilybloom.music.playback.QueueCoordinator
import com.lilybloom.music.playback.queueEntryId
import com.lilybloom.music.playback.queueTier
import com.lilybloom.music.playback.toMediaItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.lang.reflect.Proxy

/** Jump-queue construction and executing a jump on the player. */
class QueueCoordinatorJumpQueueTest : QueueCoordinatorTestBase() {

    @Test
    fun `buildJumpQueue to autoplay track preserves all future user queue items and promotes target to context`() {
        val timeline = listOf(
            testSong("now", tier = QueueTier.CONTEXT),
            testSong("u1", tier = QueueTier.USER_QUEUE, entryId = "entry-u1"),
            testSong("u2", tier = QueueTier.USER_QUEUE, entryId = "entry-u2"),
            testSong("c1", tier = QueueTier.CONTEXT),
            testSong("a1", tier = QueueTier.AUTOPLAY),
            testSong("a2", tier = QueueTier.AUTOPLAY, source = "Radio Seed"),
        )

        val result = QueueCoordinator.buildJumpQueue(timeline, currentIndex = 0, targetIndex = 5)
        assertNotNull(result)
        result!!

        // Expected: [a2 as CONTEXT] + [u1, u2]
        assertEquals(3, result.size)
        assertEquals("a2", result[0].videoId)
        assertEquals(QueueTier.CONTEXT, result[0].queueTier)
        assertEquals(PlaybackSourceType.QUEUE, result[0].playbackSourceType)

        assertEquals("u1", result[1].videoId)
        assertEquals(QueueTier.USER_QUEUE, result[1].queueTier)
        assertEquals("entry-u1", result[1].queueEntryId)

        assertEquals("u2", result[2].videoId)
        assertEquals(QueueTier.USER_QUEUE, result[2].queueTier)
        assertEquals("entry-u2", result[2].queueEntryId)
    }

    @Test
    fun `buildJumpQueue to context track keeps autoplay`() {
        val timeline = listOf(
            testSong("now", tier = QueueTier.CONTEXT),
            testSong("c1", tier = QueueTier.CONTEXT),
            testSong("c2", tier = QueueTier.CONTEXT),
            testSong("a1", tier = QueueTier.AUTOPLAY),
            testSong("a2", tier = QueueTier.AUTOPLAY),
        )

        val result = QueueCoordinator.buildJumpQueue(timeline, currentIndex = 0, targetIndex = 1)!!

        assertEquals(listOf("c1", "c2", "a1", "a2"), result.map { it.videoId })
        assertEquals(QueueTier.AUTOPLAY, result[2].queueTier)
        assertEquals(QueueTier.AUTOPLAY, result[3].queueTier)
    }

    @Test
    fun `buildJumpQueue to a middle autoplay track keeps the autoplay after it`() {
        val timeline = listOf(
            testSong("now", tier = QueueTier.CONTEXT),
            testSong("u1", tier = QueueTier.USER_QUEUE),
            testSong("c1", tier = QueueTier.CONTEXT),
            testSong("a1", tier = QueueTier.AUTOPLAY),
            testSong("a2", tier = QueueTier.AUTOPLAY),
            testSong("a3", tier = QueueTier.AUTOPLAY),
        )

        val result = QueueCoordinator.buildJumpQueue(timeline, currentIndex = 0, targetIndex = 4)!!

        assertEquals(listOf("a2", "u1", "a3"), result.map { it.videoId })
        assertEquals(QueueTier.CONTEXT, result[0].queueTier)
        assertEquals(QueueTier.AUTOPLAY, result[2].queueTier)
    }

    @Test
    fun `buildJumpQueue to context track with interleaved user queue preserves all user queue items`() {
        val timeline = listOf(
            testSong("now", tier = QueueTier.CONTEXT),
            testSong("c1", tier = QueueTier.CONTEXT),
            testSong("u1", tier = QueueTier.USER_QUEUE, entryId = "entry-u1"),
            testSong("c2", tier = QueueTier.CONTEXT),
            testSong("u2", tier = QueueTier.USER_QUEUE, entryId = "entry-u2"),
            testSong("c3", tier = QueueTier.CONTEXT),
        )

        // User jumps to c2 (index 3)
        val result = QueueCoordinator.buildJumpQueue(timeline, currentIndex = 0, targetIndex = 3)
        assertNotNull(result)
        result!!

        // Expected: [c2] + [u1, u2] + [c3]
        assertEquals(4, result.size)
        assertEquals("c2", result[0].videoId)
        assertEquals(QueueTier.CONTEXT, result[0].queueTier)

        assertEquals("u1", result[1].videoId)
        assertEquals(QueueTier.USER_QUEUE, result[1].queueTier)

        assertEquals("u2", result[2].videoId)
        assertEquals(QueueTier.USER_QUEUE, result[2].queueTier)

        assertEquals("c3", result[3].videoId)
        assertEquals(QueueTier.CONTEXT, result[3].queueTier)
    }

    @Test
    fun `buildJumpQueue to user queue track drops skipped user queue items but retains remaining`() {
        val timeline = listOf(
            testSong("now", tier = QueueTier.CONTEXT),
            testSong("u1", tier = QueueTier.USER_QUEUE),
            testSong("u2", tier = QueueTier.USER_QUEUE),
            testSong("u3", tier = QueueTier.USER_QUEUE),
            testSong("c1", tier = QueueTier.CONTEXT),
            testSong("a1", tier = QueueTier.AUTOPLAY),
        )

        // User jumps to u2 (index 2), skipping u1
        val result = QueueCoordinator.buildJumpQueue(timeline, currentIndex = 0, targetIndex = 2)
        assertNotNull(result)
        result!!

        assertEquals(4, result.size)
        assertEquals("u2", result[0].videoId)
        assertEquals(QueueTier.USER_QUEUE, result[0].queueTier)

        assertEquals("u3", result[1].videoId)
        assertEquals(QueueTier.USER_QUEUE, result[1].queueTier)

        assertEquals("c1", result[2].videoId)
        assertEquals(QueueTier.CONTEXT, result[2].queueTier)

        assertEquals("a1", result[3].videoId)
        assertEquals(QueueTier.AUTOPLAY, result[3].queueTier)
    }

    @Test
    fun `buildJumpQueue returns null for backward, same, or out-of-bounds jumps`() {
        val timeline = listOf(
            testSong("s0"),
            testSong("s1"),
            testSong("s2"),
        )

        // Same track
        assertEquals(null, QueueCoordinator.buildJumpQueue(timeline, currentIndex = 1, targetIndex = 1))

        // Backward jump
        assertEquals(null, QueueCoordinator.buildJumpQueue(timeline, currentIndex = 2, targetIndex = 1))

        // Out of bounds
        assertEquals(null, QueueCoordinator.buildJumpQueue(timeline, currentIndex = 0, targetIndex = 10))
        assertEquals(null, QueueCoordinator.buildJumpQueue(timeline, currentIndex = -1, targetIndex = 1))
        assertEquals(null, QueueCoordinator.buildJumpQueue(timeline, currentIndex = 0, targetIndex = -1))
    }

    @Test
    fun `jumpToQueueItem updates player retaining history and setting new upcoming items`() {
        var activeIndex = 0
        val songs = listOf(
            testSong("history0", tier = QueueTier.CONTEXT),
            testSong("u1", tier = QueueTier.USER_QUEUE, entryId = "entry-u1"),
            testSong("c1", tier = QueueTier.CONTEXT),
            testSong("a1", tier = QueueTier.AUTOPLAY),
        )
        val items = songs.map { it.toMediaItem() }.toMutableList()

        val player = Proxy.newProxyInstance(
            Player::class.java.classLoader,
            arrayOf(Player::class.java),
        ) { _, method, args ->
            when (method.name) {
                "getCurrentMediaItemIndex" -> activeIndex
                "getMediaItemCount" -> items.size
                "getMediaItemAt" -> items[args[0] as Int]
                "getCurrentMediaItem" -> items.getOrNull(activeIndex)
                "setMediaItems" -> {
                    val newItems = args[0] as List<MediaItem>
                    val startIndex = args[1] as Int
                    items.clear()
                    items.addAll(newItems)
                    activeIndex = startIndex
                    null
                }
                "replaceMediaItems" -> {
                    val from = args[0] as Int
                    val to = args[1] as Int
                    @Suppress("UNCHECKED_CAST")
                    val newItems = args[2] as List<MediaItem>
                    repeat(to - from) { items.removeAt(from) }
                    items.addAll(from, newItems)
                    null
                }
                "seekTo" -> {
                    activeIndex = args[0] as Int
                    null
                }
                "prepare" -> null
                "play" -> null
                else -> null
            }
        } as Player

        QueueCoordinator.jumpToQueueItem(player, targetIndex = 3, cachedTimeline = songs)

        assertEquals(3, items.size)
        assertEquals(1, activeIndex)
        assertEquals(listOf("history0", "a1", "u1"), items.map { it.mediaId })
    }
}
