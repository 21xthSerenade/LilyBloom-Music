/*
 * The glass rendering is PrismalAGSL (MIT), from the 21xthSerenade fork.
 * This file is the integration glue: one modifier every glass surface uses,
 * sampling the Prismal backdrop layer that records the page content.
 */
package com.lilybloom.music.ui.components

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.performance.GlassThermalGovernor
import com.lilybloom.music.ui.performance.GlassThermalLevel
import com.styropyr0.prismal.drawPrismalGlass
import com.styropyr0.prismal.effects.colorControls
import com.styropyr0.prismal.effects.prismalBlur
import com.styropyr0.prismal.effects.prismalLens
import androidx.compose.ui.unit.dp

/** Whether the liquid glass nav bar is turned on — see [AppSettings.liquidGlass]. */
val LocalLiquidGlassEnabled = staticCompositionLocalOf { false }

/** The Prismal backdrop layer recording the page content glass surfaces sample. */
val LocalPrismalBackdrop = staticCompositionLocalOf<com.styropyr0.prismal.sources.PrismalGlassLayer?> { null }

/** The backdrop blur pipeline requires [android.graphics.RenderEffect] on a [android.graphics.RenderNode], available from Android 12 (API 31). */
fun isGlassSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean = sdkInt >= Build.VERSION_CODES.S

/**
 * The thermal governor's level, starting its listener on first use.
 *
 * Every glass surface reads the level through here, so the governor runs
 * whenever glass is on screen and stays runtime-only: it degrades rendering
 * while the phone is hot and hands the user's own settings back untouched
 * once it cools. [GlassThermalLevel.Cool] changes nothing.
 */
@Composable
internal fun rememberGlassThermalLevel(): GlassThermalLevel {
    val context = LocalContext.current
    SideEffect { GlassThermalGovernor.ensureStarted(context) }
    val level by GlassThermalGovernor.level.collectAsStateWithLifecycle()
    return level
}

/** Blur and refraction scale while [GlassThermalLevel.Warm]. */
private const val WARM_GLASS_SCALE = 0.5f

/** Apple-matched defaults (Echo's GlassEffectConfig()), fixed rather than user sliders. */
private const val VIBRANCY = 1f
private const val BLUR_RADIUS_DP = 8f

/** Dialog, menu and popup blur: enough that text behind stops showing through. */
private const val READING_BLUR_RADIUS_DP = 16f
private const val LENS_HEIGHT = 0.5f
private const val LENS_AMOUNT = 0.5f
private const val LENS_MAX_DP = 48f
private const val SURFACE_OPACITY = 0.4f

/** Resolution fraction the glass surface records and processes its backdrop at. */
private const val GLASS_RESOLUTION_SCALE = 0.33f

/** The blur and resolution under [AppSettings.glassPerformance]. */
private const val FROST_BLUR_RADIUS_DP = 16f
private const val FROST_RESOLUTION_SCALE = 0.25f

/** The hairline along a bar's edge, and what stands in for the glass rim wherever the glass itself is not drawn. */
internal val GLASS_EDGE_WIDTH = 0.5.dp
internal val GLASS_EDGE_COLOR = Color.White.copy(alpha = 0.10f)

/** Icon and label colour for content sitting on a glass surface. */
@Composable
fun glassContentColor(): Color =
    if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) Color.Black else Color.White

/** Selected-tab indicator colour for a glass surface: white in both themes. */
@Composable
fun glassIndicatorColor(): Color =
    if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) {
        Color.White.copy(alpha = 0.5f)
    } else {
        Color.White.copy(alpha = DARK_INDICATOR_OPACITY)
    }

/** The selected tab's pill in dark theme, a step whiter than the bar. */
private const val DARK_INDICATOR_OPACITY = 0.14f

/** A lightweight visual match for liquid glass over a stable background. */
@Composable
fun Modifier.lightweightLiquidGlass(
    shape: CornerBasedShape,
    fallbackColor: Color,
    glassAlpha: Float = SURFACE_OPACITY,
): Modifier {
    val thermalLevel = rememberGlassThermalLevel()
    val useGlass = LocalLiquidGlassEnabled.current && isGlassSupported() &&
        thermalLevel != GlassThermalLevel.Hot
    val glassTint = if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) {
        Color(0xFFFAFAFA)
    } else {
        Color(0xFF121212)
    }
    return clip(shape)
        .background(
            color = if (useGlass) glassTint.copy(alpha = glassAlpha.coerceIn(0f, 1f)) else fallbackColor,
            shape = shape,
        )
        .border(GLASS_EDGE_WIDTH, GLASS_EDGE_COLOR, shape)
}

