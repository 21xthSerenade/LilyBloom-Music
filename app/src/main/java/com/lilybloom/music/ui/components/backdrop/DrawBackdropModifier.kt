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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.max

private val DefaultHighlight = { Highlight.Default }
private val DefaultShadow = { Shadow.Default }
private val DefaultOnDrawBackdrop: DrawScope.(DrawScope.() -> Unit) -> Unit = { it() }

/**
 * Opt-in shared blur: every surface sampling the same [LayerBackdrop] with an
 * equal [key] reuses one blurred copy of the union of their rects (plus
 * [marginPx] of real neighbours for the blur to sample), instead of each
 * surface recording and blurring its own crop. [effects] is the shared stage
 * (colour controls and blur, at the surface's backdrop scale); the surface's
 * own effects then run on its crop of that copy — or, with [directDraw] where
 * there are none left (no lens), the crop is drawn as-is and the surface
 * keeps no layer or effect chain of its own at all.
 *
 * [cadenceMs] is the shortest gap between shared re-records while the source
 * keeps changing. A surface the recorded union does not cover yet always
 * re-records synchronously before it draws, so no surface ever shows an
 * empty or stale-edged first frame. Anything the shared path cannot place
 * (no coordinates yet, a backdrop that is not a [LayerBackdrop]) falls back
 * to the per-surface recording unchanged.
 */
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
    // Vendored addition: records the backdrop into a layer at this fraction of the
    // surface resolution and draws it scaled back up, so the RenderEffect chain
    // processes far fewer pixels. Pixel-sized effect parameters (blur radius, lens
    // refraction) must be pre-multiplied by the same factor by the caller; the blur
    // hides the upscaling. 1f keeps the original full resolution behavior.
    backdropScale: Float = 1f,
    // Vendored addition: share one blurred copy with sibling surfaces; see
    // [SharedBlurSpec]. The shared stage's pixel parameters follow the same
    // pre-multiplication rule as [effects].
    sharedBlur: SharedBlurSpec? = null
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
                backdropScale = backdropScale.coerceIn(0.05f, 1f),
                sharedBlur = sharedBlur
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
    val sharedBlur: SharedBlurSpec?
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
            sharedBlur = sharedBlur
        )
    }

    override fun update(node: DrawBackdropNode) {
        // Only an input the effect chain actually reads earns a cache
        // invalidation; rebuilding the RenderEffect chain on every
        // recomposition was the glass surfaces' main cost.
        val effectsChanged = node.effects !== effects ||
            node.backdropScale != backdropScale ||
            node.shapeProvider.shapeBlock !== shapeProvider.shapeBlock
        if (node.backdrop != backdrop || node.sharedBlur !== sharedBlur) {
            node.leaveSharedBlur()
            node.forceRecord = true
        }
        node.backdrop = backdrop
        node.sharedBlur = sharedBlur
        node.shapeProvider = shapeProvider
        node.effects = effects
        node.layerBlock = layerBlock
        if (node.exportedBackdrop != exportedBackdrop) {
            node.exportedBackdrop?.layerCoordinates = null
            node.exportedBackdrop = exportedBackdrop
        }
        node.onDrawBehind = onDrawBehind
        node.onDrawBackdrop = onDrawBackdrop
        node.onDrawSurface = onDrawSurface
        node.onDrawFront = onDrawFront
        node.backdropScale = backdropScale
        // An effects change is a new RenderEffect chain over the
        // same captured pixels, never a reason to re-capture them:
        // the chain is reapplied to the recorded layer, and a
        // padding or scale change still re-records through the
        // recorded-size check. Forcing a record here made every
        // animated glass parameter (the pill's lens, a menu's
        // fresh lambdas) re-capture its backdrop every frame.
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
    var sharedBlur: SharedBlurSpec?
) : LayoutModifierNode, DrawModifierNode, GlobalPositionAwareModifierNode, ObserverModifierNode, Modifier.Node() {

    private val effectScope =
        object : BackdropEffectScopeImpl() {

            override val shape: Shape get() = shapeProvider.innerShape
        }

    private var graphicsLayer: GraphicsLayer? = null

    // Cached blur: the recorded backdrop layer is reused between draws and
    // only re-recorded on a slow cadence (or when size/effects/backdrop
    // change), instead of re-running the capture and effect chain on every
    // frame a glass surface draws. Every liquid-glass surface shares this
    // node — bottom bar, mini player, top bar, tab pill, menus — so they
    // all get the cache. A skipped record schedules one refresh draw, so
    // the blur still settles on the current content shortly after.
    internal var forceRecord = true
    private var lastRecordNanos = 0L
    private var recordedSize: IntSize? = null
    private var recordedPosition: Offset? = null
    private var recordedVersion: Long = Long.MIN_VALUE
    private var refreshPending = false

    // Shared-blur state: the entry this surface currently draws from, where
    // it last drew (so the export only re-records on a real change), and the
    // source listener that wakes it when the backdrop content moves.
    private var sharedEntry: SharedBlurEntry? = null
    private var lastSharedRect: Rect? = null
    private var lastSharedSize: IntSize? = null
    private var listeningTo: LayerBackdrop? = null
    private var wakePending = false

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
        // Vendored addition: draw the backdrop content downscaled so the recorded
        // layer (and therefore the RenderEffect chain) covers fewer pixels.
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
            // Surfaces share one frame budget: a static surface
            // whose cadence lands in the same frame as another
            // surface's record waits for its scheduled refresh
            // instead of stacking captures into one frame. A moved
            // or resized surface is never held back. A source that
            // has not changed since the last record (a still, a
            // parked page) earns no cadence record at all: the
            // cached blur is already the current picture.
            val sourceChanged = backdrop.contentVersion.let {
                it < 0L || it != recordedVersion
            }
            val cadenceDue = sourceChanged && elapsedMs >= CACHE_REFRESH_MS &&
                now - lastAnyRecordNanos >= CACHE_STAGGER_NS
            val shouldRecord = forceRecord ||
                recordedSize != targetSize ||
                lastRecordNanos == 0L ||
                cadenceDue ||
                (movedFar && elapsedMs >= CACHE_MOVE_REFRESH_MS)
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
            } else if (!refreshPending) {
                // One delayed refresh so the cached blur catches up with
                // the content behind it, without recording every frame.
                // Over a still source that check is rare: it only has to
                // notice the source moving again, and the move itself
                // usually redraws this surface anyway.
                scheduleRefresh(
                    if (sourceChanged) {
                        (CACHE_REFRESH_MS - elapsedMs).coerceIn(16, CACHE_REFRESH_MS)
                    } else {
                        CACHE_IDLE_CHECK_MS
                    }
                )
            }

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
                // Vendored addition: stretch the low resolution layer back over the
                // full surface; the blur in the effect chain masks the upscaling.
                scale(1f / scale, pivot = Offset.Zero) {
                    drawLayer(layer)
                }
            } else {
                drawLayer(layer)
            }
        }
    }

    private fun scheduleRefresh(waitMs: Long) {
        if (refreshPending) return
        refreshPending = true
        coroutineScope.launch {
            delay(waitMs)
            refreshPending = false
            if (isAttached) invalidateDraw()
        }
    }

    /** Drop out of the shared blur, releasing it when the last surface leaves. */
    fun leaveSharedBlur() {
        sharedEntry?.let { entry ->
            entry.participants.remove(this)
            if (entry.participants.isEmpty()) releaseSharedEntry(entry)
        }
        sharedEntry = null
        lastSharedRect = null
        lastSharedSize = null
        usingShared = true
        listeningTo?.versionListeners?.remove(versionListener)
        listeningTo = null
        wakePending = false
    }

    private fun syncVersionListener() {
        val target = if (sharedBlur != null) backdrop as? LayerBackdrop else null
        if (listeningTo === target) return
        listeningTo?.versionListeners?.remove(versionListener)
        listeningTo = target
        target?.versionListeners?.add(versionListener)
    }

    private fun onBackdropVersion() {
        // Fired from inside the source's own draw: never draw here, only
        // wake this surface, at most once per shared cadence. A covered
        // page does not draw, so it never wakes the glass behind it.
        if (!isAttached) return
        val cadenceMs = sharedBlur?.cadenceMs ?: return
        val lastRecord = sharedEntry?.lastRecordNanos ?: 0L
        val elapsedMs = if (lastRecord == 0L) {
            Long.MAX_VALUE
        } else {
            (System.nanoTime() - lastRecord) / 1_000_000
        }
        if (elapsedMs >= cadenceMs) {
            if (!wakePending) {
                wakePending = true
                coroutineScope.launch { if (isAttached) invalidateDraw() }
            }
        } else {
            scheduleRefresh((cadenceMs - elapsedMs).coerceAtLeast(16))
        }
    }

    /**
     * Draw from the shared blurred copy, recording it first when this
     * surface is not covered yet or the source moved past the cadence.
     * False when the shared path cannot place this surface, leaving the
     * per-surface recording to draw exactly as it always has.
     */
    private fun DrawScope.drawSharedBackdrop(): Boolean {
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
        // A union far larger than the source means the coordinates are not
        // in the space this expects; the old path is the safe answer.
        if (rect.width > bounds.width + spec.marginPx * 2 ||
            rect.height > bounds.height + spec.marginPx * 2
        ) {
            return false
        }

        syncVersionListener()
        val entry = sharedEntry?.takeIf {
            it.backdrop === layerBackdrop && it.specKey == spec.key
        } ?: obtainSharedEntry(layerBackdrop, spec).also { sharedEntry = it }
        val now = System.nanoTime()
        entry.participants[this@DrawBackdropNode] = SharedParticipant(rect, now)
        // Surfaces that stopped drawing (covered, behind a sheet) stop
        // holding the union open; they rejoin with a synchronous record
        // before their next draw, so nothing shows an uncovered edge.
        entry.participants.entries.removeAll {
            it.key !== this@DrawBackdropNode &&
                now - it.value.lastSeenNanos > PARTICIPANT_STALE_NS
        }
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
        val mustRecord = entry.layer == null || !covered || forceRecord
        val sharedRecorded = mustRecord || (sourceChanged && cadenceDue)
        if (sharedRecorded) {
            val headroom = max(spec.marginPx, density * SHARED_HEADROOM_DP)
            var target = when {
                recorded == null -> needed.inflatedBy(headroom)
                !covered -> recorded.unionWith(needed.inflatedBy(headroom))
                // Shrink back once the surfaces that needed the wide union
                // are gone, instead of blurring the whole page forever.
                recorded.areaPx > needed.areaPx * 2f -> needed.inflatedBy(headroom)
                else -> recorded
            }
            target = target.clampedTo(bounds.inflatedBy(spec.marginPx))
            if (!target.containsRect(needed)) target = target.unionWith(needed)
            recordShared(entry, spec, layerBackdrop, coordinates, origin, target, version, now)
        }
        val union = entry.recordedUnion ?: return false
        val layer = entry.layer ?: return false
        forceRecord = false
        // Before the blit: a surface coming off the fallback chain must not
        // draw its shared crop through the full chain for one frame.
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
            // Lens mode: crop the shared copy into this surface's own
            // layer, where its lens effect runs. The crop re-records only
            // when the shared copy or the window onto it actually moved.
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

        if (!sharedRecorded) {
            scheduleRefresh(
                if (sourceChanged && spec.cadenceMs > 0L) {
                    (spec.cadenceMs - elapsedMs).coerceIn(16, spec.cadenceMs)
                } else {
                    CACHE_IDLE_CHECK_MS
                }
            )
        }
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
        wakePending = false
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
        // A state the effects read moved (an animated lens amount):
        // reapply the chain to the cached capture. The capture
        // itself refreshes on its own cadence below.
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

        // Shared surfaces carry only their own stage (the lens); the blur
        // already happened in the shared copy. Off that copy, the full
        // chain stands in so the surface is never sharp for a frame.
        val chain = if (!usingShared) sharedBlur?.fallbackEffects ?: effects else effects
        effectScope.apply(chain)
        graphicsLayer?.renderEffect = effectScope.renderEffect
        padding = effectScope.padding
    }

    override fun onAttach() {
        val graphicsContext = requireGraphicsContext()
        graphicsLayer = graphicsContext.createGraphicsLayer()

        observeEffects()
    }

    override fun onDetach() {
        leaveSharedBlur()
        val graphicsContext = requireGraphicsContext()
        graphicsLayer?.let { layer ->
            graphicsContext.releaseGraphicsLayer(layer)
            graphicsLayer = null
        }

        effectScope.reset()
        layoutCoordinates = null
        exportedBackdrop?.layerCoordinates = null
    }
}

