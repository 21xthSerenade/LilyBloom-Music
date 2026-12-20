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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.ui.haptics.rememberHaptics
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials
import kotlin.math.abs
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

data class BottomTab(
    val label: String,
    val icon: ImageVector,
)

/**
 * The gap between the pill's glass edge and the tabs inside it.
 *
 * Apple's selection sits about 4pt in from its tab bar's edge, measured off
 * the WWDC Liquid Glass frames; it was 8 here, then 6.
 *
 * Shared with [GlassNavBar], which is meant to measure the same as this bar
 * rather than merely near it.
 */
internal val PILL_INSET = 4.dp

/**
 * The tab bar's margin at either side of the screen: Apple's is 19pt, wider
 * than the page's own [BAR_GUTTER].
 */
internal val NAV_BAR_GUTTER = 19.dp

/**
 * How far above [floatingBarInsets] the bar sits: on a gesture inset of 15dp
 * this puts its foot 21dp off the screen's edge, where Apple's is.
 */
internal val NAV_BAR_LIFT = 6.dp

/**
 * How far the floating bars stand off the bottom edge: the system navigation
 * bar's inset, but never less than a gesture bar's.
 *
 * With the gesture hint (or the navigation bar itself) switched off that inset
 * is zero, and the tab bar dropped onto the screen's very edge. It keeps the
 * height it has with the hint showing instead. Three-button navigation is
 * taller than the floor, so it still wins there.
 */
internal val floatingBarInsets: WindowInsets
    @Composable get() = WindowInsets.navigationBars.union(WindowInsets(bottom = GESTURE_BAR_FLOOR))

/** A gesture bar's inset — 45px at the test phone's 3x density. */
private val GESTURE_BAR_FLOOR = 15.dp

/**
 * Each tab's own vertical padding, and the counterweight to [PILL_INSET].
 *
 * The pill has no height of its own — it is whatever its contents come to — so
 * taking 2dp off the inset above would have shortened the whole bar by 4. The
 * same 2dp is added back here instead, which leaves the bar's outer height
 * exactly where it was and moves the boundary rather than the bar. The two
 * numbers are a pair: change one and the bar's height moves unless the other
 * moves against it.
 */
internal val TAB_VERTICAL_PADDING = 6.5.dp

/** The gap between a tab's glyph and its label, in both bars. */
internal val TAB_ICON_LABEL_GAP = 1.dp

/**
 * A tab's glyph box. Apple's glyphs stand 21 to 24pt in a bar 61pt tall, a
 * larger share of it than these had at 25dp in 70; at 28 they come out at
 * Apple's sizes, and with the padding above the bar is 62dp.
 */
internal val TAB_ICON_SIZE = 28.dp

/** A tab's label: Apple's 10pt, letter-spaced as SF Pro Text sets it. */
@Composable
internal fun tabLabelStyle(): TextStyle =
    MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, letterSpacing = 0.5.sp)

/**
 * The spring the selection indicator and the tab glyphs both travel on.
 *
 * Damping 0.72 rather than the 0.5 it was: half-damped overshoots two or three
 * times, and a run of diminishing bounces is what makes a control read as a
 * spring rather than as a material. This settles on the second approach — one
 * soft pass beyond the mark and done — which is the difference between bouncy
 * and alive.
 *
 * Stiffness 320 puts the whole movement at roughly a third of a second, quick
 * enough that the tap and the arrival feel like one event.
 */
internal val GlassSpring = spring<Float>(dampingRatio = 0.72f, stiffness = 320f)

/**
 * How far the indicator elongates along its travel, at full stride.
 *
 * This is the part that reads as liquid rather than as a sliding rectangle. A
 * shape crossing a gap under its own momentum does not stay the shape it was:
 * it draws out along the direction it is going and gathers itself back at the
 * end. Driven off how far there is still to go, so it is widest in the middle
 * of the trip and exactly itself once it arrives — no state to keep, and it
 * falls out of a drag for free, since dragging is nothing but a long way still
 * to go.
 *
 * Sixteen percent is enough to be felt and not enough to be caught at: past
 * about a fifth the pill starts reading as a stretched image of itself.
 */
