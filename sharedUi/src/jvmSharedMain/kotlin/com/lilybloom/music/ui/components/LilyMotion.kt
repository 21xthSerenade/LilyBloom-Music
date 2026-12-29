package com.lilybloom.music.ui.components

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

/** Shared iOS-style motion: springs first, bounce only where momentum earns it. */
object LilyMotion {
    fun <T> smooth(): FiniteAnimationSpec<T> = spring(dampingRatio = 1f, stiffness = 160f)

    fun <T> snappy(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.85f, stiffness = 320f)

    fun <T> sheet(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.82f, stiffness = 380f)

    fun <T> press(): FiniteAnimationSpec<T> = spring(dampingRatio = 1f, stiffness = 1_100f)

    fun <T> bouncy(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.7f, stiffness = 180f)
}

@Composable
fun Modifier.iosPressScale(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.97f,
    reduceMotion: Boolean = false,
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reduceMotion) pressedScale else 1f,
        animationSpec = LilyMotion.press(),
        label = "iosPressScale",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
