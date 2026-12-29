package com.lilybloom.music.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.draw.alpha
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
import com.lilybloom.music.ui.components.floatingtabbar.BAR_PRESS_GROW
import com.lilybloom.music.ui.components.floatingtabbar.LIFTED_PILL_SCALE
import com.lilybloom.music.ui.components.floatingtabbar.liquidPillGestures
import com.lilybloom.music.ui.components.floatingtabbar.pressGlow
import com.lilybloom.music.ui.components.floatingtabbar.pillPlacement
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.ui.haptics.rememberHaptics
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.launch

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
    pill.velocityRange = (n - 1).coerceAtLeast(1).toFloat()
    val currentTabStepPx by rememberUpdatedState(tabStepPx)
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val currentIsRtl by rememberUpdatedState(isRtl)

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
    val liftedSize = Size(
        restSize.width * LIFTED_PILL_SCALE,
        restSize.height * LIFTED_PILL_SCALE,
    )
    val barShift = remember { Animatable(0f) }
    val pillCenterInRow: (Float) -> Offset = { position ->
        val x = position * tabStepPx + tabWidthPx / 2f
        Offset(if (isRtl) rowSize.width - x else x, rowHeightPx / 2f)
    }
    val showPill = tabWidthPx > 0f
    val indicatorColor = glassIndicatorColor()
    val contentColor = glassContentColor()

    Box(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                val width = rowSize.width.toFloat()
                if (width > 0f) {
                    val f = (barShift.value / width).coerceIn(-1f, 1f)
                    translationX = 4.dp.toPx() * sign(f) * EaseOut.transform(abs(f))
                }
            },
    ) {
        CompositionLocalProvider(
            LocalGlassExport provides
                if (glassPill && showPill && !pill.isFlat) barGlass else null,
            LocalGlassLiveExport provides (glassPill && showPill && !pill.isFlat),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        if (size.width > 0f) {
                            val scale = 1f + BAR_PRESS_GROW.toPx() / size.width * pill.material
                            scaleX = scale
                            scaleY = scale
                        }
                    }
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
                    .pressGlow(
                        strength = { pill.material },
                        centerX = { padPx + pillCenterInRow(pill.position).x },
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
                        .pointerInput(Unit) {
                            liquidPillGestures(
                                step = { currentTabStepPx },
                                selected = { currentSelectedIndex },
                                lastIndex = { currentTabs.lastIndex },
                                isRtl = { currentIsRtl },
                                motion = pill,
                                onStart = { previewIndex = it; lastHapticTab = it },
                                onPreview = {
                                    previewIndex = it
                                    if (it != lastHapticTab) {
                                        haptics.play(Haptic.Tick)
                                        lastHapticTab = it
                                    }
                                },
                                onShift = { dx ->
                                    coroutineScope.launch { barShift.snapTo(barShift.value + dx) }
                                },
                                onShiftEnd = {
                                    coroutineScope.launch { barShift.animateTo(0f, spring(1f, 300f)) }
                                },
                                onCommit = { index ->
                                    haptics.play(Haptic.Select)
                                    currentTabs.getOrNull(index)?.let { currentOnSelect(it.value) }
                                },
                            )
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
                                contentColor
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
                if (glassPill && showPill && !pill.isFlat) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .matchParentSize()
                            .alpha(0f)
                            .layerBackdrop(tabRow),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        tabs.forEach { tab ->
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(vertical = TAB_VERTICAL_PADDING)
                                    .graphicsLayer {
                                        val scale = 1f + 0.2f * pill.material
                                        scaleX = scale
                                        scaleY = scale
                                    },
                            ) {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = null,
                                    tint = contentColor,
                                    modifier = Modifier.size(TAB_ICON_SIZE),
                                )
                                Spacer(Modifier.height(TAB_ICON_LABEL_GAP))
                                Text(
                                    text = tab.label,
                                    style = tabLabelStyle(),
                                    color = contentColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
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
                recordingLens = true,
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
