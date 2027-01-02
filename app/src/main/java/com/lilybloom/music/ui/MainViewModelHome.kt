package com.lilybloom.music.ui

import androidx.lifecycle.viewModelScope
import com.lilybloom.music.R
import com.lilybloom.music.data.YtMusicRepository
import android.util.Log
import kotlinx.coroutines.flow.first
import com.lilybloom.music.data.model.HomeChip
import com.lilybloom.music.data.model.withoutRepeatsOf
import com.lilybloom.music.data.model.MoodGenre
import com.lilybloom.music.data.model.MoodGenreSection
import com.lilybloom.music.data.model.KeyedMix
import com.lilybloom.music.data.model.UiState
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.Locale

/** Call when the library tab becomes visible. */
internal fun MainViewModel.onLibraryShownImpl() {
    loadPlaylists()
    if (!libraryStale) return
    libraryStale = false
    if (_library.value is UiState.Success) refresh(MainViewModel.Feed.LIBRARY)
}

/** Call when the home tab becomes visible. */
internal fun MainViewModel.onHomeShownImpl() {
    if (!homeStale) return
    homeStale = false
    if (_home.value is UiState.Success) refreshHomeRecents()
}

/** Re-fetches only the Recents shelf, swapping it in place. */
internal fun MainViewModel.refreshHomeRecents() {
    if (!_signedIn.value) return
    val identity = listenerKey()
    val generation = homeLoadGeneration.get()
    viewModelScope.launch {
        YtMusicRepository.homeRecentlyPlayed().onSuccess { shelf ->
            if (!isCurrentHomeLoad(identity, generation)) return@onSuccess
            shelf?.let { publishHomeShelves(listOf(it), prepend = true) }
        }
    }
}

/** Re-fetches [feed] in place. */
internal fun MainViewModel.refreshImpl(feed: MainViewModel.Feed) {
    if (feed in _refreshing.value) return
    if ((feed == MainViewModel.Feed.LIBRARY || feed == MainViewModel.Feed.MIXES) && !_signedIn.value) return
    val identity = listenerKey()
    _refreshing.value = _refreshing.value + feed
    viewModelScope.launch {
        when (feed) {
            MainViewModel.Feed.HOME -> _selectedHomeChip.value?.let { fetchHomeChip(it, identity, keepShown = true) }
                ?: refreshHome(identity)
            MainViewModel.Feed.EXPLORE -> fetchExplore()
            MainViewModel.Feed.LIBRARY -> fetchLibrary(identity)
            MainViewModel.Feed.MIXES -> fetchMixes(identity)
        }
        _refreshing.value = _refreshing.value - feed
    }
}

internal fun MainViewModel.loadExploreImpl() {
    exploreRequested = true
    _explore.value = UiState.Loading
    viewModelScope.launch { fetchExplore() }
}

/** Call when the Explore tab becomes visible; loads it the first time. */
internal fun MainViewModel.onExploreShownImpl() {
    if (!exploreRequested) loadExplore()
}

internal fun MainViewModel.loadMixesImpl() {
    mixesRequested = true
    val identity = listenerKey()
    mixesRequestedFor = identity
    _mixes.value = UiState.Loading
    viewModelScope.launch { fetchMixes(identity) }
}

/** Call when the mixes page becomes visible, and again whenever the account may have. */
internal fun MainViewModel.onMixesShownImpl() {
    if (!_signedIn.value) return
    if (!mixesRequested || mixesRequestedFor != listenerKey()) loadMixes()
}

internal suspend fun MainViewModel.fetchMixes(identity: String?) {
    val state: UiState<List<KeyedMix>> = YtMusicRepository.mixedForYouKeyed().fold(
        onSuccess = { UiState.Success(it) },
        onFailure = { UiState.Error(it.friendly()) },
    )
    if (identity == listenerKey()) _mixes.value = state
}

