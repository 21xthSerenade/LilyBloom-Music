package com.lilybloom.music.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.lilybloom.music.data.model.KeyedMix
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.model.UiState
import com.lilybloom.music.sharedui.resources.Res
import com.lilybloom.music.sharedui.resources.mixes_none
import com.lilybloom.music.sharedui.resources.mixes_yours
import com.lilybloom.music.sharedui.resources.retry
import com.lilybloom.music.sharedui.resources.stations_made_for_you
import com.lilybloom.music.sharedui.resources.all_filter
import com.lilybloom.music.ui.components.MessageState
import com.lilybloom.music.ui.components.PAGE_GUTTER
import com.lilybloom.music.ui.components.PullToRefresh
import com.lilybloom.music.ui.components.ShelfRow
import com.lilybloom.music.ui.components.SignInBanner
import com.lilybloom.music.ui.components.contextClick
import com.lilybloom.music.ui.components.feedSkeleton
import com.lilybloom.music.ui.components.longPressMenuClickable
import com.lilybloom.music.data.model.ROW_ART_PX
import com.lilybloom.music.data.model.CARD_ART_PX
import org.jetbrains.compose.resources.stringResource

/** YouTube Music's "Mixed for you" cards, laid out the way Apple Music lays out its. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MixesScreen(
    /** The large heading, drawn where Explore and Library draw theirs; null for none. */
    title: String?,
    state: UiState<List<KeyedMix>>,
    signedIn: Boolean,
    listState: LazyListState,
    onItemClick: (ShelfItem) -> Unit,
    onRetry: () -> Unit,
    onSignIn: () -> Unit,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    pullState: PullToRefreshState,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    /** Holding a card: the playlist menu, as on Home. */
    onItemLongPress: ((ShelfItem) -> Unit)? = null,
) {
    val sections = remember(state) { (state as? UiState.Success)?.data?.let(::groupMixes) }
    var selectedGenre by remember { mutableStateOf<String?>(null) }
    val activeGenre = selectedGenre?.takeIf { genre -> sections?.moods?.any { it.key == genre } == true }
    PullToRefresh(
        refreshing = refreshing,
        onRefresh = onRefresh,
        state = pullState,
        modifier = modifier,
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
        ) {
            if (title != null) {
                item(key = "title") {
                    Column {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.displayLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(
                            start = PAGE_GUTTER,
                            end = PAGE_GUTTER,
                            top = 8.dp,
                        ),
                    )
                    Text(
                        text = stringResource(Res.string.stations_made_for_you),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(
                            start = PAGE_GUTTER,
                            end = PAGE_GUTTER,
                            bottom = 18.dp,
                        ),
                    )
                    }
                }
            }
            if (!signedIn) {
                item(key = "sign-in") { SignInBanner(onSignIn = onSignIn) }
                return@LazyColumn
            }
            when (state) {
                is UiState.Loading -> feedSkeleton()
                is UiState.Error -> item(key = "error") {
                    MessageState(state.message, actionLabel = stringResource(Res.string.retry), onAction = onRetry)
                }
                is UiState.Success -> {
                    if (sections == null || sections.isEmpty) {
                        item(key = "empty") { MessageState(stringResource(Res.string.mixes_none)) }
                    } else {
                        if (sections.moods.isNotEmpty()) {
                            item(key = "genres") {
                                GenreChips(
                                    moods = sections.moods,
                                    selectedKey = activeGenre,
                                    onSelect = { selectedGenre = it },
                                )
                            }
                        }
                        if (activeGenre == null && sections.stations.isNotEmpty()) {
                            item(key = "stations") {
                                StationGrid(sections.stations, onItemClick, onItemLongPress)
                            }
                        }
                        if (activeGenre == null && sections.yours.isNotEmpty()) {
                            item(key = "yours") {
                                FeatureCarousel(
                                    title = stringResource(Res.string.mixes_yours),
                                    items = sections.yours,
                                    onItemClick = onItemClick,
                                    onItemLongPress = onItemLongPress,
                                )
                            }
                        }
                        sections.moods
                            .filter { activeGenre == null || it.key == activeGenre }
                            .forEach { mood ->
                                item(key = "mood:${mood.key}") {
                                    FeatureCarousel(
                                        title = mood.name,
                                        items = mood.items,
                                        onItemClick = onItemClick,
                                        onItemLongPress = onItemLongPress,
                                    )
                                }
                            }
                    }
                }
            }
        }
    }
}

/** The moods as neutral genre chips: All first, then one per mood. */
@Composable
private fun GenreChips(
    moods: List<MoodMixes>,
    selectedKey: String?,
    onSelect: (String?) -> Unit,
) {
    Row(
        modifier = Modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = PAGE_GUTTER)
            .padding(bottom = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        GenreChip(label = stringResource(Res.string.all_filter), selected = selectedKey == null) { onSelect(null) }
        moods.forEach { mood ->
            GenreChip(label = mood.name, selected = selectedKey == mood.key) { onSelect(mood.key) }
        }
    }
}

@Composable
private fun GenreChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(
                if (selected) Color.White
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f),
                CircleShape,
            )
            .border(
                width = 1.dp,
                color = if (selected) Color.White
                else MaterialTheme.colorScheme.outline.copy(alpha = 0.55f),
                shape = CircleShape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
            color = if (selected) Color.Black else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

/** The named mixes as square tiles, three across (six on a wide screen). */
@Composable
private fun StationGrid(
    items: List<ShelfItem>,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
) {
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = PAGE_GUTTER)
            .padding(bottom = 30.dp),
    ) {
        val columns = if (maxWidth >= WIDE_GRID_WIDTH) 4 else 2
        Column(verticalArrangement = Arrangement.spacedBy(TILE_SPACING)) {
            items.chunked(columns).forEachIndexed { rowIndex, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(TILE_SPACING)) {
                    row.forEachIndexed { columnIndex, item ->
                        StationTile(
                            item = item,
                            vinyl = rowIndex * columns + columnIndex < 6,
                            onClick = { onItemClick(item) },
                            onLongPress = onItemLongPress?.let { { it(item) } },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** One named mix, as a station card: a vinyl of its artwork on a neutral card. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StationTile(
    item: ShelfItem,
    vinyl: Boolean,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(if (vinyl) TILE_CORNER else COMPACT_TILE_CORNER)
    Column(
        modifier = modifier
            .clip(shape)
            .background(glassCardBrush(), shape)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), shape)
            .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress)
            .contextClick(onLongPress)
            .padding(
                horizontal = if (vinyl) 14.dp else 12.dp,
                vertical = if (vinyl) 16.dp else 12.dp,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (vinyl) {
            VinylArtwork(item.thumbnailUrl, 104.dp)
        } else {
            AsyncImage(
                model = item.thumbnailUrl.artworkAt(ROW_ART_PX),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(COMPACT_TILE_ART)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
        }
        Spacer(Modifier.height(if (vinyl) 12.dp else 8.dp))
        Text(
            text = item.title,
            style = if (vinyl) {
                MaterialTheme.typography.titleMedium
            } else {
                MaterialTheme.typography.titleSmall
            },
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
        if (item.subtitle.isNotBlank()) {
            Text(
                text = localizeCardSubtitle(item.subtitle),
                style = if (vinyl) {
                    MaterialTheme.typography.bodyMedium
                } else {
                    MaterialTheme.typography.bodySmall
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
