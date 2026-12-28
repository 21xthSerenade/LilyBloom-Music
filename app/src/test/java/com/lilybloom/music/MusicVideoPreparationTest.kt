package com.lilybloom.music

import com.lilybloom.music.ui.player.VideoPreparationSession
import com.lilybloom.music.ui.player.fullPlayerCap
import com.lilybloom.music.ui.player.VideoPreparationTimeline
import com.lilybloom.music.ui.player.VideoReadiness
import com.lilybloom.music.ui.player.canActivatePrepared
import com.lilybloom.music.ui.player.reusableStreamCap
import com.lilybloom.music.ui.player.firstUsablePicture
import com.lilybloom.music.ui.player.resolveSettledStream
import com.lilybloom.music.ui.player.sanitizeVideoDiagnostic
import com.lilybloom.music.ui.player.shouldWarmVideoRange
import com.lilybloom.music.ui.player.usableBufferProgress
import com.lilybloom.music.ui.player.videoBenchmarkStats
import com.lilybloom.music.ui.player.videoPreparationLevel
import com.lilybloom.music.data.settings.VideoQualityMode
import com.lilybloom.music.ui.player.MeteredPreparationAllowance
import com.lilybloom.music.ui.player.meteredPreparationAllowance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.coroutines.runBlocking
import java.util.concurrent.atomic.AtomicInteger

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
    fun `full player reuse is exact cap only`() {
        // A stale 720p cache never shows at the locked 480p ask.
        org.junit.Assert.assertEquals(null, reusableStreamCap(listOf(720), 480, true))
        org.junit.Assert.assertEquals(480, reusableStreamCap(listOf(480, 720), 480, true))
        // An explicit held height is exact too.
        org.junit.Assert.assertEquals(null, reusableStreamCap(listOf(480), 720, true))
        org.junit.Assert.assertEquals(720, reusableStreamCap(listOf(480, 720), 720, true))
        org.junit.Assert.assertEquals(null, reusableStreamCap(listOf(360), 360, true))
        // A lone mini surface may reuse a higher cached rendition.
        org.junit.Assert.assertEquals(480, reusableStreamCap(listOf(480, 720), 144, false))
        org.junit.Assert.assertEquals(144, reusableStreamCap(listOf(144, 480), 144, false))
    }
}

class MusicVideoPreparedCapTest {
    @Test
    fun `prepared reuse requires exact cap`() {
        assertFalse(canActivatePrepared(144, 480))
        assertFalse(canActivatePrepared(480, 1080))
        assertTrue(canActivatePrepared(480, 480))
        assertFalse(canActivatePrepared(1080, 480))
    }

    @Test
    fun `usable low stream settles without fallback and second ask reuses it`() = runBlocking {
        val fallbackCalls = AtomicInteger(0)
        val found = firstUsablePicture(144) {
            fallbackCalls.incrementAndGet()
            480
        }
        assertEquals(144, found)
        assertEquals(0, fallbackCalls.get())

        val cache = mutableMapOf<Int, Int>()
        val resolveCalls = AtomicInteger(0)
        val first = resolveSettledStream(
            cached = cache[480],
            store = { stream -> cache[480] = stream },
        ) {
            resolveCalls.incrementAndGet()
            found
        }
        val second = resolveSettledStream(
            cached = cache[480],
            store = { stream -> cache[480] = stream },
        ) {
            resolveCalls.incrementAndGet()
            found
        }

        assertEquals(144, first)
        assertEquals(144, second)
        assertEquals(1, resolveCalls.get())
        assertEquals(mapOf(480 to 144), cache)
    }

    @Test
    fun `held and mini caps keep exact prepared ownership`() {
        // A warm 480p source does not silently satisfy a held 1080p ask.
        assertFalse(canActivatePrepared(480, 1080))
        assertEquals(null, reusableStreamCap(listOf(480), 1080, true))
        // A mini 144p source does not rise to the full 480p surface.
        assertFalse(canActivatePrepared(144, 480))
        assertEquals(480, reusableStreamCap(listOf(480), 480, true))
        // The lone mini ask may reuse the settled 480p cache entry.
        assertEquals(480, reusableStreamCap(listOf(480), 144, false))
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
    fun `no automatic upgrade raises the locked cap`() {
        org.junit.Assert.assertEquals(480, fullPlayerCap(null, null))
        org.junit.Assert.assertEquals(1080, fullPlayerCap(1080, null))
        org.junit.Assert.assertEquals(480, fullPlayerCap(null, 1080))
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

class MusicVideoMeteredPreparationTest {
    @Test
    fun `metered allowance stops off and limits data saver to head`() {
        assertEquals(
            MeteredPreparationAllowance.STOPPED,
            meteredPreparationAllowance(true, VideoQualityMode.OFF, foreground = false),
        )
        assertEquals(
            MeteredPreparationAllowance.HEAD_ONLY,
            meteredPreparationAllowance(true, VideoQualityMode.DATA_SAVER, foreground = false),
        )
        assertEquals(
            MeteredPreparationAllowance.FULL,
            meteredPreparationAllowance(true, VideoQualityMode.MEDIUM, foreground = false),
        )
        assertEquals(
            MeteredPreparationAllowance.FULL,
            meteredPreparationAllowance(true, VideoQualityMode.HIGH, foreground = false),
        )
    }

    @Test
    fun `unmetered and explicit tap always prepare fully`() {
        assertEquals(
            MeteredPreparationAllowance.FULL,
            meteredPreparationAllowance(false, VideoQualityMode.OFF, foreground = false),
        )
        assertEquals(
            MeteredPreparationAllowance.FULL,
            meteredPreparationAllowance(true, VideoQualityMode.OFF, foreground = true),
        )
        assertEquals(
            MeteredPreparationAllowance.FULL,
            meteredPreparationAllowance(true, VideoQualityMode.DATA_SAVER, foreground = true),
        )
    }

    @Test
    fun `unknown metering fails closed to cellular mode`() {
        assertEquals(
            MeteredPreparationAllowance.STOPPED,
            meteredPreparationAllowance(null, VideoQualityMode.OFF, foreground = false),
        )
        assertEquals(
            MeteredPreparationAllowance.HEAD_ONLY,
            meteredPreparationAllowance(null, VideoQualityMode.DATA_SAVER, foreground = false),
        )
    }
}
