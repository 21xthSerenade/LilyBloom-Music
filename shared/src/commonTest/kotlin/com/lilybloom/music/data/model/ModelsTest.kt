package com.lilybloom.music.data.model

import kotlin.test.Test
import kotlin.test.assertEquals

class ModelsTest {
    @Test
    fun durationIsSharedAcrossTargets() {
        assertEquals(225_000L, "3:45".durationMillis())
        assertEquals(3_723_000L, "1:02:03".durationMillis())
        assertEquals(0L, "not-a-duration".durationMillis())
        assertEquals(0L, null.durationMillis())
    }

    @Test
    fun artworkSizeHintIsSharedAcrossTargets() {
        assertEquals(
            "https://example.test/w720-h720.jpg",
            "https://example.test/w120-h120.jpg".artworkAt(720),
        )
        assertEquals("https://example.test/cover.jpg", "https://example.test/cover.jpg".artworkAt(720))
        assertEquals(
            "https://yt3.ggpht.com/ytc/AIdro_x123=s512-c-k-c0x00ffffff-no-rj",
            "https://yt3.ggpht.com/ytc/AIdro_x123=s88-c-k-c0x00ffffff-no-rj".artworkAt(512),
        )
        assertEquals(
            "https://lh3.googleusercontent.com/a/ACg8oc=s512-c",
            "https://lh3.googleusercontent.com/a/ACg8oc=s96-c".artworkAt(512),
        )
        assertEquals(
            "https://lh3.googleusercontent.com/abc=w1200-h1200",
            "https://lh3.googleusercontent.com/abc".artworkAt(1200),
        )
        // Already at the asked rung: no second size hint may be appended.
        assertEquals(
            "https://lh3.googleusercontent.com/abc=s720",
            "https://lh3.googleusercontent.com/abc=s720".artworkAt(720),
        )
        assertEquals(
            "https://lh3.googleusercontent.com/abc=s1200",
            "https://lh3.googleusercontent.com/abc=s1200".artworkAt(1200),
        )
        assertEquals(
            "https://yt3.ggpht.com/ytc/AIdro_x123=s720-c-k-c0x00ffffff-no-rj",
            "https://yt3.ggpht.com/ytc/AIdro_x123=s720-c-k-c0x00ffffff-no-rj".artworkAt(720),
        )
        assertEquals(
            "https://lh3.googleusercontent.com/abc=w720-h720?authuser=0",
            "https://lh3.googleusercontent.com/abc?authuser=0".artworkAt(720),
        )
        assertEquals(
            "https://example.test/cover=s88.jpg",
            "https://example.test/cover=s88.jpg".artworkAt(512),
        )
        assertEquals(
            "https://notggpht.com/avatar=s88.jpg",
            "https://notggpht.com/avatar=s88.jpg".artworkAt(512),
        )
        assertEquals(
            "https://i.ytimg.com/vi/videoId1234/maxresdefault.jpg",
            "https://i.ytimg.com/vi/videoId1234/hqdefault.jpg".artworkAt(1200),
        )
        assertEquals(
            "https://i.ytimg.com/vi/videoId1234/sddefault.jpg",
            "https://i.ytimg.com/vi/videoId1234/hqdefault.jpg".artworkAt(320),
        )
        assertEquals(
            "https://i.ytimg.com/vi/videoId1234/hqdefault.jpg",
            "https://i.ytimg.com/vi/videoId1234/hqdefault.jpg".artworkAt(160),
        )
        assertEquals(
            "https://img.youtube.com/vi/videoId1234/maxresdefault.webp",
            "https://img.youtube.com/vi/videoId1234/default.webp".artworkAt(720),
        )
        assertEquals(
            "https://is1-ssl.mzstatic.com/image/thumb/Music/aa/bb/1200x1200bb.jpg",
            "https://is1-ssl.mzstatic.com/image/thumb/Music/aa/bb/300x300bb.jpg".artworkAt(1200),
        )
        assertEquals(
            "https://is1-ssl.mzstatic.com/image/thumb/Video/aa/960x540cc.jpg",
            "https://is1-ssl.mzstatic.com/image/thumb/Video/aa/320x180cc.jpg".artworkAt(960),
        )
    }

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

    @Test
    fun artworkRungIsTheSmallestThatCoversTheDrawnSize() {
        assertEquals(AVATAR_ART_PX, artworkRungFor(114))
        assertEquals(ROW_ART_PX, artworkRungFor(228))
        assertEquals(CARD_ART_PX, artworkRungFor(450))
        assertEquals(NOTIFICATION_ART_PX, artworkRungFor(600))
        assertEquals(HEADER_ART_PX, artworkRungFor(1080))
        assertEquals(PLAYER_ART_PX, artworkRungFor(1200))
        assertEquals(PLAYER_ART_PX, artworkRungFor(2400))
        assertEquals(AVATAR_ART_PX, artworkRungFor(0))
    }

    private fun album(id: String) = ShelfItem(id, "", null, null, id)
    private fun song(id: String) = ShelfItem(id, "", null, id, null)

    @Test
    fun aReorderedReleaseShelfUnderAnotherTitleIsARepeat() {
        val albums = HomeShelf("Albums & singles", (1..10).map { album("a$it") })
        val reordered = HomeShelf("New albums & singles", (10 downTo 2).map { album("a$it") } + album("b"))
        val other = HomeShelf("Charts", (1..10).map { album("c$it") } + album("a1"))
        assertEquals(listOf(other), listOf(reordered, other).withoutRepeatsOf(listOf(albums)))
        assertEquals(listOf(albums), listOf(albums, reordered).withoutRepeatsOf(emptyList()))
    }

    @Test
    fun songShelvesAndAFewSharedAlbumsAreKept() {
        val recents = HomeShelf("Recents", (1..10).map { song("s$it") })
        val listenAgain = HomeShelf("Listen again", (1..10).map { song("s$it") } + album("a1") + album("a2"))
        val albums = HomeShelf("Albums & singles", (1..10).map { album("a$it") })
        assertEquals(listOf(listenAgain), listOf(listenAgain).withoutRepeatsOf(listOf(recents, albums)))
    }
}
