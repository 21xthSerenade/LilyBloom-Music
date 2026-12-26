package com.lilybloom.music

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.rounded.History
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.ui.haptics.rememberHaptics
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lilybloom.music.auth.WebSessionMode
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.innertube.InnertubeParser
import com.lilybloom.music.data.model.BrowseType
import com.lilybloom.music.data.model.PlaybackSourceType
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.UiState
import com.lilybloom.music.data.model.EntityType
import com.lilybloom.music.data.model.SearchHistoryEntity
import kotlinx.coroutines.Job
import com.lilybloom.music.ui.components.LocalPlayingBarsMotion
import com.lilybloom.music.ui.navigation.AppDestination
import com.lilybloom.music.ui.navigation.AppRoute
import com.lilybloom.music.ui.screens.HomeStreakCard
import com.lilybloom.music.ui.screens.LibraryStreakPanel
import com.lilybloom.music.ui.screens.LibraryReplayEntry
import com.lilybloom.music.ui.screens.libraryDeviceItems
import com.lilybloom.music.ui.screens.libraryLinks
import com.lilybloom.music.ui.screens.LibrarySpotifyPlaylists
import com.lilybloom.music.data.spotify.SPOTIFY_PAGE_PREFIX
import com.lilybloom.music.playback.QueueSource
import com.lilybloom.music.download.Downloads
import com.lilybloom.music.ui.components.BrowseTarget
import com.lilybloom.music.ui.components.withPlaylistCover
import com.lilybloom.music.ui.MainViewModel
import com.lilybloom.music.ui.SearchSource
import com.lilybloom.music.ui.components.BottomFadeScrim
import com.lilybloom.music.ui.components.FloatingBarsTapGuard
import com.lilybloom.music.ui.components.FLOATING_BAR_MAX_WIDTH
import com.lilybloom.music.ui.components.FloatingBottomBar
import com.lilybloom.music.ui.components.GlassNavBar
import com.lilybloom.music.ui.components.backdrop.backdrops.layerBackdrop
import com.lilybloom.music.ui.components.backdrop.backdrops.snapshotBackdropSource
import com.lilybloom.music.data.sources.SourceRegistry
import com.lilybloom.music.ui.components.MiniPlayer
import com.lilybloom.music.ui.components.QueueActionNoticeHost
import com.lilybloom.music.ui.screens.SegmentedControl
import com.lilybloom.music.ui.components.topBarHeight
import com.lilybloom.music.ui.player.rememberMiniAutoMixArtwork
import androidx.compose.ui.layout.onSizeChanged
import com.lilybloom.music.ui.screens.ExploreScreen
import com.lilybloom.music.ui.screens.HomeScreen
import com.lilybloom.music.ui.screens.MixesScreen
import com.lilybloom.music.ui.screens.LibraryScreen
import com.lilybloom.music.ui.screens.MoodGenrePlaylistsScreen
import com.lilybloom.music.ui.screens.SearchScreen
import com.lilybloom.music.ui.replay.cards
import com.lilybloom.music.ui.theme.lilyGradientBackground
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.launch
import com.lilybloom.music.data.model.DetailPage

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
        pageRoute is AppRoute.Poster || pageRoute is AppRoute.LyricVideo ||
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
            hazeState = hazeState,
            navigator = navigator,
            contentPadding = listPadding,
            onConfirmBitPerfect = { confirmBitPerfect = it },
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
