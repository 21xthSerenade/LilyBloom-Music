package com.lilybloom.music

import com.lilybloom.music.ui.player.VideoPreparationSession
import com.lilybloom.music.ui.player.VideoPreparationTimeline
import com.lilybloom.music.ui.player.VideoReadiness
import com.lilybloom.music.data.settings.VideoQualityMode
import com.lilybloom.music.ui.player.effectiveVideoQualityMode
import com.lilybloom.music.ui.player.videoPreparationCap
import com.lilybloom.music.ui.player.reusableStreamCap
import com.lilybloom.music.ui.player.shouldUpgradeVideo
import com.lilybloom.music.ui.player.videoModeCeiling
import com.lilybloom.music.ui.player.videoUpgradeTarget
import com.lilybloom.music.ui.player.sanitizeVideoDiagnostic
import com.lilybloom.music.ui.player.shouldWarmVideoRange
import com.lilybloom.music.ui.player.usableBufferProgress
import com.lilybloom.music.ui.player.videoBenchmarkStats
import com.lilybloom.music.ui.player.videoPreparationLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicVideoPreparationTest {
    @Test
    fun `readiness separates candidate stream ready and rendered frame`() {
        assertTrue(VideoReadiness.CANDIDATE_FOUND.ordinal < VideoReadiness.STREAM_RESOLVED.ordinal)
        assertTrue(VideoReadiness.PLAYER_READY.ordinal < VideoReadiness.READY_TO_RENDER.ordinal)
        assertTrue(VideoReadiness.READY_TO_RENDER.ordinal < VideoReadiness.FIRST_FRAME_RENDERED.ordinal)
    }

    @Test
    fun `timeline uses monotonic supplied clock and exports durations`() {
        var now = 100L
        val timeline = VideoPreparationTimeline(clock = { now })
        fun record(readiness: VideoReadiness, stage: String) {
            timeline.record(
                VideoPreparationSession(
                    trackGeneration = 7,
                    sourceVideoId = "audio",
                    officialVideoId = "official",
                    queueEntryId = "entry",
                    cap = 720,
                    readiness = readiness,
                ),
                stage,
            )
        }
        record(VideoReadiness.SEARCHING, "audio-track-start")
        now = 250L
        record(VideoReadiness.CANDIDATE_FOUND, "video-candidate-found")
        now = 900L
        record(VideoReadiness.STREAM_RESOLVED, "stream-resolved")
        now = 1_000L
        record(VideoReadiness.PREPARING_MEDIA, "prepare-start")
        now = 1_100L
        record(VideoReadiness.BUFFERING, "decoder-init")
        now = 1_400L
        record(VideoReadiness.FIRST_FRAME_RENDERED, "first-frame-rendered")

        assertEquals(150L, timeline.durationMs("audio-track-start", "video-candidate-found"))
        assertEquals(1_300L, timeline.durationMs("audio-track-start", "first-frame-rendered"))
        assertTrue(timeline.exportText().contains("candidate-to-stream-ms=650"))
    }

    @Test
    fun `new generation clears stale timeline`() {
        val timeline = VideoPreparationTimeline(clock = { 1L })
        timeline.record(VideoPreparationSession(trackGeneration = 1), "old")
        timeline.record(VideoPreparationSession(trackGeneration = 2), "new")
        assertEquals(listOf("new"), timeline.events.map { it.stage })
    }

    @Test
    fun `diagnostics redact signed urls and secrets`() {
        val clean = sanitizeVideoDiagnostic(
            "url=https://example.test/video?sig=secret token=abc cookie=xyz",
        )
        assertFalse(clean.contains("example.test"))
        assertFalse(clean.contains("abc"))
        assertFalse(clean.contains("xyz"))
    }

    @Test
    fun `benchmark median and p95 use all samples`() {
        val stats = videoBenchmarkStats((1L..20L).map { it * 100L })
        assertEquals(20, stats.count)
        assertEquals(1_050L, stats.medianMs)
        assertEquals(1_900L, stats.p95Ms)
    }
}

