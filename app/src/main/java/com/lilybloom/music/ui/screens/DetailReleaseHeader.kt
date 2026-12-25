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

/** The artwork menu pill inside a collection header. */
@Composable
private fun BoxScope.CollectionImageMenuPill(onClick: () -> Unit, topPadding: Dp) {
    Box(
        Modifier.align(Alignment.TopEnd).padding(top = topPadding, end = 10.dp)
            .size(width = 48.dp, height = 40.dp)
            .clickable(onClick = onClick)
            .padding(6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(width = 36.dp, height = 28.dp)
                .clip(RoundedCornerShape(50))
                .background(Color.Black.copy(alpha = 0.38f), RoundedCornerShape(50))
                .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(50)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.MoreHoriz,
                contentDescription = stringResource(R.string.more),
                tint = Color.White,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** An album or playlist, laid out as Apple Music does. */
@Composable
internal fun ReleaseHeader(
    page: DetailPage,
    palette: ArtworkPalette,
    sleeveSize: Dp,
    /** Runs the sleeve the page's width off the top of the screen. */
    fullBleed: Boolean,
    canvas: CanvasArtwork?,
    songs: List<Song>,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onArtistClick: ((String, String) -> Unit)?,
    onToggleLibrary: (() -> Unit)?,
    /** The Cached songs folder's: saves every track on it to Downloads. */
    onDownloadAll: (() -> Unit)? = null,
    /** A playlist's create shortcut, beside the plus. */
    shortcut: PlaylistShortcutUi? = null,
    onCollectionImageMenu: (() -> Unit)? = null,
) {
    val (credit, meta) = page.headerLines(songs.size, songs.playtime())
    val artist = songs.firstOrNull()
    var artFailed by remember(page.thumbnailUrl) { mutableStateOf(false) }
    val headerContext = LocalContext.current
    val headerArt = remember(page.thumbnailUrl) {
        ImageRequest.Builder(headerContext)
            .data(page.thumbnailUrl.artworkAt(HEADER_ART_PX))
            .placeholderMemoryCacheKey(page.thumbnailUrl.artworkAt(CARD_ART_PX))
            .crossfade(200)
            .build()
    }
    val bleed = fullBleed && page.thumbnailUrl != null && !artFailed

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = if (bleed) 0.dp else topBarContentPadding(), bottom = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (bleed) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        val height = (placeable.height - FULL_BLEED_TITLE_OVERLAP.roundToPx()).coerceAtLeast(0)
                        layout(placeable.width, height) { placeable.place(0, 0) }
                    }
                    .aspectRatio(1f),
            ) {
                var canvasCover by remember(canvas) { mutableStateOf(0f) }
                AsyncImage(
                    model = headerArt,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    onState = { artFailed = it is AsyncImagePainter.State.Error },
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer {
                            compositingStrategy = CompositingStrategy.Offscreen
                            alpha = 1f - canvasCover
                        }
                        .drawWithCache {
                            val dissolve = Brush.verticalGradient(
                                colorStops = Array(FADE_CURVE_STOPS + 1) { i ->
                                    val t = i / FADE_CURVE_STOPS.toFloat()
                                    t to Color.Black.copy(alpha = 1f - smootherStep(t))
                                },
                                startY = size.height * (1f - FULL_BLEED_FADE_FRACTION),
                                endY = size.height,
                            )
                            onDrawWithContent {
                                drawContent()
                                drawRect(brush = dissolve, blendMode = BlendMode.DstIn)
                            }
                        }
                        .background(palette.elevated),
                )
                canvas?.let { clip ->
                    CanvasArtworkPlayer(
                        canvas = clip,
                        isPlaying = true,
                        bottomFade = FULL_BLEED_FADE_FRACTION,
                        onCoverChanged = { canvasCover = it },
                        modifier = Modifier.matchParentSize(),
                    )
                }
                onCollectionImageMenu?.let {
                    CollectionImageMenuPill(it, topPadding = topBarContentPadding() + 10.dp)
                }
            }
        } else Box(
            Modifier
                .size(sleeveSize)
                .shadow(SLEEVE_SHADOW, SLEEVE_SHAPE)
                .background(palette.elevated)
                .thumbnailBorder(SLEEVE_SHAPE),
        ) {
            if (page.thumbnailUrl == null || artFailed) {
                CoverPlaceholder(
                    icon = page.placeholderIcon(),
                    base = palette.elevated,
                    tint = palette.onBackgroundVariant,
                    modifier = Modifier.matchParentSize(),
                )
            }
            AsyncImage(
                model = headerArt,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onState = { artFailed = it is AsyncImagePainter.State.Error },
                modifier = Modifier.matchParentSize(),
            )
            canvas?.let { clip ->
                CanvasArtworkPlayer(
                    canvas = clip,
                    isPlaying = true,
                    modifier = Modifier.matchParentSize(),
                )
            }
            onCollectionImageMenu?.let {
                CollectionImageMenuPill(it, topPadding = 10.dp)
            }
        }

        Spacer(Modifier.height(20.dp))
        Text(
            text = page.title,
            style = MaterialTheme.typography.headlineMedium,
            color = palette.onBackground,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = HEADER_GUTTER),
        )
        if (credit.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = credit,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Normal,
                    fontSize = 19.sp,
                ),
                color = palette.onBackgroundVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(horizontal = HEADER_GUTTER)
                    .let { m ->
                        val id = artist?.artistId
                        if (id == null || onArtistClick == null) {
                            m
                        } else {
                            m.clip(RoundedCornerShape(6.dp))
                                .clickable { onArtistClick(id, artist.artist) }
                        }
                    },
            )
        }
        if (meta.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = meta,
                style = MaterialTheme.typography.labelMedium,
                color = palette.onBackgroundVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = HEADER_GUTTER),
            )
        }

        if (songs.isNotEmpty()) {
            val library = page.library?.takeIf { onToggleLibrary != null }
            Spacer(Modifier.height(18.dp))
            val picking = shortcut?.mode != null
            Row(
                modifier = Modifier
                    .widthIn(max = RELEASE_ACTIONS_MAX_WIDTH)
                    .fillMaxWidth()
                    .padding(horizontal = HEADER_GUTTER)
                    .animateContentSize(tween(320)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (page.browseId.startsWith("local:") && !picking) {
                    ActionPill(
                        icon = LilyBloomIcons.Play,
                        label = stringResource(R.string.play),
                        onClick = onPlay,
                        filled = true,
                        size = RELEASE_SIDE_BUTTON,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(RELEASE_ACTION_GAP))
                    ActionPill(
                        icon = LilyBloomIcons.Shuffle,
                        label = stringResource(R.string.shuffle),
                        onClick = onShuffle,
                        filled = false,
                        size = RELEASE_SIDE_BUTTON,
                        modifier = Modifier.weight(1f),
                    )
                    onDownloadAll?.let {
                        Spacer(Modifier.width(RELEASE_ACTION_GAP))
                        CircleIconButton(
                            icon = Icons.Rounded.Download,
                            contentDescription = stringResource(R.string.download_all),
                            onClick = it,
                            size = RELEASE_SIDE_BUTTON,
                        )
                    }
                    shortcut?.let {
                        Spacer(Modifier.width(RELEASE_ACTION_GAP))
                        PlaylistShortcutButton(it)
                    }
                    return@Row
                }
                CircleIconButton(
                    icon = if (picking) Icons.Rounded.Close else LilyBloomIcons.Shuffle,
                    contentDescription = stringResource(
                        if (picking) R.string.cancel else R.string.shuffle,
                    ),
                    onClick = { if (picking) shortcut?.onCancel() else onShuffle() },
                    haptic = if (picking) Haptic.Tap else Haptic.Resume,
                    size = RELEASE_SIDE_BUTTON,
                )
                Spacer(Modifier.width(RELEASE_ACTION_GAP))
                ActionPill(
                    icon = if (picking) null else LilyBloomIcons.Play,
                    label = if (picking) {
                        stringResource(
                            R.string.poster_songs_selected,
                            shortcut?.selectedCount ?: 0,
                            shortcut?.mode?.maxSongs ?: 0,
                        )
                    } else {
                        stringResource(R.string.play)
                    },
                    onClick = onPlay,
                    filled = true,
                    size = RELEASE_SIDE_BUTTON,
                    modifier = Modifier.weight(1f),
                    enabled = !picking,
                )
                Spacer(Modifier.width(RELEASE_ACTION_GAP))
                if (picking) {
                    CircleIconButton(
                        icon = LilyBloomIcons.Check,
                        contentDescription = stringResource(R.string.playlist_shortcut_continue),
                        onClick = { shortcut?.onConfirm() },
                        haptic = Haptic.ToggleOn,
                        size = RELEASE_SIDE_BUTTON,
                        enabled = (shortcut?.selectedCount ?: 0) > 0,
                    )
                } else if (library != null) {
                    CircleIconButton(
                        icon = if (library.saved) LilyBloomIcons.Check else LilyBloomIcons.Plus,
                        contentDescription = if (library.saved) {
                            stringResource(R.string.remove_from_library)
                        } else {
                            stringResource(R.string.add_to_library)
                        },
                        onClick = { onToggleLibrary?.invoke() },
                        haptic = if (library.saved) Haptic.ToggleOff else Haptic.ToggleOn,
                        size = RELEASE_SIDE_BUTTON,
                    )
                } else {
                    CircleIconButton(
                        icon = LilyBloomIcons.Plus,
                        contentDescription = stringResource(R.string.add_to_library),
                        onClick = {},
                        size = RELEASE_SIDE_BUTTON,
                        enabled = false,
                    )
                }
                shortcut?.let { ui ->
                    AnimatedVisibility(
                        visible = !picking,
                        enter = expandHorizontally(tween(320)) + fadeIn(tween(320)),
                        exit = shrinkHorizontally(tween(320)) + fadeOut(tween(200)),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Spacer(Modifier.width(RELEASE_ACTION_GAP))
                            PlaylistShortcutButton(ui)
                        }
                    }
                }
            }
        }
    }
}

