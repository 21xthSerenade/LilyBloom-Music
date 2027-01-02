package com.lilybloom.music.ui.player

import com.lilybloom.music.sharedui.resources.*

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** The vinyl sleeve's running animations, as one value. */
internal class NowPlayingVinylMotion(
    val rotation: Animatable<Float, AnimationVector1D>,
    val pulse: Animatable<Float, AnimationVector1D>,
    val shineAngle: Animatable<Float, AnimationVector1D>,
    val ripplePhase: Animatable<Float, AnimationVector1D>,
    val rippleAlpha: State<Float>,
)

/** Remembers the vinyl sleeve's animations; see [NowPlayingScreen]. */
@Composable
internal fun rememberNowPlayingVinylMotion(
    vinylSleeve: Boolean,
    isPlaying: Boolean,
    vinylBeatPulse: Boolean,
    vinylRingShine: Boolean,
    vinylRippleRings: Boolean,
): NowPlayingVinylMotion {
    val reduceAnimationForVinyl by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    val vinylDock = LocalPlayerDock.current
    val vinylRotation = remember { Animatable(vinylDock?.vinylAngle ?: 0f) }
    val vinylPulse = remember { Animatable(1f) }
    val vinylShineAngle = remember { Animatable(0f) }
    val vinylRipplePhase = remember { Animatable(0f) }
    val running = vinylSleeve && isPlaying && !reduceAnimationForVinyl

    // One frame clock drives every vinyl decoration.
    LaunchedEffect(running, vinylBeatPulse, vinylRingShine, vinylRippleRings) {
        if (!running) {
            vinylPulse.snapTo(1f)
            return@LaunchedEffect
        }
        var previous = withFrameNanos { it }
        var pulseMs = 0f
        while (true) {
            val now = withFrameNanos { it }
            val elapsedMs = ((now - previous) / 1_000_000f).coerceIn(0f, 100f)
            previous = now
            vinylRotation.snapTo(vinylRotation.value + elapsedMs * 360f / 8_000f)
            if (vinylRingShine) {
                vinylShineAngle.snapTo(
                    vinylShineAngle.value + elapsedMs * 360f / 12_000f,
                )
            }
            if (vinylRippleRings) {
                vinylRipplePhase.snapTo(
                    (vinylRipplePhase.value + elapsedMs / 4_800f) % 1f,
                )
            }
            if (vinylBeatPulse) {
                pulseMs = (pulseMs + elapsedMs) % 820f
                vinylPulse.snapTo(
                    when {
                        pulseMs < 150f -> 1f + 0.035f * pulseMs / 150f
                        pulseMs < 500f -> 1.035f - 0.035f * (pulseMs - 150f) / 350f
                        else -> 1f
                    },
                )
            } else if (vinylPulse.value != 1f) {
                vinylPulse.snapTo(1f)
            }
        }
    }

    val vinylRippleAlpha = animateFloatAsState(
        targetValue = if (running && vinylRippleRings) 1f else 0f,
        animationSpec = tween(durationMillis = 300),
        label = "vinylRippleAlpha",
    )
    return NowPlayingVinylMotion(
        rotation = vinylRotation,
        pulse = vinylPulse,
        shineAngle = vinylShineAngle,
        ripplePhase = vinylRipplePhase,
        rippleAlpha = vinylRippleAlpha,
    )
}
