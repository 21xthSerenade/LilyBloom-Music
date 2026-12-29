package com.lilybloom.music.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import kotlin.random.Random
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import com.lilybloom.music.ui.components.libraryGrid
import com.lilybloom.music.ui.components.LIBRARY_GRID_SPACING
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.clickable
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lilybloom.music.data.model.TopPickMood
import com.lilybloom.music.sharedui.resources.*
import com.lilybloom.music.ui.components.PAGE_GUTTER
import com.lilybloom.music.ui.components.ShelfRow
import com.lilybloom.music.ui.components.thumbnailBorder
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** Find Your Mood on Home: wide aurora tiles, unlike the square grid page. */
@Composable
internal fun FindYourMoodShelf(
    onClick: (TopPickMood, String) -> Unit,
    onShowAll: () -> Unit,
    seed: Int = 0,
) {
    val rowState = rememberLazyListState()
    val moods = remember(seed) { TopPickMood.entries.filter { it.isCoreMood }.shuffled(Random(seed)) }
    LaunchedEffect(seed) { rowState.scrollToItem(0) }
    Column(Modifier.padding(bottom = 26.dp)) {
        SectionHeader(stringResource(Res.string.find_your_mood), onShowAll = onShowAll, large = true)
        ShelfRow(
            contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            state = rowState,
        ) {
            items(moods, key = { it.name }) { mood ->
                MoodTile(mood, onClick, Modifier.width(AURORA_MOOD_TILE_WIDTH), aurora = true)
            }
        }
    }
}

/** Every mood and activity, laid out as the Library's Show all grid is. */
@Composable
fun MoodGridPage(
    gridState: LazyGridState,
    onClick: (TopPickMood, String) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val grid = libraryGrid(maxWidth - PAGE_GUTTER * 2)
        LazyVerticalGrid(
            columns = GridCells.Fixed(grid.columns),
            state = gridState,
            contentPadding = contentPadding,
            horizontalArrangement = Arrangement.spacedBy(LIBRARY_GRID_SPACING),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier.padding(horizontal = PAGE_GUTTER),
        ) {
            gridItems(TopPickMood.entries, key = { it.name }) { mood ->
                MoodTile(mood, onClick, Modifier.fillMaxWidth())
            }
        }
    }
}

private val AURORA_MOOD_TILE_WIDTH = 172.dp
private val AuroraMoodShape = RoundedCornerShape(24.dp)

/**
 * A mood tile. On Home ([aurora]) it is a wide aurora card with its name and
 * line inside; in the Show all grid it stays a square tile, name under it.
 */
@Composable
private fun MoodTile(
    mood: TopPickMood,
    onClick: (TopPickMood, String) -> Unit,
    modifier: Modifier,
    aurora: Boolean = false,
) {
    val title = stringResource(mood.titleRes())
    val style = remember(mood) { mood.style() }
    Column(modifier.clickable { onClick(mood, title) }) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(if (aurora) 4f / 3f else 1f)
                .clip(if (aurora) AuroraMoodShape else RoundedCornerShape(12.dp))
                .thumbnailBorder(if (aurora) AuroraMoodShape else RoundedCornerShape(12.dp)),
        ) {
            if (aurora) {
                // Static aurora, still emblem: no frame is ever requested,
                // so reduce-motion and scrolling pay nothing for this tile.
                AuroraMoodBackdrop(mood, style, Modifier.fillMaxSize())
                MoodArt(
                    mood, style, Modifier.fillMaxSize(),
                    square = false, still = true, transparentBackground = true,
                )
                Column(
                    Modifier.align(Alignment.BottomStart).padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(mood.lineRes()),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                MoodArt(mood, style, Modifier.fillMaxSize(), square = true, still = true)
            }
            Icon(
                painter = painterResource(Res.drawable.ic_lily_white),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 8.dp, end = 8.dp)
                    .height(11.dp)
                    .aspectRatio(730f / 484f),
            )
        }
        if (!aurora) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
