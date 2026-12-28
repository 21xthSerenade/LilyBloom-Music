package com.lilybloom.music

import com.lilybloom.music.data.settings.VideoQualityMode
import com.lilybloom.music.ui.player.OneTimeVideoLifecycle
import com.lilybloom.music.ui.player.VideoPrefetchKind
import com.lilybloom.music.ui.player.VideoPrefetchState
import com.lilybloom.music.ui.player.VideoPrefetchTracker
import com.lilybloom.music.ui.player.VideoReadiness
import com.lilybloom.music.ui.player.VideoStreamKind
import com.lilybloom.music.ui.player.fullFileSpanVerifiedTotal
import com.lilybloom.music.ui.player.fullFileVerified
import com.lilybloom.music.ui.player.shouldCancelVideoPrefetch
import com.lilybloom.music.ui.player.videoPrefetchBoundBytes
import com.lilybloom.music.ui.player.videoPrefetchDecision
import com.lilybloom.music.ui.player.videoPrefetchPruneKeys
import com.lilybloom.music.ui.player.videoStreamKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoPrefetchPolicyTest {
    private fun decision(
        mode: VideoQualityMode,
        held: Int? = null,
        stepDown: Int? = null,
        kind: VideoStreamKind = VideoStreamKind.PROGRESSIVE,
    ) = videoPrefetchDecision(mode, held, stepDown, kind)

    @Test
    fun `off prefetches nothing and taps at 480`() {
        val off = decision(VideoQualityMode.OFF)
        assertEquals(VideoPrefetchKind.NONE, off.kind)
        assertEquals(480, off.cap)
    }

    @Test
    fun `low is partial and medium and high fully prepare locked 480`() {
        val low = decision(VideoQualityMode.DATA_SAVER)
        assertEquals(VideoPrefetchKind.PARTIAL, low.kind)
        assertEquals(480, low.cap)
        val medium = decision(VideoQualityMode.MEDIUM)
        assertEquals(VideoPrefetchKind.FULL_FILE, medium.kind)
        assertEquals(480, medium.cap)
        val high = decision(VideoQualityMode.HIGH)
        assertEquals(VideoPrefetchKind.FULL_FILE, high.kind)
        assertEquals(480, high.cap)
    }

    @Test
    fun `manual cap is exact and never silently upgraded`() {
        // Manual 480 in High stays 480; manual 1080 in Medium is the
        // explicit ask; a step-down ceiling still wins over both.
        assertEquals(480, decision(VideoQualityMode.HIGH, held = 480).cap)
        assertEquals(1080, decision(VideoQualityMode.MEDIUM, held = 1080).cap)
        assertEquals(
            VideoPrefetchKind.FULL_FILE,
            decision(VideoQualityMode.MEDIUM, held = 1080).kind,
        )
        assertEquals(480, decision(VideoQualityMode.HIGH, held = 1080, stepDown = 480).cap)
        assertTrue(decision(VideoQualityMode.HIGH, held = 480).manualCap)
        assertFalse(decision(VideoQualityMode.HIGH).manualCap)
    }

    @Test
    fun `segmented streams are honest in every mode`() {
        for (mode in listOf(VideoQualityMode.DATA_SAVER, VideoQualityMode.MEDIUM, VideoQualityMode.HIGH)) {
            assertEquals(
                VideoPrefetchKind.SEGMENTED,
                decision(mode, kind = VideoStreamKind.HLS).kind,
            )
            assertEquals(
                VideoPrefetchKind.SEGMENTED,
                decision(mode, kind = VideoStreamKind.DASH).kind,
            )
        }
        assertEquals(
            VideoPrefetchKind.NONE,
            decision(VideoQualityMode.OFF, kind = VideoStreamKind.HLS).kind,
        )
        assertEquals(480, decision(VideoQualityMode.HIGH, kind = VideoStreamKind.HLS).cap)
    }

    @Test
    fun `stream kind reads mime and url`() {
        assertEquals(
            VideoStreamKind.HLS,
            videoStreamKind("application/x-mpegURL", "https://x.test/v"),
        )
        assertEquals(VideoStreamKind.HLS, videoStreamKind("", "https://x.test/v.m3u8"))
        assertEquals(
            VideoStreamKind.DASH,
            videoStreamKind("application/dash+xml", "https://x.test/v"),
        )
        assertEquals(VideoStreamKind.DASH, videoStreamKind("", "https://x.test/v.mpd"))
        assertEquals(
            VideoStreamKind.PROGRESSIVE,
            videoStreamKind("video/mp4", "https://x.test/videoplayback?clen=10"),
        )
    }

    @Test
    fun `storage bound is half the pool capped at 256 MiB`() {
        val mib = 1024L * 1024
        assertEquals(256L * mib, videoPrefetchBoundBytes(512L * mib))
        assertEquals(256L * mib, videoPrefetchBoundBytes(10L * 1024 * mib))
        assertEquals(256L * mib, videoPrefetchBoundBytes(Long.MAX_VALUE))
        assertEquals(128L * mib, videoPrefetchBoundBytes(256L * mib))
        assertEquals(256L * mib, videoPrefetchBoundBytes(0L))
    }

    @Test
    fun `full file needs a completed writer and every byte`() {
        assertTrue(fullFileVerified(100L, 100L, writerCompleted = true))
        assertTrue(fullFileVerified(100L, 101L, writerCompleted = true))
        assertFalse(fullFileVerified(100L, 99L, writerCompleted = true))
        assertFalse(fullFileVerified(100L, 100L, writerCompleted = false))
        assertFalse(fullFileVerified(0L, 0L, writerCompleted = true))
    }

    @Test
    fun `readiness keeps candidate stream prepared buffer frame and full file distinct`() {
        val states = listOf(
            VideoReadiness.CANDIDATE_FOUND,
            VideoReadiness.STREAM_RESOLVED,
            VideoReadiness.PLAYER_PREPARED,
            VideoReadiness.BUFFER_READY,
            VideoReadiness.FIRST_FRAME_RENDERED,
            VideoReadiness.FULL_FILE_CACHED,
            VideoReadiness.PARTIAL_PREFETCH_CACHED,
            VideoReadiness.SEGMENTED_STREAM,
        )
        assertEquals(states.size, states.distinct().size)
        assertTrue(VideoReadiness.CANDIDATE_FOUND.ordinal < VideoReadiness.STREAM_RESOLVED.ordinal)
        assertTrue(VideoReadiness.STREAM_RESOLVED.ordinal < VideoReadiness.PLAYER_PREPARED.ordinal)
        assertTrue(VideoReadiness.PLAYER_PREPARED.ordinal < VideoReadiness.BUFFER_READY.ordinal)
        assertTrue(VideoReadiness.BUFFER_READY.ordinal < VideoReadiness.FIRST_FRAME_RENDERED.ordinal)
    }
}

