package com.lilybloom.music.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lilybloom.music.ui.player.LiquidGlassSliderStyle
import com.lilybloom.music.ui.player.SliderGeometry
import kotlin.math.roundToInt

/** The studios' one slider: Prismal glass when Liquid Glass is on, a plain slider otherwise. */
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
    val fraction = SliderGeometry.fraction(value, valueRange.start, valueRange.endInclusive)
    Box(modifier.fillMaxWidth()) {
        // The zero tick sits under the slider: drawn after it, its
        // full-width canvas would eat every drag on the track.
        if (zeroValue != null) {
            val zeroFraction = SliderGeometry.fraction(
                zeroValue, valueRange.start, valueRange.endInclusive,
            )
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(24.dp)
                    .offset(y = 6.dp),
            ) {
                val x = size.width * zeroFraction
                drawRoundRect(
                    color = Color.Gray.copy(alpha = 0.7f),
                    topLeft = Offset(x - 1.dp.toPx(), size.height / 2f - 5.dp.toPx()),
                    size = Size(2.dp.toPx(), 10.dp.toPx()),
                    cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx()),
                )
            }
        }
        if (prismal && LocalLiquidGlassEnabled.current && isGlassSupported() && enabled) {
            // The page backdrop records this slider, so sampling it cycles. The thumb
            // refracts its own track over a flat surface colour instead.
            val surface = surfaceColor
            val prismalBackdrop = com.styropyr0.prismal.sources.rememberPrismalCanvasSource {
                drawRect(surface)
            }
            // Keyed on nothing: keying on value recreated the slider
            // mid-drag and killed the gesture under the finger.
            var localValue by remember { mutableFloatStateOf(value) }
            var dragging by remember { androidx.compose.runtime.mutableStateOf(false) }
            // While the finger is down the local value owns the thumb.
            // Parents round, step, or lag their value, and syncing that
            // back mid-drag reset the slider under the finger.
            androidx.compose.runtime.LaunchedEffect(value) {
                if (!dragging && localValue != value) localValue = value
            }
            com.styropyr0.prismal.components.PrismalGlassSlider(
                value = { localValue },
                onValueChange = { dragging = true; localValue = it; onValueChange(it) },
                valueRange = valueRange,
                visibilityThreshold = 0.001f,
                chromaticAberration = 1.5f,
                steps = steps,
                onValueChangeFinished = {
                    dragging = false
                    onValueChangeFinished?.invoke()
                },
                backdrop = prismalBackdrop,
                accentColor = if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) {
                    Color.Black
                } else {
                    Color.White
                },
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            )
        } else {
            Slider(
                value = value,
                onValueChange = onValueChange,
                valueRange = valueRange,
                steps = steps,
                enabled = enabled,
                onValueChangeFinished = onValueChangeFinished,
                colors = SliderDefaults.colors(
                    thumbColor = fillColor,
                    activeTrackColor = fillColor,
                    inactiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f),
                ),
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            )
        }
        if (showValueBubble && bubbleLabel != null) {
            val label = bubbleLabel
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .offset {
                        IntOffset(
                            x = ((fraction - 0.5f) * 220).roundToInt(),
                            y = (-18).dp.roundToPx(),
                        )
                    }
                    .shadow(4.dp, RoundedCornerShape(8.dp))
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(0.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Text(
                    text = label,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}
