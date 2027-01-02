package com.lilybloom.music.ui

import android.app.Application
import androidx.lifecycle.viewModelScope
import com.lilybloom.music.R
import com.lilybloom.music.data.LocalMediaRepository
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.innertube.StreamResolver
import com.lilybloom.music.data.model.SearchFilter
import com.lilybloom.music.data.model.SearchResult
import com.lilybloom.music.data.model.UiState
import com.lilybloom.music.data.model.SearchHistoryEntity
import com.lilybloom.music.data.model.EntityType
import com.lilybloom.music.data.settings.SearchHistory
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import com.lilybloom.music.data.sources.AddonSource
import com.lilybloom.music.data.sources.SourceKind
import com.lilybloom.music.data.sources.SourceRegistry
import com.lilybloom.music.data.sources.SourceResolver
import com.lilybloom.music.data.sources.TrackMatcher
import com.lilybloom.music.playback.DirectSourceGate
import com.lilybloom.music.playback.StreamChoice

/** Records a track entity from a search hit. */
internal fun MainViewModel.recordSearchImpl() {
    val q = _query.value.trim()
    if (q.isEmpty()) return
    val fromTypeahead = _typeaheadResults.value.firstOrNull {
        it is SearchResult.TopTrack || it is SearchResult.Track
    }
    if (fromTypeahead is SearchResult.Track) {
        recordEntity(SearchHistoryEntity(
            id = fromTypeahead.song.videoId,
            title = fromTypeahead.song.title,
            subtitle = listOfNotNull(fromTypeahead.song.artist).joinToString(" · "),
            artworkUrl = fromTypeahead.song.thumbnailUrl,
            entityType = EntityType.TRACK,
        ))
        return
    }
    if (fromTypeahead is SearchResult.TopTrack) {
        recordEntity(SearchHistoryEntity(
            id = fromTypeahead.song.videoId,
            title = fromTypeahead.song.title,
            subtitle = listOfNotNull(fromTypeahead.song.artist).joinToString(" · "),
            artworkUrl = fromTypeahead.song.thumbnailUrl,
            entityType = EntityType.TRACK,
        ))
        return
    }
    val topResult = (_results.value as? UiState.Success)?.data?.firstOrNull {
        it is SearchResult.TopTrack || it is SearchResult.Track
    }
    if (topResult is SearchResult.Track) {
        recordEntity(SearchHistoryEntity(
            id = topResult.song.videoId,
            title = topResult.song.title,
            subtitle = listOfNotNull(topResult.song.artist).joinToString(" · "),
            artworkUrl = topResult.song.thumbnailUrl,
            entityType = EntityType.TRACK,
        ))
    } else if (topResult is SearchResult.TopTrack) {
        recordEntity(SearchHistoryEntity(
            id = topResult.song.videoId,
            title = topResult.song.title,
            subtitle = listOfNotNull(topResult.song.artist).joinToString(" · "),
            artworkUrl = topResult.song.thumbnailUrl,
            entityType = EntityType.TRACK,
        ))
    } else {
        recordEntity(SearchHistoryEntity(
            id = "q:$q",
            title = q,
            subtitle = "",
            artworkUrl = null,
            entityType = EntityType.TRACK,
        ))
    }
}

/** Runs a term the user picked out of a list rather than typed. */
internal fun MainViewModel.searchForImpl(term: String) {
    _query.value = term
    searchSubmitted = true
    _suggestions.value = emptyList()
    _typeaheadResults.value = emptyList()
    runSearch()
}

internal fun MainViewModel.onQueryChangeImpl(newValue: String) {
    _query.value = newValue
    if (newValue.isBlank()) {
        searchSubmitted = false
        _suggestions.value = emptyList()
        _typeaheadResults.value = emptyList()
        _results.value = null
        addonSearchJob?.cancel()
        _addonResults.value = null
        _searchScrollReset.value += 1
        return
    }
    searchSubmitted = false
    if (_searchSource.value != SearchSource.YOUTUBE) return
    suggestRequests.tryEmit(newValue)
}

/** Commits the current query text: clears suggestions/typeahead, runs the full search. */
internal fun MainViewModel.submitSearchImpl() {
    val q = _query.value.trim()
    if (q.isEmpty() || _searchSource.value == SearchSource.LIBRARY) return
    searchSubmitted = true
    _suggestions.value = emptyList()
    _typeaheadResults.value = emptyList()
    if (_searchSource.value == SearchSource.ADDONS) {
        runAddonSearch(q)
        return
    }
    runSearch(refresh = true)
}

