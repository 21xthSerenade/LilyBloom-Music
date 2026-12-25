package com.lilybloom.music.ui

import android.app.Application
import androidx.lifecycle.viewModelScope
import com.lilybloom.music.R
import com.lilybloom.music.data.LocalMediaRepository
import com.lilybloom.music.data.YtMusicRepository
import kotlinx.coroutines.flow.first
import com.lilybloom.music.data.model.SPOTIFY_MISSING_PREFIX
import com.lilybloom.music.data.spotify.SPOTIFY_PAGE_PREFIX
import com.lilybloom.music.data.spotify.SpotifyImporter
import com.lilybloom.music.data.spotify.SpotifyLibrary
import com.lilybloom.music.data.model.BrowseType
import com.lilybloom.music.data.model.DetailPage
import com.lilybloom.music.data.model.HomeShelf
import com.lilybloom.music.data.model.LibraryState
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.SubscriptionState
import com.lilybloom.music.data.model.UiState
import com.lilybloom.music.download.Downloads
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import com.lilybloom.music.playback.AudioCache
import com.lilybloom.music.playback.BoundedContextRequests
import com.lilybloom.music.playback.contextEntryKey
import com.lilybloom.music.ui.screens.CACHE_FOLDER_BROWSE_ID
import com.lilybloom.music.data.LocalGroup
import com.lilybloom.music.data.LocalGroups
import com.lilybloom.music.data.OfflinePlaylists

/** Reads whether the release [browseId] is saved, once; a no-op if already known. */
internal fun MainViewModel.loadReleaseLibraryImpl(browseId: String) {
    if (browseId in _releaseLibrary.value) return
    viewModelScope.launch {
        YtMusicRepository.releaseLibraryState(browseId).getOrNull()?.let { state ->
            _releaseLibrary.value += (browseId to state)
        }
    }
}

/** Saves the release [browseId] to the library or takes it out. */
internal fun MainViewModel.toggleReleaseLibraryImpl(browseId: String) {
    if (!requireSignIn()) return
    viewModelScope.launch {
        val current = _releaseLibrary.value[browseId]
            ?: YtMusicRepository.releaseLibraryState(browseId).getOrNull()
            ?: return@launch
        val target = !current.saved
        _releaseLibrary.value += (browseId to current.copy(saved = target))
        if (YtMusicRepository.setSaved(current.playlistId, target).isSuccess) {
            libraryStale = true
        } else {
            _releaseLibrary.value += (browseId to current)
        }
    }
}

internal fun MainViewModel.remoteLibrary(browseId: String): MainViewModel.RemoteLibrary? = when (browseId) {
    com.lilybloom.music.data.webdav.WebDavConfig.BROWSE_ID ->
        MainViewModel.RemoteLibrary(
            R.string.webdav_empty,
            com.lilybloom.music.data.webdav.WebDavRepository::getSongs,
        )
    com.lilybloom.music.data.smb.SmbConfig.BROWSE_ID ->
        MainViewModel.RemoteLibrary(
            R.string.smb_empty,
            com.lilybloom.music.data.smb.SmbRepository::getSongs,
        )
    else -> null
}

internal suspend fun MainViewModel.remoteSongsState(remote: MainViewModel.RemoteLibrary): UiState<List<Song>> =
    com.lilybloom.music.data.remote.RemoteListing.state(runCatching { remote.songs() }, text(remote.emptyRes))

/** Re-reads an open remote-library page after its server settings change. */
internal fun MainViewModel.reloadRemoteDetail(browseId: String) {
    if (_detailStack.value.any { page -> page.browseId == browseId }) {
        reloadLocalDetail(browseId)
    }
}

