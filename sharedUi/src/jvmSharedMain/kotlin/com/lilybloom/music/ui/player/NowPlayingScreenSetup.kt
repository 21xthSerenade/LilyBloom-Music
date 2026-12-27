package com.lilybloom.music.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricsSource
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.settings.LastPlayerScreen
import com.lilybloom.music.sharedui.resources.*
import com.lilybloom.music.ui.LyricsProviderState
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.ui.haptics.Haptics
import dev.chrisbanes.haze.HazeState
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringArrayResource

internal class NowPlayingLyricsSetup(
    val lyricsLoadingText: String,
    val lyricsTranslation: LyricsTranslationUi,
    val lyricsShareState: MutableState<LyricsShareRequest?>,
    val backdropLayer: GraphicsLayer,
    val currentMenuOpenState: State<() -> Boolean>,
    val overlayOpen: State<Boolean>,
    val lyricsShareEnabled: Boolean,
    val lyricPicker: LyricsPicker,
    val showRevertCueState: MutableState<Boolean>,
)

@Composable
internal fun rememberNowPlayingLyricsSetup(
    song: Song,
    lyricsIdentity: String?,
    lyrics: List<LyricLine>?,
    lyricsSource: LyricsSource?,
    lyricsUnavailable: Boolean,
    haptics: Haptics,
    lyricsTranslationState: LyricsTranslationStateHolder?,
    menuOpen: () -> Boolean,
    lyricsOffsetOpen: Boolean,
    showAudioPipelineState: MutableState<Boolean>,
    showCastState: MutableState<Boolean>,
    showAudioOutputState: MutableState<Boolean>,
    showVideoQualityState: MutableState<Boolean>,
    showLyricsProvidersState: MutableState<Boolean>,
    showListenTogetherMembersState: MutableState<Boolean>,
    remoteArt: String?,
    lyricsOpen: Boolean,
    qualityUpgraded: Boolean,
    fullscreenInPlace: Boolean,
    videoFullscreen: Boolean,
    sideways: Boolean,
    videoMode: Boolean,
    fullscreenRequested: Boolean,
    exitFullscreen: () -> Unit,
    lyricsOpenState: MutableState<Boolean>,
    closeLyrics: () -> Unit,
    queueOpenState: MutableState<Boolean>,
    queueSelection: QueueSelectionState,
    onDismissLyricsOffset: () -> Unit,
): NowPlayingLyricsSetup {
    val showAudioPipeline by showAudioPipelineState
    val showCast by showCastState
    val showAudioOutput by showAudioOutputState
    val showVideoQuality by showVideoQualityState
    val showLyricsProviders by showLyricsProvidersState
    val showListenTogetherMembers by showListenTogetherMembersState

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
    val currentMenuOpenState = rememberUpdatedState(menuOpen)
    val currentMenuOpen by currentMenuOpenState
    val currentLyricsOffsetOpenState = rememberUpdatedState(lyricsOffsetOpen)
    val currentLyricsOffsetOpen by currentLyricsOffsetOpenState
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
    val showRevertCueState = remember(song.videoId) { mutableStateOf(false) }
    var showRevertCue by showRevertCueState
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
    return NowPlayingLyricsSetup(
        lyricsLoadingText = lyricsLoadingText,
        lyricsTranslation = lyricsTranslation,
        lyricsShareState = lyricsShareState,
        backdropLayer = backdropLayer,
        currentMenuOpenState = currentMenuOpenState,
        overlayOpen = overlayOpen,
        lyricsShareEnabled = lyricsShareEnabled,
        lyricPicker = lyricPicker,
        showRevertCueState = showRevertCueState,
    )
}

internal class NowPlayingQueueVinylSetup(
    val queueDraggingState: MutableState<Boolean>,
    val queueReleasedState: MutableIntState,
    val swipeThreshold: Float,
    val infoTransition: SongInfoTransition,
    val swipeSettle: Animatable<Float, AnimationVector1D>,
    val setSwipeOffset: (Float) -> Unit,
    val artScaleState: State<Float>,
    val vinylRotation: Animatable<Float, AnimationVector1D>,
    val vinylPulse: Animatable<Float, AnimationVector1D>,
    val vinylShineAngle: Animatable<Float, AnimationVector1D>,
    val vinylRipplePhase: Animatable<Float, AnimationVector1D>,
    val vinylRippleAlphaState: State<Float>,
)

