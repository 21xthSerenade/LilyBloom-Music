package com.lilybloom.music.ui.components

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.view.Choreographer
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.components.backdrop.Backdrop
import com.lilybloom.music.ui.components.backdrop.BackdropEffectScope
import com.lilybloom.music.ui.components.backdrop.SharedBlurSpec
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.lilybloom.music.ui.components.backdrop.backdrops.LayerBackdrop
import com.lilybloom.music.ui.components.backdrop.drawBackdrop
import com.lilybloom.music.ui.components.backdrop.effects.blur
import com.lilybloom.music.ui.components.backdrop.effects.colorControls
import com.lilybloom.music.ui.components.backdrop.effects.lens
import com.lilybloom.music.ui.components.backdrop.highlight.Highlight
import com.lilybloom.music.ui.components.backdrop.highlight.HighlightElement
import com.lilybloom.music.ui.components.backdrop.internal.ShapeProvider
import com.lilybloom.music.ui.components.backdrop.shadow.Shadow
import androidx.compose.ui.unit.dp

/** Whether the liquid glass nav bar is turned on — see [AppSettings.liquidGlass]. */
val LocalLiquidGlassEnabled = staticCompositionLocalOf { false }

/** The backdrop content (app UI) that a liquid glass surface samples from. */
val LocalAppBackdrop = staticCompositionLocalOf<Backdrop> { error("No AppBackdrop provided") }

/** Where a [liquidGlass] surface composed under it also records the glass it draws. */
internal val LocalGlassExport = compositionLocalOf<LayerBackdrop?> { null }

/** The backdrop blur pipeline requires [android.graphics.RenderEffect] on a. */
fun isGlassSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean = sdkInt >= Build.VERSION_CODES.S

/** Apple-matched defaults (Echo's GlassEffectConfig()), fixed rather than user sliders. */
private const val VIBRANCY = 1f
private const val BLUR_RADIUS_DP = 8f
private const val LENS_HEIGHT = 0.5f
private const val LENS_AMOUNT = 0.5f
private const val LENS_MAX_DP = 48f
private const val SURFACE_OPACITY = 0.4f

/** Resolution fraction the glass surface records and processes its backdrop at. */
private const val GLASS_RESOLUTION_SCALE = 0.12f

/** The blur and resolution under [AppSettings.glassPerformance]. */
private const val FROST_BLUR_RADIUS_DP = 16f
private const val FROST_RESOLUTION_SCALE = 0.10f

/** The weak-phone tier: same glass, same choices. */
private const val WEAK_BLUR_RADIUS_DP = 6f
private const val WEAK_RESOLUTION_SCALE = 0.06f
private const val WEAK_FROST_BLUR_RADIUS_DP = 12f
private const val WEAK_FROST_RESOLUTION_SCALE = 0.05f

/** Shortest gap between shared-blur re-records while the page keeps moving. */
private const val GLASS_CADENCE_MS = 64L
private const val WEAK_GLASS_CADENCE_MS = 192L
private const val FROST_CADENCE_MS = 160L
private const val WEAK_FROST_CADENCE_MS = 256L

private var weakGlassTierCache: Boolean? = null

/** Whether this phone gets the weak tier above; decided once per process. */
internal fun isWeakGlassTier(context: Context): Boolean {
    weakGlassTierCache?.let { return it }
    val weak = runCatching {
        val activityManager =
            context.getSystemService(ActivityManager::class.java) ?: return@runCatching false
        if (activityManager.isLowRamDevice) return@runCatching true
        val totalMem = ActivityManager.MemoryInfo()
            .also { activityManager.getMemoryInfo(it) }.totalMem
        val gib = 1024L * 1024 * 1024
        val performanceClass = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Build.VERSION.MEDIA_PERFORMANCE_CLASS
        } else {
            0
        }
        when {
            totalMem <= 4.5 * gib -> true
            totalMem > 6.5 * gib -> false
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU -> true
            else -> performanceClass == 0
        }
    }.getOrDefault(false)
    weakGlassTierCache = weak
    return weak
}

@Composable
internal fun rememberWeakGlassTier(): Boolean {
    val context = LocalContext.current
    return remember(context) { isWeakGlassTier(context) }
}


/** Frame governor over the Kyant0 pipeline: slow frames lower the backdrop
 * resolution and re-record cadence, clean frames raise them back. It only
 * runs while a glass surface is composed, so hidden surfaces sleep. */
