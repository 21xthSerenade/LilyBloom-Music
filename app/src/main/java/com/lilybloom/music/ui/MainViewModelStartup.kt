package com.lilybloom.music.ui

import androidx.lifecycle.viewModelScope
import com.lilybloom.music.R
import com.lilybloom.music.data.AppUpdateChecker
import com.lilybloom.music.data.LocalGroups
import com.lilybloom.music.data.OfflinePlaylists
import com.lilybloom.music.data.innertube.PlaybackTracker
import com.lilybloom.music.data.model.BrowseType
import com.lilybloom.music.data.model.SPOTIFY_PENDING_PREFIX
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.spotify.SpotifyTrack
import com.lilybloom.music.download.Downloads
import com.lilybloom.music.playback.AudioCache
import com.lilybloom.music.playback.BoundedContextRequests
import com.lilybloom.music.ui.screens.CACHE_FOLDER_BROWSE_ID
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

internal fun MainViewModel.startMainViewModelImpl() {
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
        AppUpdateChecker.check(getApplication())
    }
}

internal fun MainViewModel.Companion.browseTypeOf(
    browseId: String,
    fallback: BrowseType = BrowseType.OTHER,
): BrowseType = mainViewModelBrowseTypeOf(browseId, fallback)

internal fun mainViewModelBrowseTypeOf(browseId: String, fallback: BrowseType = BrowseType.OTHER): BrowseType = when {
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

internal fun SpotifyTrack.asPendingSongImpl() = Song(
    videoId = SPOTIFY_PENDING_PREFIX + id,
    title = title,
    artist = artist,
    thumbnailUrl = imageUrl,
    durationText = durationMs.takeIf { it > 0 }?.let { ms ->
        "%d:%02d".format(ms / 60000, ms / 1000 % 60)
    },
    albumName = album,
)

internal fun Throwable.friendlyImpl(text: (Int) -> String): String = when {
    message?.contains("resolve host", true) == true ||
        message?.contains("Unable to resolve", true) == true -> text(R.string.no_internet_connection)
    message?.contains("executor rejected", true) == true ||
        this is java.util.concurrent.RejectedExecutionException ->
        text(R.string.something_went_wrong)
    message?.contains("401") == true || message?.contains("403") == true ->
        text(R.string.youtube_request_rejected)
    else -> message ?: text(R.string.something_went_wrong)
}
