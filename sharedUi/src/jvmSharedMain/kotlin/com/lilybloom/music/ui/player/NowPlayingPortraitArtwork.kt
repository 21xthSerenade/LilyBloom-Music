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

/** The portrait artwork stage: vinyl glow and the sleeve box. */
@Composable
@OptIn(ExperimentalHazeApi::class, ExperimentalHazeMaterialsApi::class)
internal fun NowPlayingPortraitArtwork(
    state: NowPlayingPortraitState,
    artSize: () -> Dp,
    artStart: () -> Dp,
    artTop: () -> Dp,
    bannerShare: () -> Float,
    bannerTopPx: Int,
    boxLeftPx: Int,
    cardRect: () -> Rect,
    cardScale: () -> Float,
    dockRide: (Rect, Rect) -> Float,
    miniInBox: () -> Rect?,
    sleeveCorner: () -> Dp,
    sleeveRect: () -> Rect,
    sleeveShown: () -> Float,
    towardsDock: (Rect, Rect?) -> Rect,
) {
    with(state) {
        var canvasSurfaceRendered by canvasRenderedState
        var canvasFrame by canvasFrameState
        var queueOpen by queueOpenState
        var queueDragging by queueDraggingState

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
    }
}

