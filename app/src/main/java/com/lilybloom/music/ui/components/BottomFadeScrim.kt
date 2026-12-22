package com.lilybloom.music.ui.components

import androidx.compose.animation.core.EaseInCubic
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp

/** The strip the tab bar alone needs, above the gesture inset. Generous on purpose: the ramp below
 * spends most of its run at an alpha too low to see, and that long invisible lead-in is what hides
 * where the layer begins. */
private val FADE_HEIGHT = 180.dp

/** Taller once the mini player is stacked on top of the tab bar — by the 56dp the pill-shaped bar
 * now stands, plus the 8dp gap above it and the run the ramp wants over both. */
private val FADE_HEIGHT_WITH_MINI_PLAYER = 254.dp

/** How many colour stops the ramp is cut into. A two-stop gradient is interpolated linearly in the
 * shader, which is both the wrong curve and — across a strip this tall in a near-flat colour. */
private const val STOPS = 16

/** The floor the floating bars sit on: the page's own colour, faded in from nothing at the top to
 * solid at the very bottom. */
@Composable
fun BottomFadeScrim(
    modifier: Modifier = Modifier,
    withMiniPlayer: Boolean = false,
    /** The colour to fade in — whatever the page is painting at the foot of the screen. The theme's
     * background on a tab, and on a detail page the tint its wash has settled into down here
     * rather than the wash itself. */
    pageColor: Color = MaterialTheme.colorScheme.background,
) {
    // The gesture bar sits below the tab pill and wants covering too, so it is
    // added on rather than being part of the fade's own run.
    val inset = floatingBarInsets.asPaddingValues().calculateBottomPadding()
    val height by animateDpAsState(
        targetValue = inset + if (withMiniPlayer) FADE_HEIGHT_WITH_MINI_PLAYER else FADE_HEIGHT,
        // Matches the beat the mini player takes to appear, so the floor grows
        // with it instead of snapping ahead of it.
        animationSpec = tween(220),
        label = "bottomScrimHeight",
    )

    val brush = remember(pageColor) {
        Brush.verticalGradient(
            // A cubic ease-in rather than a straight ramp: the alpha then holds under a few
            // percent for the first half of the strip, which is what stops the eye from finding
            // the line where the layer starts.
            colorStops = Array(STOPS) { i ->
                val t = i / (STOPS - 1f)
                t to pageColor.copy(alpha = EaseInCubic.transform(t))
            },
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .background(brush),
    )
}

/** How far above the floating bars the page stops taking touches. A tap that just misses the top of
 * the mini player belongs to it, not to whatever row the feed happens to have scrolled under
 * there. */
private val TAP_GUARD_MARGIN = 8.dp

/** A dead strip across the foot of the screen, as tall as the floating bars plus
 * [TAP_GUARD_MARGIN], so a thumb that misses a tab or the mini player lands on nothing rather than
 * on a song or an album passing under the bars — which played it. */
@Composable
fun FloatingBarsTapGuard(
    barsHeight: () -> Int,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .layout { measurable, constraints ->
                val bars = barsHeight()
                val height = if (bars <= 0) 0 else (bars + TAP_GUARD_MARGIN.roundToPx())
                val placeable = measurable.measure(
                    Constraints.fixed(
                        width = constraints.maxWidth,
                        height = height.coerceAtMost(constraints.maxHeight),
                    ),
                )
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            }
            .pointerInput(Unit) {
                // Being hit at all is what keeps the page underneath from
                // being hit. Consumed as well, so nothing above it in the tree
                // reads a tap out of it either.
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent().changes.forEach { it.consume() }
                    }
                }
            },
    )
}
