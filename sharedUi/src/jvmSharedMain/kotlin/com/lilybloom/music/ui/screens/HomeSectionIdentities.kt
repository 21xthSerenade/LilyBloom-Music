package com.lilybloom.music.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.lilybloom.music.data.model.CARD_ART_PX
import com.lilybloom.music.data.model.HomeShelf
import com.lilybloom.music.data.model.ROW_ART_PX
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.TopPickMood
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.ui.components.PAGE_GUTTER
import com.lilybloom.music.ui.components.RowMoreButton
import com.lilybloom.music.ui.components.SearchPlayingBars
import com.lilybloom.music.ui.components.ShelfRow
import com.lilybloom.music.ui.components.contextClick
import com.lilybloom.music.ui.components.longPressMenuClickable
import com.lilybloom.music.ui.components.thumbnailBorder
import com.lilybloom.music.ui.components.trackArtSize
import com.lilybloom.music.ui.components.trackColumnWidth
import com.lilybloom.music.ui.player.PlayerSettings
import kotlin.math.abs

/**
 * The three Home sections with an identity of their own, distinct from the
 * hero carousel and the laminated Continue Listening pyramid: Find Your Mood
 * as aurora tiles, New albums & singles as a vinyl shelf, and Listen again
 * as compact memory rows. Everything here is static or scroll-driven only:
 * no infinite animation, so reduce-motion and a still feed cost nothing.
 */

/** Aurora wash behind a mood emblem: the mood's own colours, blurred into ribbons. */
@Composable
internal fun AuroraMoodBackdrop(mood: TopPickMood, style: MoodStyle, modifier: Modifier = Modifier) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    // Deterministic per mood, so neighbouring tiles never share a sky.
    val seed = remember(mood) { (mood.ordinal * 37 % 100) / 100f }
    val base = remember(style, dark) {
        if (dark) lerp(style.background, Color.Black, 0.28f)
        else lerp(style.background, Color.White, 0.12f)
    }
    val glow = style.stroke
    val crest = style.eyebrow
    Canvas(modifier) {
        drawRect(base)
        // Two soft aurora pools, opposite corners, drifting with the seed.
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(glow.copy(alpha = 0.55f), Color.Transparent),
                center = Offset(size.width * (0.18f + 0.3f * seed), size.height * 0.08f),
                radius = size.width * 0.72f,
            ),
            radius = size.width * 0.72f,
            center = Offset(size.width * (0.18f + 0.3f * seed), size.height * 0.08f),
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(crest.copy(alpha = 0.42f), Color.Transparent),
                center = Offset(size.width * (0.92f - 0.25f * seed), size.height * 0.62f),
                radius = size.width * 0.62f,
            ),
            radius = size.width * 0.62f,
            center = Offset(size.width * (0.92f - 0.25f * seed), size.height * 0.62f),
        )
        // One diagonal ribbon across the upper half, fading at both ends.
        val ribbonY = size.height * (0.3f + 0.18f * seed)
        drawLine(
            brush = Brush.linearGradient(
                colors = listOf(Color.Transparent, crest.copy(alpha = 0.5f), Color.Transparent),
                start = Offset(0f, ribbonY + size.height * 0.16f),
                end = Offset(size.width, ribbonY - size.height * 0.16f),
            ),
            start = Offset(-size.width * 0.05f, ribbonY + size.height * 0.18f),
            end = Offset(size.width * 1.05f, ribbonY - size.height * 0.18f),
            strokeWidth = size.height * 0.14f,
        )
        // Ground the tile so the title stays legible in either theme.
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.38f)),
                startY = size.height * 0.45f,
                endY = size.height,
            ),
        )
    }
}

private val VINYL_COVER = 132.dp
private val VINYL_DISC = 124.dp
private val VINYL_PEEK = 36.dp
private val VINYL_ITEM_WIDTH = VINYL_COVER + VINYL_PEEK
private val VINYL_ITEM_GAP = 18.dp
private val VinylCoverShape = RoundedCornerShape(14.dp)

