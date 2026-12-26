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

internal suspend fun <T> YtMusicRepository.call(label: String, block: suspend () -> T): Result<T> =
    withContext(Dispatchers.IO) {
        runCatching { block() }.recoverCatching { failure ->
            val rejected = failure.message?.contains("401") == true ||
                failure.message?.contains("403") == true ||
                failure.message?.contains("rejected", true) == true
            if (!rejected || Innertube.cookie == null) throw failure
            Log.w(TAG, "$label rejected; refreshing active session context once")
            Innertube.refreshSessionScope()
            block()
        }
            .onFailure { if (it is CancellationException) throw it }
            .onSuccess { Log.d(TAG, "$label ok") }
            .onFailure { Log.w(TAG, "$label failed: ${it.message}") }
    }
