package com.lilybloom.music.playback

import com.lilybloom.music.data.model.ArtistRef
import com.lilybloom.music.data.model.PlaybackSourceType
import com.lilybloom.music.data.model.QueueTier
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.audioArtworkAt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicOnlyConversionTest {

    private val video = Song(
        videoId = "video",
        title = "Song (Official Video)",
        artist = "Artist",
        thumbnailUrl = null,
        isVideo = true,
        queueTier = QueueTier.USER_QUEUE,
        queueEntryId = "entry",
        radioName = "Radio",
        playbackSource = "Playlist",
        playbackSourceType = PlaybackSourceType.BROWSE,
        playbackSourceId = "PL1",
    )
    private val audio = Song(videoId = "audio", title = "Song", artist = "Artist", thumbnailUrl = null)

    @Test
    fun convertedRowIsAnOrdinaryAudioRow() {
        val converted = audio.copy(isVideoOrigin = true).asMusicOnlyOf(video)

        assertFalse(converted.isVideo)
        assertFalse(converted.isVideoOrigin)
        assertEquals("audio", converted.videoId)
        assertEquals("Song", converted.title)
    }

    @Test
    fun convertedRowKeepsTheVideosPlaceInTheQueue() {
        val converted = audio.asMusicOnlyOf(video)

        assertEquals(QueueTier.USER_QUEUE, converted.queueTier)
        assertEquals("entry", converted.queueEntryId)
        assertEquals("Radio", converted.radioName)
        assertEquals("Playlist", converted.playbackSource)
        assertEquals(PlaybackSourceType.BROWSE, converted.playbackSourceType)
        assertEquals("PL1", converted.playbackSourceId)
    }

    /** An addon row is often a bare title and artist. */
    @Test
    fun convertedRowKeepsWhatTheAudioRowDoesNotCarry() {
        val richVideo = video.copy(
            thumbnailUrl = "video-art",
            durationText = "4:00",
            artistId = "artist-id",
            artists = listOf(ArtistRef("Artist", "artist-id")),
            albumId = "album-id",
            albumName = "Album",
            isExplicit = true,
            setVideoId = "set-video",
            feedbackToken = "feedback",
        )
        val converted = audio.asMusicOnlyOf(richVideo)

        assertEquals("video-art", converted.thumbnailUrl)
        assertEquals("4:00", converted.durationText)
        assertEquals("artist-id", converted.artistId)
        assertEquals(richVideo.artists, converted.artists)
        assertEquals("album-id", converted.albumId)
        assertEquals("Album", converted.albumName)
        assertEquals(true, converted.isExplicit)
        assertEquals("set-video", converted.setVideoId)
        assertEquals("feedback", converted.feedbackToken)
    }

    @Test
    fun convertedRowArtworkFollowsTheHierarchy() {
        val originalVideo = video.copy(
            videoId = "coverId1234",
            thumbnailUrl = "https://i.ytimg.com/vi/coverId1234/hq720.jpg",
        )
        // No declared Audio artwork: the original item's thumbnail
        // is the Audio cover, proven, even as an ordinary row.
        val inherited = audio.asMusicOnlyOf(originalVideo)
        assertEquals(originalVideo.thumbnailUrl, inherited.thumbnailUrl)
        assertTrue(inherited.thumbnailFromOriginalVideo)
        assertFalse(inherited.isVideoOrigin)
        assertEquals(
            "https://i.ytimg.com/vi/coverId1234/maxresdefault.jpg",
            inherited.audioArtworkAt(1200),
        )
        // Declared Audio artwork wins over the original thumbnail.
        val declared = "https://lh3.googleusercontent.com/abc=w544-h544"
        val kept = audio.copy(thumbnailUrl = declared)
            .asMusicOnlyOf(originalVideo)
        assertEquals(declared, kept.thumbnailUrl)
        assertFalse(kept.thumbnailFromOriginalVideo)
    }
}
