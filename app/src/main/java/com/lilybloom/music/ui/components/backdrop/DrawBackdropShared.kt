/*
 * Vendored from Kyant0/backdrop v2.0.0 (io.github.kyant0:backdrop)
 * https://github.com/Kyant0/backdrop — Copyright 2025 Kyant0, Apache License 2.0
 *
 * Vendored so the library ships as source with this app (binary AARs compiled
 * against older Compose broke at runtime) and to add a backdrop resolution
 * scale for cheaper effect rendering. KMP expect/actual declarations were
 * merged into this single Android source set. Package renamed accordingly.
 */
package com.lilybloom.music.ui.components.backdrop

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.lilybloom.music.ui.components.backdrop.backdrops.LayerBackdrop
import com.lilybloom.music.ui.components.backdrop.internal.recordLayer
import kotlin.math.ceil
import kotlin.math.max

/** Draw from the shared blurred copy, recording it first when this surface is not covered. */
internal fun DrawBackdropNode.drawSharedBackdropImpl(scope: DrawScope): Boolean = with(scope) {
    if (recordEveryDraw) return false
    val spec = sharedBlur ?: return false
    val layerBackdrop = backdrop as? LayerBackdrop ?: return false
    if (layerBlock != null) return false
    val coordinates = layoutCoordinates?.takeIf { it.isAttached } ?: return false
    val layerCoordinates = layerBackdrop.layerCoordinates
        ?.takeIf { it.isAttached } ?: return false
    val origin = runCatching { layerCoordinates.localPositionOf(coordinates) }
        .getOrNull() ?: return false
    val far = runCatching {
        layerCoordinates.localPositionOf(coordinates, Offset(size.width, size.height))
    }.getOrNull() ?: return false
    val rect = Rect(
        left = minOf(origin.x, far.x),
        top = minOf(origin.y, far.y),
        right = maxOf(origin.x, far.x),
        bottom = maxOf(origin.y, far.y)
    )
    val bounds = Rect(
        0f,
        0f,
        layerCoordinates.size.width.toFloat(),
        layerCoordinates.size.height.toFloat()
    )
    if (rect.width > bounds.width + spec.marginPx * 2 ||
        rect.height > bounds.height + spec.marginPx * 2
    ) {
        return false
    }

    syncVersionListener()
    val entry = sharedEntry?.takeIf {
        it.backdrop === layerBackdrop && it.specKey == spec.key
    } ?: obtainSharedEntryImpl(layerBackdrop, spec).also { next ->
        // A spec-key change (governor tier, resolution) moves this
        // surface to a new entry; leave the old one or its layer and
        // participant registration leak for the process lifetime.
        sharedEntry?.let { old ->
            if (old !== next) {
                if (old.participants[this@drawSharedBackdropImpl]?.generation == attachGeneration) {
                    old.participants.remove(this@drawSharedBackdropImpl)
                }
                if (old.participants.isEmpty()) releaseSharedEntry(old)
            }
        }
        sharedEntry = next
    }
    val now = System.nanoTime()
    entry.participants[this@drawSharedBackdropImpl] =
        SharedParticipant(rect, now, attachGeneration)
    // Attached participants keep their union share even while static;
    // only detached registrations are pruned here.
    val stale = entry.participants.entries.filter {
        it.key !== this@drawSharedBackdropImpl && !it.key.isAttached &&
            now - it.value.lastSeenNanos > PARTICIPANT_STALE_NS
    }.map { it.key }
    stale.forEach { entry.participants.remove(it) }
    var needed = rect
    entry.participants.values.forEach { needed = needed.unionWith(it.rect) }
    needed = needed.inflatedBy(spec.marginPx)

    val recorded = entry.recordedUnion
    val covered = recorded != null && recorded.containsRect(needed)
    val version = layerBackdrop.contentVersion
    val sourceChanged = version != entry.recordedVersion
    val elapsedMs = if (entry.lastRecordNanos == 0L) {
        Long.MAX_VALUE
    } else {
        (now - entry.lastRecordNanos) / 1_000_000
    }
    val cadenceDue = elapsedMs >= spec.cadenceMs
    val forceDue = forceRecord && backdropForceDue(
        elapsedMs = elapsedMs,
        minIntervalMs = spec.cadenceMs,
        hasRecord = entry.layer != null && covered,
        immediate = forceImmediateRecord,
    )
    val mustRecord = entry.layer == null || !covered || forceDue
    val sharedRecorded = mustRecord || (sourceChanged && cadenceDue)
    if (sharedRecorded) {
        val headroom = max(spec.marginPx, density * SHARED_HEADROOM_DP)
        var target = when {
            recorded == null -> needed.inflatedBy(headroom)
            !covered -> recorded.unionWith(needed.inflatedBy(headroom))
            recorded.areaPx > needed.areaPx * 2f -> needed.inflatedBy(headroom)
            else -> recorded
        }
        target = target.clampedTo(bounds.inflatedBy(spec.marginPx))
        if (!target.containsRect(needed)) target = target.unionWith(needed)
        recordSharedImpl(scope, entry, spec, layerBackdrop, coordinates, origin, target, version, now)
    }
    val union = entry.recordedUnion ?: return false
    val layer = entry.layer ?: return false
    if (sharedRecorded) {
        forceRecord = false
        forceImmediateRecord = false
    }
    setUsingShared(true)

    if (spec.directDraw) {
        drawSharedCropImpl(scope, layer, union, origin)
        exportDraw = { drawSharedCropImpl(this, layer, union, origin) }
        val currentSize = IntSize(size.width.toInt(), size.height.toInt())
        recordedThisDraw = sharedRecorded ||
            lastSharedRect != rect || lastSharedSize != currentSize
        lastSharedRect = rect
        lastSharedSize = currentSize
    } else {
        val ownLayer = graphicsLayer ?: return false
        val scale = backdropScale
        val pad = padding
        val targetSize = IntSize(
            ((size.width * scale).toInt() + pad.toInt() * 2).coerceAtLeast(1),
            ((size.height * scale).toInt() + pad.toInt() * 2).coerceAtLeast(1)
        )
        val cropOffset = Offset(
            pad + (union.left - origin.x) * scale,
            pad + (union.top - origin.y) * scale
        )
        val cropMoved = recordedPosition?.let {
            (cropOffset - it).getDistance() > 0.5f
        } ?: true
        val cropRecorded = sharedRecorded || cropMoved ||
            recordedSize != targetSize || lastRecordNanos == 0L
        if (cropRecorded) {
            recordLayer(this@drawSharedBackdropImpl, ownLayer, size = targetSize) {
                val canvas = drawContext.canvas
                canvas.translate(cropOffset.x, cropOffset.y)
                drawLayer(layer)
            }
            lastRecordNanos = now
            recordedSize = targetSize
            recordedPosition = cropOffset
            recordedVersion = version
        }
        ownLayer.topLeft =
            if (pad != 0f) IntOffset(-pad.toInt(), -pad.toInt()) else IntOffset.Zero
        drawRecordedBackdrop()
        exportDraw = { drawRecordedBackdrop() }
        recordedThisDraw = cropRecorded
        lastSharedRect = rect
    }

    if (!sharedRecorded && (sourceChanged || forceRecord) && spec.cadenceMs > 0L) {
        scheduleRefresh((spec.cadenceMs - elapsedMs).coerceIn(16, spec.cadenceMs))
    }
    // Static shared source: version listener wakes, no idle check.
    return true
}

