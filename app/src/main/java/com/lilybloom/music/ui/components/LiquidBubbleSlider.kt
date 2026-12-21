package com.lilybloom.music.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * The studios' one slider: the iOS model (thick rounded track, travelled
 * part in the foreground colour, large white thumb) with a liquid touch.
 * Pressing and holding, or dragging, grows the thumb and raises a glass
 * bubble above it carrying the value, so the number being set is readable
 * exactly where the finger is instead of only beside the label. The bubble
 * settles back with the same spring the Home pill rides.
 *
 * [bubbleLabel] is what the bubble says: a signed percent for the percent
 * sliders, a clock for the time sliders. Without one it reads the plain
 * percent of the range travelled.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiquidBubbleSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    onValueChangeFinished: (() -> Unit)? = null,
    centreMark: Boolean = false,
    bubbleLabel: String? = null,
    enabled: Boolean = true,
    steps: Int = 0,
) {
    // Neutral in both themes: the travelled part is the foreground colour
    // (white on dark, black on light) and the rest is that same colour at
    // low alpha, so light mode is the dark design inverted, never the
    // Material primary green the default slider wore in light theme.
    val active = MaterialTheme.colorScheme.onSurface
    val inactive = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f)
    val mark = MaterialTheme.colorScheme.onSurfaceVariant
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val dragged by interactionSource.collectIsDraggedAsState()
    val held = (pressed || dragged) && enabled
    // One spring for thumb and bubble, so they grow as one drop of glass.
    // Held as a State and read only inside graphicsLayer and the track's
    // draw phase below, so the spring's frames invalidate the layer and
    // the canvas alone instead of recomposing the thumb, bubble and label
    // sixty times a second while it grows.
    val growState: State<Float> = animateFloatAsState(
        targetValue = if (held) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 420f),
        label = "bubbleGrow",
    )
    // Quantised to whole percent through derivedStateOf: a drag fires far
    // more values than the bubble can spell differently, and only a new
    // spelling recomposes the bubble's text.
    val currentValue by rememberUpdatedState(value)
    val derivedLabel by remember(valueRange) {
        derivedStateOf {
            val span = valueRange.endInclusive - valueRange.start
            val percent = if (span > 0f) {
                ((currentValue - valueRange.start) / span * 100f).roundToInt().coerceIn(0, 100)
            } else {
                0
            }
            "$percent%"
        }
    }
    val label = bubbleLabel ?: derivedLabel
    Slider(
        value = value,
        onValueChange = onValueChange,
        onValueChangeFinished = onValueChangeFinished,
        valueRange = valueRange,
        steps = steps,
        enabled = enabled,
        interactionSource = interactionSource,
        modifier = modifier,
        colors = SliderDefaults.colors(
            thumbColor = Color.White,
            activeTrackColor = active,
            inactiveTrackColor = inactive,
            disabledThumbColor = Color.White,
            disabledActiveTrackColor = active.copy(alpha = 0.35f),
            disabledInactiveTrackColor = inactive,
        ),
        thumb = {
            Box(contentAlignment = Alignment.Center) {
                // The glass bubble: frosted white in both themes, like the
                // thumb it rises from, with a hairline edge and soft shadow.
                Box(
                    modifier = Modifier
                        .offset(y = (-48).dp)
                        .graphicsLayer {
                            val grow = growState.value
                            val scale = 0.55f + 0.45f * grow
                            scaleX = scale
                            scaleY = scale
                            alpha = grow.coerceIn(0f, 1f)
                            // Rises out of the thumb as it grows.
                            translationY = (1f - grow) * 14.dp.toPx()
                        }
                        .shadow(10.dp, RoundedCornerShape(50), clip = false)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.82f))
                        .border(
                            width = 0.75.dp,
                            color = Color.White.copy(alpha = 0.9f),
                            shape = RoundedCornerShape(50),
                        )
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontFeatureSettings = "tnum",
                        ),
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF111114),
                        maxLines = 1,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .graphicsLayer {
                            val grow = growState.value
                            val scale = 1f + 0.38f * grow
                            scaleX = scale
                            scaleY = scale
                            alpha = 1f - 0.18f * grow
                        }
                        // Fixed elevation: animating it recomposed the
                        // thumb every spring frame for a shadow nobody
                        // can measure mid-grow; the layer scale above
                        // carries the growth.
                        .shadow(6.dp, CircleShape)
                        .clip(CircleShape)
                        .background(Color.White)
                        .border(
                            width = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant,
                            shape = CircleShape,
                        ),
                )
            }
        },
        track = { state ->
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp),
            ) {
                // Read in the draw phase: a value tick or a grow frame
                // redraws this canvas and nothing above it.
                val range = state.valueRange
                val fraction = if (range.endInclusive > range.start) {
                    ((state.value - range.start) / (range.endInclusive - range.start))
                        .coerceIn(0f, 1f)
                } else {
                    0f
                }
                val grow = growState.value
                // The thumb centre travels inset by its radius; the track
                // is drawn on that same travel so its filled end always
                // meets the thumb's centre. The track thickens a little
                // under a held thumb, gathering like the bubble above it.
                val inset = 14.dp.toPx()
                val travel = (size.width - inset * 2f).coerceAtLeast(0f)
                val trackHeight = (8f + 3f * grow).dp.toPx()
                val top = (size.height - trackHeight) / 2f
                val corner = CornerRadius(trackHeight / 2f, trackHeight / 2f)
                drawRoundRect(
                    color = inactive,
                    topLeft = Offset(inset, top),
                    size = Size(travel, trackHeight),
                    cornerRadius = corner,
                )
                if (fraction > 0f) {
                    drawRoundRect(
                        color = active,
                        topLeft = Offset(inset, top),
                        size = Size(travel * fraction, trackHeight),
                        cornerRadius = corner,
                    )
                }
                if (centreMark) {
                    val centreX = inset + travel / 2f
                    drawRoundRect(
                        color = mark.copy(alpha = 0.55f),
                        topLeft = Offset(centreX - 1.dp.toPx(), size.height / 2f - 7.dp.toPx()),
                        size = Size(2.dp.toPx(), 14.dp.toPx()),
                        cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx()),
                    )
                }
            }
        },
    )
}
