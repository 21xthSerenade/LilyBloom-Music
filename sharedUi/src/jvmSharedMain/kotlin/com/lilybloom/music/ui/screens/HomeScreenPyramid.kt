package com.lilybloom.music.ui.screens

import com.lilybloom.music.ui.components.contextClick
import com.lilybloom.music.sharedui.resources.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import com.lilybloom.music.ui.components.longPressMenuClickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.zIndex
import kotlin.math.abs
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.lilybloom.music.data.model.HomeShelf
import com.lilybloom.music.data.model.ROW_ART_PX
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.ui.components.PAGE_GUTTER
import com.lilybloom.music.ui.components.RowMoreButton
import com.lilybloom.music.ui.components.SearchPlayingBars
import com.lilybloom.music.ui.components.thumbnailBorder

/** Continue Listening's centre card against the page width, and its cap. */
private const val PYRAMID_CARD_FRACTION = 0.48f
private val PYRAMID_MAX_CARD = 232.dp

/** New Releases runs the same pyramid a size down. */
internal const val PYRAMID_SMALL_CARD_FRACTION = 0.40f
internal val PYRAMID_SMALL_MAX_CARD = 188.dp

/** How far apart neighbouring card centres sit, against the centre card's width. */
private const val PYRAMID_STEP_FRACTION = 0.49f

/** How far each step out from the centre drops, so the row reads as a pyramid. */
private val PYRAMID_DROP = 12.dp
internal val PYRAMID_SMALL_DROP = 9.dp

/** Artwork for pyramid cards. */
private const val PYRAMID_ART_PX = 800
internal const val PYRAMID_SMALL_ART_PX = 640

/** A shelf drawn as the pyramid carousel under its own heading. */
@Composable
internal fun PyramidCarouselShelf(
    shelf: HomeShelf,
    title: String,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    currentSong: Song?,
    isPlaying: Boolean,
    large: Boolean,
    laminated: Boolean = false,
) {
    Column(Modifier.padding(bottom = 26.dp)) {
        SectionHeader(title, shelf.subtitle, large = large)
        PyramidCarousel(
            items = shelf.items,
            onItemClick = onItemClick,
            onItemLongPress = onItemLongPress,
            isCurrentItem = shelf.items.playingItemMatcher(currentSong),
            isPlaying = isPlaying,
            cardFraction = PYRAMID_CARD_FRACTION,
            maxCardWidth = PYRAMID_MAX_CARD,
            artPx = PYRAMID_ART_PX,
            dropPerStep = PYRAMID_DROP,
            laminated = laminated,
        )
    }
}

