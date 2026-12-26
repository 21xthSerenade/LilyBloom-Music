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
internal const val VIBRANCY = 1f
internal const val BLUR_RADIUS_DP = 8f
internal const val LENS_HEIGHT = 0.5f
internal const val LENS_AMOUNT = 0.5f
internal const val LENS_MAX_DP = 48f
internal const val SURFACE_OPACITY = 0.4f

/** Resolution fraction the glass surface records and processes its backdrop at. */
internal const val GLASS_RESOLUTION_SCALE = 0.12f

/** The blur and resolution under [AppSettings.glassPerformance]. */
internal const val FROST_BLUR_RADIUS_DP = 16f
internal const val FROST_RESOLUTION_SCALE = 0.10f

/** The weak-phone tier: same glass, same choices. */
internal const val WEAK_BLUR_RADIUS_DP = 6f
internal const val WEAK_RESOLUTION_SCALE = 0.06f
internal const val WEAK_FROST_BLUR_RADIUS_DP = 12f
internal const val WEAK_FROST_RESOLUTION_SCALE = 0.05f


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
            quality, 0.7f, 0.6f, 1f, 128L, false, 16L,
        )
        VisualQuality.Performance -> VisualPerformancePolicy(
            quality, 0.45f, 0.35f, 1f, 192L, false, 16L,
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
 * (50ms time constant at any sensor rate) and only publishes when the
 * direction moved past the deadband and the publish interval elapsed,
 * so faster sampling never turns into per-event effect rebuilds.
 */
internal class GlassTiltFilter(
    private val tauMs: Float = 50f,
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
internal object GlassGovernor {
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
