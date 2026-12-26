package com.lilybloom.music.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lilybloom.music.data.model.TopPick
import com.lilybloom.music.data.model.TopPickKind
import com.lilybloom.music.sharedui.resources.*
import com.lilybloom.music.ui.components.PAGE_GUTTER
import com.lilybloom.music.ui.components.ShelfRow
import com.lilybloom.music.ui.components.SectionHeaderSkeleton
import com.lilybloom.music.ui.components.ShimmerBox
import org.jetbrains.compose.resources.stringResource

/** Width over height: Apple's cards are a 3:4 portrait. */
internal const val TOP_PICK_RATIO = 0.75f

/** Share of the row a card takes, so the next one shows past it. */
private const val TOP_PICK_FRACTION = 0.60f

/** Held back on a tablet, so a card doesn't blow up into a poster. */
private val TOP_PICK_MAX_WIDTH = 280.dp

internal val TopPickShape = RoundedCornerShape(12.dp)

private fun topPickWidth(available: Dp): Dp = minOf(available * TOP_PICK_FRACTION, TOP_PICK_MAX_WIDTH)

/**
 * What the row is showing, card by card: a refresh that swaps any
 * card's identity is a new showing, while the same picks in a new
 * list instance are not.
 */
internal fun topPicksContentKey(picks: List<TopPick>): String =
    picks.joinToString(separator = "|") { pick ->
        "${pick.kind}:${pick.title}:${pick.browseId}:${pick.artistBrowseId}:${pick.mood}"
    }

@Composable
internal fun TopPicksShelf(
    picks: List<TopPick>,
    /** The account's name, for "Kushagra's Station". */
    listenerName: String?,
    /** The card, and the title it was showing: the station's name for the queue. */
    onClick: (TopPick, String) -> Unit,
    onLongPress: ((TopPick) -> Unit)?,
) {
    val rowState = rememberLazyListState()
    val hasClip = remember(picks) { mutableStateMapOf<Int, Boolean>() }
    // Held as state objects and handed to the cards un-read, so the owner
    // changing or the row coming to rest recomposes no card: each card's
    // clip and shine ask for themselves. The epoch is saveable, so leaving
    // the shelf down the feed and coming back is not a new rest.
    val owner = remember(picks) { mutableIntStateOf(-1) }
    LaunchedEffect(rowState, hasClip) {
        snapshotFlow { rowState.isScrollInProgress to clipOwner(rowState.layoutInfo, hasClip) }
            .collect { (scrolling, next) -> if (!scrolling) owner.intValue = next }
    }
    val shineEpoch = rememberSaveable { mutableIntStateOf(0) }
    // Refreshed picks are a new showing: without a new epoch, a card
    // whose index/kind/title survived the refresh kept its spent
    // epoch and never swept. Keyed on content, so a recomposition or
    // a return down the feed with the same picks does not re-sweep.
    val picksKey = remember(picks) { topPicksContentKey(picks) }
    var shownPicksKey by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(picksKey) {
        if (shownPicksKey != null && shownPicksKey != picksKey) shineEpoch.intValue++
        shownPicksKey = picksKey
    }
    LaunchedEffect(rowState) {
        var wasScrolling = false
        snapshotFlow { rowState.isScrollInProgress }
            .collect { scrolling ->
                if (wasScrolling && !scrolling) shineEpoch.intValue++
                wasScrolling = scrolling
            }
    }
    Column(Modifier.padding(bottom = 26.dp)) {
        SectionHeader(stringResource(Res.string.top_picks_for_you), large = true)
        BoxWithConstraints {
            val cardWidth = topPickWidth(maxWidth)
            PausedWhileScrolling(rowState) {
                ShelfRow(
                    contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    state = rowState,
                ) {
                    itemsIndexed(
                        picks,
                        key = { index, pick -> "$index:${pick.kind}:${pick.title}" },
                        contentType = { _, pick -> pick.kind },
                    ) { index, pick ->
                        val slot = remember(index, hasClip, owner) {
                            ClipSlot(
                                mayPlay = { index == owner.intValue },
                                onClipFound = { found -> hasClip[index] = found },
                            )
                        }
                        CompositionLocalProvider(LocalClipSlot provides slot) {
                            TopPickCard(
                                pick = pick,
                                listenerName = listenerName,
                                onClick = onClick,
                                onLongPress = onLongPress?.takeIf { pick.kind == TopPickKind.LATEST_RELEASE },
                                index = index,
                                rowState = rowState,
                                shineEpoch = shineEpoch,
                                modifier = Modifier.width(cardWidth),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Stands in for the row while it is being built, at the same size. */
fun LazyListScope.topPicksSkeleton() {
    item(key = "skeleton:top-picks") {
        Column(Modifier.padding(bottom = 26.dp)) {
            SectionHeaderSkeleton()
            BoxWithConstraints {
                val cardWidth = topPickWidth(maxWidth)
                LazyRow(
                    contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    userScrollEnabled = false,
                ) {
                    items(2) {
                        ShimmerBox(
                            modifier = Modifier.width(cardWidth).aspectRatio(TOP_PICK_RATIO),
                            shape = TopPickShape,
                        )
                    }
                }
            }
        }
    }
}
