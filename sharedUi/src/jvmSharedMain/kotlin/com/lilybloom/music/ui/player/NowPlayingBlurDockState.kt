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

/** The full-artwork blur backdrop and its ambient mix. */
internal class NowPlayingBlur(
    val landscape: Boolean,
    val tabletArtworkBackdrop: Boolean,
    val ambient: AutoMixAmbient,
    val blurAvailable: Boolean,
    val fullArtworkBlurContent: @Composable (Modifier) -> Unit,
)

/** See [NowPlayingScreen]. */
@Composable
internal fun rememberNowPlayingBlur(
    sideways: Boolean,
    windowWidth: Dp,
    coverEntry: QueueEntryIdentity?,
    remoteArt: String?,
    artworkGate: AutoMixArtworkGate,
    playerTheme: PlayerTheme,
    lyricsOpen: Boolean,
    queueOpen: Boolean,
    playerPrewarmStage: Int,
): NowPlayingBlur {
    val landscape = sideways
    val tabletArtworkBackdrop = tabletSizedPlayer(windowWidth)
    val ambient = rememberAutoMixAmbient(coverEntry, remoteArt, artworkGate)
    val ambientBlurUrl = remoteArt ?: ambient.incoming?.resolvedUrl
    val blurSeed = ambient.incoming?.blur
    val blurSnapKey = rememberAmbientSnapKey(ambient.snapKey(blurSeed != null))
    val fullArtworkBlurImage = rememberFullArtworkBlurImage(
        imageUrl = ambientBlurUrl,
        artPx = ART_PX,
        seed = blurSeed,
        currentSelectionOnly = ambient.direct != null,
        prepare = playerTheme == PlayerTheme.SIMPLE || landscape || tabletArtworkBackdrop ||
            lyricsOpen || queueOpen || playerPrewarmStage >= 1,
    )
    val blurMix = ambient.mixFor(blurSeed != null)
    val heldBlurAvailable = remember(blurMix) {
        blurMix != null && (cachedFullArtworkBlur(blurMix.outgoingUrl) != null ||
            (coverEntry == blurMix.outgoing && fullArtworkBlurImage != null))
    }
    val blurAvailable = if (blurMix != null) heldBlurAvailable else
        ambient.direct != null || blurSeed != null || fullArtworkBlurImage != null
    val currentFullArtworkBlurImage = rememberUpdatedState(
        blurSeed ?: (if (ambient.cancelled) cachedFullArtworkBlur(ambientBlurUrl) else null) ?: fullArtworkBlurImage,
    )
    val currentBlurMix = rememberUpdatedState(blurMix)
    val currentBlurSnapKey = rememberUpdatedState(blurSnapKey)
    val currentBlurIsOutgoing = rememberUpdatedState(coverEntry == blurMix?.outgoing)
    val directBlur = rememberUpdatedState(ambient.direct != null)
    val fullArtworkBlurContent = remember {
        movableContentOf<Modifier> { backdropModifier ->
            key(currentBlurSnapKey.value) {
                FullArtworkBlurBackdrop(
                    currentFullArtworkBlurImage.value, backdropModifier,
                    currentBlurMix.value, currentBlurIsOutgoing.value,
                    immediate = directBlur.value,
                )
            }
        }
    }
    return NowPlayingBlur(
        landscape = landscape, tabletArtworkBackdrop = tabletArtworkBackdrop, ambient = ambient,
        blurAvailable = blurAvailable, fullArtworkBlurContent = fullArtworkBlurContent,
    )
}

/** Dock portal geometry and the captured canvas stills. */
internal class NowPlayingDock(
    val dock: PlayerDock?,
    val dockFrame: DockFrame,
    val dockT: () -> Float,
    val docking: () -> Boolean,
    val dockMoving: Boolean,
    val dockFade: () -> Float,
    val clipTransitionAlpha: () -> Float,
    val still: () -> CanvasStill?,
    val stillMoving: Boolean,
    val gestureArtwork: Boolean,
    val gesturePair: AutoMixCanvasTracks?,
    val captureStandby: (CanvasArtwork) -> Boolean,
    val retainGestureStill: (CanvasArtwork, Boolean, ImageBitmap?, Long) -> Unit,
    val staticHeroUnderlay: DecodedAutoMixCover?,
    val stillTakesOver: () -> Boolean,
    val stillBottomPx: () -> Float,
    val sleeveStillBottomPx: () -> Float,
    val stillFadeFraction: () -> Float,
    val stillAtMount: () -> CanvasStill?,
    val onStillCaptured: (ImageBitmap?, Long) -> Unit,
    val onClipResumed: () -> Unit,
    val sleeveLayer: GraphicsLayer,
    val dockHost: Modifier,
)

