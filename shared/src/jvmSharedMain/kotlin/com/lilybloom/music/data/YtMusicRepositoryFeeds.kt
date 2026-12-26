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

/** Recommended discovery tracks for Quick Picks. */
internal suspend fun YtMusicRepository.quickPicksImpl(
    excludeSongIds: Set<String> = emptySet(),
    shelves: List<HomeShelf>? = null,
): Result<List<Song>> = call("quickPicks") {
    val home = shelves ?: runCatching { InnertubeParser.parseHome(Innertube.browse("FEmusic_home")) }.getOrDefault(emptyList())

    val fromHome = quickPicksFromHome(home, excludeSongIds)
    if (fromHome.size >= MIN_QUICK_PICKS) return@call fromHome

    // 3. Any shelf items on Home that have videoId
    val allHomeTrackSongs = home.flatMap { shelf ->
        shelf.items.mapNotNull { item ->
            item.videoId?.let { vid ->
                Song(
                    videoId = vid,
                    title = item.title,
                    artist = InnertubeParser.artistFromSubtitle(item.subtitle),
                    thumbnailUrl = item.thumbnailUrl,
                )
            }
        }
    }.distinctBy { it.videoId }

    val uniqueAllHome = (fromHome + allHomeTrackSongs.filterNot { it.videoId in excludeSongIds }).distinctBy { it.videoId }
    if (uniqueAllHome.size >= MIN_QUICK_PICKS) return@call uniqueAllHome

    // 4. Explore / New releases
    val explore = runCatching { shelvesOf("FEmusic_new_releases") }.getOrDefault(emptyList())
    val exploreSongs = explore.flatMap { shelf ->
        shelf.items.mapNotNull { item ->
            item.videoId?.takeUnless { it in excludeSongIds }?.let { vid ->
                Song(
                    videoId = vid,
                    title = item.title,
                    artist = InnertubeParser.artistFromSubtitle(item.subtitle),
                    thumbnailUrl = item.thumbnailUrl,
                )
            }
        }
    }.distinctBy { it.videoId }

    val topped = (uniqueAllHome + exploreSongs).distinctBy { it.videoId }
    if (topped.isNotEmpty()) return@call topped

    // 5. Fallback if everything was filtered out
    allHomeTrackSongs.ifEmpty { exploreSongs }
}

/** The whole library in one shot — requires a signed-in session. */
internal suspend fun YtMusicRepository.libraryImpl(): Result<LibraryPage> = call("library") {
    coroutineScope {
        val liked = async { browseSongs(LIKED_MUSIC).getOrNull() }
        val added = async { runCatching { songsPaged(LIBRARY_SONGS) }.getOrDefault(emptyList()) }
        val shelves = LIBRARY_FEEDS
            .map { (title, browseId) ->
                async {
                    HomeShelf(title, runCatching { libraryItemsPaged(browseId) }.getOrDefault(emptyList()))
                }
            }
            .awaitAll()
            .filter { it.items.isNotEmpty() }

        val likedPage = liked.await()
        val likedSongs = likedPage?.songs.orEmpty()
        val likedIds = likedSongs.mapTo(HashSet()) { it.videoId }
        LikeState.seedLiked(likedIds)
        LibraryPage(
            likedSongs = likedSongs,
            librarySongs = added.await().filterNot { it.videoId in likedIds },
            shelves = shelves,
            likedContinuation = likedPage?.continuation,
        )
    }
}

/** Artist page. */
internal suspend fun YtMusicRepository.artistPageImpl(browseId: String): Result<ArtistPage> = call("artist:$browseId") {
    val page = InnertubeParser.parseArtistPage(Innertube.browse(browseId))
    coroutineScope {
        val fullSongsDeferred = async {
            page.moreSongsBrowseId?.let { playlistId ->
                runCatching { songsPaged(playlistId) }.getOrNull()
            }
        }
        val shelvesDeferred = page.sections.map { shelf ->
            async {
                val moreBrowseId = shelf.moreBrowseId
                if (moreBrowseId != null) {
                    val fullItems = runCatching {
                        itemsPaged(moreBrowseId, shelf.moreParams)
                    }.getOrNull()
                    if (!fullItems.isNullOrEmpty()) {
                        shelf.copy(items = fullItems)
                    } else {
                        shelf
                    }
                } else {
                    shelf
                }
            }
        }
        val fullSongs = fullSongsDeferred.await()
        val fullShelves = shelvesDeferred.awaitAll()
        val resolvedSongs = if (!fullSongs.isNullOrEmpty()) fullSongs else page.songs
        page.copy(songs = resolvedSongs, sections = fullShelves)
    }
}

/** [mixedForYou], each card beside its English title. */
internal suspend fun YtMusicRepository.mixedForYouKeyedImpl(): Result<List<KeyedMix>> = call("mixedForYouKeyed") {
    if (Innertube.cookie == null) return@call emptyList()
    coroutineScope {
        val shown = async {
            InnertubeParser.parseTwoRowItemsDeep(Innertube.browse("FEmusic_mixed_for_you"))
        }
        val english = if (Innertube.currentLanguage.startsWith("en")) {
            null
        } else {
            async {
                try {
                    InnertubeParser.parseTwoRowItemsDeep(
                        Innertube.browse("FEmusic_mixed_for_you", language = "en"),
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "mixedForYou in English failed; sorting by shown titles: ${e.message}")
                    null
                }
            }
        }
        val items = shown.await()
        val englishTitles = english?.await().orEmpty()
            .associate { (it.browseId ?: it.title) to it.title }
        items.map { KeyedMix(it, englishTitles[it.browseId ?: it.title] ?: it.title) }
            .also { mixes -> Log.d(TAG, "mixedForYou: ${mixes.joinToString { it.englishTitle }}") }
    }
}
