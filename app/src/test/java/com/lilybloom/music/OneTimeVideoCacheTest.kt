package com.lilybloom.music

import com.lilybloom.music.ui.player.OneTimeVideoLifecycle
import com.lilybloom.music.ui.player.oneTimeWarmRanges
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OneTimeVideoCacheTest {
    private var generation = 0
    private fun key(): String = "music-video:song:once:${++generation}:720"

    @Test
    fun `use marks stale and immediately regenerates fresh`() {
        val lifecycle = OneTimeVideoLifecycle(ttlMs = 60_000L)
        val first = lifecycle.begin("song", "720:720:p:video/mp4", 0L, ::key)
        assertFalse(first.consumed)
        lifecycle.firstFrame()
        assertEquals(first.entry.key, lifecycle.ready?.key)
        assertEquals(emptyList<String>(), lifecycle.unload())

        val second = lifecycle.begin("song", "720:720:p:video/mp4", 20_000L, ::key)
        assertTrue(second.consumed)
        assertEquals(first.entry.key, second.entry.key)
        assertNotEquals(first.entry.key, second.fresh?.key)
        assertEquals(second.fresh?.key, lifecycle.ready?.key)

        lifecycle.firstFrame()
        assertEquals(listOf(first.entry.key), lifecycle.unload())
        assertEquals(second.fresh?.key, lifecycle.ready?.key)
    }

    @Test
    fun `song change prunes old then new song creates its own`() {
        val lifecycle = OneTimeVideoLifecycle(ttlMs = 60_000L)
        val first = lifecycle.begin("old", "720", 0L, ::key)
        lifecycle.firstFrame()
        lifecycle.unload()

        assertEquals(listOf(first.entry.key), lifecycle.songChanged("new"))
        val next = lifecycle.begin("new", "720", 1_000L, ::key)
        assertFalse(next.consumed)
        assertEquals("new", next.entry.videoId)
    }

    @Test
    fun `expiry and identity change prune instead of consuming`() {
        val lifecycle = OneTimeVideoLifecycle(ttlMs = 10_000L)
        val first = lifecycle.begin("song", "720", 0L, ::key)
        lifecycle.firstFrame()
        lifecycle.unload()

        val expired = lifecycle.begin("song", "720", 10_001L, ::key)
        assertFalse(expired.consumed)
        assertEquals(listOf(first.entry.key), expired.pruneKeys)
    }

    @Test
    fun `failure prunes active bytes for network fallback`() {
        val lifecycle = OneTimeVideoLifecycle(ttlMs = 60_000L)
        val first = lifecycle.begin("song", "720", 0L, ::key)
        assertEquals(listOf(first.entry.key), lifecycle.failed())
        val retry = lifecycle.begin("song", "720", 1_000L, ::key)
        assertFalse(retry.consumed)
        assertNotEquals(first.entry.key, retry.entry.key)
    }

    @Test
    fun `warm ranges cover head and current neighbourhood`() {
        val ranges = oneTimeWarmRanges(
            contentLength = 100L * 1024 * 1024,
            positionMs = 90_000L,
            durationMs = 180_000L,
        )
        assertEquals(0L, ranges.first().first)
        assertTrue(ranges.size >= 2)
        assertTrue(ranges.last().first in 40L * 1024 * 1024..52L * 1024 * 1024)
    }
}
