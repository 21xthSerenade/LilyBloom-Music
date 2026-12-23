package com.lilybloom.music.windows

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/**
 * Desktop liquid glass, following the mobile specification in
 * app/src/main/java/com/lilybloom/music/ui/components/LiquidGlass.kt.
 *
 * Mobile values copied exactly:
 * - default off (AppSettings.liquidGlass starts false, LocalLiquidGlassEnabled defaults false)
 * - surface tint 0xFFFAFAFA in light theme, 0xFF121212 in dark theme, at 0.4 opacity
 * - backdrop blur radius 8dp
 * - edge hairline 0.5dp, white at 0.10 alpha in dark theme, black at 0.10 in light theme
 * - selected indicator white at 0.14 alpha in dark theme, 0.5 in light theme
 * - fallback (glass off) is the flat surface colour, clean, with no blur and no rim highlight
 *
 * Honest desktop limit: mobile adds a Kyant0-style lens refraction
 * (refractionHeight/refractionAmount from LENS_HEIGHT/LENS_AMOUNT 0.5, LENS_MAX_DP 48)
 * and a saturation vibrancy pass. Compose Desktop has no equivalent refraction
 * effect, so this file does not claim refraction. It renders a shared backdrop
 * blur with the mobile tint, rim and highlight only.
 */

/** Whether liquid glass is turned on. Mirrors mobile LocalLiquidGlassEnabled: default off. */
val LocalLiquidGlassEnabled = staticCompositionLocalOf { false }

/** Mobile SURFACE_OPACITY. */
const val LIQUID_GLASS_SURFACE_OPACITY = 0.4f

/** Mobile BLUR_RADIUS_DP. */
val LiquidGlassBlurRadius = 8.dp

/** Mobile GLASS_EDGE_WIDTH. */
val LiquidGlassEdgeWidth = 0.5.dp

/** Mobile GLASS_EDGE_COLOR (dark theme). */
val LiquidGlassEdgeColor = Color.White.copy(alpha = 0.10f)

/** Mobile DARK_INDICATOR_OPACITY. */
const val LIQUID_GLASS_DARK_INDICATOR_OPACITY = 0.14f

/** Mobile glass tint for the current theme. */
@Composable
fun liquidGlassTint(): Color =
    if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) {
        Color(0xFFFAFAFA)
    } else {
        Color(0xFF121212)
    }

/** Mobile glassContentColor(): black on light glass, white on dark glass. */
@Composable
fun liquidGlassContentColor(): Color =
    if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) Color.Black else Color.White

/** Mobile glassIndicatorColor(): selected pill colour on a glass surface. */
@Composable
fun liquidGlassIndicatorColor(): Color =
    if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) {
        Color.White.copy(alpha = 0.5f)
    } else {
        Color.White.copy(alpha = LIQUID_GLASS_DARK_INDICATOR_OPACITY)
    }

/**
 * Holder for the shared backdrop a glass surface samples from, the desktop
 * counterpart of mobile LocalAppBackdrop. Record the page content behind the
 * glass (not the glass surface itself) with [liquidGlassBackdrop], then pass
 * the same holder to [LiquidGlassSurface].
 */
class LiquidGlassBackdrop internal constructor(
    internal val layer: GraphicsLayer,
) {
    internal var positionInRoot by mutableStateOf(Offset.Zero)
    internal var hasContent by mutableStateOf(false)
}

@Composable
fun rememberLiquidGlassBackdrop(): LiquidGlassBackdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) { LiquidGlassBackdrop(layer) }
}

/**
 * Records this content into [backdrop] while drawing it normally, so glass
 * surfaces elsewhere can sample it blurred. Bounded: one shared layer for the
 * whole window, re-recorded only when this content redraws.
 */
fun Modifier.liquidGlassBackdrop(backdrop: LiquidGlassBackdrop): Modifier =
    this
        .onGloballyPositioned { backdrop.positionInRoot = it.positionInRoot() }
        .drawWithContent {
            backdrop.layer.record { this@drawWithContent.drawContent() }
            backdrop.hasContent = true
            drawLayer(backdrop.layer)
        }

/**
 * A liquid glass surface for the sidebar, floating player bar, cards and
 * settings groups.
 *
 * When [enabled] is false this is exactly the mobile off state: flat
 * [fallbackColor], no blur, no highlight, only the hairline edge.
 * When [enabled] is true and a recorded [backdrop] is supplied, the shared
 * backdrop is drawn blurred at the mobile 8dp radius under the mobile tint.
 * Without a backdrop it falls back to the mobile lightweightLiquidGlass look:
 * translucent tint, rim highlight and hairline edge over a stable background.
 */
@Composable
fun LiquidGlassSurface(
    enabled: Boolean,
    shape: Shape,
    modifier: Modifier = Modifier,
    backdrop: LiquidGlassBackdrop? = null,
    fallbackColor: Color = MaterialTheme.colorScheme.surface,
    content: @Composable () -> Unit,
) {
    val light = MaterialTheme.colorScheme.surface.luminance() > 0.5f
    val tint = liquidGlassTint()
    val edgeColor = if (light) Color.Black.copy(alpha = 0.10f) else LiquidGlassEdgeColor
    var surfacePosition by remember { mutableStateOf(Offset.Zero) }
    val blurPx = with(LocalDensity.current) { LiquidGlassBlurRadius.toPx() }

    Box(
        modifier = modifier
            .onGloballyPositioned { surfacePosition = it.positionInRoot() }
            .clip(shape)
            .background(
                color = if (enabled) {
                    tint.copy(alpha = LIQUID_GLASS_SURFACE_OPACITY)
                } else {
                    fallbackColor
                },
                shape = shape,
            )
            .border(LiquidGlassEdgeWidth, edgeColor, shape),
    ) {
        if (enabled && backdrop != null && backdrop.hasContent) {
            val offset = surfacePosition - backdrop.positionInRoot
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        clip = true
                        this.shape = shape
                        renderEffect = BlurEffect(blurPx, blurPx, TileMode.Clamp)
                    }
                    .drawWithContent {
                        // Align the recorded backdrop with the window behind this surface.
                        withTransform({ translate(-offset.x, -offset.y) }) {
                            drawLayer(backdrop.layer)
                        }
                    },
            )
            // Mobile tint drawn over the blurred backdrop at surface opacity.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(tint.copy(alpha = LIQUID_GLASS_SURFACE_OPACITY), shape),
            )
        }
        if (enabled) {
            // Rim highlight catching the light along the top edge, standing in
            // for the mobile directional Highlight. No refraction is claimed.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(
                        width = LiquidGlassEdgeWidth,
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.35f),
                                Color.White.copy(alpha = 0.10f),
                                Color.Transparent,
                            ),
                        ),
                        shape = shape,
                    ),
            )
        }
        content()
    }
}
