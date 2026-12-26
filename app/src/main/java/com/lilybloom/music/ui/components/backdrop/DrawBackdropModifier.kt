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

import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ObserverModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.observeReads
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.lilybloom.music.ui.components.backdrop.backdrops.LayerBackdrop
import com.lilybloom.music.ui.components.backdrop.internal.ShapeProvider
import com.lilybloom.music.ui.components.backdrop.internal.recordLayer
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.max

/** Whether a forced record may run now, or must coalesce into a trailing one. */
internal fun backdropForceDue(
    elapsedMs: Long,
    minIntervalMs: Long,
    hasRecord: Boolean,
    immediate: Boolean,
): Boolean = immediate || !hasRecord || elapsedMs >= minIntervalMs

internal class DrawBackdropNode(
    var backdrop: Backdrop,
    var shapeProvider: ShapeProvider,
    var effects: BackdropEffectScope.() -> Unit,
    var layerBlock: (GraphicsLayerScope.() -> Unit)?,
    var exportedBackdrop: LayerBackdrop?,
    var onDrawBehind: (DrawScope.() -> Unit)?,
    var onDrawBackdrop: DrawScope.(drawBackdrop: DrawScope.() -> Unit) -> Unit,
    var onDrawSurface: (DrawScope.() -> Unit)?,
    var onDrawFront: (DrawScope.() -> Unit)?,
    var backdropScale: Float,
    var sharedBlur: SharedBlurSpec?,
    var recordEveryDraw: Boolean = false,
    var minRecordIntervalMs: Long = 0L
) : LayoutModifierNode, DrawModifierNode, GlobalPositionAwareModifierNode, ObserverModifierNode, Modifier.Node() {

    internal val effectScope =
        object : BackdropEffectScopeImpl() {

            override val shape: Shape get() = shapeProvider.innerShape
        }

    internal var graphicsLayer: GraphicsLayer? = null

    internal var forceRecord = true
    internal var forceImmediateRecord = true
    internal var attachGeneration = 0L
    internal var lastRecordNanos = 0L
    internal var recordedSize: IntSize? = null
    internal var recordedPosition: Offset? = null
    internal var recordedVersion: Long = Long.MIN_VALUE
    private var refreshJob: Job? = null
    private var refreshDeadlineMs = Long.MAX_VALUE

    // Shared-blur state: the entry this surface currently draws from, where
    // it last drew (so the export only re-records on a real change), and the
    // source listener that wakes it when the backdrop content moves.
    internal var sharedEntry: SharedBlurEntry? = null
    internal var lastSharedRect: Rect? = null
    internal var lastSharedSize: IntSize? = null
    private var listeningTo: LayerBackdrop? = null
    private var wakeJob: Job? = null

    /** False while drawing through the fallback chain instead of the shared copy. */
    private var usingShared = true
    private val versionListener: () -> Unit = { onBackdropVersion() }

    /** What the export below replays: the own layer, or a direct shared crop. */
    internal var exportDraw: DrawScope.() -> Unit = { drawRecordedBackdrop() }

    /** True only on the draw that actually re-recorded the backdrop. */
    internal var recordedThisDraw = false

    private val layoutLayerBlock: GraphicsLayerScope.() -> Unit = {
        clip = true
        shape = shapeProvider.shape
        compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
    }

    internal var layoutCoordinates: LayoutCoordinates? by mutableStateOf(null, neverEqualPolicy())

    internal var padding by mutableFloatStateOf(0f)

    private val recordBackdropBlock: (DrawScope.() -> Unit) = {
        val canvas = drawContext.canvas
        val padding = padding
        val scale = backdropScale

        if (padding != 0f) {
            canvas.translate(padding, padding)
        }
        if (scale != 1f) {
            canvas.scale(scale, scale)
        }
        onDrawBackdrop {
            with(backdrop) {
                drawBackdrop(
                    density = effectScope,
                    coordinates = layoutCoordinates,
                    layerBlock = layerBlock
                )
            }
        }
        if (scale != 1f) {
            canvas.scale(1f / scale, 1f / scale)
        }
        if (padding != 0f) {
            canvas.translate(-padding, -padding)
        }
    }

    private val drawBackdropLayer: DrawScope.() -> Unit = {
        val layer = graphicsLayer
        if (layer != null) {
            val padding = padding
            val scale = backdropScale
            val targetSize = IntSize(
                ((size.width * scale).toInt() + padding.toInt() * 2).coerceAtLeast(1),
                ((size.height * scale).toInt() + padding.toInt() * 2).coerceAtLeast(1)
            )
            val now = System.nanoTime()
            val elapsedMs = (now - lastRecordNanos) / 1_000_000
            val position = layoutCoordinates
                ?.takeIf { it.isAttached }
                ?.let { runCatching { it.positionInWindowCompat() }.getOrNull() }
            val movedFar = position != null && recordedPosition != null &&
                (position - recordedPosition!!).getDistance() > CACHE_MOVE_PX
            val sourceChanged = backdrop.contentVersion.let {
                it < 0L || it != recordedVersion
            }
            // The fallback chain follows the same cadence as the shared
            // copy it stands in for; a fixed 280ms here made fallback
            // surfaces lag behind every other glass surface.
            val refreshMs = sharedBlur?.cadenceMs ?: CACHE_REFRESH_MS
            val cadenceDue = sourceChanged && elapsedMs >= refreshMs &&
                now - lastAnyRecordNanos >= CACHE_STAGGER_NS
            val liveDue = recordEveryDraw &&
                (minRecordIntervalMs <= 0L || elapsedMs >= minRecordIntervalMs)
            val forceDue = forceRecord && backdropForceDue(
                elapsedMs = elapsedMs,
                minIntervalMs = FORCE_COALESCE_MS,
                hasRecord = lastRecordNanos != 0L && recordedSize == targetSize,
                immediate = forceImmediateRecord,
            )
            val shouldRecord = liveDue || forceDue ||
                recordedSize != targetSize ||
                lastRecordNanos == 0L ||
                cadenceDue ||
                (movedFar && elapsedMs >= minOf(CACHE_MOVE_REFRESH_MS, refreshMs))
            recordedThisDraw = shouldRecord
            if (shouldRecord) {
                recordLayer(
                    this@DrawBackdropNode,
                    layer,
                    size = targetSize,
                    block = recordBackdropBlock
                )
                lastRecordNanos = now
                lastAnyRecordNanos = now
                recordedSize = targetSize
                recordedPosition = position
                recordedVersion = backdrop.contentVersion
                forceRecord = false
                forceImmediateRecord = false
            } else if (forceRecord) {
                // Trailing capture for the coalesced forced request.
                scheduleRefresh((FORCE_COALESCE_MS - elapsedMs).coerceIn(8, FORCE_COALESCE_MS))
            } else if (recordEveryDraw && minRecordIntervalMs > 0L) {
                scheduleRefresh(
                    (minRecordIntervalMs - elapsedMs).coerceIn(8, minRecordIntervalMs)
                )
            } else if (sourceChanged) {
                scheduleRefresh(
                    (refreshMs - elapsedMs).coerceIn(16, max(16L, refreshMs))
                )
            }
            // Static source: no idle invalidation; the version listener wakes us.

            layer.topLeft =
                if (padding != 0f) IntOffset(-padding.toInt(), -padding.toInt())
                else IntOffset.Zero
            drawRecordedBackdrop()
        }
    }

    // Vendored change: the export below draws the layer this frame already
    // recorded, rather than recording the backdrop a second time. Upstream
    // re-runs the whole capture and effect chain for the export, which doubles
    // the surface's cost on every frame it is exported.
    internal val drawRecordedBackdrop: DrawScope.() -> Unit = {
        val layer = graphicsLayer
        if (layer != null) {
            val scale = backdropScale
            if (scale != 1f) {
                scale(1f / scale, pivot = Offset.Zero) {
                    drawLayer(layer)
                }
            } else {
                drawLayer(layer)
            }
        }
    }

    internal fun scheduleRefresh(waitMs: Long) {
        if (!isAttached) return
        val deadline = System.nanoTime() / 1_000_000 + waitMs
        // Coalesce: keep the earliest pending deadline only.
        if (refreshJob?.isActive == true && refreshDeadlineMs <= deadline) return
        refreshJob?.cancel()
        refreshDeadlineMs = deadline
        val generation = attachGeneration
        refreshJob = coroutineScope.launch {
            delay(waitMs)
            if (generation == attachGeneration) {
                refreshJob = null
                refreshDeadlineMs = Long.MAX_VALUE
                if (isAttached) invalidateDraw()
            }
        }
    }

    private fun cancelPendingRefresh() {
        refreshJob?.cancel()
        refreshJob = null
        refreshDeadlineMs = Long.MAX_VALUE
        wakeJob?.cancel()
        wakeJob = null
    }

    /** Clear exported coordinates only if they are still this node's. */
    fun clearExportedCoordinates() {
        val exported = exportedBackdrop ?: return
        if (exported.layerCoordinates === layoutCoordinates) {
            exported.layerCoordinates = null
        }
    }

    /** Drop out of the shared blur, releasing it when the last surface leaves. */
    fun leaveSharedBlur() {
        sharedEntry?.let { entry ->
            // Only this attach generation's registration is removed.
            if (entry.participants[this]?.generation == attachGeneration) {
                entry.participants.remove(this)
            }
            if (entry.participants.isEmpty()) releaseSharedEntry(entry)
        }
        sharedEntry = null
        lastSharedRect = null
        lastSharedSize = null
        usingShared = true
        listeningTo?.versionListeners?.remove(versionListener)
        listeningTo = null
        wakeJob?.cancel()
        wakeJob = null
    }

    internal fun syncVersionListener() {
        val target = backdrop as? LayerBackdrop
        if (listeningTo === target) return
        listeningTo?.versionListeners?.remove(versionListener)
        listeningTo = target
        target?.versionListeners?.add(versionListener)
    }

    private fun onBackdropVersion() {
        if (!isAttached) return
        val cadenceMs = sharedBlur?.cadenceMs ?: CACHE_REFRESH_MS
        val lastRecord = sharedEntry?.lastRecordNanos
            ?: lastRecordNanos
        val elapsedMs = if (lastRecord == 0L) {
            Long.MAX_VALUE
        } else {
            (System.nanoTime() - lastRecord) / 1_000_000
        }
        if (elapsedMs >= cadenceMs) {
            if (wakeJob?.isActive != true) {
                val generation = attachGeneration
                wakeJob = coroutineScope.launch {
                    if (generation == attachGeneration && isAttached) invalidateDraw()
                }
            }
        } else {
            scheduleRefresh((cadenceMs - elapsedMs).coerceAtLeast(16))
        }
    }

    /** Draw from the shared blurred copy, recording it first when this surface is not covered. */
    private fun DrawScope.drawSharedBackdrop(): Boolean = drawSharedBackdropImpl(this)

    /** Blit this surface's window of the shared copy, scaled back up. */
    private fun DrawScope.drawSharedCrop(layer: GraphicsLayer, union: Rect, origin: Offset) =
        drawSharedCropImpl(this, layer, union, origin)

    private fun DrawScope.recordShared(
        entry: SharedBlurEntry,
        spec: SharedBlurSpec,
        layerBackdrop: LayerBackdrop,
        coordinates: LayoutCoordinates,
        origin: Offset,
        target: Rect,
        version: Long,
        now: Long
    ) = recordSharedImpl(this, entry, spec, layerBackdrop, coordinates, origin, target, version, now)

    private fun obtainSharedEntry(
        layerBackdrop: LayerBackdrop,
        spec: SharedBlurSpec
    ): SharedBlurEntry = obtainSharedEntryImpl(layerBackdrop, spec)

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            placeable.placeWithLayer(IntOffset.Zero, layerBlock = layoutLayerBlock)
        }
    }

    override fun ContentDrawScope.draw() {
        syncVersionListener()
        if (effectScope.update(this, backdropScale)) {
            updateEffects()
        }

        onDrawBehind?.invoke(this)
        if (!drawSharedBackdrop()) {
            setUsingShared(false)
            exportDraw = { drawRecordedBackdrop() }
            drawBackdropLayer()
        }
        onDrawSurface?.invoke(this)
        drawContent()
        onDrawFront?.invoke(this)

        // The export only changes when the backdrop was re-recorded this
        // draw; re-recording it every frame doubled the nav bar's cost.
        if (recordedThisDraw) exportedBackdrop?.let { exported ->
            recordLayer(this@DrawBackdropNode, exported.graphicsLayer) {
                onDrawBehind?.invoke(this)
                exportDraw()
                onDrawSurface?.invoke(this)
                onDrawFront?.invoke(this)
            }
            exported.bumpVersion()
        }
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (coordinates.isAttached) {
            if (backdrop.isCoordinatesDependent) {
                layoutCoordinates = coordinates
            } else {
                if (layoutCoordinates != null) {
                    layoutCoordinates = null
                }
            }
            exportedBackdrop?.layerCoordinates = coordinates
        }
    }

    override fun onObservedReadsChanged() {
        refreshEffects()
    }

    fun refreshEffects() {
        observeEffects()
    }

    private fun observeEffects() {
        observeReads { updateEffects() }
    }

    internal fun setUsingShared(value: Boolean) {
        if (usingShared == value) return
        usingShared = value
        refreshEffects()
    }

    private fun updateEffects() {
        if (!isRenderEffectSupported()) return

        val chain = if (!usingShared) sharedBlur?.fallbackEffects ?: effects else effects
        effectScope.apply(chain)
        graphicsLayer?.renderEffect = effectScope.renderEffect
        padding = effectScope.padding
    }

    override fun onAttach() {
        attachGeneration++
        val graphicsContext = requireGraphicsContext()
        graphicsLayer = graphicsContext.createGraphicsLayer()

        observeEffects()
    }

    override fun onDetach() {
        cancelPendingRefresh()
        leaveSharedBlur()
        val graphicsContext = requireGraphicsContext()
        graphicsLayer?.let { layer ->
            graphicsContext.releaseGraphicsLayer(layer)
            graphicsLayer = null
        }

        effectScope.reset()
        clearExportedCoordinates()
        layoutCoordinates = null
    }
}
