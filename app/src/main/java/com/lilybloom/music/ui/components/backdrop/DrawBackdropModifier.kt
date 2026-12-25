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

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.RectangleShape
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
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.ObserverModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.observeReads
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.lilybloom.music.ui.components.backdrop.backdrops.LayerBackdrop
import com.lilybloom.music.ui.components.backdrop.highlight.Highlight
import com.lilybloom.music.ui.components.backdrop.highlight.HighlightElement
import com.lilybloom.music.ui.components.backdrop.internal.ShapeProvider
import com.lilybloom.music.ui.components.backdrop.internal.recordLayer
import com.lilybloom.music.ui.components.backdrop.shadow.InnerShadow
import com.lilybloom.music.ui.components.backdrop.shadow.InnerShadowElement
import com.lilybloom.music.ui.components.backdrop.shadow.Shadow
import com.lilybloom.music.ui.components.backdrop.shadow.ShadowElement
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.max

/** Whether a forced record may run now, or must coalesce into a trailing one. */
internal fun backdropForceDue(
    elapsedMs: Long,
    minIntervalMs: Long,
    hasRecord: Boolean,
    immediate: Boolean,
): Boolean = immediate || !hasRecord || elapsedMs >= minIntervalMs

private val DefaultHighlight = { Highlight.Default }
private val DefaultShadow = { Shadow.Default }
private val DefaultOnDrawBackdrop: DrawScope.(DrawScope.() -> Unit) -> Unit = { it() }

/** Opt-in shared blur: every surface sampling the same [LayerBackdrop] with an equal [key]. */
class SharedBlurSpec(
    val key: Any,
    val marginPx: Float,
    val cadenceMs: Long,
    val directDraw: Boolean,
    val effects: BackdropEffectScope.() -> Unit,
    /** The full per-surface chain, for frames the shared copy cannot place. */
    val fallbackEffects: BackdropEffectScope.() -> Unit
)

fun Modifier.drawPlainBackdrop(
    backdrop: Backdrop,
    shape: () -> Shape,
    effects: BackdropEffectScope.() -> Unit,
    layerBlock: (GraphicsLayerScope.() -> Unit)? = null,
    exportedBackdrop: LayerBackdrop? = null,
    onDrawBehind: (DrawScope.() -> Unit)? = null,
    onDrawBackdrop: DrawScope.(drawBackdrop: DrawScope.() -> Unit) -> Unit = DefaultOnDrawBackdrop,
    onDrawSurface: (DrawScope.() -> Unit)? = null,
    onDrawFront: (DrawScope.() -> Unit)? = null
): Modifier {
    val shapeProvider = ShapeProvider(shape)
    return this
        .then(
            if (layerBlock != null) {
                Modifier.graphicsLayer(layerBlock)
            } else {
                Modifier
            }
        )
        .then(
            DrawBackdropElement(
                backdrop = backdrop,
                shapeProvider = shapeProvider,
                effects = effects,
                layerBlock = layerBlock,
                exportedBackdrop = exportedBackdrop,
                onDrawBehind = onDrawBehind,
                onDrawBackdrop = onDrawBackdrop,
                onDrawSurface = onDrawSurface,
                onDrawFront = onDrawFront,
                backdropScale = 1f,
                sharedBlur = null
            )
        )
}

fun Modifier.drawBackdrop(
    backdrop: Backdrop,
    shape: () -> Shape,
    effects: BackdropEffectScope.() -> Unit,
    highlight: (() -> Highlight?)? = DefaultHighlight,
    shadow: (() -> Shadow?)? = DefaultShadow,
    innerShadow: (() -> InnerShadow?)? = null,
    layerBlock: (GraphicsLayerScope.() -> Unit)? = null,
    exportedBackdrop: LayerBackdrop? = null,
    onDrawBehind: (DrawScope.() -> Unit)? = null,
    onDrawBackdrop: DrawScope.(drawBackdrop: DrawScope.() -> Unit) -> Unit = DefaultOnDrawBackdrop,
    onDrawSurface: (DrawScope.() -> Unit)? = null,
    onDrawFront: (DrawScope.() -> Unit)? = null,
    backdropScale: Float = 1f,
    sharedBlur: SharedBlurSpec? = null,
    recordEveryDraw: Boolean = false,
    minRecordIntervalMs: Long = 0L
): Modifier {
    val shapeProvider = ShapeProvider(shape)
    return this
        .then(
            if (layerBlock != null) {
                Modifier.graphicsLayer(layerBlock)
            } else {
                Modifier
            }
        )
        .then(
            if (innerShadow != null) {
                InnerShadowElement(
                    shapeProvider = shapeProvider,
                    shadow = innerShadow
                )
            } else {
                Modifier
            }
        )
        .then(
            if (shadow != null) {
                ShadowElement(
                    shapeProvider = shapeProvider,
                    shadow = shadow
                )
            } else {
                Modifier
            }
        )
        .then(
            if (highlight != null) {
                HighlightElement(
                    shapeProvider = shapeProvider,
                    highlight = highlight
                )
            } else {
                Modifier
            }
        )
        .then(
            DrawBackdropElement(
                backdrop = backdrop,
                shapeProvider = shapeProvider,
                effects = effects,
                layerBlock = layerBlock,
                exportedBackdrop = exportedBackdrop,
                onDrawBehind = onDrawBehind,
                onDrawBackdrop = onDrawBackdrop,
                onDrawSurface = onDrawSurface,
                onDrawFront = onDrawFront,
                backdropScale = backdropScale.coerceIn(0.025f, 1f),
                sharedBlur = sharedBlur,
                recordEveryDraw = recordEveryDraw,
                minRecordIntervalMs = minRecordIntervalMs
            )
        )
}

