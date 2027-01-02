package com.lilybloom.music.data.innertube

import com.lilybloom.music.data.model.completeArtistCredits
import com.lilybloom.music.data.model.BrowseItem
import com.lilybloom.music.data.model.BrowseType
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.model.Song
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import java.util.Locale

/** One track row. */
internal fun parseResponsiveListItem(
    renderer: JsonObject?,
    fallback: Credits = Credits(),
): Song? {
    if (renderer == null) return null
    val videoId = renderer.o("playlistItemData").s("videoId")
        ?: renderer.o("overlay")
            .o("musicItemThumbnailOverlayRenderer").o("content")
            .o("musicPlayButtonRenderer").o("playNavigationEndpoint")
            .o("watchEndpoint").s("videoId")
        ?: return null

    if (renderer.isPrivateUpload()) UploadedTracks.mark(videoId)

    val columns = renderer.a("flexColumns").orEmpty()
    val title = columns.getOrNull(0)
        .o("musicResponsiveListItemFlexColumnRenderer").o("text").runs()
    if (title.isBlank()) return null

    val subtitleRuns = columns.getOrNull(1)
        .o("musicResponsiveListItemFlexColumnRenderer").o("text").a("runs").orEmpty()
    val subtitle = subtitleRuns.joinToString("") { it.s("text").orEmpty() }
    val parts = subtitle.split(" • ").filter { it.isNotBlank() }
    val duration = normalizedDuration(parts.lastOrNull())
        ?: renderer.a("fixedColumns").orEmpty().firstNotNullOfOrNull { column ->
            normalizedDuration(
                column.o("musicResponsiveListItemFixedColumnRenderer").o("text").runs(),
            )
        }
    val rowType = parts.firstOrNull { it.lowercase(Locale.ROOT) in TYPE_WORDS }?.lowercase(Locale.ROOT)
    val artist = parts.firstOrNull {
        !it.matches(DURATION) && it.lowercase(Locale.ROOT) !in TYPE_WORDS && !it.matches(TALLY)
    }

    val credits = creditsOf(
        columns.flatMap {
            it.o("musicResponsiveListItemFlexColumnRenderer").o("text").a("runs").orEmpty()
        },
    )
    val creditedArtists = artistNamesFromRuns(subtitleRuns)
    val show = showNameFromRuns(subtitleRuns)
    val episode = rowType == "episode" || show != null

    val thumbnails = renderer.o("thumbnail").o("musicThumbnailRenderer")
        .o("thumbnail").a("thumbnails")
    val videoType = if (renderer.isPodcastEpisode() && !episode) {
        true
    } else {
        renderer.musicVideoType().asVideoOrNull()
    }

    return Song(
        videoId = videoId,
        title = title,
        artist = creditedArtists
            ?: credits.artistName?.takeIf { it.isNotBlank() }
            ?: show
            ?: artist
            ?: fallback.artistName
            ?: "Unknown artist",
        thumbnailUrl = thumbnails.best(),
        durationText = duration,
        artistId = credits.artistId ?: fallback.artistId,
        artists = completeArtistCredits(artist.orEmpty(), credits.artists.ifEmpty { fallback.artists }),
        albumId = credits.albumId ?: fallback.albumId,
        albumName = credits.albumName ?: fallback.albumName,
        setVideoId = renderer.o("playlistItemData").s("playlistSetVideoId"),
        isVideo = !episode && (rowType == "video" || (videoType ?: thumbnails.isNotSquare())),
        isOfficialMusicVideo = renderer.musicVideoType() == MUSIC_VIDEO_TYPE_OMV,
        isPodcast = episode,
        viewCount = parseViewCount(subtitle),
        isOfficialSource = renderer.musicVideoType().isOfficialSourceType(),
        isExplicit = renderer.hasExplicitBadge(),
        feedbackToken = extractFeedbackToken(renderer),
    )
}

