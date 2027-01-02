package com.lilybloom.music.ui.player

import com.lilybloom.music.ui.components.iosPressScale
import androidx.compose.foundation.interaction.MutableInteractionSource
import com.lilybloom.music.sharedui.resources.*

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd

import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.first
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lilybloom.music.ui.icons.LilyBloomIcons
import com.lilybloom.music.data.model.PlaybackSourceType
import com.lilybloom.music.data.model.Song

@Composable
internal fun QueueHeading(
    title: String,
    reduceAnimation: Boolean,
    modifier: Modifier = Modifier,
    clearAtEnd: Boolean = false,
    trailing: @Composable (Boolean) -> Unit,
) {
    QueueHeadingLayout(modifier.fillMaxWidth(), reduceAnimation, actions = { animate ->
        QueueHeadingActions(clearAtEnd = clearAtEnd, animate = animate) { trailing(animate) }
    }) { width ->
        QueueHeadingText(title, width, MaterialTheme.typography.titleMedium, Color.White.copy(alpha = 0.75f), reduceAnimation)
    }
}

/** Only borrow a current-track display name when its recorded origin is the same. */
internal fun contextSourceName(first: Song?, current: Song?): String? {
    if (first == null || first.playbackSourceType == PlaybackSourceType.QUEUE) return null
    fun displayName(song: Song): String? =
        song.playbackSource?.takeIf { it.isNotBlank() && it != song.playbackSourceId }
    val sourceId = first.playbackSourceId?.takeIf { it.isNotBlank() }
    return displayName(first) ?: current?.takeIf {
        sourceId != null && it.playbackSourceId == sourceId &&
            it.playbackSourceType == first.playbackSourceType
    }?.let(::displayName)
}

/** Keep the last visible copy during exit instead of animating through a fallback. */
@Composable
internal fun <T> retainVisibleHeading(value: T, visible: Boolean): T {
    var last by remember { mutableStateOf(value) }
    SideEffect { if (visible) last = value }
    return if (visible) value else last
}

@Composable
internal fun QueueSelectionHeading(
    standalone: Boolean,
    selection: QueueSelectionState?,
    state: QueueSelectionState,
    tracks: List<QueueTrack>,
    locked: Boolean,
    reduceAnimation: Boolean,
) {
    val visible = standalone || state.active
    AnimatedVisibility(
        visible = visible,
        enter = if (reduceAnimation) EnterTransition.None else queueHeadingEnter,
        exit = if (reduceAnimation) ExitTransition.None else queueHeadingExit,
        label = "queue selection heading",
    ) {
        QueueHeadingLayout(Modifier.fillMaxWidth().padding(bottom = 4.dp), reduceAnimation, actions = { animate ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                QueueHeadingAction(state.active, animate) { interactive ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { state.selectAll(tracks) }, enabled = interactive && !state.busy && tracks.isNotEmpty()) {
                            Text(stringResource(Res.string.queue_select_all), color = Color.White)
                        }
                        IconButton(onClick = state::clear, enabled = interactive) {
                            Icon(Icons.Rounded.Close, stringResource(Res.string.queue_close_selection), tint = Color.White)
                        }
                    }
                }
                QueueHeadingAction(standalone && !state.active && selection != null, animate) { interactive ->
                    QueueSelectButton(locked, state::start, interactive)
                }
            }
        }) { width ->
            val title = if (state.active) stringResource(Res.string.queue_selected_count, state.selected(tracks).size)
            else stringResource(Res.string.queue)
            QueueHeadingText(retainVisibleHeading(title, visible), width, MaterialTheme.typography.titleLarge, Color.White, reduceAnimation)
        }
    }
}

