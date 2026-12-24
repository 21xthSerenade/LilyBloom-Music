package com.lilybloom.music.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced

/** Where the ⋮ or ⋯ that opened a menu sits, so the menu can hang off that button rather. */
object MenuAnchor {
    private var bounds: Rect? = null
    private var recordedAt = 0L

    /** Where the finger holding a ⋮ or ⋯ currently is, in window coordinates, while it is down. */
    private val dragPosition = mutableStateOf<Offset?>(null)
    val dragPositionState: State<Offset?> get() = dragPosition

    /** The last held release: where the finger lifted after holding long enough for the menu. */
    private val heldRelease = mutableStateOf<Pair<Offset, Long>?>(null)
    val heldReleaseState: State<Pair<Offset, Long>?> get() = heldRelease

    internal fun updateDrag(position: Offset?) {
        dragPosition.value = position
    }

    private var heldReleaseArmed = false

    fun armHeldRelease() {
        heldReleaseArmed = true
    }

    internal fun beginDrag() {
        heldReleaseArmed = false
    }

    internal fun recordHeldRelease(position: Offset) {
        if (heldReleaseArmed) {
            heldRelease.value = position to System.nanoTime()
        }
        heldReleaseArmed = false
    }

    fun consumeHeldRelease() {
        heldRelease.value = null
    }

    internal fun record(bounds: Rect) {
        this.bounds = bounds
        recordedAt = System.nanoTime()
    }

    /** The button this opening was a tap on, in window coordinates, or null. */
    fun consume(): Rect? {
        val anchor = bounds?.takeIf { System.nanoTime() - recordedAt < FRESH_NANOS }
        bounds = null
        return anchor
    }

    private const val FRESH_NANOS = 3_000_000_000L
}

/**
 * Marks this — a ⋮ or ⋯ button — as what a menu hangs off. With [onHold],
 * holding the button opens the menu under the finger (the upstream
 * long-press opening), the drag highlights rows through [MenuAnchor], and
 * releasing picks the highlighted row; the button's own click is swallowed
 * so it cannot reopen the menu after a held pick.
 */
@Composable
fun Modifier.menuAnchor(onHold: (() -> Unit)? = null): Modifier {
    val anchor = remember { AnchorCoordinates() }
    val currentOnHold by rememberUpdatedState(onHold)
    return this
        .onPlaced { anchor.coordinates = it }
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(
                    requireUnconsumed = false,
                    pass = PointerEventPass.Initial,
                )
                val button = anchor.coordinates?.takeIf { it.isAttached }
                    ?.boundsInWindow()
                button?.let { MenuAnchor.record(it) }
                MenuAnchor.beginDrag()
                fun windowPosition(local: Offset): Offset? =
                    button?.let { it.topLeft + local }
                MenuAnchor.updateDrag(windowPosition(down.position))
                val downAt = System.nanoTime()
                var holdOpened = false
                while (true) {
                    val remainingMs = if (currentOnHold != null && !holdOpened) {
                        HELD_MS - (System.nanoTime() - downAt) / 1_000_000L
                    } else {
                        null
                    }
                    val event = if (remainingMs != null) {
                        if (remainingMs <= 0L) {
                            holdOpened = true
                            currentOnHold?.invoke()
                            continue
                        }
                        kotlinx.coroutines.withTimeoutOrNull(remainingMs) {
                            awaitPointerEvent(PointerEventPass.Initial)
                        } ?: continue
                    } else {
                        awaitPointerEvent(PointerEventPass.Initial)
                    }
                    val change = event.changes.firstOrNull { it.id == down.id }
                        ?: event.changes.firstOrNull()
                    if (change == null) break
                    if (holdOpened) change.consume()
                    if (!change.pressed) {
                        if (System.nanoTime() - downAt >= HELD_NANOS) {
                            windowPosition(change.position)?.let {
                                MenuAnchor.recordHeldRelease(it)
                            }
                        }
                        break
                    }
                    MenuAnchor.updateDrag(windowPosition(change.position))
                }
                MenuAnchor.updateDrag(null)
            }
        }
}

/** A hold this long has opened the menu under the finger (long press). */
private const val HELD_NANOS = 280_000_000L
private const val HELD_MS = 280L

private class AnchorCoordinates {
    var coordinates: LayoutCoordinates? = null
}

/** Leaves this — a row's ⋮ — out of the picture a hold takes of its row (see. */
@Composable
fun Modifier.leftOutOfHeldPicture(): Modifier {
    val position = remember { HeldPosition() }
    return this
        .layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            val capturing = LongPressOrigin.capturing
            if (capturing != null && position.center?.let(capturing::contains) == true) {
                layout(0, placeable.height) {}
            } else {
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            }
        }
        .onPlaced { position.center = it.boundsInWindow().center }
}

private class HeldPosition {
    var center: Offset? = null
}
