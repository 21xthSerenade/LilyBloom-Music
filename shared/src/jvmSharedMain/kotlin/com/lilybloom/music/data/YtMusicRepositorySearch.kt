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

/** The server-defined mood and genre categories used by Explore. */
internal suspend fun YtMusicRepository.moodAndGenresImpl(): Result<List<MoodGenreSection>> = call("moods-and-genres") {
    InnertubeParser.parseMoodAndGenres(Innertube.browse("FEmusic_moods_and_genres"))
}

/** The playlist shelves behind one mood/genre category. */
internal suspend fun YtMusicRepository.moodGenreShelvesImpl(browseId: String, params: String?): Result<List<HomeShelf>> {
    val key = "$browseId:${params.orEmpty()}"
    moodGenreShelfCache.get(key)?.let { return Result.success(it) }
    return call("mood-genre:$browseId") {
        InnertubeParser.parseHome(Innertube.browse(browseId, params))
    }.also { result -> result.getOrNull()?.let { moodGenreShelfCache.put(key, it, MOOD_CACHE_TTL_MS) } }
}

internal suspend fun YtMusicRepository.moodGenreArtworkImpl(browseId: String, params: String?): Result<String?> =
    moodGenreShelves(browseId, params).map { shelves ->
        shelves.asSequence().flatMap { it.items.asSequence() }
            .mapNotNull(ShelfItem::thumbnailUrl)
            .firstOrNull()
    }

/** Fetches only the first search page. */
internal suspend fun YtMusicRepository.searchPageImpl(query: String, filter: SearchFilter, anonymous: Boolean = true): Result<YtMusicRepository.SearchPage> =
    call("search:${filter.name}") {
        InnertubeParser.parseSearchPage(
            Innertube.search(query, filter.params, anonymous),
            includeVideos = filter == SearchFilter.VIDEOS,
        ).let { page ->
            YtMusicRepository.SearchPage(page.rows.distinctBy { it.identityKey() }, page.continuation)
        }
    }

/** Fetches the next page of a search only when the result list needs it. */
internal suspend fun YtMusicRepository.searchContinuationImpl(token: String, filter: SearchFilter): Result<YtMusicRepository.SearchPage> = call("search:continuation") {
    InnertubeParser.parseSearchPage(
        Innertube.searchContinuation(token),
        includeVideos = filter == SearchFilter.VIDEOS,
    ).let { page ->
        YtMusicRepository.SearchPage(page.rows.distinctBy { it.identityKey() }, page.continuation)
    }
}

internal suspend fun YtMusicRepository.searchImpl(query: String, filter: SearchFilter): Result<List<SearchResult>> =
    searchPage(query, filter).map { it.rows }

internal suspend fun YtMusicRepository.searchSuggestionsImpl(input: String): Result<List<String>> =
    call("suggest") {
        InnertubeParser.parseSearchSuggestions(Innertube.searchSuggestions(input))
    }

internal suspend fun YtMusicRepository.searchTypeaheadImpl(input: String): Result<YtMusicRepository.SearchPage> =
    call("typeahead:$input") {
        val cards = InnertubeParser.parseSearchSuggestionEntities(Innertube.searchSuggestions(input))
            .distinctBy { it.identityKey() }
        if (cards.isNotEmpty()) return@call YtMusicRepository.SearchPage(cards, continuation = null)
        InnertubeParser.parseSearchPage(
            Innertube.searchTypeahead(input),
            includeVideos = false,
        ).let { page ->
            YtMusicRepository.SearchPage(page.rows.distinctBy { it.identityKey() }, page.continuation)
        }
    }

