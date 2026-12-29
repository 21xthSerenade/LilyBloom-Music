package com.lilybloom.music.playback

import android.net.Uri
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import androidx.core.os.bundleOf
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import com.lilybloom.music.data.model.NOTIFICATION_ART_PX
import com.lilybloom.music.data.model.PlaybackSourceType
import com.lilybloom.music.data.model.QueueTier
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.model.youTubeThumbnailFallback
import com.lilybloom.music.data.sources.SourceKind
import com.lilybloom.music.data.sources.SourceRegistry
import com.lilybloom.music.data.sources.SourceResolver
import com.lilybloom.music.data.sources.TrackMatcher
import com.lilybloom.music.download.Downloads
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/** The inverse of [toMediaItem], as far as a MediaItem can carry a [Song]. */
fun MediaItem.toSong() = Song(
    videoId = mediaId,
    title = mediaMetadata.title?.toString().orEmpty(),
    artist = mediaMetadata.artist?.toString().orEmpty(),
    // The stated thumbnail travels in extras: artworkUri is the
    // notification picture (a video still for video rows), and reading
    // it back would overwrite declared Audio artwork with that still.
    thumbnailUrl = mediaMetadata.extras?.getString(EXTRA_THUMBNAIL_URL)
        ?: mediaMetadata.artworkUri?.toString()?.let(CarArtwork::original),
    durationText = mediaMetadata.extras?.getString(EXTRA_DURATION),
    artistId = mediaMetadata.extras?.getString(EXTRA_ARTIST_ID),
    artists = mediaMetadata.extras?.artistsFromBundle() ?: emptyList(),
    albumId = mediaMetadata.extras?.getString(EXTRA_ALBUM_ID),
    albumName = mediaMetadata.albumTitle?.toString(),
    isExplicit = mediaMetadata.extras?.takeIf { it.containsKey(EXTRA_EXPLICIT) }
        ?.getBoolean(EXTRA_EXPLICIT),
    isVideo = mediaMetadata.extras?.getBoolean(EXTRA_IS_VIDEO) == true,
    isVideoOrigin = mediaMetadata.extras?.getBoolean(EXTRA_VIDEO_ORIGIN) == true ||
        mediaMetadata.extras?.getBoolean(EXTRA_IS_VIDEO) == true,
    isPodcast = mediaMetadata.extras?.getBoolean(EXTRA_IS_PODCAST) == true,
    setVideoId = mediaMetadata.extras?.getString(EXTRA_SET_VIDEO_ID),
    feedbackToken = mediaMetadata.extras?.getString(EXTRA_FEEDBACK_TOKEN),
    sourceQuality = mediaMetadata.extras?.getString(EXTRA_SOURCE_QUALITY),
    sourceHiRes = mediaMetadata.extras?.getBoolean(EXTRA_SOURCE_HI_RES) == true,
    queueTier = this.queueTier,
    queueEntryId = this.queueEntryId,
    radioName = mediaMetadata.extras?.getString(EXTRA_RADIO_NAME),
    playbackSource = mediaMetadata.extras?.getString(EXTRA_PLAYBACK_SOURCE),
    playbackSourceType = mediaMetadata.extras?.getString(EXTRA_PLAYBACK_SOURCE_TYPE)
        ?.let { runCatching { PlaybackSourceType.valueOf(it) }.getOrNull() },
    playbackSourceId = mediaMetadata.extras?.getString(EXTRA_PLAYBACK_SOURCE_ID),
    localUri = mediaMetadata.extras?.getString(EXTRA_LOCAL_URI),
    localPath = mediaMetadata.extras?.getString(EXTRA_LOCAL_PATH),
    isOfficialMusicVideo = mediaMetadata.extras?.getBoolean(EXTRA_OFFICIAL_VIDEO) == true,
    thumbnailFromOriginalVideo = mediaMetadata.extras
        ?.getBoolean(EXTRA_THUMBNAIL_FROM_ORIGINAL_VIDEO) == true,
    viewCount = mediaMetadata.extras?.getLong(EXTRA_VIEW_COUNT, -1L)
        ?.takeIf { it >= 0 },
    isOfficialSource = mediaMetadata.extras?.getBoolean(EXTRA_OFFICIAL_SOURCE) == true,
    convertedFromVideoId = mediaMetadata.extras?.getString(EXTRA_CONVERTED_FROM_VIDEO_ID),
)

