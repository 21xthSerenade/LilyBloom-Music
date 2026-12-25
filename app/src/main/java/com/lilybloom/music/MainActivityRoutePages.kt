package com.lilybloom.music

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material.icons.rounded.History
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lilybloom.music.auth.WebSessionMode
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.model.Account
import com.lilybloom.music.data.model.BrowseType
import com.lilybloom.music.data.model.DetailPage
import com.lilybloom.music.data.LocalGroup
import com.lilybloom.music.data.model.HomeShelf
import com.lilybloom.music.data.model.LibraryState
import com.lilybloom.music.data.stats.ReplayPeriod
import com.lilybloom.music.download.SavedCollection
import com.lilybloom.music.playback.PlayerState
import com.lilybloom.music.data.model.LikeStatus
import com.lilybloom.music.data.model.PlaybackSourceType
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.UiState
import com.lilybloom.music.data.model.UserPlaylist
import kotlinx.coroutines.CoroutineScope
import com.lilybloom.music.data.model.durationMillis
import com.lilybloom.music.data.settings.BitPerfectMode
import com.lilybloom.music.ui.navigation.AppRoute
import com.lilybloom.music.ui.lyricvideo.LyricVideoScreen
import com.lilybloom.music.ui.poster.PosterScreen
import com.lilybloom.music.ui.screens.EqualizerPresetPage
import com.lilybloom.music.ui.screens.SettingsChoicePage
import com.lilybloom.music.ui.screens.WearOsScreen
import com.lilybloom.music.ui.screens.DriveBackupScreen
import com.lilybloom.music.ui.screens.DriveDevicesScreen
import com.lilybloom.music.ui.screens.DriveBackupAlerts
import com.lilybloom.music.ui.screens.AccountAndScrobblingScreen
import com.lilybloom.music.ui.screens.DiscordDialog
import com.lilybloom.music.ui.screens.DiscordScreen
import com.lilybloom.music.ui.screens.EqualizerScreen
import com.lilybloom.music.ui.screens.HistoryScreen
import com.lilybloom.music.ui.screens.CACHE_FOLDER_BROWSE_ID
import com.lilybloom.music.ui.screens.HISTORY_BROWSE_ID
import com.lilybloom.music.ui.screens.ListenTogetherScreen
import com.lilybloom.music.ui.screens.SettingsCategory
import com.lilybloom.music.ui.screens.SettingsScreen
import com.lilybloom.music.ui.screens.SourcesScreen
import com.lilybloom.music.ui.screens.SpotifyLibraryScreen
import com.lilybloom.music.data.spotify.SPOTIFY_PAGE_PREFIX
import com.lilybloom.music.playback.QueueShuffle
import com.lilybloom.music.playback.QueueSource
import com.lilybloom.music.playback.cast.CastController
import com.lilybloom.music.playback.contextEntryKey
import com.lilybloom.music.download.Downloads
import com.lilybloom.music.ui.components.BrowseTarget
import com.lilybloom.music.ui.components.DownloadManagerPage
import com.lilybloom.music.data.PlaylistCoverStore
import com.lilybloom.music.ui.components.withPlaylistCovers
import com.lilybloom.music.ui.components.ReorderPlaylistPage
import com.lilybloom.music.ui.MainViewModel
import com.lilybloom.music.ui.navigation.AppNavigator
import com.lilybloom.music.data.sources.SourceConfig
import com.lilybloom.music.ui.components.topBarHeight
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.model.TopPickMood
import com.lilybloom.music.ui.screens.MoodGridPage
import com.lilybloom.music.ui.screens.DetailScreen
import com.lilybloom.music.ui.screens.LocalFolder
import com.lilybloom.music.ui.screens.LocalFolderState
import com.lilybloom.music.ui.screens.LocalFolderTab
import com.lilybloom.music.data.settings.LibraryViewType
import com.lilybloom.music.data.settings.LocalMusicSort
import com.lilybloom.music.ui.screens.LibraryGridPage
import com.lilybloom.music.data.settings.SongSort
import com.lilybloom.music.ui.replay.ReplayScreen
import com.lilybloom.music.ui.replay.ReplayStoryPage
import com.lilybloom.music.ui.replay.ReplayState
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.launch

