package com.lilybloom.music.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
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
import androidx.compose.foundation.layout.width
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
import com.lilybloom.music.ui.player.LiquidGlassSliderStyle
import com.lilybloom.music.ui.player.drawLiquidGlassRoundThumb
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.layout
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.settings.AppSettings

/** The studios' one slider: the iOS model (thick rounded track. */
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
    style: LiquidGlassSliderStyle = LiquidGlassSliderStyle.HANDLE,
) {
    val active = MaterialTheme.colorScheme.onSurface
    val filled = Color(0xFF34C759)
    val inactive = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f)
    val mark = MaterialTheme.colorScheme.onSurfaceVariant
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val dragged by interactionSource.collectIsDraggedAsState()
    val held = (pressed || dragged) && enabled
    val glassEnabled = LocalLiquidGlassEnabled.current && isGlassSupported()
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    // Underdamped on purpose: tap and release keep the ordinary round thumb,
    // with no liquid morph.
    val growState: State<Float> = animateFloatAsState(
        targetValue = if (held) 1f else 0f,
        animationSpec = if (reduceAnimation) {
            snap()
        } else {
            spring(dampingRatio = 0.45f, stiffness = 450f)
        },
        label = "bubbleGrow",
    )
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
            thumbColor = active,
            activeTrackColor = filled,
            inactiveTrackColor = inactive,
            disabledThumbColor = active,
            disabledActiveTrackColor = filled.copy(alpha = 0.35f),
            disabledInactiveTrackColor = inactive,
        ),
        thumb = {
            Box(contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .offset(y = (-48).dp)
                        .graphicsLayer {
                            val grow = growState.value
                            val scale = 0.55f + 0.45f * grow
                            scaleX = scale
                            scaleY = scale
                            alpha = grow.coerceIn(0f, 1f)
                            translationY = (1f - grow) * 14.dp.toPx()
                        }
                        .shadow(10.dp, RoundedCornerShape(50), clip = false)
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.surface)
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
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
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                }
                val fraction = if (valueRange.endInclusive > valueRange.start) {
                    ((value - valueRange.start) / (valueRange.endInclusive - valueRange.start))
                        .coerceIn(0f, 1f)
                } else {
                    0f
                }
                Canvas(
                    modifier = Modifier
                        // Bubble overflow draws past the measured thumb box
                        // so inflating never shifts the slider layout.
                        .layout { measurable, constraints ->
                            val placeable = measurable.measure(
                                constraints.copy(
                                    minWidth = 54.dp.roundToPx(),
                                    maxWidth = 54.dp.roundToPx(),
                                    minHeight = 40.dp.roundToPx(),
                                    maxHeight = 40.dp.roundToPx(),
                                ),
                            )
                            layout(46.dp.roundToPx(), 28.dp.roundToPx()) {
                                placeable.placeRelative(
                                    x = -4.dp.roundToPx(),
                                    y = -6.dp.roundToPx(),
                                )
                            }
                        }
                        .width(54.dp)
                        .height(40.dp)
                        // Keep the round centre on the track travel the
                        // 28 dp thumb used, so mapping does not move.
                        .offset(x = (-9f + 18f * fraction).dp),
                ) {
                    val grow = growState.value
                    val roundWidth = 18.dp.toPx()
                    drawLiquidGlassRoundThumb(
                        center = center,
                        width = roundWidth,
                        height = 18.dp.toPx(),
                        trackThickness = ((when (style) {
                            LiquidGlassSliderStyle.BAR -> 8f
                            LiquidGlassSliderStyle.THIN -> 4f
                            LiquidGlassSliderStyle.HANDLE -> 8f
                        }) + 5f * grow.coerceIn(0f, 1f)).dp.toPx(),
                        filledColor = if (enabled) filled else filled.copy(alpha = 0.35f),
                        inactiveColor = active.copy(alpha = 0.30f),
                        fillStartOffset = if (fraction <= 0f) {
                            (9f - 18f * fraction).dp.toPx()
                        } else {
                            -roundWidth / 2f
                        },
                        fillEndOffset = if (fraction >= 1f) {
                            roundWidth / 2f
                        } else {
                            (9f - 18f * fraction).dp.toPx()
                        },
                        frost = active.luminance() < 0.5f,
                        glassEnabled = glassEnabled,
                        pressedAmount = grow,
                        enabled = enabled,
                    )
                }
            }
        },
        track = { state ->
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp),
            ) {
                val range = state.valueRange
                val fraction = if (range.endInclusive > range.start) {
                    ((state.value - range.start) / (range.endInclusive - range.start))
                        .coerceIn(0f, 1f)
                } else {
                    0f
                }
                val grow = growState.value
                val inset = 14.dp.toPx()
                val travel = (size.width - inset * 2f).coerceAtLeast(0f)
                val baseTrackHeight = when (style) {
                    LiquidGlassSliderStyle.BAR -> 8f
                    LiquidGlassSliderStyle.THIN -> 4f
                    LiquidGlassSliderStyle.HANDLE -> 8f
                }
                val trackHeight = (baseTrackHeight + 5f * grow.coerceIn(0f, 1f)).dp.toPx()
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
                        color = if (enabled) filled else filled.copy(alpha = 0.35f),
                        topLeft = Offset(inset, top),
                        size = Size(travel * fraction, trackHeight),
                        cornerRadius = corner,
                    )
                }
                if (glassEnabled) {
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.20f),
                        topLeft = Offset(inset, top),
                        size = Size(travel, trackHeight * 0.42f),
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