internal val mediaItemTiers = java.util.Collections.synchronizedMap(java.util.WeakHashMap<MediaItem, QueueTier>())
internal val mediaItemEntryIds = java.util.Collections.synchronizedMap(java.util.WeakHashMap<MediaItem, String>())
internal val mediaItemCanonicalIndices = java.util.Collections.synchronizedMap(java.util.WeakHashMap<MediaItem, Int>())

/** @see Song.fromAutoplay */
val MediaItem.fromAutoplay: Boolean
    get() = queueTier == QueueTier.AUTOPLAY

/** @see Song.queueTier */
val MediaItem.queueTier: QueueTier
    get() {
        val tierFromExtras = when (mediaMetadata.extras?.getString(EXTRA_QUEUE_TIER)) {
            "USER_QUEUE" -> QueueTier.USER_QUEUE
            "CONTEXT" -> QueueTier.CONTEXT
            "AUTOPLAY" -> QueueTier.AUTOPLAY
            else -> if (mediaMetadata.extras?.getBoolean(EXTRA_FROM_AUTOPLAY) == true) {
                QueueTier.AUTOPLAY
            } else {
                null
            }
        }
        return tierFromExtras ?: mediaItemTiers[this] ?: QueueTier.CONTEXT
    }

/** @see Song.queueEntryId */
val MediaItem.queueEntryId: String?
    get() = mediaMetadata.extras?.getString(EXTRA_QUEUE_ENTRY_ID) ?: mediaItemEntryIds[this]

/** Public metadata keys for queue categorization and immutable queue entry identity. */
const val EXTRA_QUEUE_TIER = "lilybloom.queueTier"
const val EXTRA_QUEUE_ENTRY_ID = "lilybloom.queueEntryId"
const val EXTRA_CANONICAL_INDEX = "lilybloom.canonicalIndex"
const val EXTRA_QUEUE_REFRESH_REVISION = "lilybloom.queueRefresh.revision"
const val EXTRA_QUEUE_REFRESH_ENTRY_ID = "lilybloom.queueRefresh.entryId"
const val EXTRA_QUEUE_REFRESH_MEDIA_ID = "lilybloom.queueRefresh.mediaId"
const val EXTRA_QUEUE_REFRESH_TIER = "lilybloom.queueRefresh.tier"

/** Provenance index within the canonical collection (0-based). */
val MediaItem.canonicalIndex: Int?
    get() {
        val extras = mediaMetadata.extras
        if (extras != null && extras.containsKey(EXTRA_CANONICAL_INDEX)) {
            val idx = extras.getInt(EXTRA_CANONICAL_INDEX, -1)
            if (idx >= 0) return idx
        }
        return mediaItemCanonicalIndices[this]
    }

/** Marks a queue entry as AutoPlay's rather than the user's. */
private const val EXTRA_FROM_AUTOPLAY = "lilybloom.fromAutoplay"

/** @see Song.radioName */
private const val EXTRA_RADIO_NAME = "lilybloom.radioName"

/** @see Song.playbackSource */
private const val EXTRA_PLAYBACK_SOURCE = "lilybloom.playbackSource"
private const val EXTRA_PLAYBACK_SOURCE_TYPE = "lilybloom.playbackSourceType"
private const val EXTRA_PLAYBACK_SOURCE_ID = "lilybloom.playbackSourceId"

/** The artist and album pages this track hangs under, when they are known. */
private const val EXTRA_ARTIST_ID = "lilybloom.artistId"
private const val EXTRA_ALBUM_ID = "lilybloom.albumId"

/** @see Song.setVideoId */
const val EXTRA_SET_VIDEO_ID = "lilybloom.setVideoId"

/** @see Song.feedbackToken */
const val EXTRA_FEEDBACK_TOKEN = "lilybloom.feedbackToken"

