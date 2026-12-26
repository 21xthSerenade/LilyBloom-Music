package com.lilybloom.music.wear.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import com.lilybloom.music.wear.R
import com.lilybloom.music.wear.data.Queue
import com.lilybloom.music.wear.data.QueueRow

/** Up Next. */
@Composable
fun QueueScreen(
    queue: Queue?,
    playingId: String?,
    onRequest: () -> Unit,
    onPlay: (Int) -> Unit,
) {
    LaunchedEffect(playingId) { onRequest() }
    val state = rememberScalingLazyListState(initialCenterItemIndex = 1)
    val live = queue?.takeIf { playingId == null || it.mediaId == playingId } ?: queue

    ScreenScaffold(scrollState = state) { padding ->
        ScalingLazyColumn(
            state = state,
            contentPadding = padding,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.background(Color.Black),
        ) {
            item(key = "header") { Header(stringResource(R.string.up_next)) }
            when {
                live == null -> item(key = "loading") { Hint(stringResource(R.string.loading)) }
                live.rows.isEmpty() -> item(key = "empty") { Hint(stringResource(R.string.queue_empty)) }
                else -> items(live.rows, key = { it.index }) { row ->
                    QueueCell(
                        row = row,
                        isCurrent = row.index == live.currentIndex,
                        isPast = row.index < live.currentIndex,
                        onClick = { onPlay(row.index) },
                    )
                }
            }
        }
    }
}

@Composable
private fun QueueCell(row: QueueRow, isCurrent: Boolean, isPast: Boolean, onClick: () -> Unit) {
    Cell(onClick = onClick, dimmed = isPast) {
        Box(
            Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(Color.White.copy(alpha = 0.10f)),
        ) {
            row.art?.let {
                Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(34.dp))
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            if (isCurrent) {
                Text(
                    text = stringResource(R.string.playing_now).uppercase(),
                    style = WearType.caption,
                    color = AccentRed,
                    maxLines = 1,
                )
            }
            Text(
                text = row.title,
                style = WearType.row,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = row.artist,
                style = WearType.rowSub,
                color = Secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
