package com.lilybloom.music

import com.lilybloom.music.ui.player.VideoLifecyclePolicy
import com.lilybloom.music.ui.player.VideoLifecyclePolicy.EndedRevive
import com.lilybloom.music.ui.player.VideoLifecyclePolicy.Phase
import com.lilybloom.music.ui.player.VideoSeekGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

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
    fun `sync seek never fights a fresh user seek`() {
        val gate = VideoSeekGate()
        gate.onUserSeek(10_000)
        assertFalse(gate.canSyncSeek(10_300, playing = true, driftMs = 2_000))
        assertFalse(gate.canSyncSeek(10_300, playing = false, driftMs = 500))
        // Gross drift still corrects at once; small drift waits out the guard.
        assertTrue(gate.canSyncSeek(10_300, playing = true, driftMs = 9_000))
        assertTrue(gate.canSyncSeek(10_701, playing = false, driftMs = 500))
    }

    @Test
    fun `cache restore seek is guarded and yields no seek lead sample`() {
        val gate = VideoSeekGate()
        gate.onCacheRestore(10_000)
        assertFalse(gate.canSyncSeek(10_300, playing = true, driftMs = 2_000))
        assertTrue(gate.canSyncSeek(10_701, playing = true, driftMs = 2_000))
        assertNull(gate.syncSeekSampleMs(11_000))
    }

    @Test
    fun `sync cooldown differs paused versus playing`() {
        val gate = VideoSeekGate()
        gate.onSyncSeek(10_000)
        assertFalse(gate.canSyncSeek(10_500, playing = false, driftMs = 500))
        assertTrue(gate.canSyncSeek(10_701, playing = false, driftMs = 500))
        assertFalse(gate.canSyncSeek(13_000, playing = true, driftMs = 2_000))
        assertTrue(gate.canSyncSeek(14_001, playing = true, driftMs = 2_000))
    }

    @Test
    fun `seek lead sample comes only from a sync seek`() {
        val gate = VideoSeekGate()
        assertNull(gate.syncSeekSampleMs(10_000))
        gate.onSyncSeek(10_000)
        assertEquals(600L, gate.syncSeekSampleMs(10_600))
        assertNull(gate.syncSeekSampleMs(10_700))
        gate.onSyncSeek(20_000)
        gate.onUserSeek(20_100)
        assertNull(gate.syncSeekSampleMs(20_600))
        gate.onSyncSeek(30_000)
        assertNull(gate.syncSeekSampleMs(39_000))
    }

    @Test
    fun `remembered collections have explicit bounds`() {
        assertEquals(24, VideoLifecyclePolicy.MAX_CACHED_STREAMS)
        assertEquals(64, VideoLifecyclePolicy.MAX_REMEMBERED_VIDEOS)
        assertEquals(2, VideoLifecyclePolicy.MAX_ENDED_REVIVES)
    }
}

class GlassStageVideoArtworkRegressionTest {
    @Test
    fun `audio always restores artwork after video`() {
        assertTrue(com.lilybloom.music.ui.player.GlassStageArtworkPolicy.artworkShown(false, true))
        assertTrue(com.lilybloom.music.ui.player.GlassStageArtworkPolicy.artworkShown(true, false))
        assertFalse(com.lilybloom.music.ui.player.GlassStageArtworkPolicy.artworkShown(true, true))
        assertTrue(
            com.lilybloom.music.ui.player.GlassStageArtworkPolicy.identity("v", false, "cover") !=
                com.lilybloom.music.ui.player.GlassStageArtworkPolicy.identity("v", true, "still"),
        )
    }

    @Test
    fun `stale source error and runtime recovery are bounded`() {
        assertTrue(VideoLifecyclePolicy.errorIsCurrent("new", "new"))
        assertFalse(VideoLifecyclePolicy.errorIsCurrent("new", "old"))
        assertFalse(VideoLifecyclePolicy.errorIsCurrent(null, "old"))
        assertTrue(
            VideoLifecyclePolicy.runtimeRecovery(
                1004, listOf("java.lang.IllegalArgumentException"), false,
            ),
        )
        assertFalse(
            VideoLifecyclePolicy.runtimeRecovery(
                1004, listOf("java.lang.IllegalArgumentException"), true,
            ),
        )
        assertFalse(
            VideoLifecyclePolicy.runtimeRecovery(
                2001, listOf("java.lang.IllegalArgumentException"), false,
            ),
        )
    }
}