/** History, library show-all, moods, Replay, Spotify. */
@Composable
internal fun LibraryRoutesPage(
    pageRoute: AppRoute?,
    darkTheme: Boolean,
    auroraSongColors: List<Color>,
    reducePlayerMotion: Boolean,
    showNowPlaying: Boolean,
    appForeground: Boolean,
    historyState: UiState<List<Song>>,
    historyListState: LazyListState,
    player: PlayerState,
    historyLabel: String,
    onMenuFromHistory: () -> Unit,
    openSongMenu: (Song) -> Unit,
    onSongSwipe: (Song) -> Unit,
    viewModel: MainViewModel,
    libraryShowAllGridState: LazyGridState,
    onLibraryItemClick: (ShelfItem) -> Unit,
    onBrowseLongPress: (ShelfItem) -> Unit,
    onCreatingPlaylist: () -> Unit,
    moodsGridState: LazyGridState,
    playMood: (TopPickMood, String) -> Unit,
    replay: ReplayState,
    account: Account?,
    setReplayPeriod: (ReplayPeriod) -> Unit,
    onReplayStoryChange: (ReplayStoryPage?) -> Unit,
    playRadio: (Song, QueueSource) -> Unit,
    replayLabel: String,
    openByName: (String?, String, String?, BrowseType, String?) -> Unit,
    onReplaySharePageChange: (ReplayStoryPage?) -> Unit,
    onShowReplayShare: () -> Unit,
    replayListState: LazyListState,
    replayLandingPage: ReplayStoryPage,
    onShowSpotifyLogin: () -> Unit,
    onShowSpotifyCanvasAuth: () -> Unit,
    onShowDiscordLogin: () -> Unit,
    onDiscordDialogChange: (DiscordDialog?) -> Unit,
    signedIn: Boolean,
    selectedChannelName: String?,
    navigator: AppNavigator,
    onWebSessionChange: (WebSessionMode?) -> Unit,
    onShowAccountSelector: () -> Unit,
    onShowListenBrainzLogin: () -> Unit,
    onShowLastfmLogin: () -> Unit,
    onShowResonanceLogin: () -> Unit,
    onShowWebDavEditor: () -> Unit,
    onShowSmbEditor: () -> Unit,
    playFrom: (List<Song>, Int, QueueSource) -> Unit,
    onCollectionImageMenu: (ShelfItem) -> Unit,
    contentPadding: PaddingValues,
) {
    val context = LocalContext.current
    val listPadding = contentPadding
    if (pageRoute == AppRoute.History) {
        // Outer content already draws the ambient background.
        Box(Modifier.fillMaxSize()) {
        HistoryScreen(
            state = historyState,
            listState = historyListState,
            currentSong = player.song,
            isPlaying = player.isPlaying,
            onSongClick = { songs, index ->
                playFrom(songs, index, QueueSource(historyLabel, PlaybackSourceType.HISTORY))
            },
            onSongLongPress = { song ->
                onMenuFromHistory()
                openSongMenu(song)
            },
            onSongSwipe = onSongSwipe,
            onPlay = { songs ->
                if (songs.isNotEmpty()) {
                    QueueShuffle.disableForNextQueue()
                    playFrom(songs, 0, QueueSource(historyLabel, PlaybackSourceType.HISTORY))
                }
            },
            onShuffle = { songs ->
                if (songs.isNotEmpty()) {
                    QueueShuffle.enableForNextQueue()
                    playFrom(
                        songs, songs.indices.random(),
                        QueueSource(historyLabel, PlaybackSourceType.HISTORY),
                    )
                }
            },
            onArtistClick = { id, name ->
                openByName(id, name, null, BrowseType.ARTIST, null)
            },
            onCollectionImageMenu = {
                onCollectionImageMenu(
                    ShelfItem(
                        title = historyLabel,
                        subtitle = context.getString(R.string.listening_history),
                        thumbnailUrl = null,
                        videoId = null,
                        browseId = HISTORY_BROWSE_ID,
                    ),
                )
            },
            contentPadding = listPadding,
        )
        }
    } else if (pageRoute is AppRoute.LibraryShowAll) {
        val coverVersions by PlaylistCoverStore.versions.collectAsStateWithLifecycle()
        val shelfWithCovers = remember(pageRoute.shelf, coverVersions) {
            pageRoute.shelf.withPlaylistCovers()
        }
        shelfWithCovers.let { shelf ->
            LibraryGridPage(
                shelf = shelf,
                gridState = libraryShowAllGridState,
                onItemClick = onLibraryItemClick,
                onItemLongPress = onBrowseLongPress,
                onNewPlaylist = if (shelf.title == YtMusicRepository.PLAYLISTS_SHELF) {
                    { onCreatingPlaylist() }
                } else {
                    null
                },
                contentPadding = listPadding,
            )
        }
    } else if (pageRoute == AppRoute.Moods) {
        MoodGridPage(
            gridState = moodsGridState,
            onClick = playMood,
            contentPadding = listPadding,
        )
    } else if (pageRoute == AppRoute.Replay) {
        ReplayScreen(
            state = replay,
            holder = account?.name.orEmpty(),
            onPeriodChange = setReplayPeriod,
            onOpenStory = { onReplayStoryChange(it) },
            onPlaySong = { song ->
                playRadio(song, QueueSource(replayLabel, PlaybackSourceType.REPLAY))
            },
            onOpenArtist = { id, name ->
                openByName(id, name, null, BrowseType.ARTIST, null)
            },
            onOpenAlbum = { id, title, artist, art ->
                openByName(id, title, artist, BrowseType.ALBUM, art)
            },
            onShare = {
                onReplaySharePageChange(null)
                onShowReplayShare()
            },
            contentPadding = listPadding,
            listState = replayListState,
            landingPage = replayLandingPage,
        )
    } else if (pageRoute == AppRoute.Spotify) {
        SpotifyLibraryScreen(
            onOpenPlaylist = { playlist ->
                viewModel.openDetail(
                    browseId = SPOTIFY_PAGE_PREFIX + playlist.id,
                    title = playlist.name,
                    subtitle = playlist.owner ?: context.getString(R.string.spotify),
                    thumbnailUrl = playlist.imageUrl,
                    type = BrowseType.PLAYLIST,
                )
            },
            onOpenLogin = { onShowSpotifyLogin() },
            onOpenTokenSetup = { onShowSpotifyCanvasAuth() },
            contentPadding = listPadding,
        )
    } else if (pageRoute == AppRoute.Discord) {
        DiscordScreen(
            song = player.song,
            positionMs = player.position.positionMs,
            durationMs = player.durationMs,
            onOpenLogin = { onShowDiscordLogin() },
            onOpenDialog = { onDiscordDialogChange(it) },
            contentPadding = listPadding,
        )
    } else if (pageRoute == AppRoute.AccountScrobbling) {
        val libraryState by viewModel.library.collectAsStateWithLifecycle()
        val likeStatuses by viewModel.likeStatuses.collectAsStateWithLifecycle()
        val accountPlaylists by viewModel.playlists.collectAsStateWithLifecycle()
        val accountPlaylistsLoading by viewModel.playlistsLoading.collectAsStateWithLifecycle()
        AccountAndScrobblingScreen(
            signedIn = signedIn,
            account = account,
            channelName = selectedChannelName,
            likedCount = when {
                !signedIn -> 0
                libraryState is UiState.Success ->
                    likeStatuses.values.count { it == LikeStatus.LIKE }
                else -> null
            },
            playlistCount = when {
                !signedIn -> 0
                accountPlaylistsLoading && accountPlaylists.isEmpty() -> null
                else -> accountPlaylists.size
            },
            onSignIn = {
                navigator.clear()
                onWebSessionChange(WebSessionMode.SIGN_IN)
            },
            onSwitchChannel = {
                viewModel.loadChannels()
                onShowAccountSelector()
            },
            onSignOut = { viewModel.signOut() },
            onOpenListenBrainzLogin = { onShowListenBrainzLogin() },
            onOpenLastfmLogin = { onShowLastfmLogin() },
            onOpenResonanceLogin = { onShowResonanceLogin() },
            onOpenDiscord = { navigator.push(AppRoute.Discord) },
            onOpenSpotify = { navigator.push(AppRoute.Spotify) },
            onOpenWebDav = onShowWebDavEditor,
            onOpenSmb = onShowSmbEditor,
            contentPadding = listPadding,
        )
    }
}

