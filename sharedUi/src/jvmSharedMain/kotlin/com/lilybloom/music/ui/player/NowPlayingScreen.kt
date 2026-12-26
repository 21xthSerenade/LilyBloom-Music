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
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi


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
    val stage = rememberNowPlayingScreenStage(
        song, playedBy, isPlaying, isLoading,
        position, durationMs, audioVersionSwitching, showVersionAligning,
        qualityUpgraded, queue, queueIndex, hasPrevious,
        hasNext, repeatMode, queueRepeatMode, queuePresentationPending,
        shuffleEnabled, autoplayEnabled, signedIn, accountName,
        likeStatus, onToggleLike, onPlayPause, onNext,
        onPrevious, previousRestarts, currentPlaybackSong, onBlockedControl,
        onSeek, onSeekFraction, onToggleShuffle, onCycleRepeat,
        onToggleAutoplay, onJumpTo, onRemoveFromQueue, onMoveInQueue,
        onQueueDragActiveChange, onClearQueue, onQueueSongMenu, onQueueSwipeToQueue,
        queueUndoNotice, onQueueBulkAction, onQueueRemoveEntries, onQueueAddAllToPlaylist,
        queueAutoMixControl, onOpenMenu, onOpenAlbum, onOpenArtist,
        onOpenPlaybackSource, onListenTogether, lyrics, lyricsIdentity,
        lyricsTimelineMapping, lyricsTranslationState, lyricsSource, lyricsProviderStates,
        onSelectLyricsProvider, lyricsUnavailable, lyricsOffsetOpen, onDismissLyricsOffset,
        windowWidth, windowHeight, menuOpen, onLiveCanvasChanged,
        onArtworkLongPress,
    )
    FrostedPlayerFrame(
        modifier = modifier,
        chrome = !stage.disableBlendEffects && !stage.videoFullscreen,
        softened = !stage.portraitState.spotifyCanvasPresentation &&
            (stage.portraitState.playerTheme == PlayerTheme.DEFAULT || stage.portraitState.playerTheme == PlayerTheme.LEGACY),
        frost = stage.frost,
        live = stage.portraitState.spotifyCanvasPresentation,
        overlayOpen = { stage.portraitState.overlayOpen.value && !stage.currentMenuOpen() },
        overlays = stage.playerOverlays,
    ) {
        if (stage.videoFullscreen) {
            NowPlayingVideoFullscreen(
                song = stage.portraitState.song, isPlaying = stage.portraitState.isPlaying, isLoading = stage.portraitState.isLoading,
                art = stage.portraitState.art, videoRenderedState = stage.portraitState.videoRenderedState, exitFullscreen = stage.exitFullscreen,
                showVideoQualityState = stage.portraitState.showVideoQualityState, shown = stage.portraitState.shown, durationMs = stage.portraitState.durationMs,
                audioVersionSwitching = stage.portraitState.audioVersionSwitching, showVersionAligning = stage.portraitState.showVersionAligning, mixing = stage.portraitState.mixing,
                scrub = stage.portraitState.scrub, onScrub = stage.portraitState.onScrub, onScrubFinished = stage.portraitState.onScrubFinished,
                controlsLocked = stage.portraitState.controlsLocked, hasPrevious = stage.portraitState.hasPrevious, pastRestartPoint = stage.portraitState.pastRestartPoint,
                hasNext = stage.portraitState.hasNext, onPrevious = stage.portraitState.onPrevious, onPlayPause = stage.portraitState.onPlayPause,
                onNext = stage.portraitState.onNext, dockHost = stage.dockHost,
            )
        } else if (stage.landscape) {
            NowPlayingLandscape(
                song = stage.portraitState.song, playedBy = stage.portraitState.playedBy, isPlaying = stage.portraitState.isPlaying,
                isLoading = stage.portraitState.isLoading, position = stage.portraitState.position, durationMs = stage.portraitState.durationMs,
                audioVersionSwitching = stage.portraitState.audioVersionSwitching, showVersionAligning = stage.portraitState.showVersionAligning, queue = stage.portraitState.queue,
                queueIndex = stage.portraitState.queueIndex, hasPrevious = stage.portraitState.hasPrevious, hasNext = stage.portraitState.hasNext,
                queueRepeatMode = stage.portraitState.queueRepeatMode, queuePresentationPending = stage.portraitState.queuePresentationPending, autoplayEnabled = stage.portraitState.autoplayEnabled,
                signedIn = stage.portraitState.signedIn, likeStatus = stage.portraitState.likeStatus, onToggleLike = stage.portraitState.onToggleLike,
                onPlayPause = stage.portraitState.onPlayPause, onNext = stage.portraitState.onNext, onPrevious = stage.portraitState.onPrevious,
                onSeek = stage.portraitState.onSeek, onJumpTo = stage.portraitState.onJumpTo, onRemoveFromQueue = stage.portraitState.onRemoveFromQueue,
                onMoveInQueue = stage.portraitState.onMoveInQueue, onQueueDragActiveChange = stage.portraitState.onQueueDragActiveChange, onClearQueue = stage.portraitState.onClearQueue,
                onQueueSongMenu = stage.portraitState.onQueueSongMenu, onQueueSwipeToQueue = stage.portraitState.onQueueSwipeToQueue, queueUndoNotice = stage.portraitState.queueUndoNotice,
                onQueueBulkAction = stage.portraitState.onQueueBulkAction, onQueueRemoveEntries = stage.portraitState.onQueueRemoveEntries, onQueueAddAllToPlaylist = stage.portraitState.onQueueAddAllToPlaylist,
                onOpenMenu = stage.portraitState.onOpenMenu, onOpenAlbum = stage.portraitState.onOpenAlbum, onOpenArtist = stage.portraitState.onOpenArtist,
                lyrics = stage.portraitState.lyrics, lyricsUnavailable = stage.portraitState.lyricsUnavailable, playerHaze = stage.portraitState.playerHaze,
                queueHaze = stage.portraitState.queueHaze, canvasRenderedState = stage.portraitState.canvasRenderedState, showVideoQualityState = stage.portraitState.showVideoQualityState,
                showLyricsProvidersState = stage.portraitState.showLyricsProvidersState, controlsLocked = stage.portraitState.controlsLocked, syncedLyricsEnabled = stage.portraitState.syncedLyricsEnabled,
                hideLyricsPreview = stage.portraitState.hideLyricsPreview, showPlayerVolume = stage.portraitState.showPlayerVolume, lyricsPlayhead = stage.portraitState.lyricsPlayhead,
                seekToLyric = stage.portraitState.seekToLyric, hideSongStatus = stage.portraitState.hideSongStatus, mixing = stage.portraitState.mixing,
                videoMode = stage.portraitState.videoMode, squareVideo = stage.portraitState.squareVideo, videoRenderedState = stage.portraitState.videoRenderedState,
                pair = stage.portraitState.pair, canvasRetiring = stage.portraitState.canvasRetiring, retiringCanvasAlpha = stage.portraitState.retiringCanvasAlpha,
                canvas = stage.portraitState.canvas, staticCanvasMix = stage.portraitState.staticCanvasMix, vinylSleeve = stage.portraitState.vinylSleeve,
                freezeOutgoingCanvas = stage.portraitState.freezeOutgoingCanvas, enterFullscreen = stage.portraitState.enterFullscreen, canvasRendered = stage.portraitState.canvasRendered,
                scrub = stage.portraitState.scrub, shown = stage.portraitState.shown, pastRestartPoint = stage.portraitState.pastRestartPoint,
                queueOpenState = stage.portraitState.queueOpenState, queueVisit = stage.queueVisit, queueSelection = stage.portraitState.queueSelection,
                lyricsOpen = stage.portraitState.lyricsOpen, karaokeFeature = stage.portraitState.karaokeFeature, openLyrics = stage.portraitState.openLyrics,
                closeLyrics = stage.portraitState.closeLyrics, lyricsLoadingText = stage.portraitState.lyricsLoadingText, lyricsTranslation = stage.portraitState.lyricsTranslation,
                backdropLayer = stage.portraitState.backdropLayer, overlayOpen = stage.portraitState.overlayOpen, lyricsShareEnabled = stage.portraitState.lyricsShareEnabled,
                lyricPicker = stage.portraitState.lyricPicker, showRevertCue = stage.portraitState.showRevertCue, queueDragging = stage.queueDragging,
                infoTransition = stage.portraitState.infoTransition, swipeSettle = stage.portraitState.swipeSettle, art = stage.portraitState.art,
                autoMixFrames = stage.portraitState.autoMixFrames, coverLoaded = stage.portraitState.coverLoaded, openPlaybackOrigin = stage.portraitState.openPlaybackOrigin,
                skipSwipeGesture = stage.portraitState.skipSwipeGesture, artworkLongPressGesture = stage.portraitState.artworkLongPressGesture, onScrub = stage.portraitState.onScrub,
                onScrubFinished = stage.portraitState.onScrubFinished, queuePlaybackControls = stage.portraitState.queuePlaybackControls, playerActions = stage.portraitState.playerActions,
                fullArtworkBlurContent = stage.portraitState.fullArtworkBlurContent, dock = stage.portraitState.dock, dockFrame = stage.portraitState.dockFrame,
                dockT = stage.portraitState.dockT, docking = stage.portraitState.docking, dockMoving = stage.portraitState.dockMoving,
                dockFade = stage.portraitState.dockFade, still = stage.portraitState.still, stillTakesOver = stage.portraitState.stillTakesOver,
                onStillCaptured = stage.portraitState.onStillCaptured, onClipResumed = stage.portraitState.onClipResumed, sleeveLayer = stage.portraitState.sleeveLayer,
                dockHost = stage.dockHost, frostOff = stage.frostOff, canvasPair = stage.canvasPair,
            )
        } else {
            NowPlayingPortrait(stage.portraitState, stage.dockHost)
        }
    }
}
