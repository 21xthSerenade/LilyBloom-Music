package com.lilybloom.music.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut

import androidx.compose.ui.unit.offset
import com.lilybloom.music.playback.ReadOnlyPlaybackPosition
import com.lilybloom.music.sharedui.resources.*
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.canvas.CanvasArtwork
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.model.LikeStatus
import com.lilybloom.music.data.model.QueueEntryIdentity
import com.lilybloom.music.data.model.Song
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.ExperimentalHazeApi
import androidx.compose.runtime.MutableState
import kotlinx.coroutines.delay


/** Landscape Now Playing: artwork, deck and side panes; see [NowPlayingScreen]. */
@Composable
@OptIn(ExperimentalHazeApi::class)
internal fun NowPlayingLandscape(
    song: Song,
    playedBy: String?,
    isPlaying: Boolean,
    isLoading: Boolean,
    position: ReadOnlyPlaybackPosition,
    durationMs: Long,
    audioVersionSwitching: Boolean,
    showVersionAligning: Boolean,
    versionPending: Boolean = false,
    versionPendingIsVideo: Boolean? = null,
    onSelectVersion: (Boolean) -> Unit = {},
    onArtworkLongPress: () -> Unit = {},
    queue: List<Song>,
    queueIndex: Int,
    hasPrevious: Boolean,
    hasNext: Boolean,
    queueRepeatMode: Int,
    queuePresentationPending: Boolean,
    autoplayEnabled: Boolean,
    signedIn: Boolean,
    likeStatus: LikeStatus,
    onToggleLike: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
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
    playerHaze: HazeState,
    queueHaze: HazeState,
    canvasRenderedState: MutableState<Boolean>,
    showVideoQualityState: MutableState<Boolean>,
    showLyricsProvidersState: MutableState<Boolean>,
    controlsLocked: Boolean,
    syncedLyricsEnabled: Boolean,
    hideLyricsPreview: Boolean,
    showPlayerVolume: Boolean,
    lyricsPlayhead: LyricPlayhead,
    seekToLyric: (Long) -> Unit,
    hideSongStatus: Boolean,
    mixing: Boolean,
    videoMode: Boolean,
    squareVideo: Boolean,
    videoRenderedState: MutableState<Boolean>,
    pair: AutoMixCanvasTracks?,
    canvasRetiring: Boolean,
    retiringCanvasAlpha: () -> Float,
    canvas: CanvasArtwork?,
    staticCanvasMix: Boolean,
    vinylSleeve: Boolean,
    freezeOutgoingCanvas: Boolean,
    enterFullscreen: () -> Unit,
    canvasRendered: Boolean,
    scrub: PlayerScrub,
    shown: () -> Float,
    pastRestartPoint: Boolean,
    queueOpenState: MutableState<Boolean>,
    queueVisit: Int,
    queueSelection: QueueSelectionState,
    lyricsOpen: Boolean,
    karaokeFeature: Boolean,
    openLyrics: () -> Unit,
    closeLyrics: () -> Unit,
    lyricsLoadingText: String,
    lyricsTranslation: LyricsTranslationUi,
    backdropLayer: GraphicsLayer,
    overlayOpen: State<Boolean>,
    lyricsShareEnabled: Boolean,
    lyricPicker: LyricsPicker,
    showRevertCue: Boolean,
    queueDragging: Boolean,
    infoTransition: SongInfoTransition,
    swipeSettle: Animatable<Float, AnimationVector1D>,
    art: PlayerArtwork,
    autoMixFrames: AutoMixCoverFrames?,
    coverLoaded: () -> Boolean,
    openPlaybackOrigin: () -> Unit,
    skipSwipeGesture: Modifier,
    artworkLongPressGesture: Modifier,
    onScrub: (Float) -> Unit,
    onScrubFinished: () -> Unit,
    queuePlaybackControls: @Composable () -> Unit,
    playerActions: @Composable () -> Unit,
    fullArtworkBlurContent: @Composable (Modifier) -> Unit,
    dock: PlayerDock?,
    dockFrame: DockFrame,
    dockT: () -> Float,
    docking: () -> Boolean,
    dockMoving: Boolean,
    dockFade: () -> Float,
    still: () -> CanvasStill?,
    stillTakesOver: () -> Boolean,
    onStillCaptured: (ImageBitmap?, Long) -> Unit,
    onClipResumed: () -> Unit,
    sleeveLayer: GraphicsLayer,
    dockHost: Modifier,
    frostOff: Boolean,
    canvasPair: AutoMixCanvasPair,
) {
    var canvasSurfaceRendered by canvasRenderedState
    var queueOpen by queueOpenState
    var videoRendered by videoRenderedState
    var showVideoQuality by showVideoQualityState
    var showLyricsProviders by showLyricsProvidersState
    val landscapeArtScale by animateFloatAsState(
        targetValue = when {
            !isPlaying -> ARTWORK_PAUSE_SHRINK_SCALE
            scrub.scrubbing -> ARTWORK_DRAG_SHRINK_SCALE
            else -> ARTWORK_EXPANDED_SCALE
        },
        animationSpec = tween(durationMillis = ARTWORK_SCALE_DURATION_MS, easing = ArtworkScaleEasing),
        label = "landscapeArtworkScale",
    )
    val versionAligningFlow by PlayerSettings.versionAlignmentInProgress.collectAsStateWithLifecycle()
    val versionAligning = showVersionAligning && versionAligningFlow
    val transitionWindow by PlayerSettings.smartTransitionWindow.collectAsStateWithLifecycle()
    val panelOpen = lyricsOpen || queueOpen
    val panelCloseInteraction = remember { MutableInteractionSource() }
    // Classic carries the same bottom-center pill as Glass Stage:
    // resting hidden in Audio and Video until the artwork is tapped,
    // and held up while a switch is pending so reversal stays one tap.
    var versionPillShown by remember(song.videoId, song.queueEntryId, videoMode) {
        mutableStateOf(true)
    }
    var versionPillTouches by remember(song.videoId, song.queueEntryId, videoMode) {
        mutableIntStateOf(0)
    }
    LaunchedEffect(videoMode, versionPillShown, versionPillTouches, versionPending, panelOpen, showVideoQuality) {
        if (versionPillAutoHides(videoMode, versionPillShown, versionPending, panelOpen || showVideoQuality)) {
            delay(2_600)
            versionPillShown = false
        }
    }

    val landscapeArtShape: () -> Shape = {
        val t = dockT()
        if (vinylSleeve && (dock == null || t >= 1f)) {
            CircleShape
        } else if (dock == null || t >= 1f) {
            dockFrame.cornerShape(LANDSCAPE_ART_CORNER)
        } else {
            val scale = landscapeDockPose(dock, dockT, dockFrame)?.scale?.takeIf { it > 0f } ?: 1f
            dockFrame.cornerShape(lerp(dock.miniArtCorner(), LANDSCAPE_ART_CORNER, t) / scale)
        }
    }

    Box(modifier = Modifier.fillMaxSize().then(dockHost)) {
        LandscapePlayerLayout(
            pane = when {
                lyricsOpen -> PlayerPane.Lyrics
                queueOpen -> PlayerPane.Queue
                else -> PlayerPane.Main
            },
            background = { backgroundModifier ->
                fullArtworkBlurContent(
                    backgroundModifier
                        .recordBackdrop(backdropLayer)
                )
            },
            artwork = { artworkModifier ->
                LandscapeArtwork(
                    art = art,
                    autoMixFrames = autoMixFrames,
                    artLoaded = coverLoaded(),
                    canvas = canvas,
                    canvasPair = pair,
                    canvasRendered = canvasRendered,
                    isPlaying = isPlaying,
                    onCanvasRenderedChange = { canvasSurfaceRendered = it },
                    hideCanvas = staticCanvasMix,
                    hiddenCanvasAlpha = { if (canvasRetiring) retiringCanvasAlpha() else 0f },
                    freezeCanvas = freezeOutgoingCanvas,
                    transitionAlpha = dockFade,
                    transitionStill = { still()?.image },
                    transitionStillVisible = { dockMoving && stillTakesOver() },
                    captureStill = dockMoving,
                    onStillCaptured = onStillCaptured,
                    onClipResumed = onClipResumed,
                    pausedForTransition = dockMoving || overlayOpen.value,
                    sleeveShape = landscapeArtShape,
                    shadowFraction = dockT,
                    modifier = artworkModifier
                        .then(
                            if (dock != null) {
                                Modifier.onGloballyPositioned { dockFrame.landscapeArt = it }
                            } else {
                                Modifier
                            },
                        )
                        .drawWithContent {
                            val pose = if (docking()) landscapeDockPose(dock, dockT, dockFrame) else null
                            if (pose != null) {
                                dockFrame.portalLeft = pose.left
                                dockFrame.portalTop = pose.top
                                dockFrame.portalScale = pose.scale
                                sleeveLayer.record { this@drawWithContent.drawContent() }
                            } else {
                                if (docking()) {
                                    dockFrame.portalScale = 0f
                                }
                                drawContent()
                            }
                        }
                        .then(skipSwipeGesture)
                        .graphicsLayer {
                            val t = dockT()
                            val scale = if (t >= 1f) landscapeArtScale else 1f + (landscapeArtScale - 1f) * t
                            scaleX = scale
                            scaleY = scale
                            translationX = if (t >= 1f) swipeSettle.value else swipeSettle.value * t
                        }
                        // Panel-close tap only exists while a panel is open,
                        // as in Portrait: a disabled clickable still consumes
                        // the down event, which starves the long-press
                        // detector (it requires an unconsumed down). The
                        // overlay below is the one tap/long-press owner.
                        .then(
                            if (panelOpen) {
                                Modifier.clickable(
                                    interactionSource = panelCloseInteraction,
                                    indication = null,
                                ) {
                                    queueOpen = false
                                    closeLyrics()
                                }
                            } else {
                                Modifier
                            },
                        ),
                ) {
                    if (videoMode) {
                        WhileShown({ !docking() }) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        shape = landscapeArtShape()
                                        clip = true
                                    }
                                    // Video letterbox bars are black, never
                                    // the artwork showing through behind it.
                                    .background(Color.Black)
                            ) {
                                if (!videoRendered) VideoLoadingBackdrop(Modifier.fillMaxSize())
                                MusicVideoSurface(
                                    videoId = song.videoId,
                                    fit = !squareVideo,
                                    onRenderedChanged = { videoRendered = it },
                                    modifier = Modifier.fillMaxSize(),
                                )
                                if (!panelOpen) {
                                    // One detector owns tap and long-press:
                                    // tap toggles the pill, long-press opens
                                    // the mode sheet.
                                    Box(
                                        Modifier
                                            .fillMaxSize()
                                            .pointerInput(song.videoId, song.queueEntryId, versionPending, showVideoQuality) {
                                                detectTapGestures(
                                                    onTap = {
                                                        versionPillShown = versionPillTapShown(
                                                            versionPillShown, versionPending,
                                                            showVideoQuality,
                                                        )
                                                        versionPillTouches++
                                                    },
                                                    onLongPress = { onArtworkLongPress() },
                                                )
                                            },
                                    )
                                }
                                // Fullscreen rests and returns with the pill.
                                AnimatedVisibility(
                                    visible = !panelOpen &&
                                        versionPillVisible(videoMode, versionPillShown, versionPending),
                                    enter = fadeIn(tween(220)),
                                    exit = fadeOut(tween(320)),
                                    modifier = Modifier.align(Alignment.TopEnd),
                                ) {
                                    VideoCornerControls(
                                        fullscreen = false,
                                        onToggleFullscreen = {
                                            versionPillTouches++
                                            enterFullscreen()
                                        },
                                        onOpenQuality = {
                                            versionPillTouches++
                                            showVideoQuality = true
                                        },
                                        modifier = Modifier.padding(8.dp),
                                    )
                                }
                            }
                        }
                    }
                    if (!panelOpen && !videoMode) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .pointerInput(song.videoId, song.queueEntryId, versionPending, showVideoQuality) {
                                    detectTapGestures(
                                        onTap = {
                                            versionPillShown = versionPillTapShown(
                                                versionPillShown, versionPending,
                                                showVideoQuality,
                                            )
                                            versionPillTouches++
                                        },
                                        onLongPress = { onArtworkLongPress() },
                                    )
                                },
                        )
                    }
                    AnimatedVisibility(
                        visible = !panelOpen &&
                            versionPillVisible(videoMode, versionPillShown, versionPending),
                        enter = fadeIn(tween(220)),
                        exit = fadeOut(tween(320)),
                        modifier = Modifier.align(Alignment.BottomCenter),
                    ) {
                        PortraitVersionPill(
                            videoMode = videoMode,
                            pending = versionPending,
                            pendingIsVideo = versionPendingIsVideo,
                            onSelectVersion = { toVideo ->
                                versionPillShown = true
                                versionPillTouches++
                                onSelectVersion(toVideo)
                            },
                            modifier = Modifier
                                .padding(bottom = 8.dp)
                                .graphicsLayer { alpha = dockFade() },
                        )
                    }
                }
            },
            actions = playerActions,
            mainPane = { compact ->
                LandscapeMainPane(
                    compact = compact,
                    caption = if (hideSongStatus) null else playbackOriginText(song, playedBy),
                    onOpenCaption = openPlaybackOrigin,
                    credits = {
                        LandscapeCredits(
                            song = song,
                            infoTransition = infoTransition,
                            signedIn = signedIn,
                            likeStatus = likeStatus,
                            showRevertCue = showRevertCue,
                            onToggleLike = onToggleLike,
                            onOpenMenu = onOpenMenu,
                            onOpenAlbum = onOpenAlbum,
                            onOpenArtist = onOpenArtist,
                            iconSize = 25.dp,
                        )
                    },
                    lyricStrip = if (syncedLyricsEnabled && !hideLyricsPreview) {
                        {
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
                        }
                    } else {
                        null
                    },
                    scrubber = {
                        PlayerScrubber(
                            shown = shown,
                            durationMs = durationMs,
                            loading = versionAligning || audioVersionSwitching,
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
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(horizontal = 8.dp),
                            )
                        }
                    },
                    transport = {
                        TransportRow(
                            isPlaying = isPlaying,
                            isLoading = isLoading || audioVersionSwitching,
                            previousEnabled = !controlsLocked &&
                                (hasPrevious || pastRestartPoint),
                            nextEnabled = !controlsLocked && hasNext,
                            onPrevious = onPrevious,
                            onPlayPause = onPlayPause,
                            onNext = onNext,
                            compact = compact,
                            animationsActive = !panelOpen,
                        )
                    },
                    volume = if (showPlayerVolume) {
                        {
                            Column {
                                StreamStatsLine(song)
                                Spacer(Modifier.height(4.dp))
                                PlayerVolumeBar()
                            }
                        }
                    } else {
                        null
                    },
                )
            },
            lyricsPane = {
                LandscapeLyricsPane(
                    hasLyrics = lyricsTranslation.displayedLyrics.isNotEmpty(),
                    placeholder = if (lyricsUnavailable) {
                        stringResource(Res.string.lyrics_not_available)
                    } else {
                        lyricsLoadingText
                    },
                    status = lyricsTranslation.status,
                    onStatusClick = { showLyricsProviders = true },
                    picking = lyricPicker.picking,
                    pickBar = {
                        LyricsPickBar(
                            shareEnabled = lyricPicker.picks.isNotEmpty() &&
                                !lyricPicker.overBudget,
                            onCancel = lyricPicker.cancel,
                            onShare = lyricPicker.share,
                            hazeState = queueHaze,
                        )
                    },
                    romanizationToggle = {
                        LyricsToggles(lyricsTranslation, lyrics, karaokeFeature, left = true)
                    },
                    translationToggle = {
                        LyricsToggles(lyricsTranslation, lyrics, karaokeFeature, left = false)
                    },
                ) { panelModifier ->
                    LyricsTranslationMotion(
                        trigger = lyricsTranslation.transition,
                        reduceMotion = lyricsTranslation.reduceMotion,
                        modifier = panelModifier,
                    ) { particleProgress ->
                        LyricsPanel(
                            lines = lyrics.orEmpty(),
                            subLines = lyricsTranslation.subLines,
                            trackKey = song.videoId,
                            playhead = lyricsPlayhead,
                            looking = !lyricsUnavailable,
                            isPlaying = isPlaying && position.advancing,
                            onSeekToLine = seekToLyric,
                            controlsOpen = true,
                            onRevealControls = {},
                            onHideControls = {},
                            translationProgress = particleProgress,
                            completeSweepTail = true,
                            canPick = lyricsShareEnabled,
                            picking = lyricPicker.picking,
                            picked = lyricPicker.picks,
                            onPickLine = lyricPicker.pick,
                            onTogglePick = lyricPicker.toggle,
                            centerFocus = true,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            },
            queuePane = {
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
                    onDragActiveChange = onQueueDragActiveChange,
                    onSwipeToQueue = onQueueSwipeToQueue,
                    gesturesEnabled = queueOpen && !lyricsOpen && !queueDragging,
                    undoNotice = queueUndoNotice,
                    selection = queueSelection,
                    onBulkAction = onQueueBulkAction,
                    onRemoveSelected = onQueueRemoveEntries,
                    modifier = Modifier.fillMaxSize(),
                    onAddAllToPlaylist = onQueueAddAllToPlaylist,
                    playbackControls = queuePlaybackControls,
                    repeatMode = queueRepeatMode,
                    presentationPending = queuePresentationPending,
                    queueVisit = queueVisit,
                )
            },
        )
    }
}
