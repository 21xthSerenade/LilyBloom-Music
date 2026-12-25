package com.lilybloom.music

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lilybloom.music.floating.FloatingGuideRequest
import com.lilybloom.music.floating.FloatingLyricsController
import com.lilybloom.music.floating.FloatingLyricsPreferences
import com.lilybloom.music.floating.FloatingPermissionPopup
import com.lilybloom.music.data.LocalMediaRepository
import com.lilybloom.music.data.model.Account
import com.lilybloom.music.data.model.DetailPage
import com.lilybloom.music.data.model.MoodGenre
import com.lilybloom.music.playback.PlayerState
import com.lilybloom.music.data.model.PlaybackSourceType
import com.lilybloom.music.data.model.SearchFilter
import com.lilybloom.music.data.model.SearchResult
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import com.lilybloom.music.data.model.durationMillis
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.navigation.AppDestination
import com.lilybloom.music.ui.navigation.AppRoute
import com.lilybloom.music.ui.lyricvideo.prefetchLyricVideo
import com.lilybloom.music.ui.screens.SPOTIFY_BROWSE_ID
import com.lilybloom.music.ui.screens.HISTORY_BROWSE_ID
import com.lilybloom.music.ui.screens.LYRIC_VIDEO_BROWSE_ID
import com.lilybloom.music.ui.screens.POSTER_BROWSE_ID
import com.lilybloom.music.playback.AudioCache
import com.lilybloom.music.playback.LinkRequest
import com.lilybloom.music.playback.MusicLink
import com.lilybloom.music.playback.QueueSource
import com.lilybloom.music.download.DownloadStore
import com.lilybloom.music.download.MediaTagger
import com.lilybloom.music.download.DownloadTarget
import com.lilybloom.music.download.Downloads
import androidx.media3.session.MediaController
import com.lilybloom.music.ui.MainViewModel
import com.lilybloom.music.ui.navigation.AppNavigator
import com.lilybloom.music.ui.SearchSource
import com.lilybloom.music.ui.components.BottomTab
import com.lilybloom.music.data.sources.SourceRegistry
import com.lilybloom.music.ui.icons.LilyBloomIcons
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.ui.player.QueueBulkAction
import kotlinx.coroutines.CompletableDeferred
import androidx.compose.runtime.DisposableEffect
import com.lilybloom.music.ui.screens.LocalFolderState
import com.lilybloom.music.ui.replay.ReplayStoryPage
import kotlinx.coroutines.launch

/** A full first screen of a native YouTube Music radio before AutoPlay tops it up. */
/** How much of an artist page's header scrolls away before the top fade begins. */