/** The five-card pyramid: the centre card largest and in front. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PyramidCarousel(
    items: List<ShelfItem>,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    isCurrentItem: (ShelfItem) -> Boolean,
    isPlaying: Boolean,
    cardFraction: Float,
    maxCardWidth: Dp,
    artPx: Int,
    dropPerStep: Dp,
    laminated: Boolean = false,
) {
    if (items.isEmpty()) return
    val loops = items.size >= 5
    val pageCount = if (loops) items.size * PYRAMID_LOOP_REPEATS else items.size
    val initialPage = if (loops) items.size * (PYRAMID_LOOP_REPEATS / 2) else items.size / 2
    val pagerState = rememberPagerState(initialPage = initialPage, pageCount = { pageCount })
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val containerWidth = maxWidth
        val cardWidth = minOf(containerWidth * cardFraction, maxCardWidth)
        val step = cardWidth * PYRAMID_STEP_FRACTION
        val density = LocalDensity.current
        val pullPx = with(density) { (step - cardWidth).toPx() }
        val dropPx = with(density) { dropPerStep.toPx() }
        Column {
            HorizontalPager(
                state = pagerState,
                contentPadding = PaddingValues(horizontal = (containerWidth - cardWidth) / 2),
                beyondViewportPageCount = 2,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(cardWidth + dropPerStep * 2 + 6.dp),
            ) { page ->
                val item = items[page % items.size]
                fun offset(): Float =
                    page - (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(-abs(page - pagerState.currentPage).toFloat()),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Box(
                        modifier = Modifier
                            .size(cardWidth)
                            .graphicsLayer {
                                val o = offset()
                                val d = abs(o)
                                val scale = pyramidScale(d)
                                scaleX = scale
                                scaleY = scale
                                translationX = o * pullPx
                                translationY = minOf(d, 2.5f) * dropPx
                            }
                            .clip(ShelfCardShape)
                            .border(1.dp, Color.White.copy(alpha = 0.22f), ShelfCardShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .longPressMenuClickable(
                                onClick = { onItemClick(item) },
                                onLongClick = onItemLongPress?.let { { it(item) } },
                            )
                            .contextClick(onItemLongPress?.let { { it(item) } }),
                    ) {
                        AsyncImage(
                            model = item.thumbnailUrl.artworkAt(artPx),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Box(
                            Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    alpha = (abs(offset()) * 0.22f).coerceAtMost(0.5f)
                                }
                                .background(Color.Black),
                        )
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(PyramidScrimBrush),
                        )
                        if (laminated) {
                            val transition = rememberInfiniteTransition(
                                label = "continueListeningLaminatedShine",
                            )
                            val shine = transition.animateFloat(
                                initialValue = 0f,
                                targetValue = 1f,
                                animationSpec = infiniteRepeatable(
                                    animation = keyframes {
                                        durationMillis = 3600
                                        0f at 0 using LinearEasing
                                        1f at 1368 using LinearEasing
                                        1f at 3600
                                    },
                                    repeatMode = RepeatMode.Restart,
                                    initialStartOffset = StartOffset(
                                        ((page % items.size) * 450) % 1800,
                                    ),
                                ),
                                label = "continueListeningLaminatedShineProgress",
                            )
                            LaminatedGlass(
                                shine = shine,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        alpha = (1f - abs(offset()) * 0.28f).coerceIn(0.45f, 1f)
                                    },
                                outerCornerRadius = 23.dp,
                                innerCornerRadius = 18.dp,
                            )
                        }
                        if (isCurrentItem(item) && isPlaying) {
                            SearchPlayingBars(Modifier.align(Alignment.Center))
                        }
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(14.dp)
                                .graphicsLayer {
                                    alpha = (1f - abs(offset())).coerceIn(0f, 1f)
                                },
                        ) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val subtitle = localizeCardSubtitle(item.subtitle)
                            if (subtitle.isNotBlank()) {
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color.White.copy(alpha = 0.85f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
            val position by remember(pagerState, items.size) {
                derivedStateOf { pagerState.currentPage % items.size + 1 }
            }
            Text(
                text = "$position / ${items.size}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(top = 2.dp),
            )
        }
    }
}

/** Virtual repeats behind the looping pyramid; far more than a thumb reaches. */
private const val PYRAMID_LOOP_REPEATS = 200

/** Card scale by distance from the centre: 1, then 0.80, then 0.62, easing out. */
private fun pyramidScale(distance: Float): Float = when {
    distance <= 1f -> 1f - 0.20f * distance
    distance <= 2f -> 0.80f - 0.18f * (distance - 1f)
    else -> (0.62f - 0.10f * (distance - 2f)).coerceAtLeast(0.45f)
}

/** Charts as a numbered editorial list: rank, cover, title and credit. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ChartsList(
    items: List<ShelfItem>,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    isCurrentItem: (ShelfItem) -> Boolean,
    isPlaying: Boolean,
) {
    Column(Modifier.padding(horizontal = PAGE_GUTTER)) {
        items.forEachIndexed { index, item ->
            if (index > 0) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.08f)),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .longPressMenuClickable(
                        onClick = { onItemClick(item) },
                        onLongClick = onItemLongPress?.let { { it(item) } },
                    )
                    .contextClick(onItemLongPress?.let { { it(item) } })
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = (index + 1).toString().padStart(2, '0'),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.45f),
                    modifier = Modifier.width(44.dp),
                )
                Box(Modifier.size(52.dp)) {
                    AsyncImage(
                        model = item.thumbnailUrl.artworkAt(ROW_ART_PX),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .matchParentSize()
                            .clip(ChartsArtShape)
                            .thumbnailBorder(ChartsArtShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    )
                    if (isCurrentItem(item) && isPlaying) {
                        SearchPlayingBars(Modifier.align(Alignment.Center))
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val subtitle = localizeCardSubtitle(item.subtitle)
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (onItemLongPress != null) {
                    RowMoreButton(onClick = { onItemLongPress(item) })
                }
            }
        }
    }
}
