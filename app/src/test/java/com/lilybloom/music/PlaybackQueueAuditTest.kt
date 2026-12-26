package com.lilybloom.music

import com.lilybloom.music.data.BoundedTtlCache
import com.lilybloom.music.data.VersionLookupMiss
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricTimelineMapping
import com.lilybloom.music.data.lyrics.LyricsRepository
import com.lilybloom.music.data.lyrics.LyricsTranslation
import com.lilybloom.music.data.lyrics.lyricTimelinePositionMs
import com.lilybloom.music.data.model.QueueTier
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.VersionTimeMap
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.versionLookupMissFor
import com.lilybloom.music.playback.QueueFingerprint
import com.lilybloom.music.playback.QueueFingerprintEntry
import com.lilybloom.music.playback.matches
import com.lilybloom.music.playback.matchesAnchor
import com.lilybloom.music.playback.VersionTapAction
import com.lilybloom.music.playback.serviceLyricsRecheckDue
import com.lilybloom.music.playback.serviceLyricsRetryDelayMs
import com.lilybloom.music.playback.shouldPublishSwapRejection
import com.lilybloom.music.playback.shouldReadDuration
import com.lilybloom.music.playback.versionTapAction
import com.lilybloom.music.playback.shouldRestoreSwapVolume
import com.lilybloom.music.ui.VersionPairState
import com.lilybloom.music.ui.decodeVersionPair
import com.lilybloom.music.ui.encodeVersionPair
import com.lilybloom.music.ui.lyricTimelineMapping
import com.lilybloom.music.ui.lyricsLookupKey
import com.lilybloom.music.data.lyrics.LyricsSource
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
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
    }
}
