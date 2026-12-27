package com.lilybloom.music.data.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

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
        // Cropped height is what stays sharp: 480 needs sddefault (480 tall),
        // a wide video card needs maxresdefault (720 tall), never sd for a row.
        assertEquals(
            "https://i.ytimg.com/vi/videoId1234/sddefault.jpg",
            "https://i.ytimg.com/vi/videoId1234/maxresdefault.jpg".artworkAt(480),
        )
        assertEquals(
            "https://i.ytimg.com/vi/videoId1234/maxresdefault.jpg",
            "https://i.ytimg.com/vi/videoId1234/hqdefault.jpg".artworkAt(768),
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
            "https://i.ytimg.com/vi/videoId1234/hqdefault.jpg",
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
        // The original video item's own still is its Audio cover.
        assertEquals(
            "https://i.ytimg.com/vi/videoId1234/maxresdefault.jpg",
            stated.audioArtworkAt(1200),
        )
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

    private val declaredCover = "https://lh3.googleusercontent.com/abc=w544-h544"
    private val originalStill = "https://i.ytimg.com/vi/coverId1234/hq720.jpg"
    private val pairedMvStill = "https://i.ytimg.com/vi/mvVideo1234/hq720.jpg"

    @Test
    fun declaredAudioArtworkWinsInAudio() {
        val audio = Song("audioId1234", "t", "a", declaredCover)
        val originalVideo = Song(
            "coverId1234", "t", "a", originalStill, isVideo = true,
        )
        // Conversion from the original item never replaces the cover.
        val converted = audio.withAudioArtworkHierarchy(originalVideo)
        assertEquals(declaredCover, converted.thumbnailUrl)
        assertFalse(converted.thumbnailFromOriginalVideo)
        assertEquals(
            "https://lh3.googleusercontent.com/abc=w720-h720",
            converted.audioArtworkAt(720),
        )
        // Carried onto the paired MV row, it is still the Audio cover,
        // while the video picture remains the MV still.
        val mv = Song("mvVideo1234", "t", "a", pairedMvStill, isVideo = true)
            .withVideoArtworkHierarchy(audio)
        assertEquals(declaredCover, mv.thumbnailUrl)
        assertEquals(
            "https://lh3.googleusercontent.com/abc=w720-h720",
            mv.audioArtworkAt(720),
        )
        assertEquals(
            "https://i.ytimg.com/vi/mvVideo1234/maxresdefault.jpg",
            mv.artworkAt(1200),
        )
    }

    @Test
    fun originalCoverVideoItemWithoutAudioArtworkUsesItsThumbnailInAudio() {
        val originalVideo = Song(
            "coverId1234", "t", "a", originalStill, isVideo = true,
        )
        // The original item itself, heard in Audio.
        assertEquals(
            "https://i.ytimg.com/vi/coverId1234/maxresdefault.jpg",
            originalVideo.audioArtworkAt(1200),
        )
        // Its audio counterpart states no cover: the original
        // thumbnail becomes the Audio cover, proven as such.
        val audio = Song("audioId1234", "t", "a", null)
        val converted = audio.withAudioArtworkHierarchy(originalVideo)
        assertEquals(originalStill, converted.thumbnailUrl)
        assertTrue(converted.thumbnailFromOriginalVideo)
        assertEquals(
            "https://i.ytimg.com/vi/coverId1234/maxresdefault.jpg",
            converted.audioArtworkAt(1200),
        )
        // Even when the original row stated no thumbnail at all, its
        // own still is synthesized from its identity.
        val bare = audio.withAudioArtworkHierarchy(
            originalVideo.copy(thumbnailUrl = null),
        )
        assertEquals(
            "https://i.ytimg.com/vi/coverId1234/maxresdefault.jpg",
            bare.audioArtworkAt(720),
        )
    }

    @Test
    fun pairedMvThumbnailNeverOverwritesDeclaredAudioArtwork() {
        val audio = Song("audioId1234", "t", "a", declaredCover)
        // Id-only swap to the paired MV and back: declared rides both
        // ways, the MV still never lands on the Audio row.
        val mv = audio.versionSwapTarget("mvVideo1234", targetIsVideo = true)
        assertEquals(declaredCover, mv.thumbnailUrl)
        val back = mv.versionSwapTarget("audioId1234", targetIsVideo = false)
        assertEquals(declaredCover, back.thumbnailUrl)
        assertFalse(back.thumbnailFromOriginalVideo)
        assertEquals(
            "https://lh3.googleusercontent.com/abc=w720-h720",
            back.audioArtworkAt(720),
        )
        // A counterpart row stating only the MV still does not
        // displace the declared cover either.
        val counterpart = Song("mvVideo1234", "t", "a", pairedMvStill, isVideo = true)
        assertEquals(
            declaredCover,
            counterpart.withVideoArtworkHierarchy(audio).thumbnailUrl,
        )
    }

    @Test
    fun pairedMvOwnStillIsNotProvenOriginalCover() {
        // A paired MV (not the original item) stating its own still:
        // that still is the video picture, never the Audio cover.
        val pairedMv = Song(
            "mvVideo1234", "t", "a", pairedMvStill,
            isVideo = true, isVideoOrigin = false,
        )
        assertNull(pairedMv.audioArtworkAt(720))
        assertEquals(
            "https://i.ytimg.com/vi/mvVideo1234/maxresdefault.jpg",
            pairedMv.artworkAt(1200),
        )
        // Converting to Audio from the paired MV promotes neither its
        // stated still nor a still synthesized from its identity.
        val audio = Song("audioId1234", "t", "a", null)
        val converted = audio.withAudioArtworkHierarchy(pairedMv)
        assertNull(converted.thumbnailUrl)
        assertFalse(converted.thumbnailFromOriginalVideo)
        assertNull(converted.audioArtworkAt(720))
        val bare = audio.withAudioArtworkHierarchy(
            pairedMv.copy(thumbnailUrl = null),
        )
        assertNull(bare.thumbnailUrl)
        assertFalse(bare.thumbnailFromOriginalVideo)
        assertNull(bare.audioArtworkAt(720))
        // Declared artwork and a proven original still carried on the
        // paired row remain the Audio cover.
        assertEquals(
            "https://lh3.googleusercontent.com/abc=w720-h720",
            pairedMv.copy(thumbnailUrl = declaredCover).audioArtworkAt(720),
        )
        assertEquals(
            "https://i.ytimg.com/vi/coverId1234/maxresdefault.jpg",
            pairedMv.copy(
                thumbnailUrl = originalStill,
                thumbnailFromOriginalVideo = true,
            ).audioArtworkAt(1200),
        )
    }

    @Test
    fun unknownNormalAudioWithoutDeclaredCoverIsPlaceholderUnlessProven() {
        // A still on an unknown normal audio row proves nothing, even
        // when it names the row itself: placeholder.
        val ownStill = Song(
            "audioId1234", "t", "a",
            "https://i.ytimg.com/vi/audioId1234/hq720.jpg",
        )
        assertNull(ownStill.audioArtworkAt(720))
        val foreignStill = Song("audioId1234", "t", "a", pairedMvStill)
        assertNull(foreignStill.audioArtworkAt(720))
        assertNull(Song("audioId1234", "t", "a", null).audioArtworkAt(720))
        // Source identity proving the original-video thumbnail cover
        // is the one exception.
        val proven = foreignStill.copy(
            thumbnailUrl = originalStill,
            thumbnailFromOriginalVideo = true,
        )
        assertEquals(
            "https://i.ytimg.com/vi/coverId1234/maxresdefault.jpg",
            proven.audioArtworkAt(1200),
        )
        // An id-only swap off a paired MV drops its still to the
        // placeholder; off the original video item it is proven.
        val pairedMv = Song(
            "mvVideo1234", "t", "a", pairedMvStill,
            isVideo = true, isVideoOrigin = false,
        )
        val dropped = pairedMv.versionSwapTarget(
            "audioId1234", targetIsVideo = false,
        )
        assertNull(dropped.thumbnailUrl)
        assertNull(dropped.audioArtworkAt(720))
        val originalVideo = Song(
            "coverId1234", "t", "a", originalStill, isVideo = true,
        )
        val kept = originalVideo.versionSwapTarget(
            "audioId1234", targetIsVideo = false,
        )
        assertEquals(originalStill, kept.thumbnailUrl)
        assertTrue(kept.thumbnailFromOriginalVideo)
        assertEquals(
            "https://i.ytimg.com/vi/coverId1234/maxresdefault.jpg",
            kept.audioArtworkAt(1200),
        )
    }
    @Test
    fun ownVideoItemConvertsBothWaysWithSameId() {
        val still = "https://i.ytimg.com/vi/coverId1234/hqdefault.jpg"
        val video = Song("coverId1234", "Bibideba (cover)", "Aizawa channel", still, isVideo = true)
        val audio = video.ownAudioVersion()
        assertTrue(video.isOwnVideoItem())
        assertEquals(video.videoId, audio.videoId)
        assertFalse(audio.isVideo)
        assertTrue(audio.isVideoOrigin)
        assertEquals(
            "https://i.ytimg.com/vi/coverId1234/maxresdefault.jpg",
            audio.audioArtworkAt(1200),
        )
        val shownAsAudio = Song(
            "coverId1234", "Bibideba (cover)", "Aizawa channel", still,
            isVideo = false, isVideoOrigin = false,
        )
        assertTrue(shownAsAudio.isOwnVideoItem())
        assertTrue(shownAsAudio.ownVideoVersion().isVideo)
        val catalogue = Song(
            "audioId1234", "Song", "Artist - Topic",
            "https://lh3.googleusercontent.com/cover=w544-h544",
        )
        assertFalse(catalogue.isOwnVideoItem())
        val sameIdVideo = audio.versionSwapTarget(audio.videoId, targetIsVideo = true)
        assertTrue(sameIdVideo.isVideo)
        assertTrue(sameIdVideo.isVideoOrigin)
    }

    @Test
    fun convertedAudioWithDifferentIdIsNotOwnVideoItemButKeepsCover() {
        val originalVideo = Song(
            "coverId1234", "Song", "Artist", originalStill, isVideo = true,
        )
        val catalogue = Song("audioId1234", "Song", "Artist - Topic", null)
        val converted = catalogue.withAudioArtworkHierarchy(originalVideo)
            .copy(isVideoOrigin = true)
        // The original still stays the Audio cover, proven as such,
        // but the converted row is not the video item itself:
        // showing it as Video must resolve a real counterpart.
        assertEquals(originalStill, converted.thumbnailUrl)
        assertTrue(converted.thumbnailFromOriginalVideo)
        assertEquals("coverId1234", converted.convertedFromVideoId)
        assertFalse(converted.isOwnVideoItem())
        assertEquals(
            "https://i.ytimg.com/vi/coverId1234/maxresdefault.jpg",
            converted.audioArtworkAt(1200),
        )
        // Declared Audio artwork still wins, and provenance alone
        // keeps the converted row from claiming the video item.
        val declared = Song("audioId1234", "Song", "Artist", declaredCover)
            .withAudioArtworkHierarchy(originalVideo)
            .copy(isVideoOrigin = true)
        assertEquals(declaredCover, declared.thumbnailUrl)
        assertFalse(declared.isOwnVideoItem())
        // An id-only swap to a different audio id carries the same
        // provenance; a same-id swap stays the own video item.
        val swapped = originalVideo.versionSwapTarget(
            "audioId1234", targetIsVideo = false,
        )
        assertFalse(swapped.isOwnVideoItem())
        assertEquals(originalStill, swapped.thumbnailUrl)
        assertTrue(originalVideo.ownAudioVersion().isOwnVideoItem())
    }
}
