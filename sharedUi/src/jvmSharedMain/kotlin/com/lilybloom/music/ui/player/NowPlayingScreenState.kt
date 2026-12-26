package com.lilybloom.music.ui.player

import androidx.compose.ui.unit.offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.draw.alpha
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.lilybloom.music.ui.theme.stableStatusBarInsets
import com.lilybloom.music.ui.haptics.Haptic
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.canvas.CanvasArtwork
import com.lilybloom.music.data.canvas.CanvasSource
import com.lilybloom.music.data.settings.PlayerTheme
import com.lilybloom.music.data.model.PlaybackSourceType
import com.lilybloom.music.data.model.QueueEntryIdentity
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.model.audioArtworkAt
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.MutableIntState
import androidx.compose.ui.unit.Density
import com.lilybloom.music.ui.haptics.Haptics


/** The sleeve-collapse animation and the panel fade that follows it. */
internal class NowPlayingCollapse(
    val p: () -> Float,
    val collapseStarted: Boolean,
    val collapseAtRest: Boolean,
    val collapsePastSettling: Boolean,
    val collapsePastHalf: Boolean,
    val collapseAlmostDone: Boolean,
    val collapseDone: Boolean,
    val queueShowing: Boolean,
    val panelFade: Animatable<Float, AnimationVector1D>,
)

/** See [NowPlayingScreen]. */
@Composable
internal fun rememberNowPlayingCollapse(
    lyricsOpen: Boolean,
    queueOpen: Boolean,
    queueDragging: Boolean,
    queueSlide: MutableFloatState,
    lyricsControlsOpenState: MutableState<Boolean>,
    lyricsControlsTouches: Int,
    scrub: PlayerScrub,
): NowPlayingCollapse {
    var lyricsControlsOpen by lyricsControlsOpenState
    val karaokeOn by PlayerSettings.karaokeEnabled.collectAsStateWithLifecycle()
    val karaokeStatus by PlayerSettings.karaokeStatus.collectAsStateWithLifecycle()
    val karaokePreparing = karaokeOn && karaokeStatus == KaraokeStatus.Preparing
    LaunchedEffect(
        lyricsOpen, lyricsControlsOpen, scrub.scrubbing, karaokePreparing, lyricsControlsTouches,
    ) {
        if (lyricsOpen && lyricsControlsOpen && !scrub.scrubbing && !karaokePreparing) {
            delay(LYRICS_CONTROLS_IDLE_MS)
            lyricsControlsOpen = false
        }
    }
    val animatedCollapse = animateFloatAsState(
        targetValue = if (lyricsOpen || queueOpen) 1f else 0f,
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "sleeveCollapse",
    )
    val p: () -> Float = {
        val queueOwnsCollapse = !lyricsOpen &&
            (queueOpen || queueDragging || queueSlide.floatValue > 0.001f)
        if (queueOwnsCollapse) queueSlide.floatValue else animatedCollapse.value
    }
    val collapseStarted by remember { derivedStateOf { p() > 0f } }
    val collapseAtRest by remember { derivedStateOf { p() == 0f } }
    val collapsePastSettling by remember { derivedStateOf { p() >= 0.01f } }
    val collapsePastHalf by remember { derivedStateOf { p() >= 0.5f } }
    val collapseAlmostDone by remember { derivedStateOf { p() >= 0.999f } }
    val collapseDone by remember { derivedStateOf { p() >= 1f } }
    val queueShowing by remember { derivedStateOf { queueSlide.floatValue > 0.01f } }

    val panelFade = remember {
        Animatable(if (Snapshot.withoutReadObservation { collapseDone }) 1f else 0f)
    }
    LaunchedEffect(Unit) {
        snapshotFlow { collapseDone }.collectLatest { settled ->
            panelFade.animateTo(
                if (settled) 1f else 0f,
                tween(durationMillis = 200, easing = FastOutSlowInEasing),
            )
        }
    }
    return NowPlayingCollapse(
        p = p, collapseStarted = collapseStarted, collapseAtRest = collapseAtRest,
        collapsePastSettling = collapsePastSettling, collapsePastHalf = collapsePastHalf, collapseAlmostDone = collapseAlmostDone,
        collapseDone = collapseDone, queueShowing = queueShowing, panelFade = panelFade,
    )
}

