package com.lilybloom.music.ui.components

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.rememberIsForeground
import com.lilybloom.music.ui.components.backdrop.BackdropEffectScope
import com.lilybloom.music.ui.components.backdrop.SharedBlurSpec
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.lilybloom.music.ui.components.backdrop.drawBackdrop
import com.lilybloom.music.ui.components.backdrop.effects.blur
import com.lilybloom.music.ui.components.backdrop.effects.colorControls
import com.lilybloom.music.ui.components.backdrop.effects.lens
import com.lilybloom.music.ui.components.backdrop.effects.qwea0Lens
import com.lilybloom.music.ui.components.backdrop.highlight.Highlight
import com.lilybloom.music.ui.components.backdrop.highlight.HighlightElement
import com.lilybloom.music.ui.components.backdrop.highlight.HighlightStyle
import com.lilybloom.music.ui.components.backdrop.internal.ShapeProvider
import com.lilybloom.music.ui.components.backdrop.shadow.Shadow
import androidx.compose.ui.unit.dp
import kotlin.math.atan2

/** QWEA0 material variants: Regular adaptive tint, Clear dimmed. */
enum class GlassMaterial(val blurScale: Float, val dimAmount: Float,
    val adaptiveTint: Boolean, val specBoost: Float) {
    Regular(1f, 0f, true, 1f),
    Clear(0.35f, 0.16f, false, 1.2f),
    StrongDark(1.7f, 0.18f, false, 1.1f),
    Frost(0.55f, 0f, false, 1f),
    FrostThin(0.08f, 0f, false, 1f),
}

/** The hairline along a bar's edge, and what stands in for the glass rim wherever the. */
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
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val useGlass = LocalLiquidGlassEnabled.current && isGlassSupported() && !reduceDynamicBlur
    val light = MaterialTheme.colorScheme.surface.luminance() > 0.5f
    val glassTint = if (light) Color(0xFFFAFAFA) else Color(0xFF121212)
    val edgeColor = if (light) Color.Black.copy(alpha = 0.10f) else GLASS_EDGE_COLOR
    val shapeProvider = remember(shape) { ShapeProvider { shape } }
    // Read in the highlight lambda: draw invalidation, no recomposition.
    val highlight = remember {
        {
            val lightDir = GlassLight.dir
            Highlight(style = HighlightStyle.Default(
                angle = Math.toDegrees(
                    atan2(lightDir.y.toDouble(), lightDir.x.toDouble()),
                ).toFloat(),
                falloff = 4.5f))
        }
    }

    return clip(shape)
        .background(
            color = if (useGlass) {
                glassTint.copy(alpha = glassAlpha.coerceIn(0f, 1f))
            } else {
                fallbackColor
            },
            shape = shape,
        )
        .then(
            if (useGlass) {
                HighlightElement(
                    shapeProvider = shapeProvider,
                    highlight = highlight,
                )
            } else {
                Modifier
            },
        )
        .border(GLASS_EDGE_WIDTH, edgeColor, shape)
}

/** Just the rim of liquid glass — the directional [Highlight] that catches the light along. */
@Composable
fun Modifier.liquidGlassRim(shape: CornerBasedShape): Modifier {
    if (!LocalLiquidGlassEnabled.current || !isGlassSupported()) return this
    val shapeProvider = remember(shape) { ShapeProvider { shape } }
    val highlight = remember {
        {
            val light = GlassLight.dir
            Highlight(style = HighlightStyle.Default(
                angle = Math.toDegrees(
                    atan2(light.y.toDouble(), light.x.toDouble()),
                ).toFloat(),
                falloff = 4.5f))
        }
    }
    return then(
        HighlightElement(
            shapeProvider = shapeProvider,
            highlight = highlight,
        ),
    )
}