/** A release page — album, artist, playlist or device folder — with its reorder list. */
@Composable
internal fun DetailRoutePage(
    page: DetailPage,
    onCollectionImageMenu: (ShelfItem) -> Unit,
    savedCollections: Map<String, SavedCollection>,
    localFolderStates: MutableMap<String, LocalFolderState>,
    folderSortOf: (String) -> LocalMusicSort,
    folderViewTypeOf: (String) -> LibraryViewType,
    viewModel: MainViewModel,
    openBrowseMenu: (BrowseTarget) -> Unit,
    scope: CoroutineScope,
    webdavUrl: String,
    uploadToWebDav: (List<Song>) -> Unit,
    downloadFromCache: (List<Song>) -> Unit,
    removeFromCache: (List<Song>) -> Unit,
    offlinePlaylistGroups: List<LocalGroup>,
    onCreatingOfflinePlaylist: () -> Unit,
    refusedByHost: () -> Boolean,
    playFrom: (List<Song>, Int, QueueSource, Boolean, String?) -> Unit,
    reorderTarget: UserPlaylist?,
    onReorderTargetChange: (UserPlaylist?) -> Unit,
    player: PlayerState,
    pageDetailListState: LazyListState,
    detailActiveShelf: HomeShelf?,
    navigator: AppNavigator,
    openSongMenu: (Song) -> Unit,
    onSongSwipe: (Song) -> Unit,
    playRadio: (Song, QueueSource) -> Unit,
    shelfSong: (ShelfItem) -> Song?,
    onShelfLongPress: (ShelfItem) -> Unit,
    detailSearching: Boolean,
    detail: DetailPage?,
    onDetailSearchingChange: (Boolean) -> Unit,
    signedIn: Boolean,
    releaseLibrary: Map<String, LibraryState>,
    songSort: SongSort,
    openLyricVideoStudio: (Song, Long, Long) -> Unit,
    reorderEntries: UiState<List<Song>>,
    reorderSaving: Boolean,
    onReorderSavingChange: (Boolean) -> Unit,
    showQueueNotice: (String) -> Unit,
    contentPadding: PaddingValues,
) {
    val context = LocalContext.current
    val listPadding = contentPadding
    val folder = if (page.browseId.isDeviceFolder()) {
        val isDownloads = page.browseId == "local:downloads"
        val isCache = page.browseId == CACHE_FOLDER_BROWSE_ID
        val isDevice = page.browseId == "local:all"
        val folderSongs = (page.songs as? UiState.Success)?.data.orEmpty()
        val downloadCollections = remember(folderSongs, savedCollections, isDownloads) {
            if (isDownloads) Downloads.collectionsAmong(folderSongs) else emptyList()
        }
        LocalFolder(
            state = localFolderStates.getOrPut(page.browseId) { LocalFolderState() },
            sort = folderSortOf(page.browseId),
            viewType = folderViewTypeOf(page.browseId),
            collections = downloadCollections,
            selectable = isDownloads || isCache,
            onOpenGroup = viewModel::openLocalGroup,
            onGroupLongPress = { group ->
                openBrowseMenu(
                    BrowseTarget(
                        browseId = group.browseId,
                        title = group.title,
                        subtitle = group.subtitle,
                        thumbnailUrl = group.thumbnailUrl,
                        type = group.type,
                        songs = group.songs,
                        downloadId = group.downloadId,
                    ),
                )
            },
            onDelete = if (isDownloads) {
                { selected ->
                    scope.launch {
                        selected.forEach { song -> Downloads.delete(context, song.videoId) }
                    }
                }
            } else {
                null
            },
            onUpload = if (isDownloads &&
                com.lilybloom.music.data.webdav.WebDavConfig.isConfigured(webdavUrl)
            ) {
                { selected -> uploadToWebDav(selected) }
            } else {
                null
            },
            onDownload = if (isCache) downloadFromCache else null,
            onRemoveFromCache = if (isCache) removeFromCache else null,
            tabs = when {
                isDevice -> LocalFolderTab.DEVICE
                isCache -> LocalFolderTab.CACHE
                else -> LocalFolderTab.BASIC
            },
            playlists = if (isDevice) offlinePlaylistGroups else emptyList(),
            onCreatePlaylist = if (isDevice) ({ onCreatingOfflinePlaylist() }) else null,
        )
    } else {
        null
    }
    val withAlbum: (Song) -> Song = { song ->
        if (page.type == BrowseType.ALBUM) {
            song.copy(albumName = song.albumName ?: page.title)
        } else {
            song
        }
    }
    fun playDetailSongs(songs: List<Song>, index: Int) {
        if (ListenTogether.state.value.controlsLocked) {
            refusedByHost()
            return
        }
        val source = QueueSource(
            page.title,
            PlaybackSourceType.BROWSE,
            page.browseId,
        )
        val selected = songs.getOrNull(index)
        val pageKeys =
            (page.songs as? UiState.Success)?.data.orEmpty().map { it.contextEntryKey() }
        val pageSongKeys = pageKeys.toHashSet()
        val useBounded =
            (page.type == BrowseType.ALBUM || page.type == BrowseType.PLAYLIST) &&
                selected?.contextEntryKey()?.let(pageSongKeys::contains) == true &&
                inPageOrder(songs.map { it.contextEntryKey() }, pageKeys) &&
                !CastController.state.value.casting
        val latestPage = if (useBounded) {
            viewModel.takePlaybackContext(page.browseId)
        } else {
            null
        }
        val latestSongs = latestPage
            ?.let { (it.songs as? UiState.Success)?.data.orEmpty() }
            ?.map(withAlbum)
            ?.takeIf { it.isNotEmpty() }
        val queue = latestSongs ?: songs.map(withAlbum)
        if (queue.isEmpty()) return
        val queueIndex = selected?.let { tapped ->
            queue.indexOfFirst { it.contextEntryKey() == tapped.contextEntryKey() }
        }?.takeIf { it >= 0 } ?: index
        playFrom(
            queue,
            queueIndex.coerceIn(queue.indices),
            source,
            useBounded,
            latestPage?.continuation ?: page.continuation,
        )
    }
    val reordering = reorderTarget?.takeIf { it.browseId == page.browseId }
    val coverVersions by PlaylistCoverStore.versions.collectAsStateWithLifecycle()
    val pageWithCover = remember(page, coverVersions) {
        page.copy(
            thumbnailUrl = PlaylistCoverStore.modelFor(page.browseId, page.thumbnailUrl),
        )
    }
    DetailScreen(
        page = pageWithCover,
        onCollectionImageMenu = if (page.browseId in PlaylistCoverStore.LIBRARY_CARD_IDS) {
            {
                onCollectionImageMenu(
                    ShelfItem(
                        title = page.title,
                        subtitle = page.subtitle,
                        thumbnailUrl = null,
                        videoId = null,
                        browseId = page.browseId,
                    ),
                )
            }
        } else {
            null
        },
        currentSong = player.song,
        isPlaying = player.isPlaying,
        listState = pageDetailListState,
        activeShelf = detailActiveShelf,
        onActiveShelfChange = { shelf ->
            if (shelf != null) navigator.push(AppRoute.ArtistShelf(page.browseId, shelf))
            else navigator.pop()
        },
        onSongClick = ::playDetailSongs,
        onSongLongPress = { openSongMenu(withAlbum(it)) },
        onSongSwipe = { onSongSwipe(withAlbum(it)) },
        onPlay = { songs ->
            if (songs.isNotEmpty()) {
                QueueShuffle.disableForNextQueue()
                playDetailSongs(songs, 0)
            }
        },
        onShuffle = { songs ->
            if (songs.isNotEmpty()) {
                QueueShuffle.enableForNextQueue()
                playDetailSongs(songs, songs.indices.random())
            }
        },
        onSectionItemClick = { item ->
            val video = shelfSong(item)?.takeIf { item.browseId == null }
            if (video != null) {
                playRadio(video, QueueSource(page.title, PlaybackSourceType.BROWSE, page.browseId))
            } else {
                item.browseId?.let { id ->
                    viewModel.openDetail(
                        browseId = id,
                        title = item.title,
                        subtitle = item.subtitle,
                        thumbnailUrl = item.thumbnailUrl,
                        type = BrowseType.ALBUM,
                    )
                }
            }
        },
        onSectionItemLongPress = onShelfLongPress,
        searching = detailSearching && page.browseId == detail?.browseId,
        onSearchingChange = { onDetailSearchingChange(it) },
        onArtistClick = { id, name ->
            viewModel.openDetail(id, name, "Artist", null, BrowseType.ARTIST)
        },
        onAddSuggested = { song -> viewModel.addSuggestedSong(page.browseId, song) },
        onToggleLibrary = if (signedIn) {
            { viewModel.toggleLibrary(page.browseId) }
        } else {
            null
        },
        onToggleSubscription = if (signedIn) {
            { viewModel.toggleSubscription(page.browseId) }
        } else {
            null
        },
        releaseLibrary = releaseLibrary,
        onLoadReleaseLibrary = viewModel::loadReleaseLibrary,
        onToggleReleaseLibrary = if (signedIn) {
            viewModel::toggleReleaseLibrary
        } else {
            null
        },
        songSort = songSort,
        folder = folder,
        onOpenPoster = { picked ->
            navigator.push(AppRoute.Poster(seeds = picked))
            viewModel.loadHistory()
        },
        onOpenLyricVideo = { picked ->
            openLyricVideoStudio(picked, picked.durationMillis(), 0L)
        },
        contentPadding = listPadding,
        reorder = if (reordering != null) {
            { palette ->
                ReorderPlaylistPage(
                    playlist = reordering,
                    entries = reorderEntries,
                    saving = reorderSaving,
                    palette = palette,
                    contentPadding = PaddingValues(
                        bottom = listPadding.calculateBottomPadding(),
                    ),
                    onClose = { onReorderTargetChange(null) },
                    onSave = { reordered ->
                        val original = (reorderEntries as? UiState.Success)?.data.orEmpty()
                        onReorderSavingChange(true)
                        viewModel.reorderPlaylist(reordering, original, reordered) { saved ->
                            onReorderSavingChange(false)
                            showQueueNotice(
                                context.getString(
                                    if (saved) R.string.playlist_reordered else R.string.reorder_failed,
                                ),
                            )
                            if (saved && reorderTarget == reordering) onReorderTargetChange(null)
                        }
                    },
                )
            }
        } else {
            null
        },
    )
}


