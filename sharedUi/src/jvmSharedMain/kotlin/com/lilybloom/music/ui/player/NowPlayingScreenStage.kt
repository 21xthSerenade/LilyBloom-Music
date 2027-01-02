package com.lilybloom.music.ui.player

import com.lilybloom.music.playback.ReadOnlyPlaybackPosition
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import com.lilybloom.music.ui.components.VideoThumbnails
import com.lilybloom.music.ui.theme.HideStatusBar
import com.lilybloom.music.ui.theme.rememberScreenOrientation
import com.lilybloom.music.ui.theme.StatusBarIcons
import com.lilybloom.music.ui.theme.rememberArtworkTopBandLuminance
import com.lilybloom.music.ui.theme.topBandScrimAlpha
import com.lilybloom.music.ui.LyricsProviderState
import com.lilybloom.music.ui.haptics.rememberHaptics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.canvas.CanvasSource
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricTimelineMapping
import com.lilybloom.music.data.lyrics.LyricsSource
import com.lilybloom.music.data.settings.PlayerTheme
import com.lilybloom.music.data.model.LikeStatus
import com.lilybloom.music.data.model.QueueEntryIdentity
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.playback.BACK_RESTARTS_AFTER_MS
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.ExperimentalHazeApi

internal class NowPlayingScreenStage(
    val portraitState: NowPlayingPortraitState,
    val disableBlendEffects: Boolean, val videoFullscreen: Boolean,
    val currentMenuOpen: () -> Boolean, val playerOverlays: @Composable () -> Unit,
    val frost: PlayerFrost?, val exitFullscreen: () -> Unit,
    val landscape: Boolean, val frostOff: Boolean,
    val canvasPair: AutoMixCanvasPair, val queueVisit: Int, val queueDragging: Boolean,
    val dockHost: Modifier,
)

