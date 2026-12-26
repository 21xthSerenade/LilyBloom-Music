package com.lilybloom.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lilybloom.music.R
import com.lilybloom.music.ui.components.iosMenuPanel
import com.lilybloom.music.data.listentogether.ListenTogether

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun RoomQueueList(state: ListenTogether.State, locked: Boolean) {
    if (!locked && (state.you?.isHost == true || state.you?.isCoHost == true)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { ListenTogether.queueClear() }) {
                Text(
                    stringResource(R.string.listen_together_clear_queue),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
    val playingVideoId = state.playback.track?.videoId
    val currentIndex = state.queue.items.indices
        .filter { state.queue.items[it].videoId == playingVideoId }
        .minByOrNull { kotlin.math.abs(it - state.queue.index) }
        ?: state.queue.index
    var dragOrder by remember(state.queue.items.map { it.videoId }, state.queue.seq) {
        mutableStateOf(state.queue.items.indices.toList())
    }
    var draggingIndex by remember { mutableStateOf<Int?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    val rowHeightPx = with(LocalDensity.current) { 64.dp.toPx() }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
    ) {
        itemsIndexed(
            dragOrder,
            key = { _, originalIndex ->
                "${state.queue.items[originalIndex].videoId}:$originalIndex"
            },
        ) { position, index ->
            val track = state.queue.items[index]
            var menuOpen by remember(track.videoId, index) { mutableStateOf(false) }
            val isDragging = draggingIndex == index
            Box(
                Modifier
                    .animateItem()
                    .offset { IntOffset(0, if (isDragging) dragOffsetY.roundToInt() else 0) }
                    .zIndex(if (isDragging) 1f else 0f)
                    .graphicsLayer {
                        if (isDragging) {
                            scaleX = 1.02f
                            scaleY = 1.02f
                            shadowElevation = 12f
                            shape = RoundedCornerShape(16.dp)
                            clip = true
                        }
                    }
                    .then(
                        if (isDragging) {
                            Modifier.clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surface)
                        } else {
                            Modifier
                        },
                    )
                    .then(
                        if (locked) Modifier else Modifier.pointerInput(track.videoId, index) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    draggingIndex = index
                                    dragOffsetY = 0f
                                },
                                onDragEnd = {
                                    val target = dragOrder.indexOf(index)
                                    draggingIndex = null
                                    dragOffsetY = 0f
                                    if (target >= 0 && target != index) {
                                        ListenTogether.queueMove(index, target, track.videoId)
                                    }
                                },
                                onDragCancel = {
                                    draggingIndex = null
                                    dragOffsetY = 0f
                                    dragOrder = state.queue.items.indices.toList()
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    dragOffsetY += dragAmount.y
                                    val currentPosition = dragOrder.indexOf(index)
                                    if (currentPosition >= 0) {
                                        val steps = (dragOffsetY / rowHeightPx).roundToInt()
                                        val target = (currentPosition + steps)
                                            .coerceIn(0, dragOrder.lastIndex)
                                        if (target != currentPosition) {
                                            dragOrder = dragOrder.toMutableList().apply {
                                                removeAt(currentPosition)
                                                add(target, index)
                                            }
                                            dragOffsetY -= (target - currentPosition) * rowHeightPx
                                        }
                                    }
                                },
                            )
                        },
                    ),
            ) {
            QueueTrackRow(
                title = track.title,
                artist = track.artist,
                thumbnailUrl = track.thumbnailUrl,
                current = index == currentIndex,
                subtitle = track.addedBy?.let {
                    stringResource(R.string.listen_together_added_by, it)
                },
                onClick = if (locked) null else {
                    { ListenTogether.setTrack(track, 0L, true) }
                },
                trailing = if (locked) null else {
                    {
                        Box {
                            IconButton(onClick = { menuOpen = true }) {
                                Icon(
                                    Icons.Rounded.MoreVert,
                                    contentDescription = stringResource(R.string.more),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }, modifier = Modifier.iosMenuPanel(), containerColor = Color.Transparent, tonalElevation = 0.dp, shadowElevation = 0.dp) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.listen_together_play_now)) },
                                    onClick = {
                                        menuOpen = false
                                        ListenTogether.setTrack(track, 0L, true)
                                    },
                                )
                                if (index > 0) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.listen_together_move_up)) },
                                        onClick = {
                                            menuOpen = false
                                            ListenTogether.queueMove(index, if (index <= state.queue.index) state.queue.index + 1 else index - 1, track.videoId)
                                        },
                                    )
                                }
                                if (index < state.queue.items.lastIndex) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.listen_together_move_down)) },
                                        onClick = {
                                            menuOpen = false
                                            ListenTogether.queueMove(index, index + 1, track.videoId)
                                        },
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.listen_together_remove_from_queue)) },
                                    onClick = {
                                        menuOpen = false
                                        ListenTogether.queueRemove(track.videoId, index)
                                    },
                                )
                            }
                        }
                    }
                },
            )
            }
        }
    }
}
