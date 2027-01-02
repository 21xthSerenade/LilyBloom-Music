package com.lilybloom.music.ui.player

import com.lilybloom.music.sharedui.resources.*
import androidx.compose.ui.semantics.Role

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import org.jetbrains.compose.resources.vectorResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.ui.haptics.rememberHaptics
import com.lilybloom.music.data.settings.TransportIconStyle
import com.lilybloom.music.ui.icons.LilyBloomIcons
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** The plain transport row's height, kept from the dock it replaced. */
private val DOCK_HEIGHT = 72.dp

/** The play/pause touch target, the row's largest. */
private val DOCK_PLAY_DISC_SIZE = 68.dp

/** Previous/next in the transport row, between the mode glyphs and play/pause. */
private val DOCK_SKIP_GLYPH_SIZE = 36.dp
private val DOCK_SKIP_TOUCH_SIZE = 54.dp

/** Shuffle and repeat in the transport row, drawn smaller than the skips. */
private val DOCK_MODE_GLYPH_SIZE = 25.dp

/** Press circles in the transport row, held to its height so they never spill out. */
private val DOCK_PRESS_CIRCLE_DIAMETER = 60.dp

/** The top-right pill's surface: the app's base liquid-glass material. */
@Composable
internal fun Modifier.playerGlassSurface(
    fallbackColor: Color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
): Modifier =
    with(PlayerPlatform.host) {
        liquidGlassSurface(
            shape = RoundedCornerShape(percent = 50),
            fallbackColor = fallbackColor,
            glassAlpha = 0.40f,
        )
    }

/** The portrait player's transport over the progress bar: shuffle, previous, play/pause. */
@Composable
internal fun TransportDock(
    isPlaying: Boolean,
    /** While the stream resolves and buffers, the play glyph would be a lie. */
    isLoading: Boolean,
    /** Lit whenever back has something to do — a track to step to. */
    previousEnabled: Boolean,
    nextEnabled: Boolean,
    shuffleEnabled: Boolean,
    repeatMode: Int,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    animationsActive: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val ink = Color.White
    val transportIconStyle by PlayerSettings.transportIconStyle.collectAsStateWithLifecycle()
    val showShuffleRepeat by PlayerSettings.showShuffleRepeatButtons.collectAsStateWithLifecycle()
    val glyphScale = when (transportIconStyle) {
        TransportIconStyle.DEFAULT -> 1f
        TransportIconStyle.COMPACT -> 0.82f
        TransportIconStyle.LARGE -> 1.18f
    }
    val reduceAnimation by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    val previousMotion = rememberPlayerSkipMotion(active = animationsActive, reduceMotion = reduceAnimation)
    val nextMotion = rememberPlayerSkipMotion(active = animationsActive, reduceMotion = reduceAnimation)
    val playVector = vectorResource(Res.drawable.ic_player_play)
    val pauseVector = vectorResource(Res.drawable.ic_player_pause)
    val playPauseMotion = rememberExpandedPlayPauseMotion(
        isPlaying = isPlaying,
        active = animationsActive && !isLoading && playVector.root.size > 0 && pauseVector.root.size > 0,
        reduceMotion = reduceAnimation,
    )
    Box(modifier = modifier.fillMaxWidth()) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(DOCK_HEIGHT)
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showShuffleRepeat) DockModeGlyph(
            icon = LilyBloomIcons.Shuffle,
            contentDescription = stringResource(Res.string.queue_shuffle),
            stateDescription = stringResource(
                if (shuffleEnabled) Res.string.shuffle_on else Res.string.shuffle_off,
            ),
            active = shuffleEnabled,
            ink = ink,
            haptic = if (shuffleEnabled) Haptic.ToggleOff else Haptic.ToggleOn,
            tapWindowMs = SHUFFLE_TAP_WINDOW_MS,
            onClick = onToggleShuffle,
            glyphScale = glyphScale,
            modifier = Modifier.size(DOCK_HEIGHT),
        ) else Box(Modifier.size(DOCK_HEIGHT))
        TransportGlyph(
            icon = Res.drawable.ic_player_previous,
            contentDescription = stringResource(Res.string.widget_previous),
            size = DOCK_SKIP_GLYPH_SIZE * glyphScale,
            touchSize = DOCK_SKIP_TOUCH_SIZE,
            heightScale = PLAYER_SKIP_HEIGHT_SCALE,
            onClick = onPrevious,
            enabled = previousEnabled,
            haptic = Haptic.SkipPrevious,
            skipMotion = previousMotion,
            skipPrevious = true,
            tint = ink,
            pressCircleDiameter = DOCK_PRESS_CIRCLE_DIAMETER,
        )
        if (isLoading) {
            Box(Modifier.size(DOCK_PLAY_DISC_SIZE), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    color = ink,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(30.dp),
                )
            }
        } else {
            TransportGlyph(
                icon = if (isPlaying) Res.drawable.ic_player_pause else Res.drawable.ic_player_play,
                contentDescription = stringResource(if (isPlaying) Res.string.pause else Res.string.play),
                size = 56.dp * glyphScale,
                touchSize = DOCK_PLAY_DISC_SIZE,
                onClick = onPlayPause,
                haptic = if (isPlaying) Haptic.Pause else Haptic.Resume,
                playPauseMotion = playPauseMotion,
                tint = ink,
                pressCircleDiameter = DOCK_PRESS_CIRCLE_DIAMETER,
            )
        }
        TransportGlyph(
            icon = Res.drawable.ic_player_next,
            contentDescription = stringResource(Res.string.widget_next),
            size = DOCK_SKIP_GLYPH_SIZE * glyphScale,
            touchSize = DOCK_SKIP_TOUCH_SIZE,
            heightScale = PLAYER_SKIP_HEIGHT_SCALE,
            onClick = onNext,
            enabled = nextEnabled,
            haptic = Haptic.SkipNext,
            skipMotion = nextMotion,
            tint = ink,
            pressCircleDiameter = DOCK_PRESS_CIRCLE_DIAMETER,
        )
        if (showShuffleRepeat) DockModeGlyph(
            icon = if (repeatMode == RepeatModes.ONE) {
                LilyBloomIcons.QueueRepeatOne
            } else {
                LilyBloomIcons.QueueRepeat
            },
            contentDescription = stringResource(Res.string.queue_repeat),
            stateDescription = when (repeatMode) {
                RepeatModes.ONE -> stringResource(Res.string.repeat_one)
                RepeatModes.ALL -> stringResource(Res.string.repeat_all)
                else -> stringResource(Res.string.repeat_off)
            },
            active = repeatMode != RepeatModes.OFF,
            ink = ink,
            haptic = when (repeatMode) {
                RepeatModes.OFF -> Haptic.ToggleOn
                RepeatModes.ONE -> Haptic.ToggleOff
                else -> Haptic.Select
            },
            onClick = onCycleRepeat,
            glyphScale = glyphScale,
            modifier = Modifier.size(DOCK_HEIGHT),
        ) else Box(Modifier.size(DOCK_HEIGHT))
    }
    }
}

