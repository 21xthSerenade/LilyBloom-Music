package com.lilybloom.music.data

import com.lilybloom.music.data.innertube.Innertube
import com.lilybloom.music.data.model.Song
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OriginalVideoRowCacheTest {

    private fun song(id: String, isVideo: Boolean, official: Boolean = false) = Song(
        videoId = id,
        title = "Song",
        artist = "Artist",
        thumbnailUrl = null,
        isVideo = isVideo,
        isOfficialMusicVideo = official,
    )

    @Test
    fun nonOfficialOriginalRoundTripsOutsideOfficialCache() = runBlocking {
        val audio = song("audio-original-row", isVideo = false)
        val original = song("video-original-row", isVideo = true, official = false)

        YtMusicRepository.rememberVideoVersion(audio.videoId, original)

        assertEquals(original, YtMusicRepository.originalVideoRow(audio.videoId))
        // Official replacement cache stays OMV-only.
        assertNull(YtMusicRepository.cachedVideoVersion(audio.videoId))
        assertEquals(VideoResolveResult.Found(original), YtMusicRepository.resolveVideoResult(audio))
    }

    @Test
    fun officialOriginalDoesNotJoinEvidenceCache() {
        val audio = song("audio-official-row", isVideo = false)
        val official = song("video-official-row", isVideo = true, official = true)

        YtMusicRepository.rememberVideoVersion(audio.videoId, official)

        assertEquals(official, YtMusicRepository.originalVideoRow(audio.videoId))
        assertNull(YtMusicRepository.cachedVideoVersion(audio.videoId))
    }

    @Test
    fun automaticAudioConversionDoesNotRecordOriginalVideo() {
        val concert = song("video-concert-row", isVideo = true, official = true)
        val audio = song("audio-concert-row", isVideo = false)

        YtMusicRepository.rememberPair(
            concert,
            audio.videoId,
            recordOriginalRow = false,
        )

        assertNull(YtMusicRepository.originalVideoRow(audio.videoId))
        assertEquals(
            concert to audio.videoId,
            YtMusicRepository.versionPairFor(audio.videoId),
        )
    }

    @Test
    fun autoResolvedVerifiedVideoIsNotCachedAsOriginal() {
        val audio = song("audio-resolved-row", isVideo = false)
        val official = song("video-resolved-row", isVideo = true, official = true)

        YtMusicRepository.rememberResolvedVideoVersion(
            audio.videoId, official, evidence = "search:dominance",
        )

        // The cache carries the evidence that chose the pick.
        assertEquals(
            "search:dominance",
            YtMusicRepository.cachedVideoEvidence(audio.videoId),
        )
        // Verified OMV joins the official replacement cache and the
        // pair record, but never the original row that outranks
        // every later search.
        assertNull(YtMusicRepository.originalVideoRow(audio.videoId))
        assertEquals(official, YtMusicRepository.cachedVideoVersion(audio.videoId))
        assertEquals(
            official to audio.videoId,
            YtMusicRepository.versionPairFor(audio.videoId),
        )
    }

    @Test
    fun autoResolvedUnverifiedVideoIsCachedNowhere() {
        val audio = song("audio-unverified-row", isVideo = false)
        val unverified = song("video-unverified-row", isVideo = true, official = false)

        YtMusicRepository.rememberResolvedVideoVersion(audio.videoId, unverified)

        assertNull(YtMusicRepository.originalVideoRow(audio.videoId))
        assertNull(YtMusicRepository.cachedVideoVersion(audio.videoId))
        assertNull(YtMusicRepository.versionPairFor(audio.videoId))
        assertNull(YtMusicRepository.versionPairFor(unverified.videoId))
    }
}

class OfficialSourceCacheTest {
    @Test
    fun officialSourceNeverJoinsOfficialCache() {
        val audio = Song("audio-osm-row", "Song", "Artist", null, isVideo = false)
        val officialSource = Song(
            "video-osm-row", "Song", "Artist", null,
            isVideo = true, isOfficialMusicVideo = true, isOfficialSource = true,
        )
        YtMusicRepository.rememberResolvedVideoVersion(audio.videoId, officialSource)
        assertNull(YtMusicRepository.cachedVideoVersion(audio.videoId))
        assertNull(YtMusicRepository.cachedVideoEvidence(audio.videoId))
    }
}

class VideoEvidenceCacheTest {
    private fun song(id: String, isVideo: Boolean) = Song(
        videoId = id,
        title = "Song",
        artist = "Artist",
        thumbnailUrl = null,
        isVideo = isVideo,
        isOfficialMusicVideo = isVideo,
    )

    @Test
    fun weakEvidenceIsCachedNowhere() {
        val audio = song("audio-strict-row", isVideo = false)
        val concert = song("video-strict-row", isVideo = true)
        YtMusicRepository.rememberResolvedVideoVersion(
            audio.videoId, concert, evidence = "search:strict",
        )
        assertNull(YtMusicRepository.cachedVideoVersion(audio.videoId))
        assertNull(YtMusicRepository.versionPairFor(audio.videoId))
        assertNull(YtMusicRepository.versionPairFor(concert.videoId))
    }

    @Test
    fun positiveCacheIsSessionScoped() {
        val audio = song("audio-session-row", isVideo = false)
        val official = song("video-session-row", isVideo = true)
        val previous = Innertube.cookie
        try {
            Innertube.cookie = "session-a"
            YtMusicRepository.rememberResolvedVideoVersion(
                audio.videoId, official, evidence = "search:dominance",
            )
            assertEquals(official, YtMusicRepository.cachedVideoVersion(audio.videoId))
            Innertube.cookie = "session-b"
            assertNull(YtMusicRepository.cachedVideoVersion(audio.videoId))
            assertNull(YtMusicRepository.versionPairFor(audio.videoId))
        } finally {
            Innertube.cookie = previous
        }
    }
}
