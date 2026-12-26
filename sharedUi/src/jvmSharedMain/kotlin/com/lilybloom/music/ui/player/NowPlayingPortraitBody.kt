package com.lilybloom.music.ui.player

import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.constrain
import androidx.compose.ui.unit.Constraints
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.ui.icons.LilyBloomIcons
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.canvas.CanvasSource
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.ColumnScope


/** The portrait player's artwork stage, with the title/panels and deck below it. */
@Composable
@OptIn(ExperimentalHazeApi::class, ExperimentalHazeMaterialsApi::class)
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
            val fullArt = minOf(
                wantArt,
                maxHeight - ART_TITLE_GAP - headerHeight,
            ).coerceAtLeast(THUMB_SIZE)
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
            fun artSize(): Dp = lerp(fullArt, THUMB_SIZE, p())
            fun artTop(): Dp = lerp(expandedArtTop, 0.dp, p())
            fun artStart(): Dp = lerp((maxWidth - fullArt) / 2, 0.dp, p())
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
            fun titleStart(): Dp = lerp(0.dp, thumbWidth + 12.dp, p())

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
                val side = artSize().roundToPx().toFloat()
                val square = Rect(
                    offset = Offset(
                        fromStart(artStart().roundToPx().toFloat(), side),
                        artTop().roundToPx().toFloat(),
                    ),
                    size = Size(side, side),
                )
                if (!videoMode || squareVideo) return@with square
                val height = boxWidthPx / videoAspectState.value.coerceIn(1f, 2.4f)
                val video = Rect(
                    offset = Offset(0f, square.center.y - height / 2f),
                    size = Size(boxWidthPx.toFloat(), height),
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
                    8.dp * (1f - sleeveShown())
                }
                val t = dockT()
                return if (dock == null || t >= 1f) corner else lerp(dock.miniArtCorner(), corner, t)
            }

            if (vinylSleeve && vinylArtworkGlow && coverLoaded()) {
                VinylGlow(
                    artworkUrl = remoteArt,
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
                    .layout { measurable, constraints ->
                        val mini = miniInBox()
                        val open = sleeveRect()
                        if (mini != null) dockFrame.ride = dockRide(open, mini)
                        val rect = towardsDock(open, mini)
                        dockFrame.miniInBox = mini
                        dockFrame.sleeve = rect
                        val placeable = measurable.measure(
                            Constraints.fixed(rect.width.roundToInt(), rect.height.roundToInt()),
                        )
                        layout(constraints.maxWidth, 0) {
                            val x = rect.left.roundToInt()
                            val y = rect.top.roundToInt()
                            dockFrame.portalLeft = (boxLeftPx + x).toFloat()
                            dockFrame.portalScale = 1f
                            dockFrame.portalTop = (y - bannerTopPx).toFloat()
                            placeable.place(x, y)
                        }
                    }
                    .drawWithContent {
                        if (docking()) {
                            sleeveLayer.record { this@drawWithContent.drawContent() }
                        } else {
                            drawContent()
                        }
                    }
                    .graphicsLayer {
                        val share = bannerShare()
                        val idle = cardScale()
                        val t = dockT()
                        val open = idle + (1f - idle) * share
                        val scale = if (t >= 1f) open else 1f + (open - 1f) * t
                        val pulse = if (vinylSleeve) {
                            1f + (vinylPulse.value - 1f) * (1f - p()) * t
                        } else {
                            1f
                        }
                        scaleX = scale * pulse
                        scaleY = scale * pulse
                        translationX = swipeSettle.value * (1f - p()) * (1f - share) * t
                        rotationZ = if (vinylSleeve) {
                            val angle = vinylRotation.value * (1f - p())
                            dock?.vinylAngle = angle
                            angle
                        } else {
                            0f
                        }
                    }
                    .hazeSource(playerHaze)
                    .graphicsLayer {
                        alpha = (
                            if (gesturePair != null || stillTakesOver()) 1f
                            else if (canvasRetiring) canvasRetire.value
                            else if (staticHeroUnderlay != null) 0f
                            else if (heroMode && pair?.liveOutgoing == true) 1f
                            else if ((heroMode || incomingFullWindow) && pair?.liveIncoming == true) 1f - pair.standbyOpacity()
                            else if (staticCanvasMix) 1f
                            else if (heroClip != null) 1f - canvasCover.floatValue
                            else 1f
                            ) *
                            (if (!videoMode || docking()) 1f else (p() * 2f - 1f).coerceIn(0f, 1f))
                    }
                    .graphicsLayer {
                        val shown = sleeveShown()
                        shadowElevation = if (coverLoaded()) {
                            10.dp.toPx() * (1f - 2f * shown).coerceAtLeast(0f) * dockT()
                        } else {
                            0f
                        }
                        shape = dockFrame.cornerShape(sleeveCorner())
                        clip = coverLoaded()
                    }
                    .graphicsLayer {
                        shape = dockFrame.cornerShape(sleeveCorner())
                        clip = true
                        compositingStrategy = if (sleeveShown() > 0f) {
                            CompositingStrategy.Offscreen
                        } else {
                            CompositingStrategy.Auto
                        }
                    }
                    .artworkBottomFade({ sleeveShown() }, { stillFadeFraction() })
                    .then(artworkLongPressGesture),
            ) {
                Box(
                    modifier = Modifier
                        .layout { measurable, constraints ->
                            val card = towardsDock(cardRect(), dockFrame.miniInBox)
                            val sleeve = dockFrame.sleeve
                            val placeable = measurable.measure(
                                Constraints.fixed(card.width.roundToInt(), card.height.roundToInt()),
                            )
                            layout(constraints.maxWidth, 0) {
                                placeable.place(
                                    (card.left - sleeve.left).roundToInt(),
                                    (card.top - sleeve.top).roundToInt(),
                                )
                            }
                        }
                        .graphicsLayer {
                            val share = bannerShare()
                            val idle = cardScale()
                            val t = dockT()
                            val scale = if (t >= 1f) {
                                idle / (idle + (1f - idle) * share)
                            } else {
                                (1f + (idle - 1f) * t) / (1f + (idle + (1f - idle) * share - 1f) * t)
                            }
                            scaleX = scale
                            scaleY = scale
                            translationX = swipeSettle.value * (1f - p()) * share * t
                            shape = TileShape
                            clip = share > 0f
                        }
                        .drawWithContent {
                            if (!heroMode || pair?.liveOutgoing != true || stillTakesOver() || gesturePair != null) {
                                drawRect(Color.Black.copy(alpha = 0.18f))
                                drawContent()
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (!coverLoaded() && (!canvasRendered || gesturePair != null)) {
                        Icon(
                            imageVector = LilyBloomIcons.MusicNote,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.35f),
                            modifier = Modifier
                                .size(40.dp)
                                .graphicsLayer {
                                    val scale = 1f - 0.5f * p()
                                    scaleX = scale
                                    scaleY = scale
                                },
                        )
                    }
                }
                if (gesturePair != null) {
                    AutoMixGestureCover(art, autoMixFrames, gesturePair) {
                        gesturePair.gestureOutgoing?.image ?: still()?.takeIf { CanvasStills.fresh }?.image
                    }
                } else if (heroIncomingStill != null && pair != null) {
                    AutoMixIncomingStill(
                        heroIncomingStill, pair::reveal, pair.generation, polish = !stillMoving,
                    )
                } else key(song.videoId, song.queueEntryId, vinylSleeve, videoMode) {
                    AutoMixPlayerCover(
                    art = art,
                    frames = autoMixFrames.baseUnderCanvas(pair),
                    modifier = Modifier
                        .fillMaxSize()
                        .drawWithContent {
                            if (heroMode && pair?.liveOutgoing == true && !stillTakesOver()) return@drawWithContent
                            if (staticCanvasMix) {
                                drawContent()
                                return@drawWithContent
                            }
                            val frame = still()
                            if (frame == null) {
                                if (coverLoaded() || !canvasRendered) drawContent()
                            } else if (
                                stillTakesOver() || !canvasRendered ||
                                (heroMode && canvasCover.floatValue < 1f)
                            ) {
                                if (canvas?.source == CanvasSource.APPLE && stillTakesOver() && coverLoaded()) {
                                    drawContent()
                                    drawCropped(frame.image, alpha = clipTransitionAlpha())
                                } else {
                                    drawCropped(frame.image)
                                }
                            }
                        },
                    )
                }

                if (!heroMode) {
                    WhileShown({ !collapsePastHalf || (gestureArtwork && !collapseDone && pair?.incomingClip != null) }) {
                        CanvasPresentationHost(canvas.takeUnless { collapsePastHalf }, pair?.incomingClip.takeUnless { incomingFullWindow }) { clip, standby ->
                            val stillStart = remember(clip.url) { if (standby) null else stillAtMount() }
                            CanvasArtworkPlayer(
                                canvas = clip,
                                isPlaying = isPlaying,
                                pausedForTransition = lyricsOpen || queueOpen || queueDragging ||
                                    collapseStarted || dockMoving || overlayOpen.value ||
                                    (standby && pair?.started != true) || (!standby && freezeOutgoingCanvas),
                                presentationAlpha = {
                                    if (gesturePair != null || stillTakesOver()) 0f
                                    else if (standby) 1f
                                    else if (staticCanvasMix) {
                                        if (clip.url == retiringCanvas?.url) retiringCanvasAlpha() else 0f
                                    }
                                    else if (incomingFullWindow) 1f - (pair?.standbyOpacity() ?: 0f)
                                    else if (clip.source == CanvasSource.APPLE && coverLoaded()) clipTransitionAlpha()
                                    else 1f
                                },
                                startPositionMs = stillStart?.positionMs ?: 0L,
                                revealInstantly = standby || stillStart != null,
                                captureStill = if (standby) captureStandby(clip) else !staticCanvasMix && stillMoving,
                                onStillCaptured = { image, position ->
                                    if (standby) retainGestureStill(clip, true, image, position)
                                    else onStillCaptured(image, position)
                                },
                                onResumed = { if (standby) pair?.gestureIncoming = null else onClipResumed() },
                                onRenderedChanged = {
                                    if (standby) pair?.reportIncoming(it) else {
                                        canvasSurfaceRendered = it
                                        pair?.reportOutgoing(it)
                                    }
                                },
                                nowPlaying = true,
                                organicReveal = if (standby) pair?.standbyReveal(!stillMoving) else null,
                                frameCapturePx = if (!standby && canvasOwnsAmbient && tintsOffClip && !tabletArtworkBackdrop) {
                                    CANVAS_FRAME_CAPTURE_PX
                                } else 0,
                                onFrameCaptured = {
                                    if (!standby && canvasOwnsAmbient && !tabletArtworkBackdrop && !lyricsOpen && !queueOpen) {
                                        canvasFrame = it
                                    }
                                },
                                refreshFrameEveryMs = if (
                                    standby || !canvasOwnsAmbient || tabletArtworkBackdrop || lyricsOpen || queueOpen || dockMoving
                                ) null else meshRefreshMs,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        val incoming = autoMixFrames?.incoming
                        if (gesturePair == null && incoming != null && pair?.liveOutgoing == true && !pair.liveIncoming) {
                            AutoMixIncomingStill(incoming, pair::reveal, pair.generation)
                        }
                    }
                }
                if (vinylSleeve) {
                    Canvas(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = (1f - p()).coerceIn(0f, 1f) },
                    ) {
                        val diameter = size.minDimension
                        val radius = diameter / 2f
                        drawCircle(
                            brush = Brush.sweepGradient(
                                listOf(
                                    Color.Black,
                                    Color(0xFF3A3A3A),
                                    Color.Black,
                                    Color(0xFF222222),
                                    Color.Black,
                                ),
                            ),
                            radius = radius * 0.85f,
                            style = Stroke(width = diameter * 0.15f),
                        )
                        drawCircle(color = Color.Black, radius = radius * 0.10f)
                    }
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = (1f - p()).coerceIn(0f, 1f) }
                            .border(0.5.dp, Color.White.copy(alpha = 0.18f), CircleShape),
                    )
                }
            }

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
                        val side = artSize().roundToPx()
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
                    SleeveNerdStats(
                        song = song,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                            .graphicsLayer {
                                alpha = (1f - p() * 2f) * spotifyChromeAlpha
                                translationY = BEST_PART_DROP.toPx() * (1f - p()) +
                                    BANNER_FOOT_DROP.toPx() * if (spotifyCanvasPresentation) {
                                        1f - p()
                                    } else {
                                        bannerShown()
                                    }
                            },
                        bestPart = { BestPartPill(song, position, playerHaze, onSeek, overlayOpen = { overlayOpen.value }) },
                    )
                }
            }

            if (videoMode) {
                WhileShown({ !collapsePastHalf && !docking() }) {
                    val videoAspect by PlayerPlatform.host.musicVideoAspect
                        .collectAsStateWithLifecycle()
                    val aspect = videoAspect.coerceIn(1f, 2.4f)
                    Box(
                        modifier = Modifier
                            .offset {
                                if (squareVideo) {
                                    val side = artSize().roundToPx()
                                    return@offset IntOffset(
                                        fromStart(artStart().roundToPx().toFloat(), side.toFloat()).roundToInt(),
                                        artTop().roundToPx(),
                                    )
                                }
                                val height = (boxWidthPx / aspect).roundToInt()
                                val centre = (artTop() + artSize() / 2).roundToPx()
                                IntOffset(0, centre - height / 2)
                            }
                            .layout { measurable, _ ->
                                val width = if (squareVideo) artSize().roundToPx() else boxWidthPx
                                val height = if (squareVideo) width else (boxWidthPx / aspect).roundToInt()
                                val placeable = measurable.measure(Constraints.fixed(width, height))
                                layout(width, height) { placeable.placeRelative(0, 0) }
                            }
                            .graphicsLayer {
                                alpha = (1f - p() * 2f).coerceIn(0f, 1f)
                                translationX = swipeSettle.value * (1f - p())
                            },
                    ) {
                        if (!videoRendered) {
                            VideoLoadingBackdrop(
                                Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(10.dp)),
                            )
                        }
                        MusicVideoSurface(
                            videoId = song.videoId,
                            fit = !squareVideo,
                            onRenderedChanged = { videoRendered = it },
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(10.dp)),
                        )
                        VideoCornerControls(
                            fullscreen = false,
                            onToggleFullscreen = enterFullscreen,
                            onOpenQuality = { showVideoQuality = true },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp),
                        )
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
