package com.lilybloom.music.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.ui.haptics.rememberHaptics
import kotlin.math.abs
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** One tab of a [StudioPillTabs] bar: its value, short label and glyph. */
data class StudioPillTab<T>(
    val value: T,
    val label: String,
    val icon: ImageVector,
)

/**
 * The editor studios' bottom bar, in the Home pill's own shape: a floating
 * capsule with a white selection pill that springs between tabs, stretching
 * a little along its travel, tappable and draggable sideways across the
 * tabs. It measures like [FloatingBottomBar] (same inset, glyph, label and
 * spring) so moving from Home into a studio does not change the furniture.
 * The capsule follows the Appearance Liquid Glass setting like the Home
 * bar does: the lightweight form of the glass (tint and rim, no backdrop
 * capture — the bar sits inside the recorded page, over controls that
 * scroll beneath it, and sampling that page would feed the bar back into
 * itself) while it is on — a firmer tint than a settings card's, since
 * controls scroll beneath it unblurred and the labels need their ground —
 * and the near-opaque surface with the same hairline edge and soft
 * shadow while it is off.
 */
@Composable
fun <T> StudioPillTabs(
    tabs: List<StudioPillTab<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pillShape = RoundedCornerShape(percent = 50)
    val density = LocalDensity.current
    val haptics = rememberHaptics()
    val selectedIndex = tabs.indexOfFirst { it.value == selected }.coerceAtLeast(0)
    val currentSelectedIndex by rememberUpdatedState(selectedIndex)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentTabs by rememberUpdatedState(tabs)

    // The same liquid bubble as the Home bar: pressing lifts the white
    // pill under the finger, dragging carries it across the studio tabs
    // with the nearest lit, release settles on that tab. NaN while no
    // finger is down; a plain tap still lands through the tab's click.
    var dragTargetPx by remember { mutableFloatStateOf(Float.NaN) }
    var bubblePressed by remember { mutableStateOf(false) }
    var rowSize by remember { mutableStateOf(IntSize.Zero) }
    val gapPx = with(density) { 6.dp.toPx() }
    val n = tabs.size
    val tabWidthPx = if (rowSize.width > 0 && n > 0) {
        (rowSize.width - gapPx * (n - 1)) / n
    } else {
        0f
    }
    val tabStepPx = if (rowSize.width > 0 && n > 0) {
        (rowSize.width + gapPx) / n
    } else {
        0f
    }
    val currentTabStepPx by rememberUpdatedState(tabStepPx)
    val currentTabWidthPx by rememberUpdatedState(tabWidthPx)

    // Travel on an Animatable fed by snapshotFlow: per-move drag targets
    // retarget the spring without recomposing the bar, and the offset is
    // read only inside the pill's graphicsLayer.
    val pillOffset = remember { Animatable(0f) }
    var pillPlaced by remember { mutableStateOf(false) }
    LaunchedEffect(tabStepPx, selectedIndex) {
        if (tabStepPx <= 0f) return@LaunchedEffect
        if (!pillPlaced) {
            pillOffset.snapTo(selectedIndex * tabStepPx)
            pillPlaced = true
        }
        // Each new target cancels the run before it: collecting the
        // animation inline would queue targets behind a spring that is
        // already travelling somewhere the finger has left.
        var travel: kotlinx.coroutines.Job? = null
        snapshotFlow { dragTargetPx }.collect { target ->
            val destination = if (target.isNaN()) selectedIndex * tabStepPx else target
            travel?.cancel()
            travel = launch { pillOffset.animateTo(destination, GlassSpring) }
        }
    }
    val previewIndex by remember {
        derivedStateOf {
            val target = dragTargetPx
            val step = currentTabStepPx
            if (target.isNaN() || step <= 0f) {
                currentSelectedIndex
            } else {
                (target / step).roundToInt().coerceIn(0, currentTabs.lastIndex)
            }
        }
    }
    val bubbleGrow: State<Float> = animateFloatAsState(
        targetValue = if (bubblePressed) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 420f),
        label = "studioBubbleGrow",
    )
    var lastHapticTab by remember { mutableIntStateOf(selectedIndex) }
    LaunchedEffect(selectedIndex) { lastHapticTab = selectedIndex }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .shadow(elevation = 14.dp, shape = pillShape, clip = false)
            .lightweightLiquidGlass(
                shape = pillShape,
                fallbackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                glassAlpha = 0.80f,
            )
            .padding(horizontal = PILL_INSET, vertical = PILL_INSET),
    ) {
        if (tabWidthPx > 0f) {
            Box(
                modifier = Modifier
                    .width(with(density) { tabWidthPx.toDp() })
                    .height(with(density) { rowSize.height.toDp() })
                    .graphicsLayer {
                        val offset = pillOffset.value
                        translationX = offset
                        val target = dragTargetPx
                        val destination = if (target.isNaN()) {
                            currentSelectedIndex * tabStepPx
                        } else {
                            target
                        }
                        val lag = if (tabStepPx > 0f) {
                            (abs(destination - offset) / tabStepPx).coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                        val grow = bubbleGrow.value
                        scaleX = 1f + lag * STRETCH + grow * 0.05f
                        scaleY = 1f - lag * STRETCH * SQUASH + grow * 0.12f
                    }
                    .clip(pillShape)
                    .background(Color.White)
                    .border(
                        GLASS_EDGE_WIDTH,
                        Color.Black.copy(alpha = 0.10f),
                        pillShape,
                    ),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { rowSize = it }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val step = currentTabStepPx
                        if (step <= 0f) return@awaitEachGesture
                        fun targetFor(x: Float): Float =
                            (x - currentTabWidthPx / 2f)
                                .coerceIn(0f, currentTabs.lastIndex * step)
                        bubblePressed = true
                        dragTargetPx = targetFor(down.position.x)
                        lastHapticTab = (dragTargetPx / step).roundToInt()
                            .coerceIn(0, currentTabs.lastIndex)
                        var dragging = false
                        var cancelled = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                            if (change == null) break
                            if (!change.pressed) {
                                if (dragging && !cancelled) {
                                    change.consume()
                                    val newIndex = (targetFor(change.position.x) / step)
                                        .roundToInt()
                                        .coerceIn(0, currentTabs.lastIndex)
                                    if (newIndex != currentSelectedIndex) {
                                        haptics.play(Haptic.Select)
                                        currentTabs.getOrNull(newIndex)?.let {
                                            currentOnSelect(it.value)
                                        }
                                    }
                                }
                                break
                            }
                            val dx = change.position.x - down.position.x
                            val dy = change.position.y - down.position.y
                            if (!dragging && !cancelled) {
                                if (abs(dx) > viewConfiguration.touchSlop &&
                                    abs(dx) >= abs(dy)
                                ) {
                                    dragging = true
                                } else if (abs(dy) > viewConfiguration.touchSlop &&
                                    abs(dy) > abs(dx)
                                ) {
                                    cancelled = true
                                    bubblePressed = false
                                    dragTargetPx = Float.NaN
                                }
                            }
                            if (dragging && !cancelled) {
                                change.consume()
                                dragTargetPx = targetFor(change.position.x)
                                val approxTab = (dragTargetPx / step).roundToInt()
                                    .coerceIn(0, currentTabs.lastIndex)
                                if (approxTab != lastHapticTab) {
                                    haptics.play(Haptic.Tick)
                                    lastHapticTab = approxTab
                                }
                            }
                        }
                        bubblePressed = false
                        dragTargetPx = Float.NaN
                    }
                },
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEachIndexed { index, tab ->
                val isSelected = index == previewIndex
                val scale by animateFloatAsState(
                    targetValue = if (isSelected) 1.08f else 1f,
                    animationSpec = GlassSpring,
                    label = "studioTabScale",
                )
                val tint by animateColorAsState(
                    targetValue = if (isSelected) {
                        Color.Black
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    animationSpec = tween(200),
                    label = "studioTabTint",
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .clip(pillShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Tab,
                        ) {
                            if (index != selectedIndex) haptics.play(Haptic.Select)
                            onSelect(tab.value)
                        }
                        .padding(vertical = TAB_VERTICAL_PADDING),
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = tab.label,
                        tint = tint,
                        modifier = Modifier
                            .size(TAB_ICON_SIZE)
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                            },
                    )
                    Spacer(Modifier.height(TAB_ICON_LABEL_GAP))
                    Text(
                        text = tab.label,
                        style = tabLabelStyle(),
                        color = tint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
