package com.lilybloom.music

import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lilybloom.music.auth.WebSessionMode
import com.lilybloom.music.data.AppUpdateChecker
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.components.VolumeHud
import com.lilybloom.music.ui.navigation.AppRoute
import com.lilybloom.music.playback.PlayerDeepLink
import com.lilybloom.music.playback.autoplayEnabledFor
import com.lilybloom.music.ui.MainViewModel
import com.lilybloom.music.ui.components.floatingtabbar.rememberFloatingTabBarScrollConnection
import com.lilybloom.music.ui.components.LocalLiquidGlassEnabled
import com.lilybloom.music.ui.components.rememberVisualPerformancePolicy
import com.lilybloom.music.ui.components.backdrop.backdrops.LayerBackdrop
import com.lilybloom.music.ui.components.isGlassSupported
import com.lilybloom.music.ui.player.PlayerSheetMotion
import androidx.compose.ui.platform.LocalWindowInfo
import com.lilybloom.music.ui.player.PlayerDock
import com.lilybloom.music.ui.replay.ReplayStoryPage
import com.lilybloom.music.ui.theme.SystemBarIcons
import dev.chrisbanes.haze.HazeState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LilyBloomApp(
    darkTheme: Boolean,
    /** The width of the window this is laid out in — see the call site. */
    windowWidth: Dp,
    /** The window's height, measured the same way and for the same reason as [windowWidth]. */
    windowHeight: Dp,
    appBackdrop: LayerBackdrop,
    viewModel: MainViewModel = viewModel(),
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val hazeState = remember { HazeState() }
    val glassActive = LocalLiquidGlassEnabled.current && isGlassSupported()
    val reduceDynamicBlurState = AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val reduceDynamicBlur by reduceDynamicBlurState
    val progressiveBlurState = AppSettings.progressiveBlur.collectAsStateWithLifecycle()
    val progressiveBlur by progressiveBlurState
    val glassSamplesBackdrop = glassActive && !reduceDynamicBlur
    // Root capture and ambient follow the same governor as every surface.
    val visualPolicy = rememberVisualPerformancePolicy()
    val navBarScroll = rememberFloatingTabBarScrollConnection()
    val selectedTabState = rememberSaveable { mutableIntStateOf(0) }
    var selectedTab by selectedTabState
    LaunchedEffect(selectedTab) {
        if (selectedTab == TAB_EXPLORE) viewModel.onExploreShown()
    }
    /** Whether the player's sheet is up. */
    val showNowPlayingState = remember { mutableStateOf(false) }
    var showNowPlaying by showNowPlayingState
    val identifySong = remember { mutableStateOf(false) }
    androidx.compose.runtime.SideEffect { VolumeHud.suppressed = showNowPlaying }
    val appForeground = com.lilybloom.music.ui.rememberIsForeground()
    val artworkMotion = appForeground && !showNowPlaying
    LaunchedEffect(appForeground) {
        if (appForeground) viewModel.refreshTopPicksIfStale()
    }
    val playerDock = remember { PlayerDock() }
    val playerSheetScope = rememberCoroutineScope()
    val playerSheetMotion = remember {
        PlayerSheetMotion(
            scope = playerSheetScope,
            dock = playerDock,
            shown = { showNowPlaying },
            setShown = { showNowPlaying = it },
        )
    }
    playerSheetMotion.windowInfo = LocalWindowInfo.current
    val coveredByPlayerState = remember {
        derivedStateOf { showNowPlaying && playerDock.attached && playerDock.openFraction() >= 1f }
    }
    val coveredByPlayer by coveredByPlayerState
    val reducePlayerMotionState = AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val reducePlayerMotion by reducePlayerMotionState
    val activeDock = playerDock.takeIf { !reducePlayerMotion }
    playerSheetMotion.flingVelocity = with(LocalDensity.current) { PLAYER_PULL_FLING_VELOCITY.toPx() }
    val dismissPlayer: () -> Unit = {
        if (reducePlayerMotion) showNowPlaying = false else playerSheetMotion.close()
    }
    val openPlayerRequested by PlayerDeepLink.pending.collectAsStateWithLifecycle()
    LaunchedEffect(openPlayerRequested) {
        if (openPlayerRequested) {
            showNowPlaying = true
            PlayerDeepLink.handled()
        }
    }
    FloatingGuideHost()
    /** What the in-app browser is open for, or null while it is closed. */
    val webSessionState = remember { mutableStateOf<WebSessionMode?>(null) }
    var webSession by webSessionState
    val replayLandingPageState = rememberSaveable { mutableStateOf(ReplayStoryPage.INTRO) }
    var replayLandingPage by replayLandingPageState
    val replayStoryState = rememberSaveable { mutableStateOf<ReplayStoryPage?>(null) }
    var replayStory by replayStoryState
    val showReplayShareState = rememberSaveable { mutableStateOf(false) }
    var showReplayShare by showReplayShareState
    /** Which story card the share sheet is for, or null for the whole Replay. */
    val replaySharePageState = rememberSaveable { mutableStateOf<ReplayStoryPage?>(null) }
    var replaySharePage by replaySharePageState
    val yearStoryOpenState = rememberSaveable { mutableStateOf(false) }
    var yearStoryOpen by yearStoryOpenState
    val showSpotifyCanvasAuthState = remember { mutableStateOf(false) }
    var showSpotifyCanvasAuth by showSpotifyCanvasAuthState

    val menus = rememberMenuDialogStates()
    val autoplay by AppSettings.autoplay.collectAsStateWithLifecycle()
    val partyStateState = ListenTogether.state.collectAsStateWithLifecycle()
    val partyState by partyStateState
    val autoplayEnabled = autoplayEnabledFor(partyState, autoplay)
    val partyServerStatusState = ListenTogether.serverConnectionState.collectAsStateWithLifecycle()
    val partyServerStatus by partyServerStatusState
    val listenBrainzTokenState = AppSettings.listenBrainzToken.collectAsStateWithLifecycle()
    val listenBrainzToken by listenBrainzTokenState
    val searchFocusRequestedState = remember { mutableStateOf(false) }
    var searchFocusRequested by searchFocusRequestedState
    val searchFieldFocus = remember { FocusRequester() }
    val playRequestGenerationState = remember { mutableIntStateOf(0) }
    var playRequestGeneration by playRequestGenerationState
    val activeRadioSeedState = remember { mutableStateOf<Pair<String, String>?>(null) }
    var activeRadioSeed by activeRadioSeedState

    val onboardingCompleteState = AppSettings.onboardingComplete.collectAsStateWithLifecycle()
    val onboardingComplete by onboardingCompleteState
    val onboardingShown = remember { MutableTransitionState(!onboardingComplete) }
    onboardingShown.targetState = !onboardingComplete
    val onboardingVisible = onboardingShown.currentState || onboardingShown.targetState

    val navigator = viewModel.navigator
    val detailStackState = viewModel.detailStack.collectAsStateWithLifecycle()
    val detailStack by detailStackState
    val topEntry = navigator.visibleEntry(detailStack.size)
    val artistShelfRoute = topEntry?.route as? AppRoute.ArtistShelf
    val visibleEntry = topEntry?.takeIf { artistShelfRoute == null }
    val detailActiveShelf = artistShelfRoute?.shelf
    /** The route on screen, or null when a release page or a tab is. */
    val route = visibleEntry?.route
    /** The release page at the top of its stack, whether or not a route covers it. */
    val topDetail = detailStack.lastOrNull()
    /** The release page on screen, or null when a route or a tab is. */
    val detail = topDetail?.takeIf { visibleEntry == null }
    LaunchedEffect(detail?.browseId) {
        if (menus.reorderTarget?.browseId != detail?.browseId) menus.reorderTarget = null
    }

    SystemBarIcons(
        dark = !darkTheme && !showNowPlaying && route != AppRoute.Replay && replayStory == null && !onboardingVisible,
    )

    val homeFeed = rememberHomeFeedState(viewModel)
    val topPicks by homeFeed.topPicksState

    val showUpdateDialogState = remember { mutableStateOf(false) }
    var showUpdateDialog by showUpdateDialogState
    val updateAvailable by viewModel.updateAvailable.collectAsStateWithLifecycle()
    val updateNotice = updateAvailable

    LaunchedEffect(updateNotice) {
        val update = updateNotice ?: return@LaunchedEffect
        if (AppUpdateChecker.shouldPrompt(context, update.version)) {
            AppUpdateChecker.markPrompted(context, update.version)
            showUpdateDialog = true
        }
    }
    val librarySearch = rememberLibrarySearchState(
        viewModel = viewModel, detail = detail, topDetail = topDetail,
        dismissPlayer = dismissPlayer, replayStoryState = replayStoryState,
        showReplayShareState = showReplayShareState, webSessionState = webSessionState,
        navigator = navigator,
    )
    val playerShell = rememberPlayerShellState(route = route, partyState = partyState)
    val versionLyrics = rememberVersionLyricsState(
        viewModel = viewModel, player = playerShell.player,
        lyricsSnapshotRaw = librarySearch.lyricsSnapshotRaw,
    )

    val (
        homeListState,
        exploreListState,
        moodGenreListState,
        libraryListState,
        historyListState,
        libraryShowAllGridState,
        moodsGridState,
        searchListState,
        mixesListState,
        currentListState,
        homePull,
        explorePull,
        libraryPull,
        mixesPull,
        refreshing,
        currentFeed,
        currentPull,
        scrolled,
        replayEntryId,
        replayListState,
        replayScrolled,
        detailListStates,
        detailListState,
        localFolderStates,
        pageStates,
        pageKeysSeen,
        detailScrolled,
        homeLabel,
        playLabel,
        exploreLabel,
        libraryLabel,
        radioLabel,
        searchLabel,
        historyLabel,
        replayLabel,
        queueLabel,
        sharedLinkLabel,
        openedFileLabel,
        tabs,
        scope,
    ) = rememberShellState(
        viewModel = viewModel,
        navigator = navigator,
        selectedTab = selectedTab,
        selectedMoodGenre = librarySearch.selectedMoodGenre,
        route = route,
        detail = detail,
        topDetail = topDetail,
        detailStack = detailStack,
        signedIn = librarySearch.signedIn,
        account = librarySearch.account,
        replayLandingPage = replayLandingPage,
    )

    val playbackActions = buildPlaybackActions(
        context = context,
        versionContext = versionLyrics.versionContext,
        scope = scope,
        viewModel = viewModel,
        missingVersions = versionLyrics.missingVersions,
        refusedByHost = playerShell.refusedByHost,
        showQueueNotice = playerShell.showQueueNotice,
        controller = playerShell.controller,
        player = playerShell.player,
        partyState = partyState,
        topPicks = topPicks,
        queueLabel = queueLabel,
        activeRadioSeedState = activeRadioSeedState,
        convertedAudioIdState = versionLyrics.convertedAudioIdState,
        convertedFromAudioState = versionLyrics.convertedFromAudioState,
        convertedFromVideoState = versionLyrics.convertedFromVideoState,
        convertedVideoIdState = versionLyrics.convertedVideoIdState,
        keepVideoIdState = versionLyrics.keepVideoIdState,
        optimisticVersionSongState = versionLyrics.optimisticVersionSongState,
        pendingVersionIsVideoState = versionLyrics.pendingVersionIsVideoState,
        pendingVersionSourceIdState = versionLyrics.pendingVersionSourceIdState,
        pendingVersionTargetIdState = versionLyrics.pendingVersionTargetIdState,
        pendingVersionQueueEntryIdState = versionLyrics.pendingVersionQueueEntryIdState,
        versionResolveOwner = versionLyrics.versionResolveOwner,
        playRequestGenerationState = playRequestGenerationState,
        switchingAudioVersionState = versionLyrics.switchingAudioVersionState,
        versionCheckingState = versionLyrics.versionCheckingState,
        versionOriginState = versionLyrics.versionOriginState,
    )
    PendingVersionEffects(
        playbackActions = playbackActions,
        viewModel = viewModel,
        player = playerShell.player,
        pairStateState = versionLyrics.pairStateState,
        pendingVersionTargetIdState = versionLyrics.pendingVersionTargetIdState,
        pendingVersionSourceIdState = versionLyrics.pendingVersionSourceIdState,
        pendingVersionIsVideoState = versionLyrics.pendingVersionIsVideoState,
        pendingVersionQueueEntryIdState = versionLyrics.pendingVersionQueueEntryIdState,
        versionResolveOwner = versionLyrics.versionResolveOwner,
        optimisticVersionSongState = versionLyrics.optimisticVersionSongState,
        activeRadioSeedState = activeRadioSeedState,
        keepVideoIdState = versionLyrics.keepVideoIdState,
        convertedAudioIdState = versionLyrics.convertedAudioIdState,
        convertedVideoIdState = versionLyrics.convertedVideoIdState,
        convertedFromVideoState = versionLyrics.convertedFromVideoState,
        convertedFromAudioState = versionLyrics.convertedFromAudioState,
        switchingAudioVersionState = versionLyrics.switchingAudioVersionState,
    )

    // ---- Links from outside the app ----
    ExternalLinksHost(
        controller = playerShell.controller,
        viewModel = viewModel,
        navigator = navigator,
        dismissPlayer = dismissPlayer,
        playRadio = playbackActions::playRadio,
        playFrom = { songs, index, source -> playbackActions.playFrom(songs, index, source) },
        sharedLinkLabel = sharedLinkLabel,
        searchLabel = searchLabel,
        openedFileLabel = openedFileLabel,
        onOpenSearchTab = { selectedTab = TAB_SEARCH },
        onShowNowPlaying = { showNowPlaying = true },
    )

    val tail = rememberSurfaceTailState(
        viewModel = viewModel, context = context, menus = menus,
        downloadIdFor = librarySearch.downloadIdFor, navigator = navigator, player = playerShell.player,
        controller = playerShell.controller, scope = scope, showQueueNotice = playerShell.showQueueNotice,
        topDetail = topDetail, route = route, detail = detail,
        replayStory = replayStory, showReplayShare = showReplayShare,
        selectedTab = selectedTab, replayEntryId = replayEntryId,
        yearStoryOpen = yearStoryOpen, onYearStoryOpen = { yearStoryOpen = true },
        showNowPlaying = showNowPlaying, detailStack = detailStack,
        selectedMoodGenre = librarySearch.selectedMoodGenre,
        onSelectedTabChange = { selectedTab = it },
    )

    val appState = LilyBloomAppState(
        shell = ShellPart(
            darkTheme, windowWidth, windowHeight, appBackdrop,
            viewModel, context, clipboard, hazeState,
            glassActive, reduceDynamicBlurState, progressiveBlurState, glassSamplesBackdrop,
            visualPolicy, navBarScroll, selectedTabState, showNowPlayingState,
            identifySong, appForeground, artworkMotion, playerDock,
            playerSheetMotion, coveredByPlayerState, reducePlayerMotionState, activeDock,
            dismissPlayer, webSessionState, replayLandingPageState, replayStoryState,
            showReplayShareState, replaySharePageState, yearStoryOpenState, showSpotifyCanvasAuthState,
        ),
        menus = menus,
        feed = FeedPart(
            partyStateState, autoplayEnabled, partyServerStatusState, listenBrainzTokenState,
            searchFocusRequestedState, searchFieldFocus, activeRadioSeedState, onboardingCompleteState,
            onboardingShown, navigator, detailStackState, visibleEntry,
            detailActiveShelf, route, detail, homeFeed.hideRecentsState,
            homeFeed.hideTopPicksState, homeFeed.hideHomeChipsState, homeFeed.hideHomeMoodsState, homeFeed.homeLayoutState,
            homeFeed.visibleHomeState, homeFeed.homeLoadingMoreState, homeFeed.homeChipsState, homeFeed.selectedHomeChipState,
            homeFeed.homeChipLoadingMoreState, homeFeed.visibleHomeChipFeed, homeFeed.homeRecentlyPlayedLoadingState, homeFeed.topPicksState,
            homeFeed.topPicksLoadingState, showUpdateDialogState, updateNotice,
        ),
        library = LibraryPart(
            librarySearch.queryState, librarySearch.resultsState, librarySearch.exploreStateState, librarySearch.mixesStateState,
            librarySearch.selectedMoodGenreState, librarySearch.moodGenreShelvesState, librarySearch.libraryStateState, librarySearch.filterState,
            librarySearch.searchSourceState, librarySearch.libraryResultsState, librarySearch.addonResultsState, librarySearch.addonCeiling,
            librarySearch.signedInState, librarySearch.activeJamInviteCodeState, librarySearch.activeJamInviteServerState, librarySearch.accountState,
            librarySearch.selectedChannelNameState, librarySearch.googleAccountsState, librarySearch.activeAccountIdState, librarySearch.activeProfileIdState,
            librarySearch.historyStateState, librarySearch.searchHistoryState, librarySearch.searchSuggestionsState, librarySearch.searchLoadingMoreState,
            librarySearch.searchScrollResetState, librarySearch.releaseLibraryState, librarySearch.isLocalDetail, librarySearch.isReleaseDetail,
            librarySearch.songSort, librarySearch.songSortMenuOpenState, librarySearch.folderSortOf, librarySearch.folderViewTypeOf,
            librarySearch.folderMenuOpenState, librarySearch.detailSearchingState, librarySearch.offlinePlaylistsState, librarySearch.offlinePlaylistGroups,
            librarySearch.likeStatusOf, librarySearch.toggleLikeOf, librarySearch.pinnedToOriginalState, librarySearch.qualityUpgradesInFlightState,
            librarySearch.playlistsState, librarySearch.playlistsLoadingState, librarySearch.webdavUrlState, librarySearch.librarySortState,
            librarySearch.savedCollectionsState, librarySearch.downloadedReleases, librarySearch.localPlaylistsState, librarySearch.localPlaylistItems,
            librarySearch.downloadIdFor,
        ),
        playerPart = PlayerPart(
            playerShell.controller, playerShell.player, playerShell.studioFullScreen, playerShell.roomFullScreen,
            playerShell.queueUndoState, playerShell.playPauseBusy, playerShell.controlsLocked, playerShell.queueNoticeState,
            playerShell.queueUndoNoticeState, playerShell.showQueueNotice, playerShell.showHostOnlyNotice, playerShell.refusedByHost,
            playerShell.togglePlayPause, playerShell.shuffleEnabledState, versionLyrics.versionContext, versionLyrics.missingVersions,
            versionLyrics.convertedFromVideoState, versionLyrics.convertedAudioIdState, versionLyrics.switchingAudioVersionState, versionLyrics.keepVideoIdState,
            versionLyrics.convertedFromAudioState, versionLyrics.convertedVideoIdState, versionLyrics.optimisticVersionSongState, versionLyrics.pendingVersionSourceIdState,
            versionLyrics.pendingVersionTargetIdState, versionLyrics.pendingVersionIsVideoState, versionLyrics.pendingVersionQueueEntryIdState, versionLyrics.versionCheckingState, versionLyrics.versionOriginState,
            versionLyrics.portraitLyricsState, versionLyrics.glassStageUiState, versionLyrics.lyrics, versionLyrics.lyricsSource,
            versionLyrics.lyricsChecked, versionLyrics.lyricsProviderStates, versionLyrics.lyricsIdentity,
        ),
        surface = SurfacePart(
            homeListState, exploreListState, moodGenreListState, libraryListState,
            historyListState, libraryShowAllGridState, moodsGridState, searchListState,
            mixesListState, currentListState, homePull, explorePull,
            libraryPull, mixesPull, refreshing, currentFeed,
            currentPull, scrolled, replayListState, replayScrolled,
            detailListStates, localFolderStates, pageStates, pageKeysSeen,
            detailScrolled, radioLabel, searchLabel, historyLabel,
            replayLabel, queueLabel, tabs, scope,
            { songs -> uploadSongsToWebDav(context, scope, playerShell.showQueueNotice, topDetail, viewModel, songs) },
            { browseId, name, subtitle, type, artwork ->
                openDetailByName(context, viewModel, scope, browseId, name, subtitle, type, artwork)
            }, tail.browseMenuActions.onBrowseLongPress, tail.browseMenuActions.shelfSong,
            tail.browseMenuActions.onShelfLongPress, tail.browseMenuActions.withBrowseSongs, tail.downloadActions.onSearchSourceChange, tail.downloadActions.openLyricVideoStudio,
            tail.downloadActions.onLibraryItemClick, tail.downloadActions.startDownload, tail.downloadActions.downloadFromCache, tail.downloadActions.removeFromCache,
            tail.downloadActions.downloadSong, tail.downloadActions.performQueueBulkAction, tail.listPadding, tail.detailPalette,
            tail.replayYear, tail.replay, tail.setReplayPeriod, tail.replayYearBadge,
            tail.replayCards, tail.linksState, tail.auroraSongColors, tail.playerSong,
            tail.showGlassStageState, tail.glassStageDirectState, tail.appearanceSubPageBackState, tail.canGoBack,
            tail.goBack,
        ),
        playbackActions = playbackActions,
    )
    appState.RootBox()
}
