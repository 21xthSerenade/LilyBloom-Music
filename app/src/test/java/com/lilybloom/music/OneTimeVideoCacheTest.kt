package com.lilybloom.music

import com.lilybloom.music.ui.player.OneTimeVideoLifecycle
import com.lilybloom.music.ui.player.oneTimeStreamIdentity
import com.lilybloom.music.ui.player.oneTimeWarmRanges
import com.lilybloom.music.ui.player.WarmNetworkBytes
import com.lilybloom.music.ui.player.freshWarmThroughputKbps
import com.lilybloom.music.ui.player.WarmOutcome
import com.lilybloom.music.ui.player.runOneTimeWarm
import com.lilybloom.music.ui.player.warmThroughputKbps
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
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
    fun `cache identity separates encodes at the same height`() {
        val first = oneTimeStreamIdentity(
            480, 480, "profile", "video/mp4",
            "https://example.test/videoplayback?itag=135&clen=1000",
        )
        val second = oneTimeStreamIdentity(
            480, 480, "profile", "video/mp4",
            "https://example.test/videoplayback?itag=136&clen=2000",
        )
        assertNotEquals(first, second)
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

    @Test
    fun `medium warm ranges stay small`() {
        val ranges = oneTimeWarmRanges(
            contentLength = 100L * 1024 * 1024,
            positionMs = 90_000L,
            durationMs = 180_000L,
            headBytes = 512L * 1024,
            rangeBytes = 1024L * 1024,
        )
        assertEquals(512L * 1024, ranges.first().second)
        assertTrue(ranges.drop(1).all { it.second <= 1024L * 1024 })
    }

    @Test
    fun `warm generation is consumed once warmed, lifecycle unchanged`() {
        val lifecycle = OneTimeVideoLifecycle(ttlMs = 60_000L)
        val warmed = lifecycle.warmEntry("song", "720", 0L, ::key)
        assertEquals(warmed?.key, lifecycle.ready?.key)
        // A second warm resumes the same held generation, never a duplicate.
        assertEquals(warmed?.key, lifecycle.warmEntry("song", "720", 1L, ::key)?.key)
        lifecycle.warmFinished(warmed!!.key, success = true)
        val load = lifecycle.begin("song", "720", 2_000L, ::key)
        assertTrue(load.consumed)
        assertEquals(warmed.key, load.entry.key)
        assertNotEquals(warmed.key, load.fresh?.key)
        lifecycle.firstFrame()
        assertEquals(listOf(warmed.key), lifecycle.unload())
        assertEquals(load.fresh?.key, lifecycle.ready?.key)
    }

    @Test
    fun `downgrade invalidates old ready generation so medium can warm`() {
        val lifecycle = OneTimeVideoLifecycle(ttlMs = 60_000L)
        val high = lifecycle.warmEntry("song", "1080", 0L, ::key)!!
        lifecycle.warmFinished(high.key, success = true)

        assertEquals(
            listOf(high.key),
            lifecycle.invalidateMismatched("song", "480", includeActive = true),
        )
        val medium = lifecycle.warmEntry("song", "480", 1_000L, ::key)
        assertEquals("480", medium?.identity)
        assertNotEquals(high.key, medium?.key)
    }

    @Test
    fun `downgrade keeps consumed active and replaces stale successor`() {
        val lifecycle = OneTimeVideoLifecycle(ttlMs = 60_000L)
        val warmed = lifecycle.warmEntry("song", "720", 0L, ::key)!!
        lifecycle.warmFinished(warmed.key, success = true)
        val load = lifecycle.begin("song", "720", 1_000L, ::key)
        assertTrue(load.consumed)

        assertEquals(
            listOf(load.fresh!!.key),
            lifecycle.invalidateMismatched("song", "480", includeActive = true),
        )
        assertEquals(warmed.key, lifecycle.active?.key)
        val successor = lifecycle.warmEntry("song", "480", 2_000L, ::key)
        assertEquals("480", successor?.identity)
        assertEquals(warmed.key, lifecycle.active?.key)
    }

    @Test
    fun `shown active generation is not invalidated for a warm`() {
        val lifecycle = OneTimeVideoLifecycle(ttlMs = 60_000L)
        val shown = lifecycle.begin("song", "1080", 0L, ::key).entry

        assertEquals(
            emptyList<String>(),
            lifecycle.invalidateMismatched("song", "480", includeActive = false),
        )
        assertEquals(shown.key, lifecycle.active?.key)
        assertEquals(null, lifecycle.warmEntry("song", "480", 1_000L, ::key))
    }

    @Test
    fun `load adopts a warm generation still warming`() {
        val lifecycle = OneTimeVideoLifecycle(ttlMs = 60_000L)
        val warming = lifecycle.warmEntry("song", "720", 0L, ::key)!!
        val load = lifecycle.begin("song", "720", 1_000L, ::key)
        assertFalse(load.consumed)
        assertEquals(warming.key, load.entry.key)
        assertEquals(emptyList<String>(), load.pruneKeys)
        lifecycle.warmFinished(warming.key, success = true)
        lifecycle.firstFrame()
        assertEquals(warming.key, lifecycle.ready?.key)
        assertEquals(emptyList<String>(), lifecycle.unload())
    }

    @Test
    fun `failed warm frees the generation`() {
        val lifecycle = OneTimeVideoLifecycle(ttlMs = 60_000L)
        val warming = lifecycle.warmEntry("song", "720", 0L, ::key)!!
        lifecycle.warmFinished(warming.key, success = false)
        assertEquals(null, lifecycle.ready)
        val load = lifecycle.begin("song", "720", 1_000L, ::key)
        assertFalse(load.consumed)
        assertNotEquals(warming.key, load.entry.key)
    }

    @Test
    fun `cancelled warm suspends and resume reuses partial generation`() = runBlocking {
        val lifecycle = OneTimeVideoLifecycle(ttlMs = 60_000L)
        val warming = lifecycle.warmEntry("song", "720", 0L, ::key)!!
        val token = lifecycle.claimWarm(warming.key)
        val job = async {
            runOneTimeWarm(
                finalizerDispatcher = Dispatchers.Unconfined,
                warm = {
                    delay(10_000L)
                    true
                },
                finished = { outcome ->
                    assertEquals(WarmOutcome.SUSPENDED, outcome)
                    lifecycle.warmSuspended(warming.key, token)
                },
            )
        }
        delay(20L)
        job.cancel()
        try {
            job.await()
            throw AssertionError("cancelled warm should rethrow")
        } catch (expected: CancellationException) {
            // Expected.
        }
        assertEquals(warming.key, lifecycle.ready?.key)
        assertFalse(lifecycle.ready!!.ready)
        val retry = lifecycle.warmEntry("song", "720", 1_000L, ::key)
        assertEquals(warming.key, retry?.key)
    }

    @Test
    fun `pause unload keeps partial active generation for resume`() {
        val lifecycle = OneTimeVideoLifecycle(ttlMs = 60_000L)
        val active = lifecycle.begin("song", "480", 0L, ::key).entry

        assertEquals(emptyList<String>(), lifecycle.unload())
        assertEquals(active.key, lifecycle.ready?.key)
        assertEquals(active.key, lifecycle.warmEntry("song", "480", 1_000L, ::key)?.key)
        val resumed = lifecycle.begin("song", "480", 2_000L, ::key)
        assertFalse(resumed.consumed)
        assertEquals(active.key, resumed.entry.key)
    }

    @Test
    fun `stale warm finalizer cannot discard resumed generation`() {
        val lifecycle = OneTimeVideoLifecycle(ttlMs = 60_000L)
        val warming = lifecycle.warmEntry("song", "480", 0L, ::key)!!
        val staleToken = lifecycle.claimWarm(warming.key)
        val resumedToken = lifecycle.claimWarm(warming.key)

        lifecycle.warmFinished(warming.key, success = false, token = staleToken)
        assertEquals(warming.key, lifecycle.ready?.key)
        lifecycle.warmSuspended(warming.key, token = staleToken)
        assertEquals(warming.key, lifecycle.ready?.key)
        lifecycle.warmFinished(warming.key, success = true, token = resumedToken)
        assertTrue(lifecycle.ready!!.ready)
    }

    @Test
    fun `throughput counts only actual network bytes and fresh measurements`() {
        val bytes = WarmNetworkBytes()
        bytes.onProgress(250_000L)
        bytes.onProgress(500_000L)
        bytes.nextRange()
        bytes.onProgress(125_000L)
        assertEquals(625_000L, bytes.total)
        assertEquals(5_000L, warmThroughputKbps(bytes.total, 1_000L))
        assertEquals(null, warmThroughputKbps(0L, 1_000L))
        assertEquals(5_000L, freshWarmThroughputKbps(5_000L, 1_000L, 2_000L, ttlMs = 2_000L))
        assertEquals(null, freshWarmThroughputKbps(5_000L, 1_000L, 4_000L, ttlMs = 2_000L))
    }
}
