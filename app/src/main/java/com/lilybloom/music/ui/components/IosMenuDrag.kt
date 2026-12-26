package com.lilybloom.music.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned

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