/** One podcast episode, as a show page lists them (`musicMultiRowListItemRenderer`). */
internal fun parseMultiRowListItem(renderer: JsonObject?, show: String?): Song? {
    if (renderer == null) return null
    val videoId = renderer.o("onTap").o("watchEndpoint").s("videoId")
        ?: renderer.o("overlay")
            .o("musicItemThumbnailOverlayRenderer").o("content")
            .o("musicPlayButtonRenderer").o("playNavigationEndpoint")
            .o("watchEndpoint").s("videoId")
        ?: return null
    val title = renderer.o("title").runs()
    if (title.isBlank()) return null
    return Song(
        videoId = videoId,
        title = title,
        artist = renderer.o("secondTitle").runs().takeIf { it.isNotBlank() }
            ?: show
            ?: "Unknown artist",
        thumbnailUrl = renderer.o("thumbnail").o("musicThumbnailRenderer")
            .o("thumbnail").a("thumbnails").best(),
        durationText = episodeRuntime(
            renderer.o("playbackProgress").o("musicPlaybackProgressRenderer")
                .o("durationText").runs(),
        ),
        isPodcast = true,
        isExplicit = renderer.hasExplicitBadge(),
        feedbackToken = extractFeedbackToken(renderer),
    )
}

/** "2 hr 43 min" as the "2:43:00" every other row states its runtime in. */
internal fun episodeRuntime(text: String): String? {
    var seconds = 0L
    RUNTIME_PART.findAll(text).forEach { part ->
        val count = part.groupValues[1].toLong()
        seconds += when (part.groupValues[2].lowercase(Locale.ROOT).first()) {
            'h' -> count * 3_600
            'm' -> count * 60
            else -> count
        }
    }
    if (seconds == 0L) return null
    val hours = seconds / 3_600
    val minutes = seconds % 3_600 / 60
    val secs = seconds % 60
    return if (hours > 0) {
        String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, secs)
    } else {
        String.format(Locale.ROOT, "%d:%02d", minutes, secs)
    }
}

/** The show an episode row's subtitle links to, by the page type that link opens. */
internal fun showNameFromRuns(runs: List<JsonElement>): String? =
    runs.firstOrNull { run ->
        run.o("navigationEndpoint").o("browseEndpoint")
            .o("browseEndpointContextSupportedConfigs")
            .o("browseEndpointContextMusicConfig").s("pageType")
            .orEmpty().contains("PODCAST_SHOW")
    }?.s("text")?.trim()?.takeIf { it.isNotBlank() }

/** The promoted result at the top of an unfiltered search is a `musicCardShelfRenderer`. */
internal fun parseCardShelfSong(renderer: JsonObject): Song? {
    val videoId = renderer.o("onTap").o("watchEndpoint").s("videoId") ?: return null
    val title = renderer.o("title").runs()
    if (title.isBlank()) return null

    val subtitleRuns = renderer.o("subtitle").a("runs").orEmpty()
    val subtitle = subtitleRuns.joinToString("") { it.s("text").orEmpty() }
    val parts = subtitle.split(" • ").filter { it.isNotBlank() }
    val duration = normalizedDuration(parts.lastOrNull())
    val rowType = parts.firstOrNull { it.lowercase(Locale.ROOT) in TYPE_WORDS }
        ?.lowercase(Locale.ROOT)
    val credits = creditsOf(subtitleRuns)
    val creditedArtists = artistNamesFromRuns(subtitleRuns)
    val artist = parts.firstOrNull {
        !it.matches(DURATION) && it.lowercase(Locale.ROOT) !in TYPE_WORDS && !it.matches(TALLY)
    }
    val thumbnails = renderer.o("thumbnail").o("musicThumbnailRenderer")
        .o("thumbnail").a("thumbnails")
    val videoType = renderer.o("onTap").o("watchEndpoint")
        .watchMusicVideoType().asVideoOrNull()

    return Song(
        videoId = videoId,
        title = title,
        artist = creditedArtists
            ?: credits.artistName?.takeIf { it.isNotBlank() }
            ?: artist
            ?: "Unknown artist",
        thumbnailUrl = thumbnails.best(),
        durationText = duration,
        artistId = credits.artistId,
        artists = completeArtistCredits(artist.orEmpty(), credits.artists),
        albumId = credits.albumId,
        albumName = credits.albumName,
        isVideo = rowType == "video" || (videoType ?: thumbnails.isNotSquare()),
        isOfficialMusicVideo =
            renderer.o("onTap").o("watchEndpoint").watchMusicVideoType() ==
                MUSIC_VIDEO_TYPE_OMV,
        viewCount = parseViewCount(subtitle),
        isOfficialSource = renderer.o("onTap").o("watchEndpoint")
            .watchMusicVideoType().isOfficialSourceType(),
        isExplicit = renderer["subtitleBadges"].hasExplicitBadge(),
    )
}