/** Renders this composable as a liquid glass surface sampling [LocalAppBackdrop]. */
@Composable
fun Modifier.liquidGlass(
    shape: CornerBasedShape,
    surfaceTint: Color? = null,
    material: GlassMaterial = GlassMaterial.Regular,
    press: Float = 0f,
    touch: Offset = Offset.Zero,
    mergeCenter: Offset = Offset.Zero,
    mergeSize: Size = Size.Zero,
    mode: LiquidGlassMaterialMode = LiquidGlassMaterialMode.FULL_LENS,
    reach: LiquidGlassReach = LiquidGlassReach.FULL_REFRACTION,
    paneParams: LiquidGlassPaneParams = LiquidGlassPaneParams(),
    dispersionScale: Float = 1f,
    resolutionScaleFloor: Float = 0f,
): Modifier {
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    if (!isGlassSupported() && surfaceTint == null) return this
    if (reduceDynamicBlur || !isGlassSupported()) {
        val fallback = surfaceTint ?: MaterialTheme.colorScheme.surface
        val edge = if (fallback.luminance() > 0.5f) {
            Color.Black.copy(alpha = 0.10f)
        } else {
            GLASS_EDGE_COLOR
        }
        return background(fallback, shape)
            .border(GLASS_EDGE_WIDTH, edge, shape)
    }
    val glassPerformance by AppSettings.glassPerformance.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val staticCache = LocalLiquidGlassStaticCache.current
    val foreground = rememberIsForeground()
    DisposableEffect(staticCache, foreground) {
        // Governor frame loop and sensor run only in the foreground.
        if (foreground) {
            GlassGovernor.surfaceEntered(context)
            if (!staticCache) GlassLight.entered(context)
        }
        onDispose {
            if (foreground) {
                GlassGovernor.surfaceLeft()
                if (!staticCache) GlassLight.left()
            }
        }
    }
    val governorQuality = GlassGovernor.quality
    val weakTier = rememberWeakGlassTier()
    val lensOwner = remember { Any() }
    val pressLensActive = press > 0.01f && reach == LiquidGlassReach.PRESS_LENS
    DisposableEffect(lensOwner, pressLensActive) {
        if (pressLensActive) LiquidGlassLensClaims.claim(lensOwner)
        onDispose { LiquidGlassLensClaims.release(lensOwner) }
    }
    val resolvedMode = LiquidGlassMaterialPolicy.resolve(
        requested = mode,
        reach = reach,
        glassEnabled = LocalLiquidGlassEnabled.current,
        sdkInt = Build.VERSION.SDK_INT,
        reduceDynamicBlur = reduceDynamicBlur,
        glassPerformance = glassPerformance,
        weakTier = weakTier,
        governorQuality = governorQuality,
        hasBackdrop = true,
        pressLensClaimedByOther = pressLensActive &&
            LiquidGlassLensClaims.claimedByOther(lensOwner),
    )
    // Full lens is a touch effect; idle glass keeps the cheaper edge.
    val effectiveMode = if (
        resolvedMode == LiquidGlassMaterialMode.FULL_LENS && press <= 0.01f
    ) {
        LiquidGlassMaterialMode.LIGHT_LENS
    } else {
        resolvedMode
    }
    val backdrop = LocalAppBackdrop.current
    val exportedBackdrop = LocalGlassExport.current
    val liveExport = LocalGlassLiveExport.current && exportedBackdrop != null
    val density = LocalDensity.current
    val baseResolutionScale = when {
        glassPerformance && weakTier -> WEAK_FROST_RESOLUTION_SCALE
        glassPerformance -> FROST_RESOLUTION_SCALE
        weakTier -> WEAK_RESOLUTION_SCALE
        else -> GLASS_RESOLUTION_SCALE
    }
    val resolutionScale = maxOf(
        when {
            liveExport -> baseResolutionScale * 0.65f
            staticCache -> (when {
                glassPerformance && weakTier -> 0.14f
                glassPerformance -> 0.18f
                weakTier -> 0.20f
                else -> 0.28f
            } * GlassGovernor.scaleMultiplier()).coerceAtLeast(0.12f)
            else -> baseResolutionScale * GlassGovernor.scaleMultiplier()
        },
        resolutionScaleFloor,
    )
    val blurRadiusDp = when {
        glassPerformance && weakTier -> WEAK_FROST_BLUR_RADIUS_DP
        glassPerformance -> FROST_BLUR_RADIUS_DP
        weakTier -> WEAK_BLUR_RADIUS_DP
        else -> BLUR_RADIUS_DP
    }
    val blurRadiusPx = with(density) { blurRadiusDp.dp.toPx() }
    val blurPx = blurRadiusPx * material.blurScale * resolutionScale
    val lensHeightPx = with(density) { (LENS_HEIGHT * LENS_MAX_DP).dp.toPx() } * resolutionScale
    val lensAmountPx = with(density) { (LENS_AMOUNT * LENS_MAX_DP).dp.toPx() } * resolutionScale
    val edgeWidthPx = with(density) { paneParams.edgeWidthDp.dp.toPx() } * resolutionScale
    val hasLens = effectiveMode == LiquidGlassMaterialMode.LIGHT_LENS ||
        effectiveMode == LiquidGlassMaterialMode.FULL_LENS
    val lightTheme = MaterialTheme.colorScheme.surface.luminance() > 0.5f
    val themeTint = if (lightTheme) Color(0xFFFAFAFA) else Color(0xFF121212)
    // Light mode frosts for visibility; dark mode stays clear.
    val themedSurfaceAlpha = if (lightTheme) {
        maxOf(paneParams.surfaceAlpha, 0.58f)
    } else {
        minOf(paneParams.surfaceAlpha, 0.28f)
    }
    val surfaceTintColor = surfaceTint ?: themeTint.copy(
        alpha = themedSurfaceAlpha.coerceIn(0f, 1f),
    )

    val shapeLambda = remember(shape) { { shape } }
    val sharedEffects: BackdropEffectScope.() -> Unit = remember(blurPx) {
        {
            colorControls(saturation = 1f + 0.5f * VIBRANCY)
            blur(blurPx)
        }
    }
    val governorDispersion = when {
        liveExport -> 0.12f
        staticCache -> GlassGovernor.dispersion() * 0.6f
        else -> GlassGovernor.dispersion()
    } * dispersionScale.coerceIn(0f, 1f)
    val effects: BackdropEffectScope.() -> Unit =
        remember(lensHeightPx, lensAmountPx, hasLens, staticCache, material, press,
            touch, mergeCenter, mergeSize, resolutionScale, governorDispersion, weakTier, governorQuality, liveExport, effectiveMode, paneParams, edgeWidthPx) {
        {
            if (effectiveMode == LiquidGlassMaterialMode.LIGHT_LENS) {
                // One backdrop sampling, thin edge, clear centre, no dispersion.
                lens(
                    refractionHeight = edgeWidthPx,
                    refractionAmount = lensAmountPx * paneParams.refractionAmount.coerceAtLeast(0f),
                    depthEffect = false,
                    chromaticAberration = false,
                )
            } else if (effectiveMode == LiquidGlassMaterialMode.FULL_LENS) {
                qwea0Lens(
                    bevel = lensHeightPx * 2f,
                    refract = lensAmountPx * 2f,
                    dispersion = if (weakTier) governorDispersion / 2f else governorDispersion,
                    // Deferred read: sensor moves refresh effects, not composition.
                    lightDir = if (staticCache) Offset(0.866f, 0.5f) else GlassLight.dir,
                    specStrength = material.specBoost * when {
                        liveExport -> 0.5f
                        staticCache -> 0.6f * GlassGovernor.specMultiplier()
                        else -> GlassGovernor.specMultiplier()
                    },
                    adaptiveTint = material.adaptiveTint,
                    dimAmount = material.dimAmount,
                    press = press.coerceIn(0f, 1f),
                    touch = touch * resolutionScale,
                    mergeCenter = mergeCenter * resolutionScale,
                    mergeSize = mergeSize * resolutionScale,
                    mergeRadius = mergeSize.minDimension / 2f * resolutionScale,
                    blendK = 24f * resolutionScale,
                )
            }
        }
        }
    val latestEffects by rememberUpdatedState(effects)
    val sharedBlur = remember(
        blurPx, blurRadiusPx, resolutionScale, hasLens,
        glassPerformance, weakTier, sharedEffects, staticCache, material, governorQuality,
    ) {
        SharedBlurSpec(
            key = listOf(blurPx, resolutionScale, hasLens, material),
            marginPx = blurRadiusPx,
            cadenceMs = if (staticCache) {
                60_000L
            } else {
                GlassBackdropActivity.cadenceMs(
                    glassSharedBlurCadenceMs(
                        glassPerformance, weakTier, governorQuality,
                    ),
                )
            },
            directDraw = staticCache || !hasLens,
            effects = sharedEffects,
            fallbackEffects = { sharedEffects(this); latestEffects(this) },
        )
    }
    val highlight = remember { { Highlight.Default } }
    val shadow = remember { { Shadow.Default } }
    val onDrawSurface: DrawScope.() -> Unit = remember(surfaceTintColor) {
        { drawRect(color = surfaceTintColor, size = size) }
    }

    if (effectiveMode == LiquidGlassMaterialMode.SOLID) {
        return background(surfaceTintColor, shape)
            .border(GLASS_EDGE_WIDTH, GLASS_EDGE_COLOR, shape)
    }
    return drawBackdrop(
        backdrop = backdrop,
        shape = shapeLambda,
        effects = effects,
        highlight = highlight,
        shadow = shadow,
        onDrawSurface = onDrawSurface,
        exportedBackdrop = exportedBackdrop,
        backdropScale = resolutionScale,
        // Live export still needs the spec: its fallback effects carry
        // the bar blur while the selection pill is held above it.
        sharedBlur = sharedBlur,
        recordEveryDraw = liveExport,
        // The bar is static while the pill moves; export at half rate.
        minRecordIntervalMs = if (liveExport) 32L else 0L,
    )
}