/** Asks every enabled addon for [q] in parallel. */
internal fun MainViewModel.runAddonSearch(q: String) {
    SearchHistory.recordAddonQuery(q)
    addonSearchJob?.cancel()
    _searchScrollReset.value += 1
    val addons = SourceRegistry.active().filterIsInstance<AddonSource>()
    if (addons.isEmpty()) {
        _addonResults.value = UiState.Error(text(R.string.search_addons_none))
        return
    }
    _addonResults.value = UiState.Loading
    addonSearchJob = viewModelScope.launch {
        val perAddon = coroutineScope {
            addons.map { addon ->
                async {
                    withTimeoutOrNull(MainViewModel.ADDON_SEARCH_TIMEOUT_MS) {
                        runCatching { addon.search(q, limit = MainViewModel.ADDON_SEARCH_LIMIT) }.getOrDefault(emptyList())
                    } ?: emptyList()
                }
            }.map { it.await() }
        }
        val merged = buildList {
            val longest = perAddon.maxOfOrNull { it.size } ?: 0
            for (i in 0 until longest) perAddon.forEach { rows -> rows.getOrNull(i)?.let(::add) }
        }
        _addonResults.value = UiState.Success(merged)
    }
}

/** Points the Search tab at YouTube Music or at the Local Music folder. */
internal fun MainViewModel.setSearchSourceImpl(source: SearchSource) {
    if (_searchSource.value == source) return
    _searchSource.value = source
    _suggestions.value = emptyList()
    _typeaheadResults.value = emptyList()
    _searchScrollReset.value += 1
    when (source) {
        SearchSource.LIBRARY -> loadLibrarySongs()
        SearchSource.YOUTUBE -> submitSearch()
        SearchSource.ADDONS -> if (_query.value.isNotBlank()) submitSearch()
    }
}

/** Reads the Local Music folder for the Library source. */
internal fun MainViewModel.loadLibrarySongsImpl() {
    viewModelScope.launch {
        val context = getApplication<Application>()
        _librarySongs.value = if (!LocalMediaRepository.hasStoragePermission(context)) {
            UiState.Error(text(R.string.storage_required_read))
        } else {
            runCatching { LocalMediaRepository.getLocalMusic(context) }.fold(
                onSuccess = { songs ->
                    if (songs.isEmpty()) UiState.Error(text(R.string.no_local_audio_found))
                    else UiState.Success(songs)
                },
                onFailure = { UiState.Error(text(R.string.no_local_audio_found)) },
            )
        }
    }
}

internal fun MainViewModel.onFilterChangeImpl(value: SearchFilter) {
    if (_filter.value == value) return
    _filter.value = value
    searchSubmitted = true
    runSearch()
}

internal fun MainViewModel.cacheKey(query: String, filter: SearchFilter) = "${filter.name}:$query"

/** The results of the longest earlier query this one starts with. */
internal fun MainViewModel.prefixMatch(query: String, filter: SearchFilter): List<SearchResult>? {
    val prefix = "${filter.name}:"
    return searchCache.snapshot()
        .filterKeys { it.startsWith(prefix) && query.startsWith(it.removePrefix(prefix), true) }
        .maxByOrNull { it.key.length }
        ?.value
        ?.rows
}

internal fun MainViewModel.runSearch(refresh: Boolean = false) {
    val query = _query.value
    if (query.isBlank()) {
        newestRequestId.incrementAndGet()
        searchSession = null
        _searchLoadingMore.value = false
        _results.value = null
        return
    }
    val id = newestRequestId.incrementAndGet()
    _searchScrollReset.value += 1
    searchSession = null
    _searchLoadingMore.value = false
    searchRequests.tryEmit(MainViewModel.SearchRequest(query, _filter.value, id, refresh))
}

/** The search pipeline, started once and left running for the lifetime of the view model. */
internal fun MainViewModel.startSearchPipeline() = viewModelScope.launch {
    searchRequests
        .collectLatest { request ->
            val key = cacheKey(request.query, request.filter)
            val exact = searchCache.get(key)
            val cached = exact?.rows ?: prefixMatch(request.query, request.filter)
            _results.value = cached?.let { UiState.Success(it) } ?: UiState.Loading
            if (exact != null && !request.refresh) {
                searchSession = MainViewModel.SearchSession(key, request.requestId, request.filter, exact.continuation)
                return@collectLatest
            }

            if (request.filter.requiresAuth && !_signedIn.value) {
                _results.value = UiState.Error(text(R.string.library_sign_in_description))
                return@collectLatest
            }

            val result = YtMusicRepository.searchPage(request.query, request.filter, anonymous = false)
            if (request.requestId != newestRequestId.get()) return@collectLatest
            _results.value = result.fold(
                onSuccess = { page -> published(page, key, request.requestId) },
                onFailure = { failure -> UiState.Error(failure.friendly()) },
            )
        }
}

/** Continues the visible search only when the list reaches its end. */
internal fun MainViewModel.loadMoreSearchResultsImpl() {
    val session = searchSession ?: return
    val token = session.continuation ?: return
    if (_searchLoadingMore.value) return
    _searchLoadingMore.value = true
    viewModelScope.launch {
        val next = YtMusicRepository.searchContinuation(token, session.filter)
        val stillCurrent = searchSession == session && session.requestId == newestRequestId.get()
        if (stillCurrent) {
            next.onSuccess { page ->
                val current = (_results.value as? UiState.Success)?.data.orEmpty()
                val merged = (current + page.rows).distinctBy({ searchResultKey(it) })
                searchCache.put(session.key, MainViewModel.SearchCacheEntry(merged, page.continuation))
                searchSession = session.copy(continuation = page.continuation)
                _results.value = UiState.Success(merged)
            }
            _searchLoadingMore.value = false
        }
    }
}

