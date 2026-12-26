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

/** Video seek-gate regressions, split out of AuditVideoLifecycleTest. */
class VideoSeekGateTest {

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
}
