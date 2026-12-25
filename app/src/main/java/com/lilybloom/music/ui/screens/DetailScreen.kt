package com.lilybloom.music.ui.screens

import com.lilybloom.music.ui.components.trackArtSize
import android.os.Build
import com.lilybloom.music.R

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import com.lilybloom.music.ui.components.liquidGlassRim
import com.lilybloom.music.ui.components.continuous
import com.lilybloom.music.ui.components.FadingText
import com.lilybloom.music.ui.components.longPressMenuClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Check
import com.lilybloom.music.data.model.LibraryState
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.crossfade
import coil3.compose.LocalPlatformContext
import coil3.compose.AsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.transformations
import androidx.compose.runtime.mutableIntStateOf
import kotlinx.coroutines.delay
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import com.lilybloom.music.data.LocalGroups
import com.lilybloom.music.data.OfflinePlaylists
import com.lilybloom.music.data.matchesSearch
import com.lilybloom.music.data.sortedForLibrary
import com.lilybloom.music.data.useTrackTags
import com.lilybloom.music.ui.components.CoverPlaceholder
import com.lilybloom.music.ui.components.IosMenuPopover
import com.lilybloom.music.ui.components.IosMenuRow
import com.lilybloom.music.ui.components.IosMenuSeparator
import com.lilybloom.music.ui.components.MenuAnchor
import com.lilybloom.music.ui.components.iosMenuColors
import com.lilybloom.music.ui.components.menuAnchor
import com.lilybloom.music.data.canvas.AppleArtistArt
import com.lilybloom.music.data.DebugLog as Log
import com.lilybloom.music.data.canvas.AppleArtistArtRepository
import com.lilybloom.music.data.canvas.appleCatalogue
import com.lilybloom.music.data.canvas.ArtistSignature
import com.lilybloom.music.data.canvas.ArtistSignatureRepository
import com.lilybloom.music.data.canvas.SignatureInkTransformation
import com.lilybloom.music.data.canvas.keyColors
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials
import com.lilybloom.music.data.canvas.CanvasArtwork
import com.lilybloom.music.data.canvas.CanvasSource
import com.lilybloom.music.data.canvas.CanvasRepository
import com.lilybloom.music.data.model.BrowseType
import com.lilybloom.music.data.model.DetailPage
import com.lilybloom.music.data.model.CARD_ART_PX
import com.lilybloom.music.data.model.HEADER_ART_PX
import com.lilybloom.music.data.model.ROW_ART_PX
import com.lilybloom.music.data.model.HomeShelf
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.settings.SongSort
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.isUnresolvedSpotify
import com.lilybloom.music.data.model.SubscriptionState
import com.lilybloom.music.data.model.UiState
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.model.durationMillis
import com.lilybloom.music.data.model.playingRowMatcher
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.components.DownloadedBadge
import com.lilybloom.music.ui.components.ExplicitSongTitle
import com.lilybloom.music.ui.components.LIBRARY_GRID_SPACING
import com.lilybloom.music.ui.components.MessageState
import com.lilybloom.music.ui.components.PAGE_GUTTER
import com.lilybloom.music.ui.components.NUMBERED_ROW_DIVIDER_INSET
import com.lilybloom.music.ui.components.RowMoreButton
import com.lilybloom.music.ui.components.ROW_DIVIDER_INSET
import com.lilybloom.music.ui.components.SHELF_CARD_WIDTH
import com.lilybloom.music.ui.components.SongRow
import com.lilybloom.music.ui.components.SearchPlayingBars
import com.lilybloom.music.ui.components.libraryGrid
import com.lilybloom.music.ui.components.lightweightLiquidGlass
import com.lilybloom.music.ui.components.thumbnailBorder
import com.lilybloom.music.ui.components.detailSkeleton
import com.lilybloom.music.ui.components.topBarContentPadding
import com.lilybloom.music.ui.components.trackColumnWidth
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.ui.haptics.rememberHaptics
import com.lilybloom.music.ui.icons.LilyBloomIcons
import com.lilybloom.music.ui.icons.SfIcons
import com.lilybloom.music.ui.graphics.FADE_CURVE_STOPS
import com.lilybloom.music.ui.graphics.smootherStep
import com.lilybloom.music.ui.player.CanvasArtworkPlayer
import com.lilybloom.music.ui.theme.ArtworkPalette
import com.lilybloom.music.ui.theme.rememberArtworkPalette
import com.lilybloom.music.data.ArtworkPrefetch
import com.lilybloom.music.ui.lyricvideo.prefetchLyricVideo
import kotlin.math.roundToInt
import java.util.Locale

