package com.lilybloom.music.ui.player

import androidx.compose.ui.unit.Constraints
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.canvas.CanvasSource
import com.lilybloom.music.data.settings.PlayerTheme
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import com.lilybloom.music.ui.components.optimizedHazeEffect
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import kotlin.math.pow
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.BoxScope


/** The mesh/blur backdrop and the full-window hero canvas behind the portrait player. */
@Composable
@OptIn(ExperimentalHazeApi::class, ExperimentalHazeMaterialsApi::class)
internal fun BoxScope.NowPlayingPortraitBackdrop(state: NowPlayingPortraitState): Boolean {
    with(state) {
        var canvasAspect by canvasAspectState
        var canvasSurfaceRendered by canvasRenderedState
        var canvasFrame by canvasFrameState
        var queueOpen by queueOpenState
        var queueDragging by queueDraggingState
        var heroHeight by heroHeightState
        var playerBounds by playerBoundsState
        var expandedSquare by expandedSquareState
        val legacyMeshBackdrop = !tabletArtworkBackdrop && !spotifyCanvasPresentation &&
            playerTheme == PlayerTheme.LEGACY
        val artworkMeshBackdrop = !tabletArtworkBackdrop && playerTheme == PlayerTheme.DEFAULT
        val fullArtworkBackdropAlpha by animateFloatAsState(
            targetValue = if (
                !legacyMeshBackdrop &&
                (tabletArtworkBackdrop || blurAvailable) &&
                (!spotifyCanvasPresentation || lyricsOpen || queueOpen) &&
                (!artworkMeshBackdrop || lyricsOpen || queueOpen)
            ) 1f else 0f,
            animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
            label = "fullArtworkBackdropCrossfade",
        )
        Box(
            Modifier
                .fillMaxSize()
                .recordBackdrop(backdropLayer)
                .hazeSource(playerHaze, zIndex = -1f),
        ) {
            if (legacyMeshBackdrop) {
                LegacyMeshBackdrop(
                    ambient = ambient,
                    entry = coverEntry,
                    imageUrl = remoteArt,
                    canvasFrame = { canvasFrame.takeIf { canvasOwnsAmbient } },
                    canvasKey = ambientCanvasKey,
                    trackKey = song.videoId,
                    modifier = Modifier
                        .then(if (!frostOff) Modifier.hazeSource(queueHaze, zIndex = -1f) else Modifier)
                        .graphicsLayer { alpha = 1f - fullArtworkBackdropAlpha },
                )
            }
            if (artworkMeshBackdrop) {
                PlayerMeshBackdrop(
                    ambient = ambient,
                    entry = coverEntry,
                    trackKey = song.videoId,
                    imageUrl = remoteArt,
                    canvasFrame = { canvasFrame.takeIf { canvasOwnsAmbient } },
                    canvasKey = ambientCanvasKey,
                    modifier = if (!frostOff) Modifier.hazeSource(queueHaze, zIndex = -1f) else Modifier,
                    seamTarget = {
                        val stillBottom = stillBottomPx()
                        when {
                            clipPortrait -> clipBottom
                            stillBottom > 0f -> with(density) { stillBottom.toDp() }
                            heroMode -> heroHeight
                            else -> 0.dp
                        }
                    },
                    alpha = {
                        if (spotifyCanvasPresentation || fullArtworkBackdropAlpha >= 1f) 0f else 1f
                    },
                )
            }
            fullArtworkBlurContent(
                Modifier
                    .then(if (!frostOff) Modifier.hazeSource(queueHaze, zIndex = -1f) else Modifier)
                    .graphicsLayer { alpha = fullArtworkBackdropAlpha },
            )
        }

        if ((heroMode && heroHeight > 0.dp) || incomingFullWindow || clipFullscreen) {
            val standbyClip = pair?.incomingClip?.takeIf { !(lyricsOpen || queueOpen) || !collapseDone }
            val matchedLiveHero = pair?.liveOutgoing == true && pair.liveIncoming &&
                sharesHeroRevealFootprint(clipFullscreen, incomingFullWindow, canvasAspect, pair.incomingAspect)
            if (staticHeroUnderlay != null && pair != null) {
                val frame = if (heroMode) Modifier.fillMaxWidth().height(heroHeight) else Modifier.layout { measurable, constraints ->
                    val rect = expandedSquare
                    val placeable = measurable.measure(Constraints.fixed(rect.width.roundToInt(), rect.height.roundToInt()))
                    layout(constraints.maxWidth, 0) { placeable.place(rect.left.roundToInt(), rect.top.roundToInt()) }
                }
                DecodedCover(
                    staticHeroUnderlay,
                    frame
                        .graphicsLayer {
                            alpha = outgoingArtworkTailAlpha(pair.standbyOpacity())
                            if (heroMode) {
                                compositingStrategy = CompositingStrategy.Offscreen
                            } else {
                                scaleX = artScale
                                scaleY = artScale
                                translationX = swipeSettle.value
                                shadowElevation = 10.dp.toPx()
                                shape = TileShape
                                clip = true
                            }
                        }
                        .then(if (heroMode) Modifier.artworkBottomFade({ 1f }, { HERO_FADE_FRACTION }) else Modifier)
                        .hazeSource(playerHaze),
                )
            }
            CanvasPresentationHost(heroClipMounted, standbyClip) { clip, standby ->
                val stillStart = remember(clip.url) { if (standby) null else stillAtMount() }
                var slotAspect by remember { mutableFloatStateOf(0f) }
                val fullscreen = fullCanvasWindow && clip.source == CanvasSource.SPOTIFY
                val portrait = !fullscreen && slotAspect > 0f && slotAspect < 1f
                val bottom = if (portrait) canvasBottom(slotAspect) else 0.dp

                CanvasArtworkPlayer(
                    canvas = clip,
                    isPlaying = isPlaying,
                    pausedForTransition = lyricsOpen || queueOpen || queueDragging ||
                        collapseStarted || dockMoving || (overlayOpen.value && !fullscreen) ||
                        (standby && pair?.started != true) || (!standby && freezeOutgoingCanvas),
                    contentMode = if (fullscreen) {
                        CanvasContentMode.CROP
                    } else {
                        CanvasContentMode.FIT_PORTRAIT
                    },
                    alignPortraitTop = portrait,
                    onAspectRatioChanged = {
                        slotAspect = it
                        if (standby) pair?.incomingAspect = it else canvasAspect = it
                    },
                    portraitRevealBounds = playerBounds,
                    presentationAlpha = {
                        if (gesturePair != null || stillTakesOver()) 0f
                        else if (standby) clipTransitionAlpha()
                        else if (staticCanvasMix) {
                            if (clip.url == retiringCanvas?.url) retiringCanvasAlpha() * clipTransitionAlpha() else 0f
                        }
                        else if (matchedLiveHero && !pair.sharesClip && !fullscreen) {
                            outgoingArtworkTailAlpha(pair.reveal()) * clipTransitionAlpha()
                        }
                        else if (pair?.liveOutgoing == true && !pair.liveIncoming && autoMixFrames?.incoming != null && !stillMoving) {
                            outgoingArtworkTailAlpha(pair.reveal()) * clipTransitionAlpha()
                        }
                        else if (pair != null && !pair.sharesClip && (portrait || fullscreen) &&
                            pair.incomingClip?.source != CanvasSource.SPOTIFY &&
                            (pair.liveIncoming || autoMixFrames?.incoming != null)
                        ) (1f - pair.reveal()) * clipTransitionAlpha()
                        else clipTransitionAlpha()
                    },
                    resumeDelayMs = if (!standby && fullscreen) SPOTIFY_CANVAS_RESUME_DELAY_MS else 0L,
                    startPositionMs = stillStart?.positionMs ?: 0L,
                    revealInstantly = standby || stillStart != null,
                    captureStill = if (standby) captureStandby(clip) else
                        !staticCanvasMix && stillMoving && (!fullscreen || (gesturePair != null && gesturePair.gestureOutgoing == null)),
                    onStillCaptured = { image, position ->
                        if (standby || fullscreen) retainGestureStill(clip, standby, image, position)
                        else onStillCaptured(image, position)
                    },
                    onResumed = {
                        if (standby) pair?.gestureIncoming = null
                        else if (fullscreen) pair?.gestureOutgoing = null
                        else onClipResumed()
                    },
                    onRenderedChanged = {
                        if (standby) pair?.reportIncoming(it) else {
                            canvasSurfaceRendered = it
                            pair?.reportOutgoing(it)
                        }
                    },
                    nowPlaying = true,
                    organicReveal = if (standby) {
                        pair?.standbyReveal(staticHeroUnderlay != null || (matchedLiveHero && !stillMoving))
                    } else if (fullBleedArt && heroIncomingStill != null && !stillMoving && gesturePair == null) {
                        pair?.outgoingStillBannerReveal(
                            autoMixFrames,
                            IntSize(playerBounds.width, with(density) { heroHeight.roundToPx() }),
                            HERO_FADE_FRACTION,
                            clipTransitionAlpha,
                        )
                    } else null,
                    frameCapturePx = if (!standby && canvasOwnsAmbient && tintsOffClip && !fullscreen && !tabletArtworkBackdrop) {
                        CANVAS_FRAME_CAPTURE_PX
                    } else {
                        0
                    },
                    onFrameCaptured = {
                        if (!standby && canvasOwnsAmbient && !fullscreen && !tabletArtworkBackdrop &&
                            !lyricsOpen && !queueOpen && !queueDragging
                        ) canvasFrame = it
                    },
                    refreshFrameEveryMs = if (
                        standby || !canvasOwnsAmbient || fullscreen || tabletArtworkBackdrop || lyricsOpen || queueOpen ||
                        queueDragging || dockMoving
                    ) {
                        null
                    } else {
                        meshRefreshMs
                    },
                    onCoverChanged = { if (!standby) canvasCover.floatValue = it },
                    bottomFade = when {
                        fullscreen -> 0f
                        portrait -> clipFadeFraction(bottom)
                        else -> HERO_FADE_FRACTION
                    },
                    bottomFadeEndPx = if (portrait) with(density) { bottom.toPx() }
                        else null,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .then(
                            if (fullscreen || portrait) Modifier.fillMaxSize()
                            else Modifier.fillMaxWidth().height(heroHeight),
                        )
                        .hazeSource(playerHaze),
                )
            }
        }
        return artworkMeshBackdrop
    }
}

