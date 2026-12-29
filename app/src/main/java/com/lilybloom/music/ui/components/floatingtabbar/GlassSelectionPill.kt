/*
 * The selection pill's motion — the travel spring, the held lift, the
 * acceleration squash and the glass-to-flat hand-off, with their constants —
 * is ported from liquid_glass_easy's LiquidGlassAnimatedNavBar and
 * LiquidGlassLensMotion (pub.dev/packages/liquid_glass_easy, 4.3.4).
 * Copyright (c) 2025 Ahmed Gamil, MIT License.
 *
 * The rendering is LilyBloom Music's own, on the vendored backdrop library: the lens
 * refracts the tab bar's exported glass and its recorded tab row rather than a
 * screen capture.
 */
package com.lilybloom.music.ui.components.floatingtabbar

import android.os.Build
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
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.components.GlassGovernor
import com.lilybloom.music.ui.components.GlassLight
import com.lilybloom.music.ui.components.rememberWeakGlassTier
import com.lilybloom.music.ui.components.backdrop.Backdrop
import com.lilybloom.music.ui.components.backdrop.BackdropEffectScope
import com.lilybloom.music.ui.components.backdrop.backdrops.LayerBackdrop
import com.lilybloom.music.ui.components.backdrop.drawBackdrop
import com.lilybloom.music.ui.components.backdrop.effects.lens
import com.lilybloom.music.ui.components.backdrop.effects.qwea0Lens
import com.lilybloom.music.ui.components.backdrop.highlight.Highlight
import com.lilybloom.music.ui.components.backdrop.shadow.InnerShadow
import com.lilybloom.music.ui.components.backdrop.shadow.Shadow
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
    barGlass: LayerBackdrop,
    tabRow: LayerBackdrop,
    modifier: Modifier,
    // Required: consumers inside the recorded page pass emptyBackdrop();
    // the navbar passes the app backdrop explicitly because it is a
    // sibling outside that recording. Sampling an ancestor recording
    // from inside itself closes a RenderNode cycle.
    pageBackdrop: Backdrop,
    /** Stronger lens with colour fringing and an inner shadow, matched to the recording. */
    recordingLens: Boolean = false,
) {
    val page = pageBackdrop
    val shape = remember { RoundedCornerShape(percent = 50) }
    val glassPerformance by AppSettings.glassPerformance.collectAsStateWithLifecycle()
    val weakTier = rememberWeakGlassTier()
    val backdrop = remember(page, barGlass, tabRow, fillColor, glassPerformance) {
        SelectionPillBackdrop(page, barGlass, tabRow) {
            if (glassPerformance) fillColor
            else fillColor.copy(alpha = fillColor.alpha * (1f - 0.45f * motion.material))
        }
    }
    val shapeLambda = remember(shape) { { shape } }
    val effects: BackdropEffectScope.() -> Unit =
        remember(glassPerformance, weakTier, recordingLens) {
            {
                if (!glassPerformance &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                ) {
                    if (recordingLens) {
                        lens(
                            refractionHeight = 14.dp.toPx() * motion.material,
                            refractionAmount = 19.5f.dp.toPx() * motion.material,
                            chromaticAberration = !weakTier,
                        )
                    } else qwea0Lens(
                        bevel = LENS_HEIGHT.toPx(),
                        refract = LENS_AMOUNT.toPx() * motion.material,
                        // Use the same governor-controlled dispersion as the app's
                        // other QWEA0 glass surfaces; zero here removed the spectral rim.
                        dispersion = GlassGovernor.dispersion() * (if (weakTier) 0.5f else 1f) * motion.material,
                        lightDir = GlassLight.dir,
                        specStrength = 1.2f * motion.material,
                        adaptiveTint = false,
                        dimAmount = 0f,
                        press = motion.material,
                        touch = Offset.Zero,
                        mergeCenter = Offset.Zero,
                        mergeSize = Size.Zero,
                        mergeRadius = 0f,
                        blendK = 0f,
                    )
                }
            }
        }
    val highlight = remember {
        {
            val alpha = motion.material * rimOf(motion.glassPresence)
            if (alpha > 0f) Highlight.Default.copy(alpha = alpha) else null
        }
    }
    val shadow = remember {
        {
            val alpha = motion.material * rimOf(motion.glassPresence)
            if (alpha > 0f) PILL_SHADOW.copy(alpha = alpha) else null
        }
    }
    val innerShadow = remember {
        {
            val m = motion.material
            if (m > 0.01f) InnerShadow(radius = 8.dp * m, alpha = m) else null
        }
    }
    val lightTheme = MaterialTheme.colorScheme.surface.luminance() > 0.5f
    Box(
        modifier.drawBackdrop(
            backdrop = backdrop,
            shape = shapeLambda,
            effects = effects,
            highlight = highlight,
            shadow = shadow,
            innerShadow = if (recordingLens) innerShadow else null,
            backdropScale = 1f,
            recordEveryDraw = !motion.isFlat,
        ),
    ) {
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

private val LENS_HEIGHT = 12.dp
private val LENS_AMOUNT = 18.dp

private val PILL_SHADOW = Shadow(
    radius = 12.dp,
    offset = DpOffset(0.dp, 2.dp),
    color = Color.Black.copy(alpha = 0.3f),
)

/** What the pill refracts, bottom to top: the page, the bar's glass, the selection fill. */
private class SelectionPillBackdrop(
    private val page: Backdrop,
    private val bar: Backdrop,
    private val tabs: Backdrop,
    private val fill: () -> Color,
) : Backdrop {

    override val isCoordinatesDependent: Boolean = true

    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?,
    ) {
        with(page) { drawBackdrop(density, coordinates, layerBlock) }
        with(bar) { drawBackdrop(density, coordinates, layerBlock) }
        val color = fill()
        if (color.alpha > 0f) {
            drawRect(
                color = color,
                topLeft = Offset(-size.width, -size.height),
                size = Size(size.width * 3, size.height * 3),
            )
        }
        with(tabs) { drawBackdrop(density, coordinates, layerBlock) }
    }
}
