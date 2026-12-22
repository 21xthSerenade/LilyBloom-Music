package com.lilybloom.music.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced

/** Where the ⋮ or ⋯ that opened a menu sits, so the menu can hang off that button rather than rise
 * from the bottom of the screen. */
object MenuAnchor {
    private var bounds: Rect? = null
    private var recordedAt = 0L

    /** Where the finger holding a ⋮ or ⋯ currently is, in window coordinates, while it is down. A
     * long press opens the menu under that same finger; the panel reads this to highlight the row
     * the finger slides onto, the iOS press-hold-drag gesture. */
    private val dragPosition = mutableStateOf<Offset?>(null)
    val dragPositionState: State<Offset?> get() = dragPosition

    /** The last held release: where the finger lifted after holding long enough for the menu to
     * have opened under it, and when. */
    private val heldRelease = mutableStateOf<Pair<Offset, Long>?>(null)
    val heldReleaseState: State<Pair<Offset, Long>?> get() = heldRelease

    internal fun updateDrag(position: Offset?) {
        dragPosition.value = position
    }

    // Armed only once an open panel has seen this finger still down:
    // a slow tap that opens the menu on release was never armed, so its
    // lift cannot also pick the row under the button.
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

/** Marks this — a ⋮ or ⋯ button — as what a menu hangs off: its bounds go to [MenuAnchor] the
 * moment it is pressed, without taking the press from the button's own click. */
@Composable
fun Modifier.menuAnchor(): Modifier {
    val anchor = remember { AnchorCoordinates() }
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
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id }
                        ?: event.changes.firstOrNull()
                    if (change == null) break
                    if (!change.pressed) {
                        // Held long enough for a long press to have opened
                        // the menu under this finger: the lift selects.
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

private class AnchorCoordinates {
    var coordinates: LayoutCoordinates? = null
}

/** Leaves this — a row's ⋮ — out of the picture a hold takes of its row (see
 * [longPressMenuClickable]): the lifted row is the thing the menu is about, and a ⋮ on it would
 * offer the very menu already open under it. */
@Composable
fun Modifier.leftOutOfHeldPicture(): Modifier {
    val position = remember { HeldPosition() }
    return this
        .layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            // Only read while a hold is being captured, and only the held
            // row's own button is inside what it covers.
            val capturing = LongPressOrigin.capturing
            if (capturing != null && position.center?.let(capturing::contains) == true) {
                layout(0, placeable.height) {}
            } else {
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            }
        }
        // Kept from the last time it was placed: while collapsed it isn't.
        .onPlaced { position.center = it.boundsInWindow().center }
}

private class HeldPosition {
    var center: Offset? = null
}
