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
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInWindow
import com.lilybloom.music.ui.components.backdrop.backdrops.LayerBackdrop

/** Slow cadence for re-recording a cached glass blur. */
internal const val CACHE_REFRESH_MS = 280L

/** Forced records closer than this coalesce into one trailing capture. */
internal const val FORCE_COALESCE_MS = 32L

/** Extra union kept around the glass, so a fold or slide stays covered. */
internal const val SHARED_HEADROOM_DP = 48f

/** A surface unseen this long stops holding the shared union open. */
internal const val PARTICIPANT_STALE_NS = 600_000_000L

internal class SharedParticipant(
    val rect: Rect,
    val lastSeenNanos: Long,
    val generation: Long,
)

/** One blurred copy of a backdrop, shared by the surfaces sampling it. */
internal class SharedBlurEntry(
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
internal val sharedBlurEntries = mutableMapOf<Pair<Backdrop, Any>, SharedBlurEntry>()

internal fun releaseSharedEntry(entry: SharedBlurEntry) {
    val key = entry.backdrop to entry.specKey
    if (sharedBlurEntries[key] === entry) sharedBlurEntries.remove(key)
    entry.layer?.let { layer -> entry.layerContext?.releaseGraphicsLayer(layer) }
    entry.layer = null
    entry.layerContext = null
    entry.appliedEffects = null
    entry.recordedUnion = null
    entry.effectScope.reset()
}

internal fun Rect.unionWith(other: Rect): Rect = Rect(
    left = minOf(left, other.left),
    top = minOf(top, other.top),
    right = maxOf(right, other.right),
    bottom = maxOf(bottom, other.bottom)
)

internal fun Rect.inflatedBy(delta: Float): Rect =
    Rect(left - delta, top - delta, right + delta, bottom + delta)

internal fun Rect.containsRect(other: Rect): Boolean =
    left <= other.left && top <= other.top &&
        right >= other.right && bottom >= other.bottom

internal val Rect.areaPx: Float get() = width * height

internal fun Rect.clampedTo(bounds: Rect): Rect = Rect(
    left = left.coerceIn(bounds.left, bounds.right),
    top = top.coerceIn(bounds.top, bounds.bottom),
    right = right.coerceIn(bounds.left, bounds.right),
    bottom = bottom.coerceIn(bounds.top, bounds.bottom)
)

/** A surface that moved this far may refresh sooner, still not per frame. */
internal const val CACHE_MOVE_PX = 240f
internal const val CACHE_MOVE_REFRESH_MS = 120L

/** Least gap between two surfaces' cadence records, so they stagger. */
internal const val CACHE_STAGGER_NS = 40_000_000L

/** When any glass surface last re-recorded, for [CACHE_STAGGER_NS]. */
@Volatile
internal var lastAnyRecordNanos = 0L

internal fun LayoutCoordinates.positionInWindowCompat(): Offset = positionInWindow()