/** Hero canvas presentation, clip geometry and the dismiss band. */
internal class NowPlayingHero(
    val heroMode: Boolean,
    val art: PlayerArtwork,
    val autoMixFrames: AutoMixCoverFrames?,
    val heroIncomingStill: DecodedAutoMixCover?,
    val coverLoaded: () -> Boolean,
    val heroClip: CanvasArtwork?,
    val spotifyCanvasFullscreen: Boolean,
    val spotifyCanvasPresentation: Boolean,
    val heroClipMounted: CanvasArtwork?,
    val clipFullscreen: Boolean,
    val clipPortrait: Boolean,
    val heroT: State<Float>,
    val spotifyChromeAlpha: Float,
    val heroHeightState: MutableState<Dp>,
    val playerBoundsState: MutableState<IntSize>,
    val expandedSquareState: MutableState<Rect>,
    val canvasBottom: (Float) -> Dp,
    val clipBottom: Dp,
    val clipFadeFraction: (Dp) -> Float,
    val statusBarTop: Dp,
    val topStrip: Dp,
    val dismissBandTopState: MutableFloatState,
    val dismissBandBottomState: MutableFloatState,
    val dismissBandSpaceState: MutableState<LayoutCoordinates?>,
)

/** See [NowPlayingScreen]. */
@Composable
internal fun rememberNowPlayingHero(
    canvas: CanvasArtwork?,
    windowWidth: Dp,
    videoMode: Boolean,
    vinylSleeve: Boolean,
    fullBleedArt: Boolean,
    song: Song,
    remoteArt: String?,
    coverEntry: QueueEntryIdentity?,
    artworkGate: AutoMixArtworkGate,
    pair: AutoMixCanvasTracks?,
    collapsePastHalf: Boolean,
    canvasRendered: Boolean,
    lyricsOpen: Boolean,
    queueOpen: Boolean,
    collapseDone: Boolean,
    spotifyCanvasControlsOpenState: MutableState<Boolean>,
    spotifyCanvasAutoHide: Boolean,
    isPlaying: Boolean,
    scrub: PlayerScrub,
    mixing: Boolean,
    canvasAspect: Float,
    density: Density,
    canvasRenderedState: MutableState<Boolean>,
): NowPlayingHero {
    var spotifyCanvasControlsOpen by spotifyCanvasControlsOpenState
    val spotifyCanvasOnPhone = canvas?.source == CanvasSource.SPOTIFY &&
        playerFillsWindow(windowWidth)
    val heroMode = !videoMode && !vinylSleeve && (
        spotifyCanvasOnPhone ||
            (fullBleedArt && playerFillsWindow(windowWidth))
        )

    val sleeveArt = if (videoMode) song.artworkAt(ART_PX) else song.audioArtworkAt(ART_PX) ?: remoteArt.takeUnless { song.isVideo }
    val art = rememberPlayerArtwork(sleeveArt, trackKey = coverEntry ?: song.videoId)
    val autoMixCover = rememberAutoMixCover(coverEntry, art, artworkGate)
    val autoMixFrames = autoMixCover.framesFor(coverEntry, artworkGate)
    val heroIncomingStill = autoMixFrames?.incoming.takeIf {
        heroMode && pair?.liveOutgoing == true && !pair.liveIncoming
    }
    fun coverLoaded() = autoMixFrames != null || art.loaded
    var heroSettled by remember { mutableStateOf(lastHeroSettled) }
    LaunchedEffect(art, coverEntry, canvasRenderedState, artworkGate) {
        if (heroSettled) return@LaunchedEffect
        snapshotFlow {
            autoMixCover.framesFor(coverEntry, artworkGate) != null || art.loaded || canvasRenderedState.value
        }.first { it }
        heroSettled = true
        lastHeroSettled = true
    }
    val heroClip = canvas?.takeIf { heroMode && !collapsePastHalf }
    val spotifyCanvasFullscreen = spotifyCanvasOnPhone &&
        heroClip?.source == CanvasSource.SPOTIFY
    val spotifyCanvasPresentation = spotifyCanvasFullscreen && canvasRendered
    val heroClipMounted = canvas?.takeIf {
        heroMode && (!(lyricsOpen || queueOpen) || !collapseDone)
    }
    val clipFullscreen = spotifyCanvasOnPhone &&
        heroClipMounted?.source == CanvasSource.SPOTIFY
    val clipPortrait = !clipFullscreen &&
        heroClipMounted != null && canvasAspect > 0f && canvasAspect < 1f

    LaunchedEffect(
        spotifyCanvasPresentation,
        spotifyCanvasControlsOpen,
        spotifyCanvasAutoHide,
        isPlaying,
        scrub.scrubbing,
        lyricsOpen,
        queueOpen,
        mixing,
    ) {
        if (!spotifyCanvasPresentation || !spotifyCanvasControlsOpen ||
            !spotifyCanvasAutoHide || !isPlaying || scrub.scrubbing ||
            lyricsOpen || queueOpen || mixing
        ) return@LaunchedEffect
        delay(SPOTIFY_CANVAS_CONTROLS_IDLE_MS)
        spotifyCanvasControlsOpen = false
    }

    LaunchedEffect(spotifyCanvasPresentation, lyricsOpen, queueOpen) {
        if (spotifyCanvasPresentation && !lyricsOpen && !queueOpen) {
            spotifyCanvasControlsOpen = true
        }
    }
    LaunchedEffect(spotifyCanvasPresentation, mixing) {
        if (spotifyCanvasPresentation && mixing) spotifyCanvasControlsOpen = true
    }
    val settlingToSquare = !fullBleedArt && pair?.selectedStill == true && heroIncomingStill != null
    val heroT = animateFloatAsState(
        targetValue = if (
            heroMode && (heroSettled || coverLoaded() || canvasRendered) &&
                !settlingToSquare
        ) 1f else 0f,
        animationSpec = if (settlingToSquare) snap() else tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "heroCanvas",
    )
    val spotifyChromeAlpha by animateFloatAsState(
        targetValue = if (!spotifyCanvasPresentation || spotifyCanvasControlsOpen) 1f else 0f,
        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
        label = "spotifyCanvasChrome",
    )
    val heroHeightState = remember { mutableStateOf(0.dp) }
    var heroHeight by heroHeightState
    val playerBoundsState = remember { mutableStateOf(IntSize.Zero) }
    var playerBounds by playerBoundsState
    val expandedSquareState = remember { mutableStateOf(Rect.Zero) }
    var expandedSquare by expandedSquareState
    fun canvasBottom(aspect: Float): Dp =
        if (aspect > 0f && aspect < 1f && playerBounds.width > 0 && playerBounds.height > 0) {
            val viewAspect = playerBounds.width.toFloat() / playerBounds.height
            val videoHeight = if (aspect >= viewAspect) playerBounds.width / aspect
                else playerBounds.height.toFloat()
            with(density) { videoHeight.toDp() }
        } else 0.dp
    val clipBottom = if (clipPortrait) canvasBottom(canvasAspect) else 0.dp
    fun clipFadeFraction(bottom: Dp): Float = if (bottom > 0.dp) {
        (heroHeight.value * HERO_FADE_FRACTION / bottom.value).coerceIn(0f, 1f)
    } else 0f
    val statusBarTop = stableStatusBarInsets().asPaddingValues().calculateTopPadding()
    val topStrip = DISMISS_STRIP_HEIGHT

    val dismissBandTopState = remember { mutableFloatStateOf(0f) }
    var dismissBandTop by dismissBandTopState
    val dismissBandBottomState = remember { mutableFloatStateOf(0f) }
    var dismissBandBottom by dismissBandBottomState
    // The suppressing Column's own coordinates, to put a pointer's local
    // position into the same space as the two edges above.
    val dismissBandSpaceState = remember { mutableStateOf<LayoutCoordinates?>(null) }
    var dismissBandSpace by dismissBandSpaceState
    return NowPlayingHero(
        heroMode = heroMode, art = art, autoMixFrames = autoMixFrames,
        heroIncomingStill = heroIncomingStill, coverLoaded = ::coverLoaded, heroClip = heroClip,
        spotifyCanvasFullscreen = spotifyCanvasFullscreen, spotifyCanvasPresentation = spotifyCanvasPresentation, heroClipMounted = heroClipMounted,
        clipFullscreen = clipFullscreen, clipPortrait = clipPortrait, heroT = heroT,
        spotifyChromeAlpha = spotifyChromeAlpha, heroHeightState = heroHeightState, playerBoundsState = playerBoundsState,
        expandedSquareState = expandedSquareState, canvasBottom = ::canvasBottom, clipBottom = clipBottom,
        clipFadeFraction = ::clipFadeFraction, statusBarTop = statusBarTop, topStrip = topStrip,
        dismissBandTopState = dismissBandTopState, dismissBandBottomState = dismissBandBottomState, dismissBandSpaceState = dismissBandSpaceState,
    )
}

