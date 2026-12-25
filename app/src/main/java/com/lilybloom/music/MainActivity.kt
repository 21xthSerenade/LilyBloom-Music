package com.lilybloom.music

import android.content.Context
import android.widget.Toast
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lilybloom.music.auth.WebSessionMode
import com.lilybloom.music.data.AppUpdateChecker
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.NerdStats
import com.lilybloom.music.data.model.BrowseType
import com.lilybloom.music.data.model.LikeStatus
import com.lilybloom.music.data.model.SearchFilter
import com.lilybloom.music.data.model.SearchResult
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.UiState
import com.lilybloom.music.data.model.withoutVideos
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.components.VolumeHud
import com.lilybloom.music.ui.navigation.AppRoute
import com.lilybloom.music.playback.OriginalVersion
import com.lilybloom.music.playback.PlayerDeepLink
import com.lilybloom.music.playback.QueueShuffle
import com.lilybloom.music.playback.autoplayEnabledFor
import com.lilybloom.music.playback.QueueScreenUndo
import com.lilybloom.music.download.Downloads
import com.lilybloom.music.data.PlaylistCoverStore
import com.lilybloom.music.ui.components.withPlaylistCover
import com.lilybloom.music.ui.components.withPlaylistCovers
import com.lilybloom.music.playback.rememberMediaController
import com.lilybloom.music.playback.rememberPlayerState
import com.lilybloom.music.ui.MainViewModel
import com.lilybloom.music.ui.components.floatingtabbar.rememberFloatingTabBarScrollConnection
import com.lilybloom.music.ui.components.LocalLiquidGlassEnabled
import com.lilybloom.music.ui.components.rememberVisualPerformancePolicy
import com.lilybloom.music.ui.components.backdrop.backdrops.LayerBackdrop
import com.lilybloom.music.ui.components.isGlassSupported
import com.lilybloom.music.ui.components.QueueActionNotice
import com.lilybloom.music.ui.components.topBarContentPadding
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.ui.player.GlassStageUiState
import com.lilybloom.music.ui.player.LyricsTranslationStateHolder
import com.lilybloom.music.ui.player.PlayerSurface
import com.lilybloom.music.data.lyrics.LyricsTranslation
import com.lilybloom.music.ui.player.rememberArtworkColors
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.ui.player.MusicVideoEngine
import com.lilybloom.music.ui.player.PlayerSheetMotion
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateListOf
import com.lilybloom.music.ui.player.PlayerDock
import com.lilybloom.music.data.OfflinePlaylists
import com.lilybloom.music.data.toGroup
import com.lilybloom.music.data.settings.LibraryViewType
import com.lilybloom.music.data.settings.LocalMusicSort
import com.lilybloom.music.data.settings.SongSort
import com.lilybloom.music.ui.replay.cards
import com.lilybloom.music.ui.replay.ReplayStoryPage
import com.lilybloom.music.ui.replay.rememberReplayState
import com.lilybloom.music.ui.theme.rememberArtworkPalette
import com.lilybloom.music.data.canvas.AppleArtistArtRepository
import com.lilybloom.music.data.canvas.keyColors
import com.lilybloom.music.ui.theme.SystemBarIcons
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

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
    val controller = rememberMediaController()
    val player = rememberPlayerState(controller)

    val studioFullScreen = route is AppRoute.Poster || route is AppRoute.LyricVideo
    val roomFullScreen = route == AppRoute.ListenTogether && partyState.inParty
    var pausedByStudio by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(studioFullScreen, controller) {
        val c = controller ?: return@LaunchedEffect
        if (studioFullScreen) {
            if (!partyState.controlsLocked && c.playWhenReady) {
                pausedByStudio = c.currentMediaItem?.mediaId
                c.pause()
            }
        } else if (pausedByStudio != null) {
            val stopped = pausedByStudio
            pausedByStudio = null
            if (c.currentMediaItem?.mediaId == stopped) c.play()
        }
    }
    val queueUndoState = QueueScreenUndo.notice.collectAsStateWithLifecycle()
    val queueUndo by queueUndoState
    DisposableEffect(controller) {
        MusicVideoEngine.attach(controller)
        onDispose { MusicVideoEngine.attach(null) }
    }
    val awaitingPartyStart by ListenTogether.awaitingStart.collectAsStateWithLifecycle()
    val playPauseBusy = player.isLoading || awaitingPartyStart
    val controlsLocked = partyState.controlsLocked
    val queueNoticeState = remember { mutableStateOf<QueueActionNotice?>(null) }
    var queueNotice by queueNoticeState
    var queueNoticeId by remember { mutableIntStateOf(0) }
    val queueUndoNoticeState = remember { mutableStateOf<QueueActionNotice?>(null) }
    var queueUndoNotice by queueUndoNoticeState
    LaunchedEffect(queueUndo) {
        queueUndoNotice = queueUndo?.let { notice ->
            queueNoticeId += 1
            QueueActionNotice(queueNoticeId, notice.message)
        }
    }
    val showQueueNotice: (String) -> Unit = { message ->
        queueNoticeId += 1
        queueNotice = QueueActionNotice(queueNoticeId, message)
    }
    LaunchedEffect(queueNotice?.id) {
        val shown = queueNotice ?: return@LaunchedEffect
        delay(3_000)
        if (queueNotice?.id == shown.id) queueNotice = null
    }
    val hostOnlyMessage = stringResource(R.string.listen_together_host_only_notice)
    val showHostOnlyNotice: () -> Unit = { showQueueNotice(hostOnlyMessage) }

    /** Whether the host has taken the music, and say so if they have. */
    val refusedByHost: () -> Boolean = {
        val locked = ListenTogether.state.value.controlsLocked
        if (locked) showHostOnlyNotice()
        locked
    }

    /** The one play/pause every surface presses. */
    val togglePlayPause: () -> Unit = {
        controller?.let { c ->
            val party = ListenTogether.state.value
            if (party.controlsLocked && !party.playback.isPlaying && !c.isPlaying) {
                showHostOnlyNotice()
            } else if (c.isPlaying) {
                c.pause()
            } else {
                c.play()
            }
        }
    }
    val shuffleEnabledState = QueueShuffle.enabled.collectAsStateWithLifecycle()
    val shuffleEnabled by shuffleEnabledState
    val versionContext = LocalContext.current
    val missingVersions = remember { mutableStateListOf<String>() }
    val convertedFromVideoState = remember { mutableStateOf<Song?>(null) }
    var convertedFromVideo by convertedFromVideoState
    val convertedAudioIdState = remember { mutableStateOf<String?>(null) }
    var convertedAudioId by convertedAudioIdState
    val switchingAudioVersionState = remember { mutableStateOf(false) }
    var switchingAudioVersion by switchingAudioVersionState
    val keepVideoIdState = remember { mutableStateOf<String?>(null) }
    var keepVideoId by keepVideoIdState
    val convertedFromAudioState = remember { mutableStateOf<Song?>(null) }
    var convertedFromAudio by convertedFromAudioState
    val convertedVideoIdState = remember { mutableStateOf<String?>(null) }
    var convertedVideoId by convertedVideoIdState
    val optimisticVersionSongState = remember { mutableStateOf<Song?>(null) }
    var optimisticVersionSong by optimisticVersionSongState
    val pendingVersionSourceIdState = remember { mutableStateOf<String?>(null) }
    var pendingVersionSourceId by pendingVersionSourceIdState
    val pendingVersionTargetIdState = remember { mutableStateOf<String?>(null) }
    var pendingVersionTargetId by pendingVersionTargetIdState
    val pendingVersionIsVideoState = remember { mutableStateOf<Boolean?>(null) }
    var pendingVersionIsVideo by pendingVersionIsVideoState
    val versionCheckingState = remember { mutableStateOf(false) }
    var versionChecking by versionCheckingState
    // Which surface asked for the switch; only it shows the optimistic row.
    val versionOriginState = remember { mutableStateOf<PlayerSurface?>(null) }
    var versionOrigin by versionOriginState
    // Surface-local UI state, retained while the other surface is up.
    val portraitLyricsState = remember { LyricsTranslationStateHolder() }
    val glassStageUiState = remember { GlassStageUiState() }

    val restoredPair by viewModel.versionPair.collectAsStateWithLifecycle()
    LaunchedEffect(
        restoredPair?.generation, player.song?.videoId, player.song?.queueEntryId,
    ) {
        val pair = restoredPair ?: return@LaunchedEffect
        val current = player.song ?: return@LaunchedEffect
        val currentId = current.videoId
        if (!pair.involves(currentId)) return@LaunchedEffect
        // The pair belongs to one queue entry; a duplicate row elsewhere
        // never inherits its artwork, labels, or return path.
        if (pair.original.queueEntryId == null ||
            pair.original.queueEntryId != current.queueEntryId
        ) {
            return@LaunchedEffect
        }
        if (currentId == pair.counterpartId && pair.original.isVideoOrigin) {
            convertedFromVideo = pair.original; convertedAudioId = currentId
        } else if (currentId == pair.counterpartId) {
            convertedFromAudio = pair.original; convertedVideoId = currentId
        }
    }
    val syncedLyricsEnabled by AppSettings.syncedLyrics.collectAsStateWithLifecycle()
    val lyricsSources by AppSettings.lyricsSources.collectAsStateWithLifecycle()
    val lyricsSourceOrder by AppSettings.lyricsSourceOrder.collectAsStateWithLifecycle()
    val prioritizeSyllableSync by AppSettings.prioritizeSyllableSync.collectAsStateWithLifecycle()
    val lyricsOwnerIdState = remember { mutableStateOf<String?>(null) }
    var lyricsOwnerId by lyricsOwnerIdState
    // Audio/Video pair identity, kept both ways so returning never refetches.
    val pairStateState = viewModel.versionPair.collectAsStateWithLifecycle()
    val pairState by pairStateState
    val lyricsPair = pairState?.let { it.original to it.counterpartId }
    // One gated snapshot for both surfaces; stale documents never draw.
    val lyricsSnapshot = lyricsSnapshotRaw.forPlaying(
        playingId = player.song?.videoId,
        playingEntryId = player.song?.queueEntryId,
        pairOriginalId = pairState?.original?.videoId,
        pairCounterpartId = pairState?.counterpartId,
        pairEntryId = pairState?.original?.queueEntryId,
    )
    val lyrics = lyricsSnapshot.lines
    val lyricsSource = lyricsSnapshot.source
    val lyricsChecked = lyricsSnapshot.checked
    val lyricsProviderStates = lyricsSnapshot.providerStates
    // Document identity, shared by both surfaces' sub-lyrics state.
    val lyricsIdentity = remember(lyrics) {
        lyrics?.takeIf { it.isNotEmpty() }
            ?.let { LyricsTranslation.subLyricsIdentity("", it) }
    }
    val lyricsSettingsKeyState = remember { mutableStateOf<String?>(null) }
    var lyricsSettingsKey by lyricsSettingsKeyState
    LyricsLoadEffect(
        viewModel = viewModel,
        player = player,
        syncedLyricsEnabled = syncedLyricsEnabled,
        lyricsSources = lyricsSources,
        lyricsSourceOrder = lyricsSourceOrder,
        prioritizeSyllableSync = prioritizeSyllableSync,
        lyrics = lyrics,
        lyricsChecked = lyricsChecked,
        lyricsPair = lyricsPair,
        lyricsOwnerIdState = lyricsOwnerIdState,
        lyricsSettingsKeyState = lyricsSettingsKeyState,
        convertedFromAudioState = convertedFromAudioState,
        convertedVideoIdState = convertedVideoIdState,
        convertedFromVideoState = convertedFromVideoState,
        convertedAudioIdState = convertedAudioIdState,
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
        selectedMoodGenre = selectedMoodGenre,
        route = route,
        detail = detail,
        topDetail = topDetail,
        detailStack = detailStack,
        signedIn = signedIn,
        account = account,
        replayLandingPage = replayLandingPage,
    )

    fun uploadToWebDav(songs: List<Song>) {
        scope.launch {
            val summary = com.lilybloom.music.data.webdav.WebDavUploads.upload(context, songs)
            if (summary.total > 0) {
                showQueueNotice(
                    context.getString(
                        R.string.webdav_upload_summary,
                        summary.uploaded,
                        summary.skipped,
                        summary.failed,
                    ),
                )
            }
            if (summary.uploaded > 0 &&
                topDetail?.browseId == com.lilybloom.music.data.webdav.WebDavConfig.BROWSE_ID
            ) {
                viewModel.reloadLocalDetail(com.lilybloom.music.data.webdav.WebDavConfig.BROWSE_ID)
            }
        }
    }

    val playbackActions = buildPlaybackActions(
        context = context,
        versionContext = versionContext,
        scope = scope,
        viewModel = viewModel,
        missingVersions = missingVersions,
        refusedByHost = refusedByHost,
        showQueueNotice = showQueueNotice,
        controller = controller,
        player = player,
        partyState = partyState,
        topPicks = topPicks,
        queueLabel = queueLabel,
        activeRadioSeedState = activeRadioSeedState,
        convertedAudioIdState = convertedAudioIdState,
        convertedFromAudioState = convertedFromAudioState,
        convertedFromVideoState = convertedFromVideoState,
        convertedVideoIdState = convertedVideoIdState,
        keepVideoIdState = keepVideoIdState,
        optimisticVersionSongState = optimisticVersionSongState,
        pendingVersionIsVideoState = pendingVersionIsVideoState,
        pendingVersionSourceIdState = pendingVersionSourceIdState,
        pendingVersionTargetIdState = pendingVersionTargetIdState,
        playRequestGenerationState = playRequestGenerationState,
        switchingAudioVersionState = switchingAudioVersionState,
        versionCheckingState = versionCheckingState,
        versionOriginState = versionOriginState,
    )
    PendingVersionEffects(
        playbackActions = playbackActions,
        viewModel = viewModel,
        player = player,
        pairStateState = pairStateState,
        pendingVersionTargetIdState = pendingVersionTargetIdState,
        pendingVersionSourceIdState = pendingVersionSourceIdState,
        optimisticVersionSongState = optimisticVersionSongState,
        activeRadioSeedState = activeRadioSeedState,
        keepVideoIdState = keepVideoIdState,
        convertedAudioIdState = convertedAudioIdState,
        convertedVideoIdState = convertedVideoIdState,
        convertedFromVideoState = convertedFromVideoState,
        convertedFromAudioState = convertedFromAudioState,
        switchingAudioVersionState = switchingAudioVersionState,
    )

    /** Opens an artist or release page given its browse id — or, failing that, its name. */
    fun openByName(
        browseId: String?,
        name: String,
        subtitle: String?,
        type: BrowseType,
        artwork: String? = null,
    ) {
        if (browseId != null) {
            val credit = subtitle ?: context.getString(
                if (type == BrowseType.ARTIST) R.string.artist else R.string.album,
            )
            viewModel.openDetail(browseId, name, credit, artwork, type)
            return
        }
        scope.launch {
            val filter = if (type == BrowseType.ARTIST) {
                SearchFilter.ARTISTS
            } else {
                SearchFilter.ALBUMS
            }
            val query = listOfNotNull(name, subtitle).joinToString(" ")
            val hit = YtMusicRepository.search(query, filter).getOrNull()
                ?.filterIsInstance<SearchResult.Browse>()
                ?.firstOrNull()
                ?.item
            if (hit == null) {
                Toast.makeText(
                    context,
                    context.getString(R.string.couldnt_find, name),
                    Toast.LENGTH_SHORT,
                ).show()
            } else {
                viewModel.openDetail(
                    hit.browseId,
                    hit.title,
                    hit.subtitle,
                    hit.thumbnailUrl ?: artwork,
                    hit.type,
                )
            }
        }
    }

    // ---- Links from outside the app ----
    ExternalLinksHost(
        controller = controller,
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

    // ---- Album / playlist menu ----
    val browseMenuActions = BrowseMenuActions(
        viewModel = viewModel,
        context = context,
        openBrowseMenu = menus.openBrowseMenu,
        openSongMenu = menus.openSongMenu,
        downloadIdFor = downloadIdFor,
    )

    val (
        onSearchSourceChange,
        openLyricVideoStudio,
        onLibraryItemClick,
        startDownload,
        downloadFromCache,
        removeFromCache,
        downloadSong,
        performQueueBulkAction,
    ) = rememberDownloadActions(
        viewModel = viewModel,
        navigator = navigator,
        player = player,
        controller = controller,
        scope = scope,
        showQueueNotice = showQueueNotice,
        onAddonLeftOut = { menus.addonLeftOutOfDownload = it },
        queuePlaylistSongs = { menus.queuePlaylistSongs },
        onQueuePlaylistSongsChange = { menus.queuePlaylistSongs = it },
        queuePlaylistCompletion = { menus.queuePlaylistCompletion },
        onQueuePlaylistCompletionChange = { menus.queuePlaylistCompletion = it },
    )

    val listPadding = PaddingValues(
        top = topBarContentPadding(),
        bottom = if (player.song != null) 210.dp else 140.dp,
    )

    val appleArtVersion by AppleArtistArtRepository.updates.collectAsStateWithLifecycle()
    val disableArtistVideo by AppSettings.disableArtistVideo.collectAsStateWithLifecycle()
    val detailApple = remember(topDetail?.browseId, topDetail?.type, appleArtVersion) {
        topDetail?.takeIf { it.type == BrowseType.ARTIST }
            ?.let { AppleArtistArtRepository.cached(it.browseId) }
    }
    val detailPalette = rememberArtworkPalette(
        imageUrl = detailApple?.heroUrl
            ?: PlaylistCoverStore.modelFor(topDetail?.browseId, topDetail?.thumbnailUrl),
        keyColors = if (disableArtistVideo) detailApple?.stillKeyColors else detailApple?.keyColors(),
    )

    val replayOpen = route == AppRoute.Replay || replayStory != null || showReplayShare ||
        (selectedTab == TAB_LIBRARY && detail == null && route == null)
    val replayPageOpen = replayEntryId != null || replayStory != null || showReplayShare
    val (replay, setReplayPeriod) = rememberReplayState(replayOpen, replayPageOpen)
    val replayYear = com.lilybloom.music.ui.replay.year.rememberReplayYear(
        active = selectedTab == TAB_HOME || yearStoryOpen,
    )
    val replayYearDescription = replayYear?.let {
        stringResource(R.string.replay_year_open, it.year.toString())
    }
    val replayYearBadge = remember(replayYear, replayYearDescription) {
        replayYear?.let { year ->
            com.lilybloom.music.ui.screens.ReplayYearBadge(
                year = year.year,
                artworkUrl = year.data.summary.songs.firstOrNull()?.song?.thumbnailUrl,
                contentDescription = replayYearDescription.orEmpty(),
                onOpen = { yearStoryOpen = true },
            )
        }
    }
    LaunchedEffect(yearStoryOpen) { if (yearStoryOpen) controller?.pause() }
    val replayCards = remember(replay.summary) {
        replay.summary?.takeUnless { it.isEmpty }?.cards(context).orEmpty()
    }

    val playerShowing = showNowPlaying
    val linksState = remember { mutableStateOf<Song?>(null) }
    var links by linksState
    LaunchedEffect(player.song?.videoId, playerShowing) {
        links = null
        menus.linksLoading = false
        if (!playerShowing) return@LaunchedEffect
        val current = player.song ?: return@LaunchedEffect
        if (current.albumId != null && current.artistId != null && current.artists.isNotEmpty()) {
            return@LaunchedEffect
        }
        menus.linksLoading = true
        links = YtMusicRepository.trackLinks(current.videoId).getOrNull()
        menus.linksLoading = false
    }
    val auroraSongColors = rememberArtworkColors(player.song?.artworkAt(256)).colors
    val playerSong = player.song?.let { current ->
        val extra = links?.takeIf { it.videoId == current.videoId } ?: return@let current
        current.copy(
            artistId = current.artistId ?: extra.artistId,
            artists = if (current.artists.size >= extra.artists.size) {
                current.artists
            } else {
                extra.artists
            },
            artist = current.artist.ifBlank { extra.artist },
            albumId = current.albumId ?: extra.albumId,
            albumName = current.albumName ?: extra.albumName,
        )
    }
    LaunchedEffect(playerSong) {
        if (playerSong != null && menus.songActions?.videoId == playerSong.videoId) {
            menus.songActions = playerSong
        }
    }

    val showGlassStageState = remember { mutableStateOf(false) }
    var showGlassStage by showGlassStageState
    val glassStageDirectState = remember { mutableStateOf(false) }
    var glassStageDirect by glassStageDirectState
    LaunchedEffect(showNowPlaying) {
        if (showNowPlaying) {
            val lastMode = context.getSharedPreferences("glass_stage", android.content.Context.MODE_PRIVATE)
                .getString("last_mode", null)
            if (lastMode == "GlassStage") {
                glassStageDirect = true
                showGlassStage = true
            }
        }
    }

    val appearanceSubPageBackState = remember {
        mutableStateOf<Pair<Any, () -> Boolean>?>(null)
    }
    var appearanceSubPageBack by appearanceSubPageBackState

    val canGoBack = navigator.entries.isNotEmpty() || detailStack.isNotEmpty() ||
        selectedMoodGenre != null || selectedTab != TAB_HOME
    val goBack: () -> Unit = {
        if (appearanceSubPageBack?.second?.invoke() != true &&
            !navigator.pop() && !viewModel.closeMoodGenre()
        ) {
            selectedTab = TAB_HOME
        }
    }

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
            detailActiveShelf, route, detail, hideRecentsState,
            hideTopPicksState, hideHomeChipsState, hideHomeMoodsState, homeLayoutState,
            visibleHomeState, homeLoadingMoreState, homeChipsState, selectedHomeChipState,
            homeChipLoadingMoreState, visibleHomeChipFeed, homeRecentlyPlayedLoadingState, topPicksState,
            topPicksLoadingState, showUpdateDialogState, updateNotice,
        ),
        library = LibraryPart(
            queryState, resultsState, exploreStateState, mixesStateState,
            selectedMoodGenreState, moodGenreShelvesState, libraryStateState, filterState,
            searchSourceState, libraryResultsState, addonResultsState, addonCeiling,
            signedInState, activeJamInviteCodeState, activeJamInviteServerState, accountState,
            selectedChannelNameState, googleAccountsState, activeAccountIdState, activeProfileIdState,
            historyStateState, searchHistoryState, searchSuggestionsState, searchLoadingMoreState,
            searchScrollResetState, releaseLibraryState, isLocalDetail, isReleaseDetail,
            songSort, songSortMenuOpenState, folderSortOf, folderViewTypeOf,
            folderMenuOpenState, detailSearchingState, offlinePlaylistsState, offlinePlaylistGroups,
            likeStatusOf, toggleLikeOf, pinnedToOriginalState, qualityUpgradesInFlightState,
            playlistsState, playlistsLoadingState, webdavUrlState, librarySortState,
            savedCollectionsState, downloadedReleases, localPlaylistsState, localPlaylistItems,
            downloadIdFor,
        ),
        playerPart = PlayerPart(
            controller, player, studioFullScreen, roomFullScreen,
            queueUndoState, playPauseBusy, controlsLocked, queueNoticeState,
            queueUndoNoticeState, showQueueNotice, showHostOnlyNotice, refusedByHost,
            togglePlayPause, shuffleEnabledState, versionContext, missingVersions,
            convertedFromVideoState, convertedAudioIdState, switchingAudioVersionState, keepVideoIdState,
            convertedFromAudioState, convertedVideoIdState, optimisticVersionSongState, pendingVersionSourceIdState,
            pendingVersionTargetIdState, pendingVersionIsVideoState, versionCheckingState, versionOriginState,
            portraitLyricsState, glassStageUiState, lyrics, lyricsSource,
            lyricsChecked, lyricsProviderStates, lyricsIdentity,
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
            ::uploadToWebDav, ::openByName, browseMenuActions.onBrowseLongPress, browseMenuActions.shelfSong,
            browseMenuActions.onShelfLongPress, browseMenuActions.withBrowseSongs, onSearchSourceChange, openLyricVideoStudio,
            onLibraryItemClick, startDownload, downloadFromCache, removeFromCache,
            downloadSong, performQueueBulkAction, listPadding, detailPalette,
            replayYear, replay, setReplayPeriod, replayYearBadge,
            replayCards, linksState, auroraSongColors, playerSong,
            showGlassStageState, glassStageDirectState, appearanceSubPageBackState, canGoBack,
            goBack,
        ),
        playbackActions = playbackActions,
    )
    appState.RootBox()
}
