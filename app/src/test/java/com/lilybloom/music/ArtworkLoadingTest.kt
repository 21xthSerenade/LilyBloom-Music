package com.lilybloom.music

import coil3.decode.DataSource
import com.lilybloom.music.data.ArtworkGate
import com.lilybloom.music.data.ArtworkPerf
import com.lilybloom.music.data.MAX_CONCURRENT_ARTWORK
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Artwork pacing: a bounded number of loads in flight, visible loads
 * ahead of neighbour prefetches, and a queued load that goes offscreen
 * leaving without downloading. This is what keeps a sharp cover from
 * making a weak connection feel heavier than a soft one did.
 */
class ArtworkLoadingTest {

    @Test
    fun `parallelism is bounded`() {
        assertEquals(6, MAX_CONCURRENT_ARTWORK)
    }

    @Test
    fun `visible loads jump queued prefetches`() = runBlocking {
        val gate = ArtworkGate(maxConcurrent = 1)
        val order = mutableListOf<String>()
        val releaseFirst = CompletableDeferred<Unit>()
        val first = async {
            gate.withPermit(prefetch = false) {
                order += "first"
                releaseFirst.await()
            }
        }
        delay(50)
        val prefetch = async {
            gate.withPermit(prefetch = true) { order += "prefetch" }
        }
        delay(50)
        val visible = async {
            gate.withPermit(prefetch = false) { order += "visible" }
        }
        delay(50)
        releaseFirst.complete(Unit)
        withTimeout(5_000) {
            first.await(); visible.await(); prefetch.await()
        }
        assertEquals(listOf("first", "visible", "prefetch"), order)
    }

    @Test
    fun `a cancelled waiter never takes a slot`() = runBlocking {
        val gate = ArtworkGate(maxConcurrent = 1)
        val order = mutableListOf<String>()
        val releaseFirst = CompletableDeferred<Unit>()
        val first = async {
            gate.withPermit(prefetch = false) {
                order += "first"
                releaseFirst.await()
            }
        }
        delay(50)
        val offscreen = async {
            gate.withPermit(prefetch = false) { order += "offscreen" }
        }
        delay(50)
        val next = async {
            gate.withPermit(prefetch = false) { order += "next" }
        }
        delay(50)
        offscreen.cancel()
        releaseFirst.complete(Unit)
        withTimeout(5_000) {
            first.await(); next.await()
        }
        assertTrue(offscreen.isCancelled)
        assertEquals(listOf("first", "next"), order)
        assertEquals(0 to 0, gate.depth())
    }

    @Test
    fun `prefetches only take slots nothing visible wants`() = runBlocking {
        val gate = ArtworkGate(maxConcurrent = 2)
        val order = mutableListOf<String>()
        val release = CompletableDeferred<Unit>()
        val visibleA = async {
            gate.withPermit(prefetch = false) { order += "a"; release.await() }
        }
        val visibleB = async {
            gate.withPermit(prefetch = false) { order += "b"; release.await() }
        }
        delay(50)
        val prefetch = async {
            gate.withPermit(prefetch = true) { order += "prefetch" }
        }
        delay(50)
        // Both slots busy with visible work: the prefetch is still queued.
        assertEquals(2 to 1, gate.depth())
        release.complete(Unit)
        withTimeout(5_000) {
            visibleA.await(); visibleB.await(); prefetch.await()
        }
        assertEquals("prefetch", order.last())
    }

    @Test
    fun `perf summary separates memory disk and network`() {
        ArtworkPerf.resetForTest()
        ArtworkPerf.record(DataSource.MEMORY_CACHE, 2)
        ArtworkPerf.record(DataSource.DISK, 40)
        ArtworkPerf.record(DataSource.NETWORK, 900)
        ArtworkPerf.record(DataSource.NETWORK, 300)
        ArtworkPerf.recordError(1_200)
        val summary = ArtworkPerf.summary()
        assertTrue(summary, summary.contains("memory=1"))
        assertTrue(summary, summary.contains("disk=1"))
        assertTrue(summary, summary.contains("network=2 (avg 600ms, slowest 900ms)"))
        assertTrue(summary, summary.contains("errors=1"))
        ArtworkPerf.resetForTest()
    }
}
