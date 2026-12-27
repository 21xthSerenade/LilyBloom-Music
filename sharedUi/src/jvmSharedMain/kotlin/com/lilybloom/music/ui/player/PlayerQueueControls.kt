package com.lilybloom.music.ui.player

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.isSpecified
import com.lilybloom.music.data.model.ArtistCredit
import com.lilybloom.music.data.model.CreditSegment
import com.lilybloom.music.data.model.creditSegments
import com.lilybloom.music.sharedui.resources.*
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Shape
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandVertically
import dev.chrisbanes.haze.HazeState
import com.lilybloom.music.ui.components.liveMenuFrost
import com.lilybloom.music.ui.components.MenuFrostDark
import com.lilybloom.music.playback.ReadOnlyPlaybackPosition
import androidx.compose.ui.semantics.Role
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.animation.AnimatedVisibility

import org.jetbrains.compose.resources.DrawableResource
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.vectorResource
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lilybloom.music.ui.components.LINE_FADE
import com.lilybloom.music.ui.graphics.fadingEdges
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.ui.haptics.rememberHaptics
import com.lilybloom.music.ui.icons.LilyBloomIcons
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.NerdStats
import com.lilybloom.music.data.listentogether.PartyMember
import com.lilybloom.music.data.settings.TrackAnalysisState
import com.lilybloom.music.data.settings.AudioQuality
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.playback.AutoMixVisualPhase
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

@Composable
internal fun rememberQueueRepeatBadgePresence(queueOpen: Boolean, repeatMode: Int, shuffleEnabled: Boolean): State<Float> {
    val reduceAnimation by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    val showBadge = !queueOpen && (shuffleEnabled || repeatMode == RepeatModes.ALL || repeatMode == RepeatModes.ONE)
    val target = if (showBadge) 1f else 0f
    if (reduceAnimation) return rememberUpdatedState(target)
    return animateFloatAsState(
        targetValue = target,
        animationSpec = tween(180, easing = FastOutSlowInEasing),
        label = "queueRepeatBadge",
    )
}

@Composable
internal fun QueueRepeatBadge(icon: ImageVector, presence: State<Float>, chrome: Boolean, modifier: Modifier) {
    val ink = if (chrome) brightRowInk() else chromeWhite(0.95f)
    Box(
        modifier = modifier.queueRepeatDisc(presence, cutout = true)
            .absolutePadding(top = QueueRepeatBadgeInset, right = QueueRepeatBadgeInset),
        contentAlignment = AbsoluteAlignment.TopRight,
    ) {
        Box(
            modifier = Modifier.size(QueueRepeatBadgeSize)
                .graphicsLayer {
                    val shown = presence.value
                    alpha = shown
                    val scale = queueRepeatBadgeScale(shown)
                    scaleX = scale
                    scaleY = scale
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(13.dp))
        }
    }
}

private val QueueRepeatBadgeInset = 4.dp
private val QueueRepeatBadgeSize = 17.dp
private fun queueRepeatBadgeScale(shown: Float) = 0.8f + 0.2f * shown

internal fun Modifier.queueRepeatDisc(presence: State<Float>, cutout: Boolean = false): Modifier = drawWithCache {
    val radius = QueueRepeatBadgeSize.roundToPx() / 2f
    val inset = QueueRepeatBadgeInset.roundToPx()
    val center = Offset(size.width - inset - radius, inset + radius)
    val brush = if (cutout) playerPressCircleBrush(Color.Black, center, radius, alpha = 1f)
    else playerPressCircleBrush(Color.White, center, radius)
    val blendMode = if (cutout) BlendMode.DstOut else BlendMode.SrcOver
    onDrawBehind {
        val shown = presence.value
        if (shown > 0f) {
            scale(queueRepeatBadgeScale(shown), pivot = center) {
                drawCircle(brush, radius, center, alpha = shown, blendMode = blendMode)
            }
        }
    }
}

