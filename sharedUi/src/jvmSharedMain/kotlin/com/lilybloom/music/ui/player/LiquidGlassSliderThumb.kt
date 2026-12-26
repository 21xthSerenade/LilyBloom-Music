package com.lilybloom.music.ui.player

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

/** Appearance gate for slider glass; flat rendering stays available. */
val LocalLiquidGlassSliderEnabled = staticCompositionLocalOf { false }

enum class LiquidGlassSliderStyle { BAR, THIN, HANDLE }

object LiquidGlassSliderPolicy {
    fun dispersionAlpha(pressedAmount: Float, glassEnabled: Boolean, enabled: Boolean, index: Int): Float {
        if (!glassEnabled || !enabled) return 0f
        return pressedAmount.coerceIn(0f, 1f) * (0.92f - index.coerceIn(0, 6) * 0.075f)
    }

    fun dispersionStartAngle(index: Int): Float = -82f + index.coerceIn(0, 6) * 2.2f
}

private val DispersionColors = listOf(
    Color(0xFFFF5F6D),
    Color(0xFFFFB35C),
    Color(0xFFFFE66D),
    Color(0xFF7CFFB2),
    Color(0xFF5FD4FF),
    Color(0xFF7C8CFF),
    Color(0xFFD28CFF),
)

/** One thumb material for every slider; behavior stays with each control. */
fun DrawScope.drawLiquidGlassSliderThumb(
    center: Offset,
    radius: Float,
    activeColor: Color,
    glassEnabled: Boolean,
    pressedAmount: Float,
    enabled: Boolean = true,
) {
    if (radius <= 0f) return
    val press = pressedAmount.coerceIn(0f, 1f)
    val alpha = if (enabled) 1f else 0.38f
    val frost = activeColor.luminance() <= 0.55f
    val ink = if (frost) Color.Black else Color.White

    drawCircle(
        color = Color.Black.copy(alpha = 0.20f * alpha),
        radius = radius * 1.02f,
        center = center + Offset(0f, radius * 0.12f),
    )
    if (!glassEnabled) {
        drawCircle(color = activeColor.copy(alpha = alpha), radius = radius, center = center)
        return
    }

    val body = Brush.radialGradient(
        colors = listOf(
            Color.White.copy(alpha = (if (frost) 0.90f else 0.46f) * alpha),
            activeColor.copy(alpha = (if (frost) 0.18f else 0.22f) * alpha),
            ink.copy(alpha = (if (frost) 0.10f else 0.08f) * alpha),
        ),
        center = center + Offset(-radius * 0.34f, -radius * 0.38f),
        radius = radius * 1.45f,
    )
    drawCircle(brush = body, radius = radius, center = center)
    drawCircle(
        color = ink.copy(alpha = 0.10f * alpha),
        radius = radius * 0.82f,
        center = center + Offset(radius * 0.10f, radius * 0.14f),
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.White.copy(alpha = (0.62f + 0.24f * press) * alpha),
                Color.Transparent,
            ),
            center = center + Offset(-radius * 0.36f, -radius * 0.42f),
            radius = radius * 0.72f,
        ),
        radius = radius * 0.72f,
        center = center + Offset(-radius * 0.18f, -radius * 0.22f),
    )
    drawArc(
        color = Color.White.copy(alpha = (0.52f + 0.30f * press) * alpha),
        startAngle = -148f,
        sweepAngle = 104f,
        useCenter = false,
        topLeft = center - Offset(radius * 0.92f, radius * 0.92f),
        size = Size(radius * 1.84f, radius * 1.84f),
        style = Stroke(width = 1.15.dp.toPx(), cap = StrokeCap.Round),
    )
    drawArc(
        color = ink.copy(alpha = 0.22f * alpha),
        startAngle = 24f,
        sweepAngle = 118f,
        useCenter = false,
        topLeft = center - Offset(radius * 0.94f, radius * 0.94f),
        size = Size(radius * 1.88f, radius * 1.88f),
        style = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round),
    )
    drawCircle(
        color = ink.copy(alpha = ((if (frost) 0.28f else 0.34f) + 0.22f * press) * alpha),
        radius = radius,
        center = center,
        style = Stroke(width = 0.8.dp.toPx()),
    )

    if (press <= 0.01f || !enabled) return
    // Seven offset edge arcs split the highlight only at the top-right rim.
    DispersionColors.forEachIndexed { index, color ->
        val arcRadius = radius * (0.88f + index * 0.035f)
        drawArc(
            color = color.copy(alpha = LiquidGlassSliderPolicy.dispersionAlpha(press, glassEnabled, enabled, index)),
            startAngle = LiquidGlassSliderPolicy.dispersionStartAngle(index),
            sweepAngle = 64f,
            useCenter = false,
            topLeft = center - Offset(arcRadius, arcRadius),
            size = Size(arcRadius * 2f, arcRadius * 2f),
            style = Stroke(width = 1.25.dp.toPx(), cap = StrokeCap.Round),
            blendMode = BlendMode.Screen,
        )
    }
}

