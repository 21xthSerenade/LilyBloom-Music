package com.lilybloom.music

import com.lilybloom.music.data.model.VersionTimeMap
import com.lilybloom.music.ui.player.VideoAlignmentCorrectionKind
import com.lilybloom.music.ui.player.VideoAlignmentKey
import com.lilybloom.music.ui.player.VideoAlignmentOwnership
import com.lilybloom.music.ui.player.VideoAlignmentState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoAlignmentOwnershipTest {
    private fun key(generation: Int = 1, queue: String? = "entry") =
        VideoAlignmentKey(generation, "audio", "mv", queue)

    private fun map() = VersionTimeMap(
        listOf(VersionTimeMap.Segment(fromStartMs = 20_000, toStartMs = 0, durationMs = 60_000)),
    )

    @Test
    fun `official map is ready before tap and outranks measurement`() {
        val ownership = VideoAlignmentOwnership()
        val begin = ownership.begin(key(), map(), null, measurementAllowed = true, smartAlignmentEnabled = true)
        assertEquals(VideoAlignmentState.MAP_READY, begin.snapshot.state)
        assertFalse(begin.shouldMeasure)
        assertEquals(-18_000L, begin.snapshot.musicalPositionMs(2_000L))
        assertEquals(18_000L, begin.snapshot.holdMs(2_000L))
        assertEquals(0L, begin.snapshot.holdPositionMs(2_000L))
        val locked = ownership.lockForActivation(key(), loadGeneration = 7)!!
        assertEquals(VideoAlignmentState.MAP_READY, locked.state)
        assertEquals(7, locked.lockedLoadGeneration)
        assertEquals(1_000L, locked.musicalPositionMs(21_000L))
        // A measured offset never replaces the official map.
        val correction = ownership.onMeasured(key(), 5_000L)
        assertEquals(VideoAlignmentCorrectionKind.NONE, correction.kind)
        assertEquals(VideoAlignmentState.MAP_READY, ownership.snapshot?.state)
    }

    @Test
    fun `cached offset before tap locks without correction`() {
        val ownership = VideoAlignmentOwnership()
        val begin = ownership.begin(key(), null, -20_000L, measurementAllowed = true, smartAlignmentEnabled = true)
        assertEquals(VideoAlignmentState.CACHED_OFFSET_READY, begin.snapshot.state)
        assertFalse(begin.shouldMeasure)
        val locked = ownership.lockForActivation(key(), loadGeneration = 3)!!
        assertEquals(-18_000L, locked.musicalPositionMs(2_000L))
        assertEquals(18_000L, locked.holdMs(2_000L))
        assertFalse(locked.correctionApplied)
    }

    @Test
    fun `no offset measured before tap updates mapping for initial seek`() {
        val ownership = VideoAlignmentOwnership()
        val begin = ownership.begin(key(), null, null, measurementAllowed = true, smartAlignmentEnabled = true)
        assertEquals(VideoAlignmentState.MEASURING, begin.snapshot.state)
        assertTrue(begin.shouldMeasure)
        // While measuring, the mapping is the raw fallback.
        assertEquals(30_000L, begin.snapshot.musicalPositionMs(30_000L))
        val correction = ownership.onMeasured(key(), -18_000L)
        assertEquals(VideoAlignmentCorrectionKind.MAPPING_UPDATED, correction.kind)
        assertEquals(VideoAlignmentState.CACHED_OFFSET_READY, ownership.snapshot?.state)
        val locked = ownership.lockForActivation(key(), loadGeneration = 4)!!
        assertEquals(12_000L, locked.musicalPositionMs(30_000L))
        assertFalse(locked.correctionApplied)
    }

    @Test
    fun `no offset after tap locks fallback then corrects exactly once`() {
        val ownership = VideoAlignmentOwnership()
        ownership.begin(key(), null, null, measurementAllowed = true, smartAlignmentEnabled = true)
        val locked = ownership.lockForActivation(key(), loadGeneration = 5)!!
        // Tap does not wait: locked raw fallback, measurement in flight.
        assertEquals(VideoAlignmentState.FALLBACK, locked.state)
        assertTrue(locked.measurementInFlight)
        assertEquals(30_000L, locked.musicalPositionMs(30_000L))
        val correction = ownership.onMeasured(key(), -18_000L)
        assertEquals(VideoAlignmentCorrectionKind.SEEK_ONCE, correction.kind)
        assertEquals(-18_000L, correction.deltaMs)
        assertEquals(12_000L, ownership.snapshot?.musicalPositionMs(30_000L))
        assertTrue(ownership.snapshot!!.correctionApplied)
        assertEquals(5, ownership.snapshot?.lockedLoadGeneration)
        // A second result cannot move the mapping again.
        val second = ownership.onMeasured(key(), 4_000L)
        assertEquals(VideoAlignmentCorrectionKind.NONE, second.kind)
        assertEquals(-18_000L, ownership.snapshot?.offsetMs)
        assertEquals(12_000L, ownership.snapshot?.musicalPositionMs(30_000L))
    }

    @Test
    fun `long opening after tap seeks once to lyric position`() {
        val ownership = VideoAlignmentOwnership()
        ownership.begin(key(), null, null, measurementAllowed = true, smartAlignmentEnabled = true)
        ownership.lockForActivation(key(), loadGeneration = 5)
        val correction = ownership.onMeasured(key(), 32_000L)
        assertEquals(VideoAlignmentCorrectionKind.SEEK_ONCE, correction.kind)
        assertEquals(32_000L, correction.deltaMs)
        assertEquals(62_000L, ownership.snapshot?.musicalPositionMs(30_000L))
        assertEquals(
            VideoAlignmentCorrectionKind.NONE,
            ownership.onMeasured(key(), 32_000L).kind,
        )
    }

    @Test
    fun `implausible rewind after tap keeps locked fallback`() {
        val ownership = VideoAlignmentOwnership()
        ownership.begin(key(), null, null, measurementAllowed = true, smartAlignmentEnabled = true)
        ownership.lockForActivation(key(), loadGeneration = 5)
        val correction = ownership.onMeasured(key(), -35_000L)
        assertEquals(VideoAlignmentCorrectionKind.NONE, correction.kind)
        assertEquals(VideoAlignmentState.FALLBACK, ownership.snapshot?.state)
        assertEquals(null, ownership.snapshot?.offsetMs)
        assertEquals(30_000L, ownership.snapshot?.musicalPositionMs(30_000L))
        assertFalse(ownership.snapshot!!.measurementInFlight)
        assertFalse(ownership.snapshot!!.correctionApplied)
    }

    @Test
    fun `small late offset nudges once instead of seeking`() {
        val ownership = VideoAlignmentOwnership()
        ownership.begin(key(), null, null, measurementAllowed = true, smartAlignmentEnabled = true)
        ownership.lockForActivation(key(), loadGeneration = 1)
        val correction = ownership.onMeasured(key(), 100L)
        assertEquals(VideoAlignmentCorrectionKind.NUDGE_ONCE, correction.kind)
        assertEquals(30_100L, ownership.snapshot?.musicalPositionMs(30_000L))
    }

    @Test
    fun `failure after tap keeps locked fallback and retry corrects once`() {
        val ownership = VideoAlignmentOwnership()
        ownership.begin(key(), null, null, measurementAllowed = true, smartAlignmentEnabled = true)
        ownership.lockForActivation(key(), loadGeneration = 2)
        val failed = ownership.onMeasured(key(), null)
        assertEquals(VideoAlignmentCorrectionKind.NONE, failed.kind)
        assertEquals(VideoAlignmentState.FAILED, ownership.snapshot?.state)
        assertEquals(30_000L, ownership.snapshot?.musicalPositionMs(30_000L))
        assertFalse(ownership.snapshot!!.correctionApplied)
        // Explicit tap retry: measuring again under the same lock.
        assertTrue(ownership.beginRetry(key()))
        assertEquals(VideoAlignmentState.FALLBACK, ownership.snapshot?.state)
        assertTrue(ownership.snapshot!!.measurementInFlight)
        val correction = ownership.onMeasured(key(), -2_000L)
        assertEquals(VideoAlignmentCorrectionKind.SEEK_ONCE, correction.kind)
        assertEquals(28_000L, ownership.snapshot?.musicalPositionMs(30_000L))
    }

    @Test
    fun `deferred fallback measures on tap and smart off never measures`() {
        val deferred = VideoAlignmentOwnership()
        val begin = deferred.begin(key(), null, null, measurementAllowed = false, smartAlignmentEnabled = true)
        assertEquals(VideoAlignmentState.FALLBACK, begin.snapshot.state)
        assertFalse(begin.shouldMeasure)
        val tap = deferred.begin(key(), null, null, measurementAllowed = true, smartAlignmentEnabled = true)
        assertEquals(VideoAlignmentState.MEASURING, tap.snapshot.state)
        assertTrue(tap.shouldMeasure)

        val smartOff = VideoAlignmentOwnership()
        val off = smartOff.begin(key(), null, null, measurementAllowed = true, smartAlignmentEnabled = false)
        assertEquals(VideoAlignmentState.FALLBACK, off.snapshot.state)
        assertFalse(off.shouldMeasure)
        val locked = smartOff.lockForActivation(key(), loadGeneration = 1)!!
        assertEquals(30_000L, locked.musicalPositionMs(30_000L))
    }

    @Test
    fun `song change ignores stale result and starts a fresh pair`() {
        val ownership = VideoAlignmentOwnership()
        ownership.begin(key(generation = 1), null, null, measurementAllowed = true, smartAlignmentEnabled = true)
        ownership.lockForActivation(key(generation = 1), loadGeneration = 1)
        // New song, same ids, new preparation generation and queue entry.
        val next = ownership.begin(
            key(generation = 2, queue = "next"),
            null,
            null,
            measurementAllowed = true,
            smartAlignmentEnabled = true,
        )
        assertTrue(next.isNewSession)
        assertEquals(VideoAlignmentState.MEASURING, next.snapshot.state)
        assertEquals(null, next.snapshot.lockedLoadGeneration)
        // The old pair's result changes nothing.
        val stale = ownership.onMeasured(key(generation = 1), -18_000L)
        assertEquals(VideoAlignmentCorrectionKind.NONE, stale.kind)
        assertEquals(VideoAlignmentState.MEASURING, ownership.snapshot?.state)
        assertEquals(null, ownership.snapshot?.offsetMs)
        // Clear on supersede drops the snapshot entirely.
        ownership.clear()
        assertEquals(null, ownership.snapshot)
    }

    @Test
    fun `cancelled measurement falls back and can resume`() {
        val ownership = VideoAlignmentOwnership()
        ownership.begin(key(), null, null, measurementAllowed = true, smartAlignmentEnabled = true)
        ownership.onMeasurementCancelled(key())
        assertEquals(VideoAlignmentState.FALLBACK, ownership.snapshot?.state)
        assertFalse(ownership.snapshot!!.measurementInFlight)
        val resumed = ownership.begin(key(), null, null, measurementAllowed = true, smartAlignmentEnabled = true)
        assertTrue(resumed.shouldMeasure)
        assertEquals(VideoAlignmentState.MEASURING, resumed.snapshot.state)
    }

    @Test
    fun `recovery relock moves generation label only`() {
        val ownership = VideoAlignmentOwnership()
        ownership.begin(key(), null, null, measurementAllowed = true, smartAlignmentEnabled = true)
        ownership.lockForActivation(key(), loadGeneration = 5)
        ownership.onMeasured(key(), -18_000L)
        val relocked = ownership.relockLoadGeneration(loadGeneration = 6)!!
        assertEquals(6, relocked.lockedLoadGeneration)
        assertEquals(-18_000L, relocked.offsetMs)
        assertTrue(relocked.correctionApplied)
        assertEquals(12_000L, relocked.musicalPositionMs(30_000L))
    }

    @Test
    fun `same cut needs no alignment`() {
        val ownership = VideoAlignmentOwnership()
        val same = VideoAlignmentKey(1, "mv", "mv", "entry")
        val begin = ownership.begin(same, null, null, measurementAllowed = true, smartAlignmentEnabled = true)
        assertEquals(VideoAlignmentState.NOT_REQUIRED, begin.snapshot.state)
        assertFalse(begin.shouldMeasure)
        assertEquals(30_000L, begin.snapshot.musicalPositionMs(30_000L))
    }

    @Test
    fun `late map after locked fallback is one controlled correction`() {
        val ownership = VideoAlignmentOwnership()
        ownership.begin(key(), null, null, measurementAllowed = false, smartAlignmentEnabled = true)
        ownership.lockForActivation(key(), loadGeneration = 9)
        val begin = ownership.begin(key(), map(), null, measurementAllowed = true, smartAlignmentEnabled = true)
        assertEquals(VideoAlignmentCorrectionKind.SEEK_ONCE, begin.correction.kind)
        assertEquals(VideoAlignmentState.MAP_READY, begin.snapshot.state)
        assertTrue(begin.snapshot.correctionApplied)
        assertEquals(9, begin.snapshot.lockedLoadGeneration)
    }

    @Test
    fun `late map after locked cached offset is one controlled correction`() {
        val ownership = VideoAlignmentOwnership()
        ownership.begin(key(), null, -18_000L, measurementAllowed = true, smartAlignmentEnabled = true)
        ownership.lockForActivation(key(), loadGeneration = 9)
        val begin = ownership.begin(
            key(), map(), null,
            measurementAllowed = true,
            smartAlignmentEnabled = true,
            masterPositionMs = 30_000L,
        )
        // Cached mapping put the picture at 12s; the map says 10s.
        assertEquals(VideoAlignmentCorrectionKind.SEEK_ONCE, begin.correction.kind)
        assertEquals(-2_000L, begin.correction.deltaMs)
        assertEquals(VideoAlignmentState.MAP_READY, begin.snapshot.state)
        assertTrue(begin.snapshot.correctionApplied)
        assertEquals(9, begin.snapshot.lockedLoadGeneration)
        // Recovery only moves the generation label, correction stays spent.
        val relocked = ownership.relockLoadGeneration(loadGeneration = 10)!!
        assertEquals(10, relocked.lockedLoadGeneration)
        assertTrue(relocked.correctionApplied)
        assertEquals(10_000L, relocked.musicalPositionMs(30_000L))
        // A second map cannot move the mapping again.
        val second = ownership.begin(
            key(),
            VersionTimeMap(
                listOf(VersionTimeMap.Segment(fromStartMs = 25_000, toStartMs = 0, durationMs = 60_000)),
            ),
            null,
            measurementAllowed = true,
            smartAlignmentEnabled = true,
            masterPositionMs = 30_000L,
        )
        assertEquals(VideoAlignmentCorrectionKind.NONE, second.correction.kind)
        assertEquals(10_000L, ownership.snapshot?.musicalPositionMs(30_000L))
    }

    @Test
    fun `equivalent late map nudges instead of seeking`() {
        val ownership = VideoAlignmentOwnership()
        ownership.begin(key(), null, -20_000L, measurementAllowed = true, smartAlignmentEnabled = true)
        ownership.lockForActivation(key(), loadGeneration = 9)
        val begin = ownership.begin(
            key(), map(), null,
            measurementAllowed = true,
            smartAlignmentEnabled = true,
            masterPositionMs = 30_000L,
        )
        assertEquals(VideoAlignmentCorrectionKind.NUDGE_ONCE, begin.correction.kind)
        assertEquals(0L, begin.correction.deltaMs)
        assertTrue(begin.snapshot.correctionApplied)
    }

    @Test
    fun `map before activation updates mapping without correction`() {
        val ownership = VideoAlignmentOwnership()
        ownership.begin(key(), null, -18_000L, measurementAllowed = true, smartAlignmentEnabled = true)
        val begin = ownership.begin(
            key(), map(), null,
            measurementAllowed = true,
            smartAlignmentEnabled = true,
            masterPositionMs = 30_000L,
        )
        assertEquals(VideoAlignmentCorrectionKind.MAPPING_UPDATED, begin.correction.kind)
        assertEquals(-2_000L, begin.correction.deltaMs)
        assertFalse(begin.snapshot.correctionApplied)
        val locked = ownership.lockForActivation(key(), loadGeneration = 4)!!
        assertEquals(10_000L, locked.musicalPositionMs(30_000L))
    }
}
