package com.lilybloom.music

import com.lilybloom.music.ui.player.VideoPreparationSession
import com.lilybloom.music.ui.player.VideoPreparationTimeline
import com.lilybloom.music.ui.player.VideoReadiness
import com.lilybloom.music.data.settings.VideoQualityMode
import com.lilybloom.music.ui.player.effectiveVideoQualityMode
import com.lilybloom.music.ui.player.videoPreparationCap
import com.lilybloom.music.ui.player.reusableStreamCap
import com.lilybloom.music.ui.player.videoModeCeiling
import com.lilybloom.music.ui.player.sanitizeVideoDiagnostic
import com.lilybloom.music.ui.player.shouldWarmVideoRange
import com.lilybloom.music.ui.player.usableBufferProgress
import com.lilybloom.music.ui.player.videoBenchmarkStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicVideoPreparationTest {
    @Test
    fun `readiness separates candidate stream ready and rendered frame`() {
        assertTrue(VideoReadiness.CANDIDATE_FOUND.ordinal < VideoReadiness.STREAM_RESOLVED.ordinal)
        assertTrue(VideoReadiness.BUFFERING.ordinal < VideoReadiness.BUFFER_PROGRESSING.ordinal)
        assertTrue(VideoReadiness.BUFFER_PROGRESSING.ordinal < VideoReadiness.DECODER_INITIALIZED.ordinal)
        assertTrue(VideoReadiness.DECODER_INITIALIZED.ordinal < VideoReadiness.READY_TO_RENDER.ordinal)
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
        record(VideoReadiness.DECODER_INITIALIZED, "decoder-init")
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
        org.junit.Assert.assertFalse(usableBufferProgress(0L, 100L, 300L))
        org.junit.Assert.assertTrue(usableBufferProgress(0L, 300L, 600L))
        org.junit.Assert.assertTrue(usableBufferProgress(0L, 2_500L, 2_500L))
    }

    @Test
    fun `automatic height stays locked and manual quality is exact`() {
        assertEquals(480, videoModeCeiling(VideoQualityMode.OFF))
        assertEquals(480, videoModeCeiling(VideoQualityMode.DATA_SAVER))
        assertEquals(480, videoModeCeiling(VideoQualityMode.MEDIUM))
        assertEquals(480, videoModeCeiling(VideoQualityMode.HIGH))
        assertEquals(480, videoPreparationCap(VideoQualityMode.MEDIUM, null, null, 10_000L))
        assertEquals(480, videoPreparationCap(VideoQualityMode.HIGH, null, null, 1_000L))
        assertEquals(1080, videoPreparationCap(VideoQualityMode.MEDIUM, 1080, null, null))
        assertEquals(480, videoPreparationCap(VideoQualityMode.HIGH, 1080, 480, null))
    }
}

class VideoQualityPolicyTest {
    @Test
    fun `wifi and metered keep their selected fixed modes`() {
        assertEquals(VideoQualityMode.HIGH, effectiveVideoQualityMode(false, VideoQualityMode.DATA_SAVER))
        assertEquals(VideoQualityMode.OFF, effectiveVideoQualityMode(false, VideoQualityMode.HIGH, VideoQualityMode.OFF))
        assertEquals(VideoQualityMode.DATA_SAVER, effectiveVideoQualityMode(false, VideoQualityMode.HIGH, VideoQualityMode.DATA_SAVER))
        assertEquals(VideoQualityMode.MEDIUM, effectiveVideoQualityMode(false, VideoQualityMode.HIGH, VideoQualityMode.MEDIUM))
        assertEquals(VideoQualityMode.DATA_SAVER, effectiveVideoQualityMode(true, VideoQualityMode.DATA_SAVER, VideoQualityMode.HIGH))
        assertEquals(VideoQualityMode.DATA_SAVER, effectiveVideoQualityMode(null, VideoQualityMode.HIGH))
        assertEquals(VideoQualityMode.OFF, effectiveVideoQualityMode(null, VideoQualityMode.OFF))
    }

    @Test
    fun `weak network and low ram never change fixed mode`() {
        assertEquals(VideoQualityMode.HIGH, effectiveVideoQualityMode(false, VideoQualityMode.DATA_SAVER, VideoQualityMode.HIGH, lowRam = true, measuredThroughputKbps = 1_800L))
        assertEquals(VideoQualityMode.HIGH, effectiveVideoQualityMode(true, VideoQualityMode.HIGH, lowRam = true, measuredThroughputKbps = 1_800L))
    }

    @Test
    fun `preparation cap is locked in every mode`() {
        assertEquals(480, videoPreparationCap(VideoQualityMode.OFF, null, null, null))
        assertEquals(480, videoPreparationCap(VideoQualityMode.DATA_SAVER, null, null, null))
        assertEquals(480, videoPreparationCap(VideoQualityMode.MEDIUM, null, null, null))
        assertEquals(480, videoPreparationCap(VideoQualityMode.HIGH, null, null, null))
    }

}
