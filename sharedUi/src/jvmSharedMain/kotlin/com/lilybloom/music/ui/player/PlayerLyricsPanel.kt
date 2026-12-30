package com.lilybloom.music.ui.player

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.sharedui.resources.*
import com.lilybloom.music.data.lyrics.LyricAlignment
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LYRIC_LINE_LEAD_BEYOND_WORD_MS
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/** Apple Music's lyrics view: big tight type. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LyricsPanel(
    lines: List<LyricLine>,
    /** Romanized or translated copies of [lines], index for index. */
    subLines: List<LyricLine>? = null,
    trackKey: String,
    playhead: LyricPlayhead,
    /** Whether a lookup for this track is still in flight. */
    looking: Boolean,
    isPlaying: Boolean,
    /** False while the panel is retained offscreen solely as a warm layout. */
    active: Boolean = true,
    onSeekToLine: (Long) -> Unit,
    controlsOpen: Boolean,
    onRevealControls: () -> Unit,
    onHideControls: () -> Unit,
    translationProgress: State<Float>? = null,
    /** Reports whether the lyric list is mid-scroll. */
    onScrollingChange: (Boolean) -> Unit = {},
    /** Whether this platform can turn picked lines into a card at all. */
    canPick: Boolean = false,
    /** Whether the reader is choosing lines to put on a share card. */
    picking: Boolean = false,
    /** Which lines are chosen, as indices into [lines]. */
    picked: Set<Int> = emptySet(),
    /** Long-press on a line: start picking, or fold that line into the pick. */
    onPickLine: (Int) -> Unit = {},
    /** Tap while picking: add or drop that line. */
    onTogglePick: (Int) -> Unit = {},
    /** Holds the sung line in the middle of the panel rather than at its top. */
    centerFocus: Boolean = false,
    focusFraction: Float = 0.5f,
    /** Extra room above the sung line when it rests near the top. */
    focusTopOffset: Dp = 0.dp,
    /** Room panel: smaller type, theme colours, no horizontal bleed. */
    compact: Boolean = false,
    /** Portrait/full and Classic opt in; Listen Together/TV stay identity. */
    completeSweepTail: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val lyricColor = if (compact) MaterialTheme.colorScheme.onSurface else Color.White
    val panelPlaying = isPlaying && active
    val clock = rememberLyricClock(trackKey, playhead, isPlaying, active)
    val subReveal = rememberSubLyricsReveal(subLines, trackKey)

    val isSynced = remember(lines) { lines.any { it.timeMs > 0L } }
    val duet = remember(lines) { lines.any { it.alignment == LyricAlignment.End } }

    val activeRows by remember(lines, isSynced) {
        derivedStateOf {
            if (!isSynced) emptyList() else activeLyricRows(lines, clock.longValue)
        }
    }
    val scrollLine = activeRows.firstOrNull() ?: -1
    val leadLine by remember(lines, isSynced) {
        derivedStateOf {
            if (!isSynced) {
                -1
            } else {
                activeLyricRows(lines, clock.longValue).firstOrNull() ?: -1
            }
        }
    }
    val focusLine = if (leadLine >= 0) leadLine else scrollLine
    val listState = rememberLazyListState()
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collect(onScrollingChange)
    }
    val viewportHeight by remember(listState) {
        derivedStateOf { listState.layoutInfo.viewportSize.height }
    }
    val keepScroll = remember(listState) { keepScrollInList(listState) }
    var browsingByDrag by remember { mutableStateOf(false) }
    val browsing = browsingByDrag || picking
    val onBottomHalfTap: () -> Unit = {
        if (!picking && !listState.isScrollInProgress) {
            onRevealControls()
        }
    }

    val reduceDynamicBlur by PlayerSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val lyricsBlur by PlayerSettings.lyricsBlur.collectAsStateWithLifecycle()
    val reduceAnimation by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()

    val glowing = !reduceAnimation && !reduceDynamicBlur && lyricsBlur &&
        renderEffectBlurSupported

    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) {
                browsingByDrag = true
            }
        }
    }

    val controlsOnScroll = rememberPlayerControlsOnScroll(
        onReveal = { if (!picking) onRevealControls() },
        onHide = onHideControls,
    )

    val currentLine by rememberUpdatedState(focusLine)
    val activeOnScreen by remember(listState) {
        derivedStateOf {
            listState.layoutInfo.visibleItemsInfo.any { it.index == currentLine }
        }
    }
    LaunchedEffect(browsingByDrag, activeOnScreen, listState.isScrollInProgress, panelPlaying) {
        if (panelPlaying && browsingByDrag && activeOnScreen && !listState.isScrollInProgress) {
            delay(600)
            browsingByDrag = false
        }
    }

    LaunchedEffect(browsingByDrag, listState.isScrollInProgress, panelPlaying) {
        if (panelPlaying && browsingByDrag && !listState.isScrollInProgress) {
            delay(5_000)
            browsingByDrag = false
        }
    }

    var run by remember(lines) { mutableStateOf(ScrollRun(0, 0f, LYRIC_SETTLE_MS)) }
    val since = remember(lines) { mutableFloatStateOf(0f) }
    LaunchedEffect(run.id) {
        if (run.id == 0) return@LaunchedEffect
        animate(
            initialValue = 0f,
            targetValue = run.spanMs,
            animationSpec = tween(run.spanMs.toInt(), easing = LinearEasing),
        ) { value, _ -> since.floatValue = value }
    }
    var placed by remember(trackKey) { mutableStateOf(false) }
    val centered = centerFocus && isSynced
    val density = LocalDensity.current
    val focusOffset: (Int) -> Int = { size ->
        if (!centered) {
            with(density) { focusTopOffset.roundToPx() }
        } else {
            val info = listState.layoutInfo
            (info.viewportStartOffset + (info.viewportEndOffset - info.viewportStartOffset) * focusFraction).toInt() - size / 2
        }
    }
    LaunchedEffect(focusLine, browsing, controlsOpen, active) {
        if (active && isSynced && !browsing &&
            focusLine >= 0 && focusLine in lines.indices
        ) {
            snapshotFlow { listState.layoutInfo }.first {
                it.viewportSize.height > 0 && (!centered || it.beforeContentPadding > 0)
            }
            val visible = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == focusLine }
            when {
                !placed -> {
                    listState.scrollToItem(focusLine, scrollOffset = -focusOffset(0))
                    if (centered) {
                        listState.layoutInfo.visibleItemsInfo
                            .firstOrNull { it.index == focusLine }
                            ?.let { listState.scrollBy((it.offset - focusOffset(it.size)).toFloat()) }
                    }
                    placed = true
                }
                visible != null -> {
                    val span = scrollLead(lines, clock.longValue + LYRIC_LINE_LEAD_BEYOND_WORD_MS).toInt()
                    val distance = (visible.offset - focusOffset(visible.size)).toFloat()
                    run = ScrollRun(run.id + 1, distance, span)
                    listState.animateScrollBy(
                        value = distance,
                        animationSpec = tween(durationMillis = span, easing = LYRIC_EASING),
                    )
                }
                else -> {
                    listState.animateScrollToItem(focusLine, scrollOffset = -focusOffset(0))
                    if (centered) {
                        listState.layoutInfo.visibleItemsInfo
                            .firstOrNull { it.index == focusLine }
                            ?.let {
                                listState.animateScrollBy(
                                    value = (it.offset - focusOffset(it.size)).toFloat(),
                                    animationSpec = tween(LYRIC_SETTLE_MS, easing = LYRIC_EASING),
                                )
                            }
                    }
                }
            }
        }
    }

    if (lines.isEmpty()) {
        val empty = modifier.revealLyricsControlsOnTap(!controlsOpen, onBottomHalfTap)
        if (looking) {
            LyricsSkeleton(empty)
        } else {
            Box(empty, contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(Res.string.no_lyrics_for_track),
                    style = MaterialTheme.typography.titleMedium,
                    color = lyricColor.copy(alpha = 0.6f),
                )
            }
        }
        return
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .then(if (compact) Modifier else Modifier.bleedHorizontally(PLAYER_GUTTER))
            .nestedScroll(controlsOnScroll)
            .nestedScroll(keepScroll)
            .revealLyricsControlsOnTap(!controlsOpen && !picking, onBottomHalfTap)
            .fadingEdges(),
        contentPadding = PaddingValues(
            top = if (centered) {
                with(LocalDensity.current) { viewportHeight.toDp() } * focusFraction
            } else {
                40.dp - GLOW_ROOM + focusTopOffset
            },
            bottom = with(LocalDensity.current) { viewportHeight.toDp() } * 0.8f,
            start = if (compact) 20.dp else PLAYER_GUTTER - GLOW_ROOM,
            end = if (compact) 20.dp else PLAYER_GUTTER - GLOW_ROOM,
        ),
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        itemsIndexed(lines) { index, line ->
            LyricsPanelLine(
                index = index,
                line = line,
                lines = lines,
                onSeekToLine = onSeekToLine,
                translationProgress = translationProgress,
                canPick = canPick,
                picking = picking,
                picked = picked,
                onPickLine = onPickLine,
                onTogglePick = onTogglePick,
                centerFocus = centerFocus,
                compact = compact,
                lyricColor = lyricColor,
                clock = clock,
                subReveal = subReveal,
                isSynced = isSynced,
                duet = duet,
                activeRows = activeRows,
                scrollLine = scrollLine,
                focusLine = focusLine,
                browsing = browsing,
                reduceDynamicBlur = reduceDynamicBlur,
                lyricsBlur = lyricsBlur,
                reduceAnimation = reduceAnimation,
                glowing = glowing,
                run = run,
                since = since,
                completeSweepTail = completeSweepTail,
            )
        }
    }
}
