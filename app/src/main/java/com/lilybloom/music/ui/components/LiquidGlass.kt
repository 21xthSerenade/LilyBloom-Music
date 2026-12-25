package com.lilybloom.music.ui.components

import android.app.ActivityManager
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.Surface
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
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
import com.lilybloom.music.ui.components.backdrop.Backdrop
import com.lilybloom.music.ui.components.backdrop.BackdropEffectScope
import com.lilybloom.music.ui.components.backdrop.SharedBlurSpec
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.lilybloom.music.ui.components.backdrop.backdrops.LayerBackdrop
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
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.atan2
import kotlin.math.sqrt

/** Whether the liquid glass nav bar is turned on — see [AppSettings.liquidGlass]. */
val LocalLiquidGlassEnabled = staticCompositionLocalOf { false }

/** The backdrop content (app UI) that a liquid glass surface samples from. */
val LocalAppBackdrop = staticCompositionLocalOf<Backdrop> { error("No AppBackdrop provided") }

/** Where a [liquidGlass] surface composed under it also records the glass it draws. */
internal val LocalGlassExport = compositionLocalOf<LayerBackdrop?> { null }

/** Static scenes record the shared blur once and reuse it. */
val LocalLiquidGlassStaticCache = staticCompositionLocalOf { false }

/** Live export while the selection pill moves: no governor or shared blur. */
internal val LocalGlassLiveExport = compositionLocalOf { false }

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


/** Visual quality tiers shared by glass, blur, motion, and backdrop capture. */
internal enum class VisualQuality { High, Balanced, Performance }

/** One policy for every expensive visual path; settings keep their own meaning. */
internal data class VisualPerformancePolicy(
    val quality: VisualQuality,
    val fullscreenBlurScale: Float,
    val lyricBlurScale: Float,
    val parallaxScale: Float,
    val backdropRecordCadenceMs: Long,
    val ambientAnimated: Boolean,
    val sensorMinIntervalMs: Long,
)

internal fun visualPerformancePolicy(
    glassPerformance: Boolean,
    weakTier: Boolean,
    governorQuality: Int,
    reduceDynamicBlur: Boolean,
): VisualPerformancePolicy {
    val quality = when {
        reduceDynamicBlur || governorQuality <= 0 || (glassPerformance && weakTier) ->
            VisualQuality.Performance
        glassPerformance || weakTier || governorQuality == 1 -> VisualQuality.Balanced
        else -> VisualQuality.High
    }
    // Root capture cadence matches the shared-blur cadence that consumes
    // it; recording the whole page faster than that is wasted work.
    return when (quality) {
        VisualQuality.High -> VisualPerformancePolicy(
            quality, 1f, 1f, 1f, 64L, true, 16L,
        )
        VisualQuality.Balanced -> VisualPerformancePolicy(
            quality, 0.7f, 0.6f, 0.75f, 128L, false, 24L,
        )
        VisualQuality.Performance -> VisualPerformancePolicy(
            quality, 0.45f, 0.35f, 0.5f, 192L, false, 33L,
        )
    }
}

/**
 * Shared-blur re-record cadence: the same number the root capture uses.
 * Weak tier, frost and the governor already chose that cadence inside
 * [visualPerformancePolicy]; multiplying it again per mode stacked the
 * penalties (weak + governor floor reached 768ms, weak frost 1024ms)
 * while the root kept recording at 192ms nobody consumed. The shared
 * copy is a small low-resolution crop, so matching the root cadence
 * costs no extra full-page capture and bounds glass lag at 192ms.
 */
internal fun glassSharedBlurCadenceMs(
    glassPerformance: Boolean,
    weakTier: Boolean,
    governorQuality: Int,
): Long = visualPerformancePolicy(
    glassPerformance = glassPerformance,
    weakTier = weakTier,
    governorQuality = governorQuality,
    reduceDynamicBlur = false,
).backdropRecordCadenceMs

/**
 * Tilt smoothing for the glass light. The old fixed 0.14 step per
 * SENSOR_DELAY_UI event (~66ms) needed ~440ms to cover 63% of a tilt
 * and ~1s for 90%, which read as lag. This filter is time-based
 * (80ms time constant at any sensor rate) and only publishes when the
 * direction moved past the deadband and the publish interval elapsed,
 * so faster sampling never turns into per-event effect rebuilds.
 */
internal class GlassTiltFilter(
    private val tauMs: Float = 80f,
    private val deadband: Float = 0.02f,
) {
    private var x = 0.866f
    private var y = 0.5f
    private var published = Offset(0.866f, 0.5f)
    private var lastSampleMs = Long.MIN_VALUE
    private var lastPublishMs = Long.MIN_VALUE

    /** Feeds one normalized target; returns the direction to publish, if any. */
    fun onSample(
        targetX: Float,
        targetY: Float,
        nowMs: Long,
        minPublishIntervalMs: Long,
    ): Offset? {
        val dtMs = if (lastSampleMs == Long.MIN_VALUE) {
            16L
        } else {
            (nowMs - lastSampleMs).coerceIn(1L, 250L)
        }
        lastSampleMs = nowMs
        val alpha = 1f - exp(-dtMs / tauMs)
        val nx = x + (targetX - x) * alpha
        val ny = y + (targetY - y) * alpha
        val len = sqrt(nx * nx + ny * ny).coerceAtLeast(1e-4f)
        x = nx / len
        y = ny / len
        if (abs(x - published.x) <= deadband &&
            abs(y - published.y) <= deadband
        ) {
            return null
        }
        if (lastPublishMs != Long.MIN_VALUE &&
            nowMs - lastPublishMs < minPublishIntervalMs
        ) {
            return null
        }
        lastPublishMs = nowMs
        published = Offset(x, y)
        return published
    }
}

