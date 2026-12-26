package com.lilybloom.music.data.model

/** Tier of an item in the playback queue. */
enum class QueueTier {
    /** Explicitly queued by user ("Play Next", "Add to Queue", or preserved user queue). */
    USER_QUEUE,
    /** Part of the active Album, Playlist, or Artist collection context. */
    CONTEXT,
    /** Dynamically generated radio recommendations appended when context/user queue ends. */
    AUTOPLAY,
}

/** Identity of one occurrence in a live queue, independent of its timeline index. */
data class QueueEntryIdentity(
    val mediaId: String,
    val queueEntryId: String?,
    /** Zero-based occurrence among entries with the same media and queue-entry ids. */
    val occurrence: Int,
)

/** One credited artist, as YouTube Music itself states them. */
data class ArtistRef(
    val name: String,
    val browseId: String? = null,
)

/** A playable YouTube Music track. */
data class Song(
    val videoId: String,
    val title: String,
    val artist: String,
    val thumbnailUrl: String?,
    val durationText: String? = null,
    /** Browse ids lifted from the row, used by the long-press actions. */
    val artistId: String? = null,
    /** Every credited artist, each with their own channel, where the row said so. */
    val artists: List<ArtistRef> = emptyList(),
    val albumId: String? = null,
    /** Names the album page header, which [albumId] alone can't. */
    val albumName: String? = null,
    /** A music-video upload rather than the catalogue track. */
    val isVideo: Boolean = false,
    /** True for a video upload and for its manually selected catalogue match. */
    val isVideoOrigin: Boolean = isVideo,
    /** A podcast episode rather than music, by the type YouTube's own row states. */
    val isPodcast: Boolean = false,
    /** This track's identity *within one playlist*. */
    val setVideoId: String? = null,
    /** Which queue tier this track belongs to in the playback timeline. */
    val queueTier: QueueTier = QueueTier.CONTEXT,
    /** Unique, strictly immutable queue-entry identity assigned when this track enters the. */
    val queueEntryId: String? = null,
    /** The seed title of an explicitly started radio queue. */
    val radioName: String? = null,
    /** Explicit content or file URI for local device tracks or downloaded audio. */
    val localUri: String? = null,
    /** A premium rendition marker recorded by LilyBloom Music for its Downloads list. */
    val downloadFormat: String? = null,
    /** Real filesystem path backing [localUri], when MediaStore exposes one. */
    val localPath: String? = null,
    /** MediaStore timestamps used only to sort device and downloaded libraries. */
    val localDateAddedSeconds: Long? = null,
    val localDateModifiedSeconds: Long? = null,
    /** Track number within its album, from the file's own tags (`TRACK` in MediaStore. */
    val trackNumber: Int? = null,
    /** What a non-YouTube source says it can serve this recording at, as one of `LOSSLESS`. */
    val sourceQuality: String? = null,
    /** Whether a `LOSSLESS` [sourceQuality] row said it was the hi-res tier. */
    val sourceHiRes: Boolean = false,
    /** Explicit-content state from the catalogue; null when that source does not say. */
    val isExplicit: Boolean? = null,
    /** The page, collection, or feed section that put this track in the queue. */
    val playbackSource: String? = null,
    /** Where tapping [playbackSource] should return in the app. */
    val playbackSourceType: PlaybackSourceType? = null,
    /** Browse id for an album, playlist, or other source page. */
    val playbackSourceId: String? = null,
    /** Feedback token extracted from the watch-queue row's menu. */
    val feedbackToken: String? = null,
    /** YouTube stated OMV for this row. */
    val isOfficialMusicVideo: Boolean = false,
) {
    /** Legacy derived property: true if and only if [queueTier] is [QueueTier.AUTOPLAY]. */
    val fromAutoplay: Boolean get() = queueTier == QueueTier.AUTOPLAY

    /** Backward-compatibility constructor for callers passing legacy [fromAutoplay]. */
    constructor(
        videoId: String,
        title: String,
        artist: String,
        thumbnailUrl: String?,
        durationText: String? = null,
        artistId: String? = null,
        artists: List<ArtistRef> = emptyList(),
        albumId: String? = null,
        albumName: String? = null,
        isVideo: Boolean = false,
        isVideoOrigin: Boolean = isVideo,
        setVideoId: String? = null,
        fromAutoplay: Boolean,
        radioName: String? = null,
        localUri: String? = null,
        downloadFormat: String? = null,
        localPath: String? = null,
        localDateAddedSeconds: Long? = null,
        localDateModifiedSeconds: Long? = null,
        trackNumber: Int? = null,
        sourceQuality: String? = null,
        isExplicit: Boolean? = null,
        playbackSource: String? = null,
        playbackSourceType: PlaybackSourceType? = null,
        playbackSourceId: String? = null,
    ) : this(
        videoId = videoId,
        title = title,
        artist = artist,
        thumbnailUrl = thumbnailUrl,
        durationText = durationText,
        artistId = artistId,
        artists = artists,
        albumId = albumId,
        albumName = albumName,
        isVideo = isVideo,
        isVideoOrigin = isVideoOrigin,
        setVideoId = setVideoId,
        queueTier = if (fromAutoplay) QueueTier.AUTOPLAY else QueueTier.CONTEXT,
        queueEntryId = null,
        radioName = radioName,
        localUri = localUri,
        downloadFormat = downloadFormat,
        localPath = localPath,
        localDateAddedSeconds = localDateAddedSeconds,
        localDateModifiedSeconds = localDateModifiedSeconds,
        trackNumber = trackNumber,
        sourceQuality = sourceQuality,
        isExplicit = isExplicit,
        playbackSource = playbackSource,
        playbackSourceType = playbackSourceType,
        playbackSourceId = playbackSourceId,
    )
}

