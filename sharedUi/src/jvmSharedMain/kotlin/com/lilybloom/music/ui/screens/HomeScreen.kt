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

private const val RECENTS_TITLE = "Recents"
private const val RECENT_TRACKS_PER_COLUMN = 4

internal fun List<ShelfItem>.playingItemMatcher(song: Song?): (ShelfItem) -> Boolean {
    song ?: return { false }
    // The card that was played, when the shelf holds it, and only that one —
    // see [com.lilybloom.music.data.model.playingRowMatcher], which rows use.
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
    /**
     * Holding a card rather than tapping it. Every card on the feed answers,
     * whichever kind it is: the caller reads the item the same way it does for
     * a tap, so a track card opens the track menu and a card that points at a
     * collection opens the album / playlist one.
     */
    onItemLongPress: ((ShelfItem) -> Unit)? = null,
    // Explore doesn't page — only Home has a continuation worth following.
    onLoadMore: (() -> Unit)? = null,
    loadingMore: Boolean = false,
    recentlyPlayedLoading: Boolean = false,
    currentSong: Song? = null,
    isPlaying: Boolean = false,
    /**
     * The "Top Picks for You" row, drawn under Continue Listening. Null while
     * it has not been built yet, empty when there is nothing to pick from.
     * The row is only drawn by a caller that can act on it, i.e. passes
     * [onTopPickClick].
     */
    topPicks: List<TopPick>? = null,
    topPicksLoading: Boolean = false,
    /** The signed-in account's name, for the personal station's "Name's Station". */
    listenerName: String? = null,
    onTopPickClick: ((TopPick, String) -> Unit)? = null,
    onTopPickLongPress: ((TopPick) -> Unit)? = null,
    /** A Find Your Mood tile, and its name. The shelf is only drawn when this is set. */
    onMoodClick: ((TopPickMood, String) -> Unit)? = null,
    /** Find Your Mood's Show all: every mood and activity. */
    onMoodsShowAll: () -> Unit = {},
    /** Whether the Top Picks and mood artwork may animate — see [LocalArtworkMotion]. */
    artworkMotion: Boolean = true,
    /** The Replay year story's button beside the wordmark, or null for none. See [ReplayYearButton]. */
    replayYear: ReplayYearBadge? = null,
    /**
     * YouTube Music's chips across the top of Home (Energize, Workout,
     * Relax…). The row is only drawn when [onChipSelect] is set. While one is
     * [selectedChip], [state] is that chip's feed and the page's own shelves
     * (Top Picks, Find Your Mood, Recents) step aside, as on the official app.
     */
    chips: List<HomeChip> = emptyList(),
    selectedChip: HomeChip? = null,
    /** A chip, or null for "All": the whole feed. */
    onChipSelect: ((HomeChip?) -> Unit)? = null,
    /**
     * The listener's own order and visibility for the rows. An empty layout is
     * the default: the feed's order, every row shown. Not applied to a chip's
     * feed, which is YouTube's category page rather than the listener's Home.
     */
    homeLayout: HomeLayout = HomeLayout.Default,
    /** The listening streak card at the very head of Home, built by the app. */
    streak: @Composable () -> Unit = {},
) {
    // YouTube's Listen again drawn as Speed dial, a grid at the head of Home
    // (see [SpeedDialShelf]); off leaves the shelf as the feed's other rows are.
    val speedDialOn by SpeedDialSetting.enabled.collectAsState()
    val chipFeed = selectedChip != null
    // Find Your Mood's order: shuffled anew on each launch and each pull to
    // refresh, held still while the page is scrolled or left and come back to.
    var moodSeed by rememberSaveable { mutableIntStateOf(Random.nextInt()) }
    LaunchedEffect(refreshing) { if (refreshing) moodSeed = Random.nextInt() }
    // Top Picks' pictures and motion wait for the feed — see LocalArtworkImages.
    val feedReady = state !is UiState.Loading
    CompositionLocalProvider(
        LocalArtworkMotion provides (artworkMotion && feedReady),
        LocalArtworkImages provides feedReady,
    ) {
    // The loops also hold still while the feed is being scrolled — see
    // LocalArtworkScrolling for why that is asked rather than provided.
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
            // The heading sits higher than the other tabs' first row: pull the
            // whole feed up by [HOME_TITLE_LIFT] with it.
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
                    // Read in this item, so a scroll starting or ending
                    // recomposes the banner alone.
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
            // Continue Listening leads Home, Top Picks under it (see
            // [withContinueAndTopPicksLeading]), so the placeholders hold
            // those places while the feed is still on its way: the Recents
            // skeleton first, then Top Picks, then the Speed dial grid.
            if (state is UiState.Loading && recentlyPlayedLoading && !chipFeed) {
                recentlyPlayedSkeleton()
            }
            // Top Picks can paint before the feed lands. Once it has, every
            // row — Continue Listening, Top Picks, moods and shelves alike —
            // is drawn by [homeRows], with the two lead rows pinned.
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
                    // A chip's feed is YouTube's category page: the page's own
                    // rows step aside, and the listener's Home order is not
                    // imposed on shelves it was never arranged for.
                    // The Continue Listening pyramid is Home's hero when the
                    // feed carries that shelf; the featured card only stands
                    // in for a feed without one (signed out, empty history).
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
                        // A chip's feed is YouTube's page, not the listener's Home.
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
        // Re-checked on every layout change, rather than on the rising edge of
        // "the tail is in view". A page that appends only a shelf or two leaves
        // the list still near its end, so an edge-triggered effect would never
        // fire a second time: the feed dead-ended at the bottom with no
        // skeleton and no request in flight to explain it. Restarting on
        // [loadingMore] re-checks the moment a page settles, so the next one is
        // asked for while the tail is still on screen to show it loading.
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

/**
 * Home's chips, as YouTube Music draws them: separate rounded rectangles in a
 * faint fill that scroll sideways, the selected one solid. There is no "All":
 * tapping the selected chip again clears it, back to the whole feed.
 */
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
        // Keyed by identity, not position: a refreshed chip row used to
        // hand each recycled slot the next chip's remembered state.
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

private val ChipShape = RoundedCornerShape(999.dp)

/**
 * The feed's card shapes and constant scrims, built once. Allocated in
 * composition they were new objects on every recomposition of every
 * card — and a fresh brush is a fresh shader for the card to draw with.
 */
private val ShelfCardShape = RoundedCornerShape(24.dp)
private val CompactRowArtShape = RoundedCornerShape(18.dp)
private val ChartsArtShape = RoundedCornerShape(12.dp)
private val HeroShape = RoundedCornerShape(32.dp)

private val HeroScrimBrush = Brush.verticalGradient(
    listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f)),
)

