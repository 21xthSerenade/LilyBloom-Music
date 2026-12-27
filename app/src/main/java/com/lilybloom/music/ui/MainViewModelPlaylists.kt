package com.lilybloom.music.ui

import android.app.Application
import androidx.lifecycle.viewModelScope
import com.lilybloom.music.R
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.model.Account
import com.lilybloom.music.data.model.DetailPage
import com.lilybloom.music.data.model.HomeShelf
import com.lilybloom.music.data.model.PlaylistPrivacy
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.UiState
import com.lilybloom.music.data.model.UserPlaylist
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** Re-fetched rather than cached for the session: playlists are edited here. */
internal fun MainViewModel.loadPlaylistsImpl() {
    if (!_signedIn.value || _playlistsLoading.value) return
    val identity = listenerKey()
    _playlistsLoading.value = true
    viewModelScope.launch {
        YtMusicRepository.userPlaylists().onSuccess { if (identity == listenerKey()) _playlists.value = it }
        if (identity == listenerKey()) _playlistsLoading.value = false
    }
}

/** The library feed's Playlists shelf, rewritten by [edit]. */
internal fun MainViewModel.editPlaylistShelf(edit: (List<ShelfItem>) -> List<ShelfItem>) {
    val page = (_library.value as? UiState.Success)?.data ?: return
    val existing = page.shelves.firstOrNull { it.title == YtMusicRepository.PLAYLISTS_SHELF }
    val items = edit(existing?.items.orEmpty())
    if (items == existing?.items) return
    val shelves = when {
        existing == null && items.isEmpty() -> return
        existing == null ->
            listOf(HomeShelf(YtMusicRepository.PLAYLISTS_SHELF, items)) + page.shelves
        items.isEmpty() -> page.shelves.filterNot { it === existing }
        else -> page.shelves.map { if (it === existing) existing.copy(items = items) else it }
    }
    _library.value = UiState.Success(page.copy(shelves = shelves))
}

/** Restates a playlist's name everywhere it is currently drawn: its card in the library. */
internal fun MainViewModel.setPlaylistTitle(playlist: UserPlaylist, title: String) {
    _playlists.value = _playlists.value.map {
        if (it.playlistId == playlist.playlistId) it.copy(title = title) else it
    }
    editPlaylistShelf { items ->
        items.map { if (it.browseId == playlist.browseId) it.copy(title = title) else it }
    }
    _detailStack.value = _detailStack.value.map {
        if (it.browseId == playlist.browseId) it.copy(title = title) else it
    }
}

/** Adds [song] to every playlist in [playlists] — the picker's ticked rows. */
internal fun MainViewModel.addToPlaylistsImpl(
    playlists: List<UserPlaylist>,
    song: Song,
    onResult: (added: Int, alreadyThere: Int, failed: Int) -> Unit = { _, _, _ -> },
) {
    if (!requireSignIn() || playlists.isEmpty()) return
    viewModelScope.launch {
        val outcomes = playlists.map { addOne(it, song) }
        onResult(
            outcomes.count { it == MainViewModel.AddOutcome.ADDED },
            outcomes.count { it == MainViewModel.AddOutcome.ALREADY_THERE },
            outcomes.count { it == MainViewModel.AddOutcome.FAILED },
        )
    }
}

/** Adds every distinct song in [songs] to each selected playlist, serially. */
internal fun MainViewModel.addSongsToPlaylistsImpl(
    playlists: List<UserPlaylist>,
    songs: List<Song>,
    onResult: (added: Int, alreadyThere: Int, failed: Int) -> Unit = { _, _, _ -> },
) {
    if (songs.isEmpty()) return onResult(0, 0, 0)
    if (!requireSignIn() || playlists.isEmpty()) return onResult(0, 0, songs.size)
    viewModelScope.launch {
        var addedCount = 0
        var alreadyThereCount = 0
        var failedCount = 0
        val uniqueSongs = songs.distinctBy { it.videoId }
        playlists.forEach { playlist ->
            val openSongs = (_detailStack.value.firstOrNull { it.browseId == playlist.browseId }
                ?.songs as? UiState.Success)?.data
            val known = openSongs ?: YtMusicRepository.allSongs(playlist.browseId).getOrNull()
            val knownIds = known?.mapTo(HashSet()) { it.videoId }
            val missing = uniqueSongs.filterNot { it.videoId in knownIds.orEmpty() }
            alreadyThereCount += uniqueSongs.size - missing.size
            missing.chunked(50).forEach { chunk ->
                YtMusicRepository.addToPlaylist(playlist.playlistId, chunk.map { it.videoId }).fold(
                    onSuccess = { returned ->
                        libraryStale = true
                        addedCount += chunk.size
                        chunk.forEach { song ->
                            appendToOpenPlaylist(playlist.browseId, song, returned[song.videoId])
                        }
                    },
                    onFailure = { failedCount += chunk.size },
                )
            }
        }
        onResult(addedCount, alreadyThereCount, failedCount)
    }
}