class MusicVideoPreparationCoordinatorTest {
    @Test
    fun `same track preparation is idempotent while job or candidate exists`() {
        val identity = com.lilybloom.music.ui.player.VideoPreparationIdentity("audio", "entry", false)
        org.junit.Assert.assertFalse(
            com.lilybloom.music.ui.player.shouldStartVideoPreparation(identity, identity, true, false),
        )
        org.junit.Assert.assertFalse(
            com.lilybloom.music.ui.player.shouldStartVideoPreparation(identity, identity, false, true),
        )
        org.junit.Assert.assertFalse(
            com.lilybloom.music.ui.player.shouldStartVideoPreparation(
                identity, identity, false, false, candidateUnavailable = true,
            ),
        )
        org.junit.Assert.assertTrue(
            com.lilybloom.music.ui.player.shouldStartVideoPreparation(
                identity,
                identity.copy(queueEntryId = "next"),
                true,
                true,
            ),
        )
    }

    @Test
    fun `stale generation or queue entry cannot apply candidate`() {
        val identity = com.lilybloom.music.ui.player.VideoPreparationIdentity("audio", "entry", false)
        org.junit.Assert.assertTrue(
            com.lilybloom.music.ui.player.isCurrentVideoPreparation(3, 3, identity, identity),
        )
        org.junit.Assert.assertFalse(
            com.lilybloom.music.ui.player.isCurrentVideoPreparation(2, 3, identity, identity),
        )
        org.junit.Assert.assertFalse(
            com.lilybloom.music.ui.player.isCurrentVideoPreparation(
                3,
                3,
                identity,
                identity.copy(queueEntryId = "other"),
            ),
        )
    }
}

class MusicVideoResolverReuseTest {
    @Test
    fun `full player reuses exact cap only and never below 480p`() {
        org.junit.Assert.assertEquals(480, reusableStreamCap(listOf(144, 360, 480, 720), 480, true))
        org.junit.Assert.assertEquals(null, reusableStreamCap(listOf(144, 360), 480, true))
        org.junit.Assert.assertEquals(null, reusableStreamCap(listOf(720), 480, true))
        org.junit.Assert.assertEquals(null, reusableStreamCap(listOf(480), 720, true))
        org.junit.Assert.assertEquals(720, reusableStreamCap(listOf(480, 720), 720, true))
        org.junit.Assert.assertEquals(null, reusableStreamCap(listOf(360), 360, true))
        // A lone mini surface may reuse a higher cached rendition.
        org.junit.Assert.assertEquals(480, reusableStreamCap(listOf(480, 720), 144, false))
        org.junit.Assert.assertEquals(144, reusableStreamCap(listOf(144, 480), 144, false))
    }
}

class MusicVideoWarmRangeTest {
    @Test
    fun `warm range follows audio with hysteresis`() {
        val should = { last: Long?, current: Long -> shouldWarmVideoRange(last, current) }
        org.junit.Assert.assertTrue(should(null, 0L))
        org.junit.Assert.assertFalse(should(30_000L, 35_000L))
        org.junit.Assert.assertTrue(should(30_000L, 42_000L))
        org.junit.Assert.assertTrue(should(60_000L, 10_000L))
    }
}

class MusicVideoSyncSettlingTest {
    @Test
    fun `sync settles once after first frame window`() {
        org.junit.Assert.assertTrue(
            com.lilybloom.music.ui.player.inVideoSyncSettling(1_000L, 1_500L),
        )
        org.junit.Assert.assertFalse(
            com.lilybloom.music.ui.player.inVideoSyncSettling(1_000L, 1_750L),
        )
        org.junit.Assert.assertTrue(
            com.lilybloom.music.ui.player.shouldSettleVideoSync(1_000L, 1_750L, -1, 4),
        )
        org.junit.Assert.assertFalse(
            com.lilybloom.music.ui.player.shouldSettleVideoSync(1_000L, 2_000L, 4, 4),
        )
    }
}

