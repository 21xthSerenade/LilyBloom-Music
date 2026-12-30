package com.lilybloom.music.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateColorAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform

/** The chrome backdrop's colours: brand teal [LilyTeal] (#39C5BB) into purple. */
fun lilyBackdropColors(darkTheme: Boolean): List<Color> =
    if (darkTheme) listOf(Color.Black, Color.Black) else listOf(Color.White, Color.White)

/** Artwork-coloured cloud drift over black in dark theme, white in light. */
@Composable
fun Modifier.lilyGradientBackground(
    darkTheme: Boolean,
    animated: Boolean = true,
    songColors: List<Color> = emptyList(),
): Modifier {
    val blobColors: List<State<Color>> = DRIFT_PALETTE.indices.map { index ->
        val crossfade = animateColorAsState(
            targetValue = songColors.getOrNull(index % songColors.size.coerceAtLeast(1))
                ?: DRIFT_PALETTE[index],
            animationSpec = if (animated) tween(durationMillis = 4_000) else snap(),
            label = "lilyAuroraSongColor$index",
        )
        remember(crossfade) { derivedStateOf { crossfade.value.quantized() } }
    }
    val grain = remember { grainPoints() }
    val drift = remember { Animatable(0.5f) }
    val shownDrift = remember(drift) {
        derivedStateOf { (drift.value * DRIFT_STEPS).toInt() / DRIFT_STEPS }
    }
    LaunchedEffect(animated) {
        if (!animated) {
            drift.snapTo(0.5f)
            return@LaunchedEffect
        }
        while (true) {
            drift.animateTo(
                targetValue = if (drift.value < 0.5f) 1f else 0f,
                animationSpec = tween(durationMillis = CLOUD_DRIFT_MS, easing = LinearEasing),
            )
        }
    }
    return this.drawWithCache {
        val grainBuckets = Array(GRAIN_ALPHA_STEPS) { mutableListOf<Offset>() }
        var g = 0
        while (g < grain.size) {
            val bucket = ((grain[g + 2] - 0.4f) / 0.6f * GRAIN_ALPHA_STEPS)
                .toInt().coerceIn(0, GRAIN_ALPHA_STEPS - 1)
            grainBuckets[bucket].add(Offset(grain[g] * size.width, grain[g + 1] * size.height))
            g += 3
        }
        val puffBrushes = mutableMapOf<Pair<Color, Float>, Brush>()
        onDrawBehind {
            drawRect(if (darkTheme) Color.Black else Color.White)
            val baseAlpha = if (darkTheme) 0.34f else 0.26f
            val angle = shownDrift.value * 6.28318f
            CLOUD_ANCHORS.forEachIndexed { anchorIndex, anchor ->
                val color = blobColors[anchorIndex % blobColors.size].value
                CLOUD_PUFFS.forEach { puff ->
                    val phase = anchor.phase + puff.phase
                    val center = Offset(
                        x = (anchor.x + puff.x +
                            kotlin.math.cos(angle + phase) * puff.travelX) * size.width,
                        y = (anchor.y + puff.y +
                            kotlin.math.sin(angle * 0.82f + phase) * puff.travelY) * size.height,
                    )
                    val radius = anchor.radius * puff.radius * size.minDimension
                    val alpha = baseAlpha * puff.alpha
                    val brush = puffBrushes.getOrPut(color to alpha) {
                        Brush.radialGradient(
                            colors = listOf(
                                color.copy(alpha = alpha),
                                color.copy(alpha = alpha * 0.42f),
                                color.copy(alpha = 0f),
                            ),
                            center = Offset.Zero,
                            radius = 1f,
                        )
                    }
                    withTransform({
                        translate(center.x, center.y)
                        scale(radius, radius, pivot = Offset.Zero)
                    }) {
                        drawCircle(brush = brush, radius = 1f, center = Offset.Zero)
                    }
                }
            }
            val grainColor = if (darkTheme) Color.White else Color.Black
            val grainAlpha = if (darkTheme) 0.045f else 0.035f
            for (bucket in grainBuckets.indices) {
                val strength = 0.4f + 0.6f * (bucket + 0.5f) / GRAIN_ALPHA_STEPS
                drawPoints(
                    points = grainBuckets[bucket],
                    pointMode = PointMode.Points,
                    color = grainColor.copy(alpha = grainAlpha * strength),
                    strokeWidth = 1.4f,
                    cap = StrokeCap.Square,
                )
            }
        }
    }
}

/** This colour with each channel rounded to a [COLOR_STEPS]th. */
private fun Color.quantized(): Color {
    fun step(channel: Float) = (channel * COLOR_STEPS).toInt() / COLOR_STEPS
    return Color(red = step(red), green = step(green), blue = step(blue), alpha = alpha)
}

private const val COLOR_STEPS = 24f
private const val GRAIN_ALPHA_STEPS = 4

/** Deterministic fine-grain points: x, y, strength, all in 0..1. */
private fun grainPoints(): FloatArray {
    val count = 900
    val points = FloatArray(count * 3)
    var seed = 0x2545F491
    fun next(): Float {
        seed = seed * 1103515245 + 12345
        return ((seed ushr 16) and 0x7FFF) / 32768f
    }
    var i = 0
    while (i < points.size) {
        points[i] = next(); points[i + 1] = next(); points[i + 2] = 0.4f + next() * 0.6f
        i += 3
    }
    return points
}

/** One balanced pass across the cloud field; it then drifts back. */
private const val CLOUD_DRIFT_MS = 24_000
private const val DRIFT_STEPS = 48f

private data class CloudAnchor(
    val x: Float,
    val y: Float,
    val radius: Float,
    val phase: Float,
)

private data class CloudPuffShape(
    val x: Float,
    val y: Float,
    val radius: Float,
    val alpha: Float,
    val phase: Float,
    val travelX: Float,
    val travelY: Float,
)

/** Large artwork-colour clouds anchored around the edges. */
private val CLOUD_ANCHORS = listOf(
    CloudAnchor(-0.08f, 0.02f, 0.82f, 0f),
    CloudAnchor(1.07f, 0.18f, 0.78f, 1.7f),
    CloudAnchor(0.98f, 0.90f, 0.86f, 3.1f),
    CloudAnchor(0.00f, 0.97f, 0.74f, 4.4f),
    CloudAnchor(0.52f, -0.16f, 0.64f, 2.3f),
)

/** Overlapping puffs break each anchor into a cloud instead of one round blob. */
private val CLOUD_PUFFS = listOf(
    CloudPuffShape(0f, 0f, 1f, 1f, 0f, 0.055f, 0.040f),
    CloudPuffShape(0.13f, 0.07f, 0.68f, 0.66f, 1.1f, 0.045f, 0.034f),
    CloudPuffShape(-0.12f, 0.11f, 0.58f, 0.50f, 2.2f, 0.038f, 0.030f),
)

private val DRIFT_PALETTE = arrayOf(
    Color(0xFF8E8E93), Color(0xFF636366), Color(0xFFAEAEB2), Color(0xFF8E8E93), Color(0xFF636366),
)

/** Plain black / white backdrop with artwork-coloured cloud drift. */
@Composable
fun LilyGradientBackground(
    darkTheme: Boolean,
    animated: Boolean = true,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .lilyGradientBackground(darkTheme = darkTheme, animated = animated),
    ) { content() }
}
