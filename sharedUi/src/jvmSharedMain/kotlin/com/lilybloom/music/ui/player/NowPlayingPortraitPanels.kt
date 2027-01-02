package com.lilybloom.music.ui.player

import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.offset
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import com.lilybloom.music.data.settings.CoverSize
import com.lilybloom.music.data.settings.PlayerTitleAlignment
import com.lilybloom.music.data.settings.PlayerTitleSize
import com.lilybloom.music.ui.components.ExplicitBadge
import com.lilybloom.music.ui.components.menuAnchor
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.ui.haptics.rememberHaptics
import com.lilybloom.music.sharedui.resources.*
import org.jetbrains.compose.resources.stringResource
import dev.chrisbanes.haze.ExperimentalHazeApi
import androidx.compose.foundation.layout.BoxWithConstraintsScope


/** The song title row and the lyrics/queue panels over the artwork stage. */
@Composable
@OptIn(ExperimentalHazeApi::class)
internal fun BoxWithConstraintsScope.NowPlayingPortraitTitleAndPanels(
    state: NowPlayingPortraitState,
    queueHostHeight: Dp,
    currentTitleTop: () -> Dp,
    titleStart: () -> Dp,
) {
    with(state) {
        var queueOpen by queueOpenState
        var queueVisit by queueVisitState
        var lyricsScrolling by lyricsScrollingState
        var queueScrolling by queueScrollingState
        var lyricsControlsOpen by lyricsControlsOpenState
        var lyricsControlsTouches by lyricsControlsTouchesState
        var queueControlsOpen by queueControlsOpenState
        var queuePaneMounted by queuePaneMountedState
        var queueDragging by queueDraggingState
        var motionStylePickerOpen by rememberSaveable("lyric-motion-picker-PortraitPlayer-open") { mutableStateOf(false) }
        val selectedMotionStyle by PlayerSettings.lyricMotionStyle.collectAsStateWithLifecycle()
        var dismissBandBottom by dismissBandBottomState
        val coverSize by PlayerSettings.coverSize.collectAsStateWithLifecycle()
        val titleAlignment by PlayerSettings.playerTitleAlignment.collectAsStateWithLifecycle()
        val titleSize by PlayerSettings.playerTitleSize.collectAsStateWithLifecycle()
        val smallCover = coverSize == CoverSize.SMALL && !videoMode && !vinylSleeve
        fun coverP(): Float = if (smallCover) 1f else p()
        // ---- Title + menu ----
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .offset {
                    IntOffset(
                        x = 0,
                        y = (
                            currentTitleTop() -
                                lerp(0.dp, (headerHeight - THUMB_SIZE) / 2, coverP())
                        ).roundToPx(),
                    )
                }
                .layout { measurable, constraints ->
                    val start = titleStart().roundToPx()
                    val placeable = measurable.measure(constraints.offset(horizontal = -start))
                    layout(
                        constraints.constrainWidth(placeable.width + start),
                        constraints.constrainHeight(placeable.height),
                    ) { placeable.placeRelative(start, 0) }
                }
                .height(headerHeight)
                .onGloballyPositioned { dismissBandBottom = it.boundsInRoot().bottom },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                Modifier
                    .weight(1f)
                    .offset { IntOffset(0, (4.dp * (1f - coverP())).roundToPx()) }
                    .padding(end = 12.dp)
                    .graphicsLayer {
                        val scale = 1f - 0.2f * coverP()
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(0f, 0.5f)
                    },
            ) {

                val scrolls = {
                    !(lyricsOpen || queueOpen || queueDragging) && !collapsePastSettling
                }
                SlidingSongInfo(
                    song = song,
                    transition = infoTransition,
                    modifier = Modifier.additiveChrome(LocalPlayerChrome.current),
                ) { infoSong ->
                    val song = infoSong
                    var titleOverflowing by remember { mutableStateOf(false) }
                    val scrolling = scrolls()
                    val artistColor = chromeWhite(0.55f)
                    Column(
                        horizontalAlignment = if (titleAlignment == PlayerTitleAlignment.CENTER && !smallCover) Alignment.CenterHorizontally else Alignment.Start,
                    ) {
                        MarqueeText(
                            text = song.title,
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontSize = when (titleSize) {
                                    PlayerTitleSize.SMALL -> 17.sp
                                    PlayerTitleSize.NORMAL -> 20.sp
                                    PlayerTitleSize.LARGE -> 24.sp
                                },
                            ),
                            color = Color.White,
                            enabled = scrolling,
                            leading = if (song.isExplicit == true) {
                                { ExplicitBadge(color = artistColor) }
                            } else {
                                null
                            },
                            onOverflowChange = { titleOverflowing = it },
                            modifier = Modifier.opensPage(song.albumId, onOpenAlbum),
                        )
                        ArtistCreditsMarquee(
                            text = song.artist,
                            credits = remember(song.artist, song.artists, song.artistId) {
                                artistCredits(song.artist, song.artists, song.artistId)
                            },
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.W500,
                                fontSize = when (titleSize) {
                                    PlayerTitleSize.SMALL -> 17.sp
                                    PlayerTitleSize.NORMAL -> 20.sp
                                    PlayerTitleSize.LARGE -> 24.sp
                                },
                            ),
                            color = artistColor,
                            enabled = scrolling,
                            startDelayMillis = if (titleOverflowing) MARQUEE_ARTIST_STAGGER_MS else 0L,
                            onOpenArtist = onOpenArtist,
                        )
                        if (!showPlayerVolume) {
                            CompactStreamStatsLine(song)
                        }
                    }
                }
            }
            // The menu lives beside the title now: bold vertical dots at
            // the far end, centred on the title and artist lines, within
            // thumb reach instead of the far top corner.
            val menuHaptics = rememberHaptics()
            val menuLabel = stringResource(Res.string.more)
            Canvas(
                modifier = Modifier
                    .then(
                        if (smallCover) {
                            Modifier.background(
                                Color.White.copy(alpha = 0.14f),
                                RoundedCornerShape(percent = 50),
                            )
                        } else {
                            Modifier
                        },
                    )
                    .size(44.dp)
                    .menuAnchor()
                    .semantics { contentDescription = menuLabel }
                    .combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            menuHaptics.play(Haptic.Tap)
                            onOpenMenu()
                        },
                        onLongClick = {
                            menuHaptics.play(Haptic.Tap)
                            onOpenMenu()
                        },
                    ),
            ) {
                val dotRadius = 3.2.dp.toPx()
                val gap = 10.dp.toPx()
                val centreX = size.width - dotRadius - 2.dp.toPx()
                val centreY = size.height / 2f
                for (i in -1..1) {
                    drawCircle(
                        color = Color.White,
                        radius = dotRadius,
                        center = androidx.compose.ui.geometry.Offset(
                            centreX,
                            centreY + i * gap,
                        ),
                    )
                }
            }
        }

        val lyricsPanelVisible = (lyricsOpen && collapseDone) || (smallCover && !queueOpen)
        if (lyricsPanelVisible || playerPrewarmStage >= 2) {
                LyricsTranslationMotion(
                    trigger = lyricsTranslation.transition,
                    reduceMotion = lyricsTranslation.reduceMotion,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = headerHeight)
                        .offset {
                            if (lyricsPanelVisible) IntOffset.Zero else IntOffset(100_000, 0)
                        }
                        .graphicsLayer { alpha = if (lyricsPanelVisible) panelFade.value else 0f }
                ) { particleProgress ->
                    LyricsPanel(
                        lines = lyrics.orEmpty(),
                        subLines = lyricsTranslation.subLines,
                        trackKey = song.videoId,
                        playhead = lyricsPlayhead,
                        looking = !lyricsUnavailable,
                        isPlaying = isPlaying && position.advancing,
                        active = lyricsPanelVisible,
                        onSeekToLine = seekToLyric,
                        controlsOpen = lyricsControlsOpen || smallCover,
                        onRevealControls = { lyricsControlsOpen = true },
                        onHideControls = { lyricsControlsOpen = false },
                        translationProgress = particleProgress,
                        onScrollingChange = { lyricsScrolling = it },
                        completeSweepTail = true,
                        focusTopOffset = 56.dp,
                        canPick = lyricsShareEnabled,
                        picking = lyricPicker.picking,
                        picked = lyricPicker.picks,
                        onPickLine = lyricPicker.pick,
                        onTogglePick = lyricPicker.toggle,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

            val translateShown = lyricsPanelVisible && (lyricsControlsOpen || smallCover)
            val translateFade by animateFloatAsState(
                targetValue = if (translateShown) 1f else 0f,
                animationSpec = tween(if (translateShown) 220 else 160),
                label = "translateFade",
            )
            if (translateFade > 0.01f && !lyricPicker.picking) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .graphicsLayer { alpha = translateFade },
                ) {
                    LyricsToggles(
                        lyricsTranslation, lyrics, karaokeFeature, left = true,
                        enabled = translateShown,
                        onMotionStyleClick = { motionStylePickerOpen = true },
                    )
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .graphicsLayer { alpha = translateFade },
                ) {
                    LyricsToggles(
                        lyricsTranslation, lyrics, karaokeFeature, left = false,
                        enabled = translateShown, onKaraokeTouch = { lyricsControlsTouches++ },
                        onMotionStyleClick = { motionStylePickerOpen = true },
                    )
                }
            }
            if (motionStylePickerOpen) {
                PortraitLyricMotionStylePickerDialog(
                    selected = selectedMotionStyle,
                    onSelect = { PlayerSettings.setLyricMotionStyle(it) },
                    onDismiss = { motionStylePickerOpen = false },
                )
            }
            if (lyricPicker.picking) {
                LyricsPickBar(
                    shareEnabled = lyricPicker.picks.isNotEmpty() &&
                        !lyricPicker.overBudget,
                    onCancel = lyricPicker.cancel,
                    onShare = lyricPicker.share,
                    hazeState = queueHaze,
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }

        val queueContentHeight = (queueHostHeight - ART_BOX_TOP_PAD - 18.dp)
            .coerceAtLeast(0.dp)
        val queueDeckInset = (queueContentHeight - maxHeight).coerceAtLeast(0.dp)
        val queuePanelVisible = !lyricsOpen &&
            (queueDragging || (queueOpen && queueShowing && collapseDone))
        if (queuePanelVisible || playerPrewarmStage >= 3 || queuePaneMounted) {
            SideEffect { queuePaneMounted = true }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .layout { measurable, constraints ->
                        val height = queueContentHeight.roundToPx()
                        val placeable = measurable.measure(
                            constraints.copy(minHeight = height, maxHeight = height),
                        )
                        layout(placeable.width, constraints.maxHeight) {
                            placeable.placeRelative(0, 0)
                        }
                    }
                    .padding(top = headerHeight)
                    .offset {
                        if (queuePanelVisible) IntOffset.Zero else IntOffset(100_000, 0)
                    }
                    .graphicsLayer {
                        alpha = if (!queuePanelVisible) {
                            0f
                        } else if (queueDragging) {
                            ((queueSlide.floatValue - 0.45f) / 0.55f).coerceIn(0f, 1f)
                        } else {
                            panelFade.value
                        }
                        translationY = if (queuePanelVisible) {
                            (1f - queueSlide.floatValue) * 26.dp.toPx()
                        } else {
                            0f
                        }
                    },
            ) {
                InlineQueue(
                    queue = queue,
                    currentIndex = queueIndex,
                    autoplayEnabled = autoplayEnabled,
                    controlsLocked = controlsLocked,
                    hazeState = queueHaze,
                    onJumpTo = onJumpTo,
                    onRemove = onRemoveFromQueue,
                    onMove = onMoveInQueue,
                    onClear = onClearQueue,
                    onSongMenu = onQueueSongMenu,
                    onScrollingChange = { queueScrolling = it },
                    onSwipeToQueue = onQueueSwipeToQueue,
                    gesturesEnabled = queuePanelVisible && queueOpen && !queueDragging,
                    undoNotice = queueUndoNotice,
                    selection = queueSelection,
                    onBulkAction = onQueueBulkAction,
                    onRemoveSelected = onQueueRemoveEntries,
                    onDragActiveChange = onQueueDragActiveChange,
                    onAddAllToPlaylist = onQueueAddAllToPlaylist,
                    playerDeckInset = queueDeckInset,
                    collapsePlayerOnScroll = true,
                    onRevealPlayer = { if (!queueSelection.active) queueControlsOpen = true },
                    onHidePlayer = { queueControlsOpen = false },
                    modifier = Modifier.weight(1f),
                    playbackControls = queuePlaybackControls,
                    repeatMode = queueRepeatMode,
                    presentationPending = queuePresentationPending,
                    queueVisit = queueVisit,
                )
            }
        }
    }
}