class VideoPrefetchTrackerTest {
    @Test
    fun `same generation joins and only verified bytes complete it`() {
        val tracker = VideoPrefetchTracker()
        assertTrue(
            tracker.begin("mv", 480, VideoPrefetchKind.FULL_FILE, "k1", 100L),
        )
        assertEquals(VideoPrefetchState.FULL_FILE_PREFETCHING, tracker.session.state)
        // A second asker for the same generation joins, never duplicates.
        assertFalse(
            tracker.begin("mv", 480, VideoPrefetchKind.FULL_FILE, "k1", 100L),
        )
        tracker.progress("stale", 100L, 100L)
        assertEquals(0L, tracker.session.cachedBytes)
        tracker.progress("k1", 60L, 100L)
        assertEquals(60L, tracker.session.cachedBytes)
        assertFalse(tracker.session.isFullFileCached)
        // Short bytes cannot claim the full file.
        assertFalse(tracker.completeFullFile("k1", 99L, 100L))
        assertEquals(VideoPrefetchState.FAILED, tracker.session.state)
        // A failed generation restarts only when forced (a tap).
        assertFalse(
            tracker.begin("mv", 480, VideoPrefetchKind.FULL_FILE, "k1", 100L),
        )
        assertTrue(
            tracker.begin("mv", 480, VideoPrefetchKind.FULL_FILE, "k1", 100L, force = true),
        )
        assertTrue(tracker.completeFullFile("k1", 100L, 100L))
        assertTrue(tracker.session.isFullFileCached)
        // Already full: joining is a cache hit, not another writer.
        assertFalse(
            tracker.begin("mv", 480, VideoPrefetchKind.FULL_FILE, "k1", 100L, force = true),
        )
    }

    @Test
    fun `partial and segmented never claim full file`() {
        val tracker = VideoPrefetchTracker()
        assertTrue(tracker.begin("mv", 480, VideoPrefetchKind.PARTIAL, "k1", 100L))
        tracker.completePartial("k1", 100L, 100L)
        assertEquals(VideoPrefetchState.PARTIAL_CACHED, tracker.session.state)
        assertFalse(tracker.session.isFullFileCached)
        tracker.segmented("mv", 720, VideoStreamKind.HLS)
        assertEquals(VideoPrefetchState.SEGMENTED_NOT_FULL_FILE, tracker.session.state)
        assertFalse(tracker.session.isFullFileCached)
    }

