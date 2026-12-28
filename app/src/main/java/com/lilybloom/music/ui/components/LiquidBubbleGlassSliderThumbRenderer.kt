package com.lilybloom.music.ui.components

import android.os.Build
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.components.backdrop.Backdrop
import com.lilybloom.music.ui.components.backdrop.BackdropEffectScope
import com.lilybloom.music.ui.components.backdrop.backdrops.emptyBackdrop
import com.lilybloom.music.ui.components.backdrop.drawBackdrop
import com.lilybloom.music.ui.components.backdrop.effects.qwea0Lens
import com.lilybloom.music.ui.components.backdrop.highlight.Highlight
import com.lilybloom.music.ui.components.backdrop.shadow.Shadow
import com.lilybloom.music.ui.player.LiquidBubbleGlassSliderInteraction
import com.lilybloom.music.ui.player.LocalLiquidGlassSliderEnabled
import com.lilybloom.music.ui.player.drawPlainSliderKnob
import com.lilybloom.music.ui.rememberIsForeground

/**
 * The slider track's own backdrop, provided by LiquidBubbleSlider. The thumb
 * must never sample LocalAppBackdrop: the page recording that backdrop is an
 * ancestor of every slider, so sampling it closes a RenderNode cycle and
 * force-closes on press. The track is a sibling, so it is safe to refract.
 */
internal val LocalSliderTrackBackdrop = compositionLocalOf<Backdrop?> { null }

/**
 * Android-only thumb renderer. The shared slider owns gesture/value geometry;
 * this component owns only the short-lived material/optics animation.
 */
@Composable
internal fun LiquidBubbleGlassSliderThumbRenderer(
    modifier: Modifier,
    interaction: LiquidBubbleGlassSliderInteraction,
) {
    val glassEnabled = LocalLiquidGlassEnabled.current && LocalLiquidGlassSliderEnabled.current
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val glassPerformance by AppSettings.glassPerformance.collectAsStateWithLifecycle()
    val weakTier = rememberWeakGlassTier()
    val canUseGlass = glassEnabled && interaction.enabled && !reduceDynamicBlur &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    // The animation remains alive briefly after release, then returns to the
    // exact plain thumb. The measured slot never changes size.
    val press by animateFloatAsState(
        targetValue = if (canUseGlass && interaction.isPressed) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (interaction.isPressed) 105 else 145,
            easing = FastOutSlowInEasing,
        ),
        label = "liquidGlassSliderThumbPress",
    )

    val lightTheme = interaction.lightTheme
    val backdrop = LocalSliderTrackBackdrop.current ?: emptyBackdrop()
    val context = LocalContext.current
    val foreground = rememberIsForeground()
    val runtimeShaderAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val dynamicLensActive = canUseGlass && !glassPerformance && runtimeShaderAvailable &&
        press > 0.01f && foreground

    // The gravity sensor and frame governor run only during the interactive
    // lens state, never while every slider is idle.
    DisposableEffect(context, dynamicLensActive) {
        if (dynamicLensActive) {
            GlassGovernor.surfaceEntered(context)
            GlassLight.entered(context)
        }
        onDispose {
            if (dynamicLensActive) {
                GlassLight.left()
                GlassGovernor.surfaceLeft()
            }
        }
    }

    if (!canUseGlass || press <= 0.01f) {
        Canvas(modifier) {
            drawPlainSliderKnob(
                center = Offset(size.width / 2f, size.height / 2f),
                radius = size.minDimension / 2f,
                lightTheme = lightTheme,
                enabled = interaction.enabled,
            )
        }
        return
    }

    val shape = remember { RoundedCornerShape(percent = 50) }
    val shapeLambda = remember(shape) { { shape } }
    val quality = GlassGovernor.quality
    val dispersion = when {
        quality <= 0 -> 0f
        weakTier -> GlassGovernor.dispersion() * 1.5f
        else -> GlassGovernor.dispersion() * 3f
    }
    val backdropScale = when {
        glassPerformance -> 0.65f
        weakTier -> 0.70f
        quality <= 0 -> 0.62f
        quality == 1 -> 0.82f
        else -> 1f
    }
    val recordCadenceMs = when {
        weakTier -> 48L
        quality <= 0 -> 64L
        quality == 1 -> 32L
        else -> 16L
    }
    val glassAlpha = if (lightTheme) 0.38f else 0.10f
    val effects: BackdropEffectScope.() -> Unit = {
        if (runtimeShaderAvailable && !glassPerformance) {
            qwea0Lens(
                // Lens dimensions follow the thumb's live size, keeping the
                // bevel proportional on different display densities.
                bevel = size.minDimension * 0.32f * press,
                refract = 4.5.dp.toPx() * press,
                dispersion = dispersion,
                lightDir = GlassLight.dir,
                specStrength = (if (weakTier) 0.8f else 1.05f) * press,
                adaptiveTint = false,
                dimAmount = 0f,
                press = press,
                touch = Offset.Zero,
                mergeCenter = Offset.Zero,
                mergeSize = androidx.compose.ui.geometry.Size.Zero,
                mergeRadius = 0f,
                blendK = 0f,
            )
        }
    }
    val highlight = remember(press) {
        { if (press > 0.01f) Highlight.Default.copy(alpha = press) else null }
    }
    val shadow = remember(press) {
        {
            if (press > 0.01f) {
                Shadow(
                    radius = 5.dp,
                    offset = androidx.compose.ui.unit.DpOffset(0.dp, 1.dp),
                    color = Color.Black.copy(alpha = 0.24f),
                    alpha = press,
                )
            } else {
                null
            }
        }
    }

    val pillWidth = 18.dp + 10.dp * press
    val pillHeight = 18.dp + 5.dp * press
    // Overflow layout: the capsule grows past the measured 18dp
    // slot without changing Material3 touch mapping.
    Box(
        modifier.layout { measurable, constraints ->
            val placeable = measurable.measure(
                constraints.copy(minWidth = 0, maxWidth = Int.MAX_VALUE, minHeight = 0, maxHeight = Int.MAX_VALUE),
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
        Box(
            modifier = Modifier
                .width(pillWidth)
                .height(pillHeight)
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = shapeLambda,
                    effects = effects,
                    highlight = highlight,
                    shadow = shadow,
                    backdropScale = backdropScale,
                    recordEveryDraw = dynamicLensActive,
                    minRecordIntervalMs = recordCadenceMs,
                ),
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val radius = CornerRadius(size.height / 2f, size.height / 2f)
                drawRoundRect(
                    color = Color.White.copy(alpha = glassAlpha * press),
                    cornerRadius = radius,
                )
                drawRoundRect(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            Color(0xFFFF5F6D), Color(0xFFFFC371), Color(0xFF7CFF6B),
                            Color(0xFF4DD8FF), Color(0xFF7B61FF), Color(0xFFFF5F6D),
                        ),
                        center = Offset(size.width / 2f, size.height / 2f),
                    ),
                    alpha = 0.85f * press,
                    cornerRadius = radius,
                    style = Stroke(width = 1.25.dp.toPx()),
                )
            }
        }
    }
}