internal fun MainViewModel.openDetailImpl(
    browseId: String,
    title: String,
    subtitle: String = "",
    thumbnailUrl: String? = null,
    type: BrowseType = BrowseType.OTHER,
) {
    if (_detailStack.value.lastOrNull()?.let {
            it.browseId == browseId && it.songs is UiState.Loading
        } == true
    ) return
    if (browseId.startsWith(SPOTIFY_PAGE_PREFIX)) {
        openSpotifyPage(browseId, title, subtitle, thumbnailUrl)
        return
    }
    val resolved = browseTypeOf(browseId, type)
    _detailStack.value += DetailPage(
        browseId = browseId,
        title = title,
        subtitle = subtitle,
        thumbnailUrl = thumbnailUrl,
        songs = UiState.Loading,
        type = resolved,
    )
    viewModelScope.launch {
        var sections = emptyList<HomeShelf>()
        var artwork: String? = null
        var name: String? = null
        /** The credit line, when the page had to supply its own. */
        var credit: String? = null
        /** Set when the track list carries on past its first response. */
        var more: String? = null
        /** Tracks YouTube offers to round the playlist out — see [DetailPage.suggestedSongs]. */
        var suggested: List<Song> = emptyList()
        /** Whether the signed-in account made this playlist, when the page said. */
        var owned: Boolean? = null
        /** Whether this release is already saved — see [DetailPage.library]. */
        var library: LibraryState? = null
        /** YouTube's own "About" blurb — see [DetailPage.description]. */
        var description: String? = null
        /** Artist header stats — see [DetailPage.subscriberCountText]. */
        var subscriberCountText: String? = null
        var monthlyListenerCount: String? = null
        /** Whether this artist is subscribed to — see [DetailPage.subscription]. */
        var subscription: SubscriptionState? = null
        val localPlaylist = com.lilybloom.music.data.spotify.LocalPlaylistStore.getPlaylist(browseId)
        val remote = remoteLibrary(browseId)
        val onDevice = if (localPlaylist == null && remote == null && !browseId.startsWith("local:")) {
            downloadedCopyOf(browseId)
        } else {
            emptyList()
        }
        if (onDevice.isNotEmpty()) {
            _detailStack.value = _detailStack.value.map {
                if (it.browseId == browseId && it.songs is UiState.Loading) it.copy(songs = UiState.Success(onDevice)) else it
            }
        }
        if (localPlaylist != null) {
            name = localPlaylist.title
            credit = getApplication<Application>().getString(R.string.local_playlist_subtitle, localPlaylist.songs.size)
            artwork = localPlaylist.songs.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }?.thumbnailUrl
        }
        OfflinePlaylists.get(browseId)?.let { name = it.title }
        val local = localPageState(browseId)
        if (local is UiState.Success) {
            val record = Downloads.recordIdOf(browseId)?.let { Downloads.collections.value[it] }
            val group = LocalGroups.groupOf(browseId, local.data)
            if (thumbnailUrl == null) artwork = record?.thumbnailUrl ?: group?.thumbnailUrl
            if (subtitle.isBlank()) credit = (record?.subtitle ?: group?.subtitle)?.ifBlank { null }
        }
        val state = when {
            local != null -> local
            resolved == BrowseType.ARTIST -> {
                YtMusicRepository.artistPage(browseId).fold(
                    onSuccess = { page ->
                        sections = page.sections
                        artwork = page.thumbnailUrl
                        name = page.name
                        description = page.description
                        subscriberCountText = page.subscriberCountText
                        monthlyListenerCount = page.monthlyListenerCount
                        subscription = page.subscription
                        if (page.songs.isEmpty()) {
                            UiState.Error(text(R.string.no_tracks_here))
                        } else {
                            UiState.Success(page.songs.withArtwork(thumbnailUrl ?: artwork))
                        }
                    },
                    onFailure = { UiState.Error(it.friendly()) },
                )
            }
            else -> {
                YtMusicRepository.browseSongs(browseId).fold(
                    onSuccess = { page ->
                        page.owned?.let { setPlaylistOwned(browseId, it) }
                        owned = page.owned
                        page.header?.let { header ->
                            if (title.isBlank()) name = header.title
                            if (resolved == BrowseType.ALBUM && header.subtitle.isNotBlank()) {
                                credit = header.subtitle
                            } else if (subtitle.isBlank()) {
                                credit = header.subtitle
                            }
                            if (thumbnailUrl == null) artwork = header.thumbnailUrl
                        }
                        description = page.description
                        if (page.songs.isEmpty()) {
                            UiState.Error(text(R.string.no_tracks_here))
                        } else {
                            more = page.continuation
                            suggested = page.suggested.withArtwork(thumbnailUrl ?: artwork)
                            library = page.library
                            UiState.Success(page.songs.withArtwork(thumbnailUrl ?: artwork))
                        }
                    },
                    onFailure = { UiState.Error(it.friendly()) },
                )
            }
        }
        _detailStack.value = _detailStack.value.map {
            if (it.browseId == browseId &&
                (it.songs is UiState.Loading || (onDevice.isNotEmpty() && state is UiState.Success))
            ) {
                it.copy(
                    songs = state,
                    sections = sections,
                    thumbnailUrl = artwork ?: it.thumbnailUrl,
                    title = name ?: it.title,
                    subtitle = credit ?: it.subtitle,
                    suggestedSongs = suggested,
                    continuation = more,
                    library = library,
                    description = description,
                    subscriberCountText = subscriberCountText,
                    monthlyListenerCount = monthlyListenerCount,
                    subscription = subscription,
                )
            } else {
                it
            }
        }
        more?.let { fillIn(browseId, it, thumbnailUrl ?: artwork) }

        val editable = state is UiState.Success && suggested.isEmpty() && (
            localPlaylist != null ||
                (resolved == BrowseType.PLAYLIST && (owned ?: _playlistOwned.value[browseId]) == true)
            )
        if (editable) {
            fillInJobs[browseId]?.join()
            suggestFor(browseId)
        }
    }
}

