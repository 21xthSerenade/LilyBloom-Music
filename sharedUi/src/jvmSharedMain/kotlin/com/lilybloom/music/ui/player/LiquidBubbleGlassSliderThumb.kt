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
    val fraction: Float = 0f,
    val dragDirection: Float = 0f,
    val style: LiquidGlassSliderStyle = LiquidGlassSliderStyle.HANDLE,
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
    fraction: Float = 0f,
    dragDirection: Float = 0f,
    style: LiquidGlassSliderStyle = LiquidGlassSliderStyle.HANDLE,
) {
    val renderer = LocalLiquidBubbleGlassSliderRenderer.current
    if (LocalLiquidGlassSliderEnabled.current && renderer != null) {
        renderer(
            modifier,
            LiquidBubbleGlassSliderInteraction(
                isPressed = isPressed,
                enabled = enabled,
                lightTheme = lightTheme,
                fraction = fraction,
                dragDirection = dragDirection,
                style = style,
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