class MusicVideoWatchdogQualityTest {
    @Test
    fun `watchdog extension needs usable buffered duration`() {
        org.junit.Assert.assertFalse(usableBufferProgress(0L, 300L, 300L))
        org.junit.Assert.assertFalse(usableBufferProgress(0L, 1_500L, 1_500L))
        org.junit.Assert.assertTrue(usableBufferProgress(0L, 2_500L, 2_500L))
    }

    @Test
    fun `upgrade targets respect mode ceilings and held quality`() {
        val saver = VideoQualityMode.DATA_SAVER
        val medium = VideoQualityMode.MEDIUM
        val high = VideoQualityMode.HIGH
        org.junit.Assert.assertEquals(480, videoModeCeiling(saver))
        org.junit.Assert.assertEquals(480, videoModeCeiling(VideoQualityMode.OFF))
        org.junit.Assert.assertEquals(
            null,
            videoUpgradeTarget(VideoQualityMode.OFF, 1080, null, 480),
        )
        org.junit.Assert.assertEquals(720, videoModeCeiling(medium))
        org.junit.Assert.assertEquals(1080, videoModeCeiling(high))
        // Hemat holds 480p even when held quality is higher.
        org.junit.Assert.assertEquals(null, videoUpgradeTarget(saver, 1080, null, 480))
        org.junit.Assert.assertEquals(null, videoUpgradeTarget(saver, null, null, 480))
        // Medium rises to at most 720p.
        org.junit.Assert.assertEquals(720, videoUpgradeTarget(medium, null, null, 480))
        org.junit.Assert.assertEquals(720, videoUpgradeTarget(medium, 1080, null, 480))
        org.junit.Assert.assertEquals(null, videoUpgradeTarget(medium, 1080, null, 720))
        // High rises in steps to at most 1080p.
        org.junit.Assert.assertEquals(720, videoUpgradeTarget(high, null, null, 480))
        org.junit.Assert.assertEquals(1080, videoUpgradeTarget(high, null, null, 720))
        org.junit.Assert.assertEquals(1080, videoUpgradeTarget(high, 2160, null, 720))
        org.junit.Assert.assertEquals(null, videoUpgradeTarget(high, 2160, null, 1080))
        // Held quality below the ceiling is exact, never below the base.
        org.junit.Assert.assertEquals(600, videoUpgradeTarget(high, 600, null, 480))
        org.junit.Assert.assertEquals(null, videoUpgradeTarget(high, 360, null, 480))
        org.junit.Assert.assertEquals(null, videoUpgradeTarget(high, 480, null, 480))
        // A step-down ceiling is never crossed.
        org.junit.Assert.assertEquals(null, videoUpgradeTarget(high, 1080, 480, 480))
        org.junit.Assert.assertEquals(720, videoUpgradeTarget(high, 1080, 720, 480))
        org.junit.Assert.assertEquals(null, videoUpgradeTarget(high, 1080, 720, 720))
    }

    @Test
    fun `weak network holds current resolution instead of upgrading`() {
        org.junit.Assert.assertFalse(shouldUpgradeVideo(720, 20_000L, 1_800L, true))
        org.junit.Assert.assertFalse(shouldUpgradeVideo(720, 9_999L, 8_000L, true))
        org.junit.Assert.assertFalse(shouldUpgradeVideo(720, 20_000L, null, true))
        org.junit.Assert.assertFalse(shouldUpgradeVideo(720, 20_000L, 8_000L, false))
        org.junit.Assert.assertTrue(shouldUpgradeVideo(720, 10_000L, 5_000L, true))
        org.junit.Assert.assertFalse(shouldUpgradeVideo(1080, 20_000L, 8_000L, true))
        org.junit.Assert.assertTrue(shouldUpgradeVideo(1080, 20_000L, 10_000L, true))
    }
}

