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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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

@Composable
internal fun TopPicksShelf(
    picks: List<TopPick>,
    /** The account's name, for "Kushagra's Station". */
    listenerName: String?,
    /** The card, and the title it was showing — the station's name for the queue. */
    onClick: (TopPick, String) -> Unit,
    onLongPress: ((TopPick) -> Unit)?,
) {
    val rowState = rememberLazyListState()
    val hasClip = remember(picks) { mutableStateMapOf<Int, Boolean>() }
    var owner by remember(picks) { mutableIntStateOf(-1) }
    LaunchedEffect(rowState, hasClip) {
        snapshotFlow { rowState.isScrollInProgress to clipOwner(rowState.layoutInfo, hasClip) }
            .collect { (scrolling, next) -> if (!scrolling) owner = next }
    }
    var shineEpoch by remember { mutableIntStateOf(0) }
    LaunchedEffect(rowState) {
        snapshotFlow { rowState.isScrollInProgress }
            .collect { scrolling -> if (!scrolling) shineEpoch++ }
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
                    itemsIndexed(picks, key = { index, pick -> "$index:${pick.kind}:${pick.title}" }) { index, pick ->
                        CompositionLocalProvider(
                            LocalClipSlot provides ClipSlot(
                                mayPlay = index == owner,
                                onClipFound = { found -> hasClip[index] = found },
                            ),
                        ) {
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