internal suspend fun MainViewModel.addOne(playlist: UserPlaylist, song: Song): MainViewModel.AddOutcome {
    val openSongs = (_detailStack.value.firstOrNull { it.browseId == playlist.browseId }
        ?.songs as? UiState.Success)?.data
    val known = openSongs
        ?: YtMusicRepository.allSongs(playlist.browseId).getOrNull()
    if (known?.any { it.videoId == song.videoId } == true) return MainViewModel.AddOutcome.ALREADY_THERE
    return YtMusicRepository.addToPlaylist(playlist.playlistId, listOf(song.videoId)).fold(
        onSuccess = { added ->
            libraryStale = true
            appendToOpenPlaylist(playlist.browseId, song, added[song.videoId])
            MainViewModel.AddOutcome.ADDED
        },
        onFailure = { MainViewModel.AddOutcome.FAILED },
    )
}

/** Creates a playlist, seeded with [song] when the flow started from a track's menu. */
internal fun MainViewModel.createPlaylistImpl(title: String, privacy: PlaylistPrivacy, song: Song? = null) {
    if (!requireSignIn()) return
    val name = title.trim().ifBlank { text(R.string.new_playlist) }
    viewModelScope.launch {
        YtMusicRepository.createPlaylist(
            title = name,
            privacy = privacy,
            videoIds = listOfNotNull(song?.videoId),
        ).fold(
            onSuccess = { playlistId ->
                publishCreatedPlaylist(
                    playlistId = playlistId,
                    title = name,
                    subtitle = if (song != null) "1 song" else "",
                    thumbnailUrl = song?.thumbnailUrl,
                )
            },
            onFailure = {},
        )
    }
}

/** Account-only batch create; never falls back to a different destination. */
internal fun MainViewModel.createPlaylistImpl(
    title: String,
    privacy: PlaylistPrivacy,
    songs: List<Song>,
    onResult: (added: Int, alreadyThere: Int, failed: Int) -> Unit,
) {
    if (songs.isEmpty()) {
        onResult(0, 0, 0)
        return
    }
    if (!requireSignIn()) {
        onResult(0, 0, songs.size)
        return
    }
    val name = title.trim().ifBlank { text(R.string.new_playlist) }
    val uniqueSongs = songs.distinctBy { it.videoId }
    viewModelScope.launch {
        val initial = uniqueSongs.take(50)
        val playlistId = YtMusicRepository.createPlaylist(
            title = name,
            privacy = privacy,
            videoIds = initial.map { it.videoId },
        ).getOrNull()
        if (playlistId == null) {
            onResult(0, 0, songs.size)
            return@launch
        }
        val accepted = initial.mapTo(HashSet()) { it.videoId }
        uniqueSongs.drop(50).chunked(50).forEach { chunk ->
            if (YtMusicRepository.addToPlaylist(playlistId, chunk.map { it.videoId }).isSuccess) {
                accepted.addAll(chunk.map { it.videoId })
            }
        }
        publishCreatedPlaylist(
            playlistId = playlistId,
            title = name,
            subtitle = getApplication<Application>().resources.getQuantityString(
                R.plurals.song_count_plural, accepted.size, accepted.size,
            ),
            thumbnailUrl = uniqueSongs.firstOrNull { it.videoId in accepted }?.thumbnailUrl,
        )
        val counted = HashSet<String>()
        var added = 0
        var alreadyThere = 0
        var failed = 0
        songs.forEach { song ->
            when {
                song.videoId !in accepted -> failed++
                counted.add(song.videoId) -> added++
                else -> alreadyThere++
            }
        }
        onResult(added, alreadyThere, failed)
    }
}

/** Publish only metadata established by an acknowledged account create. */
internal fun MainViewModel.publishCreatedPlaylist(
    playlistId: String,
    title: String,
    subtitle: String,
    thumbnailUrl: String?,
) {
    setPlaylistOwned("VL$playlistId", true)
    libraryStale = true
    val created = UserPlaylist(
        playlistId = playlistId,
        title = title,
        subtitle = subtitle,
        thumbnailUrl = thumbnailUrl,
    )
    _playlists.value = listOf(created) +
        _playlists.value.filterNot { it.playlistId == created.playlistId }
    editPlaylistShelf { items ->
        listOf(
            ShelfItem(
                title = created.title,
                subtitle = created.subtitle,
                thumbnailUrl = created.thumbnailUrl,
                videoId = null,
                browseId = created.browseId,
            ),
        ) + items.filterNot { it.browseId == created.browseId }
    }
}

