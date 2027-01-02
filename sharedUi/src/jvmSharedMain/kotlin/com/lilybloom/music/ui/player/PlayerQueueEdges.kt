package com.lilybloom.music.ui.player

import com.lilybloom.music.sharedui.resources.*

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState


import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Velocity

/** Swallows whatever scroll the queue list itself didn't use. */
internal fun keepScrollInList(listState: LazyListState) = object : NestedScrollConnection {
    override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource,
    ): Offset = available

    override suspend fun onPreFling(available: Velocity): Velocity =
        if (available.y > 0f && !listState.canScrollBackward) available else Velocity.Zero

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity = available
}

/** How a queue row moves when the running order changes under it. */
internal val QUEUE_ROW_MOTION = queueHeadingTween<IntOffset>()

/** Keep a receding deck from pulling the current scroll back towards the start. */
@Composable
internal fun queueDeckScrollInset(listState: LazyListState, visibleInset: Dp): Dp {
    val liveInset by rememberUpdatedState(visibleInset)
    var retainedInset by remember(listState) { mutableStateOf(visibleInset) }
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress to liveInset }.collectLatest { (scrolling, inset) ->
            if (inset >= retainedInset) {
                retainedInset = inset
            } else if (!scrolling) {
                animate(
                    initialValue = retainedInset.value,
                    targetValue = inset.value,
                    animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                ) { value, _ -> retainedInset = value.dp }
            }
        }
    }
    return maxOf(visibleInset, retainedInset)
}

internal val PLAYER_LIST_EDGE_FADE = 28.dp
internal val QUEUE_PRIMARY_HEADING_TOP_PADDING = 2.dp

/** Softens the list where it meets the header and the scrubber. */
internal fun Modifier.fadingEdges(
    bottomInset: Dp = 0.dp,
    topFadePx: DrawScope.() -> Float = { PLAYER_LIST_EDGE_FADE.toPx() },
): Modifier = this
    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithContent {
        val bottom = (size.height - bottomInset.toPx()).coerceAtLeast(0f)
        clipRect(bottom = bottom) {
            this@drawWithContent.drawContent()
            val fade = PLAYER_LIST_EDGE_FADE.toPx()
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.Transparent, Color.Black),
                    startY = 0f,
                    endY = topFadePx(),
                ),
                blendMode = BlendMode.DstIn,
            )
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.Black, Color.Transparent),
                    startY = bottom - fade,
                    endY = bottom,
                ),
                blendMode = BlendMode.DstIn,
            )
        }
    }
