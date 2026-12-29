package com.lilybloom.music

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lilybloom.music.auth.WebSessionMode
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.NerdStats
import com.lilybloom.music.data.model.BrowseType
import com.lilybloom.music.data.model.LikeStatus
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.navigation.AppRoute
import com.lilybloom.music.playback.OriginalVersion
import com.lilybloom.music.download.Downloads
import com.lilybloom.music.data.PlaylistCoverStore
import com.lilybloom.music.ui.components.withPlaylistCover
import com.lilybloom.music.ui.components.withPlaylistCovers
import com.lilybloom.music.ui.MainViewModel
import com.lilybloom.music.data.OfflinePlaylists
import com.lilybloom.music.data.toGroup
import com.lilybloom.music.data.settings.LibraryViewType
import com.lilybloom.music.data.settings.LocalMusicSort
import com.lilybloom.music.data.settings.SongSort
import com.lilybloom.music.ui.replay.ReplayStoryPage

internal class LibrarySearchState(
    val queryState: androidx.compose.runtime.State<String>,
    val resultsState: androidx.compose.runtime.State<com.lilybloom.music.data.model.UiState<List<com.lilybloom.music.data.model.SearchResult>>?>,
    val exploreStateState: androidx.compose.runtime.State<com.lilybloom.music.data.model.UiState<List<com.lilybloom.music.data.model.MoodGenreSection>>>,
    val mixesStateState: androidx.compose.runtime.State<com.lilybloom.music.data.model.UiState<List<com.lilybloom.music.data.model.KeyedMix>>>,
    val selectedMoodGenreState: androidx.compose.runtime.State<com.lilybloom.music.data.model.MoodGenre?>,
    val selectedMoodGenre: com.lilybloom.music.data.model.MoodGenre?,
    val moodGenreShelvesState: androidx.compose.runtime.State<com.lilybloom.music.data.model.UiState<List<com.lilybloom.music.data.model.HomeShelf>>>,
    val libraryStateState: androidx.compose.runtime.State<com.lilybloom.music.data.model.UiState<com.lilybloom.music.data.model.LibraryPage>>,
    val filterState: androidx.compose.runtime.State<com.lilybloom.music.data.model.SearchFilter>,
    val searchSourceState: androidx.compose.runtime.State<com.lilybloom.music.ui.SearchSource>,
    val libraryResultsState: androidx.compose.runtime.State<com.lilybloom.music.data.model.UiState<List<Song>>?>,
    val addonResultsState: androidx.compose.runtime.State<com.lilybloom.music.data.model.UiState<List<Song>>?>,
    val addonCeiling: com.lilybloom.music.data.settings.AudioQuality,
    val signedInState: androidx.compose.runtime.State<Boolean>,
    val signedIn: Boolean,
    val activeJamInviteCodeState: androidx.compose.runtime.MutableState<String?>,
    val activeJamInviteServerState: androidx.compose.runtime.MutableState<String?>,
    val accountState: androidx.compose.runtime.State<com.lilybloom.music.data.model.Account?>,
    val account: com.lilybloom.music.data.model.Account?,
    val selectedChannelNameState: androidx.compose.runtime.State<String?>,
    val googleAccountsState: androidx.compose.runtime.State<List<com.lilybloom.music.auth.GoogleAccountSession>>,
    val activeAccountIdState: androidx.compose.runtime.State<String?>,
    val activeProfileIdState: androidx.compose.runtime.State<String?>,
    val historyStateState: androidx.compose.runtime.State<com.lilybloom.music.data.model.UiState<List<Song>>>,
    val lyricsSnapshotRaw: com.lilybloom.music.ui.player.LyricsSnapshot,
    val searchHistoryState: androidx.compose.runtime.State<List<com.lilybloom.music.data.model.SearchHistoryEntity>>,
    val searchSuggestionsState: androidx.compose.runtime.State<List<String>>,
    val searchLoadingMoreState: androidx.compose.runtime.State<Boolean>,
    val searchScrollResetState: androidx.compose.runtime.State<Int>,
    val releaseLibraryState: androidx.compose.runtime.State<Map<String, com.lilybloom.music.data.model.LibraryState>>,
    val isLocalDetail: Boolean,
    val isReleaseDetail: Boolean,
    val songSort: SongSort,
    val songSortMenuOpenState: androidx.compose.runtime.MutableState<Boolean>,
    val folderSortOf: (String) -> LocalMusicSort,
    val folderViewTypeOf: (String) -> LibraryViewType,
    val folderMenuOpenState: androidx.compose.runtime.MutableState<Boolean>,
    val detailSearchingState: androidx.compose.runtime.MutableState<Boolean>,
    val offlinePlaylistsState: androidx.compose.runtime.State<List<com.lilybloom.music.data.OfflinePlaylist>>,
    val offlinePlaylistGroups: List<com.lilybloom.music.data.LocalGroup>,
    val likeStatusOf: (Song) -> LikeStatus,
    val toggleLikeOf: (Song) -> Unit,
    val pinnedToOriginalState: androidx.compose.runtime.State<Set<String>>,
    val qualityUpgradesInFlightState: androidx.compose.runtime.State<Set<String>>,
    val playlistsState: androidx.compose.runtime.State<List<com.lilybloom.music.data.model.UserPlaylist>>,
    val playlistsLoadingState: androidx.compose.runtime.State<Boolean>,
    val webdavUrlState: androidx.compose.runtime.State<String>,
    val librarySortState: androidx.compose.runtime.State<com.lilybloom.music.data.settings.LibrarySort>,
    val savedCollectionsState: androidx.compose.runtime.State<Map<String, com.lilybloom.music.download.SavedCollection>>,
    val downloadedReleases: List<com.lilybloom.music.download.SavedCollection>,
    val localPlaylistsState: androidx.compose.runtime.State<List<com.lilybloom.music.data.spotify.LocalPlaylist>>,
    val localPlaylistItems: List<ShelfItem>,
    val downloadIdFor: (String?) -> String?,
)

