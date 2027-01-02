package com.lilybloom.music.ui.components

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazePerformanceMode
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur

/** Live Haze for persistent touch surfaces, at the balanced profile. */
fun Modifier.optimizedHazeEffect(
    state: HazeState,
    style: HazeBlurStyle = HazeBlurStyle {},
    performanceMode: HazePerformanceMode = HazePerformanceMode.Performance,
): Modifier = hazeBlur(
    input = HazeInput.Sources(state),
    style = style,
    performanceMode = performanceMode,
)

/** Static translucent panel material: no captured source and no blur pass. */
fun Modifier.translucentMask(fill: Color, alpha: Float = 0.90f): Modifier {
    val top = fill.copy(alpha = (fill.alpha * alpha).coerceIn(0f, 1f))
    val bottom = fill.copy(alpha = (fill.alpha * alpha * 0.94f).coerceIn(0f, 1f))
    return background(Brush.verticalGradient(listOf(top, bottom)))
}

/** The frost of the iOS menu panel: what is behind blurred well past legibility. */
fun menuFrost(fill: Color, alpha: Float = MENU_FROST_ALPHA): HazeBlurStyle = HazeBlurStyle {
    backgroundColor(fill)
    colorEffects(listOf(HazeColorEffect.tint(fill.copy(alpha = alpha))))
    blurRadius(24.dp)
    noiseFactor(0f)
    fallbackColorEffect(HazeColorEffect.tint(fill))
}

/** [menuFrost] blurred live off [state] rather than off a still. */
@Composable
fun Modifier.liveMenuFrost(
    state: HazeState,
    fill: Color,
    alpha: Float = MENU_FROST_ALPHA,
): Modifier {
    val style = remember(fill, alpha) { menuFrost(fill, alpha) }
    return optimizedHazeEffect(
        state = state,
        style = style,
        performanceMode = HazePerformanceMode.Performance,
    )
}

/** How much of the slab covers the frost on the player's drawers and popups. */
const val MENU_FROST_ALPHA = 0.80f

/** The menu panel's charcoal, and the player's — which is dark whatever the theme. */
val MenuFrostDark = Color(0xFF1C1C1E)
