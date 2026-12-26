package com.lilybloom.music.ui.components

import android.provider.Settings
import com.lilybloom.music.ui.player.PlayerBackHandler
import com.lilybloom.music.ui.player.additiveChrome
import com.lilybloom.music.ui.utils.containSheetGestures
import com.lilybloom.music.ui.components.backdrop.Backdrop
import com.lilybloom.music.ui.components.backdrop.drawBackdrop
import com.lilybloom.music.ui.components.backdrop.effects.blur
import com.lilybloom.music.ui.components.backdrop.effects.colorControls
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.components.backdrop.backdrops.SnapshotBackdrop
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

/** The colours of an iOS-style menu panel: a charcoal or frost slab with its own label. */
@Immutable
data class IosMenuColors(
    val dark: Boolean,
    val fill: Color,
    val rim: Color,
    val label: Color,
    val secondaryLabel: Color,
    val separator: Color,
    /** The rounded fill under the row a finger is on. */
    val pressed: Color,
)

private val DarkMenu = IosMenuColors(
    dark = true,
    fill = Color(0xFF1C1C1E),
    rim = Color.White.copy(alpha = 0.10f),
    label = Color.White.copy(alpha = 0.75f),
    secondaryLabel = Color.White.copy(alpha = 0.60f),
    separator = Color.White.copy(alpha = 0.10f),
    pressed = Color.White.copy(alpha = 0.10f),
)

/** [DarkMenu] with "Disable blend effects" on. */
private val PlainDarkMenu = DarkMenu.copy(
    label = Color.White,
    secondaryLabel = Color.White.copy(alpha = 0.70f),
)

private val LightMenu = IosMenuColors(
    dark = false,
    fill = Color(0xFFF6F6F7),
    rim = Color.Black.copy(alpha = 0.06f),
    label = Color(0xFF1A1A1A),
    secondaryLabel = Color(0xFF1A1A1A).copy(alpha = 0.55f),
    separator = Color.Black.copy(alpha = 0.09f),
    pressed = Color.Black.copy(alpha = 0.07f),
)


/** The rows of one open menu, registered by window bounds, so a finger that presses. */
internal class MenuDragRegistry {
    class Entry(
        val bounds: () -> Rect?,
        val onClick: () -> (() -> Unit)?,
        val enabled: () -> Boolean,
    )

    val entries = mutableMapOf<Any, Entry>()
    val highlighted = mutableStateOf<Any?>(null)

    private fun entryAt(position: Offset): Map.Entry<Any, Entry>? =
        entries.entries.firstOrNull { (_, entry) ->
            entry.enabled() && entry.onClick() != null &&
                entry.bounds()?.contains(position) == true
        }

    fun highlightAt(position: Offset) {
        highlighted.value = entryAt(position)?.key
    }

    /** Picks the row under [position]; true when one was picked. */
    fun selectAt(position: Offset): Boolean {
        val entry = entryAt(position) ?: return false
        highlighted.value = null
        entry.value.onClick()?.invoke()
        return true
    }
}

internal val LocalMenuDragRegistry = compositionLocalOf<MenuDragRegistry?> { null }

/** One row's registration with the open menu's [MenuDragRegistry]. */
internal class MenuDragTargetState {
    val id = Any()
    var bounds: Rect? = null
}

@Composable
internal fun rememberMenuDragTarget(
    onClick: (() -> Unit)?,
    enabled: Boolean,
): Pair<MenuDragRegistry?, MenuDragTargetState?> {
    val registry = LocalMenuDragRegistry.current
    val state = remember { MenuDragTargetState() }
    val currentOnClick by rememberUpdatedState(onClick)
    val currentEnabled by rememberUpdatedState(enabled)
    DisposableEffect(registry, state) {
        registry?.entries?.put(
            state.id,
            MenuDragRegistry.Entry(
                bounds = { state.bounds },
                onClick = { currentOnClick },
                enabled = { currentEnabled },
            ),
        )
        onDispose {
            registry?.entries?.remove(state.id)
            if (registry?.highlighted?.value == state.id) {
                registry.highlighted.value = null
            }
        }
    }
    return registry to state.takeIf { registry != null }
}

