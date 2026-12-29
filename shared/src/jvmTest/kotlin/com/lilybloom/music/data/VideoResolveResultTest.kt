package com.lilybloom.music.data

import com.lilybloom.music.data.model.Song
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class VideoResolveResultTest {

    @Test
    fun foundExposesSong() {
        val song = Song(
            videoId = "video",
            title = "Song",
            artist = "Artist",
            thumbnailUrl = null,
            isVideo = true,
            isOfficialMusicVideo = true,
        )
        assertEquals(song, VideoResolveResult.Found(song).songOrNull)
    }

    @Test
    fun failureIsDistinctFromNotFound() {
        assertNull(VideoResolveResult.NotFound.songOrNull)
        assertNull(VideoResolveResult.Failed(VersionLookupMiss.TRANSIENT).songOrNull)
        assertEquals(
            VersionLookupMiss.TRANSIENT,
            (VideoResolveResult.Failed(VersionLookupMiss.TRANSIENT) as VideoResolveResult.Failed).miss,
        )
    }
}
