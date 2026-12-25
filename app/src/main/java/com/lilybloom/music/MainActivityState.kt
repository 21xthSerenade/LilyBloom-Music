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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.lilybloom.music.ui.components.LongPressOrigin
import com.lilybloom.music.ui.components.MenuAnchor
import com.lilybloom.music.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.lilybloom.music.ui.components.backdrop.backdrops.rememberSnapshotBackdrop

/**
 * The app composition's UI state, handed to the root, page, menu and player
 * hosts as one receiver instead of hundreds of parameters. Playback truth
 * stays with the media controller and player state flow; this holder only
 * reads and writes the composition's own state.
 *
 * The state is grouped into parts, each built separately: a single holder
 * constructor took 354 getter/setter lambdas, which pushed LilyBloomApp
 * past the method size limit. Mutable UI state is handed over as its
 * MutableState and collected flows as their State, so reads and writes
 * through the holder stay live exactly as the lambdas made them; plain
 * values are rebuilt with the holder each recomposition, as before.
 */
@OptIn(ExperimentalMaterial3Api::class)
internal class ShellPart(
    val darkTheme: Boolean,
    val windowWidth: Dp,
    val windowHeight: Dp,
    val appBackdrop: LayerBackdrop,
    val viewModel: MainViewModel,
    val context: android.content.Context,
    val clipboard: androidx.compose.ui.platform.ClipboardManager,
    val hazeState: HazeState,
    val glassActive: Boolean,
    private val reduceDynamicBlurState: androidx.compose.runtime.State<Boolean>,
    private val progressiveBlurState: androidx.compose.runtime.State<Boolean>,
    val glassSamplesBackdrop: Boolean,
    val visualPolicy: com.lilybloom.music.ui.components.VisualPerformancePolicy,
    val navBarScroll: com.lilybloom.music.ui.components.floatingtabbar.FloatingTabBarScrollConnection,
    private val selectedTabState: androidx.compose.runtime.MutableIntState,
    private val showNowPlayingState: androidx.compose.runtime.MutableState<Boolean>,
    val identifySong: androidx.compose.runtime.MutableState<Boolean>,
    val appForeground: Boolean,
    val artworkMotion: Boolean,
    val playerDock: PlayerDock,
    val playerSheetMotion: PlayerSheetMotion,
    private val coveredByPlayerState: androidx.compose.runtime.State<Boolean>,
    private val reducePlayerMotionState: androidx.compose.runtime.State<Boolean>,
    val activeDock: PlayerDock?,
    val dismissPlayer: () -> Unit,
    private val webSessionState: androidx.compose.runtime.MutableState<WebSessionMode?>,
    private val replayLandingPageState: androidx.compose.runtime.MutableState<ReplayStoryPage>,
    private val replayStoryState: androidx.compose.runtime.MutableState<ReplayStoryPage?>,
    private val showReplayShareState: androidx.compose.runtime.MutableState<Boolean>,
    private val replaySharePageState: androidx.compose.runtime.MutableState<ReplayStoryPage?>,
    private val yearStoryOpenState: androidx.compose.runtime.MutableState<Boolean>,
    private val showSpotifyCanvasAuthState: androidx.compose.runtime.MutableState<Boolean>,
) {
    val reduceDynamicBlur: Boolean get() = reduceDynamicBlurState.value
    val progressiveBlur: Boolean get() = progressiveBlurState.value
    var selectedTab: Int get() = selectedTabState.intValue; set(value) { selectedTabState.intValue = value }
    var showNowPlaying: Boolean get() = showNowPlayingState.value; set(value) { showNowPlayingState.value = value }
    val coveredByPlayer: Boolean get() = coveredByPlayerState.value
    val reducePlayerMotion: Boolean get() = reducePlayerMotionState.value
    var webSession: WebSessionMode? get() = webSessionState.value; set(value) { webSessionState.value = value }
    var replayLandingPage: ReplayStoryPage get() = replayLandingPageState.value; set(value) { replayLandingPageState.value = value }
    var replayStory: ReplayStoryPage? get() = replayStoryState.value; set(value) { replayStoryState.value = value }
    var showReplayShare: Boolean get() = showReplayShareState.value; set(value) { showReplayShareState.value = value }
    var replaySharePage: ReplayStoryPage? get() = replaySharePageState.value; set(value) { replaySharePageState.value = value }
    var yearStoryOpen: Boolean get() = yearStoryOpenState.value; set(value) { yearStoryOpenState.value = value }
    var showSpotifyCanvasAuth: Boolean get() = showSpotifyCanvasAuthState.value; set(value) { showSpotifyCanvasAuthState.value = value }
}

