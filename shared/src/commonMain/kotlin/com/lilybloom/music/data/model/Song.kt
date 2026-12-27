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
    /**
     * [thumbnailUrl] is proven to be the original video/cover item's own
     * thumbnail, inherited when this row was converted from that item.
     * Audio may use it as its cover when no declared artwork exists; an
     * unproven video still never earns this.
     */
    val thumbnailFromOriginalVideo: Boolean = false,
    /** Stated view tally, when the row carried one; null is unknown, never zero. */
    val viewCount: Long? = null,
    /**
     * YouTube stated an official-source row: label audio with static
     * art, not the music video, however plain its title reads.
     */
    val isOfficialSource: Boolean = false,
    /**
     * The video item this catalogue audio row was converted from,
     * when it is a different id. Provenance for the cover and the
     * way back; never proof this row itself is that video item.
     */
    val convertedFromVideoId: String? = null,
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

/**
 * Whether this row itself is a video item, whatever mode it is
 * shown in. A catalogue audio row converted from a different video
 * id is not that item, even though it keeps the original still as
 * its cover and the video-origin flag for the queue entry: showing
 * it as Video must resolve the real counterpart, not itself.
 */
fun Song.isOwnVideoItem(): Boolean {
    if (convertedFromVideoId != null && convertedFromVideoId != videoId) return false
    val thumbnailId = youTubeThumbnailVideoId(thumbnailUrl.orEmpty())
    if (!isVideo && thumbnailFromOriginalVideo &&
        thumbnailId != null && thumbnailId != videoId
    ) {
        return false
    }
    return isVideoOrigin || thumbnailId == videoId
}

/** This same item shown as Audio, with its own thumbnail as cover. */
fun Song.ownAudioVersion(): Song = copy(
    isVideo = false,
    isVideoOrigin = true,
    convertedFromVideoId = null,
    isOfficialMusicVideo = false,
    thumbnailFromOriginalVideo = thumbnailFromOriginalVideo ||
        youTubeThumbnailVideoId(thumbnailUrl.orEmpty()) == videoId,
)

/** This same item shown as Video. */
fun Song.ownVideoVersion(): Song = copy(
    isVideo = true,
    isVideoOrigin = true,
    convertedFromVideoId = null,
    thumbnailFromOriginalVideo = thumbnailFromOriginalVideo ||
        youTubeThumbnailVideoId(thumbnailUrl.orEmpty()) == videoId,
)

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

/**
 * Declared Audio artwork: a stated cover that is not a YouTube video
 * still. It always wins in Audio; a paired MV thumbnail never
 * overwrites it.
 */
fun Song.declaredAudioArtworkUrl(): String? =
    thumbnailUrl?.takeIf { it.isNotBlank() && !isYouTubeThumbnailHost(it) }

/**
 * Whether the stated still is proven to be the original item's own.
 * A paired MV's own still proves nothing about the original cover:
 * only a video-origin row, or a still explicitly inherited from the
 * original item, earns Audio cover status.
 */
private fun Song.hasProvenOriginalVideoThumbnail(stated: String): Boolean =
    thumbnailFromOriginalVideo ||
        (isVideo && isVideoOrigin && youTubeThumbnailVideoId(stated) == videoId)

/**
 * Audio cover, by hierarchy: declared Audio artwork first; else the
 * original cover/video item's own thumbnail when source identity
 * proves it; else nothing, so the placeholder shows. A paired MV
 * still, or a still on an unknown normal audio row, is not promoted.
 */
fun Song.audioArtworkAt(px: Int): String? {
    declaredAudioArtworkUrl()?.let { return it.artworkAt(px) }
    val stated = thumbnailUrl?.takeIf { it.isNotBlank() } ?: return null
    if (!isYouTubeThumbnailHost(stated)) return null
    if (!hasProvenOriginalVideoThumbnail(stated)) return null
    return stated.artworkAt(px)
}

/**
 * This audio counterpart's artwork against its [original] cover/video
 * item: declared Audio artwork wins untouched; with none, the
 * original item's thumbnail becomes the Audio cover, proven as such.
 */
