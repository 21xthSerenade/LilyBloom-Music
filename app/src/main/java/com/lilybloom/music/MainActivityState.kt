package com.lilybloom.music

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.UiState
import com.lilybloom.music.data.model.UserPlaylist
import com.lilybloom.music.data.settings.BitPerfectMode
import com.lilybloom.music.ui.screens.DriveBackupAlerts
import com.lilybloom.music.ui.screens.DiscordDialog
import com.lilybloom.music.ui.components.BrowseTarget
import com.lilybloom.music.ui.components.PlaylistCoverTarget
import com.lilybloom.music.ui.components.HeldItem
import com.lilybloom.music.ui.MainViewModel
import com.lilybloom.music.data.sources.SourceConfig
import com.lilybloom.music.data.sources.SourceRegistry
import kotlinx.coroutines.CompletableDeferred
import androidx.compose.ui.geometry.Rect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.model.withoutVideos
import com.lilybloom.music.data.settings.AppSettings
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.lilybloom.music.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.lilybloom.music.ui.components.backdrop.backdrops.rememberSnapshotBackdrop

@Composable
internal fun rememberMenuDialogStates(): MenuDialogStates {
    val editingSourceState = remember { mutableStateOf<SourceConfig?>(null) }
    val editingSourceProxyState = remember { mutableStateOf<SourceConfig?>(null) }
    val showProxyEditorState = remember { mutableStateOf(false) }
    val choosingSourceQualityState = remember { mutableStateOf<SourceConfig?>(null) }
    val confirmJioSaavnState = remember { mutableStateOf(false) }
    val confirmBitPerfectState = remember { mutableStateOf<BitPerfectMode?>(null) }
    val confirmFixedVolumeState = remember { mutableStateOf(false) }
    val driveAlerts = remember { DriveBackupAlerts() }
    /** An addon search row tapped while the quality setting skips its addon. */
    val blockedAddonSongState = remember { mutableStateOf<com.lilybloom.music.data.model.Song?>(null) }
    /** An addon a download just went ahead without, and why. */
    val addonLeftOutOfDownloadState = remember {
        mutableStateOf<Pair<String, SourceRegistry.DownloadExclusion>?>(null)
    }
    val editingPartyServerState = remember { mutableStateOf(false) }
    val editingSignatureApiState = remember { mutableStateOf(false) }
    val librarySortMenuOpenState = remember { mutableStateOf(false) }
    val showLyricsSourcesState = remember { mutableStateOf(false) }
    val showHomeLayoutEditorState = remember { mutableStateOf(false) }
    val showAppLanguageState = remember { mutableStateOf(false) }
    val showTranslationLanguageState = remember { mutableStateOf(false) }
    val showAccountSelectorState = remember { mutableStateOf(false) }
    val showListenBrainzLoginState = remember { mutableStateOf(false) }
    val showLastfmLoginState = remember { mutableStateOf(false) }
    val showResonanceLoginState = remember { mutableStateOf(false) }
    val showWebDavEditorState = remember { mutableStateOf(false) }
    val showSmbEditorState = remember { mutableStateOf(false) }
    val showDiscordLoginState = remember { mutableStateOf(false) }
    val showSpotifyLoginState = remember { mutableStateOf(false) }
    val discordDialogState = remember { mutableStateOf<DiscordDialog?>(null) }
    val songActionsState = remember { mutableStateOf<Song?>(null) }
    val showLyricsOffsetState = remember { mutableStateOf(false) }
    /** Whether the track menu that is up was opened from the player. */
    val menuFromPlayerState = remember { mutableStateOf(false) }
    /** Whether the track menu was opened from a row in the player's queue. */
    val menuFromQueueState = remember { mutableStateOf(false) }
    /** Whether the track menu was opened from the History screen. */
    val menuFromHistoryState = remember { mutableStateOf(false) }
    /** The row or card that was held to open the track menu. */
    val songMenuOriginState = remember { mutableStateOf<HeldItem?>(null) }
    /** The ⋮ or ⋯ the track menu was opened from, for [IosMenuPopover] to hang off. */
    val songMenuAnchorState = remember { mutableStateOf<Rect?>(null) }
    /** A still of the player for its ⋯ menu to blur — see the player's sheet below. */
    val playerBackdrop = rememberSnapshotBackdrop()
    /** The player live instead, while it is a full-screen Spotify Canvas. */
    val livePlayerBackdrop = rememberLayerBackdrop()
    val playerLiveCanvasState = remember { mutableStateOf(false) }
    /** The same for a ⋮ or ⋯ menu over a page: a still of everything under it. */
    val pageBackdrop = rememberSnapshotBackdrop()
    val linksLoadingState = remember { mutableStateOf(false) }
    val playlistTargetState = remember { mutableStateOf<Song?>(null) }
    val artistPickerTargetState = remember { mutableStateOf<Song?>(null) }
    val albumPlaylistTargetState = remember { mutableStateOf<BrowseTarget?>(null) }
    val queuePlaylistSongsState = remember { mutableStateOf<List<Song>?>(null) }
    val queuePlaylistCompletionState = remember { mutableStateOf<CompletableDeferred<Boolean>?>(null) }
    val creatingPlaylistState = remember { mutableStateOf(false) }
    val offlinePlaylistTargetState = remember { mutableStateOf<Song?>(null) }
    val creatingOfflinePlaylistState = remember { mutableStateOf(false) }
    val showSpotifyImportDialogState = remember { mutableStateOf(false) }
    val browseActionsState = remember { mutableStateOf<BrowseTarget?>(null) }
    /** The card held to open [browseActions] — see [songMenuOrigin]. */
    val browseMenuOriginState = remember { mutableStateOf<HeldItem?>(null) }
    /** The ⋯ [browseActions] was opened from — see [songMenuAnchor]. */
    val browseMenuAnchorState = remember { mutableStateOf<Rect?>(null) }
    /** Rename asked for from the menu, which hands it on to a sheet holding only the form. */
    val browseRenameInSheetState = remember { mutableStateOf(false) }
    /** The playlist whose local cover is being changed, or null. */
    val coverTargetState = remember { mutableStateOf<PlaylistCoverTarget?>(null) }
    val libraryCardMenuState = remember { mutableStateOf<ShelfItem?>(null) }
    /** The playlist being rearranged, or null when the reorder page is shut. */
    val reorderTargetState = remember { mutableStateOf<UserPlaylist?>(null) }
    /** Its entries as YouTube has them now — fetched fresh when the sheet opens. */
    val reorderEntriesState = remember { mutableStateOf<UiState<List<Song>>>(UiState.Loading) }
    val reorderSavingState = remember { mutableStateOf(false) }
    return MenuDialogStates(
        editingSourceState, editingSourceProxyState, showProxyEditorState, choosingSourceQualityState,
        confirmJioSaavnState, confirmBitPerfectState, confirmFixedVolumeState, driveAlerts,
        blockedAddonSongState, addonLeftOutOfDownloadState, editingPartyServerState, editingSignatureApiState,
        librarySortMenuOpenState, showLyricsSourcesState, showHomeLayoutEditorState, showAppLanguageState,
        showTranslationLanguageState, showAccountSelectorState, showListenBrainzLoginState, showLastfmLoginState,
        showResonanceLoginState, showWebDavEditorState, showSmbEditorState, showDiscordLoginState,
        showSpotifyLoginState, discordDialogState, songActionsState, showLyricsOffsetState,
        menuFromPlayerState, menuFromQueueState, menuFromHistoryState, songMenuOriginState,
        songMenuAnchorState, playerBackdrop, livePlayerBackdrop, playerLiveCanvasState,
        pageBackdrop, linksLoadingState, playlistTargetState, artistPickerTargetState,
        albumPlaylistTargetState, queuePlaylistSongsState, queuePlaylistCompletionState, creatingPlaylistState,
        offlinePlaylistTargetState, creatingOfflinePlaylistState, showSpotifyImportDialogState, browseActionsState,
        browseMenuOriginState, browseMenuAnchorState, browseRenameInSheetState, coverTargetState,
        libraryCardMenuState, reorderTargetState, reorderEntriesState, reorderSavingState,
    )
}

