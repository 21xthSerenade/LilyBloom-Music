package com.lilybloom.music.ui.player

import com.lilybloom.music.ui.components.trackArtSize
import androidx.compose.ui.layout.ContentScale
import com.lilybloom.music.sharedui.resources.*
import com.lilybloom.music.ui.components.ExplicitSongTitle

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd

import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.lilybloom.music.ui.components.longPressMenuClickable
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Velocity
import coil3.compose.AsyncImage
import com.lilybloom.music.ui.components.thumbnailBorder
import com.lilybloom.music.ui.icons.LilyBloomIcons
import com.lilybloom.music.data.model.PlaybackSourceType
import com.lilybloom.music.data.model.ROW_ART_PX
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.model.QueueEntryIdentity
import com.lilybloom.music.data.model.QueueTier
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.playback.autoplaySectionStart
import com.lilybloom.music.ui.AppUi
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlin.math.abs
import kotlin.math.roundToInt

/** Swallows whatever scroll the queue list itself didn't use. */
internal fun keepScrollInList(listState: LazyListState) = object : NestedScrollConnection {
    override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource,
    ): Offset = available

    override suspend fun onPreFling(available: Velocity): Velocity =
        if (available.y > 0f && !listState.canScrollBackward) available else Velocity.Zero

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity = available
}

/** How a queue row moves when the running order changes under it. */
internal val QUEUE_ROW_MOTION = queueHeadingTween<IntOffset>()

/** Keep a receding deck from pulling the current scroll back towards the start. */
@Composable
internal fun queueDeckScrollInset(listState: LazyListState, visibleInset: Dp): Dp {
    val liveInset by rememberUpdatedState(visibleInset)
    var retainedInset by remember(listState) { mutableStateOf(visibleInset) }
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress to liveInset }.collectLatest { (scrolling, inset) ->
            if (inset >= retainedInset) {
                retainedInset = inset
            } else if (!scrolling) {
                animate(
                    initialValue = retainedInset.value,
                    targetValue = inset.value,
                    animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                ) { value, _ -> retainedInset = value.dp }
            }
        }
    }
    return maxOf(visibleInset, retainedInset)
}

internal val PLAYER_LIST_EDGE_FADE = 28.dp
internal val QUEUE_PRIMARY_HEADING_TOP_PADDING = 2.dp

/** Softens the list where it meets the header and the scrubber. */
internal fun Modifier.fadingEdges(
    bottomInset: Dp = 0.dp,
    topFadePx: DrawScope.() -> Float = { PLAYER_LIST_EDGE_FADE.toPx() },
): Modifier = this
    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithContent {
        val bottom = (size.height - bottomInset.toPx()).coerceAtLeast(0f)
        clipRect(bottom = bottom) {
            this@drawWithContent.drawContent()
            val fade = PLAYER_LIST_EDGE_FADE.toPx()
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.Transparent, Color.Black),
                    startY = 0f,
                    endY = topFadePx(),
                ),
                blendMode = BlendMode.DstIn,
            )
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.Black, Color.Transparent),
                    startY = bottom - fade,
                    endY = bottom,
                ),
                blendMode = BlendMode.DstIn,
            )
        }
    }

