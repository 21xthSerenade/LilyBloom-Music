package com.lilybloom.music.ui.player

import com.lilybloom.music.playback.ReadOnlyPlaybackPosition
import com.lilybloom.music.sharedui.resources.*
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.animation.core.Animatable
import kotlinx.coroutines.launch
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.delay
import kotlin.math.abs
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringArrayResource
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.rememberGraphicsLayer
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
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.ui.haptics.rememberHaptics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.canvas.CanvasSource
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricTimelineMapping
import com.lilybloom.music.data.lyrics.LyricsSource
import com.lilybloom.music.data.settings.LastPlayerScreen
import com.lilybloom.music.data.settings.PlayerTheme
import com.lilybloom.music.data.model.LikeStatus
import com.lilybloom.music.data.model.QueueEntryIdentity
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.playback.BACK_RESTARTS_AFTER_MS
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import kotlin.math.roundToInt


/** Apple Music's Now Playing, closely: artwork that shrinks when paused. */
@Composable
@OptIn(ExperimentalHazeApi::class, ExperimentalHazeMaterialsApi::class)
fun NowPlayingScreen(
    song: Song,
    /** Who selected this track in the active Listen Together session. */
    playedBy: String? = null,
    isPlaying: Boolean,
    isLoading: Boolean,
    /** The playhead, read only where it is drawn — never here. */
    position: ReadOnlyPlaybackPosition,
    durationMs: Long,
    /** A version switch (video vs audio-only), triggered from the player's menu. */
    audioVersionSwitching: Boolean,
    /** False when Glass Stage owns the switch; its cue stays there. */
    showVersionAligning: Boolean = true,
    /** The player has just swapped this item to a higher-quality source. */
    qualityUpgraded: Boolean,
    queue: List<Song>,
    queueIndex: Int,
    hasPrevious: Boolean,
    hasNext: Boolean,
    repeatMode: Int,
    queueRepeatMode: Int = repeatMode,
    queuePresentationPending: Boolean = false,
    shuffleEnabled: Boolean,
    autoplayEnabled: Boolean,
    signedIn: Boolean,
    accountName: String?,
    likeStatus: LikeStatus,
    onToggleLike: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    /** The live transport decision, including the receiver's position when casting. */
    previousRestarts: () -> Boolean,
    /** Read at dispatch so automatic advance cannot turn one swipe into two skips. */
    currentPlaybackSong: () -> Song?,
    /** A control the host has taken away was reached for anyway. */
    onBlockedControl: () -> Unit,
    onSeek: (Long) -> Unit,
    /** Seek to a fraction of the track, for the scrubber. */
    onSeekFraction: (Float) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleAutoplay: () -> Unit,
    onJumpTo: (Int) -> Unit,
    onRemoveFromQueue: (Int) -> Unit,
    onMoveInQueue: (Int, Int) -> Unit,
    /** A queue row started or stopped being dragged. */
    onQueueDragActiveChange: (Boolean) -> Unit = {},
    onClearQueue: () -> Unit,
    onQueueSongMenu: (Int, Song) -> Unit = { _, _ -> },
    onQueueSwipeToQueue: suspend (Int, Song) -> Boolean = { _, _ -> false },
    queueUndoNotice: @Composable (HazeState) -> Unit = {},
    onQueueBulkAction: suspend (List<Song>, QueueBulkAction) -> Boolean = { _, _ -> false },
    onQueueRemoveEntries: suspend (List<QueueEntryIdentity>) -> Unit = {},
    onQueueAddAllToPlaylist: (List<Song>) -> Unit = {},
    /** The platform's Settings-backed AutoMix control, sized by the queue row. */
    queueAutoMixControl: (@Composable (Modifier) -> Unit)? = null,
    onOpenMenu: () -> Unit,
    onOpenAlbum: (String) -> Unit,
    /** Opens an artist's page. */
    onOpenArtist: (browseId: String?, name: String) -> Unit,
    /** Return to the queue-level page named by the caption above the player. */
    onOpenPlaybackSource: () -> Unit,
    /** Open Listen Together, from the party half of the output capsule. */
    onListenTogether: () -> Unit,
    lyrics: List<LyricLine>?,
    /** Lyric document identity; Audio/Video swaps keep the same one. */
    lyricsIdentity: String? = null,
    /** How the playing cut's clock reads on the lyric document's timeline. */
    lyricsTimelineMapping: LyricTimelineMapping = LyricTimelineMapping.Identity,
    /** Portrait-local sub-lyrics state, retained across Glass Stage. */
    lyricsTranslationState: LyricsTranslationStateHolder? = null,
    lyricsSource: LyricsSource?,
    lyricsProviderStates: Map<LyricsSource, LyricsProviderState>,
    onSelectLyricsProvider: (LyricsSource) -> Unit,
    lyricsUnavailable: Boolean,
    lyricsOffsetOpen: Boolean,
    onDismissLyricsOffset: () -> Unit,
    /** The width of the window the player is in — see [fullBleedArtworkAvailable]. */
    windowWidth: Dp,
    /** The window's height, alongside [windowWidth]. */
    windowHeight: Dp,
    /** Whether the host's ⋯ menu is up over the player. */
    menuOpen: () -> Boolean = { false },
    /** Whether a full-screen Spotify Canvas is the player's picture. */
    onLiveCanvasChanged: (Boolean) -> Unit = {},
    onArtworkLongPress: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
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
    val sessionCanvas = rememberCanvasArtwork(song)?.takeUnless { videoMode }
        ?.nowPlayingRendition(fullCanvasWindow)
    val coverEntry = remember(song.videoId, song.queueEntryId, queue, queueIndex) {
        coverOccurrence(song, queue, queueIndex)
    }
    val videoRenderedState = remember(song.videoId, song.isVideo, videoMode) { mutableStateOf(false) }
    var videoRendered by videoRenderedState
    val videoAspectState = PlayerPlatform.host.musicVideoAspect.collectAsStateWithLifecycle()
    val screenOrientation = rememberScreenOrientation()
    var fullscreenRequested by remember { mutableStateOf(false) }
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
    LaunchedEffect(sideways) { if (!sideways) fullscreenRequested = false }
    val fullscreenInPlace = videoFullscreenInPlace(windowWidth, windowHeight)
    var inPlaceFullscreen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(fullscreenInPlace, videoMode) {
        if (!fullscreenInPlace || !videoMode) inPlaceFullscreen = false
    }
    val videoFullscreen = videoMode && if (fullscreenInPlace) inPlaceFullscreen else sideways
    val enterFullscreen = {
        if (fullscreenInPlace) {
            inPlaceFullscreen = true
        } else {
            fullscreenRequested = true
            screenOrientation.landscape()
        }
    }
    val exitFullscreen = {
        if (fullscreenInPlace) {
            inPlaceFullscreen = false
        } else {
            fullscreenRequested = false
            screenOrientation.portrait()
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
    val restoredPlayerScreen = remember { PlayerSettings.lastPlayerScreen.value }
    val queueOpenState = remember {
        mutableStateOf(restoredPlayerScreen == LastPlayerScreen.QUEUE)
    }
    var queueOpen by queueOpenState
    val queueVisitState = remember { mutableIntStateOf(0) }
    var queueVisit by queueVisitState
    val queueSelection = remember { QueueSelectionState() }
    LaunchedEffect(queueOpen, controlsLocked) {
        if (!queueOpen || controlsLocked) queueSelection.clear()
    }
    val lyricsOpenState = remember {
        mutableStateOf(restoredPlayerScreen == LastPlayerScreen.LYRICS)
    }
    var lyricsOpen by lyricsOpenState
    val queueSlide = remember { mutableFloatStateOf(0f) }
    var playerPrewarmStage by remember(song.videoId) { mutableIntStateOf(0) }
    LaunchedEffect(song.videoId) {
        delay(1_100)
        playerPrewarmStage = 1
        delay(700)
        playerPrewarmStage = 2
        delay(700)
        playerPrewarmStage = 3
    }
    // Whether the lyrics or queue list is actively mid-scroll. The player's own swipe gestures —
    // skip-by-drag and the dismiss band — are suppressed for as long as either is true.
    val lyricsScrollingState = remember { mutableStateOf(false) }
    var lyricsScrolling by lyricsScrollingState
    val queueScrollingState = remember { mutableStateOf(false) }
    var queueScrolling by queueScrollingState
    LaunchedEffect(lyricsOpen) { if (!lyricsOpen) lyricsScrolling = false }
    LaunchedEffect(queueOpen) { if (!queueOpen) queueScrolling = false }
    val panelScrolling = lyricsScrolling || queueScrolling
    val lyricsControlsOpenState = remember {
        mutableStateOf(restoredPlayerScreen == LastPlayerScreen.LYRICS)
    }
    var lyricsControlsOpen by lyricsControlsOpenState
    val karaokeFeature by PlayerSettings.karaokeFeature.collectAsStateWithLifecycle()
    val lyricsControlsTouchesState = remember { mutableIntStateOf(0) }
    var lyricsControlsTouches by lyricsControlsTouchesState
    val queueControlsOpenState = remember { mutableStateOf(true) }
    var queueControlsOpen by queueControlsOpenState
    val queuePaneMountedState = remember { mutableStateOf(false) }
    var queuePaneMounted by queuePaneMountedState
    LaunchedEffect(queueSelection.active) {
        if (queueSelection.active) queueControlsOpen = false
    }
    val playerDeckReveal = remember { Animatable(1f) }
    val playerDeckSettledOpen by remember(playerDeckReveal) {
        derivedStateOf { playerDeckReveal.value >= 0.999f }
    }
    LaunchedEffect(lyricsOpen, queueOpen) {
        PlayerSettings.setLastPlayerScreen(
            when {
                lyricsOpen -> LastPlayerScreen.LYRICS
                queueOpen -> LastPlayerScreen.QUEUE
                else -> LastPlayerScreen.MAIN
            },
        )
        if (queueOpen) queueControlsOpen = true
    }
    val openLyrics: () -> Unit = {
        lyricsControlsOpen = true
        lyricsOpen = true
        queueOpen = false
    }
    val closeLyrics: () -> Unit = {
        lyricsControlsOpen = false
        lyricsOpen = false
    }
    val toggleLyrics: () -> Unit = {
        if (lyricsOpen) closeLyrics() else openLyrics()
    }
    val toggleQueue: () -> Unit = {
        val opening = !queueOpen
        if (opening && lyricsOpen) queueSlide.floatValue = 1f
        if (opening) {
            queueVisit++
            queueControlsOpen = true
        }
        queueOpen = opening
        if (opening) closeLyrics()
    }
    val lyricsLoadingLines = stringArrayResource(Res.array.lyrics_loading_lines)
    val lyricsLoadingText = remember(song.videoId) { lyricsLoadingLines.random() }
    val lyricsTranslation = rememberLyricsTranslation(
        trackId = lyricsIdentity ?: song.videoId,
        lyrics = lyrics,
        lyricsSource = lyricsSource,
        lyricsUnavailable = lyricsUnavailable,
        loadingText = lyricsLoadingText,
        haptics = haptics,
        stateHolder = lyricsTranslationState,
    )
    val lyricsShareState = remember { mutableStateOf<LyricsShareRequest?>(null) }
    var lyricsShare by lyricsShareState
    val backdropLayer = rememberGraphicsLayer()
    val shareScope = rememberCoroutineScope()
    val currentMenuOpen by rememberUpdatedState(menuOpen)
    val currentLyricsOffsetOpen by rememberUpdatedState(lyricsOffsetOpen)
    val overlayOpen = remember {
        derivedStateOf {
            currentMenuOpen() || showAudioPipeline || showCast || showAudioOutput || showVideoQuality ||
                showLyricsProviders || showListenTogetherMembers || lyricsShare != null || currentLyricsOffsetOpen
        }
    }
    val lyricsShareEnabled = lyricsShareAvailable
    val lyricPicker = rememberLyricsPicker(
        song = song,
        lines = lyrics,
        subLines = lyricsTranslation.subLines,
        artworkUrl = remoteArt,
        haptics = haptics,
        onCard = { request ->
            shareScope.launch {
                val backdrop = runCatching { backdropLayer.toImageBitmap() }.getOrNull()
                lyricsShare = request.copy(backdrop = backdrop)
            }
        },
    )
    LaunchedEffect(lyricsOpen) {
        if (!lyricsOpen && lyricPicker.picking) lyricPicker.cancel()
    }
    var showRevertCue by remember(song.videoId) { mutableStateOf(false) }
    LaunchedEffect(song.videoId, qualityUpgraded) {
        if (!qualityUpgraded) {
            showRevertCue = false
            return@LaunchedEffect
        }
        showRevertCue = true
        delay(REVERT_CUE_MS)
        showRevertCue = false
    }

    KeepScreenOn(enabled = lyricsOpen)

    NowPlayingBackHandlers(
        fullscreenInPlace = fullscreenInPlace, videoFullscreen = videoFullscreen, sideways = sideways,
        videoMode = videoMode, fullscreenRequested = fullscreenRequested, exitFullscreen = exitFullscreen,
        lyricsOpenState = lyricsOpenState, closeLyrics = closeLyrics, queueOpenState = queueOpenState,
        queueSelection = queueSelection, showAudioOutputState = showAudioOutputState, showVideoQualityState = showVideoQualityState,
        showLyricsProvidersState = showLyricsProvidersState, showListenTogetherMembersState = showListenTogetherMembersState, showAudioPipelineState = showAudioPipelineState,
        showCastState = showCastState, lyricsOffsetOpen = lyricsOffsetOpen, onDismissLyricsOffset = onDismissLyricsOffset,
        lyricsShareState = lyricsShareState, lyricPicker = lyricPicker,
    )

    val queueDraggingState = remember { mutableStateOf(false) }
    var queueDragging by queueDraggingState
    val queueReleasedState = remember { mutableIntStateOf(0) }
    var queueReleased by queueReleasedState
    LaunchedEffect(queueOpen, queueDragging, queueReleased) {
        if (queueDragging) return@LaunchedEffect
        val target = if (queueOpen) 1f else 0f
        val from = queueSlide.floatValue
        if (from == target) return@LaunchedEffect
        animate(
            initialValue = from,
            targetValue = target,
            animationSpec = tween(
                durationMillis = (QUEUE_TRAVEL_MS * abs(target - from)).roundToInt(),
                easing = FastOutSlowInEasing,
            ),
        ) { value, _ -> queueSlide.floatValue = value }
    }

    val swipeThreshold = with(density) { 72.dp.toPx() }
    val infoScope = rememberCoroutineScope()
    val infoTransition = remember(infoScope) { SongInfoTransition(infoScope) }
    SideEffect { infoTransition.observe(song) }
    DisposableEffect(infoTransition) { onDispose { infoTransition.clear() } }
    val swipeSettleState = rememberNowPlayingSwipeSettle()
    val swipeSettle = swipeSettleState.settle
    val setSwipeOffset = swipeSettleState.setOffset

    val artScale by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0.86f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessLow,
        ),
        label = "artScale",
    )

    val vinylMotion = rememberNowPlayingVinylMotion(
        vinylSleeve = vinylSleeve,
        isPlaying = isPlaying,
        vinylBeatPulse = vinylBeatPulse,
        vinylRingShine = vinylRingShine,
        vinylRippleRings = vinylRippleRings,
    )
    val vinylRotation = vinylMotion.rotation
    val vinylPulse = vinylMotion.pulse
    val vinylShineAngle = vinylMotion.shineAngle
    val vinylRipplePhase = vinylMotion.ripplePhase
    val vinylRippleAlpha by vinylMotion.rippleAlpha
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

    val scrubControlsLocked = rememberUpdatedState(controlsLocked)
    val onScrub: (Float) -> Unit = { fraction ->
        if (!scrubControlsLocked.value) PlayerPlatform.host.onAutoMixScrubIntent()
        scrub.drag(fraction)
    }
    val onScrubFinished: () -> Unit = {
        haptics.play(Haptic.Select)
        scrub.release(onSeekFraction)
    }

    val queuePlaybackControls: @Composable () -> Unit = {
        NowPlayingQueuePlaybackControls(
            shuffleEnabled = shuffleEnabled, repeatMode = repeatMode, autoplayEnabled = autoplayEnabled,
            onToggleShuffle = onToggleShuffle, onCycleRepeat = onCycleRepeat, onToggleAutoplay = onToggleAutoplay,
            queueAutoMixControl = queueAutoMixControl,
        )
    }

    val queueRepeatBadgePresence = rememberQueueRepeatBadgePresence(queueOpen, repeatMode, shuffleEnabled)
    val playerActions: @Composable () -> Unit = {
        NowPlayingPlayerActions(
            lyricsOpen = lyricsOpen, queueOpen = queueOpen, repeatMode = repeatMode,
            shuffleEnabled = shuffleEnabled, queueRepeatBadgePresence = queueRepeatBadgePresence, toggleLyrics = toggleLyrics,
            toggleQueue = toggleQueue, openAudioOutput = openAudioOutput, onListenTogether = onListenTogether,
            openListenTogetherMembers = openListenTogetherMembers, sideways = sideways, fullscreenInPlace = fullscreenInPlace,
            accountName = accountName,
        )
    }

    val playerOverlays: @Composable () -> Unit = {
        NowPlayingPlayerOverlays(
            playerHaze = playerHaze, showVideoQualityState = showVideoQualityState, showAudioOutputState = showAudioOutputState,
            accountName = accountName, showAudioPipelineState = showAudioPipelineState, showCastState = showCastState,
            showLyricsProvidersState = showLyricsProvidersState, lyricsSource = lyricsSource, lyricsProviderStates = lyricsProviderStates,
            onSelectLyricsProvider = onSelectLyricsProvider, isPlaying = isPlaying, showListenTogetherMembersState = showListenTogetherMembersState,
            onListenTogether = onListenTogether, lyricsOffsetOpen = lyricsOffsetOpen, onDismissLyricsOffset = onDismissLyricsOffset,
            lyricsShareState = lyricsShareState,
        )
    }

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
    FrostedPlayerFrame(
        modifier = modifier,
        chrome = !disableBlendEffects && !videoFullscreen,
        softened = !spotifyCanvasPresentation &&
            (playerTheme == PlayerTheme.DEFAULT || playerTheme == PlayerTheme.LEGACY),
        frost = frost,
        live = spotifyCanvasPresentation,
        overlayOpen = { overlayOpen.value && !currentMenuOpen() },
        overlays = playerOverlays,
    ) {
        if (videoFullscreen) {
            NowPlayingVideoFullscreen(
                song = song, isPlaying = isPlaying, isLoading = isLoading,
                art = art, videoRenderedState = videoRenderedState, exitFullscreen = exitFullscreen,
                showVideoQualityState = showVideoQualityState, shown = shown, durationMs = durationMs,
                audioVersionSwitching = audioVersionSwitching, showVersionAligning = showVersionAligning, mixing = mixing,
                scrub = scrub, onScrub = onScrub, onScrubFinished = onScrubFinished,
                controlsLocked = controlsLocked, hasPrevious = hasPrevious, pastRestartPoint = pastRestartPoint,
                hasNext = hasNext, onPrevious = onPrevious, onPlayPause = onPlayPause,
                onNext = onNext, dockHost = dockHost,
            )
        } else if (landscape) {
            NowPlayingLandscape(
                song = song, playedBy = playedBy, isPlaying = isPlaying,
                isLoading = isLoading, position = position, durationMs = durationMs,
                audioVersionSwitching = audioVersionSwitching, showVersionAligning = showVersionAligning, queue = queue,
                queueIndex = queueIndex, hasPrevious = hasPrevious, hasNext = hasNext,
                queueRepeatMode = queueRepeatMode, queuePresentationPending = queuePresentationPending, autoplayEnabled = autoplayEnabled,
                signedIn = signedIn, likeStatus = likeStatus, onToggleLike = onToggleLike,
                onPlayPause = onPlayPause, onNext = onNext, onPrevious = onPrevious,
                onSeek = onSeek, onJumpTo = onJumpTo, onRemoveFromQueue = onRemoveFromQueue,
                onMoveInQueue = onMoveInQueue, onQueueDragActiveChange = onQueueDragActiveChange, onClearQueue = onClearQueue,
                onQueueSongMenu = onQueueSongMenu, onQueueSwipeToQueue = onQueueSwipeToQueue, queueUndoNotice = queueUndoNotice,
                onQueueBulkAction = onQueueBulkAction, onQueueRemoveEntries = onQueueRemoveEntries, onQueueAddAllToPlaylist = onQueueAddAllToPlaylist,
                onOpenMenu = onOpenMenu, onOpenAlbum = onOpenAlbum, onOpenArtist = onOpenArtist,
                lyrics = lyrics, lyricsUnavailable = lyricsUnavailable, playerHaze = playerHaze,
                queueHaze = queueHaze, canvasRenderedState = canvasRenderedState, showVideoQualityState = showVideoQualityState,
                showLyricsProvidersState = showLyricsProvidersState, controlsLocked = controlsLocked, syncedLyricsEnabled = syncedLyricsEnabled,
                hideLyricsPreview = hideLyricsPreview, showPlayerVolume = showPlayerVolume, lyricsPlayhead = lyricsPlayhead,
                seekToLyric = seekToLyric, hideSongStatus = hideSongStatus, mixing = mixing,
                videoMode = videoMode, squareVideo = squareVideo, videoRenderedState = videoRenderedState,
                pair = pair, canvasRetiring = canvasRetiring, retiringCanvasAlpha = retiringCanvasAlpha,
                canvas = canvas, staticCanvasMix = staticCanvasMix, vinylSleeve = vinylSleeve,
                freezeOutgoingCanvas = freezeOutgoingCanvas, enterFullscreen = enterFullscreen, canvasRendered = canvasRendered,
                scrub = scrub, shown = shown, pastRestartPoint = pastRestartPoint,
                queueOpenState = queueOpenState, queueVisit = queueVisit, queueSelection = queueSelection,
                lyricsOpen = lyricsOpen, karaokeFeature = karaokeFeature, openLyrics = openLyrics,
                closeLyrics = closeLyrics, lyricsLoadingText = lyricsLoadingText, lyricsTranslation = lyricsTranslation,
                backdropLayer = backdropLayer, overlayOpen = overlayOpen, lyricsShareEnabled = lyricsShareEnabled,
                lyricPicker = lyricPicker, showRevertCue = showRevertCue, queueDragging = queueDragging,
                infoTransition = infoTransition, swipeSettle = swipeSettle, art = art,
                autoMixFrames = autoMixFrames, coverLoaded = coverLoaded, openPlaybackOrigin = openPlaybackOrigin,
                skipSwipeGesture = skipSwipeGesture, artworkLongPressGesture = artworkLongPressGesture, onScrub = onScrub,
                onScrubFinished = onScrubFinished, queuePlaybackControls = queuePlaybackControls, playerActions = playerActions,
                fullArtworkBlurContent = fullArtworkBlurContent, dock = dock, dockFrame = dockFrame,
                dockT = dockT, docking = docking, dockMoving = dockMoving,
                dockFade = dockFade, still = still, stillTakesOver = stillTakesOver,
                onStillCaptured = onStillCaptured, onClipResumed = onClipResumed, sleeveLayer = sleeveLayer,
                dockHost = dockHost, frostOff = frostOff, canvasPair = canvasPair,
            )
        } else {
            NowPlayingPortrait(
                song = song,
                playedBy = playedBy,
                isPlaying = isPlaying,
                isLoading = isLoading,
                position = position,
                durationMs = durationMs,
                audioVersionSwitching = audioVersionSwitching,
                showVersionAligning = showVersionAligning,
                queue = queue,
                queueIndex = queueIndex,
                hasPrevious = hasPrevious,
                hasNext = hasNext,
                repeatMode = repeatMode,
                queueRepeatMode = queueRepeatMode,
                queuePresentationPending = queuePresentationPending,
                shuffleEnabled = shuffleEnabled,
                autoplayEnabled = autoplayEnabled,
                signedIn = signedIn,
                likeStatus = likeStatus,
                onToggleLike = onToggleLike,
                onPlayPause = onPlayPause,
                onNext = onNext,
                onPrevious = onPrevious,
                onSeek = onSeek,
                onToggleShuffle = onToggleShuffle,
                onCycleRepeat = onCycleRepeat,
                onJumpTo = onJumpTo,
                onRemoveFromQueue = onRemoveFromQueue,
                onMoveInQueue = onMoveInQueue,
                onQueueDragActiveChange = onQueueDragActiveChange,
                onClearQueue = onClearQueue,
                onQueueSongMenu = onQueueSongMenu,
                onQueueSwipeToQueue = onQueueSwipeToQueue,
                queueUndoNotice = queueUndoNotice,
                onQueueBulkAction = onQueueBulkAction,
                onQueueRemoveEntries = onQueueRemoveEntries,
                onQueueAddAllToPlaylist = onQueueAddAllToPlaylist,
                onOpenMenu = onOpenMenu,
                onOpenAlbum = onOpenAlbum,
                onOpenArtist = onOpenArtist,
                lyrics = lyrics,
                lyricsUnavailable = lyricsUnavailable,
                lyricsOffsetOpen = lyricsOffsetOpen,
                density = density,
                haptics = haptics,
                remoteArt = remoteArt,
                artworkStatusScrimAlpha = artworkStatusScrimAlpha,
                playerHaze = playerHaze,
                queueHaze = queueHaze,
                showAudioPipeline = showAudioPipeline,
                showCast = showCast,
                showAudioOutput = showAudioOutput,
                showVideoQualityState = showVideoQualityState,
                showLyricsProvidersState = showLyricsProvidersState,
                controlsLocked = controlsLocked,
                syncedLyricsEnabled = syncedLyricsEnabled,
                hideLyricsPreview = hideLyricsPreview,
                showPlayerVolume = showPlayerVolume,
                headerHeight = headerHeight,
                lyricsPlayhead = lyricsPlayhead,
                seekToLyric = seekToLyric,
                hidePlayerHandle = hidePlayerHandle,
                lyricSlotHeight = lyricSlotHeight,
                hideSongStatus = hideSongStatus,
                mixing = mixing,
                videoMode = videoMode,
                squareVideo = squareVideo,
                fullCanvasWindow = fullCanvasWindow,
                fullBleedArt = fullBleedArt,
                vinylRingShine = vinylRingShine,
                vinylArtworkGlow = vinylArtworkGlow,
                vinylRippleRings = vinylRippleRings,
                coverEntry = coverEntry,
                videoRenderedState = videoRenderedState,
                videoAspectState = videoAspectState,
                pair = pair,
                retiringCanvas = retiringCanvas,
                canvasRetire = canvasRetire,
                canvasRetiring = canvasRetiring,
                retiringCanvasAlpha = retiringCanvasAlpha,
                canvas = canvas,
                staticCanvasMix = staticCanvasMix,
                vinylSleeve = vinylSleeve,
                freezeOutgoingCanvas = freezeOutgoingCanvas,
                incomingFullWindow = incomingFullWindow,
                enterFullscreen = enterFullscreen,
                canvasAspectState = canvasAspectState,
                canvasRenderedState = canvasRenderedState,
                canvasRendered = canvasRendered,
                canvasFrameState = canvasFrameState,
                canvasOwnsAmbient = canvasOwnsAmbient,
                ambientCanvasKey = ambientCanvasKey,
                spotifyCanvasControlsOpenState = spotifyCanvasControlsOpenState,
                canvasCover = canvasCover,
                playerTheme = playerTheme,
                tintsOffClip = tintsOffClip,
                meshRefreshMs = meshRefreshMs,
                scrub = scrub,
                shown = shown,
                pastRestartPoint = pastRestartPoint,
                queueOpenState = queueOpenState,
                queueVisitState = queueVisitState,
                queueSelection = queueSelection,
                lyricsOpen = lyricsOpen,
                queueSlide = queueSlide,
                playerPrewarmStage = playerPrewarmStage,
                lyricsScrollingState = lyricsScrollingState,
                queueScrollingState = queueScrollingState,
                panelScrolling = panelScrolling,
                lyricsControlsOpenState = lyricsControlsOpenState,
                karaokeFeature = karaokeFeature,
                lyricsControlsTouchesState = lyricsControlsTouchesState,
                queueControlsOpenState = queueControlsOpenState,
                queuePaneMountedState = queuePaneMountedState,
                playerDeckReveal = playerDeckReveal,
                playerDeckSettledOpen = playerDeckSettledOpen,
                openLyrics = openLyrics,
                closeLyrics = closeLyrics,
                lyricsLoadingText = lyricsLoadingText,
                lyricsTranslation = lyricsTranslation,
                lyricsShare = lyricsShare,
                backdropLayer = backdropLayer,
                overlayOpen = overlayOpen,
                lyricsShareEnabled = lyricsShareEnabled,
                lyricPicker = lyricPicker,
                showRevertCue = showRevertCue,
                queueDraggingState = queueDraggingState,
                queueReleasedState = queueReleasedState,
                infoTransition = infoTransition,
                swipeSettle = swipeSettle,
                artScale = artScale,
                vinylRotation = vinylRotation,
                vinylPulse = vinylPulse,
                vinylShineAngle = vinylShineAngle,
                vinylRipplePhase = vinylRipplePhase,
                vinylRippleAlpha = vinylRippleAlpha,
                p = p,
                collapseStarted = collapseStarted,
                collapseAtRest = collapseAtRest,
                collapsePastSettling = collapsePastSettling,
                collapsePastHalf = collapsePastHalf,
                collapseAlmostDone = collapseAlmostDone,
                collapseDone = collapseDone,
                queueShowing = queueShowing,
                panelFade = panelFade,
                heroMode = heroMode,
                art = art,
                autoMixFrames = autoMixFrames,
                heroIncomingStill = heroIncomingStill,
                coverLoaded = coverLoaded,
                heroClip = heroClip,
                spotifyCanvasFullscreen = spotifyCanvasFullscreen,
                spotifyCanvasPresentation = spotifyCanvasPresentation,
                heroClipMounted = heroClipMounted,
                clipFullscreen = clipFullscreen,
                clipPortrait = clipPortrait,
                heroT = heroT,
                spotifyChromeAlpha = spotifyChromeAlpha,
                heroHeightState = heroHeightState,
                playerBoundsState = playerBoundsState,
                expandedSquareState = expandedSquareState,
                canvasBottom = canvasBottom,
                clipBottom = clipBottom,
                clipFadeFraction = clipFadeFraction,
                statusBarTop = statusBarTop,
                topStrip = topStrip,
                dismissBandTopState = dismissBandTopState,
                dismissBandBottomState = dismissBandBottomState,
                dismissBandSpaceState = dismissBandSpaceState,
                openPlaybackOrigin = openPlaybackOrigin,
                skipSwipeGesture = skipSwipeGesture,
                artworkLongPressGesture = artworkLongPressGesture,
                onScrub = onScrub,
                onScrubFinished = onScrubFinished,
                queuePlaybackControls = queuePlaybackControls,
                playerActions = playerActions,
                tabletArtworkBackdrop = tabletArtworkBackdrop,
                ambient = ambient,
                blurAvailable = blurAvailable,
                fullArtworkBlurContent = fullArtworkBlurContent,
                dock = dock,
                dockFrame = dockFrame,
                dockT = dockT,
                docking = docking,
                dockMoving = dockMoving,
                dockFade = dockFade,
                clipTransitionAlpha = clipTransitionAlpha,
                still = still,
                stillMoving = stillMoving,
                gestureArtwork = gestureArtwork,
                gesturePair = gesturePair,
                captureStandby = captureStandby,
                retainGestureStill = retainGestureStill,
                staticHeroUnderlay = staticHeroUnderlay,
                stillTakesOver = stillTakesOver,
                stillBottomPx = stillBottomPx,
                sleeveStillBottomPx = sleeveStillBottomPx,
                stillFadeFraction = stillFadeFraction,
                stillAtMount = stillAtMount,
                onStillCaptured = onStillCaptured,
                onClipResumed = onClipResumed,
                sleeveLayer = sleeveLayer,
                dockHost = dockHost,
                frostOff = frostOff,
            )
        }
    }
}