/** Fills in [DetailPage.suggestedSongs] for the open page at [browseId] from YouTube. */
internal fun MainViewModel.suggestFor(browseId: String) {
    val page = _detailStack.value.lastOrNull { it.browseId == browseId } ?: return
    if (page.suggestedSongs.isNotEmpty()) return
    val songs = (page.songs as? UiState.Success)?.data ?: return
    viewModelScope.launch {
        val picks = com.lilybloom.music.data.PlaylistSuggestions.pick(songs) { videoId ->
            YtMusicRepository.radio(videoId).getOrNull()
        }
        if (picks.isEmpty()) return@launch
        _detailStack.value = _detailStack.value.map {
            if (it.browseId == browseId && it.suggestedSongs.isEmpty()) it.copy(suggestedSongs = picks) else it
        }
    }
}

/** A Spotify playlist opened as an ordinary playlist page. */
internal fun MainViewModel.openSpotifyPage(browseId: String, title: String, subtitle: String, thumbnailUrl: String?) {
    _detailStack.value += DetailPage(
        browseId = browseId,
        title = title,
        subtitle = subtitle,
        thumbnailUrl = thumbnailUrl,
        songs = UiState.Loading,
        type = BrowseType.PLAYLIST,
    )
    viewModelScope.launch {
        val playlistId = browseId.removePrefix(SPOTIFY_PAGE_PREFIX)
        fun open() = _detailStack.value.any { it.browseId == browseId }
        fun setSongs(songs: UiState<List<Song>>) {
            _detailStack.value = _detailStack.value.map {
                if (it.browseId == browseId) it.copy(songs = songs) else it
            }
        }
        launch {
            val cover = runCatching { SpotifyLibrary.cover(playlistId) }.getOrNull() ?: return@launch
            _detailStack.value = _detailStack.value.map {
                if (it.browseId == browseId) it.copy(thumbnailUrl = cover) else it
            }
        }
        val tracks = runCatching {
            SpotifyLibrary.tracks(playlistId) { soFar ->
                setSongs(UiState.Success(soFar.map { it.asPendingSong() }))
            }
        }.getOrElse {
            setSongs(UiState.Error(it.message ?: text(R.string.failed)))
            return@launch
        }
        if (tracks.isEmpty()) {
            setSongs(UiState.Error(text(R.string.spotify_empty_tracks)))
            return@launch
        }
        val gate = Semaphore(MainViewModel.SPOTIFY_MATCH_PARALLELISM)
        coroutineScope {
            tracks.forEachIndexed { index, track ->
                launch {
                    gate.withPermit {
                        if (!open()) return@withPermit
                        val match = runCatching { SpotifyImporter.matchTrack(track) }.getOrNull()
                        val found = match?.copy(thumbnailUrl = match.thumbnailUrl ?: track.imageUrl)
                            ?: track.asPendingSong().let {
                                it.copy(videoId = SPOTIFY_MISSING_PREFIX + track.id)
                            }
                        _detailStack.value = _detailStack.value.map { page ->
                            val list = (page.songs as? UiState.Success<List<Song>>)?.data
                            if (page.browseId == browseId && list != null && index < list.size) {
                                page.copy(songs = UiState.Success(list.toMutableList().also { it[index] = found }))
                            } else page
                        }
                    }
                }
            }
        }
    }
}

/** Pushes one album, playlist or artist out of a device folder as a page of its own. */
internal fun MainViewModel.openLocalGroupImpl(group: LocalGroup) {
    if (_detailStack.value.lastOrNull()?.browseId == group.browseId) return
    _detailStack.value += DetailPage(
        browseId = group.browseId,
        title = group.title,
        subtitle = group.subtitle,
        thumbnailUrl = group.thumbnailUrl,
        songs = if (group.songs.isEmpty()) UiState.Error(text(R.string.no_tracks_here)) else UiState.Success(group.songs),
        type = group.type,
    )
}

