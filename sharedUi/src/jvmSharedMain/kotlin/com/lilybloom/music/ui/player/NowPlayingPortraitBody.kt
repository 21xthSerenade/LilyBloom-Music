package com.lilybloom.music.ui.player

import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.constrain
import androidx.compose.ui.unit.Constraints
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.util.lerp
import com.lilybloom.music.data.settings.ArtworkCornerStyle
import com.lilybloom.music.data.settings.CoverSize
import com.lilybloom.music.sharedui.resources.Res
import com.lilybloom.music.sharedui.resources.mix_view_seconds
import com.lilybloom.music.ui.haptics.Haptic
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.stringResource
import dev.chrisbanes.haze.ExperimentalHazeApi
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.ColumnScope


/** One double-tap on a portrait video's side moves the playhead this far. */
private const val VIDEO_SEEK_STEP_MS = 5_000L

/** How long the portrait video seek cue stays up, gathering further double-taps. */
private const val VIDEO_SEEK_CUE_MS = 700L

/** The portrait player's artwork stage, with the title/panels and deck below it. */
@Composable
@OptIn(ExperimentalHazeApi::class)
internal fun ColumnScope.NowPlayingPortraitBody(state: NowPlayingPortraitState) {
    with(state) {
        var showVideoQuality by showVideoQualityState
        var videoRendered by videoRenderedState
        var canvasSurfaceRendered by canvasRenderedState
        var canvasFrame by canvasFrameState
        var queueOpen by queueOpenState
        var queueVisit by queueVisitState
        var queueControlsOpen by queueControlsOpenState
        var queueDragging by queueDraggingState
        var queueReleased by queueReleasedState
        var heroHeight by heroHeightState
        var playerBounds by playerBoundsState
        var expandedSquare by expandedSquareState
        var dismissBandTop by dismissBandTopState
        var dismissBandBottom by dismissBandBottomState
        var dismissBandSpace by dismissBandSpaceState
        var videoControlsShown by remember(song.videoId, song.queueEntryId, videoMode) { mutableStateOf(true) }
        var videoControlTouches by remember(song.videoId, song.queueEntryId, videoMode) { mutableIntStateOf(0) }
        // The double-tap seek cue: which physical side, how many seconds gathered while
        // it is up.
        var seekCueDirection by remember(song.videoId, song.queueEntryId, videoMode) { mutableIntStateOf(0) }
        var seekCueSeconds by remember(song.videoId, song.queueEntryId, videoMode) { mutableIntStateOf(0) }
        var seekCueVisible by remember(song.videoId, song.queueEntryId, videoMode) { mutableStateOf(false) }
        var seekCueSerial by remember(song.videoId, song.queueEntryId, videoMode) { mutableIntStateOf(0) }
        var seekCueTargetMs by remember(song.videoId, song.queueEntryId, videoMode) { mutableLongStateOf(-1L) }
        LaunchedEffect(seekCueSerial) {
            if (seekCueSerial > 0) {
                delay(VIDEO_SEEK_CUE_MS)
                seekCueVisible = false
                seekCueTargetMs = -1L
            }
        }
        fun seekVideoBy(direction: Int) {
            val gathering = seekCueVisible && seekCueTargetMs >= 0L
            val base = if (gathering) seekCueTargetMs else position.positionMs
            val target = (base + direction * VIDEO_SEEK_STEP_MS).let {
                if (durationMs > 0L) it.coerceIn(0L, durationMs) else it.coerceAtLeast(0L)
            }
            seekCueSeconds = if (gathering && seekCueDirection == direction) {
                seekCueSeconds + (VIDEO_SEEK_STEP_MS / 1_000L).toInt()
            } else {
                (VIDEO_SEEK_STEP_MS / 1_000L).toInt()
            }
            seekCueDirection = direction
            seekCueTargetMs = target
            seekCueVisible = true
            seekCueSerial++
            onSeek(target)
        }
        LaunchedEffect(
            videoMode, videoControlsShown, videoControlTouches,
            audioVersionSwitching, versionPending, queueOpen, lyricsOpen, showVideoQuality,
        ) {
            if (versionPillAutoHides(
                    videoMode, videoControlsShown, versionPending,
                    queueOpen || lyricsOpen || showVideoQuality,
                ) && !audioVersionSwitching
            ) {
                delay(2_600)
                videoControlsShown = false
            }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val queueHostHeight = maxHeight
        Column(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { dismissBandSpace = it }
                .pointerInput(showAudioPipeline, showCast, panelScrolling) {
                    if (showAudioPipeline || showCast || panelScrolling) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val space = dismissBandSpace
                        val y = space?.localToRoot(down.position)?.y
                            ?: down.position.y
                        val panelUp = queueOpen || lyricsOpen ||
                            queueSlide.floatValue > 0.01f
                        val bandTop: Float
                        val bandBottom: Float
                        if (panelUp) {
                            bandTop = space?.positionInRoot()?.y ?: 0f
                            bandBottom = bandTop +
                                (ART_BOX_TOP_PAD + headerHeight).toPx()
                        } else {
                            bandTop = dismissBandTop
                            bandBottom = dismissBandBottom
                        }
                        if (y >= bandTop && y <= bandBottom) {
                            if (!panelUp) {
                                dragQueueIn(
                                    down = down,
                                    travel = bandBottom - bandTop -
                                        headerHeight.toPx(),
                                    slide = queueSlide,
                                    onHold = { dragging ->
                                        if (dragging && !queueOpen) queueVisit++
                                        queueDragging = dragging
                                    },
                                    onSettle = { open ->
                                        if (open != queueOpen) {
                                            haptics.play(
                                                if (open) Haptic.Expand else Haptic.Tap,
                                            )
                                            if (open) queueControlsOpen = true
                                            queueOpen = open
                                        }
                                        queueReleased++
                                    },
                                )
                            }
                            return@awaitEachGesture
                        }
                        if (down.isConsumed) return@awaitEachGesture
                        val drag = awaitVerticalTouchSlopOrCancellation(down.id) { change, _ ->
                            change.consume()
                        }
                        if (drag != null) verticalDrag(drag.id) { it.consume() }
                    }
                }
                .padding(horizontal = PLAYER_GUTTER),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
        val versionAligningFlow by PlayerSettings.versionAlignmentInProgress.collectAsStateWithLifecycle()
        val versionAligning = showVersionAligning && versionAligningFlow
        val versionSwitching = versionAligning || audioVersionSwitching
        var controlSpread by remember { mutableStateOf(lastControlSpread) }
        val coverSize by PlayerSettings.coverSize.collectAsStateWithLifecycle()
        val artworkCornerStyle by PlayerSettings.artworkCornerStyle.collectAsStateWithLifecycle()
        val smallCover = coverSize == CoverSize.SMALL && !videoMode && !vinylSleeve
        val largeCover = coverSize == CoverSize.LARGE && !videoMode && !vinylSleeve
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .widthIn(max = PLAYER_MAX_WIDTH)
                .fillMaxWidth()
                .padding(top = ART_BOX_TOP_PAD, bottom = 18.dp),
        ) {
            val roomy = maxHeight + controlSpread
            val wantArt = minOf(
                maxWidth,
                roomy - ART_TITLE_GAP - headerHeight,
            )
            val fullArt = if (largeCover) {
                // Nearly touching the stage edges, a small margin kept.
                minOf(maxWidth - 8.dp, maxHeight - ART_TITLE_GAP - headerHeight)
                    .coerceAtLeast(THUMB_SIZE)
            } else {
                minOf(
                    wantArt,
                    maxHeight - ART_TITLE_GAP - headerHeight,
                ).coerceAtLeast(THUMB_SIZE)
            }
            val slack = (roomy - wantArt - ART_TITLE_GAP - headerHeight)
                .coerceAtLeast(0.dp)
            val controlDeckIsMeasured = !spotifyCanvasPresentation || playerDeckSettledOpen
            if (!lyricsOpen && !queueOpen && !queueDragging && collapseAtRest && controlDeckIsMeasured) {
                val target = with(density) {
                    val half = slack
                        .coerceAtMost(CONTROL_GAP_SPREAD_MAX * 2)
                        .toPx()
                        .div(2f)
                        .roundToInt()
                    (half * 2).toDp()
                }
                val granted = with(density) {
                    val steppedPx = (controlSpread.toPx() +
                        (target.toPx() - controlSpread.toPx()) * 0.4f)
                        .roundToInt()
                    steppedPx.toDp()
                }
                if (granted != controlSpread) {
                    SideEffect {
                        controlSpread = granted
                        lastControlSpread = granted
                    }
                }
            }
            val groupTop = (
                maxHeight - fullArt - ART_TITLE_GAP - headerHeight
                ).coerceAtLeast(0.dp) / 2
            val expandedArtTop = groupTop + SLEEVE_DROP
            // Small cover stands collapsed beside the title from the start,
            // giving the stage below it to full lyrics.
            fun coverP(): Float = if (smallCover) 1f else p()
            fun artSize(): Dp = lerp(fullArt, THUMB_SIZE, coverP())
            fun artTop(): Dp = lerp(expandedArtTop, 0.dp, coverP())
            fun artStart(): Dp = lerp((maxWidth - fullArt) / 2, 0.dp, coverP())
            fun regularTitleTop(): Dp = lerp(
                if (spotifyCanvasFullscreen) {
                    (maxHeight - headerHeight).coerceAtLeast(0.dp)
                } else {
                    groupTop + fullArt + ART_TITLE_GAP
                },
                0.dp, p(),
            )
            fun currentTitleTop(): Dp = regularTitleTop()
            val thumbWidth = if (videoMode && !squareVideo) THUMB_SIZE * (16f / 9f) else THUMB_SIZE
            fun titleStart(): Dp = lerp(0.dp, thumbWidth + 12.dp, coverP())

            val bannerBottom = statusBarTop + topStrip + ART_BOX_TOP_PAD +
                expandedArtTop + fullArt + ART_TITLE_GAP / 2
            val bannerSettled = !lyricsOpen || heroHeight == 0.dp
            if (bannerSettled && bannerBottom != heroHeight) {
                SideEffect { heroHeight = bannerBottom }
            }

            val bannerTopPx = with(density) {
                -(statusBarTop.roundToPx() + topStrip.roundToPx() + ART_BOX_TOP_PAD.roundToPx())
            }
            val boxWidthPx = constraints.maxWidth
            val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
            val square = with(density) {
                val side = fullArt.roundToPx()
                val start = ((maxWidth - fullArt) / 2).roundToPx()
                val left = if (rtl) boxWidthPx - start - side else start
                val x = ((playerBounds.width - boxWidthPx) / 2f).roundToInt() + left
                val y = expandedArtTop.roundToPx() - bannerTopPx
                Rect(Offset(x.toFloat(), y.toFloat()), Size(side.toFloat(), side.toFloat()))
            }
            if (square != expandedSquare) SideEffect { expandedSquare = square }
            fun fromStart(start: Float, width: Float): Float =
                if (rtl) boxWidthPx - start - width else start
            fun bannerShare(): Float = if (heroHeight > 0.dp && playerBounds.width > 0) {
                autoMixStaticSleeveShare(fullBleedArt, heroT.value, heroIncomingStill != null)
            } else 0f
            fun bannerShown(): Float = bannerShare() * (1f - p())
            fun cardScale(): Float =
                if (videoMode || vinylSleeve) 1f else artScale + (1f - artScale) * p()
            fun cardRect(): Rect = with(density) {
                val side = with(density) { artSize().roundToPx() }.toFloat()
                val square = Rect(
                    offset = Offset(
                        fromStart(artStart().roundToPx().toFloat(), side),
                        artTop().roundToPx().toFloat(),
                    ),
                    size = Size(side, side),
                )
                if (!videoMode || squareVideo) return@with square
                val fullWidthPx = playerBounds.width.takeIf { it > 0 } ?: boxWidthPx
                val height = fullWidthPx / videoAspectState.value.coerceIn(1f, 2.4f)
                val screenCentrePx = boxWidthPx / 2f
                val video = Rect(
                    offset = Offset(screenCentrePx - fullWidthPx / 2f, square.center.y - height / 2f),
                    size = Size(fullWidthPx.toFloat(), height),
                )
                val thumbW = thumbWidth.roundToPx().toFloat()
                val thumbH = THUMB_SIZE.roundToPx().toFloat()
                val thumb = Rect(Offset(fromStart(0f, thumbW), 0f), Size(thumbW, thumbH))
                lerp(video, thumb, p())
            }
            fun sleeveRect(): Rect {
                val card = cardRect()
                val share = bannerShare()
                if (share == 0f) return card
                val banner = with(density) {
                    Rect(
                        offset = Offset(-(playerBounds.width - boxWidthPx) / 2f, bannerTopPx.toFloat()),
                        size = Size(
                            playerBounds.width.toFloat(),
                            sleeveStillBottomPx().takeIf { it > 0f } ?: heroHeight.roundToPx().toFloat(),
                        ),
                    )
                }
                val thumbSide = with(density) { THUMB_SIZE.roundToPx().toFloat() }
                val thumb = Rect(Offset(fromStart(0f, thumbSide), 0f), Size(thumbSide, thumbSide))
                return lerp(card, lerp(banner, thumb, p()), share)
            }
            val boxLeftPx = ((playerBounds.width - boxWidthPx) / 2f).roundToInt()
            fun miniInBox(): Rect? {
                if (dock == null || !docking()) return null
                val mini = dock.miniArtOnScreen() ?: return null
                val anchor = dockFrame.anchor ?: return null
                val offset = dock.offset() ?: return null
                dockFrame.offset = offset.toInt().toFloat()
                return mini.translate(
                    -(anchor.x + boxLeftPx),
                    -(anchor.y + dockFrame.offset - bannerTopPx),
                )
            }
            fun dockRide(sleeve: Rect, mini: Rect): Float {
                val travel = dock?.sheetTravel ?: return 0f
                if (travel <= 0f) return 0f
                return ((mini.top + dockFrame.offset - sleeve.top) / travel).coerceIn(0f, 1f)
            }
            fun towardsDock(rect: Rect, mini: Rect?): Rect {
                if (mini == null) return rect
                val unridden = dockFrame.offset * (1f - dockFrame.ride)
                return lerp(mini, rect.translate(0f, -unridden), dockT())
            }
            fun sleeveShown(): Float = bannerShown() * dockT()
            fun sleeveCorner(): Dp {
                val corner = if (vinylSleeve) {
                    lerp(fullArt / 2, 8.dp, p())
                } else {
                    val base = when (artworkCornerStyle) {
                        ArtworkCornerStyle.ROUNDED -> 8.dp
                        ArtworkCornerStyle.SQUARE -> 0.dp
                        ArtworkCornerStyle.SOFT -> 24.dp
                    }
                    base * (1f - sleeveShown())
                }
                val t = dockT()
                return if (dock == null || t >= 1f) corner else lerp(dock.miniArtCorner(), corner, t)
            }

            NowPlayingPortraitArtwork(
                state = state,
                artSize = ::artSize, artStart = ::artStart, artTop = ::artTop,
                bannerShare = ::bannerShare, bannerTopPx = bannerTopPx, boxLeftPx = boxLeftPx,
                cardRect = ::cardRect, cardScale = ::cardScale,
                dockRide = ::dockRide, miniInBox = ::miniInBox,
                sleeveCorner = ::sleeveCorner, sleeveRect = ::sleeveRect,
                sleeveShown = ::sleeveShown, towardsDock = ::towardsDock,
            )

            if (vinylSleeve && (vinylRingShine || vinylRippleRings)) {
                VinylRingEffects(
                    shine = vinylRingShine,
                    shineAngle = { vinylShineAngle.value },
                    ripple = vinylRippleRings,
                    ripplePhase = { vinylRipplePhase.value },
                    rippleAlpha = { vinylRippleAlpha },
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                (artStart() - artSize() / 4).roundToPx(),
                                (artTop() - artSize() / 4).roundToPx(),
                            )
                        }
                        .layout { measurable, constraints ->
                            val side = (artSize() * 3 / 2).roundToPx()
                            val placeable = measurable.measure(
                                Constraints.fixed(side, side),
                            )
                            layout(constraints.maxWidth, 0) {
                                placeable.place(0, 0)
                            }
                        }
                        .graphicsLayer {
                            alpha = (1f - p()).coerceIn(0f, 1f) * dockFade()
                        },
                )
            }

            Box(
                modifier = Modifier
                    .offset { IntOffset(artStart().roundToPx(), artTop().roundToPx()) }
                    .layout { measurable, constraints ->
                        val side = with(density) { artSize().roundToPx() }
                        val placeable = measurable.measure(
                            constraints.constrain(Constraints.fixed(side, side)),
                        )
                        layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
                    }
                    .onGloballyPositioned { dismissBandTop = it.boundsInRoot().top }
                    .graphicsLayer {
                        val idle = cardScale()
                        scaleX = idle
                        scaleY = idle
                        translationX = swipeSettle.value * (1f - p())
                    }
                    .then(
                        if (queueOpen || lyricsOpen) {
                            Modifier.clickable {
                                queueOpen = false
                                closeLyrics()
                            }
                        } else {
                            Modifier
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                WhileShown({ !collapsePastHalf && !spotifyCanvasFullscreen }) {
                    if (!videoMode && !queueOpen && !lyricsOpen) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .pointerInput(song.videoId, song.queueEntryId, versionPending, showVideoQuality) {
                                    detectTapGestures(
                                        onTap = {
                                            videoControlsShown = versionPillTapShown(
                                                videoControlsShown, versionPending,
                                                showVideoQuality,
                                            )
                                            videoControlTouches++
                                        },
                                        onLongPress = { onArtworkLongPress() },
                                    )
                                },
                        )
                    }
                    androidx.compose.animation.AnimatedVisibility(
                        visible = !videoMode && !queueOpen && !lyricsOpen &&
                            versionPillVisible(videoMode, videoControlsShown, versionPending),
                        enter = fadeIn(tween(220)),
                        exit = fadeOut(tween(320)),
                        modifier = Modifier.align(Alignment.BottomCenter),
                    ) {
                        PortraitVersionPill(
                            videoMode = false,
                            pending = versionPending,
                            pendingIsVideo = versionPendingIsVideo,
                            onSelectVersion = { toVideo ->
                                videoControlsShown = true
                                videoControlTouches++
                                onSelectVersion(toVideo)
                            },
                            modifier = Modifier
                                .padding(bottom = 8.dp)
                                .graphicsLayer {
                                    alpha = ((1f - p() * 2f) * spotifyChromeAlpha)
                                        .coerceIn(0f, 1f)
                                },
                        )
                    }
                }
            }

            if (videoMode) {
                WhileShown({ !docking() }) {
                    val videoAspect by PlayerPlatform.host.musicVideoAspect
                        .collectAsStateWithLifecycle()
                    val aspect = videoAspect.coerceIn(1f, 2.4f)
                    // The aspect-kept video bleeds to both player edges, past the
                    // gutter and the max-width column the rest of the portrait player
                    val fullBleedWidthPx = playerBounds.width.takeIf { it > 0 } ?: boxWidthPx
                    val screenCentrePx = boxLeftPx + boxWidthPx / 2f
                    val videoLeftPx = (screenCentrePx - fullBleedWidthPx / 2f).roundToInt()
                    val videoShape = RoundedCornerShape(10.dp)
                    fun videoWidthPx(): Int = if (squareVideo) {
                        with(density) { artSize().roundToPx() }
                    } else {
                        lerp(
                            fullBleedWidthPx.toFloat(),
                            with(density) { thumbWidth.toPx() },
                            p(),
                        ).roundToInt()
                    }
                    fun videoHeightPx(): Int = if (squareVideo) {
                        with(density) { artSize().roundToPx() }
                    } else {
                        lerp(
                            fullBleedWidthPx / aspect,
                            with(density) { THUMB_SIZE.toPx() },
                            p(),
                        ).roundToInt()
                    }
                    Box(
                        modifier = Modifier
                            .offset {
                                if (squareVideo) {
                                    val side = with(density) { artSize().roundToPx() }
                                    return@offset IntOffset(
                                        fromStart(artStart().roundToPx().toFloat(), side.toFloat()).roundToInt(),
                                        artTop().roundToPx(),
                                    )
                                }
                                val width = videoWidthPx()
                                val height = videoHeightPx()
                                val centre = (artTop() + artSize() / 2).roundToPx()
                                val left = lerp(
                                    videoLeftPx.toFloat(),
                                    fromStart(0f, width.toFloat()),
                                    p(),
                                ).roundToInt()
                                IntOffset(left, centre - height / 2)
                            }
                            .requiredWidth(
                                with(density) { videoWidthPx().toDp() },
                            )
                            .requiredHeight(
                                with(density) { videoHeightPx().toDp() },
                            )
                            .layout { measurable, _ ->
                                val width = videoWidthPx()
                                val height = videoHeightPx()
                                val placeable = measurable.measure(Constraints.fixed(width, height))
                                layout(width, height) { placeable.placeRelative(0, 0) }
                            }
                            .graphicsLayer {
                                translationX = swipeSettle.value * (1f - p())
                            },
                    ) {
                        // Only the picture itself is clipped, to the same rounded
                        // corners on all four sides; the controls and seek cue drawn
                        if (!videoRendered) {
                            VideoLoadingBackdrop(
                                Modifier
                                    .fillMaxSize()
                                    .clip(videoShape),
                            )
                        }
                        MusicVideoSurface(
                            videoId = song.videoId,
                            fit = !squareVideo,
                            onRenderedChanged = { videoRendered = it },
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(videoShape),
                        )
                        Box(
                            Modifier
                                .fillMaxSize()
                                .pointerInput(
                                    song.videoId, song.queueEntryId, durationMs,
                                    versionPending, queueOpen, lyricsOpen, showVideoQuality,
                                ) {
                                    detectTapGestures(
                                        onTap = {
                                            videoControlsShown = versionPillTapShown(
                                                videoControlsShown, versionPending,
                                                queueOpen || lyricsOpen || showVideoQuality,
                                            )
                                            videoControlTouches++
                                        },
                                        // Physical sides, whatever the layout
                                        // direction: left back, right forward, the
                                        onDoubleTap = { offset ->
                                            if (!queueOpen && !lyricsOpen && !showVideoQuality) {
                                                when {
                                                    offset.x < size.width / 3f -> seekVideoBy(-1)
                                                    offset.x > size.width * 2f / 3f -> seekVideoBy(1)
                                                    else -> Unit
                                                }
                                            }
                                        },
                                        onLongPress = { onArtworkLongPress() },
                                    )
                                },
                        )
                        androidx.compose.animation.AnimatedVisibility(
                            visible = seekCueVisible,
                            enter = fadeIn(tween(120)) + scaleIn(tween(120), initialScale = 0.85f),
                            exit = fadeOut(tween(180)) + scaleOut(tween(180), targetScale = 0.9f),
                            modifier = Modifier
                                // The cue sits on the physical side that
                                // was tapped; start/end flip under RTL.
                                .align(
                                    if ((seekCueDirection < 0) != rtl) {
                                        Alignment.CenterStart
                                    } else {
                                        Alignment.CenterEnd
                                    },
                                )
                                .padding(horizontal = 28.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(percent = 50))
                                    .background(Color.Black.copy(alpha = 0.45f))
                                    .semantics { liveRegion = LiveRegionMode.Polite }
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    text = (if (seekCueDirection < 0) "−" else "+") +
                                        stringResource(Res.string.mix_view_seconds, seekCueSeconds),
                                    color = Color.White,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                )
                            }
                        }
                        androidx.compose.animation.AnimatedVisibility(
                            visible = !collapsePastHalf &&
                                versionPillVisible(videoMode, videoControlsShown, versionPending),
                            enter = fadeIn(tween(220)),
                            exit = fadeOut(tween(320)),
                            modifier = Modifier.align(Alignment.TopEnd),
                        ) {
                            VideoCornerControls(
                                fullscreen = false,
                                onToggleFullscreen = {
                                    videoControlTouches++
                                    enterFullscreen()
                                },
                                onOpenQuality = {
                                    videoControlTouches++
                                    showVideoQuality = true
                                },
                                modifier = Modifier.padding(8.dp),
                            )
                        }
                        androidx.compose.animation.AnimatedVisibility(
                            visible = !collapsePastHalf &&
                                versionPillVisible(videoMode, videoControlsShown, versionPending),
                            enter = fadeIn(tween(220)),
                            exit = fadeOut(tween(320)),
                            modifier = Modifier.align(Alignment.BottomCenter),
                        ) {
                            PortraitVersionPill(
                                videoMode = true,
                                pending = versionPending,
                                pendingIsVideo = versionPendingIsVideo,
                                onSelectVersion = { toVideo ->
                                    videoControlsShown = true
                                    videoControlTouches++
                                    onSelectVersion(toVideo)
                                },
                                modifier = Modifier.padding(bottom = 8.dp),
                            )
                        }
                    }
                }
            }

            NowPlayingPortraitTitleAndPanels(
                state = state,
                queueHostHeight = queueHostHeight,
                currentTitleTop = { currentTitleTop() },
                titleStart = { titleStart() },
            )
        }
        NowPlayingPortraitDeck(
            state = state,
            controlSpread = controlSpread,
            versionSwitching = versionSwitching,
        )
        }
        }
    }
}
