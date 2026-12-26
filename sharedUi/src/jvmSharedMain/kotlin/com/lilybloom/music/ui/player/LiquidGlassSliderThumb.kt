package com.lilybloom.music.ui.player

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp

/** Appearance gate for slider glass; flat rendering stays available. */
val LocalLiquidGlassSliderEnabled = staticCompositionLocalOf { false }

enum class LiquidGlassSliderStyle { BAR, THIN, HANDLE }

/**
 * The one plain knob every knob slider wears, static in every state: a white
 * circle in dark mode, and in light mode the same white circle over a smooth
 * grey radial falloff so it stays visible on a light surface. No edge stroke,
 * no shadow, no press or glass variation. Geometry lives in [SliderGeometry];
 * callers pass the centre and radius it prescribes.
 */
fun DrawScope.drawPlainSliderKnob(
    center: Offset,
    radius: Float,
    lightTheme: Boolean,
    enabled: Boolean = true,
) {
    if (radius <= 0f) return
    val alpha = if (enabled) 1f else 0.45f
    if (lightTheme) {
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
    }
    drawCircle(color = Color.White.copy(alpha = alpha), radius = radius, center = center)
}
