package com.lilybloom.music.ui.screens

import com.lilybloom.music.ui.components.LilyMotion
import com.lilybloom.music.R

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.border
import coil3.compose.AsyncImage
import coil3.request.crossfade
import coil3.compose.AsyncImagePainter
import coil3.request.ImageRequest
import androidx.compose.ui.layout.layout
import com.lilybloom.music.ui.components.CoverPlaceholder
import com.lilybloom.music.data.canvas.CanvasArtwork
import com.lilybloom.music.data.model.DetailPage
import com.lilybloom.music.data.model.CARD_ART_PX
import com.lilybloom.music.data.model.HEADER_ART_PX
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.ui.components.thumbnailBorder
import com.lilybloom.music.ui.components.topBarContentPadding
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.ui.icons.LilyBloomIcons
import com.lilybloom.music.ui.graphics.FADE_CURVE_STOPS
import com.lilybloom.music.ui.graphics.smootherStep
import com.lilybloom.music.ui.player.CanvasArtworkPlayer
import com.lilybloom.music.ui.theme.ArtworkPalette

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
                        enter = expandHorizontally(LilyMotion.smooth()) + fadeIn(tween(240)),
                        exit = shrinkHorizontally(LilyMotion.smooth()) + fadeOut(tween(180)),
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