/** Renames an open page in place — a device playlist, whose title is the store's. */
internal fun MainViewModel.retitleDetailImpl(browseId: String, title: String) {
    if (title.isBlank()) return
    _detailStack.value = _detailStack.value.map { if (it.browseId == browseId) it.copy(title = title) else it }
}

internal fun MainViewModel.reloadLocalDetailImpl(browseId: String) {
    viewModelScope.launch {
        val state = localPageState(browseId) ?: return@launch
        _detailStack.value = _detailStack.value.map {
            if (it.browseId == browseId) {
                it.copy(songs = state)
            } else it
        }
    }
}

/** The listing behind a page whose tracks come from this device or a file server rather. */
internal suspend fun MainViewModel.localPageState(browseId: String): UiState<List<Song>>? {
    val context = getApplication<Application>()
    fun nonEmpty(songs: List<Song>, empty: () -> String): UiState<List<Song>> =
        if (songs.isEmpty()) UiState.Error(empty()) else UiState.Success(songs)

    if (OfflinePlaylists.isOfflinePlaylist(browseId)) {
        val playlist = OfflinePlaylists.get(browseId) ?: return UiState.Error(text(R.string.no_tracks_here))
        return nonEmpty(LocalMediaRepository.present(context, playlist.songs)) {
            text(if (playlist.isLiked) R.string.offline_liked_empty else R.string.offline_playlist_empty)
        }
    }
    com.lilybloom.music.data.spotify.LocalPlaylistStore.getPlaylist(browseId)?.let { playlist ->
        return nonEmpty(playlist.songs) { text(R.string.spotify_import_empty_playlist) }
    }
    remoteLibrary(browseId)?.let { return remoteSongsState(it) }
    LocalGroups.folderOf(browseId)?.let { folderId ->
        return when (val folder = localPageState(folderId)) {
            is UiState.Success -> nonEmpty(LocalGroups.songsOf(browseId, folder.data)) { text(R.string.no_tracks_here) }
            null -> UiState.Error(text(R.string.no_tracks_here))
            else -> folder
        }
    }
    return when {
        Downloads.recordIdOf(browseId) != null ->
            nonEmpty(downloadedPlaylist(browseId)) { text(R.string.downloaded_playlist_empty) }
        browseId == "local:downloads" ->
            nonEmpty(Downloads.getDownloadedSongs(context)) { "No downloaded tracks" }
        browseId == CACHE_FOLDER_BROWSE_ID -> cachedSongsState()
        browseId == "local:all" -> if (!LocalMediaRepository.hasStoragePermission(context)) {
            UiState.Error(text(R.string.storage_required_read))
        } else {
            nonEmpty(LocalMediaRepository.getLocalMusic(context)) { text(R.string.no_local_audio_found) }
        }
        else -> null
    }
}

/** The tracks of the downloaded playlist [browseId] names that are still on disk. */
internal suspend fun MainViewModel.downloadedPlaylist(browseId: String): List<Song> {
    val id = Downloads.recordIdOf(browseId) ?: return emptyList()
    return Downloads.getCollectionSongs(getApplication(), id)
}

/** The downloaded copy of the release YouTube calls [browseId], if there is one. */
internal suspend fun MainViewModel.downloadedCopyOf(browseId: String): List<Song> {
    val bare = browseId.removePrefix("VL")
    val id = Downloads.collections.value.keys.firstOrNull { it.removePrefix("VL") == bare } ?: return emptyList()
    return Downloads.getCollectionSongs(getApplication(), id)
}

/** The Cached songs folder: the YouTube and JioSaavn tracks the song cache is holding. */
internal suspend fun MainViewModel.cachedSongsState(): UiState<List<Song>> {
    val songs = AudioCache.cachedSongs().map { it.song } + AudioCache.cachedVideos().map { it.song }
    return if (songs.isEmpty()) UiState.Error(text(R.string.cached_songs_empty)) else UiState.Success(songs)
}