/** Artwork at a given pixel size. */
fun Song.artworkAt(px: Int): String? {
    val stated = thumbnailUrl?.takeIf { it.isNotBlank() }
    if (isVideo && YOUTUBE_VIDEO_ID.matches(videoId)) {
        // Video mode shows the video still: a stated audio cover must not
        // stand in for it. A stated still is upgraded in place, and a
        // local cover file still wins over a network still.
        if (stated != null && (isYouTubeThumbnailHost(stated) ||
                stated.startsWith("file:") || stated.startsWith("content:"))
        ) return stated.artworkAt(px)
        val rendition = when {
            px >= 480 -> "maxresdefault"
            px >= 240 -> "sddefault"
            else -> "hqdefault"
        }
        return "https://i.ytimg.com/vi/$videoId/$rendition.jpg"
    }
    return stated.artworkAt(px)
}

/** Audio cover only; a video still is never promoted to artwork. */
fun Song.audioArtworkAt(px: Int): String? {
    val stated = thumbnailUrl?.takeIf { it.isNotBlank() } ?: return null
    if (isYouTubeThumbnailHost(stated)) return null
    return stated.artworkAt(px)
}

private val YOUTUBE_VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")

/** Whether a row is the track the player is on, for the now-playing highlight. */
fun Song.isSameTrackAs(other: Song?): Boolean {
    other ?: return false
    return title == other.title && artist == other.artist
}

/** Which rows of one list get the now-playing highlight: the row that was played. */
fun playingRowMatcher(rows: List<Song>, current: Song?): (Song) -> Boolean {
    current ?: return { false }
    val sameId = rows.filter { it.videoId == current.videoId }
    if (sameId.isNotEmpty()) {
        val slot = current.setVideoId
        if (slot != null && sameId.any { it.setVideoId == slot }) {
            return { it.videoId == current.videoId && it.setVideoId == slot }
        }
        return { it.videoId == current.videoId }
    }
    val byName = rows.firstOrNull { it.isSameTrackAs(current) } ?: return { false }
    return { it == byName }
}

/** [Song.durationText] in milliseconds, or 0 when the row didn't state one. */
