package com.lilybloom.music.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Audio/Video tap settlement by rendition identity:
 * videoId + isVideo + queueEntryId. Portrait and Glass Stage share the
 * dispatcher, so the decision sequence is surface-independent.
 */
class VersionTapSequenceTest {

    private fun tap(
        toVideo: Boolean,
        shownIsVideo: Boolean,
        playingIsVideo: Boolean,
        switching: Boolean = false,
        checking: Boolean = false,
        pendingTargetId: String? = null,
        pendingIsVideo: Boolean? = null,
        playingId: String? = "song",
        pendingQueueEntryId: String? = null,
        playingQueueEntryId: String? = "entry-1",
    ) = versionTapAction(
        toVideo = toVideo,
        shownIsVideo = shownIsVideo,
        playingIsVideo = playingIsVideo,
        switching = switching,
        checking = checking,
        pendingTargetId = pendingTargetId,
        pendingIsVideo = pendingIsVideo,
        playingId = playingId,
        pendingQueueEntryId = pendingQueueEntryId,
        playingQueueEntryId = playingQueueEntryId,
    )

    @Test
    fun differentIdSwitchesProceedInOneTapBothWays() {
        assertEquals(
            VersionTapAction.Proceed,
            tap(toVideo = true, shownIsVideo = false, playingIsVideo = false, playingId = "audio-a"),
        )
        assertEquals(
            VersionTapAction.Proceed,
            tap(toVideo = false, shownIsVideo = true, playingIsVideo = true, playingId = "video-v"),
        )
        assertEquals(
            VersionTapAction.AlreadyThere,
            tap(toVideo = true, shownIsVideo = true, playingIsVideo = true, playingId = "video-v"),
        )
        assertEquals(
            VersionTapAction.AlreadyThere,
            tap(toVideo = false, shownIsVideo = false, playingIsVideo = false, playingId = "audio-a"),
        )
    }

    @Test
    fun sameIdPendingDoesNotLandOnOppositeRendition() {
        // Same id, pending Video, still playing Audio: not landed.
        assertFalse(pendingSwapLanded("same", true, "same", false, "entry-1", "entry-1"))
        assertTrue(pendingSwapLanded("same", true, "same", true, "entry-1", "entry-1"))
        // Same id, pending Audio, still playing Video: not landed.
        assertFalse(pendingSwapLanded("same", false, "same", true, "entry-1", "entry-1"))
        assertTrue(pendingSwapLanded("same", false, "same", false, "entry-1", "entry-1"))
        // Tapping back reverses; repeating the pending direction blocks.
        assertEquals(
            VersionTapAction.ReversePendingAndProceed,
            tap(
                toVideo = false, shownIsVideo = true, playingIsVideo = false,
                pendingTargetId = "same", pendingIsVideo = true,
                playingId = "same", pendingQueueEntryId = "entry-1",
            ),
        )
        assertEquals(
            VersionTapAction.Blocked,
            tap(
                toVideo = true, shownIsVideo = true, playingIsVideo = false,
                pendingTargetId = "same", pendingIsVideo = true,
                playingId = "same", pendingQueueEntryId = "entry-1",
            ),
        )
    }

    @Test
    fun originalMusicVideoRoundTripNeverSticks() {
        // Video original -> tap Audio proceeds, pending Audio lands.
        assertEquals(
            VersionTapAction.Proceed,
            tap(toVideo = false, shownIsVideo = true, playingIsVideo = true, playingId = "mv"),
        )
        assertTrue(pendingSwapLanded("audio", false, "audio", false, "entry-1", "entry-1"))
        // Audio -> tap Video proceeds, pending Video lands on the MV.
        assertEquals(
            VersionTapAction.Proceed,
            tap(toVideo = true, shownIsVideo = false, playingIsVideo = false, playingId = "audio"),
        )
        assertTrue(pendingSwapLanded("mv", true, "mv", true, "entry-1", "entry-1"))
        // Video again -> tap Audio still proceeds in one tap.
        assertEquals(
            VersionTapAction.Proceed,
            tap(toVideo = false, shownIsVideo = true, playingIsVideo = true, playingId = "mv"),
        )
        // A landed pending is cleared and the tap proceeds, not blocked.
        assertEquals(
            VersionTapAction.ClearLandedAndProceed,
            tap(
                toVideo = false, shownIsVideo = true, playingIsVideo = true,
                pendingTargetId = "mv", pendingIsVideo = true,
                playingId = "mv", pendingQueueEntryId = "entry-1",
            ),
        )
    }

