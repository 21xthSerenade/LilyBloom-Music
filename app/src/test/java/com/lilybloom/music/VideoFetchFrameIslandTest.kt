package com.lilybloom.music

import com.lilybloom.music.island.DynamicIslandController
import com.lilybloom.music.island.dynamicIslandShouldShow
import com.lilybloom.music.island.islandPlayerSuppressed
import com.lilybloom.music.playback.pendingSwapLanded
import com.lilybloom.music.playback.versionAlignmentBlocksSwap
import com.lilybloom.music.ui.player.WatchdogAction
import com.lilybloom.music.ui.player.VideoLiveness
import com.lilybloom.music.ui.player.classifyVideoLiveness
import com.lilybloom.music.ui.player.watchdogAction
import com.lilybloom.music.ui.player.FirstFrameGate
import com.lilybloom.music.ui.player.SingleFlight
import com.lilybloom.music.ui.player.fullPlayerCap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/** Behaviour of the landed-swap, first-frame, island, and fetch-join fixes. */
class VideoFetchFrameIslandTest {

    @Test
    fun `pending swap lands only on its target row`() {
        assertTrue(pendingSwapLanded("video", true, "video", true))
        assertFalse(pendingSwapLanded("video", true, "audio", true))
        // Same id, direction not landed yet: not landed.
        assertFalse(pendingSwapLanded("same", false, "same", true))
        assertTrue(pendingSwapLanded("same", false, "same", false))
        assertFalse(pendingSwapLanded("video", true, null, null))
        assertFalse(pendingSwapLanded(null, true, "video", true))
        assertFalse(pendingSwapLanded(null, null, null, null))
    }

    @Test
    fun `first frame confirms once per generation`() {
        val gate = FirstFrameGate()
        // Only the rendered-frame callback confirms.
        assertTrue(gate.tryConfirm(3, 3, "song", "song"))
        assertFalse(gate.tryConfirm(3, 3, "song", "song"))
        assertTrue(gate.isConfirmed(3))
        // The next load is a new generation and confirms again.
        assertTrue(gate.tryConfirm(4, 4, "next", "next"))
    }

    @Test
    fun `ready poll does not lock rendered gate`() {
        val gate = FirstFrameGate()
        // markFrameWhenReady records READY_TO_RENDER without tryConfirm.
        assertFalse(gate.isConfirmed(3))
        assertTrue(gate.tryConfirm(3, 3, "song", "song"))
        assertFalse(gate.tryConfirm(3, 3, "song", "song"))
    }

    @Test
    fun `stale or foreign first frame never confirms`() {
        val gate = FirstFrameGate()
        assertFalse(gate.tryConfirm(2, 3, "song", "song"))
        assertFalse(gate.tryConfirm(3, 3, "other", "song"))
        assertFalse(gate.tryConfirm(3, 3, null, "song"))
        // None of those spent the generation.
        assertTrue(gate.tryConfirm(3, 3, "song", "song"))
    }

    @Test
    fun `glass stage and landscape classic suppress, portrait does not`() {
        assertTrue(islandPlayerSuppressed(showGlassStage = true, playerLandscape = true))
        assertTrue(islandPlayerSuppressed(showGlassStage = true, playerLandscape = false))
        assertTrue(islandPlayerSuppressed(showGlassStage = false, playerLandscape = true))
        assertFalse(islandPlayerSuppressed(showGlassStage = false, playerLandscape = false))
    }

    @Test
    fun `suppression hides the island even when foreground raced false`() {
        fun show(foreground: Boolean, suppressed: Boolean) = dynamicIslandShouldShow(
            songPresent = true,
            stopped = false,
            idleEligible = false,
            idleHidden = false,
            shadeHidden = false,
            foreground = foreground,
            playerSuppressed = suppressed,
        )
        // Outside the app, portrait: the island shows as before.
        assertTrue(show(foreground = false, suppressed = false))
        // Glass/Classic with the foreground flag momentarily false: hidden.
        assertFalse(show(foreground = false, suppressed = true))
        assertFalse(show(foreground = true, suppressed = false))
    }

