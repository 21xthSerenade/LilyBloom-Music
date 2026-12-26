package com.lilybloom.music.ui.player

import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricsSource
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.declaredAudioArtworkUrl
import com.lilybloom.music.playback.ReadOnlyPlaybackPosition
import com.lilybloom.music.playback.pendingSwapLanded
import com.lilybloom.music.ui.LyricsProviderState

/** The two full-player surfaces. Classic is [Portrait] turned sideways. */
enum class PlayerSurface { Portrait, GlassStage }

/** Audio/Video switch presentation, shown only on its origin surface. */
data class VersionPresentation(
    val pending: Boolean = false,
    val checking: Boolean = false,
    val pendingIsVideo: Boolean? = null,
    val buffering: Boolean = false,
    val bufferedPercentage: Int = -1,
)

/**
 * One surface's read-only view of playback. The song is that surface's
 * displayed row; every other field is the shared playback truth.
 */
data class SurfacePlaybackSnapshot(
    val surface: PlayerSurface,
    val song: Song,
    val queue: List<Song>,
    val queueIndex: Int,
    val isPlaying: Boolean,
    val position: ReadOnlyPlaybackPosition,
    val durationMs: Long,
    val liked: Boolean,
    val version: VersionPresentation,
)

/** Commands a surface may send to the one playback owner. */
class PlaybackCommands(
    val playPause: () -> Unit,
    val next: () -> Unit,
    val previous: () -> Unit,
    val seekFraction: (Float) -> Unit,
    val jumpTo: (Int) -> Unit,
    val toggleLike: (Song) -> Unit,
    val selectVersion: (PlayerSurface, Song, Boolean) -> Unit,
)

/**
 * The row [surface] displays: an optimistic Audio/Video target belongs
 * to its origin surface only; the other surface keeps the playing row
 * until the swap actually lands in playback.
 */
fun surfaceDisplayedSong(
    surface: PlayerSurface,
    origin: PlayerSurface?,
    optimistic: Song?,
    fallback: Song,
    convertedAudioId: String?,
    convertedVideoId: String?,
    keepVideoId: String?,
    cachedAudioId: String?,
    cachedVideoId: String?,
): Song {
    if (origin != surface) return fallback
    return optimistic?.takeIf {
        it.queueEntryId == fallback.queueEntryId &&
            (it.videoId == convertedAudioId || it.videoId == convertedVideoId ||
                it.videoId == keepVideoId || it.videoId == cachedAudioId ||
                it.videoId == cachedVideoId)
    } ?: fallback
}

/**
 * A surface's row when the playing video counterpart cannot show its
 * picture: the original declared Audio cover returns, bound to the
 * same queue entry and counterpart id, so the paired MV thumbnail
 * never stands in for it. Playback identity is untouched, so the
 * video still still wins whenever the picture is available again; a
 * duplicate row elsewhere never inherits the cover.
 */
fun portraitSongWithOriginalAudioArtwork(
    displayed: Song,
    originalAudio: Song?,
    convertedVideoId: String?,
    videoUnavailable: Boolean,
): Song {
    if (!videoUnavailable || !displayed.isVideo) return displayed
    if (displayed.declaredAudioArtworkUrl() != null) return displayed
    val original = originalAudio ?: return displayed
    if (original.isVideo || original.videoId == displayed.videoId) return displayed
    if (convertedVideoId != displayed.videoId) return displayed
    if (original.queueEntryId == null ||
        original.queueEntryId != displayed.queueEntryId
    ) {
        return displayed
    }
    val declared = original.declaredAudioArtworkUrl() ?: return displayed
    return displayed.copy(
        thumbnailUrl = declared,
        thumbnailFromOriginalVideo = false,
    )
}

/**
 * Pending/checking state for [surface]; empty for the other surface.
 * Pending settles only on the target rendition of the same queue
 * entry, matching the settlement identity: a same-id row in the old
 * rendition or a duplicate entry still reads as pending.
 */
fun versionPresentationFor(
    surface: PlayerSurface,
    origin: PlayerSurface?,
    pendingIsVideo: Boolean?,
    pendingTargetId: String?,
    playingId: String?,
    checking: Boolean,
    buffering: Boolean,
    bufferedPercentage: Int,
    playingIsVideo: Boolean? = null,
    pendingQueueEntryId: String? = null,
    playingQueueEntryId: String? = null,
): VersionPresentation {
    if (origin != surface) return VersionPresentation()
    return VersionPresentation(
        pending = pendingIsVideo != null && !pendingSwapLanded(
            pendingTargetId, pendingIsVideo, playingId, playingIsVideo,
            pendingQueueEntryId, playingQueueEntryId,
        ),
        checking = checking,
        pendingIsVideo = pendingIsVideo,
        buffering = buffering,
        bufferedPercentage = if (buffering) bufferedPercentage else -1,
    )
}

/**
 * Lyrics as one identity-bound snapshot: lines, source, checked flag,
 * and provider states can never tear across tracks or surfaces.
 */
data class LyricsSnapshot(
    val documentId: String? = null,
    val queueEntryId: String? = null,
    val lines: List<LyricLine>? = null,
    val source: LyricsSource? = null,
    val checked: Boolean = false,
    val providerStates: Map<LyricsSource, LyricsProviderState> =
        LyricsSource.entries.associateWith { LyricsProviderState.NOT_FETCHED },
) {
    /**
     * This snapshot if it belongs to the playing row, else an empty one.
     * An Audio/Video pair shares its document on the same queue entry;
     * a duplicate row elsewhere never inherits it.
     */
    fun forPlaying(
        playingId: String?,
        playingEntryId: String?,
        pairOriginalId: String?,
        pairCounterpartId: String?,
        pairEntryId: String?,
    ): LyricsSnapshot {
        val document = documentId ?: return LyricsSnapshot()
        if (playingId == null) return LyricsSnapshot()
        val entryMatches = queueEntryId == null || playingEntryId == null ||
            queueEntryId == playingEntryId
        if (document == playingId && entryMatches) return this
        val pairShares = pairEntryId != null && pairEntryId == playingEntryId &&
            entryMatches &&
            ((document == pairOriginalId && playingId == pairCounterpartId) ||
                (document == pairCounterpartId && playingId == pairOriginalId))
        return if (pairShares) this else LyricsSnapshot()
    }
}
