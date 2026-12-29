package com.lilybloom.music.ui.onboarding

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import kotlin.math.cos
import kotlin.math.sin
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.settings.AppSettings

private data class CloudPuff(
    val x: Float,
    val y: Float,
    val radius: Float,
    val color: Color,
    val alpha: Float,
    val phase: Float,
)

/** Dark corner clouds drifting over black; the centre stays almost entirely black. */
@Composable
internal fun Modifier.onboardingCloudBackground(): Modifier {
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val drift = remember { Animatable(0.5f) }
    LaunchedEffect(reduceAnimation) {
        if (reduceAnimation) {
            drift.snapTo(0.5f)
            return@LaunchedEffect
        }
        while (true) {
            drift.animateTo(
                targetValue = if (drift.value < 0.5f) 1f else 0f,
                animationSpec = tween(durationMillis = 18_000, easing = LinearEasing),
            )
        }
    }
    val progress = drift.value
    return drawWithCache {
        val grain = cloudGrainPoints()
        onDrawBehind {
            drawRect(Color.Black)
            val angle = progress * 6.28318f
            CLOUD_PUFFS.forEach { puff ->
                val center = Offset(
                    x = (puff.x + cos(angle + puff.phase) * 0.055f) * size.width,
                    y = (puff.y + sin(angle * 0.82f + puff.phase) * 0.042f) * size.height,
                )
                val radius = puff.radius * size.minDimension
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            puff.color.copy(alpha = puff.alpha),
                            puff.color.copy(alpha = puff.alpha * 0.42f),
                            Color.Transparent,
                        ),
                        center = center,
                        radius = radius,
                    ),
                    radius = radius,
                    center = center,
                )
            }
            // A barely visible indigo veil keeps the middle from feeling flat.
            val veilCenter = Offset(
                x = (0.50f + cos(angle * 0.6f) * 0.08f) * size.width,
                y = (0.48f + sin(angle * 0.5f) * 0.06f) * size.height,
            )
            val veilRadius = size.minDimension * 0.72f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF2A174D).copy(alpha = 0.10f),
                        Color.Transparent,
                    ),
                    center = veilCenter,
                    radius = veilRadius,
                ),
                radius = veilRadius,
                center = veilCenter,
            )
            drawPoints(
                points = grain.map { Offset(it.x * size.width, it.y * size.height) },
                pointMode = PointMode.Points,
                color = Color.White.copy(alpha = 0.028f),
                strokeWidth = 1.2f,
                cap = StrokeCap.Square,
            )
        }
    }
}

private fun cloudGrainPoints(): List<Offset> {
    var seed = 0x2545F491
    fun next(): Float {
        seed = seed * 1103515245 + 12345
        return ((seed ushr 16) and 0x7FFF) / 32768f
    }
    return List(650) { Offset(next(), next()) }
}

private val CLOUD_PUFFS = listOf(
    // Magenta, top left.
    CloudPuff(-0.10f, -0.04f, 0.72f, Color(0xFF7A073D), 0.52f, 0f),
    CloudPuff(0.08f, 0.10f, 0.48f, Color(0xFF5C0A35), 0.34f, 1.1f),
    CloudPuff(-0.16f, 0.22f, 0.42f, Color(0xFF8A123F), 0.26f, 2.2f),
    // Indigo, top right.
    CloudPuff(1.10f, -0.03f, 0.76f, Color(0xFF29127A), 0.54f, 1.8f),
    CloudPuff(0.92f, 0.12f, 0.50f, Color(0xFF1D1A6E), 0.34f, 2.9f),
    CloudPuff(1.16f, 0.24f, 0.44f, Color(0xFF3A1470), 0.25f, 4f),
    // Teal, bottom left.
    CloudPuff(-0.08f, 1.06f, 0.74f, Color(0xFF00524D), 0.50f, 3.4f),
    CloudPuff(0.10f, 0.90f, 0.48f, Color(0xFF063F4A), 0.32f, 4.5f),
    CloudPuff(-0.18f, 0.78f, 0.42f, Color(0xFF07584A), 0.24f, 5.6f),
    // Amber, bottom right.
    CloudPuff(1.09f, 1.05f, 0.78f, Color(0xFF7A2903), 0.52f, 5f),
    CloudPuff(0.91f, 0.90f, 0.50f, Color(0xFF652006), 0.33f, 6.1f),
    CloudPuff(1.17f, 0.76f, 0.44f, Color(0xFF7A3510), 0.24f, 0.7f),
)
