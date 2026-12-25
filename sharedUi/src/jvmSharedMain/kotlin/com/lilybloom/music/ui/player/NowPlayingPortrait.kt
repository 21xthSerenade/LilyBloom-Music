package com.lilybloom.music.ui.player

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.constrain
import androidx.compose.ui.unit.Constraints
import com.lilybloom.music.ui.graphics.FADE_CURVE_STOPS
import com.lilybloom.music.ui.graphics.smootherStep
import com.lilybloom.music.playback.ReadOnlyPlaybackPosition
import com.lilybloom.music.sharedui.resources.*

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import kotlinx.coroutines.launch
import kotlinx.coroutines.channels.Channel
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.draw.alpha
import kotlinx.coroutines.delay
import kotlin.math.abs
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.stringArrayResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import com.lilybloom.music.ui.components.ExplicitBadge
import com.lilybloom.music.ui.components.VideoThumbnails
import com.lilybloom.music.ui.components.menuAnchor
import com.lilybloom.music.ui.theme.HideStatusBar
import com.lilybloom.music.ui.theme.rememberScreenOrientation
import com.lilybloom.music.ui.theme.StatusBarIcons
import com.lilybloom.music.ui.theme.stableStatusBarInsets
import com.lilybloom.music.ui.theme.rememberArtworkTopBandLuminance
import com.lilybloom.music.ui.theme.topBandScrimAlpha
import com.lilybloom.music.ui.LyricsProviderState
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.ui.haptics.rememberHaptics
import com.lilybloom.music.ui.haptics.Haptics
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.ui.unit.Density
import com.lilybloom.music.ui.icons.LilyBloomIcons
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.canvas.CanvasArtwork
import com.lilybloom.music.data.canvas.CanvasSource
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricTimelineMapping
import com.lilybloom.music.data.lyrics.LyricsSource
import com.lilybloom.music.data.settings.LastPlayerScreen
import com.lilybloom.music.data.settings.PlayerTheme
import com.lilybloom.music.data.model.LikeStatus
import com.lilybloom.music.data.model.PlaybackSourceType
import com.lilybloom.music.data.model.PLAYER_ART_PX
import com.lilybloom.music.data.model.QueueEntryIdentity
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.playback.BACK_RESTARTS_AFTER_MS
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import com.lilybloom.music.ui.components.optimizedHazeEffect
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt


