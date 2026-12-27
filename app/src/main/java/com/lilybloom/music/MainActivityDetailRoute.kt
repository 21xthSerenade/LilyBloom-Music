package com.lilybloom.music

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.model.BrowseType
import com.lilybloom.music.data.model.DetailPage
import com.lilybloom.music.data.LocalGroup
import com.lilybloom.music.data.model.HomeShelf
import com.lilybloom.music.data.model.LibraryState
import com.lilybloom.music.download.SavedCollection
import com.lilybloom.music.playback.PlayerState
import com.lilybloom.music.data.model.PlaybackSourceType
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.UiState
import com.lilybloom.music.data.model.UserPlaylist
import kotlinx.coroutines.CoroutineScope
import com.lilybloom.music.data.model.durationMillis
import com.lilybloom.music.ui.navigation.AppRoute
import com.lilybloom.music.ui.screens.CACHE_FOLDER_BROWSE_ID
import com.lilybloom.music.playback.QueueShuffle
import com.lilybloom.music.playback.QueueSource
import com.lilybloom.music.playback.cast.CastController
import com.lilybloom.music.playback.contextEntryKey
import com.lilybloom.music.download.Downloads
import com.lilybloom.music.ui.components.BrowseTarget
import com.lilybloom.music.data.PlaylistCoverStore
import com.lilybloom.music.ui.components.ReorderPlaylistPage
import com.lilybloom.music.ui.MainViewModel
import com.lilybloom.music.ui.navigation.AppNavigator
import com.lilybloom.music.ui.screens.DetailScreen
import com.lilybloom.music.ui.screens.LocalFolder
import com.lilybloom.music.ui.screens.LocalFolderState
import com.lilybloom.music.ui.screens.LocalFolderTab
import com.lilybloom.music.data.settings.LibraryViewType
import com.lilybloom.music.data.settings.LocalMusicSort
import com.lilybloom.music.data.settings.SongSort
import kotlinx.coroutines.launch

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
            viewModel.openDetail(id, name, context.getString(R.string.artist), null, BrowseType.ARTIST)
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