internal fun MainViewModel.createPlaylistWithVideoIdsImpl(
    title: String,
    privacy: PlaylistPrivacy,
    videoIds: List<String>,
    songs: List<Song> = emptyList(),
    /** [savedLocally] is true when the playlist went to this device, not YouTube Music. */
    onResult: ((browseId: String?, title: String, savedLocally: Boolean) -> Unit)? = null,
) {
    val name = title.trim().ifBlank { text(R.string.new_playlist) }
    viewModelScope.launch {
        if (authStore.isSignedIn) {
            val batches = playlistImportBatches(videoIds)
            YtMusicRepository.createPlaylist(
                title = name,
                privacy = privacy,
                videoIds = batches.firstOrNull().orEmpty(),
            ).fold(
                onSuccess = { playlistId ->
                    batches.drop(1).forEach { chunk ->
                        YtMusicRepository.addToPlaylist(playlistId, chunk)
                    }
                    setPlaylistOwned("VL$playlistId", true)
                    libraryStale = true
                    val created = UserPlaylist(
                        playlistId = playlistId,
                        title = name,
                        subtitle = getApplication<Application>().resources.getQuantityString(R.plurals.song_count_plural, batches.sumOf { it.size }, batches.sumOf { it.size }),
                        thumbnailUrl = null,
                    )
                    _playlists.value = listOf(created) +
                        _playlists.value.filterNot { it.playlistId == created.playlistId }
                    editPlaylistShelf { items ->
                        listOf(
                            ShelfItem(
                                title = created.title,
                                subtitle = created.subtitle,
                                thumbnailUrl = created.thumbnailUrl,
                                videoId = null,
                                browseId = created.browseId,
                            ),
                        ) + items.filterNot { it.browseId == created.browseId }
                    }
                    onResult?.invoke(created.browseId, created.title, false)
                },
                onFailure = {
                    val local = com.lilybloom.music.data.spotify.LocalPlaylistStore.savePlaylist(name, songs)
                    onResult?.invoke(local.browseId, local.title, true)
                },
            )
        } else {
            val local = com.lilybloom.music.data.spotify.LocalPlaylistStore.savePlaylist(name, songs)
            onResult?.invoke(local.browseId, local.title, true)
        }
    }
}

/** Drops [song] from the playlist page it is being read on. */
internal fun MainViewModel.removeFromPlaylistImpl(browseId: String, song: Song) {
    val setVideoId = song.setVideoId ?: return
    if (!requireSignIn()) return
    val playlistId = browseId.removePrefix("VL")
    viewModelScope.launch {
        YtMusicRepository.removeFromPlaylist(
            playlistId,
            listOf(setVideoId to song.videoId),
        ).fold(
            onSuccess = {
                libraryStale = true
                _detailStack.value = _detailStack.value.map { page ->
                    val songs = (page.songs as? UiState.Success)?.data
                    if (page.browseId != browseId || songs == null) {
                        page
                    } else {
                        page.copy(
                            songs = UiState.Success(
                                songs.filterNot { it.setVideoId == setVideoId },
                            ),
                        )
                    }
                }
            },
            onFailure = {},
        )
    }
}

/** Adds one of [DetailPage.suggestedSongs] to the playlist it was suggested for. */
internal fun MainViewModel.addSuggestedSongImpl(browseId: String, song: Song) {
    if (com.lilybloom.music.data.spotify.LocalPlaylistStore.getPlaylist(browseId) != null) {
        com.lilybloom.music.data.spotify.LocalPlaylistStore.addSong(browseId, song)
        _detailStack.value = _detailStack.value.map { page ->
            if (page.browseId != browseId) page
            else page.copy(suggestedSongs = page.suggestedSongs.filterNot { it.videoId == song.videoId })
        }
        appendToOpenPlaylist(browseId, song, null)
        return
    }
    if (!requireSignIn()) return
    val playlistId = browseId.removePrefix("VL")
    viewModelScope.launch {
        YtMusicRepository.addToPlaylist(playlistId, listOf(song.videoId)).fold(
            onSuccess = { added ->
                libraryStale = true
                _detailStack.value = _detailStack.value.map { page ->
                    if (page.browseId != browseId) {
                        page
                    } else {
                        page.copy(
                            suggestedSongs = page.suggestedSongs
                                .filterNot { it.videoId == song.videoId },
                        )
                    }
                }
                appendToOpenPlaylist(browseId, song, added[song.videoId])
            },
            onFailure = {},
        )
    }
}