    @Test
    fun reversalWinsOverSwitchingAndChecking() {
        // Checking with no target id yet: tapping back still reverses.
        assertEquals(
            VersionTapAction.ReversePendingAndProceed,
            tap(
                toVideo = true, shownIsVideo = true, playingIsVideo = true,
                switching = true, checking = true,
                pendingTargetId = null, pendingIsVideo = false,
                playingId = "mv", pendingQueueEntryId = "entry-1",
            ),
        )
        assertEquals(
            VersionTapAction.ReversePendingAndProceed,
            tap(
                toVideo = false, shownIsVideo = false, playingIsVideo = false,
                switching = true, checking = false,
                pendingTargetId = "mv", pendingIsVideo = true,
                playingId = "audio", pendingQueueEntryId = "entry-1",
            ),
        )
        // Same direction while checking stays blocked: no duplicate.
        assertEquals(
            VersionTapAction.Blocked,
            tap(
                toVideo = false, shownIsVideo = true, playingIsVideo = true,
                switching = true, checking = true,
                pendingTargetId = null, pendingIsVideo = false,
                playingId = "mv", pendingQueueEntryId = "entry-1",
            ),
        )
        // Busy with no pending rendition at all stays blocked.
        assertEquals(
            VersionTapAction.Blocked,
            tap(
                toVideo = true, shownIsVideo = false, playingIsVideo = false,
                switching = true, playingId = "audio",
            ),
        )
    }

    @Test
    fun duplicateQueueEntryNeverSettlesPendingOfOtherEntry() {
        // Same videoId and rendition, different queue entry: not landed.
        assertFalse(
            pendingSwapLanded("same", true, "same", true, "entry-a", "entry-b"),
        )
        assertTrue(
            pendingSwapLanded("same", true, "same", true, "entry-a", "entry-a"),
        )
        // Legacy rows without entry identity settle on id + rendition.
        assertTrue(pendingSwapLanded("same", true, "same", true, null, "entry-b"))
        assertTrue(pendingSwapLanded("same", true, "same", true, "entry-a", null))
    }

    @Test
    fun tapOnNewEntryClearsStalePendingAndProceeds() {
        // Pending A, queue moved to B, tap rendition B: A is stale, the
        // tap is neither landed nor a reversal of A.
        assertEquals(
            VersionTapAction.ClearStalePendingAndProceed,
            tap(
                toVideo = false, shownIsVideo = true, playingIsVideo = true,
                switching = true, checking = true,
                pendingTargetId = "same", pendingIsVideo = true,
                playingId = "same",
                pendingQueueEntryId = "entry-a", playingQueueEntryId = "entry-b",
            ),
        )
        // Even a tap in the pending direction on B is not blocked by A.
        assertEquals(
            VersionTapAction.ClearStalePendingAndProceed,
            tap(
                toVideo = true, shownIsVideo = false, playingIsVideo = false,
                pendingTargetId = "other", pendingIsVideo = true,
                playingId = "same",
                pendingQueueEntryId = "entry-a", playingQueueEntryId = "entry-b",
            ),
        )
        // A null entry on either side proves no stale mismatch.
        assertEquals(
            VersionTapAction.ReversePendingAndProceed,
            tap(
                toVideo = false, shownIsVideo = true, playingIsVideo = false,
                pendingTargetId = "same", pendingIsVideo = true,
                playingId = "same",
                pendingQueueEntryId = null, playingQueueEntryId = "entry-b",
            ),
        )
    }

    @Test
    fun storedOriginalMustMatchDirectionAndEntry() {
        // Original Audio returned to on an Audio tap, same entry: valid
        // for instant optimistic row/artwork.
        assertTrue(canReturnToOriginal(false, toVideo = false, "entry-1", "entry-1"))
        assertTrue(canReturnToOriginal(true, toVideo = true, "entry-1", "entry-1"))
        // Wrong-direction stored original is rejected.
        assertFalse(canReturnToOriginal(true, toVideo = false, "entry-1", "entry-1"))
        assertFalse(canReturnToOriginal(false, toVideo = true, "entry-1", "entry-1"))
        // Another queue entry's original is rejected.
        assertFalse(canReturnToOriginal(false, toVideo = false, "entry-a", "entry-b"))
        // Legacy null entry keeps direction-only validation.
        assertTrue(canReturnToOriginal(false, toVideo = false, null, "entry-b"))
    }
}