internal suspend fun MainViewModel.fetchExplore() {
    val state = YtMusicRepository.moodAndGenres().fold(
        onSuccess = { sections ->
            if (sections.isEmpty()) {
                UiState.Error(text(R.string.nothing_to_explore))
            } else {
                UiState.Success(sections)
            }
        },
        onFailure = { UiState.Error(it.friendly()) },
    )
    _explore.value = state
    (state as? UiState.Success)?.data?.let({ loadMoodGenreArtwork(it) })
}

/** Category buttons do not carry thumbnails themselves. */
internal fun MainViewModel.loadMoodGenreArtwork(sections: List<MoodGenreSection>) {
    viewModelScope.launch {
        val limiter = Semaphore(4)
        coroutineScope {
            sections.flatMap(MoodGenreSection::items).forEach { item ->
                launch {
                    val artwork = limiter.withPermit {
                        YtMusicRepository.moodGenreArtwork(item.browseId, item.params).getOrNull()
                    } ?: return@launch
                    val current = (_explore.value as? UiState.Success)?.data ?: return@launch
                    _explore.value = UiState.Success(current.map { section ->
                        section.copy(items = section.items.map { currentItem ->
                            if (currentItem.browseId == item.browseId && currentItem.params == item.params) {
                                currentItem.copy(thumbnailUrl = artwork)
                            } else {
                                currentItem
                            }
                        })
                    })
                }
            }
        }
    }
}

internal fun MainViewModel.openMoodGenreImpl(item: MoodGenre) {
    _selectedMoodGenre.value = item
    _moodGenreShelves.value = UiState.Loading
    viewModelScope.launch {
        _moodGenreShelves.value = YtMusicRepository.moodGenreShelves(item.browseId, item.params).fold(
            onSuccess = { shelves ->
                if (shelves.isEmpty()) UiState.Error(text(R.string.nothing_to_explore))
                else UiState.Success(shelves)
            },
            onFailure = { UiState.Error(it.friendly()) },
        )
    }
}

internal fun MainViewModel.closeMoodGenreImpl(): Boolean {
    if (_selectedMoodGenre.value == null) return false
    _selectedMoodGenre.value = null
    return true
}

/** Tapping a tab should leave any pushed page behind. */
internal fun MainViewModel.clearDetailImpl() {
    if (_detailStack.value.isNotEmpty()) _detailStack.value = emptyList()
    navigator.onDetailStackShrunk(0)
}

internal fun MainViewModel.loadHomeImpl() {
    val identity = listenerKey()
    val generation = homeLoadGeneration.incrementAndGet()
    _home.value = UiState.Loading
    homeContinuation = null
    homeSeenTitles.clear()
    clearHomeChip()
    _homeLoadingMore.value = false
    _homeRecentlyPlayedLoading.value = _signedIn.value
    _homePendingShelves.value = 1 + YtMusicRepository.HOME_SUPPLEMENT_BROWSE_IDS.size
    loadTopPicks(identity, rebuild = false)
    viewModelScope.launch {
        launch {
            try {
                YtMusicRepository.home()
                    .onSuccess { feed ->
                        if (!isCurrentHomeLoad(identity, generation)) return@onSuccess
                        homeContinuation = feed.continuation
                        if (feed.chips.isNotEmpty()) _homeChips.value = feed.chips
                        publishHomeShelves(feed.shelves)
                    }
                    .onFailure { failure ->
                        if (isCurrentHomeLoad(identity, generation) && _home.value !is UiState.Success) {
                            _home.value = UiState.Error(failure.friendly())
                        }
                    }
            } finally {
                homeShelfRequestSettled(identity, generation)
            }
        }
        if (_signedIn.value) {
            launch {
                YtMusicRepository.homeRecentlyPlayed()
                    .onSuccess { shelf ->
                        if (isCurrentHomeLoad(identity, generation)) {
                            _homeRecentlyPlayedLoading.value = false
                            shelf?.let { publishHomeShelves(listOf(it), prepend = true) }
                        }
                    }
                    .onFailure {
                        if (isCurrentHomeLoad(identity, generation)) _homeRecentlyPlayedLoading.value = false
                    }
            }
        }
        YtMusicRepository.HOME_SUPPLEMENT_BROWSE_IDS.forEach { browseId ->
            launch {
                try {
                    YtMusicRepository.homeSupplement(browseId).onSuccess { shelves ->
                        if (isCurrentHomeLoad(identity, generation)) publishHomeShelves(shelves)
                    }
                } finally {
                    homeShelfRequestSettled(identity, generation)
                }
            }
        }
    }
}