@OptIn(ExperimentalMaterial3Api::class)
internal class MenuDialogStates(
    private val editingSourceState: androidx.compose.runtime.MutableState<SourceConfig?>,
    private val editingSourceProxyState: androidx.compose.runtime.MutableState<SourceConfig?>,
    private val showProxyEditorState: androidx.compose.runtime.MutableState<Boolean>,
    private val choosingSourceQualityState: androidx.compose.runtime.MutableState<SourceConfig?>,
    private val confirmJioSaavnState: androidx.compose.runtime.MutableState<Boolean>,
    private val confirmBitPerfectState: androidx.compose.runtime.MutableState<BitPerfectMode?>,
    private val confirmFixedVolumeState: androidx.compose.runtime.MutableState<Boolean>,
    val driveAlerts: DriveBackupAlerts,
    private val blockedAddonSongState: androidx.compose.runtime.MutableState<com.lilybloom.music.data.model.Song?>,
    private val addonLeftOutOfDownloadState: androidx.compose.runtime.MutableState<Pair<String, SourceRegistry.DownloadExclusion>?>,
    private val editingPartyServerState: androidx.compose.runtime.MutableState<Boolean>,
    private val editingSignatureApiState: androidx.compose.runtime.MutableState<Boolean>,
    private val librarySortMenuOpenState: androidx.compose.runtime.MutableState<Boolean>,
    private val showLyricsSourcesState: androidx.compose.runtime.MutableState<Boolean>,
    private val showHomeLayoutEditorState: androidx.compose.runtime.MutableState<Boolean>,
    private val showAppLanguageState: androidx.compose.runtime.MutableState<Boolean>,
    private val showTranslationLanguageState: androidx.compose.runtime.MutableState<Boolean>,
    private val showAccountSelectorState: androidx.compose.runtime.MutableState<Boolean>,
    private val showListenBrainzLoginState: androidx.compose.runtime.MutableState<Boolean>,
    private val showLastfmLoginState: androidx.compose.runtime.MutableState<Boolean>,
    private val showResonanceLoginState: androidx.compose.runtime.MutableState<Boolean>,
    private val showWebDavEditorState: androidx.compose.runtime.MutableState<Boolean>,
    private val showSmbEditorState: androidx.compose.runtime.MutableState<Boolean>,
    private val showDiscordLoginState: androidx.compose.runtime.MutableState<Boolean>,
    private val showSpotifyLoginState: androidx.compose.runtime.MutableState<Boolean>,
    private val discordDialogState: androidx.compose.runtime.MutableState<DiscordDialog?>,
    private val songActionsState: androidx.compose.runtime.MutableState<Song?>,
    private val showLyricsOffsetState: androidx.compose.runtime.MutableState<Boolean>,
    private val menuFromPlayerState: androidx.compose.runtime.MutableState<Boolean>,
    private val menuFromQueueState: androidx.compose.runtime.MutableState<Boolean>,
    private val menuFromHistoryState: androidx.compose.runtime.MutableState<Boolean>,
    private val songMenuOriginState: androidx.compose.runtime.MutableState<HeldItem?>,
    private val songMenuAnchorState: androidx.compose.runtime.MutableState<Rect?>,
    val playerBackdrop: com.lilybloom.music.ui.components.backdrop.backdrops.SnapshotBackdrop,
    val livePlayerBackdrop: LayerBackdrop,
    private val playerLiveCanvasState: androidx.compose.runtime.MutableState<Boolean>,
    val pageBackdrop: com.lilybloom.music.ui.components.backdrop.backdrops.SnapshotBackdrop,
    private val linksLoadingState: androidx.compose.runtime.MutableState<Boolean>,
    private val playlistTargetState: androidx.compose.runtime.MutableState<Song?>,
    private val artistPickerTargetState: androidx.compose.runtime.MutableState<Song?>,
    private val albumPlaylistTargetState: androidx.compose.runtime.MutableState<BrowseTarget?>,
    private val queuePlaylistSongsState: androidx.compose.runtime.MutableState<List<Song>?>,
    private val queuePlaylistCompletionState: androidx.compose.runtime.MutableState<CompletableDeferred<Boolean>?>,
    private val creatingPlaylistState: androidx.compose.runtime.MutableState<Boolean>,
    private val offlinePlaylistTargetState: androidx.compose.runtime.MutableState<Song?>,
    private val creatingOfflinePlaylistState: androidx.compose.runtime.MutableState<Boolean>,
    private val showSpotifyImportDialogState: androidx.compose.runtime.MutableState<Boolean>,
    private val browseActionsState: androidx.compose.runtime.MutableState<BrowseTarget?>,
    private val browseMenuOriginState: androidx.compose.runtime.MutableState<HeldItem?>,
    private val browseMenuAnchorState: androidx.compose.runtime.MutableState<Rect?>,
    private val browseRenameInSheetState: androidx.compose.runtime.MutableState<Boolean>,
    private val coverTargetState: androidx.compose.runtime.MutableState<PlaylistCoverTarget?>,
    private val libraryCardMenuState: androidx.compose.runtime.MutableState<ShelfItem?>,
    private val reorderTargetState: androidx.compose.runtime.MutableState<UserPlaylist?>,
    private val reorderEntriesState: androidx.compose.runtime.MutableState<UiState<List<Song>>>,
    private val reorderSavingState: androidx.compose.runtime.MutableState<Boolean>,
) {
    var editingSource: SourceConfig? get() = editingSourceState.value; set(value) { editingSourceState.value = value }
    var editingSourceProxy: SourceConfig? get() = editingSourceProxyState.value; set(value) { editingSourceProxyState.value = value }
    var showProxyEditor: Boolean get() = showProxyEditorState.value; set(value) { showProxyEditorState.value = value }
    var choosingSourceQuality: SourceConfig? get() = choosingSourceQualityState.value; set(value) { choosingSourceQualityState.value = value }
    var confirmJioSaavn: Boolean get() = confirmJioSaavnState.value; set(value) { confirmJioSaavnState.value = value }
    var confirmBitPerfect: BitPerfectMode? get() = confirmBitPerfectState.value; set(value) { confirmBitPerfectState.value = value }
    var confirmFixedVolume: Boolean get() = confirmFixedVolumeState.value; set(value) { confirmFixedVolumeState.value = value }
    var blockedAddonSong: com.lilybloom.music.data.model.Song? get() = blockedAddonSongState.value; set(value) { blockedAddonSongState.value = value }
    var addonLeftOutOfDownload: Pair<String, SourceRegistry.DownloadExclusion>? get() = addonLeftOutOfDownloadState.value; set(value) { addonLeftOutOfDownloadState.value = value }
    var editingPartyServer: Boolean get() = editingPartyServerState.value; set(value) { editingPartyServerState.value = value }
    var editingSignatureApi: Boolean get() = editingSignatureApiState.value; set(value) { editingSignatureApiState.value = value }
    var librarySortMenuOpen: Boolean get() = librarySortMenuOpenState.value; set(value) { librarySortMenuOpenState.value = value }
    var showLyricsSources: Boolean get() = showLyricsSourcesState.value; set(value) { showLyricsSourcesState.value = value }
    var showHomeLayoutEditor: Boolean get() = showHomeLayoutEditorState.value; set(value) { showHomeLayoutEditorState.value = value }
    var showAppLanguage: Boolean get() = showAppLanguageState.value; set(value) { showAppLanguageState.value = value }
    var showTranslationLanguage: Boolean get() = showTranslationLanguageState.value; set(value) { showTranslationLanguageState.value = value }
    var showAccountSelector: Boolean get() = showAccountSelectorState.value; set(value) { showAccountSelectorState.value = value }
    var showListenBrainzLogin: Boolean get() = showListenBrainzLoginState.value; set(value) { showListenBrainzLoginState.value = value }
    var showLastfmLogin: Boolean get() = showLastfmLoginState.value; set(value) { showLastfmLoginState.value = value }
    var showResonanceLogin: Boolean get() = showResonanceLoginState.value; set(value) { showResonanceLoginState.value = value }
    var showWebDavEditor: Boolean get() = showWebDavEditorState.value; set(value) { showWebDavEditorState.value = value }
    var showSmbEditor: Boolean get() = showSmbEditorState.value; set(value) { showSmbEditorState.value = value }
    var showDiscordLogin: Boolean get() = showDiscordLoginState.value; set(value) { showDiscordLoginState.value = value }
    var showSpotifyLogin: Boolean get() = showSpotifyLoginState.value; set(value) { showSpotifyLoginState.value = value }
    var discordDialog: DiscordDialog? get() = discordDialogState.value; set(value) { discordDialogState.value = value }
    var songActions: Song? get() = songActionsState.value; set(value) { songActionsState.value = value }
    var showLyricsOffset: Boolean get() = showLyricsOffsetState.value; set(value) { showLyricsOffsetState.value = value }
    var menuFromPlayer: Boolean get() = menuFromPlayerState.value; set(value) { menuFromPlayerState.value = value }
    var menuFromQueue: Boolean get() = menuFromQueueState.value; set(value) { menuFromQueueState.value = value }
    var menuFromHistory: Boolean get() = menuFromHistoryState.value; set(value) { menuFromHistoryState.value = value }
    var songMenuOrigin: HeldItem? get() = songMenuOriginState.value; set(value) { songMenuOriginState.value = value }
    var songMenuAnchor: Rect? get() = songMenuAnchorState.value; set(value) { songMenuAnchorState.value = value }
    var playerLiveCanvas: Boolean get() = playerLiveCanvasState.value; set(value) { playerLiveCanvasState.value = value }
    var linksLoading: Boolean get() = linksLoadingState.value; set(value) { linksLoadingState.value = value }
    var playlistTarget: Song? get() = playlistTargetState.value; set(value) { playlistTargetState.value = value }
    var artistPickerTarget: Song? get() = artistPickerTargetState.value; set(value) { artistPickerTargetState.value = value }
    var albumPlaylistTarget: BrowseTarget? get() = albumPlaylistTargetState.value; set(value) { albumPlaylistTargetState.value = value }
    var queuePlaylistSongs: List<Song>? get() = queuePlaylistSongsState.value; set(value) { queuePlaylistSongsState.value = value }
    var queuePlaylistCompletion: CompletableDeferred<Boolean>? get() = queuePlaylistCompletionState.value; set(value) { queuePlaylistCompletionState.value = value }
    var creatingPlaylist: Boolean get() = creatingPlaylistState.value; set(value) { creatingPlaylistState.value = value }
    var offlinePlaylistTarget: Song? get() = offlinePlaylistTargetState.value; set(value) { offlinePlaylistTargetState.value = value }
    var creatingOfflinePlaylist: Boolean get() = creatingOfflinePlaylistState.value; set(value) { creatingOfflinePlaylistState.value = value }
    var showSpotifyImportDialog: Boolean get() = showSpotifyImportDialogState.value; set(value) { showSpotifyImportDialogState.value = value }
    var browseActions: BrowseTarget? get() = browseActionsState.value; set(value) { browseActionsState.value = value }
    var browseMenuOrigin: HeldItem? get() = browseMenuOriginState.value; set(value) { browseMenuOriginState.value = value }
    var browseMenuAnchor: Rect? get() = browseMenuAnchorState.value; set(value) { browseMenuAnchorState.value = value }
    var browseRenameInSheet: Boolean get() = browseRenameInSheetState.value; set(value) { browseRenameInSheetState.value = value }
    var coverTarget: PlaylistCoverTarget? get() = coverTargetState.value; set(value) { coverTargetState.value = value }
    var libraryCardMenu: ShelfItem? get() = libraryCardMenuState.value; set(value) { libraryCardMenuState.value = value }
    var reorderTarget: UserPlaylist? get() = reorderTargetState.value; set(value) { reorderTargetState.value = value }
    var reorderEntries: UiState<List<Song>> get() = reorderEntriesState.value; set(value) { reorderEntriesState.value = value }
    var reorderSaving: Boolean get() = reorderSavingState.value; set(value) { reorderSavingState.value = value }
    val openSongMenu: (Song) -> Unit = { song ->
        menuFromPlayer = false
        menuFromQueue = false
        songMenuOrigin = LongPressOrigin.consume()
        songMenuAnchor = MenuAnchor.consume()
        songActions = song
    }
    val openBrowseMenu: (BrowseTarget) -> Unit = { target ->
        browseMenuOrigin = LongPressOrigin.consume()
        browseMenuAnchor = MenuAnchor.consume()
        browseRenameInSheet = false
        browseActions = target
    }
}

