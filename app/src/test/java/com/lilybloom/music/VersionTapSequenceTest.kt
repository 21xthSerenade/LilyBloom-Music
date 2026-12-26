package com.lilybloom.music

import com.lilybloom.music.playback.VersionTapAction
import com.lilybloom.music.playback.canReturnToOriginal
import com.lilybloom.music.playback.pendingSwapLanded
import com.lilybloom.music.playback.versionTapAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Same-id MV sequence and reverse taps, through the pure decisions. */
class VersionTapSequenceTest {

    private fun tap(
        toVideo: Boolean,
        playingIsVideo: Boolean,
        switching: Boolean = false,
        checking: Boolean = false,
        pendingTargetId: String? = null,
        pendingIsVideo: Boolean? = null,
        shownIsVideo: Boolean = playingIsVideo,
    ): VersionTapAction = versionTapAction(
        toVideo = toVideo,
        shownIsVideo = shownIsVideo,
        playingIsVideo = playingIsVideo,
        switching = switching,
        checking = checking,
        pendingTargetId = pendingTargetId,
        pendingIsVideo = pendingIsVideo,
        playingId = "same",
    )

    @Test
    fun `same id MV audio video audio video never loops to the playing row`() {
        // MV playing, tap Audio: proceed. Stored original is the MV.
        assertEquals(VersionTapAction.Proceed, tap(toVideo = false, playingIsVideo = true))
        // Pending same-id Audio has not landed while Video still plays:
        // it is not landed, and repeating Audio is blocked, not consumed
        // as landed.
        assertFalse(pendingSwapLanded("same", false, "same", true))
        assertEquals(
            VersionTapAction.Blocked,
            tap(false, playingIsVideo = true, switching = true,
                pendingTargetId = "same", pendingIsVideo = false, shownIsVideo = false),
        )
        // Audio landed (same id, direction flipped): tap Video proceeds
        // after clearing the landed pending state.
        assertTrue(pendingSwapLanded("same", false, "same", false))
        assertEquals(
            VersionTapAction.ClearLandedAndProceed,
            tap(true, playingIsVideo = false,
                pendingTargetId = "same", pendingIsVideo = false),
        )
        // The stored MV is a valid Video return target from Audio...
        assertTrue(canReturnToOriginal(true, true, "same", "same", "same"))
        // ...but never an Audio target once Video is playing again.
        assertFalse(canReturnToOriginal(false, true, "same", "same", "same"))
        assertEquals(VersionTapAction.Proceed, tap(false, playingIsVideo = true))
        // Audio again, then Video again: each opposite tap proceeds.
        assertEquals(VersionTapAction.Proceed, tap(true, playingIsVideo = false))
        assertFalse(canReturnToOriginal(true, false, "same", "same", "same"))
        assertTrue(canReturnToOriginal(false, false, "same", "same", "same"))
    }

    @Test
    fun `reverse tap works during checking and switching in one tap`() {
        // Checking, no pending target id yet: tapping back reverses.
        assertEquals(
            VersionTapAction.ReversePendingAndProceed,
            tap(false, playingIsVideo = false, checking = true, pendingIsVideo = true),
        )
        assertEquals(
            VersionTapAction.ReversePendingAndProceed,
            tap(true, playingIsVideo = true, switching = true,
                pendingTargetId = "same", pendingIsVideo = false, shownIsVideo = false),
        )
        // Same-direction repeat while checking stays blocked.
        assertEquals(
            VersionTapAction.Blocked,
            tap(true, playingIsVideo = false, checking = true, pendingIsVideo = true),
        )
    }

    @Test
    fun `landed pending clears and opposite tap proceeds`() {
        assertEquals(
            VersionTapAction.ClearLandedAndProceed,
            tap(false, playingIsVideo = true,
                pendingTargetId = "same", pendingIsVideo = true),
        )
        assertEquals(
            VersionTapAction.AlreadyThere,
            tap(true, playingIsVideo = true),
        )
    }
}
