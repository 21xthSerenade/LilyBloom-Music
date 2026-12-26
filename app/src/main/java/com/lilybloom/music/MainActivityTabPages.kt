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
 * The five tab pages. Split out of [RootRow]'s page content verbatim.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LilyBloomAppState.TabPageContent(destination: AppDestination) {
    when ((destination as? AppDestination.Tab)?.index ?: selectedTab) {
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
