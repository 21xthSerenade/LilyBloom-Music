package com.lilybloom.music.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.lilybloom.music.R
import com.lilybloom.music.auth.AuthStore
import com.lilybloom.music.auth.SignedIn
import com.lilybloom.music.auth.GoogleAccountSession
import com.lilybloom.music.auth.YouTubeProfile
import com.lilybloom.music.auth.profileId
import com.lilybloom.music.auth.sessionId
import com.lilybloom.music.auth.adjacentProfile
import com.lilybloom.music.data.AppUpdateChecker
import com.lilybloom.music.data.LocalMediaRepository
import com.lilybloom.music.data.LikeState
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.TopPicks
import com.lilybloom.music.data.AppleArtistPhotos
import com.lilybloom.music.data.model.ArtistRef
import com.lilybloom.music.data.model.TopPick
import com.lilybloom.music.data.stats.ListeningStats
import com.lilybloom.music.data.stats.ReplayPeriod
import android.util.Log
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import kotlin.coroutines.cancellation.CancellationException
import com.lilybloom.music.data.model.SPOTIFY_MISSING_PREFIX
import com.lilybloom.music.data.model.SPOTIFY_PENDING_PREFIX
import com.lilybloom.music.data.spotify.SPOTIFY_PAGE_PREFIX
import com.lilybloom.music.data.spotify.SpotifyImporter
import com.lilybloom.music.data.spotify.SpotifyLibrary
import com.lilybloom.music.data.spotify.SpotifyTrack
import com.lilybloom.music.data.lyrics.EmbeddedLyrics
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricsRepository
import com.lilybloom.music.data.lyrics.LyricsSource
import com.lilybloom.music.data.lyrics.LyricTimelineMapping
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.navigation.AppNavigator
import com.lilybloom.music.ui.player.LyricsSnapshot
import com.lilybloom.music.ui.navigation.decodeSavedStack
import com.lilybloom.music.ui.navigation.encodeSavedStack
import com.lilybloom.music.data.innertube.Innertube
import com.lilybloom.music.data.innertube.PlaybackTracker
import com.lilybloom.music.data.innertube.StreamResolver
import com.lilybloom.music.auth.CapturedSession
import com.lilybloom.music.auth.WebSessionMode
import com.lilybloom.music.auth.BrowserSession
import com.lilybloom.music.data.model.Account
import com.lilybloom.music.data.model.AccountChannel
import com.lilybloom.music.data.model.BrowseType
import com.lilybloom.music.data.model.DetailPage
import com.lilybloom.music.data.model.HomeChip
import com.lilybloom.music.data.model.HomeShelf
import com.lilybloom.music.data.model.withoutRepeatsOf
import com.lilybloom.music.data.model.LibraryPage
import com.lilybloom.music.data.model.LibraryState
import com.lilybloom.music.data.model.LikeStatus
import com.lilybloom.music.data.model.MoodGenre
import com.lilybloom.music.data.model.MoodGenreSection
import com.lilybloom.music.data.model.PlaylistPrivacy
import com.lilybloom.music.data.model.SearchFilter
import com.lilybloom.music.data.model.SearchResult
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.model.KeyedMix
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.SongMenu
import com.lilybloom.music.data.model.SubscriptionState
import com.lilybloom.music.data.model.UiState
import com.lilybloom.music.data.model.UserPlaylist
import com.lilybloom.music.data.model.SearchHistoryEntity
import com.lilybloom.music.data.model.EntityType
import com.lilybloom.music.data.settings.SearchHistory
import com.lilybloom.music.download.Downloads
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import com.lilybloom.music.data.sources.AddonSource
import com.lilybloom.music.data.sources.SourceKind
import com.lilybloom.music.data.sources.SourceRegistry
import com.lilybloom.music.data.sources.SourceResolver
import com.lilybloom.music.data.sources.TrackMatcher
import com.lilybloom.music.playback.AudioCache
import com.lilybloom.music.playback.BoundedContextRequests
import com.lilybloom.music.playback.DirectSourceGate
import com.lilybloom.music.playback.contextEntryKey
import com.lilybloom.music.playback.StreamChoice
import com.lilybloom.music.ui.screens.CACHE_FOLDER_BROWSE_ID
import com.lilybloom.music.data.LocalGroup
import com.lilybloom.music.data.LocalGroups
import com.lilybloom.music.data.OfflinePlaylists
import com.lilybloom.music.data.matchesSearch
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/** What the Search tab searches: YouTube Music, or the Local Music folder on this device. */

internal val FILL_IN_RETRIES_MS = longArrayOf(2_000L, 5_000L, 15_000L)

/** [attempt], then again after each of [waitsMs] while it answers null. */
internal suspend fun <T : Any> retryingOrNull(waitsMs: LongArray, attempt: suspend () -> T?): T? {
    attempt()?.let { return it }
    for (wait in waitsMs) {
        delay(wait)
        attempt()?.let { return it }
    }
    return null
}

/** What one lyrics lookup for the playing track was made under. */
/** The in-memory listener cache is partitioned by identity. */
internal fun listenerCacheKey(accountId: String, profileId: String): String = "$accountId:$profileId"

/** Every cache key still holding [accountId]'s listener data. */
internal fun listenerCacheKeysOf(keys: Collection<String>, accountId: String): List<String> =
    keys.filter { key -> key.startsWith("$accountId:") }

internal fun lyricsLookupKey(
    videoId: String,
    sources: Set<LyricsSource>,
    order: List<LyricsSource>,
    prioritizeSyllableSync: Boolean,
): List<Any> = listOf(videoId, sources, order, prioritizeSyllableSync)

/** As above, with the stated metadata and duration bucket of the ask. */
internal fun lyricsLookupKey(
    videoId: String,
    title: String,
    artist: String,
    durationMs: Long,
    sources: Set<LyricsSource>,
    order: List<LyricsSource>,
    prioritizeSyllableSync: Boolean,
): List<Any> = listOf(
    videoId,
    title.trim().lowercase(),
    artist.trim().lowercase(),
    if (durationMs > 0L) (durationMs + 1_000L) / 2_000L else 0L,
    sources,
    order,
    prioritizeSyllableSync,
)

/** The requests a playlist import is sent in: the first seeds the new playlist. */
internal fun playlistImportBatches(videoIds: List<String>): List<List<String>> =
    videoIds.distinct().chunked(50)