/** Follows a detail page's continuations in the background. */
internal fun MainViewModel.fillIn(browseId: String, token: String, artworkFallback: String?) {
    fillInJobs[browseId]?.cancel()
    fillInJobs[browseId] = viewModelScope.launch {
        delay(150)
        var next: String? = token
        while (next != null) {
            val token = next
            val fetched = retryingOrNull(FILL_IN_RETRIES_MS) {
                YtMusicRepository.moreSongs(token).getOrNull()
            } ?: return@launch
            currentCoroutineContext().ensureActive()
            val stack = _detailStack.value
            if (stack.none { it.browseId == browseId }) return@launch
            var progressed = false
            val updated = stack.map { current ->
                if (current.browseId != browseId) return@map current
                val existing = (current.songs as? UiState.Success)?.data ?: return@map current
                val known = existing.mapTo(HashSet()) { it.contextEntryKey() }
                val added = fetched.songs
                    .filter { known.add(it.contextEntryKey()) }
                    .withArtwork(artworkFallback)
                val knownVideoIds = (existing + added).mapTo(HashSet()) { it.videoId }
                val knownSuggested = current.suggestedSongs.mapTo(HashSet()) { it.videoId }
                val addedSuggested = fetched.suggested
                    .filter { it.videoId !in knownVideoIds && knownSuggested.add(it.videoId) }
                    .withArtwork(artworkFallback)
                if (added.isEmpty() && addedSuggested.isEmpty()) return@map current
                progressed = true
                current.copy(
                    songs = UiState.Success(existing + added),
                    suggestedSongs = current.suggestedSongs + addedSuggested,
                    continuation = fetched.continuation,
                )
            }
            if (!progressed) return@launch
            _detailStack.value = updated
            next = fetched.continuation
        }
    }.also { job ->
        job.invokeOnCompletion {
            if (fillInJobs[browseId] === job) fillInJobs.remove(browseId)
        }
    }
}

/** Applies the service-owned canonical context to its matching open page. */
internal fun MainViewModel.applyBoundedContextSnapshot(snapshot: BoundedContextRequests.Snapshot) {
    val browseId = snapshot.request.source.id ?: return
    val stack = _detailStack.value
    val index = stack.indexOfLast { it.browseId == browseId }
    if (index < 0) return
    val page = stack[index]
    if (page.type != BrowseType.ALBUM && page.type != BrowseType.PLAYLIST) return
    if (snapshot.serviceOwned) {
        if (snapshot.continuationToken != null) fillInJobs.remove(browseId)?.cancel()
    } else if (snapshot.released && snapshot.continuationToken != null &&
        fillInJobs[browseId]?.isActive != true
    ) {
        fillIn(browseId, snapshot.continuationToken, page.thumbnailUrl)
    }
    val existing = (page.songs as? UiState.Success)?.data ?: return
    val known = existing.mapTo(HashSet()) { it.contextEntryKey() }
    val added = snapshot.songs
        .filter { known.add(it.contextEntryKey()) }
        .withArtwork(page.thumbnailUrl)
    val continuation = if (snapshot.songs.size >= existing.size) snapshot.continuationToken else page.continuation
    if (added.isEmpty() && page.continuation == continuation) return
    _detailStack.value = stack.toMutableList().also {
        it[index] = page.copy(
            songs = UiState.Success(existing + added),
            continuation = continuation,
        )
    }
}

/** Returns the newest page snapshot for a bounded playback handoff. */
internal fun MainViewModel.takePlaybackContextImpl(browseId: String): DetailPage? {
    val stack = _detailStack.value
    val index = stack.indexOfLast { it.browseId == browseId }
    if (index < 0) return null
    val mirrored = BoundedContextRequests.snapshot.value
        ?.takeIf { it.request.source.id == browseId }
    if (mirrored != null) {
        applyBoundedContextSnapshot(mirrored)
        return _detailStack.value.getOrNull(index)
    }
    return stack[index]
}

/** Every track behind an album or playlist, handed to [onResult] once it is all in. */
internal fun MainViewModel.collectSongsImpl(
    browseId: String,
    artworkFallback: String? = null,
    onResult: (Result<List<Song>>) -> Unit,
) {
    viewModelScope.launch {
        val result = when (val local = localPageState(browseId)) {
            is UiState.Success -> Result.success(local.data)
            is UiState.Error -> Result.failure(IllegalStateException(local.message))
            UiState.Loading -> Result.failure(IllegalStateException(text(R.string.no_tracks_here)))
            null -> YtMusicRepository.allSongs(browseId)
        }
        onResult(result.map { it.withArtwork(artworkFallback) })
    }
}

/** Pops one page; returns false when there was nothing to pop. */
internal fun MainViewModel.closeDetailImpl(): Boolean {
    val stack = _detailStack.value
    if (stack.isEmpty()) return false
    _detailStack.value = stack.dropLast(1)
    navigator.onDetailStackShrunk(_detailStack.value.size)
    return true
}
