package com.lilybloom.music.ui.components

import androidx.compose.animation.core.EaseInOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** How far below the top bar's controls the fade runs out. */
private val FADE_RUN = 16.dp

/** Where down the strip it starts handing over to the page beneath. */
private const val FOOT_FADE_START = 0.6f

/** Enough stops that the eased fade does not band across a near-flat colour. */
private const val FOOT_FADE_STOPS = 8

/** Apple's scroll edge at the top of the screen, as a gradient mask. */
@Composable
fun TopFadeBlur(
    pageColor: Color,
    modifier: Modifier = Modifier,
) {
    val fade = Brush.verticalGradient(
        colorStops = Array(FOOT_FADE_STOPS + 2) { i ->
            if (i == 0) {
                0f to pageColor.copy(alpha = pageColor.alpha * 0.92f)
            } else {
                val t = (i - 1) / FOOT_FADE_STOPS.toFloat()
                val at = FOOT_FADE_START + (1f - FOOT_FADE_START) * t
                at to pageColor.copy(
                    alpha = pageColor.alpha * 0.92f * (1f - EaseInOut.transform(t)),
                )
            }
        },
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(topBarHeight() + FADE_RUN)
            .background(fade),
    )
}