/** The player's origin, info-drag and artwork gestures. */
internal class NowPlayingGestures(
    val openPlaybackOrigin: () -> Unit,
    val skipSwipeGesture: Modifier,
    val artworkLongPressGesture: Modifier,
)

/** See [NowPlayingScreen]. */
@Composable
internal fun rememberNowPlayingGestures(
    playedBy: String?,
    onListenTogether: () -> Unit,
    song: Song,
    queueOpenState: MutableState<Boolean>,
    queueVisitState: MutableIntState,
    closeLyrics: () -> Unit,
    onOpenPlaybackSource: () -> Unit,
    infoTransition: SongInfoTransition,
    queue: List<Song>,
    queueIndex: Int,
    hasNext: Boolean,
    controlsLocked: Boolean,
    previousRestarts: () -> Boolean,
    swipeThreshold: Float,
    onBlockedControl: () -> Unit,
    haptics: Haptics,
    currentPlaybackSong: () -> Song?,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    showAudioPipeline: Boolean,
    showCast: Boolean,
    panelScrolling: Boolean,
    setSwipeOffset: (Float) -> Unit,
    onArtworkLongPress: () -> Unit,
): NowPlayingGestures {
    var queueOpen by queueOpenState
    var queueVisit by queueVisitState
    val openPlaybackOrigin: () -> Unit = {
        if (playedBy != null) {
            onListenTogether()
        } else if (song.playbackSourceType == PlaybackSourceType.QUEUE) {
            if (!queueOpen) queueVisit++
            queueOpen = true
            closeLyrics()
        } else {
            onOpenPlaybackSource()
        }
    }

    val startInfoDrag by rememberUpdatedState {
        infoTransition.beginDrag(
            song = song,
            next = songInfoNeighbour(queue, queueIndex, next = true, available = hasNext && !controlsLocked),
            previous = songInfoNeighbour(
                queue, queueIndex, next = false,
                available = !controlsLocked && !previousRestarts(),
            ),
        )
    }
    val releaseInfoDrag by rememberUpdatedState { total: Float ->
        val crossed = total <= -swipeThreshold || total >= swipeThreshold
        when {
            controlsLocked -> {
                infoTransition.cancelDrag()
                if (crossed) onBlockedControl()
            }
            total <= -swipeThreshold -> {
                haptics.play(Haptic.SkipNext)
                infoTransition.finishDrag(
                    next = true, currentSong = currentPlaybackSong, canSlide = { true }, action = onNext,
                )
            }
            total >= swipeThreshold -> {
                haptics.play(Haptic.SkipPrevious)
                infoTransition.finishDrag(
                    next = false, currentSong = currentPlaybackSong,
                    canSlide = { !previousRestarts() }, action = onPrevious,
                )
            }
            else -> infoTransition.cancelDrag()
        }
    }
    val skipSwipeGesture = Modifier.pointerInput(showAudioPipeline, showCast, panelScrolling, controlsLocked, queueOpen) {
        if (showAudioPipeline || showCast || panelScrolling || queueOpen) return@pointerInput
        var total = 0f
        var acceptsDrag = false
        detectHorizontalDragGestures(
            onDragStart = {
                total = 0f
                acceptsDrag = startInfoDrag()
            },
            onDragCancel = {
                if (!acceptsDrag) return@detectHorizontalDragGestures
                setSwipeOffset(0f)
                infoTransition.cancelDrag()
            },
            onDragEnd = {
                if (!acceptsDrag) return@detectHorizontalDragGestures
                releaseInfoDrag(total)
                setSwipeOffset(0f)
            },
            onHorizontalDrag = { _, delta ->
                if (!acceptsDrag) return@detectHorizontalDragGestures
                total += delta
                setSwipeOffset(total * 0.35f)
                infoTransition.dragBy(total)
            },
        )
    }

    val artworkLongPressGesture = Modifier.pointerInput(onArtworkLongPress) {
        detectTapGestures(onLongPress = { onArtworkLongPress() })
    }
    return NowPlayingGestures(
        openPlaybackOrigin = openPlaybackOrigin, skipSwipeGesture = skipSwipeGesture, artworkLongPressGesture = artworkLongPressGesture,
    )
}