/** Blit this surface's window of the shared copy, scaled back up. */
internal fun DrawBackdropNode.drawSharedCropImpl(scope: DrawScope, layer: GraphicsLayer, union: Rect, origin: Offset) = with(scope) {
    val canvas = drawContext.canvas
    canvas.save()
    canvas.translate(union.left - origin.x, union.top - origin.y)
    val scale = backdropScale
    if (scale != 1f) canvas.scale(1f / scale, 1f / scale)
    drawLayer(layer)
    canvas.restore()
}

internal fun DrawBackdropNode.recordSharedImpl(
    scope: DrawScope,
    entry: SharedBlurEntry,
    spec: SharedBlurSpec,
    layerBackdrop: LayerBackdrop,
    coordinates: LayoutCoordinates,
    origin: Offset,
    target: Rect,
    version: Long,
    now: Long
) = with(scope) {
    val graphicsContext = requireGraphicsContext()
    val layer = entry.layer ?: graphicsContext.createGraphicsLayer().also {
        entry.layer = it
        entry.layerContext = graphicsContext
    }
    if (entry.appliedEffects !== spec.effects) {
        entry.effectScope.density = effectScope.density
        entry.effectScope.fontScale = effectScope.fontScale
        entry.effectScope.layoutDirection = effectScope.layoutDirection
        entry.effectScope.size = Size(target.width * backdropScale, target.height * backdropScale)
        entry.effectScope.apply(spec.effects)
        layer.renderEffect = entry.effectScope.renderEffect
        entry.appliedEffects = spec.effects
    }
    val scale = backdropScale
    val layerSize = IntSize(
        ceil(target.width * scale).toInt().coerceAtLeast(1),
        ceil(target.height * scale).toInt().coerceAtLeast(1)
    )
    recordLayer(this@recordSharedImpl, layer, size = layerSize) {
        val canvas = drawContext.canvas
        canvas.translate((origin.x - target.left) * scale, (origin.y - target.top) * scale)
        if (scale != 1f) canvas.scale(scale, scale)
        with(layerBackdrop) {
            drawBackdrop(density = effectScope, coordinates = coordinates, layerBlock = null)
        }
    }
    entry.recordedUnion = target
    entry.recordedVersion = version
    entry.lastRecordNanos = now
    lastAnyRecordNanos = now
}

internal fun DrawBackdropNode.obtainSharedEntryImpl(
    layerBackdrop: LayerBackdrop,
    spec: SharedBlurSpec
): SharedBlurEntry {
    val key = layerBackdrop to spec.key
    return sharedBlurEntries.getOrPut(key) { SharedBlurEntry(layerBackdrop, spec.key) }
}
