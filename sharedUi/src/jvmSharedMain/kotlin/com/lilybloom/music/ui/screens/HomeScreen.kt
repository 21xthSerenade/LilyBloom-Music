package com.lilybloom.music.ui.screens

import com.lilybloom.music.ui.components.trackArtSize
import com.lilybloom.music.ui.components.contextClick
import com.lilybloom.music.ui.AppUi
import com.lilybloom.music.sharedui.resources.*
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.DrawableResource
import androidx.compose.foundation.Image
import org.jetbrains.compose.resources.stringResource
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import com.lilybloom.music.ui.components.longPressMenuClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.lilybloom.music.ui.haptics.HapticsSettings
import com.lilybloom.music.ui.components.ShelfRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlin.random.Random
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.zIndex
import kotlin.math.abs
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.TextStyle
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cached
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Storage
import com.lilybloom.music.ui.icons.LilyBloomIcons
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import com.lilybloom.music.data.model.CARD_ART_PX
import com.lilybloom.music.data.model.HEADER_ART_PX
import com.lilybloom.music.data.model.HomeChip
import com.lilybloom.music.data.model.HomeLayout
import com.lilybloom.music.data.model.HomeSectionPref
import com.lilybloom.music.data.model.HomeShelf
import com.lilybloom.music.data.model.arrange
import com.lilybloom.music.data.model.ROW_ART_PX
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.model.ShelfLayout
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.TopPick
import com.lilybloom.music.data.model.TopPickMood
import com.lilybloom.music.data.model.UiState
import java.util.Locale
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.ui.components.MessageState
import com.lilybloom.music.ui.components.PAGE_GUTTER
import com.lilybloom.music.ui.components.RowMoreButton
import com.lilybloom.music.ui.components.PullToRefresh
import com.lilybloom.music.ui.components.SHELF_CARD_WIDTH
import com.lilybloom.music.ui.components.VideoThumbnails
import com.lilybloom.music.ui.components.SearchPlayingBars
import com.lilybloom.music.ui.components.SignInBanner
import com.lilybloom.music.ui.components.feedMoreSkeleton
import com.lilybloom.music.ui.components.feedSkeleton
import com.lilybloom.music.ui.components.recentlyPlayedSkeleton
import com.lilybloom.music.ui.components.thumbnailBorder
import com.lilybloom.music.ui.components.trackColumnWidth
import com.lilybloom.music.ui.player.MeshGradientBackground
import com.lilybloom.music.ui.player.MeshPalette

/** How far the Listen now heading and feed sit above the shared top inset. */
private val HOME_TITLE_LIFT = 28.dp

internal const val RECENTS_TITLE = "Recents"
internal const val RECENT_TRACKS_PER_COLUMN = 4