/** The large heading belongs only to the first upcoming group, never to history. */
@Composable
internal fun QueueSourceHeading(
    source: String,
    primary: Boolean,
    reduceAnimation: Boolean,
    clearAtEnd: Boolean = false,
    subtitleMaxLines: Int = 2,
    trailing: @Composable (Boolean) -> Unit,
) {
    QueueHeadingLayout(
        modifier = Modifier.fillMaxWidth().padding(
            top = if (primary) QUEUE_PRIMARY_HEADING_TOP_PADDING else 12.dp,
            bottom = 6.dp,
        ),
        reduceAnimation = reduceAnimation,
        textEndGap = 8.dp,
        anchorTextToTop = primary,
        actions = { animate -> QueueHeadingActions(clearAtEnd = clearAtEnd, animate = animate) { trailing(animate) } },
    ) { width ->
        Column {
            if (primary) {
                QueueHeadingText(
                    text = stringResource(Res.string.queue_continue_playing),
                    width = width,
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    reduceAnimation = reduceAnimation,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
            }
            QueueHeadingText(
                text = source,
                width = width,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.62f),
                reduceAnimation = reduceAnimation,
                maxLines = subtitleMaxLines,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun QueueSectionHeadingActions(
    select: Boolean,
    clear: Boolean,
    add: Boolean,
    reserveAddSpace: Boolean,
    locked: Boolean,
    enabled: Boolean,
    animate: Boolean,
    onSelect: () -> Unit,
    onClear: () -> Unit,
    onAdd: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        QueueHeadingAction(select, animate) { interactive ->
            QueueSelectButton(locked, onSelect, interactive && enabled)
        }
        QueueHeadingAction(clear, animate, if (reserveAddSpace) Modifier.weight(1f, fill = false) else Modifier) { interactive ->
            val modifier = if (reserveAddSpace) Modifier.widthIn(max = 88.dp) else Modifier
            QueueClearButton(MaterialTheme.typography.labelLarge, locked, onClear, modifier, interactive && enabled)
        }
        QueueHeadingAction(add, animate) { interactive ->
            Box(if (reserveAddSpace) Modifier.padding(start = 4.dp) else Modifier) {
                QueueAddAllButton(locked, interactive && enabled, onAdd)
            }
        }
    }
}

@Composable
private fun QueueSelectButton(locked: Boolean, onSelect: () -> Unit, interactive: Boolean = true) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier.widthIn(max = 88.dp).heightIn(min = 48.dp)
            .iosPressScale(interactionSource, 0.94f)
            .clip(RoundedCornerShape(percent = 50))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = !locked && interactive,
                role = Role.Button,
                onClick = onSelect,
            )
            .padding(horizontal = 8.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(Res.string.queue_select),
            style = MaterialTheme.typography.labelLarge,
            color = Color.White.copy(alpha = if (locked) 0.25f else 0.75f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Align the visible action edge without changing its touch target or a pair's spacing. */
@Composable
private fun QueueHeadingActions(
    clearAtEnd: Boolean = false,
    animate: Boolean = false,
    content: @Composable () -> Unit,
) {
    val handleOffset = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 4.dp else (-4).dp
    val handleEndInset = 4.dp - handleOffset + 20.dp * (4f / 24f)
    val actionEndInset = if (clearAtEnd) {
        8.dp
    } else {
        val minimumSize = LocalMinimumInteractiveComponentSize.current
        val buttonSize = if (minimumSize.value > 40f) minimumSize else 40.dp
        (buttonSize - 20.dp) / 2 + 20.dp * (3f / 24f)
    }
    val targetOffset = actionEndInset - handleEndInset
    val offset = if (animate) animateDpAsState(targetOffset, queueHeadingTween(), label = "queue action edge").value
    else targetOffset
    Box(Modifier.offset(x = offset)) { content() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun QueueAddAllButton(locked: Boolean, interactive: Boolean, onClick: () -> Unit) {
    val label = stringResource(Res.string.queue_add_all_to_playlist)
    TooltipBox(
        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = {
            PlainTooltip(containerColor = Color(0xFF282828), contentColor = Color.White) {
                Text(label, color = Color.White)
            }
        },
        state = rememberTooltipState(),
        focusable = false,
        enableUserInput = !locked && interactive,
    ) {
        IconButton(onClick = onClick, enabled = !locked && interactive) {
            Icon(
                Icons.AutoMirrored.Rounded.PlaylistAdd,
                contentDescription = label,
                tint = Color.White.copy(alpha = if (locked) 0.25f else 0.75f),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun QueueClearButton(style: TextStyle, locked: Boolean, onClear: () -> Unit, modifier: Modifier, interactive: Boolean) {
    val interactionSource = remember { MutableInteractionSource() }
    Text(
        text = stringResource(Res.string.clear),
        style = style,
        color = Color.White.copy(alpha = if (locked) 0.25f else 0.75f),
        modifier = modifier
            .iosPressScale(interactionSource, 0.94f)
            .clip(RoundedCornerShape(percent = 50))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = !locked && interactive,
                onClick = onClear,
            )
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

@Composable
internal fun StandaloneAutoplayHeading(
    hasTracks: Boolean,
    reduceAnimation: Boolean,
    trailing: @Composable (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            LilyBloomIcons.Infinity,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.75f),
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        QueueHeadingLayout(Modifier.weight(1f), reduceAnimation, actions = { animate ->
            QueueHeadingActions { trailing(animate) }
        }) { width ->
            Column {
                QueueHeadingText(stringResource(Res.string.autoplay), width, MaterialTheme.typography.titleMedium,
                    Color.White, reduceAnimation)
                QueueHeadingText(
                    text = stringResource(
                        if (hasTracks) Res.string.autoplay_queue_description else Res.string.autoplay_empty_description,
                    ),
                    width = width,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.55f),
                    reduceAnimation = reduceAnimation,
                )
            }
        }
    }
}
