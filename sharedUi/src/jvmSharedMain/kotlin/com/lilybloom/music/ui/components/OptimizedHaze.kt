package com.lilybloom.music.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeEffectScope
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

/** Default sampling fraction: already under a quarter, so 1/20th the pixels. */
const val HAZE_INPUT_SCALE = 0.22f

/** The weak-phone tier's fraction; same frost, fewer pixels through it. */
const val WEAK_HAZE_INPUT_SCALE = 0.15f

/** Keeps Haze's visual style while allowing it to reduce its sampling resolution. Haze 1.x
 * otherwise processes every effect at full resolution, even when a large blur makes those extra
 * source pixels invisible. */
@OptIn(ExperimentalHazeApi::class)
fun Modifier.optimizedHazeEffect(
    state: HazeState,
    style: HazeStyle = HazeStyle.Unspecified,
    inputScale: Float = HAZE_INPUT_SCALE,
    block: (HazeEffectScope.() -> Unit)? = null,
): Modifier = hazeEffect(state, style) {
    this.inputScale = HazeInputScale.Fixed(inputScale)
    block?.invoke(this)
}

/** The frost of the iOS menu panel: what is behind blurred well past legibility, under [fill] at
 * the alpha the panel's slab takes — so a page or the player shows through as colour, not as a
 * page seen through tinted glass. */
fun menuFrost(fill: Color, alpha: Float = MENU_FROST_ALPHA): HazeStyle = HazeStyle(
    backgroundColor = fill,
    tints = listOf(HazeTint(fill.copy(alpha = alpha))),
    blurRadius = 24.dp,
    noiseFactor = 0f,
    fallbackTint = HazeTint(fill),
)

/** [menuFrost] blurred live off [state] rather than off a still — for a panel over something that
 * keeps moving under it, the player's full-screen Spotify Canvas. */
@OptIn(ExperimentalHazeApi::class)
fun Modifier.liveMenuFrost(
    state: HazeState,
    fill: Color,
    alpha: Float = MENU_FROST_ALPHA,
): Modifier =
    optimizedHazeEffect(state = state, style = menuFrost(fill, alpha)) {
        inputScale = HazeInputScale.Fixed(LIVE_FROST_INPUT_SCALE)
        canDrawArea = { true }
    }

private const val LIVE_FROST_INPUT_SCALE = 0.10f

/** How much of the slab covers the frost on the player's drawers and popups. */
const val MENU_FROST_ALPHA = 0.80f

/** The menu panel's charcoal, and the player's — which is dark whatever the theme. */
val MenuFrostDark = Color(0xFF1C1C1E)
