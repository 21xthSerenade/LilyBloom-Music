package com.lilybloom.music

import com.lilybloom.music.ui.player.VideoLifecyclePolicy
import com.lilybloom.music.ui.player.VideoLifecyclePolicy.EndedRevive
import com.lilybloom.music.ui.player.VideoLifecyclePolicy.Phase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Video lifecycle policy regressions from the video audit. */
class AuditVideoLifecycleTest {

    private fun canPrepare(
        generation: Int = 3,
        current: Int = 3,
        surfaces: Int = 1,
        alive: Boolean = true,
        controller: Boolean = true,
        wanted: String? = "v1",
    ) = VideoLifecyclePolicy.canPrepare(generation, current, surfaces, alive, controller, wanted, "v1")

    @Test
    fun `prepare requires current generation surface session and wanted track`() {
        assertTrue(canPrepare())
        assertFalse(canPrepare(generation = 2))
        assertFalse(canPrepare(surfaces = 0))
        assertFalse(canPrepare(alive = false))
        assertFalse(canPrepare(controller = false))
        assertFalse(canPrepare(wanted = "other"))
        assertFalse(canPrepare(wanted = null))
    }

    @Test
    fun `any positive aspect is accepted`() {
        assertTrue(VideoLifecyclePolicy.acceptsAspect(16f / 9f))
        assertTrue(VideoLifecyclePolicy.acceptsAspect(1f))
        assertTrue(VideoLifecyclePolicy.acceptsAspect(9f / 16f))
        assertFalse(VideoLifecyclePolicy.acceptsAspect(0f))
        assertFalse(VideoLifecyclePolicy.acceptsAspect(-1f))
        assertFalse(VideoLifecyclePolicy.acceptsAspect(Float.NaN))
    }

    @Test
    fun `watchdogs are split by phase`() {
        assertTrue(VideoLifecyclePolicy.resolveWatchdogArmed(Phase.Resolving))
        assertFalse(VideoLifecyclePolicy.resolveWatchdogArmed(Phase.Prepared))
        assertFalse(VideoLifecyclePolicy.firstFrameWatchdogArmed(Phase.Resolving, 1))
        assertTrue(VideoLifecyclePolicy.firstFrameWatchdogArmed(Phase.Prepared, 1))
        assertFalse(VideoLifecyclePolicy.firstFrameWatchdogArmed(Phase.Prepared, 0))
        assertFalse(VideoLifecyclePolicy.firstFrameWatchdogArmed(Phase.Shown, 1))
        assertTrue(
            VideoLifecyclePolicy.RESOLVE_TIMEOUT_MS >
                VideoLifecyclePolicy.FIRST_FRAME_TIMEOUT_MS,
        )
        assertEquals(15_000L, VideoLifecyclePolicy.PLAY_BUDGET_MS)
        assertEquals(7_000L, VideoLifecyclePolicy.RESOLVE_TIMEOUT_MS)
        assertEquals(5_000L, VideoLifecyclePolicy.FIRST_FRAME_TIMEOUT_MS)
    }

    @Test
    fun `one play budget bounds every retry`() {
        val deadline = 20_000L
        assertEquals(15_000L, VideoLifecyclePolicy.remainingBudgetMs(deadline, 5_000L))
        assertEquals(7_000L, VideoLifecyclePolicy.attemptTimeoutMs(deadline, 5_000L, 7_000L))
        assertEquals(2_000L, VideoLifecyclePolicy.attemptTimeoutMs(deadline, 18_000L, 7_000L))
        assertEquals(0L, VideoLifecyclePolicy.attemptTimeoutMs(deadline, 21_000L, 7_000L))
    }

    @Test
    fun `hd recovery retries hd before one step down`() {
        assertEquals(720, VideoLifecyclePolicy.recoveryCap(720, 0))
        assertEquals(480, VideoLifecyclePolicy.recoveryCap(720, 1))
        assertNull(VideoLifecyclePolicy.recoveryCap(720, 2))
        assertEquals(480, VideoLifecyclePolicy.recoveryCap(480, 0))
        assertNull(VideoLifecyclePolicy.recoveryCap(480, 1))
    }

    @Test
    fun `stream height and quality label wait for proof`() {
        assertTrue(VideoLifecyclePolicy.streamFitsCap(720, 720))
        assertFalse(VideoLifecyclePolicy.streamFitsCap(1080, 720))
        assertFalse(VideoLifecyclePolicy.streamFitsCap(0, 720))
        assertNull(VideoLifecyclePolicy.shownQualityHeight(false, 720))
        assertEquals(720, VideoLifecyclePolicy.shownQualityHeight(true, 720))
    }

