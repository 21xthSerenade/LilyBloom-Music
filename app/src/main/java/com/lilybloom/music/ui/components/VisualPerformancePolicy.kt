package com.lilybloom.music.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.performance.GlassThermalLevel

/** Visual quality tiers shared by blur, ambient, and Glass Stage motion. */
internal enum class VisualQuality { High, Balanced, Performance }

/** One policy for expensive visual paths outside liquid glass. */
internal data class VisualPerformancePolicy(
    val quality: VisualQuality,
    val fullscreenBlurScale: Float,
    val lyricBlurScale: Float,
    val parallaxScale: Float,
    val ambientAnimated: Boolean,
    val sensorMinIntervalMs: Long,
)

@Composable
internal fun rememberVisualPerformancePolicy(): VisualPerformancePolicy {
    val glassPerformance by AppSettings.glassPerformance.collectAsStateWithLifecycle()
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val thermalLevel = rememberGlassThermalLevel()
    val configured = when {
        reduceDynamicBlur -> VisualPerformancePolicy(
            VisualQuality.Performance, 0.45f, 0.35f, 1f, false, 64L,
        )
        glassPerformance -> VisualPerformancePolicy(
            VisualQuality.Balanced, 0.7f, 0.6f, 1f, false, 48L,
        )
        else -> VisualPerformancePolicy(
            VisualQuality.High, 1f, 1f, 1f, true, 32L,
        )
    }
    // The thermal governor only ever degrades the configured policy, and
    // only at runtime: Cool returns it untouched, Warm caps the blur scales
    // at the Balanced tier (aurora drift keeps the user's own choice), Hot
    // drops to the Performance tier with the drift off. The user's toggles
    // themselves are never written.
    return when (thermalLevel) {
        GlassThermalLevel.Cool -> configured
        GlassThermalLevel.Warm -> configured.copy(
            quality = if (configured.quality == VisualQuality.High) {
                VisualQuality.Balanced
            } else {
                configured.quality
            },
            fullscreenBlurScale = minOf(configured.fullscreenBlurScale, 0.7f),
            lyricBlurScale = minOf(configured.lyricBlurScale, 0.6f),
            sensorMinIntervalMs = maxOf(configured.sensorMinIntervalMs, 48L),
        )
        GlassThermalLevel.Hot -> configured.copy(
            quality = VisualQuality.Performance,
            fullscreenBlurScale = minOf(configured.fullscreenBlurScale, 0.45f),
            lyricBlurScale = minOf(configured.lyricBlurScale, 0.35f),
            ambientAnimated = false,
            sensorMinIntervalMs = maxOf(configured.sensorMinIntervalMs, 64L),
        )
    }
}