/** @see Song.setVideoId */
val MediaItem.setVideoId: String?
    get() = mediaMetadata.extras?.getString(EXTRA_SET_VIDEO_ID)

/** @see Song.feedbackToken */
val MediaItem.feedbackToken: String?
    get() = mediaMetadata.extras?.getString(EXTRA_FEEDBACK_TOKEN)

/** @see Song.localUri */
internal const val EXTRA_LOCAL_URI = "lilybloom.localUri"

/** @see Song.localPath */
internal const val EXTRA_LOCAL_PATH = "lilybloom.localPath"

/** How long the track runs, as the row that queued it said. */
private const val EXTRA_DURATION = "lilybloom.durationText"
internal const val EXTRA_EXPLICIT = "lilybloom.explicit"

private const val EXTRA_SOURCE_QUALITY = "lilybloom.sourceQuality"
private const val EXTRA_SOURCE_HI_RES = "lilybloom.sourceHiRes"
private const val EXTRA_IS_VIDEO = "lilybloom.isVideo"
private const val EXTRA_VIDEO_ORIGIN = "lilybloom.isVideoOrigin"
private const val EXTRA_OFFICIAL_VIDEO = "lilybloom.isOfficialMusicVideo"
private const val EXTRA_THUMBNAIL_URL = "lilybloom.thumbnailUrl"
private const val EXTRA_THUMBNAIL_FROM_ORIGINAL_VIDEO =
    "lilybloom.thumbnailFromOriginalVideo"
private const val EXTRA_IS_PODCAST = "lilybloom.isPodcast"
private const val EXTRA_VIEW_COUNT = "lilybloom.viewCount"
private const val EXTRA_OFFICIAL_SOURCE = "lilybloom.isOfficialSource"
private const val EXTRA_CONVERTED_FROM_VIDEO_ID = "lilybloom.convertedFromVideoId"

/** Set only on the replacement item produced by [QualityUpgrade]. */
const val EXTRA_QUALITY_UPGRADED = "lilybloom.qualityUpgraded"

/** Whether this item was selected from a music-video row, even after conversion. */
val MediaItem.isVideoOrigin: Boolean
    get() = mediaMetadata.extras?.getBoolean(EXTRA_VIDEO_ORIGIN) == true ||
        mediaMetadata.extras?.getBoolean(EXTRA_IS_VIDEO) == true

fun MediaController.autoplaySectionStart(): Int = autoplaySectionStart(
    fromAutoplay = (0 until mediaItemCount).map { getMediaItemAt(it).fromAutoplay },
    currentIndex = currentMediaItemIndex,
)

/** Custom scheme; PlaybackService resolves the real stream URL at play time. */
/** MP4-family containers (m4a/aac/amr/wma/...) store their header or trailing metadata in. */
private val DIRECT_FILE_URI_EXTENSIONS = setOf(
    "m4a", "m4b", "m4p", "mp4", "aac", "3ga", "3gp", "3gpp",
    "alac", "amr", "awb", "wma", "aif", "aiff", "ac3", "dts",
    "dsf", "dff",
)

private fun resolvePlaybackUri(uriString: String, localPath: String?): String {
    if (localPath.isNullOrBlank() || !uriString.startsWith("content://")) return uriString
    val ext = localPath.substringAfterLast('.', "").lowercase(Locale.ROOT)
    if (ext !in DIRECT_FILE_URI_EXTENSIONS) return uriString
    val file = File(localPath)
    return if (file.exists() && file.canRead()) Uri.fromFile(file).toString() else uriString
}

/** The `&n=&a=&d=` tail every playback URI carries: what this track is. */
private fun Song.matchQuery(): String = buildString {
    append("&n=").append(Uri.encode(title))
    append("&a=").append(Uri.encode(artist))
    TrackMatcher.secondsOf(durationText)?.let { append("&d=").append(it) }
    albumName?.takeIf { it.isNotBlank() }?.let { append("&l=").append(Uri.encode(it)) }
    isExplicit?.let { append("&e=").append(if (it) "1" else "0") }
    if (isVideo) append("&m=1")
}