@OptIn(ExperimentalMaterial3Api::class)
internal class FeedPart(
    private val partyStateState: androidx.compose.runtime.State<ListenTogether.State>,
    val autoplayEnabled: Boolean,
    private val partyServerStatusState: androidx.compose.runtime.State<ServerConnectionState>,
    private val listenBrainzTokenState: androidx.compose.runtime.State<String>,
    private val searchFocusRequestedState: androidx.compose.runtime.MutableState<Boolean>,
    val searchFieldFocus: FocusRequester,
    private val activeRadioSeedState: androidx.compose.runtime.MutableState<Pair<String, String>?>,
    private val onboardingCompleteState: androidx.compose.runtime.State<Boolean>,
    val onboardingShown: MutableTransitionState<Boolean>,
    val navigator: AppNavigator,
    private val detailStackState: androidx.compose.runtime.State<List<DetailPage>>,
    val visibleEntry: com.lilybloom.music.ui.navigation.RouteEntry?,
    val detailActiveShelf: HomeShelf?,
    val route: AppRoute?,
    val detail: DetailPage?,
    private val hideRecentsState: androidx.compose.runtime.State<Boolean>,
    private val hideTopPicksState: androidx.compose.runtime.State<Boolean>,
    private val hideHomeChipsState: androidx.compose.runtime.State<Boolean>,
    private val hideHomeMoodsState: androidx.compose.runtime.State<Boolean>,
    private val homeLayoutState: androidx.compose.runtime.State<HomeLayout>,
    val visibleHomeState: UiState<List<HomeShelf>>,
    private val homeLoadingMoreState: androidx.compose.runtime.State<Boolean>,
    private val homeChipsState: androidx.compose.runtime.State<List<HomeChip>>,
    private val selectedHomeChipState: androidx.compose.runtime.State<HomeChip?>,
    private val homeChipLoadingMoreState: androidx.compose.runtime.State<Boolean>,
    val visibleHomeChipFeed: UiState<List<HomeShelf>>,
    private val homeRecentlyPlayedLoadingState: androidx.compose.runtime.State<Boolean>,
    private val topPicksState: androidx.compose.runtime.State<List<TopPick>?>,
    private val topPicksLoadingState: androidx.compose.runtime.State<Boolean>,
    private val showUpdateDialogState: androidx.compose.runtime.MutableState<Boolean>,
    val updateNotice: AppUpdateChecker.UpdateInfo?,
) {
    val partyState: ListenTogether.State get() = partyStateState.value
    val partyServerStatus: ServerConnectionState get() = partyServerStatusState.value
    val listenBrainzToken: String get() = listenBrainzTokenState.value
    var searchFocusRequested: Boolean get() = searchFocusRequestedState.value; set(value) { searchFocusRequestedState.value = value }
    var activeRadioSeed: Pair<String, String>? get() = activeRadioSeedState.value; set(value) { activeRadioSeedState.value = value }
    val onboardingComplete: Boolean get() = onboardingCompleteState.value
    val detailStack: List<DetailPage> get() = detailStackState.value
    val hideRecents: Boolean get() = hideRecentsState.value
    val hideTopPicks: Boolean get() = hideTopPicksState.value
    val hideHomeChips: Boolean get() = hideHomeChipsState.value
    val hideHomeMoods: Boolean get() = hideHomeMoodsState.value
    val homeLayout: HomeLayout get() = homeLayoutState.value
    val homeLoadingMore: Boolean get() = homeLoadingMoreState.value
    val homeChips: List<HomeChip> get() = homeChipsState.value
    val selectedHomeChip: HomeChip? get() = selectedHomeChipState.value
    val homeChipLoadingMore: Boolean get() = homeChipLoadingMoreState.value
    val homeRecentlyPlayedLoading: Boolean get() = homeRecentlyPlayedLoadingState.value
    val topPicks: List<TopPick>? get() = topPicksState.value
    val topPicksLoading: Boolean get() = topPicksLoadingState.value
    var showUpdateDialog: Boolean get() = showUpdateDialogState.value; set(value) { showUpdateDialogState.value = value }
}

