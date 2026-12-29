package com.lilybloom.music

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Guards the restored main and upstream video engine behavior. */
class MusicVideoEngineParityTest {
    private fun source(path: String): String {
        val root = File(".").canonicalFile
        val direct = File(root, path)
        return if (direct.exists()) direct.readText() else File(root, "app/$path").readText()
    }

    private fun engine(): String = listOf(
        "MusicVideoPlayer.kt",
        "MusicVideoPolicy.kt",
        "MusicVideoResolve.kt",
        "MusicVideoLoad.kt",
        "MusicVideoOneTimeCache.kt",
        "MusicVideoSurface.kt",
        "MusicVideoSurfaceEngine.kt",
        "MusicVideoSync.kt",
    ).joinToString("\n") {
        source("src/main/java/com/lilybloom/music/ui/player/$it")
    }

    @Test
    fun `main lifecycle constants locked base and eager buffer stay restored`() {
        val text = engine()
        assertTrue(text.contains("SEEK_DRIFT_MS = 250L"))
        assertTrue(text.contains("SYNC_EVERY_MS = 100L"))
        assertTrue(text.contains("RELEASE_GRACE_MS = 10_000L"))
        assertFalse(text.contains("FIRST_FRAME_TIMEOUT_MS"))
        assertFalse(text.contains("watchdog", ignoreCase = true))
        assertTrue(text.contains("BASE_VIDEO_HEIGHT = 480"))
        assertFalse(text.contains("AUTO_HEIGHT"))
        assertTrue(text.contains("MINI_HEIGHT = 144"))
        // Deliberate eager startup policy from a8a37ae3d: playback/rebuffer
        // thresholds are 500/1_500 ms while min/max buffers stay 15/50 s.
        assertTrue(text.contains("setBufferDurationsMs(15_000, 50_000, 500, 1_500)"))
    }

    @Test
    fun `feature only budget probe race and surface gate stay removed`() {
        val text = engine()
        listOf(
            "adaptiveInitialVideoCap",
            "scheduleAdaptiveQualityUpgrade",
            "qualityUpgradeJob",
            "VideoPrefetch",
            "frameEpoch",
            "retainedVisual",
            "PLAY_BUDGET_MS",
            "probeVideo",
            "streamFitsCap",
            "surfaceAvailable",
            "VideoLifecyclePolicy",
            "MusicVideoCache",
            "NEWPIPE_DELAY_MS",
        ).forEach { assertFalse(it, text.contains(it)) }
    }

    @Test
    fun `upstream fallback order stays sequential after innerTubeX`() {
        val text = source(
            "src/main/java/com/lilybloom/music/ui/player/MusicVideoResolve.kt",
        )
        assertTrue(text.contains("VISIONOS_DELAY_MS = 750L") || engine().contains("VISIONOS_DELAY_MS = 750L"))
        assertTrue(text.indexOf("withVisionOsFallback") < text.indexOf("StreamResolver.newPipeVideo"))
        assertTrue(text.contains("e.reason !in NEWPIPE_REASONS"))
    }

    @Test
    fun `resolver keeps upstream video hints without webm ban`() {
        val text = source(
            "../shared/src/jvmSharedMain/kotlin/com/lilybloom/music/data/innertube/InnerTubeXResolver.kt",
        )
        assertTrue(
            text.contains(
                "withStreamCapabilities(allowHls = false, allowSabr = false, allowBoundedRange = true)",
            ),
        )
        assertFalse(text.contains("allowWebmVideo"))
        assertFalse(text.contains("allowProgressive = true"))
    }
    @Test
    fun `buffering returns before any drift seek`() {
        val sync = source(
            "src/main/java/com/lilybloom/music/ui/player/MusicVideoSync.kt",
        )
        val buffering = sync.indexOf("Player.STATE_BUFFERING) return")
        val driftSeek = sync.indexOf("abs(drift) > SEEK_DRIFT_MS")
        assertTrue(buffering in 0 until driftSeek)
    }
}
