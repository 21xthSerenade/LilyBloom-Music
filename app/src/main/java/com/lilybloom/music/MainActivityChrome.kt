package com.lilybloom.music

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Sort
import com.lilybloom.music.data.listentogether.ServerConnectionState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lilybloom.music.auth.DiscordLoginScreen
import com.lilybloom.music.auth.GoogleAccountSession
import com.lilybloom.music.auth.SpotifyLoginScreen
import com.lilybloom.music.auth.WebSessionMode
import com.lilybloom.music.auth.YtMusicLoginScreen
import com.lilybloom.music.data.AppUpdateChecker
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.model.Account
import com.lilybloom.music.data.model.BrowseType
import com.lilybloom.music.data.model.DetailPage
import com.lilybloom.music.data.model.HomeShelf
import com.lilybloom.music.data.model.MoodGenre
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.UiState
import kotlinx.coroutines.CoroutineScope
import com.lilybloom.music.data.model.durationMillis
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.BitPerfectMode
import com.lilybloom.music.ui.AddonBlockedAlert
import com.lilybloom.music.data.settings.LibrarySort
import com.lilybloom.music.ui.components.AccountProfileSelector
import com.lilybloom.music.ui.components.DacVolumeHud
import com.lilybloom.music.ui.navigation.AppRoute
import com.lilybloom.music.ui.screens.DriveBackupAlerts
import com.lilybloom.music.ui.screens.DriveBackupAlertsHost
import com.lilybloom.music.ui.screens.DiscordDialog
import com.lilybloom.music.ui.screens.DiscordDialogHost
import com.lilybloom.music.ui.screens.PartyServerEditor
import com.lilybloom.music.ui.screens.SignatureApiEditor
import com.lilybloom.music.ui.components.GlobalProxyEditorAlert
import com.lilybloom.music.ui.components.SourceProxyEditorAlert
import com.lilybloom.music.ui.screens.SourceEditorAlert
import com.lilybloom.music.ui.screens.SpotifyCanvasAuthScreen
import com.lilybloom.music.download.Downloads
import com.lilybloom.music.ui.components.BrowseTarget
import com.lilybloom.music.ui.components.ConfirmationAlert
import com.lilybloom.music.ui.components.InfoAlert
import com.lilybloom.music.ui.components.menuAnchor
import com.lilybloom.music.ui.MainViewModel
import com.lilybloom.music.ui.navigation.AppNavigator
import com.lilybloom.music.ui.SearchSource
import com.lilybloom.music.ui.components.BottomFadeScrim
import com.lilybloom.music.ui.components.TopFadeBlur
import com.lilybloom.music.ui.components.BottomTab
import com.lilybloom.music.ui.components.FrostedTopBar
import com.lilybloom.music.data.sources.SourceConfig
import com.lilybloom.music.data.sources.SourceKind
import com.lilybloom.music.data.sources.SourceRegistry
import com.lilybloom.music.ui.components.ChoiceAlert
import com.lilybloom.music.ui.components.ListenBrainzTokenAlert
import com.lilybloom.music.ui.components.ResonanceLoginDialog
import com.lilybloom.music.ui.components.TopBarAccountButton
import com.lilybloom.music.ui.icons.SfIcons
import com.lilybloom.music.ui.components.SearchField
import com.lilybloom.music.sharedui.resources.Res as SharedRes
import com.lilybloom.music.sharedui.resources.search_hint
import com.lilybloom.music.sharedui.resources.search_addons_hint
import com.lilybloom.music.sharedui.resources.search_library_hint
import com.lilybloom.music.ui.components.TopBarDownloadButton
import com.lilybloom.music.ui.components.AppLanguageDialog
import com.lilybloom.music.ui.components.TranslationLanguageDialog
import com.lilybloom.music.ui.components.LyricsSourcesDialog
import com.lilybloom.music.ui.components.ServerEditorHost
import com.lilybloom.music.ui.components.WebDavConflictAlert
import com.lilybloom.music.ui.components.FieldConfig
import com.lilybloom.music.ui.icons.LilyBloomIcons
import androidx.compose.ui.unit.IntOffset
import com.lilybloom.music.ui.screens.sortedForDetail
import com.lilybloom.music.ui.screens.localizedLabel
import com.lilybloom.music.data.settings.LibraryViewType
import com.lilybloom.music.data.settings.LocalMusicSort
import com.lilybloom.music.data.settings.SongSort
import com.lilybloom.music.ui.onboarding.OnboardingScreen
import dev.chrisbanes.haze.HazeState

