package com.lilybloom.music.data.innertube

import com.lilybloom.music.data.model.completeArtistCredits
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.VersionTimeMap
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject


internal fun wrapperRenderers(wrapper: JsonObject): List<JsonObject> =
    listOfNotNull(wrapper.o("primaryRenderer").o("playlistPanelVideoRenderer")) +
        wrapper.a("counterpart").orEmpty().mapNotNull { it.o("counterpartRenderer").o("playlistPanelVideoRenderer") }

/** A catalogue song (ATV), as opposed to a music video upload. */
internal fun JsonObject.isAudioTrack(): Boolean = musicVideoType() == MUSIC_VIDEO_TYPE_ATV

/** The kind YouTube says this row is, where it says so. */
internal fun JsonObject.musicVideoType(): String? =
    o("navigationEndpoint").o("watchEndpoint").watchMusicVideoType()
        ?: o("onTap").o("watchEndpoint").watchMusicVideoType()
        ?: o("overlay").o("musicItemThumbnailOverlayRenderer").o("content")
            .o("musicPlayButtonRenderer").o("playNavigationEndpoint")
            .o("watchEndpoint").watchMusicVideoType()
        ?: findWatchMusicVideoType(this, s("videoId"))

/** Menu and counterpart endpoints state the type in different nests. */
private fun findWatchMusicVideoType(element: JsonElement, videoId: String?): String? {
    if (videoId.isNullOrBlank()) return null
    return when (element) {
        is JsonObject -> {
            val endpoint = element.o("watchEndpoint")
            if (endpoint?.s("videoId") == videoId) {
                endpoint.watchMusicVideoType()?.let { return it }
            }
            element.values.firstNotNullOfOrNull { findWatchMusicVideoType(it, videoId) }
        }
        is JsonArray -> element.firstNotNullOfOrNull { findWatchMusicVideoType(it, videoId) }
        else -> null
    }
}

internal fun JsonObject?.watchMusicVideoType(): String? =
    o("watchEndpointMusicSupportedConfigs").o("watchEndpointMusicConfig").s("musicVideoType")

/** True for a video upload, false for a catalogue track, null when unstated. */
internal fun String?.asVideoOrNull(): Boolean? = when (this) {
    MUSIC_VIDEO_TYPE_ATV -> false
    MUSIC_VIDEO_TYPE_OMV, MUSIC_VIDEO_TYPE_UGC -> true
    else -> null
}

internal const val MUSIC_VIDEO_TYPE_ATV = "MUSIC_VIDEO_TYPE_ATV"
internal const val MUSIC_VIDEO_TYPE_OMV = "MUSIC_VIDEO_TYPE_OMV"
internal const val MUSIC_VIDEO_TYPE_UGC = "MUSIC_VIDEO_TYPE_UGC"
internal const val MUSIC_VIDEO_TYPE_PODCAST_EPISODE = "MUSIC_VIDEO_TYPE_PODCAST_EPISODE"
internal const val MUSIC_VIDEO_TYPE_OFFICIAL_SOURCE = "MUSIC_VIDEO_TYPE_OFFICIAL_SOURCE_MUSIC"

/** Whether the stated type is label audio with static art, not the MV. */
internal fun String?.isOfficialSourceType(): Boolean =
    this != null && "OFFICIAL_SOURCE" in this

/** One row of a watch queue as a [Song], or null for a row with no id or title. */
internal fun panelSong(renderer: JsonObject): Song? {
    val videoId = renderer.s("videoId") ?: return null
    val title = renderer.o("title").runs()
    if (title.isBlank()) return null
    val bylineRuns = renderer.o("longBylineText").a("runs").orEmpty()
    val byline = bylineRuns.map { it.s("text").orEmpty() }
    val artist = byline.takeWhile { !it.contains("•") }.joinToString("").trim()
    val credits = creditsOf(bylineRuns)
    return Song(
        videoId = videoId,
        title = title,
        artist = artist,
        thumbnailUrl = renderer.o("thumbnail").a("thumbnails").best(),
        durationText = normalizedDuration(renderer.o("lengthText").runs())
            ?: renderer.o("lengthText").runs().takeIf { it.isNotBlank() },
        artistId = credits.artistId,
        artists = completeArtistCredits(artist.orEmpty(), credits.artists),
        albumId = credits.albumId,
        albumName = credits.albumName,
        isVideo = renderer.musicVideoType().asVideoOrNull()
            ?: byline.any { it.contains("views", ignoreCase = true) },
        isOfficialMusicVideo = renderer.musicVideoType() == MUSIC_VIDEO_TYPE_OMV,
        isPodcast = renderer.musicVideoType() == MUSIC_VIDEO_TYPE_PODCAST_EPISODE,
        viewCount = parseViewCount(byline.joinToString(" ")),
        isOfficialSource = renderer.musicVideoType().isOfficialSourceType(),
        isExplicit = renderer.hasExplicitBadge(),
    )
}

/** A counterpart's `segmentMap`: primary-side start. */
internal fun timeMapOf(counterpart: JsonObject): VersionTimeMap? {
    val segments = counterpart.o("segmentMap").a("segment").orEmpty().mapNotNull { segment ->
        val from = segment.s("primaryVideoStartTimeMilliseconds")?.toLongOrNull() ?: return@mapNotNull null
        val to = segment.s("counterpartVideoStartTimeMilliseconds")?.toLongOrNull() ?: return@mapNotNull null
        val length = segment.s("durationMilliseconds")?.toLongOrNull()?.takeIf { it > 0 }
            ?: return@mapNotNull null
        VersionTimeMap.Segment(fromStartMs = from, toStartMs = to, durationMs = length)
    }
    return segments.takeIf { it.isNotEmpty() }?.let(::VersionTimeMap)
}