class MusicVideoResourcePolicyTest {
    @Test
    fun `resource level downgrades pause and low ram but foreground stays full`() {
        val full = com.lilybloom.music.ui.player.VideoPreparationLevel.FULL
        val warm = com.lilybloom.music.ui.player.VideoPreparationLevel.STREAM_AND_WARM
        val cache = com.lilybloom.music.ui.player.VideoPreparationLevel.CACHE_ONLY
        org.junit.Assert.assertEquals(full, videoPreparationLevel(false, true, 0L, false))
        org.junit.Assert.assertEquals(warm, videoPreparationLevel(true, true, 0L, false))
        org.junit.Assert.assertEquals(warm, videoPreparationLevel(false, false, 1_000L, false))
        org.junit.Assert.assertEquals(cache, videoPreparationLevel(false, false, 60_000L, false))
        org.junit.Assert.assertEquals(full, videoPreparationLevel(true, false, 60_000L, true))
    }
}


class VideoQualityPolicyTest {
    @Test
    fun `wifi is high and metered keeps selected mode`() {
        assertEquals(
            VideoQualityMode.HIGH,
            effectiveVideoQualityMode(false, VideoQualityMode.DATA_SAVER),
        )
        assertEquals(
            VideoQualityMode.DATA_SAVER,
            effectiveVideoQualityMode(true, VideoQualityMode.DATA_SAVER),
        )
        assertEquals(
            VideoQualityMode.MEDIUM,
            effectiveVideoQualityMode(true, VideoQualityMode.MEDIUM),
        )
        assertEquals(
            VideoQualityMode.HIGH,
            effectiveVideoQualityMode(true, VideoQualityMode.HIGH),
        )
        assertEquals(
            VideoQualityMode.DATA_SAVER,
            effectiveVideoQualityMode(null, VideoQualityMode.HIGH),
        )
        assertEquals(
            VideoQualityMode.OFF,
            effectiveVideoQualityMode(true, VideoQualityMode.OFF),
        )
        assertEquals(
            VideoQualityMode.OFF,
            effectiveVideoQualityMode(null, VideoQualityMode.OFF),
        )
        // Wi-Fi ignores the metered Off choice.
        assertEquals(
            VideoQualityMode.HIGH,
            effectiveVideoQualityMode(false, VideoQualityMode.OFF),
        )
    }

    @Test
    fun `weak network and low ram reduce high to medium`() {
        assertEquals(
            VideoQualityMode.MEDIUM,
            effectiveVideoQualityMode(false, VideoQualityMode.HIGH, measuredThroughputKbps = 1_800L),
        )
        assertEquals(
            VideoQualityMode.MEDIUM,
            effectiveVideoQualityMode(true, VideoQualityMode.HIGH, lowRam = true),
        )
        assertEquals(
            VideoQualityMode.DATA_SAVER,
            effectiveVideoQualityMode(true, VideoQualityMode.DATA_SAVER, lowRam = true),
        )
    }

    @Test
    fun `preparation base is 480p in every mode`() {
        assertEquals(480, videoPreparationCap(VideoQualityMode.HIGH, null, null, null))
        assertEquals(480, videoPreparationCap(VideoQualityMode.HIGH, 1080, null, 8_000L))
        assertEquals(480, videoPreparationCap(VideoQualityMode.HIGH, null, null, 1_800L))
        assertEquals(480, videoPreparationCap(VideoQualityMode.MEDIUM, 1080, null, null))
        assertEquals(480, videoPreparationCap(VideoQualityMode.MEDIUM, 360, null, null))
        assertEquals(480, videoPreparationCap(VideoQualityMode.DATA_SAVER, 1080, null, null))
        assertEquals(480, videoPreparationCap(VideoQualityMode.OFF, 1080, null, null))
        assertEquals(480, videoPreparationCap(VideoQualityMode.MEDIUM, null, 360, null))
    }
}