/** The queue's playback modes; the caller keeps this above the list viewport. */
@Composable
internal fun QueuePlaybackControls(
    shuffleEnabled: Boolean,
    repeatMode: Int,
    autoplayEnabled: Boolean,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleAutoplay: () -> Unit,
    autoMixControl: (@Composable (Modifier) -> Unit)?,
    campurControl: (@Composable (Modifier) -> Unit)? = null,
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            QueuePlaybackPill(
                icon = LilyBloomIcons.Shuffle,
                label = stringResource(Res.string.queue_shuffle),
                state = stringResource(if (shuffleEnabled) Res.string.shuffle_on else Res.string.shuffle_off),
                active = shuffleEnabled,
                haptic = if (shuffleEnabled) Haptic.ToggleOff else Haptic.ToggleOn,
                onClick = onToggleShuffle,
                modifier = Modifier.weight(1f),
                tapWindowMs = SHUFFLE_TAP_WINDOW_MS,
            )
            QueuePlaybackPill(
                icon = if (repeatMode == RepeatModes.ONE) LilyBloomIcons.QueueRepeatOne else LilyBloomIcons.QueueRepeat,
                label = stringResource(Res.string.queue_repeat),
                state = when (repeatMode) {
                    RepeatModes.ONE -> stringResource(Res.string.repeat_one)
                    RepeatModes.ALL -> stringResource(Res.string.repeat_all)
                    else -> stringResource(Res.string.repeat_off)
                },
                active = repeatMode != RepeatModes.OFF,
                haptic = when (repeatMode) {
                    RepeatModes.OFF -> Haptic.ToggleOn
                    RepeatModes.ONE -> Haptic.ToggleOff
                    else -> Haptic.Select
                },
                onClick = onCycleRepeat,
                modifier = Modifier.weight(1f),
            )
            QueuePlaybackPill(
                icon = LilyBloomIcons.Infinity,
                label = stringResource(Res.string.autoplay),
                state = stringResource(if (autoplayEnabled) Res.string.autoplay_on else Res.string.autoplay_off),
                active = autoplayEnabled,
                haptic = if (autoplayEnabled) Haptic.ToggleOff else Haptic.ToggleOn,
                onClick = onToggleAutoplay,
                modifier = Modifier.weight(1f),
                tapWindowMs = AUTOPLAY_TAP_WINDOW_MS,
            )
            autoMixControl?.invoke(Modifier.weight(1f))
            campurControl?.invoke(Modifier.weight(1f))
        }
    }
}

/** Campur mix toggle in the queue panel, beside AutoMix. */
@Composable
fun QueueCampurPill(checked: Boolean, enabled: Boolean, onToggle: () -> Unit, modifier: Modifier) {
    QueuePlaybackPill(
        icon = LilyBloomIcons.QueueAutoMix,
        label = stringResource(Res.string.queue_campur),
        state = stringResource(if (checked) Res.string.queue_campur_on else Res.string.queue_campur_off),
        active = checked,
        haptic = if (checked) Haptic.ToggleOff else Haptic.ToggleOn,
        onClick = onToggle,
        modifier = modifier,
        enabled = enabled,
    )
}

/** Uses the queue treatment without taking ownership of the platform setting. */
@Composable
fun QueueAutoMixPill(checked: Boolean, enabled: Boolean, onToggle: () -> Unit, modifier: Modifier) {
    QueuePlaybackPill(
        icon = LilyBloomIcons.QueueAutoMix,
        label = stringResource(Res.string.queue_automix),
        state = stringResource(if (checked) Res.string.queue_automix_on else Res.string.queue_automix_off),
        active = checked,
        haptic = if (checked) Haptic.ToggleOff else Haptic.ToggleOn,
        onClick = onToggle,
        modifier = modifier,
        enabled = enabled,
    )
}

@Composable
private fun QueuePlaybackPill(
    icon: ImageVector,
    label: String,
    state: String,
    active: Boolean,
    haptic: Haptic,
    onClick: () -> Unit,
    modifier: Modifier,
    tapWindowMs: Long = 0L,
    enabled: Boolean = true,
) {
    val fill by animateColorAsState(Color.White.copy(alpha = if (active) 0.76f else 0.14f), label = "queuePillFill")
    val ink by animateColorAsState(if (active) Color.Black.copy(alpha = 0.9f) else Color.White, label = "queuePillInk")
    val haptics = rememberHaptics()
    val lastTap = remember { mutableLongStateOf(-tapWindowMs) }
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .height(48.dp)
            .alpha(if (enabled) 1f else 0.38f)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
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
                contentDescription = label
                stateDescription = state
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier.fillMaxWidth()
                .height(36.dp)
                .clip(CircleShape)
                .background(fill)
                .indication(interaction, ripple(bounded = false, color = ink)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(24.dp))
        }
    }
}