/** Label colours for the discs, warm and muted so covers stay the loud part. */
private val VINYL_LABELS = listOf(
    Color(0xFF8C4A3C), Color(0xFFB07D2B), Color(0xFF5F6F3E),
    Color(0xFF7A3B4F), Color(0xFF4E5D6C), Color(0xFF9A6B4F),
)

/** New albums & singles: covers standing on a shelf, each disc peeking out. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun VinylShelf(
    shelf: HomeShelf,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    currentSong: Song?,
    isPlaying: Boolean,
) {
    val rowState = rememberLazyListState()
    val reduceAnimation by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    val motion = LocalArtworkMotion.current && !reduceAnimation
    val isCurrentItem = shelf.items.playingItemMatcher(currentSong)
    Column(Modifier.padding(bottom = 26.dp)) {
        SectionHeader(shelf.title, shelf.subtitle, large = true)
        ShelfRow(
            contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
            horizontalArrangement = Arrangement.spacedBy(0.dp),
            state = rowState,
        ) {
            itemsIndexed(
                shelf.items,
                key = { index, item -> "${item.videoId ?: item.browseId ?: item.title}#$index" },
            ) { index, item ->
                VinylShelfItem(
                    item = item,
                    index = index,
                    motion = motion,
                    rowState = rowState,
                    onClick = { onItemClick(item) },
                    onLongPress = onItemLongPress?.let { { it(item) } },
                    isCurrent = isCurrentItem(item),
                    isPlaying = isCurrentItem(item) && isPlaying,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VinylShelfItem(
    item: ShelfItem,
    index: Int,
    motion: Boolean,
    rowState: androidx.compose.foundation.lazy.LazyListState,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)?,
    isCurrent: Boolean,
    isPlaying: Boolean,
) {
    val seed = remember(item.title, item.browseId, item.videoId) {
        (item.browseId ?: item.videoId ?: item.title).hashCode()
    }
    val baseRotation = remember(seed) { (seed % 41 - 20).toFloat() }
    val label = VINYL_LABELS[(seed and Int.MAX_VALUE) % VINYL_LABELS.size]
    val hole = MaterialTheme.colorScheme.background
    Column(
        modifier = Modifier
            .width(VINYL_ITEM_WIDTH + VINYL_ITEM_GAP)
            .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress)
            .contextClick(onLongPress),
    ) {
        Box(Modifier.width(VINYL_ITEM_WIDTH).height(VINYL_COVER)) {
            // The disc, tucked behind the cover with its edge showing. Scroll
            // turns it and slides the peek; read in the layer phase only, so
            // scrolling recomposes nothing.
            Canvas(
                Modifier
                    .align(Alignment.CenterStart)
                    .offset(x = VINYL_ITEM_WIDTH - VINYL_DISC)
                    .size(VINYL_DISC)
                    .graphicsLayer {
                        rotationZ = baseRotation
                        if (motion) {
                            val info = rowState.layoutInfo
                            val placed = info.visibleItemsInfo.firstOrNull { it.index == index }
                            val viewport = info.viewportSize.width
                            if (placed != null && viewport > 0) {
                                val delta = ((placed.offset + placed.size / 2f) - viewport / 2f) / viewport
                                val clamped = delta.coerceIn(-1f, 1f)
                                rotationZ = baseRotation + clamped * 42f
                                translationX = -abs(clamped) * 10.dp.toPx()
                            }
                        }
                    },
            ) {
                val radius = size.minDimension / 2f
                drawCircle(Color(0xFF141416), radius = radius)
                // Grooves.
                listOf(0.92f, 0.82f, 0.72f, 0.62f, 0.52f).forEach { share ->
                    drawCircle(
                        Color.White.copy(alpha = 0.07f),
                        radius = radius * share,
                        style = Stroke(width = radius * 0.012f),
                    )
                }
                // One bright arc so the rotation reads while scrolling.
                drawArc(
                    Color.White.copy(alpha = 0.28f),
                    startAngle = -70f,
                    sweepAngle = 52f,
                    useCenter = false,
                    topLeft = Offset(size.width * 0.09f, size.height * 0.09f),
                    size = androidx.compose.ui.geometry.Size(size.width * 0.82f, size.height * 0.82f),
                    style = Stroke(width = radius * 0.03f),
                )
                drawCircle(label, radius = radius * 0.34f)
                drawCircle(
                    Color.White.copy(alpha = 0.35f),
                    radius = radius * 0.34f,
                    style = Stroke(width = radius * 0.012f),
                )
                drawCircle(hole, radius = radius * 0.075f)
            }
            Box(
                Modifier
                    .size(VINYL_COVER)
                    .clip(VinylCoverShape)
                    .thumbnailBorder(VinylCoverShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                AsyncImage(
                    model = item.thumbnailUrl.artworkAt(CARD_ART_PX),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                if (isCurrent && isPlaying) SearchPlayingBars(Modifier.align(Alignment.Center))
            }
        }
        // The shelf plank, continuous across items through the gap.
        Spacer(Modifier.height(7.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.16f)),
        )
        Spacer(Modifier.height(10.dp))
        Column(Modifier.width(VINYL_ITEM_WIDTH)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = localizeCardSubtitle(item.subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Rows stacked in one memory panel before the next page peeks in. */