/** A playlist's create shortcut: one circle right of the plus. */
@Composable
private fun PlaylistShortcutButton(shortcut: PlaylistShortcutUi) {
    Box(Modifier.menuAnchor(onHold = shortcut.onOpenMenu)) {
        CircleIconButton(
            icon = SfIcons.AutoAwesome,
            contentDescription = stringResource(R.string.playlist_shortcut_title),
            onClick = shortcut.onOpenMenu,
            size = RELEASE_SIDE_BUTTON,
        )
    }
}

/** What to make from this playlist, in the player's own menu panel. */
@Composable
internal fun PlaylistShortcutMenu(
    shortcut: PlaylistShortcutUi,
    title: String,
    artworkUrl: String?,
    onPick: (PlaylistShortcutMode) -> Unit,
) {
    val colors = iosMenuColors()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(46.dp)
                .shadow(6.dp, RoundedCornerShape(10.dp))
                .clip(RoundedCornerShape(10.dp))
                .background(colors.pressed)
                .thumbnailBorder(RoundedCornerShape(10.dp)),
        ) {
            if (artworkUrl == null) {
                CoverPlaceholder(
                    icon = Icons.AutoMirrored.Rounded.QueueMusic,
                    base = colors.pressed,
                    tint = colors.secondaryLabel,
                    modifier = Modifier.matchParentSize(),
                )
            }
            AsyncImage(
                model = artworkUrl.artworkAt(ROW_ART_PX),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = title,
                color = colors.label,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 17.sp,
                    lineHeight = 21.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.3).sp,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.playlist_shortcut_title),
                color = colors.secondaryLabel,
                fontSize = 14.sp,
                lineHeight = 17.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
    IosMenuSeparator(colors)
    if (shortcut.canPoster) {
        IosMenuRow(
            label = stringResource(R.string.poster_title),
            icon = SfIcons.Appearance,
            description = stringResource(R.string.poster_choose_songs),
            onClick = { onPick(PlaylistShortcutMode.POSTER) },
        )
    }
    if (shortcut.canLyricVideo) {
        IosMenuRow(
            label = stringResource(R.string.lyric_video_title),
            icon = SfIcons.Video,
            description = stringResource(R.string.playlist_shortcut_choose_one_song),
            onClick = { onPick(PlaylistShortcutMode.LYRIC_VIDEO) },
        )
    }
}