@OptIn(ExperimentalMaterial3Api::class)
internal data class ShellState(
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
    val replayEntryId: Long?,
    val replayListState: LazyListState,
    val replayScrolled: Boolean,
    val detailListStates: MutableMap<String, LazyListState>,
    val detailListState: LazyListState,
    val localFolderStates: MutableMap<String, LocalFolderState>,
    val pageStates: androidx.compose.runtime.saveable.SaveableStateHolder,
    val pageKeysSeen: MutableSet<String>,
    val detailScrolled: Boolean,
    val homeLabel: String,
    val playLabel: String,
    val exploreLabel: String,
    val libraryLabel: String,
    val radioLabel: String,
    val searchLabel: String,
    val historyLabel: String,
    val replayLabel: String,
    val queueLabel: String,
    val sharedLinkLabel: String,
    val openedFileLabel: String,
    val tabs: List<BottomTab>,
    val scope: CoroutineScope,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun rememberShellState(
    viewModel: MainViewModel,
    navigator: AppNavigator,
    selectedTab: Int,
    selectedMoodGenre: MoodGenre?,
    route: AppRoute?,
    detail: DetailPage?,
    topDetail: DetailPage?,
    detailStack: List<DetailPage>,
    signedIn: Boolean,
    account: Account?,
    replayLandingPage: ReplayStoryPage,
): ShellState {
    val homeListState = rememberLazyListState()
    val exploreListState = rememberLazyListState()
    val moodGenreListState = rememberLazyListState()
    val libraryListState = rememberLazyListState()
    val historyListState = rememberLazyListState()
    val libraryShowAllGridState = rememberLazyGridState()
    val moodsGridState = rememberLazyGridState()
    val searchListState = rememberLazyListState()
    val mixesListState = rememberLazyListState()
    val currentListState = when (selectedTab) {
        TAB_HOME -> homeListState
        TAB_EXPLORE -> if (selectedMoodGenre == null) exploreListState else moodGenreListState
        TAB_RADIO -> mixesListState
        TAB_LIBRARY -> libraryListState
        else -> searchListState
    }

    val homePull = rememberPullToRefreshState()
    val explorePull = rememberPullToRefreshState()
    val libraryPull = rememberPullToRefreshState()
    val mixesPull = rememberPullToRefreshState()
    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    val currentFeed = when {
        route != null || detail != null -> null
        selectedTab == TAB_HOME -> MainViewModel.Feed.HOME
        selectedTab == TAB_EXPLORE -> MainViewModel.Feed.EXPLORE
        selectedTab == TAB_LIBRARY -> MainViewModel.Feed.LIBRARY
        selectedTab == TAB_RADIO -> MainViewModel.Feed.MIXES
        else -> null
    }
    LaunchedEffect(currentFeed) {
        if (currentFeed == MainViewModel.Feed.HOME) viewModel.onHomeShown()
        if (currentFeed == MainViewModel.Feed.LIBRARY) viewModel.onLibraryShown()
    }
    LaunchedEffect(currentFeed, signedIn, account) {
        if (currentFeed == MainViewModel.Feed.MIXES) viewModel.onMixesShown()
    }

    val currentPull = when (currentFeed) {
        MainViewModel.Feed.HOME -> homePull
        MainViewModel.Feed.EXPLORE -> explorePull
        MainViewModel.Feed.LIBRARY -> libraryPull
        MainViewModel.Feed.MIXES -> mixesPull
        null -> null
    }
    val scrolled by remember(currentListState) {
        derivedStateOf {
            currentListState.firstVisibleItemIndex > 0 ||
                currentListState.firstVisibleItemScrollOffset > 24
        }
    }

    val replayEntryId = navigator.entries.lastOrNull { it.route == AppRoute.Replay }?.id
    val replayListState = remember(replayEntryId, replayLandingPage) { LazyListState() }
    val replayScrolled by remember(replayListState) {
        derivedStateOf {
            replayListState.firstVisibleItemIndex > 0 ||
                replayListState.firstVisibleItemScrollOffset > 24
        }
    }

    val detailListStates = remember { mutableMapOf<String, LazyListState>() }
    val detailListState = topDetail?.browseId?.let { browseId ->
        detailListStates.getOrPut(browseId) { LazyListState() }
    } ?: remember { LazyListState() }
    val localFolderStates = remember { mutableMapOf<String, LocalFolderState>() }
    LaunchedEffect(detailStack.map { it.browseId }) {
        val open = detailStack.mapTo(HashSet()) { it.browseId }
        detailListStates.keys.retainAll(open)
        localFolderStates.keys.retainAll(open)
    }
    val pageStates = rememberSaveableStateHolder()
    val pageKeysSeen = remember { mutableSetOf<String>() }
    val livePageKeys = navigator.entries.map { AppDestination.Route(it).key } +
        detailStack.map { AppDestination.Release(it.browseId).key }
    LaunchedEffect(livePageKeys) {
        val gone = pageKeysSeen.filter { it !in livePageKeys }
        gone.forEach(pageStates::removeState)
        pageKeysSeen.removeAll(gone.toSet())
    }
    val detailTitleDrop = with(LocalDensity.current) { DETAIL_TITLE_DROP.toPx() }
    val detailScrolled by remember(detailListState, detailTitleDrop) {
        derivedStateOf {
            detailListState.firstVisibleItemIndex > 0 ||
                detailListState.firstVisibleItemScrollOffset > detailTitleDrop
        }
    }

    val homeLabel = stringResource(R.string.home)
    val playLabel = stringResource(R.string.play)
    val exploreLabel = stringResource(R.string.explore)
    val libraryLabel = stringResource(R.string.library)
    val radioLabel = stringResource(R.string.radio)
    val searchLabel = stringResource(R.string.search)
    val historyLabel = stringResource(R.string.history)
    val replayLabel = stringResource(R.string.replay)
    val queueLabel = stringResource(R.string.queue)
    val sharedLinkLabel = stringResource(R.string.shared_link)
    val openedFileLabel = stringResource(R.string.opened_file)
    val tabs = remember(homeLabel, exploreLabel, radioLabel, libraryLabel, searchLabel) {
        listOf(
            BottomTab(homeLabel, LilyBloomIcons.Home),
            BottomTab(exploreLabel, LilyBloomIcons.TabExplore),
            BottomTab(radioLabel, LilyBloomIcons.TabRadio),
            BottomTab(libraryLabel, LilyBloomIcons.TabLibrary),
            BottomTab(searchLabel, LilyBloomIcons.TabSearch),
        )
    }

    val scope = rememberCoroutineScope()

    return ShellState(
        homeListState = homeListState,
        exploreListState = exploreListState,
        moodGenreListState = moodGenreListState,
        libraryListState = libraryListState,
        historyListState = historyListState,
        libraryShowAllGridState = libraryShowAllGridState,
        moodsGridState = moodsGridState,
        searchListState = searchListState,
        mixesListState = mixesListState,
        currentListState = currentListState,
        homePull = homePull,
        explorePull = explorePull,
        libraryPull = libraryPull,
        mixesPull = mixesPull,
        refreshing = refreshing,
        currentFeed = currentFeed,
        currentPull = currentPull,
        scrolled = scrolled,
        replayEntryId = replayEntryId,
        replayListState = replayListState,
        replayScrolled = replayScrolled,
        detailListStates = detailListStates,
        detailListState = detailListState,
        localFolderStates = localFolderStates,
        pageStates = pageStates,
        pageKeysSeen = pageKeysSeen,
        detailScrolled = detailScrolled,
        homeLabel = homeLabel,
        playLabel = playLabel,
        exploreLabel = exploreLabel,
        libraryLabel = libraryLabel,
        radioLabel = radioLabel,
        searchLabel = searchLabel,
        historyLabel = historyLabel,
        replayLabel = replayLabel,
        queueLabel = queueLabel,
        sharedLinkLabel = sharedLinkLabel,
        openedFileLabel = openedFileLabel,
        tabs = tabs,
        scope = scope,
    )
}

/** Downloading and the actions that hang off it: the two permission launchers. */
internal data class DownloadActions(
    val onSearchSourceChange: (SearchSource) -> Unit,
    val openLyricVideoStudio: (Song, Long, Long) -> Unit,
    val onLibraryItemClick: (ShelfItem) -> Unit,
    val startDownload: (List<Song>, DownloadTarget?) -> Unit,
    val downloadFromCache: (List<Song>) -> Unit,
    val removeFromCache: (List<Song>) -> Unit,
    val downloadSong: (Song) -> Unit,
    val performQueueBulkAction: suspend (List<Song>, QueueBulkAction) -> Boolean,
)

@Composable
internal fun rememberDownloadActions(
    viewModel: MainViewModel,
    navigator: AppNavigator,
    player: PlayerState,
    controller: MediaController?,
    scope: CoroutineScope,
    showQueueNotice: (String) -> Unit,
    onAddonLeftOut: (Pair<String, SourceRegistry.DownloadExclusion>) -> Unit,
    queuePlaylistSongs: () -> List<Song>?,
    onQueuePlaylistSongsChange: (List<Song>?) -> Unit,
    queuePlaylistCompletion: () -> CompletableDeferred<Boolean>?,
    onQueuePlaylistCompletionChange: (CompletableDeferred<Boolean>?) -> Unit,
): DownloadActions {
    val context = LocalContext.current
    var downloadPending by remember { mutableStateOf<List<Song>>(emptyList()) }
    /** What the pending batch was asked for as, held alongside it for the same reason. */
    var downloadPendingFrom by remember { mutableStateOf<DownloadTarget?>(null) }
    val notifyPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }
    val storagePermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val songs = downloadPending
        val from = downloadPendingFrom
        downloadPending = emptyList()
        downloadPendingFrom = null
        when {
            songs.isEmpty() -> Unit
            granted -> {
                songs.forEach { Downloads.enqueue(context, it, from?.title) }
                if (from != null) Downloads.markRequested(from.id, songs.map { it.videoId })
            }
            else -> Toast
                .makeText(context, context.getString(R.string.storage_required_save), Toast.LENGTH_SHORT)
                .show()
        }
    }
    val mediaPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            viewModel.reloadLocalDetail("local:all")
            viewModel.reloadLocalDetail("local:downloads")
            viewModel.loadLibrarySongs()
        } else {
            Toast.makeText(context, context.getString(R.string.storage_required_read), Toast.LENGTH_SHORT).show()
        }
    }
    val mediaPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    val onSearchSourceChange: (SearchSource) -> Unit = { source ->
        if (source == SearchSource.LIBRARY && !LocalMediaRepository.hasStoragePermission(context)) {
            mediaPermissionLauncher.launch(mediaPermission)
        }
        viewModel.setSearchSource(source)
    }
    val openLyricVideoStudio: (Song, Long, Long) -> Unit = { song, durationMs, positionMs ->
        prefetchLyricVideo(context, listOf(song))
        navigator.push(AppRoute.LyricVideo(song, durationMs, positionMs))
    }
    val onLibraryItemClick: (ShelfItem) -> Unit = { item ->
        item.browseId?.let { id ->
            if (id == SPOTIFY_BROWSE_ID) {
                navigator.push(AppRoute.Spotify)
                return@let
            }
            if (id == POSTER_BROWSE_ID) {
                navigator.push(AppRoute.Poster(player.song))
                viewModel.loadHistory()
                return@let
            }
            if (id == LYRIC_VIDEO_BROWSE_ID) {
                val song = player.song
                if (song != null) {
                    openLyricVideoStudio(
                        song,
                        controller?.duration?.takeIf { it > 0L } ?: song.durationMillis(),
                        controller?.currentPosition?.coerceAtLeast(0L) ?: 0L,
                    )
                } else {
                    Toast.makeText(
                        context,
                        R.string.lyric_video_library_no_song,
                        Toast.LENGTH_SHORT,
                    ).show()
                }
                return@let
            }
            if (id == HISTORY_BROWSE_ID) {
                navigator.push(AppRoute.History)
                viewModel.loadHistory()
                return@let
            }
            if ((id == "local:all" || id == "local:downloads") && !LocalMediaRepository.hasStoragePermission(context)) {
                mediaPermissionLauncher.launch(mediaPermission)
            }
            viewModel.openDetail(
                browseId = id,
                title = item.title,
                subtitle = item.subtitle,
                thumbnailUrl = item.thumbnailUrl,
            )
        }
    }
    val startDownload: (List<Song>, DownloadTarget?) -> Unit = { requested, from ->
        val saved = Downloads.saved.value
        val songs = requested
            .filter { it.videoId !in saved }
            .map { song ->
                val cover = from?.thumbnailUrl
                if (song.thumbnailUrl.isNullOrBlank() && !cover.isNullOrBlank()) {
                    song.copy(thumbnailUrl = cover)
                } else {
                    song
                }
            }
        val blocked = songs.isNotEmpty() && !AppSettings.downloadsAllowedNow &&
            songs.none { Downloads.servableFromCache(it.videoId) }
        if (songs.isNotEmpty() && !blocked) {
            val needsStorage = AppSettings.exportDownloads.value && DownloadStore.needsLegacyPermission() &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE,
                ) != PackageManager.PERMISSION_GRANTED

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }

            if (needsStorage) {
                downloadPending = songs
                downloadPendingFrom = from
                storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            } else {
                songs.forEach { Downloads.enqueue(context, it, from?.title) }
                if (from != null) Downloads.markRequested(from.id, songs.map { it.videoId })
            }
            if (!songs.all { Downloads.servableFromCache(it.videoId) }) {
                SourceRegistry.addonsLeftOutOfDownloads()
                    .firstOrNull { (config, why) -> explainedDownloadExclusions.add("${config.id}:$why") }
                    ?.let { (config, why) -> onAddonLeftOut(config.displayName to why) }
            }
        }
        if (from != null && !blocked) {
            Downloads.rememberCollection(from, requested)
            if (!from.thumbnailUrl.isNullOrBlank()) {
                scope.launch(Dispatchers.IO) {
                    MediaTagger.cacheArtwork(context.applicationContext, from.thumbnailUrl)
                        ?.let { Downloads.rememberCollectionArtwork(from.id, it) }
                }
            }
        }
        when {
            blocked -> Toast.makeText(
                context,
                context.getString(R.string.wifi_only_download_refusal),
                Toast.LENGTH_LONG,
            ).show()
            requested.size > 1 -> {
                val message = if (songs.isEmpty()) {
                    context.getString(R.string.already_downloaded)
                } else {
                    context.resources.getQuantityString(
                        R.plurals.downloading_song_count,
                        songs.size,
                        songs.size,
                    )
                }
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            }
        }
    }
    val downloadFromCache: (List<Song>) -> Unit = { songs ->
        val cleaned = songs.map { it.copy(downloadFormat = null, localDateAddedSeconds = null) }
        Downloads.preferCachedCopy(cleaned.map { it.videoId })
        startDownload(cleaned, null)
    }
    val removedFromCacheMessage = stringResource(R.string.removed_from_cache)
    val removeFromCache: (List<Song>) -> Unit = { songs ->
        scope.launch {
            val removed = songs.sumOf { AudioCache.remove(it.videoId) }
            if (removed > 0) showQueueNotice(removedFromCacheMessage)
        }
    }
    /** One track on its own, which is never a release. */
    val downloadSong: (Song) -> Unit = { song ->
        val withDuration = if (song.durationMillis() <= 0L &&
            player.song?.videoId == song.videoId && player.durationMs > 0L
        ) {
            song.copy(durationText = formatDurationText(player.durationMs))
        } else {
            song
        }
        startDownload(listOf(withDuration), null)
    }

    val performQueueBulkAction: suspend (List<Song>, QueueBulkAction) -> Boolean = { songs, action ->
        try {
            when (action) {
                QueueBulkAction.PLAYLIST -> if (queuePlaylistSongs() != null) false else {
                    val completion = CompletableDeferred<Boolean>()
                    onQueuePlaylistCompletionChange(completion)
                    onQueuePlaylistSongsChange(songs)
                    try {
                        completion.await()
                    } finally {
                        if (queuePlaylistCompletion() === completion) {
                            onQueuePlaylistCompletionChange(null)
                            onQueuePlaylistSongsChange(null)
                        }
                    }
                }
                QueueBulkAction.DOWNLOAD -> {
                    val requested = songs.filter { it.localUri == null }.distinctBy { it.videoId }
                    if (requested.isEmpty()) {
                        Toast.makeText(context, R.string.already_downloaded, Toast.LENGTH_SHORT).show()
                    } else startDownload(requested, null)
                    true
                }
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            Toast.makeText(context, R.string.failed, Toast.LENGTH_SHORT).show()
            false
        }
    }

    return DownloadActions(
        onSearchSourceChange = onSearchSourceChange,
        openLyricVideoStudio = openLyricVideoStudio,
        onLibraryItemClick = onLibraryItemClick,
        startDownload = startDownload,
        downloadFromCache = downloadFromCache,
        removeFromCache = removeFromCache,
        downloadSong = downloadSong,
        performQueueBulkAction = performQueueBulkAction,
    )
}