    @Test
    fun `ended revive is bounded and surface gated`() {
        assertEquals(
            EndedRevive.Revive,
            VideoLifecyclePolicy.endedRevive(30_000, 180_000, 1, 0, 0, 10_000),
        )
        assertEquals(
            EndedRevive.NoSurface,
            VideoLifecyclePolicy.endedRevive(30_000, 180_000, 0, 0, 0, 10_000),
        )
        assertEquals(
            EndedRevive.PastEnd,
            VideoLifecyclePolicy.endedRevive(179_900, 180_000, 1, 0, 0, 10_000),
        )
        assertEquals(
            EndedRevive.CoolingDown,
            VideoLifecyclePolicy.endedRevive(30_000, 180_000, 1, 1, 9_500, 10_000),
        )
        assertEquals(
            EndedRevive.Exhausted,
            VideoLifecyclePolicy.endedRevive(30_000, 180_000, 1, 2, 0, 10_000),
        )
        // Unknown duration may revive, but the attempt cap stops any loop.
        assertEquals(
            EndedRevive.Revive,
            VideoLifecyclePolicy.endedRevive(30_000, -9_223_372_036_854_775_807L, 1, 0, 0, 10_000),
        )
        assertEquals(
            EndedRevive.Exhausted,
            VideoLifecyclePolicy.endedRevive(30_000, 0, 1, 2, 0, 10_000),
        )
    }

    @Test
    fun `ended revive target is clamped inside the video`() {
        assertEquals(30_000L, VideoLifecyclePolicy.endedReviveTargetMs(30_000, 180_000))
        assertEquals(179_750L, VideoLifecyclePolicy.endedReviveTargetMs(200_000, 180_000))
        assertEquals(0L, VideoLifecyclePolicy.endedReviveTargetMs(-5, 180_000))
        assertEquals(30_000L, VideoLifecyclePolicy.endedReviveTargetMs(30_000, 0))
    }

    @Test
    fun `cap change debounces upgrade and delays downgrade`() {
        assertEquals(250L, VideoLifecyclePolicy.capChangeDelayMs(144, 720, 0, 1_000))
        assertEquals(1_500L, VideoLifecyclePolicy.capChangeDelayMs(720, 144, 0, 1_000))
        assertNull(VideoLifecyclePolicy.capChangeDelayMs(720, 720, 0, 1_000))
        assertNull(VideoLifecyclePolicy.capChangeDelayMs(0, 720, 0, 1_000))
        // A failed replacement suppresses immediate re-resolve of that cap.
        assertNull(VideoLifecyclePolicy.capChangeDelayMs(144, 720, 61_000, 1_000))
        assertEquals(250L, VideoLifecyclePolicy.capChangeDelayMs(144, 720, 61_000, 61_000))
        assertNull(
            VideoLifecyclePolicy.capChangeDelayMs(720, 480, 0, 1_000, Phase.Resolving),
        )
        assertNull(
            VideoLifecyclePolicy.capChangeDelayMs(480, 720, 0, 1_000, Phase.Prepared),
        )
    }

    @Test
    fun `shown stream is kept while its replacement resolves`() {
        assertTrue(VideoLifecyclePolicy.keepCurrentWhileResolving(true, true, true))
        assertFalse(VideoLifecyclePolicy.keepCurrentWhileResolving(false, true, true))
        assertFalse(VideoLifecyclePolicy.keepCurrentWhileResolving(true, false, true))
        assertFalse(VideoLifecyclePolicy.keepCurrentWhileResolving(true, true, false))
    }

    @Test
    fun `buffer byte cap grows with height and stays explicit`() {
        assertEquals(2 * 1024 * 1024, VideoLifecyclePolicy.targetBufferBytes(144))
        assertEquals(8 * 1024 * 1024, VideoLifecyclePolicy.targetBufferBytes(480))
        assertEquals(16 * 1024 * 1024, VideoLifecyclePolicy.targetBufferBytes(720))
        assertEquals(24 * 1024 * 1024, VideoLifecyclePolicy.targetBufferBytes(1080))
    }

    @Test
    fun `video cache quota is a quarter of the pool capped at 128 MiB`() {
        val mib = 1024L * 1024
        assertEquals(128 * mib, VideoLifecyclePolicy.videoCacheQuotaBytes(512 * mib))
        assertEquals(128 * mib, VideoLifecyclePolicy.videoCacheQuotaBytes(2_048 * mib))
        assertEquals(64 * mib, VideoLifecyclePolicy.videoCacheQuotaBytes(256 * mib))
        assertEquals(0L, VideoLifecyclePolicy.videoCacheQuotaBytes(0))
    }

    @Test
    fun `cache evictions drop oldest first until quota fits`() {
        val entries = listOf(
            Triple("new", 40L, 300L),
            Triple("old", 40L, 100L),
            Triple("mid", 40L, 200L),
        )
        assertEquals(listOf("old"), VideoLifecyclePolicy.cacheEvictions(entries, 80))
        assertEquals(listOf("old", "mid"), VideoLifecyclePolicy.cacheEvictions(entries, 40))
        assertEquals(emptyList<String>(), VideoLifecyclePolicy.cacheEvictions(entries, 120))
        assertEquals(
            listOf("old", "mid", "new"),
            VideoLifecyclePolicy.cacheEvictions(entries, 0),
        )
    }

    @Test
    fun `remembered collections have explicit bounds`() {
        assertEquals(24, VideoLifecyclePolicy.MAX_CACHED_STREAMS)
        assertEquals(64, VideoLifecyclePolicy.MAX_REMEMBERED_VIDEOS)
        assertEquals(2, VideoLifecyclePolicy.MAX_ENDED_REVIVES)
    }
}
