package com.lilybloom.music.data

import com.lilybloom.music.data.DebugLog as Log
import com.lilybloom.music.data.innertube.InnertubeParser
import kotlinx.serialization.json.JsonObject

/** Joins an album's metadata page to its authoritative track listing. */
internal suspend fun YtMusicRepository.albumPageOf(albumResponse: JsonObject): YtMusicRepository.SongPage {
    val metadata = pageOf(albumResponse)
    val playlist = albumPlaylistOf(albumResponse, metadata.songs.size) ?: return metadata
    return pageOf(playlist).copy(
        library = metadata.library,
        header = metadata.header,
        description = metadata.description,
    )
}

/** [show] is the podcast a continuation [response] pages through, if any. */
internal fun YtMusicRepository.pageOf(response: JsonObject, show: String? = null): YtMusicRepository.SongPage {
    val library = InnertubeParser.parseLibraryState(response)
    val header = InnertubeParser.parseBrowseHeader(response)
    InnertubeParser.parsePlaylistShelf(response)?.let { shelf ->
        return YtMusicRepository.SongPage(shelf.songs, shelf.continuation, shelf.suggested, library, header = header)
    }
    val podcast = InnertubeParser.podcastShow(response) ?: show
    val continuation = InnertubeParser.continuationToken(response)
    if (podcast != null && continuation != null) {
        showByToken.put(continuation, podcast, MOOD_CACHE_TTL_MS)
    }
    return YtMusicRepository.SongPage(
        songs = InnertubeParser.collectSongsDeep(response, podcast).distinctBy { it.videoId },
        continuation = continuation,
        library = library,
        header = header,
        description = InnertubeParser.parseDescription(response),
    )
}
