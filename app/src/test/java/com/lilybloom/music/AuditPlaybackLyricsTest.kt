package com.lilybloom.music

import com.lilybloom.music.data.BoundedTtlCache
import com.lilybloom.music.data.VersionLookupMiss
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricTimelineMapping
import com.lilybloom.music.data.lyrics.LyricsRepository
import com.lilybloom.music.data.lyrics.LyricsTranslation
import com.lilybloom.music.data.lyrics.lyricTimelinePositionMs
import com.lilybloom.music.data.model.QueueTier
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.VersionTimeMap
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.versionLookupMissFor
import com.lilybloom.music.playback.QueueFingerprint
import com.lilybloom.music.playback.QueueFingerprintEntry
import com.lilybloom.music.playback.matches
import com.lilybloom.music.playback.matchesAnchor
import com.lilybloom.music.playback.VersionTapAction
import com.lilybloom.music.playback.serviceLyricsRecheckDue
import com.lilybloom.music.playback.serviceLyricsRetryDelayMs
import com.lilybloom.music.playback.shouldPublishSwapRejection
import com.lilybloom.music.playback.shouldReadDuration
import com.lilybloom.music.playback.versionTapAction
import com.lilybloom.music.playback.shouldRestoreSwapVolume
import com.lilybloom.music.ui.VersionPairState
import com.lilybloom.music.ui.decodeVersionPair
import com.lilybloom.music.ui.encodeVersionPair
import com.lilybloom.music.ui.lyricTimelineMapping
import com.lilybloom.music.ui.lyricsLookupKey
import com.lilybloom.music.data.lyrics.LyricsSource
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Audit regressions for version swaps, lyrics identity, and bounded caches. */
class AuditPlaybackLyricsTest {

    private fun entry(
        mediaId: String,
        entryId: String?,
        canonicalIndex: Int? = null,
        cycleId: Long? = null,
    ) = QueueFingerprintEntry(mediaId, entryId, QueueTier.CONTEXT, canonicalIndex, cycleId)

    @Test
    fun queueFingerprintDistinguishesReorderAndDuplicates() {
        val base = QueueFingerprint(
            entries = listOf(entry("aaa", "e1", 0, 7), entry("aaa", "e2", 1, 7)),
            currentIndex = 0,
            repeatMode = 0,
        )
        assertTrue(base.matches(base.copy()))
        assertFalse(
            base.matches(base.copy(entries = base.entries.reversed())),
        )
        assertFalse(
            base.matches(
                base.copy(entries = listOf(entry("aaa", "e1", 0, 8), entry("aaa", "e2", 1, 7))),
            ),
        )
        assertFalse(base.matches(base.copy(currentIndex = 1)))
    }

    @Test
    fun queueAnchorIsCheapAndStillNamesTheCurrentRow() {
        val base = QueueFingerprint(
            entries = listOf(entry("aaa", "e1", 0, 7), entry("bbb", "e2", 1, 7)),
            currentIndex = 0,
            repeatMode = 0,
        )
        assertTrue(base.matchesAnchor(2, 0, 0, entry("aaa", "e1", 0, 7)))
        // Count, position, repeat, or the current occurrence changing
        // breaks the anchor; an edit elsewhere is for the full check.
        assertFalse(base.matchesAnchor(3, 0, 0, entry("aaa", "e1", 0, 7)))
        assertFalse(base.matchesAnchor(2, 1, 0, entry("bbb", "e2", 1, 7)))
        assertFalse(base.matchesAnchor(2, 0, 1, entry("aaa", "e1", 0, 7)))
        assertFalse(base.matchesAnchor(2, 0, 0, entry("aaa", "e9", 0, 7)))
        assertFalse(base.matchesAnchor(2, 0, 0, null))
    }

    @Test
    fun onlyCurrentSwapRestoresVolumeAndPublishesRejection() {
        assertTrue(shouldRestoreSwapVolume(generation = 3, currentGeneration = 3, adopted = false))
        assertFalse(shouldRestoreSwapVolume(generation = 2, currentGeneration = 3, adopted = false))
        assertFalse(shouldRestoreSwapVolume(generation = 3, currentGeneration = 3, adopted = true))
        assertTrue(shouldPublishSwapRejection(generation = 3, currentGeneration = 3))
        assertFalse(shouldPublishSwapRejection(generation = 2, currentGeneration = 3))
    }

