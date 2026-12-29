package com.lilybloom.music

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.model.UiState
import com.lilybloom.music.ui.navigation.AppDestination
import com.lilybloom.music.ui.navigation.AppRoute
import com.lilybloom.music.download.Downloads
import com.lilybloom.music.data.model.DetailPage
import com.lilybloom.music.data.model.PlaybackSourceType
import com.lilybloom.music.playback.QueueSource

/**
 * Route and release-detail pages for one destination. Split out of
 * [RootRow]'s page content verbatim; the tab pages are [TabPageContent].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LilyBloomAppState.PageContent(
    destination: AppDestination,
    pageRoute: AppRoute?,
    page: DetailPage?,
    pageDetailListState: LazyListState,
) {
    if (
        pageRoute == AppRoute.History || pageRoute is AppRoute.LibraryShowAll ||
        pageRoute == AppRoute.Moods || pageRoute == AppRoute.Replay ||
        pageRoute == AppRoute.Spotify || pageRoute == AppRoute.Discord ||
        pageRoute == AppRoute.AccountScrobbling
    ) {
        LibraryRoutesPage(
            pageRoute = pageRoute,
            darkTheme = darkTheme,
            auroraSongColors = auroraSongColors,
            reducePlayerMotion = reducePlayerMotion,
            showNowPlaying = showNowPlaying,
            appForeground = appForeground,
            historyState = historyState,
            historyListState = historyListState,
            player = player,
            historyLabel = historyLabel,
            onMenuFromHistory = { menuFromHistory = true },
            openSongMenu = openSongMenu,
            onSongSwipe = onSongSwipe,
            viewModel = viewModel,
            libraryShowAllGridState = libraryShowAllGridState,
            onLibraryItemClick = onLibraryItemClick,
            onBrowseLongPress = onBrowseLongPress,
            onCreatingPlaylist = { creatingPlaylist = true },
            moodsGridState = moodsGridState,
            playMood = playMood,
            replay = replay,
            account = account,
            setReplayPeriod = setReplayPeriod,
            onReplayStoryChange = { replayStory = it },
            playRadio = playRadio,
            replayLabel = replayLabel,
            openByName = { id, name, subtitle, type, artwork ->
                openByName(id, name, subtitle, type, artwork)
            },
            onReplaySharePageChange = { replaySharePage = it },
            onShowReplayShare = { showReplayShare = true },
            replayListState = replayListState,
            replayLandingPage = replayLandingPage,
            onShowSpotifyLogin = { showSpotifyLogin = true },
            onShowSpotifyCanvasAuth = { showSpotifyCanvasAuth = true },
            onShowDiscordLogin = { showDiscordLogin = true },
            onDiscordDialogChange = { discordDialog = it },
            signedIn = signedIn,
            selectedChannelName = selectedChannelName,
            navigator = navigator,
            onWebSessionChange = { webSession = it },
            onShowAccountSelector = { showAccountSelector = true },
            onShowListenBrainzLogin = { showListenBrainzLogin = true },
            onShowLastfmLogin = { showLastfmLogin = true },
            onShowResonanceLogin = { showResonanceLogin = true },
            onShowWebDavEditor = { showWebDavEditor = true },
            onShowSmbEditor = { showSmbEditor = true },
            playFrom = { songs, index, source -> playbackActions.playFrom(songs, index, source) },
            onCollectionImageMenu = { libraryCardMenu = it },
            contentPadding = listPadding,
        )
    } else if (
        pageRoute == AppRoute.Sources || pageRoute == AppRoute.Downloads ||
        pageRoute == AppRoute.WearOs || pageRoute == AppRoute.DriveBackup ||
        pageRoute == AppRoute.DriveDevices ||
        pageRoute == AppRoute.ListenTogether
    ) {
        ServiceRoutesPage(
            pageRoute = pageRoute,
            navigator = navigator,
            signedIn = signedIn,
            activeJamInviteCode = activeJamInviteCode,
            activeJamInviteServer = activeJamInviteServer,
            driveAlerts = driveAlerts,
            contentPadding = listPadding,
            onEditingSource = { editingSource = it },
            onChoosingSourceQuality = { choosingSourceQuality = it },
            onEditingSourceProxy = { editingSourceProxy = it },
            onShowWebDavEditor = { showWebDavEditor = true },
            onShowSmbEditor = { showSmbEditor = true },
            onConfirmJioSaavn = { confirmJioSaavn = true },
            onInviteHandled = {
                activeJamInviteCode = null
                activeJamInviteServer = null
            },
            onWebSessionChange = { webSession = it },
            onEditingPartyServer = { editingPartyServer = true },
        )
    } else if (
        pageRoute is AppRoute.Poster || pageRoute is AppRoute.LyricVideo || pageRoute is AppRoute.SongGuess ||
        pageRoute == AppRoute.Equalizer ||
        pageRoute == AppRoute.EqualizerPresets ||
        pageRoute is AppRoute.SettingsChoice
    ) {
        StudioRoutesPage(
            pageRoute = pageRoute,
            playerSong = player.song,
            recent = (historyState as? UiState.Success)?.data.orEmpty(),
            library = (libraryState as? UiState.Success)?.data
                ?.let { it.likedSongs + it.librarySongs }
                .orEmpty(),
            liked = (libraryState as? UiState.Success)?.data?.likedSongs.orEmpty(),
            playlists = playlists,
            accountName = account?.name,
            hazeState = hazeState,
            navigator = navigator,
            contentPadding = listPadding,
            onConfirmBitPerfect = { confirmBitPerfect = it },
            onPlaySong = { song -> playbackActions.playFrom(listOf(song), 0, QueueSource("Guess the Song", PlaybackSourceType.BROWSE)) },
        )
    } else if (pageRoute == AppRoute.Settings || pageRoute is AppRoute.SettingsSection) {
        SettingsRoutePage(
            section = (pageRoute as? AppRoute.SettingsSection)?.category,
            navigator = navigator,
            viewModel = viewModel,
            windowWidth = windowWidth,
            signedIn = signedIn,
            account = account,
            contentPadding = listPadding,
            onAppearanceSubPageBackChange = { token, handler ->
                appearanceSubPageBack =
                    nextAppearanceBack(appearanceSubPageBack, token, handler)
            },
            onWebSessionChange = { webSession = it },
            onReplayLandingPageChange = { replayLandingPage = it },
            onShowLyricsSources = { showLyricsSources = true },
            onShowHomeLayoutEditor = { showHomeLayoutEditor = true },
            onShowTranslationLanguage = { showTranslationLanguage = true },
            onShowSpotifyCanvasAuth = { showSpotifyCanvasAuth = true },
            onShowAppLanguage = { showAppLanguage = true },
            onEditingSignatureApi = { editingSignatureApi = true },
            onShowProxyEditor = { showProxyEditor = true },
            onConfirmBitPerfect = { confirmBitPerfect = it },
            onConfirmFixedVolume = { confirmFixedVolume = true },
        )
    } else if (page != null) {
        DetailRoutePage(
            page = page,
            onCollectionImageMenu = { libraryCardMenu = it },
            savedCollections = savedCollections,
            localFolderStates = localFolderStates,
            folderSortOf = folderSortOf,
            folderViewTypeOf = folderViewTypeOf,
            viewModel = viewModel,
            openBrowseMenu = openBrowseMenu,
            scope = scope,
            webdavUrl = webdavUrl,
            uploadToWebDav = uploadToWebDav,
            downloadFromCache = downloadFromCache,
            removeFromCache = removeFromCache,
            offlinePlaylistGroups = offlinePlaylistGroups,
            onCreatingOfflinePlaylist = { creatingOfflinePlaylist = true },
            refusedByHost = refusedByHost,
            playFrom = { songs, index, source, bounded, token ->
                playbackActions.playFrom(songs, index, source, bounded, token)
            },
            reorderTarget = reorderTarget,
            onReorderTargetChange = { reorderTarget = it },
            player = player,
            pageDetailListState = pageDetailListState,
            detailActiveShelf = detailActiveShelf,
            navigator = navigator,
            openSongMenu = openSongMenu,
            onSongSwipe = onSongSwipe,
            playRadio = playRadio,
            shelfSong = shelfSong,
            onShelfLongPress = onShelfLongPress,
            detailSearching = detailSearching,
            detail = detail,
            onDetailSearchingChange = { detailSearching = it },
            signedIn = signedIn,
            releaseLibrary = releaseLibrary,
            songSort = songSort,
            openLyricVideoStudio = openLyricVideoStudio,
            reorderEntries = reorderEntries,
            reorderSaving = reorderSaving,
            onReorderSavingChange = { reorderSaving = it },
            showQueueNotice = showQueueNotice,
            contentPadding = listPadding,
        )
    } else {
        TabPageContent(destination)
    }
}