/** Portrait Now Playing: artwork, deck and panels, drawn from state owned by [NowPlayingScreen]. */
@Composable
@OptIn(ExperimentalHazeApi::class, ExperimentalHazeMaterialsApi::class)
internal fun NowPlayingPortrait(
    song: Song,
    playedBy: String?,
    isPlaying: Boolean,
    isLoading: Boolean,
    position: ReadOnlyPlaybackPosition,
    durationMs: Long,
    audioVersionSwitching: Boolean,
    showVersionAligning: Boolean,
    queue: List<Song>,
    queueIndex: Int,
    hasPrevious: Boolean,
    hasNext: Boolean,
    repeatMode: Int,
    queueRepeatMode: Int,
    queuePresentationPending: Boolean,
    shuffleEnabled: Boolean,
    autoplayEnabled: Boolean,
    signedIn: Boolean,
    likeStatus: LikeStatus,
    onToggleLike: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onJumpTo: (Int) -> Unit,
    onRemoveFromQueue: (Int) -> Unit,
    onMoveInQueue: (Int, Int) -> Unit,
    onQueueDragActiveChange: (Boolean) -> Unit,
    onClearQueue: () -> Unit,
    onQueueSongMenu: (Int, Song) -> Unit,
    onQueueSwipeToQueue: suspend (Int, Song) -> Boolean,
    queueUndoNotice: @Composable (HazeState) -> Unit,
    onQueueBulkAction: suspend (List<Song>, QueueBulkAction) -> Boolean,
    onQueueRemoveEntries: suspend (List<QueueEntryIdentity>) -> Unit,
    onQueueAddAllToPlaylist: (List<Song>) -> Unit,
    onOpenMenu: () -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (browseId: String?, name: String) -> Unit,
    lyrics: List<LyricLine>?,
    lyricsUnavailable: Boolean,
    lyricsOffsetOpen: Boolean,
    density: Density,
    haptics: Haptics,
    remoteArt: String?,
    artworkStatusScrimAlpha: Float,
    playerHaze: HazeState,
    queueHaze: HazeState,
    showAudioPipeline: Boolean,
    showCast: Boolean,
    showAudioOutput: Boolean,
    showVideoQualityState: MutableState<Boolean>,
    showLyricsProvidersState: MutableState<Boolean>,
    controlsLocked: Boolean,
    syncedLyricsEnabled: Boolean,
    hideLyricsPreview: Boolean,
    showPlayerVolume: Boolean,
    headerHeight: Dp,
    lyricsPlayhead: LyricPlayhead,
    seekToLyric: (Long) -> Unit,
    hidePlayerHandle: Boolean,
    lyricSlotHeight: Dp,
    hideSongStatus: Boolean,
    mixing: Boolean,
    videoMode: Boolean,
    squareVideo: Boolean,
    fullCanvasWindow: Boolean,
    fullBleedArt: Boolean,
    vinylRingShine: Boolean,
    vinylArtworkGlow: Boolean,
    vinylRippleRings: Boolean,
    coverEntry: QueueEntryIdentity?,
    videoRenderedState: MutableState<Boolean>,
    videoAspectState: State<Float>,
    pair: AutoMixCanvasTracks?,
    retiringCanvas: CanvasArtwork?,
    canvasRetire: Animatable<Float, AnimationVector1D>,
    canvasRetiring: Boolean,
    retiringCanvasAlpha: () -> Float,
    canvas: CanvasArtwork?,
    staticCanvasMix: Boolean,
    vinylSleeve: Boolean,
    freezeOutgoingCanvas: Boolean,
    incomingFullWindow: Boolean,
    enterFullscreen: () -> Unit,
    canvasAspectState: MutableFloatState,
    canvasRenderedState: MutableState<Boolean>,
    canvasRendered: Boolean,
    canvasFrameState: MutableState<ImageBitmap?>,
    canvasOwnsAmbient: Boolean,
    ambientCanvasKey: Triple<QueueEntryIdentity?, String?, String>?,
    spotifyCanvasControlsOpenState: MutableState<Boolean>,
    canvasCover: MutableFloatState,
    playerTheme: PlayerTheme,
    tintsOffClip: Boolean,
    meshRefreshMs: Long?,
    scrub: PlayerScrub,
    shown: () -> Float,
    pastRestartPoint: Boolean,
    queueOpenState: MutableState<Boolean>,
    queueVisitState: MutableIntState,
    queueSelection: QueueSelectionState,
    lyricsOpen: Boolean,
    queueSlide: MutableFloatState,
    playerPrewarmStage: Int,
    lyricsScrollingState: MutableState<Boolean>,
    queueScrollingState: MutableState<Boolean>,
    panelScrolling: Boolean,
    lyricsControlsOpenState: MutableState<Boolean>,
    karaokeFeature: Boolean,
    lyricsControlsTouchesState: MutableIntState,
    queueControlsOpenState: MutableState<Boolean>,
    queuePaneMountedState: MutableState<Boolean>,
    playerDeckReveal: Animatable<Float, AnimationVector1D>,
    playerDeckSettledOpen: Boolean,
    openLyrics: () -> Unit,
    closeLyrics: () -> Unit,
    lyricsLoadingText: String,
    lyricsTranslation: LyricsTranslationUi,
    lyricsShare: LyricsShareRequest?,
    backdropLayer: GraphicsLayer,
    overlayOpen: State<Boolean>,
    lyricsShareEnabled: Boolean,
    lyricPicker: LyricsPicker,
    showRevertCue: Boolean,
    queueDraggingState: MutableState<Boolean>,
    queueReleasedState: MutableIntState,
    infoTransition: SongInfoTransition,
    swipeSettle: Animatable<Float, AnimationVector1D>,
    artScale: Float,
    vinylRotation: Animatable<Float, AnimationVector1D>,
    vinylPulse: Animatable<Float, AnimationVector1D>,
    vinylShineAngle: Animatable<Float, AnimationVector1D>,
    vinylRipplePhase: Animatable<Float, AnimationVector1D>,
    vinylRippleAlpha: Float,
    p: () -> Float,
    collapseStarted: Boolean,
    collapseAtRest: Boolean,
    collapsePastSettling: Boolean,
    collapsePastHalf: Boolean,
    collapseAlmostDone: Boolean,
    collapseDone: Boolean,
    queueShowing: Boolean,
    panelFade: Animatable<Float, AnimationVector1D>,
    heroMode: Boolean,
    art: PlayerArtwork,
    autoMixFrames: AutoMixCoverFrames?,
    heroIncomingStill: DecodedAutoMixCover?,
    coverLoaded: () -> Boolean,
    heroClip: CanvasArtwork?,
    spotifyCanvasFullscreen: Boolean,
    spotifyCanvasPresentation: Boolean,
    heroClipMounted: CanvasArtwork?,
    clipFullscreen: Boolean,
    clipPortrait: Boolean,
    heroT: State<Float>,
    spotifyChromeAlpha: Float,
    heroHeightState: MutableState<Dp>,
    playerBoundsState: MutableState<IntSize>,
    expandedSquareState: MutableState<Rect>,
    canvasBottom: (Float) -> Dp,
    clipBottom: Dp,
    clipFadeFraction: (Dp) -> Float,
    statusBarTop: Dp,
    topStrip: Dp,
    dismissBandTopState: MutableFloatState,
    dismissBandBottomState: MutableFloatState,
    dismissBandSpaceState: MutableState<LayoutCoordinates?>,
    openPlaybackOrigin: () -> Unit,
    skipSwipeGesture: Modifier,
    artworkLongPressGesture: Modifier,
    onScrub: (Float) -> Unit,
    onScrubFinished: () -> Unit,
    queuePlaybackControls: @Composable () -> Unit,
    playerActions: @Composable () -> Unit,
    tabletArtworkBackdrop: Boolean,
    ambient: AutoMixAmbient,
    blurAvailable: Boolean,
    fullArtworkBlurContent: @Composable (Modifier) -> Unit,
    dock: PlayerDock?,
    dockFrame: DockFrame,
    dockT: () -> Float,
    docking: () -> Boolean,
    dockMoving: Boolean,
    dockFade: () -> Float,
    clipTransitionAlpha: () -> Float,
    still: () -> CanvasStill?,
    stillMoving: Boolean,
    gestureArtwork: Boolean,
    gesturePair: AutoMixCanvasTracks?,
    captureStandby: (CanvasArtwork) -> Boolean,
    retainGestureStill: (CanvasArtwork, Boolean, ImageBitmap?, Long) -> Unit,
    staticHeroUnderlay: DecodedAutoMixCover?,
    stillTakesOver: () -> Boolean,
    stillBottomPx: () -> Float,
    sleeveStillBottomPx: () -> Float,
    stillFadeFraction: () -> Float,
    stillAtMount: () -> CanvasStill?,
    onStillCaptured: (ImageBitmap?, Long) -> Unit,
    onClipResumed: () -> Unit,
    sleeveLayer: GraphicsLayer,
    dockHost: Modifier,
    frostOff: Boolean,
) {
    var showVideoQuality by showVideoQualityState
    var showLyricsProviders by showLyricsProvidersState
    var videoRendered by videoRenderedState
    var canvasAspect by canvasAspectState
    var canvasSurfaceRendered by canvasRenderedState
    var canvasFrame by canvasFrameState
    var spotifyCanvasControlsOpen by spotifyCanvasControlsOpenState
    var queueOpen by queueOpenState
    var queueVisit by queueVisitState
    var lyricsScrolling by lyricsScrollingState
    var queueScrolling by queueScrollingState
    var lyricsControlsOpen by lyricsControlsOpenState
    var lyricsControlsTouches by lyricsControlsTouchesState
    var queueControlsOpen by queueControlsOpenState
    var queuePaneMounted by queuePaneMountedState
    var queueDragging by queueDraggingState
    var queueReleased by queueReleasedState
    var heroHeight by heroHeightState
    var playerBounds by playerBoundsState
    var expandedSquare by expandedSquareState
    var dismissBandTop by dismissBandTopState
    var dismissBandBottom by dismissBandBottomState
    var dismissBandSpace by dismissBandSpaceState
    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { playerBounds = it }
            .then(dockHost)
            .background(Color.Black),
    ) {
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

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(stableStatusBarInsets())
                .navigationBarsPadding()
                .toggleSpotifyCanvasControlsOnTap(
                    enabled = spotifyCanvasPresentation && !mixing,
                    onToggle = { spotifyCanvasControlsOpen = !spotifyCanvasControlsOpen },
                )
                .then(skipSwipeGesture),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .zIndex(1f)
                    .fillMaxWidth()
                    .height(topStrip)
                    .drawBehind {
                        val above = statusBarTop.toPx()
                        translate(top = -above) {
                            drawRect(
                                brush = topScrimBrush,
                                size = Size(size.width, size.height + above),
                            )
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (!hidePlayerHandle) Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .offset {
                            IntOffset(
                                x = 0,
                                y = lerp(
                                    6.dp,
                                    (topStrip - 5.dp).coerceAtLeast(0.dp) / 2,
                                    p(),
                                ).roundToPx(),
                            )
                        }
                        .width(38.dp)
                        .height(5.dp)
                        .graphicsLayer { alpha = spotifyChromeAlpha }
                        .shadow(2.dp, RoundedCornerShape(3.dp), clip = false)
                        .clip(RoundedCornerShape(3.dp))
                        .additiveChrome(LocalPlayerChrome.current)
                        .background(chromeWhite(0.70f)),
                )
                if (!hideSongStatus) {
                    WhileShown({ !collapseAlmostDone }) {
                        PlaybackOriginCaption(
                            text = playbackOriginText(song, playedBy),
                            onClick = openPlaybackOrigin,
                            textAlign = TextAlign.Center,
                            contentPadding = PaddingValues(start = PLAYER_GUTTER, end = PLAYER_GUTTER, bottom = 1.dp),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .graphicsLayer { alpha = (1f - p()) * spotifyChromeAlpha },
                        )
                    }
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



                // ---- Title + menu ----
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .offset {
                            IntOffset(
                                x = 0,
                                y = (
                                    currentTitleTop() -
                                        lerp(0.dp, (headerHeight - THUMB_SIZE) / 2, p())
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
                            .offset { IntOffset(0, (4.dp * (1f - p())).roundToPx()) }
                            .padding(end = 72.dp)
                            .graphicsLayer {
                                val scale = 1f - 0.2f * p()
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
                            Column {
                                MarqueeText(
                                    text = song.title,
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontSize = 20.sp,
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
                                        fontSize = 20.sp,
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
                }

                if (spotifyCanvasFullscreen) {
                    WhileShown({ !collapsePastHalf }) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(bottom = headerHeight + 6.dp)
                                .graphicsLayer {
                                    alpha = (1f - p() * 2f).coerceIn(0f, 1f) *
                                        spotifyChromeAlpha
                                },
                        ) {
                            BestPartPill(
                                song = song,
                                position = position,
                                hazeState = playerHaze,
                                onSeek = onSeek,
                                overlayOpen = { overlayOpen.value },
                                enabled = spotifyCanvasControlsOpen,
                            )
                        }
                    }
                }

                val lyricsPanelVisible = lyricsOpen && collapseDone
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
                                .then(if (!frostOff) Modifier.hazeSource(queueHaze, zIndex = 1f) else Modifier),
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
                                controlsOpen = lyricsControlsOpen,
                                onRevealControls = { lyricsControlsOpen = true },
                                onHideControls = { lyricsControlsOpen = false },
                                translationProgress = particleProgress,
                                onScrollingChange = { lyricsScrolling = it },
                                canPick = lyricsShareEnabled,
                                picking = lyricPicker.picking,
                                picked = lyricPicker.picks,
                                onPickLine = lyricPicker.pick,
                                onTogglePick = lyricPicker.toggle,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }

                    val translateShown = lyricsPanelVisible && lyricsControlsOpen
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
                            )
                        }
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

            SlidingPlayerDeck(
                visible = !lyricPicker.picking &&
                    (!lyricsOpen || lyricsControlsOpen) &&
                    (!queueOpen || (queueControlsOpen && !queueSelection.active)) &&
                    (!spotifyCanvasPresentation || spotifyCanvasControlsOpen || mixing),
                reveal = playerDeckReveal,
                fadeIn = { !lyricsOpen && !queueOpen && p() > 0f },
            ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
            Column(
                modifier = Modifier
                    .widthIn(max = PLAYER_MAX_WIDTH)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
            val lyricSlot by animateDpAsState(
                targetValue = if (lyricsOpen) lyricSlotHeight else 0.dp,
                label = "lyricSlot",
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(lyricSlot)
                    .then(if (lyricSlot < lyricSlotHeight) Modifier.clipToBounds() else Modifier),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (lyricsOpen) {
                    LyricsStatusWithChange(
                        status = lyricsTranslation.status,
                        onStatusClick = { showLyricsProviders = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .offset(y = 6.dp)
                            .padding(vertical = 4.dp),
                    )
                }
            }
            if (!lyricsOpen && !queueOpen && syncedLyricsEnabled && !hideLyricsPreview) {
                CurrentLyricStrip(
                    lines = lyricsTranslation.displayedLyrics,
                    trackKey = song.videoId,
                    playhead = lyricsPlayhead,
                    isPlaying = isPlaying && position.advancing,
                    durationMs = durationMs,
                    lyricsUnavailable = lyricsUnavailable,
                    loadingText = lyricsLoadingText,
                    onClick = openLyrics,
                )
                Spacer(Modifier.height(8.dp))
            }
            val transitionWindow by PlayerSettings.smartTransitionWindow.collectAsStateWithLifecycle()
            PlayerScrubber(
                shown = shown,
                durationMs = durationMs,
                loading = versionSwitching,
                mixing = mixing && !scrub.scrubbing,
                transitionWindow = transitionWindow
                    ?.takeIf { !scrub.scrubbing && it.end > it.start }
                    ?.let { it.start..it.end },
                onScrub = onScrub,
                onScrubFinished = onScrubFinished,
                wavy = true,
                isPlaying = isPlaying,
            ) {
                PlaybackQualityLabel(
                    song = song,
                    isLoading = isLoading,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 8.dp),
                )
            }
            Spacer(Modifier.height(2.dp))
            TransportDock(
                isPlaying = isPlaying,
                isLoading = isLoading || audioVersionSwitching,
                previousEnabled = !controlsLocked && (hasPrevious || pastRestartPoint),
                nextEnabled = !controlsLocked && hasNext,
                shuffleEnabled = shuffleEnabled,
                repeatMode = repeatMode,
                onPrevious = onPrevious,
                onPlayPause = onPlayPause,
                onNext = onNext,
                onToggleShuffle = onToggleShuffle,
                onCycleRepeat = onCycleRepeat,
                animationsActive = !lyricPicker.picking &&
                    (!lyricsOpen || lyricsControlsOpen) &&
                    (!queueOpen || queueControlsOpen) &&
                    (!spotifyCanvasPresentation || spotifyCanvasControlsOpen || mixing),
            )
            if (showPlayerVolume) {
                Spacer(Modifier.height(10.dp))
                StreamStatsLine(song)
                Spacer(Modifier.height(4.dp))
                PlayerVolumeBar()
                Spacer(Modifier.height(controlSpread))
            } else {
                Spacer(Modifier.height(10.dp + controlSpread))
            }

            playerActions()
            Spacer(Modifier.height(14.dp))
            }
            }
            }
            }
            }
        }
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .zIndex(2f)
                    .padding(
                        top = statusBarTop,
                        end = PLAYER_GUTTER - 8.dp,
                    )
                    .offset(y = (-4).dp)
                    .graphicsLayer { alpha = spotifyChromeAlpha },
            ) {
                    PlayerActionPill { pillInk ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (signedIn || song.localUri != null) {
                            val liked = likeStatus == LikeStatus.LIKE
                            CircleGlyph(
                                icon = if (liked) LilyBloomIcons.StarFilled else LilyBloomIcons.Star,
                                contentDescription = stringResource(
                                    if (liked) Res.string.remove_from_liked else Res.string.like,
                                ),
                                onClick = onToggleLike,
                                active = liked,
                                haptic = if (liked) Haptic.ToggleOff else Haptic.ToggleOn,
                                showDisc = liked,
                                iconSize = 22.dp,
                                tint = pillInk,
                                modifier = Modifier.size(34.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        val lyricsShareGlyphVisible = lyricsOpen && collapseDone && lyricsShareEnabled &&
                            !lyrics.isNullOrEmpty() && (!lyricsControlsOpen || lyricPicker.picking)
                        CircleGlyph(
                            icon = when {
                                showRevertCue -> Icons.AutoMirrored.Rounded.Undo
                                lyricsShareGlyphVisible && lyricPicker.picking -> Icons.Rounded.Close
                                lyricsShareGlyphVisible -> Icons.Rounded.IosShare
                                else -> Icons.Rounded.MoreHoriz
                            },
                            contentDescription = stringResource(
                                when {
                                    showRevertCue -> Res.string.more
                                    lyricsShareGlyphVisible && lyricPicker.picking -> Res.string.cancel
                                    lyricsShareGlyphVisible -> Res.string.share
                                    else -> Res.string.more
                                },
                            ),
                            onClick = when {
                                showRevertCue -> onOpenMenu
                                lyricsShareGlyphVisible && lyricPicker.picking -> lyricPicker.cancel
                                lyricsShareGlyphVisible -> lyricPicker.beginPicking
                                else -> onOpenMenu
                            },
                            haptic = if (lyricsShareGlyphVisible && !showRevertCue) {
                                Haptic.Select
                            } else {
                                Haptic.Tap
                            },
                            onLongClick = if (!showRevertCue &&
                                !lyricsShareGlyphVisible
                            ) {
                                onOpenMenu
                            } else {
                                null
                            },
                            modifier = Modifier.size(34.dp).menuAnchor(),
                            showDisc = false,
                            iconSize = 22.dp,
                            tint = pillInk,
                        )
                    }
                    }
            }

    }
}