/** Sources, downloads, Wear OS, Drive backup and Listen Together routes. */
@Composable
internal fun ServiceRoutesPage(
    pageRoute: AppRoute,
    navigator: AppNavigator,
    signedIn: Boolean,
    activeJamInviteCode: String?,
    activeJamInviteServer: String?,
    driveAlerts: DriveBackupAlerts,
    contentPadding: PaddingValues,
    onEditingSource: (SourceConfig?) -> Unit,
    onChoosingSourceQuality: (SourceConfig?) -> Unit,
    onEditingSourceProxy: (SourceConfig?) -> Unit,
    onShowWebDavEditor: () -> Unit,
    onShowSmbEditor: () -> Unit,
    onConfirmJioSaavn: () -> Unit,
    onInviteHandled: () -> Unit,
    onWebSessionChange: (WebSessionMode?) -> Unit,
    onEditingPartyServer: () -> Unit,
) {
    if (pageRoute == AppRoute.Sources) {
        SourcesScreen(
            contentPadding = contentPadding,
            onEditSource = onEditingSource,
            onChooseSourceQuality = onChoosingSourceQuality,
            onEditSourceProxy = onEditingSourceProxy,
            onEditWebDav = onShowWebDavEditor,
            onEditSmb = onShowSmbEditor,
            onConfirmJioSaavn = onConfirmJioSaavn,
        )
    } else if (pageRoute == AppRoute.Downloads) {
        DownloadManagerPage(
            onCleared = { navigator.pop() },
            contentPadding = contentPadding,
        )
    } else if (pageRoute == AppRoute.WearOs) {
        WearOsScreen(contentPadding = contentPadding)
    } else if (pageRoute == AppRoute.DriveBackup) {
        DriveBackupScreen(
            contentPadding = contentPadding,
            onOpenDevices = { navigator.push(AppRoute.DriveDevices) },
            onConfirmDisconnect = { driveAlerts.disconnect = true },
            onConfirmRemove = { driveAlerts.remove = it },
            onRename = { driveAlerts.renaming = it },
        )
    } else if (pageRoute == AppRoute.DriveDevices) {
        DriveDevicesScreen(
            contentPadding = contentPadding,
            onConfirmRestore = { driveAlerts.restore = it },
            onDone = { navigator.pop() },
        )
    } else if (pageRoute == AppRoute.ListenTogether) {
        ListenTogetherScreen(
            signedIn = signedIn,
            inviteCode = activeJamInviteCode,
            inviteServer = activeJamInviteServer,
            onInviteHandled = onInviteHandled,
            onSignIn = {
                navigator.clear()
                onWebSessionChange(WebSessionMode.SIGN_IN)
            },
            onBack = { navigator.pop() },
            contentPadding = contentPadding,
            onEditServer = onEditingPartyServer,
        )
    }
}

