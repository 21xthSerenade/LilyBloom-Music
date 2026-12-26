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
import com.lilybloom.music.ui.components.LongPressOrigin
import com.lilybloom.music.ui.components.MenuAnchor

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

internal class HomeFeedState(
    val hideRecentsState: androidx.compose.runtime.State<Boolean>,
    val hideTopPicksState: androidx.compose.runtime.State<Boolean>,
    val hideHomeChipsState: androidx.compose.runtime.State<Boolean>,
    val hideHomeMoodsState: androidx.compose.runtime.State<Boolean>,
    val homeLayoutState: androidx.compose.runtime.State<HomeLayout>,
    val visibleHomeState: UiState<List<HomeShelf>>,
    val homeLoadingMoreState: androidx.compose.runtime.State<Boolean>,
    val homeChipsState: androidx.compose.runtime.State<List<HomeChip>>,
    val selectedHomeChipState: androidx.compose.runtime.State<HomeChip?>,
    val homeChipLoadingMoreState: androidx.compose.runtime.State<Boolean>,
    val visibleHomeChipFeed: UiState<List<HomeShelf>>,
    val homeRecentlyPlayedLoadingState: androidx.compose.runtime.State<Boolean>,
    val topPicksState: androidx.compose.runtime.State<List<TopPick>?>,
    val topPicksLoadingState: androidx.compose.runtime.State<Boolean>,
)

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
