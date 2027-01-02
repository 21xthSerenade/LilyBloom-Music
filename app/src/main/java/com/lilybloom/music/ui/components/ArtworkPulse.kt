package com.lilybloom.music.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.settings.AppSettings

/**
 * The loading state behind artwork and thumbnails: a gentle pulse on the
 * placeholder surface while the image is still fetching, so a tile reads as
 * loading instead of empty. Still when reduce animation is on.
 */
@Composable
fun Modifier.artworkPulse(shape: Shape? = null): Modifier {
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val base = MaterialTheme.colorScheme.surfaceVariant
    if (reduceAnimation) {
        return if (shape != null) background(base, shape) else background(base)
    }
    val transition = rememberInfiniteTransition(label = "artworkPulse")
    val alpha by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "artworkPulseAlpha",
    )
    val color: Color = base.copy(alpha = alpha)
    return if (shape != null) background(color, shape) else background(color)
}
