package com.lilybloom.music.ui.screens


import com.lilybloom.music.ui.components.LilyMotion
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import com.lilybloom.music.data.model.LibraryState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import androidx.compose.material.icons.rounded.Album
import com.lilybloom.music.data.sortedForLibrary
import com.lilybloom.music.data.useTrackTags
import com.lilybloom.music.ui.components.MenuAnchor
import com.lilybloom.music.data.canvas.AppleArtistArtRepository
import com.lilybloom.music.data.canvas.appleCatalogue
import com.lilybloom.music.data.canvas.ArtistSignature
import com.lilybloom.music.data.canvas.ArtistSignatureRepository
import com.lilybloom.music.data.canvas.keyColors
import com.lilybloom.music.data.canvas.CanvasArtwork
import com.lilybloom.music.data.canvas.CanvasSource
import com.lilybloom.music.data.canvas.CanvasRepository
import com.lilybloom.music.data.model.BrowseType
import com.lilybloom.music.data.model.DetailPage
import com.lilybloom.music.data.model.ROW_ART_PX
import com.lilybloom.music.data.model.HomeShelf
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.settings.SongSort
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.isUnresolvedSpotify
import com.lilybloom.music.data.model.UiState
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.components.MessageState
import com.lilybloom.music.ui.components.PAGE_GUTTER
import com.lilybloom.music.ui.components.libraryGrid
import com.lilybloom.music.ui.components.detailSkeleton
import com.lilybloom.music.ui.components.topBarContentPadding
import com.lilybloom.music.ui.theme.ArtworkPalette
import com.lilybloom.music.ui.theme.rememberArtworkPalette
import com.lilybloom.music.data.ArtworkPrefetch
import com.lilybloom.music.ui.lyricvideo.prefetchLyricVideo

