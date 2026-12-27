package com.lilybloom.music

import com.lilybloom.music.data.model.VersionTimeMap
import com.lilybloom.music.playback.AlignmentCorrectionState
import com.lilybloom.music.playback.alignmentCorrectionTargetMs
import com.lilybloom.music.playback.alignmentHoldMs
import com.lilybloom.music.playback.shouldApplyAlignmentCorrection
import com.lilybloom.music.playback.smart.MeasurementSingleFlight
import com.lilybloom.music.ui.player.AlignmentDiagnostics
import com.lilybloom.music.ui.player.VideoPreparationSession
import com.lilybloom.music.ui.player.VideoPreparationTimeline
import com.lilybloom.music.ui.player.VideoReadiness
import com.lilybloom.music.ui.player.masterClockPositionMs
import com.lilybloom.music.ui.player.musicalPositionMs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AlignmentEagerTest {

    @Test
    fun `cancelled measurement cannot remove its replacement`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val flight = MeasurementSingleFlight<String, Long?>()
        val oldGate = CompletableDeferred<Unit>()
        val old = flight.join("pair", scope) {
            oldGate.await()
            1L
        }
        flight.cancel("pair")
        val newGate = CompletableDeferred<Unit>()
        val replacement = flight.join("pair", scope) {
            newGate.await()
            2L
        }
        oldGate.complete(Unit)
        try {
            old.await()
        } catch (expected: CancellationException) {
            // Expected.
        }
        delay(50L)
        assertSame(replacement, flight.get("pair"))
        assertSame(replacement, flight.join("pair", scope) { 3L })
        newGate.complete(Unit)
        assertEquals(2L, replacement.await())
        delay(50L)
        assertNull(flight.get("pair"))
    }

    @Test
    fun `late measurement corrects the active swap by the offset delta`() {
        // Landed at offset 0, measured -18s at position 20s: seek to 2s.
        assertEquals(2_000L, alignmentCorrectionTargetMs(20_000L, 0L, -18_000L))
        // Landed before the target content begins: negative means hold.
        assertEquals(-13_000L, alignmentCorrectionTargetMs(5_000L, 0L, -18_000L))
        // Small corrections are not worth an audible seek.
        assertNull(alignmentCorrectionTargetMs(20_000L, 0L, 100L))
        assertNull(alignmentCorrectionTargetMs(20_000L, 5_000L, 5_000L))
    }

    @Test
    fun `pending swap reads the measured offset, committed keeps landed`() {
        val state = AlignmentCorrectionState()
        assertEquals(0L, state.effectiveOffsetMs)
        assertFalse(state.committed)
        state.measuredOffsetMs = -18_000L
        assertEquals(-18_000L, state.effectiveOffsetMs)
        state.appliedOffsetMs = 0L
        assertTrue(state.committed)
        assertEquals(-18_000L, state.effectiveOffsetMs)
    }

    @Test
    fun `correction only applies to its own generation and queue entry`() {
        assertTrue(shouldApplyAlignmentCorrection(3, 3, "mv", "mv", "entry", "entry"))
        assertFalse(shouldApplyAlignmentCorrection(3, 4, "mv", "mv", "entry", "entry"))
        assertFalse(shouldApplyAlignmentCorrection(3, 3, "audio", "mv", "entry", "entry"))
        assertFalse(shouldApplyAlignmentCorrection(3, 3, "mv", "mv", "other", "entry"))
        // Unknown entry on one side proves no mismatch.
        assertTrue(shouldApplyAlignmentCorrection(3, 3, "mv", "mv", null, "entry"))
    }

    @Test
    fun `offset hold waits for target content`() {
        assertEquals(18_000L, alignmentHoldMs(2_000L, -20_000L))
        assertEquals(0L, alignmentHoldMs(20_000L, -20_000L))
        assertEquals(0L, alignmentHoldMs(2_000L, 3_000L))
    }

    @Test
    fun `stale outgoing deck never wins over the controller clock`() {
        // Controller at 42s, stale stopped deck at 0: master is 42s.
        assertEquals(42_000L, masterClockPositionMs(42_000L, 0L, playbackMatchesController = false))
        assertEquals(42_000L, masterClockPositionMs(42_000L, 0L, playbackMatchesController = true))
        // No controller: only a validated deck is trusted.
        assertEquals(42_000L, masterClockPositionMs(null, 42_000L, playbackMatchesController = true))
        assertEquals(0L, masterClockPositionMs(null, 42_000L, playbackMatchesController = false))
    }

    @Test
    fun `picture position follows musical mapping, not raw intro clock`() {
        val map = VersionTimeMap(
            listOf(VersionTimeMap.Segment(fromStartMs = 20_000, toStartMs = 0, durationMs = 60_000)),
        )
        assertEquals(-18_000L, musicalPositionMs(2_000L, map, cachedOffsetMs = null))
        assertEquals(1_000L, musicalPositionMs(21_000L, map, cachedOffsetMs = null))
        assertEquals(-18_000L, musicalPositionMs(2_000L, null, cachedOffsetMs = -20_000L))
        assertEquals(2_000L, musicalPositionMs(2_000L, null, cachedOffsetMs = null))
    }

    @Test
    fun `diagnostics export ready fallback failure rates`() {
        val diagnostics = AlignmentDiagnostics()
        repeat(4) { diagnostics.onEagerStarted() }
        diagnostics.onReady(beforeTap = true)
        diagnostics.onReady(beforeTap = true)
        diagnostics.onReady(beforeTap = false)
        diagnostics.onJoinedOnTap()
        diagnostics.onFallback()
        diagnostics.onFailed()
        diagnostics.onAppliedToActiveSwap()
        val text = diagnostics.exportText()
        assertTrue(text.contains("alignment-eager-started=4"))
        assertTrue(text.contains("alignment-ready-before-tap=2 rate=0.500"))
        assertTrue(text.contains("alignment-ready-after-tap=1 rate=0.250"))
        assertTrue(text.contains("alignment-fallback=1 rate=0.250"))
        assertTrue(text.contains("alignment-failed=1 rate=0.250"))
        assertTrue(text.contains("alignment-applied-to-active-swap=1 rate=0.250"))
    }

    @Test
    fun `timeline exports alignment durations and events`() {
        var now = 100L
        val timeline = VideoPreparationTimeline(clock = { now })
        fun record(stage: String) {
            timeline.record(
                VideoPreparationSession(
                    trackGeneration = 1,
                    sourceVideoId = "audio",
                    officialVideoId = "mv",
                    readiness = VideoReadiness.CANDIDATE_FOUND,
                ),
                stage,
            )
        }
        record("alignment-eager-start")
        now = 400L
        record("video-tap")
        now = 900L
        record("alignment-ready")
        val text = timeline.exportText()
        assertTrue(text.contains("alignment-start-to-ready-ms=800"))
        assertTrue(text.contains("tap-to-alignment-ready-ms=500"))
        assertTrue(text.contains("alignment-events=alignment-eager-start,alignment-ready"))
    }
}