/** The status-bar scrim gradient, portrait-clip scrim and Spotify Canvas dim. */
@Composable
@OptIn(ExperimentalHazeApi::class, ExperimentalHazeMaterialsApi::class)
internal fun BoxScope.NowPlayingPortraitScrim(
    state: NowPlayingPortraitState,
    artworkMeshBackdrop: Boolean,
): Brush {
    with(state) {
        var showVideoQuality by showVideoQualityState
        var showLyricsProviders by showLyricsProvidersState
        var canvasAspect by canvasAspectState
        var spotifyCanvasControlsOpen by spotifyCanvasControlsOpenState
        var queueOpen by queueOpenState
        val playerSubviewOpen = lyricsOpen || queueOpen || lyricsOffsetOpen ||
            showAudioPipeline || showCast || showAudioOutput || showVideoQuality || showLyricsProviders ||
            lyricsShare != null
        val topGradientAlpha = if (playerSubviewOpen) {
            maxOf(artworkStatusScrimAlpha, SUBVIEW_STATUS_SCRIM_MIN_ALPHA)
        } else {
            artworkStatusScrimAlpha
        }

        val steps = 8
        val gradientColors = remember(topGradientAlpha) {
            List(steps) { index ->
                val progress = index / (steps - 1).toFloat()
                val factor = (1f - progress).toDouble().pow(1.5).toFloat()
                Color.Black.copy(alpha = topGradientAlpha * factor)
            }
        }
        val topScrimBrush = remember(gradientColors) {
            Brush.verticalGradient(gradientColors)
        }

        if (artworkMeshBackdrop && clipPortrait && canvasAspect < PORTRAIT_SCRIM_MAX_ASPECT) {
            Box(
                Modifier.matchParentSize()
                    .graphicsLayer {
                        alpha = canvasCover.floatValue * (1f - 2f * p()).coerceIn(0f, 1f) * dockFade()
                    }
                    .background(PortraitClipScrim),
            )
        }

        AnimatedVisibility(
            visible = spotifyCanvasPresentation && spotifyCanvasControlsOpen,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.56f),
            enter = fadeIn(tween(SPOTIFY_CANVAS_CONTROLS_ANIMATION_MS)) + playerDeckSlideIn(),
            exit = fadeOut(tween(SPOTIFY_CANVAS_CONTROLS_ANIMATION_MS)) + playerDeckSlideOut(),
        ) {
            val reduceDynamicBlur by PlayerSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (reduceDynamicBlur || !renderEffectBlurSupported || overlayOpen.value) {
                            Modifier.background(
                                Brush.verticalGradient(
                                    0.00f to Color.Transparent,
                                    SPOTIFY_DECK_TOP_FADE_FRACTION to Color.Black.copy(alpha = 0.40f),
                                    1.00f to Color.Black.copy(alpha = 0.40f),
                                ),
                            )
                        } else {
                            Modifier.optimizedHazeEffect(
                                state = playerHaze,
                                style = HazeStyle(
                                    backgroundColor = Color.Transparent,
                                    tints = emptyList(),
                                    blurRadius = 48.dp,
                                    noiseFactor = 0f,
                                    fallbackTint = HazeTint(Color.Transparent),
                                ),
                            ) {
                                inputScale = HazeInputScale.Fixed(0.18f)
                                canDrawArea = { true }
                                mask = Brush.verticalGradient(
                                    0.00f to Color.Transparent,
                                    SPOTIFY_DECK_TOP_FADE_FRACTION to Color.Black,
                                    1.00f to Color.Black,
                                )
                            }
                        },
                    ),
            )
        }

        val spotifyCanvasDim = animateFloatAsState(
            targetValue = if (spotifyCanvasPresentation && spotifyCanvasControlsOpen) 0.5f else 0f,
            animationSpec = tween(SPOTIFY_CANVAS_CONTROLS_ANIMATION_MS),
            label = "spotifyCanvasDim",
        )
        val spotifyCanvasDimShowing by remember { derivedStateOf { spotifyCanvasDim.value > 0f } }
        if (spotifyCanvasPresentation || spotifyCanvasDimShowing) {
            Box(
                Modifier.matchParentSize()
                    .graphicsLayer { alpha = spotifyCanvasDim.value }
                    .background(Color.Black),
            )
        }
        return topScrimBrush
    }
}