/** Album / artist / playlist page. */
@Composable
fun DetailScreen(
    page: DetailPage,
    currentSong: Song?,
    isPlaying: Boolean,
    onSongClick: (List<Song>, Int) -> Unit,
    onSongLongPress: (Song) -> Unit,
    onSongSwipe: (Song) -> Unit,
    onShuffle: (List<Song>) -> Unit,
    /** The Play button: the songs from the top, in order. */
    onPlay: (List<Song>) -> Unit,
    onSectionItemClick: (ShelfItem) -> Unit,
    onArtistClick: (String, String) -> Unit,
    onAddSuggested: (Song) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    activeShelf: HomeShelf? = null,
    onActiveShelfChange: (HomeShelf?) -> Unit = {},
    /** Holding one of the album cards on an artist page. */
    onSectionItemLongPress: ((ShelfItem) -> Unit)? = null,
    /** Whether the filter box is open under the header. */
    searching: Boolean = false,
    onSearchingChange: (Boolean) -> Unit = {},
    /** Saves this release to the account's library, or takes it out. */
    onToggleLibrary: (() -> Unit)? = null,
    /** Subscribes to this artist's channel, or unsubscribes. */
    onToggleSubscription: (() -> Unit)? = null,
    /** Library state of releases shown as cards on this page, by browse id. */
    releaseLibrary: Map<String, LibraryState> = emptyMap(),
    onLoadReleaseLibrary: ((String) -> Unit)? = null,
    /** Null where saving isn't offered — a guest. */
    onToggleReleaseLibrary: ((String) -> Unit)? = null,
    /** How the track list is ordered — the release's own running order by default. */
    songSort: SongSort = SongSort.DEFAULT,
    /** Set when this page is a device folder — Downloads, Local Music and the like. */
    folder: LocalFolder? = null,
    /** Set while this playlist's songs are being rearranged: drawn in place of the track list. */
    reorder: (@Composable (ArtworkPalette) -> Unit)? = null,
    /** Opens the song poster editor with the songs picked from this playlist. */
    onOpenPoster: ((List<Song>) -> Unit)? = null,
    /** Opens the lyric video studio for the one song picked from this playlist. */
    onOpenLyricVideo: ((Song) -> Unit)? = null,
    /** Collection artwork menu; Downloads, Local Music, Cached Songs, History. */
    onCollectionImageMenu: (() -> Unit)? = null,
) {
    val rawSongs = (page.songs as? UiState.Success)?.data.orEmpty()
    val folderSort = folder?.sort
    val songs = remember(rawSongs, songSort, folderSort) {
        if (folderSort != null) rawSongs.sortedForLibrary(folderSort) else rawSongs.sortedForDetail(songSort)
    }
    val originalTrackNumbers = remember(rawSongs) {
        val byTag = rawSongs.useTrackTags()
        rawSongs.withIndex().associate { (i, s) -> s.videoId to ((if (byTag) s.trackNumber else null) ?: (i + 1)) }
    }
    val prefetchContext = LocalContext.current
    LaunchedEffect(songs, listState) {
        if (songs.isEmpty()) return@LaunchedEffect
        var job: kotlinx.coroutines.Job? = null
        snapshotFlow { listState.firstVisibleItemIndex }.collect { firstVisible ->
            val from = (firstVisible + 8).coerceIn(0, songs.size)
            val window = songs.subList(from, (from + 16).coerceAtMost(songs.size))
            if (window.isNotEmpty()) {
                job?.cancel()
                job = ArtworkPrefetch.enqueue(
                    prefetchContext,
                    window.map { it.artworkAt(ROW_ART_PX) },
                    ROW_ART_PX,
                )
            }
        }
    }
    val isArtist = page.type == BrowseType.ARTIST
    val disableArtistVideo by AppSettings.disableArtistVideo.collectAsStateWithLifecycle()
    val topReleaseId = if (isArtist) page.sections.topRelease()?.browseId else null
    LaunchedEffect(topReleaseId) { topReleaseId?.let { onLoadReleaseLibrary?.invoke(it) } }
    var appleArt by remember(page.browseId) {
        mutableStateOf(if (isArtist) AppleArtistArtRepository.cached(page.browseId) else null)
    }
    val songsLoading = page.songs is UiState.Loading
    LaunchedEffect(page.browseId, page.title, songsLoading) {
        if (isArtist && !songsLoading) {
            appleArt = AppleArtistArtRepository.artFor(page.browseId, page.title) { page.appleCatalogue() } ?: appleArt
        }
    }
    val signatureEnabled by AppSettings.signatureApiEnabled.collectAsStateWithLifecycle()
    val signatureBaseUrl by AppSettings.signatureApiUrl.collectAsStateWithLifecycle()
    val signatureUpdates by ArtistSignatureRepository.updates.collectAsStateWithLifecycle()
    var signature by remember(page.browseId) { mutableStateOf<ArtistSignature?>(null) }
    val nameSettled = !page.title.looksLikeCredit() || page.songs !is UiState.Loading
    LaunchedEffect(page.browseId, page.title, nameSettled, signatureEnabled, signatureBaseUrl, signatureUpdates) {
        if (!isArtist || !nameSettled) return@LaunchedEffect
        val base = ArtistSignatureRepository.effectiveBaseUrl(signatureEnabled, signatureBaseUrl)
        if (base == null) {
            signature = null
            return@LaunchedEffect
        }
        val backoff = listOf(0L, 5_000L, 15_000L, 30_000L)
        for (wait in backoff) {
            if (wait > 0) delay(wait)
            signature = ArtistSignatureRepository.cached(page.title, base)
                ?: ArtistSignatureRepository.signatureFor(page.title, base)
                ?: signature
            if (signature != null) return@LaunchedEffect
        }
    }
    val palette = rememberArtworkPalette(
        imageUrl = appleArt?.heroUrl ?: page.thumbnailUrl,
        keyColors = if (disableArtistVideo) appleArt?.stillKeyColors else appleArt?.keyColors(),
    )

    var query by rememberSaveable(page.browseId) { mutableStateOf("") }
    var focusSearch by remember(page.browseId) { mutableStateOf(false) }
    val closeSearch = { onSearchingChange(false) }
    BackHandler(enabled = searching) { closeSearch() }

    val matches = remember(songs, query) { songs.matching(query) }
    val queue = remember(matches) { matches.map { it.value } }
    val suggested = remember(page.suggestedSongs, songs, query) {
        val inPlaylist = songs.mapTo(HashSet()) { it.videoId }
        page.suggestedSongs.filterNot { it.videoId in inPlaylist }.matching(query).map { it.value }
    }

    val folderState = folder?.state
    val folderGroups = if (folder != null && folderState != null) {
        rememberLocalFolderGroups(
            page.browseId, folder, folderState.tab,
            if (LocalFolderTab.VIDEO in folder.tabs) rawSongs.filterNot { it.isVideo } else rawSongs,
            query,
        )
    } else {
        emptyList()
    }
    BackHandler(enabled = folderState?.selecting == true) { folderState?.clear() }

    val shortcutOffered = page.type == BrowseType.PLAYLIST && folder == null &&
        (onOpenPoster != null || onOpenLyricVideo != null)
    var shortcutModeName by rememberSaveable(page.browseId) { mutableStateOf<String?>(null) }
    val shortcutMode = shortcutModeName?.let { name ->
        PlaylistShortcutMode.entries.firstOrNull { it.name == name }
    }?.takeIf { shortcutOffered }
    var shortcutPicked by rememberSaveable(page.browseId) { mutableStateOf("") }
    val shortcutPickedIds = remember(shortcutPicked) {
        shortcutPicked.split('\n').filter { it.isNotEmpty() }
    }
    fun cancelShortcut() {
        shortcutModeName = null
        shortcutPicked = ""
    }
    BackHandler(enabled = shortcutMode != null) { cancelShortcut() }
    LaunchedEffect(songs, shortcutMode, page.songs) {
        if (shortcutMode != null && page.songs is UiState.Success && shortcutPickedIds.isNotEmpty()) {
            val present = songs.mapTo(HashSet()) { it.videoId }
            val kept = shortcutPickedIds.filter { it in present }
            if (kept.size != shortcutPickedIds.size) shortcutPicked = kept.joinToString("\n")
        }
    }
    fun toggleShortcutSong(song: Song) {
        val mode = shortcutMode ?: return
        if (song.isUnresolvedSpotify) return
        val picked = when {
            song.videoId in shortcutPickedIds -> shortcutPickedIds - song.videoId
            mode == PlaylistShortcutMode.LYRIC_VIDEO -> listOf(song.videoId)
            shortcutPickedIds.size < mode.maxSongs -> shortcutPickedIds + song.videoId
            else -> shortcutPickedIds
        }
        shortcutPicked = picked.joinToString("\n")
        if (mode == PlaylistShortcutMode.LYRIC_VIDEO && song.videoId in picked) {
            val index = songs.indexOfFirst { it.videoId == song.videoId }
            val neighbours = if (index >= 0) {
                songs.drop(index + 1).take(4)
            } else {
                emptyList()
            }
            prefetchLyricVideo(prefetchContext, listOf(song) + neighbours)
        }
    }
    fun confirmShortcut() {
        val mode = shortcutMode ?: return
        val picked = shortcutPickedIds.mapNotNull { id -> songs.firstOrNull { it.videoId == id } }
        if (picked.isEmpty()) return
        cancelShortcut()
        when (mode) {
            PlaylistShortcutMode.POSTER -> onOpenPoster?.invoke(picked.take(mode.maxSongs))
            PlaylistShortcutMode.LYRIC_VIDEO -> picked.firstOrNull()?.let { onOpenLyricVideo?.invoke(it) }
        }
    }
    val shortcutMenuOpenState = remember(page.browseId) { mutableStateOf(false) }
    var shortcutMenuOpen by shortcutMenuOpenState
    var shortcutMenuAnchor by remember(page.browseId) { mutableStateOf<Rect?>(null) }
    val shortcutOverlayBoundsState = remember(page.browseId) { mutableStateOf<Rect?>(null) }
    var shortcutOverlayBounds by shortcutOverlayBoundsState
    val shortcutUi = if (shortcutOffered) {
        PlaylistShortcutUi(
            mode = shortcutMode,
            selectedCount = shortcutPickedIds.size,
            canPoster = onOpenPoster != null,
            canLyricVideo = onOpenLyricVideo != null,
            onOpenMenu = {
                shortcutMenuAnchor = MenuAnchor.consume()
                shortcutMenuOpen = true
            },
            onStart = { mode ->
                shortcutPicked = ""
                shortcutModeName = mode.name
            },
            onCancel = ::cancelShortcut,
            onConfirm = ::confirmShortcut,
        )
    } else {
        null
    }

    val downloadedTint = palette.accent.takeUnless { page.browseId.startsWith("local:") }

    val canvasEnabled by AppSettings.animatedCanvas.collectAsStateWithLifecycle()
    val fullBleedArtwork by AppSettings.fullBleedDetailArtwork.collectAsStateWithLifecycle()
    val prioritizeSpotifyCanvas by AppSettings.effectivePrioritizeSpotifyCanvas.collectAsStateWithLifecycle()
    val disableSpotifyCanvas by AppSettings.disableSpotifyCanvas.collectAsStateWithLifecycle()
    val credit = page.headerLines(songs.size).first.ifBlank { songs.firstOrNull()?.artist.orEmpty() }
    var canvas by remember(page.browseId) { mutableStateOf<CanvasArtwork?>(null) }
    LaunchedEffect(page.browseId, page.title, credit, canvasEnabled, prioritizeSpotifyCanvas, disableSpotifyCanvas) {
        if (isArtist) return@LaunchedEffect
        if (!canvasEnabled || page.type != BrowseType.ALBUM) {
            canvas = null
            return@LaunchedEffect
        }
        if (disableSpotifyCanvas && canvas?.source == CanvasSource.SPOTIFY) canvas = null
        canvas = CanvasRepository.canvasForAlbum(page.title, credit) ?: canvas
    }
    val artistVideo = if (disableArtistVideo) null else appleArt?.videoUrl
    LaunchedEffect(artistVideo, canvasEnabled, disableArtistVideo) {
        if (isArtist) canvas = artistVideo?.takeIf { canvasEnabled && !disableArtistVideo }?.let { CanvasArtwork(url = it) }
    }
    val visibleCanvas = canvas?.takeIf { !disableSpotifyCanvas || it.source != CanvasSource.SPOTIFY }

    val searchStop = with(LocalDensity.current) { topBarContentPadding().roundToPx() }
    LaunchedEffect(searching) {
        if (searching) {
            focusSearch = true
            listState.animateScrollToItem(SEARCH_ITEM_INDEX, -searchStop)
        } else {
            query = ""
        }
    }

    AnimatedContent(
        targetState = activeShelf,
        transitionSpec = {
            fadeIn(animationSpec = LilyMotion.smooth()) togetherWith fadeOut(animationSpec = LilyMotion.smooth())
        },
        label = "artist_shelf_transition",
        modifier = modifier.fillMaxSize(),
    ) { targetShelf ->
        if (targetShelf == null) {
            val pageColor = if (isArtist) palette.wash else palette.background
            BoxWithConstraints(Modifier.fillMaxSize().background(pageColor)) {
                val artHeight = (maxWidth / ARTIST_PHOTO_RATIO).coerceAtMost(maxHeight * 0.6f)
                val sleeveSize = (maxWidth * SLEEVE_FRACTION).coerceAtMost(maxHeight * SLEEVE_MAX_HEIGHT)
                val fullBleedSleeve = fullBleedArtwork && maxWidth <= maxHeight * FULL_BLEED_MAX_HEIGHT
                val gridColumns = libraryGrid(maxWidth - PAGE_GUTTER * 2).columns

                if (isArtist) {
                    PageBackground(
                        page = page,
                        palette = palette,
                        canvas = visibleCanvas,
                        artHeight = artHeight,
                        listState = listState,
                        heroUrl = appleArt?.heroUrl,
                        modifier = Modifier.matchParentSize(),
                    )
                }

                if (reorder != null) {
                    reorder(palette)
                } else LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding()),
                ) {
            item(key = "header") {
                if (isArtist) {
                    ArtistHeader(page = page, palette = palette, artHeight = artHeight, appleArt = appleArt, signature = signature)
                } else {
                    ReleaseHeader(
                        page = page,
                        palette = palette,
                        sleeveSize = sleeveSize,
                        fullBleed = fullBleedSleeve,
                        canvas = visibleCanvas,
                        songs = songs,
                        onPlay = { onPlay(songs) },
                        onShuffle = { onShuffle(songs) },
                        onArtistClick = onArtistClick.takeIf { folder == null },
                        onToggleLibrary = onToggleLibrary,
                        onDownloadAll = folder?.onDownload?.let { download -> { download(songs) } },
                        shortcut = shortcutUi,
                        onCollectionImageMenu = onCollectionImageMenu,
                    )
                }
            }

            if (searching) {
                item(key = "search") {
                    DetailSearchField(
                        query = query,
                        onQueryChange = { query = it },
                        onClose = closeSearch,
                        autoFocus = focusSearch,
                        onFocused = { focusSearch = false },
                        palette = palette,
                        type = page.type,
                    )
                }
            }

            val description = page.description

            if (songs.isNotEmpty() && isArtist) {
                item(key = "actions") {
                    ActionRow(
                        onPlay = { onPlay(songs) },
                        onShuffle = { onShuffle(songs) },
                        subscription = page.subscription?.takeIf { onToggleSubscription != null },
                        onToggleSubscription = onToggleSubscription,
                        bottomSpace = 22.dp,
                        playColor = appleArt?.keyColor?.let { Color(it) },
                    )
                }
            }

            detailTopReleaseItem(
                isArtist = isArtist, page = page, palette = palette,
                releaseLibrary = releaseLibrary, onSectionItemClick = onSectionItemClick,
                onSectionItemLongPress = onSectionItemLongPress,
                onToggleReleaseLibrary = onToggleReleaseLibrary)
            val hasStats = isArtist &&
                (page.subscriberCountText != null || page.monthlyListenerCount != null)
            val aboutSignature = if (isArtist && appleArt?.logoUrl != null) signature else null
            val showAbout = (!description.isNullOrBlank() &&
                (page.type == BrowseType.ALBUM || isArtist)) || hasStats || aboutSignature != null
            if (!isArtist) detailAboutItem(showAbout, isArtist, description, palette, hasStats, page, aboutSignature)

            when (val state = page.songs) {
                is UiState.Loading -> detailSkeleton(isArtist)
                is UiState.Error -> item { MessageState(state.message) }
                is UiState.Success -> if (folder != null && folderState != null) {
                    localFolderItems(
                        folder = folder,
                        state = folderState,
                        songs = queue,
                        groups = folderGroups,
                        query = query,
                        columns = gridColumns,
                        palette = palette,
                        currentSong = currentSong,
                        isPlaying = isPlaying,
                        onSongClick = onSongClick,
                        onSongLongPress = onSongLongPress,
                        onSongSwipe = onSongSwipe,
                    )
                } else if (isArtist) {
                    detailArtistTopSongs(
                        songs = state.data, palette = palette, currentSong = currentSong,
                        isPlaying = isPlaying, downloadedTint = downloadedTint,
                        onSongClick = onSongClick, onSongLongPress = onSongLongPress)
                } else {
                    detailTrackItems(
                        matches = matches, page = page, query = query, stateSongs = state.data,
                        palette = palette, currentSong = currentSong, isPlaying = isPlaying,
                        downloadedTint = downloadedTint, shortcutMode = shortcutMode,
                        shortcutPickedIds = shortcutPickedIds,
                        originalTrackNumbers = originalTrackNumbers, queue = queue,
                        toggleShortcutSong = ::toggleShortcutSong, onSongClick = onSongClick,
                        onSongLongPress = onSongLongPress, onSongSwipe = onSongSwipe)
                }
            }

            detailSuggestedAndSections(
                suggested = suggested, shortcutMode = shortcutMode, palette = palette,
                currentSong = currentSong, isPlaying = isPlaying, downloadedTint = downloadedTint,
                onSongClick = onSongClick, onSongLongPress = onSongLongPress, onAddSuggested = onAddSuggested,
                page = page, onActiveShelfChange = onActiveShelfChange,
                onSectionItemClick = onSectionItemClick, onSectionItemLongPress = onSectionItemLongPress,
            )
            if (isArtist) detailAboutItem(showAbout, isArtist, description, palette, hasStats, page, aboutSignature)
        }

                if (folder != null && folderState != null && folderState.selecting) {
                    LocalFolderSelectionBar(
                        folder = folder,
                        state = folderState,
                        songs = songs,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = topBarContentPadding(), start = PAGE_GUTTER, end = PAGE_GUTTER),
                    )
                }

                DetailShortcutOverlay(
                    shortcutUi = shortcutUi, shortcutMenuAnchor = shortcutMenuAnchor,
                    shortcutMenuOpenState = shortcutMenuOpenState,
                    shortcutOverlayBoundsState = shortcutOverlayBoundsState, page = page,
                )

    }
} else {
    ArtistShelfGridPage(
        shelf = targetShelf,
        palette = palette,
        onItemClick = onSectionItemClick,
        onItemLongPress = onSectionItemLongPress,
        contentPadding = contentPadding,
    )
}
}
}