/** Poster, lyric-video, equalizer and settings-choice routes. */
@Composable
internal fun StudioRoutesPage(
    pageRoute: AppRoute,
    playerSong: Song?,
    recent: List<Song>,
    library: List<Song>,
    hazeState: HazeState,
    navigator: AppNavigator,
    contentPadding: PaddingValues,
    onConfirmBitPerfect: (BitPerfectMode) -> Unit,
) {
    if (pageRoute is AppRoute.Poster) {
        PosterScreen(
            seed = pageRoute.seed ?: playerSong,
            seeds = pageRoute.seeds,
            recent = recent,
            library = library,
            // The studio is full-screen: no room is reserved under it for the tab bar and mini
            // player, which are not drawn while it is up — that reserved band was the empty block
            // cutting the export and share buttons off.
            contentPadding = PaddingValues(
                top = topBarHeight() + 4.dp,
                bottom = WindowInsets.navigationBars
                    .asPaddingValues()
                    .calculateBottomPadding(),
            ),
        )
    } else if (pageRoute is AppRoute.LyricVideo) {
        LyricVideoScreen(
            song = pageRoute.song,
            durationMs = pageRoute.durationMs,
            positionMs = pageRoute.positionMs,
            hazeState = hazeState,
            contentPadding = PaddingValues(
                top = topBarHeight() + 4.dp,
            ),
            onClose = { navigator.pop() },
        )
    } else if (pageRoute == AppRoute.Equalizer) {
        EqualizerScreen(
            contentPadding = contentPadding,
            onOpenPresets = { navigator.push(AppRoute.EqualizerPresets) },
        )
    } else if (pageRoute == AppRoute.EqualizerPresets) {
        EqualizerPresetPage(
            onChosen = { navigator.pop() },
            contentPadding = contentPadding,
        )
    } else if (pageRoute is AppRoute.SettingsChoice) {
        SettingsChoicePage(
            choice = pageRoute.choice,
            onChosen = { navigator.pop() },
            onConfirmBitPerfect = onConfirmBitPerfect,
            contentPadding = contentPadding,
        )
    }
}

