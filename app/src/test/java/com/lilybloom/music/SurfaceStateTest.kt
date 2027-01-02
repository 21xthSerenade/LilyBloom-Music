package com.lilybloom.music

import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.model.audioArtworkAt
import com.lilybloom.music.ui.player.GLASS_ART_CACHE_EXTRA
import com.lilybloom.music.ui.player.GlassStageUiState
import com.lilybloom.music.ui.player.LyricsSnapshot
import com.lilybloom.music.ui.player.PlayerSurface
import com.lilybloom.music.ui.player.glassArtCacheKeyExtra
import com.lilybloom.music.ui.player.portraitSongWithOriginalAudioArtwork
import com.lilybloom.music.ui.player.surfaceDisplayedSong
import com.lilybloom.music.ui.player.versionPresentationFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Glass Stage and Portrait never mutate each other's displayed state. */
class SurfaceStateTest {

    private fun song(
        id: String,
        entry: String? = "e1",
        video: Boolean = false,
        thumbnail: String? = null,
    ) = Song(
        videoId = id,
        title = id,
        artist = "artist",
        thumbnailUrl = thumbnail,
        queueEntryId = entry,
        isVideo = video,
    )

    @Test
    fun optimisticRowBelongsToOriginSurfaceOnly() {
        val playing = song("audio")
        val optimistic = song("video", video = true)
        val glass = surfaceDisplayedSong(
            PlayerSurface.GlassStage, PlayerSurface.GlassStage,
            optimistic, playing, null, "video", null, null, null,
        )
        val portrait = surfaceDisplayedSong(
            PlayerSurface.Portrait, PlayerSurface.GlassStage,
            optimistic, playing, null, "video", null, null, null,
        )
        assertSame(optimistic, glass)
        assertSame(playing, portrait)
    }

    @Test
    fun optimisticRowFromAnotherQueueEntryNeverDisplays() {
        val playing = song("audio", entry = "e2")
        val optimistic = song("video", entry = "e1", video = true)
        val shown = surfaceDisplayedSong(
            PlayerSurface.Portrait, PlayerSurface.Portrait,
            optimistic, playing, null, "video", null, null, null,
        )
        assertSame(playing, shown)
    }

    @Test
    fun portraitRestoresOriginalAudioArtworkWhenVideoUnavailable() {
        val cover = "https://lh3.googleusercontent.com/abc=w544-h544"
        val original = song("audioId1234", thumbnail = cover)
        val video = song(
            "videoId1234", video = true,
            thumbnail = "https://i.ytimg.com/vi/videoId1234/hq720.jpg",
        )
        // The unavailable counterpart states no declared cover, only
        // its MV thumbnail: the declared original cover must win over
        // that still, not merely over the dark placeholder.
        assertEquals(
            "https://i.ytimg.com/vi/videoId1234/maxresdefault.jpg",
            video.audioArtworkAt(720),
        )

        val shown = portraitSongWithOriginalAudioArtwork(
            video, original, convertedVideoId = "videoId1234",
            videoUnavailable = true,
        )
        assertEquals(cover, shown.thumbnailUrl)
        assertEquals(
            "https://lh3.googleusercontent.com/abc=w720-h720",
            shown.audioArtworkAt(720),
        )
        // Playback identity is untouched, and the video still still
        // wins as artwork whenever the picture is available again.
        assertEquals("videoId1234", shown.videoId)
        assertTrue(shown.isVideo)
        assertEquals("e1", shown.queueEntryId)
        assertEquals(
            "https://i.ytimg.com/vi/videoId1234/maxresdefault.jpg",
            shown.artworkAt(1200),
        )
    }

    @Test
    fun portraitArtworkRestorationKeepsEveryOtherRowUntouched() {
        val cover = "https://lh3.googleusercontent.com/abc=w544-h544"
        val original = song("audioId1234", thumbnail = cover)
        val video = song(
            "videoId1234", video = true,
            thumbnail = "https://i.ytimg.com/vi/videoId1234/hq720.jpg",
        )
        // Available video, wrong counterpart, duplicate entry, and a
        // video row that already states an audio cover all stay as-is.
        assertSame(
            video,
            portraitSongWithOriginalAudioArtwork(
                video, original, "videoId1234", videoUnavailable = false,
            ),
        )
        assertSame(
            video,
            portraitSongWithOriginalAudioArtwork(
                video, original, "otherVideo1", videoUnavailable = true,
            ),
        )
        assertSame(
            video,
            portraitSongWithOriginalAudioArtwork(
                video, original.copy(queueEntryId = "e2"),
                "videoId1234", videoUnavailable = true,
            ),
        )
        assertSame(
            video,
            portraitSongWithOriginalAudioArtwork(
                video, null, "videoId1234", videoUnavailable = true,
            ),
        )
        val stated = video.copy(thumbnailUrl = cover)
        assertSame(
            stated,
            portraitSongWithOriginalAudioArtwork(
                stated, original, "videoId1234", videoUnavailable = true,
            ),
        )
        assertSame(
            original,
            portraitSongWithOriginalAudioArtwork(
                original, original, "audioId1234", videoUnavailable = true,
            ),
        )
    }