/** Who the rows inside a promoted card are by. */
internal fun cardShelfCredit(card: JsonObject): Credits? {
    val endpoint = card.o("onTap").o("browseEndpoint") ?: return null
    val pageType = endpoint.o("browseEndpointContextSupportedConfigs")
        .o("browseEndpointContextMusicConfig").s("pageType").orEmpty()
    if ("ARTIST" !in pageType) return null
    val name = card.o("title").runs().takeIf { it.isNotBlank() } ?: return null
    return Credits(artistId = endpoint.s("browseId"), artistName = name)
}

/** Artist, album and playlist cards use the same promoted-search container as a song. */
internal fun parseCardShelfBrowse(renderer: JsonObject): BrowseItem? {
    val endpoint = renderer.o("onTap").o("browseEndpoint") ?: return null
    val browseId = endpoint.s("browseId") ?: return null
    val pageType = endpoint.o("browseEndpointContextSupportedConfigs")
        .o("browseEndpointContextMusicConfig").s("pageType").orEmpty()
    if ("NON_MUSIC_AUDIO_TRACK" in pageType) return null
    val title = renderer.o("title").runs()
    if (title.isBlank()) return null
    val subtitle = renderer.o("subtitle").runs()
    if (VIDEO_WORD.containsMatchIn(title) || VIDEO_WORD.containsMatchIn(subtitle)) return null

    return BrowseItem(
        browseId = browseId,
        title = title,
        subtitle = subtitle,
        thumbnailUrl = renderer.o("thumbnail").o("musicThumbnailRenderer")
            .o("thumbnail").a("thumbnails").best(),
        type = when {
            "ALBUM" in pageType -> BrowseType.ALBUM
            "ARTIST" in pageType -> BrowseType.ARTIST
            "PLAYLIST" in pageType -> BrowseType.PLAYLIST
            else -> BrowseType.OTHER
        },
    )
}

/** A chart row that names an artist rather than a track. */
internal fun parseArtistRow(renderer: JsonObject?): ShelfItem? {
    if (renderer == null) return null
    val endpoint = renderer.o("navigationEndpoint").o("browseEndpoint")
    val pageType = endpoint.o("browseEndpointContextSupportedConfigs")
        .o("browseEndpointContextMusicConfig").s("pageType").orEmpty()
    if ("ARTIST" !in pageType) return null
    val browseId = endpoint.s("browseId") ?: return null

    val columns = renderer.a("flexColumns").orEmpty()
    val title = columns.getOrNull(0)
        .o("musicResponsiveListItemFlexColumnRenderer").o("text").runs()
    if (title.isBlank()) return null
    val subtitle = columns.getOrNull(1)
        .o("musicResponsiveListItemFlexColumnRenderer").o("text").runs()

    val thumbnails = renderer.o("thumbnail").o("musicThumbnailRenderer")
        .o("thumbnail").a("thumbnails")
    return ShelfItem(
        title = title,
        subtitle = subtitle,
        thumbnailUrl = thumbnails.best(),
        videoId = null,
        browseId = browseId,
    )
}