/** Next registered Appearance sub-page back handler, or null when cleared. */
internal fun nextAppearanceBack(
    current: Pair<Any, () -> Boolean>?,
    token: Any,
    handler: (() -> Boolean)?,
): Pair<Any, () -> Boolean>? = when {
    handler != null -> token to handler
    current?.first == token -> null
    else -> current
}

/** The Settings route, main page and category pages alike. */
@Composable
internal fun SettingsRoutePage(
    section: SettingsCategory?,
    navigator: AppNavigator,
    viewModel: MainViewModel,
    windowWidth: Dp,
    signedIn: Boolean,
    account: Account?,
    contentPadding: PaddingValues,
    onAppearanceSubPageBackChange: (Any, (() -> Boolean)?) -> Unit,
    onWebSessionChange: (WebSessionMode?) -> Unit,
    onReplayLandingPageChange: (ReplayStoryPage) -> Unit,
    onShowLyricsSources: () -> Unit,
    onShowHomeLayoutEditor: () -> Unit,
    onShowTranslationLanguage: () -> Unit,
    onShowSpotifyCanvasAuth: () -> Unit,
    onShowAppLanguage: () -> Unit,
    onEditingSignatureApi: () -> Unit,
    onShowProxyEditor: () -> Unit,
    onConfirmBitPerfect: (BitPerfectMode) -> Unit,
    onConfirmFixedVolume: () -> Unit,
) {
    SettingsScreen(
        section = section,
        onOpenSection = { navigator.push(AppRoute.SettingsSection(it)) },
        onAppearanceSubPageBackChange = onAppearanceSubPageBackChange,
        onOpenChoice = { navigator.push(AppRoute.SettingsChoice(it)) },
        windowWidth = windowWidth,
        signedIn = signedIn,
        account = account,
        onSignIn = {
            navigator.clear()
            onWebSessionChange(WebSessionMode.SIGN_IN)
        },
        onSignOut = { viewModel.signOut() },
        onAccountScrobbling = { navigator.push(AppRoute.AccountScrobbling) },
        onEqualizer = { navigator.push(AppRoute.Equalizer) },
        onOpenReplay = {
            onReplayLandingPageChange(ReplayStoryPage.INTRO)
            navigator.push(AppRoute.Replay)
        },
        onDriveBackup = { navigator.push(AppRoute.DriveBackup) },
        onLyricsSources = onShowLyricsSources,
        onCustomizeHome = onShowHomeLayoutEditor,
        onTranslationLanguage = onShowTranslationLanguage,
        onSources = { navigator.push(AppRoute.Sources) },
        onListenTogether = { navigator.push(AppRoute.ListenTogether) },
        onWearOs = { navigator.push(AppRoute.WearOs) },
        onSpotifyCanvasAuth = onShowSpotifyCanvasAuth,
        onAppLanguage = onShowAppLanguage,
        onEditSignatureApi = onEditingSignatureApi,
        onEditProxy = onShowProxyEditor,
        onConfirmBitPerfect = onConfirmBitPerfect,
        onConfirmFixedVolume = onConfirmFixedVolume,
        contentPadding = contentPadding,
    )
}
