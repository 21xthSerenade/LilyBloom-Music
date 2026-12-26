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

/** [logo], when set, is drawn in place of [icon] — a service's own mark. */
data class LibraryLink(
    val item: ShelfItem,
    val icon: ImageVector,
    val logo: DrawableResource? = null,
    /** How many songs the folder holds, when the platform can count them cheaply. */
    val count: Int? = null,
)

/** A section heading for Library and Radio: title, optional subtitle. */
@Composable
internal fun NeutralSectionHeader(
    title: String,
    subtitle: String = "",
    onShowAll: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .padding(horizontal = PAGE_GUTTER, vertical = 10.dp)
            .fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = localizeShelfTitle(title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val displaySubtitle = localizeShelfSubtitle(subtitle)
            if (displaySubtitle.isNotBlank()) {
                Text(
                    text = displaySubtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (onShowAll != null) {
            Text(
                text = stringResource(Res.string.show_all),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onShowAll)
                    .padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
            )
        }
    }
}

/** The counts at the head of the page, in one neutral strip: a number over its label. */
@Composable
internal fun LibraryStats(stats: List<Pair<String, Int>>) {
    val shape = RoundedCornerShape(LIBRARY_CARD_CORNER)
    Row(
        modifier = Modifier
            .padding(horizontal = PAGE_GUTTER)
            .padding(bottom = 16.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f), shape)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), shape)
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        stats.forEachIndexed { index, (label, count) ->
            if (index > 0) {
                Box(
                    Modifier
                        .width(1.dp)
                        .height(34.dp)
                        .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }
}

/** The folders that get a large tile; everything else stays a plain row. */
private val PRIMARY_LINK_IDS = setOf("local:downloads", "local:all", "local:cache", "app:history")

/** The device folders: Downloads, Local Music. */
@Composable
internal fun LibraryLinkList(
    links: List<LibraryLink>,
    onClick: (ShelfItem) -> Unit,
) {
    val tiles = links.filter { it.item.browseId in PRIMARY_LINK_IDS }
    val rows = links.filter { it.item.browseId !in PRIMARY_LINK_IDS }
    Column(Modifier.padding(horizontal = PAGE_GUTTER).padding(top = 18.dp, bottom = 24.dp)) {
        tiles.chunked(2).forEach { rowLinks ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(LIBRARY_GRID_SPACING),
                modifier = Modifier.padding(bottom = LIBRARY_GRID_SPACING),
            ) {
                rowLinks.forEach { link ->
                    LibraryLinkTile(
                        link,
                        onClick = { onClick(link.item) },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (rowLinks.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        if (rows.isNotEmpty()) {
            val shape = RoundedCornerShape(LIBRARY_CARD_CORNER)
            Column(
                Modifier
                    .clip(shape)
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f), shape)
                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), shape)
                    .padding(vertical = 6.dp),
            ) {
                rows.forEachIndexed { index, link ->
                    LibraryLinkRow(link, onClick = { onClick(link.item) })
                    if (index < rows.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(
                                start = 16.dp + LINK_ICON_DISC_SIZE + LINK_ICON_GAP,
                                end = 16.dp,
                            ),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f),
                        )
                    }
                }
            }
        }
    }
}

/** One large folder tile: neutral glyph disc, name, and its count (or subtitle). */
@Composable
private fun LibraryLinkTile(
    link: LibraryLink,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(LIBRARY_CARD_CORNER)
    val image = link.item.thumbnailUrl
    Box(
        modifier = modifier
            .heightIn(min = 118.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f), shape)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), shape)
            .clickable(onClick = onClick),
    ) {
        if (image != null) {
            AsyncImage(
                model = image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
            Box(
                Modifier.matchParentSize().background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.08f), Color.Black.copy(alpha = 0.58f)),
                    ),
                ),
            )
        }
        Column(Modifier.padding(16.dp)) {
            LibraryLinkGlyph(link, onImage = image != null)
            Spacer(Modifier.height(12.dp))
            Text(
                text = link.item.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (image != null) Color.White else MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = link.count?.let { "$it songs" } ?: link.item.subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = if (image != null) Color.White.copy(alpha = 0.82f)
                else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** A secondary folder as a plain row: glyph disc, name, chevron. */
@Composable
private fun LibraryLinkRow(link: LibraryLink, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 62.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
    ) {
        LibraryLinkGlyph(link)
        Spacer(Modifier.width(LINK_ICON_GAP))
        Column(Modifier.weight(1f)) {
            Text(
                text = link.item.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (link.item.subtitle.isNotBlank()) {
                Text(
                    text = link.item.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Icon(
            imageVector = LilyBloomIcons.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .6f),
            modifier = Modifier.size(20.dp),
        )
    }
}

/** A folder's glyph in a neutral disc; a service logo is tinted the same way. */
@Composable
private fun LibraryLinkGlyph(link: LibraryLink, onImage: Boolean = false) {
    Box(
        modifier = Modifier
            .size(LINK_ICON_DISC_SIZE)
            .clip(CircleShape)
            .background(
                if (onImage) Color.White.copy(alpha = 0.20f)
                else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.06f),
                CircleShape,
            )
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (link.logo != null) {
            Icon(
                painter = painterResource(link.logo),
                contentDescription = null,
                tint = if (onImage) Color.White else MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(LINK_ICON_SIZE),
            )
        } else {
            Icon(
                imageVector = link.icon,
                contentDescription = null,
                tint = if (onImage) Color.White else MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(LINK_ICON_SIZE),
            )
        }
    }
}

/** Small vinyl artwork: solid black centre (10% of the diameter), cover ring out to 70%. */
@Composable
internal fun VinylArtwork(thumbnailUrl: String?, size: androidx.compose.ui.unit.Dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(
                VinylGrooveBrush,
                CircleShape,
            )
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = thumbnailUrl.artworkAt(ROW_ART_PX),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size * 0.70f)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
        )
        Box(
            Modifier
                .size(size * 0.10f)
                .clip(CircleShape)
                .background(Color.Black, CircleShape)
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), CircleShape),
        )
    }
}

/** The vinyl's glossy groove ring; constant, so built once. */
private val VinylGrooveBrush = Brush.sweepGradient(
    listOf(Color.Black, Color(0xFF3A3A3A), Color.Black, Color(0xFF222222), Color.Black),
)

private val LINK_ICON_SIZE = 24.dp
private val LINK_ICON_DISC_SIZE = 48.dp
private val LINK_ICON_GAP = 14.dp

/** Every Library card's corner: shelves, grid and the folder list alike. */
internal val LIBRARY_CARD_CORNER = 24.dp