/** `&mix=` on every addon row, naming the mix its search answer said it is. */
private fun Song.pickedMixQuery(configId: String): String {
    if (SourceRegistry.config(configId)?.kind != SourceKind.ADDON) return ""
    return "&${SourceResolver.MIX_PARAM}=${SourceResolver.mixOf(sourceQuality)}"
}

fun Song.toMediaItem(): MediaItem {
    val sourceTrack = SourceRegistry.parseTrackKey(videoId)
    val offlineUri = localUri?.takeUnless(Downloads::isMissingLocalFile)
        ?: Downloads.verifiedSavedUri(videoId)
    val uriString = offlineUri ?: when {
        videoId.startsWith("content://") || videoId.startsWith("file://") -> videoId
        sourceTrack != null -> SourceRegistry.trackUri(sourceTrack.first, sourceTrack.second)
            .let { "$it${matchQuery()}${pickedMixQuery(sourceTrack.first)}" }
        OriginalVersion.isPinned(videoId) -> directYouTubeUri()
        else -> "lilybloom://watch?v=$videoId${matchQuery()}"
    }
    return MediaItem.Builder()
        .setMediaId(videoId)
        .setUri(resolvePlaybackUri(uriString, localPath))
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(albumName)
            .setArtworkUri(artworkAt(NOTIFICATION_ART_PX)?.let { youTubeThumbnailFallback(it) ?: it }?.toUri())
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .apply {
                if (queueTier != QueueTier.CONTEXT || queueEntryId != null || fromAutoplay ||
                    offlineUri != null || durationText != null ||
                    artistId != null || albumId != null || setVideoId != null ||
                    feedbackToken != null ||
                    isExplicit != null || isVideo || isVideoOrigin || isPodcast || radioName != null ||
                    thumbnailUrl != null || thumbnailFromOriginalVideo ||
                    viewCount != null || isOfficialSource || convertedFromVideoId != null ||
                    sourceQuality != null ||
                    playbackSource != null || playbackSourceType != null || playbackSourceId != null
                ) {
                    setExtras(
                        bundleOf(
                            EXTRA_QUEUE_TIER to queueTier.name,
                            EXTRA_QUEUE_ENTRY_ID to queueEntryId,
                            EXTRA_FROM_AUTOPLAY to fromAutoplay,
                            EXTRA_RADIO_NAME to radioName,
                            EXTRA_PLAYBACK_SOURCE to playbackSource,
                            EXTRA_PLAYBACK_SOURCE_TYPE to playbackSourceType?.name,
                            EXTRA_PLAYBACK_SOURCE_ID to playbackSourceId,
                            EXTRA_LOCAL_URI to offlineUri,
                            EXTRA_LOCAL_PATH to localPath,
                            EXTRA_DURATION to durationText,
                            EXTRA_ARTIST_ID to artistId,
                            EXTRA_ALBUM_ID to albumId,
                            EXTRA_SET_VIDEO_ID to setVideoId,
                            EXTRA_FEEDBACK_TOKEN to feedbackToken,
                            EXTRA_EXPLICIT to isExplicit,
                            EXTRA_IS_VIDEO to isVideo,
                            EXTRA_VIDEO_ORIGIN to isVideoOrigin,
                            EXTRA_OFFICIAL_VIDEO to isOfficialMusicVideo,
                            EXTRA_THUMBNAIL_URL to thumbnailUrl,
                            EXTRA_THUMBNAIL_FROM_ORIGINAL_VIDEO to
                                thumbnailFromOriginalVideo,
                            EXTRA_IS_PODCAST to isPodcast,
                            EXTRA_VIEW_COUNT to (viewCount ?: -1L),
                            EXTRA_OFFICIAL_SOURCE to isOfficialSource,
                            EXTRA_CONVERTED_FROM_VIDEO_ID to convertedFromVideoId,
                            EXTRA_SOURCE_QUALITY to sourceQuality,
                            EXTRA_SOURCE_HI_RES to sourceHiRes,
                        ),
                    )
                }
            }
            .build(),
    )
    .build()
    .also { item ->
        queueEntryId?.let { mediaItemEntryIds[item] = it }
        mediaItemTiers[item] = queueTier
    }
}

