package com.lilybloom.music

import com.lilybloom.music.data.VIDEO_MATCHER_VERSION
import com.lilybloom.music.data.model.QueueTier
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.playback.VersionTapAction
import com.lilybloom.music.playback.shouldReadDuration
import com.lilybloom.music.playback.versionTapAction
import com.lilybloom.music.ui.VersionPairState
import com.lilybloom.music.ui.decodeVersionPair
import com.lilybloom.music.ui.encodeVersionPair
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Version/video/duration playback regressions from the playback/lyrics audit. */
class AuditPlaybackLyricsTest {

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
        assertNull(decodeVersionPair(encodeVersionPair(state).replaceFirst("v=$VIDEO_MATCHER_VERSION", "v=0")))
        assertNull(decodeVersionPair("not a pair"))
        assertNull(decodeVersionPair(null))
    }

    @Test
    fun videoArtworkUsesStillAndSizesFallback() {
        val withCover = Song(
            videoId = "videoId1234",
            title = "T",
            artist = "A",
            thumbnailUrl = "https://lh3.googleusercontent.com/cover=w120-h120",
            isVideo = true,
        )
        assertEquals(
            "https://i.ytimg.com/vi/videoId1234/hqdefault.jpg",
            withCover.artworkAt(96),
        )
        val withoutCover = withCover.copy(thumbnailUrl = null)
        assertEquals(
            "https://i.ytimg.com/vi/videoId1234/hqdefault.jpg",
            withoutCover.artworkAt(96),
        )
        assertEquals(
            "https://i.ytimg.com/vi/videoId1234/maxresdefault.jpg",
            withoutCover.artworkAt(720),
        )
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
            pendingIsVideo: Boolean? = null,
            playingId: String? = "song-a",
        ) = versionTapAction(
            toVideo = true,
            shownIsVideo = shown,
            playingIsVideo = playing,
            switching = false,
            checking = false,
            pendingTargetId = pending,
            pendingIsVideo = pendingIsVideo,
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
            action(shown = false, playing = true, pending = "song-a", pendingIsVideo = true),
        )
    }

    @Test
    fun versionTapSequenceReversesPendingAudioInOneTapOnBothSurfaces() {
        // Portrait and Glass Stage share selectGlassVersion; the tap
        // decision is surface-independent, so both run this sequence.
        for (surface in listOf("Portrait", "GlassStage")) {
            fun tap(
                toVideo: Boolean,
                shown: Boolean,
                playing: Boolean,
                pending: String? = null,
                pendingIsVideo: Boolean? = null,
                playingId: String,
            ) = versionTapAction(
                toVideo = toVideo,
                shownIsVideo = shown,
                playingIsVideo = playing,
                switching = false,
                checking = false,
                pendingTargetId = pending,
                pendingIsVideo = pendingIsVideo,
                playingId = playingId,
            )
            // Audio -> Video: one tap proceeds.
            assertEquals(
                surface,
                VersionTapAction.Proceed,
                tap(true, shown = false, playing = false, playingId = "audio-a"),
            )
            // Video -> Audio: one tap proceeds.
            assertEquals(
                surface,
                VersionTapAction.Proceed,
                tap(false, shown = true, playing = true, playingId = "video-v"),
            )
            // Audio artwork is back optimistically while the Audio
            // swap is still pending and Video still plays: tapping
            // Video reverses in this tap, never Blocked.
            assertEquals(
                surface,
                VersionTapAction.ReversePendingAndProceed,
                tap(
                    true,
                    shown = false,
                    playing = true,
                    pending = "audio-a",
                    pendingIsVideo = false,
                    playingId = "video-v",
                ),
            )
            // Mirror: pending Video, tapping Audio reverses in one tap.
            assertEquals(
                surface,
                VersionTapAction.ReversePendingAndProceed,
                tap(
                    false,
                    shown = true,
                    playing = false,
                    pending = "video-v",
                    pendingIsVideo = true,
                    playingId = "audio-a",
                ),
            )
            // Repeating the pending direction stays blocked, and a
            // settled Audio -> Video tap still proceeds in one tap.
            assertEquals(
                surface,
                VersionTapAction.Blocked,
                tap(
                    false,
                    shown = false,
                    playing = true,
                    pending = "audio-a",
                    pendingIsVideo = false,
                    playingId = "video-v",
                ),
            )
            assertEquals(
                surface,
                VersionTapAction.Proceed,
                tap(true, shown = false, playing = false, playingId = "audio-a"),
            )
        }
    }
}
