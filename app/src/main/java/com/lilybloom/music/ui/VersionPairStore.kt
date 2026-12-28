package com.lilybloom.music.ui

import com.lilybloom.music.data.VIDEO_MATCHER_VERSION
import com.lilybloom.music.data.lyrics.LyricTimelineMapping
import com.lilybloom.music.data.model.QueueTier
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.VersionTimeMap
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Durable logical identity of one Audio/Video pair. Only plain row data is
 * kept, never a player, surface, or other transient resource.
 */
data class VersionPairState(
    val original: Song,
    val counterpartId: String,
    val generation: Long,
) {
    /** True when [videoId] is either side of this pair. */
    fun involves(videoId: String): Boolean =
        videoId == original.videoId || videoId == counterpartId

    /** The other side's id, or null when [videoId] is not in this pair. */
    fun counterpartOf(videoId: String): String? = when (videoId) {
        original.videoId -> counterpartId
        counterpartId -> original.videoId
        else -> null
    }
}

private fun encodeField(value: String?): String =
    URLEncoder.encode(value.orEmpty(), Charsets.UTF_8.name())

private fun decodeField(value: String): String? =
    URLDecoder.decode(value, Charsets.UTF_8.name()).takeIf { it.isNotEmpty() }

/** Serializes [state] as versioned key/value lines for saved state or prefs. */
fun encodeVersionPair(state: VersionPairState): String {
    val song = state.original
    val fields = linkedMapOf(
        // Pair identity is bound to the matcher version: older
        // persisted pairs revalidate instead of resurrecting a pick
        // made under stale rules.
        "v" to VIDEO_MATCHER_VERSION.toString(),
        "generation" to state.generation.toString(),
        "counterpartId" to state.counterpartId,
        "videoId" to song.videoId,
        "title" to song.title,
        "artist" to song.artist,
        "thumbnailUrl" to song.thumbnailUrl,
        "durationText" to song.durationText,
        "artistId" to song.artistId,
        "albumId" to song.albumId,
        "albumName" to song.albumName,
        "isVideo" to song.isVideo.toString(),
        "isVideoOrigin" to song.isVideoOrigin.toString(),
        "isOfficialMusicVideo" to song.isOfficialMusicVideo.toString(),
        "thumbnailFromOriginalVideo" to song.thumbnailFromOriginalVideo.toString(),
        "viewCount" to song.viewCount?.toString(),
        "isOfficialSource" to song.isOfficialSource.toString(),
        "convertedFromVideoId" to song.convertedFromVideoId,
        "setVideoId" to song.setVideoId,
        "feedbackToken" to song.feedbackToken,
        "queueTier" to song.queueTier.name,
        "queueEntryId" to song.queueEntryId,
        "radioName" to song.radioName,
        "playbackSource" to song.playbackSource,
        "playbackSourceId" to song.playbackSourceId,
    )
    return fields.entries.joinToString("\n") { (key, value) -> "$key=${encodeField(value)}" }
}

/** Reads [encodeVersionPair] output; null on anything malformed or stale-versioned. */
fun decodeVersionPair(text: String?): VersionPairState? {
    if (text.isNullOrBlank()) return null
    val fields = text.lineSequence().mapNotNull { line ->
        val split = line.indexOf('=')
        if (split <= 0) null else line.substring(0, split) to decodeField(line.substring(split + 1))
    }.toMap()
    if (fields["v"] != VIDEO_MATCHER_VERSION.toString()) return null
    val videoId = fields["videoId"] ?: return null
    val counterpartId = fields["counterpartId"] ?: return null
    if (videoId == counterpartId) return null
    val tier = fields["queueTier"]?.let {
        runCatching { QueueTier.valueOf(it) }.getOrNull()
    } ?: QueueTier.CONTEXT
    return VersionPairState(
        original = Song(
            videoId = videoId,
            title = fields["title"].orEmpty(),
            artist = fields["artist"].orEmpty(),
            thumbnailUrl = fields["thumbnailUrl"],
            durationText = fields["durationText"],
            artistId = fields["artistId"],
            albumId = fields["albumId"],
            albumName = fields["albumName"],
            isVideo = fields["isVideo"] == "true",
            isVideoOrigin = fields["isVideoOrigin"] == "true",
            isOfficialMusicVideo = fields["isOfficialMusicVideo"] == "true",
            thumbnailFromOriginalVideo = fields["thumbnailFromOriginalVideo"] == "true",
            viewCount = fields["viewCount"]?.toLongOrNull()?.takeIf { it >= 0 },
            isOfficialSource = fields["isOfficialSource"] == "true",
            convertedFromVideoId = fields["convertedFromVideoId"],
            setVideoId = fields["setVideoId"],
            feedbackToken = fields["feedbackToken"],
            queueTier = tier,
            queueEntryId = fields["queueEntryId"],
            radioName = fields["radioName"],
            playbackSource = fields["playbackSource"],
            playbackSourceId = fields["playbackSourceId"],
        ),
        counterpartId = counterpartId,
        generation = fields["generation"]?.toLongOrNull() ?: 0L,
    )
}

/**
 * Timeline mapping for lyrics fetched for [lyricDocumentId] while
 * [playingId] plays. Pair identity alone never proves alignment.
 */
fun lyricTimelineMapping(
    playingId: String,
    lyricDocumentId: String,
    timeMap: VersionTimeMap?,
    measuredOffsetMs: Long?,
): LyricTimelineMapping = when {
    playingId == lyricDocumentId -> LyricTimelineMapping.Identity
    timeMap != null -> LyricTimelineMapping.Segments(timeMap)
    measuredOffsetMs != null -> LyricTimelineMapping.Offset(measuredOffsetMs)
    else -> LyricTimelineMapping.Unknown
}
