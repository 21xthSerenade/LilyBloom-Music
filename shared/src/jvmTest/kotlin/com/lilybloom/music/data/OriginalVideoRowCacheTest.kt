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
}