@OptIn(ExperimentalMaterial3Api::class)
internal class LibraryPart(
    private val queryState: androidx.compose.runtime.State<String>,
    private val resultsState: androidx.compose.runtime.State<UiState<List<SearchResult>>?>,
    private val exploreStateState: androidx.compose.runtime.State<UiState<List<MoodGenreSection>>>,
    private val mixesStateState: androidx.compose.runtime.State<UiState<List<KeyedMix>>>,
    private val selectedMoodGenreState: androidx.compose.runtime.State<MoodGenre?>,
    private val moodGenreShelvesState: androidx.compose.runtime.State<UiState<List<HomeShelf>>>,
    private val libraryStateState: androidx.compose.runtime.State<UiState<LibraryPage>>,
    private val filterState: androidx.compose.runtime.State<SearchFilter>,
    private val searchSourceState: androidx.compose.runtime.State<SearchSource>,
    private val libraryResultsState: androidx.compose.runtime.State<UiState<List<Song>>?>,
    private val addonResultsState: androidx.compose.runtime.State<UiState<List<Song>>?>,
    val addonCeiling: com.lilybloom.music.data.settings.AudioQuality,
    private val signedInState: androidx.compose.runtime.State<Boolean>,
    private val activeJamInviteCodeState: androidx.compose.runtime.MutableState<String?>,
    private val activeJamInviteServerState: androidx.compose.runtime.MutableState<String?>,
    private val accountState: androidx.compose.runtime.State<Account?>,
    private val selectedChannelNameState: androidx.compose.runtime.State<String?>,
    private val googleAccountsState: androidx.compose.runtime.State<List<GoogleAccountSession>>,
    private val activeAccountIdState: androidx.compose.runtime.State<String?>,
    private val activeProfileIdState: androidx.compose.runtime.State<String?>,
    private val historyStateState: androidx.compose.runtime.State<UiState<List<Song>>>,
    private val searchHistoryState: androidx.compose.runtime.State<List<SearchHistoryEntity>>,
    private val searchSuggestionsState: androidx.compose.runtime.State<List<String>>,
    private val searchLoadingMoreState: androidx.compose.runtime.State<Boolean>,
    private val searchScrollResetState: androidx.compose.runtime.State<Int>,
    private val releaseLibraryState: androidx.compose.runtime.State<Map<String, LibraryState>>,
    val isLocalDetail: Boolean,
    val isReleaseDetail: Boolean,
    val songSort: SongSort,
    private val songSortMenuOpenState: androidx.compose.runtime.MutableState<Boolean>,
    val folderSortOf: (String) -> LocalMusicSort,
    val folderViewTypeOf: (String) -> LibraryViewType,
    private val folderMenuOpenState: androidx.compose.runtime.MutableState<Boolean>,
    private val detailSearchingState: androidx.compose.runtime.MutableState<Boolean>,
    private val offlinePlaylistsState: androidx.compose.runtime.State<List<com.lilybloom.music.data.OfflinePlaylist>>,
    val offlinePlaylistGroups: List<LocalGroup>,
    val likeStatusOf: (Song) -> LikeStatus,
    val toggleLikeOf: (Song) -> Unit,
    private val pinnedToOriginalState: androidx.compose.runtime.State<Set<String>>,
    private val qualityUpgradesInFlightState: androidx.compose.runtime.State<Set<String>>,
    private val playlistsState: androidx.compose.runtime.State<List<UserPlaylist>>,
    private val playlistsLoadingState: androidx.compose.runtime.State<Boolean>,
    private val webdavUrlState: androidx.compose.runtime.State<String>,
    private val librarySortState: androidx.compose.runtime.State<LibrarySort>,
    private val savedCollectionsState: androidx.compose.runtime.State<Map<String, SavedCollection>>,
    val downloadedReleases: List<SavedCollection>,
    private val localPlaylistsState: androidx.compose.runtime.State<List<com.lilybloom.music.data.spotify.LocalPlaylist>>,
    val localPlaylistItems: List<ShelfItem>,
    val downloadIdFor: (String?) -> String?,
) {
    val query: String get() = queryState.value
    val results: UiState<List<SearchResult>>? get() = resultsState.value
    val exploreState: UiState<List<MoodGenreSection>> get() = exploreStateState.value
    val mixesState: UiState<List<KeyedMix>> get() = mixesStateState.value
    val selectedMoodGenre: MoodGenre? get() = selectedMoodGenreState.value
    val moodGenreShelves: UiState<List<HomeShelf>> get() = moodGenreShelvesState.value
    val libraryState: UiState<LibraryPage> get() = libraryStateState.value
    val filter: SearchFilter get() = filterState.value
    val searchSource: SearchSource get() = searchSourceState.value
    val libraryResults: UiState<List<Song>>? get() = libraryResultsState.value
    val addonResults: UiState<List<Song>>? get() = addonResultsState.value
    val signedIn: Boolean get() = signedInState.value
    var activeJamInviteCode: String? get() = activeJamInviteCodeState.value; set(value) { activeJamInviteCodeState.value = value }
    var activeJamInviteServer: String? get() = activeJamInviteServerState.value; set(value) { activeJamInviteServerState.value = value }
    val account: Account? get() = accountState.value
    val selectedChannelName: String? get() = selectedChannelNameState.value
    val googleAccounts: List<GoogleAccountSession> get() = googleAccountsState.value
    val activeAccountId: String? get() = activeAccountIdState.value
    val activeProfileId: String? get() = activeProfileIdState.value
    val historyState: UiState<List<Song>> get() = historyStateState.value
    val searchHistory: List<SearchHistoryEntity> get() = searchHistoryState.value
    val searchSuggestions: List<String> get() = searchSuggestionsState.value
    val searchLoadingMore: Boolean get() = searchLoadingMoreState.value
    val searchScrollReset: Int get() = searchScrollResetState.value
    val releaseLibrary: Map<String, LibraryState> get() = releaseLibraryState.value
    var songSortMenuOpen: Boolean get() = songSortMenuOpenState.value; set(value) { songSortMenuOpenState.value = value }
    var folderMenuOpen: Boolean get() = folderMenuOpenState.value; set(value) { folderMenuOpenState.value = value }
    var detailSearching: Boolean get() = detailSearchingState.value; set(value) { detailSearchingState.value = value }
    val offlinePlaylists: List<com.lilybloom.music.data.OfflinePlaylist> get() = offlinePlaylistsState.value
    val pinnedToOriginal: Set<String> get() = pinnedToOriginalState.value
    val qualityUpgradesInFlight: Set<String> get() = qualityUpgradesInFlightState.value
    val playlists: List<UserPlaylist> get() = playlistsState.value
    val playlistsLoading: Boolean get() = playlistsLoadingState.value
    val webdavUrl: String get() = webdavUrlState.value
    val librarySort: LibrarySort get() = librarySortState.value
    val savedCollections: Map<String, SavedCollection> get() = savedCollectionsState.value
    val localPlaylists: List<com.lilybloom.music.data.spotify.LocalPlaylist> get() = localPlaylistsState.value
}