internal const val STRETCH = 0.16f

/**
 * How much of the stretch is taken back out of the indicator's height.
 *
 * Half, not all. Conserving area exactly is what a drop of water does, and it
 * is too much here — the indicator sits behind a glyph that is not deforming
 * with it, and a full counter-squash reads as the pill being crushed rather
 * than drawn. Half keeps the sense of something with a volume to redistribute
 * while leaving the glyph its ground.
 */
internal const val SQUASH = 0.5f

@OptIn(ExperimentalHazeMaterialsApi::class)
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
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val useGlass = LocalLiquidGlassEnabled.current && isGlassSupported()
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    // The glass settle is exactly the motion "reduce animation" promises to
    // drop — snapping both the indicator's travel and the glyph's pop to
    // their target leaves the tap itself instant rather than eased.
    val glassSpec: AnimationSpec<Float> = if (reduceAnimation) snap() else GlassSpring

    // The liquid bubble: where the finger is holding the selection, as the
    // pill's target left edge, or NaN while no finger is down. Pressing
    // anywhere on the bar lifts the white pill into a glass bubble under
    // the finger, dragging carries it across the tabs with the nearest tab
    // lit as it passes, and releasing settles it on that tab. A plain tap
    // still lands through the item's own click; the bubble only previews.
    var dragTargetPx by remember { mutableFloatStateOf(Float.NaN) }
    var bubblePressed by remember { mutableStateOf(false) }
    val haptics = rememberHaptics()
    val density = LocalDensity.current
    val currentSelectedIndex by rememberUpdatedState(selectedIndex)

    var rowSize by remember { mutableStateOf(IntSize.Zero) }
    val gapPx = with(density) { 6.dp.toPx() }
    val n = tabs.size

    // With weight(1f) + spacedBy(gap):
    //   tabWidth = (rowWidth - gap*(n-1)) / n
    //   tab i left edge = i * (tabWidth + gap) = i * (rowWidth + gap) / n
    val tabWidthPx = if (rowSize.width > 0 && n > 0) {
        (rowSize.width - gapPx * (n - 1)) / n
    } else 0f
    val tabStepPx = if (rowSize.width > 0 && n > 0) {
        (rowSize.width + gapPx) / n
    } else 0f

    // The drag below runs in one coroutine for the life of the bar, so it
    // reads everything that can change under it through these. Read plainly,
    // each would stay what it was on the first touch.
    val currentTabStepPx by rememberUpdatedState(tabStepPx)
    val currentTabWidthPx by rememberUpdatedState(tabWidthPx)
    val currentLastIndex by rememberUpdatedState(tabs.lastIndex)
    val currentOnTabSelected by rememberUpdatedState(onTabSelected)
    val currentGlassSpec by rememberUpdatedState(glassSpec)

    // The pill's travel on an Animatable driven from snapshotFlow, so a
    // drag's per-move targets retarget the spring without recomposing the
    // bar: composition reads only the quantised preview tab below, and the
    // pill's own offset is read inside its graphicsLayer.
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
            travel = launch { pillOffset.animateTo(destination, currentGlassSpec) }
        }
    }
    // Which tab the bubble is over, quantised: the bar recomposes when the
    // lit tab changes, never per pixel of travel.
    val previewIndex by remember {
        derivedStateOf {
            val target = dragTargetPx
            val step = currentTabStepPx
            if (target.isNaN() || step <= 0f) {
                currentSelectedIndex
            } else {
                (target / step).roundToInt().coerceIn(0, currentLastIndex)
            }
        }
    }
    // The bubble's growth while held, read only in the pill's layer.
    val bubbleGrow: State<Float> = animateFloatAsState(
        targetValue = if (bubblePressed && !reduceAnimation) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 420f),
        label = "bubbleGrow",
    )

    var lastHapticTab by remember { mutableIntStateOf(selectedIndex) }
    LaunchedEffect(selectedIndex) { lastHapticTab = selectedIndex }

    Box(
        modifier = modifier
            .windowInsetsPadding(floatingBarInsets)
            .padding(horizontal = NAV_BAR_GUTTER)
            .padding(bottom = NAV_BAR_LIFT)
            .fillMaxWidth()
            // A soft drop shadow is what makes the pill read as floating
            // glass rather than a strip glued to the page; before the clip,
            // so the shadow keeps the pill's own silhouette.
            .shadow(elevation = 14.dp, shape = pillShape, clip = false)
            .clip(pillShape)
            .then(
                if (reduceDynamicBlur) {
                    Modifier.background(container)
                } else if (useGlass) {
                    Modifier.liquidGlass(shape = pillShape)
                } else {
                    Modifier.optimizedHazeEffect(
                        state = hazeState,
                        style = HazeMaterials.regular(container),
                    )
                },
            )
            .border(
                GLASS_EDGE_WIDTH,
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f),
                pillShape,
            )
            .padding(horizontal = PILL_INSET, vertical = PILL_INSET),
    ) {
        if (tabWidthPx > 0f) {
            Box(
                modifier = Modifier
                    .width(with(density) { tabWidthPx.toDp() })
                    .height(with(density) { rowSize.height.toDp() })
                    .graphicsLayer {
                        // Read in the layer phase: the spring's frames and
                        // the finger's moves invalidate this layer alone.
                        val offset = pillOffset.value
                        translationX = offset
                        // How much of a tab's stride is still ahead of the
                        // indicator: 0 at rest, toward 1 mid-move. Around
                        // its own centre, so it draws out both ways rather
                        // than growing a tail off one edge.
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
                        // Held, the pill gathers into a bubble: a little
                        // taller than wide, like glass under a finger.
                        val grow = bubbleGrow.value
                        scaleX = 1f + lag * STRETCH + grow * 0.05f
                        scaleY = 1f - lag * STRETCH * SQUASH + grow * 0.12f
                    }
                    .clip(pillShape)
                    // The selection is a plain white pill carrying a black
                    // glyph, in both themes, as the original bar had it. The
                    // hairline keeps it readable on light glass.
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
                    // Press, hold and drag: the bubble lifts under the
                    // finger wherever it lands, follows it across the
                    // tabs, and release selects the tab it rests over.
                    // Nothing is consumed until the finger has clearly
                    // travelled sideways, so a tap still reaches the
                    // item's click and a vertical pull cancels the bubble
                    // instead of trapping the page's scroll.
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val step = currentTabStepPx
                        if (step <= 0f) return@awaitEachGesture
                        fun targetFor(x: Float): Float =
                            (x - currentTabWidthPx / 2f)
                                .coerceIn(0f, currentLastIndex * step)
                        bubblePressed = true
                        dragTargetPx = targetFor(down.position.x)
                        lastHapticTab = (dragTargetPx / step).roundToInt()
                            .coerceIn(0, currentLastIndex)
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
            // A real glass pill samples whatever artwork is behind it, not the
            // theme's surface color, so a fixed onSurfaceVariant gray can lose
            // contrast against it. Glass mode reads luminance off the surface
            // color instead and picks pure black or white, same as the tint
            // Echo's floating nav bar uses for its own liquid glass.
            val glassTint = glassContentColor()
            val adaptiveTint = if (useGlass) glassTint else null
            tabs.forEachIndexed { index, tab ->
                BottomBarItem(
                    tab = tab,
                    selected = index == previewIndex,
                    // The click answers for the tab actually active, not
                    // the one the bubble is previewing under the finger.
                    active = index == selectedIndex,
                    glassSpec = glassSpec,
                    // Black on the white selection pill, always.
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
    // The same spring the indicator rides, so the glyph arriving and the glass
    // arriving are one movement rather than two that nearly agree.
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
        animationSpec = tween(200),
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
