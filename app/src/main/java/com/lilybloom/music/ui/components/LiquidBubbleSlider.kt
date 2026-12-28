package com.lilybloom.music.ui.components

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import com.lilybloom.music.ui.player.LiquidGlassSliderStyle
import com.lilybloom.music.ui.player.LiquidBubbleGlassSliderThumb
import com.lilybloom.music.ui.player.SliderGeometry
import com.lilybloom.music.ui.components.backdrop.backdrops.layerBackdrop
import com.lilybloom.music.ui.components.backdrop.backdrops.rememberCanvasBackdrop
import com.lilybloom.music.ui.components.backdrop.backdrops.rememberCombinedBackdrop
import com.lilybloom.music.ui.components.backdrop.backdrops.rememberLayerBackdrop

/**
 * The studios' one slider, on the shared geometry contract ([SliderGeometry]):
 * an 18 dp thumb whose centre travels 9..width-9. The measured thumb slot and
 * Material3's own touch mapping remain unchanged; only its drawing changes
 * while pressed, through the shared Liquid Glass thumb renderer.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiquidBubbleSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    onValueChangeFinished: (() -> Unit)? = null,
    /** Explicit zero for a centre-zero slider: fill runs zero to centre, tick at zero. */
    zeroValue: Float? = null,
    bubbleLabel: String? = null,
    enabled: Boolean = true,
    steps: Int = 0,
    style: LiquidGlassSliderStyle = LiquidGlassSliderStyle.HANDLE,
) {
    val filled = Color(0xFF34C759)
    val inactive = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f)
    val mark = MaterialTheme.colorScheme.onSurfaceVariant
    val lightTheme = MaterialTheme.colorScheme.onSurface.luminance() < 0.5f
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val dragged by interactionSource.collectIsDraggedAsState()
    val held = (pressed || dragged) && enabled
    val currentValue by rememberUpdatedState(value)
    val derivedLabel by remember(valueRange) {
        derivedStateOf {
            val percent = (SliderGeometry.fraction(
                currentValue,
                valueRange.start,
                valueRange.endInclusive,
            ) * 100f).roundToInt().coerceIn(0, 100)
            "$percent%"
        }
    }
    val label = bubbleLabel ?: derivedLabel
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val trackBackdrop = rememberLayerBackdrop()
    // Sibling-safe context floor under the recorded track: the lens
    // refracts a surface, not transparent void, without sampling the
    // ancestor page recording.
    val surfaceFloor = MaterialTheme.colorScheme.surface
    val floorDraw: DrawScope.() -> Unit = remember(surfaceFloor) {
        { drawRect(surfaceFloor) }
    }
    val floorBackdrop = rememberCanvasBackdrop(floorDraw)
    val thumbBackdrop = rememberCombinedBackdrop(floorBackdrop, trackBackdrop)
    var dragDirection by remember { mutableFloatStateOf(0f) }
    var lastFraction by remember { mutableFloatStateOf(0f) }
    val zeroFraction = SliderGeometry.zeroFraction(
        zeroValue,
        valueRange.start,
        valueRange.endInclusive,
    )
    Slider(
        value = value,
        onValueChange = { next ->
            val fraction = SliderGeometry.fraction(
                next,
                valueRange.start,
                valueRange.endInclusive,
            )
            val delta = fraction - lastFraction
            if (delta != 0f) {
                dragDirection = (dragDirection * 0.55f +
                    (delta * 24f).coerceIn(-1f, 1f) * 0.45f).coerceIn(-1f, 1f)
            }
            lastFraction = fraction
            onValueChange(next)
        },
        onValueChangeFinished = {
            dragDirection = 0f
            onValueChangeFinished?.invoke()
        },
        valueRange = valueRange,
        steps = steps,
        enabled = enabled,
        interactionSource = interactionSource,
        modifier = modifier,
        colors = SliderDefaults.colors(
            thumbColor = Color.White,
            activeTrackColor = filled,
            inactiveTrackColor = inactive,
            disabledThumbColor = Color.White,
            disabledActiveTrackColor = filled.copy(alpha = 0.35f),
            disabledInactiveTrackColor = inactive,
        ),
        thumb = {
            Box(
                modifier = Modifier.size(
                    SliderGeometry.KNOB_DIAMETER_DP.dp,
                    28.dp,
                ),
                contentAlignment = Alignment.Center,
            ) {
                if (held) {
                    Box(
                        modifier = Modifier
                            .offset(y = (-48).dp)
                            // Overflow only: the value bubble centres on the knob
                            // without widening the measured thumb.
                            .layout { measurable, constraints ->
                                val placeable = measurable.measure(
                                    constraints.copy(
                                        minWidth = 0,
                                        maxWidth = Int.MAX_VALUE,
                                        minHeight = 0,
                                    ),
                                )
                                layout(
                                    SliderGeometry.KNOB_DIAMETER_DP.dp.roundToPx(),
                                    placeable.height,
                                ) {
                                    placeable.placeRelative(
                                        x = (SliderGeometry.KNOB_DIAMETER_DP.dp.roundToPx() -
                                            placeable.width) / 2,
                                        y = 0,
                                    )
                                }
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
                            textAlign = TextAlign.Center,
                            // Fixed floor so digit-count changes never jitter
                            // the bubble width mid-drag.
                            modifier = Modifier.widthIn(min = 44.dp),
                        )
                    }
                }
                CompositionLocalProvider(LocalSliderTrackBackdrop provides thumbBackdrop) {
                    LiquidBubbleGlassSliderThumb(
                        modifier = Modifier.size(SliderGeometry.KNOB_DIAMETER_DP.dp),
                        isPressed = held,
                        enabled = enabled,
                        lightTheme = lightTheme,
                        fraction = SliderGeometry.fraction(
                            value,
                            valueRange.start,
                            valueRange.endInclusive,
                        ),
                        dragDirection = if (held) dragDirection else 0f,
                        style = style,
                    )
                }
            }
        },
        track = { state ->
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp)
                    .layerBackdrop(trackBackdrop),
            ) {
                val range = state.valueRange
                val fraction = SliderGeometry.fraction(state.value, range.start, range.endInclusive)
                val knob = SliderGeometry.KNOB_DIAMETER_DP.dp.toPx()
                val trackHeight = when (style) {
                    LiquidGlassSliderStyle.BAR -> 8.dp
                    LiquidGlassSliderStyle.THIN -> 4.dp
                    LiquidGlassSliderStyle.HANDLE -> 8.dp
                }.toPx()
                val top = (size.height - trackHeight) / 2f
                val corner = CornerRadius(trackHeight / 2f, trackHeight / 2f)
                val trackStart = SliderGeometry.trackStart(knob)
                val trackEnd = SliderGeometry.trackEnd(size.width, knob)
                drawRoundRect(
                    color = inactive,
                    topLeft = Offset(trackStart, top),
                    size = Size((trackEnd - trackStart).coerceAtLeast(0f), trackHeight),
                    cornerRadius = corner,
                )
                val fill = SliderGeometry.fillSpan(size.width, fraction, knob, zeroFraction)
                if (!fill.isEmpty) {
                    // Material mirrors thumb placement and touch in RTL; the
                    // custom track fill must mirror to stay under the thumb.
                    val fillStart = if (isRtl) size.width - fill.end else fill.start
                    drawRoundRect(
                        color = if (enabled) filled else filled.copy(alpha = 0.35f),
                        topLeft = Offset(fillStart, top),
                        size = Size(fill.width, trackHeight),
                        cornerRadius = corner,
                    )
                }
                if (zeroFraction != null) {
                    val logicalZeroX = SliderGeometry.centre(size.width, zeroFraction, knob)
                    val zeroX = if (isRtl) size.width - logicalZeroX else logicalZeroX
                    drawRoundRect(
                        color = mark.copy(alpha = 0.55f),
                        topLeft = Offset(zeroX - 1.dp.toPx(), size.height / 2f - 7.dp.toPx()),
                        size = Size(2.dp.toPx(), 14.dp.toPx()),
                        cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx()),
                    )
                }
            }
        },
    )
}