/** The floating lyrics permission guide, asked for from outside the composition. */
@Composable
internal fun FloatingGuideHost() {
    val context = LocalContext.current
    var showFloatingGuide by remember { mutableStateOf(false) }
    var floatingGuideAwaitingReturn by remember { mutableStateOf(false) }
    var floatingPermissionGranted by remember {
        mutableStateOf(FloatingLyricsController.canDrawOverlays(context))
    }
    val floatingGuideRequested by
        FloatingGuideRequest.pending.collectAsStateWithLifecycle()
    LaunchedEffect(floatingGuideRequested) {
        if (floatingGuideRequested) {
            floatingPermissionGranted =
                FloatingLyricsController.canDrawOverlays(context)
            showFloatingGuide = true
            FloatingGuideRequest.handled()
        }
    }
    val floatingLifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(floatingLifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                floatingPermissionGranted =
                    FloatingLyricsController.onPermissionMaybeGranted(context)
                if (floatingGuideAwaitingReturn) {
                    floatingGuideAwaitingReturn = false
                    if (FloatingLyricsPreferences.isEnabled(context)) {
                        showFloatingGuide = true
                    }
                }
            }
        }
        floatingLifecycleOwner.lifecycle.addObserver(observer)
        onDispose { floatingLifecycleOwner.lifecycle.removeObserver(observer) }
    }
    if (showFloatingGuide) {
        FloatingPermissionPopup(
            permissionGranted = floatingPermissionGranted,
            onOpenSettings = {
                if (floatingPermissionGranted) {
                    showFloatingGuide = false
                } else {
                    showFloatingGuide = false
                    floatingGuideAwaitingReturn = true
                    val opened = runCatching {
                        context.startActivity(
                            FloatingLyricsController.overlaySettingsIntent(context),
                        )
                    }.isSuccess
                    if (!opened) {
                        floatingGuideAwaitingReturn = false
                        showFloatingGuide = true
                    }
                }
            },
            onDismiss = {
                showFloatingGuide = false
                floatingGuideAwaitingReturn = false
            },
        )
    }
}

