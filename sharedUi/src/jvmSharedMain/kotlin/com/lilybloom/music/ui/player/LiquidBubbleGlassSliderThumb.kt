package com.lilybloom.music.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset

/**
 * Interaction state for the settings/studio LiquidBubbleSlider renderer.
 * This bridge is deliberately separate from ThinSlider and player seek.
 */
@Immutable
data class LiquidBubbleGlassSliderInteraction(
    val isPressed: Boolean,
    val enabled: Boolean,
    val lightTheme: Boolean,
)

typealias LiquidBubbleGlassSliderRenderer =
    @Composable (Modifier, LiquidBubbleGlassSliderInteraction) -> Unit

val LocalLiquidBubbleGlassSliderRenderer =
    staticCompositionLocalOf<LiquidBubbleGlassSliderRenderer?> { null }

/**
 * Glass thumb entry point used only by LiquidBubbleSlider.
 * ThinSlider continues to draw its original plain knob directly.
 */
@Composable
fun LiquidBubbleGlassSliderThumb(
    modifier: Modifier,
    isPressed: Boolean,
    enabled: Boolean,
    lightTheme: Boolean,
) {
    val renderer = LocalLiquidBubbleGlassSliderRenderer.current
    if (LocalLiquidGlassSliderEnabled.current && renderer != null) {
        renderer(
            modifier,
            LiquidBubbleGlassSliderInteraction(
                isPressed = isPressed,
                enabled = enabled,
                lightTheme = lightTheme,
            ),
        )
    } else {
        Canvas(modifier) {
            drawPlainSliderKnob(
                center = Offset(size.width / 2f, size.height / 2f),
                radius = size.minDimension / 2f,
                lightTheme = lightTheme,
                enabled = enabled,
            )
        }
    }
}