private const val MAX_ARTIST_SONGS = 20
private const val SONGS_PER_COLUMN = 4
private const val ARTIST_ROW_MAX_ITEMS = 5

/** The artist photo, very slightly taller than it is wide. */
private const val ARTIST_PHOTO_RATIO = 0.95f

/** The framed sleeve on a release page, as a fraction of the page width. */
private const val SLEEVE_FRACTION = 0.76f

/** ...and of its height, so a landscape window still shows the title under it. */
private const val SLEEVE_MAX_HEIGHT = 0.5f

internal val SLEEVE_SHAPE = RoundedCornerShape(12.dp)
internal val SLEEVE_SHADOW = 18.dp

/** The tallest a full-bleed sleeve may be, as a fraction of the page's height. */
private const val FULL_BLEED_MAX_HEIGHT = 0.62f

/** How much of a full-bleed sleeve's foot dissolves into the page. */
internal const val FULL_BLEED_FADE_FRACTION = 0.42f

/** How far the title rides up into that dissolve, where the sleeve has all but gone. */
internal val FULL_BLEED_TITLE_OVERLAP = 44.dp

/** Shuffle and Add to Library either side of the release page's Play pill. */
internal val RELEASE_SIDE_BUTTON = 50.dp
internal val RELEASE_ACTION_GAP = 14.dp

/** Past this the Play pill stops growing, so a tablet doesn't get a bar. */
internal val RELEASE_ACTIONS_MAX_WIDTH = 420.dp
internal val PILL_SHAPE = RoundedCornerShape(12.dp)

/** Where the search field sits once it is open. */
private const val SEARCH_ITEM_INDEX = 1

/** The inset the header text and the action pills share. */
internal val HEADER_GUTTER = PAGE_GUTTER + 8.dp

/** Extra breathing room for the editorial copy on album and artist pages. */
internal val ABOUT_GUTTER = PAGE_GUTTER + 6.dp

/** The artist bio and everything below it: the page edge every page shares. */
internal val ARTIST_CONTENT_GUTTER = PAGE_GUTTER

/** How far past the foot of the artist photo the name is allowed to hang. */
internal val HEADER_DROP = 44.dp

/** How far the artist name/logo and everything under it sit above the usual [HEADER_DROP]. */
internal val ARTIST_HEADER_LIFT = 64.dp

/** The artist action row: a large Play flanked by two smaller glass circles. */
internal val ARTIST_PLAY_BUTTON = 70.dp

/** A larger share of a smaller circle than the release headers' 0.44. */
internal const val ARTIST_PLAY_ICON_SCALE = 0.56f
internal val ARTIST_SIDE_BUTTON = 52.dp
internal val ARTIST_ACTION_GAP = 24.dp

/** The title logo's widest share of the page, and tallest share of the photo. */
internal const val ARTIST_LOGO_WIDTH = 0.82f

/** The signature closing the About section. */
internal val ABOUT_LOGO_HEIGHT = 56.dp

/** A signature is drawn at this share of a title logo's size. */
internal const val SIGNATURE_SCALE = 0.7f
internal const val ARTIST_LOGO_MAX_HEIGHT = 0.30f

internal const val LOGO_RETRIES = 2
internal const val LOGO_RETRY_DELAY_MS = 800L

/** Vector signatures decode at this width so small files stay crisp laid out large. */
internal const val SVG_DECODE_WIDTH = 1600

private val CREDIT_SEPARATOR = Regex(""",\s|\s&\s|\s(?:x|and|feat\.?|ft\.?|with)\s""", RegexOption.IGNORE_CASE)

