package com.lilybloom.music.ui.screens

import com.lilybloom.music.ui.components.trackArtSize
import com.lilybloom.music.ui.components.contextClick
import com.lilybloom.music.sharedui.resources.*
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import com.lilybloom.music.ui.components.longPressMenuClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import com.lilybloom.music.ui.components.ShelfRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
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
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.ui.components.PAGE_GUTTER
import com.lilybloom.music.ui.components.RowMoreButton
import com.lilybloom.music.ui.components.SearchPlayingBars
import com.lilybloom.music.ui.components.thumbnailBorder
import com.lilybloom.music.ui.components.trackColumnWidth

/** Home's rows in the listener's order, under its two lead rows. */
internal fun androidx.compose.foundation.lazy.LazyListScope.homeRows(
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
            if (index == 0 && onMoodClick != null) {
                add(HomeSectionPref(HomeLayout.FIND_YOUR_MOOD, "Find Your Mood"))
            }
        }
        if (shelves.isEmpty() && onMoodClick != null) {
            add(HomeSectionPref(HomeLayout.FIND_YOUR_MOOD, "Find Your Mood"))
        }
    }.distinctBy { it.key }
    val shelfByKey = shelves.distinctBy { HomeLayout.keyForShelf(it.title, RECENTS_TITLE) }
        .associateBy { HomeLayout.keyForShelf(it.title, RECENTS_TITLE) }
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

/** Continue Listening at the head of Home, Top Picks for You under it. */
private fun List<HomeSectionPref>.withContinueAndTopPicksLeading(
    continueKey: String?,
): List<HomeSectionPref> {
    val leadKeys = listOfNotNull(continueKey, HomeLayout.TOP_PICKS)
    val lead = leadKeys.mapNotNull { key -> firstOrNull { it.key == key } }
    if (lead.isEmpty()) return this
    return lead + filter { it.key !in leadKeys }
}

/** Speed dial at the head of the rows under Home's lead pair. */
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

/** One row of Recents' four-to-a-column pager. */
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
