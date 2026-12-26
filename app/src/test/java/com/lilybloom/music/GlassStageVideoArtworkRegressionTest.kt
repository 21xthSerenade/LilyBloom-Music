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
