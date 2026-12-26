package com.lilybloom.music

import android.content.Context
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import com.lilybloom.music.data.listentogether.ServerConnectionState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lilybloom.music.auth.GoogleAccountSession
import com.lilybloom.music.auth.WebSessionMode
import com.lilybloom.music.data.AppUpdateChecker
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.model.Account
import com.lilybloom.music.data.model.BrowseType
import com.lilybloom.music.data.model.DetailPage
import com.lilybloom.music.data.model.HomeLayout
import com.lilybloom.music.data.LocalGroup
import com.lilybloom.music.data.model.HomeShelf
import com.lilybloom.music.data.model.LibraryState
import com.lilybloom.music.data.model.MoodGenre
import com.lilybloom.music.data.stats.ReplayPeriod
import com.lilybloom.music.download.SavedCollection
import com.lilybloom.music.playback.PlayerState
import com.lilybloom.music.data.model.LikeStatus
import com.lilybloom.music.data.model.SearchFilter
import com.lilybloom.music.data.model.SearchResult
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.UiState
import com.lilybloom.music.data.model.UserPlaylist
import com.lilybloom.music.data.model.SearchHistoryEntity
import kotlinx.coroutines.CoroutineScope
import com.lilybloom.music.data.settings.BitPerfectMode
import com.lilybloom.music.data.settings.LibrarySort
import com.lilybloom.music.ui.navigation.AppRoute
import com.lilybloom.music.ui.screens.DriveBackupAlerts
import com.lilybloom.music.ui.screens.DiscordDialog
import com.lilybloom.music.playback.QueueSource
import com.lilybloom.music.download.DownloadTarget
import com.lilybloom.music.ui.components.BrowseTarget
import com.lilybloom.music.ui.components.PlaylistCoverTarget
import com.lilybloom.music.ui.components.HeldItem
import androidx.media3.session.MediaController
import com.lilybloom.music.ui.MainViewModel
import com.lilybloom.music.ui.navigation.AppNavigator
import com.lilybloom.music.ui.SearchSource
import com.lilybloom.music.ui.components.BottomTab
import com.lilybloom.music.ui.components.backdrop.backdrops.LayerBackdrop
import com.lilybloom.music.data.sources.SourceConfig
import com.lilybloom.music.data.sources.SourceRegistry
import com.lilybloom.music.ui.components.QueueActionNotice
import com.lilybloom.music.data.model.TopPick
import com.lilybloom.music.data.model.TopPickMood
import com.lilybloom.music.ui.player.GlassStageUiState
import com.lilybloom.music.ui.player.LyricsTranslationStateHolder
import com.lilybloom.music.ui.player.PlayerSurface
import com.lilybloom.music.ui.player.QueueBulkAction
import kotlinx.coroutines.CompletableDeferred
import com.lilybloom.music.ui.player.PlayerSheetMotion
import androidx.compose.ui.geometry.Rect
import com.lilybloom.music.ui.player.PlayerDock
import com.lilybloom.music.ui.screens.LocalFolderState
import com.lilybloom.music.data.settings.LibraryViewType
import com.lilybloom.music.data.settings.LocalMusicSort
import com.lilybloom.music.data.settings.SongSort
import com.lilybloom.music.ui.replay.ReplayStoryPage
import com.lilybloom.music.ui.replay.ReplayState
import dev.chrisbanes.haze.HazeState
import com.lilybloom.music.data.lyrics.LyricsSource
import com.lilybloom.music.data.model.HomeChip
import com.lilybloom.music.data.model.KeyedMix
import com.lilybloom.music.data.model.LibraryPage
import com.lilybloom.music.data.model.MoodGenreSection
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.model.withoutVideos
import com.lilybloom.music.data.settings.AppSettings
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.lilybloom.music.ui.components.LongPressOrigin
import com.lilybloom.music.ui.components.MenuAnchor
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

