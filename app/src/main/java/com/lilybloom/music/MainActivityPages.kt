package com.lilybloom.music

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.lazy.LazyListState
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.ui.haptics.rememberHaptics
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lilybloom.music.data.model.BrowseType
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import com.lilybloom.music.ui.components.LocalPlayingBarsMotion
import com.lilybloom.music.ui.navigation.AppDestination
import com.lilybloom.music.ui.navigation.AppRoute
import com.lilybloom.music.ui.components.BottomFadeScrim
import com.lilybloom.music.ui.components.FloatingBarsTapGuard
import com.lilybloom.music.ui.components.FLOATING_BAR_MAX_WIDTH
import com.lilybloom.music.ui.components.FloatingBottomBar
import com.lilybloom.music.ui.components.GlassNavBar
import com.lilybloom.music.ui.components.backdrop.backdrops.layerBackdrop
import com.lilybloom.music.ui.components.backdrop.backdrops.snapshotBackdropSource
import com.lilybloom.music.ui.components.MiniPlayer
import com.lilybloom.music.ui.components.QueueActionNoticeHost
import com.lilybloom.music.ui.player.rememberMiniAutoMixArtwork
import androidx.compose.ui.layout.onSizeChanged
import com.lilybloom.music.ui.theme.lilyGradientBackground
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.launch

private const val PAGE_BLUR_FADE_MS = 320
private const val PAGE_BLUR_RADIUS_DP = 12f
private const val PAGE_BLUR_SCALE_DROP = 0.008f

private fun <T> pageBlurFadeSpec() = tween<T>(
    durationMillis = PAGE_BLUR_FADE_MS,
    easing = FastOutSlowInEasing,
)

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
                val targetDestination = when {
                    currentVisibleEntry != null -> AppDestination.Route(currentVisibleEntry)
                    currentDetail != null -> AppDestination.Release(currentDetail.browseId)
                    else -> AppDestination.Tab(selectedTab)
                }
                val lastDestination = remember { mutableStateOf<AppDestination?>(null) }
                val previousDestination = remember(targetDestination.key) {
                    lastDestination.value.also { lastDestination.value = targetDestination }
                }
                fun AppDestination.isLibraryShowAll() =
                    (this as? AppDestination.Route)?.entry?.route is AppRoute.LibraryShowAll
                val libraryTab = AppDestination.Tab(TAB_LIBRARY)
                val blurDisabled = reducePlayerMotion ||
                    (previousDestination?.isLibraryShowAll() == true && targetDestination == libraryTab) ||
                    (targetDestination.isLibraryShowAll() && previousDestination == libraryTab)
                val freezeBackdrop = remember(targetDestination.key) {
                    previousDestination != null && !blurDisabled
                }
                var releasedBackdropKey by remember { mutableStateOf<String?>(null) }
                val backdropFrozen = freezeBackdrop &&
                    releasedBackdropKey != targetDestination.key
                LaunchedEffect(targetDestination.key, freezeBackdrop) {
                    if (freezeBackdrop) {
                        delay(PAGE_BLUR_FADE_MS.toLong())
                        releasedBackdropKey = targetDestination.key
                    }
                }
                AnimatedContent(
                    targetState = targetDestination,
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
                            fadeIn(pageBlurFadeSpec()) togetherWith fadeOut(pageBlurFadeSpec())
                        } else {
                            (fadeIn(pageBlurFadeSpec()) + slideInHorizontally(
                                animationSpec = pageBlurFadeSpec(),
                                initialOffsetX = { direction * it / 16 },
                            )) togetherWith (fadeOut(pageBlurFadeSpec()) + slideOutHorizontally(
                                animationSpec = pageBlurFadeSpec(),
                                targetOffsetX = { -direction * it / 16 },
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
                                                frozen = backdropFrozen,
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
                        PageContent(destination, pageRoute, page, pageDetailListState)
                    }
                    val barsMotion = artworkMotion && transition.targetState == EnterExitState.Visible
                    val blurProgress by transition.animateFloat(
                        transitionSpec = { pageBlurFadeSpec() },
                        label = "pageBlurFade",
                    ) { state ->
                        if (state == EnterExitState.Visible) 0f else 1f
                    }
                    val maxBlurPx = with(LocalDensity.current) {
                        PAGE_BLUR_RADIUS_DP.dp.toPx() * visualPolicy.fullscreenBlurScale
                    }
                    CompositionLocalProvider(LocalPlayingBarsMotion provides barsMotion) {
                        Box(
                            Modifier.fillMaxSize().graphicsLayer {
                                val progress = if (blurDisabled) 0f else blurProgress.coerceIn(0f, 1f)
                                val radius = maxBlurPx * progress
                                renderEffect = if (radius > 0.5f) {
                                    BlurEffect(radius, radius, TileMode.Clamp)
                                } else {
                                    null
                                }
                                val scale = 1f - PAGE_BLUR_SCALE_DROP * progress
                                scaleX = scale
                                scaleY = scale
                                clip = true
                            },
                        ) {
                            if (destination is AppDestination.Tab) {
                                pageContent()
                            } else {
                                pageKeysSeen += key
                                pageStates.SaveableStateProvider(key, pageContent)
                            }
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
