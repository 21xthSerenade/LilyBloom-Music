package com.lilybloom.music.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.performance.GlassThermalLevel
import com.styropyr0.prismal.components.PrismalGlassBottomTab
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.ui.haptics.rememberHaptics
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.materials.HazeMaterials
import kotlin.math.abs
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

data class BottomTab(
    val label: String,
    val icon: ImageVector,
    /** Shown when selected and inside the lifted lens; defaults to [icon]. */
    val selectedIcon: ImageVector = icon,
)

/** The gap between the pill's glass edge and the tabs inside it. */
internal val PILL_INSET = 4.dp

/** The tab bar's margin at either side of the screen: Apple's is 19pt. */
internal val NAV_BAR_GUTTER = 19.dp

/** How far above [floatingBarInsets] the bar sits. */
internal val NAV_BAR_LIFT = 6.dp

/** How far the floating bars stand off the bottom edge: the system navigation bar's inset. */
internal val floatingBarInsets: WindowInsets
    @Composable get() = WindowInsets.navigationBars.union(WindowInsets(bottom = GESTURE_BAR_FLOOR))

/** A gesture bar's inset — 45px at the test phone's 3x density. */
private val GESTURE_BAR_FLOOR = 15.dp

/** Each tab's own vertical padding, and the counterweight to [PILL_INSET]. */
internal val TAB_VERTICAL_PADDING = 6.5.dp

/** The gap between a tab's glyph and its label, in both bars. */
internal val TAB_ICON_LABEL_GAP = 1.dp

/** A tab's glyph box. */
internal val TAB_ICON_SIZE = 28.dp

/** A tab's label: Apple's 10pt, letter-spaced as SF Pro Text sets it. */
@Composable
internal fun tabLabelStyle(): TextStyle =
    MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, letterSpacing = 0.5.sp)

/** The spring the selection indicator and the tab glyphs both travel on. */
internal val GlassSpring = spring<Float>(dampingRatio = 0.72f, stiffness = 320f)

/** How far the indicator elongates along its travel, at full stride. */
internal const val STRETCH = 0.16f

/** How much of the stretch is taken back out of the indicator's height. */
internal const val SQUASH = 0.5f

