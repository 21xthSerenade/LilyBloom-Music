package com.lilybloom.music.ui.components

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Surface
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import com.lilybloom.music.ui.components.backdrop.effects.qwea0Lens
import com.lilybloom.music.ui.components.backdrop.highlight.Highlight
import com.lilybloom.music.ui.components.backdrop.highlight.HighlightElement
import com.lilybloom.music.ui.components.backdrop.highlight.HighlightStyle
import com.lilybloom.music.ui.components.backdrop.internal.ShapeProvider
import com.lilybloom.music.ui.components.backdrop.shadow.Shadow
import androidx.compose.ui.unit.dp
import kotlin.math.atan2
import kotlin.math.sqrt

/** QWEA0 material variants: Regular adaptive tint, Clear dimmed. */
enum class GlassMaterial(val blurScale: Float, val dimAmount: Float,
    val adaptiveTint: Boolean, val specBoost: Float) {
    Regular(1f, 0f, true, 1f),
    Clear(0.35f, 0.16f, false, 1.2f),
    StrongDark(1.7f, 0.18f, false, 1.1f),
}

/** QWEA0 gravity light, refcounted with glass surfaces. */
internal object GlassLight : SensorEventListener {
    var dir by mutableStateOf(Offset(0.866f, 0.5f))
        private set
    private var surfaces = 0
    private val tiltFilter = GlassTiltFilter()
    private var manager: SensorManager? = null
    private var displayManager: DisplayManager? = null
    private var displayId = 0
    private var rotation = Surface.ROTATION_0
    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(id: Int) = Unit
        override fun onDisplayRemoved(id: Int) = Unit
        override fun onDisplayChanged(id: Int) {
            if (id != displayId) return
            rotation = displayManager?.getDisplay(id)?.rotation
                ?: Surface.ROTATION_0
        }
    }
    fun entered(context: Context) {
        rotation = context.display?.rotation ?: Surface.ROTATION_0
        if (++surfaces != 1) return
        displayId = context.display?.displayId ?: 0
        displayManager = context.applicationContext
            .getSystemService(DisplayManager::class.java)
        displayManager?.registerDisplayListener(
            displayListener,
            Handler(Looper.getMainLooper()),
        )
        val sm = context.applicationContext
            .getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return
        val sensor = sm.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        manager = sm
        // Sample fast, publish slow: the filter throttles direction
        // updates to ~30Hz (20Hz at the governor floor), so the sensor
        // rate no longer sets the tilt lag and effect rebuilds stay
        // bounded while the phone moves.
        sm.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
    }
    fun left() {
        if (--surfaces <= 0) {
            surfaces = 0
            manager?.unregisterListener(this)
            manager = null
            displayManager?.unregisterDisplayListener(displayListener)
            displayManager = null
        }
    }
    override fun onSensorChanged(event: SensorEvent) {
        val gx = event.values[0]; val gy = event.values[1]
        val (ux, uy) = when (rotation) {
            Surface.ROTATION_90 -> -gy to gx
            Surface.ROTATION_180 -> -gx to -gy
            Surface.ROTATION_270 -> gy to -gx
            else -> gx to gy
        }
        val planar = sqrt(ux * ux + uy * uy)
        var tx = 0.866f; var ty = 0.5f
        if (planar > 0.5f) {
            val tilt = (planar / SensorManager.GRAVITY_EARTH).coerceIn(0f, 1f)
            tx = (-ux / planar) * tilt + 0.866f * (1f - tilt)
            ty = (uy / planar) * tilt + 0.5f * (1f - tilt)
        }
        val len = sqrt(tx * tx + ty * ty).coerceAtLeast(1e-4f)
        val publishIntervalMs = when (GlassGovernor.quality) {
            0 -> 50L
            1 -> 40L
            else -> 33L
        }
        tiltFilter.onSample(
            targetX = tx / len,
            targetY = ty / len,
            nowMs = event.timestamp / 1_000_000L,
            minPublishIntervalMs = publishIntervalMs,
        )?.let { dir = it }
    }
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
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
): Modifier {
    if (!isGlassSupported()) return this
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    if (reduceDynamicBlur) {
        return background(MaterialTheme.colorScheme.surface, shape)
            .border(GLASS_EDGE_WIDTH, GLASS_EDGE_COLOR, shape)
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
    val resolutionScale = when {
        liveExport -> baseResolutionScale * 0.65f
        staticCache -> (when {
            glassPerformance && weakTier -> 0.14f
            glassPerformance -> 0.18f
            weakTier -> 0.20f
            else -> 0.28f
        } * GlassGovernor.scaleMultiplier()).coerceAtLeast(0.12f)
        else -> baseResolutionScale * GlassGovernor.scaleMultiplier()
    }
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
    val hasLens = !glassPerformance && governorQuality > 0 &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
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
    val governorDispersion = when {
        liveExport -> 0.12f
        staticCache -> GlassGovernor.dispersion() * 0.6f
        else -> GlassGovernor.dispersion()
    }
    val effects: BackdropEffectScope.() -> Unit =
        remember(lensHeightPx, lensAmountPx, hasLens, staticCache, material, press,
            touch, mergeCenter, mergeSize, resolutionScale, governorDispersion, weakTier, governorQuality, liveExport) {
        {
            if (hasLens) {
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
                glassSharedBlurCadenceMs(
                    glassPerformance, weakTier, governorQuality,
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

    return drawBackdrop(
        backdrop = backdrop,
        shape = shapeLambda,
        effects = effects,
        highlight = highlight,
        shadow = shadow,
        onDrawSurface = onDrawSurface,
        exportedBackdrop = exportedBackdrop,
        backdropScale = resolutionScale,
        sharedBlur = if (liveExport) null else sharedBlur,
        recordEveryDraw = liveExport,
        // The bar is static while the pill moves; export at half rate.
        minRecordIntervalMs = if (liveExport) 32L else 0L,
    )
}
