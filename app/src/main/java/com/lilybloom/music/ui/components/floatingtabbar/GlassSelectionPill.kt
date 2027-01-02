/*
 * The selection pill's motion — the travel spring, the held lift, the
 * acceleration squash and the glass-to-flat hand-off, with their constants —
 * is ported from liquid_glass_easy's LiquidGlassAnimatedNavBar and
 * LiquidGlassLensMotion (pub.dev/packages/liquid_glass_easy, 4.3.4).
 * Copyright (c) 2025 Ahmed Gamil, MIT License.
 *
 * The rendering is LilyBloom Music's own, on Prismal: the lens refracts the
 * page, the bar's glass and its recorded tab row rather than a screen capture.
 */
package com.lilybloom.music.ui.components.floatingtabbar

import com.styropyr0.prismal.drawPrismalGlass
import com.styropyr0.prismal.effects.prismalLens

import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.components.rememberGlassThermalLevel
import com.lilybloom.music.ui.performance.GlassThermalLevel
import kotlin.math.roundToInt

/** How much taller than the bar the pill stands while it is lifted. */
internal val PILL_GROW_HEIGHT = 9.dp

/** Places a pill-sized child centred on [center] at [size]. */
internal fun Modifier.pillPlacement(center: () -> Offset, size: () -> Size): Modifier =
    layout { measurable, constraints ->
        val s = size()
        val w = s.width.roundToInt().coerceAtLeast(1)
        val h = s.height.roundToInt().coerceAtLeast(1)
        val placeable = measurable.measure(Constraints.fixed(w, h))
        layout(constraints.minWidth, constraints.minHeight) {
            val c = center()
            placeable.place((c.x - w / 2f).roundToInt(), (c.y - h / 2f).roundToInt())
        }
    }

/** The flat pill: a fill and nothing else. */
@Composable
internal fun FlatSelectionPill(
    color: Color,
    modifier: Modifier,
) {
    val shape = remember { RoundedCornerShape(percent = 50) }
    Box(modifier.background(color, shape))
}

/** The lifted pill: a lens over the tab bar that refracts the bar's own glass and its tab. */
@Composable
internal fun GlassSelectionPill(
    motion: GlassPillMotion,
    fillColor: Color,
    barGlass: com.styropyr0.prismal.sources.PrismalGlassLayer,
    tabRow: com.styropyr0.prismal.sources.PrismalGlassLayer,
    modifier: Modifier,
    // Required: consumers inside the recorded page pass emptyGlassSource().
    pageBackdrop: com.styropyr0.prismal.PrismalBackdrop,
    /** Stronger lens with colour fringing and an inner shadow, matched to the recording. */
    recordingLens: Boolean = false,
) {
    val shape = remember { RoundedCornerShape(percent = 50) }
    val glassPerformanceSetting by AppSettings.glassPerformance.collectAsStateWithLifecycle()
    val thermalLevel = rememberGlassThermalLevel()
    // Hot flattens the pill exactly like the glass-performance setting;
    // Warm keeps the lens at half refraction. Cool changes nothing.
    val glassPerformance = glassPerformanceSetting ||
        thermalLevel == GlassThermalLevel.Hot
    val warmScale = if (thermalLevel == GlassThermalLevel.Warm) 0.5f else 1f
    val fill = if (glassPerformance) fillColor
        else fillColor.copy(alpha = fillColor.alpha * (1f - 0.45f * motion.material))
    val fillSource = com.styropyr0.prismal.sources.rememberPrismalCanvasSource {
        if (fill.alpha > 0f) drawRect(fill)
    }
    val backdrop = com.styropyr0.prismal.sources.rememberPrismalMergedSource(
        pageBackdrop, barGlass, fillSource, tabRow,
    )
    val lightTheme = MaterialTheme.colorScheme.surface.luminance() > 0.5f
    val density = androidx.compose.ui.platform.LocalDensity.current
    Box(
        modifier.then(
            if (glassPerformance) {
                Modifier
            } else {
                Modifier.drawPrismalGlass(
                    backdrop = backdrop,
                    shape = { shape },
                    effects = {
                        prismalLens(
                            refractionHeight = with(density) {
                                (if (recordingLens) 20.dp else LENS_HEIGHT).toPx()
                            } * motion.material * warmScale,
                            refractionAmount = with(density) {
                                (if (recordingLens) 24.dp else LENS_AMOUNT).toPx()
                            } * motion.material * warmScale,
                            depthEffect = true,
                            chromaticAberration = 1.2f * warmScale,
                        )
                    },
                    specular = {
                        val alpha = motion.material * rimOf(motion.glassPresence)
                        if (alpha > 0f) {
                            com.styropyr0.prismal.specular.PrismalSpecular.Default.copy(alpha = alpha)
                        } else {
                            null
                        }
                    },
                    depthShadow = {
                        val alpha = motion.material * rimOf(motion.glassPresence)
                        if (alpha > 0f) {
                            com.styropyr0.prismal.depth.PrismalDepthShadow(alpha = alpha)
                        } else {
                            null
                        }
                    },
                    depthInset = if (recordingLens) {
                        {
                            val m = motion.material
                            if (m > 0.01f) {
                                com.styropyr0.prismal.depth.PrismalDepthInset(
                                    radius = 8.dp * m,
                                    alpha = m,
                                )
                            } else {
                                null
                            }
                        }
                    } else {
                        null
                    },
                )
            },
        )    ) {
        Canvas(Modifier.fillMaxSize()) {
            val material = motion.material.coerceIn(0f, 1f)
            if (material <= 0.01f) return@Canvas
            val radius = size.height / 2f
            // Light mode frosts the bubble; dark mode stays clear glass.
            drawRoundRect(
                color = if (lightTheme) {
                    Color.White.copy(alpha = 0.34f * material)
                } else {
                    Color.White.copy(alpha = 0.12f * material)
                },
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius, radius),
            )
            // Neutral hairline only: spectrum belongs to the lens
            // refraction above, never to a decorative rainbow stroke.
            drawRoundRect(
                color = if (lightTheme) {
                    Color.Black.copy(alpha = 0.14f * material)
                } else {
                    Color.White.copy(alpha = 0.22f * material)
                },
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius, radius),
                style = Stroke(width = 1.dp.toPx()),
            )
        }
    }
}

/** The rim and its shadow are gone by the time the hand-off is 55% through. */
private fun rimOf(presence: Float): Float = ((presence - 0.45f) / 0.55f).coerceIn(0f, 1f)

private val LENS_HEIGHT = 24.dp
private val LENS_AMOUNT = 36.dp
