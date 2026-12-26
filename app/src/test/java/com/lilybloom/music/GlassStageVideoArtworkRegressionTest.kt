package com.lilybloom.music

import com.lilybloom.music.data.model.Song
import com.lilybloom.music.ui.player.GlassStageArtworkPolicy
import com.lilybloom.music.ui.player.VideoLifecyclePolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Glass stage video/artwork regressions, split out of AuditVideoLifecycleTest. */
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
    fun `glass stage audio cover is declared or proven original only`() {
        val declared = "https://lh3.googleusercontent.com/abc=w544-h544"
        val pairedStill = "https://i.ytimg.com/vi/mvVideo1234/hq720.jpg"
        // Audio: declared artwork wins; an unproven still is the
        // placeholder, not the cover.
        assertEquals(
            "https://lh3.googleusercontent.com/abc=w720-h720",
            GlassStageArtworkPolicy.coverUrl(
                Song("audioId1234", "t", "a", declared), 720,
            ),
        )
        assertNull(
            GlassStageArtworkPolicy.coverUrl(
                Song("audioId1234", "t", "a", pairedStill), 720,
            ),
        )
        // A paired MV shown as Audio (pending swap included) never
        // lends its own still; shown as Video it is the still.
        val pairedMv = Song(
            "mvVideo1234", "t", "a", pairedStill,
            isVideo = true, isVideoOrigin = false,
        )
        assertNull(GlassStageArtworkPolicy.coverUrl(pairedMv, 720, isVideo = false))
        assertEquals(
            "https://lh3.googleusercontent.com/abc=w720-h720",
            GlassStageArtworkPolicy.coverUrl(
                pairedMv.copy(thumbnailUrl = declared), 720, isVideo = false,
            ),
        )
        assertEquals(
            "https://i.ytimg.com/vi/mvVideo1234/maxresdefault.jpg",
            GlassStageArtworkPolicy.coverUrl(pairedMv, 1200),
        )
        // The proven original cover is the one Audio exception.
        val original = Song(
            "coverId1234", "t", "a",
            "https://i.ytimg.com/vi/coverId1234/hq720.jpg", isVideo = true,
        )
        assertEquals(
            "https://i.ytimg.com/vi/coverId1234/maxresdefault.jpg",
            GlassStageArtworkPolicy.coverUrl(original, 1200, isVideo = false),
        )
        assertEquals(
            "https://i.ytimg.com/vi/coverId1234/maxresdefault.jpg",
            GlassStageArtworkPolicy.coverUrl(
                Song(
                    "audioId1234", "t", "a",
                    "https://i.ytimg.com/vi/coverId1234/hq720.jpg",
                    thumbnailFromOriginalVideo = true,
                ),
                1200,
            ),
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
