package com.lilybloom.music

import com.lilybloom.music.island.DynamicIslandController
import com.lilybloom.music.island.dynamicIslandShouldShow
import com.lilybloom.music.island.islandPlayerSuppressed
import com.lilybloom.music.playback.pendingSwapLanded
import com.lilybloom.music.playback.versionAlignmentBlocksSwap
import com.lilybloom.music.ui.player.WatchdogAction
import com.lilybloom.music.ui.player.WatchdogRenderState
import com.lilybloom.music.ui.player.shouldRecoverStalledFrame
import com.lilybloom.music.ui.player.watchdogAction
import com.lilybloom.music.ui.player.watchdogReadiness
import com.lilybloom.music.ui.player.watchdogRenderState
import com.lilybloom.music.ui.player.VideoReadiness
import com.lilybloom.music.ui.player.FirstFrameGate
import com.lilybloom.music.ui.player.FrameEpochToken
import com.lilybloom.music.ui.player.TextureFrameAdapter
import com.lilybloom.music.ui.player.TextureFrameEpoch
import com.lilybloom.music.ui.player.frameMediaId
import com.lilybloom.music.ui.player.parseFrameMediaId
import com.lilybloom.music.ui.player.SingleFlight
import com.lilybloom.music.data.settings.VideoQualityMode
import com.lilybloom.music.ui.player.videoPreparationCap
import com.lilybloom.music.ui.player.videoModeCeiling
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
    fun `first frame confirms once per generation and surface attachment`() {
        val gate = FirstFrameGate()
        // Only the rendered-frame callback for the bound attachment confirms.
        assertTrue(gate.tryConfirm(3, 3, "song", "song", 10L, 10L))
        assertFalse(gate.tryConfirm(3, 3, "song", "song", 10L, 10L))
        assertTrue(gate.isConfirmed(3, 10L))
        assertTrue(gate.isGenerationConfirmed(3))
        // The next load is a new generation and confirms again.
        assertTrue(gate.tryConfirm(4, 4, "next", "next", 10L, 10L))
    }

    @Test
    fun `new surface waits for its own first frame in the same generation`() {
        val gate = FirstFrameGate()
        // Surface A renders in generation 3, then is replaced by B.
        assertTrue(gate.tryConfirm(3, 3, "song", "song", 10L, 10L))
        // A's confirmation and repainting B prove nothing about B.
        assertFalse(gate.isConfirmed(3, 11L))
        // A stale callback carrying A's token cannot confirm B.
        assertFalse(gate.tryConfirm(3, 3, "song", "song", 10L, 11L))
        assertFalse(gate.isConfirmed(3, 11L))
        // B confirms only on its own callback, exactly once.
        assertTrue(gate.tryConfirm(3, 3, "song", "song", 11L, 11L))
        assertTrue(gate.isConfirmed(3, 11L))
        assertFalse(gate.tryConfirm(3, 3, "song", "song", 11L, 11L))
        // Re-attaching even the same view mints a new token that waits again.
        assertFalse(gate.isConfirmed(3, 12L))
        assertTrue(gate.tryConfirm(3, 3, "song", "song", 12L, 12L))
    }

    @Test
    fun `ready poll does not lock rendered gate`() {
        val gate = FirstFrameGate()
        // markFrameWhenReady records READY_TO_RENDER without tryConfirm.
        assertFalse(gate.isConfirmed(3, 10L))
        assertTrue(gate.tryConfirm(3, 3, "song", "song", 10L, 10L))
        assertFalse(gate.tryConfirm(3, 3, "song", "song", 10L, 10L))
    }

    @Test
    fun `stale or foreign first frame never confirms`() {
        val gate = FirstFrameGate()
        assertFalse(gate.tryConfirm(2, 3, "song", "song", 10L, 10L))
        assertFalse(gate.tryConfirm(3, 3, "other", "song", 10L, 10L))
        assertFalse(gate.tryConfirm(3, 3, null, "song", 10L, 10L))
        assertFalse(gate.tryConfirm(3, 3, "song", "song", 10L, null))
        // None of those spent the generation or the attachment.
        assertTrue(gate.tryConfirm(3, 3, "song", "song", 10L, 10L))
    }

    @Test
    fun `late texture event from surface A cannot confirm surface B`() {
        val gate = FirstFrameGate()
        val textureA = Any()
        val textureB = Any()
        // A renders, then B takes over before A's late event is read.
        assertTrue(
            gate.tryConfirmTextureUpdate(
                3, 3, "song", "song", 10L, 10L,
                eventTexture = textureA,
                boundTexture = textureA,
                currentTexture = textureA,
            ),
        )
        assertFalse(gate.isConfirmed(3, 11L, textureB))
        assertFalse(
            gate.tryConfirmTextureUpdate(
                3, 3, "song", "song", 10L, 11L,
                eventTexture = textureA,
                boundTexture = textureB,
                currentTexture = textureB,
            ),
        )
        assertFalse(gate.isConfirmed(3, 11L, textureB))
        // B confirms only on B's own texture update.
        assertTrue(
            gate.tryConfirmTextureUpdate(
                3, 3, "song", "song", 11L, 11L,
                eventTexture = textureB,
                boundTexture = textureB,
                currentTexture = textureB,
            ),
        )
        assertTrue(gate.isConfirmed(3, 11L, textureB))
        // Same view re-claimed: new attachment waits again.
        assertFalse(gate.isConfirmed(3, 12L, textureB))
        assertTrue(
            gate.tryConfirmTextureUpdate(
                3, 3, "song", "song", 12L, 12L,
                eventTexture = textureB,
                boundTexture = textureB,
                currentTexture = textureB,
            ),
        )
        // A replacement texture on that attachment is unconfirmed.
        val replacement = Any()
        assertFalse(gate.isConfirmed(3, 12L, replacement))
        // An old-generation event cannot confirm the new generation.
        assertFalse(
            gate.tryConfirmTextureUpdate(
                3, 4, "next", "next", 12L, 12L,
                eventTexture = replacement,
                boundTexture = replacement,
                currentTexture = replacement,
            ),
        )
        assertTrue(
            gate.tryConfirmTextureUpdate(
                4, 4, "next", "next", 12L, 12L,
                eventTexture = replacement,
                boundTexture = replacement,
                currentTexture = replacement,
            ),
        )
    }

    private fun epochToken(
        videoId: String = "song",
        generation: Int = 3,
        attachmentId: Long = 10L,
        texture: Any? = null,
        output: Any? = null,
    ) = FrameEpochToken(videoId, generation, attachmentId, texture, output)

    /** Drives the production adapter with a manually drained barrier. */
    private class AdapterHarness(var currentTexture: Any?) {
        val barriers = ArrayDeque<Runnable>()
        val redraws = ArrayDeque<Runnable>()
        val confirmed = mutableListOf<FrameEpochToken>()
        val redrawRequested = mutableListOf<FrameEpochToken>()
        val adapter = TextureFrameAdapter(
            postBarrier = { barriers += it },
            currentTexture = { currentTexture },
            confirm = { confirmed += it },
            scheduleRedraw = { redraws += it },
            requestRedraw = { redrawRequested += it },
        )

        fun drainBarriers() {
            while (barriers.isNotEmpty()) barriers.removeFirst().run()
        }

        fun drainRedraws() {
            while (redraws.isNotEmpty()) redraws.removeFirst().run()
        }
    }

    @Test
    fun `frame media id round trips load identity`() {
        assertEquals("song" to 7, parseFrameMediaId(frameMediaId("song", 7)))
        assertEquals(null, parseFrameMediaId("song"))
        assertEquals(null, parseFrameMediaId(null))
        assertEquals(null, parseFrameMediaId("lilybloom-video-frame:x:song"))
    }

    @Test
    fun `queued old texture update cannot open new epoch`() {
        val texture = Any()
        val output = Any()
        val harness = AdapterHarness(texture)
        // Load B epoch on the same view, texture, and attachment.
        harness.adapter.beginEpoch(epochToken("next", 4, texture = texture, output = output))
        // Queued update from load A, before and after analytics B
        // but before the barrier: never paired, never confirms.
        harness.adapter.onTextureUpdated(texture)
        harness.adapter.onMedia3FirstFrame("next", 4, output)
        harness.adapter.onTextureUpdated(texture)
        assertTrue(harness.confirmed.isEmpty())
        // Only an update consumed after the barrier confirms B.
        harness.drainBarriers()
        harness.adapter.onTextureUpdated(texture)
        assertEquals(1, harness.confirmed.size)
        assertEquals(4, harness.confirmed.single().loadGeneration)
    }

    @Test
    fun `single frame then buffering requests redraw into armed epoch`() {
        val texture = Any()
        val output = Any()
        val harness = AdapterHarness(texture)
        harness.adapter.beginEpoch(epochToken(texture = texture, output = output))
        harness.adapter.onTextureUpdated(texture)
        harness.adapter.onMedia3FirstFrame("song", 3, output)
        harness.drainBarriers()
        assertTrue(harness.confirmed.isEmpty())
        harness.drainRedraws()
        assertEquals(1, harness.redrawRequested.size)
        harness.adapter.onTextureUpdated(texture)
        assertEquals(1, harness.confirmed.size)
        // A redraw scheduled for a superseded epoch requests nothing.
        harness.adapter.beginEpoch(epochToken(generation = 4, texture = texture, output = output))
        harness.adapter.onMedia3FirstFrame("song", 4, output)
        harness.drainBarriers()
        harness.adapter.invalidateEpoch()
        harness.drainRedraws()
        assertEquals(1, harness.redrawRequested.size)
    }

    @Test
    fun `stalled shown frame recovers only while audio plays`() {
        assertFalse(shouldRecoverStalledFrame(true, true, 12_000L, true, false, 0))
        assertTrue(shouldRecoverStalledFrame(true, true, 13_000L, false, true, 1))
        assertFalse(shouldRecoverStalledFrame(true, false, 13_000L, true, true, 0))
        assertFalse(shouldRecoverStalledFrame(true, true, 5_999L, true, true, 0))
        assertFalse(shouldRecoverStalledFrame(true, true, 13_000L, false, false, 0))
        assertFalse(shouldRecoverStalledFrame(true, true, 13_000L, false, true, 2))
    }

    @Test
    fun `texture update before analytics is not paired retroactively`() {
        val texture = Any()
        val output = Any()
        val harness = AdapterHarness(texture)
        harness.adapter.beginEpoch(epochToken(texture = texture, output = output))
        harness.adapter.onTextureUpdated(texture)
        harness.adapter.onMedia3FirstFrame("song", 3, output)
        harness.drainBarriers()
        assertTrue(harness.confirmed.isEmpty())
        harness.adapter.onTextureUpdated(texture)
        assertEquals(1, harness.confirmed.size)
    }

    @Test
    fun `analytics for another output or load never arms epoch`() {
        val texture = Any()
        val output = Any()
        val harness = AdapterHarness(texture)
        harness.adapter.beginEpoch(epochToken("next", 4, texture = texture, output = output))
        // Late analytics A, and analytics B rendered elsewhere.
        harness.adapter.onMedia3FirstFrame("song", 3, output)
        harness.adapter.onMedia3FirstFrame("next", 4, Any())
        harness.drainBarriers()
        harness.adapter.onTextureUpdated(texture)
        assertTrue(harness.confirmed.isEmpty())
        harness.adapter.onMedia3FirstFrame("next", 4, output)
        harness.drainBarriers()
        harness.adapter.onTextureUpdated(texture)
        assertEquals(1, harness.confirmed.size)
    }

    @Test
    fun `reclaim replacement and recovery epochs wait for own proof`() {
        val textureA = Any()
        val textureB = Any()
        val outputA = Any()
        val outputB = Any()
        val harness = AdapterHarness(textureA)
        harness.adapter.beginEpoch(epochToken(attachmentId = 10L, texture = textureA, output = outputA))
        harness.adapter.onMedia3FirstFrame("song", 3, outputA)
        harness.drainBarriers()
        harness.adapter.onTextureUpdated(textureA)
        assertEquals(1, harness.confirmed.size)
        // Re-claim: same load and texture, new attachment and output.
        harness.adapter.beginEpoch(epochToken(attachmentId = 11L, texture = textureA, output = outputB))
        harness.adapter.onMedia3FirstFrame("song", 3, outputA)
        harness.drainBarriers()
        harness.adapter.onTextureUpdated(textureA)
        assertEquals(1, harness.confirmed.size)
        // Replacement texture: old texture and output prove nothing.
        harness.currentTexture = textureB
        harness.adapter.beginEpoch(epochToken(attachmentId = 11L, texture = textureB, output = outputB))
        harness.adapter.onMedia3FirstFrame("song", 3, outputB)
        harness.drainBarriers()
        harness.adapter.onTextureUpdated(textureA)
        assertEquals(1, harness.confirmed.size)
        harness.adapter.onTextureUpdated(textureB)
        assertEquals(2, harness.confirmed.size)
        // Recovery: same video, attachment, texture; new generation.
        harness.adapter.beginEpoch(epochToken(generation = 4, attachmentId = 11L, texture = textureB, output = outputB))
        harness.adapter.onMedia3FirstFrame("song", 3, outputB)
        harness.drainBarriers()
        harness.adapter.onTextureUpdated(textureB)
        assertEquals(2, harness.confirmed.size)
        harness.adapter.onMedia3FirstFrame("song", 4, outputB)
        harness.drainBarriers()
        harness.adapter.onTextureUpdated(textureB)
        assertEquals(3, harness.confirmed.size)
    }

    @Test
    fun `invalidate and duplicate callbacks confirm at most once`() {
        val texture = Any()
        val output = Any()
        val harness = AdapterHarness(texture)
        harness.adapter.beginEpoch(epochToken(texture = texture, output = output))
        harness.adapter.onMedia3FirstFrame("song", 3, output)
        // Unload before the barrier: barrier and update are no-ops.
        harness.adapter.invalidateEpoch()
        harness.drainBarriers()
        harness.adapter.onTextureUpdated(texture)
        assertTrue(harness.confirmed.isEmpty())
        // Duplicate analytics, barriers, and updates: one confirm.
        harness.adapter.beginEpoch(epochToken(texture = texture, output = output))
        harness.adapter.onMedia3FirstFrame("song", 3, output)
        harness.adapter.onMedia3FirstFrame("song", 3, output)
        harness.drainBarriers()
        harness.adapter.onTextureUpdated(texture)
        harness.adapter.onTextureUpdated(texture)
        harness.adapter.onMedia3FirstFrame("song", 3, output)
        harness.drainBarriers()
        harness.adapter.onTextureUpdated(texture)
        assertEquals(1, harness.confirmed.size)
    }

    @Test
    fun `epoch state machine is fail closed without barrier`() {
        val texture = Any()
        val output = Any()
        val epoch = TextureFrameEpoch(epochToken(texture = texture, output = output))
        assertFalse(epoch.onTextureUpdated(texture))
        assertFalse(epoch.onMedia3FirstFrame("song", 3, Any()))
        assertTrue(epoch.onMedia3FirstFrame("song", 3, output))
        assertFalse(epoch.onTextureUpdated(texture))
        epoch.openBarrier()
        assertTrue(epoch.onTextureUpdated(texture))
        assertFalse(epoch.onTextureUpdated(texture))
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
    fun `preparation height stays locked in every mode`() {
        assertEquals(480, videoPreparationCap(VideoQualityMode.OFF, null, null, null))
        assertEquals(480, videoPreparationCap(VideoQualityMode.DATA_SAVER, null, null, null))
        assertEquals(480, videoPreparationCap(VideoQualityMode.MEDIUM, null, null, null))
        assertEquals(480, videoPreparationCap(VideoQualityMode.HIGH, null, null, null))
        assertEquals(480, videoModeCeiling(VideoQualityMode.HIGH))
    }

    @Test
    fun `load joins in-flight preparation for the same video and cap`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val flight = SingleFlight<Pair<String, Int>, String>(scope)
        val fetches = AtomicInteger(0)
        val gate = CompletableDeferred<Unit>()
        val preparation = flight.join("song" to 720) {
            fetches.incrementAndGet()
            gate.await()
            "hd-stream"
        }
        val load = flight.join("song" to 720) {
            fetches.incrementAndGet()
            "second-fetch"
        }
        assertSame(preparation, load)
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
            watchdogAction(true, 0, 0, hasNextCap = true, nextCapCached = false, ladderSize = 2),
        )
        // Progress earns bounded waits, then the ladder steps down.
        assertEquals(
            WatchdogAction.StepDownCached,
            watchdogAction(true, 3, 0, hasNextCap = true, nextCapCached = true, ladderSize = 2),
        )
        assertEquals(
            WatchdogAction.StepDownResolve,
            watchdogAction(false, 0, 0, hasNextCap = true, nextCapCached = false, ladderSize = 2),
        )
        assertEquals(
            WatchdogAction.RetryFresh,
            watchdogAction(false, 0, 0, hasNextCap = false, nextCapCached = false, ladderSize = 2),
        )
        assertEquals(
            WatchdogAction.GiveUp,
            watchdogAction(false, 0, 1, hasNextCap = false, nextCapCached = false, ladderSize = 2),
        )
    }

    @Test
    fun `buffer growth extends decoder-only watchdog but not ready watchdog`() {
        // Decoder initialized, render deadline still running: wait for
        // the frame, not for more buffer.
        assertEquals(
            WatchdogAction.WaitForRenderFrame,
            watchdogAction(
                true, 0, 0, hasNextCap = true, nextCapCached = true, ladderSize = 2,
                decoderInitialized = true, renderTimeoutExpired = false,
            ),
        )
        // Decoder-only deadline expired: progressing buffer earns a
        // bounded extension while the seek range is still arriving.
        assertEquals(
            WatchdogAction.Wait,
            watchdogAction(
                true, 0, 0, hasNextCap = true, nextCapCached = true, ladderSize = 2,
                decoderInitialized = true, renderTimeoutExpired = true,
            ),
        )
        assertEquals(
            WatchdogAction.StepDownResolve,
            watchdogAction(
                true, 0, 0, hasNextCap = true, nextCapCached = false, ladderSize = 2,
                readyToRender = true, renderTimeoutExpired = true,
            ),
        )
        // Ready but inside the render deadline waits for the frame only.
        assertEquals(
            WatchdogAction.WaitForRenderFrame,
            watchdogAction(
                false, 0, 0, hasNextCap = false, nextCapCached = false, ladderSize = 2,
                readyToRender = true, renderTimeoutExpired = false,
            ),
        )
        assertEquals(
            WatchdogAction.RetryFresh,
            watchdogAction(
                true, 0, 0, hasNextCap = false, nextCapCached = false, ladderSize = 2,
                decoderInitialized = true, readyToRender = true,
                renderTimeoutExpired = true,
            ),
        )
    }

    @Test
    fun `watchdog states separate buffer decoder ready and frame`() {
        assertEquals(
            WatchdogRenderState.BUFFERING,
            watchdogRenderState(false, false, false, false),
        )
        assertEquals(
            WatchdogRenderState.BUFFER_PROGRESSING,
            watchdogRenderState(true, false, false, false),
        )
        assertEquals(
            WatchdogRenderState.DECODER_INITIALIZED,
            watchdogRenderState(true, true, false, false),
        )
        assertEquals(
            WatchdogRenderState.READY_TO_RENDER,
            watchdogRenderState(true, true, true, false),
        )
        assertEquals(
            WatchdogRenderState.FIRST_FRAME_RENDERED,
            watchdogRenderState(true, true, true, true),
        )
        assertEquals(
            VideoReadiness.BUFFER_PROGRESSING,
            watchdogReadiness(WatchdogRenderState.BUFFER_PROGRESSING),
        )
        assertEquals(
            VideoReadiness.DECODER_INITIALIZED,
            watchdogReadiness(WatchdogRenderState.DECODER_INITIALIZED),
        )
        assertEquals(
            VideoReadiness.READY_TO_RENDER,
            watchdogReadiness(WatchdogRenderState.READY_TO_RENDER),
        )
        assertEquals(
            VideoReadiness.FIRST_FRAME_RENDERED,
            watchdogReadiness(WatchdogRenderState.FIRST_FRAME_RENDERED),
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