/**
 * Ordinary round thumb for the green non-player sliders. Dark mode is a static white circle. Light mode is a solid
 * thick-white circle with only a smooth radial-gradient outer falloff and no edge stroke.
 * The green bar stays straight underneath, with exact min and max ends.
 * Glass off keeps the knob while idle and goes plain while dragged.
 * Player volume and wavy progress do not use this renderer.
 */
fun DrawScope.drawLiquidGlassRoundThumb(
    center: Offset,
    width: Float,
    height: Float,
    trackThickness: Float,
    filledColor: Color,
    inactiveColor: Color,
    fillStartOffset: Float,
    fillEndOffset: Float,
    frost: Boolean,
    glassEnabled: Boolean,
    pressedAmount: Float,
    enabled: Boolean = true,
    vertical: Boolean = false,
) {
    if (width <= 0f || height <= 0f) return
    val press = pressedAmount.coerceIn(0f, 1f)
    val alpha = if (enabled) 1f else 0.45f
    val glassStrength = if (glassEnabled) 1f else 1f - press
    val radius = minOf(width, height) / 2f
    val radiusX = radius
    val radiusY = radius
    val oval = Path().apply {
        addOval(
            Rect(
                center.x - radiusX,
                center.y - radiusY,
                center.x + radiusX,
                center.y + radiusY,
            ),
        )
    }

    if (frost) {
        // One smooth radial falloff, not stacked rings: the grey stays a
        // hairline outside the solid white knob and fades without steps.
        val haloRadius = radius + 1.1.dp.toPx()
        val haloCenter = center + Offset(0f, radius * 0.03f)
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0f to Color.Transparent,
                    0.84f to Color.Transparent,
                    0.91f to Color(0xFF9AA0A6).copy(alpha = 0.14f * alpha),
                    0.97f to Color(0xFF9AA0A6).copy(alpha = 0.04f * alpha),
                    1f to Color.Transparent,
                ),
                center = haloCenter,
                radius = haloRadius,
            ),
            radius = haloRadius,
            center = haloCenter,
        )
    } else {
        drawOval(
            color = Color.Black.copy(alpha = 0.26f * alpha),
            topLeft = Offset(center.x - radiusX, center.y - radiusY + radius * 0.14f),
            size = Size(radiusX * 2f, radiusY * 2f),
        )
    }
    if (!glassEnabled && press > 0.01f) {
        drawCircle(
            color = (if (frost) Color.White else Color(0xFF242428))
                .copy(alpha = press * alpha),
            radius = radius,
            center = center,
        )
    }
    if (glassStrength > 0.01f) {
        val effectAlpha = alpha * glassStrength
        drawPath(
            path = oval,
            color = Color.White.copy(alpha = effectAlpha),
        )
    }
    if (!frost) {
        drawPath(
            path = oval,
            color = Color.White.copy(alpha = 0.35f * alpha),
            style = Stroke(width = 0.8.dp.toPx()),
        )
    }
}