internal fun List<ShelfItem>.playingItemMatcher(song: Song?): (ShelfItem) -> Boolean {
    song ?: return { false }
    if (any { it.videoId == song.videoId }) return { it.videoId == song.videoId }
    val byName = firstOrNull { it.videoId != null && it.title == song.title && it.subtitle == song.artist }
        ?: return { false }
    return { it == byName }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: UiState<List<HomeShelf>>,
    listState: LazyListState,
    /** The tapped item and the recommendation shelf it came from. */
    onItemClick: (ShelfItem, String) -> Unit,
    onRetry: () -> Unit,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    pullState: PullToRefreshState,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues,
    /** The page's heading, or null for none — the desktop's pages carry no heading. */
    title: String?,
    signedIn: Boolean = true,
    onSignIn: (() -> Unit)? = null,
    /** Holding a card rather than tapping it. */
    onItemLongPress: ((ShelfItem) -> Unit)? = null,
    onLoadMore: (() -> Unit)? = null,
    loadingMore: Boolean = false,
    recentlyPlayedLoading: Boolean = false,
    currentSong: Song? = null,
    isPlaying: Boolean = false,
    /** The "Top Picks for You" row, drawn under Continue Listening. */
    topPicks: List<TopPick>? = null,
    topPicksLoading: Boolean = false,
    /** The signed-in account's name, for the personal station's "Name's Station". */
    listenerName: String? = null,
    onTopPickClick: ((TopPick, String) -> Unit)? = null,
    onTopPickLongPress: ((TopPick) -> Unit)? = null,
    /** A Find Your Mood tile, and its name. */
    onMoodClick: ((TopPickMood, String) -> Unit)? = null,
    /** Find Your Mood's Show all: every mood and activity. */
    onMoodsShowAll: () -> Unit = {},
    /** Whether the Top Picks and mood artwork may animate — see [LocalArtworkMotion]. */
    artworkMotion: Boolean = true,
    /** The Replay year story's button beside the wordmark, or null for none. */
    replayYear: ReplayYearBadge? = null,
    /** YouTube Music's chips across the top of Home (Energize, Workout, Relax…). */
    chips: List<HomeChip> = emptyList(),
    selectedChip: HomeChip? = null,
    /** A chip, or null for "All": the whole feed. */
    onChipSelect: ((HomeChip?) -> Unit)? = null,
    /** The listener's own order and visibility for the rows. */
    homeLayout: HomeLayout = HomeLayout.Default,
    /** The listening streak card at the very head of Home, built by the app. */
    streak: @Composable () -> Unit = {},
) {
    val speedDialOn by SpeedDialSetting.enabled.collectAsState()
    val chipFeed = selectedChip != null
    var moodSeed by rememberSaveable { mutableIntStateOf(Random.nextInt()) }
    LaunchedEffect(refreshing) { if (refreshing) moodSeed = Random.nextInt() }
    val feedReady = state !is UiState.Loading
    CompositionLocalProvider(
        LocalArtworkMotion provides (artworkMotion && feedReady),
        LocalArtworkImages provides feedReady,
    ) {
    PausedWhileScrolling(listState) {

    PullToRefresh(
        refreshing = refreshing,
        onRefresh = onRefresh,
        state = pullState,
        modifier = modifier,
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = if (title != null) {
                PaddingValues(
                    top = (contentPadding.calculateTopPadding() - HOME_TITLE_LIFT).coerceAtLeast(0.dp),
                    bottom = contentPadding.calculateBottomPadding(),
                )
            } else {
                contentPadding
            },
        ) {
            if (title != null) {
                item { HomeTitle(title, replayYear) }
            }
            if (!chipFeed) {
                item(key = "streak") { streak() }
            }
            if (!signedIn && onSignIn != null) {
                item {
                    SignInBanner(
                        onSignIn = onSignIn,
                        modifier = Modifier.padding(bottom = 8.dp),
                        motion = LocalArtworkMotion.current && !listState.isScrollInProgress,
                    )
                }
            }
            if (onChipSelect != null && chips.isNotEmpty()) {
                item(key = "home-chips") {
                    HomeChipRow(chips, selectedChip, onChipSelect)
                }
            }
            if (state is UiState.Loading && recentlyPlayedLoading && !chipFeed) {
                recentlyPlayedSkeleton()
            }
            if (state !is UiState.Success && onTopPickClick != null && !chipFeed &&
                homeLayout.isVisible(HomeLayout.TOP_PICKS)
            ) {
                when {
                    !topPicks.isNullOrEmpty() -> item(key = "top-picks") {
                        TopPicksShelf(
                            picks = topPicks,
                            listenerName = listenerName,
                            onClick = onTopPickClick,
                            onLongPress = onTopPickLongPress,
                        )
                    }
                    topPicks == null && topPicksLoading -> topPicksSkeleton()
                }
            }
            if (state is UiState.Loading && speedDialOn && !chipFeed) {
                speedDialSkeleton()
            }
            when (state) {
                is UiState.Loading -> feedSkeleton()
                is UiState.Error -> item {
                    MessageState(state.message, actionLabel = stringResource(Res.string.retry), onAction = onRetry)
                }
                is UiState.Success -> {
                    if (recentlyPlayedLoading && !chipFeed) {
                        recentlyPlayedSkeleton()
                    }
                    if (chipFeed && state.data.isEmpty()) {
                        item { MessageState(stringResource(Res.string.home_chip_empty)) }
                    }
                    if (!chipFeed && state.data.none { isContinueListeningShelf(it.title) && it.items.isNotEmpty() }) {
                        state.data.firstOrNull { it.items.isNotEmpty() }?.let { heroShelf ->
                            item(key = "home-hero") {
                                HomeHero(heroShelf.items.first()) { onItemClick(heroShelf.items.first(), heroShelf.title) }
                            }
                        }
                    }
                    homeRows(
                        shelves = state.data,
                        layout = if (chipFeed) HomeLayout.Default else homeLayout,
                        topPicks = topPicks,
                        topPicksLoading = topPicksLoading,
                        listenerName = listenerName,
                        onTopPickClick = onTopPickClick.takeUnless { chipFeed },
                        onTopPickLongPress = onTopPickLongPress,
                        onMoodClick = onMoodClick.takeUnless { chipFeed },
                        onMoodsShowAll = onMoodsShowAll,
                        moodSeed = moodSeed,
                        onItemClick = onItemClick,
                        onItemLongPress = onItemLongPress,
                        currentSong = currentSong,
                        isPlaying = isPlaying,
                        speedDialGrid = speedDialOn && !chipFeed,
                        pinLeadRows = !chipFeed,
                    )
                    if (loadingMore) feedMoreSkeleton()
                }
            }
        }
    }

    }
    }

    if (onLoadMore != null && state is UiState.Success) {
        val loadMore by rememberUpdatedState(onLoadMore)
        LaunchedEffect(listState, loadingMore) {
            snapshotFlow {
                val layout = listState.layoutInfo
                (layout.visibleItemsInfo.lastOrNull()?.index ?: -1) to layout.totalItemsCount
            }.collect { (lastVisible, total) ->
                if (!loadingMore && total > 0 && lastVisible >= total - 3) loadMore()
            }
        }
    }
}