@Composable
fun FloatingBottomBar(
    tabs: List<BottomTab>,
    selectedIndex: Int,
    onTabSelected: (Int) -> Unit,
    hazeState: HazeState,
    modifier: Modifier = Modifier,
    /** Called when the user taps the currently active tab (scroll-to-top). */
    onActiveTabTap: () -> Unit = {},
) {
    val pillShape = RoundedCornerShape(percent = 50)
    val container = MaterialTheme.colorScheme.surface
    val reduceDynamicBlurSetting by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val thermalLevel = rememberGlassThermalLevel()
    // Hot takes the solid bar below, exactly like reduce-dynamic-blur;
    // Warm keeps the glass bar at half refraction. Runtime only.
    val reduceDynamicBlur = reduceDynamicBlurSetting ||
        thermalLevel == GlassThermalLevel.Hot
    val warmScale = if (thermalLevel == GlassThermalLevel.Warm) 0.5f else 1f
    val useGlass = LocalLiquidGlassEnabled.current && isGlassSupported()
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val glassSpec: AnimationSpec<Float> = if (reduceAnimation) snap() else GlassSpring

    var dragTargetPx by remember { mutableFloatStateOf(Float.NaN) }
    var bubblePressed by remember { mutableStateOf(false) }
    val haptics = rememberHaptics()
    val density = LocalDensity.current
    val currentSelectedIndex by rememberUpdatedState(selectedIndex)

    var rowSize by remember { mutableStateOf(IntSize.Zero) }
    val gapPx = with(density) { 6.dp.toPx() }
    val n = tabs.size

    val tabWidthPx = if (rowSize.width > 0 && n > 0) {
        (rowSize.width - gapPx * (n - 1)) / n
    } else 0f
    val tabStepPx = if (rowSize.width > 0 && n > 0) {
        (rowSize.width + gapPx) / n
    } else 0f

    val currentTabStepPx by rememberUpdatedState(tabStepPx)
    val currentTabWidthPx by rememberUpdatedState(tabWidthPx)
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val currentIsRtl by rememberUpdatedState(isRtl)
    val currentRowWidthPx by rememberUpdatedState(rowSize.width.toFloat())
    val currentLastIndex by rememberUpdatedState(tabs.lastIndex)
    val currentOnTabSelected by rememberUpdatedState(onTabSelected)
    val currentGlassSpec by rememberUpdatedState(glassSpec)

    val pillOffset = remember { Animatable(0f) }
    var pillPlaced by remember { mutableStateOf(false) }
    LaunchedEffect(tabStepPx, selectedIndex) {
        if (tabStepPx <= 0f) return@LaunchedEffect
        if (!pillPlaced) {
            pillOffset.snapTo(selectedIndex * tabStepPx)
            pillPlaced = true
        }
        var travel: kotlinx.coroutines.Job? = null
        snapshotFlow { dragTargetPx }.collect { target ->
            travel?.cancel()
            if (target.isNaN()) {
                travel = launch {
                    pillOffset.animateTo(selectedIndex * tabStepPx, currentGlassSpec)
                }
            } else {
                // Follow the finger directly; restarting a spring on every move
                // event leaves the pill behind until the finger stops.
                travel = launch { pillOffset.snapTo(target) }
            }
        }
    }
    val previewIndex by remember {
        derivedStateOf {
            val step = currentTabStepPx
            if (step <= 0f) {
                currentSelectedIndex
            } else {
                (pillOffset.value / step).roundToInt().coerceIn(0, currentLastIndex)
            }
        }
    }
    val bubbleGrow: State<Float> = animateFloatAsState(
        targetValue = if (bubblePressed && !reduceAnimation) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 420f),
        label = "bubbleGrow",
    )

    var lastHapticTab by remember { mutableIntStateOf(selectedIndex) }
    LaunchedEffect(selectedIndex) { lastHapticTab = selectedIndex }

    val prismalBackdrop = LocalPrismalBackdrop.current
    if (useGlass && !reduceDynamicBlur && prismalBackdrop != null) {
        Box(
            modifier = modifier
                .windowInsetsPadding(floatingBarInsets)
                .padding(horizontal = NAV_BAR_GUTTER)
                .padding(bottom = NAV_BAR_LIFT)
                .fillMaxWidth(),
        ) {
            com.styropyr0.prismal.components.PrismalGlassBottomTabs(
                selectedTabIndex = { selectedIndex },
                onTabSelected = { index ->
                    if (index == selectedIndex) onActiveTabTap() else onTabSelected(index)
                },
                backdrop = prismalBackdrop,
                tabsCount = tabs.size,
                tintDropletContent = false,
                refractionHeight = 24.dp * warmScale,
                refractionAmount = 44.dp * warmScale,
                dropletRefractionHeight = 20.dp * warmScale,
                dropletRefractionAmount = 24.dp * warmScale,
                dropletChromaticAberration = 2.0f * warmScale,
                modifier = Modifier.fillMaxWidth(),
            ) {
                val highlighted =
                    com.styropyr0.prismal.components.LocalPrismalBottomTabHighlightedIndex.current()
                tabs.forEachIndexed { index, tab ->
                    val selected = highlighted == index
                    PrismalGlassBottomTab(
                        onClick = {
                            if (index == selectedIndex) onActiveTabTap() else onTabSelected(index)
                        },
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(vertical = TAB_VERTICAL_PADDING),
                        ) {
                            Icon(
                                imageVector = if (selected) tab.selectedIcon else tab.icon,
                                contentDescription = tab.label,
                                tint = if (selected) Color.Black
                                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                                modifier = Modifier.size(TAB_ICON_SIZE),
                            )
                            Spacer(Modifier.height(TAB_ICON_LABEL_GAP))
                            Text(
                                text = tab.label,
                                style = tabLabelStyle(),
                                color = if (selected) Color.Black
                                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
        return
    }
    Box(
        modifier = modifier
            .windowInsetsPadding(floatingBarInsets)
            .padding(horizontal = NAV_BAR_GUTTER)
            .padding(bottom = NAV_BAR_LIFT)
            .fillMaxWidth()
            .shadow(elevation = 14.dp, shape = pillShape, clip = false),
    ) {
        // Glass clips itself; the bubble grows past it unclipped, corners intact.
        Box(
            Modifier.matchParentSize().clip(pillShape).then(
                if (reduceDynamicBlur) {
                    Modifier.background(container)
                } else if (useGlass) {
                    Modifier.liquidGlass(shape = pillShape, surface = GlassSurface.BOTTOM_BAR)
                } else {
                    Modifier.optimizedHazeEffect(
                        state = hazeState,
                        style = HazeMaterials.regular(container),
                    )
                },
            ).border(
                GLASS_EDGE_WIDTH,
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f),
                pillShape,
            ),
        )
        Box(Modifier.padding(horizontal = PILL_INSET, vertical = PILL_INSET)) {
        if (tabWidthPx > 0f) {
            Box(
                modifier = Modifier
                    .width(with(density) { tabWidthPx.toDp() })
                    .height(with(density) { rowSize.height.toDp() })
                    .graphicsLayer {
                        val offset = pillOffset.value
                        translationX = if (isRtl) -offset else offset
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
                        clip = true
                        shape = pillShape
                    }
                    .clip(pillShape)
                    .background(Color.White.copy(
                        alpha = 1f - 0.45f * bubbleGrow.value))
                    .border(
                        width = (0.5f + 1.5f * bubbleGrow.value).dp,
                        color = MaterialTheme.colorScheme.onSurface.copy(
                            alpha = 0.14f + 0.18f * bubbleGrow.value,
                        ),
                        shape = pillShape,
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
                        fun targetFor(x: Float): Float {
                            val logicalX = if (currentIsRtl) currentRowWidthPx - x else x
                            return (logicalX - currentTabWidthPx / 2f)
                                .coerceIn(0f, currentLastIndex * step)
                        }
                        bubblePressed = true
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
                                        .roundToInt().coerceIn(0, currentLastIndex)
                                    if (newIndex != currentSelectedIndex) {
                                        haptics.play(Haptic.Select)
                                        currentOnTabSelected(newIndex)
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
                                    dragTargetPx = targetFor(change.position.x)
                                    lastHapticTab = (dragTargetPx / step).roundToInt()
                                        .coerceIn(0, currentLastIndex)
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
                                    .coerceIn(0, currentLastIndex)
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
            val glassTint = glassContentColor()
            val adaptiveTint = if (useGlass) glassTint else null
            tabs.forEachIndexed { index, tab ->
                BottomBarItem(
                    tab = tab,
                    selected = index == previewIndex,
                    active = index == selectedIndex,
                    glassSpec = glassSpec,
                    selectedTint = Color.Black,
                    unselectedTint = adaptiveTint?.copy(alpha = 0.65f),
                    onClick = { onTabSelected(index) },
                    onActiveTabTap = onActiveTabTap,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        }
    }
}

@Composable
private fun BottomBarItem(
    tab: BottomTab,
    selected: Boolean,
    active: Boolean,
    glassSpec: AnimationSpec<Float>,
    onClick: () -> Unit,
    onActiveTabTap: () -> Unit,
    modifier: Modifier = Modifier,
    /** Overrides the theme's primary/onSurfaceVariant tint — see the glass branch above. */
    selectedTint: Color? = null,
    unselectedTint: Color? = null,
) {
    val scale by animateFloatAsState(
        targetValue = if (selected) 1.08f else 1f,
        animationSpec = glassSpec,
        label = "tabScale",
    )
    val haptics = rememberHaptics()
    val tint by animateColorAsState(
        targetValue = if (selected) {
            selectedTint ?: MaterialTheme.colorScheme.primary
        } else {
            unselectedTint ?: MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(80),
        label = "tabTint",
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(percent = 50))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                if (active) {
                    onActiveTabTap()
                } else {
                    haptics.play(Haptic.Select)
                }
                onClick()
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