    @Test
    fun lyricsCacheKeyCarriesDurationAndMetadata() {
        val key = LyricsRepository.cacheKeyFor("vid", "Title", "Artist", 180_000L)
        assertEquals(key, LyricsRepository.cacheKeyFor("vid", " title ", "ARTIST", 180_900L))
        assertNotEquals(key, LyricsRepository.cacheKeyFor("vid", "Title", "Artist", 240_000L))
        assertNotEquals(key, LyricsRepository.cacheKeyFor("vid", "Other", "Artist", 180_000L))
        assertNotEquals(key, LyricsRepository.cacheKeyFor("vid2", "Title", "Artist", 180_000L))
        assertNull(LyricsRepository.cacheKeyFor("", "Title", "Artist", 180_000L))
    }

    @Test
    fun viewModelLyricsKeyCarriesDuration() {
        val sources = setOf(LyricsSource.LRCLIB)
        val order = listOf(LyricsSource.LRCLIB)
        assertNotEquals(
            lyricsLookupKey("vid", "T", "A", 180_000L, sources, order, false),
            lyricsLookupKey("vid", "T", "A", 240_000L, sources, order, false),
        )
    }

    @Test
    fun negativeLookupTtlDependsOnFailureClass() {
        assertEquals(VersionLookupMiss.NOT_FOUND, versionLookupMissFor(null))
        assertEquals(
            VersionLookupMiss.AUTH_UNAVAILABLE,
            versionLookupMissFor(IOException("HTTP 403")),
        )
        assertEquals(
            VersionLookupMiss.TRANSIENT,
            versionLookupMissFor(IOException("timeout")),
        )
        assertTrue(VersionLookupMiss.TRANSIENT.ttlMs < VersionLookupMiss.AUTH_UNAVAILABLE.ttlMs)
        assertTrue(VersionLookupMiss.AUTH_UNAVAILABLE.ttlMs < VersionLookupMiss.NOT_FOUND.ttlMs)
    }

    @Test
    fun boundedCacheEvictsLruAndExpires() {
        var now = 0L
        val cache = BoundedTtlCache<String, Int>(maxEntries = 2, nowMs = { now })
        cache.put("a", 1, ttlMs = 1_000L)
        cache.put("b", 2, ttlMs = 1_000L)
        assertEquals(1, cache.get("a"))
        cache.put("c", 3, ttlMs = 1_000L)
        assertNull(cache.get("b"))
        assertEquals(2, cache.size())
        now = 1_000L
        assertNull(cache.get("a"))
        assertEquals(0, cache.size())
    }

    @Test
    fun subLyricsIdentityIncludesTrackAndBackground() {
        val lines = listOf(LyricLine(timeMs = 1_000L, text = "same words"))
        assertEquals(
            LyricsTranslation.subLyricsIdentity("track-a", lines),
            LyricsTranslation.subLyricsIdentity("track-a", lines),
        )
        assertNotEquals(
            LyricsTranslation.subLyricsIdentity("track-a", lines),
            LyricsTranslation.subLyricsIdentity("track-b", lines),
        )
        val withBackground = listOf(
            LyricLine(
                timeMs = 1_000L,
                text = "same words",
                background = LyricLine(timeMs = 1_100L, text = "echo"),
            ),
        )
        assertNotEquals(
            LyricsTranslation.subLyricsIdentity("track-a", lines),
            LyricsTranslation.subLyricsIdentity("track-a", withBackground),
        )
    }

    @Test
    fun versionPairSurvivesEncodeDecode() {
        val original = Song(
            videoId = "video123456",
            title = "Title | Live",
            artist = "Artist",
            thumbnailUrl = "https://example.test/cover.jpg",
            durationText = "3:30",
            isVideo = true,
            setVideoId = "slot-1",
            feedbackToken = "token-1",
            queueTier = QueueTier.USER_QUEUE,
            queueEntryId = "entry-1",
        )
        val state = VersionPairState(original, counterpartId = "audio123456", generation = 4L)
        val decoded = decodeVersionPair(encodeVersionPair(state))
        assertEquals(state, decoded)
        assertTrue(decoded!!.involves("audio123456"))
        assertEquals("video123456", decoded.counterpartOf("audio123456"))
        assertNull(decodeVersionPair("not a pair"))
        assertNull(decodeVersionPair(null))
    }