private class DrawBackdropElement(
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

private class DrawBackdropNode(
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

    private val effectScope =
        object : BackdropEffectScopeImpl() {

            override val shape: Shape get() = shapeProvider.innerShape
        }

    private var graphicsLayer: GraphicsLayer? = null

    internal var forceRecord = true
    internal var forceImmediateRecord = true
    private var attachGeneration = 0L
    private var lastRecordNanos = 0L
    private var recordedSize: IntSize? = null
    private var recordedPosition: Offset? = null
    private var recordedVersion: Long = Long.MIN_VALUE
    private var refreshJob: Job? = null
    private var refreshDeadlineMs = Long.MAX_VALUE

    // Shared-blur state: the entry this surface currently draws from, where
    // it last drew (so the export only re-records on a real change), and the
    // source listener that wakes it when the backdrop content moves.
    private var sharedEntry: SharedBlurEntry? = null
    private var lastSharedRect: Rect? = null
    private var lastSharedSize: IntSize? = null
    private var listeningTo: LayerBackdrop? = null
    private var wakeJob: Job? = null

    /** False while drawing through the fallback chain instead of the shared copy. */
    private var usingShared = true
    private val versionListener: () -> Unit = { onBackdropVersion() }

    /** What the export below replays: the own layer, or a direct shared crop. */
    private var exportDraw: DrawScope.() -> Unit = { drawRecordedBackdrop() }

    /** True only on the draw that actually re-recorded the backdrop. */
    private var recordedThisDraw = false

    private val layoutLayerBlock: GraphicsLayerScope.() -> Unit = {
        clip = true
        shape = shapeProvider.shape
        compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
    }

    private var layoutCoordinates: LayoutCoordinates? by mutableStateOf(null, neverEqualPolicy())

    private var padding by mutableFloatStateOf(0f)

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
    private val drawRecordedBackdrop: DrawScope.() -> Unit = {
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

    private fun scheduleRefresh(waitMs: Long) {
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

    private fun syncVersionListener() {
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
    private fun DrawScope.drawSharedBackdrop(): Boolean {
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
        } ?: obtainSharedEntry(layerBackdrop, spec).also { next ->
            // A spec-key change (governor tier, resolution) moves this
            // surface to a new entry; leave the old one or its layer and
            // participant registration leak for the process lifetime.
            sharedEntry?.let { old ->
                if (old !== next) {
                    if (old.participants[this@DrawBackdropNode]?.generation == attachGeneration) {
                        old.participants.remove(this@DrawBackdropNode)
                    }
                    if (old.participants.isEmpty()) releaseSharedEntry(old)
                }
            }
            sharedEntry = next
        }
        val now = System.nanoTime()
        entry.participants[this@DrawBackdropNode] =
            SharedParticipant(rect, now, attachGeneration)
        // Attached participants keep their union share even while static;
        // only detached registrations are pruned here.
        val stale = entry.participants.entries.filter {
            it.key !== this@DrawBackdropNode && !it.key.isAttached &&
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
            recordShared(entry, spec, layerBackdrop, coordinates, origin, target, version, now)
        }
        val union = entry.recordedUnion ?: return false
        val layer = entry.layer ?: return false
        if (sharedRecorded) {
            forceRecord = false
            forceImmediateRecord = false
        }
        setUsingShared(true)

        if (spec.directDraw) {
            drawSharedCrop(layer, union, origin)
            exportDraw = { drawSharedCrop(layer, union, origin) }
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
                recordLayer(this@DrawBackdropNode, ownLayer, size = targetSize) {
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
    private fun DrawScope.drawSharedCrop(layer: GraphicsLayer, union: Rect, origin: Offset) {
        val canvas = drawContext.canvas
        canvas.save()
        canvas.translate(union.left - origin.x, union.top - origin.y)
        val scale = backdropScale
        if (scale != 1f) canvas.scale(1f / scale, 1f / scale)
        drawLayer(layer)
        canvas.restore()
    }

    private fun DrawScope.recordShared(
        entry: SharedBlurEntry,
        spec: SharedBlurSpec,
        layerBackdrop: LayerBackdrop,
        coordinates: LayoutCoordinates,
        origin: Offset,
        target: Rect,
        version: Long,
        now: Long
    ) {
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
        recordLayer(this@DrawBackdropNode, layer, size = layerSize) {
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

    private fun obtainSharedEntry(
        layerBackdrop: LayerBackdrop,
        spec: SharedBlurSpec
    ): SharedBlurEntry {
        val key = layerBackdrop to spec.key
        return sharedBlurEntries.getOrPut(key) { SharedBlurEntry(layerBackdrop, spec.key) }
    }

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

    private fun setUsingShared(value: Boolean) {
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

/** Slow cadence for re-recording a cached glass blur. */
private const val CACHE_REFRESH_MS = 280L

/** Forced records closer than this coalesce into one trailing capture. */
private const val FORCE_COALESCE_MS = 32L

/** Extra union kept around the glass, so a fold or slide stays covered. */
private const val SHARED_HEADROOM_DP = 48f

/** A surface unseen this long stops holding the shared union open. */
private const val PARTICIPANT_STALE_NS = 600_000_000L

private class SharedParticipant(
    val rect: Rect,
    val lastSeenNanos: Long,
    val generation: Long,
)

/** One blurred copy of a backdrop, shared by the surfaces sampling it. */
private class SharedBlurEntry(
    val backdrop: LayerBackdrop,
    val specKey: Any
) {
    var layer: GraphicsLayer? = null
    var layerContext: GraphicsContext? = null
    val effectScope = object : BackdropEffectScopeImpl() {

        override val shape: Shape get() = RectangleShape
    }
    var appliedEffects: (BackdropEffectScope.() -> Unit)? = null
    var recordedUnion: Rect? = null
    var recordedVersion: Long = Long.MIN_VALUE
    var lastRecordNanos: Long = 0L
    val participants = mutableMapOf<DrawBackdropNode, SharedParticipant>()
}

/** Live shared blurs, by backdrop and spec key. */
private val sharedBlurEntries = mutableMapOf<Pair<Backdrop, Any>, SharedBlurEntry>()

private fun releaseSharedEntry(entry: SharedBlurEntry) {
    val key = entry.backdrop to entry.specKey
    if (sharedBlurEntries[key] === entry) sharedBlurEntries.remove(key)
    entry.layer?.let { layer -> entry.layerContext?.releaseGraphicsLayer(layer) }
    entry.layer = null
    entry.layerContext = null
    entry.appliedEffects = null
    entry.recordedUnion = null
    entry.effectScope.reset()
}

private fun Rect.unionWith(other: Rect): Rect = Rect(
    left = minOf(left, other.left),
    top = minOf(top, other.top),
    right = maxOf(right, other.right),
    bottom = maxOf(bottom, other.bottom)
)

private fun Rect.inflatedBy(delta: Float): Rect =
    Rect(left - delta, top - delta, right + delta, bottom + delta)

private fun Rect.containsRect(other: Rect): Boolean =
    left <= other.left && top <= other.top &&
        right >= other.right && bottom >= other.bottom

private val Rect.areaPx: Float get() = width * height

private fun Rect.clampedTo(bounds: Rect): Rect = Rect(
    left = left.coerceIn(bounds.left, bounds.right),
    top = top.coerceIn(bounds.top, bounds.bottom),
    right = right.coerceIn(bounds.left, bounds.right),
    bottom = bottom.coerceIn(bounds.top, bounds.bottom)
)

/** A surface that moved this far may refresh sooner, still not per frame. */
private const val CACHE_MOVE_PX = 240f
private const val CACHE_MOVE_REFRESH_MS = 120L

/** Least gap between two surfaces' cadence records, so they stagger. */
private const val CACHE_STAGGER_NS = 40_000_000L

/** When any glass surface last re-recorded, for [CACHE_STAGGER_NS]. */
@Volatile
private var lastAnyRecordNanos = 0L

private fun LayoutCoordinates.positionInWindowCompat(): Offset = positionInWindow()