@OptIn(ExperimentalMaterial3Api::class)
internal class LilyBloomAppState(
    private val shell: ShellPart,
    private val menus: MenuDialogStates,
    private val feed: FeedPart,
    private val library: LibraryPart,
    private val playerPart: PlayerPart,
    private val surface: SurfacePart,
    val playbackActions: PlaybackActions,
) {
    val darkTheme: Boolean get() = shell.darkTheme
    val windowWidth: Dp get() = shell.windowWidth
    val windowHeight: Dp get() = shell.windowHeight
    val appBackdrop: LayerBackdrop get() = shell.appBackdrop
    val viewModel: MainViewModel get() = shell.viewModel
    val context: android.content.Context get() = shell.context
    val clipboard: androidx.compose.ui.platform.ClipboardManager get() = shell.clipboard
    val hazeState: HazeState get() = shell.hazeState
    val glassActive: Boolean get() = shell.glassActive
    val reduceDynamicBlur: Boolean get() = shell.reduceDynamicBlur
    val progressiveBlur: Boolean get() = shell.progressiveBlur
    val glassSamplesBackdrop: Boolean get() = shell.glassSamplesBackdrop
    val visualPolicy: com.lilybloom.music.ui.components.VisualPerformancePolicy get() = shell.visualPolicy
    val navBarScroll: com.lilybloom.music.ui.components.floatingtabbar.FloatingTabBarScrollConnection get() = shell.navBarScroll
    var selectedTab: Int get() = shell.selectedTab; set(value) { shell.selectedTab = value }
    var showNowPlaying: Boolean get() = shell.showNowPlaying; set(value) { shell.showNowPlaying = value }
    val identifySong: androidx.compose.runtime.MutableState<Boolean> get() = shell.identifySong
    val appForeground: Boolean get() = shell.appForeground
    val artworkMotion: Boolean get() = shell.artworkMotion
    val playerDock: PlayerDock get() = shell.playerDock
    val playerSheetMotion: PlayerSheetMotion get() = shell.playerSheetMotion
    val coveredByPlayer: Boolean get() = shell.coveredByPlayer
    val reducePlayerMotion: Boolean get() = shell.reducePlayerMotion
    val activeDock: PlayerDock? get() = shell.activeDock
    val dismissPlayer: () -> Unit get() = shell.dismissPlayer
    var webSession: WebSessionMode? get() = shell.webSession; set(value) { shell.webSession = value }
    var replayLandingPage: ReplayStoryPage get() = shell.replayLandingPage; set(value) { shell.replayLandingPage = value }
    var replayStory: ReplayStoryPage? get() = shell.replayStory; set(value) { shell.replayStory = value }
    var showReplayShare: Boolean get() = shell.showReplayShare; set(value) { shell.showReplayShare = value }
    var replaySharePage: ReplayStoryPage? get() = shell.replaySharePage; set(value) { shell.replaySharePage = value }
    var yearStoryOpen: Boolean get() = shell.yearStoryOpen; set(value) { shell.yearStoryOpen = value }
    var showSpotifyCanvasAuth: Boolean get() = shell.showSpotifyCanvasAuth; set(value) { shell.showSpotifyCanvasAuth = value }
    var editingSource: SourceConfig? get() = menus.editingSource; set(value) { menus.editingSource = value }
    var editingSourceProxy: SourceConfig? get() = menus.editingSourceProxy; set(value) { menus.editingSourceProxy = value }
    var showProxyEditor: Boolean get() = menus.showProxyEditor; set(value) { menus.showProxyEditor = value }
    var choosingSourceQuality: SourceConfig? get() = menus.choosingSourceQuality; set(value) { menus.choosingSourceQuality = value }
    var confirmJioSaavn: Boolean get() = menus.confirmJioSaavn; set(value) { menus.confirmJioSaavn = value }
    var confirmBitPerfect: BitPerfectMode? get() = menus.confirmBitPerfect; set(value) { menus.confirmBitPerfect = value }
    var confirmFixedVolume: Boolean get() = menus.confirmFixedVolume; set(value) { menus.confirmFixedVolume = value }
    val driveAlerts: DriveBackupAlerts get() = menus.driveAlerts
    var blockedAddonSong: com.lilybloom.music.data.model.Song? get() = menus.blockedAddonSong; set(value) { menus.blockedAddonSong = value }
    var addonLeftOutOfDownload: Pair<String, SourceRegistry.DownloadExclusion>? get() = menus.addonLeftOutOfDownload; set(value) { menus.addonLeftOutOfDownload = value }
    var editingPartyServer: Boolean get() = menus.editingPartyServer; set(value) { menus.editingPartyServer = value }
    var editingSignatureApi: Boolean get() = menus.editingSignatureApi; set(value) { menus.editingSignatureApi = value }
    var librarySortMenuOpen: Boolean get() = menus.librarySortMenuOpen; set(value) { menus.librarySortMenuOpen = value }
    var showLyricsSources: Boolean get() = menus.showLyricsSources; set(value) { menus.showLyricsSources = value }
    var showHomeLayoutEditor: Boolean get() = menus.showHomeLayoutEditor; set(value) { menus.showHomeLayoutEditor = value }
    var showAppLanguage: Boolean get() = menus.showAppLanguage; set(value) { menus.showAppLanguage = value }
    var showTranslationLanguage: Boolean get() = menus.showTranslationLanguage; set(value) { menus.showTranslationLanguage = value }
    var showAccountSelector: Boolean get() = menus.showAccountSelector; set(value) { menus.showAccountSelector = value }
    var showListenBrainzLogin: Boolean get() = menus.showListenBrainzLogin; set(value) { menus.showListenBrainzLogin = value }
    var showLastfmLogin: Boolean get() = menus.showLastfmLogin; set(value) { menus.showLastfmLogin = value }
    var showResonanceLogin: Boolean get() = menus.showResonanceLogin; set(value) { menus.showResonanceLogin = value }
    var showWebDavEditor: Boolean get() = menus.showWebDavEditor; set(value) { menus.showWebDavEditor = value }
    var showSmbEditor: Boolean get() = menus.showSmbEditor; set(value) { menus.showSmbEditor = value }
    var showDiscordLogin: Boolean get() = menus.showDiscordLogin; set(value) { menus.showDiscordLogin = value }
    var showSpotifyLogin: Boolean get() = menus.showSpotifyLogin; set(value) { menus.showSpotifyLogin = value }
    var discordDialog: DiscordDialog? get() = menus.discordDialog; set(value) { menus.discordDialog = value }
    var songActions: Song? get() = menus.songActions; set(value) { menus.songActions = value }
    var showLyricsOffset: Boolean get() = menus.showLyricsOffset; set(value) { menus.showLyricsOffset = value }
    var menuFromPlayer: Boolean get() = menus.menuFromPlayer; set(value) { menus.menuFromPlayer = value }
    var menuFromQueue: Boolean get() = menus.menuFromQueue; set(value) { menus.menuFromQueue = value }
    var menuFromHistory: Boolean get() = menus.menuFromHistory; set(value) { menus.menuFromHistory = value }
    var songMenuOrigin: HeldItem? get() = menus.songMenuOrigin; set(value) { menus.songMenuOrigin = value }
    var songMenuAnchor: Rect? get() = menus.songMenuAnchor; set(value) { menus.songMenuAnchor = value }
    val playerBackdrop: com.lilybloom.music.ui.components.backdrop.backdrops.SnapshotBackdrop get() = menus.playerBackdrop
    val livePlayerBackdrop: LayerBackdrop get() = menus.livePlayerBackdrop
    var playerLiveCanvas: Boolean get() = menus.playerLiveCanvas; set(value) { menus.playerLiveCanvas = value }
    val pageBackdrop: com.lilybloom.music.ui.components.backdrop.backdrops.SnapshotBackdrop get() = menus.pageBackdrop
    val openSongMenu: (Song) -> Unit get() = menus.openSongMenu
    var linksLoading: Boolean get() = menus.linksLoading; set(value) { menus.linksLoading = value }
    var playlistTarget: Song? get() = menus.playlistTarget; set(value) { menus.playlistTarget = value }
    var artistPickerTarget: Song? get() = menus.artistPickerTarget; set(value) { menus.artistPickerTarget = value }
    var albumPlaylistTarget: BrowseTarget? get() = menus.albumPlaylistTarget; set(value) { menus.albumPlaylistTarget = value }
    var queuePlaylistSongs: List<Song>? get() = menus.queuePlaylistSongs; set(value) { menus.queuePlaylistSongs = value }
    var queuePlaylistCompletion: CompletableDeferred<Boolean>? get() = menus.queuePlaylistCompletion; set(value) { menus.queuePlaylistCompletion = value }
    var creatingPlaylist: Boolean get() = menus.creatingPlaylist; set(value) { menus.creatingPlaylist = value }
    var offlinePlaylistTarget: Song? get() = menus.offlinePlaylistTarget; set(value) { menus.offlinePlaylistTarget = value }
    var creatingOfflinePlaylist: Boolean get() = menus.creatingOfflinePlaylist; set(value) { menus.creatingOfflinePlaylist = value }
    var showSpotifyImportDialog: Boolean get() = menus.showSpotifyImportDialog; set(value) { menus.showSpotifyImportDialog = value }
    var browseActions: BrowseTarget? get() = menus.browseActions; set(value) { menus.browseActions = value }
    var browseMenuOrigin: HeldItem? get() = menus.browseMenuOrigin; set(value) { menus.browseMenuOrigin = value }
    var browseMenuAnchor: Rect? get() = menus.browseMenuAnchor; set(value) { menus.browseMenuAnchor = value }
    var browseRenameInSheet: Boolean get() = menus.browseRenameInSheet; set(value) { menus.browseRenameInSheet = value }
    var coverTarget: PlaylistCoverTarget? get() = menus.coverTarget; set(value) { menus.coverTarget = value }
    var libraryCardMenu: ShelfItem? get() = menus.libraryCardMenu; set(value) { menus.libraryCardMenu = value }
    var reorderTarget: UserPlaylist? get() = menus.reorderTarget; set(value) { menus.reorderTarget = value }
    var reorderEntries: UiState<List<Song>> get() = menus.reorderEntries; set(value) { menus.reorderEntries = value }
    var reorderSaving: Boolean get() = menus.reorderSaving; set(value) { menus.reorderSaving = value }
    val openBrowseMenu: (BrowseTarget) -> Unit get() = menus.openBrowseMenu
    val partyState: ListenTogether.State get() = feed.partyState
    val autoplayEnabled: Boolean get() = feed.autoplayEnabled
    val partyServerStatus: ServerConnectionState get() = feed.partyServerStatus
    val listenBrainzToken: String get() = feed.listenBrainzToken
    var searchFocusRequested: Boolean get() = feed.searchFocusRequested; set(value) { feed.searchFocusRequested = value }
    val searchFieldFocus: FocusRequester get() = feed.searchFieldFocus
    var activeRadioSeed: Pair<String, String>? get() = feed.activeRadioSeed; set(value) { feed.activeRadioSeed = value }
    val onboardingComplete: Boolean get() = feed.onboardingComplete
    val onboardingShown: MutableTransitionState<Boolean> get() = feed.onboardingShown
    val navigator: AppNavigator get() = feed.navigator
    val detailStack: List<DetailPage> get() = feed.detailStack
    val visibleEntry: com.lilybloom.music.ui.navigation.RouteEntry? get() = feed.visibleEntry
    val detailActiveShelf: HomeShelf? get() = feed.detailActiveShelf
    val route: AppRoute? get() = feed.route
    val detail: DetailPage? get() = feed.detail
    val hideRecents: Boolean get() = feed.hideRecents
    val hideTopPicks: Boolean get() = feed.hideTopPicks
    val hideHomeChips: Boolean get() = feed.hideHomeChips
    val hideHomeMoods: Boolean get() = feed.hideHomeMoods
    val homeLayout: HomeLayout get() = feed.homeLayout
    val visibleHomeState: UiState<List<HomeShelf>> get() = feed.visibleHomeState
    val homeLoadingMore: Boolean get() = feed.homeLoadingMore
    val homeChips: List<HomeChip> get() = feed.homeChips
    val selectedHomeChip: HomeChip? get() = feed.selectedHomeChip
    val homeChipLoadingMore: Boolean get() = feed.homeChipLoadingMore
    val visibleHomeChipFeed: UiState<List<HomeShelf>> get() = feed.visibleHomeChipFeed
    val homeRecentlyPlayedLoading: Boolean get() = feed.homeRecentlyPlayedLoading
    val topPicks: List<TopPick>? get() = feed.topPicks
    val topPicksLoading: Boolean get() = feed.topPicksLoading
    var showUpdateDialog: Boolean get() = feed.showUpdateDialog; set(value) { feed.showUpdateDialog = value }
    val updateNotice: AppUpdateChecker.UpdateInfo? get() = feed.updateNotice
    val query: String get() = library.query
    val results: UiState<List<SearchResult>>? get() = library.results
    val exploreState: UiState<List<MoodGenreSection>> get() = library.exploreState
    val mixesState: UiState<List<KeyedMix>> get() = library.mixesState
    val selectedMoodGenre: MoodGenre? get() = library.selectedMoodGenre
    val moodGenreShelves: UiState<List<HomeShelf>> get() = library.moodGenreShelves
    val libraryState: UiState<LibraryPage> get() = library.libraryState
    val filter: SearchFilter get() = library.filter
    val searchSource: SearchSource get() = library.searchSource
    val libraryResults: UiState<List<Song>>? get() = library.libraryResults
    val addonResults: UiState<List<Song>>? get() = library.addonResults
    val addonCeiling: com.lilybloom.music.data.settings.AudioQuality get() = library.addonCeiling
    val signedIn: Boolean get() = library.signedIn
    var activeJamInviteCode: String? get() = library.activeJamInviteCode; set(value) { library.activeJamInviteCode = value }
    var activeJamInviteServer: String? get() = library.activeJamInviteServer; set(value) { library.activeJamInviteServer = value }
    val account: Account? get() = library.account
    val selectedChannelName: String? get() = library.selectedChannelName
    val googleAccounts: List<GoogleAccountSession> get() = library.googleAccounts
    val activeAccountId: String? get() = library.activeAccountId
    val activeProfileId: String? get() = library.activeProfileId
    val historyState: UiState<List<Song>> get() = library.historyState
    val searchHistory: List<SearchHistoryEntity> get() = library.searchHistory
    val searchSuggestions: List<String> get() = library.searchSuggestions
    val searchLoadingMore: Boolean get() = library.searchLoadingMore
    val searchScrollReset: Int get() = library.searchScrollReset
    val releaseLibrary: Map<String, LibraryState> get() = library.releaseLibrary
    val isLocalDetail: Boolean get() = library.isLocalDetail
    val isReleaseDetail: Boolean get() = library.isReleaseDetail
    val songSort: SongSort get() = library.songSort
    var songSortMenuOpen: Boolean get() = library.songSortMenuOpen; set(value) { library.songSortMenuOpen = value }
    val folderSortOf: (String) -> LocalMusicSort get() = library.folderSortOf
    val folderViewTypeOf: (String) -> LibraryViewType get() = library.folderViewTypeOf
    var folderMenuOpen: Boolean get() = library.folderMenuOpen; set(value) { library.folderMenuOpen = value }
    var detailSearching: Boolean get() = library.detailSearching; set(value) { library.detailSearching = value }
    val offlinePlaylists: List<com.lilybloom.music.data.OfflinePlaylist> get() = library.offlinePlaylists
    val offlinePlaylistGroups: List<LocalGroup> get() = library.offlinePlaylistGroups
    val likeStatusOf: (Song) -> LikeStatus get() = library.likeStatusOf
    val toggleLikeOf: (Song) -> Unit get() = library.toggleLikeOf
    val pinnedToOriginal: Set<String> get() = library.pinnedToOriginal
    val qualityUpgradesInFlight: Set<String> get() = library.qualityUpgradesInFlight
    val playlists: List<UserPlaylist> get() = library.playlists
    val playlistsLoading: Boolean get() = library.playlistsLoading
    val webdavUrl: String get() = library.webdavUrl
    val librarySort: LibrarySort get() = library.librarySort
    val savedCollections: Map<String, SavedCollection> get() = library.savedCollections
    val downloadedReleases: List<SavedCollection> get() = library.downloadedReleases
    val localPlaylists: List<com.lilybloom.music.data.spotify.LocalPlaylist> get() = library.localPlaylists
    val localPlaylistItems: List<ShelfItem> get() = library.localPlaylistItems
    val downloadIdFor: (String?) -> String? get() = library.downloadIdFor
    val controller: MediaController? get() = playerPart.controller
    val player: PlayerState get() = playerPart.player
    val studioFullScreen: Boolean get() = playerPart.studioFullScreen
    val roomFullScreen: Boolean get() = playerPart.roomFullScreen
    val queueUndo: com.lilybloom.music.playback.QueueUndoNotice? get() = playerPart.queueUndo
    val playPauseBusy: Boolean get() = playerPart.playPauseBusy
    val controlsLocked: Boolean get() = playerPart.controlsLocked
    var queueNotice: QueueActionNotice? get() = playerPart.queueNotice; set(value) { playerPart.queueNotice = value }
    var queueUndoNotice: QueueActionNotice? get() = playerPart.queueUndoNotice; set(value) { playerPart.queueUndoNotice = value }
    val showQueueNotice: (String) -> Unit get() = playerPart.showQueueNotice
    val showHostOnlyNotice: () -> Unit get() = playerPart.showHostOnlyNotice
    val refusedByHost: () -> Boolean get() = playerPart.refusedByHost
    val togglePlayPause: () -> Unit get() = playerPart.togglePlayPause
    val shuffleEnabled: Boolean get() = playerPart.shuffleEnabled
    val versionContext: android.content.Context get() = playerPart.versionContext
    val missingVersions: androidx.compose.runtime.snapshots.SnapshotStateList<String> get() = playerPart.missingVersions
    var convertedFromVideo: Song? get() = playerPart.convertedFromVideo; set(value) { playerPart.convertedFromVideo = value }
    var convertedAudioId: String? get() = playerPart.convertedAudioId; set(value) { playerPart.convertedAudioId = value }
    var switchingAudioVersion: Boolean get() = playerPart.switchingAudioVersion; set(value) { playerPart.switchingAudioVersion = value }
    var keepVideoId: String? get() = playerPart.keepVideoId; set(value) { playerPart.keepVideoId = value }
    var convertedFromAudio: Song? get() = playerPart.convertedFromAudio; set(value) { playerPart.convertedFromAudio = value }
    var convertedVideoId: String? get() = playerPart.convertedVideoId; set(value) { playerPart.convertedVideoId = value }
    var optimisticVersionSong: Song? get() = playerPart.optimisticVersionSong; set(value) { playerPart.optimisticVersionSong = value }
    var pendingVersionSourceId: String? get() = playerPart.pendingVersionSourceId; set(value) { playerPart.pendingVersionSourceId = value }
    var pendingVersionTargetId: String? get() = playerPart.pendingVersionTargetId; set(value) { playerPart.pendingVersionTargetId = value }
    var pendingVersionIsVideo: Boolean? get() = playerPart.pendingVersionIsVideo; set(value) { playerPart.pendingVersionIsVideo = value }
    var versionChecking: Boolean get() = playerPart.versionChecking; set(value) { playerPart.versionChecking = value }
    var versionOrigin: PlayerSurface? get() = playerPart.versionOrigin; set(value) { playerPart.versionOrigin = value }
    val portraitLyricsState: LyricsTranslationStateHolder get() = playerPart.portraitLyricsState
    val glassStageUiState: GlassStageUiState get() = playerPart.glassStageUiState
    val lyrics: List<com.lilybloom.music.data.lyrics.LyricLine>? get() = playerPart.lyrics
    val lyricsSource: LyricsSource? get() = playerPart.lyricsSource
    val lyricsChecked: Boolean get() = playerPart.lyricsChecked
    val lyricsProviderStates: Map<LyricsSource, com.lilybloom.music.ui.LyricsProviderState> get() = playerPart.lyricsProviderStates
    val lyricsIdentity: String? get() = playerPart.lyricsIdentity
    val homeListState: LazyListState get() = surface.homeListState
    val exploreListState: LazyListState get() = surface.exploreListState
    val moodGenreListState: LazyListState get() = surface.moodGenreListState
    val libraryListState: LazyListState get() = surface.libraryListState
    val historyListState: LazyListState get() = surface.historyListState
    val libraryShowAllGridState: LazyGridState get() = surface.libraryShowAllGridState
    val moodsGridState: LazyGridState get() = surface.moodsGridState
    val searchListState: LazyListState get() = surface.searchListState
    val mixesListState: LazyListState get() = surface.mixesListState
    val currentListState: LazyListState get() = surface.currentListState
    val homePull: PullToRefreshState get() = surface.homePull
    val explorePull: PullToRefreshState get() = surface.explorePull
    val libraryPull: PullToRefreshState get() = surface.libraryPull
    val mixesPull: PullToRefreshState get() = surface.mixesPull
    val refreshing: Set<MainViewModel.Feed> get() = surface.refreshing
    val currentFeed: MainViewModel.Feed? get() = surface.currentFeed
    val currentPull: PullToRefreshState? get() = surface.currentPull
    val scrolled: Boolean get() = surface.scrolled
    val replayListState: LazyListState get() = surface.replayListState
    val replayScrolled: Boolean get() = surface.replayScrolled
    val detailListStates: MutableMap<String, LazyListState> get() = surface.detailListStates
    val localFolderStates: MutableMap<String, LocalFolderState> get() = surface.localFolderStates
    val pageStates: androidx.compose.runtime.saveable.SaveableStateHolder get() = surface.pageStates
    val pageKeysSeen: MutableSet<String> get() = surface.pageKeysSeen
    val detailScrolled: Boolean get() = surface.detailScrolled
    val radioLabel: String get() = surface.radioLabel
    val searchLabel: String get() = surface.searchLabel
    val historyLabel: String get() = surface.historyLabel
    val replayLabel: String get() = surface.replayLabel
    val queueLabel: String get() = surface.queueLabel
    val tabs: List<BottomTab> get() = surface.tabs
    val scope: CoroutineScope get() = surface.scope
    val uploadToWebDav: (List<Song>) -> Unit get() = surface.uploadToWebDav
    val openByName: (String?, String, String?, BrowseType, String?) -> Unit get() = surface.openByName
    val onBrowseLongPress: (ShelfItem) -> Unit get() = surface.onBrowseLongPress
    val shelfSong: (ShelfItem) -> Song? get() = surface.shelfSong
    val onShelfLongPress: (ShelfItem) -> Unit get() = surface.onShelfLongPress
    val withBrowseSongs: (BrowseTarget, (List<Song>) -> Unit) -> Unit get() = surface.withBrowseSongs
    val onSearchSourceChange: (SearchSource) -> Unit get() = surface.onSearchSourceChange
    val openLyricVideoStudio: (Song, Long, Long) -> Unit get() = surface.openLyricVideoStudio
    val onLibraryItemClick: (ShelfItem) -> Unit get() = surface.onLibraryItemClick
    val startDownload: (List<Song>, DownloadTarget?) -> Unit get() = surface.startDownload
    val downloadFromCache: (List<Song>) -> Unit get() = surface.downloadFromCache
    val removeFromCache: (List<Song>) -> Unit get() = surface.removeFromCache
    val downloadSong: (Song) -> Unit get() = surface.downloadSong
    val performQueueBulkAction: suspend (List<Song>, QueueBulkAction) -> Boolean get() = surface.performQueueBulkAction
    val listPadding: PaddingValues get() = surface.listPadding
    val detailPalette: com.lilybloom.music.ui.theme.ArtworkPalette get() = surface.detailPalette
    val replayYear: com.lilybloom.music.ui.replay.year.ReplayYear? get() = surface.replayYear
    val replay: com.lilybloom.music.ui.replay.ReplayState get() = surface.replay
    val setReplayPeriod: (ReplayPeriod) -> Unit get() = surface.setReplayPeriod
    val replayYearBadge: com.lilybloom.music.ui.screens.ReplayYearBadge? get() = surface.replayYearBadge
    val replayCards: List<com.lilybloom.music.ui.replay.ReplayHeroCard> get() = surface.replayCards
    var links: Song? get() = surface.links; set(value) { surface.links = value }
    val auroraSongColors: List<Color> get() = surface.auroraSongColors
    val playerSong: Song? get() = surface.playerSong
    var showGlassStage: Boolean get() = surface.showGlassStage; set(value) { surface.showGlassStage = value }
    var glassStageDirect: Boolean get() = surface.glassStageDirect; set(value) { surface.glassStageDirect = value }
    var appearanceSubPageBack: Pair<Any, () -> Boolean>? get() = surface.appearanceSubPageBack; set(value) { surface.appearanceSubPageBack = value }
    val canGoBack: Boolean get() = surface.canGoBack
    val goBack: () -> Unit get() = surface.goBack
    val play: (List<Song>, Int) -> Unit get() = playbackActions::play
    val playRadio: (Song, QueueSource) -> Unit get() = playbackActions::playRadio
    val startRadio: (Song) -> Unit get() = playbackActions::startRadio
    val openTopPick: (TopPick, String) -> Unit get() = playbackActions::openTopPick
    val playMood: (TopPickMood, String) -> Unit get() = playbackActions::playMood
    val addToQueue: (Song) -> Unit get() = playbackActions::addToQueue
    val playNext: (Song) -> Unit get() = playbackActions::playNext
    val onSongSwipe: (Song) -> Unit get() = playbackActions::onSongSwipe
    val addSongsToQueue: (List<Song>) -> Unit get() = playbackActions::addSongsToQueue
    val playSongsNext: (List<Song>) -> Unit get() = playbackActions::playSongsNext
}