private const val MEMORY_ROWS_PER_PANEL = 3
private val MemoryPanelShape = RoundedCornerShape(20.dp)
private val MemoryArtShape = RoundedCornerShape(13.dp)

/** Listen again: compact memory rows in frosted panels, three to a page. */
@Composable
internal fun ListenAgainMemoryShelf(
    shelf: HomeShelf,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    currentSong: Song?,
    isPlaying: Boolean,
) {
    val isCurrentItem = shelf.items.playingItemMatcher(currentSong)
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Column(Modifier.padding(bottom = 26.dp)) {
        SectionHeader(shelf.title, shelf.subtitle, large = true)
        BoxWithConstraints {
            val panelWidth = trackColumnWidth(maxWidth)
            ShelfRow(
                contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                itemsIndexed(
                    shelf.items.chunked(MEMORY_ROWS_PER_PANEL),
                    key = { index, panel ->
                        "${panel.firstOrNull()?.let { it.videoId ?: it.browseId ?: it.title }}#$index"
                    },
                ) { _, panel ->
                    Column(
                        Modifier
                            .width(panelWidth)
                            .clip(MemoryPanelShape)
                            .background(
                                MaterialTheme.colorScheme.onBackground
                                    .copy(alpha = if (dark) 0.06f else 0.04f),
                            )
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                                MemoryPanelShape,
                            )
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        panel.forEachIndexed { rowIndex, item ->
                            if (rowIndex > 0) {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(start = 56.dp)
                                        .height(1.dp)
                                        .background(
                                            MaterialTheme.colorScheme.onBackground.copy(alpha = 0.08f),
                                        ),
                                )
                            }
                            MemoryRow(
                                item = item,
                                onClick = { onItemClick(item) },
                                onLongPress = onItemLongPress?.let { { it(item) } },
                                isCurrent = isCurrentItem(item),
                                isPlaying = isCurrentItem(item) && isPlaying,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MemoryRow(
    item: ShelfItem,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)?,
    isCurrent: Boolean,
    isPlaying: Boolean,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress)
            .contextClick(onLongPress)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The memory dot on its rail, level with the artwork.
        Box(
            Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(
                    if (isCurrent) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                    },
                ),
        )
        Spacer(Modifier.width(10.dp))
        Box(Modifier.trackArtSize(44.dp, item.isVideo)) {
            AsyncImage(
                model = item.thumbnailUrl.artworkAt(ROW_ART_PX),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .clip(MemoryArtShape)
                    .thumbnailBorder(MemoryArtShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
            if (isCurrent && isPlaying) SearchPlayingBars(Modifier.align(Alignment.Center))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = localizeCardSubtitle(item.subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onLongPress != null) {
            RowMoreButton(onClick = onLongPress)
        }
    }
}
