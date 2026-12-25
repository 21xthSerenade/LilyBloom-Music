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
import com.lilybloom.music.data.AppUpdateChecker
import com.lilybloom.music.data.LikeState
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.model.TopPick
import kotlinx.coroutines.flow.first
import com.lilybloom.music.data.model.SPOTIFY_PENDING_PREFIX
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
import com.lilybloom.music.data.innertube.PlaybackTracker
import com.lilybloom.music.auth.CapturedSession
import com.lilybloom.music.auth.WebSessionMode
import com.lilybloom.music.data.model.Account
import com.lilybloom.music.data.model.AccountChannel
import com.lilybloom.music.data.model.BrowseType
import com.lilybloom.music.data.model.DetailPage
import com.lilybloom.music.data.model.HomeChip
import com.lilybloom.music.data.model.HomeShelf
import com.lilybloom.music.data.model.LibraryPage
import com.lilybloom.music.data.model.LibraryState
import com.lilybloom.music.data.model.LikeStatus
import com.lilybloom.music.data.model.MoodGenre
import com.lilybloom.music.data.model.MoodGenreSection
import com.lilybloom.music.data.model.PlaylistPrivacy
import com.lilybloom.music.data.model.SearchFilter
import com.lilybloom.music.data.model.SearchResult
import com.lilybloom.music.data.model.KeyedMix
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.SongMenu
import com.lilybloom.music.data.model.UiState
import com.lilybloom.music.data.model.UserPlaylist
import com.lilybloom.music.data.model.SearchHistoryEntity
import com.lilybloom.music.data.settings.SearchHistory
import com.lilybloom.music.download.Downloads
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
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.lilybloom.music.playback.AudioCache
import com.lilybloom.music.playback.BoundedContextRequests
import com.lilybloom.music.ui.screens.CACHE_FOLDER_BROWSE_ID
import com.lilybloom.music.data.LocalGroup
import com.lilybloom.music.data.LocalGroups
import com.lilybloom.music.data.OfflinePlaylists
import com.lilybloom.music.data.matchesSearch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/** What the Search tab searches: YouTube Music, or the Local Music folder on this device. */

enum class SearchSource { YOUTUBE, LIBRARY, ADDONS }

internal const val NAV_STACK_KEY = "nav_stack"

