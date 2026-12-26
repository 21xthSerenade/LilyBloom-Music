package com.lilybloom.music.wear.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.Text
import com.lilybloom.music.wear.R
import com.lilybloom.music.wear.data.Volume
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** A round glyph button that dips when pressed instead of rippling. */
@Composable
fun GlyphButton(
    @DrawableRes icon: Int,
    description: String,
    size: Dp,
    iconSize: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = Color.White,
    background: Color = Color.Transparent,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.88f else 1f, label = "glyphPress")
    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(if (pressed) background.copy(alpha = (background.alpha + 0.12f).coerceAtMost(1f)) else background)
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClickLabel = description,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = description,
            tint = if (enabled) tint else tint.copy(alpha = 0.35f),
            modifier = Modifier.size(iconSize),
        )
    }
}

/** The phone's volume as an arc on the right edge, where the crown is. */
@Composable
internal fun BoxScope.VolumeReadout(volume: Volume?, nudge: Int, edgeInset: Dp) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(nudge) {
        if (nudge == 0) return@LaunchedEffect
        visible = true
        delay(VOLUME_SHOWN_MS)
        visible = false
    }
    val alpha by animateFloatAsState(if (visible) 1f else 0f, tween(if (visible) 120 else 400), label = "volumeAlpha")
    val fraction by animateFloatAsState(volume?.fraction ?: 0f, tween(120), label = "volumeLevel")
    if (alpha == 0f || volume == null) return

    Canvas(
        Modifier
            .matchParentSize()
            .graphicsLayer { this.alpha = alpha },
    ) {
        val stroke = 6.dp.toPx()
        val inset = edgeInset.toPx() + stroke / 2f
        val topLeft = Offset(inset, inset)
        val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
        drawArc(
            color = Color.White.copy(alpha = 0.25f),
            startAngle = VOLUME_ARC / 2f,
            sweepAngle = -VOLUME_ARC,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(stroke, cap = StrokeCap.Round),
        )
        if (fraction > 0f) {
            drawArc(
                color = Color.White,
                startAngle = VOLUME_ARC / 2f,
                sweepAngle = -VOLUME_ARC * fraction,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
        }
    }
    Row(
        Modifier
            .align(Alignment.CenterEnd)
            .padding(end = edgeInset + 16.dp)
            .graphicsLayer { this.alpha = alpha }
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.55f))
            .padding(horizontal = 7.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_volume),
            contentDescription = stringResource(R.string.volume),
            tint = Color.White,
            modifier = Modifier.size(14.dp),
        )
        Spacer(Modifier.width(3.dp))
        Text(
            text = (fraction * 100).roundToInt().toString(),
            style = WearType.caption,
            color = Color.White,
        )
    }
}

/** Crown travel per volume step, for crowns that report a stream of small events. */
internal const val ROTARY_STEP_PX = 48f
internal const val PROGRESS_TICK_MS = 500L
private const val VOLUME_SHOWN_MS = 1_400L
private const val VOLUME_ARC = 64f
internal const val SCRUB_STEP_MS = 5_000L
internal const val SCRUB_SETTLE_MS = 1_200L