/** See [NowPlayingScreen]. */
@Composable
internal fun rememberNowPlayingDock(
    heroIncomingStill: DecodedAutoMixCover?,
    canvas: CanvasArtwork?,
    clipFullscreen: Boolean,
    pair: AutoMixCanvasTracks?,
    canvasPair: AutoMixCanvasPair,
    collapseStarted: Boolean,
    lyricsOpen: Boolean,
    queueOpen: Boolean,
    queueDragging: Boolean,
    queueSlide: MutableFloatState,
    overlayOpen: State<Boolean>,
    heroMode: Boolean,
    heroHeightState: MutableState<Dp>,
    incomingFullWindow: Boolean,
    expandedSquareState: MutableState<Rect>,
    autoMixFrames: AutoMixCoverFrames?,
    canvasRetiring: Boolean,
    promotedCanvas: AutoMixCanvasTracks?,
    density: Density,
    p: () -> Float,
    collapseDone: Boolean,
    canvasRendered: Boolean,
    playerBoundsState: MutableState<IntSize>,
): NowPlayingDock {
    var heroHeight by heroHeightState
    var expandedSquare by expandedSquareState
    var playerBounds by playerBoundsState
    val dock = LocalPlayerDock.current
    if (dock != null) {
        DisposableEffect(dock) {
            onDispose { dock.attached = false }
        }
    }
    val dockFrame = remember { DockFrame() }
    val dockT: () -> Float = {
        if (dock == null) {
            1f
        } else {
            val open = dock.openFraction()
            if (dockFrame.anchor != null && dock.hasMiniArt()) open else 1f
        }
    }
    val docking: () -> Boolean = { dockT() < 1f }
    val dockMoving by remember { derivedStateOf { docking() } }
    val dockFade: () -> Float = { ((dockT() - DOCK_FADE_LEAD) / (1f - DOCK_FADE_LEAD)).coerceIn(0f, 1f) }
    val clipTransitionAlpha: () -> Float = { (1f - 2f * p()).coerceIn(0f, 1f) * dockFade() }

    val stillClip = canvas?.takeIf { !clipFullscreen }
    val stillUrl = stillClip?.url
    fun still(): CanvasStill? = CanvasStills.current?.takeIf { it.url == stillUrl }
    val stillMoving = collapseStarted || dockMoving || lyricsOpen || queueOpen || queueDragging
    val queueArtworkMoving by remember { derivedStateOf { queueSlide.floatValue > 0f } }
    val gestureArtwork = dockMoving || (!lyricsOpen && (queueDragging || queueOpen || queueArtworkMoving))
    val gesturePair = pair?.takeIf { it.usesGestureSleeve(gestureArtwork) }

    fun captureStandby(clip: CanvasArtwork): Boolean {
        val tracks = pair ?: return false
        return gestureArtwork && !collapseDone && tracks.incomingClip?.url == clip.url &&
            tracks.incomingReady && tracks.gestureIncoming == null
    }

    fun retainGestureStill(clip: CanvasArtwork, standby: Boolean, image: ImageBitmap?, position: Long) {
        val tracks = pair ?: return
        if (image == null || canvasPair.visual !== tracks) return
        val still = CanvasStill(clip.url, image, position)
        if (standby) {
            if (tracks.incomingClip?.url == clip.url && tracks.incomingReady) tracks.gestureIncoming = still
        } else if (tracks.pinnedClip?.url == clip.url) {
            tracks.gestureOutgoing = still
        }
    }

    SideEffect {
        val captured = promotedCanvas?.gestureIncoming ?: return@SideEffect
        if (gestureArtwork && captured.url == stillUrl) {
            CanvasStills.current = captured
            CanvasStills.fresh = true
        }
        promotedCanvas.gestureIncoming = null
    }
    val staticHeroUnderlay = autoMixFrames?.takeIf { frames ->
        pair?.liveIncoming == true && pair.pinnedClip == null && frames.generation == pair.generation &&
            !canvasRetiring && !stillMoving && !overlayOpen.value &&
            (if (heroMode) heroHeight > 0.dp else incomingFullWindow && !expandedSquare.isEmpty)
    }?.base
    fun stillTakesOver(): Boolean = still() != null && CanvasStills.fresh &&
        (collapseStarted || dockMoving || lyricsOpen || queueOpen || queueDragging || !canvasRendered)
    fun stillBottomPx(): Float {
        val image = still()?.image ?: return 0f
        if (!heroMode || image.width >= image.height || playerBounds.width <= 0) return 0f
        return minOf(playerBounds.width * image.height / image.width.toFloat(), playerBounds.height.toFloat())
    }
    fun sleeveStillBottomPx(): Float = if (heroIncomingStill != null || gesturePair != null) 0f else stillBottomPx()
    fun stillFadeFraction(): Float {
        val bottom = sleeveStillBottomPx()
        if (bottom <= 0f) return HERO_FADE_FRACTION
        return (with(density) { heroHeight.toPx() } * HERO_FADE_FRACTION / bottom).coerceIn(0f, 1f)
    }
    fun stillAtMount(): CanvasStill? = Snapshot.withoutReadObservation { still() }
    val onStillCaptured: (ImageBitmap?, Long) -> Unit = { image, position ->
        val url = stillClip?.url
        if (image != null && url != null) {
            CanvasStills.current = CanvasStill(url, image, position)
            CanvasStills.fresh = true
        } else {
            CanvasStills.current = null
        }
    }
    val onClipResumed: () -> Unit = { CanvasStills.fresh = false }
    val sleeveLayer = rememberGraphicsLayer()

    val dockHost: Modifier = Modifier
        .then(
            if (dock != null) {
                Modifier.onGloballyPositioned { coordinates ->
                    dockFrame.host = coordinates
                    if (dockFrame.anchor != null && dockFrame.anchorFor == coordinates.size) {
                        return@onGloballyPositioned
                    }
                    val offset = dock.offset() ?: return@onGloballyPositioned
                    dockFrame.anchorFor = coordinates.size
                    dockFrame.anchor = coordinates.positionOnScreen() - Offset(0f, offset.toInt().toFloat())
                    if (!dock.attached) dock.attached = true
                }
            } else {
                Modifier
            },
        )
        .drawWithContent {
            drawContent()
            if (docking()) {
                translate(dockFrame.portalLeft, dockFrame.portalTop) {
                    val portalScale = dockFrame.portalScale
                    scale(portalScale, portalScale, pivot = Offset.Zero) { drawLayer(sleeveLayer) }
                }
            }
        }
        .graphicsLayer { alpha = if (docking()) dockFade().coerceAtLeast(DOCK_FADE_FLOOR) else 1f }
    return NowPlayingDock(
        dock = dock, dockFrame = dockFrame, dockT = dockT,
        docking = docking, dockMoving = dockMoving, dockFade = dockFade,
        clipTransitionAlpha = clipTransitionAlpha, still = ::still, stillMoving = stillMoving,
        gestureArtwork = gestureArtwork, gesturePair = gesturePair, captureStandby = ::captureStandby,
        retainGestureStill = ::retainGestureStill, staticHeroUnderlay = staticHeroUnderlay, stillTakesOver = ::stillTakesOver,
        stillBottomPx = ::stillBottomPx, sleeveStillBottomPx = ::sleeveStillBottomPx, stillFadeFraction = ::stillFadeFraction,
        stillAtMount = ::stillAtMount, onStillCaptured = onStillCaptured, onClipResumed = onClipResumed,
        sleeveLayer = sleeveLayer, dockHost = dockHost,
    )
}
