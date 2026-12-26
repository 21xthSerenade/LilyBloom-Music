package com.lilybloom.music.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateColorAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.draw.drawWithCache
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.lilybloom.music.R
import com.lilybloom.music.data.settings.AppFont
import com.lilybloom.music.data.settings.ThemeMode

/** The chrome backdrop's colours: brand teal [LilyTeal] (#39C5BB) into purple. */
fun lilyBackdropColors(darkTheme: Boolean): List<Color> =
    if (darkTheme) listOf(Color.Black, Color.Black) else listOf(Color.White, Color.White)

/** Subtle drifting gradients over a plain base: AMOLED black in dark theme, white in light. */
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
    var drift by remember { mutableFloatStateOf(0.5f) }
    val driftDirection = remember { floatArrayOf(1f) }
    LaunchedEffect(animated) {
        if (!animated) return@LaunchedEffect
        while (true) {
            delay(DRIFT_STEP_MS)
            var next = drift + driftDirection[0] / DRIFT_STEPS
            if (next >= 1f) {
                next = 1f
                driftDirection[0] = -1f
            } else if (next <= 0f) {
                next = 0f
                driftDirection[0] = 1f
            }
            drift = next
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
        val blobBrushes = arrayOfNulls<Brush>(DRIFT_BLOBS.size / 5)
        val blobBrushKeys = arrayOfNulls<Pair<Color, Float>>(DRIFT_BLOBS.size / 5)
        onDrawBehind {
            drawRect(if (darkTheme) Color.Black else Color.White)
            val baseAlpha = if (darkTheme) 0.26f else 0.22f
            val at = drift
            var i = 0
            while (i < DRIFT_BLOBS.size) {
                val angle = DRIFT_BLOBS[i + 3] + at * 6.28318f
                val center = Offset(
                    x = (DRIFT_BLOBS[i] + kotlin.math.cos(angle) * DRIFT_BLOBS[i + 4]) * size.width,
                    y = (DRIFT_BLOBS[i + 1] + kotlin.math.sin(angle) * DRIFT_BLOBS[i + 4]) * size.height,
                )
                val radius = DRIFT_BLOBS[i + 2] * size.minDimension
                val blob = i / 5
                val color = blobColors[blob % blobColors.size].value
                val key = color to baseAlpha
                val brush = if (blobBrushKeys[blob] == key) {
                    blobBrushes[blob]!!
                } else {
                    Brush.radialGradient(
                        colors = listOf(color.copy(alpha = baseAlpha), color.copy(alpha = 0f)),
                        center = Offset.Zero,
                        radius = 1f,
                    ).also {
                        blobBrushes[blob] = it
                        blobBrushKeys[blob] = key
                    }
                }
                withTransform({
                    translate(center.x, center.y)
                    scale(radius, radius, pivot = Offset.Zero)
                }) {
                    drawCircle(brush = brush, radius = 1f, center = Offset.Zero)
                }
                i += 5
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

/** Drift steps per half cycle. */
private const val DRIFT_STEPS = 96f
private const val DRIFT_STEP_MS = 375L

/** A handful of large, soft aurora blobs anchored near the edges. */
private val DRIFT_BLOBS = floatArrayOf(
    -0.08f, 0.04f, 0.62f, 0f, 0.035f,
    1.06f, 0.22f, 0.58f, 1.7f, 0.03f,
    0.96f, 0.86f, 0.66f, 3.1f, 0.035f,
    0.02f, 0.94f, 0.54f, 4.4f, 0.03f,
    0.52f, -0.14f, 0.48f, 2.3f, 0.025f,
)

private val DRIFT_PALETTE = arrayOf(
    Color(0xFF8E8E93), Color(0xFF636366), Color(0xFFAEAEB2), Color(0xFF8E8E93), Color(0xFF636366),
)

/** Plain AMOLED black / white backdrop with subtle drifting gradients. */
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
