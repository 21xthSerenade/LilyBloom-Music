package com.lilybloom.music.data

import com.lilybloom.music.data.DebugLog as Log
import com.lilybloom.music.data.innertube.Innertube
import com.lilybloom.music.data.innertube.InnertubeParser
import com.lilybloom.music.data.model.Account
import com.lilybloom.music.data.model.AccountChannel
import com.lilybloom.music.data.model.isExactArtistMatch
import com.lilybloom.music.data.model.normalizedArtistName
import com.lilybloom.music.data.model.ArtistPage
import com.lilybloom.music.data.model.BrowseType
import com.lilybloom.music.data.model.HomeFeed
import com.lilybloom.music.data.model.HomeShelf
import com.lilybloom.music.data.model.KeyedMix
import com.lilybloom.music.data.model.LibraryPage
import com.lilybloom.music.data.model.LibraryState
import com.lilybloom.music.data.model.LikeStatus
import com.lilybloom.music.data.model.MoodGenreSection
import com.lilybloom.music.data.model.playlistMoves
import com.lilybloom.music.data.model.PlaylistPrivacy
import com.lilybloom.music.data.model.SearchFilter
import com.lilybloom.music.data.model.SearchResult
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.SongMenu
import com.lilybloom.music.data.model.UserPlaylist
import com.lilybloom.music.data.model.VersionTimeMap
import com.lilybloom.music.data.model.WatchTarget
import com.lilybloom.music.data.sources.TrackMatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
