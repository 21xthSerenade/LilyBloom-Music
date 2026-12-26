package com.lilybloom.music.data.model

import kotlin.test.Test
import kotlin.test.assertEquals

/** Shared model helpers: duration and artwork size hints. */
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
}