/** Refreshes the core feed without blanking the current Play page first. */
internal suspend fun MainViewModel.refreshHome(identity: String?) = coroutineScope {
    val recent = if (_signedIn.value) async { YtMusicRepository.homeRecentlyPlayed() } else null
    if (topPicksJob?.isActive != true) loadTopPicks(identity, rebuild = false)
    YtMusicRepository.home().onSuccess { feed ->
        if (identity != listenerKey()) return@onSuccess
        homeContinuation = feed.continuation
        if (feed.chips.isNotEmpty()) _homeChips.value = feed.chips
        homeSeenTitles.clear()
        val shelves = feed.shelves.withoutRepeatsOf(emptyList())
            .filter { homeSeenTitles.add(it.title.lowercase(Locale.ROOT)) }
        if (shelves.isNotEmpty()) _home.value = UiState.Success(shelves)
    }
    recent?.await()?.onSuccess { shelf ->
        if (identity == listenerKey()) shelf?.let { publishHomeShelves(listOf(it), prepend = true) }
    }
}

/** Called as the Home list nears its end. */
internal fun MainViewModel.loadMoreHomeImpl() {
    val token = homeContinuation ?: return
    if (_homeLoadingMore.value) return
    val identity = listenerKey()
    _homeLoadingMore.value = true
    viewModelScope.launch {
        YtMusicRepository.moreHome(token).onSuccess { feed ->
            if (identity == listenerKey()) {
                val existing = (_home.value as? UiState.Success)?.data ?: emptyList()
                val added = feed.shelves.withoutRepeatsOf(existing)
                    .filter { homeSeenTitles.add(it.title.lowercase(Locale.ROOT)) }
                homeContinuation = feed.continuation.takeIf { added.isNotEmpty() }
                if (added.isNotEmpty()) _home.value = UiState.Success(existing + added)
            }
        }
        if (identity == listenerKey()) _homeLoadingMore.value = false
    }
}

/** Narrows Home to [chip], or back to the whole feed for null. */
internal fun MainViewModel.selectHomeChipImpl(chip: HomeChip?) {
    if (chip == null) {
        clearHomeChip()
        return
    }
    _selectedHomeChip.value = chip
    homeChipJob?.cancel()
    val identity = listenerKey()
    homeChipJob = viewModelScope.launch { fetchHomeChip(chip, identity, keepShown = false) }
}

internal fun MainViewModel.clearHomeChip() {
    homeChipJob?.cancel()
    homeChipJob = null
    _selectedHomeChip.value = null
    _homeChipFeed.value = UiState.Loading
    homeChipContinuation = null
    homeChipSeenTitles.clear()
    _homeChipLoadingMore.value = false
}

/** Fetches [chip]'s first page. */
internal suspend fun MainViewModel.fetchHomeChip(chip: HomeChip, identity: String?, keepShown: Boolean) {
    if (!keepShown) {
        _homeChipFeed.value = UiState.Loading
        homeChipContinuation = null
        _homeChipLoadingMore.value = false
    }
    val result = YtMusicRepository.home(chip.params)
    if (identity != listenerKey() || _selectedHomeChip.value != chip) return
    result
        .onSuccess { feed ->
            homeChipSeenTitles.clear()
            val shelves = feed.shelves.withoutRepeatsOf(emptyList())
                .filter { homeChipSeenTitles.add(it.title.lowercase(Locale.ROOT)) }
            homeChipContinuation = feed.continuation.takeIf { shelves.isNotEmpty() }
            _homeChipFeed.value = if (shelves.isNotEmpty() || !keepShown) {
                UiState.Success(shelves)
            } else {
                _homeChipFeed.value
            }
        }
        .onFailure { failure ->
            if (!keepShown || _homeChipFeed.value !is UiState.Success) {
                _homeChipFeed.value = UiState.Error(failure.friendly())
            }
        }
}

