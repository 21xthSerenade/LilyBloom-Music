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

/** The tab pages, detail and route content, with the top chrome over them. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LilyBloomAppState.RootRow() {
        Row(
            Modifier
                .fillMaxSize()
                .snapshotBackdropSource(pageBackdrop, floor = MaterialTheme.colorScheme.background),
        ) {
            Box(Modifier.weight(1f).fillMaxHeight()) {
                val currentVisibleEntry = visibleEntry
                val currentDetail = detail
                AnimatedContent(
                    targetState = when {
                        currentVisibleEntry != null -> AppDestination.Route(currentVisibleEntry)
                        currentDetail != null -> AppDestination.Release(currentDetail.browseId)
                        else -> AppDestination.Tab(selectedTab)
                    },
                    contentKey = { it.key },
                    transitionSpec = {
                        val initial = initialState
                        val target = targetState
                        val tabSwap = initial is AppDestination.Tab && target is AppDestination.Tab
                        val libraryTab = AppDestination.Tab(TAB_LIBRARY)
                        fun AppDestination.isShowAll() =
                            (this as? AppDestination.Route)?.entry?.route is AppRoute.LibraryShowAll
                        val libraryShowAllSwap = (initial.isShowAll() && target == libraryTab) ||
                            (target.isShowAll() && initial == libraryTab)
                        val direction = when {
                            tabSwap -> (target as AppDestination.Tab).index
                                .compareTo((initial as AppDestination.Tab).index)
                            target is AppDestination.Release -> 1
                            initial is AppDestination.Release -> -1
                            else -> 0
                        }
                        if (reducePlayerMotion || libraryShowAllSwap) {
                            EnterTransition.None togetherWith ExitTransition.None
                        } else if (direction == 0) {
                            fadeIn(tween(250)) togetherWith fadeOut(tween(250))
                        } else {
                            (fadeIn(tween(250)) + slideInHorizontally(
                                animationSpec = tween(250, easing = FastOutSlowInEasing),
                                initialOffsetX = { direction * it / 10 },
                            )) togetherWith (fadeOut(tween(200)) + slideOutHorizontally(
                                animationSpec = tween(250, easing = FastOutSlowInEasing),
                                targetOffsetX = { -direction * it / 10 },
                            ))
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .hazeSource(hazeState)
                        .then(
                            if (glassActive) {
                                Modifier
                                    .then(
                                        if (glassSamplesBackdrop) {
                                            Modifier.layerBackdrop(
                                                appBackdrop,
                                                recordCadenceMs = visualPolicy.backdropRecordCadenceMs,
                                            )
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .then(
                                        if (studioFullScreen) {
                                            Modifier
                                        } else {
                                            Modifier.nestedScroll(navBarScroll)
                                        },
                                    )
                            } else {
                                Modifier
                            },
                        )
                        .lilyGradientBackground(
                            darkTheme = darkTheme,
                            songColors = auroraSongColors,
                            animated = !reducePlayerMotion && !showNowPlaying && appForeground &&
                                visualPolicy.ambientAnimated,
                        ),
                    label = "content",
                ) { destination ->
                    val key = destination.key
                    val pageRoute = (destination as? AppDestination.Route)?.entry?.route
                    val live = (destination as? AppDestination.Release)?.let { release ->
                        detailStack.lastOrNull()?.takeIf { it.browseId == release.browseId }
                    }
                    val held = remember(key) { mutableStateOf(live) }
                    if (live != null) held.value = live
                    val page = held.value
                    val pageDetailListState = remember(key) {
                        detailListStates.getOrPut(key) { LazyListState() }
                    }
                    val pageContent: @Composable () -> Unit = {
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
                        } else when ((destination as? AppDestination.Tab)?.index ?: selectedTab) {
                            TAB_HOME -> HomeScreen(
                                state = if (selectedHomeChip != null) visibleHomeChipFeed else visibleHomeState,
                                listState = homeListState,
                                currentSong = player.song,
                                isPlaying = player.isPlaying,
                                title = stringResource(R.string.listen_now),
                                streak = { HomeStreakCard(onOpenLibrary = { selectedTab = TAB_LIBRARY }) },
                                signedIn = signedIn,
                                onSignIn = { webSession = WebSessionMode.SIGN_IN },
                                onItemClick = { item, shelfTitle ->
                                    val song = shelfSong(item)
                                    val browseId = item.browseId
                                    when {
                                        song != null -> playRadio(
                                            song,
                                            QueueSource(shelfTitle, PlaybackSourceType.HOME),
                                        )
                                        browseId != null -> viewModel.openDetail(
                                            browseId = browseId,
                                            title = item.title,
                                            subtitle = item.subtitle,
                                            thumbnailUrl = item.thumbnailUrl,
                                        )
                                    }
                                },
                                onItemLongPress = onShelfLongPress,
                                onRetry = {
                                    selectedHomeChip?.let(viewModel::selectHomeChip) ?: viewModel.loadHome()
                                },
                                refreshing = MainViewModel.Feed.HOME in refreshing,
                                onRefresh = { viewModel.refresh(MainViewModel.Feed.HOME) },
                                pullState = homePull,
                                contentPadding = listPadding,
                                onLoadMore = if (selectedHomeChip != null) viewModel::loadMoreHomeChip else viewModel::loadMoreHome,
                                loadingMore = if (selectedHomeChip != null) homeChipLoadingMore else homeLoadingMore,
                                chips = homeChips,
                                selectedChip = selectedHomeChip,
                                onChipSelect = if (hideHomeChips) null else { chip ->
                                    viewModel.selectHomeChip(chip)
                                    scope.launch { homeListState.scrollToItem(0) }
                                },
                                recentlyPlayedLoading = homeRecentlyPlayedLoading && !hideRecents,
                                topPicks = topPicks,
                                topPicksLoading = topPicksLoading,
                                listenerName = account?.name,
                                onTopPickClick = openTopPick.takeUnless { hideTopPicks },
                                onMoodClick = playMood.takeUnless { hideHomeMoods },
                                onMoodsShowAll = { navigator.push(AppRoute.Moods) },
                                artworkMotion = artworkMotion,
                                replayYear = replayYearBadge,
                                homeLayout = homeLayout,
                                onTopPickLongPress = { pick ->
                                    pick.browseId?.let { browseId ->
                                        onShelfLongPress(
                                            ShelfItem(
                                                title = pick.title,
                                                subtitle = pick.artistName.orEmpty(),
                                                thumbnailUrl = pick.images.firstOrNull(),
                                                videoId = null,
                                                browseId = browseId,
                                            ),
                                        )
                                    }
                                },
                            )
                            TAB_EXPLORE -> selectedMoodGenre?.let { category ->
                                MoodGenrePlaylistsScreen(
                                    title = category.title,
                                    state = moodGenreShelves,
                                    listState = moodGenreListState,
                                    onItemClick = { item ->
                                        item.videoId?.let { videoId ->
                                            playRadio(
                                                Song(
                                                    videoId = videoId,
                                                    title = item.title,
                                                    artist = InnertubeParser.artistFromSubtitle(item.subtitle),
                                                    thumbnailUrl = item.thumbnailUrl,
                                                    isVideo = item.isVideo,
                                                ),
                                                QueueSource(
                                                    category.title,
                                                    PlaybackSourceType.EXPLORE,
                                                    category.browseId,
                                                ),
                                            )
                                        } ?: item.browseId?.let { browseId ->
                                            viewModel.openDetail(
                                                browseId = browseId,
                                                title = item.title,
                                                subtitle = item.subtitle,
                                                thumbnailUrl = item.thumbnailUrl,
                                            )
                                        }
                                    },
                                    onRetry = { viewModel.openMoodGenre(category) },
                                    contentPadding = listPadding,
                                )
                            } ?: ExploreScreen(
                                state = exploreState,
                                listState = exploreListState,
                                onCategoryClick = viewModel::openMoodGenre,
                                onRetry = viewModel::loadExplore,
                                refreshing = MainViewModel.Feed.EXPLORE in refreshing,
                                onRefresh = { viewModel.refresh(MainViewModel.Feed.EXPLORE) },
                                pullState = explorePull,
                                contentPadding = listPadding,
                            )
                            TAB_SEARCH -> SearchScreen(
                                query = query,
                                onQueryChange = viewModel::onQueryChange,
                                filter = filter,
                                currentSong = player.song,
                                isPlaying = player.isPlaying,
                                onFilterChange = viewModel::onFilterChange,
                                results = results,
                                loadingMore = searchLoadingMore,
                                onLoadMore = viewModel::loadMoreSearchResults,
                                listState = searchListState,
                                scrollResetTrigger = searchScrollReset,
                                focusRequested = searchFocusRequested,
                                onFocusHandled = { searchFocusRequested = false },
                                onSongClick = { songs, index ->
                                    songs.getOrNull(index)?.let { song ->
                                        viewModel.recordEntity(SearchHistoryEntity(
                                            id = song.videoId,
                                            title = song.title,
                                            subtitle = song.artist.ifEmpty { "" },
                                            artworkUrl = song.thumbnailUrl,
                                            entityType = EntityType.TRACK,
                                        ))
                                        playRadio(song, QueueSource(searchLabel, PlaybackSourceType.SEARCH))
                                    }
                                },
                                onSongLongPress = openSongMenu,
                                onSongSwipe = onSongSwipe,
                                onTopResultPlay = { song ->
                                    viewModel.recordEntity(SearchHistoryEntity(
                                        id = song.videoId,
                                        title = song.title,
                                        subtitle = song.artist.ifEmpty { "" },
                                        artworkUrl = song.thumbnailUrl,
                                        entityType = EntityType.TRACK,
                                    ))
                                    playRadio(song, QueueSource(searchLabel, PlaybackSourceType.SEARCH))
                                },
                                onTopResultPlaylist = { song ->
                                    viewModel.recordEntity(SearchHistoryEntity(
                                        id = song.videoId,
                                        title = song.title,
                                        subtitle = song.artist.ifEmpty { "" },
                                        artworkUrl = song.thumbnailUrl,
                                        entityType = EntityType.TRACK,
                                    ))
                                    viewModel.loadPlaylists()
                                    playlistTarget = song
                                },
                                onBrowseClick = { item ->
                                    viewModel.recordEntity(SearchHistoryEntity(
                                        id = item.browseId ?: "",
                                        title = item.title,
                                        subtitle = item.subtitle.ifBlank { "" },
                                        artworkUrl = item.thumbnailUrl,
                                        entityType = when (item.type) {
                                            BrowseType.ALBUM -> EntityType.ALBUM
                                            BrowseType.ARTIST -> EntityType.ARTIST
                                            BrowseType.PLAYLIST -> EntityType.PLAYLIST
                                            BrowseType.OTHER -> EntityType.OTHER
                                        },
                                    ))
                                    viewModel.openDetail(
                                        browseId = item.browseId,
                                        title = item.title,
                                        subtitle = item.subtitle,
                                        thumbnailUrl = item.thumbnailUrl,
                                        type = item.type,
                                    )
                                },
                                onBrowseLongPress = { item ->
                                    if (item.type != BrowseType.ARTIST) {
                                        openBrowseMenu(
                                            BrowseTarget(
                                                browseId = item.browseId,
                                                title = item.title,
                                                subtitle = item.subtitle,
                                                thumbnailUrl = item.thumbnailUrl,
                                                type = item.type,
                                                downloadId = downloadIdFor(item.browseId),
                                            ),
                                        )
                                    }
                                },
                                history = searchHistory,
                                suggestions = searchSuggestions,
                                typeaheadResults = viewModel.typeaheadResults.collectAsStateWithLifecycle().value,
                                onSubmit = viewModel::submitSearch,
                                onSuggestionClick = viewModel::searchFor,
                                onHistoryClick = { entity ->
                                    when (entity.entityType) {
                                        EntityType.TRACK -> {
                                            // Play the track by its video id
                                            playRadio(
                                                com.lilybloom.music.data.model.Song(
                                                    videoId = entity.id,
                                                    title = entity.title,
                                                    artist = entity.subtitle,
                                                    thumbnailUrl = entity.artworkUrl,
                                                ),
                                                QueueSource(entity.title, PlaybackSourceType.SEARCH),
                                            )
                                        }
                                        EntityType.ALBUM, EntityType.ARTIST, EntityType.PLAYLIST, EntityType.OTHER -> {
                                            viewModel.openDetail(
                                                browseId = entity.id,
                                                title = entity.title,
                                                subtitle = entity.subtitle,
                                                thumbnailUrl = entity.artworkUrl,
                                            )
                                        }
                                    }
                                },
                                onHistoryRemove = viewModel::removeSearch,
                                onHistoryClear = viewModel::clearSearchHistory,
                                onTypeaheadLongPress = openSongMenu,
                                contentPadding = listPadding,
                                topPadding = topBarHeight() + 4.dp,
                                showField = false,
                                sourceSwitcher = {
                                    SegmentedControl(
                                        options = listOf(
                                            stringResource(R.string.search_source_youtube),
                                            stringResource(R.string.library),
                                            stringResource(R.string.search_source_addons),
                                        ),
                                        selectedIndex = searchSource.ordinal,
                                        onSelect = { index -> onSearchSourceChange(SearchSource.entries[index]) },
                                    )
                                },
                                searchingLibrary = searchSource == SearchSource.LIBRARY,
                                libraryResults = libraryResults,
                                searchingAddons = searchSource == SearchSource.ADDONS,
                                addonResults = addonResults,
                                isBlocked = { song ->
                                    val configId = SourceRegistry.parseTrackKey(song.videoId)?.first
                                    !SourceRegistry.permitsForPlayback(configId, addonCeiling)
                                },
                                onBlockedSongClick = { song -> blockedAddonSong = song },
                                addonHistory =viewModel.addonSearchHistory.collectAsStateWithLifecycle().value,
                                onAddonHistoryClick = { term ->
                                    viewModel.onQueryChange(term)
                                    viewModel.submitSearch()
                                },
                                onAddonHistoryRemove = viewModel::removeAddonSearch,
                                onAddonHistoryClear = viewModel::clearAddonSearchHistory,
                                onIdentifySong = { identifySong.value = true },
                                onLibrarySongClick = { songs, index ->
                                    playbackActions.playFrom(
                                        songs,
                                        index,
                                        if (searchSource == SearchSource.ADDONS) {
                                            QueueSource(
                                                context.getString(R.string.search_source_addons),
                                                PlaybackSourceType.BROWSE,
                                                "addons:search",
                                            )
                                        } else {
                                            QueueSource(
                                                context.getString(R.string.local_music),
                                                PlaybackSourceType.BROWSE,
                                                "local:all",
                                            )
                                        },
                                    )
                                },
                            )
                            TAB_RADIO -> MixesScreen(
                                title = radioLabel,
                                state = mixesState,
                                signedIn = signedIn,
                                listState = mixesListState,
                                onItemClick = { item ->
                                    item.browseId?.let { browseId ->
                                        viewModel.openDetail(
                                            browseId = browseId,
                                            title = item.title,
                                            subtitle = item.subtitle,
                                            thumbnailUrl = item.thumbnailUrl,
                                        )
                                    }
                                },
                                onItemLongPress = onShelfLongPress,
                                onRetry = viewModel::loadMixes,
                                onSignIn = { webSession = WebSessionMode.SIGN_IN },
                                refreshing = MainViewModel.Feed.MIXES in refreshing,
                                onRefresh = { viewModel.refresh(MainViewModel.Feed.MIXES) },
                                pullState = mixesPull,
                                contentPadding = listPadding,
                            )
                            else -> LibraryScreen(
                                signedIn = signedIn,
                                state = libraryState,
                                listState = libraryListState,
                                onShelfItemClick = onLibraryItemClick,
                                onShelfItemLongPress = onBrowseLongPress,
                                onNewPlaylist = { creatingPlaylist = true },
                                onImportSpotifyPlaylist = { showSpotifyImportDialog = true },
                                onShowAll = { shelf -> navigator.push(AppRoute.LibraryShowAll(shelf)) },
                                streak = { LibraryStreakPanel() },
                                spotifyPlaylists = {
                                    LibrarySpotifyPlaylists(
                                        onOpenPlaylist = { playlist ->
                                            viewModel.openDetail(
                                                browseId = SPOTIFY_PAGE_PREFIX + playlist.id,
                                                title = playlist.name,
                                                subtitle = playlist.owner
                                                    ?: context.getString(R.string.spotify),
                                                thumbnailUrl = playlist.imageUrl,
                                                type = BrowseType.PLAYLIST,
                                            )
                                        },
                                        onShowAll = { navigator.push(AppRoute.Spotify) },
                                        refreshing = MainViewModel.Feed.LIBRARY in refreshing,
                                    )
                                },
                                replay = {
                                    LibraryReplayEntry(
                                        cards = replayCards,
                                        loading = replay.loading,
                                        holder = account?.name.orEmpty(),
                                        memberSince = replay.memberSince,
                                        onOpenReplay = { page ->
                                            replayLandingPage = page
                                            navigator.push(AppRoute.Replay)
                                        },
                                    )
                                },
                                onSignIn = { webSession = WebSessionMode.SIGN_IN },
                                onRetry = viewModel::loadLibrary,
                                refreshing = MainViewModel.Feed.LIBRARY in refreshing,
                                onRefresh = { viewModel.refresh(MainViewModel.Feed.LIBRARY) },
                                pullState = libraryPull,
                                contentPadding = listPadding,
                                links = libraryLinks(
                                    historyCount = (historyState as? UiState.Success)?.data?.size,
                                ),
                                deviceItems = libraryDeviceItems(downloadedReleases)
                                    .map { it.withPlaylistCover() } + localPlaylistItems,
                            )
                        }
                    }
                    val barsMotion = artworkMotion && transition.targetState == EnterExitState.Visible
                    CompositionLocalProvider(LocalPlayingBarsMotion provides barsMotion) {
                        if (destination is AppDestination.Tab) {
                            pageContent()
                        } else {
                            pageKeysSeen += key
                            pageStates.SaveableStateProvider(key, pageContent)
                        }
                    }
                }

                val chromeDetail = detail
                val isDetailVisible = chromeDetail != null &&
                    (chromeDetail.type == BrowseType.ALBUM ||
                        chromeDetail.type == BrowseType.PLAYLIST ||
                        chromeDetail.type == BrowseType.ARTIST) &&
                    !isLocalDetail
                val chromePageColor = if (isDetailVisible) {
                    detailPalette.background
                } else {
                    MaterialTheme.colorScheme.background
                }
                TopChromeHost(
                    route = route,
                    detail = detail,
                    isDetailVisible = isDetailVisible,
                    detailListStates = detailListStates,
                    homeListState = homeListState,
                    selectedTab = selectedTab,
                    reduceDynamicBlur = reduceDynamicBlur,
                    glassActive = glassActive,
                    progressiveBlur = progressiveBlur,
                    chromePageColor = chromePageColor,
                    hazeState = hazeState,
                    detailActiveShelf = detailActiveShelf,
                    selectedMoodGenre = selectedMoodGenre,
                    tabs = tabs,
                    replayScrolled = replayScrolled,
                    detailScrolled = detailScrolled,
                    scrolled = scrolled,
                    currentFeed = currentFeed,
                    refreshing = refreshing,
                    currentPull = currentPull,
                    goBack = goBack,
                    searchFocusRequested = searchFocusRequested,
                    onSearchFocusRequestedChange = { searchFocusRequested = it },
                    searchFieldFocus = searchFieldFocus,
                    query = query,
                    viewModel = viewModel,
                    searchSource = searchSource,
                    partyServerStatus = partyServerStatus,
                    updateNotice = updateNotice,
                    onShowUpdateDialog = { showUpdateDialog = true },
                    navigator = navigator,
                    librarySortMenuOpen = librarySortMenuOpen,
                    onLibrarySortMenuOpenChange = { librarySortMenuOpen = it },
                    librarySort = librarySort,
                    isReleaseDetail = isReleaseDetail,
                    isLocalDetail = isLocalDetail,
                    detailSearching = detailSearching,
                    onDetailSearchingChange = { detailSearching = it },
                    onFolderMenuOpen = { folderMenuOpen = true },
                    onSongSortMenuOpen = { songSortMenuOpen = true },
                    openBrowseMenu = openBrowseMenu,
                    downloadIdFor = downloadIdFor,
                    songSort = songSort,
                    account = account,
                    signedIn = signedIn,
                    onShowAccountSelector = { showAccountSelector = true },
                )

                if (!studioFullScreen && !roomFullScreen) BottomFadeScrim(
                    withMiniPlayer = player.song != null,
                    pageColor = chromePageColor,
                    modifier = Modifier.align(Alignment.BottomCenter),
                )

                val floatingBarsHeight = remember { mutableIntStateOf(0) }
                if (!studioFullScreen && !roomFullScreen) FloatingBarsTapGuard(
                    barsHeight = { floatingBarsHeight.intValue },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )

                val onTabSelected: (Int) -> Unit = { index ->
                    navigator.clear()
                    viewModel.closeMoodGenre()
                    selectedTab = index

                    if (index == TAB_SEARCH) {
                        viewModel.onQueryChange("")
                        searchFocusRequested = true
                    }
                }

                val haptics = rememberHaptics()
                val scrollScope = rememberCoroutineScope()
                var scrollJob by remember { mutableStateOf<Job?>(null) }
                /** Scroll the current tab's list back to top when the active tab is tapped (excludes. */
                val onActiveTabTap: () -> Unit = fun() {
                    if (route != null || detail != null || selectedMoodGenre != null) return
                    if (selectedTab == TAB_SEARCH) return
                    haptics.play(Haptic.Select)
                    scrollJob?.cancel()
                    scrollJob = scrollScope.launch {
                        currentListState.scrollToTopEased()
                    }
                }

                val miniArtwork = rememberMiniAutoMixArtwork(player.song, player.queue, player.queueIndex)
                if (studioFullScreen || roomFullScreen) {
                } else if (glassActive) Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .widthIn(max = FLOATING_BAR_MAX_WIDTH)
                        .fillMaxWidth()
                        .onSizeChanged { floatingBarsHeight.intValue = it.height },
                ) {
                    QueueActionNoticeHost(queueNotice)
                    GlassNavBar(
                        tabs = tabs,
                        selectedIndex = selectedTab,
                        onTabSelected = onTabSelected,
                        scrollConnection = navBarScroll,
                        song = player.song,
                        isPlaying = player.isPlaying,
                        isLoading = playPauseBusy,
                        animationsActive = !showNowPlaying,
                        onPlayPause = {
                            togglePlayPause()
                        },
                        onNext = { controller?.seekToNextMediaItem() },
                        onPrevious = { controller?.seekToPrevious() },
                        onExpand = if (reducePlayerMotion) {
                            { showNowPlaying = true }
                        } else {
                            playerSheetMotion::open
                        },
                        controlsLocked = controlsLocked,
                        onBlockedControl = showHostOnlyNotice,
                        dock = activeDock,
                        pull = playerSheetMotion.takeIf { !reducePlayerMotion },
                        modifier = Modifier.fillMaxWidth(),
                        onActiveTabTap = onActiveTabTap,
                        autoMixArtwork = miniArtwork,
                    )
                } else Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .widthIn(max = FLOATING_BAR_MAX_WIDTH)
                        .fillMaxWidth()
                        .onSizeChanged { floatingBarsHeight.intValue = it.height },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    QueueActionNoticeHost(queueNotice)
                    player.song?.let { song ->
                        MiniPlayer(
                            song = song,
                            isPlaying = player.isPlaying,
                            isLoading = playPauseBusy,
                            animationsActive = !showNowPlaying,
                            hazeState = hazeState,
                            onPlayPause = {
                                togglePlayPause()
                            },
                            onNext = { controller?.seekToNextMediaItem() },
                            onPrevious = { controller?.seekToPrevious() },
                            onExpand = if (reducePlayerMotion) {
                                { showNowPlaying = true }
                            } else {
                                playerSheetMotion::open
                            },
                            controlsLocked = controlsLocked,
                            onBlockedControl = showHostOnlyNotice,
                            dock = activeDock,
                            pull = playerSheetMotion.takeIf { !reducePlayerMotion },
                            modifier = Modifier.fillMaxWidth(),
                            autoMixArtwork = miniArtwork,
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    FloatingBottomBar(
                        tabs = tabs,
                        selectedIndex = selectedTab,
                        hazeState = hazeState,
                        onTabSelected = onTabSelected,
                        onActiveTabTap = onActiveTabTap,
                    )
                }
            }

        }
}