/** The typeahead pipeline, alongside [startSearchPipeline] and for the same structural. */
@OptIn(FlowPreview::class)
internal fun MainViewModel.startSuggestPipeline() = viewModelScope.launch {
    fun stillWanted(input: String) = _query.value == input && !searchSubmitted

    suggestRequests
        .debounce(MainViewModel.SUGGEST_DEBOUNCE_MS)
        .collectLatest { input ->
            if (!stillWanted(input)) return@collectLatest
            val fetched = YtMusicRepository.searchSuggestions(input).getOrNull()
                ?: return@collectLatest
            if (!stillWanted(input)) return@collectLatest
            _suggestions.value = listOf(input) +
                fetched.filterNot { it.equals(input, ignoreCase = true) }
        }
}

/** Parallel pipeline that fetches live media results (tracks, artists. */
@OptIn(FlowPreview::class)
internal fun MainViewModel.startTypeaheadMediaPipeline() = viewModelScope.launch {
    suggestRequests
        .debounce(MainViewModel.TYPEAHEAD_MEDIA_DEBOUNCE_MS)
        .collectLatest { input ->
            if (input.isBlank()) {
                _typeaheadResults.value = emptyList()
                return@collectLatest
            }
            if (searchSubmitted) {
                _typeaheadResults.value = emptyList()
                return@collectLatest
            }
            val result = YtMusicRepository.searchTypeahead(input).getOrNull()
            if (_query.value != input) {
                _typeaheadResults.value = emptyList()
                return@collectLatest
            }
            _typeaheadResults.value = result?.rows.orEmpty().take(MainViewModel.TYPEAHEAD_MAX_RESULTS)
        }
}

/** Caches and publishes the initial result page without waiting for later pages. */
internal fun MainViewModel.published(
    page: YtMusicRepository.SearchPage,
    key: String,
    requestId: Long,
): UiState<List<SearchResult>> {
    val rows = page.rows
    if (rows.isEmpty()) return UiState.Error(text(R.string.no_results))
    searchCache.put(key, MainViewModel.SearchCacheEntry(rows, page.continuation))
    searchSession = MainViewModel.SearchSession(key, requestId, _filter.value, page.continuation)
    prefetchTopResult(rows)
    return UiState.Success(rows)
}

internal fun MainViewModel.searchResultKey(row: SearchResult): String = when (row) {
    is SearchResult.TopTrack -> "v:${row.song.videoId}"
    is SearchResult.Track -> "v:${row.song.videoId}"
    is SearchResult.Browse -> "b:${row.item.browseId}"
}

/** The enabled non-YouTube sources, asked at the same time and returned split at YouTube's. */
internal suspend fun MainViewModel.sourceResults(
    query: String,
    filter: SearchFilter,
): Pair<List<SearchResult>, List<SearchResult>> = coroutineScope {
    if (filter != SearchFilter.SONGS) return@coroutineScope emptyList<SearchResult>() to emptyList()
    val active = SourceRegistry.activeForPlayback()
    val youtubeRank = active.indexOfFirst { it.kind == SourceKind.YOUTUBE }
        .let { if (it < 0) active.size else it }

    val answers = active
        .filter { it.kind != SourceKind.YOUTUBE }
        .map { source ->
            source to async {
                runCatching {
                    withTimeout(MainViewModel.SOURCE_SEARCH_TIMEOUT_MS) { source.search(query, MainViewModel.SOURCE_SEARCH_LIMIT) }
                }.getOrDefault(emptyList())
            }
        }

    val above = mutableListOf<SearchResult>()
    val below = mutableListOf<SearchResult>()
    answers.forEach { (source, job) ->
        val rows = job.await().map { SearchResult.Track(it) }
        val rank = active.indexOfFirst { it.configId == source.configId }
        if (rank in 0 until youtubeRank) above += rows else below += rows
    }
    above to below
}

/** Warms the stream URL for the top song result the instant results land. */
internal fun MainViewModel.prefetchTopResult(rows: List<SearchResult>) {
    val song = rows.firstNotNullOfOrNull {
        when (it) {
            is SearchResult.TopTrack -> it.song
            is SearchResult.Track -> it.song
            is SearchResult.Browse -> null
        }
    } ?: return
    if (DirectSourceGate.isActive()) return
    viewModelScope.launch {
        runCatching {
            val audio = song
            if (SourceRegistry.parseTrackKey(audio.videoId) != null) return@runCatching
            val warmed = SourceResolver.prefetchSubstitute(
                TrackMatcher.Target(
                    title = audio.title,
                    artist = audio.artist,
                    durationSec = TrackMatcher.secondsOf(audio.durationText),
                    album = audio.albumName,
                    isExplicit = audio.isExplicit,
                    isVideo = audio.isVideo,
                ),
            )
            if (warmed != null) {
                StreamChoice.remember(audio.videoId, warmed, substituted = true)
                return@runCatching
            }
            StreamResolver.resolve(audio.videoId)
        }
    }
}