/** The live queue, in the player itself. */
@Composable
internal fun InlineQueue(
    queue: List<Song>,
    currentIndex: Int,
    autoplayEnabled: Boolean,
    /** Read-only: the party's running order is the host's while this is set. */
    controlsLocked: Boolean,
    hazeState: HazeState,
    onJumpTo: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    onMove: (Int, Int) -> Unit,
    onClear: () -> Unit,
    onSongMenu: (Int, Song) -> Unit = { _, _ -> },
    /** Null where the host can't move a row into Next in queue: swipes then only remove. */
    onSwipeToQueue: (suspend (Int, Song) -> Boolean)? = null,
    undoNotice: @Composable (HazeState) -> Unit = {},
    selection: QueueSelectionState? = null,
    onBulkAction: suspend (List<Song>, QueueBulkAction) -> Boolean = { _, _ -> false },
    onRemoveSelected: suspend (List<QueueEntryIdentity>) -> Unit = {},
    /** Null hides the sections' Add all to playlist buttons rather than leaving them inert. */
    onAddAllToPlaylist: ((List<Song>) -> Unit)? = null,
    /** Prewarmed/offscreen queue panes must not accept or finish a swipe. */
    gesturesEnabled: Boolean = true,
    onScrollingChange: (Boolean) -> Unit = {},
    onDragActiveChange: (Boolean) -> Unit = {},
    /** Space occupied by the phone deck over the stable, full-height viewport. */
    playerDeckInset: Dp = 0.dp,
    /** Phone only: let queue scrolling dismiss/restore the lower half player. */
    collapsePlayerOnScroll: Boolean = false,
    onRevealPlayer: () -> Unit = {},
    onHidePlayer: () -> Unit = {},
    modifier: Modifier = Modifier,
    /** Android player only; standalone queues keep their current header. */
    playbackControls: (@Composable () -> Unit)? = null,
    repeatMode: Int = RepeatModes.OFF,
    presentationPending: Boolean = false,
    queueVisit: Int? = null,
) {
    val showHistory by PlayerSettings.showQueueHistory.collectAsStateWithLifecycle()
    val liveTracks = remember(queue, currentIndex, showHistory) { splitQueue(queue, currentIndex, showHistory) }
    val candidate = Triple(liveTracks, repeatMode, autoplayEnabled)
    val lastPresentation = remember { arrayOf(candidate) }
    val (tracks, headerRepeatMode, headerAutoplayEnabled) = if (presentationPending) lastPresentation[0] else candidate
    SideEffect { if (!presentationPending) lastPresentation[0] = candidate }
    val latestPresentationPending by rememberUpdatedState(presentationPending)
    val useSourceHeaders = playbackControls != null
    val listState = if (queueVisit == null) rememberLazyListState() else remember(queueVisit) {
        LazyListState(firstVisibleItemIndex = upcomingStartIndex(tracks, useSourceHeaders))
    }
    val density = LocalDensity.current
    var footerHeight by remember { mutableStateOf(0.dp) }
    val scrollDeckInset = if (collapsePlayerOnScroll) queueDeckScrollInset(listState, playerDeckInset) else playerDeckInset
    val reduceDynamicBlur by PlayerSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collect(onScrollingChange)
    }
    val keepScroll = remember(listState) { keepScrollInList(listState) }
    val controlsOnScroll = rememberPlayerControlsOnScroll(
        enabled = collapsePlayerOnScroll,
        onReveal = onRevealPlayer,
        onHide = onHidePlayer,
    )
    val reduceAnimation by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    val swipeToPlayNext by AppUi.host.swipeToPlayNext.collectAsStateWithLifecycle()
    val selectionState = selection ?: remember { QueueSelectionState() }
    val canAddAll = onAddAllToPlaylist != null
    val showEmptyHeader = useSourceHeaders &&
        tracks.user.isEmpty() && tracks.context.isEmpty() && tracks.autoplay.isEmpty()
    val showAutoplaySection = !showEmptyHeader && (headerAutoplayEnabled || tracks.autoplay.isNotEmpty())
    val primarySection = when {
        tracks.user.isNotEmpty() -> QueueSection.USER
        tracks.context.isNotEmpty() -> QueueSection.CONTEXT
        showAutoplaySection -> QueueSection.AUTOPLAY
        else -> null
    }
    val allTracks = remember(tracks) { tracks.rows }
    val latestTracks by rememberUpdatedState(tracks)
    val drag = rememberQueueDrag(listState, liveTracks, { from, to ->
        if (!latestPresentationPending) onMove(from, to)
    }, onDragActiveChange)
    drag.bottomReservePx = with(density) {
        (footerHeight + scrollDeckInset).roundToPx() - (footerHeight + playerDeckInset).roundToPx()
    }
    LaunchedEffect(tracks, selectionState.active) {
        selectionState.retain(allTracks)
        if (selectionState.active) drag.held?.let { drag.end(it.key) }
    }
    val swipesEnabled = !controlsLocked && !selectionState.active && gesturesEnabled && drag.held == null
    fun addAll(rows: List<QueueTrack>) {
        if (!latestPresentationPending && !selectionState.active && rows.isNotEmpty()) {
            onAddAllToPlaylist?.invoke(rows.map { it.song })
        }
    }
    fun resolveSwipeTrack(original: QueueTrack): QueueTrack? {
        val live = tracks.history.firstOrNull { it.key == original.key }
            ?: tracks.user.firstOrNull { it.key == original.key }
            ?: tracks.context.firstOrNull { it.key == original.key }
            ?: tracks.autoplay.firstOrNull { it.key == original.key }
        return live?.takeIf { it.sameEntryAs(original) }
    }
    val canCommitSwipe: (QueueTrack, QueueSwipeAction) -> Boolean = { original, action ->
        val live = resolveSwipeTrack(original)
        val destination = if (swipeToPlayNext) tracks.user.firstOrNull() else tracks.user.lastOrNull()
        !latestPresentationPending && swipesEnabled && live != null &&
            (action == QueueSwipeAction.REMOVE || (onSwipeToQueue != null &&
                live.key != destination?.key))
    }
    val commitSwipe: suspend (QueueTrack, QueueSwipeAction) -> Boolean = { original, action ->
        val live = resolveSwipeTrack(original)
        if (live != null && canCommitSwipe(original, action)) {
            when (action) {
                QueueSwipeAction.REMOVE -> {
                    onRemove(live.timelineIndex)
                    true
                }
                QueueSwipeAction.QUEUE -> {
                    val moveToHead = swipeToPlayNext
                    if (onSwipeToQueue?.invoke(live.timelineIndex, live.song) == true) {
                        withTimeoutOrNull(2_000) {
                            snapshotFlow {
                                val rows = latestTracks.user
                                val destination = if (moveToHead) rows.firstOrNull() else rows.lastOrNull()
                                destination != null && destination.sameEntryAs(live)
                            }.first { it }
                        } == true
                    } else false
                }
            }
        } else false
    }
    val nowPlaying = tracks.nowPlaying
    val contextSong = tracks.context.firstOrNull()?.song

    var hasScrolledOnce by remember(listState) { mutableStateOf(false) }
    val pendingTap = remember(listState) { arrayOfNulls<QueueTap>(1) }
    val anchoredTapKey = remember(listState) { arrayOfNulls<String>(1) }
    val jumpTo: (Int) -> Unit = jump@{ index ->
        if (latestPresentationPending) return@jump
        val row = latestTracks.rows.firstOrNull { it.timelineIndex == index }
        val offset = row?.let { r -> listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == r.key }?.offset }
        pendingTap[0] = if (row != null && offset != null) {
            QueueTap(row, offset, fromHistory = latestTracks.history.any { it.key == row.key })
        } else null
        onJumpTo(index)
    }
    SideEffect {
        val tap = pendingTap[0] ?: return@SideEffect
        val playing = nowPlaying ?: return@SideEffect
        if (!tap.matches(playing)) return@SideEffect
        pendingTap[0] = null
        if (selectionState.active || drag.held != null) return@SideEffect
        anchoredTapKey[0] = playing.key
        if (tap.fromHistory) return@SideEffect
        listState.requestScrollToItem(upcomingStartIndex(tracks, useSourceHeaders), -tap.viewportOffset)
    }
    LaunchedEffect(listState, currentIndex, nowPlaying?.key, showHistory) {
        val target = upcomingStartIndex(latestTracks, useSourceHeaders)
        val scrolledAway = listState.firstVisibleItemIndex != target || listState.firstVisibleItemScrollOffset != 0
        val anchoredByTap = nowPlaying != null && anchoredTapKey[0] == nowPlaying.key
        anchoredTapKey[0] = null
        pendingTap[0]?.let { tap -> if (nowPlaying == null || !tap.matches(nowPlaying)) pendingTap[0] = null }
        if (!selectionState.active && drag.held == null && nowPlaying != null) {
            if (scrolledAway && !anchoredByTap) {
                if (hasScrolledOnce) {
                    listState.animateScrollToItem(target)
                } else {
                    listState.scrollToItem(target)
                }
            }
            hasScrolledOnce = true
        }
    }

    val selectInHeader = useSourceHeaders && selection != null && !selectionState.active
    val headingGeometry = listOf(
        tracks.history.isNotEmpty(), tracks.user.isNotEmpty(), tracks.context.isNotEmpty(), tracks.autoplay.isNotEmpty(),
        contextSourceName(contextSong, nowPlaying?.song), showAutoplaySection, headerRepeatMode, headerAutoplayEnabled,
        selectionState.active, canAddAll,
    )
    val lastLayout = remember(listState) { arrayOf(tracks to headingGeometry) }
    val animateRowPlacement = remember(listState, tracks, headingGeometry) {
        val (previousTracks, previousGeometry) = lastLayout[0]
        previousTracks !== tracks && previousGeometry == headingGeometry
    } || drag.held != null
    SideEffect { lastLayout[0] = tracks to headingGeometry }
    val sectionRows = key(listState, nowPlaying?.key) {
        mapOf(
            QueueSection.USER to rememberQueueSectionRows(tracks.user, reduceAnimation),
            QueueSection.CONTEXT to rememberQueueSectionRows(tracks.context, reduceAnimation),
            QueueSection.AUTOPLAY to rememberQueueSectionRows(
                tracks.autoplay, reduceAnimation,
                animateExit = headerRepeatMode == RepeatModes.ALL || !headerAutoplayEnabled,
            ),
        )
    }
    val visibleHeadings = QueueSection.entries.associateWith { section ->
        (if (section == QueueSection.AUTOPLAY) showAutoplaySection else tracks[section].isNotEmpty()) &&
            (!useSourceHeaders || section != primarySection)
    }
    val standaloneVisibility = if (!useSourceHeaders && !reduceAnimation) {
        remember(listState) { visibleHeadings.mapValues { MutableTransitionState(it.value) } }
            .also { states -> states.forEach { (section, state) -> state.targetState = visibleHeadings.getValue(section) } }
    } else emptyMap()
    val sectionHeading: @Composable (QueueSection?, Boolean, Boolean) -> Unit = { section, primary, visible ->
        val rows = section?.let { tracks[it] }.orEmpty()
        val actionable = visible && !selectionState.active
        val userSection = section == QueueSection.USER
        val actions: @Composable (Boolean) -> Unit = { animate ->
            QueueSectionHeadingActions(
                select = actionable && primary && selectInHeader && rows.isNotEmpty(),
                clear = actionable && userSection && rows.isNotEmpty(),
                add = actionable && canAddAll && rows.isNotEmpty(),
                reserveAddSpace = userSection && canAddAll,
                locked = controlsLocked,
                enabled = !presentationPending,
                animate = animate,
                onSelect = selectionState::start,
                onClear = onClear,
                onAdd = { addAll(rows) },
            )
        }
        if (useSourceHeaders) {
            val source = when (section) {
                QueueSection.USER -> stringResource(Res.string.queue_from_queue)
                QueueSection.CONTEXT -> contextSourceName(contextSong, nowPlaying?.song)?.let {
                    stringResource(Res.string.queue_from_source, it)
                } ?: stringResource(Res.string.queue_from_queue)
                QueueSection.AUTOPLAY -> stringResource(when (if (primary) headerRepeatMode else RepeatModes.OFF) {
                    RepeatModes.ALL -> Res.string.queue_from_autoplay_repeat_all
                    RepeatModes.ONE -> Res.string.queue_from_autoplay_repeat_one
                    else -> Res.string.queue_from_autoplay
                })
                null -> stringResource(if (nowPlaying != null && headerAutoplayEnabled && headerRepeatMode == RepeatModes.ALL) {
                    Res.string.queue_from_autoplay_repeat_all
                } else Res.string.queue_is_empty)
            }
            QueueSourceHeading(
                source = retainVisibleHeading(source, visible),
                primary = primary,
                reduceAnimation = reduceAnimation,
                trailing = actions,
                clearAtEnd = userSection && !canAddAll,
                subtitleMaxLines = if (section == null || section == QueueSection.AUTOPLAY) Int.MAX_VALUE else 2,
            )
        } else if (section == QueueSection.AUTOPLAY) {
            StandaloneAutoplayHeading(retainVisibleHeading(rows.isNotEmpty(), visible), reduceAnimation, trailing = actions)
        } else {
            val contextTitle = contextSong?.playbackSource?.takeIf { it.isNotBlank() }
                ?: contextSong?.albumName?.takeIf { it.isNotBlank() }
                ?: nowPlaying?.song?.playbackSource?.takeIf { it.isNotBlank() }
                ?: nowPlaying?.song?.albumName?.takeIf { it.isNotBlank() }
            val title = if (userSection) stringResource(Res.string.next_in_queue)
                else if (contextTitle != null) stringResource(Res.string.next_from, contextTitle)
                else stringResource(Res.string.queue)
            QueueHeading(
                title = retainVisibleHeading(title, visible),
                reduceAnimation = reduceAnimation,
                modifier = Modifier.padding(top = 16.dp, bottom = 6.dp),
                clearAtEnd = userSection && !canAddAll,
                trailing = actions,
            )
        }
    }
    Column(modifier.fillMaxWidth()) {
        playbackControls?.invoke()
        QueueSelectionHeading(!useSourceHeaders, selection, selectionState, allTracks, controlsLocked, reduceAnimation)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .bleedHorizontally(PLAYER_GUTTER),
        ) {
            LazyColumn(
                state = listState,
                overscrollEffect = null,
                modifier = (if (collapsePlayerOnScroll) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
                    .fadingEdges(
                        bottomInset = playerDeckInset,
                        topFadePx = {
                            val fullFade = PLAYER_LIST_EDGE_FADE.toPx()
                            val heading = if (useSourceHeaders) {
                                val headingIndex = upcomingStartIndex(tracks, useSourceHeaders)
                                listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == headingIndex }
                            } else null
                            if (heading == null) fullFade else {
                                (QUEUE_PRIMARY_HEADING_TOP_PADDING.toPx() + abs(heading.offset.toFloat()))
                                    .coerceAtMost(fullFade)
                            }
                        },
                    )
                    .then(
                        if (!reduceDynamicBlur) {
                            Modifier.hazeSource(hazeState, zIndex = 1f)
                        } else Modifier,
                    )
                    .nestedScroll(keepScroll)
                    .then(if (collapsePlayerOnScroll) Modifier.nestedScroll(controlsOnScroll) else Modifier),
                contentPadding = PaddingValues(start = PLAYER_GUTTER, end = PLAYER_GUTTER, bottom = footerHeight + scrollDeckInset),
            ) {
                queueHeadingItem(
                    "header-history", tracks.history.isNotEmpty(), reduceAnimation,
                    hasPreviousSection = false,
                ) {
                    QueueHeading(
                        title = stringResource(Res.string.previously_played),
                        reduceAnimation = reduceAnimation,
                        modifier = Modifier.padding(top = 12.dp, bottom = 6.dp),
                    ) { animate ->
                        QueueHeadingAction(!selectionState.active && canAddAll, animate) { interactive ->
                            QueueAddAllButton(controlsLocked, interactive && !presentationPending) { addAll(tracks.history) }
                        }
                    }
                }
                if (tracks.history.isNotEmpty()) {
                    items(tracks.history, key = { it.key }) { track ->
                        SwipeableQueueRow(
                            track = track,
                            onClick = { jumpTo(track.timelineIndex) },
                            onLongPress = { onSongMenu(track.timelineIndex, track.song) },
                            locked = controlsLocked,
                            selection = selectionState,
                            ready = !presentationPending,
                            swipesEnabled = swipesEnabled,
                            reduceAnimation = reduceAnimation,
                            canCommitSwipe = canCommitSwipe,
                            commitSwipe = commitSwipe,
                            modifier = queueMotion(reduceAnimation, animateRowPlacement),
                        )
                    }
                }
                if (useSourceHeaders) {
                    queueHeadingItem("header-primary", true, reduceAnimation, hasPreviousSection = false) {
                        sectionHeading(primarySection, true, true)
                    }
                }
                var hasPreviousSection = useSourceHeaders || tracks.history.isNotEmpty()
                for (section in QueueSection.entries) {
                    val visible = visibleHeadings.getValue(section)
                    queueHeadingItem("header-${section.name}", visible, reduceAnimation, hasPreviousSection,
                        visibility = standaloneVisibility[section]) {
                        sectionHeading(section, false, visible)
                    }
                    queueSection(sectionRows.getValue(section), section, drag, controlsLocked, jumpTo, onSongMenu,
                        swipesEnabled, reduceAnimation, animateRowPlacement, canCommitSwipe, commitSwipe,
                        selectionState, ready = !presentationPending)
                    hasPreviousSection = hasPreviousSection || visible
                }
            }
            drag.held?.let { held ->
                Box(
                    Modifier.matchParentSize()
                        .then(if (playbackControls != null) Modifier.clipToBounds() else Modifier)
                        .padding(horizontal = PLAYER_GUTTER),
                ) {
                    InlineQueueRow(
                        song = held.song,
                        onClick = {},
                        draggable = true,
                        lifted = true,
                        modifier = Modifier.offset { IntOffset(0, drag.heldTop.roundToInt()) },
                    )
                }
            }
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = PLAYER_GUTTER)
                    .padding(bottom = playerDeckInset)
                    .onSizeChanged { footerHeight = with(density) { it.height.toDp() } },
            ) {
                undoNotice(hazeState)
                QueueSelectionBar(
                    selectionState,
                    liveTracks.rows,
                    queue,
                    reduceAnimation,
                    onBulkAction,
                    onRemoveSelected,
                    hazeState,
                )
            }
        }
    }
}
