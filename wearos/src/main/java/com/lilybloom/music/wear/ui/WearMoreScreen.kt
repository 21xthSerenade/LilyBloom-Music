package com.lilybloom.music.wear.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import com.lilybloom.music.wear.R
import com.lilybloom.music.wear.data.NowPlaying
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.wear.data.PhoneLink

/** Shuffle, repeat and love, with the state each is in on the phone. */
@Composable
fun MoreScreen(np: NowPlaying?, link: PhoneLink, onOpenOutput: () -> Unit) {
    val state = rememberScalingLazyListState(initialCenterItemIndex = 1)
    val onWatch by link.watchSpeaker.collectAsStateWithLifecycle()
    ScreenScaffold(scrollState = state) { padding ->
        ScalingLazyColumn(
            state = state,
            contentPadding = padding,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.background(Color.Black),
        ) {
            item(key = "header") { Header(stringResource(R.string.more)) }
            item(key = "output") {
                ToggleCell(
                    icon = if (onWatch) R.drawable.ic_watch else R.drawable.ic_phone,
                    label = stringResource(R.string.output),
                    value = stringResource(if (onWatch) R.string.this_watch else R.string.on_phone_output),
                    active = false,
                    onClick = onOpenOutput,
                )
            }
            if (np == null) {
                item(key = "none") { Hint(stringResource(R.string.nothing_playing)) }
                return@ScalingLazyColumn
            }
            item(key = "shuffle") {
                ToggleCell(
                    icon = R.drawable.ic_shuffle,
                    label = stringResource(R.string.shuffle),
                    value = stringResource(if (np.shuffle) R.string.on else R.string.off),
                    active = np.shuffle,
                    onClick = link::toggleShuffle,
                )
            }
            item(key = "repeat") {
                ToggleCell(
                    icon = R.drawable.ic_repeat,
                    label = stringResource(R.string.repeat),
                    value = stringResource(
                        when (np.repeatMode) {
                            PhoneLink.REPEAT_ALL -> R.string.repeat_all
                            PhoneLink.REPEAT_ONE -> R.string.repeat_one
                            else -> R.string.repeat_off
                        },
                    ),
                    active = np.repeatMode != PhoneLink.REPEAT_OFF,
                    badge = if (np.repeatMode == PhoneLink.REPEAT_ONE) "1" else null,
                    onClick = link::cycleRepeat,
                )
            }
            if (np.canLike) item(key = "love") {
                ToggleCell(
                    icon = if (np.liked) R.drawable.ic_heart_filled else R.drawable.ic_heart,
                    label = stringResource(if (np.liked) R.string.loved else R.string.love),
                    value = null,
                    active = np.liked,
                    activeTint = AccentRed,
                    onClick = link::toggleLike,
                )
            }
        }
    }
}

@Composable
private fun ToggleCell(
    @DrawableRes icon: Int,
    label: String,
    value: String?,
    active: Boolean,
    onClick: () -> Unit,
    activeTint: Color? = null,
    badge: String? = null,
) {
    Cell(onClick = onClick) {
        val disc = when {
            !active -> Color.White.copy(alpha = 0.12f)
            activeTint != null -> activeTint.copy(alpha = 0.20f)
            else -> Color.White
        }
        val glyph = when {
            !active -> Color.White
            activeTint != null -> activeTint
            else -> Color.Black
        }
        Box(
            Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(disc),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(icon), contentDescription = null, tint = glyph, modifier = Modifier.size(18.dp))
            if (badge != null) {
                Text(
                    text = badge,
                    style = WearType.caption.copy(fontSize = WearType.caption.fontSize * 0.8f),
                    color = glyph,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = label,
            style = WearType.row,
            color = Color.White,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        if (value != null) {
            Text(text = value, style = WearType.rowSub, color = Secondary, maxLines = 1)
        }
    }
}
