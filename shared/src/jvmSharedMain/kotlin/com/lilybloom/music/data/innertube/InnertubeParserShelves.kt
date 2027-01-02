package com.lilybloom.music.data.innertube

import com.lilybloom.music.data.model.BrowseItem
import com.lilybloom.music.data.model.BrowseType
import com.lilybloom.music.data.model.HomeShelf
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.model.shelfLayoutFor
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** Depth-first collection of a named renderer, preserving document order. */
internal fun collectRenderers(root: JsonElement, name: String): List<JsonObject> {
    val out = mutableListOf<JsonObject>()
    fun walk(node: JsonElement) {
        when (node) {
            is JsonObject -> {
                (node[name] as? JsonObject)?.let(out::add)
                node.values.forEach(::walk)
            }
            is JsonArray -> node.forEach(::walk)
            else -> Unit
        }
    }
    walk(root)
    return out
}

internal fun parseBrowseItem(renderer: JsonObject): BrowseItem? {
    val endpoint = renderer.o("navigationEndpoint").o("browseEndpoint") ?: return null
    val browseId = endpoint.s("browseId") ?: return null
    val pageType = endpoint.o("browseEndpointContextSupportedConfigs")
        .o("browseEndpointContextMusicConfig").s("pageType").orEmpty()

    val columns = renderer.a("flexColumns").orEmpty()
    val title = columns.getOrNull(0)
        .o("musicResponsiveListItemFlexColumnRenderer").o("text").runs()
    if (title.isBlank()) return null

    val subtitle = columns.getOrNull(1)
        .o("musicResponsiveListItemFlexColumnRenderer").o("text").runs()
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


internal fun carouselShelf(carousel: JsonObject): HomeShelf? {
    val header = carousel.o("header").o("musicCarouselShelfBasicHeaderRenderer")
    val title = header.o("title").runs()
    val strapline = header.o("strapline").runs()
    val contents = carousel.a("contents").orEmpty()
    val parsed = contents.mapNotNull { item ->
        parseTwoRowItem(item.o("musicTwoRowItemRenderer"))
            ?: parseResponsiveListItem(item.o("musicResponsiveListItemRenderer"))
                ?.let { song ->
                    ShelfItem(song.title, song.artist, song.thumbnailUrl, song.videoId, null, isVideo = song.isVideo, durationText = song.durationText, artistId = song.artistId, albumId = song.albumId, albumName = song.albumName, isVideoOrigin = song.isVideoOrigin, isOfficialMusicVideo = song.isOfficialMusicVideo, thumbnailFromOriginalVideo = song.thumbnailFromOriginalVideo, viewCount = song.viewCount, isOfficialSource = song.isOfficialSource)
                }
            ?: parseArtistRow(item.o("musicResponsiveListItemRenderer"))
    }
    val items = if (VIDEO_WORD.containsMatchIn(title)) parsed.filter { it.videoId != null } else parsed
    if (items.isEmpty()) return null
    val shelfTitle = title.ifBlank { "For you" }
    val fromList = contents.firstOrNull().o("musicResponsiveListItemRenderer") != null
    return HomeShelf(shelfTitle, items, strapline, layout = shelfLayoutFor(shelfTitle, items, fromList))
}

internal fun plainShelf(shelf: JsonObject): HomeShelf? {
    val title = shelf.o("title").runs()
    val items = shelf.a("contents").orEmpty().mapNotNull {
        parseResponsiveListItem(it.o("musicResponsiveListItemRenderer"))
    }.map { ShelfItem(it.title, it.artist, it.thumbnailUrl, it.videoId, null, isVideo = it.isVideo, durationText = it.durationText, artistId = it.artistId, albumId = it.albumId, albumName = it.albumName, isVideoOrigin = it.isVideoOrigin, isOfficialMusicVideo = it.isOfficialMusicVideo, thumbnailFromOriginalVideo = it.thumbnailFromOriginalVideo, viewCount = it.viewCount, isOfficialSource = it.isOfficialSource) }
    if (items.isEmpty()) return null
    val shelfTitle = title.ifBlank { "For you" }
    return HomeShelf(shelfTitle, items, layout = shelfLayoutFor(shelfTitle, items, fromList = true))
}


internal fun JsonElement.playlistIdFromPlayAction(): String? {
    val endpoint = o("playNavigationEndpoint")
        ?: o("navigationEndpoint")
        ?: this
    return endpoint.o("watchPlaylistEndpoint").s("playlistId")
        ?: endpoint.o("watchEndpoint").s("playlistId")
}