/** Slow cadence for re-recording a cached glass blur. */
private const val CACHE_REFRESH_MS = 280L

/** Rare check over a still source, just to notice it moving again. */
private const val CACHE_IDLE_CHECK_MS = 2_000L

/** Extra union kept around the glass, so a fold or slide stays covered. */
private const val SHARED_HEADROOM_DP = 48f

/** A surface unseen this long stops holding the shared union open. */
private const val PARTICIPANT_STALE_NS = 600_000_000L

private class SharedParticipant(val rect: Rect, val lastSeenNanos: Long)

/** One blurred copy of a backdrop, shared by the surfaces sampling it. */
private class SharedBlurEntry(
    val backdrop: LayerBackdrop,
    val specKey: Any
) {
    var layer: GraphicsLayer? = null
    var layerContext: GraphicsContext? = null
    // The shared copy is a rectangular union crop and its stage is only
    // colour controls and blur, neither of which reads the shape; the
    // shape-reading lens stays per surface, on that surface's own scope.
    val effectScope = object : BackdropEffectScopeImpl() {

        override val shape: Shape get() = RectangleShape
    }
    var appliedEffects: (BackdropEffectScope.() -> Unit)? = null
    var recordedUnion: Rect? = null
    var recordedVersion: Long = Long.MIN_VALUE
    var lastRecordNanos: Long = 0L
    val participants = mutableMapOf<DrawBackdropNode, SharedParticipant>()
}

/**
 * Live shared blurs, by backdrop and spec key. Draw-phase only, so plain
 * main-thread access; an entry is released when its last surface leaves.
 */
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
