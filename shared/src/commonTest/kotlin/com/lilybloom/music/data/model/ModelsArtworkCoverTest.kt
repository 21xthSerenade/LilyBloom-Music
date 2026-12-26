package com.lilybloom.music.data.model

import kotlin.test.Test
import kotlin.test.assertEquals

/** Cover rendition selection, split out of ModelsTest. */
class ModelsArtworkCoverTest {

    @Test
    fun spotifyDeezerAndTidalCoversAskForTheDrawnRung() {
        assertEquals(
            "https://i.scdn.co/image/ab67616d0000b27351e02f0c39f4a1b2c3d4e5f6a7b8c9d0",
            "https://i.scdn.co/image/ab67616d00001e0251e02f0c39f4a1b2c3d4e5f6a7b8c9d0".artworkAt(720),
        )
        assertEquals(
            "https://i.scdn.co/image/ab67616d0000485151e02f0c39f4a1b2c3d4e5f6a7b8c9d0",
            "https://i.scdn.co/image/ab67616d0000b27351e02f0c39f4a1b2c3d4e5f6a7b8c9d0".artworkAt(320),
        )
        assertEquals(
            "https://i.scdn.co/image/ab6761610000e5eb51e02f0c39f4a1b2c3d4e5f6a7b8",
            "https://i.scdn.co/image/ab6761610000e5eb51e02f0c39f4a1b2c3d4e5f6a7b8".artworkAt(720),
        )
        assertEquals(
            "https://e-cdns-images.dzcdn.net/images/cover/abc/1000x1000-000000-80-0-0.jpg",
            "https://e-cdns-images.dzcdn.net/images/cover/abc/250x250-000000-80-0-0.jpg".artworkAt(1000),
        )
        assertEquals(
            "https://resources.tidal.com/images/aa/bb/1280x720.jpg",
            "https://resources.tidal.com/images/aa/bb/320x180.jpg".artworkAt(1280),
        )
        assertEquals(
            "https://example.test/cover/250x250.jpg",
            "https://example.test/cover/250x250.jpg".artworkAt(1000),
        )
    }

    @Test
    fun anUpgradedYouTubeCoverComesBackDownForARow() {
        assertEquals(
            "https://i.ytimg.com/vi/videoId1234/hqdefault.jpg",
            "https://i.ytimg.com/vi/videoId1234/maxresdefault.jpg".artworkAt(160),
        )
        assertEquals(
            "https://i.ytimg.com/vi/videoId1234/mqdefault.jpg",
            "https://i.ytimg.com/vi/videoId1234/mqdefault.jpg".artworkAt(160),
        )
    }

    @Test
    fun aRenamedYouTubeCoverDropsTheSignatureOfTheOldOne() {
        assertEquals(
            "https://i.ytimg.com/vi/videoId1234/maxresdefault.jpg",
            "https://i.ytimg.com/vi/videoId1234/hqdefault.jpg?sqp=-oaymwEj&rs=AOn4CL".artworkAt(720),
        )
        assertEquals(
            "https://i.ytimg.com/vi/videoId1234/hqdefault.jpg?sqp=-oaymwEj&rs=AOn4CL",
            "https://i.ytimg.com/vi/videoId1234/hqdefault.jpg?sqp=-oaymwEj&rs=AOn4CL".artworkAt(160),
        )
    }

    @Test
    fun aLargeYouTubeCoverFallsBackToTheOneEveryVideoHas() {
        assertEquals(
            "https://i.ytimg.com/vi/jNQXAC9IVRw/hqdefault.jpg",
            youTubeThumbnailFallback("https://i.ytimg.com/vi/jNQXAC9IVRw/maxresdefault.jpg"),
        )
        assertEquals(
            "https://i.ytimg.com/vi/jNQXAC9IVRw/hqdefault.jpg",
            youTubeThumbnailFallback("https://i.ytimg.com/vi/jNQXAC9IVRw/sddefault.jpg"),
        )
        assertEquals(null, youTubeThumbnailFallback("https://i.ytimg.com/vi/jNQXAC9IVRw/hqdefault.jpg"))
        assertEquals(null, youTubeThumbnailFallback("https://lh3.googleusercontent.com/x=w544-h544"))
    }

    @Test
    fun aVideoSongShowsItsStillNotTheAudioCover() {
        val cover = "https://lh3.googleusercontent.com/abc=w544-h544"
        val video = Song("videoId1234", "t", "a", cover, isVideo = true)
        assertEquals(
            "https://i.ytimg.com/vi/videoId1234/maxresdefault.jpg",
            video.artworkAt(1200),
        )
        assertEquals(
            "https://i.ytimg.com/vi/videoId1234/sddefault.jpg",
            video.artworkAt(320),
        )
        // A stated still is upgraded in place, signature dropped.
        val stated = video.copy(
            thumbnailUrl = "https://i.ytimg.com/vi/videoId1234/hq720.jpg?sqp=-oaymwEj",
        )
        assertEquals(
            "https://i.ytimg.com/vi/videoId1234/maxresdefault.jpg",
            stated.artworkAt(1200),
        )
        // Audio keeps its stated cover; a local video keeps its own too.
        assertEquals(
            "https://lh3.googleusercontent.com/abc=w1200-h1200",
            video.copy(isVideo = false).artworkAt(1200),
        )
        assertEquals(
            "https://lh3.googleusercontent.com/abc=w1200-h1200",
            video.copy(videoId = "local:1").artworkAt(1200),
        )
        assertEquals(
            "file:///covers/koiiro.jpg",
            video.copy(thumbnailUrl = "file:///covers/koiiro.jpg").artworkAt(1200),
        )
        assertEquals(null, video.copy(isVideo = false, thumbnailUrl = null).artworkAt(1200))
        assertEquals("https://lh3.googleusercontent.com/abc=w1200-h1200", video.audioArtworkAt(1200))
        assertEquals(null, stated.audioArtworkAt(1200))
    }

    @Test
    fun aMissingLargeRenditionSettlesEveryRungOfThatVideo() {
        val key = youTubeThumbnailMissingKey(
            "https://i.ytimg.com/vi/jNQXAC9IVRw/maxresdefault.jpg",
        )
        assertEquals("jNQXAC9IVRw", key)
        assertEquals(
            key,
            youTubeThumbnailMissingKey(
                "https://i.ytimg.com/vi/jNQXAC9IVRw/sddefault.jpg",
            ),
        )
        assertEquals(
            key,
            youTubeThumbnailMissingKey(
                "https://i.ytimg.com/vi_webp/jNQXAC9IVRw/hq720.webp",
            ),
        )
        assertEquals(
            "https://example.test/cover.jpg",
            youTubeThumbnailMissingKey("https://example.test/cover.jpg"),
        )
    }
}