@Composable
@OptIn(ExperimentalHazeApi::class)
internal fun rememberNowPlayingScreenStage(
    song: Song, playedBy: String?, isPlaying: Boolean,
    isLoading: Boolean, position: ReadOnlyPlaybackPosition, durationMs: Long,
    audioVersionSwitching: Boolean, showVersionAligning: Boolean,
    versionPending: Boolean, versionPendingIsVideo: Boolean?, qualityUpgraded: Boolean,
    queue: List<Song>, queueIndex: Int, hasPrevious: Boolean,
    hasNext: Boolean, repeatMode: Int, queueRepeatMode: Int,
    queuePresentationPending: Boolean, shuffleEnabled: Boolean, autoplayEnabled: Boolean,
    signedIn: Boolean, accountName: String?, likeStatus: LikeStatus,
    onToggleLike: () -> Unit, onPlayPause: () -> Unit, onNext: () -> Unit, onPrevious: () -> Unit, previousRestarts: () -> Boolean,
    currentPlaybackSong: () -> Song?, onBlockedControl: () -> Unit, onSeek: (Long) -> Unit, onSeekFraction: (Float) -> Unit, onToggleShuffle: () -> Unit, onCycleRepeat: () -> Unit,
    onToggleAutoplay: () -> Unit, onJumpTo: (Int) -> Unit, onRemoveFromQueue: (Int) -> Unit, onMoveInQueue: (Int, Int) -> Unit,
    onQueueDragActiveChange: (Boolean) -> Unit, onClearQueue: () -> Unit, onQueueSongMenu: (Int, Song) -> Unit, onQueueSwipeToQueue: suspend (Int, Song) -> Boolean,
    queueUndoNotice: @Composable (HazeState) -> Unit, onQueueBulkAction: suspend (List<Song>, QueueBulkAction) -> Boolean, onQueueRemoveEntries: suspend (List<QueueEntryIdentity>) -> Unit, onQueueAddAllToPlaylist: (List<Song>) -> Unit,
    queueAutoMixControl: (@Composable (Modifier) -> Unit)?,
    queueMixControl: (@Composable (Modifier) -> Unit)? = null, onOpenMenu: () -> Unit, onOpenAlbum: (String) -> Unit, onOpenArtist: (browseId: String?, name: String) -> Unit,
    onOpenPlaybackSource: () -> Unit, onListenTogether: () -> Unit, lyrics: List<LyricLine>?, lyricsIdentity: String?,
    lyricsTimelineMapping: LyricTimelineMapping, lyricsTranslationState: LyricsTranslationStateHolder?, lyricsSource: LyricsSource?,
    lyricsProviderStates: Map<LyricsSource, LyricsProviderState>, onSelectLyricsProvider: (LyricsSource) -> Unit, lyricsUnavailable: Boolean, lyricsOffsetOpen: Boolean,
    onDismissLyricsOffset: () -> Unit, windowWidth: Dp, windowHeight: Dp,
    menuOpen: () -> Boolean, onLiveCanvasChanged: (Boolean) -> Unit, onArtworkLongPress: () -> Unit,
    onSelectVersion: (Boolean) -> Unit,
): NowPlayingScreenStage {
    val density = LocalDensity.current
    val haptics = rememberHaptics()

    val remoteArt = rememberRemoteArtworkUrl(song)
    val artTopLuminance = rememberArtworkTopBandLuminance(remoteArt, ART_PX)
    val artworkStatusScrimAlpha = topBandScrimAlpha(artTopLuminance)

    StatusBarIcons(dark = false)
    val hideStatusBar by PlayerSettings.hideStatusBar.collectAsStateWithLifecycle()
    HideStatusBar(hideStatusBar)

    val playerHaze = remember { HazeState() }
    val queueHaze = remember { HazeState() }
    val showAudioPipelineState = remember { mutableStateOf(false) }
    var showAudioPipeline by showAudioPipelineState
    val showCastState = remember { mutableStateOf(false) }
    var showCast by showCastState
    val showAudioOutputState = remember { mutableStateOf(false) }
    var showAudioOutput by showAudioOutputState
    val showVideoQualityState = remember { mutableStateOf(false) }
    var showVideoQuality by showVideoQualityState
    val showLyricsProvidersState = remember { mutableStateOf(false) }
    var showLyricsProviders by showLyricsProvidersState
    val openAudioOutput = rememberOutputPicker { showAudioOutput = true }
    val controlsLocked = rememberControlsLocked()
    val showListenTogetherMembersState = remember { mutableStateOf(false) }
    var showListenTogetherMembers by showListenTogetherMembersState
    val openListenTogetherMembers: () -> Unit = { showListenTogetherMembers = true }

    val syncedLyricsEnabled by PlayerSettings.syncedLyrics.collectAsStateWithLifecycle()
    val hideLyricsPreview by PlayerSettings.hideLyricsPreview.collectAsStateWithLifecycle()
    val showPlayerVolume by PlayerSettings.showPlayerVolume.collectAsStateWithLifecycle()
    // Without the volume slider the compact codec line sits under the artist, so the
    // title block needs a third line of height or the codec is clipped by the header.
    val headerHeight = if (showPlayerVolume) HEADER_HEIGHT else HEADER_HEIGHT + 18.dp
    val lyricsOffsetMs by PlayerSettings.lyricsOffsetMs.collectAsStateWithLifecycle()
    val lyricsPlayhead = rememberLyricPlayhead(position, lyricsTimelineMapping)
    val seekToLyric: (Long) -> Unit = { lineTimeMs ->
        onSeek(adjustedLyricsSeekTarget(lineTimeMs, lyricsOffsetMs, lyricsTimelineMapping))
    }
    val hidePlayerHandle by PlayerSettings.hidePlayerHandle.collectAsStateWithLifecycle()
    val disableBlendEffects by PlayerSettings.disableBlendEffects.collectAsStateWithLifecycle()
    val lyricSlotHeight = with(density) {
        MaterialTheme.typography.titleMedium.lineHeight.takeIf { it.isSpecified }?.toDp() ?: 24.dp
    } + 8.dp
    val hideSongStatus by PlayerSettings.hideSongStatus.collectAsStateWithLifecycle()

    val spotifyCanvasAutoHide by PlayerSettings.spotifyCanvasAutoHide.collectAsStateWithLifecycle()
    val mixing by PlayerSettings.smartMixInProgress.collectAsStateWithLifecycle()
    val videoUnavailable by PlayerPlatform.host.musicVideoUnavailable.collectAsStateWithLifecycle()
    val videoMode = showsMusicVideo(song) && song.videoId !in videoUnavailable
    val squareVideo = videoMode && VideoThumbnails.square
    val fullCanvasWindow = playerFillsWindow(windowWidth)
    val fullBleedArt by PlayerSettings.fullBleedArtwork.collectAsStateWithLifecycle()
    val vinylArtwork by PlayerSettings.vinylArtwork.collectAsStateWithLifecycle()
    val vinylBeatPulse by PlayerSettings.vinylBeatPulse.collectAsStateWithLifecycle()
    val vinylRingShine by PlayerSettings.vinylRingShine.collectAsStateWithLifecycle()
    val vinylArtworkGlow by PlayerSettings.vinylArtworkGlow.collectAsStateWithLifecycle()
    val vinylRippleRings by PlayerSettings.vinylRippleRings.collectAsStateWithLifecycle()
    val customArtworkOn by PlayerSettings.customArtworkEnabled.collectAsStateWithLifecycle()
    val customArtworkPath by PlayerSettings.customArtworkPath.collectAsStateWithLifecycle()
    // A custom cover replaces the sleeve in every cover size, so the
    // animated canvas must not paint over it.
    val sessionCanvas = rememberCanvasArtwork(song)
        ?.takeUnless { videoMode || (customArtworkOn && customArtworkPath.isNotBlank()) }
        ?.nowPlayingRendition(fullCanvasWindow)
    val coverEntry = remember(song.videoId, song.queueEntryId, queue, queueIndex) {
        coverOccurrence(song, queue, queueIndex)
    }
    val videoRenderedState = remember(song.videoId, song.isVideo, videoMode) { mutableStateOf(false) }
    var videoRendered by videoRenderedState
    val videoAspectState = PlayerPlatform.host.musicVideoAspect.collectAsStateWithLifecycle()
    val screenOrientation = rememberScreenOrientation()
    var fullscreenRequest by remember { mutableStateOf<VideoFullscreenRequest?>(null) }
    var fullscreenReturnsPortrait by remember { mutableStateOf(false) }
    val sideways = landscapePlayerAvailable(windowWidth, windowHeight)
    val artworkGate = autoMixArtworkGate()
    val canvasPair = rememberAutoMixCanvasPair(coverEntry, queue, isPlaying, sideways, fullCanvasWindow, fullBleedArt, artworkGate)
    val pair = canvasPair.visual?.takeIf { artworkGate.allows(it.generation) && it.contains(coverEntry) }
    val promotedCanvas = canvasPair.promoted?.takeIf { it.incoming == coverEntry && !videoMode }
    val retiringCanvas = pair?.retiringClip?.takeIf { pair.started }
    val canvasRetire = remember { Animatable(0f) }
    LaunchedEffect(retiringCanvas?.url) {
        canvasRetire.snapTo(0f)
        if (retiringCanvas != null) {
            canvasRetire.animateTo(1f, tween(AUTOMIX_CANVAS_RETIRE_MS, easing = FastOutSlowInEasing))
        }
    }
    val canvasRetired by remember { derivedStateOf { canvasRetire.value >= 1f } }
    val canvasRetiring = retiringCanvas != null && !canvasRetired
    val retiringCanvasAlpha: () -> Float = { 1f - canvasRetire.value }
    val canvas = if (pair?.started == true) {
        pair.pinnedClip ?: retiringCanvas.takeIf { canvasRetiring }
    } else promotedCanvas?.incomingClip ?: sessionCanvas
    val staticCanvasMix = pair?.started == true && !pair.liveOutgoing
    val vinylSleeve = vinylArtwork && !videoMode && canvas == null
    val freezeOutgoingCanvas = pair?.liveOutgoing == true && pair.freezeOutgoing
    val incomingFullWindow = !sideways && fullCanvasWindow && pair?.incomingClip?.source == CanvasSource.SPOTIFY
    var wasSideways by remember { mutableStateOf(sideways) }
    LaunchedEffect(sideways) {
        if (wasSideways && !sideways && fullscreenReturnsPortrait) {
            fullscreenRequest = null
            fullscreenReturnsPortrait = false
        }
        wasSideways = sideways
    }
    val fullscreenInPlace = videoFullscreenInPlace(windowWidth, windowHeight)
    // A request from another size class never activates, and the effect retires that
    // exact request so returning cannot revive it.
    val fullscreenRequested = fullscreenRequest.isCurrent(fullscreenInPlace)
    LaunchedEffect(fullscreenInPlace) {
        val request = fullscreenRequest
        if (fullscreenRequest === request) {
            fullscreenRequest = request.keptAfterResize(fullscreenInPlace)
            if (request != null && fullscreenRequest == null) {
                fullscreenReturnsPortrait = false
            }
        }
    }
    var inPlaceFullscreen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(fullscreenInPlace, videoMode) {
        if (!fullscreenInPlace || !videoMode) inPlaceFullscreen = false
        if (!videoMode) {
            fullscreenRequest = null
            fullscreenReturnsPortrait = false
        }
    }
    val videoFullscreen = videoFullscreenActive(
        videoMode = videoMode,
        fullscreenInPlace = fullscreenInPlace,
        inPlaceFullscreen = inPlaceFullscreen,
        fullscreenRequested = fullscreenRequested,
        sideways = sideways,
    )
    val enterFullscreen = {
        if (fullscreenInPlace) {
            inPlaceFullscreen = true
        } else {
            // Classic is already landscape: the corner button only flips the explicit
            // request, and exit stays in Classic.
            fullscreenReturnsPortrait = !sideways
            fullscreenRequest = VideoFullscreenRequest(fullscreenInPlace)
            if (!sideways) screenOrientation.landscape()
        }
    }
    val exitFullscreen = {
        if (fullscreenInPlace) {
            inPlaceFullscreen = false
        } else {
            val returnsPortrait = fullscreenReturnsPortrait
            fullscreenRequest = null
            fullscreenReturnsPortrait = false
            if (returnsPortrait) screenOrientation.portrait()
        }
    }
    val canvasAspectState = remember(canvas?.url) { mutableFloatStateOf(promotedCanvas?.incomingAspect ?: 0f) }
    var canvasAspect by canvasAspectState
    val canvasRenderedState = remember(canvas?.url) { mutableStateOf(promotedCanvas?.incomingReady == true) }
    var canvasSurfaceRendered by canvasRenderedState
    val canvasRendered = canvasSurfaceRendered && !staticCanvasMix
    RememberDisplayedAutoMixCanvas(canvasPair, coverEntry, canvas, canvasRendered)
    val canvasFrameState = remember(coverEntry, remoteArt, canvas?.url) { mutableStateOf<ImageBitmap?>(null) }
    var canvasFrame by canvasFrameState
    val canvasOwnsAmbient = pair?.started != true
    val ambientCanvasKey = canvas?.url?.takeIf { canvasOwnsAmbient }?.let { Triple(coverEntry, remoteArt, it) }
    val spotifyCanvasControlsOpenState = remember(canvas?.url) { mutableStateOf(true) }
    var spotifyCanvasControlsOpen by spotifyCanvasControlsOpenState
    val canvasCover = remember(canvas?.url) { mutableFloatStateOf(if (promotedCanvas?.incomingReady == true) 1f else 0f) }
    val playerTheme by PlayerSettings.playerTheme.collectAsStateWithLifecycle()
    val tintsOffClip = playerTheme != PlayerTheme.SIMPLE
    val meshRefreshMs = MESH_REFRESH_MS.takeIf { tintsOffClip }

    val scrub = rememberPlayerScrub(song.videoId, position, durationMs)
    val shown: () -> Float = { scrub.shown(position.positionMs, durationMs) }
    val pastRestartPoint by remember(position) {
        derivedStateOf { position.positionMs > BACK_RESTARTS_AFTER_MS }
    }
    val panelSetup = rememberNowPlayingPanelSetup(controlsLocked = controlsLocked, song = song)
    val queueOpenState = panelSetup.queueOpenState
    var queueOpen by queueOpenState
    val queueVisitState = panelSetup.queueVisitState
    var queueVisit by queueVisitState
    val queueSelection = panelSetup.queueSelection
    val lyricsOpenState = panelSetup.lyricsOpenState
    var lyricsOpen by lyricsOpenState
    val queueSlide = panelSetup.queueSlide
    val playerPrewarmStage by panelSetup.playerPrewarmStageState
    val lyricsScrollingState = panelSetup.lyricsScrollingState
    var lyricsScrolling by lyricsScrollingState
    val queueScrollingState = panelSetup.queueScrollingState
    var queueScrolling by queueScrollingState
    val panelScrolling = lyricsScrolling || queueScrolling
    val lyricsControlsOpenState = panelSetup.lyricsControlsOpenState
    val karaokeFeature by panelSetup.karaokeFeatureState
    val lyricsControlsTouchesState = panelSetup.lyricsControlsTouchesState
    var lyricsControlsTouches by lyricsControlsTouchesState
    val queueControlsOpenState = panelSetup.queueControlsOpenState
    val queuePaneMountedState = panelSetup.queuePaneMountedState
    val playerDeckReveal = panelSetup.playerDeckReveal
    val playerDeckSettledOpen by panelSetup.playerDeckSettledOpenState
    val openLyrics = panelSetup.openLyrics
    val closeLyrics = panelSetup.closeLyrics
    val toggleLyrics = panelSetup.toggleLyrics
    val toggleQueue = panelSetup.toggleQueue
    val lyricsSetup = rememberNowPlayingLyricsSetup(
        song = song, lyricsIdentity = lyricsIdentity, lyrics = lyrics, lyricsSource = lyricsSource,
        lyricsUnavailable = lyricsUnavailable, haptics = haptics,
        lyricsTranslationState = lyricsTranslationState, menuOpen = menuOpen,
        lyricsOffsetOpen = lyricsOffsetOpen, showAudioPipelineState = showAudioPipelineState,
        showCastState = showCastState, showAudioOutputState = showAudioOutputState,
        showVideoQualityState = showVideoQualityState,
        showLyricsProvidersState = showLyricsProvidersState,
        showListenTogetherMembersState = showListenTogetherMembersState, remoteArt = remoteArt,
        lyricsOpen = lyricsOpen, qualityUpgraded = qualityUpgraded,
        fullscreenInPlace = fullscreenInPlace, videoFullscreen = videoFullscreen, sideways = sideways,
        videoMode = videoMode, fullscreenRequested = fullscreenRequested,
        exitFullscreen = exitFullscreen, lyricsOpenState = lyricsOpenState, closeLyrics = closeLyrics,
        queueOpenState = queueOpenState, queueSelection = queueSelection,
        onDismissLyricsOffset = onDismissLyricsOffset,
    )
    val lyricsLoadingText = lyricsSetup.lyricsLoadingText
    val lyricsTranslation = lyricsSetup.lyricsTranslation
    val lyricsShareState = lyricsSetup.lyricsShareState
    var lyricsShare by lyricsShareState
    val backdropLayer = lyricsSetup.backdropLayer
    val currentMenuOpen by lyricsSetup.currentMenuOpenState
    val overlayOpen = lyricsSetup.overlayOpen
    val lyricsShareEnabled = lyricsSetup.lyricsShareEnabled
    val lyricPicker = lyricsSetup.lyricPicker
    val showRevertCue by lyricsSetup.showRevertCueState

    val queueVinylSetup = rememberNowPlayingQueueVinylSetup(
        queueOpen = queueOpen, queueSlide = queueSlide, density = density, song = song,
        isPlaying = isPlaying, vinylSleeve = vinylSleeve, vinylBeatPulse = vinylBeatPulse,
        vinylRingShine = vinylRingShine, vinylRippleRings = vinylRippleRings,
    )
    val queueDraggingState = queueVinylSetup.queueDraggingState
    var queueDragging by queueDraggingState
    val queueReleasedState = queueVinylSetup.queueReleasedState
    var queueReleased by queueReleasedState
    val swipeThreshold = queueVinylSetup.swipeThreshold
    val infoTransition = queueVinylSetup.infoTransition
    val swipeSettle = queueVinylSetup.swipeSettle
    val setSwipeOffset = queueVinylSetup.setSwipeOffset
    val artScale by queueVinylSetup.artScaleState
    val vinylRotation = queueVinylSetup.vinylRotation
    val vinylPulse = queueVinylSetup.vinylPulse
    val vinylShineAngle = queueVinylSetup.vinylShineAngle
    val vinylRipplePhase = queueVinylSetup.vinylRipplePhase
    val vinylRippleAlpha by queueVinylSetup.vinylRippleAlphaState
    val collapseState = rememberNowPlayingCollapse(
        lyricsOpen = lyricsOpen, queueOpen = queueOpen, queueDragging = queueDragging,
        queueSlide = queueSlide, lyricsControlsOpenState = lyricsControlsOpenState, lyricsControlsTouches = lyricsControlsTouches,
        scrub = scrub,
    )
    val p = collapseState.p
    val collapseStarted = collapseState.collapseStarted
    val collapseAtRest = collapseState.collapseAtRest
    val collapsePastSettling = collapseState.collapsePastSettling
    val collapsePastHalf = collapseState.collapsePastHalf
    val collapseAlmostDone = collapseState.collapseAlmostDone
    val collapseDone = collapseState.collapseDone
    val queueShowing = collapseState.queueShowing
    val panelFade = collapseState.panelFade
    val heroState = rememberNowPlayingHero(
        canvas = canvas, windowWidth = windowWidth, videoMode = videoMode,
        vinylSleeve = vinylSleeve, fullBleedArt = fullBleedArt, song = song,
        remoteArt = remoteArt, coverEntry = coverEntry, artworkGate = artworkGate,
        pair = pair, collapsePastHalf = collapsePastHalf, canvasRendered = canvasRendered,
        lyricsOpen = lyricsOpen, queueOpen = queueOpen, collapseDone = collapseDone,
        spotifyCanvasControlsOpenState = spotifyCanvasControlsOpenState, spotifyCanvasAutoHide = spotifyCanvasAutoHide, isPlaying = isPlaying,
        scrub = scrub, mixing = mixing, canvasAspect = canvasAspect,
        density = density, canvasRenderedState = canvasRenderedState,
    )
    val heroMode = heroState.heroMode
    val art = heroState.art
    val autoMixFrames = heroState.autoMixFrames
    val heroIncomingStill = heroState.heroIncomingStill
    val coverLoaded = heroState.coverLoaded
    val heroClip = heroState.heroClip
    val spotifyCanvasFullscreen = heroState.spotifyCanvasFullscreen
    val spotifyCanvasPresentation = heroState.spotifyCanvasPresentation
    val heroClipMounted = heroState.heroClipMounted
    val clipFullscreen = heroState.clipFullscreen
    val clipPortrait = heroState.clipPortrait
    val heroT = heroState.heroT
    val spotifyChromeAlpha = heroState.spotifyChromeAlpha
    val heroHeightState = heroState.heroHeightState
    val playerBoundsState = heroState.playerBoundsState
    val expandedSquareState = heroState.expandedSquareState
    val canvasBottom = heroState.canvasBottom
    val clipBottom = heroState.clipBottom
    val clipFadeFraction = heroState.clipFadeFraction
    val statusBarTop = heroState.statusBarTop
    val topStrip = heroState.topStrip
    val dismissBandTopState = heroState.dismissBandTopState
    val dismissBandBottomState = heroState.dismissBandBottomState
    val dismissBandSpaceState = heroState.dismissBandSpaceState

    val gestureState = rememberNowPlayingGestures(
        playedBy = playedBy, onListenTogether = onListenTogether, song = song,
        queueOpenState = queueOpenState, queueVisitState = queueVisitState, closeLyrics = closeLyrics,
        onOpenPlaybackSource = onOpenPlaybackSource, infoTransition = infoTransition, queue = queue,
        queueIndex = queueIndex, hasNext = hasNext, controlsLocked = controlsLocked,
        previousRestarts = previousRestarts, swipeThreshold = swipeThreshold, onBlockedControl = onBlockedControl,
        haptics = haptics, currentPlaybackSong = currentPlaybackSong, onNext = onNext,
        onPrevious = onPrevious, showAudioPipeline = showAudioPipeline, showCast = showCast,
        panelScrolling = panelScrolling, setSwipeOffset = setSwipeOffset, onArtworkLongPress = onArtworkLongPress,
    )
    val openPlaybackOrigin = gestureState.openPlaybackOrigin
    val skipSwipeGesture = gestureState.skipSwipeGesture
    val artworkLongPressGesture = gestureState.artworkLongPressGesture

    val actionsSetup = rememberNowPlayingActionsSetup(
        controlsLocked = controlsLocked, scrub = scrub, haptics = haptics, onSeekFraction = onSeekFraction,
        shuffleEnabled = shuffleEnabled, repeatMode = repeatMode, autoplayEnabled = autoplayEnabled,
        onToggleShuffle = onToggleShuffle, onCycleRepeat = onCycleRepeat, onToggleAutoplay = onToggleAutoplay,
        queueAutoMixControl = queueAutoMixControl, queueMixControl = queueMixControl, queueOpen = queueOpen, lyricsOpen = lyricsOpen,
        toggleLyrics = toggleLyrics, toggleQueue = toggleQueue, openAudioOutput = openAudioOutput,
        onListenTogether = onListenTogether, openListenTogetherMembers = openListenTogetherMembers,
        sideways = sideways, fullscreenInPlace = fullscreenInPlace, accountName = accountName,
        playerHaze = playerHaze, showVideoQualityState = showVideoQualityState,
        showAudioOutputState = showAudioOutputState, showAudioPipelineState = showAudioPipelineState,
        showCastState = showCastState, showLyricsProvidersState = showLyricsProvidersState,
        lyricsSource = lyricsSource, lyricsProviderStates = lyricsProviderStates,
        onSelectLyricsProvider = onSelectLyricsProvider, isPlaying = isPlaying,
        showListenTogetherMembersState = showListenTogetherMembersState,
        lyricsOffsetOpen = lyricsOffsetOpen, onDismissLyricsOffset = onDismissLyricsOffset,
        lyricsShareState = lyricsShareState,
    )
    val onScrub = actionsSetup.onScrub
    val onScrubFinished = actionsSetup.onScrubFinished
    val queuePlaybackControls = actionsSetup.queuePlaybackControls
    val playerActions = actionsSetup.playerActions
    val playerOverlays = actionsSetup.playerOverlays

    val blurState = rememberNowPlayingBlur(
        sideways = sideways, windowWidth = windowWidth, coverEntry = coverEntry,
        remoteArt = remoteArt, artworkGate = artworkGate, playerTheme = playerTheme,
        lyricsOpen = lyricsOpen, queueOpen = queueOpen, playerPrewarmStage = playerPrewarmStage,
    )
    val landscape = blurState.landscape
    val tabletArtworkBackdrop = blurState.tabletArtworkBackdrop
    val ambient = blurState.ambient
    val blurAvailable = blurState.blurAvailable
    val fullArtworkBlurContent = blurState.fullArtworkBlurContent

    val dockState = rememberNowPlayingDock(
        heroIncomingStill = heroIncomingStill,
        canvas = canvas, clipFullscreen = clipFullscreen, pair = pair,
        canvasPair = canvasPair, collapseStarted = collapseStarted, lyricsOpen = lyricsOpen,
        queueOpen = queueOpen, queueDragging = queueDragging, queueSlide = queueSlide,
        overlayOpen = overlayOpen, heroMode = heroMode, heroHeightState = heroHeightState,
        incomingFullWindow = incomingFullWindow, expandedSquareState = expandedSquareState, autoMixFrames = autoMixFrames,
        canvasRetiring = canvasRetiring, promotedCanvas = promotedCanvas, density = density,
        p = p, collapseDone = collapseDone, canvasRendered = canvasRendered,
        playerBoundsState = playerBoundsState,
    )
    val dock = dockState.dock
    val dockFrame = dockState.dockFrame
    val dockT = dockState.dockT
    val docking = dockState.docking
    val dockMoving = dockState.dockMoving
    val dockFade = dockState.dockFade
    val clipTransitionAlpha = dockState.clipTransitionAlpha
    val still = dockState.still
    val stillMoving = dockState.stillMoving
    val gestureArtwork = dockState.gestureArtwork
    val gesturePair = dockState.gesturePair
    val captureStandby = dockState.captureStandby
    val retainGestureStill = dockState.retainGestureStill
    val staticHeroUnderlay = dockState.staticHeroUnderlay
    val stillTakesOver = dockState.stillTakesOver
    val stillBottomPx = dockState.stillBottomPx
    val sleeveStillBottomPx = dockState.sleeveStillBottomPx
    val stillFadeFraction = dockState.stillFadeFraction
    val stillAtMount = dockState.stillAtMount
    val onStillCaptured = dockState.onStillCaptured
    val onClipResumed = dockState.onClipResumed
    val sleeveLayer = dockState.sleeveLayer
    val dockHost = dockState.dockHost

    val reportLiveCanvas by rememberUpdatedState(onLiveCanvasChanged)
    LaunchedEffect(spotifyCanvasPresentation) { reportLiveCanvas(spotifyCanvasPresentation) }
    DisposableEffect(Unit) { onDispose { reportLiveCanvas(false) } }
    val frostOff by PlayerSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val frost = if (frostOff) null else PlayerPlatform.host.rememberPlayerFrost()
    return NowPlayingScreenStage(
        portraitState = NowPlayingPortraitState(
            song = song, playedBy = playedBy, isPlaying = isPlaying, isLoading = isLoading,
            position = position, durationMs = durationMs, audioVersionSwitching = audioVersionSwitching, showVersionAligning = showVersionAligning,
            versionPending = versionPending, versionPendingIsVideo = versionPendingIsVideo,
            queue = queue, queueIndex = queueIndex, hasPrevious = hasPrevious, hasNext = hasNext,
            repeatMode = repeatMode, queueRepeatMode = queueRepeatMode, queuePresentationPending = queuePresentationPending, shuffleEnabled = shuffleEnabled,
            autoplayEnabled = autoplayEnabled, signedIn = signedIn, likeStatus = likeStatus, onToggleLike = onToggleLike,
            onPlayPause = onPlayPause, onNext = onNext, onPrevious = onPrevious, onSeek = onSeek,
            onToggleShuffle = onToggleShuffle, onCycleRepeat = onCycleRepeat, onJumpTo = onJumpTo, onRemoveFromQueue = onRemoveFromQueue,
            onMoveInQueue = onMoveInQueue, onQueueDragActiveChange = onQueueDragActiveChange, onClearQueue = onClearQueue, onQueueSongMenu = onQueueSongMenu,
            onQueueSwipeToQueue = onQueueSwipeToQueue, queueUndoNotice = queueUndoNotice, onQueueBulkAction = onQueueBulkAction, onQueueRemoveEntries = onQueueRemoveEntries,
            onQueueAddAllToPlaylist = onQueueAddAllToPlaylist, onOpenMenu = onOpenMenu, onOpenAlbum = onOpenAlbum, onOpenArtist = onOpenArtist,
            lyrics = lyrics, lyricsUnavailable = lyricsUnavailable, lyricsOffsetOpen = lyricsOffsetOpen, density = density,
            haptics = haptics, remoteArt = remoteArt, artworkStatusScrimAlpha = artworkStatusScrimAlpha, playerHaze = playerHaze,
            queueHaze = queueHaze, showAudioPipeline = showAudioPipeline, showCast = showCast, showAudioOutput = showAudioOutput,
            showVideoQualityState = showVideoQualityState, showLyricsProvidersState = showLyricsProvidersState, controlsLocked = controlsLocked, syncedLyricsEnabled = syncedLyricsEnabled,
            hideLyricsPreview = hideLyricsPreview, showPlayerVolume = showPlayerVolume, headerHeight = headerHeight, lyricsPlayhead = lyricsPlayhead,
            seekToLyric = seekToLyric, hidePlayerHandle = hidePlayerHandle, lyricSlotHeight = lyricSlotHeight, hideSongStatus = hideSongStatus,
            mixing = mixing, videoMode = videoMode, squareVideo = squareVideo, fullCanvasWindow = fullCanvasWindow,
            fullBleedArt = fullBleedArt, vinylRingShine = vinylRingShine, vinylArtworkGlow = vinylArtworkGlow, vinylRippleRings = vinylRippleRings,
            coverEntry = coverEntry, videoRenderedState = videoRenderedState, videoAspectState = videoAspectState, pair = pair,
            retiringCanvas = retiringCanvas, canvasRetire = canvasRetire, canvasRetiring = canvasRetiring, retiringCanvasAlpha = retiringCanvasAlpha,
            canvas = canvas, staticCanvasMix = staticCanvasMix, vinylSleeve = vinylSleeve, freezeOutgoingCanvas = freezeOutgoingCanvas,
            incomingFullWindow = incomingFullWindow, enterFullscreen = enterFullscreen, canvasAspectState = canvasAspectState, canvasRenderedState = canvasRenderedState,
            canvasRendered = canvasRendered, canvasFrameState = canvasFrameState, canvasOwnsAmbient = canvasOwnsAmbient, ambientCanvasKey = ambientCanvasKey,
            spotifyCanvasControlsOpenState = spotifyCanvasControlsOpenState, canvasCover = canvasCover, playerTheme = playerTheme, tintsOffClip = tintsOffClip,
            meshRefreshMs = meshRefreshMs, scrub = scrub, shown = shown, pastRestartPoint = pastRestartPoint,
            queueOpenState = queueOpenState, queueVisitState = queueVisitState, queueSelection = queueSelection, lyricsOpen = lyricsOpen,
            queueSlide = queueSlide, playerPrewarmStage = playerPrewarmStage, lyricsScrollingState = lyricsScrollingState, queueScrollingState = queueScrollingState,
            panelScrolling = panelScrolling, lyricsControlsOpenState = lyricsControlsOpenState, karaokeFeature = karaokeFeature, lyricsControlsTouchesState = lyricsControlsTouchesState,
            queueControlsOpenState = queueControlsOpenState, queuePaneMountedState = queuePaneMountedState, playerDeckReveal = playerDeckReveal, playerDeckSettledOpen = playerDeckSettledOpen,
            openLyrics = openLyrics, closeLyrics = closeLyrics, lyricsLoadingText = lyricsLoadingText, lyricsTranslation = lyricsTranslation,
            lyricsShare = lyricsShare, backdropLayer = backdropLayer, overlayOpen = overlayOpen, lyricsShareEnabled = lyricsShareEnabled,
            lyricPicker = lyricPicker, showRevertCue = showRevertCue, queueDraggingState = queueDraggingState, queueReleasedState = queueReleasedState,
            infoTransition = infoTransition, swipeSettle = swipeSettle, artScale = artScale, vinylRotation = vinylRotation,
            vinylPulse = vinylPulse, vinylShineAngle = vinylShineAngle, vinylRipplePhase = vinylRipplePhase, vinylRippleAlpha = vinylRippleAlpha,
            p = p, collapseStarted = collapseStarted, collapseAtRest = collapseAtRest, collapsePastSettling = collapsePastSettling,
            collapsePastHalf = collapsePastHalf, collapseAlmostDone = collapseAlmostDone, collapseDone = collapseDone, queueShowing = queueShowing,
            panelFade = panelFade, heroMode = heroMode, art = art, autoMixFrames = autoMixFrames,
            heroIncomingStill = heroIncomingStill, coverLoaded = coverLoaded, heroClip = heroClip, spotifyCanvasFullscreen = spotifyCanvasFullscreen,
            spotifyCanvasPresentation = spotifyCanvasPresentation, heroClipMounted = heroClipMounted, clipFullscreen = clipFullscreen, clipPortrait = clipPortrait,
            heroT = heroT, spotifyChromeAlpha = spotifyChromeAlpha, heroHeightState = heroHeightState, playerBoundsState = playerBoundsState,
            expandedSquareState = expandedSquareState, canvasBottom = canvasBottom, clipBottom = clipBottom, clipFadeFraction = clipFadeFraction,
            statusBarTop = statusBarTop, topStrip = topStrip, dismissBandTopState = dismissBandTopState, dismissBandBottomState = dismissBandBottomState,
            dismissBandSpaceState = dismissBandSpaceState, openPlaybackOrigin = openPlaybackOrigin, skipSwipeGesture = skipSwipeGesture, artworkLongPressGesture = artworkLongPressGesture,
            onArtworkLongPress = onArtworkLongPress, onSelectVersion = onSelectVersion,
            onScrub = onScrub, onScrubFinished = onScrubFinished, queuePlaybackControls = queuePlaybackControls, playerActions = playerActions,
            tabletArtworkBackdrop = tabletArtworkBackdrop, ambient = ambient, blurAvailable = blurAvailable, fullArtworkBlurContent = fullArtworkBlurContent,
            dock = dock, dockFrame = dockFrame, dockT = dockT, docking = docking,
            dockMoving = dockMoving, dockFade = dockFade, clipTransitionAlpha = clipTransitionAlpha, still = still,
            stillMoving = stillMoving, gestureArtwork = gestureArtwork, gesturePair = gesturePair, captureStandby = captureStandby,
            retainGestureStill = retainGestureStill, staticHeroUnderlay = staticHeroUnderlay, stillTakesOver = stillTakesOver, stillBottomPx = stillBottomPx,
            sleeveStillBottomPx = sleeveStillBottomPx, stillFadeFraction = stillFadeFraction, stillAtMount = stillAtMount, onStillCaptured = onStillCaptured,
            onClipResumed = onClipResumed, sleeveLayer = sleeveLayer, frostOff = frostOff,
        ),
        disableBlendEffects = disableBlendEffects, videoFullscreen = videoFullscreen,
        currentMenuOpen = currentMenuOpen, playerOverlays = playerOverlays,
        frost = frost, exitFullscreen = exitFullscreen,
        landscape = landscape, frostOff = frostOff,
        canvasPair = canvasPair, queueVisit = queueVisit, queueDragging = queueDragging,
        dockHost = dockHost,
    )
}