@OptIn(ExperimentalMaterial3Api::class)
internal class PlayerPart(
    val controller: MediaController?,
    val player: PlayerState,
    val studioFullScreen: Boolean,
    val roomFullScreen: Boolean,
    private val queueUndoState: androidx.compose.runtime.State<com.lilybloom.music.playback.QueueUndoNotice?>,
    val playPauseBusy: Boolean,
    val controlsLocked: Boolean,
    private val queueNoticeState: androidx.compose.runtime.MutableState<QueueActionNotice?>,
    private val queueUndoNoticeState: androidx.compose.runtime.MutableState<QueueActionNotice?>,
    val showQueueNotice: (String) -> Unit,
    val showHostOnlyNotice: () -> Unit,
    val refusedByHost: () -> Boolean,
    val togglePlayPause: () -> Unit,
    private val shuffleEnabledState: androidx.compose.runtime.State<Boolean>,
    val versionContext: android.content.Context,
    val missingVersions: androidx.compose.runtime.snapshots.SnapshotStateList<String>,
    private val convertedFromVideoState: androidx.compose.runtime.MutableState<Song?>,
    private val convertedAudioIdState: androidx.compose.runtime.MutableState<String?>,
    private val switchingAudioVersionState: androidx.compose.runtime.MutableState<Boolean>,
    private val keepVideoIdState: androidx.compose.runtime.MutableState<String?>,
    private val convertedFromAudioState: androidx.compose.runtime.MutableState<Song?>,
    private val convertedVideoIdState: androidx.compose.runtime.MutableState<String?>,
    private val optimisticVersionSongState: androidx.compose.runtime.MutableState<Song?>,
    private val pendingVersionSourceIdState: androidx.compose.runtime.MutableState<String?>,
    private val pendingVersionTargetIdState: androidx.compose.runtime.MutableState<String?>,
    private val pendingVersionIsVideoState: androidx.compose.runtime.MutableState<Boolean?>,
    private val versionCheckingState: androidx.compose.runtime.MutableState<Boolean>,
    private val versionOriginState: androidx.compose.runtime.MutableState<PlayerSurface?>,
    val portraitLyricsState: LyricsTranslationStateHolder,
    val glassStageUiState: GlassStageUiState,
    val lyrics: List<com.lilybloom.music.data.lyrics.LyricLine>?,
    val lyricsSource: LyricsSource?,
    val lyricsChecked: Boolean,
    val lyricsProviderStates: Map<LyricsSource, com.lilybloom.music.ui.LyricsProviderState>,
    val lyricsIdentity: String?,
) {
    val queueUndo: com.lilybloom.music.playback.QueueUndoNotice? get() = queueUndoState.value
    var queueNotice: QueueActionNotice? get() = queueNoticeState.value; set(value) { queueNoticeState.value = value }
    var queueUndoNotice: QueueActionNotice? get() = queueUndoNoticeState.value; set(value) { queueUndoNoticeState.value = value }
    val shuffleEnabled: Boolean get() = shuffleEnabledState.value
    var convertedFromVideo: Song? get() = convertedFromVideoState.value; set(value) { convertedFromVideoState.value = value }
    var convertedAudioId: String? get() = convertedAudioIdState.value; set(value) { convertedAudioIdState.value = value }
    var switchingAudioVersion: Boolean get() = switchingAudioVersionState.value; set(value) { switchingAudioVersionState.value = value }
    var keepVideoId: String? get() = keepVideoIdState.value; set(value) { keepVideoIdState.value = value }
    var convertedFromAudio: Song? get() = convertedFromAudioState.value; set(value) { convertedFromAudioState.value = value }
    var convertedVideoId: String? get() = convertedVideoIdState.value; set(value) { convertedVideoIdState.value = value }
    var optimisticVersionSong: Song? get() = optimisticVersionSongState.value; set(value) { optimisticVersionSongState.value = value }
    var pendingVersionSourceId: String? get() = pendingVersionSourceIdState.value; set(value) { pendingVersionSourceIdState.value = value }
    var pendingVersionTargetId: String? get() = pendingVersionTargetIdState.value; set(value) { pendingVersionTargetIdState.value = value }
    var pendingVersionIsVideo: Boolean? get() = pendingVersionIsVideoState.value; set(value) { pendingVersionIsVideoState.value = value }
    var versionChecking: Boolean get() = versionCheckingState.value; set(value) { versionCheckingState.value = value }
    var versionOrigin: PlayerSurface? get() = versionOriginState.value; set(value) { versionOriginState.value = value }
}