@Composable
internal fun rememberVisualPerformancePolicy(): VisualPerformancePolicy {
    val glassPerformance by AppSettings.glassPerformance.collectAsStateWithLifecycle()
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    return visualPerformancePolicy(
        glassPerformance = glassPerformance,
        weakTier = rememberWeakGlassTier(),
        governorQuality = GlassGovernor.quality,
        reduceDynamicBlur = reduceDynamicBlur,
    )
}

/** Refresh-aware frame classification; intervals are pacing, not GPU time. */
internal class FrameGovernorLogic(refreshRateHz: Float = 60f) {
    var refreshRateHz: Float = refreshRateHz.coerceIn(30f, 240f)
        set(value) { field = value.coerceIn(30f, 240f) }
    var quality: Int = 2
        private set
    private var slowFrames = 0
    private var cleanFrames = 0

    fun onFrame(frameMs: Float): Int {
        val budgetMs = 1000f / refreshRateHz
        when {
            // Idle or background gaps say nothing about rendering cost.
            frameMs <= 0f || frameMs > 250f -> {
                slowFrames = 0; cleanFrames = 0
            }
            // Sustained load drops a tier, a lone hitch does not: every
            // quality change recomposes the app policy and every glass
            // surface and re-records the shared blur, so flapping on
            // single slow frames cost more than the glass it saved.
            frameMs > budgetMs * 2.05f -> {
                cleanFrames = 0
                slowFrames += 2
                if (slowFrames >= SLOW_SCORE_TO_DROP && quality > 0) {
                    quality--; slowFrames = 0
                }
            }
            frameMs > budgetMs * 1.2f -> {
                cleanFrames = 0
                if (++slowFrames >= SLOW_SCORE_TO_DROP && quality > 0) {
                    quality--; slowFrames = 0
                }
            }
            else -> {
                if (slowFrames > 0) slowFrames--
                // About four clean seconds raise quality one tier.
                // At the top tier the counter stays at zero instead of
                // growing for the whole session.
                if (quality < 2 &&
                    ++cleanFrames >= (refreshRateHz * 4f).toInt()
                ) {
                    quality++; cleanFrames = 0
                } else if (quality >= 2) {
                    cleanFrames = 0
                }
            }
        }
        return quality
    }

    private companion object {
        /** Slow score that drops one tier: ~6 slow or 3 heavy frames. */
        const val SLOW_SCORE_TO_DROP = 6
    }
}

/** Governor: slow frames cut resolution, cadence, dispersion, specular. */
private object GlassGovernor {
    var quality by mutableIntStateOf(2)
        private set
    private val logic = FrameGovernorLogic()
    private var surfaces = 0
    private var lastFrameNs = 0L
    private var displayManager: DisplayManager? = null
    private var displayId = 0
    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(id: Int) = Unit
        override fun onDisplayRemoved(id: Int) = Unit
        override fun onDisplayChanged(id: Int) {
            if (id != displayId) return
            // Refresh-rate changes apply live, without recreating surfaces.
            displayManager?.getDisplay(id)?.refreshRate?.let { rate ->
                if (rate > 0f) logic.refreshRateHz = rate
            }
        }
    }
    private val callback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNs: Long) {
            if (surfaces <= 0) { lastFrameNs = 0L; return }
            if (lastFrameNs != 0L) {
                val frameMs = (frameTimeNs - lastFrameNs) / 1_000_000f
                quality = logic.onFrame(frameMs)
            }
            lastFrameNs = frameTimeNs
            Choreographer.getInstance().postFrameCallback(this)
        }
    }
    fun surfaceEntered(context: Context) {
        val display = context.display
        if (display != null && display.refreshRate > 0f) {
            logic.refreshRateHz = display.refreshRate
        }
        if (++surfaces == 1) {
            displayId = display?.displayId ?: 0
            displayManager = context.applicationContext
                .getSystemService(DisplayManager::class.java)
            displayManager?.registerDisplayListener(
                displayListener,
                Handler(Looper.getMainLooper()),
            )
            lastFrameNs = 0L
            Choreographer.getInstance().postFrameCallback(callback)
        }
    }
    fun surfaceLeft() {
        if (--surfaces <= 0) {
            surfaces = 0
            Choreographer.getInstance().removeFrameCallback(callback)
            displayManager?.unregisterDisplayListener(displayListener)
            displayManager = null
        }
    }
    fun scaleMultiplier(): Float = when (quality) { 0 -> 0.40f; 1 -> 0.65f; else -> 1f }
    fun dispersion(): Float = when (quality) { 0 -> 0f; 1 -> 0.12f; else -> 0.32f }
    fun specMultiplier(): Float = when (quality) { 0 -> 0f; 1 -> 0.5f; else -> 1f }
}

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
