package com.lilybloom.music

import android.content.Context
import android.widget.Toast
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.rounded.History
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
import com.lilybloom.music.data.innertube.InnertubeParser
import com.lilybloom.music.data.model.BrowseType
import com.lilybloom.music.data.model.LikeStatus
import com.lilybloom.music.data.model.PlaybackSourceType
import com.lilybloom.music.data.model.SearchFilter
import com.lilybloom.music.data.model.SearchResult
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.UiState
import com.lilybloom.music.data.model.withoutVideos
import com.lilybloom.music.data.model.UserPlaylist
import com.lilybloom.music.data.model.durationMillis
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.BitPerfectMode
import com.lilybloom.music.ui.components.VolumeHud
import com.lilybloom.music.ui.navigation.AppRoute
import com.lilybloom.music.ui.screens.DriveBackupAlerts
import com.lilybloom.music.ui.screens.DiscordDialog
import com.lilybloom.music.ui.screens.CACHE_FOLDER_BROWSE_ID
import com.lilybloom.music.playback.OriginalVersion
import com.lilybloom.music.playback.PlayerDeepLink
import com.lilybloom.music.playback.QueueShuffle
import com.lilybloom.music.playback.autoplayEnabledFor
import com.lilybloom.music.playback.QueueScreenUndo
import com.lilybloom.music.download.Downloads
import com.lilybloom.music.ui.components.BrowseTarget
import com.lilybloom.music.data.PlaylistCoverStore
import com.lilybloom.music.ui.components.PlaylistCoverTarget
import com.lilybloom.music.ui.components.withPlaylistCover
import com.lilybloom.music.ui.components.withPlaylistCovers
import com.lilybloom.music.ui.components.LongPressOrigin
import com.lilybloom.music.ui.components.MenuAnchor
import com.lilybloom.music.ui.components.IosMenuPopover
import com.lilybloom.music.ui.components.HeldItem
import com.lilybloom.music.playback.rememberMediaController
import com.lilybloom.music.playback.rememberPlayerState
import com.lilybloom.music.ui.MainViewModel
import com.lilybloom.music.ui.components.floatingtabbar.rememberFloatingTabBarScrollConnection
import com.lilybloom.music.ui.components.LocalLiquidGlassEnabled
import com.lilybloom.music.ui.components.rememberVisualPerformancePolicy
import com.lilybloom.music.ui.components.backdrop.backdrops.LayerBackdrop
import com.lilybloom.music.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.lilybloom.music.ui.components.backdrop.backdrops.rememberSnapshotBackdrop
import com.lilybloom.music.ui.components.isGlassSupported
import com.lilybloom.music.data.sources.SourceConfig
import com.lilybloom.music.data.sources.SourceRegistry
import com.lilybloom.music.ui.components.QueueActionNotice
import com.lilybloom.music.ui.components.topBarContentPadding
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.ui.player.GlassStageUiState
import com.lilybloom.music.ui.player.LyricsTranslationStateHolder
import com.lilybloom.music.ui.player.PlayerSurface
import com.lilybloom.music.data.lyrics.LyricsTranslation
import com.lilybloom.music.ui.player.rememberArtworkColors
import com.lilybloom.music.data.model.artworkAt
import kotlinx.coroutines.CompletableDeferred
import com.lilybloom.music.ui.player.MusicVideoEngine
import com.lilybloom.music.ui.player.PlayerSheetMotion
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateListOf
import com.lilybloom.music.ui.player.PlayerDock
import com.lilybloom.music.data.LocalGroups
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
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val progressiveBlur by AppSettings.progressiveBlur.collectAsStateWithLifecycle()
    val glassSamplesBackdrop = glassActive && !reduceDynamicBlur
    // Root capture and ambient follow the same governor as every surface.
    val visualPolicy = rememberVisualPerformancePolicy()
    val navBarScroll = rememberFloatingTabBarScrollConnection()
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(selectedTab) {
        if (selectedTab == TAB_EXPLORE) viewModel.onExploreShown()
    }
    /** Whether the player's sheet is up. */
    var showNowPlaying by remember { mutableStateOf(false) }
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
    val coveredByPlayer by remember {
        derivedStateOf { showNowPlaying && playerDock.attached && playerDock.openFraction() >= 1f }
    }
    val reducePlayerMotion by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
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
    var webSession by remember { mutableStateOf<WebSessionMode?>(null) }
    var replayLandingPage by rememberSaveable { mutableStateOf(ReplayStoryPage.INTRO) }
    var replayStory by rememberSaveable { mutableStateOf<ReplayStoryPage?>(null) }
    var showReplayShare by rememberSaveable { mutableStateOf(false) }
    /** Which story card the share sheet is for, or null for the whole Replay. */
    var replaySharePage by rememberSaveable { mutableStateOf<ReplayStoryPage?>(null) }
    var yearStoryOpen by rememberSaveable { mutableStateOf(false) }
    var showSpotifyCanvasAuth by remember { mutableStateOf(false) }

    var editingSource by remember { mutableStateOf<SourceConfig?>(null) }
    var editingSourceProxy by remember { mutableStateOf<SourceConfig?>(null) }
    var showProxyEditor by remember { mutableStateOf(false) }
    var choosingSourceQuality by remember { mutableStateOf<SourceConfig?>(null) }
    var confirmJioSaavn by remember { mutableStateOf(false) }
    var confirmBitPerfect by remember { mutableStateOf<BitPerfectMode?>(null) }
    var confirmFixedVolume by remember { mutableStateOf(false) }
    val driveAlerts = remember { DriveBackupAlerts() }
    /** An addon search row tapped while the quality setting skips its addon. */
    var blockedAddonSong by remember { mutableStateOf<com.lilybloom.music.data.model.Song?>(null) }
    /** An addon a download just went ahead without, and why. */
    var addonLeftOutOfDownload by remember {
        mutableStateOf<Pair<String, SourceRegistry.DownloadExclusion>?>(null)
    }
    var editingPartyServer by remember { mutableStateOf(false) }
    var editingSignatureApi by remember { mutableStateOf(false) }
    var librarySortMenuOpen by remember { mutableStateOf(false) }
    var showLyricsSources by remember { mutableStateOf(false) }
    var showHomeLayoutEditor by remember { mutableStateOf(false) }
    var showAppLanguage by remember { mutableStateOf(false) }
    var showTranslationLanguage by remember { mutableStateOf(false) }
    var showAccountSelector by remember { mutableStateOf(false) }
    var showListenBrainzLogin by remember { mutableStateOf(false) }
    var showLastfmLogin by remember { mutableStateOf(false) }
    var showResonanceLogin by remember { mutableStateOf(false) }
    var showWebDavEditor by remember { mutableStateOf(false) }
    var showSmbEditor by remember { mutableStateOf(false) }
    var showDiscordLogin by remember { mutableStateOf(false) }
    var showSpotifyLogin by remember { mutableStateOf(false) }
    var discordDialog by remember { mutableStateOf<DiscordDialog?>(null) }
    var songActions by remember { mutableStateOf<Song?>(null) }
    var showLyricsOffset by remember { mutableStateOf(false) }
    /** Whether the track menu that is up was opened from the player. */
    var menuFromPlayer by remember { mutableStateOf(false) }
    /** Whether the track menu was opened from a row in the player's queue. */
    var menuFromQueue by remember { mutableStateOf(false) }
    /** Whether the track menu was opened from the History screen. */
    var menuFromHistory by remember { mutableStateOf(false) }
    /** The row or card that was held to open the track menu. */
    var songMenuOrigin by remember { mutableStateOf<HeldItem?>(null) }
    /** The ⋮ or ⋯ the track menu was opened from, for [IosMenuPopover] to hang off. */
    var songMenuAnchor by remember { mutableStateOf<Rect?>(null) }
    /** A still of the player for its ⋯ menu to blur — see the player's sheet below. */
    val playerBackdrop = rememberSnapshotBackdrop()
    /** The player live instead, while it is a full-screen Spotify Canvas. */
    val livePlayerBackdrop = rememberLayerBackdrop()
    var playerLiveCanvas by remember { mutableStateOf(false) }
    /** The same for a ⋮ or ⋯ menu over a page: a still of everything under it. */
    val pageBackdrop = rememberSnapshotBackdrop()
    /** Holding a row anywhere but the player — the menu without the player's rows. */
    val openSongMenu: (Song) -> Unit = { song ->
        menuFromPlayer = false
        menuFromQueue = false
        songMenuOrigin = LongPressOrigin.consume()
        songMenuAnchor = MenuAnchor.consume()
        songActions = song
    }
    var linksLoading by remember { mutableStateOf(false) }
    var playlistTarget by remember { mutableStateOf<Song?>(null) }
    var artistPickerTarget by remember { mutableStateOf<Song?>(null) }
    var albumPlaylistTarget by remember { mutableStateOf<BrowseTarget?>(null) }
    var queuePlaylistSongs by remember { mutableStateOf<List<Song>?>(null) }
    var queuePlaylistCompletion by remember { mutableStateOf<CompletableDeferred<Boolean>?>(null) }
    var creatingPlaylist by remember { mutableStateOf(false) }
    var offlinePlaylistTarget by remember { mutableStateOf<Song?>(null) }
    var creatingOfflinePlaylist by remember { mutableStateOf(false) }
    var showSpotifyImportDialog by remember { mutableStateOf(false) }
    var browseActions by remember { mutableStateOf<BrowseTarget?>(null) }
    /** The card held to open [browseActions] — see [songMenuOrigin]. */
    var browseMenuOrigin by remember { mutableStateOf<HeldItem?>(null) }
    /** The ⋯ [browseActions] was opened from — see [songMenuAnchor]. */
    var browseMenuAnchor by remember { mutableStateOf<Rect?>(null) }
    /** Rename asked for from the menu, which hands it on to a sheet holding only the form. */
    var browseRenameInSheet by remember { mutableStateOf(false) }
    /** The playlist whose local cover is being changed, or null. */
    var coverTarget by remember { mutableStateOf<PlaylistCoverTarget?>(null) }
    var libraryCardMenu by remember { mutableStateOf<ShelfItem?>(null) }
    /** The playlist being rearranged, or null when the reorder page is shut. */
    var reorderTarget by remember { mutableStateOf<UserPlaylist?>(null) }
    /** Its entries as YouTube has them now — fetched fresh when the sheet opens. */
    var reorderEntries by remember { mutableStateOf<UiState<List<Song>>>(UiState.Loading) }
    var reorderSaving by remember { mutableStateOf(false) }
    /** An album or playlist: lifted when it was a hold, else hung off the ⋯ that was tapped. */
    val openBrowseMenu: (BrowseTarget) -> Unit = { target ->
        browseMenuOrigin = LongPressOrigin.consume()
        browseMenuAnchor = MenuAnchor.consume()
        browseRenameInSheet = false
        browseActions = target
    }
    val autoplay by AppSettings.autoplay.collectAsStateWithLifecycle()
    val partyState by ListenTogether.state.collectAsStateWithLifecycle()
    val autoplayEnabled = autoplayEnabledFor(partyState, autoplay)
    val partyServerStatus by ListenTogether.serverConnectionState.collectAsStateWithLifecycle()
    val listenBrainzToken by AppSettings.listenBrainzToken.collectAsStateWithLifecycle()
    var searchFocusRequested by remember { mutableStateOf(false) }
    val searchFieldFocus = remember { FocusRequester() }
    var playRequestGeneration by remember { mutableIntStateOf(0) }
    var activeRadioSeed by remember { mutableStateOf<Pair<String, String>?>(null) }

    val onboardingComplete by AppSettings.onboardingComplete.collectAsStateWithLifecycle()
    val onboardingShown = remember { MutableTransitionState(!onboardingComplete) }
    onboardingShown.targetState = !onboardingComplete
    val onboardingVisible = onboardingShown.currentState || onboardingShown.targetState

    val navigator = viewModel.navigator
    val detailStack by viewModel.detailStack.collectAsStateWithLifecycle()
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
        if (reorderTarget?.browseId != detail?.browseId) reorderTarget = null
    }

    SystemBarIcons(
        dark = !darkTheme && !showNowPlaying && route != AppRoute.Replay && replayStory == null && !onboardingVisible,
    )

    val homeState by viewModel.home.collectAsStateWithLifecycle()
    val hideRecents by AppSettings.hideRecents.collectAsStateWithLifecycle()
    val hideHomeVideos by AppSettings.hideHomeVideos.collectAsStateWithLifecycle()
    val hideTopPicks by AppSettings.hideTopPicks.collectAsStateWithLifecycle()
    val hideHomeChips by AppSettings.hideHomeChips.collectAsStateWithLifecycle()
    val hideHomeMoods by AppSettings.hideHomeMoods.collectAsStateWithLifecycle()
    val homeLayout by AppSettings.homeLayout.collectAsStateWithLifecycle()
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
    val homeLoadingMore by viewModel.homeLoadingMore.collectAsStateWithLifecycle()
    val homeChips by viewModel.homeChips.collectAsStateWithLifecycle()
    val selectedHomeChip by viewModel.selectedHomeChip.collectAsStateWithLifecycle()
    LaunchedEffect(hideHomeChips) {
        if (hideHomeChips && viewModel.selectedHomeChip.value != null) viewModel.selectHomeChip(null)
    }
    val homeChipFeed by viewModel.homeChipFeed.collectAsStateWithLifecycle()
    val homeChipLoadingMore by viewModel.homeChipLoadingMore.collectAsStateWithLifecycle()
    val visibleHomeChipFeed = remember(homeChipFeed, hideHomeVideos) {
        val loaded = homeChipFeed as? UiState.Success
        if (loaded != null && hideHomeVideos) UiState.Success(loaded.data.withoutVideos()) else homeChipFeed
    }
    val homeRecentlyPlayedLoading by viewModel.homeRecentlyPlayedLoading.collectAsStateWithLifecycle()
    val topPicks by viewModel.topPicks.collectAsStateWithLifecycle()
    val topPicksLoading by viewModel.topPicksLoading.collectAsStateWithLifecycle()

    var showUpdateDialog by remember { mutableStateOf(false) }
    val updateAvailable by viewModel.updateAvailable.collectAsStateWithLifecycle()
    val updateNotice = updateAvailable

    LaunchedEffect(updateNotice) {
        val update = updateNotice ?: return@LaunchedEffect
        if (AppUpdateChecker.shouldPrompt(context, update.version)) {
            AppUpdateChecker.markPrompted(context, update.version)
            showUpdateDialog = true
        }
    }
    val query by viewModel.query.collectAsStateWithLifecycle()
    val results by viewModel.results.collectAsStateWithLifecycle()
    val exploreState by viewModel.explore.collectAsStateWithLifecycle()
    val mixesState by viewModel.mixes.collectAsStateWithLifecycle()
    val selectedMoodGenre by viewModel.selectedMoodGenre.collectAsStateWithLifecycle()
    val moodGenreShelves by viewModel.moodGenreShelves.collectAsStateWithLifecycle()
    val libraryState by viewModel.library.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val searchSource by viewModel.searchSource.collectAsStateWithLifecycle()
    val libraryResults by viewModel.libraryResults.collectAsStateWithLifecycle()
    val addonResults by viewModel.addonResults.collectAsStateWithLifecycle()
    val addonCeiling = collectAddonCeiling()
    val signedIn by viewModel.signedIn.collectAsStateWithLifecycle()
    var activeJamInviteCode by rememberSaveable { mutableStateOf<String?>(null) }
    var activeJamInviteServer by rememberSaveable { mutableStateOf<String?>(null) }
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
    val account by viewModel.account.collectAsStateWithLifecycle()
    val selectedChannelName by viewModel.selectedChannelName.collectAsStateWithLifecycle()
    val googleAccounts by viewModel.googleAccounts.collectAsStateWithLifecycle()
    val activeAccountId by viewModel.activeAccountId.collectAsStateWithLifecycle()
    val activeProfileId by viewModel.activeProfileId.collectAsStateWithLifecycle()
    val historyState by viewModel.history.collectAsStateWithLifecycle()
    val lyricsSnapshotRaw by viewModel.lyricsSnapshot.collectAsStateWithLifecycle()
    val searchHistory by viewModel.searchHistory.collectAsStateWithLifecycle()
    val searchSuggestions by viewModel.suggestions.collectAsStateWithLifecycle()
    val searchLoadingMore by viewModel.searchLoadingMore.collectAsStateWithLifecycle()
    val searchScrollReset by viewModel.searchScrollReset.collectAsStateWithLifecycle()
    val releaseLibrary by viewModel.releaseLibrary.collectAsStateWithLifecycle()
    val isLocalDetail = detail?.browseId.isDeviceFolder()
    val isReleaseDetail = detail != null && !isLocalDetail && detail.type != BrowseType.ARTIST
    val detailSongSorts by AppSettings.detailSongSorts.collectAsStateWithLifecycle()
    val songSort = topDetail?.browseId?.let { detailSongSorts[it] } ?: SongSort.DEFAULT
    var songSortMenuOpen by remember { mutableStateOf(false) }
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
    var folderMenuOpen by remember { mutableStateOf(false) }
    var detailSearching by rememberSaveable(topDetail?.browseId) { mutableStateOf(false) }
    val likeStatuses by viewModel.likeStatuses.collectAsStateWithLifecycle()
    val offlineLiked by OfflinePlaylists.liked.collectAsStateWithLifecycle()
    val offlinePlaylists by OfflinePlaylists.playlists.collectAsStateWithLifecycle()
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
    val pinnedToOriginal by OriginalVersion.pinned.collectAsStateWithLifecycle()
    val qualityUpgradesInFlight by NerdStats.racingLossless.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val playlistsLoading by viewModel.playlistsLoading.collectAsStateWithLifecycle()
    val coverVersions by PlaylistCoverStore.versions.collectAsStateWithLifecycle()
    val libraryStateWithCovers = remember(libraryState, coverVersions) {
        libraryState.withPlaylistCovers()
    }

    val savedDownloads by Downloads.saved.collectAsStateWithLifecycle()
    val localMusicFolderUri by AppSettings.localMusicFolderUri.collectAsStateWithLifecycle()
    val filterNonMusicAudio by AppSettings.filterNonMusicAudio.collectAsStateWithLifecycle()
    val webdavUrl by AppSettings.webdavUrl.collectAsStateWithLifecycle()
    val smbHost by AppSettings.smbHost.collectAsStateWithLifecycle()
    val librarySort by AppSettings.librarySort.collectAsStateWithLifecycle()
    val savedCollections by Downloads.collections.collectAsStateWithLifecycle()
    val downloadedReleases = remember(savedCollections, savedDownloads) {
        Downloads.savedReleases()
    }
    val localPlaylists by com.lilybloom.music.data.spotify.LocalPlaylistStore.playlists.collectAsStateWithLifecycle()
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
    LaunchedEffect(savedDownloads, savedCollections, topDetail?.browseId) {
        val openPage = topDetail ?: return@LaunchedEffect
        val open = openPage.browseId
        val folder = LocalGroups.folderOf(open) ?: open
        if (openPage.songs !is UiState.Loading &&
            (folder == "local:downloads" || folder == CACHE_FOLDER_BROWSE_ID || Downloads.recordIdOf(open) != null ||
                com.lilybloom.music.data.spotify.LocalPlaylistStore.getPlaylist(open) != null)
        ) {
            viewModel.reloadLocalDetail(open)
        }
    }
    LaunchedEffect(topDetail?.browseId, offlinePlaylists) {
        val openPage = topDetail ?: return@LaunchedEffect
        if (openPage.songs !is UiState.Loading && OfflinePlaylists.isOfflinePlaylist(openPage.browseId)) {
            viewModel.reloadLocalDetail(openPage.browseId)
        }
    }
    LaunchedEffect(localMusicFolderUri, filterNonMusicAudio) {
        val open = topDetail?.browseId
        if (open == "local:all" || LocalGroups.folderOf(open) == "local:all") {
            viewModel.reloadLocalDetail(open!!)
        }
    }
    LaunchedEffect(webdavUrl) {
        if (topDetail?.browseId == com.lilybloom.music.data.webdav.WebDavConfig.BROWSE_ID) {
            viewModel.reloadLocalDetail(com.lilybloom.music.data.webdav.WebDavConfig.BROWSE_ID)
        }
    }
    LaunchedEffect(smbHost) {
        if (topDetail?.browseId == com.lilybloom.music.data.smb.SmbConfig.BROWSE_ID) {
            viewModel.reloadLocalDetail(com.lilybloom.music.data.smb.SmbConfig.BROWSE_ID)
        }
    }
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
    val queueUndo by QueueScreenUndo.notice.collectAsStateWithLifecycle()
    DisposableEffect(controller) {
        MusicVideoEngine.attach(controller)
        onDispose { MusicVideoEngine.attach(null) }
    }
    val awaitingPartyStart by ListenTogether.awaitingStart.collectAsStateWithLifecycle()
    val playPauseBusy = player.isLoading || awaitingPartyStart
    val controlsLocked = partyState.controlsLocked
    var queueNotice by remember { mutableStateOf<QueueActionNotice?>(null) }
    var queueNoticeId by remember { mutableIntStateOf(0) }
    var queueUndoNotice by remember { mutableStateOf<QueueActionNotice?>(null) }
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
    val shuffleEnabled by QueueShuffle.enabled.collectAsStateWithLifecycle()
    val versionContext = LocalContext.current
    val missingVersions = remember { mutableStateListOf<String>() }
    var convertedFromVideo by remember { mutableStateOf<Song?>(null) }
    var convertedAudioId by remember { mutableStateOf<String?>(null) }
    var switchingAudioVersion by remember { mutableStateOf(false) }
    var keepVideoId by remember { mutableStateOf<String?>(null) }
    var convertedFromAudio by remember { mutableStateOf<Song?>(null) }
    var convertedVideoId by remember { mutableStateOf<String?>(null) }
    var optimisticVersionSong by remember { mutableStateOf<Song?>(null) }
    var pendingVersionSourceId by remember { mutableStateOf<String?>(null) }
    var pendingVersionTargetId by remember { mutableStateOf<String?>(null) }
    var pendingVersionIsVideo by remember { mutableStateOf<Boolean?>(null) }
    var versionChecking by remember { mutableStateOf(false) }
    // Which surface asked for the switch; only it shows the optimistic row.
    var versionOrigin by remember { mutableStateOf<PlayerSurface?>(null) }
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
    var lyricsOwnerId by remember { mutableStateOf<String?>(null) }
    // Audio/Video pair identity, kept both ways so returning never refetches.
    val pairState by viewModel.versionPair.collectAsStateWithLifecycle()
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
    var lyricsSettingsKey by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(
        player.song?.videoId, player.durationMs, syncedLyricsEnabled, lyricsSources,
        lyricsSourceOrder, prioritizeSyllableSync,
    ) {
        val song = player.song ?: return@LaunchedEffect
        val owner = lyricsOwnerId
        val settingsKey = "$syncedLyricsEnabled|$lyricsSources|" +
            "$lyricsSourceOrder|$prioritizeSyllableSync"
        // Same owner with lyrics in hand: duration ticks never refetch.
        if (owner == song.videoId && lyrics != null &&
            lyricsSettingsKey == settingsKey
        ) {
            return@LaunchedEffect
        }
        // Audio/Video pair: keep the same lyrics when timers align. The
        // pair is isolated to its queue entry, duplicates never share it.
        val pair = lyricsPair
        val pairSource = when {
            owner == null || owner == song.videoId -> null
            pair != null && pair.first.queueEntryId != null &&
                pair.first.queueEntryId == song.queueEntryId &&
                pair.first.videoId == owner && pair.second == song.videoId ->
                pair.first
            pair != null && pair.first.queueEntryId != null &&
                pair.first.queueEntryId == song.queueEntryId &&
                pair.second == owner && pair.first.videoId == song.videoId ->
                pair.first
            convertedFromAudio?.videoId == owner && convertedVideoId == song.videoId &&
                convertedFromAudio?.queueEntryId != null &&
                convertedFromAudio?.queueEntryId == song.queueEntryId ->
                convertedFromAudio
            convertedFromVideo?.videoId == owner && convertedAudioId == song.videoId &&
                convertedFromVideo?.queueEntryId != null &&
                convertedFromVideo?.queueEntryId == song.queueEntryId ->
                convertedFromVideo
            else -> null
        }
        if (pairSource != null && (lyrics != null || !lyricsChecked) &&
            lyricsSettingsKey == settingsKey
        ) {
            // One logical track: mode never refetches or resets lyrics,
            // including while the source cut's fetch is still in flight.
            lyricsOwnerId = song.videoId
            return@LaunchedEffect
        }
        // Claim ownership only once the load is accepted; a durationless
        // ask leaves the old owner in place so stale lines are never
        // mistaken for this track's, and the duration tick retries.
        val accepted = viewModel.loadLyrics(
            song.videoId,
            song.title,
            song.artist,
            player.durationMs.takeIf { ms -> ms > 0L } ?: song.durationMillis(),
            song.albumName,
            song.localUri,
            song.queueEntryId,
        )
        if (accepted) {
            lyricsOwnerId = song.videoId
            lyricsSettingsKey = settingsKey
        }
    }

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

    val playbackActions = PlaybackActions(
        context = context, versionContext = versionContext,
        scope = scope, viewModel = viewModel,
        missingVersions = missingVersions, refusedByHost = refusedByHost,
        showQueueNotice = showQueueNotice, getController = { controller },
        getPlayer = { player }, getPartyState = { partyState },
        getTopPicks = { topPicks }, getQueueLabel = { queueLabel },
        getActiveRadioSeed = { activeRadioSeed }, setActiveRadioSeed = { activeRadioSeed = it },
        getConvertedAudioId = { convertedAudioId }, setConvertedAudioId = { convertedAudioId = it },
        getConvertedFromAudio = { convertedFromAudio }, setConvertedFromAudio = { convertedFromAudio = it },
        getConvertedFromVideo = { convertedFromVideo }, setConvertedFromVideo = { convertedFromVideo = it },
        getConvertedVideoId = { convertedVideoId }, setConvertedVideoId = { convertedVideoId = it },
        getKeepVideoId = { keepVideoId }, setKeepVideoId = { keepVideoId = it },
        getOptimisticVersionSong = { optimisticVersionSong }, setOptimisticVersionSong = { optimisticVersionSong = it },
        getPendingVersionIsVideo = { pendingVersionIsVideo }, setPendingVersionIsVideo = { pendingVersionIsVideo = it },
        getPendingVersionSourceId = { pendingVersionSourceId }, setPendingVersionSourceId = { pendingVersionSourceId = it },
        getPendingVersionTargetId = { pendingVersionTargetId }, setPendingVersionTargetId = { pendingVersionTargetId = it },
        getPlayRequestGeneration = { playRequestGeneration }, setPlayRequestGeneration = { playRequestGeneration = it },
        getSwitchingAudioVersion = { switchingAudioVersion }, setSwitchingAudioVersion = { switchingAudioVersion = it },
        getVersionChecking = { versionChecking }, setVersionChecking = { versionChecking = it },
        getVersionOrigin = { versionOrigin }, setVersionOrigin = { versionOrigin = it },
    )
    LaunchedEffect(Unit) {
        AppSettings.versionSwapRejected.collect { rejectedId ->
            if (rejectedId != null && rejectedId == pendingVersionTargetId) {
                // Service refused the swap: roll optimistic state back now.
                playbackActions.clearPendingVersion()
                optimisticVersionSong = null
                // A refused return keeps the pair; a refused first swap drops it.
                if (pairState?.original?.videoId != rejectedId) {
                    viewModel.clearVersionPair(rejectedId)
                }
                AppSettings.versionSwapRejected.value = null
            }
        }
    }
    LaunchedEffect(pendingVersionTargetId) {
        val targetId = pendingVersionTargetId ?: return@LaunchedEffect
        delay(90_000L)
        if (pendingVersionTargetId == targetId && player.song?.videoId != targetId) {
            playbackActions.clearPendingVersion()
        }
    }
    LaunchedEffect(player.song?.videoId, player.song?.queueEntryId) {
        val actualId = player.song?.videoId
        val actualEntryId = player.song?.queueEntryId
        if (pendingVersionTargetId != null &&
            (actualId == pendingVersionTargetId ||
                (actualId != pendingVersionSourceId && actualId != pendingVersionTargetId))
        ) {
            playbackActions.clearPendingVersion()
        }
        if (optimisticVersionSong?.videoId == player.song?.videoId ||
            (optimisticVersionSong != null && player.song?.videoId != convertedAudioId && player.song?.videoId != convertedVideoId && player.song?.videoId != keepVideoId)
        ) {
            optimisticVersionSong = null
        }
        if (activeRadioSeed?.first != player.song?.videoId) activeRadioSeed = null
        if (keepVideoId != player.song?.videoId) keepVideoId = null
        // A duplicate row with the same videoId is a different logical
        // track: the pair state of the old entry never carries over.
        if (player.song?.videoId != convertedAudioId ||
            (convertedFromVideo?.queueEntryId != null && actualEntryId != null &&
                convertedFromVideo?.queueEntryId != actualEntryId)
        ) {
            convertedFromVideo = null
            convertedAudioId = null
            switchingAudioVersion = false
        }
        if (player.song?.videoId != convertedVideoId ||
            (convertedFromAudio?.queueEntryId != null && actualEntryId != null &&
                convertedFromAudio?.queueEntryId != actualEntryId)
        ) {
            convertedFromAudio = null
            convertedVideoId = null
            switchingAudioVersion = false
        }
    }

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

    /** Holding an album or playlist card, wherever one is drawn. */
    val onBrowseLongPress: (ShelfItem) -> Unit = { item ->
        val id = item.browseId
        val type = id?.let { viewModel.browseTypeOf(it) }
        if (id != null && type != BrowseType.ARTIST) {
            openBrowseMenu(
                BrowseTarget(
                    browseId = id,
                    title = item.title,
                    subtitle = item.subtitle,
                    thumbnailUrl = item.thumbnailUrl,
                    type = type ?: BrowseType.OTHER,
                    downloadId = downloadIdFor(id),
                ),
            )
        }
    }

    /** The track a song card stands for, or null if the card is a collection. */
    val shelfSong: (ShelfItem) -> Song? = { item ->
        item.videoId?.let { videoId ->
            Song(
                videoId = videoId,
                title = item.title,
                artist = InnertubeParser.artistFromSubtitle(item.subtitle),
                thumbnailUrl = item.thumbnailUrl,
                isVideo = item.isVideo,
            )
        }
    }

    /** Holding a card on a feed whose shelves mix tracks with collections. */
    val onShelfLongPress: (ShelfItem) -> Unit = { item ->
        val song = shelfSong(item)
        if (song != null) openSongMenu(song) else onBrowseLongPress(item)
    }

    /** Hands [action] the target's whole track list. */
    val withBrowseSongs: (BrowseTarget, (List<Song>) -> Unit) -> Unit = { target, action ->
        val stamp: (List<Song>) -> Unit = { songs ->
            action(
                songs.map { song ->
                    song.copy(
                        albumName = if (target.type == BrowseType.ALBUM) {
                            song.albumName ?: target.title
                        } else {
                            song.albumName
                        },
                        playbackSource = target.title,
                        playbackSourceType = PlaybackSourceType.BROWSE,
                        playbackSourceId = target.browseId,
                    )
                },
            )
        }
        when {
            target.songs.isNotEmpty() -> stamp(target.songs)
            target.browseId == null ->
                Toast.makeText(context, context.getString(R.string.no_tracks_here), Toast.LENGTH_SHORT).show()
            else -> viewModel.collectSongs(target.browseId, target.thumbnailUrl) { result ->
                result.fold(
                    onSuccess = stamp,
                    onFailure = {
                        val message = it.message ?: context.getString(R.string.couldnt_load_tracks)
                        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                    },
                )
            }
        }
    }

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
        onAddonLeftOut = { addonLeftOutOfDownload = it },
        queuePlaylistSongs = { queuePlaylistSongs },
        onQueuePlaylistSongsChange = { queuePlaylistSongs = it },
        queuePlaylistCompletion = { queuePlaylistCompletion },
        onQueuePlaylistCompletionChange = { queuePlaylistCompletion = it },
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
    var links by remember { mutableStateOf<Song?>(null) }
    LaunchedEffect(player.song?.videoId, playerShowing) {
        links = null
        linksLoading = false
        if (!playerShowing) return@LaunchedEffect
        val current = player.song ?: return@LaunchedEffect
        if (current.albumId != null && current.artistId != null && current.artists.isNotEmpty()) {
            return@LaunchedEffect
        }
        linksLoading = true
        links = YtMusicRepository.trackLinks(current.videoId).getOrNull()
        linksLoading = false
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
        if (playerSong != null && songActions?.videoId == playerSong.videoId) {
            songActions = playerSong
        }
    }

    var showGlassStage by remember { mutableStateOf(false) }
    var glassStageDirect by remember { mutableStateOf(false) }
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

    var appearanceSubPageBack by remember {
        mutableStateOf<Pair<Any, () -> Boolean>?>(null)
    }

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
        playbackActions = playbackActions, getDarkTheme = { darkTheme },
        getWindowWidth = { windowWidth }, getWindowHeight = { windowHeight },
        getAppBackdrop = { appBackdrop }, getViewModel = { viewModel },
        getContext = { context }, getClipboard = { clipboard },
        getHazeState = { hazeState }, getGlassActive = { glassActive },
        getReduceDynamicBlur = { reduceDynamicBlur }, getProgressiveBlur = { progressiveBlur },
        getGlassSamplesBackdrop = { glassSamplesBackdrop }, getVisualPolicy = { visualPolicy },
        getNavBarScroll = { navBarScroll }, getSelectedTab = { selectedTab },
        setSelectedTab = { selectedTab = it }, getShowNowPlaying = { showNowPlaying },
        setShowNowPlaying = { showNowPlaying = it }, getIdentifySong = { identifySong },
        getAppForeground = { appForeground }, getArtworkMotion = { artworkMotion },
        getPlayerDock = { playerDock }, getPlayerSheetMotion = { playerSheetMotion },
        getCoveredByPlayer = { coveredByPlayer }, getReducePlayerMotion = { reducePlayerMotion },
        getActiveDock = { activeDock }, getDismissPlayer = { dismissPlayer },
        getWebSession = { webSession }, setWebSession = { webSession = it },
        getReplayLandingPage = { replayLandingPage }, setReplayLandingPage = { replayLandingPage = it },
        getReplayStory = { replayStory }, setReplayStory = { replayStory = it },
        getShowReplayShare = { showReplayShare }, setShowReplayShare = { showReplayShare = it },
        getReplaySharePage = { replaySharePage }, setReplaySharePage = { replaySharePage = it },
        getYearStoryOpen = { yearStoryOpen }, setYearStoryOpen = { yearStoryOpen = it },
        getShowSpotifyCanvasAuth = { showSpotifyCanvasAuth }, setShowSpotifyCanvasAuth = { showSpotifyCanvasAuth = it },
        getEditingSource = { editingSource }, setEditingSource = { editingSource = it },
        getEditingSourceProxy = { editingSourceProxy }, setEditingSourceProxy = { editingSourceProxy = it },
        getShowProxyEditor = { showProxyEditor }, setShowProxyEditor = { showProxyEditor = it },
        getChoosingSourceQuality = { choosingSourceQuality }, setChoosingSourceQuality = { choosingSourceQuality = it },
        getConfirmJioSaavn = { confirmJioSaavn }, setConfirmJioSaavn = { confirmJioSaavn = it },
        getConfirmBitPerfect = { confirmBitPerfect }, setConfirmBitPerfect = { confirmBitPerfect = it },
        getConfirmFixedVolume = { confirmFixedVolume }, setConfirmFixedVolume = { confirmFixedVolume = it },
        getDriveAlerts = { driveAlerts }, getBlockedAddonSong = { blockedAddonSong },
        setBlockedAddonSong = { blockedAddonSong = it }, getAddonLeftOutOfDownload = { addonLeftOutOfDownload },
        setAddonLeftOutOfDownload = { addonLeftOutOfDownload = it }, getEditingPartyServer = { editingPartyServer },
        setEditingPartyServer = { editingPartyServer = it }, getEditingSignatureApi = { editingSignatureApi },
        setEditingSignatureApi = { editingSignatureApi = it }, getLibrarySortMenuOpen = { librarySortMenuOpen },
        setLibrarySortMenuOpen = { librarySortMenuOpen = it }, getShowLyricsSources = { showLyricsSources },
        setShowLyricsSources = { showLyricsSources = it }, getShowHomeLayoutEditor = { showHomeLayoutEditor },
        setShowHomeLayoutEditor = { showHomeLayoutEditor = it }, getShowAppLanguage = { showAppLanguage },
        setShowAppLanguage = { showAppLanguage = it }, getShowTranslationLanguage = { showTranslationLanguage },
        setShowTranslationLanguage = { showTranslationLanguage = it }, getShowAccountSelector = { showAccountSelector },
        setShowAccountSelector = { showAccountSelector = it }, getShowListenBrainzLogin = { showListenBrainzLogin },
        setShowListenBrainzLogin = { showListenBrainzLogin = it }, getShowLastfmLogin = { showLastfmLogin },
        setShowLastfmLogin = { showLastfmLogin = it }, getShowResonanceLogin = { showResonanceLogin },
        setShowResonanceLogin = { showResonanceLogin = it }, getShowWebDavEditor = { showWebDavEditor },
        setShowWebDavEditor = { showWebDavEditor = it }, getShowSmbEditor = { showSmbEditor },
        setShowSmbEditor = { showSmbEditor = it }, getShowDiscordLogin = { showDiscordLogin },
        setShowDiscordLogin = { showDiscordLogin = it }, getShowSpotifyLogin = { showSpotifyLogin },
        setShowSpotifyLogin = { showSpotifyLogin = it }, getDiscordDialog = { discordDialog },
        setDiscordDialog = { discordDialog = it }, getSongActions = { songActions },
        setSongActions = { songActions = it }, getShowLyricsOffset = { showLyricsOffset },
        setShowLyricsOffset = { showLyricsOffset = it }, getMenuFromPlayer = { menuFromPlayer },
        setMenuFromPlayer = { menuFromPlayer = it }, getMenuFromQueue = { menuFromQueue },
        setMenuFromQueue = { menuFromQueue = it }, getMenuFromHistory = { menuFromHistory },
        setMenuFromHistory = { menuFromHistory = it }, getSongMenuOrigin = { songMenuOrigin },
        setSongMenuOrigin = { songMenuOrigin = it }, getSongMenuAnchor = { songMenuAnchor },
        setSongMenuAnchor = { songMenuAnchor = it }, getPlayerBackdrop = { playerBackdrop },
        getLivePlayerBackdrop = { livePlayerBackdrop }, getPlayerLiveCanvas = { playerLiveCanvas },
        setPlayerLiveCanvas = { playerLiveCanvas = it }, getPageBackdrop = { pageBackdrop },
        getOpenSongMenu = { openSongMenu }, getLinksLoading = { linksLoading },
        setLinksLoading = { linksLoading = it }, getPlaylistTarget = { playlistTarget },
        setPlaylistTarget = { playlistTarget = it }, getArtistPickerTarget = { artistPickerTarget },
        setArtistPickerTarget = { artistPickerTarget = it }, getAlbumPlaylistTarget = { albumPlaylistTarget },
        setAlbumPlaylistTarget = { albumPlaylistTarget = it }, getQueuePlaylistSongs = { queuePlaylistSongs },
        setQueuePlaylistSongs = { queuePlaylistSongs = it }, getQueuePlaylistCompletion = { queuePlaylistCompletion },
        setQueuePlaylistCompletion = { queuePlaylistCompletion = it }, getCreatingPlaylist = { creatingPlaylist },
        setCreatingPlaylist = { creatingPlaylist = it }, getOfflinePlaylistTarget = { offlinePlaylistTarget },
        setOfflinePlaylistTarget = { offlinePlaylistTarget = it }, getCreatingOfflinePlaylist = { creatingOfflinePlaylist },
        setCreatingOfflinePlaylist = { creatingOfflinePlaylist = it }, getShowSpotifyImportDialog = { showSpotifyImportDialog },
        setShowSpotifyImportDialog = { showSpotifyImportDialog = it }, getBrowseActions = { browseActions },
        setBrowseActions = { browseActions = it }, getBrowseMenuOrigin = { browseMenuOrigin },
        setBrowseMenuOrigin = { browseMenuOrigin = it }, getBrowseMenuAnchor = { browseMenuAnchor },
        setBrowseMenuAnchor = { browseMenuAnchor = it }, getBrowseRenameInSheet = { browseRenameInSheet },
        setBrowseRenameInSheet = { browseRenameInSheet = it }, getCoverTarget = { coverTarget },
        setCoverTarget = { coverTarget = it }, getLibraryCardMenu = { libraryCardMenu },
        setLibraryCardMenu = { libraryCardMenu = it }, getReorderTarget = { reorderTarget },
        setReorderTarget = { reorderTarget = it }, getReorderEntries = { reorderEntries },
        setReorderEntries = { reorderEntries = it }, getReorderSaving = { reorderSaving },
        setReorderSaving = { reorderSaving = it }, getOpenBrowseMenu = { openBrowseMenu },
        getPartyState = { partyState }, getAutoplayEnabled = { autoplayEnabled },
        getPartyServerStatus = { partyServerStatus }, getListenBrainzToken = { listenBrainzToken },
        getSearchFocusRequested = { searchFocusRequested }, setSearchFocusRequested = { searchFocusRequested = it },
        getSearchFieldFocus = { searchFieldFocus }, getActiveRadioSeed = { activeRadioSeed },
        setActiveRadioSeed = { activeRadioSeed = it }, getOnboardingComplete = { onboardingComplete },
        getOnboardingShown = { onboardingShown }, getNavigator = { navigator },
        getDetailStack = { detailStack }, getVisibleEntry = { visibleEntry },
        getDetailActiveShelf = { detailActiveShelf }, getRoute = { route },
        getDetail = { detail }, getHideRecents = { hideRecents },
        getHideTopPicks = { hideTopPicks }, getHideHomeChips = { hideHomeChips },
        getHideHomeMoods = { hideHomeMoods }, getHomeLayout = { homeLayout },
        getVisibleHomeState = { visibleHomeState }, getHomeLoadingMore = { homeLoadingMore },
        getHomeChips = { homeChips }, getSelectedHomeChip = { selectedHomeChip },
        getHomeChipLoadingMore = { homeChipLoadingMore }, getVisibleHomeChipFeed = { visibleHomeChipFeed },
        getHomeRecentlyPlayedLoading = { homeRecentlyPlayedLoading }, getTopPicks = { topPicks },
        getTopPicksLoading = { topPicksLoading }, getShowUpdateDialog = { showUpdateDialog },
        setShowUpdateDialog = { showUpdateDialog = it }, getUpdateNotice = { updateNotice },
        getQuery = { query }, getResults = { results },
        getExploreState = { exploreState }, getMixesState = { mixesState },
        getSelectedMoodGenre = { selectedMoodGenre }, getMoodGenreShelves = { moodGenreShelves },
        getLibraryState = { libraryState }, getFilter = { filter },
        getSearchSource = { searchSource }, getLibraryResults = { libraryResults },
        getAddonResults = { addonResults }, getAddonCeiling = { addonCeiling },
        getSignedIn = { signedIn }, getActiveJamInviteCode = { activeJamInviteCode },
        setActiveJamInviteCode = { activeJamInviteCode = it }, getActiveJamInviteServer = { activeJamInviteServer },
        setActiveJamInviteServer = { activeJamInviteServer = it }, getAccount = { account },
        getSelectedChannelName = { selectedChannelName }, getGoogleAccounts = { googleAccounts },
        getActiveAccountId = { activeAccountId }, getActiveProfileId = { activeProfileId },
        getHistoryState = { historyState }, getSearchHistory = { searchHistory },
        getSearchSuggestions = { searchSuggestions }, getSearchLoadingMore = { searchLoadingMore },
        getSearchScrollReset = { searchScrollReset }, getReleaseLibrary = { releaseLibrary },
        getIsLocalDetail = { isLocalDetail }, getIsReleaseDetail = { isReleaseDetail },
        getSongSort = { songSort }, getSongSortMenuOpen = { songSortMenuOpen },
        setSongSortMenuOpen = { songSortMenuOpen = it }, getFolderSortOf = { folderSortOf },
        getFolderViewTypeOf = { folderViewTypeOf }, getFolderMenuOpen = { folderMenuOpen },
        setFolderMenuOpen = { folderMenuOpen = it }, getDetailSearching = { detailSearching },
        setDetailSearching = { detailSearching = it }, getOfflinePlaylists = { offlinePlaylists },
        getOfflinePlaylistGroups = { offlinePlaylistGroups }, getLikeStatusOf = { likeStatusOf },
        getToggleLikeOf = { toggleLikeOf }, getPinnedToOriginal = { pinnedToOriginal },
        getQualityUpgradesInFlight = { qualityUpgradesInFlight }, getPlaylists = { playlists },
        getPlaylistsLoading = { playlistsLoading }, getWebdavUrl = { webdavUrl },
        getLibrarySort = { librarySort }, getSavedCollections = { savedCollections },
        getDownloadedReleases = { downloadedReleases }, getLocalPlaylists = { localPlaylists },
        getLocalPlaylistItems = { localPlaylistItems }, getDownloadIdFor = { downloadIdFor },
        getController = { controller }, getPlayer = { player },
        getStudioFullScreen = { studioFullScreen }, getRoomFullScreen = { roomFullScreen },
        getQueueUndo = { queueUndo }, getPlayPauseBusy = { playPauseBusy },
        getControlsLocked = { controlsLocked }, getQueueNotice = { queueNotice },
        setQueueNotice = { queueNotice = it }, getQueueUndoNotice = { queueUndoNotice },
        setQueueUndoNotice = { queueUndoNotice = it }, getShowQueueNotice = { showQueueNotice },
        getShowHostOnlyNotice = { showHostOnlyNotice }, getRefusedByHost = { refusedByHost },
        getTogglePlayPause = { togglePlayPause }, getShuffleEnabled = { shuffleEnabled },
        getVersionContext = { versionContext }, getMissingVersions = { missingVersions },
        getConvertedFromVideo = { convertedFromVideo }, setConvertedFromVideo = { convertedFromVideo = it },
        getConvertedAudioId = { convertedAudioId }, setConvertedAudioId = { convertedAudioId = it },
        getSwitchingAudioVersion = { switchingAudioVersion }, setSwitchingAudioVersion = { switchingAudioVersion = it },
        getKeepVideoId = { keepVideoId }, setKeepVideoId = { keepVideoId = it },
        getConvertedFromAudio = { convertedFromAudio }, setConvertedFromAudio = { convertedFromAudio = it },
        getConvertedVideoId = { convertedVideoId }, setConvertedVideoId = { convertedVideoId = it },
        getOptimisticVersionSong = { optimisticVersionSong }, setOptimisticVersionSong = { optimisticVersionSong = it },
        getPendingVersionSourceId = { pendingVersionSourceId }, setPendingVersionSourceId = { pendingVersionSourceId = it },
        getPendingVersionTargetId = { pendingVersionTargetId }, setPendingVersionTargetId = { pendingVersionTargetId = it },
        getPendingVersionIsVideo = { pendingVersionIsVideo }, setPendingVersionIsVideo = { pendingVersionIsVideo = it },
        getVersionChecking = { versionChecking }, setVersionChecking = { versionChecking = it },
        getVersionOrigin = { versionOrigin }, setVersionOrigin = { versionOrigin = it },
        getPortraitLyricsState = { portraitLyricsState }, getGlassStageUiState = { glassStageUiState },
        getLyrics = { lyrics }, getLyricsSource = { lyricsSource },
        getLyricsChecked = { lyricsChecked }, getLyricsProviderStates = { lyricsProviderStates },
        getLyricsIdentity = { lyricsIdentity }, getHomeListState = { homeListState },
        getExploreListState = { exploreListState }, getMoodGenreListState = { moodGenreListState },
        getLibraryListState = { libraryListState }, getHistoryListState = { historyListState },
        getLibraryShowAllGridState = { libraryShowAllGridState }, getMoodsGridState = { moodsGridState },
        getSearchListState = { searchListState }, getMixesListState = { mixesListState },
        getCurrentListState = { currentListState }, getHomePull = { homePull },
        getExplorePull = { explorePull }, getLibraryPull = { libraryPull },
        getMixesPull = { mixesPull }, getRefreshing = { refreshing },
        getCurrentFeed = { currentFeed }, getCurrentPull = { currentPull },
        getScrolled = { scrolled }, getReplayListState = { replayListState },
        getReplayScrolled = { replayScrolled }, getDetailListStates = { detailListStates },
        getLocalFolderStates = { localFolderStates }, getPageStates = { pageStates },
        getPageKeysSeen = { pageKeysSeen }, getDetailScrolled = { detailScrolled },
        getRadioLabel = { radioLabel }, getSearchLabel = { searchLabel },
        getHistoryLabel = { historyLabel }, getReplayLabel = { replayLabel },
        getQueueLabel = { queueLabel }, getTabs = { tabs },
        getScope = { scope }, getUploadToWebDav = { ::uploadToWebDav },
        getOpenByName = { ::openByName }, getOnBrowseLongPress = { onBrowseLongPress },
        getShelfSong = { shelfSong }, getOnShelfLongPress = { onShelfLongPress },
        getWithBrowseSongs = { withBrowseSongs }, getOnSearchSourceChange = { onSearchSourceChange },
        getOpenLyricVideoStudio = { openLyricVideoStudio }, getOnLibraryItemClick = { onLibraryItemClick },
        getStartDownload = { startDownload }, getDownloadFromCache = { downloadFromCache },
        getRemoveFromCache = { removeFromCache }, getDownloadSong = { downloadSong },
        getPerformQueueBulkAction = { performQueueBulkAction }, getListPadding = { listPadding },
        getDetailPalette = { detailPalette }, getReplayYear = { replayYear },
        getReplay = { replay }, getSetReplayPeriod = { setReplayPeriod },
        getReplayYearBadge = { replayYearBadge }, getReplayCards = { replayCards },
        getLinks = { links }, setLinks = { links = it },
        getAuroraSongColors = { auroraSongColors }, getPlayerSong = { playerSong },
        getShowGlassStage = { showGlassStage }, setShowGlassStage = { showGlassStage = it },
        getGlassStageDirect = { glassStageDirect }, setGlassStageDirect = { glassStageDirect = it },
        getAppearanceSubPageBack = { appearanceSubPageBack }, setAppearanceSubPageBack = { appearanceSubPageBack = it },
        getCanGoBack = { canGoBack }, getGoBack = { goBack },
    )
    appState.RootBox()
}
