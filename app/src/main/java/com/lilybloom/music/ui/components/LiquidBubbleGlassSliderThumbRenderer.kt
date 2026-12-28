package com.lilybloom.music.ui.components

import android.os.Build
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.DpOffset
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
import com.lilybloom.music.ui.player.LiquidGlassSliderStyle
import com.lilybloom.music.ui.player.LocalLiquidGlassSliderEnabled
import com.lilybloom.music.ui.rememberIsForeground
import kotlin.math.abs

/**
 * Sibling-safe slider context provided by LiquidBubbleSlider. The thumb
 * must never sample LocalAppBackdrop: the page recording that backdrop is
 * an ancestor of every slider, so sampling it closes a RenderNode cycle.
 */
internal val LocalSliderTrackBackdrop = compositionLocalOf<Backdrop?> { null }

/**
 * Settings/Studio thumb only. Idle is a white capsule; press and drag
 * deform that same capsule into liquid glass. Player seek and volume use
 * ThinSlider and never enter this renderer.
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
    val press by animateFloatAsState(
        targetValue = if (canUseGlass && interaction.isPressed) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (interaction.isPressed) 105 else 145,
            easing = FastOutSlowInEasing,
        ),
        label = "liquidGlassSliderThumbPress",
    )
    val direction by animateFloatAsState(
        targetValue = if (interaction.isPressed) {
            interaction.dragDirection.coerceIn(-1f, 1f)
        } else {
            0f
        },
        animationSpec = tween(durationMillis = 90, easing = FastOutSlowInEasing),
        label = "liquidGlassSliderThumbDirection",
    )
    val lightTheme = interaction.lightTheme
    val backdrop = LocalSliderTrackBackdrop.current ?: emptyBackdrop()
    val context = LocalContext.current
    val foreground = rememberIsForeground()
    val runtimeShaderAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val dynamicLensActive = canUseGlass && !glassPerformance && runtimeShaderAvailable &&
        press > 0.01f && foreground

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

    val idleWidth = when (interaction.style) {
        LiquidGlassSliderStyle.THIN -> 22.dp
        LiquidGlassSliderStyle.BAR,
        LiquidGlassSliderStyle.HANDLE -> 26.dp
    }
    val idleHeight = when (interaction.style) {
        LiquidGlassSliderStyle.HANDLE -> 18.dp
        LiquidGlassSliderStyle.BAR,
        LiquidGlassSliderStyle.THIN -> 16.dp
    }
    val dragAmount = abs(direction)
    val thumbWidth = idleWidth + (6f + 4f * dragAmount).dp * press
    val thumbHeight = idleHeight + (5f - 2f * dragAmount).dp * press
    var centerShift = 2.5f * direction * press
    if (interaction.fraction <= 0.001f) centerShift = centerShift.coerceAtLeast(0f)
    if (interaction.fraction >= 0.999f) centerShift = centerShift.coerceAtMost(0f)

    val shape = remember { RoundedCornerShape(percent = 50) }
    val shapeLambda = remember(shape) { { shape } }
    val quality = GlassGovernor.quality
    val dispersion = when {
        quality <= 0 -> 0f
        weakTier -> GlassGovernor.dispersion() * 0.5f
        else -> GlassGovernor.dispersion()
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
                bevel = size.minDimension * 0.32f * press,
                refract = 4.5.dp.toPx() * press,
                dispersion = dispersion * press,
                lightDir = GlassLight.dir,
                specStrength = (if (weakTier) 0.8f else 1.05f) * press,
                adaptiveTint = false,
                dimAmount = 0f,
                press = press,
                touch = Offset.Zero,
                mergeCenter = Offset.Zero,
                mergeSize = Size.Zero,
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
                    offset = DpOffset(0.dp, 1.dp),
                    color = Color.Black.copy(alpha = 0.24f),
                    alpha = press,
                )
            } else {
                null
            }
        }
    }

    // Overflow layout: the capsule is wider than the measured 18dp slot
    // in every state, without changing Material3 touch mapping.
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
        val capsuleModifier = Modifier
            .offset(x = centerShift.dp)
            .width(thumbWidth)
            .height(thumbHeight)
        Box(
            modifier = if (canUseGlass && press > 0.01f) {
                capsuleModifier.drawBackdrop(
                    backdrop = backdrop,
                    shape = shapeLambda,
                    effects = effects,
                    highlight = highlight,
                    shadow = shadow,
                    backdropScale = backdropScale,
                    recordEveryDraw = dynamicLensActive,
                    minRecordIntervalMs = recordCadenceMs,
                )
            } else {
                capsuleModifier
            },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val radius = CornerRadius(size.height / 2f, size.height / 2f)
                val enabledAlpha = if (interaction.enabled) 1f else 0.45f
                if (press <= 0.01f) {
                    drawRoundRect(
                        color = Color.Black.copy(alpha = 0.16f * enabledAlpha),
                        topLeft = Offset(0f, 1.5.dp.toPx()),
                        size = Size(size.width, size.height - 1.5.dp.toPx()),
                        cornerRadius = radius,
                    )
                }
                val whiteAlpha = ((1f - press) * 0.98f + glassAlpha * press) * enabledAlpha
                drawRoundRect(
                    color = Color.White.copy(alpha = whiteAlpha),
                    cornerRadius = radius,
                )
                // Neutral hairline only. Spectrum comes from the lens;
                // when the lens is unavailable there is no rainbow fake.
                drawRoundRect(
                    color = if (lightTheme) {
                        Color.Black.copy(alpha = 0.14f * enabledAlpha)
                    } else {
                        Color.White.copy(alpha = 0.22f * enabledAlpha)
                    },
                    cornerRadius = radius,
                    style = Stroke(width = 1.dp.toPx()),
                )
            }
        }
    }
}
