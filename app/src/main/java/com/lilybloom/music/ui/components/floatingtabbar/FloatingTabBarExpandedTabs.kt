@file:OptIn(ExperimentalSharedTransitionApi::class)

/*
 * FloatingTabBar v1.0.1 by Elyes Mansour
 * https://github.com/elyesmansour/compose-floating-tab-bar
 * Licensed under the Apache License, Version 2.0
 * Split from FloatingTabBar.kt during the responsibility refactor.
 */
package com.lilybloom.music.ui.components.floatingtabbar

import com.styropyr0.prismal.sources.prismalGlassLayer

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.components.GlassSpring
import com.lilybloom.music.ui.components.LocalPrismalBackdrop
import com.lilybloom.music.ui.components.isGlassSupported
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.ui.haptics.rememberHaptics
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.launch

@Composable
internal fun SharedTransitionScope.ExpandedTabs(
    scope: FloatingTabBarScopeImpl,
    /** The pill's tabs: [scope]'s own, plus the standalone one when it is merged in. */
    tabs: List<FloatingTabBarTab>,
    selectedTabKey: Any?,
    shapes: FloatingTabBarShapes,
    sizes: FloatingTabBarSizes,
    colors: FloatingTabBarColors,
    elevations: FloatingTabBarElevations,
    animatedVisibilityScope: AnimatedVisibilityScope,
    modifier: Modifier,
    tabBarContentModifier: @Composable () -> Modifier
) {
    val inlineTab = scope.getInlineTab(selectedTabKey)
    val selectedTabIndex = tabs.indexOfFirst { it.key == selectedTabKey }
    val currentSelectedTabIndex by rememberUpdatedState(selectedTabIndex)
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val reduceDynamicBlur by AppSettings.reduceBlurBottomBar.collectAsStateWithLifecycle()
    val bubbleGlassAlive by AppSettings.bubbleGlassAlive.collectAsStateWithLifecycle()
    val selectionSpec: AnimationSpec<Float> = if (reduceAnimation) {
        snap()
    } else {
        GlassSpring
    }
    val haptics = rememberHaptics()

    val coroutineScope = rememberCoroutineScope()
    val pill = remember { GlassPillMotion(coroutineScope, selectedTabIndex.coerceAtLeast(0)) }
    pill.reduceMotion = reduceAnimation
    // The bubble can stay alive on its own even when the bar body is static.
    val glassPill = isGlassSupported() && (!reduceDynamicBlur || bubbleGlassAlive)
    val barGlass = com.styropyr0.prismal.sources.rememberPrismalGlassLayer()
    val tabRow = com.styropyr0.prismal.sources.rememberPrismalGlassLayer()

    var rowSize by remember { mutableStateOf(IntSize.Zero) }
    var lastHapticTab by remember { mutableIntStateOf(selectedTabIndex) }
    var lastSelectedTabIndex by remember { mutableIntStateOf(selectedTabIndex) }
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val isRtl = layoutDirection == LayoutDirection.Rtl
    val tabCount = tabs.size
    val tabSpacingPx = with(density) { sizes.tabSpacing.toPx() }
    val tabWidthPx = if (rowSize.width > 0 && tabCount > 0) {
        (rowSize.width - tabSpacingPx * (tabCount - 1)) / tabCount
    } else {
        0f
    }
    val tabStepPx = if (rowSize.width > 0 && tabCount > 0) {
        (rowSize.width + tabSpacingPx) / tabCount
    } else {
        0f
    }
    pill.velocityRange = (tabCount - 1).coerceAtLeast(1).toFloat()
    val currentTabStepPx by rememberUpdatedState(tabStepPx)
    val currentIsRtl by rememberUpdatedState(isRtl)
    var previewTabIndex by remember { mutableIntStateOf(selectedTabIndex) }

    val contentPadding = sizes.tabBarContentPadding
    val padLeftPx = with(density) { contentPadding.calculateLeftPadding(layoutDirection).toPx() }
    val padTopPx = with(density) { contentPadding.calculateTopPadding().toPx() }
    val rowHeightPx = rowSize.height.toFloat()
    val restSize = Size(tabWidthPx, rowHeightPx)
    val liftedSize = Size(restSize.width * LIFTED_PILL_SCALE, restSize.height * LIFTED_PILL_SCALE)
    val currentTabs by rememberUpdatedState(tabs)
    // How far the finger has dragged; the whole bar leans a few dp after it.
    val barShift = remember { Animatable(0f) }
    val pillCenterInRow: (Float) -> Offset = { position ->
        val x = position * tabStepPx + tabWidthPx / 2f
        Offset(if (isRtl) rowSize.width - x else x, rowHeightPx / 2f)
    }
    val showPill = selectedTabIndex >= 0 && tabWidthPx > 0f

    LaunchedEffect(selectedTabIndex) {
        if (selectedTabIndex >= 0) {
            if (lastSelectedTabIndex < 0) {
                pill.snapTo(selectedTabIndex)
            } else {
                pill.animateTo(selectedTabIndex)
            }
        }
        lastSelectedTabIndex = selectedTabIndex
        lastHapticTab = selectedTabIndex
        previewTabIndex = selectedTabIndex
    }

    Box(
        modifier = modifier
            .sharedElement(
                sharedContentState = rememberSharedContentState("tabGroup"),
                animatedVisibilityScope = animatedVisibilityScope,
                zIndexInOverlay = 1f
            )
            .graphicsLayer {
                val width = rowSize.width.toFloat()
                if (width > 0f) {
                    val f = (barShift.value / width).coerceIn(-1f, 1f)
                    translationX = 4.dp.toPx() * sign(f) * EaseOut.transform(abs(f))
                }
            }
    ) {
        CompositionLocalProvider(
            // Capture/export only while the glass pill is actually lifted;
            // flat rest pays no recording cost.
            com.styropyr0.prismal.components.LocalPrismalParentGlassLayer provides
                if (glassPill && showPill && !pill.isFlat) barGlass else null,
        ) {
            Box(
                modifier = Modifier
                    .graphicsLayer {
                        if (size.width > 0f) {
                            val s = 1f + BAR_PRESS_GROW.toPx() / size.width * pill.material
                            scaleX = s
                            scaleY = s
                        }
                    }
                    .shadow(
                        shape = shapes.tabBarShape,
                        elevation = elevations.expandedElevation
                    )
                    .background(
                        color = colors.backgroundColor,
                        shape = shapes.tabBarShape
                    )
                    .clip(shapes.tabBarShape)
                    .then(
                        // Record the bar for the bubble lens even when the
                        // bar body is static, so the bubble refracts the
                        // solid bar and its tabs instead of an empty layer.
                        if (glassPill && showPill && !pill.isFlat) {
                            Modifier.prismalGlassLayer(barGlass)
                        } else {
                            Modifier
                        },
                    )
                    .then(tabBarContentModifier())
                    .pressGlow(
                        strength = { pill.material },
                        centerX = { padLeftPx + pillCenterInRow(pill.position).x },
                    )
                    .padding(contentPadding)
                    .animateContentSize()
            ) {
                if (showPill && (!glassPill || pill.isFlat)) {
                    FlatSelectionPill(
                        color = colors.indicatorColor,
                        modifier = Modifier
                            .matchParentSize()
                            .pillPlacement(
                                center = { pillCenterInRow(pill.position) },
                                size = { pill.liveSize(restSize, liftedSize) },
                            ),
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(sizes.tabSpacing),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onSizeChanged { rowSize = it }
                        .pointerInput(Unit) {
                            liquidPillGestures(
                                step = { currentTabStepPx },
                                selected = { currentSelectedTabIndex },
                                lastIndex = { currentTabs.lastIndex },
                                isRtl = { currentIsRtl },
                                motion = pill,
                                onStart = { previewTabIndex = it; lastHapticTab = it },
                                onPreview = {
                                    previewTabIndex = it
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
                                onCommit = { currentTabs[it].onClick() },
                            )
                        }
                ) {
                    // While lifted the row under the lens stays outlined; the lens sees [FilledTabRow].
                    CompositionLocalProvider(
                        LocalTabFilled provides
                            (if (glassPill && showPill && !pill.isFlat) false else null),
                    ) {
                    tabs.forEach { tab ->
                        val isSelected = tabs.indexOf(tab) == previewTabIndex
                        val iconScale by animateFloatAsState(
                            targetValue = if (isSelected) 1.08f else 1f,
                            animationSpec = selectionSpec,
                            label = "glassTabScale"
                        )
                        Tab(
                            icon = {
                                Box(
                                    modifier = (if (tab.key == inlineTab?.key) {
                                        Modifier.sharedElement(
                                            sharedContentState = rememberSharedContentState("tab#${tab.key}-icon"),
                                            animatedVisibilityScope = animatedVisibilityScope,
                                            zIndexInOverlay = 1f
                                        )
                                    } else {
                                        Modifier.animateEnterExitTab(
                                            sharedTransitionScope = this@ExpandedTabs,
                                            animatedVisibilityScope = animatedVisibilityScope
                                        )
                                    }).graphicsLayer {
                                        scaleX = iconScale
                                        scaleY = iconScale
                                    }
                                ) {
                                    tab.icon()
                                }
                            },
                            title = {
                                Box(
                                    Modifier.animateEnterExitTab(
                                        sharedTransitionScope = this@ExpandedTabs,
                                        animatedVisibilityScope = animatedVisibilityScope
                                    )
                                ) {
                                    tab.title()
                                }
                            },
                            isInline = false,
                            modifier = Modifier
                                .weight(1f)
                                .skipToLookaheadSize()
                                .clip(shapes.tabShape)
                                .clickable(
                                    onClick = tab.onClick,
                                    indication = tab.indication?.invoke(),
                                    interactionSource = remember { MutableInteractionSource() }
                                )
                                .padding(sizes.tabExpandedContentPadding)
                        )
                    }
                    }
                }

                if (glassPill && showPill && !pill.isFlat) {
                    FilledTabRow(
                        tabs = tabs,
                        sizes = sizes,
                        backdrop = tabRow,
                        motion = pill,
                        modifier = Modifier.matchParentSize(),
                    )
                }
            }
        }

        if (glassPill && showPill && !pill.isFlat) {
            GlassSelectionPill(
                motion = pill,
                fillColor = colors.indicatorColor,
                barGlass = barGlass,
                tabRow = tabRow,
                // Safe: the navbar is a sibling outside the page
                // recording that produces the app backdrop.
                pageBackdrop = LocalPrismalBackdrop.current ?: com.styropyr0.prismal.sources.emptyGlassSource(),
                recordingLens = true,
                modifier = Modifier
                    .matchParentSize()
                    .pillPlacement(
                        center = { pillCenterInRow(pill.position) + Offset(padLeftPx, padTopPx) },
                        size = { pill.liveSize(restSize, liftedSize) },
                    ),
            )
        }
    }
}

@Composable
internal fun SharedTransitionScope.ExpandedStandaloneTab(
    standaloneTab: FloatingTabBarTab,
    shapes: FloatingTabBarShapes,
    colors: FloatingTabBarColors,
    elevations: FloatingTabBarElevations,
    animatedVisibilityScope: AnimatedVisibilityScope,
    modifier: Modifier,
    tabBarContentModifier: @Composable () -> Modifier
) {
    Tab(
        icon = standaloneTab.icon,
        title = standaloneTab.title,
        isInline = false,
        isStandalone = true,
        modifier = modifier
            .sharedElement(
                sharedContentState = rememberSharedContentState("standaloneTab"),
                animatedVisibilityScope = animatedVisibilityScope,
                zIndexInOverlay = 1f
            )
            .shadow(
                shape = shapes.standaloneTabShape,
                elevation = elevations.expandedElevation
            )
            .background(
                color = colors.backgroundColor,
                shape = shapes.standaloneTabShape
            )
            .clip(shapes.standaloneTabShape)
            .then(tabBarContentModifier())
            .clickable(
                onClick = standaloneTab.onClick,
                indication = standaloneTab.indication?.invoke(),
                interactionSource = remember { MutableInteractionSource() }
            )
    )
}
