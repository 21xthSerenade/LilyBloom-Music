package com.lilybloom.music.ui.player

import com.lilybloom.music.sharedui.resources.*

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.lilybloom.music.data.model.Song

/** One section's rows. */
internal fun LazyListScope.queueSection(
    rows: QueueSectionRows,
    section: QueueSection,
    drag: QueueDrag,
    locked: Boolean,
    onJumpTo: (Int) -> Unit,
    onSongMenu: (Int, Song) -> Unit,
    swipesEnabled: Boolean,
    reduceAnimation: Boolean,
    animateRowPlacement: Boolean,
    canCommitSwipe: (QueueTrack, QueueSwipeAction) -> Boolean,
    commitSwipe: suspend (QueueTrack, QueueSwipeAction) -> Boolean,
    selection: QueueSelectionState,
    ready: Boolean,
) {
    items(rows.rendered, key = { it.key }) { track ->
        val presence = if (rows.changing) Modifier.queueSectionPresence(rows.presence) else Modifier
        if (rows.retiring) {
            InlineQueueRow(
                song = track.song,
                onClick = {},
                locked = locked,
                draggable = !locked && !selection.active,
                selectionChecked = if (selection.active) selection.isSelected(track) else null,
                interactive = false,
                modifier = presence.clearAndSetSemantics {},
            )
            return@items
        }
        val held = drag.held?.key == track.key
        if (held) {
            DisposableEffect(Unit) { onDispose { drag.end(track.key) } }
        }
        SwipeableQueueRow(
            track = track,
            onClick = { onJumpTo(track.timelineIndex) },
            onLongPress = { onSongMenu(track.timelineIndex, track.song) },
            locked = locked,
            selection = selection,
            ready = ready,
            draggable = !locked,
            onDragStart = { drag.start(track.key, section) },
            onDrag = drag::drag,
            onDragEnd = { drag.end(track.key) },
            swipesEnabled = swipesEnabled && !held,
            reduceAnimation = reduceAnimation,
            canCommitSwipe = canCommitSwipe,
            commitSwipe = commitSwipe,
            modifier = when {
                held -> Modifier.alpha(0f)
                rows.changing -> presence
                else -> queueMotion(reduceAnimation, animateRowPlacement)
            },
        )
    }
}

internal data class QueueSectionRows(
    val rendered: List<QueueTrack>,
    val presence: State<Float>,
    val changing: Boolean,
    val retiring: Boolean,
)

@Composable
internal fun rememberQueueSectionRows(
    rows: List<QueueTrack>,
    reduceAnimation: Boolean,
    animateExit: Boolean = false,
): QueueSectionRows {
    if (reduceAnimation) return QueueSectionRows(rows, remember { mutableStateOf(1f) }, false, false)
    val live = rows.isNotEmpty()
    val presence = animateFloatAsState(if (live) 1f else 0f, queueHeadingRowsTween(entering = live), label = "queue section rows")
    val hasHeight by remember(presence) { derivedStateOf { presence.value > 0f } }
    val fullyVisible by remember(presence) { derivedStateOf { presence.value >= 1f } }
    val lastRows = remember { arrayOf(emptyList<QueueTrack>()) }
    val retiring = !live && animateExit && hasHeight
    SideEffect { if (!retiring) lastRows[0] = rows }
    return QueueSectionRows(if (retiring) lastRows[0] else rows, presence, !live || !fullyVisible, retiring)
}

/** The wrapper owns swipe motion; the original row and its handle detector stay intact. */
@Composable
internal fun SwipeableQueueRow(
    track: QueueTrack,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    locked: Boolean,
    swipesEnabled: Boolean,
    reduceAnimation: Boolean,
    canCommitSwipe: (QueueTrack, QueueSwipeAction) -> Boolean,
    commitSwipe: suspend (QueueTrack, QueueSwipeAction) -> Boolean,
    modifier: Modifier = Modifier,
    selection: QueueSelectionState? = null,
    ready: Boolean = true,
    draggable: Boolean = false,
    onDragStart: () -> Unit = {},
    onDrag: (Float) -> Unit = {},
    onDragEnd: () -> Unit = {},
) {
    if (selection?.active == true) {
        InlineQueueRow(
            song = track.song,
            onClick = { selection.toggle(track) },
            locked = locked || selection.busy,
            interactive = ready,
            selectionChecked = selection.isSelected(track),
            modifier = modifier,
        )
        return
    }
    QueueSwipeRow(
        track = track,
        enabled = swipesEnabled,
        reduceAnimation = reduceAnimation,
        canCommit = canCommitSwipe,
        onCommit = commitSwipe,
        modifier = modifier,
    ) { interactive ->
        val currentInteractive by rememberUpdatedState(interactive && ready)
        val currentDragStart by rememberUpdatedState(onDragStart)
        val currentDrag by rememberUpdatedState(onDrag)
        val currentDragEnd by rememberUpdatedState(onDragEnd)
        var handleDragging by remember(track.key) { mutableStateOf(false) }
        InlineQueueRow(
            song = track.song,
            onClick = { if (interactive) onClick() },
            onLongPress = { if (interactive) onLongPress() },
            locked = locked,
            interactive = ready,
            controlsVisible = interactive,
            draggable = draggable,
            onDragStart = {
                handleDragging = currentInteractive
                if (handleDragging) currentDragStart()
            },
            onDrag = { if (handleDragging) currentDrag(it) },
            onDragEnd = {
                if (handleDragging) currentDragEnd()
                handleDragging = false
            },
        )
    }
}
