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

/**
 * YouTube Music's "Mixed for you" cards, laid out the way Apple Music lays out
 * its stations rather than as the web player's one undivided grid.
 *
 * The page is a single flat list of mixes, and it sorts itself into three kinds
 * by name (see [groupMixes]): the handful of named mixes everyone gets, the
 * My Mixes made from this listener's taste, and the mood mixes. Each kind gets
 * the shape that suits how many there are and how personal they are — tiles,
 * a feature carousel, and a shelf per mood.
 */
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
    // The genre chip in force: null for All. A mood that a refresh took away
    // falls back to All rather than leaving the page empty.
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
                        // Explore's exact spacing, so the heading stays put when
                        // switching between the tabs that carry one.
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
            // Every mix here is made from an account's listening; signed out
            // there is nothing to show but the way in.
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
                        // A row of glass station cards per mood, its Supermix
                        // first — narrowed to the one mood when a genre chip
                        // is in force.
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

/**
 * The moods as neutral genre chips: All first, then one per mood. The chip
 * in force is solid white with black text; the rest are plain glass.
 */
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

/**
 * The named mixes as square tiles, three across (six on a wide screen), the
 * way Apple Music opens with its stations.
 */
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
            // Only the top six stations are vinyl; everything below
            // them is a plain square-artwork glass card, the original
            // BitChord shape.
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
                    // Keeps a short last row's tiles the same size as the rest.
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/**
 * One named mix, as a station card: a vinyl of its artwork on a neutral
 * card, its name and credit along the foot. No blurred wash and no colour
 * veil — flat neutrals only, so the grid costs nothing to draw.
 *
 * Only the top six stations stand at full size. Below them the tile steps
 * down in proportion — smaller square artwork, tighter padding, a step
 * smaller type — so the vinyl six keep the page's lead and the rest reads
 * as the supporting shelf it is. The station name stays SemiBold and a
 * full line, so it reads at the smaller size.
 */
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

/**
 * Station cards at a fixed width, so a tablet shows more of them rather than
 * the same few blown up. These rows sit under the six vinyl stations, so
 * the cards stand a step smaller than they once did, in proportion.
 */
@Composable
private fun FeatureCarousel(
    title: String,
    items: List<ShelfItem>,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
) {
    Column(Modifier.padding(bottom = 24.dp)) {
        NeutralSectionHeader(title)
        ShelfRow(
            contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(items, key = { it.browseId ?: it.title }) { item ->
                FeatureCard(
                    item = item,
                    onClick = { onItemClick(item) },
                    onLongPress = onItemLongPress?.let { { it(item) } },
                    modifier = Modifier.width(FEATURE_CARD_WIDTH),
                )
            }
        }
    }
}

/**
 * One mix as a station card: square artwork on a glass card, name and
 * credit under it, the original BitChord card shape at the smaller size
 * the rows below the vinyl six now stand at. The name keeps a SemiBold
 * full line so the station still reads at a glance.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FeatureCard(
    item: ShelfItem,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(FEATURE_CORNER)
    Column(
        modifier = modifier
            .clip(shape)
            .background(glassCardBrush(), shape)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), shape)
            .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress)
            .contextClick(onLongPress)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Below the top six stations the cards go back to the original
        // square artwork on a glass card; no vinyl down here.
        AsyncImage(
            model = item.thumbnailUrl.artworkAt(CARD_ART_PX),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = localizeCardSubtitle(item.subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            // Two lines held even when the credit is short, so every card
            // in the row stands the same height.
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * The liquid-glass card fill below the vinyl stations: a translucent
 * neutral with a bright top edge settling to a deeper foot, over the
 * drifting background. A brush, not a backdrop capture, so a shelf of
 * these costs nothing extra to draw.
 */
@Composable
private fun glassCardBrush(): Brush {
    val scheme = MaterialTheme.colorScheme
    // Held against the two colours it is cut from: a fresh brush per
    // tile recomposition is a fresh shader per tile.
    return remember(scheme.onBackground, scheme.surfaceVariant) {
        Brush.verticalGradient(
            listOf(
                scheme.onBackground.copy(alpha = 0.10f),
                scheme.surfaceVariant.copy(alpha = 0.42f),
                scheme.surfaceVariant.copy(alpha = 0.30f),
            ),
        )
    }
}

/**
 * One mood's mixes: its Supermix first, then the numbered ones in order.
 *
 * @property key the mood's English name, lower-case — stable across languages.
 * @property name the heading, in the language the mixes are shown in.
 */
internal data class MoodMixes(val key: String, val name: String, val items: List<ShelfItem>)

/** The mixes sorted into the page's three kinds; see [groupMixes]. */
internal class MixSections(
    val stations: List<ShelfItem>,
    val yours: List<ShelfItem>,
    val moods: List<MoodMixes>,
) {
    val isEmpty: Boolean get() = stations.isEmpty() && yours.isEmpty() && moods.isEmpty()
}

