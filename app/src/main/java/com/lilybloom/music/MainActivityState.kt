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

/**
 * The app composition's UI state, handed to the root, page, menu and player
 * hosts as one receiver instead of hundreds of parameters. Playback truth
 * stays with the media controller and player state flow; this holder only
 * reads and writes the composition's own state through the lambdas it is
 * built with each recomposition, so state order and ownership are unchanged.
 */
@OptIn(ExperimentalMaterial3Api::class)
internal class LilyBloomAppState(
    val playbackActions: PlaybackActions,
    private val getDarkTheme: () -> Boolean,
    private val getWindowWidth: () -> Dp,
    private val getWindowHeight: () -> Dp,
    private val getAppBackdrop: () -> LayerBackdrop,
    private val getViewModel: () -> MainViewModel,
    private val getContext: () -> android.content.Context,
    private val getClipboard: () -> androidx.compose.ui.platform.ClipboardManager,
    private val getHazeState: () -> HazeState,
    private val getGlassActive: () -> Boolean,
    private val getReduceDynamicBlur: () -> Boolean,
    private val getProgressiveBlur: () -> Boolean,
    private val getGlassSamplesBackdrop: () -> Boolean,
    private val getVisualPolicy: () -> com.lilybloom.music.ui.components.VisualPerformancePolicy,
    private val getNavBarScroll: () -> com.lilybloom.music.ui.components.floatingtabbar.FloatingTabBarScrollConnection,
    private val getSelectedTab: () -> Int,
    private val setSelectedTab: (Int) -> Unit,
    private val getShowNowPlaying: () -> Boolean,
    private val setShowNowPlaying: (Boolean) -> Unit,
    private val getIdentifySong: () -> androidx.compose.runtime.MutableState<Boolean>,
    private val getAppForeground: () -> Boolean,
    private val getArtworkMotion: () -> Boolean,
    private val getPlayerDock: () -> PlayerDock,
    private val getPlayerSheetMotion: () -> PlayerSheetMotion,
    private val getCoveredByPlayer: () -> Boolean,
    private val getReducePlayerMotion: () -> Boolean,
    private val getActiveDock: () -> PlayerDock?,
    private val getDismissPlayer: () -> () -> Unit,
    private val getWebSession: () -> WebSessionMode?,
    private val setWebSession: (WebSessionMode?) -> Unit,
    private val getReplayLandingPage: () -> ReplayStoryPage,
    private val setReplayLandingPage: (ReplayStoryPage) -> Unit,
    private val getReplayStory: () -> ReplayStoryPage?,
    private val setReplayStory: (ReplayStoryPage?) -> Unit,
    private val getShowReplayShare: () -> Boolean,
    private val setShowReplayShare: (Boolean) -> Unit,
    private val getReplaySharePage: () -> ReplayStoryPage?,
    private val setReplaySharePage: (ReplayStoryPage?) -> Unit,
    private val getYearStoryOpen: () -> Boolean,
    private val setYearStoryOpen: (Boolean) -> Unit,
    private val getShowSpotifyCanvasAuth: () -> Boolean,
    private val setShowSpotifyCanvasAuth: (Boolean) -> Unit,
    private val getEditingSource: () -> SourceConfig?,
    private val setEditingSource: (SourceConfig?) -> Unit,
    private val getEditingSourceProxy: () -> SourceConfig?,
    private val setEditingSourceProxy: (SourceConfig?) -> Unit,
    private val getShowProxyEditor: () -> Boolean,
    private val setShowProxyEditor: (Boolean) -> Unit,
    private val getChoosingSourceQuality: () -> SourceConfig?,
    private val setChoosingSourceQuality: (SourceConfig?) -> Unit,
    private val getConfirmJioSaavn: () -> Boolean,
    private val setConfirmJioSaavn: (Boolean) -> Unit,
    private val getConfirmBitPerfect: () -> BitPerfectMode?,
    private val setConfirmBitPerfect: (BitPerfectMode?) -> Unit,
    private val getConfirmFixedVolume: () -> Boolean,
    private val setConfirmFixedVolume: (Boolean) -> Unit,
    private val getDriveAlerts: () -> DriveBackupAlerts,
    private val getBlockedAddonSong: () -> com.lilybloom.music.data.model.Song?,
    private val setBlockedAddonSong: (com.lilybloom.music.data.model.Song?) -> Unit,
    private val getAddonLeftOutOfDownload: () -> Pair<String, SourceRegistry.DownloadExclusion>?,
    private val setAddonLeftOutOfDownload: (Pair<String, SourceRegistry.DownloadExclusion>?) -> Unit,
    private val getEditingPartyServer: () -> Boolean,
    private val setEditingPartyServer: (Boolean) -> Unit,
    private val getEditingSignatureApi: () -> Boolean,
    private val setEditingSignatureApi: (Boolean) -> Unit,
    private val getLibrarySortMenuOpen: () -> Boolean,
    private val setLibrarySortMenuOpen: (Boolean) -> Unit,
    private val getShowLyricsSources: () -> Boolean,
    private val setShowLyricsSources: (Boolean) -> Unit,
    private val getShowHomeLayoutEditor: () -> Boolean,
    private val setShowHomeLayoutEditor: (Boolean) -> Unit,
    private val getShowAppLanguage: () -> Boolean,
    private val setShowAppLanguage: (Boolean) -> Unit,
    private val getShowTranslationLanguage: () -> Boolean,
    private val setShowTranslationLanguage: (Boolean) -> Unit,
    private val getShowAccountSelector: () -> Boolean,
    private val setShowAccountSelector: (Boolean) -> Unit,
    private val getShowListenBrainzLogin: () -> Boolean,
    private val setShowListenBrainzLogin: (Boolean) -> Unit,
    private val getShowLastfmLogin: () -> Boolean,
    private val setShowLastfmLogin: (Boolean) -> Unit,
    private val getShowResonanceLogin: () -> Boolean,
    private val setShowResonanceLogin: (Boolean) -> Unit,
    private val getShowWebDavEditor: () -> Boolean,
    private val setShowWebDavEditor: (Boolean) -> Unit,
    private val getShowSmbEditor: () -> Boolean,
    private val setShowSmbEditor: (Boolean) -> Unit,
    private val getShowDiscordLogin: () -> Boolean,
    private val setShowDiscordLogin: (Boolean) -> Unit,
    private val getShowSpotifyLogin: () -> Boolean,
    private val setShowSpotifyLogin: (Boolean) -> Unit,
    private val getDiscordDialog: () -> DiscordDialog?,
    private val setDiscordDialog: (DiscordDialog?) -> Unit,
    private val getSongActions: () -> Song?,
    private val setSongActions: (Song?) -> Unit,
    private val getShowLyricsOffset: () -> Boolean,
    private val setShowLyricsOffset: (Boolean) -> Unit,
    private val getMenuFromPlayer: () -> Boolean,
    private val setMenuFromPlayer: (Boolean) -> Unit,
    private val getMenuFromQueue: () -> Boolean,
    private val setMenuFromQueue: (Boolean) -> Unit,
    private val getMenuFromHistory: () -> Boolean,
    private val setMenuFromHistory: (Boolean) -> Unit,
    private val getSongMenuOrigin: () -> HeldItem?,
    private val setSongMenuOrigin: (HeldItem?) -> Unit,
    private val getSongMenuAnchor: () -> Rect?,
    private val setSongMenuAnchor: (Rect?) -> Unit,
    private val getPlayerBackdrop: () -> com.lilybloom.music.ui.components.backdrop.backdrops.SnapshotBackdrop,
    private val getLivePlayerBackdrop: () -> LayerBackdrop,
    private val getPlayerLiveCanvas: () -> Boolean,
    private val setPlayerLiveCanvas: (Boolean) -> Unit,
    private val getPageBackdrop: () -> com.lilybloom.music.ui.components.backdrop.backdrops.SnapshotBackdrop,
    private val getOpenSongMenu: () -> (Song) -> Unit,
    private val getLinksLoading: () -> Boolean,
    private val setLinksLoading: (Boolean) -> Unit,
    private val getPlaylistTarget: () -> Song?,
    private val setPlaylistTarget: (Song?) -> Unit,
    private val getArtistPickerTarget: () -> Song?,
    private val setArtistPickerTarget: (Song?) -> Unit,
    private val getAlbumPlaylistTarget: () -> BrowseTarget?,
    private val setAlbumPlaylistTarget: (BrowseTarget?) -> Unit,
    private val getQueuePlaylistSongs: () -> List<Song>?,
    private val setQueuePlaylistSongs: (List<Song>?) -> Unit,
    private val getQueuePlaylistCompletion: () -> CompletableDeferred<Boolean>?,
    private val setQueuePlaylistCompletion: (CompletableDeferred<Boolean>?) -> Unit,
    private val getCreatingPlaylist: () -> Boolean,
    private val setCreatingPlaylist: (Boolean) -> Unit,
    private val getOfflinePlaylistTarget: () -> Song?,
    private val setOfflinePlaylistTarget: (Song?) -> Unit,
    private val getCreatingOfflinePlaylist: () -> Boolean,
    private val setCreatingOfflinePlaylist: (Boolean) -> Unit,
    private val getShowSpotifyImportDialog: () -> Boolean,
    private val setShowSpotifyImportDialog: (Boolean) -> Unit,
    private val getBrowseActions: () -> BrowseTarget?,
    private val setBrowseActions: (BrowseTarget?) -> Unit,
    private val getBrowseMenuOrigin: () -> HeldItem?,
    private val setBrowseMenuOrigin: (HeldItem?) -> Unit,
    private val getBrowseMenuAnchor: () -> Rect?,
    private val setBrowseMenuAnchor: (Rect?) -> Unit,
    private val getBrowseRenameInSheet: () -> Boolean,
    private val setBrowseRenameInSheet: (Boolean) -> Unit,
    private val getCoverTarget: () -> PlaylistCoverTarget?,
    private val setCoverTarget: (PlaylistCoverTarget?) -> Unit,
    private val getLibraryCardMenu: () -> ShelfItem?,
    private val setLibraryCardMenu: (ShelfItem?) -> Unit,
    private val getReorderTarget: () -> UserPlaylist?,
    private val setReorderTarget: (UserPlaylist?) -> Unit,
    private val getReorderEntries: () -> UiState<List<Song>>,
    private val setReorderEntries: (UiState<List<Song>>) -> Unit,
    private val getReorderSaving: () -> Boolean,
    private val setReorderSaving: (Boolean) -> Unit,
    private val getOpenBrowseMenu: () -> (BrowseTarget) -> Unit,
    private val getPartyState: () -> ListenTogether.State,
    private val getAutoplayEnabled: () -> Boolean,
    private val getPartyServerStatus: () -> ServerConnectionState,
    private val getListenBrainzToken: () -> String,
    private val getSearchFocusRequested: () -> Boolean,
    private val setSearchFocusRequested: (Boolean) -> Unit,
    private val getSearchFieldFocus: () -> FocusRequester,
    private val getActiveRadioSeed: () -> Pair<String, String>?,
    private val setActiveRadioSeed: (Pair<String, String>?) -> Unit,
    private val getOnboardingComplete: () -> Boolean,
    private val getOnboardingShown: () -> MutableTransitionState<Boolean>,
    private val getNavigator: () -> AppNavigator,
    private val getDetailStack: () -> List<DetailPage>,
    private val getVisibleEntry: () -> com.lilybloom.music.ui.navigation.RouteEntry?,
    private val getDetailActiveShelf: () -> HomeShelf?,
    private val getRoute: () -> AppRoute?,
    private val getDetail: () -> DetailPage?,
    private val getHideRecents: () -> Boolean,
    private val getHideTopPicks: () -> Boolean,
    private val getHideHomeChips: () -> Boolean,
    private val getHideHomeMoods: () -> Boolean,
    private val getHomeLayout: () -> HomeLayout,
    private val getVisibleHomeState: () -> UiState<List<HomeShelf>>,
    private val getHomeLoadingMore: () -> Boolean,
    private val getHomeChips: () -> List<HomeChip>,
    private val getSelectedHomeChip: () -> HomeChip?,
    private val getHomeChipLoadingMore: () -> Boolean,
    private val getVisibleHomeChipFeed: () -> UiState<List<HomeShelf>>,
    private val getHomeRecentlyPlayedLoading: () -> Boolean,
    private val getTopPicks: () -> List<TopPick>?,
    private val getTopPicksLoading: () -> Boolean,
    private val getShowUpdateDialog: () -> Boolean,
    private val setShowUpdateDialog: (Boolean) -> Unit,
    private val getUpdateNotice: () -> AppUpdateChecker.UpdateInfo?,
    private val getQuery: () -> String,
    private val getResults: () -> UiState<List<SearchResult>>?,
    private val getExploreState: () -> UiState<List<MoodGenreSection>>,
    private val getMixesState: () -> UiState<List<KeyedMix>>,
    private val getSelectedMoodGenre: () -> MoodGenre?,
    private val getMoodGenreShelves: () -> UiState<List<HomeShelf>>,
    private val getLibraryState: () -> UiState<LibraryPage>,
    private val getFilter: () -> SearchFilter,
    private val getSearchSource: () -> SearchSource,
    private val getLibraryResults: () -> UiState<List<Song>>?,
    private val getAddonResults: () -> UiState<List<Song>>?,
    private val getAddonCeiling: () -> com.lilybloom.music.data.settings.AudioQuality,
    private val getSignedIn: () -> Boolean,
    private val getActiveJamInviteCode: () -> String?,
    private val setActiveJamInviteCode: (String?) -> Unit,
    private val getActiveJamInviteServer: () -> String?,
    private val setActiveJamInviteServer: (String?) -> Unit,
    private val getAccount: () -> Account?,
    private val getSelectedChannelName: () -> String?,
    private val getGoogleAccounts: () -> List<GoogleAccountSession>,
    private val getActiveAccountId: () -> String?,
    private val getActiveProfileId: () -> String?,
    private val getHistoryState: () -> UiState<List<Song>>,
    private val getSearchHistory: () -> List<SearchHistoryEntity>,
    private val getSearchSuggestions: () -> List<String>,
    private val getSearchLoadingMore: () -> Boolean,
    private val getSearchScrollReset: () -> Int,
    private val getReleaseLibrary: () -> Map<String, LibraryState>,
    private val getIsLocalDetail: () -> Boolean,
    private val getIsReleaseDetail: () -> Boolean,
    private val getSongSort: () -> SongSort,
    private val getSongSortMenuOpen: () -> Boolean,
    private val setSongSortMenuOpen: (Boolean) -> Unit,
    private val getFolderSortOf: () -> (String) -> LocalMusicSort,
    private val getFolderViewTypeOf: () -> (String) -> LibraryViewType,
    private val getFolderMenuOpen: () -> Boolean,
    private val setFolderMenuOpen: (Boolean) -> Unit,
    private val getDetailSearching: () -> Boolean,
    private val setDetailSearching: (Boolean) -> Unit,
    private val getOfflinePlaylists: () -> List<com.lilybloom.music.data.OfflinePlaylist>,
    private val getOfflinePlaylistGroups: () -> List<LocalGroup>,
    private val getLikeStatusOf: () -> (Song) -> LikeStatus,
    private val getToggleLikeOf: () -> (Song) -> Unit,
    private val getPinnedToOriginal: () -> Set<String>,
    private val getQualityUpgradesInFlight: () -> Set<String>,
    private val getPlaylists: () -> List<UserPlaylist>,
    private val getPlaylistsLoading: () -> Boolean,
    private val getWebdavUrl: () -> String,
    private val getLibrarySort: () -> LibrarySort,
    private val getSavedCollections: () -> Map<String, SavedCollection>,
    private val getDownloadedReleases: () -> List<SavedCollection>,
    private val getLocalPlaylists: () -> List<com.lilybloom.music.data.spotify.LocalPlaylist>,
    private val getLocalPlaylistItems: () -> List<ShelfItem>,
    private val getDownloadIdFor: () -> (String?) -> String?,
    private val getController: () -> MediaController?,
    private val getPlayer: () -> PlayerState,
    private val getStudioFullScreen: () -> Boolean,
    private val getRoomFullScreen: () -> Boolean,
    private val getQueueUndo: () -> com.lilybloom.music.playback.QueueUndoNotice?,
    private val getPlayPauseBusy: () -> Boolean,
    private val getControlsLocked: () -> Boolean,
    private val getQueueNotice: () -> QueueActionNotice?,
    private val setQueueNotice: (QueueActionNotice?) -> Unit,
    private val getQueueUndoNotice: () -> QueueActionNotice?,
    private val setQueueUndoNotice: (QueueActionNotice?) -> Unit,
    private val getShowQueueNotice: () -> (String) -> Unit,
    private val getShowHostOnlyNotice: () -> () -> Unit,
    private val getRefusedByHost: () -> () -> Boolean,
    private val getTogglePlayPause: () -> () -> Unit,
    private val getShuffleEnabled: () -> Boolean,
    private val getVersionContext: () -> android.content.Context,
    private val getMissingVersions: () -> androidx.compose.runtime.snapshots.SnapshotStateList<String>,
    private val getConvertedFromVideo: () -> Song?,
    private val setConvertedFromVideo: (Song?) -> Unit,
    private val getConvertedAudioId: () -> String?,
    private val setConvertedAudioId: (String?) -> Unit,
    private val getSwitchingAudioVersion: () -> Boolean,
    private val setSwitchingAudioVersion: (Boolean) -> Unit,
    private val getKeepVideoId: () -> String?,
    private val setKeepVideoId: (String?) -> Unit,
    private val getConvertedFromAudio: () -> Song?,
    private val setConvertedFromAudio: (Song?) -> Unit,
    private val getConvertedVideoId: () -> String?,
    private val setConvertedVideoId: (String?) -> Unit,
    private val getOptimisticVersionSong: () -> Song?,
    private val setOptimisticVersionSong: (Song?) -> Unit,
    private val getPendingVersionSourceId: () -> String?,
    private val setPendingVersionSourceId: (String?) -> Unit,
    private val getPendingVersionTargetId: () -> String?,
    private val setPendingVersionTargetId: (String?) -> Unit,
    private val getPendingVersionIsVideo: () -> Boolean?,
    private val setPendingVersionIsVideo: (Boolean?) -> Unit,
    private val getVersionChecking: () -> Boolean,
    private val setVersionChecking: (Boolean) -> Unit,
    private val getVersionOrigin: () -> PlayerSurface?,
    private val setVersionOrigin: (PlayerSurface?) -> Unit,
    private val getPortraitLyricsState: () -> LyricsTranslationStateHolder,
    private val getGlassStageUiState: () -> GlassStageUiState,
    private val getLyrics: () -> List<com.lilybloom.music.data.lyrics.LyricLine>?,
    private val getLyricsSource: () -> LyricsSource?,
    private val getLyricsChecked: () -> Boolean,
    private val getLyricsProviderStates: () -> Map<LyricsSource, com.lilybloom.music.ui.LyricsProviderState>,
    private val getLyricsIdentity: () -> String?,
    private val getHomeListState: () -> LazyListState,
    private val getExploreListState: () -> LazyListState,
    private val getMoodGenreListState: () -> LazyListState,
    private val getLibraryListState: () -> LazyListState,
    private val getHistoryListState: () -> LazyListState,
    private val getLibraryShowAllGridState: () -> LazyGridState,
    private val getMoodsGridState: () -> LazyGridState,
    private val getSearchListState: () -> LazyListState,
    private val getMixesListState: () -> LazyListState,
    private val getCurrentListState: () -> LazyListState,
    private val getHomePull: () -> PullToRefreshState,
    private val getExplorePull: () -> PullToRefreshState,
    private val getLibraryPull: () -> PullToRefreshState,
    private val getMixesPull: () -> PullToRefreshState,
    private val getRefreshing: () -> Set<MainViewModel.Feed>,
    private val getCurrentFeed: () -> MainViewModel.Feed?,
    private val getCurrentPull: () -> PullToRefreshState?,
    private val getScrolled: () -> Boolean,
    private val getReplayListState: () -> LazyListState,
    private val getReplayScrolled: () -> Boolean,
    private val getDetailListStates: () -> MutableMap<String, LazyListState>,
    private val getLocalFolderStates: () -> MutableMap<String, LocalFolderState>,
    private val getPageStates: () -> androidx.compose.runtime.saveable.SaveableStateHolder,
    private val getPageKeysSeen: () -> MutableSet<String>,
    private val getDetailScrolled: () -> Boolean,
    private val getRadioLabel: () -> String,
    private val getSearchLabel: () -> String,
    private val getHistoryLabel: () -> String,
    private val getReplayLabel: () -> String,
    private val getQueueLabel: () -> String,
    private val getTabs: () -> List<BottomTab>,
    private val getScope: () -> CoroutineScope,
    private val getUploadToWebDav: () -> (List<Song>) -> Unit,
    private val getOpenByName: () -> (String?, String, String?, BrowseType, String?) -> Unit,
    private val getOnBrowseLongPress: () -> (ShelfItem) -> Unit,
    private val getShelfSong: () -> (ShelfItem) -> Song?,
    private val getOnShelfLongPress: () -> (ShelfItem) -> Unit,
    private val getWithBrowseSongs: () -> (BrowseTarget, (List<Song>) -> Unit) -> Unit,
    private val getOnSearchSourceChange: () -> (SearchSource) -> Unit,
    private val getOpenLyricVideoStudio: () -> (Song, Long, Long) -> Unit,
    private val getOnLibraryItemClick: () -> (ShelfItem) -> Unit,
    private val getStartDownload: () -> (List<Song>, DownloadTarget?) -> Unit,
    private val getDownloadFromCache: () -> (List<Song>) -> Unit,
    private val getRemoveFromCache: () -> (List<Song>) -> Unit,
    private val getDownloadSong: () -> (Song) -> Unit,
    private val getPerformQueueBulkAction: () -> suspend (List<Song>, QueueBulkAction) -> Boolean,
    private val getListPadding: () -> PaddingValues,
    private val getDetailPalette: () -> com.lilybloom.music.ui.theme.ArtworkPalette,
    private val getReplayYear: () -> com.lilybloom.music.ui.replay.year.ReplayYear?,
    private val getReplay: () -> com.lilybloom.music.ui.replay.ReplayState,
    private val getSetReplayPeriod: () -> (ReplayPeriod) -> Unit,
    private val getReplayYearBadge: () -> com.lilybloom.music.ui.screens.ReplayYearBadge?,
    private val getReplayCards: () -> List<com.lilybloom.music.ui.replay.ReplayHeroCard>,
    private val getLinks: () -> Song?,
    private val setLinks: (Song?) -> Unit,
    private val getAuroraSongColors: () -> List<Color>,
    private val getPlayerSong: () -> Song?,
    private val getShowGlassStage: () -> Boolean,
    private val setShowGlassStage: (Boolean) -> Unit,
    private val getGlassStageDirect: () -> Boolean,
    private val setGlassStageDirect: (Boolean) -> Unit,
    private val getAppearanceSubPageBack: () -> Pair<Any, () -> Boolean>?,
    private val setAppearanceSubPageBack: (Pair<Any, () -> Boolean>?) -> Unit,
    private val getCanGoBack: () -> Boolean,
    private val getGoBack: () -> () -> Unit,
) {
    val darkTheme: Boolean get() = getDarkTheme()
    val windowWidth: Dp get() = getWindowWidth()
    val windowHeight: Dp get() = getWindowHeight()
    val appBackdrop: LayerBackdrop get() = getAppBackdrop()
    val viewModel: MainViewModel get() = getViewModel()
    val context: android.content.Context get() = getContext()
    val clipboard: androidx.compose.ui.platform.ClipboardManager get() = getClipboard()
    val hazeState: HazeState get() = getHazeState()
    val glassActive: Boolean get() = getGlassActive()
    val reduceDynamicBlur: Boolean get() = getReduceDynamicBlur()
    val progressiveBlur: Boolean get() = getProgressiveBlur()
    val glassSamplesBackdrop: Boolean get() = getGlassSamplesBackdrop()
    val visualPolicy: com.lilybloom.music.ui.components.VisualPerformancePolicy get() = getVisualPolicy()
    val navBarScroll: com.lilybloom.music.ui.components.floatingtabbar.FloatingTabBarScrollConnection get() = getNavBarScroll()
    var selectedTab: Int get() = getSelectedTab(); set(value) = setSelectedTab(value)
    var showNowPlaying: Boolean get() = getShowNowPlaying(); set(value) = setShowNowPlaying(value)
    val identifySong: androidx.compose.runtime.MutableState<Boolean> get() = getIdentifySong()
    val appForeground: Boolean get() = getAppForeground()
    val artworkMotion: Boolean get() = getArtworkMotion()
    val playerDock: PlayerDock get() = getPlayerDock()
    val playerSheetMotion: PlayerSheetMotion get() = getPlayerSheetMotion()
    val coveredByPlayer: Boolean get() = getCoveredByPlayer()
    val reducePlayerMotion: Boolean get() = getReducePlayerMotion()
    val activeDock: PlayerDock? get() = getActiveDock()
    val dismissPlayer: () -> Unit get() = getDismissPlayer()
    var webSession: WebSessionMode? get() = getWebSession(); set(value) = setWebSession(value)
    var replayLandingPage: ReplayStoryPage get() = getReplayLandingPage(); set(value) = setReplayLandingPage(value)
    var replayStory: ReplayStoryPage? get() = getReplayStory(); set(value) = setReplayStory(value)
    var showReplayShare: Boolean get() = getShowReplayShare(); set(value) = setShowReplayShare(value)
    var replaySharePage: ReplayStoryPage? get() = getReplaySharePage(); set(value) = setReplaySharePage(value)
    var yearStoryOpen: Boolean get() = getYearStoryOpen(); set(value) = setYearStoryOpen(value)
    var showSpotifyCanvasAuth: Boolean get() = getShowSpotifyCanvasAuth(); set(value) = setShowSpotifyCanvasAuth(value)
    var editingSource: SourceConfig? get() = getEditingSource(); set(value) = setEditingSource(value)
    var editingSourceProxy: SourceConfig? get() = getEditingSourceProxy(); set(value) = setEditingSourceProxy(value)
    var showProxyEditor: Boolean get() = getShowProxyEditor(); set(value) = setShowProxyEditor(value)
    var choosingSourceQuality: SourceConfig? get() = getChoosingSourceQuality(); set(value) = setChoosingSourceQuality(value)
    var confirmJioSaavn: Boolean get() = getConfirmJioSaavn(); set(value) = setConfirmJioSaavn(value)
    var confirmBitPerfect: BitPerfectMode? get() = getConfirmBitPerfect(); set(value) = setConfirmBitPerfect(value)
    var confirmFixedVolume: Boolean get() = getConfirmFixedVolume(); set(value) = setConfirmFixedVolume(value)
    val driveAlerts: DriveBackupAlerts get() = getDriveAlerts()
    var blockedAddonSong: com.lilybloom.music.data.model.Song? get() = getBlockedAddonSong(); set(value) = setBlockedAddonSong(value)
    var addonLeftOutOfDownload: Pair<String, SourceRegistry.DownloadExclusion>? get() = getAddonLeftOutOfDownload(); set(value) = setAddonLeftOutOfDownload(value)
    var editingPartyServer: Boolean get() = getEditingPartyServer(); set(value) = setEditingPartyServer(value)
    var editingSignatureApi: Boolean get() = getEditingSignatureApi(); set(value) = setEditingSignatureApi(value)
    var librarySortMenuOpen: Boolean get() = getLibrarySortMenuOpen(); set(value) = setLibrarySortMenuOpen(value)
    var showLyricsSources: Boolean get() = getShowLyricsSources(); set(value) = setShowLyricsSources(value)
    var showHomeLayoutEditor: Boolean get() = getShowHomeLayoutEditor(); set(value) = setShowHomeLayoutEditor(value)
    var showAppLanguage: Boolean get() = getShowAppLanguage(); set(value) = setShowAppLanguage(value)
    var showTranslationLanguage: Boolean get() = getShowTranslationLanguage(); set(value) = setShowTranslationLanguage(value)
    var showAccountSelector: Boolean get() = getShowAccountSelector(); set(value) = setShowAccountSelector(value)
    var showListenBrainzLogin: Boolean get() = getShowListenBrainzLogin(); set(value) = setShowListenBrainzLogin(value)
    var showLastfmLogin: Boolean get() = getShowLastfmLogin(); set(value) = setShowLastfmLogin(value)
    var showResonanceLogin: Boolean get() = getShowResonanceLogin(); set(value) = setShowResonanceLogin(value)
    var showWebDavEditor: Boolean get() = getShowWebDavEditor(); set(value) = setShowWebDavEditor(value)
    var showSmbEditor: Boolean get() = getShowSmbEditor(); set(value) = setShowSmbEditor(value)
    var showDiscordLogin: Boolean get() = getShowDiscordLogin(); set(value) = setShowDiscordLogin(value)
    var showSpotifyLogin: Boolean get() = getShowSpotifyLogin(); set(value) = setShowSpotifyLogin(value)
    var discordDialog: DiscordDialog? get() = getDiscordDialog(); set(value) = setDiscordDialog(value)
    var songActions: Song? get() = getSongActions(); set(value) = setSongActions(value)
    var showLyricsOffset: Boolean get() = getShowLyricsOffset(); set(value) = setShowLyricsOffset(value)
    var menuFromPlayer: Boolean get() = getMenuFromPlayer(); set(value) = setMenuFromPlayer(value)
    var menuFromQueue: Boolean get() = getMenuFromQueue(); set(value) = setMenuFromQueue(value)
    var menuFromHistory: Boolean get() = getMenuFromHistory(); set(value) = setMenuFromHistory(value)
    var songMenuOrigin: HeldItem? get() = getSongMenuOrigin(); set(value) = setSongMenuOrigin(value)
    var songMenuAnchor: Rect? get() = getSongMenuAnchor(); set(value) = setSongMenuAnchor(value)
    val playerBackdrop: com.lilybloom.music.ui.components.backdrop.backdrops.SnapshotBackdrop get() = getPlayerBackdrop()
    val livePlayerBackdrop: LayerBackdrop get() = getLivePlayerBackdrop()
    var playerLiveCanvas: Boolean get() = getPlayerLiveCanvas(); set(value) = setPlayerLiveCanvas(value)
    val pageBackdrop: com.lilybloom.music.ui.components.backdrop.backdrops.SnapshotBackdrop get() = getPageBackdrop()
    val openSongMenu: (Song) -> Unit get() = getOpenSongMenu()
    var linksLoading: Boolean get() = getLinksLoading(); set(value) = setLinksLoading(value)
    var playlistTarget: Song? get() = getPlaylistTarget(); set(value) = setPlaylistTarget(value)
    var artistPickerTarget: Song? get() = getArtistPickerTarget(); set(value) = setArtistPickerTarget(value)
    var albumPlaylistTarget: BrowseTarget? get() = getAlbumPlaylistTarget(); set(value) = setAlbumPlaylistTarget(value)
    var queuePlaylistSongs: List<Song>? get() = getQueuePlaylistSongs(); set(value) = setQueuePlaylistSongs(value)
    var queuePlaylistCompletion: CompletableDeferred<Boolean>? get() = getQueuePlaylistCompletion(); set(value) = setQueuePlaylistCompletion(value)
    var creatingPlaylist: Boolean get() = getCreatingPlaylist(); set(value) = setCreatingPlaylist(value)
    var offlinePlaylistTarget: Song? get() = getOfflinePlaylistTarget(); set(value) = setOfflinePlaylistTarget(value)
    var creatingOfflinePlaylist: Boolean get() = getCreatingOfflinePlaylist(); set(value) = setCreatingOfflinePlaylist(value)
    var showSpotifyImportDialog: Boolean get() = getShowSpotifyImportDialog(); set(value) = setShowSpotifyImportDialog(value)
    var browseActions: BrowseTarget? get() = getBrowseActions(); set(value) = setBrowseActions(value)
    var browseMenuOrigin: HeldItem? get() = getBrowseMenuOrigin(); set(value) = setBrowseMenuOrigin(value)
    var browseMenuAnchor: Rect? get() = getBrowseMenuAnchor(); set(value) = setBrowseMenuAnchor(value)
    var browseRenameInSheet: Boolean get() = getBrowseRenameInSheet(); set(value) = setBrowseRenameInSheet(value)
    var coverTarget: PlaylistCoverTarget? get() = getCoverTarget(); set(value) = setCoverTarget(value)
    var libraryCardMenu: ShelfItem? get() = getLibraryCardMenu(); set(value) = setLibraryCardMenu(value)
    var reorderTarget: UserPlaylist? get() = getReorderTarget(); set(value) = setReorderTarget(value)
    var reorderEntries: UiState<List<Song>> get() = getReorderEntries(); set(value) = setReorderEntries(value)
    var reorderSaving: Boolean get() = getReorderSaving(); set(value) = setReorderSaving(value)
    val openBrowseMenu: (BrowseTarget) -> Unit get() = getOpenBrowseMenu()
    val partyState: ListenTogether.State get() = getPartyState()
    val autoplayEnabled: Boolean get() = getAutoplayEnabled()
    val partyServerStatus: ServerConnectionState get() = getPartyServerStatus()
    val listenBrainzToken: String get() = getListenBrainzToken()
    var searchFocusRequested: Boolean get() = getSearchFocusRequested(); set(value) = setSearchFocusRequested(value)
    val searchFieldFocus: FocusRequester get() = getSearchFieldFocus()
    var activeRadioSeed: Pair<String, String>? get() = getActiveRadioSeed(); set(value) = setActiveRadioSeed(value)
    val onboardingComplete: Boolean get() = getOnboardingComplete()
    val onboardingShown: MutableTransitionState<Boolean> get() = getOnboardingShown()
    val navigator: AppNavigator get() = getNavigator()
    val detailStack: List<DetailPage> get() = getDetailStack()
    val visibleEntry: com.lilybloom.music.ui.navigation.RouteEntry? get() = getVisibleEntry()
    val detailActiveShelf: HomeShelf? get() = getDetailActiveShelf()
    val route: AppRoute? get() = getRoute()
    val detail: DetailPage? get() = getDetail()
    val hideRecents: Boolean get() = getHideRecents()
    val hideTopPicks: Boolean get() = getHideTopPicks()
    val hideHomeChips: Boolean get() = getHideHomeChips()
    val hideHomeMoods: Boolean get() = getHideHomeMoods()
    val homeLayout: HomeLayout get() = getHomeLayout()
    val visibleHomeState: UiState<List<HomeShelf>> get() = getVisibleHomeState()
    val homeLoadingMore: Boolean get() = getHomeLoadingMore()
    val homeChips: List<HomeChip> get() = getHomeChips()
    val selectedHomeChip: HomeChip? get() = getSelectedHomeChip()
    val homeChipLoadingMore: Boolean get() = getHomeChipLoadingMore()
    val visibleHomeChipFeed: UiState<List<HomeShelf>> get() = getVisibleHomeChipFeed()
    val homeRecentlyPlayedLoading: Boolean get() = getHomeRecentlyPlayedLoading()
    val topPicks: List<TopPick>? get() = getTopPicks()
    val topPicksLoading: Boolean get() = getTopPicksLoading()
    var showUpdateDialog: Boolean get() = getShowUpdateDialog(); set(value) = setShowUpdateDialog(value)
    val updateNotice: AppUpdateChecker.UpdateInfo? get() = getUpdateNotice()
    val query: String get() = getQuery()
    val results: UiState<List<SearchResult>>? get() = getResults()
    val exploreState: UiState<List<MoodGenreSection>> get() = getExploreState()
    val mixesState: UiState<List<KeyedMix>> get() = getMixesState()
    val selectedMoodGenre: MoodGenre? get() = getSelectedMoodGenre()
    val moodGenreShelves: UiState<List<HomeShelf>> get() = getMoodGenreShelves()
    val libraryState: UiState<LibraryPage> get() = getLibraryState()
    val filter: SearchFilter get() = getFilter()
    val searchSource: SearchSource get() = getSearchSource()
    val libraryResults: UiState<List<Song>>? get() = getLibraryResults()
    val addonResults: UiState<List<Song>>? get() = getAddonResults()
    val addonCeiling: com.lilybloom.music.data.settings.AudioQuality get() = getAddonCeiling()
    val signedIn: Boolean get() = getSignedIn()
    var activeJamInviteCode: String? get() = getActiveJamInviteCode(); set(value) = setActiveJamInviteCode(value)
    var activeJamInviteServer: String? get() = getActiveJamInviteServer(); set(value) = setActiveJamInviteServer(value)
    val account: Account? get() = getAccount()
    val selectedChannelName: String? get() = getSelectedChannelName()
    val googleAccounts: List<GoogleAccountSession> get() = getGoogleAccounts()
    val activeAccountId: String? get() = getActiveAccountId()
    val activeProfileId: String? get() = getActiveProfileId()
    val historyState: UiState<List<Song>> get() = getHistoryState()
    val searchHistory: List<SearchHistoryEntity> get() = getSearchHistory()
    val searchSuggestions: List<String> get() = getSearchSuggestions()
    val searchLoadingMore: Boolean get() = getSearchLoadingMore()
    val searchScrollReset: Int get() = getSearchScrollReset()
    val releaseLibrary: Map<String, LibraryState> get() = getReleaseLibrary()
    val isLocalDetail: Boolean get() = getIsLocalDetail()
    val isReleaseDetail: Boolean get() = getIsReleaseDetail()
    val songSort: SongSort get() = getSongSort()
    var songSortMenuOpen: Boolean get() = getSongSortMenuOpen(); set(value) = setSongSortMenuOpen(value)
    val folderSortOf: (String) -> LocalMusicSort get() = getFolderSortOf()
    val folderViewTypeOf: (String) -> LibraryViewType get() = getFolderViewTypeOf()
    var folderMenuOpen: Boolean get() = getFolderMenuOpen(); set(value) = setFolderMenuOpen(value)
    var detailSearching: Boolean get() = getDetailSearching(); set(value) = setDetailSearching(value)
    val offlinePlaylists: List<com.lilybloom.music.data.OfflinePlaylist> get() = getOfflinePlaylists()
    val offlinePlaylistGroups: List<LocalGroup> get() = getOfflinePlaylistGroups()
    val likeStatusOf: (Song) -> LikeStatus get() = getLikeStatusOf()
    val toggleLikeOf: (Song) -> Unit get() = getToggleLikeOf()
    val pinnedToOriginal: Set<String> get() = getPinnedToOriginal()
    val qualityUpgradesInFlight: Set<String> get() = getQualityUpgradesInFlight()
    val playlists: List<UserPlaylist> get() = getPlaylists()
    val playlistsLoading: Boolean get() = getPlaylistsLoading()
    val webdavUrl: String get() = getWebdavUrl()
    val librarySort: LibrarySort get() = getLibrarySort()
    val savedCollections: Map<String, SavedCollection> get() = getSavedCollections()
    val downloadedReleases: List<SavedCollection> get() = getDownloadedReleases()
    val localPlaylists: List<com.lilybloom.music.data.spotify.LocalPlaylist> get() = getLocalPlaylists()
    val localPlaylistItems: List<ShelfItem> get() = getLocalPlaylistItems()
    val downloadIdFor: (String?) -> String? get() = getDownloadIdFor()
    val controller: MediaController? get() = getController()
    val player: PlayerState get() = getPlayer()
    val studioFullScreen: Boolean get() = getStudioFullScreen()
    val roomFullScreen: Boolean get() = getRoomFullScreen()
    val queueUndo: com.lilybloom.music.playback.QueueUndoNotice? get() = getQueueUndo()
    val playPauseBusy: Boolean get() = getPlayPauseBusy()
    val controlsLocked: Boolean get() = getControlsLocked()
    var queueNotice: QueueActionNotice? get() = getQueueNotice(); set(value) = setQueueNotice(value)
    var queueUndoNotice: QueueActionNotice? get() = getQueueUndoNotice(); set(value) = setQueueUndoNotice(value)
    val showQueueNotice: (String) -> Unit get() = getShowQueueNotice()
    val showHostOnlyNotice: () -> Unit get() = getShowHostOnlyNotice()
    val refusedByHost: () -> Boolean get() = getRefusedByHost()
    val togglePlayPause: () -> Unit get() = getTogglePlayPause()
    val shuffleEnabled: Boolean get() = getShuffleEnabled()
    val versionContext: android.content.Context get() = getVersionContext()
    val missingVersions: androidx.compose.runtime.snapshots.SnapshotStateList<String> get() = getMissingVersions()
    var convertedFromVideo: Song? get() = getConvertedFromVideo(); set(value) = setConvertedFromVideo(value)
    var convertedAudioId: String? get() = getConvertedAudioId(); set(value) = setConvertedAudioId(value)
    var switchingAudioVersion: Boolean get() = getSwitchingAudioVersion(); set(value) = setSwitchingAudioVersion(value)
    var keepVideoId: String? get() = getKeepVideoId(); set(value) = setKeepVideoId(value)
    var convertedFromAudio: Song? get() = getConvertedFromAudio(); set(value) = setConvertedFromAudio(value)
    var convertedVideoId: String? get() = getConvertedVideoId(); set(value) = setConvertedVideoId(value)
    var optimisticVersionSong: Song? get() = getOptimisticVersionSong(); set(value) = setOptimisticVersionSong(value)
    var pendingVersionSourceId: String? get() = getPendingVersionSourceId(); set(value) = setPendingVersionSourceId(value)
    var pendingVersionTargetId: String? get() = getPendingVersionTargetId(); set(value) = setPendingVersionTargetId(value)
    var pendingVersionIsVideo: Boolean? get() = getPendingVersionIsVideo(); set(value) = setPendingVersionIsVideo(value)
    var versionChecking: Boolean get() = getVersionChecking(); set(value) = setVersionChecking(value)
    var versionOrigin: PlayerSurface? get() = getVersionOrigin(); set(value) = setVersionOrigin(value)
    val portraitLyricsState: LyricsTranslationStateHolder get() = getPortraitLyricsState()
    val glassStageUiState: GlassStageUiState get() = getGlassStageUiState()
    val lyrics: List<com.lilybloom.music.data.lyrics.LyricLine>? get() = getLyrics()
    val lyricsSource: LyricsSource? get() = getLyricsSource()
    val lyricsChecked: Boolean get() = getLyricsChecked()
    val lyricsProviderStates: Map<LyricsSource, com.lilybloom.music.ui.LyricsProviderState> get() = getLyricsProviderStates()
    val lyricsIdentity: String? get() = getLyricsIdentity()
    val homeListState: LazyListState get() = getHomeListState()
    val exploreListState: LazyListState get() = getExploreListState()
    val moodGenreListState: LazyListState get() = getMoodGenreListState()
    val libraryListState: LazyListState get() = getLibraryListState()
    val historyListState: LazyListState get() = getHistoryListState()
    val libraryShowAllGridState: LazyGridState get() = getLibraryShowAllGridState()
    val moodsGridState: LazyGridState get() = getMoodsGridState()
    val searchListState: LazyListState get() = getSearchListState()
    val mixesListState: LazyListState get() = getMixesListState()
    val currentListState: LazyListState get() = getCurrentListState()
    val homePull: PullToRefreshState get() = getHomePull()
    val explorePull: PullToRefreshState get() = getExplorePull()
    val libraryPull: PullToRefreshState get() = getLibraryPull()
    val mixesPull: PullToRefreshState get() = getMixesPull()
    val refreshing: Set<MainViewModel.Feed> get() = getRefreshing()
    val currentFeed: MainViewModel.Feed? get() = getCurrentFeed()
    val currentPull: PullToRefreshState? get() = getCurrentPull()
    val scrolled: Boolean get() = getScrolled()
    val replayListState: LazyListState get() = getReplayListState()
    val replayScrolled: Boolean get() = getReplayScrolled()
    val detailListStates: MutableMap<String, LazyListState> get() = getDetailListStates()
    val localFolderStates: MutableMap<String, LocalFolderState> get() = getLocalFolderStates()
    val pageStates: androidx.compose.runtime.saveable.SaveableStateHolder get() = getPageStates()
    val pageKeysSeen: MutableSet<String> get() = getPageKeysSeen()
    val detailScrolled: Boolean get() = getDetailScrolled()
    val radioLabel: String get() = getRadioLabel()
    val searchLabel: String get() = getSearchLabel()
    val historyLabel: String get() = getHistoryLabel()
    val replayLabel: String get() = getReplayLabel()
    val queueLabel: String get() = getQueueLabel()
    val tabs: List<BottomTab> get() = getTabs()
    val scope: CoroutineScope get() = getScope()
    val uploadToWebDav: (List<Song>) -> Unit get() = getUploadToWebDav()
    val openByName: (String?, String, String?, BrowseType, String?) -> Unit get() = getOpenByName()
    val onBrowseLongPress: (ShelfItem) -> Unit get() = getOnBrowseLongPress()
    val shelfSong: (ShelfItem) -> Song? get() = getShelfSong()
    val onShelfLongPress: (ShelfItem) -> Unit get() = getOnShelfLongPress()
    val withBrowseSongs: (BrowseTarget, (List<Song>) -> Unit) -> Unit get() = getWithBrowseSongs()
    val onSearchSourceChange: (SearchSource) -> Unit get() = getOnSearchSourceChange()
    val openLyricVideoStudio: (Song, Long, Long) -> Unit get() = getOpenLyricVideoStudio()
    val onLibraryItemClick: (ShelfItem) -> Unit get() = getOnLibraryItemClick()
    val startDownload: (List<Song>, DownloadTarget?) -> Unit get() = getStartDownload()
    val downloadFromCache: (List<Song>) -> Unit get() = getDownloadFromCache()
    val removeFromCache: (List<Song>) -> Unit get() = getRemoveFromCache()
    val downloadSong: (Song) -> Unit get() = getDownloadSong()
    val performQueueBulkAction: suspend (List<Song>, QueueBulkAction) -> Boolean get() = getPerformQueueBulkAction()
    val listPadding: PaddingValues get() = getListPadding()
    val detailPalette: com.lilybloom.music.ui.theme.ArtworkPalette get() = getDetailPalette()
    val replayYear: com.lilybloom.music.ui.replay.year.ReplayYear? get() = getReplayYear()
    val replay: com.lilybloom.music.ui.replay.ReplayState get() = getReplay()
    val setReplayPeriod: (ReplayPeriod) -> Unit get() = getSetReplayPeriod()
    val replayYearBadge: com.lilybloom.music.ui.screens.ReplayYearBadge? get() = getReplayYearBadge()
    val replayCards: List<com.lilybloom.music.ui.replay.ReplayHeroCard> get() = getReplayCards()
    var links: Song? get() = getLinks(); set(value) = setLinks(value)
    val auroraSongColors: List<Color> get() = getAuroraSongColors()
    val playerSong: Song? get() = getPlayerSong()
    var showGlassStage: Boolean get() = getShowGlassStage(); set(value) = setShowGlassStage(value)
    var glassStageDirect: Boolean get() = getGlassStageDirect(); set(value) = setGlassStageDirect(value)
    var appearanceSubPageBack: Pair<Any, () -> Boolean>? get() = getAppearanceSubPageBack(); set(value) = setAppearanceSubPageBack(value)
    val canGoBack: Boolean get() = getCanGoBack()
    val goBack: () -> Unit get() = getGoBack()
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