/** Shuffle or repeat in the plain transport row. */
@Composable
private fun DockModeGlyph(
    icon: ImageVector,
    contentDescription: String,
    stateDescription: String,
    active: Boolean,
    ink: Color,
    haptic: Haptic,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Taps inside this window of the last accepted one are dropped. */
    tapWindowMs: Long = 0L,
    glyphScale: Float = 1f,
) {
    val haptics = rememberHaptics()
    val lastTap = remember { mutableLongStateOf(-tapWindowMs) }
    val dotAlpha by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        label = "dockModeDot",
    )
    val glyphAlpha by animateFloatAsState(
        targetValue = if (active) 1f else 0.55f,
        label = "dockModeGlyph",
    )
    Box(
        modifier = modifier
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
            ) {
                val now = uptimeMillis()
                if (now - lastTap.longValue >= tapWindowMs) {
                    lastTap.longValue = now
                    haptics.play(haptic)
                    onClick()
                }
            }
            .semantics {
                this.contentDescription = contentDescription
                this.stateDescription = stateDescription
            },
        contentAlignment = Alignment.Center,
    ) {
        Crossfade(
            targetState = icon,
            animationSpec = tween(durationMillis = 180),
            label = "dockModeIcon",
        ) { glyph ->
            Icon(
                imageVector = glyph,
                contentDescription = null,
                tint = ink.copy(alpha = glyphAlpha),
                modifier = Modifier.size(DOCK_MODE_GLYPH_SIZE * glyphScale),
            )
        }
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 9.dp)
                .size(4.dp)
                .clip(CircleShape)
                .background(ink.copy(alpha = dotAlpha), CircleShape),
        )
    }
}