/**
 * Sorts the "Mixed for you" cards by name, since the page itself lists them in
 * one undivided run.
 *
 * Sorted by each card's English title, which says what kind of mix it is in
 * every language the app is shown in; the cards keep their own titles to show.
 *
 * - The named mixes ([SIGNATURE_MIXES]) become the tiles, in a fixed order.
 * - A mood's mixes — "Feel Good Supermix", "Feel Good Mix 1", "Feel Good Mix
 *   2" — are gathered under the name in front of them, in the order the page
 *   first names each mood; the heading is worked out from the shown titles
 *   (see [moodHeading]).
 * - Everything else is the listener's own: the My Mixes, which YouTube titles
 *   by what they sound like ("Modern Punjabi Beats") rather than by number.
 */
internal fun groupMixes(mixes: List<KeyedMix>): MixSections {
    val unique = mixes.distinctBy { it.item.browseId ?: it.item.title }
    val stations = mutableListOf<Pair<Int, ShelfItem>>()
    val yours = mutableListOf<ShelfItem>()
    // Keyed by the lower-cased English name; the value keeps the English
    // name as the page first spelled it. A Supermix sorts ahead of the
    // numbered mixes, as number zero.
    val moods = LinkedHashMap<String, Pair<String, MutableList<Pair<Int, ShelfItem>>>>()
    fun addMood(name: String, order: Int, item: ShelfItem) {
        moods.getOrPut(name.lowercase()) { name to mutableListOf() }.second += order to item
    }
    unique.forEach { mix ->
        val key = mix.englishTitle.trim()
        val rank = SIGNATURE_MIXES.indexOf(key.lowercase())
        val supermix = MOOD_SUPERMIX.matchEntire(key)
        val numbered = NUMBERED_MIX.matchEntire(key)
        when {
            rank >= 0 -> stations += rank to mix.item
            supermix != null -> addMood(supermix.groupValues[1], 0, mix.item)
            numbered != null && !numbered.groupValues[1].equals("My", ignoreCase = true) ->
                addMood(numbered.groupValues[1], numbered.groupValues[2].toInt(), mix.item)
            else -> yours += mix.item
        }
    }
    val englishByItem = unique.associate { it.item to it.englishTitle.trim() }
    return MixSections(
        stations = stations.sortedBy { it.first }.map { it.second },
        yours = yours,
        moods = moods.map { (key, entry) ->
            val (englishName, members) = entry
            val sorted = members.sortedBy { it.first }
            MoodMixes(
                key = key,
                name = moodHeading(englishName, sorted, englishByItem),
                items = sorted.map { it.second },
            )
        },
    )
}

/**
 * A mood row's heading, in the language its mixes are shown in.
 *
 * Shown in English, it is the mood's own name ("Feel Good"). In any other
 * language there is no word list to look the mood up in, so it is read off
 * the mixes themselves: what their shown titles have in common up to the
 * number — "Chill-Mix 1" and "Chill-Mix 2" give "Chill-Mix", "Mix Détente 1"
 * and "Mix Détente 2" give "Mix Détente". Wherever the language puts the
 * mood's name, the numbered mixes all carry it and differ only in the number.
 * With one numbered mix, its title loses the number; with none, the
 * Supermix's title is the heading as it stands.
 */
private fun moodHeading(
    englishName: String,
    members: List<Pair<Int, ShelfItem>>,
    englishByItem: Map<ShelfItem, String>,
): String {
    val shownInEnglish = members.all { (_, item) -> item.title.trim() == englishByItem[item] }
    if (shownInEnglish) return englishName
    val numbered = members.filter { it.first > 0 }.map { it.second.title.trim() }
    val heading = when {
        numbered.size >= 2 -> numbered.reduce { acc, title -> acc.commonPrefixWith(title) }
        numbered.size == 1 -> numbered.single()
        else -> members.firstOrNull()?.second?.title?.trim().orEmpty()
    }.trimEnd { !it.isLetter() }
    // Too little left to name anything — titles that differ before the
    // number does. The first mix's own title still says which mood it is.
    return heading.takeIf { it.length >= 2 }
        ?: members.firstOrNull()?.second?.title?.trim()
        ?: englishName
}

/** The named mixes' English titles, lower-case, in the order the tiles show them. */
private val SIGNATURE_MIXES = listOf(
    "my supermix", "discover mix", "new release mix", "replay mix", "archive mix", "liked music",
)

/** "Feel Good Supermix" → "Feel Good". "My Supermix" is a tile, matched before this. */
private val MOOD_SUPERMIX = Regex("""^(.+?)\s+supermix$""", RegexOption.IGNORE_CASE)

/** "Feel Good Mix 2" → "Feel Good", 2. */
private val NUMBERED_MIX = Regex("""^(.+?)\s+mix\s*(\d+)$""", RegexOption.IGNORE_CASE)

private val TILE_SPACING = 14.dp
private val TILE_CORNER = 24.dp
private val WIDE_GRID_WIDTH = 600.dp

/** Below the vinyl six: the tile's artwork and corner, a step down. */
private val COMPACT_TILE_ART = 76.dp
private val COMPACT_TILE_CORNER = 20.dp

/**
 * One fixed width on every screen, for the rows under the vinyl six: about
 * three quarters of the width these cards once stood at, artwork and type
 * shrunk in proportion with it.
 */
private val FEATURE_CARD_WIDTH = 176.dp
private val FEATURE_CORNER = 20.dp