/** The filter box, shown under the header while the top bar's search button is on. */
@Composable
internal fun DetailSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onClose: () -> Unit,
    autoFocus: Boolean,
    onFocused: () -> Unit,
    palette: ArtworkPalette,
    type: BrowseType,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(autoFocus) {
        if (autoFocus) {
            focus.requestFocus()
            onFocused()
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = HEADER_GUTTER)
            .padding(bottom = 10.dp)
            .height(46.dp)
            .clip(PILL_SHAPE)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.6f))
            .border(0.5.dp, Color.White.copy(alpha = 0.10f), PILL_SHAPE)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = LilyBloomIcons.Search,
            contentDescription = null,
            tint = palette.onBackgroundVariant,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text(
                    text = stringResource(R.string.search_this_list),
                    style = MaterialTheme.typography.bodyLarge,
                    color = palette.onBackgroundVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.onBackground),
                cursorBrush = SolidColor(palette.accent),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus),
            )
        }
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .clickable { if (query.isEmpty()) onClose() else onQueryChange("") },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = stringResource(
                    if (query.isEmpty()) R.string.close_search else R.string.clear_search,
                ),
                tint = palette.onBackgroundVariant,
                modifier = Modifier.size(17.dp),
            )
        }
    }
}

/** A labelled pill in the release page's action row. */
@Composable
private fun ActionPill(
    icon: ImageVector?,
    label: String,
    onClick: () -> Unit,
    filled: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 50.dp,
    /** False while the pill is only saying something — the picked count, where Play stood. */
    enabled: Boolean = true,
) {
    val haptics = rememberHaptics()
    val content = if (filled) Color.Black else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = modifier
            .height(size)
            .clip(CircleShape)
            .then(
                if (filled) {
                    Modifier.background(Color.White)
                } else {
                    Modifier
                        .background(Color.White.copy(alpha = LIGHT_FILL_ALPHA), CircleShape)
                        .liquidGlassRim(CircleShape)
                        .border(1.dp, Color.White.copy(alpha = TOP_RELEASE_EDGE_ALPHA), CircleShape)
                },
            )
            .clickable(enabled = enabled) {
                haptics.play(Haptic.Resume)
                onClick()
            }
            .padding(horizontal = 24.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AnimatedContent(
            targetState = icon to label,
            transitionSpec = {
                (fadeIn(tween(220)) + scaleIn(tween(220), initialScale = 0.85f)) togetherWith
                    (fadeOut(tween(160)) + scaleOut(tween(160), targetScale = 0.85f))
            },
            label = "action_pill_content",
        ) { (pillIcon, pillLabel) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (pillIcon != null) {
                    Icon(
                        imageVector = pillIcon,
                        contentDescription = null,
                        tint = content,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = pillLabel,
                    style = MaterialTheme.typography.titleMedium,
                    color = content,
                    maxLines = 1,
                )
            }
        }
    }
}

/** The glyph on a release page's placeholder sleeve: what kind of thing has no cover. */
private fun DetailPage.placeholderIcon(): ImageVector = deviceFolderIcon(browseId) ?: when {
    LocalGroups.isArtist(browseId) -> Icons.Rounded.Person
    OfflinePlaylists.isLikedPage(browseId) -> Icons.Rounded.Favorite
    LocalGroups.isDirectory(browseId) -> Icons.Rounded.Folder
    type == BrowseType.ALBUM -> Icons.Rounded.Album
    type == BrowseType.PLAYLIST -> Icons.AutoMirrored.Rounded.QueueMusic
    else -> LilyBloomIcons.MusicNote
}
