package com.lilybloom.music.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.components.backdrop.Backdrop
import com.lilybloom.music.ui.components.backdrop.backdrops.emptyBackdrop
import com.lilybloom.music.ui.components.backdrop.drawBackdrop
import com.lilybloom.music.ui.components.backdrop.effects.blur
import com.lilybloom.music.ui.components.backdrop.effects.lens
import com.lilybloom.music.ui.components.backdrop.highlight.Highlight
import com.lilybloom.music.ui.components.backdrop.isRuntimeShaderSupported
import com.lilybloom.music.ui.components.backdrop.shadow.InnerShadow
import com.lilybloom.music.ui.components.backdrop.shadow.Shadow
import com.lilybloom.music.ui.player.LiquidBubbleGlassSliderInteraction
import com.lilybloom.music.ui.player.LiquidGlassSliderStyle
import com.lilybloom.music.ui.player.LocalLiquidGlassSliderEnabled
import com.lilybloom.music.ui.rememberIsForeground
import kotlin.math.abs
import kotlinx.coroutines.launch

/**
 * Sibling-safe slider context provided by LiquidBubbleSlider. The thumb
 * must never sample LocalAppBackdrop: the page recording that backdrop is
 * an ancestor of every slider, so sampling it closes a RenderNode cycle.
 */
internal val LocalSliderTrackBackdrop = compositionLocalOf<Backdrop?> { null }

/** 40x24 dp grows to 60x36 dp while held. */
private const val PRESSED_SCALE = 1.5f

/** Settings/Studio thumb: solid white at rest, a clear lens while held. */
@Composable
internal fun LiquidBubbleGlassSliderThumbRenderer(
    modifier: Modifier,
    interaction: LiquidBubbleGlassSliderInteraction,
) {
    val glassEnabled = LocalLiquidGlassEnabled.current && LocalLiquidGlassSliderEnabled.current
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val glassPerformance by AppSettings.glassPerformance.collectAsStateWithLifecycle()
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val weakTier = rememberWeakGlassTier()
    // The lens needs AGSL (API 33+). Without it the thumb stays white, so it never vanishes when held.
    val lensAvailable = glassEnabled && interaction.enabled && !reduceDynamicBlur &&
        !glassPerformance && isRuntimeShaderSupported()
    val pressed = interaction.isPressed && interaction.enabled

    val press = remember { Animatable(0f, 0.001f) }
    val growX = remember { Animatable(1f, 0.001f) }
    val growY = remember { Animatable(1f, 0.001f) }
    LaunchedEffect(pressed, reduceAnimation) {
        val glass = if (pressed) 1f else 0f
        val grow = if (pressed && !reduceAnimation) PRESSED_SCALE else 1f
        launch { press.animateTo(glass, spring(1f, 1000f, 0.001f)) }
        launch { growX.animateTo(grow, spring(0.6f, 250f, 0.001f)) }
        launch { growY.animateTo(grow, spring(0.7f, 250f, 0.001f)) }
    }

    // Signed speed in track lengths per second / 10, smoothed by a spring (ratio 0.5, stiffness 300).
    var velocity by remember { mutableFloatStateOf(0f) }
    val fraction by rememberUpdatedState(interaction.fraction)
    LaunchedEffect(pressed) {
        var lastFraction = fraction
        var lastNanos = withFrameNanos { it }
        var rate = 0f
        while (pressed || abs(velocity) > 0.001f || abs(rate) > 0.02f) {
            val now = withFrameNanos { it }
            val dt = ((now - lastNanos) / 1e9f).coerceIn(0.001f, 0.032f)
            val target = if (pressed) (fraction - lastFraction) / dt / 10f else 0f
            rate += (-300f * (velocity - target) - 17.32f * rate) * dt
            velocity += rate * dt
            lastFraction = fraction
            lastNanos = now
        }
        velocity = 0f
    }

    val context = LocalContext.current
    val foreground = rememberIsForeground()
    val showGlass by remember(lensAvailable) {
        derivedStateOf { lensAvailable && press.value > 0.01f }
    }
    val lensActive = showGlass && foreground
    DisposableEffect(context, lensActive) {
        if (lensActive) GlassGovernor.surfaceEntered(context)
        onDispose {
            if (lensActive) GlassGovernor.surfaceLeft()
        }
    }

    val (width, height) = when (interaction.style) {
        LiquidGlassSliderStyle.HANDLE -> 40.dp to 24.dp
        LiquidGlassSliderStyle.BAR -> 26.dp to 16.dp
        LiquidGlassSliderStyle.THIN -> 22.dp to 16.dp
    }
    val backdrop = LocalSliderTrackBackdrop.current ?: emptyBackdrop()
    val shape = remember { RoundedCornerShape(percent = 50) }
    val shapeProvider = remember(shape) { { shape } }
    val shadowAlpha = if (interaction.lightTheme) 0.16f else 0.05f
    val deform: GraphicsLayerScope.() -> Unit = {
        scaleX = growX.value / (1f - (velocity * 0.75f).coerceIn(-0.2f, 0.2f))
        scaleY = growY.value * (1f - (velocity * 0.25f).coerceIn(-0.2f, 0.2f))
    }

    // Overflow layout: the capsule is bigger than the measured 18dp slot,
    // without changing Material3 touch mapping.
    Box(
        modifier.layout { measurable, constraints ->
            val placeable = measurable.measure(
                constraints.copy(
                    minWidth = 0,
                    maxWidth = Int.MAX_VALUE,
                    minHeight = 0,
                    maxHeight = Int.MAX_VALUE,
                ),
            )
            layout(constraints.maxWidth, constraints.maxHeight) {
                placeable.place(
                    (constraints.maxWidth - placeable.width) / 2,
                    (constraints.maxHeight - placeable.height) / 2,
                )
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        if (showGlass) {
            Box(
                Modifier
                    .size(width, height)
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = shapeProvider,
                        effects = {
                            val p = press.value.coerceIn(0f, 1f)
                            blur(8.dp.toPx() * (1f - p))
                            lens(
                                refractionHeight = 10.dp.toPx() * p,
                                refractionAmount = 14.dp.toPx() * p,
                                chromaticAberration = !weakTier,
                            )
                        },
                        highlight = {
                            val base = Highlight.Ambient
                            base.copy(
                                width = base.width / 1.5f,
                                blurRadius = base.blurRadius / 1.5f,
                                alpha = press.value.coerceIn(0f, 1f),
                            )
                        },
                        shadow = { Shadow(radius = 4.dp, color = Color.Black.copy(alpha = shadowAlpha)) },
                        innerShadow = {
                            val p = press.value.coerceIn(0f, 1f)
                            InnerShadow(radius = 4.dp * p, alpha = p)
                        },
                        layerBlock = deform,
                        onDrawSurface = {
                            drawRect(Color.White.copy(alpha = 1f - press.value.coerceIn(0f, 1f)))
                        },
                        recordEveryDraw = true,
                    ),
            )
        } else {
            Box(
                Modifier
                    .size(width, height)
                    .graphicsLayer(deform)
                    .shadow(2.dp, shape, clip = false)
                    .background(Color.White.copy(alpha = if (interaction.enabled) 1f else 0.45f), shape),
            )
        }
    }
}