/** Home's chips, as YouTube Music draws them. */
@Composable
private fun HomeChipRow(
    chips: List<HomeChip>,
    selected: HomeChip?,
    onSelect: (HomeChip?) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    LazyRow(
        modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
        contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
        horizontalArrangement = Arrangement.spacedBy(CHIP_SPACING),
    ) {
        itemsIndexed(chips, key = { index, chip -> "${chip.title}#$index" }) { _, chip ->
            HomeChipItem(
                title = chip.title,
                selected = chip == selected,
                onClick = {
                    if (HapticsSettings.enabled) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    onSelect(if (chip == selected) null else chip)
                },
            )
        }
    }
}

@Composable
private fun HomeChipItem(title: String, selected: Boolean, onClick: () -> Unit) {
    val ink = MaterialTheme.colorScheme.onSurface
    val fill by animateColorAsState(if (selected) androidx.compose.ui.graphics.Color.White else ink.copy(alpha = CHIP_FILL_ALPHA), label = "chipFill")
    val label by animateColorAsState(if (selected) androidx.compose.ui.graphics.Color.Black else ink, label = "chipLabel")
    Box(
        modifier = Modifier
            .clip(ChipShape)
            .background(fill)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = label,
            maxLines = 1,
        )
    }
}

internal val ChipShape = RoundedCornerShape(999.dp)

/** The feed's card shapes and constant scrims, built once. */
internal val ShelfCardShape = RoundedCornerShape(24.dp)
internal val CompactRowArtShape = RoundedCornerShape(18.dp)
internal val ChartsArtShape = RoundedCornerShape(12.dp)
internal val HeroShape = RoundedCornerShape(32.dp)

internal val HeroScrimBrush = Brush.verticalGradient(
    listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f)),
)

internal val PyramidScrimBrush = Brush.verticalGradient(
    0.55f to Color.Transparent,
    1f to Color.Black.copy(alpha = 0.72f),
)

private val CHIP_SPACING = 8.dp
/** The unselected chip's fill: the page's ink, faint enough to sit on the backdrop. */
private const val CHIP_FILL_ALPHA = 0.1f