/** Whether this reads as several artists credited together rather than one name. */
private fun String.looksLikeCredit() = CREDIT_SEPARATOR.containsMatchIn(this)

/** What a playlist's create shortcut is picking songs for. */
internal enum class PlaylistShortcutMode(val maxSongs: Int) {
    POSTER(5),
    LYRIC_VIDEO(1),
}

/** The playlist header's create shortcut and its picking state, as one value. */
internal data class PlaylistShortcutUi(
    val mode: PlaylistShortcutMode?,
    val selectedCount: Int,
    val canPoster: Boolean,
    val canLyricVideo: Boolean,
    /** Opens the create menu, hung off the shortcut circle that was tapped. */
    val onOpenMenu: () -> Unit,
    val onStart: (PlaylistShortcutMode) -> Unit,
    val onCancel: () -> Unit,
    val onConfirm: () -> Unit,
)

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
    var shortcutMenuOpen by remember(page.browseId) { mutableStateOf(false) }
    var shortcutMenuAnchor by remember(page.browseId) { mutableStateOf<Rect?>(null) }
    var shortcutOverlayBounds by remember(page.browseId) { mutableStateOf<Rect?>(null) }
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
            fadeIn(animationSpec = tween(220)) togetherWith fadeOut(animationSpec = tween(180))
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

            val topRelease = if (isArtist) page.sections.topRelease() else null
            if (topRelease != null) {
                item(key = "top-release") {
                    TopReleaseCard(
                        item = topRelease,
                        palette = palette,
                        onClick = { onSectionItemClick(topRelease) },
                        onLongPress = onSectionItemLongPress?.let { { it(topRelease) } },
                        saved = topRelease.browseId?.let { releaseLibrary[it]?.saved },
                        onToggleSaved = onToggleReleaseLibrary?.let { toggle ->
                            topRelease.browseId?.let { id -> { toggle(id) } }
                        },
                    )
                }
            }

            val hasStats = isArtist &&
                (page.subscriberCountText != null || page.monthlyListenerCount != null)
            val aboutSignature = if (isArtist && appleArt?.logoUrl != null) signature else null
            val showAbout = (!description.isNullOrBlank() &&
                (page.type == BrowseType.ALBUM || isArtist)) || hasStats || aboutSignature != null
            fun LazyListScope.aboutItem() {
                if (!showAbout) return
                item(key = "about") {
                    Box(Modifier.padding(top = if (isArtist) 28.dp else 0.dp)) {
                    AboutSection(
                        title = stringResource(
                            if (isArtist) R.string.about_artist else R.string.about_album,
                        ),
                        text = description?.takeIf { it.isNotBlank() },
                        palette = palette,
                        horizontalPadding = if (isArtist) ARTIST_CONTENT_GUTTER else ABOUT_GUTTER,
                        stats = if (hasStats) {
                            {
                                ArtistStatsRow(
                                    subscriberCountText = page.subscriberCountText,
                                    monthlyListenerCount = page.monthlyListenerCount,
                                    palette = palette,
                                )
                            }
                        } else {
                            null
                        },
                        footer = aboutSignature?.let { sig ->
                            {
                                AboutSignature(
                                    signature = sig,
                                    name = page.title,
                                    palette = palette,
                                    horizontalPadding = ARTIST_CONTENT_GUTTER,
                                )
                            }
                        },
                    )
                    }
                }
            }
            if (!isArtist) aboutItem()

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
                    item {
                        val top = state.data.take(MAX_ARTIST_SONGS)
                        val isCurrentRow = playingRowMatcher(top, currentSong)
                        SectionHeading(
                            title = stringResource(R.string.top_songs),
                            palette = palette,
                            horizontalPadding = ARTIST_CONTENT_GUTTER,
                        )
                        BoxWithConstraints {
                            val columnWidth = trackColumnWidth(maxWidth)
                            val topSongsState = rememberLazyListState()
                            LazyRow(
                                state = topSongsState,
                                contentPadding = PaddingValues(horizontal = ARTIST_CONTENT_GUTTER),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                flingBehavior = rememberSnapFlingBehavior(lazyListState = topSongsState),
                            ) {
                                itemsIndexed(
                                    top.chunked(SONGS_PER_COLUMN),
                                    key = { index, column ->
                                        "${column.firstOrNull()?.videoId}#$index"
                                    },
                                ) { _, column ->
                                    Column(Modifier.width(columnWidth)) {
                                        column.forEach { song ->
                                            CompactSongRow(
                                                song = song,
                                                palette = palette,
                                                onClick = { onSongClick(top, top.indexOf(song)) },
                                                onLongPress = { onSongLongPress(song) },
                                                downloadedTint = downloadedTint,
                                                isCurrent = isCurrentRow(song),
                                                isPlaying = isCurrentRow(song) && isPlaying,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    val numbered = page.type == BrowseType.ALBUM
                    val isCurrentRow = playingRowMatcher(matches.map { it.value }, currentSong)
                    if (matches.isEmpty() && state.data.isNotEmpty()) {
                        item(key = "no-matches") {
                            MessageState(stringResource(R.string.nothing_matches, query))
                        }
                    }
                    itemsIndexed(
                        items = matches,
                        key = { _, entry -> "${entry.index}_${entry.value.videoId}" },
                    ) { position, entry ->
                        val song = entry.value
                        val isCurrent = isCurrentRow(song)
                        val picking = shortcutMode != null
                        val picked = song.videoId in shortcutPickedIds
                        val pickable = !song.isUnresolvedSpotify &&
                            (picked || shortcutMode == PlaylistShortcutMode.LYRIC_VIDEO ||
                                shortcutPickedIds.size < (shortcutMode?.maxSongs ?: 0))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AnimatedVisibility(
                                visible = picking,
                                enter = expandHorizontally(tween(280)) + fadeIn(tween(280)),
                                exit = shrinkHorizontally(tween(280)) + fadeOut(tween(200)),
                            ) {
                                Checkbox(
                                    checked = picked,
                                    onCheckedChange = { toggleShortcutSong(song) },
                                    enabled = pickable,
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = palette.accent,
                                        checkmarkColor = palette.background,
                                        uncheckedColor = palette.onBackgroundVariant,
                                        disabledCheckedColor = palette.accent.copy(alpha = 0.5f),
                                        disabledUncheckedColor = palette.onBackgroundVariant.copy(alpha = 0.4f),
                                    ),
                                    modifier = Modifier.padding(start = 8.dp),
                                )
                            }
                            val rowSong = remember(song, numbered, page.thumbnailUrl) {
                                if (numbered || song.thumbnailUrl != null) {
                                    song
                                } else {
                                    song.copy(thumbnailUrl = page.thumbnailUrl)
                                }
                            }
                            SongRow(
                                modifier = Modifier.weight(1f),
                                song = rowSong,
                                onClick = {
                                    if (picking) toggleShortcutSong(song) else onSongClick(queue, position)
                                },
                                onLongPress = if (picking) null else ({ onSongLongPress(song) }),
                                onSwipeToQueue = if (picking) null else ({ onSongSwipe(song) }),
                                rowBackground = Color.Transparent,
                                trackNumber = originalTrackNumbers[song.videoId].takeIf { numbered },
                                subtitleColor = palette.onBackgroundVariant,
                                downloadedTint = downloadedTint,
                                isCurrent = isCurrent,
                                isPlaying = isCurrent && isPlaying,
                                activeTint = palette.accent,
                                searchPlayingStyle = true,
                            )
                        }
                        if (position < matches.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(
                                    start = if (numbered) NUMBERED_ROW_DIVIDER_INSET else ROW_DIVIDER_INSET,
                                ),
                                thickness = 0.5.dp,
                                color = palette.divider,
                            )
                        }
                    }
                }
            }

            if (suggested.isNotEmpty() && shortcutMode == null) {
                item(key = "suggested-heading") {
                    SectionHeading(stringResource(R.string.suggested), palette)
                }
                val isSuggestedCurrent = playingRowMatcher(suggested, currentSong)
                itemsIndexed(
                    suggested,
                    key = { _, song -> "suggested-${song.videoId}" },
                ) { index, song ->
                    SuggestedSongRow(
                        song = song,
                        palette = palette,
                        onClick = { onSongClick(suggested, index) },
                        onLongPress = { onSongLongPress(song) },
                        onAdd = { onAddSuggested(song) },
                        downloadedTint = downloadedTint,
                        isCurrent = isSuggestedCurrent(song),
                        isPlaying = isSuggestedCurrent(song) && isPlaying,
                    )
                    if (index < suggested.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = ROW_DIVIDER_INSET),
                            thickness = 0.5.dp,
                            color = palette.divider,
                        )
                    }
                }
            }

            itemsIndexed(
                page.sections,
                key = { index, shelf -> "section:${shelf.title}#$index" },
            ) { _, shelf ->
                val canShowAll = shelf.items.size > ARTIST_ROW_MAX_ITEMS
                val displayItems = remember(shelf.items) {
                    if (canShowAll) shelf.items.take(ARTIST_ROW_MAX_ITEMS) else shelf.items
                }
                Column(Modifier.padding(top = 22.dp)) {
                    SectionHeading(
                        title = shelf.title,
                        palette = palette,
                        onShowAll = if (canShowAll) { { onActiveShelfChange(shelf) } } else null,
                        horizontalPadding = ARTIST_CONTENT_GUTTER,
                    )
                    val carouselState = rememberLazyListState()
                    LazyRow(
                        state = carouselState,
                        contentPadding = PaddingValues(horizontal = ARTIST_CONTENT_GUTTER),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        flingBehavior = rememberSnapFlingBehavior(lazyListState = carouselState),
                    ) {
                        itemsIndexed(
                            displayItems,
                            key = { index, item ->
                                "${item.browseId ?: item.videoId ?: item.title}#$index"
                            },
                        ) { _, item ->
                            SectionCard(
                                item = item,
                                palette = palette,
                                onClick = { onSectionItemClick(item) },
                                onLongPress = onSectionItemLongPress?.let { { it(item) } },
                                modifier = Modifier.width(if (item.isVideo) VIDEO_CARD_WIDTH else SHELF_CARD_WIDTH),
                            )
                        }
                    }
                }
            }
            if (isArtist) aboutItem()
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

                shortcutUi?.let { ui ->
                    val density = LocalDensity.current
                    val button = shortcutMenuAnchor
                    val overlay = shortcutOverlayBounds
                    val popoverAnchor = if (button != null && overlay != null) {
                        val rows = (if (ui.canPoster) 1 else 0) +
                            (if (ui.canLyricVideo) 1 else 0)
                        val panelHeight = with(density) {
                            (92 + rows * 62).dp.toPx()
                        }
                        val gap = with(density) { 8.dp.toPx() }
                        val below = button.bottom + gap
                        val panelTop = if (below + panelHeight <= overlay.bottom - gap) {
                            below
                        } else {
                            (button.top - gap - panelHeight)
                                .coerceAtLeast(overlay.top + gap)
                        }
                        Rect(
                            left = button.left,
                            top = panelTop,
                            right = button.right,
                            bottom = panelTop - overlay.height,
                        )
                    } else {
                        button
                    }
                    Box(
                        Modifier
                            .fillMaxSize()
                            .onGloballyPositioned {
                                shortcutOverlayBounds = it.boundsInWindow()
                            },
                    ) {
                    IosMenuPopover(
                        item = ui.takeIf { shortcutMenuOpen },
                        anchor = popoverAnchor,
                        onDismiss = { shortcutMenuOpen = false },
                    ) { menu ->
                        PlaylistShortcutMenu(
                            shortcut = menu,
                            title = page.title,
                            artworkUrl = page.thumbnailUrl,
                            onPick = { mode ->
                                if (shortcutMenuOpen) {
                                    shortcutMenuOpen = false
                                    menu.onStart(mode)
                                }
                            },
                        )
                    }
                    }
                }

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
