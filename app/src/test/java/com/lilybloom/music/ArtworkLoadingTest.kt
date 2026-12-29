package com.lilybloom.music

import coil3.decode.DataSource
import com.lilybloom.music.data.ArtworkGate
import com.lilybloom.music.data.ArtworkPerf
import com.lilybloom.music.data.ArtworkPriority
import com.lilybloom.music.data.MAX_CONCURRENT_ARTWORK
import com.lilybloom.music.data.downsizedArtworkUrl
import com.lilybloom.music.data.quantizedArtworkPx
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.playback.neighbourArtworkUrl
import com.lilybloom.music.data.statedArtworkPx
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Artwork pacing: a bounded number of loads in flight. */
class ArtworkLoadingTest {

    @Test
    fun `parallelism is bounded`() {
        assertEquals(6, MAX_CONCURRENT_ARTWORK)
    }

    @Test
    fun `neighbour prefetch uses shown audio or video artwork identity`() {
        val pairedMvStill = "https://i.ytimg.com/vi/abcdefghijk/maxresdefault.jpg"
        val audio = Song(
            videoId = "audioId1234",
            title = "Song",
            artist = "Artist",
            thumbnailUrl = pairedMvStill,
            isVideo = false,
        )
        assertNull(neighbourArtworkUrl(audio, 1200))
        assertEquals(
            pairedMvStill,
            neighbourArtworkUrl(audio.copy(videoId = "abcdefghijk", isVideo = true), 1200),
        )
        val declared = audio.copy(
            thumbnailUrl = "https://lh3.googleusercontent.com/cover=w1200-h1200",
        )
        assertEquals(declared.thumbnailUrl, neighbourArtworkUrl(declared, 1200))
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
        assertEquals(2 to 1, gate.depth())
        release.complete(Unit)
        withTimeout(5_000) {
            visibleA.await(); visibleB.await(); prefetch.await()
        }
        assertEquals("prefetch", order.last())
    }

    @Test
    fun `prefetch cannot occupy every artwork slot`() = runBlocking {
        val gate = ArtworkGate(maxConcurrent = 6)
        val release = CompletableDeferred<Unit>()
        val prefetches = (1..6).map {
            async { gate.withPermit(ArtworkPriority.PREFETCH) { release.await() } }
        }
        delay(100)
        assertEquals(4 to 2, gate.depth())
        val visible = async {
            gate.withPermit(ArtworkPriority.VISIBLE) { "visible" }
        }
        withTimeout(5_000) { assertEquals("visible", visible.await()) }
        release.complete(Unit)
        withTimeout(5_000) { prefetches.forEach { it.await() } }
    }

    @Test
    fun `quantization rounds up to 32 and never below drawn`() {
        assertEquals(0, quantizedArtworkPx(0))
        assertEquals(32, quantizedArtworkPx(1))
        assertEquals(160, quantizedArtworkPx(144))
        assertEquals(160, quantizedArtworkPx(160))
        assertEquals(192, quantizedArtworkPx(161))
        assertEquals(768, quantizedArtworkPx(744))
        for (drawn in 1..1200) {
            assertTrue(quantizedArtworkPx(drawn) >= drawn)
            assertEquals(0, quantizedArtworkPx(drawn) % 32)
        }
    }

    @Test
    fun `sizing shrinks a rung to the drawn slot and stays sharp`() {
        // A row asks 320 for a 144px slot: fetch 160, still 1:1.
        assertEquals(
            "https://lh3.googleusercontent.com/abc=w160-h160",
            downsizedArtworkUrl("https://lh3.googleusercontent.com/abc=w320-h320", 144),
        )
        // A video row's sddefault becomes hqdefault, whose 360px height
        // still covers the crop; a card keeps sddefault, not maxres.
        assertEquals(
            "https://i.ytimg.com/vi/videoId1234/hqdefault.jpg",
            downsizedArtworkUrl("https://i.ytimg.com/vi/videoId1234/sddefault.jpg", 144),
        )
        assertEquals(
            "https://i.ytimg.com/vi/videoId1234/sddefault.jpg",
            downsizedArtworkUrl("https://i.ytimg.com/vi/videoId1234/maxresdefault.jpg", 450),
        )
        // The palette's 128px decode no longer fetches the player's copy.
        assertEquals(
            "https://lh3.googleusercontent.com/abc=w128-h128",
            downsizedArtworkUrl("https://lh3.googleusercontent.com/abc=w1200-h1200", 128),
        )
        // A raw Google URL states the drawn size instead of the small default.
        assertEquals(
            "https://lh3.googleusercontent.com/abc=w512-h512",
            downsizedArtworkUrl("https://lh3.googleusercontent.com/abc", 500),
        )
    }

    @Test
    fun `spotify sizing never drops below the drawn slot`() {
        val url = "https://i.scdn.co/image/ab67616d00004851abcdef"
        assertNull(downsizedArtworkUrl(url, 144))
        assertEquals(
            "https://i.scdn.co/image/ab67616d00004851abcdef",
            url.artworkAt(192),
        )
    }

    @Test
    fun `sizing never upsizes, touches local models, or refetches the same`() {
        // A fallback that already stepped down stays down.
        assertNull(
            downsizedArtworkUrl("https://i.ytimg.com/vi/videoId1234/hqdefault.jpg", 450),
        )
        assertNull(
            downsizedArtworkUrl("https://lh3.googleusercontent.com/abc=w160-h160", 144),
        )
        assertNull(downsizedArtworkUrl("file:///covers/koiiro.jpg", 144))
        assertNull(downsizedArtworkUrl("content://media/external/audio/1/albumart", 144))
        assertNull(
            downsizedArtworkUrl("https://lh3.googleusercontent.com/abc=w1200-h1200", 1200),
        )
        assertEquals(360, statedArtworkPx("https://i.ytimg.com/vi/videoId1234/hqdefault.jpg"))
        assertEquals(320, statedArtworkPx("https://lh3.googleusercontent.com/abc=w320-h320"))
    }

    @Test
    fun `ambient jumps prefetch and visible jumps both`() = runBlocking {
        val gate = ArtworkGate(maxConcurrent = 1)
        val order = mutableListOf<String>()
        val releaseFirst = CompletableDeferred<Unit>()
        val first = async {
            gate.withPermit(ArtworkPriority.VISIBLE) {
                order += "first"
                releaseFirst.await()
            }
        }
        delay(50)
        val prefetch = async {
            gate.withPermit(ArtworkPriority.PREFETCH) { order += "prefetch" }
        }
        delay(50)
        val ambient = async {
            gate.withPermit(ArtworkPriority.AMBIENT) { order += "ambient" }
        }
        delay(50)
        val visible = async {
            gate.withPermit(ArtworkPriority.VISIBLE) { order += "visible" }
        }
        delay(50)
        releaseFirst.complete(Unit)
        withTimeout(5_000) {
            first.await(); visible.await(); ambient.await(); prefetch.await()
        }
        assertEquals(listOf("first", "visible", "ambient", "prefetch"), order)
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
