package com.lilybloom.music

import androidx.media3.common.Player
import com.lilybloom.music.ui.player.PRE_SHOWN_SEEK_MAX
import com.lilybloom.music.ui.player.shouldCorrectPreShownDrift
import com.lilybloom.music.ui.player.shouldRedrawReattachedSurface
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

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

    @Test
    fun `reattached surface with an old shown frame gets one redraw`() {
        // Shown on the previous surface, frameOn empty on this one:
        // paused and playing attachments alike owe a redraw seek.
        assertTrue(
            shouldRedrawReattachedSurface(
                shownVideoId = "official",
                loadedId = "official",
                frameOnThisSurface = false,
                playbackState = Player.STATE_READY,
            ),
        )
        assertTrue(
            shouldRedrawReattachedSurface(
                "official",
                "official",
                frameOnThisSurface = false,
                playbackState = Player.STATE_BUFFERING,
            ),
        )
    }

    @Test
    fun `redraw stays narrow to the reattachment case`() {
        // This surface already confirmed its frame.
        assertFalse(
            shouldRedrawReattachedSurface(
                "official",
                "official",
                frameOnThisSurface = true,
                playbackState = Player.STATE_READY,
            ),
        )
        // Never shown: the initial seek and pre-shown correction own it.
        assertFalse(
            shouldRedrawReattachedSurface(
                null,
                "official",
                frameOnThisSurface = false,
                playbackState = Player.STATE_READY,
            ),
        )
        assertFalse(
            shouldRedrawReattachedSurface(
                "previous",
                "official",
                frameOnThisSurface = false,
                playbackState = Player.STATE_READY,
            ),
        )
        // Idle or ended decoders have no frame to redraw.
        assertFalse(
            shouldRedrawReattachedSurface(
                "official",
                "official",
                frameOnThisSurface = false,
                playbackState = Player.STATE_IDLE,
            ),
        )
        assertFalse(
            shouldRedrawReattachedSurface(
                "official",
                "official",
                frameOnThisSurface = false,
                playbackState = Player.STATE_ENDED,
            ),
        )
        assertFalse(
            shouldRedrawReattachedSurface(
                null,
                null,
                frameOnThisSurface = false,
                playbackState = Player.STATE_READY,
            ),
        )
    }

    @Test
    fun `release grace stops sync before the grace delay`() {
        val root = File(".").canonicalFile
        fun source(name: String): String {
            val direct = File(
                root,
                "src/main/java/com/lilybloom/music/ui/player/$name",
            )
            return if (direct.exists()) {
                direct.readText()
            } else {
                File(
                    root,
                    "app/src/main/java/com/lilybloom/music/ui/player/$name",
                ).readText()
            }
        }
        val surface = source("MusicVideoSurfaceEngine.kt")
        val grace = surface.indexOf("surface-release-grace")
        assertTrue(grace >= 0)
        // Sync stops when the grace starts, not when it expires.
        assertTrue(surface.lastIndexOf("stopSync()", grace) >= 0)
        assertTrue(
            surface.indexOf("delay(RELEASE_GRACE_MS)", grace) > grace,
        )
        // Direct listener calls cannot sync blind without a surface.
        val sync = source("MusicVideoSync.kt")
        assertTrue(sync.contains("if (surfaces.isEmpty()) return"))
        assertTrue(sync.contains("syncJob?.cancel()"))
    }
}