@Composable
internal fun rememberHomeFeedState(viewModel: MainViewModel): HomeFeedState {
    val homeState by viewModel.home.collectAsStateWithLifecycle()
    val hideRecentsState = AppSettings.hideRecents.collectAsStateWithLifecycle()
    val hideRecents by hideRecentsState
    val hideHomeVideos by AppSettings.hideHomeVideos.collectAsStateWithLifecycle()
    val hideTopPicksState = AppSettings.hideTopPicks.collectAsStateWithLifecycle()
    val hideTopPicks by hideTopPicksState
    val hideHomeChipsState = AppSettings.hideHomeChips.collectAsStateWithLifecycle()
    val hideHomeChips by hideHomeChipsState
    val hideHomeMoodsState = AppSettings.hideHomeMoods.collectAsStateWithLifecycle()
    val hideHomeMoods by hideHomeMoodsState
    val homeLayoutState = AppSettings.homeLayout.collectAsStateWithLifecycle()
    val homeLayout by homeLayoutState
    val visibleHomeState = remember(homeState, hideHomeVideos, hideRecents) {
        val loaded = homeState as? UiState.Success
        if (loaded != null && (hideHomeVideos || hideRecents)) {
            var shelves = loaded.data
            if (hideRecents) shelves = shelves.filterNot { it.title == YtMusicRepository.RECENT_TITLE }
            if (hideHomeVideos) shelves = shelves.withoutVideos()
            UiState.Success(shelves)
        } else {
            homeState
        }
    }
    val homeLoadingMoreState = viewModel.homeLoadingMore.collectAsStateWithLifecycle()
    val homeLoadingMore by homeLoadingMoreState
    val homeChipsState = viewModel.homeChips.collectAsStateWithLifecycle()
    val homeChips by homeChipsState
    val selectedHomeChipState = viewModel.selectedHomeChip.collectAsStateWithLifecycle()
    val selectedHomeChip by selectedHomeChipState
    LaunchedEffect(hideHomeChips) {
        if (hideHomeChips && viewModel.selectedHomeChip.value != null) viewModel.selectHomeChip(null)
    }
    val homeChipFeed by viewModel.homeChipFeed.collectAsStateWithLifecycle()
    val homeChipLoadingMoreState = viewModel.homeChipLoadingMore.collectAsStateWithLifecycle()
    val homeChipLoadingMore by homeChipLoadingMoreState
    val visibleHomeChipFeed = remember(homeChipFeed, hideHomeVideos) {
        val loaded = homeChipFeed as? UiState.Success
        if (loaded != null && hideHomeVideos) UiState.Success(loaded.data.withoutVideos()) else homeChipFeed
    }
    val homeRecentlyPlayedLoadingState = viewModel.homeRecentlyPlayedLoading.collectAsStateWithLifecycle()
    val homeRecentlyPlayedLoading by homeRecentlyPlayedLoadingState
    val topPicksState = viewModel.topPicks.collectAsStateWithLifecycle()
    val topPicks by topPicksState
    val topPicksLoadingState = viewModel.topPicksLoading.collectAsStateWithLifecycle()
    val topPicksLoading by topPicksLoadingState
    return HomeFeedState(
        hideRecentsState, hideTopPicksState, hideHomeChipsState, hideHomeMoodsState,
        homeLayoutState, visibleHomeState, homeLoadingMoreState, homeChipsState,
        selectedHomeChipState, homeChipLoadingMoreState, visibleHomeChipFeed,
        homeRecentlyPlayedLoadingState, topPicksState, topPicksLoadingState,
    )
}

