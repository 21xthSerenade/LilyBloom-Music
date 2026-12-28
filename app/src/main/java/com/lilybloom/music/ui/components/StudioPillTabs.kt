package com.lilybloom.music.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.components.backdrop.backdrops.emptyBackdrop
import com.lilybloom.music.ui.components.backdrop.backdrops.layerBackdrop
import com.lilybloom.music.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.lilybloom.music.ui.components.floatingtabbar.FlatSelectionPill
import com.lilybloom.music.ui.components.floatingtabbar.GlassPillMotion
import com.lilybloom.music.ui.components.floatingtabbar.GlassSelectionPill
import com.lilybloom.music.ui.components.floatingtabbar.PILL_GROW_HEIGHT
import com.lilybloom.music.ui.components.floatingtabbar.pillPlacement
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.ui.haptics.rememberHaptics
import kotlin.math.abs
import kotlin.math.roundToInt

/** One tab of a [StudioPillTabs] bar: its value, short label and glyph. */
data class StudioPillTab<T>(
    val value: T,
    val label: String,
    val icon: ImageVector,
)

/**
 * The editor studios' bottom bar, with the Home bar's full glass:
 * the same [GlassPillMotion] physics, [GlassSelectionPill] lens over
 * page, bar and tab-row backdrops, and flat indicator fallback when
 * glass is off, unsupported, or reduced.
 */
