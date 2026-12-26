package com.lilybloom.music.ui.screens

import com.lilybloom.music.sharedui.resources.*
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import coil3.compose.AsyncImage
import com.lilybloom.music.data.model.ROW_ART_PX
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.ui.components.contextClick
import com.lilybloom.music.ui.components.longPressMenuClickable
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.model.HomeShelf
import com.lilybloom.music.data.model.LibraryPage
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.model.UiState
import com.lilybloom.music.data.settings.LibrarySort
import com.lilybloom.music.ui.AppUi
import com.lilybloom.music.ui.icons.LilyBloomIcons
import com.lilybloom.music.ui.components.LIBRARY_GRID_SPACING
import com.lilybloom.music.ui.components.MessageState
import com.lilybloom.music.ui.components.PAGE_GUTTER
import com.lilybloom.music.ui.components.PullToRefresh
import com.lilybloom.music.ui.components.SHELF_CARD_WIDTH
import com.lilybloom.music.ui.components.libraryGrid
import com.lilybloom.music.ui.components.librarySkeleton

/** The glass frame a Library card sits in — the shelf card itself is Home's. */
@Composable
internal fun LibraryCardFrame(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(LIBRARY_CARD_CORNER)
    Column(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f), shape)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), shape)
            .padding(10.dp),
    ) {
        content()
    }
}

/** The one shelf on this page that can be written to. */
@Composable
internal fun PlaylistShelf(
    shelf: HomeShelf,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: (ShelfItem) -> Unit,
    onNewPlaylist: () -> Unit,
    onImportSpotifyPlaylist: (() -> Unit)? = null,
    onShowAll: () -> Unit,
    pinnedPlaylists: List<String> = emptyList(),
) {
    val visibleItems = shelf.items.take(LIBRARY_ROW_MAX_ITEMS)
    Column(Modifier.padding(bottom = 28.dp)) {
        NeutralSectionHeader(
            title = shelf.title,
            subtitle = shelf.subtitle,
            onShowAll = onShowAll.takeIf { shelf.items.size > LIBRARY_ROW_MAX_ITEMS },
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(LIBRARY_GRID_SPACING),
            modifier = Modifier.padding(horizontal = PAGE_GUTTER).padding(bottom = 12.dp),
        ) {
            PlaylistActionButton(
                icon = LilyBloomIcons.Plus,
                label = stringResource(Res.string.new_playlist),
                onClick = onNewPlaylist,
                modifier = Modifier.weight(1f),
            )
            if (onImportSpotifyPlaylist != null) {
                PlaylistActionButton(
                    icon = LilyBloomIcons.Download,
                    label = stringResource(Res.string.import_spotify),
                    onClick = onImportSpotifyPlaylist,
                    logo = Res.drawable.spotify_logo,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        if (visibleItems.isNotEmpty()) {
            val shape = RoundedCornerShape(LIBRARY_CARD_CORNER)
            Column(
                Modifier
                    .padding(horizontal = PAGE_GUTTER)
                    .clip(shape)
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f), shape)
                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), shape)
                    .padding(vertical = 6.dp),
            ) {
                visibleItems.forEachIndexed { index, item ->
                    PlaylistRow(
                        item = item,
                        isPinned = item.browseId != null && item.browseId in pinnedPlaylists,
                        onClick = { onItemClick(item) },
                        onLongPress = { onItemLongPress(item) },
                    )
                    if (index < visibleItems.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 16.dp + 52.dp + 14.dp, end = 16.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f),
                        )
                    }
                }
            }
        }
    }
}

/** New playlist / Import as a neutral pill button, glyph then label. */
@Composable
internal fun PlaylistActionButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    logo: DrawableResource? = null,
) {
    val shape = RoundedCornerShape(LIBRARY_CARD_CORNER)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .heightIn(min = 52.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f), shape)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
    ) {
        if (logo != null) {
            Icon(
                painter = painterResource(logo),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(20.dp),
            )
        } else {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** One playlist row: vinyl cover, name, credit, pin mark when pinned, chevron. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun PlaylistRow(
    item: ShelfItem,
    isPinned: Boolean,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 68.dp)
            .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress)
            .contextClick(onLongPress)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        VinylArtwork(item.thumbnailUrl, 52.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.subtitle.isNotBlank()) {
                Text(
                    text = localizeCardSubtitle(item.subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (isPinned) {
            Icon(
                imageVector = LilyBloomIcons.Pin,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
        }
        Icon(
            imageVector = LilyBloomIcons.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .6f),
            modifier = Modifier.size(20.dp),
        )
    }
}