    @Test
    fun versionPresentationIsOriginOnly() {
        val glass = versionPresentationFor(
            PlayerSurface.GlassStage, PlayerSurface.Portrait,
            pendingIsVideo = true, pendingTargetId = "video",
            playingId = "audio", checking = true,
            buffering = true, bufferedPercentage = 40,
        )
        assertFalse(glass.pending)
        assertFalse(glass.checking)
        assertNull(glass.pendingIsVideo)
        val portrait = versionPresentationFor(
            PlayerSurface.Portrait, PlayerSurface.Portrait,
            pendingIsVideo = true, pendingTargetId = "video",
            playingId = "audio", checking = true,
            buffering = true, bufferedPercentage = 40,
        )
        assertTrue(portrait.pending)
        assertTrue(portrait.checking)
        assertEquals(40, portrait.bufferedPercentage)
    }

    @Test
    fun versionPresentationSettlesByRenditionAndQueueEntry() {
        fun presentation(
            pendingIsVideo: Boolean?,
            pendingTargetId: String?,
            playingId: String?,
            playingIsVideo: Boolean?,
            pendingEntry: String?,
            playingEntry: String?,
        ) = versionPresentationFor(
            PlayerSurface.Portrait, PlayerSurface.Portrait,
            pendingIsVideo = pendingIsVideo, pendingTargetId = pendingTargetId,
            playingId = playingId, checking = false,
            buffering = false, bufferedPercentage = -1,
            playingIsVideo = playingIsVideo,
            pendingQueueEntryId = pendingEntry,
            playingQueueEntryId = playingEntry,
        )
        // Same id, pending Video, still playing Audio: still pending.
        assertTrue(presentation(true, "same", "same", false, "e1", "e1").pending)
        // Same id and rendition on the same entry: landed.
        assertFalse(presentation(true, "same", "same", true, "e1", "e1").pending)
        assertFalse(presentation(false, "same", "same", false, "e1", "e1").pending)
        assertTrue(presentation(false, "same", "same", true, "e1", "e1").pending)
        // Duplicate entry B never settles pending A, even same id/mode.
        assertTrue(presentation(true, "same", "same", true, "entry-a", "entry-b").pending)
        assertFalse(presentation(true, "same", "same", true, "entry-a", "entry-a").pending)
        // Legacy null entry settles on id + rendition.
        assertFalse(presentation(true, "same", "same", true, null, "entry-b").pending)
        // Other origin surface stays empty.
        val glass = versionPresentationFor(
            PlayerSurface.GlassStage, PlayerSurface.Portrait,
            pendingIsVideo = true, pendingTargetId = "same",
            playingId = "same", checking = true,
            buffering = false, bufferedPercentage = -1,
            playingIsVideo = false,
            pendingQueueEntryId = "entry-a", playingQueueEntryId = "entry-b",
        )
        assertFalse(glass.pending)
        assertFalse(glass.checking)
        assertNull(glass.pendingIsVideo)
    }

    @Test
    fun lyricsSnapshotGatesStaleAndDuplicateRows() {
        val lines = listOf(LyricLine(timeMs = 0L, text = "line"))
        val snapshot = LyricsSnapshot(
            documentId = "audio", queueEntryId = "e1",
            lines = lines, checked = true,
        )
        // Same row, and the Audio/Video counterpart on the same entry.
        assertSame(
            snapshot,
            snapshot.forPlaying("audio", "e1", "audio", "video", "e1"),
        )
        assertSame(
            snapshot,
            snapshot.forPlaying("video", "e1", "audio", "video", "e1"),
        )
        // Duplicate row elsewhere and an unrelated track get nothing.
        assertNull(snapshot.forPlaying("audio", "e2", "audio", "video", "e1").lines)
        assertNull(snapshot.forPlaying("other", "e1", "audio", "video", "e1").lines)
        assertFalse(snapshot.forPlaying("other", "e1", null, null, null).checked)
    }

    @Test
    fun glassArtworkCacheKeyIsItsOwnNamespace() {
        assertEquals("glass_stage:1200", glassArtCacheKeyExtra(1200))
        assertFalse(GLASS_ART_CACHE_EXTRA.contains("player"))
    }

    @Test
    fun glassUiStateKeepsReadySubLyricsAndDropsInFlight() {
        val state = GlassStageUiState()
        state.lyricSubModeState.value = "roman"
        state.lyricSubForState.value = "doc"
        state.lyricSubLinesState.value = listOf(LyricLine(timeMs = 0L, text = "x"))
        state.onSurfaceDisposed()
        assertEquals("roman", state.lyricSubModeState.value)
        assertEquals("doc", state.lyricSubForState.value)

        state.lyricSubLoadingState.value = true
        state.onSurfaceDisposed()
        assertNull(state.lyricSubModeState.value)
        assertNull(state.lyricSubForState.value)
        assertFalse(state.lyricSubLoadingState.value)
    }

}