private val PyramidScrimBrush = Brush.verticalGradient(
    0.55f to Color.Transparent,
    1f to Color.Black.copy(alpha = 0.72f),
)

private val CHIP_SPACING = 8.dp
/** The unselected chip's fill: the page's ink, faint enough to sit on the backdrop. */
private const val CHIP_FILL_ALPHA = 0.1f

/**
 * Home's rows in the listener's order, under its two lead rows.
 *
 * [shelves] is the feed as it arrived; the layout is an arrangement of keys,
 * so this builds the feed's own order first (Top Picks, the lead shelf, Find
 * Your Mood, the rest) and lets [HomeLayout.arrange] reorder and hide it. A
 * row the layout has never seen stays at the end, in feed order, which is how
 * a shelf YouTube has just added, or a built-in added in a later version,
 * appears without the listener having to opt in.
 *
 * Continue Listening and Top Picks for You are the exception when
 * [pinLeadRows] is set: they open Home, in that order, whatever order the
 * layout holds them in. Hiding either one in the layout still hides it.
 */
private fun androidx.compose.foundation.lazy.LazyListScope.homeRows(
    shelves: List<HomeShelf>,
    layout: HomeLayout,
    topPicks: List<TopPick>?,
    topPicksLoading: Boolean,
    listenerName: String?,
    onTopPickClick: ((TopPick, String) -> Unit)?,
    onTopPickLongPress: ((TopPick) -> Unit)?,
    onMoodClick: ((TopPickMood, String) -> Unit)?,
    onMoodsShowAll: () -> Unit,
    moodSeed: Int,
    onItemClick: (ShelfItem, String) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    currentSong: Song?,
    isPlaying: Boolean,
    speedDialGrid: Boolean,
    /** Continue Listening first, Top Picks second; off for a chip's feed. */
    pinLeadRows: Boolean,
) {
    val speedDialKey = if (speedDialGrid) {
        shelves.firstOrNull { isSpeedDialSource(it.title) && it.items.isNotEmpty() }
            ?.let { HomeLayout.keyForShelf(it.title, RECENTS_TITLE) }
    } else {
        null
    }
    val natural = buildList {
        if (onTopPickClick != null) {
            add(HomeSectionPref(HomeLayout.TOP_PICKS, "Top Picks"))
        }
        shelves.forEachIndexed { index, shelf ->
            add(HomeSectionPref(HomeLayout.keyForShelf(shelf.title, RECENTS_TITLE), shelf.title))
            // Find Your Mood follows the lead shelf, as on Apple Music's Home.
            if (index == 0 && onMoodClick != null) {
                add(HomeSectionPref(HomeLayout.FIND_YOUR_MOOD, "Find Your Mood"))
            }
        }
        if (shelves.isEmpty() && onMoodClick != null) {
            add(HomeSectionPref(HomeLayout.FIND_YOUR_MOOD, "Find Your Mood"))
        }
    }.distinctBy { it.key }
    // The feed already avoids repeat titles, but a duplicate key must never
    // reach the lazy list: two items with one key would crash on scroll.
    val shelfByKey = shelves.distinctBy { HomeLayout.keyForShelf(it.title, RECENTS_TITLE) }
        .associateBy { HomeLayout.keyForShelf(it.title, RECENTS_TITLE) }
    // Continue Listening: the first history-flavoured shelf (Recents, Listen
    // again, Speed dial) is drawn as the pyramid carousel, whichever of the
    // list/grid treatments it would otherwise get. Later ones keep theirs.
    val continueKey = shelves.firstOrNull { isContinueListeningShelf(it.title) && it.items.isNotEmpty() }
        ?.let { HomeLayout.keyForShelf(it.title, RECENTS_TITLE) }
    val arranged = layout.arrange(natural).withSpeedDialLeading(speedDialKey, layout)
    val ordered = if (pinLeadRows) {
        arranged.withContinueAndTopPicksLeading(continueKey)
    } else {
        arranged
    }
    ordered.forEach { section ->
        when (section.key) {
            HomeLayout.TOP_PICKS -> when {
                !topPicks.isNullOrEmpty() -> item(key = "top-picks") {
                    TopPicksShelf(
                        picks = topPicks,
                        listenerName = listenerName,
                        onClick = onTopPickClick!!,
                        onLongPress = onTopPickLongPress,
                    )
                }
                topPicks == null && topPicksLoading -> topPicksSkeleton()
            }
            HomeLayout.FIND_YOUR_MOOD -> item(key = "find-your-mood") {
                FindYourMoodShelf(onMoodClick!!, onMoodsShowAll, moodSeed)
            }
            else -> shelfByKey[section.key]?.let { shelf ->
                item(key = section.key) {
                    val openItem: (ShelfItem) -> Unit = { item -> onItemClick(item, shelf.title) }
                    if (section.key == continueKey) {
                        PyramidCarouselShelf(
                            shelf = shelf,
                            title = stringResource(Res.string.continue_listening),
                            onItemClick = openItem,
                            onItemLongPress = onItemLongPress,
                            currentSong = currentSong,
                            isPlaying = isPlaying,
                            large = true,
                        )
                    } else if (section.key == speedDialKey) {
                        val title = stringResource(Res.string.speed_dial)
                        SpeedDialShelf(
                            shelf = shelf,
                            title = title,
                            onItemClick = { item -> onItemClick(item, title) },
                            onItemLongPress = onItemLongPress,
                            currentSong = currentSong,
                            isPlaying = isPlaying,
                        )
                    // Listen again and Quick picks are lists on the web player,
                    // as Recents is here: one pager for all three.
                    } else if (shelf.layout == ShelfLayout.LIST ||
                        shelf.title.equals(RECENTS_TITLE, ignoreCase = true)
                    ) {
                        RecentShelf(
                            shelf = shelf,
                            onItemClick = openItem,
                            onItemLongPress = onItemLongPress,
                            currentSong = currentSong,
                            isPlaying = isPlaying,
                        )
                    } else {
                        Shelf(
                            shelf = shelf,
                            onItemClick = openItem,
                            onItemLongPress = onItemLongPress,
                            currentSong = currentSong,
                            isPlaying = isPlaying,
                            largeHeader = true,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Continue Listening at the head of Home, Top Picks for You under it.
 *
 * The two rows the listener comes back to open the page, ahead of whatever
 * order the layout holds the rest in. A row the layout has hidden is not in
 * the list to begin with, so hiding one still hides it; a feed with no
 * history shelf simply opens with Top Picks.
 */
private fun List<HomeSectionPref>.withContinueAndTopPicksLeading(
    continueKey: String?,
): List<HomeSectionPref> {
    val leadKeys = listOfNotNull(continueKey, HomeLayout.TOP_PICKS)
    val lead = leadKeys.mapNotNull { key -> firstOrNull { it.key == key } }
    if (lead.isEmpty()) return this
    return lead + filter { it.key !in leadKeys }
}

/**
 * Speed dial at the head of the rows under Home's lead pair, unless the
 * listener has placed its shelf.
 *
 * Switched on, it is the row meant to be at hand, so it leads the rest. A
 * listener who has moved that shelf in the Home editor has said where they
 * want it, and that place stands.
 */
private fun List<HomeSectionPref>.withSpeedDialLeading(key: String?, layout: HomeLayout): List<HomeSectionPref> {
    if (key == null || layout.sections.any { it.key == key }) return this
    val at = indexOfFirst { it.key == key }
    if (at <= 0) return this
    return toMutableList().also { it.add(0, it.removeAt(at)) }
}

/** The same four-rows-per-page treatment used by an artist's Top songs. */
@Composable
private fun RecentShelf(
    shelf: HomeShelf,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    currentSong: Song?,
    isPlaying: Boolean,
) {
    Column(Modifier.padding(bottom = 26.dp)) {
        RecentSectionHeader(title = localizeShelfTitle(shelf.title), subtitle = localizeShelfSubtitle(shelf.subtitle))
        val isCurrentItem = shelf.items.playingItemMatcher(currentSong)
        if (shelf.title.contains("quick picks", ignoreCase = true)) {
            Column(
                Modifier.padding(horizontal = PAGE_GUTTER),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                shelf.items.take(8).chunked(2).forEach { rowItems ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        rowItems.forEach { item ->
                            Box(Modifier.weight(1f)) {
                                RecentTrackRow(
                                    item = item,
                                    onClick = { onItemClick(item) },
                                    onLongPress = onItemLongPress?.let { { it(item) } },
                                    isCurrent = isCurrentItem(item),
                                    isPlaying = isCurrentItem(item) && isPlaying,
                                )
                            }
                        }
                        if (rowItems.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
            return@Column
        }
        BoxWithConstraints {
            val columnWidth = trackColumnWidth(maxWidth)
            ShelfRow(
                contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                itemsIndexed(
                    shelf.items.chunked(RECENT_TRACKS_PER_COLUMN),
                    key = { index, column -> "${column.firstOrNull()?.let { it.videoId ?: it.browseId ?: it.title }}#$index" },
                ) { _, column ->
                    Column(Modifier.width(columnWidth)) {
                        column.forEach { item ->
                            RecentTrackRow(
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

@Composable
private fun RecentSectionHeader(title: String, subtitle: String) {
    Column(
        modifier = Modifier
            .padding(horizontal = PAGE_GUTTER, vertical = 10.dp)
            .fillMaxWidth(),
    ) {
        Text(
            text = title,
            style = largeSectionTitleStyle(),
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (SHOW_HOME_SECTION_SUBTITLES && subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun RecentTrackRow(
    item: ShelfItem,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)?,
    isCurrent: Boolean,
    isPlaying: Boolean,
) {
    CompactTrackRow(
        title = item.title,
        subtitle = item.subtitle,
        thumbnailUrl = item.thumbnailUrl,
        onClick = onClick,
        onLongPress = onLongPress,
        isCurrent = isCurrent,
        isPlaying = isPlaying,
        isVideo = item.isVideo,
    )
}

/**
 * One row of Recents' four-to-a-column pager. Public so the desktop artist page
 * can list its top songs the same way.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CompactTrackRow(
    title: String,
    subtitle: String,
    thumbnailUrl: String?,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)?,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    /** A music video: its thumbnail at 16:9 rather than squared off. */
    isVideo: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress)
            .contextClick(onLongPress)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.trackArtSize(48.dp, isVideo)) {
            AsyncImage(
                model = thumbnailUrl.artworkAt(ROW_ART_PX),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .clip(CompactRowArtShape)
                    .thumbnailBorder(CompactRowArtShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
            if (isCurrent && isPlaying) SearchPlayingBars(Modifier.align(Alignment.Center))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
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

/** Featured hero card at the head of Home, from the lead shelf's first item. */
@Composable
private fun HomeHero(item: ShelfItem, onClick: () -> Unit) {
    // Drawn near full width, so it takes the header rung: the row copy
    // it used to fetch was upscaled threefold here and read soft beside
    // every card below it. The row copy still stands in as the
    // placeholder while the header copy loads, when a shelf already
    // cached it, so the hero is never an empty box on a weak network.
    val heroContext = LocalPlatformContext.current
    val heroArt = remember(item.thumbnailUrl) {
        ImageRequest.Builder(heroContext)
            .data(item.thumbnailUrl.artworkAt(HEADER_ART_PX))
            .placeholderMemoryCacheKey(item.thumbnailUrl.artworkAt(ROW_ART_PX))
            .build()
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PAGE_GUTTER, vertical = 8.dp)
            .aspectRatio(4f / 3f)
            .clip(HeroShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick),
    ) {
        AsyncImage(
            model = heroArt,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.matchParentSize(),
        )
        Box(
            Modifier.matchParentSize().background(HeroScrimBrush),
        )
        Column(Modifier.align(Alignment.BottomStart).padding(20.dp)) {
            Text(
                "FEATURED",
                style = MaterialTheme.typography.labelMedium,
                color = Color.Black,
                modifier = Modifier
                    .clip(ChipShape)
                    .background(Color.White)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
            Spacer(Modifier.height(10.dp))
            Text(item.title, style = MaterialTheme.typography.headlineMedium, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (item.subtitle.isNotBlank()) {
                Text(item.subtitle, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.85f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/**
 * Listen now's large heading, with the wordmark stacked above it.
 *
 * Only the home tab carries it — the top bar no longer shows the logo, so this
 * is where the app's mark lives. Its height is taken from the heading's own
 * font size rather than a fixed dp, so the two keep their proportion under the
 * system font scale.
 */
@Composable
private fun HomeTitle(
    title: String,
    replayYear: ReplayYearBadge? = null,
    modifier: Modifier = Modifier,
) {
    val style = MaterialTheme.typography.displayLarge
    val logoHeight = with(LocalDensity.current) { (style.fontSize * LOGO_TO_FONT).toDp() }
    Column(modifier = modifier.padding(horizontal = PAGE_GUTTER, vertical = 8.dp)) {
        // The wordmark, and the year story's button right after it when there
        // is a year to tell. Sized off the wordmark so the two keep their
        // proportion under the system font scale.
        Row(
            modifier = Modifier.padding(bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                painter = painterResource(
                    if (MaterialTheme.colorScheme.background.luminance() < 0.5f) {
                        Res.drawable.ic_lily_white
                    } else {
                        Res.drawable.ic_lily_black
                    },
                ),
                contentDescription = null,
                modifier = Modifier
                    .height(logoHeight)
                    .aspectRatio(LOGO_ASPECT),
            )
            Spacer(Modifier.width(12.dp))
            Column {
                Text("LilyBloom Music", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
                Text(stringResource(Res.string.your_sound_in_bloom), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (replayYear != null) {
                Spacer(Modifier.width(14.dp))
                ReplayYearButton(replayYear, height = logoHeight * 0.68f)
            }
        }
        // "Listen now" is hidden for now; the wordmark above stays.
        // Text(
        //     text = title,
        //     style = style,
        //     color = MaterialTheme.colorScheme.onBackground,
        // )
    }
}

/** The wordmark's height against the heading's font size. */
private const val LOGO_TO_FONT = 0.9f

/** Transparent lily mark, 512 x 440. */
private const val LOGO_ASPECT = 512f / 440f

/** Home's section headings, big and bold as on Apple Music's Home. */
@Composable
private fun largeSectionTitleStyle(): TextStyle =
    MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 26.sp)

/**
 * Whether Home's section headings show the feed's subtitle line under them.
 * Off for now; flip it back to bring the subtitles back.
 */
private const val SHOW_HOME_SECTION_SUBTITLES = false

/**
 * Shared by the home feed, Explore and Library so headings line up across tabs.
 *
 * [onShowAll] is only ever set on Library, whose rows stop at five cards
 * rather than running the shelf's whole length — see [LibraryGridShelf].
 * Home and Explore never pass it, so their heading is unchanged.
 *
 * [large] is Home's bigger heading. There, [onShowAll] is a chevron right
 * after the title rather than a "Show all" link, and the whole title opens it,
 * as on Apple Music.
 */
/**
 * The heading's chevron: its stroke about the title's cap height. The glyph
 * sits ~11dp into its box, so it is pulled back to leave ~9dp of air after the
 * title, a touch more than Apple Music's.
 */
private val HEADER_CHEVRON_SIZE = 28.dp
private val HEADER_CHEVRON_PULL = (-2).dp

@Composable
internal fun SectionHeader(
    title: String,
    subtitle: String = "",
    onShowAll: (() -> Unit)? = null,
    large: Boolean = false,
) {
    val displayTitle = localizeShelfTitle(title)
    val displaySubtitle = localizeShelfSubtitle(subtitle)
    Row(
        modifier = Modifier
            .padding(horizontal = PAGE_GUTTER, vertical = 10.dp)
            .fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Neutral accent bar beside every section title: white on the dark
        // page, ink on the light one, never a colour of its own.
        Box(
            Modifier
                .size(width = 4.dp, height = 22.dp)
                .clip(ChipShape)
                .background(MaterialTheme.colorScheme.onBackground),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            val chevron = large && onShowAll != null
            Row(
                modifier = if (chevron) Modifier.clickable(onClick = onShowAll!!) else Modifier,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = displayTitle,
                    style = if (large) largeSectionTitleStyle() else MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (chevron) {
                    Icon(
                        imageVector = LilyBloomIcons.ChevronRight,
                        contentDescription = stringResource(Res.string.show_all),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .offset(x = HEADER_CHEVRON_PULL)
                            .size(HEADER_CHEVRON_SIZE),
                    )
                }
            }
            if (displaySubtitle.isNotBlank() && (SHOW_HOME_SECTION_SUBTITLES || !large)) {
                Text(
                    text = displaySubtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (onShowAll != null && !large) {
            Text(
                text = stringResource(Res.string.show_all),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clickable(onClick = onShowAll)
                    .padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
            )
        }
    }
}
@Composable
internal fun localizeShelfTitle(title: String): String {
    val trimmed = title.trim()
    return when {
        trimmed.equals("Recents", ignoreCase = true) ||
            trimmed.equals("Recently played", ignoreCase = true) ||
            trimmed.equals("Gần đây", ignoreCase = true) ||
            trimmed.equals("最近", ignoreCase = true) ->
            stringResource(Res.string.shelf_recents)
        trimmed.equals("Playlists", ignoreCase = true) ||
            trimmed.equals("Danh sách phát", ignoreCase = true) ||
            trimmed.equals("再生リスト", ignoreCase = true) ->
            stringResource(Res.string.playlists)
        trimmed.equals("Albums", ignoreCase = true) ||
            trimmed.equals("Album", ignoreCase = true) ||
            trimmed.equals("アルバム", ignoreCase = true) ->
            stringResource(Res.string.albums)
        trimmed.equals("Artists", ignoreCase = true) ||
            trimmed.equals("Nghệ sĩ", ignoreCase = true) ||
            trimmed.equals("アーティスト", ignoreCase = true) ->
            stringResource(Res.string.artists)
        trimmed.equals("Subscriptions", ignoreCase = true) ||
            trimmed.equals("Đã đăng ký", ignoreCase = true) ||
            trimmed.equals("登録チャンネル", ignoreCase = true) ->
            stringResource(Res.string.subscriptions)
        trimmed.equals("Trending community playlists", ignoreCase = true) ||
            trimmed.equals("Danh sách phát cộng đồng thịnh hành", ignoreCase = true) ||
            trimmed.equals("Danh sách phát thịnh hành trong cộng đồng người dùng", ignoreCase = true) ||
            trimmed.equals("急上昇のコミュニティ再生リスト", ignoreCase = true) ->
            stringResource(Res.string.shelf_trending_community_playlists)
        trimmed.equals("Featured playlists for you", ignoreCase = true) ||
            trimmed.equals("Danh sách phát đề xuất cho bạn", ignoreCase = true) ||
            trimmed.equals("Danh sách phát nổi bật dành cho bạn", ignoreCase = true) ||
            trimmed.equals("おすすめの再生リスト", ignoreCase = true) ->
            stringResource(Res.string.shelf_featured_playlists_for_you)
        trimmed.equals("Quick picks", ignoreCase = true) ||
            trimmed.equals("Lựa chọn nhanh", ignoreCase = true) ||
            trimmed.equals("Chọn nhanh đài phát", ignoreCase = true) ||
            trimmed.equals("クイック ミックス", ignoreCase = true) ->
            stringResource(Res.string.shelf_quick_picks)
        trimmed.equals("Listen again", ignoreCase = true) ||
            trimmed.equals("Nghe lại", ignoreCase = true) ||
            trimmed.equals("もう一度聴く", ignoreCase = true) ->
            stringResource(Res.string.shelf_listen_again)
        trimmed.equals("Mixed for you", ignoreCase = true) ||
            trimmed.equals("Dành riêng cho bạn", ignoreCase = true) ||
            trimmed.equals("ミックス", ignoreCase = true) ->
            stringResource(Res.string.shelf_mixed_for_you)
        trimmed.startsWith("Similar to", ignoreCase = true) -> {
            val rest = trimmed.substring(10).trim()
            stringResource(Res.string.shelf_similar_to, rest)
        }
        trimmed.startsWith("Tương tự như", ignoreCase = true) -> {
            val rest = trimmed.substring(12).trim()
            stringResource(Res.string.shelf_similar_to, rest)
        }
        trimmed.equals("Forgotten favorites", ignoreCase = true) ||
            trimmed.equals("Giai điệu quen thuộc", ignoreCase = true) ||
            trimmed.equals("よく聴いたお気に入りの曲", ignoreCase = true) ->
            stringResource(Res.string.shelf_forgotten_favorites)
        trimmed.equals("Recommended music videos", ignoreCase = true) ||
            trimmed.equals("Video âm nhạc đề xuất", ignoreCase = true) ||
            trimmed.equals("おすすめのミュージック ビデオ", ignoreCase = true) ->
            stringResource(Res.string.shelf_recommended_music_videos)
        trimmed.equals("From your library", ignoreCase = true) ||
            trimmed.equals("Từ thư viện của bạn", ignoreCase = true) ||
            trimmed.equals("ライブラリから", ignoreCase = true) ->
            stringResource(Res.string.shelf_from_your_library)
        trimmed.equals("Charts", ignoreCase = true) ||
            trimmed.equals("Bảng xếp hạng", ignoreCase = true) ||
            trimmed.equals("チャート", ignoreCase = true) ->
            stringResource(Res.string.shelf_charts)
        trimmed.equals("New releases", ignoreCase = true) ||
            trimmed.equals("Bản phát hành mới", ignoreCase = true) ||
            trimmed.equals("最新リリース", ignoreCase = true) ->
            stringResource(Res.string.shelf_new_releases)
        trimmed.equals("Top music videos", ignoreCase = true) ||
            trimmed.equals("Video âm nhạc hàng đầu", ignoreCase = true) ||
            trimmed.equals("人気のミュージック ビデオ", ignoreCase = true) ->
            stringResource(Res.string.shelf_top_music_videos)
        trimmed.equals("For you", ignoreCase = true) ||
            trimmed.equals("Dành cho bạn", ignoreCase = true) ||
            trimmed.equals("あなたへのおすすめ", ignoreCase = true) ->
            stringResource(Res.string.shelf_for_you)
        trimmed.equals("Hits today", ignoreCase = true) ||
            trimmed.equals("Today's Hits", ignoreCase = true) ||
            trimmed.equals("Bản hit hôm nay", ignoreCase = true) ||
            trimmed.equals("今日のヒット曲", ignoreCase = true) ->
            stringResource(Res.string.shelf_hits_today)
        trimmed.equals("Artists on the rise", ignoreCase = true) ||
            trimmed.equals("Nghệ sĩ đang lên", ignoreCase = true) ->
            stringResource(Res.string.shelf_artists_on_the_rise)
        trimmed.equals("Concerts", ignoreCase = true) ||
            trimmed.equals("Buổi hòa nhạc", ignoreCase = true) ||
            trimmed.equals("コンサート", ignoreCase = true) ->
            stringResource(Res.string.shelf_concerts)
        trimmed.startsWith("Shorts", ignoreCase = true) ||
            trimmed.equals("Shorts nổi bật", ignoreCase = true) ||
            trimmed.equals("ショート", ignoreCase = true) ->
            stringResource(Res.string.shelf_shorts)
        trimmed.equals("Trending", ignoreCase = true) ||
            trimmed.equals("Thịnh hành", ignoreCase = true) ||
            trimmed.equals("急上昇", ignoreCase = true) ->
            stringResource(Res.string.shelf_trending)
        else -> title
    }
}
@Composable
internal fun localizeShelfSubtitle(subtitle: String): String {
    val trimmed = subtitle.trim()
    return when {
        trimmed.equals("TOP TUNES RIGHT NOW", ignoreCase = true) ||
            trimmed.equals("Top tunes right now", ignoreCase = true) ||
            trimmed.equals("Giai điệu hàng đầu hiện nay", ignoreCase = true) ||
            trimmed.equals("注目の曲", ignoreCase = true) ->
            stringResource(Res.string.shelf_top_tunes_right_now)
        trimmed.equals("From the community", ignoreCase = true) ||
            trimmed.equals("Từ cộng đồng", ignoreCase = true) ||
            trimmed.equals("コミュニティより", ignoreCase = true) ->
            stringResource(Res.string.shelf_from_the_community)
        trimmed.equals("YouTube Charts", ignoreCase = true) ||
            trimmed.equals("Bảng xếp hạng YouTube", ignoreCase = true) ||
            trimmed.equals("YouTube チャート", ignoreCase = true) ->
            stringResource(Res.string.shelf_youtube_charts)
        else -> subtitle
    }
}

@Composable
internal fun localizeCardSubtitle(subtitle: String): String {
    if (subtitle.isBlank()) return subtitle
    val delimiter = " • "
    val parts = subtitle.split(delimiter)
    val songLabel = stringResource(Res.string.shelf_song_item)
    val singleLabel = stringResource(Res.string.shelf_single)
    val chartLabel = stringResource(Res.string.shelf_chart)
    val playlistLabel = stringResource(Res.string.playlist)
    val localizedParts = parts.map { part ->
        val trimmed = part.trim()
        val lower = trimmed.lowercase(Locale.ROOT)
        when {
            trimmed.equals("Song", ignoreCase = true) || trimmed.equals("Titre", ignoreCase = true) ||
                trimmed.equals("Bài hát", ignoreCase = true) || trimmed.equals("曲", ignoreCase = true) -> songLabel
            trimmed.equals("Single", ignoreCase = true) || trimmed.equals("Đĩa đơn", ignoreCase = true) ||
                trimmed.equals("シングル", ignoreCase = true) -> singleLabel
            trimmed.equals("Chart", ignoreCase = true) || trimmed.equals("Bảng xếp hạng", ignoreCase = true) ||
                trimmed.equals("チャート", ignoreCase = true) -> chartLabel
            trimmed.equals("Playlist", ignoreCase = true) || trimmed.equals("Danh sách phát", ignoreCase = true) ||
                trimmed.equals("再生リスト", ignoreCase = true) -> playlistLabel
            lower.endsWith(" views") || lower.endsWith(" view") || lower.endsWith(" lượt xem") ||
                lower.endsWith(" 回視聴") || lower.endsWith("回視聴") -> {
                val count = trimmed.substringBeforeLast(' ', "").trim()
                if (count.any { it.isDigit() }) stringResource(Res.string.card_views_format, count) else part
            }
            lower.endsWith(" plays") || lower.endsWith(" play") || lower.endsWith(" lượt phát") ||
                lower.endsWith(" 回再生") || lower.endsWith("回再生") -> {
                val count = trimmed.substringBeforeLast(' ', "").trim()
                if (count.any { it.isDigit() }) stringResource(Res.string.card_plays_format, count) else part
            }
            lower.endsWith(" songs") || lower.endsWith(" song") || lower.endsWith(" bài hát") ||
                lower.endsWith(" 曲") || lower.endsWith("曲") -> {
                val count = trimmed.substringBeforeLast(' ', "").trim()
                if (count.any { it.isDigit() }) stringResource(Res.string.card_songs_format, count) else part
            }
            else -> part
        }
    }
    return localizedParts.joinToString(delimiter)
}

/**
 * [leadingCard] rides at the head of the row, ahead of the content — the
 * Library tab's "New playlist" tile, which belongs among the playlists rather
 * than in a bar somewhere above them. [onItemLongPress] opens the album /
 * playlist menu, and is null only where a card points at something with no
 * track list behind it to act on.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Shelf(
    shelf: HomeShelf,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)? = null,
    leadingCard: (@Composable () -> Unit)? = null,
    currentSong: Song? = null,
    isPlaying: Boolean = false,
    /** Home's bigger heading; Explore and Mixes keep the smaller one. */
    largeHeader: Boolean = false,
) {
    Column(Modifier.padding(bottom = 26.dp)) {
        SectionHeader(shelf.title, shelf.subtitle, large = largeHeader)
        val isCurrentItem = shelf.items.playingItemMatcher(currentSong)
        // Editorial treatments by shelf kind, wherever the shelf surfaces
        // (Home's explore supplements, an Explore category page): Charts as
        // a numbered list, New Releases as the small pyramid. A leading
        // card (Library's New playlist tile) keeps the plain row.
        if (leadingCard == null && shelf.layout != ShelfLayout.VIDEO && isChartsShelf(shelf.title)) {
            ChartsList(
                items = shelf.items,
                onItemClick = onItemClick,
                onItemLongPress = onItemLongPress,
                isCurrentItem = isCurrentItem,
                isPlaying = isPlaying,
            )
            return@Column
        }
        if (leadingCard == null && shelf.layout != ShelfLayout.VIDEO && isNewReleasesShelf(shelf.title)) {
            PyramidCarousel(
                items = shelf.items,
                onItemClick = onItemClick,
                onItemLongPress = onItemLongPress,
                isCurrentItem = isCurrentItem,
                isPlaying = isPlaying,
                cardFraction = PYRAMID_SMALL_CARD_FRACTION,
                maxCardWidth = PYRAMID_SMALL_MAX_CARD,
                artPx = PYRAMID_SMALL_ART_PX,
                dropPerStep = PYRAMID_SMALL_DROP,
            )
            return@Column
        }
        ShelfRow(
            contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            leadingCard?.let { card -> item(key = "leading") { card() } }
            // Identity plus position: the same release can sit twice in
            // one shelf, and a key must still be unique, but a refreshed
            // shelf no longer recycles a card's state onto a stranger.
            itemsIndexed(
                shelf.items,
                key = { index, item -> "${item.videoId ?: item.browseId ?: item.title}#$index" },
            ) { _, item ->
                if (shelf.layout == ShelfLayout.VIDEO) {
                    VideoShelfCard(
                        item = item,
                        onClick = { onItemClick(item) },
                        onLongPress = onItemLongPress?.let { { it(item) } },
                        isCurrent = isCurrentItem(item),
                        isPlaying = isCurrentItem(item) && isPlaying,
                    )
                } else {
                    ShelfCard(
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

/**
 * A music video, as the web player lays one out: the thumbnail at its own
 * 16:9 rather than cropped into a square, the title and credit under it. About
 * as tall as the square cards, so a video shelf sits in the feed's rhythm.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoShelfCard(
    item: ShelfItem,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    modifier: Modifier = Modifier.width(VIDEO_CARD_WIDTH),
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    titleColor: Color = MaterialTheme.colorScheme.onBackground,
    subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    placeholderColor: Color = MaterialTheme.colorScheme.surfaceVariant,
) {
    Column(
        modifier = modifier
            .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress)
            .contextClick(onLongPress),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(VIDEO_ASPECT)
                .clip(ShelfCardShape)
                .thumbnailBorder(ShelfCardShape)
                .background(placeholderColor),
        ) {
            AsyncImage(
                // Through the artwork ladder: a video still's listed copy
                // is the 480px hqdefault, drawn here near full width, and
                // upscaling it is what made these cards read soft beside
                // the sharp song covers. Card size asks for the large
                // rendition, with the usual fallback where none exists.
                model = item.thumbnailUrl.artworkAt(CARD_ART_PX),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (isCurrent && isPlaying) SearchPlayingBars(Modifier.align(Alignment.Center))
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.titleMedium,
            color = titleColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = localizeCardSubtitle(item.subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = subtitleColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A music video's frame, or a square one when the listener asked for that — see [VideoThumbnails]. */
val VIDEO_ASPECT: Float get() = if (VideoThumbnails.square) 1f else 16f / 9f

/** Wide enough that a 16:9 card stands about as tall as a square [SHELF_CARD_WIDTH] one. */
val VIDEO_CARD_WIDTH: Dp get() = if (VideoThumbnails.square) SHELF_CARD_WIDTH else 248.dp

/**
 * A card that isn't a thing yet — the dashed "New playlist" tile at the head
 * of the Library's playlist row, sized to sit in line with the covers beside
 * it rather than as a button bolted above them.
 */
@Composable
internal fun NewShelfCard(
    icon: ImageVector,
    label: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.width(SHELF_CARD_WIDTH),
    /** A full-colour mark drawn in place of [icon], for a card that stands for a brand. */
    logo: DrawableResource? = null,
) {
    Column(
        modifier = modifier.clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(ShelfCardShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (logo != null) {
                // The mark is a disc with the bars cut out, so tinting it
                // leaves the bars clear: white on dark, black on light.
                Icon(
                    painter = painterResource(logo),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.size(44.dp),
                )
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(34.dp),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * A device-folder card: mesh gradient in the folder's colours with its glyph
 * on top. One composable for local music, WebDAV and SMB rather than three
 * copies of the same box.
 */
@Composable
private fun ServiceCard(colors: List<Color>, trackKey: String, icon: ImageVector) {
    val palette = remember { MeshPalette(colors) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(ShelfCardShape),
        contentAlignment = Alignment.Center,
    ) {
        MeshGradientBackground(
            palette = palette,
            trackKey = trackKey,
            continuous = true,
            blurRadius = 24.dp,
        )
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(40.dp),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ShelfCard(
    item: ShelfItem,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    modifier: Modifier = Modifier.width(SHELF_CARD_WIDTH),
    /** Set on a Library playlist card that's in [AppSettings.pinnedPlaylists][com.lilybloom.music.data.settings.AppSettings.pinnedPlaylists]. */
    isPinned: Boolean = false,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
) {
    Column(
        modifier = modifier
            .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress)
            .contextClick(onLongPress),
    ) {
        when (item.browseId) {
            "local:downloads" -> {
                val palette = remember { MeshPalette(listOf(Color(0xFF1E3C72), Color(0xFF2A5298))) }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(ShelfCardShape),
                    contentAlignment = Alignment.Center,
                ) {
                    MeshGradientBackground(
                        palette = palette,
                        trackKey = "local:downloads",
                        continuous = true,
                        blurRadius = 24.dp,
                    )
                    Icon(
                        imageVector = LilyBloomIcons.Download,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(40.dp),
                    )
                }
            }
            "local:all" -> ServiceCard(
                colors = listOf(Color(0xFF134E5E), Color(0xFF71B280)),
                trackKey = "local:all",
                icon = Icons.Rounded.LibraryMusic,
            )
            "local:cache" -> ServiceCard(
                colors = listOf(Color(0xFF42275A), Color(0xFF734B6D)),
                trackKey = "local:cache",
                icon = Icons.Rounded.Cached,
            )
            "local:webdav" -> ServiceCard(
                colors = listOf(Color(0xFF3A1C71), Color(0xFFD76D77)),
                trackKey = "local:webdav",
                icon = Icons.Rounded.Folder,
            )
            "local:smb" -> ServiceCard(
                colors = listOf(Color(0xFF0F2027), Color(0xFF2C5364)),
                trackKey = "local:smb",
                icon = Icons.Rounded.Storage,
            )
            else -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(ShelfCardShape)
                        .thumbnailBorder(ShelfCardShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    AsyncImage(
                        model = item.thumbnailUrl.artworkAt(CARD_ART_PX),
                        contentDescription = null,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (isCurrent && isPlaying) SearchPlayingBars(Modifier.align(Alignment.Center))
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isPinned) {
                Icon(
                    imageVector = LilyBloomIcons.Pin,
                    contentDescription = stringResource(Res.string.pinned),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(4.dp))
            }
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
        val displaySubtitle = localizeCardSubtitle(item.subtitle)
        Text(
            text = displaySubtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * The shelves Continue Listening is drawn from: the history shelf and
 * YouTube's own replays of it, by the titles they arrive under.
 */
internal fun isContinueListeningShelf(title: String): Boolean =
    title.trim().lowercase(Locale.ROOT) in setOf(
        "recents", "recently played", "listen again", "speed dial",
    )

/** A Charts shelf, by the titles YouTube gives it in the explore supplements. */
internal fun isChartsShelf(title: String): Boolean {
    val t = title.trim().lowercase(Locale.ROOT)
    return t == "charts" || t == "top songs" || t.endsWith(" charts")
}

/** A New Releases shelf, under any of its supplement headings. */
internal fun isNewReleasesShelf(title: String): Boolean =
    title.trim().lowercase(Locale.ROOT) in setOf(
        "new releases", "new albums & singles", "albums & singles",
        "new albums and singles", "albums and singles",
    )

/** Continue Listening's centre card against the page width, and its cap. */
private const val PYRAMID_CARD_FRACTION = 0.48f
private val PYRAMID_MAX_CARD = 232.dp

/** New Releases runs the same pyramid a size down. */
private const val PYRAMID_SMALL_CARD_FRACTION = 0.40f
private val PYRAMID_SMALL_MAX_CARD = 188.dp

/**
 * How far apart neighbouring card centres sit, against the centre card's
 * width. At 0.49 the immediate neighbours (drawn at 0.80 scale) sit half
 * behind the centre card, and the next pair (0.62) peeks out behind them:
 * five cards, layered like a gacha reveal.
 */
private const val PYRAMID_STEP_FRACTION = 0.49f

/** How far each step out from the centre drops, so the row reads as a pyramid. */
private val PYRAMID_DROP = 12.dp
private val PYRAMID_SMALL_DROP = 9.dp

/**
 * Artwork for pyramid cards. The centre card is near half the screen wide, so
 * it asks for a larger rendition than a shelf card; every card asks for the
 * same size so a card sliding into the centre reuses its cache entry instead
 * of refetching at a new size.
 */
private const val PYRAMID_ART_PX = 800
private const val PYRAMID_SMALL_ART_PX = 640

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
        )
    }
}

/**
 * The five-card pyramid: the centre card largest and in front, its immediate
 * neighbours half behind it, the next pair smaller and further back, each
 * step dropped a little lower. Swiping moves the centre with the scroll, the
 * transforms interpolating continuously off the pager offset.
 *
 * The pager lays pages a full card apart and each card is translated back
 * toward the centre by a share of its offset, which is what overlaps them;
 * scale, drop and dimming are read inside [graphicsLayer] so a scroll frame
 * redraws layers without recomposing the cards. No blur anywhere: depth is
 * scale, dimming and z-order only, which a weak phone draws for free.
 *
 * With five or more items the pager loops (a long virtual page count, started
 * in the middle) so the pyramid is full at both ends and swiping either way
 * never runs out; fewer items start centred and stop at their ends.
 */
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
                // Signed distance from the centre, in pages: positive right.
                // Read in the layer blocks below, not in composition.
                fun offset(): Float =
                    page - (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        // Flips only when the centre page does, which is the
                        // moment the front card should change.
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
                        // Cards behind the centre dim rather than blur.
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
            // Position in the shelf, neutral and quiet under the pyramid.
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

/**
 * Charts as a numbered editorial list: rank, cover, title and credit, a
 * hairline between rows. Every item the shelf carries is listed, in order,
 * with the same tap and long-press the cards had.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChartsList(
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