class MainViewModel(
    app: Application,
    private val savedStateHandle: SavedStateHandle,
) : AndroidViewModel(app) {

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

    fun removeAddonSearch(query: String) = SearchHistory.removeAddonQuery(query)

    fun clearAddonSearchHistory() = SearchHistory.clearAddonQueries()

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
    private val _lyricsSnapshot = MutableStateFlow(LyricsSnapshot())
    val lyricsSnapshot: StateFlow<LyricsSnapshot> = _lyricsSnapshot.asStateFlow()

    private var lyricsJob: Job? = null
    private val manualLyricsJobs = mutableMapOf<LyricsSource, Job>()

    /** Completed hits are retained for the playing track so choosing one is instant. */
    private val lyricsProviderResults = ConcurrentHashMap<LyricsSource, LyricsRepository.Result>()

    private data class LyricsRequest(
        val videoId: String,
        val title: String,
        val artist: String,
        val durationMs: Long,
        val album: String?,
        val queueEntryId: String? = null,
    )

    private var currentLyricsRequest: LyricsRequest? = null

    /** Audio/Video pair identity, owned here so Activity recreation keeps it. */
    private val versionPairPrefs =
        app.getSharedPreferences("version_pair", android.content.Context.MODE_PRIVATE)
    private val _versionPair = MutableStateFlow(
        decodeVersionPair(versionPairPrefs.getString("pair", null)),
    )
    val versionPair: StateFlow<VersionPairState?> = _versionPair.asStateFlow()

    /** Records [original] paired with [counterpartId] and persists the identity. */
    fun rememberVersionPair(original: Song, counterpartId: String) {
        if (original.videoId == counterpartId) return
        val state = VersionPairState(
            original = original,
            counterpartId = counterpartId,
            generation = (_versionPair.value?.generation ?: 0L) + 1L,
        )
        _versionPair.value = state
        versionPairPrefs.edit().putString("pair", encodeVersionPair(state)).apply()
    }

    /** Drops the pair, optionally only when it still names [counterpartId]. */
    fun clearVersionPair(counterpartId: String? = null) {
        val current = _versionPair.value ?: return
        if (counterpartId != null && current.counterpartId != counterpartId) return
        _versionPair.value = null
        versionPairPrefs.edit().remove("pair").apply()
    }

    /** How [playingId]'s clock reads on the held lyric document's timeline. */
    fun lyricTimelineMappingFor(playingId: String): LyricTimelineMapping {
        val documentId = currentLyricsRequest?.videoId ?: playingId
        return lyricTimelineMapping(
            playingId = playingId,
            lyricDocumentId = documentId,
            timeMap = YtMusicRepository.versionTimeMap(playingId, documentId),
            measuredOffsetMs = com.lilybloom.music.playback.smart.VersionAudioAligner
                .getCachedOffsetMs(playingId, documentId),
        )
    }
    private var lyricsGeneration = 0L
    private var selectedLyricsSource: LyricsSource? = null

    /** What the loaded lyrics are for. */
    private var lyricsFor: List<Any>? = null

    /**
     * Called as the playing track changes; cheap no-op when already loaded.
     * True only when this ask owns the held lyrics now (loaded, in flight, or
     * kept across an Audio/Video pair), so the caller claims ownership after
     * acceptance, never before. A durationless ask for a new track clears the
     * previous track's lines instead of leaving them under the new title.
     */
    fun loadLyrics(
        videoId: String,
        title: String,
        artist: String,
        durationMs: Long,
        album: String? = null,
        localUri: String? = null,
        queueEntryId: String? = null,
    ): Boolean {
        val sources = if (AppSettings.syncedLyrics.value) {
            AppSettings.lyricsSources.value
        } else {
            emptySet()
        }
        val key = lyricsLookupKey(
            videoId, title, artist, durationMs, sources,
            AppSettings.lyricsSourceOrder.value, AppSettings.prioritizeSyllableSync.value,
        )
        if (lyricsFor == key) return true
        // One logical track: the pair's held or in-flight document stays,
        // isolated to the queue entry the pair was made on.
        val held = currentLyricsRequest
        val pair = _versionPair.value
        if (held != null && held.videoId != videoId && pair != null &&
            pair.involves(held.videoId) && pair.involves(videoId) &&
            pair.original.queueEntryId != null &&
            pair.original.queueEntryId == queueEntryId &&
            lyricsFor?.drop(4) == key.drop(4) &&
            (_lyricsSnapshot.value.lines != null || lyricsJob?.isActive == true)
        ) {
            return true
        }
        if (localUri == null && durationMs <= 0L && sources.isNotEmpty()) {
            if (held?.videoId != videoId) {
                // New track, no duration yet: the old lines are not its.
                lyricsGeneration += 1
                lyricsFor = null
                currentLyricsRequest = null
                selectedLyricsSource = null
                manualLyricsJobs.values.forEach(Job::cancel)
                manualLyricsJobs.clear()
                lyricsProviderResults.clear()
                _lyricsSnapshot.value = LyricsSnapshot()
                lyricsJob?.cancel()
                lyricsJob = null
            }
            return false
        }
        lyricsFor = key
        lyricsGeneration += 1
        val generation = lyricsGeneration
        currentLyricsRequest = LyricsRequest(videoId, title, artist, durationMs, album, queueEntryId)
        selectedLyricsSource = null
        manualLyricsJobs.values.forEach(Job::cancel)
        manualLyricsJobs.clear()
        lyricsProviderResults.clear()
        lyricsJob?.cancel()
        if (sources.isEmpty()) {
            _lyricsSnapshot.value = LyricsSnapshot(videoId, queueEntryId, checked = true)
            return true
        }
        _lyricsSnapshot.value = LyricsSnapshot(videoId, queueEntryId)
        lyricsJob = viewModelScope.launch {
            var embeddedPlain: List<LyricLine>? = null
            if (localUri != null) {
                EmbeddedLyrics.forUri(getApplication(), localUri)?.let { embedded ->
                    if (generation != lyricsGeneration) return@launch
                    _lyricsSnapshot.update {
                        it.copy(lines = embedded, source = null, checked = true)
                    }
                    if (EmbeddedLyrics.isSynced(embedded)) return@launch
                    embeddedPlain = embedded
                }
            }
            if (durationMs <= 0L) {
                lyricsFor = null
                return@launch
            }
            val found = LyricsRepository.lyrics(
                videoId, title, artist, durationMs, album, sources,
                AppSettings.lyricsSourceOrder.value, AppSettings.prioritizeSyllableSync.value,
                onSourceStarted = { source -> providerStarted(generation, source) },
                onSourceResult = { source, result ->
                    providerFinished(generation, source, result)
                },
                onSourceCancelled = { source -> providerCancelled(generation, source) },
            )
            // A stale flight must never overwrite the current track's lyrics.
            if (generation != lyricsGeneration) return@launch
            val picked = selectedLyricsSource?.let(lyricsProviderResults::get)
            val selected = picked
                ?: found?.takeIf { embeddedPlain == null || EmbeddedLyrics.isSynced(it.lines) }
            _lyricsSnapshot.update {
                if (selected == null && embeddedPlain != null) {
                    it.copy(lines = embeddedPlain, source = null, checked = true)
                } else {
                    it.copy(lines = selected?.lines, source = selected?.source, checked = true)
                }
            }
        }
        return true
    }

    /** Selects a provider from the player drawer. */
    fun selectLyricsProvider(source: LyricsSource) {
        val request = currentLyricsRequest ?: return
        when (_lyricsSnapshot.value.providerStates[source]) {
            LyricsProviderState.FOUND -> {
                selectedLyricsSource = source
                lyricsProviderResults[source]?.let(::showLyricsResult)
            }
            LyricsProviderState.FETCHING -> {
                selectedLyricsSource = source
            }
            LyricsProviderState.NOT_FETCHED, null -> {
                selectedLyricsSource = source
                fetchLyricsProvider(request, lyricsGeneration, source)
            }
            LyricsProviderState.NOT_FOUND -> Unit
        }
    }

    private fun fetchLyricsProvider(
        request: LyricsRequest,
        generation: Long,
        source: LyricsSource,
    ) {
        if (manualLyricsJobs[source]?.isActive == true) return
        manualLyricsJobs[source] = viewModelScope.launch {
            LyricsRepository.lyrics(
                videoId = request.videoId,
                title = request.title,
                artist = request.artist,
                durationMs = request.durationMs,
                album = request.album,
                sources = setOf(source),
                order = listOf(source),
                prioritizeSyllableSync = false,
                onSourceStarted = { provider -> providerStarted(generation, provider) },
                onSourceResult = { provider, result ->
                    providerFinished(generation, provider, result)
                },
                onSourceCancelled = { provider -> providerCancelled(generation, provider) },
            )
        }
    }

    private fun providerStarted(generation: Long, source: LyricsSource) {
        if (generation != lyricsGeneration) return
        _lyricsSnapshot.update {
            it.copy(providerStates = it.providerStates + (source to LyricsProviderState.FETCHING))
        }
    }

    private fun providerFinished(
        generation: Long,
        source: LyricsSource,
        result: LyricsRepository.Result?,
    ) {
        if (generation != lyricsGeneration) return
        if (result == null) {
            _lyricsSnapshot.update {
                it.copy(providerStates = it.providerStates + (source to LyricsProviderState.NOT_FOUND))
            }
            return
        }
        lyricsProviderResults[source] = result
        _lyricsSnapshot.update {
            it.copy(providerStates = it.providerStates + (source to LyricsProviderState.FOUND))
        }
        if (selectedLyricsSource == source) showLyricsResult(result)
    }

    private fun providerCancelled(generation: Long, source: LyricsSource) {
        if (generation != lyricsGeneration) return
        _lyricsSnapshot.update { snapshot ->
            val states = snapshot.providerStates
            if (states[source] == LyricsProviderState.FETCHING) {
                snapshot.copy(
                    providerStates = states + (source to LyricsProviderState.NOT_FETCHED),
                )
            } else {
                snapshot
            }
        }
        if (selectedLyricsSource == source) {
            currentLyricsRequest?.let { fetchLyricsProvider(it, generation, source) }
        }
    }

    private fun showLyricsResult(result: LyricsRepository.Result) {
        _lyricsSnapshot.update {
            it.copy(lines = result.lines, source = result.source, checked = true)
        }
    }

    internal val _account = MutableStateFlow<Account?>(null)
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

    /** Reads whether the release [browseId] is saved, once; a no-op if already known. */
    fun loadReleaseLibrary(browseId: String) =
        loadReleaseLibraryImpl(browseId)

    /** Saves the release [browseId] to the library or takes it out. */
    fun toggleReleaseLibrary(browseId: String) =
        toggleReleaseLibraryImpl(browseId)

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

    fun likeStatusOf(videoId: String): LikeStatus =
        likeStatuses.value[videoId] ?: LikeStatus.INDIFFERENT

    /** Sets (or clears) the thumbs rating on [videoId]. */
    fun setLike(videoId: String, status: LikeStatus) =
        setLikeImpl(videoId, status)

    /** The heart: liked becomes neutral, anything else becomes liked. */
    fun toggleLike(videoId: String) =
        toggleLikeImpl(videoId)

    /** As [toggleLike], for the thumb-down. */
    fun toggleDislike(videoId: String): LikeStatus? =
        toggleDislikeImpl(videoId)

    /** Saves the album or playlist [browseId] to the library, or takes it out. */
    fun toggleLibrary(browseId: String) =
        toggleLibraryImpl(browseId)

    /** Subscribes to the artist page [browseId]'s channel, or unsubscribes. */
    fun toggleSubscription(browseId: String) =
        toggleSubscriptionImpl(browseId)

    /** The open track menu's account state, or null while it is still being fetched. */
    internal val _songMenu = MutableStateFlow<SongMenu?>(null)
    val songMenu: StateFlow<SongMenu?> = _songMenu.asStateFlow()

    internal var songMenuJob: Job? = null

    /** In-flight liked-library continuation sync — see [syncLikedMusic]. */
    internal var likedSyncJob: Job? = null

    /** Loads the account state behind an opening track menu. */
    fun loadSongMenu(videoId: String?) =
        loadSongMenuImpl(videoId)

    /** The account's own playlists, for the picker and the library tab. */
    internal val _playlists = MutableStateFlow<List<UserPlaylist>>(emptyList())
    val playlists: StateFlow<List<UserPlaylist>> = _playlists.asStateFlow()

    internal val _playlistsLoading = MutableStateFlow(false)
    val playlistsLoading: StateFlow<Boolean> = _playlistsLoading.asStateFlow()

    /** Re-fetched rather than cached for the session: playlists are edited here. */
    fun loadPlaylists() =
        loadPlaylistsImpl()

    /** Adds [song] to every playlist in [playlists] — the picker's ticked rows. */
    fun addToPlaylists(
        playlists: List<UserPlaylist>,
        song: Song,
        onResult: (added: Int, alreadyThere: Int, failed: Int) -> Unit = { _, _, _ -> },
    ) =
        addToPlaylistsImpl(playlists, song, onResult)

    /** Adds every distinct song in [songs] to each selected playlist, serially. */
    fun addSongsToPlaylists(
        playlists: List<UserPlaylist>,
        songs: List<Song>,
        onResult: (added: Int, alreadyThere: Int, failed: Int) -> Unit = { _, _, _ -> },
    ) =
        addSongsToPlaylistsImpl(playlists, songs, onResult)

    internal enum class AddOutcome { ADDED, ALREADY_THERE, FAILED }

    /** Creates a playlist, seeded with [song] when the flow started from a track's menu. */
    fun createPlaylist(title: String, privacy: PlaylistPrivacy, song: Song? = null) =
        createPlaylistImpl(title, privacy, song)

    /** Account-only batch create; never falls back to a different destination. */
    fun createPlaylist(
        title: String,
        privacy: PlaylistPrivacy,
        songs: List<Song>,
        onResult: (added: Int, alreadyThere: Int, failed: Int) -> Unit,
    ) =
        createPlaylistImpl(title, privacy, songs, onResult)

    fun createPlaylistWithVideoIds(
        title: String,
        privacy: PlaylistPrivacy,
        videoIds: List<String>,
        songs: List<Song> = emptyList(),
        /** [savedLocally] is true when the playlist went to this device, not YouTube Music. */
        onResult: ((browseId: String?, title: String, savedLocally: Boolean) -> Unit)? = null,
    ) =
        createPlaylistWithVideoIdsImpl(title, privacy, videoIds, songs, onResult)

    /** Drops [song] from the playlist page it is being read on. */
    fun removeFromPlaylist(browseId: String, song: Song) =
        removeFromPlaylistImpl(browseId, song)

    /** Adds one of [DetailPage.suggestedSongs] to the playlist it was suggested for. */
    fun addSuggestedSong(browseId: String, song: Song) =
        addSuggestedSongImpl(browseId, song)

    /** Renames a playlist, and says so everywhere it is named — see [setPlaylistTitle]. */
    fun renamePlaylist(playlist: UserPlaylist, title: String) =
        renamePlaylistImpl(playlist, title)

    /** The playlist's entries as they stand on YouTube, for the reorder page. */
    fun loadPlaylistEntries(playlist: UserPlaylist, onResult: (Result<List<Song>>) -> Unit) =
        loadPlaylistEntriesImpl(playlist, onResult)

    /** Saves a new running order for [playlist], sent as the fewest moves that get from. */
    fun reorderPlaylist(
        playlist: UserPlaylist,
        original: List<Song>,
        reordered: List<Song>,
        onResult: (Boolean) -> Unit = {},
    ) =
        reorderPlaylistImpl(playlist, original, reordered, onResult)

    fun deletePlaylist(playlist: UserPlaylist) =
        deletePlaylistImpl(playlist)

    /** Whether [browseId] is a playlist this account can be asked to edit. */
    fun editablePlaylist(browseId: String?): UserPlaylist? =
        editablePlaylistImpl(browseId)

    /** Which playlists in this account's library the account actually made, by browse id. */
    internal val _playlistOwned = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val playlistOwned: StateFlow<Map<String, Boolean>> = _playlistOwned.asStateFlow()

    /** Finds out who made the playlist at [browseId], if it isn't already known. */
    fun resolvePlaylistOwnership(browseId: String?) =
        resolvePlaylistOwnershipImpl(browseId)

    /** Guards against a second lookup while the first is still out. */
    internal val ownershipInFlight = mutableSetOf<String>()

    /** Whether the library needs re-fetching. */
    internal var libraryStale = false

    /** Call when the library tab becomes visible. */
    fun onLibraryShown() =
        onLibraryShownImpl()

    init {
        startSearchPipeline()
        startSuggestPipeline()
        startTypeaheadMediaPipeline()
        loadHome()
        if (_signedIn.value) {
            loadLibrary()
            loadAccount()
            loadPlaylists()
        }
        recoverPendingAccountTransition()
        viewModelScope.launch {
            PlaybackTracker.registeredPlays.drop(1).collect { homeStale = true }
        }
        viewModelScope.launch {
            BoundedContextRequests.snapshot.collect { snapshot ->
                snapshot?.let({ applyBoundedContextSnapshot(it) })
            }
        }
        viewModelScope.launch {
            AppSettings.filterNonMusicAudio.drop(1).collect {
                if (_detailStack.value.any { page -> page.browseId == "local:all" }) {
                    reloadLocalDetail("local:all")
                }
            }
        }
        viewModelScope.launch {
            AudioCache.contentsChanged.drop(1).collect {
                if (_detailStack.value.any { page -> page.browseId == CACHE_FOLDER_BROWSE_ID }) {
                    reloadLocalDetail(CACHE_FOLDER_BROWSE_ID)
                }
            }
        }
        viewModelScope.launch {
            AppSettings.webdavUrl.drop(1).collect {
                reloadRemoteDetail(com.lilybloom.music.data.webdav.WebDavConfig.BROWSE_ID)
            }
        }
        viewModelScope.launch {
            combine(
                AppSettings.smbHost,
                AppSettings.smbShare,
                AppSettings.smbBasePath,
                AppSettings.smbUsername,
                AppSettings.smbPassword,
            ) { fields -> fields.toList() }
                .drop(1)
                .debounce(300)
                .collect { reloadRemoteDetail(com.lilybloom.music.data.smb.SmbConfig.BROWSE_ID) }
        }
        viewModelScope.launch {
            AppUpdateChecker.clearCache(getApplication())
            AppUpdateChecker.check()
        }
    }

    /** Whether a play has been registered since the home feed was last fetched. */
    internal var homeStale = false

    /** Call when the home tab becomes visible. */
    fun onHomeShown() =
        onHomeShownImpl()

    /** A feed that can be pulled down to refresh. */
    enum class Feed { HOME, EXPLORE, LIBRARY, MIXES }

    internal val _refreshing = MutableStateFlow(emptySet<Feed>())
    val refreshing: StateFlow<Set<Feed>> = _refreshing.asStateFlow()

    /** Re-fetches [feed] in place. */
    fun refresh(feed: Feed) =
        refreshImpl(feed)

    fun loadExplore() =
        loadExploreImpl()

    internal var exploreRequested = false

    /** Call when the Explore tab becomes visible; loads it the first time. */
    fun onExploreShown() =
        onExploreShownImpl()

    /** Whose mixes are on screen, so an account switch loads the new listener's. */
    internal var mixesRequestedFor: String? = null
    internal var mixesRequested = false

    fun loadMixes() =
        loadMixesImpl()

    /** Call when the mixes page becomes visible, and again whenever the account may have. */
    fun onMixesShown() =
        onMixesShownImpl()

    fun openMoodGenre(item: MoodGenre) =
        openMoodGenreImpl(item)

    fun closeMoodGenre(): Boolean =
        closeMoodGenreImpl()

    /** Tapping a tab should leave any pushed page behind. */
    fun clearDetail() =
        clearDetailImpl()

    fun loadHome() =
        loadHomeImpl()

    /** The hour the row on screen was built in, e.g. `2026-10-21T15`. */
    internal var topPicksSlotShown: String? = null

    /** Called when the app comes back to the foreground. */
    fun refreshTopPicksIfStale() =
        refreshTopPicksIfStaleImpl()

    /** Called as the Home list nears its end. */
    fun loadMoreHome() =
        loadMoreHomeImpl()

    /** Narrows Home to [chip], or back to the whole feed for null. */
    fun selectHomeChip(chip: HomeChip?) =
        selectHomeChipImpl(chip)

    /** [loadMoreHome] for the selected chip's feed. */
    fun loadMoreHomeChip() =
        loadMoreHomeChipImpl()

    fun loadLibrary() =
        loadLibraryImpl()

    /** The account's listening history. */
    fun loadHistory() =
        loadHistoryImpl()

    /** Removes a track from the account's listening history via its feedback token. */
    fun removeFromHistory(token: String, onSuccess: () -> Unit = {}, onFailure: (Throwable) -> Unit = {}) =
        removeFromHistoryImpl(token, onSuccess)

    /** Recent searches, kept on device as rich entity records. */
    val searchHistory: StateFlow<List<SearchHistoryEntity>> = SearchHistory.recent

    /** Records a full entity payload in the history. */
    fun recordEntity(entity: SearchHistoryEntity) = SearchHistory.record(entity)

    /** Records a track entity from a search hit. */
    fun recordSearch() =
        recordSearchImpl()

    /** Runs a term the user picked out of a list rather than typed. */
    fun searchFor(term: String) =
        searchForImpl(term)

    fun removeSearch(id: String) = SearchHistory.remove(id)

    fun clearSearchHistory() = SearchHistory.clear()

    fun onQueryChange(newValue: String) =
        onQueryChangeImpl(newValue)

    /** Commits the current query text: clears suggestions/typeahead, runs the full search. */
    fun submitSearch() =
        submitSearchImpl()

    /** Points the Search tab at YouTube Music or at the Local Music folder. */
    fun setSearchSource(source: SearchSource) =
        setSearchSourceImpl(source)

    /** Reads the Local Music folder for the Library source. */
    fun loadLibrarySongs() =
        loadLibrarySongsImpl()

    fun onFilterChange(value: SearchFilter) =
        onFilterChangeImpl(value)

    /** A search asked for, as a request the pipeline below decides what to do with. */
    internal data class SearchRequest(
        val query: String,
        val filter: SearchFilter,
        val requestId: Long,
        val refresh: Boolean = false,
    )

    /** Continues the visible search only when the list reaches its end. */
    fun loadMoreSearchResults() =
        loadMoreSearchResultsImpl()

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

        fun browseTypeOf(browseId: String, fallback: BrowseType = BrowseType.OTHER): BrowseType = when {
            browseId.startsWith(Downloads.PLAYLIST_PREFIX) ->
                Downloads.recordIdOf(browseId)
                    ?.let { Downloads.collections.value[it] }
                    ?.takeIf { !it.playlist }
                    ?.let { BrowseType.ALBUM }
                    ?: BrowseType.PLAYLIST
            browseId.startsWith(LocalGroups.PREFIX) -> LocalGroups.typeOf(browseId) ?: fallback
            browseId.startsWith(OfflinePlaylists.PREFIX) -> BrowseType.PLAYLIST
            browseId.startsWith("UC") -> BrowseType.ARTIST
            browseId.startsWith("MPREb") || browseId.startsWith("VLOLAK") || browseId.startsWith("OLAK") -> BrowseType.ALBUM
            browseId.startsWith("VL") || browseId.startsWith("PL") -> BrowseType.PLAYLIST
            else -> fallback
        }
    }

    /** A remote file library behind a `local:` page. */
    internal data class RemoteLibrary(
        val emptyRes: Int,
        val songs: suspend () -> List<Song>,
    )

    fun openDetail(
        browseId: String,
        title: String,
        subtitle: String = "",
        thumbnailUrl: String? = null,
        type: BrowseType = BrowseType.OTHER,
    ) =
        openDetailImpl(browseId, title, subtitle, thumbnailUrl, type)

    internal fun SpotifyTrack.asPendingSong() = Song(
        videoId = SPOTIFY_PENDING_PREFIX + id,
        title = title,
        artist = artist,
        thumbnailUrl = imageUrl,
        durationText = durationMs.takeIf { it > 0 }?.let { ms ->
            "%d:%02d".format(ms / 60000, ms / 1000 % 60)
        },
        albumName = album,
    )

    /** Pushes one album, playlist or artist out of a device folder as a page of its own. */
    fun openLocalGroup(group: LocalGroup) =
        openLocalGroupImpl(group)

    /** Renames an open page in place — a device playlist, whose title is the store's. */
    fun retitleDetail(browseId: String, title: String) =
        retitleDetailImpl(browseId, title)

    fun reloadLocalDetail(browseId: String) =
        reloadLocalDetailImpl(browseId)

    /** Returns the newest page snapshot for a bounded playback handoff. */
    fun takePlaybackContext(browseId: String): DetailPage? =
        takePlaybackContextImpl(browseId)

    /** An album's track listing doesn't repeat the cover on every row. */
    internal fun List<Song>.withArtwork(fallback: String?): List<Song> {
        if (fallback == null) return this
        return map { if (it.thumbnailUrl == null) it.copy(thumbnailUrl = fallback) else it }
    }

    /** Home and Explore cards don't say what they point at. */
    fun browseTypeOf(browseId: String, fallback: BrowseType = BrowseType.OTHER): BrowseType =
        Companion.browseTypeOf(browseId, fallback)

    /** Every track behind an album or playlist, handed to [onResult] once it is all in. */
    fun collectSongs(
        browseId: String,
        artworkFallback: String? = null,
        onResult: (Result<List<Song>>) -> Unit,
    ) =
        collectSongsImpl(browseId, artworkFallback, onResult)

    /** Pops one page; returns false when there was nothing to pop. */
    fun closeDetail(): Boolean =
        closeDetailImpl()

    /** Loads the channel list, unless it is already in hand. */
    fun loadChannels(force: Boolean = false) =
        loadChannelsImpl(force)

    /** Acts as [channel] from here on. */
    fun selectChannel(channel: AccountChannel) =
        selectChannelImpl(channel)

    /** A session lifted out of the in-app browser. */
    fun onWebSession(
        session: CapturedSession,
        mode: WebSessionMode,
        onComplete: (Boolean) -> Unit = {},
    ) =
        onWebSessionImpl(session, mode, onComplete)

    /** Selects an identity without ever allowing a response to replace it. */
    fun selectProfile(accountId: String, selectedProfileId: String, supplied: YouTubeProfile? = null) =
        selectProfileImpl(accountId, selectedProfileId, supplied)

    /** Returns false at an edge, allowing the avatar to play its elastic cue. */
    fun stepProfile(forward: Boolean): Boolean =
        stepProfileImpl(forward)

    fun removeAccount(accountId: String) =
        removeAccountImpl(accountId)

    /** Switches the active account without deleting the one being left. */
    fun switchAccount(targetAccountId: String) =
        switchAccountImpl(targetAccountId)

    fun signOut() =
        signOutImpl()

    internal fun Throwable.friendly(): String = when {
        message?.contains("resolve host", true) == true ||
            message?.contains("Unable to resolve", true) == true -> text(R.string.no_internet_connection)
        message?.contains("executor rejected", true) == true ||
            this is java.util.concurrent.RejectedExecutionException ->
            text(R.string.something_went_wrong)
        message?.contains("401") == true || message?.contains("403") == true ->
            text(R.string.youtube_request_rejected)
        else -> message ?: text(R.string.something_went_wrong)
    }

    internal fun text(id: Int): String = getApplication<Application>().getString(id)
}

/** Waits before each retry of a page's fill-in, as the service's own loader waits. */
