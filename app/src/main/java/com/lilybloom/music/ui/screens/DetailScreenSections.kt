package com.lilybloom.music.ui.screens

import com.lilybloom.music.ui.screens.localizeShelfTitle
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lilybloom.music.R
import com.lilybloom.music.data.canvas.ArtistSignature
import com.lilybloom.music.data.model.DetailPage
import com.lilybloom.music.data.model.HomeShelf
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.playingRowMatcher
import com.lilybloom.music.ui.components.IosMenuPopover
import com.lilybloom.music.ui.components.ROW_DIVIDER_INSET
import com.lilybloom.music.ui.components.SHELF_CARD_WIDTH
import com.lilybloom.music.ui.theme.ArtworkPalette

internal fun LazyListScope.detailAboutItem(
    showAbout: Boolean,
    isArtist: Boolean,
    description: String?,
    palette: ArtworkPalette,
    hasStats: Boolean,
    page: DetailPage,
    aboutSignature: ArtistSignature?,
) {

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

internal fun LazyListScope.detailSuggestedAndSections(
    suggested: List<Song>,
    shortcutMode: PlaylistShortcutMode?,
    palette: ArtworkPalette,
    currentSong: Song?,
    isPlaying: Boolean,
    downloadedTint: Color?,
    onSongClick: (List<Song>, Int) -> Unit,
    onSongLongPress: (Song) -> Unit,
    onAddSuggested: (Song) -> Unit,
    page: DetailPage,
    onActiveShelfChange: (HomeShelf?) -> Unit,
    onSectionItemClick: (ShelfItem) -> Unit,
    onSectionItemLongPress: ((ShelfItem) -> Unit)?,
) {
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
                title = localizeShelfTitle(shelf.title),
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
}

@Composable
internal fun DetailShortcutOverlay(
    shortcutUi: PlaylistShortcutUi?,
    shortcutMenuAnchor: Rect?,
    shortcutMenuOpenState: MutableState<Boolean>,
    shortcutOverlayBoundsState: MutableState<Rect?>,
    page: DetailPage,
) {
    var shortcutMenuOpen by shortcutMenuOpenState
    var shortcutOverlayBounds by shortcutOverlayBoundsState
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