@OptIn(ExperimentalMaterial3Api::class)
internal class SurfacePart(
    val homeListState: LazyListState,
    val exploreListState: LazyListState,
    val moodGenreListState: LazyListState,
    val libraryListState: LazyListState,
    val historyListState: LazyListState,
    val libraryShowAllGridState: LazyGridState,
    val moodsGridState: LazyGridState,
    val searchListState: LazyListState,
    val mixesListState: LazyListState,
    val currentListState: LazyListState,
    val homePull: PullToRefreshState,
    val explorePull: PullToRefreshState,
    val libraryPull: PullToRefreshState,
    val mixesPull: PullToRefreshState,
    val refreshing: Set<MainViewModel.Feed>,
    val currentFeed: MainViewModel.Feed?,
    val currentPull: PullToRefreshState?,
    val scrolled: Boolean,
    val replayListState: LazyListState,
    val replayScrolled: Boolean,
    val detailListStates: MutableMap<String, LazyListState>,
    val localFolderStates: MutableMap<String, LocalFolderState>,
    val pageStates: androidx.compose.runtime.saveable.SaveableStateHolder,
    val pageKeysSeen: MutableSet<String>,
    val detailScrolled: Boolean,
    val radioLabel: String,
    val searchLabel: String,
    val historyLabel: String,
    val replayLabel: String,
    val queueLabel: String,
    val tabs: List<BottomTab>,
    val scope: CoroutineScope,
    val uploadToWebDav: (List<Song>) -> Unit,
    val openByName: (String?, String, String?, BrowseType, String?) -> Unit,
    val onBrowseLongPress: (ShelfItem) -> Unit,
    val shelfSong: (ShelfItem) -> Song?,
    val onShelfLongPress: (ShelfItem) -> Unit,
    val withBrowseSongs: (BrowseTarget, (List<Song>) -> Unit) -> Unit,
    val onSearchSourceChange: (SearchSource) -> Unit,
    val openLyricVideoStudio: (Song, Long, Long) -> Unit,
    val onLibraryItemClick: (ShelfItem) -> Unit,
    val startDownload: (List<Song>, DownloadTarget?) -> Unit,
    val downloadFromCache: (List<Song>) -> Unit,
    val removeFromCache: (List<Song>) -> Unit,
    val downloadSong: (Song) -> Unit,
    val performQueueBulkAction: suspend (List<Song>, QueueBulkAction) -> Boolean,
    val listPadding: PaddingValues,
    val detailPalette: com.lilybloom.music.ui.theme.ArtworkPalette,
    val replayYear: com.lilybloom.music.ui.replay.year.ReplayYear?,
    val replay: com.lilybloom.music.ui.replay.ReplayState,
    val setReplayPeriod: (ReplayPeriod) -> Unit,
    val replayYearBadge: com.lilybloom.music.ui.screens.ReplayYearBadge?,
    val replayCards: List<com.lilybloom.music.ui.replay.ReplayHeroCard>,
    private val linksState: androidx.compose.runtime.MutableState<Song?>,
    val auroraSongColors: List<Color>,
    val playerSong: Song?,
    private val showGlassStageState: androidx.compose.runtime.MutableState<Boolean>,
    private val glassStageDirectState: androidx.compose.runtime.MutableState<Boolean>,
    private val appearanceSubPageBackState: androidx.compose.runtime.MutableState<Pair<Any, () -> Boolean>?>,
    val canGoBack: Boolean,
    val goBack: () -> Unit,
) {
    var links: Song? get() = linksState.value; set(value) { linksState.value = value }
    var showGlassStage: Boolean get() = showGlassStageState.value; set(value) { showGlassStageState.value = value }
    var glassStageDirect: Boolean get() = glassStageDirectState.value; set(value) { glassStageDirectState.value = value }
    var appearanceSubPageBack: Pair<Any, () -> Boolean>? get() = appearanceSubPageBackState.value; set(value) { appearanceSubPageBackState.value = value }
}

/**
 * The dialog and menu state, declared in the same order it always was in
 * the app composition. Holding a row anywhere but the player opens the
 * track menu without the player's rows; holding an album or playlist card
 * opens its menu the same way.
 */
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