@Composable
internal fun rememberLibrarySearchState(
    viewModel: MainViewModel,
    detail: com.lilybloom.music.data.model.DetailPage?,
    topDetail: com.lilybloom.music.data.model.DetailPage?,
    dismissPlayer: () -> Unit,
    replayStoryState: androidx.compose.runtime.MutableState<com.lilybloom.music.ui.replay.ReplayStoryPage?>,
    showReplayShareState: androidx.compose.runtime.MutableState<Boolean>,
    webSessionState: androidx.compose.runtime.MutableState<com.lilybloom.music.auth.WebSessionMode?>,
    navigator: com.lilybloom.music.ui.navigation.AppNavigator,
): LibrarySearchState {
    var replayStory by replayStoryState
    var showReplayShare by showReplayShareState
    var webSession by webSessionState
    val queryState = viewModel.query.collectAsStateWithLifecycle()
    val query by queryState
    val resultsState = viewModel.results.collectAsStateWithLifecycle()
    val results by resultsState
    val exploreStateState = viewModel.explore.collectAsStateWithLifecycle()
    val exploreState by exploreStateState
    val mixesStateState = viewModel.mixes.collectAsStateWithLifecycle()
    val mixesState by mixesStateState
    val selectedMoodGenreState = viewModel.selectedMoodGenre.collectAsStateWithLifecycle()
    val selectedMoodGenre by selectedMoodGenreState
    val moodGenreShelvesState = viewModel.moodGenreShelves.collectAsStateWithLifecycle()
    val moodGenreShelves by moodGenreShelvesState
    val libraryStateState = viewModel.library.collectAsStateWithLifecycle()
    val libraryState by libraryStateState
    val filterState = viewModel.filter.collectAsStateWithLifecycle()
    val filter by filterState
    val searchSourceState = viewModel.searchSource.collectAsStateWithLifecycle()
    val searchSource by searchSourceState
    val libraryResultsState = viewModel.libraryResults.collectAsStateWithLifecycle()
    val libraryResults by libraryResultsState
    val addonResultsState = viewModel.addonResults.collectAsStateWithLifecycle()
    val addonResults by addonResultsState
    val addonCeiling = collectAddonCeiling()
    val signedInState = viewModel.signedIn.collectAsStateWithLifecycle()
    val signedIn by signedInState
    val activeJamInviteCodeState = rememberSaveable { mutableStateOf<String?>(null) }
    var activeJamInviteCode by activeJamInviteCodeState
    val activeJamInviteServerState = rememberSaveable { mutableStateOf<String?>(null) }
    var activeJamInviteServer by activeJamInviteServerState
    RevealEffects(
        signedIn = signedIn,
        activeJamInviteCode = activeJamInviteCode,
        onJamInvite = { code, server ->
            activeJamInviteCode = code
            activeJamInviteServer = server
            dismissPlayer()
            replayStory = null
            showReplayShare = false
            webSession = null
            navigator.reset(AppRoute.Settings, AppRoute.ListenTogether)
        },
        onGuessInvite = { invite ->
            dismissPlayer()
            replayStory = null
            showReplayShare = false
            webSession = null
            navigator.reset(AppRoute.SongGuess(invite.code, invite.serverUrl))
            viewModel.loadHistory()
            viewModel.loadPlaylists()
        },
        onFloatingSettings = {
            dismissPlayer()
            replayStory = null
            showReplayShare = false
            webSession = null
            navigator.reset(AppRoute.Settings)
        },
        onSignedInInvite = {
            navigator.pushAll(AppRoute.Settings, AppRoute.ListenTogether)
        },
    )
    val accountState = viewModel.account.collectAsStateWithLifecycle()
    val account by accountState
    val selectedChannelNameState = viewModel.selectedChannelName.collectAsStateWithLifecycle()
    val selectedChannelName by selectedChannelNameState
    val googleAccountsState = viewModel.googleAccounts.collectAsStateWithLifecycle()
    val googleAccounts by googleAccountsState
    val activeAccountIdState = viewModel.activeAccountId.collectAsStateWithLifecycle()
    val activeAccountId by activeAccountIdState
    val activeProfileIdState = viewModel.activeProfileId.collectAsStateWithLifecycle()
    val activeProfileId by activeProfileIdState
    val historyStateState = viewModel.history.collectAsStateWithLifecycle()
    val historyState by historyStateState
    val lyricsSnapshotRaw by viewModel.lyricsSnapshot.collectAsStateWithLifecycle()
    val searchHistoryState = viewModel.searchHistory.collectAsStateWithLifecycle()
    val searchHistory by searchHistoryState
    val searchSuggestionsState = viewModel.suggestions.collectAsStateWithLifecycle()
    val searchSuggestions by searchSuggestionsState
    val searchLoadingMoreState = viewModel.searchLoadingMore.collectAsStateWithLifecycle()
    val searchLoadingMore by searchLoadingMoreState
    val searchScrollResetState = viewModel.searchScrollReset.collectAsStateWithLifecycle()
    val searchScrollReset by searchScrollResetState
    val releaseLibraryState = viewModel.releaseLibrary.collectAsStateWithLifecycle()
    val releaseLibrary by releaseLibraryState
    val isLocalDetail = detail?.browseId.isDeviceFolder()
    val isReleaseDetail = detail != null && !isLocalDetail && detail.type != BrowseType.ARTIST
    val detailSongSorts by AppSettings.detailSongSorts.collectAsStateWithLifecycle()
    val songSort = topDetail?.browseId?.let { detailSongSorts[it] } ?: SongSort.DEFAULT
    val songSortMenuOpenState = remember { mutableStateOf(false) }
    var songSortMenuOpen by songSortMenuOpenState
    val downloadedMusicSort by AppSettings.downloadedMusicSort.collectAsStateWithLifecycle()
    val localMusicSort by AppSettings.localMusicSort.collectAsStateWithLifecycle()
    val downloadedMusicViewType by AppSettings.downloadedMusicViewType.collectAsStateWithLifecycle()
    val localMusicViewType by AppSettings.localMusicViewType.collectAsStateWithLifecycle()
    val folderSortOf: (String) -> LocalMusicSort = { id ->
        if (id == "local:downloads") downloadedMusicSort else localMusicSort
    }
    val folderViewTypeOf: (String) -> LibraryViewType = { id ->
        if (id == "local:downloads") downloadedMusicViewType else localMusicViewType
    }
    val folderMenuOpenState = remember { mutableStateOf(false) }
    var folderMenuOpen by folderMenuOpenState
    val detailSearchingState = rememberSaveable(topDetail?.browseId) { mutableStateOf(false) }
    var detailSearching by detailSearchingState
    val likeStatuses by viewModel.likeStatuses.collectAsStateWithLifecycle()
    val offlineLiked by OfflinePlaylists.liked.collectAsStateWithLifecycle()
    val offlinePlaylistsState = OfflinePlaylists.playlists.collectAsStateWithLifecycle()
    val offlinePlaylists by offlinePlaylistsState
    val offlinePlaylistGroups = remember(offlinePlaylists) { offlinePlaylists.map { it.toGroup() } }
    val likeStatusOf: (Song) -> LikeStatus = { song ->
        val uri = song.localUri
        when {
            uri != null -> if (uri in offlineLiked) LikeStatus.LIKE else LikeStatus.INDIFFERENT
            else -> likeStatuses[song.videoId] ?: LikeStatus.INDIFFERENT
        }
    }
    val toggleLikeOf: (Song) -> Unit = { song ->
        if (song.localUri != null) OfflinePlaylists.toggleLike(song) else viewModel.toggleLike(song.videoId)
    }
    val pinnedToOriginalState = OriginalVersion.pinned.collectAsStateWithLifecycle()
    val pinnedToOriginal by pinnedToOriginalState
    val qualityUpgradesInFlightState = NerdStats.racingLossless.collectAsStateWithLifecycle()
    val qualityUpgradesInFlight by qualityUpgradesInFlightState
    val playlistsState = viewModel.playlists.collectAsStateWithLifecycle()
    val playlists by playlistsState
    val playlistsLoadingState = viewModel.playlistsLoading.collectAsStateWithLifecycle()
    val playlistsLoading by playlistsLoadingState
    val coverVersions by PlaylistCoverStore.versions.collectAsStateWithLifecycle()
    val libraryStateWithCovers = remember(libraryState, coverVersions) {
        libraryState.withPlaylistCovers()
    }

    val savedDownloads by Downloads.saved.collectAsStateWithLifecycle()
    val localMusicFolderUri by AppSettings.localMusicFolderUri.collectAsStateWithLifecycle()
    val filterNonMusicAudio by AppSettings.filterNonMusicAudio.collectAsStateWithLifecycle()
    val webdavUrlState = AppSettings.webdavUrl.collectAsStateWithLifecycle()
    val webdavUrl by webdavUrlState
    val smbHost by AppSettings.smbHost.collectAsStateWithLifecycle()
    val librarySortState = AppSettings.librarySort.collectAsStateWithLifecycle()
    val librarySort by librarySortState
    val savedCollectionsState = Downloads.collections.collectAsStateWithLifecycle()
    val savedCollections by savedCollectionsState
    val downloadedReleases = remember(savedCollections, savedDownloads) {
        Downloads.savedReleases()
    }
    val localPlaylistsState = com.lilybloom.music.data.spotify.LocalPlaylistStore.playlists.collectAsStateWithLifecycle()
    val localPlaylists by localPlaylistsState
    val localPlaylistSubtitles = localPlaylists.map { playlist ->
        stringResource(R.string.local_playlist_subtitle, playlist.songs.size)
    }
    val localPlaylistItems = remember(localPlaylists, localPlaylistSubtitles, coverVersions) {
        localPlaylists.mapIndexed { index, playlist ->
            ShelfItem(
                title = playlist.title,
                subtitle = localPlaylistSubtitles[index],
                thumbnailUrl = playlist.songs.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }?.thumbnailUrl,
                videoId = null,
                browseId = playlist.browseId,
            ).withPlaylistCover()
        }
    }
    val downloadIdFor: (String?) -> String? = { id ->
        id?.let { Downloads.recordIdOf(it) ?: it }?.takeIf { it in savedCollections }
    }
    LocalDetailReloadEffects(
        viewModel = viewModel,
        topDetail = topDetail,
        savedDownloads = savedDownloads,
        savedCollections = savedCollections,
        offlinePlaylists = offlinePlaylists,
        localMusicFolderUri = localMusicFolderUri,
        filterNonMusicAudio = filterNonMusicAudio,
        webdavUrl = webdavUrl,
        smbHost = smbHost,
    )
    return LibrarySearchState(
        queryState, resultsState, exploreStateState, mixesStateState,
        selectedMoodGenreState, selectedMoodGenre, moodGenreShelvesState, libraryStateState,
        filterState, searchSourceState, libraryResultsState, addonResultsState,
        addonCeiling, signedInState, signedIn, activeJamInviteCodeState,
        activeJamInviteServerState, accountState, account, selectedChannelNameState,
        googleAccountsState, activeAccountIdState, activeProfileIdState, historyStateState,
        lyricsSnapshotRaw, searchHistoryState, searchSuggestionsState, searchLoadingMoreState,
        searchScrollResetState, releaseLibraryState, isLocalDetail, isReleaseDetail,
        songSort, songSortMenuOpenState, folderSortOf, folderViewTypeOf,
        folderMenuOpenState, detailSearchingState, offlinePlaylistsState, offlinePlaylistGroups,
        likeStatusOf, toggleLikeOf, pinnedToOriginalState, qualityUpgradesInFlightState,
        playlistsState, playlistsLoadingState, webdavUrlState, librarySortState,
        savedCollectionsState, downloadedReleases, localPlaylistsState, localPlaylistItems,
        downloadIdFor,
    )
}
