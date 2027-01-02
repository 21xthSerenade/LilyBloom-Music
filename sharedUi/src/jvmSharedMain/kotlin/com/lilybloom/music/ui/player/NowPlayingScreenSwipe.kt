package com.lilybloom.music.ui.player

import androidx.compose.ui.unit.offset
import com.lilybloom.music.sharedui.resources.*

import androidx.compose.animation.core.Animatable
import kotlinx.coroutines.launch
import kotlinx.coroutines.channels.Channel
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/** The swipe-settle animation and the offset feed that drives it, as one value. */
internal class NowPlayingSwipeSettle(
    val settle: Animatable<Float, AnimationVector1D>,
    val setOffset: (Float) -> Unit,
)

/** Remembers the player's swipe-settle animation; see [NowPlayingScreen]. */
@Composable
internal fun rememberNowPlayingSwipeSettle(): NowPlayingSwipeSettle {
    val swipeSettle = remember { Animatable(0f) }
    val swipeTargets = remember { Channel<Float>(Channel.CONFLATED) }
    LaunchedEffect(swipeTargets) {
        for (target in swipeTargets) {
            val newest = swipeTargets.tryReceive().getOrNull() ?: target
            launch {
                if (newest != swipeSettle.targetValue) {
                    swipeSettle.animateTo(newest, spring(stiffness = Spring.StiffnessMediumLow))
                }
            }
        }
    }
    val setSwipeOffset: (Float) -> Unit = { swipeTargets.trySend(it) }
    return NowPlayingSwipeSettle(settle = swipeSettle, setOffset = setSwipeOffset)
}