    @Test
    fun `pause suspends for resume and downgrade cancels`() {
        val tracker = VideoPrefetchTracker()
        tracker.begin("mv", 720, VideoPrefetchKind.FULL_FILE, "k1", 100L)
        tracker.progress("k1", 40L, 100L)
        tracker.suspend("audio paused")
        assertEquals(VideoPrefetchState.SUSPENDED, tracker.session.state)
        assertEquals(40L, tracker.session.cachedBytes)
        // Resume reclaims the same generation and its partial bytes.
        assertTrue(tracker.begin("mv", 720, VideoPrefetchKind.FULL_FILE, "k1", 100L))
        tracker.cancel("mode downgrade")
        assertEquals(VideoPrefetchState.CANCELLED, tracker.session.state)
        assertFalse(tracker.session.isFullFileCached)
    }

    @Test
    fun `pruned generation loses its claim and orphans are selected`() {
        val tracker = VideoPrefetchTracker()
        tracker.begin("mv", 480, VideoPrefetchKind.FULL_FILE, "music-video:mv:once:1:480", 100L)
        tracker.completeFullFile("music-video:mv:once:1:480", 100L, 100L)
        tracker.pruned(listOf("music-video:other:once:1:480"))
        assertTrue(tracker.session.isFullFileCached)
        tracker.pruned(listOf("music-video:mv:once:1:480"))
        assertEquals(VideoPrefetchState.IDLE, tracker.session.state)
        assertFalse(tracker.session.isFullFileCached)

        assertEquals(
            listOf("music-video:old:once:1:720", "music-video:old:once:2:480"),
            videoPrefetchPruneKeys(
                listOf(
                    "music-video:old:once:1:720",
                    "music-video:mv:once:3:480",
                    "song-audio-key",
                    "music-video:old:once:2:480",
                    "music-video:old:once:1:720",
                ),
                keepKeys = listOf("music-video:mv:once:3:480"),
            ),
        )
    }

    @Test
    fun `span verification requires contiguous known total for cache hits`() {
        assertEquals(
            100L,
            fullFileSpanVerifiedTotal(
                listOf(50L to 50L, 0L to 50L), 100L, 0L,
                requireKnownTotal = true,
            ),
        )
        // A hole, bytes beyond the total, and an unknown total on a
        // cache hit all fail; writer EOF may use the contiguous span.
        assertEquals(
            null,
            fullFileSpanVerifiedTotal(
                listOf(0L to 40L, 60L to 40L), 100L, 0L,
                requireKnownTotal = true,
            ),
        )
        assertEquals(
            null,
            fullFileSpanVerifiedTotal(
                listOf(0L to 120L), 100L, 0L,
                requireKnownTotal = true,
            ),
        )
        assertEquals(
            null,
            fullFileSpanVerifiedTotal(
                listOf(0L to 100L), 0L, 0L,
                requireKnownTotal = true,
            ),
        )
        assertEquals(
            100L,
            fullFileSpanVerifiedTotal(listOf(0L to 100L), 0L, 0L),
        )
        assertEquals(
            100L,
            fullFileSpanVerifiedTotal(
                listOf(0L to 100L), 0L, 100L,
                requireKnownTotal = true,
            ),
        )
    }

    @Test
    fun `only running full file writer can claim completion`() {
        val tracker = VideoPrefetchTracker()
        tracker.begin("mv", 480, VideoPrefetchKind.PARTIAL, "k1", 100L)
        assertFalse(tracker.completeFullFile("k1", 100L, 100L))
        assertEquals(VideoPrefetchState.PARTIAL_PREFETCHING, tracker.session.state)
        tracker.boundExceeded("k1", 40L, 100L)
        assertEquals(VideoPrefetchState.BOUND_EXCEEDED, tracker.session.state)
        assertFalse(tracker.session.isFullFileCached)
        assertFalse(tracker.completeFullFile("k1", 100L, 100L))

        tracker.segmented("mv", 720, VideoStreamKind.DASH)
        assertFalse(tracker.completeFullFile("k1", 100L, 100L))
        assertEquals(VideoPrefetchState.SEGMENTED_NOT_FULL_FILE, tracker.session.state)

        // Superseded writer: its key no longer owns the session.
        tracker.begin("mv", 480, VideoPrefetchKind.FULL_FILE, "old", 100L)
        tracker.begin("next", 480, VideoPrefetchKind.FULL_FILE, "new", 100L)
        assertFalse(tracker.completeFullFile("old", 100L, 100L))
        assertEquals(VideoPrefetchState.FULL_FILE_PREFETCHING, tracker.session.state)
        assertEquals("new", tracker.session.cacheKey)
        // Tap while the writer runs: still running, never cached.
        tracker.progress("new", 60L, 100L)
        assertTrue(tracker.session.isRunning)
        assertFalse(tracker.session.isFullFileCached)
        tracker.cancel("superseded")
        assertFalse(tracker.completeFullFile("new", 100L, 100L))
        assertEquals(VideoPrefetchState.CANCELLED, tracker.session.state)
    }

