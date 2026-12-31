package com.lilybloom.music.ui.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lilybloom.music.sharedui.resources.*
import org.jetbrains.compose.resources.stringResource

internal enum class VersionPillOptionState { Unselected, Selected, Pending }

/**
 * The pending target wins over the settled selection so a switch in
 * flight never reads as already landed, whichever row is shown. The
 * opposite option stays an ordinary tappable choice: that tap is the
 * one-tap reversal, and repeating the pending direction is left to
 * the version machine to block.
 */
internal fun versionPillOptionState(
    optionIsVideo: Boolean,
    selectedIsVideo: Boolean,
    pending: Boolean,
    pendingIsVideo: Boolean?,
): VersionPillOptionState = when {
    pending && pendingIsVideo == optionIsVideo -> VersionPillOptionState.Pending
    selectedIsVideo == optionIsVideo -> VersionPillOptionState.Selected
    else -> VersionPillOptionState.Unselected
}

/** The pill rests hidden in Audio and Video; pending keeps it up for reversal. */
internal fun versionPillVisible(
    videoMode: Boolean,
    controlsShown: Boolean,
    pending: Boolean,
): Boolean = controlsShown || pending

/** Artwork tap toggles the pill; pending or an open panel holds it up. */
internal fun versionPillTapShown(
    controlsShown: Boolean,
    pending: Boolean,
    panelOpen: Boolean,
): Boolean = if (pending || panelOpen) true else !controlsShown

/** Auto-hide runs for a settled picture with no panel up, in either mode. */
internal fun versionPillAutoHides(
    videoMode: Boolean,
    controlsShown: Boolean,
    pending: Boolean,
    panelOpen: Boolean,
): Boolean = controlsShown && !pending && !panelOpen

/**
 * The one Audio/Video pill every full-player surface draws. The caller
 * owns the surface material and labels; pressed and pending feedback
 * are identical everywhere. Neither option is ever disabled here, so
 * reversing a pending switch is always one tap on the other side.
 */
@Composable
fun VersionPill(
    audioLabel: String,
    videoLabel: String,
    selectedIsVideo: Boolean,
    pending: Boolean,
    pendingIsVideo: Boolean?,
    onSelectVersion: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    ink: Color = MaterialTheme.colorScheme.onSurface,
    labelStyle: TextStyle = MaterialTheme.typography.labelLarge,
) {
    Row(
        modifier = modifier.padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VersionPillOption(
            label = audioLabel,
            state = versionPillOptionState(false, selectedIsVideo, pending, pendingIsVideo),
            ink = ink,
            labelStyle = labelStyle,
        ) { onSelectVersion(false) }
        Text(
            "|",
            color = ink.copy(alpha = 0.6f),
            style = MaterialTheme.typography.labelMedium,
        )
        VersionPillOption(
            label = videoLabel,
            state = versionPillOptionState(true, selectedIsVideo, pending, pendingIsVideo),
            ink = ink,
            labelStyle = labelStyle,
        ) { onSelectVersion(true) }
    }
}

@Composable
private fun VersionPillOption(
    label: String,
    state: VersionPillOptionState,
    ink: Color,
    labelStyle: TextStyle,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = tween(durationMillis = 90),
        label = "versionPillPress",
    )
    val shape = RoundedCornerShape(percent = 50)
    Box(
        modifier = Modifier
            .height(48.dp)
            .clip(shape)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                selected = state != VersionPillOptionState.Unselected
            }
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = ink),
                onClick = onClick,
            )
            .padding(horizontal = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(shape)
                .background(
                    when {
                        pressed -> ink.copy(alpha = 0.45f)
                        state == VersionPillOptionState.Pending -> ink.copy(alpha = 0.38f)
                        state == VersionPillOptionState.Selected -> ink.copy(alpha = 0.22f)
                        else -> Color.Transparent
                    },
                    shape,
                )
                .then(
                    if (state == VersionPillOptionState.Pending) {
                        Modifier.border(1.dp, ink.copy(alpha = 0.9f), shape)
                    } else {
                        Modifier
                    },
                )
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (state == VersionPillOptionState.Pending) {
                CircularProgressIndicator(
                    color = ink,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(12.dp),
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                label,
                color = ink.copy(
                    alpha = if (pressed || state != VersionPillOptionState.Unselected) {
                        1f
                    } else {
                        0.65f
                    },
                ),
                style = labelStyle,
                fontWeight = if (state == VersionPillOptionState.Unselected) {
                    FontWeight.Normal
                } else {
                    FontWeight.Bold
                },
            )
        }
    }
}

/** Direct Audio and Video choice on the portrait and Classic artwork. */
@Composable
internal fun PortraitVersionPill(
    videoMode: Boolean,
    pending: Boolean,
    pendingIsVideo: Boolean?,
    onSelectVersion: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    VersionPill(
        audioLabel = stringResource(Res.string.version_audio),
        videoLabel = stringResource(Res.string.version_video),
        selectedIsVideo = videoMode,
        pending = pending,
        pendingIsVideo = pendingIsVideo,
        onSelectVersion = onSelectVersion,
        modifier = modifier.playerGlassSurface(),
        ink = MaterialTheme.colorScheme.onSurface,
    )
}