/** Links from outside the app: a YouTube Music link tapped elsewhere. */
@Composable
internal fun ExternalLinksHost(
    controller: MediaController?,
    viewModel: MainViewModel,
    navigator: AppNavigator,
    dismissPlayer: () -> Unit,
    playRadio: (Song, QueueSource) -> Unit,
    playFrom: (List<Song>, Int, QueueSource) -> Unit,
    sharedLinkLabel: String,
    searchLabel: String,
    openedFileLabel: String,
    onOpenSearchTab: () -> Unit,
    onShowNowPlaying: () -> Unit,
) {
    val context = LocalContext.current
    /** A YouTube Music link tapped elsewhere on the device. */
    val linkRequest by MusicLink.pending.collectAsStateWithLifecycle()
    LaunchedEffect(linkRequest, controller) {
        val request = linkRequest ?: return@LaunchedEffect
        val session = controller ?: return@LaunchedEffect
        when (request) {
            is LinkRequest.Track -> {
                val song = YtMusicRepository.trackLinks(request.videoId).getOrNull()
                if (song == null) {
                    Toast.makeText(
                        context,
                        context.getString(R.string.couldnt_open_link),
                        Toast.LENGTH_SHORT,
                    ).show()
                } else {
                    playRadio(
                        song,
                        QueueSource(sharedLinkLabel, PlaybackSourceType.SHARED_LINK, song.videoId),
                    )
                }
            }
            is LinkRequest.Page -> {
                dismissPlayer()
                viewModel.openDetail(request.browseId, title = "")
            }
            is LinkRequest.Search -> {
                val songs = if (!request.play) null else {
                    YtMusicRepository.search(request.query, SearchFilter.SONGS).getOrNull()
                        ?.filterIsInstance<SearchResult.Track>()
                }
                val top = songs?.firstOrNull()?.song
                if (top != null) {
                    playRadio(top, QueueSource(searchLabel, PlaybackSourceType.SEARCH))
                } else {
                    dismissPlayer()
                    navigator.clear()
                    onOpenSearchTab()
                    viewModel.searchFor(request.query)
                }
            }
            LinkRequest.Resume -> if (session.mediaItemCount > 0) session.play()
            is LinkRequest.LocalFile -> {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        request.uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                }
                val song = LocalMediaRepository.songFromUri(context, request.uri)
                playFrom(
                    listOf(song),
                    0,
                    QueueSource(openedFileLabel, PlaybackSourceType.SHARED_LINK, song.localUri),
                )
                onShowNowPlaying()
            }
        }
        MusicLink.handled()
    }
}
