package com.lilybloom.music.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.settings.AppSettings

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
    return when {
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
}
