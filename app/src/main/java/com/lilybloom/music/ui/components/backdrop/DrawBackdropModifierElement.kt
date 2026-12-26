/*
 * Vendored from Kyant0/backdrop v2.0.0 (io.github.kyant0:backdrop)
 * https://github.com/Kyant0/backdrop — Copyright 2025 Kyant0, Apache License 2.0
 * Split from DrawBackdropModifier.kt during the responsibility refactor.
 */
package com.lilybloom.music.ui.components.backdrop

import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import com.lilybloom.music.ui.components.backdrop.backdrops.LayerBackdrop
import com.lilybloom.music.ui.components.backdrop.internal.ShapeProvider

internal class DrawBackdropElement(
    val backdrop: Backdrop,
    val shapeProvider: ShapeProvider,
    val effects: BackdropEffectScope.() -> Unit,
    val layerBlock: (GraphicsLayerScope.() -> Unit)?,
    val exportedBackdrop: LayerBackdrop?,
    val onDrawBehind: (DrawScope.() -> Unit)?,
    val onDrawBackdrop: DrawScope.(drawBackdrop: DrawScope.() -> Unit) -> Unit,
    val onDrawSurface: (DrawScope.() -> Unit)?,
    val onDrawFront: (DrawScope.() -> Unit)?,
    val backdropScale: Float,
    val sharedBlur: SharedBlurSpec?,
    val recordEveryDraw: Boolean = false,
    val minRecordIntervalMs: Long = 0L
) : ModifierNodeElement<DrawBackdropNode>() {

    override fun create(): DrawBackdropNode {
        return DrawBackdropNode(
            backdrop = backdrop,
            shapeProvider = shapeProvider,
            effects = effects,
            layerBlock = layerBlock,
            exportedBackdrop = exportedBackdrop,
            onDrawBehind = onDrawBehind,
            onDrawBackdrop = onDrawBackdrop,
            onDrawSurface = onDrawSurface,
            onDrawFront = onDrawFront,
            backdropScale = backdropScale,
            sharedBlur = sharedBlur,
            recordEveryDraw = recordEveryDraw,
            minRecordIntervalMs = minRecordIntervalMs
        )
    }

    override fun update(node: DrawBackdropNode) {
        val effectsChanged = node.effects !== effects ||
            node.backdropScale != backdropScale ||
            node.shapeProvider.shapeBlock !== shapeProvider.shapeBlock
        val sharedChanged = node.sharedBlur?.key != sharedBlur?.key ||
            node.sharedBlur?.cadenceMs != sharedBlur?.cadenceMs ||
            node.sharedBlur?.directDraw != sharedBlur?.directDraw ||
            node.sharedBlur?.marginPx != sharedBlur?.marginPx
        if (node.backdrop != backdrop) {
            // New source identity: must refresh promptly.
            node.leaveSharedBlur()
            node.forceRecord = true
            node.forceImmediateRecord = true
        } else if (sharedChanged) {
            // Spec change only: coalesce with the cadence.
            node.leaveSharedBlur()
            node.forceRecord = true
        }
        node.backdrop = backdrop
        node.sharedBlur = sharedBlur
        node.shapeProvider = shapeProvider
        node.effects = effects
        node.layerBlock = layerBlock
        if (node.exportedBackdrop != exportedBackdrop) {
            node.clearExportedCoordinates()
            node.exportedBackdrop = exportedBackdrop
            if (exportedBackdrop != null) {
                node.forceRecord = true
                node.forceImmediateRecord = true
            }
        }
        node.onDrawBehind = onDrawBehind
        node.onDrawBackdrop = onDrawBackdrop
        node.onDrawSurface = onDrawSurface
        node.onDrawFront = onDrawFront
        node.backdropScale = backdropScale
        if (node.recordEveryDraw != recordEveryDraw) {
            node.recordEveryDraw = recordEveryDraw
            if (recordEveryDraw) node.forceRecord = true
        }
        node.minRecordIntervalMs = minRecordIntervalMs
        if (effectsChanged) node.refreshEffects()
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "drawBackdrop"
        properties["backdrop"] = backdrop
        properties["shapeProvider"] = shapeProvider
        properties["effects"] = effects
        properties["layerBlock"] = layerBlock
        properties["exportedBackdrop"] = exportedBackdrop
        properties["onDrawBehind"] = onDrawBehind
        properties["onDrawBackdrop"] = onDrawBackdrop
        properties["onDrawSurface"] = onDrawSurface
        properties["onDrawFront"] = onDrawFront
        properties["sharedBlur"] = sharedBlur
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DrawBackdropElement) return false

        if (backdrop != other.backdrop) return false
        if (shapeProvider != other.shapeProvider) return false
        if (effects != other.effects) return false
        if (layerBlock != other.layerBlock) return false
        if (exportedBackdrop != other.exportedBackdrop) return false
        if (onDrawBehind != other.onDrawBehind) return false
        if (onDrawBackdrop != other.onDrawBackdrop) return false
        if (onDrawSurface != other.onDrawSurface) return false
        if (onDrawFront != other.onDrawFront) return false
        if (backdropScale != other.backdropScale) return false
        if (sharedBlur !== other.sharedBlur) return false
        if (recordEveryDraw != other.recordEveryDraw) return false
        if (minRecordIntervalMs != other.minRecordIntervalMs) return false

        return true
    }

    override fun hashCode(): Int {
        var result = backdrop.hashCode()
        result = 31 * result + shapeProvider.hashCode()
        result = 31 * result + effects.hashCode()
        result = 31 * result + (layerBlock?.hashCode() ?: 0)
        result = 31 * result + (exportedBackdrop?.hashCode() ?: 0)
        result = 31 * result + (onDrawBehind?.hashCode() ?: 0)
        result = 31 * result + onDrawBackdrop.hashCode()
        result = 31 * result + (onDrawSurface?.hashCode() ?: 0)
        result = 31 * result + (onDrawFront?.hashCode() ?: 0)
        result = 31 * result + backdropScale.hashCode()
        result = 31 * result + (sharedBlur?.hashCode() ?: 0)
        result = 31 * result + recordEveryDraw.hashCode()
        result = 31 * result + minRecordIntervalMs.hashCode()
        return result
    }
}