/** Puts [song] at the end of the playlist page at [browseId], if that page is open. */
internal fun MainViewModel.appendToOpenPlaylist(browseId: String, song: Song, setVideoId: String?) {
    val added = song.copy(setVideoId = setVideoId)
    _detailStack.value = _detailStack.value.map { page ->
        if (page.browseId != browseId) return@map page
        val songs = when (val state = page.songs) {
            is UiState.Success -> state.data
            is UiState.Error -> if (state.message == text(R.string.no_tracks_here)) emptyList() else return@map page
            UiState.Loading -> return@map page
        }
        if (songs.any { it.videoId == song.videoId }) return@map page
        page.copy(
            songs = UiState.Success(
                songs + added.copy(
                    thumbnailUrl = added.thumbnailUrl ?: page.thumbnailUrl,
                ),
            ),
        )
    }
}

/** Renames a playlist, and says so everywhere it is named — see [setPlaylistTitle]. */
internal fun MainViewModel.renamePlaylistImpl(playlist: UserPlaylist, title: String) {
    if (!requireSignIn()) return
    val name = title.trim()
    if (name.isBlank() || name == playlist.title) return
    viewModelScope.launch {
        YtMusicRepository.renamePlaylist(playlist.playlistId, name).fold(
            onSuccess = {
                setPlaylistTitle(playlist, name)
                libraryStale = true
            },
            onFailure = {},
        )
    }
}

/** The playlist's entries as they stand on YouTube, for the reorder page. */
internal fun MainViewModel.loadPlaylistEntriesImpl(playlist: UserPlaylist, onResult: (Result<List<Song>>) -> Unit) {
    if (!requireSignIn()) return onResult(Result.failure(IllegalStateException("signed out")))
    viewModelScope.launch {
        onResult(YtMusicRepository.playlistEntries(playlist.browseId))
    }
}

/** Saves a new running order for [playlist], sent as the fewest moves that get from. */
internal fun MainViewModel.reorderPlaylistImpl(
    playlist: UserPlaylist,
    original: List<Song>,
    reordered: List<Song>,
    onResult: (Boolean) -> Unit = {},
) {
    if (!requireSignIn()) return onResult(false)
    viewModelScope.launch {
        YtMusicRepository.reorderPlaylist(
            playlist.playlistId,
            current = original.mapNotNull { it.setVideoId },
            target = reordered.mapNotNull { it.setVideoId },
        ).fold(
            onSuccess = {
                libraryStale = true
                _detailStack.value = _detailStack.value.map { page ->
                    if (page.browseId != playlist.browseId || page.songs !is UiState.Success) {
                        page
                    } else {
                        page.copy(songs = UiState.Success(reordered.withArtwork(page.thumbnailUrl)))
                    }
                }
                onResult(true)
            },
            onFailure = { onResult(false) },
        )
    }
}

internal fun MainViewModel.deletePlaylistImpl(playlist: UserPlaylist) {
    if (!requireSignIn()) return
    viewModelScope.launch {
        YtMusicRepository.deletePlaylist(playlist.playlistId).fold(
            onSuccess = {
                _playlists.value = _playlists.value
                    .filterNot { it.playlistId == playlist.playlistId }
                editPlaylistShelf { items ->
                    items.filterNot { it.browseId == playlist.browseId }
                }
                _detailStack.value = _detailStack.value
                    .filterNot { it.browseId == playlist.browseId }
                navigator.onDetailStackShrunk(_detailStack.value.size)
                libraryStale = true
            },
            onFailure = {},
        )
    }
}

/** Whether [browseId] is a playlist this account can be asked to edit. */
internal fun MainViewModel.editablePlaylistImpl(browseId: String?): UserPlaylist? {
    if (browseId == null || _playlistOwned.value[browseId] != true) return null
    return _playlists.value.firstOrNull { it.browseId == browseId }
}

/** Finds out who made the playlist at [browseId], if it isn't already known. */
internal fun MainViewModel.resolvePlaylistOwnershipImpl(browseId: String?) {
    if (!_signedIn.value || browseId == null) return
    if (browseId in _playlistOwned.value || browseId in ownershipInFlight) return
    if (_playlists.value.none { it.browseId == browseId }) return
    ownershipInFlight += browseId
    viewModelScope.launch {
        YtMusicRepository.playlistOwned(browseId).onSuccess { owned ->
            if (owned != null) setPlaylistOwned(browseId, owned)
        }
        ownershipInFlight -= browseId
    }
}

internal fun MainViewModel.setPlaylistOwned(browseId: String, owned: Boolean) {
    _playlistOwned.value = _playlistOwned.value + (browseId to owned)
}

/** Guards every account write. */
internal fun MainViewModel.requireSignIn(): Boolean = _signedIn.value
