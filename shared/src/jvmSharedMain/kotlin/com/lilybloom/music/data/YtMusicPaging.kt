package com.lilybloom.music.data

import com.lilybloom.music.data.DebugLog as Log
import com.lilybloom.music.data.innertube.Innertube
import com.lilybloom.music.data.innertube.InnertubeParser
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.model.Song
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject

/** The first response of the playlist backing an album. */
internal suspend fun albumPlaylistOf(albumResponse: JsonObject, albumRows: Int): JsonObject? {
    val playlistId = InnertubeParser.parseAlbumPlaylistId(albumResponse) ?: return null
    val response = try {
        Innertube.browse("VL${playlistId.removePrefix("VL")}")
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(YT_MUSIC_REPOSITORY_TAG, "album playlist $playlistId failed, keeping album rows: ${e.message}")
        return null
    }
    val shelf = InnertubeParser.parsePlaylistShelf(response)
    val rows = (shelf?.songs ?: InnertubeParser.collectSongsDeep(response)).size
    val more = (shelf?.continuation ?: InnertubeParser.continuationToken(response)) != null
    if (rows < albumRows && !more) {
        Log.w(YT_MUSIC_REPOSITORY_TAG, "album playlist $playlistId has $rows rows vs album's $albumRows, keeping album rows")
        return null
    }
    return response
}

/** Every track behind a browse id, following continuations. */
internal suspend fun songsPaged(browseId: String): List<Song> {
    val out = LinkedHashMap<String, Song>()
    var response = Innertube.browse(browseId)
    if (browseId.startsWith("MPREb")) {
        val albumRows = InnertubeParser.collectSongsDeep(response).size
        albumPlaylistOf(response, albumRows)?.let { response = it }
    }
    var page = 1
    val show = InnertubeParser.podcastShow(response)
    while (true) {
        val shelf = InnertubeParser.parsePlaylistShelf(response)
        (shelf?.songs ?: InnertubeParser.collectSongsDeep(response, show)).forEach { out[it.videoId] = it }
        val token = shelf?.continuation ?: InnertubeParser.continuationToken(response)
        if (token == null || page++ >= YtMusicRepository.MAX_PAGES) break
        response = runCatching { Innertube.browseContinuation(token) }.getOrNull() ?: break
    }
    return out.values.toList()
}

/** Every saved library card behind a feed browse id, following continuations. */
internal suspend fun itemsPaged(browseId: String, params: String? = null): List<ShelfItem> {
    val out = LinkedHashMap<String, ShelfItem>()
    var response = Innertube.browse(browseId, params)
    var page = 1
    while (true) {
        val parsed = InnertubeParser.parseLibraryItemPage(response)
        parsed.items.forEach { item ->
            val key = item.browseId ?: item.videoId ?: "${item.title}\n${item.subtitle}"
            out.putIfAbsent(key, item)
        }
        val token = parsed.continuation ?: break
        if (page++ >= YtMusicRepository.MAX_PAGES) break
        response = runCatching { Innertube.browseContinuation(token) }.getOrNull() ?: break
    }
    return out.values.toList()
}

internal suspend fun libraryItemsPaged(browseId: String): List<ShelfItem> = itemsPaged(browseId, null)

internal const val YT_MUSIC_REPOSITORY_TAG = "LilyBloom Music"
