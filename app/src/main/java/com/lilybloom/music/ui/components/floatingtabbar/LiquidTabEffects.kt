package com.lilybloom.music.ui.components.floatingtabbar

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.lilybloom.music.ui.components.backdrop.backdrops.LayerBackdrop
import com.lilybloom.music.ui.components.backdrop.backdrops.layerBackdrop
import kotlin.math.abs
import kotlin.math.roundToInt

/** `null`: icons follow the selection. The expanded bar forces it while the pill is lifted. */
internal val LocalTabFilled = compositionLocalOf<Boolean?> { null }

/** Lifted pill over resting pill: 78 dp over 56 dp. */
internal const val LIFTED_PILL_SCALE = 78f / 56f

/** Magnification of icons and labels seen through the lens. */
private const val LENS_CONTENT_SCALE = 1.2f

/** How much wider the whole bar gets while held. */
internal val BAR_PRESS_GROW = 16.dp

/**
 * The layer only the lens can see: every tab in its filled state. Invisible on
 * screen (alpha 0) but recorded into [backdrop], which the pill samples.
 */
@Composable
internal fun FilledTabRow(
    tabs: List<FloatingTabBarTab>,
    sizes: FloatingTabBarSizes,
    backdrop: LayerBackdrop,
    motion: GlassPillMotion,
    modifier: Modifier,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(sizes.tabSpacing),
        modifier = modifier
            .clearAndSetSemantics {}
            .alpha(0f)
            .layerBackdrop(backdrop),
    ) {
        CompositionLocalProvider(LocalTabFilled provides true) {
            tabs.forEach { tab ->
                Tab(
                    icon = tab.icon,
                    title = tab.title,
                    isInline = false,
                    modifier = Modifier
                        .weight(1f)
                        .padding(sizes.tabExpandedContentPadding)
                        .graphicsLayer {
                            val s = 1f + (LENS_CONTENT_SCALE - 1f) * motion.material
                            scaleX = s
                            scaleY = s
                        },
                )
            }
        }
    }
}

/** Light added over the bar while held: an even wash plus a soft spot under the pill. */
internal fun Modifier.pressGlow(strength: () -> Float, centerX: () -> Float): Modifier =
    drawBehind {
        val p = strength()
        if (p <= 0f) return@drawBehind
        drawRect(Color.White.copy(alpha = 0.08f * p), blendMode = BlendMode.Plus)
        drawRect(
            brush = Brush.radialGradient(
                0.5f to Color.White.copy(alpha = 0.15f * p),
                1f to Color.Transparent,
                center = Offset(centerX().coerceIn(0f, size.width), size.height / 2f),
                radius = size.minDimension * 1.5f,
            ),
            blendMode = BlendMode.Plus,
        )
    }

/**
 * Press on the selected tab lifts the pill at once; a horizontal drag anywhere
 * in the row lifts and carries it. Events are watched on the Initial pass, so a
 * drag or a long hold can take the release away from the tab's own click.
 */
internal suspend fun PointerInputScope.liquidPillGestures(
    step: () -> Float,
    selected: () -> Int,
    lastIndex: () -> Int,
    isRtl: () -> Boolean,
    motion: GlassPillMotion,
    onStart: (Int) -> Unit,
    onPreview: (Int) -> Unit,
    onShift: (Float) -> Unit,
    onShiftEnd: () -> Unit,
    onCommit: (Int) -> Unit,
) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
    val stepPx = step()
    val start = selected()
    if (start < 0 || stepPx <= 0f) return@awaitEachGesture
    val direction = if (isRtl()) -1f else 1f
    val logicalX = if (isRtl()) size.width - down.position.x else down.position.x
    var lifted = (logicalX / stepPx).toInt() == start
    var dragging = false
    var committed = false
    var travel = 0f
    var target = start
    onStart(start)
    if (lifted) motion.startDrag()
    try {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) {
                val held = change.uptimeMillis - down.uptimeMillis >=
                    viewConfiguration.longPressTimeoutMillis
                if (dragging || (lifted && held)) change.consume()
                committed = dragging
                break
            }
            val delta = change.positionChange().x
            travel += delta * direction
            if (!dragging && abs(travel) > viewConfiguration.touchSlop) {
                dragging = true
                if (!lifted) {
                    motion.startDrag()
                    lifted = true
                }
            }
            if (dragging) {
                change.consume()
                onShift(delta)
                val at = (start + travel / stepPx).coerceIn(0f, lastIndex().toFloat())
                motion.dragTo(at)
                target = at.roundToInt()
                onPreview(target)
            }
        }
    } finally {
        if (lifted) {
            val next = if (committed) target else start
            motion.release(next)
            onPreview(next)
            onShiftEnd()
            if (committed && next != start) onCommit(next)
        }
    }
}
