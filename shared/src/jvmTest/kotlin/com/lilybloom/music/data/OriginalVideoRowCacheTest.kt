package com.lilybloom.music.data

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
        assertEquals(original, YtMusicRepository.resolveVideo(audio))
    }

    @Test
    fun officialVideoJoinsBothCaches() {
        val audio = song("audio-official-row", isVideo = false)
        val official = song("video-official-row", isVideo = true, official = true)

        YtMusicRepository.rememberVideoVersion(audio.videoId, official)

        assertEquals(official, YtMusicRepository.originalVideoRow(audio.videoId))
        assertEquals(official, YtMusicRepository.cachedVideoVersion(audio.videoId))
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