    @Test
    fun `cancel decision follows video cap and mode`() {
        assertFalse(
            shouldCancelVideoPrefetch("mv", 480, "mv", 480, VideoPrefetchKind.FULL_FILE),
        )
        assertTrue(
            shouldCancelVideoPrefetch("mv", 720, "mv", 480, VideoPrefetchKind.FULL_FILE),
        )
        assertTrue(
            shouldCancelVideoPrefetch("mv", 480, "next", 480, VideoPrefetchKind.FULL_FILE),
        )
        assertTrue(
            shouldCancelVideoPrefetch("mv", 480, "mv", 480, VideoPrefetchKind.NONE),
        )
        assertFalse(
            shouldCancelVideoPrefetch(null, 0, "mv", 480, VideoPrefetchKind.FULL_FILE),
        )
    }
}

class VideoPrefetchLifecycleTest {
    private var generation = 0
    private fun key(): String = "music-video:song:once:${++generation}:480"

    @Test
    fun `partial warm never sets full file and full survives later passes`() {
        val lifecycle = OneTimeVideoLifecycle(ttlMs = 60_000L)
        val entry = lifecycle.warmEntry("song", "480", 0L, ::key)!!
        lifecycle.warmFinished(entry.key, success = true)
        assertTrue(entry.ready)
        assertFalse(entry.fullFileCached)
        // Verified full file: a later failed partial pass cannot demote it.
        entry.fullFileCached = true
        entry.contentLength = 100L
        entry.cachedBytes = 100L
        lifecycle.warmFinished(entry.key, success = false)
        assertTrue(entry.ready)
        assertEquals(entry.key, lifecycle.ready?.key)
        lifecycle.warmSuspended(entry.key)
        assertTrue(entry.ready)
    }

    @Test
    fun `consumed full file allocates a clean successor`() {
        val lifecycle = OneTimeVideoLifecycle(ttlMs = 60_000L)
        val entry = lifecycle.warmEntry("song", "480", 0L, ::key)!!
        entry.fullFileCached = true
        entry.contentLength = 100L
        entry.cachedBytes = 100L
        lifecycle.warmFinished(entry.key, success = true)
        val load = lifecycle.begin("song", "480", 1_000L, ::key)
        assertTrue(load.consumed)
        assertTrue(load.entry.fullFileCached)
        assertFalse(load.fresh!!.fullFileCached)
        assertEquals(0L, load.fresh.cachedBytes)
    }

    @Test
    fun `prune speculative keeps the shown generation only`() {
        val lifecycle = OneTimeVideoLifecycle(ttlMs = 60_000L)
        val warmed = lifecycle.warmEntry("song", "720", 0L, ::key)!!
        lifecycle.warmFinished(warmed.key, success = true)
        val load = lifecycle.begin("song", "720", 1_000L, ::key)
        assertTrue(load.consumed)
        // Downgrade while shown: successor pruned, shown survives.
        assertEquals(
            listOf(load.fresh!!.key),
            lifecycle.pruneSpeculative(exceptKey = warmed.key),
        )
        assertEquals(warmed.key, lifecycle.active?.key)
        assertEquals(null, lifecycle.ready)
        // Skip with nothing shown: everything speculative goes.
        assertEquals(emptyList<String>(), lifecycle.pruneSpeculative(exceptKey = warmed.key))
        val background = OneTimeVideoLifecycle(ttlMs = 60_000L)
        val prepared = background.begin("song", "480", 0L, ::key).entry
        assertEquals(
            listOf(prepared.key),
            background.pruneSpeculative(exceptKey = null),
        )
        assertEquals(null, background.active)
    }
}
