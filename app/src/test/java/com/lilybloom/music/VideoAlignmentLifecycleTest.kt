package com.lilybloom.music

import com.lilybloom.music.ui.player.PRE_SHOWN_SEEK_MAX
import com.lilybloom.music.ui.player.shouldCorrectPreShownDrift
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Video alignment lifecycle: pre-shown sync, reattachment, grace, clock identity. */
class VideoAlignmentLifecycleTest {

    @Test
    fun `large pre-shown drift is corrected after the seek cooldown`() {
        // Picture still at 0 while the Audio clock is 42s in.
        assertTrue(
            shouldCorrectPreShownDrift(
                shownVideoId = null,
                loadedId = "official",
                driftMs = -42_000L,
                sinceLastSeekMs = 1_501L,
                correctionsUsed = 0,
            ),
        )
        // A previous video on screen does not gate the new load either.
        assertTrue(
            shouldCorrectPreShownDrift(
                shownVideoId = "previous",
                loadedId = "official",
                driftMs = 5_000L,
                sinceLastSeekMs = 2_000L,
                correctionsUsed = 1,
            ),
        )
    }

    @Test
    fun `pre-shown correction stays bounded and shown drift is untouched`() {
        // Inside the cooldown the initial seek is still landing.
        assertFalse(
            shouldCorrectPreShownDrift(null, "official", -42_000L, 1_500L, 0),
        )
        // Small drift is the shown-picture nudge's job, not a seek.
        assertFalse(
            shouldCorrectPreShownDrift(null, "official", -900L, 10_000L, 0),
        )
        // The per-generation budget is a hard bound, never a seek loop.
        assertFalse(
            shouldCorrectPreShownDrift(
                null,
                "official",
                -42_000L,
                10_000L,
                PRE_SHOWN_SEEK_MAX,
            ),
        )
        // Already shown: the regular drift path owns correction.
        assertFalse(
            shouldCorrectPreShownDrift(
                "official",
                "official",
                -42_000L,
                10_000L,
                0,
            ),
        )
        // Nothing loaded: nothing to correct.
        assertFalse(shouldCorrectPreShownDrift(null, null, -42_000L, 10_000L, 0))
    }
}
