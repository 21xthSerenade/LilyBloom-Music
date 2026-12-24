package com.lilybloom.music.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.ui.components.MENU_FROST_ALPHA
import com.lilybloom.music.ui.components.MenuFrostDark
import com.lilybloom.music.ui.components.liveMenuFrost
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/** The ⋯ menu's frost, for the player's own drawers and popups: a still of the player. */
@Stable
interface PlayerFrost {
    /** What [capture] takes its still of. */
    @Composable
    fun Modifier.frostSource(): Modifier

    /** Takes a still of [frostSource] on its next frame, for the panels to blur. */
    fun capture()

    /** Lets the still go, once nothing is up to blur it. */
    fun release()

    /** Paints this — a drawer, a popup card — in [shape]. */
    @Composable
    fun Modifier.frostPanel(shape: Shape, fill: Color): Modifier
}

/** The player's frost, for whatever is drawn over it. */
val LocalPlayerFrost = staticCompositionLocalOf<PlayerFrost?> { null }

/** The player's outermost frame: the player itself, the source of [frost]'s still. */
@Composable
internal fun FrostedPlayerFrame(
    modifier: Modifier,
    /** [LocalPlayerChrome] for the player, not for what is drawn over it. */
    chrome: Boolean,
    /** [LocalChromeSoftened], alongside [chrome]. */
    softened: Boolean = false,
    frost: PlayerFrost?,
    live: Boolean,
    /** Read off composition, so a panel opening recomposes nothing here. */
    overlayOpen: () -> Boolean,
    overlays: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    if (frost != null && !live) {
        val open by rememberUpdatedState(overlayOpen)
        LaunchedEffect(frost) {
            snapshotFlow { open() }.collectLatest { up ->
                if (up) {
                    frost.capture()
                } else {
                    delay(FROST_RELEASE_DELAY_MS)
                    frost.release()
                }
            }
        }
    }
    Box(modifier.fillMaxSize()) {
        val source = if (frost != null) with(frost) { Modifier.frostSource() } else Modifier
        Box(Modifier.fillMaxSize().then(source)) {
            CompositionLocalProvider(
                LocalPlayerChrome provides chrome,
                LocalChromeSoftened provides softened,
                content = content,
            )
        }
        CompositionLocalProvider(LocalPlayerFrost provides frost?.takeIf { !live }) {
            overlays()
        }
    }
}

/** Longer than any panel's exit, so none loses its frost on the way out. */
private const val FROST_RELEASE_DELAY_MS = 400L

/** The ⋯ menu's and the drawers' panel, in [shape]. */
@Composable
fun Modifier.playerMenuSurface(
    shape: Shape,
    hazeState: HazeState?,
    /** How much of the charcoal slab covers the frost. */
    slabAlpha: Float = MENU_FROST_ALPHA,
): Modifier {
    val reduceDynamicBlur by PlayerSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val frost = LocalPlayerFrost.current
    return clip(shape).then(
        when {
            reduceDynamicBlur || (frost == null && hazeState == null) -> Modifier.background(MenuFrostDark)
            frost != null -> with(frost) { Modifier.frostPanel(shape, MenuFrostDark.copy(alpha = slabAlpha)) }
            else -> Modifier.liveMenuFrost(hazeState!!, MenuFrostDark, slabAlpha)
        },
    )
}

/** The ⋯ menu's own panel — its thinner slab and hairline rim. */
@Composable
fun Modifier.playerBarSurface(shape: Shape, hazeState: HazeState?): Modifier {
    val plain by PlayerSettings.disableBlendEffects.collectAsStateWithLifecycle()
    return playerMenuSurface(shape, hazeState, slabAlpha = if (plain) 0.70f else 0.45f)
        .border(0.5.dp, Color.White.copy(alpha = 0.10f), shape)
}