/** [loadMoreHome] for the selected chip's feed. */
internal fun MainViewModel.loadMoreHomeChipImpl() {
    val chip = _selectedHomeChip.value ?: return
    val token = homeChipContinuation ?: return
    if (_homeChipLoadingMore.value) return
    val identity = listenerKey()
    _homeChipLoadingMore.value = true
    homeChipJob = viewModelScope.launch {
        try {
            YtMusicRepository.moreHome(token).onSuccess { feed ->
                if (identity != listenerKey() || _selectedHomeChip.value != chip) return@onSuccess
                val existing = (_homeChipFeed.value as? UiState.Success)?.data.orEmpty()
                val added = feed.shelves.withoutRepeatsOf(existing)
                    .filter { homeChipSeenTitles.add(it.title.lowercase(Locale.ROOT)) }
                homeChipContinuation = feed.continuation.takeIf { added.isNotEmpty() }
                if (added.isNotEmpty()) _homeChipFeed.value = UiState.Success(existing + added)
            }
        } finally {
            if (_selectedHomeChip.value == chip) _homeChipLoadingMore.value = false
        }
    }
}

internal fun MainViewModel.loadLibraryImpl() {
    if (!_signedIn.value) return
    val identity = listenerKey()
    _library.value = UiState.Loading
    viewModelScope.launch { fetchLibrary(identity) }
}

internal suspend fun MainViewModel.fetchLibrary(identity: String?) {
    val next = YtMusicRepository.library().fold(
        onSuccess = { page ->
            page.likedContinuation?.let { token -> syncLikedMusic(identity, token) }
            UiState.Success(page.copy(likedContinuation = null))
        },
        onFailure = { UiState.Error(it.friendly()) },
    )
    if (identity == listenerKey()) _library.value = next
}

/** Follows Liked Music's continuation chain to exhaustion. */
internal fun MainViewModel.syncLikedMusic(identity: String?, token: String) {
    likedSyncJob?.cancel()
    likedSyncJob = viewModelScope.launch {
        YtMusicRepository.syncLikedMusic(token) { next ->
            if (identity != listenerKey()) null else YtMusicRepository.moreSongs(next).getOrNull()
        }
    }
}

/** The account's listening history. */
internal fun MainViewModel.loadHistoryImpl() {
    if (!_signedIn.value) {
        _history.value = UiState.Error(text(R.string.history_sign_in_required))
        return
    }
    val identity = listenerKey()
    _history.value = UiState.Loading
    viewModelScope.launch {
        val next = YtMusicRepository.history().fold(
            onSuccess = { songs ->
                if (songs.isEmpty()) UiState.Error(text(R.string.history_empty))
                else UiState.Success(songs)
            },
            onFailure = { UiState.Error(it.friendly()) },
        )
        if (identity == listenerKey()) _history.value = next
    }
}

/** Removes a track from the account's listening history via its feedback token. */
internal fun MainViewModel.removeFromHistoryImpl(token: String, onSuccess: () -> Unit = {}, onFailure: (Throwable) -> Unit = {}) {
    viewModelScope.launch {
        YtMusicRepository.removeFromHistory(token).onSuccess {
            val current = _history.value
            if (current is UiState.Success) {
                _history.value = current.copy(data = current.data.filterNot { it.feedbackToken == token })
            }
            YtMusicRepository.invalidateHistoryCache()
            onSuccess()
        }.onFailure {
            Log.w("LilyBloom Music", "removeFromHistory failed: ${it.message}")
            onFailure(it)
        }
    }
}