/** The current song reopened through YouTube alone. */
fun Song.toDirectYouTubeMediaItem(): MediaItem =
    toMediaItem().buildUpon()
        .setUri(directYouTubeUri())
        .build()

private fun Song.directYouTubeUri(): String =
    "lilybloom://watch?v=$videoId${matchQuery()}&$DIRECT_YOUTUBE_PARAMETER=1&q=original"

/** Whether there is a YouTube upload behind this song to go back *to*. */
fun Song.hasYouTubeOriginal(): Boolean =
    videoId.isNotBlank() &&
        !videoId.startsWith("content://") &&
        !videoId.startsWith("file://") &&
        !isVideo &&
        SourceRegistry.parseTrackKey(videoId) == null

/** A playback URI carrying this is explicitly requested YouTube, never a substitute. */
const val DIRECT_YOUTUBE_PARAMETER = "direct_youtube"

/** Which track a playback URI is for, as a media id. */
fun mediaIdIn(uri: Uri): String? = if (uri.authority == "source") {
    val configId = uri.getQueryParameter("s")
    val trackId = uri.getQueryParameter("t")
    if (configId != null && trackId != null) SourceRegistry.trackKey(configId, trackId) else null
} else {
    uri.getQueryParameter("v")
}

/** Replaces the queue with [songs] and starts it. */
suspend fun MediaController.playSongs(songs: List<Song>, startIndex: Int) {
    if (songs.isEmpty()) return
    val startupMediaId = songs.getOrNull(startIndex.coerceIn(songs.indices))?.videoId
    AudioStartupTelemetry.stage("queue-build-start", startupMediaId, "queueSize=${songs.size}")
    sendCustomCommand(
        SessionCommand(ACTION_CLEAR_BOUNDED_CONTEXT, Bundle.EMPTY),
        Bundle.EMPTY,
    ).await()
    val shuffled = QueueShuffle.enabled.value
    val items = withContext(Dispatchers.Default) {
        val songsWithIds = songs.map { song ->
            if (song.queueEntryId == null) song.copy(queueEntryId = java.util.UUID.randomUUID().toString()) else song
        }
        val contextEntries = songsWithIds.filter { it.queueTier == QueueTier.CONTEXT }
        val canonicalIndexMap = contextEntries.mapIndexed { idx, s -> s.queueEntryId!! to idx }.toMap()

        val queue = if (shuffled) {
            QueueShuffle.startingOrder(songsWithIds, startIndex.coerceIn(songsWithIds.indices))
        } else {
            songsWithIds
        }
        val mediaItems = queue.map { song ->
            val item = song.toMediaItem()
            val cIndex = if (song.queueTier == QueueTier.CONTEXT) {
                canonicalIndexMap[song.queueEntryId]
            } else null
            if (cIndex != null) QueueShuffle.withQueueMetadata(item, newCanonicalIndex = cIndex) else item
        }

        val canonicalMediaItems = contextEntries.mapIndexed { idx, s ->
            QueueShuffle.withQueueMetadata(s.toMediaItem(), newCanonicalIndex = idx)
        }
        QueueShuffle.setCanonicalContext(canonicalMediaItems)

        mediaItems
    }
    AudioStartupTelemetry.stage("queue-ready", startupMediaId, "queueSize=${items.size}")
    setMediaItems(items, queueStartIndex(startIndex, items.size, shuffled), 0L)
    AudioStartupTelemetry.stage("set-media-items-sent", startupMediaId)
    prepare()
    AudioStartupTelemetry.stage("prepare-sent", startupMediaId)
    play()
    AudioStartupTelemetry.stage("play-sent", startupMediaId)
}

/** The selected track is moved to the head when a new queue is shuffled. */
internal fun queueStartIndex(requestedIndex: Int, itemCount: Int, shuffled: Boolean): Int =
    if (shuffled) 0 else requestedIndex.coerceIn(0, itemCount - 1)
