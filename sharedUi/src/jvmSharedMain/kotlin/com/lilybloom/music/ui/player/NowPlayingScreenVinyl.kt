package com.lilybloom.music.ui.player

import com.lilybloom.music.sharedui.resources.*

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import kotlinx.coroutines.delay
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
    LaunchedEffect(vinylSleeve, isPlaying, reduceAnimationForVinyl) {
        if (vinylSleeve && isPlaying && !reduceAnimationForVinyl) {
            while (true) {
                vinylRotation.animateTo(
                    targetValue = vinylRotation.value + 360f,
                    animationSpec = tween(durationMillis = 8_000, easing = LinearEasing),
                )
            }
        }
    }
    val vinylEffectsRunning = vinylSleeve && isPlaying && !reduceAnimationForVinyl
    val vinylPulse = remember { Animatable(1f) }
    LaunchedEffect(vinylEffectsRunning && vinylBeatPulse) {
        if (vinylEffectsRunning && vinylBeatPulse) {
            while (true) {
                vinylPulse.animateTo(
                    targetValue = 1.035f,
                    animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
                )
                vinylPulse.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 350, easing = FastOutSlowInEasing),
                )
                delay(320)
            }
        } else {
            vinylPulse.animateTo(1f, tween(durationMillis = 220, easing = FastOutSlowInEasing))
        }
    }
    val vinylShineAngle = remember { Animatable(0f) }
    LaunchedEffect(vinylEffectsRunning && vinylRingShine) {
        if (vinylEffectsRunning && vinylRingShine) {
            while (true) {
                vinylShineAngle.animateTo(
                    targetValue = vinylShineAngle.value + 360f,
                    animationSpec = tween(durationMillis = 12_000, easing = LinearEasing),
                )
            }
        }
    }
    val vinylRipplePhase = remember { Animatable(0f) }
    LaunchedEffect(vinylEffectsRunning && vinylRippleRings) {
        if (vinylEffectsRunning && vinylRippleRings) {
            while (true) {
                vinylRipplePhase.snapTo(0f)
                vinylRipplePhase.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 4_800, easing = LinearEasing),
                )
            }
        }
    }
    val vinylRippleAlpha = animateFloatAsState(
        targetValue = if (vinylEffectsRunning && vinylRippleRings) 1f else 0f,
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
