package com.lilybloom.music

import com.lilybloom.music.data.model.QueueTier
import com.lilybloom.music.playback.QueueFingerprint
import com.lilybloom.music.playback.QueueFingerprintEntry
import com.lilybloom.music.playback.matches
import com.lilybloom.music.playback.matchesAnchor
import com.lilybloom.music.playback.shouldClearVersionSwapUiState
import com.lilybloom.music.playback.shouldPublishSwapRejection
import com.lilybloom.music.playback.shouldRestoreSwapVolume
import com.lilybloom.music.playback.versionSwapBaselineVolume
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Queue fingerprint/anchor and swap-volume regressions, split out of AuditPlaybackLyricsTest. */
class PlaybackQueueAuditTest {

    private fun entry(
        mediaId: String,
        entryId: String?,
        canonicalIndex: Int? = null,
        cycleId: Long? = null,
    ) = QueueFingerprintEntry(mediaId, entryId, QueueTier.CONTEXT, canonicalIndex, cycleId)

    @Test
    fun queueFingerprintDistinguishesReorderAndDuplicates() {
        val base = QueueFingerprint(
            entries = listOf(entry("aaa", "e1", 0, 7), entry("aaa", "e2", 1, 7)),
            currentIndex = 0,
            repeatMode = 0,
        )
        assertTrue(base.matches(base.copy()))
        assertFalse(
            base.matches(base.copy(entries = base.entries.reversed())),
        )
        assertFalse(
            base.matches(
                base.copy(entries = listOf(entry("aaa", "e1", 0, 8), entry("aaa", "e2", 1, 7))),
            ),
        )
        assertFalse(base.matches(base.copy(currentIndex = 1)))
    }

    @Test
    fun queueAnchorIsCheapAndStillNamesTheCurrentRow() {
        val base = QueueFingerprint(
            entries = listOf(entry("aaa", "e1", 0, 7), entry("bbb", "e2", 1, 7)),
            currentIndex = 0,
            repeatMode = 0,
        )
        assertTrue(base.matchesAnchor(2, 0, 0, entry("aaa", "e1", 0, 7)))
        // Count, position, repeat, or the current occurrence changing
        // breaks the anchor; an edit elsewhere is for the full check.
        assertFalse(base.matchesAnchor(3, 0, 0, entry("aaa", "e1", 0, 7)))
        assertFalse(base.matchesAnchor(2, 1, 0, entry("bbb", "e2", 1, 7)))
        assertFalse(base.matchesAnchor(2, 0, 1, entry("aaa", "e1", 0, 7)))
        assertFalse(base.matchesAnchor(2, 0, 0, entry("aaa", "e9", 0, 7)))
        assertFalse(base.matchesAnchor(2, 0, 0, null))
    }

    @Test
    fun onlyCurrentSwapRestoresVolumeAndPublishesRejection() {
        assertTrue(shouldRestoreSwapVolume(generation = 3, currentGeneration = 3, adopted = false))
        assertFalse(shouldRestoreSwapVolume(generation = 2, currentGeneration = 3, adopted = false))
        assertFalse(shouldRestoreSwapVolume(generation = 3, currentGeneration = 3, adopted = true))
        assertTrue(shouldPublishSwapRejection(generation = 3, currentGeneration = 3))
        assertFalse(shouldPublishSwapRejection(generation = 2, currentGeneration = 3))
        // Adopted current generation clears shimmer; volume restore stays off.
        assertTrue(shouldClearVersionSwapUiState(generation = 3, currentGeneration = 3))
        assertFalse(shouldRestoreSwapVolume(generation = 3, currentGeneration = 3, adopted = true))
        assertFalse(shouldClearVersionSwapUiState(generation = 2, currentGeneration = 3))
    }

    @Test
    fun `superseding swap inherits pre-fade volume baseline`() {
        assertEquals(1f, versionSwapBaselineVolume(previousBaseline = 1f, activeVolume = 0.4f))
        assertEquals(0.8f, versionSwapBaselineVolume(previousBaseline = null, activeVolume = 0.8f))
        var baseline: Float? = null
        repeat(10) {
            baseline = versionSwapBaselineVolume(baseline, activeVolume = 0.5f)
        }
        assertEquals(0.5f, baseline)
    }
}