    @Test
    fun `suppression state sets and clears`() {
        try {
            DynamicIslandController.setPlayerSuppressed(true)
            assertTrue(DynamicIslandController.playerSuppressed.value)
            DynamicIslandController.setPlayerSuppressed(false)
            assertFalse(DynamicIslandController.playerSuppressed.value)
        } finally {
            DynamicIslandController.setPlayerSuppressed(false)
        }
    }

    @Test
    fun `automatic cap locks to 480 and held stays exact`() {
        // Every mode asks the same locked height; no upgrade path raises it.
        assertEquals(480, fullPlayerCap(null, null))
        assertEquals(1080, fullPlayerCap(1080, null))
        assertEquals(720, fullPlayerCap(720, null))
        assertEquals(480, fullPlayerCap(1080, 480))
        assertEquals(480, fullPlayerCap(null, 480))
        assertEquals(360, fullPlayerCap(null, 360))
        assertEquals(144, fullPlayerCap(1080, 144))
        // A ceiling above the ask never raises it.
        assertEquals(480, fullPlayerCap(null, 1080))
    }

    @Test
    fun `load joins the in-flight prefetch for the same video and cap`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val flight = SingleFlight<Pair<String, Int>, String>(scope)
        val fetches = AtomicInteger(0)
        val gate = CompletableDeferred<Unit>()
        val prefetch = flight.join("song" to 720) {
            fetches.incrementAndGet()
            gate.await()
            "hd-stream"
        }
        val load = flight.join("song" to 720) {
            fetches.incrementAndGet()
            "second-fetch"
        }
        assertSame(prefetch, load)
        gate.complete(Unit)
        assertEquals("hd-stream", load.await())
        assertEquals(1, fetches.get())
    }

    @Test
    fun `different cap or video fetches separately`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val flight = SingleFlight<Pair<String, Int>, String>(scope)
        val fetches = AtomicInteger(0)
        suspend fun fetch(key: Pair<String, Int>): String =
            flight.join(key) {
                fetches.incrementAndGet()
                delay(10)
                "${key.first}-${key.second}"
            }.await()
        val results = listOf(
            async { fetch("song" to 720) },
            async { fetch("song" to 144) },
            async { fetch("other" to 720) },
        ).map { it.await() }
        assertEquals(listOf("song-720", "song-144", "other-720"), results)
        assertEquals(3, fetches.get())
    }

    @Test
    fun `joined failure is shared and the next ask retries`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val flight = SingleFlight<Pair<String, Int>, String>(scope)
        val fetches = AtomicInteger(0)
        val failing = flight.join("song" to 720) {
            fetches.incrementAndGet()
            delay(10)
            throw IllegalStateException("no picture")
        }
        val joined = flight.join("song" to 720) {
            fetches.incrementAndGet()
            "unreached"
        }
        assertSame(failing, joined)
        try {
            joined.await()
            fail("joined fetch should fail")
        } catch (expected: IllegalStateException) {
            assertEquals("no picture", expected.message)
        }
        // Settled entries leave: the explicit retry fetches again.
        val retry = flight.join("song" to 720) {
            fetches.incrementAndGet()
            "recovered"
        }
        assertEquals("recovered", retry.await())
        assertEquals(2, fetches.get())
    }

    @Test
    fun `clear lets a fresh fetch start and the stale one cannot evict it`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val flight = SingleFlight<Pair<String, Int>, String>(scope)
        val fetches = AtomicInteger(0)
        val staleGate = CompletableDeferred<Unit>()
        val stale = flight.join("song" to 720) {
            fetches.incrementAndGet()
            staleGate.await()
            "stale"
        }
        flight.clear()
        val freshGate = CompletableDeferred<Unit>()
        val fresh = flight.join("song" to 720) {
            fetches.incrementAndGet()
            freshGate.await()
            "fresh"
        }
        // The stale fetch settles first; joining still finds the fresh one.
        staleGate.complete(Unit)
        assertEquals("stale", stale.await())
        delay(50)
        val joined = flight.join("song" to 720) {
            fetches.incrementAndGet()
            "third"
        }
        assertSame(fresh, joined)
        freshGate.complete(Unit)
        assertEquals("fresh", joined.await())
        assertEquals(2, fetches.get())
    }

    @Test
    fun `watchdog waits while buffering progresses, then steps down cached`() {
        assertEquals(
            WatchdogAction.Wait,
            watchdogAction(deferred = false, bufferingProgressing = true, extensionsUsed = 0, retries = 0, hasNextCap = true, nextCapCached = false, ladderSize = 2),
        )
        // Extensions are bounded even if progress continues.
        assertEquals(
            WatchdogAction.StepDownCached,
            watchdogAction(deferred = false, bufferingProgressing = true, extensionsUsed = 1, retries = 0, hasNextCap = true, nextCapCached = true, ladderSize = 2),
        )
        assertEquals(
            WatchdogAction.StepDownResolve,
            watchdogAction(deferred = false, bufferingProgressing = false, extensionsUsed = 0, retries = 0, hasNextCap = true, nextCapCached = false, ladderSize = 2),
        )
        assertEquals(
            WatchdogAction.RetryFresh,
            watchdogAction(deferred = false, bufferingProgressing = false, extensionsUsed = 0, retries = 0, hasNextCap = false, nextCapCached = false, ladderSize = 2),
        )
        assertEquals(
            WatchdogAction.GiveUp,
            watchdogAction(deferred = false, bufferingProgressing = false, extensionsUsed = 0, retries = 5, hasNextCap = false, nextCapCached = false, ladderSize = 5),
        )
    }

    @Test
    fun `watchdog defers during pause or musical hold without recovery`() {
        assertEquals(
            WatchdogAction.Defer,
            watchdogAction(
                deferred = true,
                bufferingProgressing = false,
                extensionsUsed = 3,
                retries = 2,
                hasNextCap = false,
                nextCapCached = false,
                ladderSize = 2,
            ),
        )
        assertEquals(
            VideoLiveness.PausedOrHold,
            classifyVideoLiveness(3, false, 0L, true, false, true, 0L, false),
        )
        assertEquals(
            VideoLiveness.PausedOrHold,
            classifyVideoLiveness(3, true, 500L, true, false, true, 0L, false),
        )
    }

    @Test
    fun `video liveness separates surface decoder and presentation stalls`() {
        assertEquals(
            VideoLiveness.SurfaceUnavailable,
            classifyVideoLiveness(3, true, 0L, false, false, true, 2_000L, false),
        )
        assertEquals(
            VideoLiveness.BufferingProgress,
            classifyVideoLiveness(2, true, 0L, true, true, false, 0L, false),
        )
        assertEquals(
            VideoLiveness.BufferingStalled,
            classifyVideoLiveness(2, true, 0L, true, false, false, 0L, false),
        )
        assertEquals(
            VideoLiveness.ReadyNoDecoder,
            classifyVideoLiveness(3, true, 0L, true, false, false, 0L, false),
        )
        assertEquals(
            VideoLiveness.PositionAdvancingNoPresentation,
            classifyVideoLiveness(3, true, 0L, true, false, true, 2_000L, false),
        )
        assertEquals(
            VideoLiveness.DecoderNoFrame,
            classifyVideoLiveness(3, true, 0L, true, false, true, 0L, false),
        )
    }

    @Test
    fun `first video swap does not wait on unmeasured alignment`() {
        assertFalse(versionAlignmentBlocksSwap(
            toVideo = true, smartAlignment = true,
            hasOfficialMap = false, hasCachedOffset = false,
        ))
        // Measured or mapped alignment still applies exactly.
        assertTrue(versionAlignmentBlocksSwap(
            toVideo = true, smartAlignment = true,
            hasOfficialMap = false, hasCachedOffset = true,
        ))
        assertFalse(versionAlignmentBlocksSwap(
            toVideo = true, smartAlignment = true,
            hasOfficialMap = true, hasCachedOffset = false,
        ))
        // Audio keeps the measured-or-wait behaviour.
        assertTrue(versionAlignmentBlocksSwap(
            toVideo = false, smartAlignment = true,
            hasOfficialMap = false, hasCachedOffset = false,
        ))
        assertFalse(versionAlignmentBlocksSwap(
            toVideo = false, smartAlignment = false,
            hasOfficialMap = false, hasCachedOffset = false,
        ))
    }
}