@Composable
internal fun rememberNowPlayingQueueVinylSetup(
    queueOpen: Boolean,
    queueSlide: MutableFloatState,
    density: Density,
    song: Song,
    isPlaying: Boolean,
    vinylSleeve: Boolean,
    vinylBeatPulse: Boolean,
    vinylRingShine: Boolean,
    vinylRippleRings: Boolean,
): NowPlayingQueueVinylSetup {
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

    val artScaleState = animateFloatAsState(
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
    return NowPlayingQueueVinylSetup(
        queueDraggingState = queueDraggingState,
        queueReleasedState = queueReleasedState,
        swipeThreshold = swipeThreshold,
        infoTransition = infoTransition,
        swipeSettle = swipeSettle,
        setSwipeOffset = setSwipeOffset,
        artScaleState = artScaleState,
        vinylRotation = vinylRotation,
        vinylPulse = vinylPulse,
        vinylShineAngle = vinylShineAngle,
        vinylRipplePhase = vinylRipplePhase,
        vinylRippleAlphaState = vinylMotion.rippleAlpha,
    )
}

internal class NowPlayingActionsSetup(
    val onScrub: (Float) -> Unit,
    val onScrubFinished: () -> Unit,
    val queuePlaybackControls: @Composable () -> Unit,
    val playerActions: @Composable () -> Unit,
    val playerOverlays: @Composable () -> Unit,
)

@Composable
internal fun rememberNowPlayingActionsSetup(
    controlsLocked: Boolean,
    scrub: PlayerScrub,
    haptics: Haptics,
    onSeekFraction: (Float) -> Unit,
    shuffleEnabled: Boolean,
    repeatMode: Int,
    autoplayEnabled: Boolean,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleAutoplay: () -> Unit,
    queueAutoMixControl: (@Composable (Modifier) -> Unit)?,
    queueCampurControl: (@Composable (Modifier) -> Unit)? = null,
    queueOpen: Boolean,
    lyricsOpen: Boolean,
    toggleLyrics: () -> Unit,
    toggleQueue: () -> Unit,
    openAudioOutput: () -> Unit,
    onListenTogether: () -> Unit,
    openListenTogetherMembers: () -> Unit,
    sideways: Boolean,
    fullscreenInPlace: Boolean,
    accountName: String?,
    playerHaze: HazeState,
    showVideoQualityState: MutableState<Boolean>,
    showAudioOutputState: MutableState<Boolean>,
    showAudioPipelineState: MutableState<Boolean>,
    showCastState: MutableState<Boolean>,
    showLyricsProvidersState: MutableState<Boolean>,
    lyricsSource: LyricsSource?,
    lyricsProviderStates: Map<LyricsSource, LyricsProviderState>,
    onSelectLyricsProvider: (LyricsSource) -> Unit,
    isPlaying: Boolean,
    showListenTogetherMembersState: MutableState<Boolean>,
    lyricsOffsetOpen: Boolean,
    onDismissLyricsOffset: () -> Unit,
    lyricsShareState: MutableState<LyricsShareRequest?>,
): NowPlayingActionsSetup {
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
            queueAutoMixControl = queueAutoMixControl, queueCampurControl = queueCampurControl,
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
    return NowPlayingActionsSetup(
        onScrub = onScrub,
        onScrubFinished = onScrubFinished,
        queuePlaybackControls = queuePlaybackControls,
        playerActions = playerActions,
        playerOverlays = playerOverlays,
    )
}

internal class NowPlayingPanelSetup(
    val queueOpenState: MutableState<Boolean>,
    val queueVisitState: MutableIntState,
    val queueSelection: QueueSelectionState,
    val lyricsOpenState: MutableState<Boolean>,
    val queueSlide: MutableFloatState,
    val playerPrewarmStageState: MutableIntState,
    val lyricsScrollingState: MutableState<Boolean>,
    val queueScrollingState: MutableState<Boolean>,
    val lyricsControlsOpenState: MutableState<Boolean>,
    val karaokeFeatureState: State<Boolean>,
    val lyricsControlsTouchesState: MutableIntState,
    val queueControlsOpenState: MutableState<Boolean>,
    val queuePaneMountedState: MutableState<Boolean>,
    val playerDeckReveal: Animatable<Float, AnimationVector1D>,
    val playerDeckSettledOpenState: State<Boolean>,
    val openLyrics: () -> Unit,
    val closeLyrics: () -> Unit,
    val toggleLyrics: () -> Unit,
    val toggleQueue: () -> Unit,
)

@Composable
internal fun rememberNowPlayingPanelSetup(
    controlsLocked: Boolean,
    song: Song,
): NowPlayingPanelSetup {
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
    val playerPrewarmStageState = remember(song.videoId) { mutableIntStateOf(0) }
    var playerPrewarmStage by playerPrewarmStageState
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
    val lyricsControlsOpenState = remember {
        mutableStateOf(restoredPlayerScreen == LastPlayerScreen.LYRICS)
    }
    var lyricsControlsOpen by lyricsControlsOpenState
    val karaokeFeatureState = PlayerSettings.karaokeFeature.collectAsStateWithLifecycle()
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
    val playerDeckSettledOpenState = remember(playerDeckReveal) {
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
    return NowPlayingPanelSetup(
        queueOpenState = queueOpenState,
        queueVisitState = queueVisitState,
        queueSelection = queueSelection,
        lyricsOpenState = lyricsOpenState,
        queueSlide = queueSlide,
        playerPrewarmStageState = playerPrewarmStageState,
        lyricsScrollingState = lyricsScrollingState,
        queueScrollingState = queueScrollingState,
        lyricsControlsOpenState = lyricsControlsOpenState,
        karaokeFeatureState = karaokeFeatureState,
        lyricsControlsTouchesState = lyricsControlsTouchesState,
        queueControlsOpenState = queueControlsOpenState,
        queuePaneMountedState = queuePaneMountedState,
        playerDeckReveal = playerDeckReveal,
        playerDeckSettledOpenState = playerDeckSettledOpenState,
        openLyrics = openLyrics,
        closeLyrics = closeLyrics,
        toggleLyrics = toggleLyrics,
        toggleQueue = toggleQueue,
    )
}
