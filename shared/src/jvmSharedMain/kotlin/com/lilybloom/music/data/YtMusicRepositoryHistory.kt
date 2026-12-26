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

/** The lead shelf: the account's listening history, newest first. */
internal suspend fun YtMusicRepository.recentlyPlayed(): HomeShelf? {
    val ytSongs = if (Innertube.cookie != null) {
        runCatching { fetchHistory() }.getOrDefault(emptyList())
    } else {
        emptyList()
    }

    val allSongs = ytSongs.distinctBy { it.videoId }.take(RECENT_LIMIT)
    if (allSongs.isEmpty()) return null
    return HomeShelf(
        title = RECENT_TITLE,
        items = allSongs.map {
            ShelfItem(
                title = it.title,
                subtitle = it.artist,
                thumbnailUrl = it.thumbnailUrl,
                videoId = it.videoId,
                browseId = null,
            )
        },
    )
}

/** The raw fetch behind both [recentlyPlayed] and [history]. */
internal suspend fun YtMusicRepository.fetchHistory(): List<Song> = historyLock.withLock {
    val cookie = Innertube.cookie
    historyMemo?.takeIf { it.cookie == cookie && System.currentTimeMillis() - it.at < HISTORY_SHARE_MS }
        ?.let { return@withLock it.songs }
    InnertubeParser.collectSongsDeep(Innertube.browse(HISTORY)).distinctBy { it.videoId }
        .also { historyMemo = HistoryMemo(cookie, System.currentTimeMillis(), it) }
}
