/*
 * Vendored from Kyant0/backdrop v2.0.0 (io.github.kyant0:backdrop)
 * https://github.com/Kyant0/backdrop — Copyright 2025 Kyant0, Apache License 2.0
 *
 * Vendored so the library ships as source with this app (binary AARs compiled
 * against older Compose broke at runtime) and to add a backdrop resolution
 * scale for cheaper effect rendering. KMP expect/actual declarations were
 * merged into this single Android source set. Package renamed accordingly.
 */
package com.lilybloom.music.ui.components.backdrop.backdrops

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import android.os.SystemClock
import com.lilybloom.music.ui.components.backdrop.internal.recordLayer
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

fun Modifier.layerBackdrop(
    backdrop: LayerBackdrop,
    recordKey: Any? = null,
    recordCadenceMs: Long = 0L,
    frozen: Boolean = false,
    recordTopPx: Float = Float.POSITIVE_INFINITY,
    recordBottomPx: Float = Float.POSITIVE_INFINITY,
): Modifier = this then LayerBackdropElement(
    backdrop, recordKey, recordCadenceMs, frozen, recordTopPx, recordBottomPx,
)

private class LayerBackdropElement(
    val backdrop: LayerBackdrop,
    val recordKey: Any?,
    val recordCadenceMs: Long,
    val frozen: Boolean,
    val recordTopPx: Float,
    val recordBottomPx: Float,
) : ModifierNodeElement<LayerBackdropNode>() {

    override fun create(): LayerBackdropNode {
        return LayerBackdropNode(
            backdrop, recordKey, recordCadenceMs, frozen, recordTopPx, recordBottomPx,
        )
    }

    override fun update(node: LayerBackdropNode) {
        if (node.backdrop != backdrop) {
            node.clearOwnCoordinates()
            node.cancelTrailing()
            node.backdrop = backdrop
            node.recordedKey = null
            node.recordedSize = null
            node.lastRecordMs = 0L
        }
        if (node.recordKey != recordKey) {
            node.recordKey = recordKey
            node.cancelTrailing()
            node.invalidateDraw()
        }
        node.recordCadenceMs = recordCadenceMs
        node.recordTopPx = recordTopPx
        node.recordBottomPx = recordBottomPx
        if (node.frozen != frozen) {
            node.frozen = frozen
            node.cancelTrailing()
            if (!frozen) node.invalidateDraw()
        }
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "layerBackdrop"
        properties["backdrop"] = backdrop
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is LayerBackdropElement) return false

        if (backdrop != other.backdrop) return false
        if (recordKey != other.recordKey) return false
        if (recordCadenceMs != other.recordCadenceMs) return false
        if (frozen != other.frozen) return false
        if (recordTopPx != other.recordTopPx) return false
        if (recordBottomPx != other.recordBottomPx) return false

        return true
    }

    override fun hashCode(): Int {
        var result = backdrop.hashCode()
        result = 31 * result + (recordKey?.hashCode() ?: 0)
        result = 31 * result + recordCadenceMs.hashCode()
        result = 31 * result + frozen.hashCode()
        result = 31 * result + recordTopPx.hashCode()
        result = 31 * result + recordBottomPx.hashCode()
        return result
    }
}

private class LayerBackdropNode(
    var backdrop: LayerBackdrop,
    var recordKey: Any?,
    var recordCadenceMs: Long,
    var frozen: Boolean,
    var recordTopPx: Float,
    var recordBottomPx: Float,
) : DrawModifierNode, GlobalPositionAwareModifierNode, Modifier.Node() {

    private fun ContentDrawScope.recordBands() {
        val top = recordTopPx.coerceIn(0f, size.height)
        val bottomStart = (size.height - recordBottomPx).coerceIn(0f, size.height)
        if (top >= bottomStart) {
            backdrop.onDraw(this)
            return
        }
        clipRect(top = 0f, bottom = top) { backdrop.onDraw(this@recordBands) }
        clipRect(top = bottomStart, bottom = size.height) {
            backdrop.onDraw(this@recordBands)
        }
    }

    private var ownCoordinates: LayoutCoordinates? = null

    /** Clear only coordinates this node published, never a newer node's. */
    fun clearOwnCoordinates() {
        if (backdrop.layerCoordinates === ownCoordinates) {
            backdrop.layerCoordinates = null
        }
        ownCoordinates = null
    }

    fun cancelTrailing() {
        trailingRecord?.cancel()
        trailingRecord = null
    }

    var recordedKey: Any? = null
    var recordedSize: androidx.compose.ui.geometry.Size? = null
    var lastRecordMs: Long = 0L
    private var trailingRecord: Job? = null

    override fun ContentDrawScope.draw() {
        if (size.width < 1f || size.height < 1f || frozen) {
            drawContent()
            return
        }
        if (recordKey == null) {
            val now = SystemClock.uptimeMillis()
            val elapsed = now - lastRecordMs
            if (recordCadenceMs <= 0L || lastRecordMs == 0L || elapsed >= recordCadenceMs) {
                trailingRecord?.cancel()
                trailingRecord = null
                recordLayer(this@LayerBackdropNode, backdrop.graphicsLayer) {
                    recordBands()
                }
                lastRecordMs = now
                backdrop.bumpVersion()
                drawLayer(backdrop.graphicsLayer)
            } else {
                // Live content stays correct; consumers catch up on the
                // trailing record instead of a full capture every frame.
                drawContent()
                if (trailingRecord?.isActive != true) {
                    val generation = attachGeneration
                    trailingRecord = coroutineScope.launch {
                        delay(recordCadenceMs - elapsed)
                        if (isAttached && generation == attachGeneration) {
                            invalidateDraw()
                        }
                    }
                }
            }
            return
        }
        if (recordedKey != recordKey || recordedSize != size) {
            recordLayer(this@LayerBackdropNode, backdrop.graphicsLayer) {
                recordBands()
            }
            recordedKey = recordKey
            recordedSize = size
            backdrop.bumpVersion()
        }
        drawContent()
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (coordinates.isAttached) {
            ownCoordinates = coordinates
            backdrop.layerCoordinates = coordinates
        }
    }

    private var attachGeneration = 0L

    override fun onAttach() {
        attachGeneration++
    }

    override fun onDetach() {
        cancelTrailing()
        clearOwnCoordinates()
    }
}
