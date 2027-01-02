package com.lilybloom.music.ui

import android.app.Application
import androidx.lifecycle.viewModelScope
import com.lilybloom.music.R
import com.lilybloom.music.data.LocalMediaRepository
import com.lilybloom.music.data.model.SPOTIFY_MISSING_PREFIX
import com.lilybloom.music.data.spotify.SPOTIFY_PAGE_PREFIX
import com.lilybloom.music.data.spotify.SpotifyImporter
import com.lilybloom.music.data.spotify.SpotifyLibrary
import com.lilybloom.music.data.model.BrowseType
import com.lilybloom.music.data.model.DetailPage
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.UiState
import com.lilybloom.music.download.Downloads
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import com.lilybloom.music.playback.AudioCache
import com.lilybloom.music.ui.screens.CACHE_FOLDER_BROWSE_ID
import com.lilybloom.music.data.LocalGroup
import com.lilybloom.music.data.LocalGroups
import com.lilybloom.music.data.OfflinePlaylists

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
