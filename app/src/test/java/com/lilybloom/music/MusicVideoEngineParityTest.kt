package com.lilybloom.music

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Guards the clean upstream engine and LilyBloom Auto policy. */
class MusicVideoEngineParityTest {
    private fun source(path: String): String {
        val root = File(".").canonicalFile
        val direct = File(root, path)
        return if (direct.exists()) direct.readText() else File(root, "app/$path").readText()
    }

    private fun engine(): String = source(
        "src/main/java/com/lilybloom/music/ui/player/MusicVideoPlayer.kt",
    )

    @Test
    fun `upstream lifecycle and sync stay intact`() {
        val text = engine()
        assertTrue(text.contains("SEEK_DRIFT_MS = 450L"))
        assertTrue(text.contains("SYNC_EVERY_MS = 250L"))
        assertTrue(text.contains("SEEK_COOLDOWN_MS = 1_500L"))
        assertTrue(text.contains("RELEASE_GRACE_MS = 4_000L"))
        assertTrue(text.contains("VISIONOS_DELAY_MS = 2_000L"))
        assertFalse(text.contains("watchdog", ignoreCase = true))
        assertFalse(text.contains("setBufferDurationsMs"))
    }

    @Test
    fun `auto follows upstream heights`() {
        val text = engine()
        assertTrue(text.contains("AUTO_HEIGHT = 1080"))
        assertTrue(text.contains("METERED_HEIGHT = 480"))
    }

    @Test
    fun `old preparation layers stay deleted`() {
        val root = File(".").canonicalFile
        val playerDir = listOf(
            File(root, "src/main/java/com/lilybloom/music/ui/player"),
            File(root, "app/src/main/java/com/lilybloom/music/ui/player"),
        ).first { it.exists() }
        listOf(
            "MusicVideoLoad.kt",
            "MusicVideoOneTimeCache.kt",
            "MusicVideoPolicy.kt",
            "MusicVideoPreparation.kt",
            "MusicVideoPreparationCoordinator.kt",
            "MusicVideoResolve.kt",
            "MusicVideoSurfaceEngine.kt",
            "MusicVideoSync.kt",
        ).forEach { assertFalse(it, File(playerDir, it).exists()) }
    }

    @Test
    fun `buffering returns before any drift seek`() {
        val text = engine()
        val buffering = text.indexOf("Player.STATE_BUFFERING) return")
        val driftSeek = text.indexOf("abs(drift) > SEEK_DRIFT_MS")
        assertTrue(buffering in 0 until driftSeek)
    }
}