/** The top scroll-edge fade and the frosted top bar over it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BoxScope.TopChromeHost(
    route: AppRoute?,
    detail: DetailPage?,
    isDetailVisible: Boolean,
    detailListStates: MutableMap<String, LazyListState>,
    homeListState: LazyListState,
    selectedTab: Int,
    reduceDynamicBlur: Boolean,
    glassActive: Boolean,
    progressiveBlur: Boolean,
    chromePageColor: Color,
    hazeState: HazeState,
    detailActiveShelf: HomeShelf?,
    selectedMoodGenre: MoodGenre?,
    tabs: List<BottomTab>,
    replayScrolled: Boolean,
    detailScrolled: Boolean,
    scrolled: Boolean,
    currentFeed: MainViewModel.Feed?,
    refreshing: Set<MainViewModel.Feed>,
    currentPull: PullToRefreshState?,
    goBack: () -> Unit,
    searchFocusRequested: Boolean,
    onSearchFocusRequestedChange: (Boolean) -> Unit,
    searchFieldFocus: FocusRequester,
    query: String,
    viewModel: MainViewModel,
    searchSource: SearchSource,
    partyServerStatus: ServerConnectionState,
    updateNotice: AppUpdateChecker.UpdateInfo?,
    onShowUpdateDialog: () -> Unit,
    navigator: AppNavigator,
    librarySortMenuOpen: Boolean,
    onLibrarySortMenuOpenChange: (Boolean) -> Unit,
    librarySort: LibrarySort,
    isReleaseDetail: Boolean,
    isLocalDetail: Boolean,
    detailSearching: Boolean,
    onDetailSearchingChange: (Boolean) -> Unit,
    onFolderMenuOpen: () -> Unit,
    onSongSortMenuOpen: () -> Unit,
    openBrowseMenu: (BrowseTarget) -> Unit,
    downloadIdFor: (String?) -> String?,
    songSort: SongSort,
    account: Account?,
    signedIn: Boolean,
    onShowAccountSelector: () -> Unit,
) {
    val context = LocalContext.current
    val partyState by ListenTogether.state.collectAsStateWithLifecycle()
    val partyUnread by ListenTogether.unreadChatCount.collectAsStateWithLifecycle()
    if (route == AppRoute.ListenTogether && partyState.inParty) return
    val artistListState = detail
        ?.takeIf { isDetailVisible && it.type == BrowseType.ARTIST }
        ?.let { detailListStates.getOrPut(it.browseId) { LazyListState() } }
    val homeHeadingVisible = route == null && detail == null && selectedTab == TAB_HOME
    val headerListState = artistListState ?: homeListState.takeIf { homeHeadingVisible }
    val fadeStart = if (artistListState != null) TOP_FADE_START else 0f
    val fadeRamp = if (artistListState != null) TOP_FADE_RAMP else 1f
    val topFadeAlpha by remember(headerListState, fadeStart, fadeRamp) {
        derivedStateOf {
            val list = headerListState ?: return@derivedStateOf 1f
            if (list.firstVisibleItemIndex > 0) return@derivedStateOf 1f
            val header = list.layoutInfo.visibleItemsInfo
                .firstOrNull { it.index == 0 }?.size?.toFloat()
                ?: return@derivedStateOf 0f
            ((list.firstVisibleItemScrollOffset - header * fadeStart) /
                (header * fadeRamp)).coerceIn(0f, 1f)
        }
    }
    if (route is AppRoute.Poster || route is AppRoute.LyricVideo) {
    } else if (reduceDynamicBlur || !glassActive || !progressiveBlur) {
        BottomFadeScrim(
            pageColor = chromePageColor,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .rotate(180f)
                .graphicsLayer { alpha = topFadeAlpha },
        )
    } else if (topFadeAlpha > 0f) {
        TopFadeBlur(
            hazeState = hazeState,
            pageColor = chromePageColor,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .graphicsLayer { alpha = topFadeAlpha },
        )
    }

    FrostedTopBar(
        title = when (route) {
            AppRoute.Spotify -> stringResource(R.string.spotify)
            AppRoute.Downloads -> stringResource(R.string.downloads)
            AppRoute.Discord -> "Discord"
            AppRoute.History -> stringResource(R.string.history)
            is AppRoute.LibraryShowAll -> route.shelf.title
            is AppRoute.ArtistShelf -> route.shelf.title
            AppRoute.Moods -> stringResource(R.string.find_your_mood)
            AppRoute.AccountScrobbling -> stringResource(R.string.profile_title)
            AppRoute.Sources -> stringResource(R.string.sources)
            AppRoute.ListenTogether -> stringResource(R.string.listen_together)
            AppRoute.WearOs -> stringResource(R.string.wear_os_page_title)
            AppRoute.DriveBackup -> stringResource(R.string.drive_backup_title)
            AppRoute.DriveDevices -> stringResource(R.string.drive_devices_title)
            is AppRoute.Poster -> stringResource(R.string.poster_title)
            is AppRoute.LyricVideo -> stringResource(R.string.lyric_video_title)
            AppRoute.Equalizer -> stringResource(R.string.equalizer)
            AppRoute.Settings -> stringResource(R.string.settings)
            is AppRoute.SettingsSection -> stringResource(route.category.title)
            is AppRoute.SettingsChoice -> stringResource(route.choice.title)
            AppRoute.EqualizerPresets -> stringResource(R.string.equalizer_preset)
            AppRoute.Replay -> stringResource(R.string.replay)
            null -> when {
                detail != null && detailActiveShelf != null -> detailActiveShelf?.title.orEmpty()
                detail != null -> detail.title
                selectedMoodGenre != null -> selectedMoodGenre?.title.orEmpty()
                else -> tabs[selectedTab].let {
                    if (it.label == "Play") stringResource(R.string.listen_now) else it.label
                }
            }
        },
        transparentBackdrop = true,
        artworkPageChrome = true,
        backButtonHazeState = hazeState,
        trailingTitle = if (detail != null && detailActiveShelf != null) detail.title else null,
        scrolled = {
            when {
                route == AppRoute.Replay -> replayScrolled
                route != null -> true
                detail != null && detailActiveShelf != null -> true
                detail != null -> detailScrolled
                selectedMoodGenre != null -> true
                else -> scrolled || selectedTab == TAB_SEARCH
            }
        },
        refreshing = currentFeed != null && currentFeed in refreshing,
        pullFraction = { currentPull?.distanceFraction ?: 0f },
        onBack = when {
            route != null || detail != null || selectedMoodGenre != null -> goBack
            else -> null
        },
        modifier = Modifier.align(Alignment.TopCenter),
        accessory = if (
            selectedTab == TAB_SEARCH && route == null && detail == null && selectedMoodGenre == null
        ) {
            {
                val keyboard = LocalSoftwareKeyboardController.current
                LaunchedEffect(searchFocusRequested) {
                    if (searchFocusRequested) {
                        searchFieldFocus.requestFocus()
                        keyboard?.show()
                        onSearchFocusRequestedChange(false)
                    }
                }
                SearchField(
                    query = query,
                    onQueryChange = viewModel::onQueryChange,
                    onSubmit = viewModel::submitSearch,
                    focusRequester = searchFieldFocus,
                    placeholder = org.jetbrains.compose.resources.stringResource(
                        if (searchSource == SearchSource.LIBRARY) {
                            SharedRes.string.search_library_hint
                        } else if (searchSource == SearchSource.ADDONS) {
                            SharedRes.string.search_addons_hint
                        } else {
                            SharedRes.string.search_hint
                        },
                    ),
                )
            }
        } else null,
        actions = {
            if (route == AppRoute.ListenTogether) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 8.dp),
                ) {
                    when (val state = partyServerStatus) {
                        is ServerConnectionState.CustomFallback -> {
                            Icon(
                                Icons.Rounded.CloudOff,
                                contentDescription = stringResource(R.string.listen_together_top_bar_fallback, stringResource(R.string.listen_together_ping, state.latencyMs)),
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.listen_together_ping, state.latencyMs),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.error,
                                maxLines = 1,
                            )
                        }
                        is ServerConnectionState.CustomOnline -> {
                            Text(
                                text = stringResource(R.string.listen_together_ping, state.latencyMs),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                            )
                        }
                        is ServerConnectionState.DefaultOnline -> {
                            Text(
                                text = stringResource(R.string.listen_together_ping, state.latencyMs),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                            )
                        }
                        ServerConnectionState.Checking -> {
                            Text(
                                text = stringResource(R.string.listen_together_server_checking),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                        ServerConnectionState.Offline -> {
                            Text(
                                text = stringResource(R.string.listen_together_server_offline_dash),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.error,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
            if (route == null && detail == null && selectedTab == TAB_HOME) {
                updateNotice?.let { update ->
                    UpdateAvailableAction(
                        version = update.version,
                        onClick = { onShowUpdateDialog() },
                    )
                }
            }
            if (!(route != null && AppRoute.Settings in navigator) &&
                route !is AppRoute.Poster && route !is AppRoute.LyricVideo
            ) {
                if (route == null && detail == null && selectedTab == TAB_LIBRARY) {
                    IconButton(
                        onClick = {
                            navigator.push(AppRoute.History)
                            viewModel.loadHistory()
                        },
                    ) {
                        Icon(
                            Icons.Rounded.History,
                            contentDescription = stringResource(R.string.listening_history),
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                if (route is AppRoute.LibraryShowAll) {
                    Box {
                        IconButton(onClick = { onLibrarySortMenuOpenChange(true) }) {
                            Icon(
                                Icons.Rounded.Sort,
                                contentDescription = stringResource(R.string.sort_library),
                                tint = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        DropdownMenu(
                            expanded = librarySortMenuOpen,
                            onDismissRequest = { onLibrarySortMenuOpenChange(false) },
                        ) {
                            LibrarySort.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option.localizedLabel()) },
                                    trailingIcon = if (option == librarySort) {
                                        { Icon(Icons.Rounded.Check, contentDescription = null) }
                                    } else null,
                                    onClick = {
                                        AppSettings.setLibrarySort(option)
                                        onLibrarySortMenuOpenChange(false)
                                    },
                                )
                            }
                        }
                    }
                }
                if ((isReleaseDetail || isLocalDetail) && detail != null) {
                    val releaseSongs = (detail.songs as? UiState.Success)?.data.orEmpty()
                    if (releaseSongs.isNotEmpty()) {
                        IconButton(onClick = { onDetailSearchingChange(!detailSearching) }) {
                            Icon(
                                if (detailSearching) Icons.Rounded.Close else LilyBloomIcons.Search,
                                contentDescription = stringResource(
                                    if (detailSearching) R.string.close_search else R.string.search_this_list,
                                ),
                                tint = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    IconButton(
                        onClick = { if (isLocalDetail) onFolderMenuOpen() else onSongSortMenuOpen() },
                    ) {
                        Icon(
                            Icons.Rounded.Sort,
                            contentDescription = stringResource(
                                if (isLocalDetail) R.string.sort_music else R.string.sort_songs,
                            ),
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    if (isReleaseDetail && releaseSongs.isNotEmpty()) {
                        val openReleaseMenu = {
                                openBrowseMenu(BrowseTarget(
                                    browseId = detail.browseId,
                                    title = detail.title,
                                    subtitle = detail.subtitle,
                                    thumbnailUrl = detail.thumbnailUrl,
                                    type = detail.type,
                                    songs = loadedWhole(releaseSongs, detail.continuation).sortedForDetail(songSort).map { song ->
                                        if (detail.type == BrowseType.ALBUM) {
                                            song.copy(albumName = song.albumName ?: detail.title)
                                        } else {
                                            song
                                        }
                                    },
                                    fromCard = false,
                                    downloadId = downloadIdFor(detail.browseId),
                                ))
                        }
                        IconButton(
                            modifier = Modifier.menuAnchor(onHold = openReleaseMenu),
                            onClick = openReleaseMenu,
                        ) {
                            Icon(
                                Icons.Rounded.MoreHoriz,
                                contentDescription = stringResource(R.string.more),
                                tint = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
                if (detail != null && !isLocalDetail && detail.type == BrowseType.ARTIST &&
                    detailActiveShelf == null && detail.browseId.startsWith("UC")
                ) {
                    IconButton(
                        onClick = {
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(
                                    Intent.EXTRA_TEXT,
                                    "https://music.youtube.com/channel/${detail.browseId}",
                                )
                            }
                            context.startActivity(Intent.createChooser(sendIntent, detail.title))
                        },
                    ) {
                        Icon(
                            Icons.Rounded.IosShare,
                            contentDescription = stringResource(R.string.share),
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                if (route != AppRoute.Downloads && route !is AppRoute.Poster) {
                    TopBarDownloadButton(onClick = { navigator.push(AppRoute.Downloads) })
                }
                if (!isReleaseDetail) {
                    val accountButton: @Composable () -> Unit = {
                        TopBarAccountButton(
                            account = account,
                            onClick = {
                                if (signedIn) {
                                    viewModel.loadChannels()
                                    onShowAccountSelector()
                                } else navigator.push(AppRoute.Settings)
                            },
                            onSwipeProfile = { forward -> viewModel.stepProfile(forward) },
                        )
                    }
                    if (route == null && detail == null && selectedTab == TAB_HOME && partyState.inParty) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(start = 4.dp),
                        ) {
                            Box {
                                IconButton(onClick = { navigator.push(AppRoute.ListenTogether) }) {
                                    Icon(
                                        SfIcons.Groups,
                                        contentDescription = stringResource(R.string.listen_together_back_to_room),
                                        tint = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                if (partyUnread > 0) {
                                    Box(
                                        Modifier.align(Alignment.TopEnd)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.error)
                                            .padding(horizontal = 5.dp, vertical = 1.dp),
                                    ) {
                                        Text(
                                            text = partyUnread.coerceAtMost(99).toString(),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onError,
                                        )
                                    }
                                }
                            }
                            accountButton()
                        }
                    } else {
                        accountButton()
                    }
                }
            }
        },
    )
}

/** The addon exclusions already explained this session, as `configId:reason`. */
