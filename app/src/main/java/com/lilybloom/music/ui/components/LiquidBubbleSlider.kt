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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import com.lilybloom.music.ui.player.LiquidGlassSliderStyle
import com.lilybloom.music.ui.player.LiquidBubbleGlassSliderThumb
import com.lilybloom.music.ui.player.SliderGeometry
import com.lilybloom.music.ui.components.backdrop.backdrops.layerBackdrop
import com.lilybloom.music.ui.components.backdrop.backdrops.rememberCanvasBackdrop
import com.lilybloom.music.ui.components.backdrop.backdrops.rememberCombinedBackdrop
import com.lilybloom.music.ui.components.backdrop.backdrops.rememberLayerBackdrop

/** The studios' one slider, on the shared geometry contract ([SliderGeometry]): an 18 dp thumb whose centre travels 9..width-9. */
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
    /** The colour directly behind the slider; the lens refracts it. */
    surfaceColor: Color = MaterialTheme.colorScheme.surface,
    fillColor: Color = MaterialTheme.colorScheme.onSurface,
    showValueBubble: Boolean = false,
    /** Prismal glass slider; only surfaces outside the player opt in. */
    prismal: Boolean = false,
) {
    if (prismal && steps == 0 && onValueChangeFinished == null && LocalLiquidGlassEnabled.current && isGlassSupported() && enabled) {
        // The page backdrop records this slider, so sampling it cycles. The thumb
        // refracts its own track over a flat surface colour instead.
        val surface = surfaceColor
        val prismalBackdrop = com.styropyr0.prismal.sources.rememberPrismalCanvasSource {
            drawRect(surface)
        }
        var localValue by remember(value) { mutableFloatStateOf(value) }
        com.styropyr0.prismal.components.PrismalGlassSlider(
            value = { localValue },
            onValueChange = { localValue = it; onValueChange(it) },
            valueRange = valueRange,
            visibilityThreshold = 0.001f,
            chromaticAberration = 1.5f,
            backdrop = prismalBackdrop,
            accentColor = if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) Color.Black else Color.White,
            modifier = modifier.fillMaxWidth(),
        )
        return
    }
    val filled = fillColor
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
    // Sibling-safe context floor under the recorded track: the lens refracts a surface,
    // not transparent void, without sampling the ancestor page recording.
    val surfaceFloor = surfaceColor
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
    // The thumb glides between steps instead of jumping.
    val targetFraction = SliderGeometry.fraction(value, valueRange.start, valueRange.endInclusive)
    val shownFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = spring(dampingRatio = 1f, stiffness = 1000f, visibilityThreshold = 0.0005f),
        label = "sliderThumbFraction",
    )
    var trackWidthPx by remember { mutableIntStateOf(0) }
    val sliderState = remember(valueRange, steps) {
        SliderState(value = value, steps = steps, trackRange = valueRange)
    }
    SideEffect {
        if (!held && sliderState.value != value) sliderState.value = value
    }
    Slider(
        state = sliderState,
        onValueChange = { next ->
            sliderState.value = next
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
                modifier = Modifier
                    .offset {
                        // Material centres the thumb at actual * track. Glide towards it, and
                        // keep it 10 dp inside each end, as in the recording.
                        val travel = trackWidthPx.toFloat()
                        val inset = minOf(10.dp.toPx(), travel / 2f)
                        val centre = (shownFraction * travel).coerceIn(inset, travel - inset)
                        IntOffset((centre - targetFraction * travel).roundToInt(), 0)
                    }
                    .size(SliderGeometry.KNOB_DIAMETER_DP.dp, 28.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (held && showValueBubble) {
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
                        fraction = shownFraction,
                        dragDirection = if (held) dragDirection else 0f,
                        style = style,
                    )
                }
            }
        },
        track = {
            // Material measures this Canvas at width - 18 dp and places it 9 dp in,
            // so the knob centre is simply fraction * size.width.
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp)
                    .onSizeChanged { trackWidthPx = it.width }
                    // Capture only while the thumb lens is actually held.
                    .then(if (held) Modifier.layerBackdrop(trackBackdrop) else Modifier),
            ) {
                val trackHeight = when (style) {
                    LiquidGlassSliderStyle.BAR -> 8.dp
                    LiquidGlassSliderStyle.THIN -> 4.dp
                    LiquidGlassSliderStyle.HANDLE -> 6.dp
                }.toPx()
                val top = (size.height - trackHeight) / 2f
                val corner = CornerRadius(trackHeight / 2f, trackHeight / 2f)
                drawRoundRect(
                    color = inactive,
                    topLeft = Offset(0f, top),
                    size = Size(size.width, trackHeight),
                    cornerRadius = corner,
                )
                val end = shownFraction * size.width
                val anchor = (zeroFraction ?: 0f) * size.width
                val fillWidth = abs(end - anchor)
                if (fillWidth > 0f) {
                    // Material mirrors thumb placement and touch in RTL; so must the fill.
                    val left = minOf(anchor, end)
                    drawRoundRect(
                        color = if (enabled) filled else filled.copy(alpha = 0.35f),
                        topLeft = Offset(if (isRtl) size.width - left - fillWidth else left, top),
                        size = Size(fillWidth, trackHeight),
                        cornerRadius = corner,
                    )
                }
                if (zeroFraction != null) {
                    val zeroX = if (isRtl) size.width - anchor else anchor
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