/** Just the rim of liquid glass for a control that keeps its own fill. */
@Composable
fun Modifier.liquidGlassRim(shape: CornerBasedShape): Modifier {
    if (!LocalLiquidGlassEnabled.current || !isGlassSupported()) return this
    return border(GLASS_EDGE_WIDTH, GLASS_EDGE_COLOR, shape)
}

/** A glass surface family the reduce-blur submenu can switch off one by one. */
enum class GlassSurface { BOTTOM_BAR, DIALOG, MENU, TOP_BAR, POPUP, OTHER }

/** Whether this surface's blur is reduced in the submenu. */
@Composable
fun GlassSurface.blurReduced(): Boolean {
    val reduced = when (this) {
        GlassSurface.BOTTOM_BAR -> AppSettings.reduceBlurBottomBar
        GlassSurface.DIALOG -> AppSettings.reduceBlurDialog
        GlassSurface.MENU -> AppSettings.reduceBlurMenu
        GlassSurface.TOP_BAR -> AppSettings.reduceBlurTopBar
        GlassSurface.POPUP -> AppSettings.reduceBlurPopup
        GlassSurface.OTHER -> AppSettings.reduceDynamicBlur
    }
    val value by reduced.collectAsStateWithLifecycle()
    return value
}

/** Renders this composable as a Prismal liquid glass surface sampling [LocalPrismalBackdrop]. */
@Composable
fun Modifier.liquidGlass(
    shape: CornerBasedShape,
    /** Drawn over the glass in place of the theme's default tint, when set. */
    surfaceTint: Color? = null,
    /** Samples this layer instead of the page layer, for fullscreen surfaces. */
    backdropOverride: com.styropyr0.prismal.PrismalBackdrop? = null,
    /** Which submenu toggle governs this surface; dialogs and menus blur harder. */
    surface: GlassSurface = GlassSurface.OTHER,
): Modifier {
    if (!isGlassSupported()) return this
    // Collected before any branch so the slot table stays stable when the
    // governor or a setting flips a surface between glass and solid.
    val thermalLevel = rememberGlassThermalLevel()
    val glassPerformance by AppSettings.glassPerformance.collectAsStateWithLifecycle()
    val reduceDynamicBlur = surface.blurReduced()
    val backdrop = backdropOverride ?: LocalPrismalBackdrop.current
    if (reduceDynamicBlur || thermalLevel == GlassThermalLevel.Hot || backdrop == null) {
        return background(MaterialTheme.colorScheme.surface, shape)
            .border(GLASS_EDGE_WIDTH, GLASS_EDGE_COLOR, shape)
    }
    val warmScale = if (thermalLevel == GlassThermalLevel.Warm) WARM_GLASS_SCALE else 1f
    val density = LocalDensity.current
    val blurRadiusDp = when {
        glassPerformance -> FROST_BLUR_RADIUS_DP
        surface == GlassSurface.DIALOG || surface == GlassSurface.MENU ||
            surface == GlassSurface.POPUP -> READING_BLUR_RADIUS_DP
        else -> BLUR_RADIUS_DP
    } * warmScale
    val blurPx = with(density) { blurRadiusDp.dp.toPx() }
    val lensHeightPx = with(density) { (LENS_HEIGHT * LENS_MAX_DP * warmScale).dp.toPx() }
    val lensAmountPx = with(density) { (LENS_AMOUNT * LENS_MAX_DP * warmScale).dp.toPx() }
    val themeTint = if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) {
        Color(0xFFFAFAFA)
    } else {
        Color(0xFF121212)
    }
    val surfaceTintColor = surfaceTint ?: themeTint.copy(alpha = SURFACE_OPACITY)

    return drawPrismalGlass(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            colorControls(saturation = 1f + 0.5f * VIBRANCY * warmScale)
            prismalBlur(blurPx)
            if (!glassPerformance) {
                prismalLens(
                    refractionHeight = lensHeightPx,
                    refractionAmount = lensAmountPx,
                    depthEffect = true,
                    chromaticAberration = 1.2f * warmScale,
                )
            }
        },
        onDrawSurface = {
            drawRect(color = surfaceTintColor, size = size)
        },
    )
}