/** Press-hold-drag on a menu row: nothing is consumed until the finger travels past the. */
internal fun Modifier.menuDragSelect(
    registry: MenuDragRegistry?,
    state: MenuDragTargetState?,
): Modifier {
    if (registry == null || state == null) return this
    return this
        .onGloballyPositioned { state.bounds = it.boundsInWindow() }
        .pointerInput(registry, state) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (down.isConsumed) return@awaitEachGesture
                var dragging = false
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id }
                        ?: event.changes.firstOrNull()
                    if (change == null) break
                    val windowPosition = (state.bounds?.topLeft ?: Offset.Zero) +
                        change.position
                    if (!change.pressed) {
                        if (dragging) {
                            change.consume()
                            registry.selectAt(windowPosition)
                        }
                        break
                    }
                    if (!dragging &&
                        (change.position - down.position).getDistance() >
                        viewConfiguration.touchSlop
                    ) {
                        dragging = true
                    }
                    if (dragging) {
                        change.consume()
                        registry.highlightAt(windowPosition)
                    }
                }
                if (dragging) registry.highlighted.value = null
            }
        }
}

/** The panel colours for the theme in force. */
@Composable
fun iosMenuColors(): IosMenuColors {
    val plain by AppSettings.disableBlendEffects.collectAsStateWithLifecycle()
    return when {
        MaterialTheme.colorScheme.background.luminance() >= 0.5f -> LightMenu
        plain -> PlainDarkMenu
        else -> DarkMenu
    }
}

/** The panel's silhouette: a large, continuously curved corner. */
val IosMenuShape: Shape = RoundedCornerShape(30.dp).continuous()

/** [IosMenuShape]'s plain rounded-rect twin, for a shadow drawn while it scales. */
internal val IosMenuShadowShape: Shape = RoundedCornerShape(30.dp)

/** Wide enough for "Remove from listening history" on one line or two. */
val IosMenuWidth = 256.dp

/** Shadow, slab and rim — the menu's material, without its contents. */
@Composable
fun Modifier.iosMenuPanel(
    colors: IosMenuColors = iosMenuColors(),
    translucent: Boolean = false,
    backdrop: Backdrop? = null,
    hazeState: HazeState? = null,
    /** Paints the slab in this instead, as the held-item menu does to match its item's plate. */
    fillOverride: Color? = null,
    rimOverride: Color? = null,
    /** False where the caller casts [iosMenuShadow] itself, apart from the panel. */
    castsShadow: Boolean = true,
): Modifier {
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val plain by AppSettings.disableBlendEffects.collectAsStateWithLifecycle()
    val blurs = translucent && !reduceDynamicBlur
    val backdropFrost = blurs && backdrop != null && isGlassSupported()
    val hazeFrost = blurs && !backdropFrost && hazeState != null
    val fill = fillOverride ?: if (backdropFrost || hazeFrost) {
        colors.fill.copy(alpha = if (!colors.dark) 0.72f else if (plain) 0.80f else 0.60f)
    } else {
        colors.fill
    }
    val shadowed = if (castsShadow) iosMenuShadow() else this
    val surface = if (hazeFrost) {
        val style = remember(colors, fill) { menuFrost(colors.fill, alpha = fill.alpha) }
        shadowed.clip(IosMenuShape).optimizedHazeEffect(state = hazeState, style = style)
    } else if (backdropFrost) {
        shadowed.menuBackdropFrost(backdrop, IosMenuShape, fill)
    } else {
        shadowed.clip(IosMenuShape).background(fill)
    }
    return surface
        .clip(IosMenuShape)
        .border(0.5.dp, rimOverride ?: colors.rim, IosMenuShape)
}

/** The shadow the menu panel casts. */
fun Modifier.iosMenuShadow(shape: Shape = IosMenuShape): Modifier = shadow(
    elevation = 24.dp,
    shape = shape,
    ambientColor = Color.Black.copy(alpha = 0.30f),
    spotColor = Color.Black.copy(alpha = 0.30f),
)

/** The menu panel's frost drawn from a recorded [backdrop], in [shape] under [fill]. */
fun Modifier.menuBackdropFrost(backdrop: Backdrop, shape: Shape, fill: Color): Modifier = drawBackdrop(
    backdrop = backdrop,
    shape = { shape },
    effects = {
        colorControls(saturation = 1.8f)
        blur(MENU_BLUR.toPx() * MENU_BACKDROP_SCALE)
    },
    highlight = null,
    shadow = null,
    onDrawSurface = { drawRect(fill) },
    backdropScale = MENU_BACKDROP_SCALE,
)

private val MENU_BLUR = 24.dp
private const val MENU_BACKDROP_SCALE = 0.16f

/** The longest a menu waits for its frost's still before growing without it. */
internal const val STILL_WAIT_MS = 150L
