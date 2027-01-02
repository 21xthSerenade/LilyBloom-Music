package com.lilybloom.music.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.lilybloom.music.auth.AuthStore
import com.lilybloom.music.auth.SignedIn
import com.lilybloom.music.auth.GoogleAccountSession
import com.lilybloom.music.auth.profileId
import com.lilybloom.music.data.AppUpdateChecker
import com.lilybloom.music.data.LikeState
import com.lilybloom.music.data.model.TopPick
import kotlinx.coroutines.flow.first
import com.lilybloom.music.data.lyrics.LyricsRepository
import com.lilybloom.music.data.lyrics.LyricsSource
import com.lilybloom.music.ui.navigation.AppNavigator
import com.lilybloom.music.ui.player.LyricsSnapshot
import com.lilybloom.music.ui.navigation.decodeSavedStack
import com.lilybloom.music.ui.navigation.encodeSavedStack
import com.lilybloom.music.data.model.Account
import com.lilybloom.music.data.model.AccountChannel
import com.lilybloom.music.data.model.DetailPage
import com.lilybloom.music.data.model.HomeChip
import com.lilybloom.music.data.model.HomeShelf
import com.lilybloom.music.data.model.LibraryPage
import com.lilybloom.music.data.model.LibraryState
import com.lilybloom.music.data.model.LikeStatus
import com.lilybloom.music.data.model.MoodGenre
import com.lilybloom.music.data.model.MoodGenreSection
import com.lilybloom.music.data.model.SearchFilter
import com.lilybloom.music.data.model.SearchResult
import com.lilybloom.music.data.model.KeyedMix
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.SongMenu
import com.lilybloom.music.data.model.UiState
import com.lilybloom.music.data.model.UserPlaylist
import com.lilybloom.music.data.model.SearchHistoryEntity
import com.lilybloom.music.data.settings.SearchHistory
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import com.lilybloom.music.data.matchesSearch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