@Composable
fun <T> StudioPillTabs(
    tabs: List<StudioPillTab<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pillShape = remember { RoundedCornerShape(percent = 50) }
    val density = LocalDensity.current
    val haptics = rememberHaptics()
    val selectedIndex = tabs.indexOfFirst { it.value == selected }.coerceAtLeast(0)
    val currentSelectedIndex by rememberUpdatedState(selectedIndex)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentTabs by rememberUpdatedState(tabs)

    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val coroutineScope = rememberCoroutineScope()
    val pill = remember { GlassPillMotion(coroutineScope, selectedIndex) }
    pill.reduceMotion = reduceAnimation
    val glassPill = LocalLiquidGlassEnabled.current && isGlassSupported() && !reduceDynamicBlur
    val barGlass = rememberLayerBackdrop()
    val tabRow = rememberLayerBackdrop()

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
    pill.stepDp = tabStepPx / density.density
    val currentTabStepPx by rememberUpdatedState(tabStepPx)
    val currentTabWidthPx by rememberUpdatedState(tabWidthPx)
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val currentIsRtl by rememberUpdatedState(isRtl)
    val currentRowWidthPx by rememberUpdatedState(rowSize.width.toFloat())

    var previewIndex by remember { mutableIntStateOf(selectedIndex) }
    var lastHapticTab by remember { mutableIntStateOf(selectedIndex) }
    var lastSelectedIndex by remember { mutableIntStateOf(selectedIndex) }

    LaunchedEffect(selectedIndex) {
        if (lastSelectedIndex != selectedIndex) {
            pill.animateTo(selectedIndex)
        }
        lastSelectedIndex = selectedIndex
        lastHapticTab = selectedIndex
        previewIndex = selectedIndex
    }

    val padPx = with(density) { PILL_INSET.toPx() }
    val rowHeightPx = rowSize.height.toFloat()
    val restSize = Size(tabWidthPx, rowHeightPx)
    val liftedHeightPx = rowHeightPx + padPx * 2 +
        with(density) { PILL_GROW_HEIGHT.toPx() }
    val liftedSize = if (rowHeightPx > 0f) {
        Size(liftedHeightPx * tabWidthPx / rowHeightPx, liftedHeightPx)
    } else {
        restSize
    }
    val pillCenterInRow: (Float) -> Offset = { position ->
        val x = position * tabStepPx + tabWidthPx / 2f
        Offset(if (isRtl) rowSize.width - x else x, rowHeightPx / 2f)
    }
    val showPill = tabWidthPx > 0f
    val indicatorColor = glassIndicatorColor()
    val contentColor = glassContentColor()

    Box(modifier = modifier.fillMaxWidth()) {
        CompositionLocalProvider(
            LocalGlassExport provides
                if (glassPill && showPill && !pill.isFlat) barGlass else null,
            LocalGlassLiveExport provides (glassPill && showPill && !pill.isFlat),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (glassPill && showPill && !pill.isFlat) {
                            Modifier.layerBackdrop(barGlass)
                        } else {
                            Modifier
                        },
                    )
                    .lightweightLiquidGlass(
                        shape = pillShape,
                        fallbackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                        glassAlpha = 0.80f,
                    )
                    .padding(horizontal = PILL_INSET, vertical = PILL_INSET),
            ) {
                if (showPill && (!glassPill || pill.isFlat)) {
                    FlatSelectionPill(
                        color = indicatorColor,
                        modifier = Modifier
                            .matchParentSize()
                            .pillPlacement(
                                center = { pillCenterInRow(pill.position) },
                                size = { pill.liveSize(restSize, liftedSize) },
                            ),
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onSizeChanged { rowSize = it }
                        .then(
                            if (glassPill && showPill && !pill.isFlat) {
                                Modifier.layerBackdrop(tabRow)
                            } else {
                                Modifier
                            },
                        )
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val step = currentTabStepPx
                                if (step <= 0f) return@awaitEachGesture
                                fun indexFloatFor(x: Float): Float {
                                    val logicalX = if (currentIsRtl) {
                                        currentRowWidthPx - x
                                    } else {
                                        x
                                    }
                                    return ((logicalX - currentTabWidthPx / 2f) / step)
                                        .coerceIn(0f, currentTabs.lastIndex.toFloat())
                                }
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
                                            val newIndex = indexFloatFor(change.position.x)
                                                .roundToInt()
                                                .coerceIn(0, currentTabs.lastIndex)
                                            pill.release(newIndex)
                                            previewIndex = newIndex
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
                                            pill.startDrag()
                                            lastHapticTab = currentSelectedIndex
                                        } else if (abs(dy) > viewConfiguration.touchSlop &&
                                            abs(dy) > abs(dx)
                                        ) {
                                            cancelled = true
                                        }
                                    }
                                    if (dragging && !cancelled) {
                                        change.consume()
                                        val indexFloat = indexFloatFor(change.position.x)
                                        pill.dragTo(indexFloat)
                                        val approxTab = indexFloat.roundToInt()
                                            .coerceIn(0, currentTabs.lastIndex)
                                        previewIndex = approxTab
                                        if (approxTab != lastHapticTab) {
                                            haptics.play(Haptic.Tick)
                                            lastHapticTab = approxTab
                                        }
                                    }
                                }
                                if (dragging && cancelled) {
                                    pill.release(currentSelectedIndex)
                                    previewIndex = currentSelectedIndex
                                }
                            }
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    tabs.forEachIndexed { index, tab ->
                        val isSelected = index == previewIndex
                        val scale by animateFloatAsState(
                            targetValue = if (isSelected) 1.08f else 1f,
                            animationSpec = if (reduceAnimation) snap() else GlassSpring,
                            label = "studioTabScale",
                        )
                        val tint by animateColorAsState(
                            targetValue = if (isSelected) {
                                contentColor
                            } else {
                                contentColor.copy(alpha = 0.65f)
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
        if (glassPill && showPill && !pill.isFlat) {
            GlassSelectionPill(
                motion = pill,
                fillColor = indicatorColor,
                barGlass = barGlass,
                tabRow = tabRow,
                pageBackdrop = emptyBackdrop(),
                modifier = Modifier
                    .matchParentSize()
                    .pillPlacement(
                        center = { pillCenterInRow(pill.position) + Offset(padPx, padPx) },
                        size = { pill.liveSize(restSize, liftedSize) },
                    ),
            )
        }
    }
}