private object GlassGovernor {
    var quality by mutableIntStateOf(2)
        private set
    private var surfaces = 0
    private var lastFrameNs = 0L
    private var slowFrames = 0
    private var cleanFrames = 0
    private val callback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNs: Long) {
            if (surfaces <= 0) { lastFrameNs = 0L; return }
            if (lastFrameNs != 0L) {
                val frameMs = (frameTimeNs - lastFrameNs) / 1_000_000L
                if (frameMs > 20L) {
                    cleanFrames = 0
                    if (++slowFrames >= 4 && quality > 0) { quality--; slowFrames = 0 }
                } else if (frameMs in 1L..20L) {
                    slowFrames = 0
                    if (++cleanFrames >= 360 && quality < 2) { quality++; cleanFrames = 0 }
                }
            }
            lastFrameNs = frameTimeNs
            Choreographer.getInstance().postFrameCallback(this)
        }
    }
    fun surfaceEntered() {
        if (++surfaces == 1) {
            lastFrameNs = 0L
            Choreographer.getInstance().postFrameCallback(callback)
        }
    }
    fun surfaceLeft() {
        if (--surfaces <= 0) {
            surfaces = 0
            Choreographer.getInstance().removeFrameCallback(callback)
        }
    }
    fun scaleMultiplier(): Float = when (quality) { 0 -> 0.3f; 1 -> 0.55f; else -> 1f }
    fun cadenceMultiplier(): Long = when (quality) { 0 -> 4L; 1 -> 2L; else -> 1L }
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
                    highlight = { Highlight.Default },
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
    return then(
        HighlightElement(
            shapeProvider = shapeProvider,
            highlight = { Highlight.Default },
        ),
    )
}

/** Renders this composable as a liquid glass surface sampling [LocalAppBackdrop]. */
@Composable
fun Modifier.liquidGlass(
    shape: CornerBasedShape,
    /** Drawn over the glass in place of the theme's default tint, when set. */
    surfaceTint: Color? = null,
): Modifier {
    if (!isGlassSupported()) return this
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    if (reduceDynamicBlur) {
        return background(MaterialTheme.colorScheme.surface, shape)
            .border(GLASS_EDGE_WIDTH, GLASS_EDGE_COLOR, shape)
    }
    val glassPerformance by AppSettings.glassPerformance.collectAsStateWithLifecycle()
    DisposableEffect(Unit) {
        GlassGovernor.surfaceEntered()
        onDispose { GlassGovernor.surfaceLeft() }
    }
    val governorQuality = GlassGovernor.quality
    val weakTier = rememberWeakGlassTier()
    val backdrop = LocalAppBackdrop.current
    val exportedBackdrop = LocalGlassExport.current
    val density = LocalDensity.current
    val baseResolutionScale = when {
        glassPerformance && weakTier -> WEAK_FROST_RESOLUTION_SCALE
        glassPerformance -> FROST_RESOLUTION_SCALE
        weakTier -> WEAK_RESOLUTION_SCALE
        else -> GLASS_RESOLUTION_SCALE
    }
    val resolutionScale = baseResolutionScale * GlassGovernor.scaleMultiplier()
    val blurRadiusDp = when {
        glassPerformance && weakTier -> WEAK_FROST_BLUR_RADIUS_DP
        glassPerformance -> FROST_BLUR_RADIUS_DP
        weakTier -> WEAK_BLUR_RADIUS_DP
        else -> BLUR_RADIUS_DP
    }
    val blurRadiusPx = with(density) { blurRadiusDp.dp.toPx() }
    val blurPx = blurRadiusPx * resolutionScale
    val lensHeightPx = with(density) { (LENS_HEIGHT * LENS_MAX_DP).dp.toPx() } * resolutionScale
    val lensAmountPx = with(density) { (LENS_AMOUNT * LENS_MAX_DP).dp.toPx() } * resolutionScale
    val hasLens = !glassPerformance && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val themeTint = if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) {
        Color(0xFFFAFAFA)
    } else {
        Color(0xFF121212)
    }
    val surfaceTintColor = surfaceTint ?: themeTint.copy(alpha = SURFACE_OPACITY)

    val shapeLambda = remember(shape) { { shape } }
    val sharedEffects: BackdropEffectScope.() -> Unit = remember(blurPx) {
        {
            colorControls(saturation = 1f + 0.5f * VIBRANCY)
            blur(blurPx)
        }
    }
    val effects: BackdropEffectScope.() -> Unit =
        remember(lensHeightPx, lensAmountPx, hasLens) {
        {
            if (hasLens) {
                lens(
                    refractionHeight = lensHeightPx,
                    refractionAmount = lensAmountPx,
                    depthEffect = false,
                    chromaticAberration = false,
                )
            }
        }
        }
    val sharedBlur = remember(
        blurPx, blurRadiusPx, resolutionScale, hasLens,
        glassPerformance, weakTier, sharedEffects, effects, governorQuality,
    ) {
        SharedBlurSpec(
            key = listOf(blurPx, resolutionScale, hasLens),
            marginPx = blurRadiusPx,
            cadenceMs = GlassGovernor.cadenceMultiplier() * when {
                glassPerformance && weakTier -> WEAK_FROST_CADENCE_MS
                glassPerformance -> FROST_CADENCE_MS
                weakTier -> WEAK_GLASS_CADENCE_MS
                else -> GLASS_CADENCE_MS
            },
            directDraw = !hasLens,
            effects = sharedEffects,
            fallbackEffects = { sharedEffects(this); effects(this) },
        )
    }
    val highlight = remember { { Highlight.Default } }
    val shadow = remember { { Shadow.Default } }
    val onDrawSurface: DrawScope.() -> Unit = remember(surfaceTintColor) {
        { drawRect(color = surfaceTintColor, size = size) }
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
        sharedBlur = sharedBlur,
    )
}