    @Test
    fun lyricTimelineMappingIsExplicit() {
        assertEquals(
            LyricTimelineMapping.Identity,
            lyricTimelineMapping("a", "a", timeMap = null, measuredOffsetMs = null),
        )
        assertEquals(
            LyricTimelineMapping.Unknown,
            lyricTimelineMapping("b", "a", timeMap = null, measuredOffsetMs = null),
        )
        // Video intro runs 8s longer: 20s into the video is 12s into the lyrics.
        val offset = lyricTimelineMapping("b", "a", timeMap = null, measuredOffsetMs = -8_000L)
        assertEquals(12_000L, lyricTimelinePositionMs(20_000L, offset))
        assertEquals(0L, lyricTimelinePositionMs(5_000L, offset))

        val segments = lyricTimelineMapping(
            "b",
            "a",
            timeMap = VersionTimeMap(
                listOf(VersionTimeMap.Segment(fromStartMs = 8_000L, toStartMs = 0L, durationMs = 180_000L)),
            ),
            measuredOffsetMs = null,
        )
        assertEquals(12_000L, lyricTimelinePositionMs(20_000L, segments))
    }

    @Test
    fun videoArtworkKeepsStatedCoverAndSizesFallback() {
        val withCover = Song(
            videoId = "dQw4w9WgXcQ",
            title = "T",
            artist = "A",
            thumbnailUrl = "https://lh3.googleusercontent.com/cover=w120-h120",
            isVideo = true,
        )
        assertEquals(
            "https://lh3.googleusercontent.com/cover=w96-h96",
            withCover.artworkAt(96),
        )
        val withoutCover = withCover.copy(thumbnailUrl = null)
        assertEquals(
            "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg",
            withoutCover.artworkAt(96),
        )
        assertEquals(
            "https://i.ytimg.com/vi/dQw4w9WgXcQ/maxresdefault.jpg",
            withoutCover.artworkAt(720),
        )
    }

    @Test
    fun nullServiceLyricsRetryIsBoundedAndRechecksWhenOld() {
        assertEquals(15_000L, serviceLyricsRetryDelayMs(1))
        assertEquals(30_000L, serviceLyricsRetryDelayMs(2))
        assertEquals(60_000L, serviceLyricsRetryDelayMs(3))
        assertNull(serviceLyricsRetryDelayMs(4))
        assertFalse(serviceLyricsRecheckDue(0L, 1_000_000L))
        assertFalse(serviceLyricsRecheckDue(100_000L, 399_999L))
        assertTrue(serviceLyricsRecheckDue(100_000L, 400_000L))
    }

    @Test
    fun durationReadsEveryTickUntilThisSongSettles() {
        // Previous song's positive duration is not settled for this one.
        assertTrue(shouldReadDuration(tick = 3, durationMs = 180_000L, settledForSong = false))
        assertTrue(shouldReadDuration(tick = 3, durationMs = 0L, settledForSong = true))
        assertFalse(shouldReadDuration(tick = 3, durationMs = 180_000L, settledForSong = true))
        assertTrue(shouldReadDuration(tick = 10, durationMs = 180_000L, settledForSong = true))
    }

    @Test
    fun versionTapSurvivesStaleOptimisticLabelAndLandedPending() {
        fun action(
            shown: Boolean,
            playing: Boolean,
            pending: String? = null,
            playingId: String? = "song-a",
        ) = versionTapAction(
            toVideo = true,
            shownIsVideo = shown,
            playingIsVideo = playing,
            switching = false,
            checking = false,
            pendingTargetId = pending,
            playingId = playingId,
        )
        assertEquals(VersionTapAction.AlreadyThere, action(shown = true, playing = true))
        // Failed swap left a video label on an audio row: retry proceeds.
        assertEquals(VersionTapAction.Proceed, action(shown = true, playing = false))
        assertEquals(VersionTapAction.Proceed, action(shown = false, playing = false))
        assertEquals(
            VersionTapAction.Blocked,
            action(shown = false, playing = false, pending = "video-b"),
        )
        assertEquals(
            VersionTapAction.ClearLandedAndProceed,
            action(shown = false, playing = true, pending = "song-a"),
        )
    }
}