fun Song.withAudioArtworkHierarchy(original: Song): Song {
    val converted = withAudioArtworkHierarchyRow(original)
    return if (original.videoId != videoId) {
        converted.copy(convertedFromVideoId = original.videoId)
    } else {
        converted
    }
}

private fun Song.withAudioArtworkHierarchyRow(original: Song): Song {
    if (declaredAudioArtworkUrl() != null) {
        return copy(thumbnailFromOriginalVideo = false)
    }
    original.declaredAudioArtworkUrl()?.let { declared ->
        return copy(thumbnailUrl = declared, thumbnailFromOriginalVideo = false)
    }
    val originalStill = original.thumbnailUrl
        ?.takeIf { it.isNotBlank() && isYouTubeThumbnailHost(it) }
        ?.takeIf { original.hasProvenOriginalVideoThumbnail(it) }
        ?: original.takeIf { it.isVideo && it.isVideoOrigin }?.artworkAt(NOTIFICATION_ART_PX)
            ?.takeIf { youTubeThumbnailVideoId(it) == original.videoId }
    return when {
        originalStill != null ->
            copy(thumbnailUrl = originalStill, thumbnailFromOriginalVideo = true)
        // Already carrying a proven original still: keep it.
        thumbnailFromOriginalVideo && thumbnailUrl != null &&
            isYouTubeThumbnailHost(thumbnailUrl) -> this
        else -> copy(thumbnailFromOriginalVideo = false)
    }
}

/**
 * This video counterpart's artwork against its [original] audio row:
 * declared Audio artwork is carried onto the video row, so the paired
 * MV thumbnail never overwrites it in Audio; the video picture itself
 * still comes from [artworkAt]. A proven original still is carried
 * the same way when no declared cover exists.
 */
fun Song.withVideoArtworkHierarchy(original: Song): Song {
    original.declaredAudioArtworkUrl()?.let { declared ->
        return copy(thumbnailUrl = declared, thumbnailFromOriginalVideo = false)
    }
    val originalStill = original.thumbnailUrl
        ?.takeIf { it.isNotBlank() && isYouTubeThumbnailHost(it) }
        ?.takeIf { original.hasProvenOriginalVideoThumbnail(it) }
    return if (originalStill != null) {
        copy(thumbnailUrl = originalStill, thumbnailFromOriginalVideo = true)
    } else {
        copy(thumbnailFromOriginalVideo = false)
    }
}

/**
 * The row an id-only version swap lands on. Declared Audio artwork is
 * carried across both ways, so the paired MV thumbnail never replaces
 * it; an original video item's own still is carried into Audio as its
 * proven cover; an unproven still is dropped to the placeholder.
 */
fun Song.versionSwapTarget(targetVideoId: String, targetIsVideo: Boolean): Song {
    val declared = declaredAudioArtworkUrl()
    val stated = thumbnailUrl?.takeIf { it.isNotBlank() }
    if (targetIsVideo) {
        val provenStill = stated?.takeIf {
            isYouTubeThumbnailHost(it) && hasProvenOriginalVideoThumbnail(it)
        }
        return copy(
            videoId = targetVideoId,
            isVideo = true,
            isVideoOrigin = targetVideoId == videoId && isOwnVideoItem(),
            thumbnailUrl = declared ?: provenStill ?: thumbnailUrl,
            thumbnailFromOriginalVideo = declared == null && provenStill != null,
            convertedFromVideoId = convertedFromVideoId.takeIf { targetVideoId == videoId },
        )
    }
    val provenStill = stated?.takeIf {
        isYouTubeThumbnailHost(it) && hasProvenOriginalVideoThumbnail(it)
    }
    return copy(
        videoId = targetVideoId,
        isVideo = false,
        isVideoOrigin = isVideoOrigin || provenStill != null,
        thumbnailUrl = declared ?: provenStill,
        thumbnailFromOriginalVideo = declared == null && provenStill != null,
        convertedFromVideoId = when {
            targetVideoId == videoId -> convertedFromVideoId
            isOwnVideoItem() -> videoId
            else -> convertedFromVideoId
        },
    )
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