class MainViewModel(
    app: Application,
    private val savedStateHandle: SavedStateHandle,
) : AndroidViewModel(app), MainViewModelActions {

    internal val authStore = AuthStore(app)

    internal val _signedIn = SignedIn.state(app)
    val signedIn: StateFlow<Boolean> = _signedIn.asStateFlow()

    internal val _home = MutableStateFlow<UiState<List<HomeShelf>>>(UiState.Loading)
    val home: StateFlow<UiState<List<HomeShelf>>> = _home.asStateFlow()

    /** Token for the next page of Home shelves; null once there's nothing more. */
    internal var homeContinuation: String? = null

    /** Titles already on screen, so a later page can't repeat a shelf. */
    internal val homeSeenTitles = mutableSetOf<String>()

    /** YouTube Music's chips across the top of Home (Energize, Workout, Relax…). */
    internal val _homeChips = MutableStateFlow<List<HomeChip>>(emptyList())
    val homeChips: StateFlow<List<HomeChip>> = _homeChips.asStateFlow()

    /** The chip Home is narrowed to, or null for the whole feed. */
    internal val _selectedHomeChip = MutableStateFlow<HomeChip?>(null)
    val selectedHomeChip: StateFlow<HomeChip?> = _selectedHomeChip.asStateFlow()

    /** The selected chip's own feed. */
    internal val _homeChipFeed = MutableStateFlow<UiState<List<HomeShelf>>>(UiState.Loading)
    val homeChipFeed: StateFlow<UiState<List<HomeShelf>>> = _homeChipFeed.asStateFlow()
    internal var homeChipContinuation: String? = null
    internal val homeChipSeenTitles = mutableSetOf<String>()
    internal val _homeChipLoadingMore = MutableStateFlow(false)
    val homeChipLoadingMore: StateFlow<Boolean> = _homeChipLoadingMore.asStateFlow()
    internal var homeChipJob: Job? = null

    internal val _homeLoadingMore = MutableStateFlow(false)

    /** Requests still filling out the first Play page. */
    internal val _homePendingShelves = MutableStateFlow(0)

    /** True whenever shelves are still due at the end of the feed, from either source. */
    val homeLoadingMore: StateFlow<Boolean> =
        combine(_homeLoadingMore, _homePendingShelves) { paging, pending -> paging || pending > 0 }
            .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    internal val _homeRecentlyPlayedLoading = MutableStateFlow(false)
    val homeRecentlyPlayedLoading: StateFlow<Boolean> = _homeRecentlyPlayedLoading.asStateFlow()
    internal val homeLoadGeneration = AtomicLong(0L)

    /** Home's "Top Picks for You" row: null until built. */
    internal val _topPicks = MutableStateFlow<List<TopPick>?>(null)
    val topPicks: StateFlow<List<TopPick>?> = _topPicks.asStateFlow()
    internal val _topPicksLoading = MutableStateFlow(false)
    val topPicksLoading: StateFlow<Boolean> = _topPicksLoading.asStateFlow()
    internal var topPicksJob: Job? = null

    internal val _explore = MutableStateFlow<UiState<List<MoodGenreSection>>>(UiState.Loading)
    val explore: StateFlow<UiState<List<MoodGenreSection>>> = _explore.asStateFlow()

    /** The signed-in "Mixed for you" cards: My Mixes, Supermix, the mood mixes. */
    internal val _mixes = MutableStateFlow<UiState<List<KeyedMix>>>(UiState.Loading)
    val mixes: StateFlow<UiState<List<KeyedMix>>> = _mixes.asStateFlow()

    internal val _selectedMoodGenre = MutableStateFlow<MoodGenre?>(null)
    val selectedMoodGenre: StateFlow<MoodGenre?> = _selectedMoodGenre.asStateFlow()

    internal val _moodGenreShelves = MutableStateFlow<UiState<List<HomeShelf>>>(UiState.Loading)
    val moodGenreShelves: StateFlow<UiState<List<HomeShelf>>> = _moodGenreShelves.asStateFlow()

    internal val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    internal val _results = MutableStateFlow<UiState<List<SearchResult>>?>(null)
    val results: StateFlow<UiState<List<SearchResult>>?> = _results.asStateFlow()

    /** The mixed YouTube Music result page is the fast, useful default. */
    internal val _filter = MutableStateFlow(SearchFilter.ALL)
    val filter: StateFlow<SearchFilter> = _filter.asStateFlow()

    internal val _searchLoadingMore = MutableStateFlow(false)
    val searchLoadingMore: StateFlow<Boolean> = _searchLoadingMore.asStateFlow()

    /** Increments once per first-page request so the UI can reset its list. */
    internal val _searchScrollReset = MutableStateFlow(0)
    val searchScrollReset: StateFlow<Int> = _searchScrollReset.asStateFlow()

    /** True while a committed search is in flight — gates suggestion/media callbacks. */
    internal var searchSubmitted = false

    /** What the search page offers while a query is being typed, led by the query itself. */
    internal val _suggestions = MutableStateFlow<List<String>>(emptyList())
    val suggestions: StateFlow<List<String>> = _suggestions.asStateFlow()

    /** Live media results shown alongside typeahead suggestions. */
    internal val _typeaheadResults = MutableStateFlow<List<SearchResult>>(emptyList())
    val typeaheadResults: StateFlow<List<SearchResult>> = _typeaheadResults.asStateFlow()

    /** Where the Search tab looks — see [setSearchSource]. */
    internal val _searchSource = MutableStateFlow(SearchSource.YOUTUBE)
    val searchSource: StateFlow<SearchSource> = _searchSource.asStateFlow()

    /** The Addons source's answer for the submitted query. */
    internal val _addonResults = MutableStateFlow<UiState<List<Song>>?>(null)
    val addonResults: StateFlow<UiState<List<Song>>?> = _addonResults.asStateFlow()
    internal var addonSearchJob: Job? = null

    /** The words typed into the Addons search before, newest first. */
    val addonSearchHistory: StateFlow<List<String>> = SearchHistory.addonRecent

    /** Every track in the Local Music folder, read when the Library source is picked. */
    internal val _librarySongs = MutableStateFlow<UiState<List<Song>>>(UiState.Loading)

    /** The Library source's answer for the current query. */
    val libraryResults: StateFlow<UiState<List<Song>>?> = combine(_librarySongs, _query) { state, query ->
        val term = query.trim()
        when {
            term.isEmpty() -> null
            state is UiState.Success -> UiState.Success(state.data.filter { it.matchesSearch(term) })
            else -> state
        }
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Buffered so an emission is never lost to a collector that happens to be mid-search. */
    internal val searchRequests = MutableSharedFlow<SearchRequest>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    /** The same arrangement as [searchRequests], for the typeahead. */
    internal val suggestRequests = MutableSharedFlow<String>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    internal val newestRequestId = AtomicLong(0L)

    /** Results of recent searches, so a query searched before is answered without asking again. */
    internal data class SearchCacheEntry(
        val rows: List<SearchResult>,
        val continuation: String?,
    )

    internal data class SearchSession(
        val key: String,
        val requestId: Long,
        val filter: SearchFilter,
        val continuation: String?,
    )

    internal val searchCache = LruCache<String, SearchCacheEntry>(SEARCH_CACHE_ENTRIES)
    internal var searchSession: SearchSession? = null

    /** Lyrics for the playing track, identity-bound in one snapshot. */
    internal val _lyricsSnapshot = MutableStateFlow(LyricsSnapshot())
    val lyricsSnapshot: StateFlow<LyricsSnapshot> = _lyricsSnapshot.asStateFlow()

    internal var lyricsJob: Job? = null
    internal val manualLyricsJobs = mutableMapOf<LyricsSource, Job>()

    /** Completed hits are retained for the playing track so choosing one is instant. */
    internal val lyricsProviderResults = ConcurrentHashMap<LyricsSource, LyricsRepository.Result>()

    internal data class LyricsRequest(
        val videoId: String,
        val title: String,
        val artist: String,
        val durationMs: Long,
        val album: String?,
        val queueEntryId: String? = null,
    )

    internal var currentLyricsRequest: LyricsRequest? = null

    /** Audio/Video pair identity, owned here so Activity recreation keeps it. */
    internal val versionPairPrefs =
        app.getSharedPreferences("version_pair", android.content.Context.MODE_PRIVATE)
    internal val _versionPair = MutableStateFlow(
        decodeVersionPair(versionPairPrefs.getString("pair", null)),
    )
    val versionPair: StateFlow<VersionPairState?> = _versionPair.asStateFlow()

    internal var lyricsGeneration = 0L
    internal var selectedLyricsSource: LyricsSource? = null

    /** What the loaded lyrics are for. */
    internal var lyricsFor: List<Any>? = null

    internal val _account = MutableStateFlow<Account?>(
        authStore.activeSession?.let { session ->
            val profile = session.profiles.firstOrNull {
                it.profileId == authStore.activeProfileId
            }
            Account(
                name = profile?.name?.takeIf { it.isNotBlank() } ?: session.name,
                email = session.email,
                thumbnailUrl = profile?.avatar,
            )
        },
    )
    val account: StateFlow<Account?> = _account.asStateFlow()

    /** The channels this login can act as. */
    internal val _channels = MutableStateFlow<List<AccountChannel>>(emptyList())
    val channels: StateFlow<List<AccountChannel>> = _channels.asStateFlow()

    internal val _channelsLoading = MutableStateFlow(false)
    val channelsLoading: StateFlow<Boolean> = _channelsLoading.asStateFlow()

    /** The chosen channel's [AccountChannel.key]. */
    internal val _selectedChannelKey = MutableStateFlow(
        authStore.activeSession?.activeProfileId ?: authStore.channelPageId ?: authStore.channelDataSyncId,
    )
    val selectedChannelKey: StateFlow<String?> = _selectedChannelKey.asStateFlow()

    internal val _selectedChannelName = MutableStateFlow(
        authStore.activeSession?.profiles?.firstOrNull { it.profileId == authStore.activeProfileId }?.name
            ?: authStore.channelName,
    )
    val selectedChannelName: StateFlow<String?> = _selectedChannelName.asStateFlow()

    /** Source of truth for Google sessions and their YouTube identities. */
    internal val _googleAccounts = MutableStateFlow(authStore.sessions)
    val googleAccounts: StateFlow<List<GoogleAccountSession>> = _googleAccounts.asStateFlow()
    internal val _activeAccountId = MutableStateFlow(authStore.activeSession?.accountId)
    val activeAccountId: StateFlow<String?> = _activeAccountId.asStateFlow()
    internal val _activeProfileId = MutableStateFlow(authStore.activeProfileId)
    val activeProfileId: StateFlow<String?> = _activeProfileId.asStateFlow()

    internal val _history = MutableStateFlow<UiState<List<Song>>>(UiState.Loading)
    val history: StateFlow<UiState<List<Song>>> = _history.asStateFlow()

    internal val _library = MutableStateFlow<UiState<LibraryPage>>(UiState.Loading)
    val library: StateFlow<UiState<LibraryPage>> = _library.asStateFlow()

    /** In-memory cache is partitioned by account and profile; it is never shared. */
    internal data class ListenerSnapshot(
        val account: Account?, val library: UiState<LibraryPage>,
        val history: UiState<List<Song>>, val playlists: List<UserPlaylist>,
        val owned: Map<String, Boolean>,
    )
    internal val listenerCache = mutableMapOf<String, ListenerSnapshot>()

    /** True while an account switch is in flight; surfaced for UI and recovery. */
    internal val _accountSwitching = MutableStateFlow(false)
    val accountSwitching: StateFlow<Boolean> = _accountSwitching.asStateFlow()

    /** Album / artist / playlist pages, as a stack. */
    internal val _detailStack = MutableStateFlow<List<DetailPage>>(emptyList())
    val detailStack: StateFlow<List<DetailPage>> = _detailStack.asStateFlow()

    /** The app's back stack: the routes pushed over the tabs, interleaved with [detailStack]. */
    val navigator = AppNavigator(
        detailDepth = { _detailStack.value.size },
        popDetail = ::closeDetail,
        clearDetails = ::clearDetail,
        onStackChanged = { routes ->
            savedStateHandle[NAV_STACK_KEY] = encodeSavedStack(routes)
        },
    ).apply {
        // Process-death restore: payload routes were never saved.
        val saved: ArrayList<String>? = savedStateHandle[NAV_STACK_KEY]
        if (saved != null) restore(decodeSavedStack(saved))
    }

    /** UI-side continuation fetches that can be handed to the playback service. */
    internal val fillInJobs = mutableMapOf<String, Job>()

    internal val _releaseLibrary = MutableStateFlow<Map<String, LibraryState>>(emptyMap())

    /** Library state of releases that are only a card on some page. */
    val releaseLibrary: StateFlow<Map<String, LibraryState>> = _releaseLibrary.asStateFlow()

    /** Set once per launch if GitHub has a release newer than this build. */
    val updateAvailable: StateFlow<AppUpdateChecker.UpdateInfo?> = AppUpdateChecker.available

    /** Ratings this session has set, which win over whatever the library feed last said. */
    /** Every rating known for this account: the library's, then this session's. */
    val likeStatuses: StateFlow<Map<String, LikeStatus>> =
        combine(_library, LikeState.overrides) { library, overrides ->
            val liked = (library as? UiState.Success)?.data?.likedSongs
                ?.associate { it.videoId to LikeStatus.LIKE }
                .orEmpty()
            liked + overrides
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    /** The open track menu's account state, or null while it is still being fetched. */
    internal val _songMenu = MutableStateFlow<SongMenu?>(null)
    val songMenu: StateFlow<SongMenu?> = _songMenu.asStateFlow()

    internal var songMenuJob: Job? = null

    /** In-flight liked-library continuation sync — see [syncLikedMusic]. */
    internal var likedSyncJob: Job? = null

    /** The account's own playlists, for the picker and the library tab. */
    internal val _playlists = MutableStateFlow<List<UserPlaylist>>(emptyList())
    val playlists: StateFlow<List<UserPlaylist>> = _playlists.asStateFlow()

    internal val _playlistsLoading = MutableStateFlow(false)
    val playlistsLoading: StateFlow<Boolean> = _playlistsLoading.asStateFlow()

    internal enum class AddOutcome { ADDED, ALREADY_THERE, FAILED }

    /** Which playlists in this account's library the account actually made, by browse id. */
    internal val _playlistOwned = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val playlistOwned: StateFlow<Map<String, Boolean>> = _playlistOwned.asStateFlow()

    /** Guards against a second lookup while the first is still out. */
    internal val ownershipInFlight = mutableSetOf<String>()

    /** Whether the library needs re-fetching. */
    internal var libraryStale = false

    init {
        startMainViewModelImpl()
    }

    /** Whether a play has been registered since the home feed was last fetched. */
    internal var homeStale = false

    /** A feed that can be pulled down to refresh. */
    enum class Feed { HOME, EXPLORE, LIBRARY, MIXES }

    internal val _refreshing = MutableStateFlow(emptySet<Feed>())
    val refreshing: StateFlow<Set<Feed>> = _refreshing.asStateFlow()

    internal var exploreRequested = false

    /** Whose mixes are on screen, so an account switch loads the new listener's. */
    internal var mixesRequestedFor: String? = null
    internal var mixesRequested = false

    /** The hour the row on screen was built in, e.g. `2026-10-21T15`. */
    internal var topPicksSlotShown: String? = null

    /** Recent searches, kept on device as rich entity records. */
    val searchHistory: StateFlow<List<SearchHistoryEntity>> = SearchHistory.recent

    /** A search asked for, as a request the pipeline below decides what to do with. */
    internal data class SearchRequest(
        val query: String,
        val filter: SearchFilter,
        val requestId: Long,
        val refresh: Boolean = false,
    )

    companion object {
        /** Today's Top Picks row, kept so the next launch paints it before any request. */
        internal const val TOP_PICKS_FILE = "top_picks_v4.json"

        /** Per-addon budget for the Addons search tab; a slow addon is left out, not waited on. */
        internal const val ADDON_SEARCH_TIMEOUT_MS = 12_000L
        internal const val ADDON_SEARCH_LIMIT = 20

        /** How many Spotify tracks are looked up on YouTube Music at once. */
        internal const val SPOTIFY_MATCH_PARALLELISM = 6

        /** How long a keystroke waits before the typeahead is asked about it. */
        const val SUGGEST_DEBOUNCE_MS = 180L

        /** Debounce for the parallel media-search pipeline. */
        const val TYPEAHEAD_MEDIA_DEBOUNCE_MS = 350L

        /** Maximum number of live media results shown in the typeahead dropdown. */
        const val TYPEAHEAD_MAX_RESULTS = 15

        const val SEARCH_CACHE_ENTRIES = 100

        /** How long any one source gets to answer a search. */
        const val SOURCE_SEARCH_TIMEOUT_MS = 4000L

        /** Enough to be worth scrolling, short enough not to bury YouTube's own rows. */
        const val SOURCE_SEARCH_LIMIT = 12

        /** What a page with an empty listing says. */

        /** What a downloaded playlist's page says once the files under it are gone. */

    }

    /** A remote file library behind a `local:` page. */
    internal data class RemoteLibrary(
        val emptyRes: Int,
        val songs: suspend () -> List<Song>,
    )

    internal fun Throwable.friendly(): String = friendlyImpl(::text)

    internal fun text(id: Int): String = getApplication<Application>().getString(id)
}

/** Waits before each retry of a page's fill-in, as the service's own loader waits. */
