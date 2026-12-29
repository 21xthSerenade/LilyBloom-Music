package com.lilybloom.music

import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.navigation.AppRoute
import com.lilybloom.music.playback.QueueShuffle
import com.lilybloom.music.playback.QueueScreenUndo
import com.lilybloom.music.playback.VersionResolveOwner
import com.lilybloom.music.playback.rememberMediaController
import com.lilybloom.music.playback.rememberPlayerState
import com.lilybloom.music.ui.MainViewModel
import com.lilybloom.music.ui.components.QueueActionNotice
import com.lilybloom.music.ui.player.GlassStageUiState
import com.lilybloom.music.ui.player.LyricsTranslationStateHolder
import com.lilybloom.music.ui.player.PlayerSurface
import com.lilybloom.music.data.lyrics.LyricsTranslation
import com.lilybloom.music.ui.player.MusicVideoEngine
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateListOf
import kotlinx.coroutines.delay

internal class PlayerShellState(
    val controller: androidx.media3.session.MediaController?,
    val player: com.lilybloom.music.playback.PlayerState,
    val studioFullScreen: Boolean,
    val roomFullScreen: Boolean,
    val queueUndoState: androidx.compose.runtime.State<com.lilybloom.music.playback.QueueUndoNotice?>,
    val playPauseBusy: Boolean,
    val controlsLocked: Boolean,
    val queueNoticeState: androidx.compose.runtime.MutableState<QueueActionNotice?>,
    val queueUndoNoticeState: androidx.compose.runtime.MutableState<QueueActionNotice?>,
    val showQueueNotice: (String) -> Unit,
    val showHostOnlyNotice: () -> Unit,
    val refusedByHost: () -> Boolean,
    val togglePlayPause: () -> Unit,
    val shuffleEnabledState: androidx.compose.runtime.State<Boolean>,
)

internal class VersionLyricsState(
    val versionContext: android.content.Context,
    val missingVersions: androidx.compose.runtime.snapshots.SnapshotStateList<String>,
    val convertedFromVideoState: androidx.compose.runtime.MutableState<Song?>,
    val convertedAudioIdState: androidx.compose.runtime.MutableState<String?>,
    val switchingAudioVersionState: androidx.compose.runtime.MutableState<Boolean>,
    val keepVideoIdState: androidx.compose.runtime.MutableState<String?>,
    val convertedFromAudioState: androidx.compose.runtime.MutableState<Song?>,
    val convertedVideoIdState: androidx.compose.runtime.MutableState<String?>,
    val optimisticVersionSongState: androidx.compose.runtime.MutableState<Song?>,
    val pendingVersionSourceIdState: androidx.compose.runtime.MutableState<String?>,
    val pendingVersionTargetIdState: androidx.compose.runtime.MutableState<String?>,
    val pendingVersionIsVideoState: androidx.compose.runtime.MutableState<Boolean?>,
    val pendingVersionQueueEntryIdState: androidx.compose.runtime.MutableState<String?>,
    val versionResolveOwner: VersionResolveOwner,
    val versionCheckingState: androidx.compose.runtime.MutableState<Boolean>,
    val versionOriginState: androidx.compose.runtime.MutableState<com.lilybloom.music.ui.player.PlayerSurface?>,
    val portraitLyricsState: LyricsTranslationStateHolder,
    val glassStageUiState: GlassStageUiState,
    val pairStateState: androidx.compose.runtime.State<com.lilybloom.music.ui.VersionPairState?>,
    val lyrics: List<com.lilybloom.music.data.lyrics.LyricLine>?,
    val lyricsSource: com.lilybloom.music.data.lyrics.LyricsSource?,
    val lyricsChecked: Boolean,
    val lyricsProviderStates: Map<com.lilybloom.music.data.lyrics.LyricsSource, com.lilybloom.music.ui.LyricsProviderState>,
    val lyricsIdentity: String?,
)

@Composable
internal fun rememberPlayerShellState(
    route: AppRoute?,
    partyState: ListenTogether.State,
): PlayerShellState {
    val controller = rememberMediaController()
    val player = rememberPlayerState(controller)

    val studioFullScreen = route is AppRoute.Poster || route is AppRoute.LyricVideo || route is AppRoute.SongGuess
    val roomFullScreen = route == AppRoute.ListenTogether && partyState.inParty
    var pausedByStudio by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(studioFullScreen, controller) {
        val c = controller ?: return@LaunchedEffect
        if (studioFullScreen) {
            if (!partyState.controlsLocked && c.playWhenReady) {
                pausedByStudio = c.currentMediaItem?.mediaId
                c.pause()
            }
        } else if (pausedByStudio != null) {
            val stopped = pausedByStudio
            pausedByStudio = null
            if (c.currentMediaItem?.mediaId == stopped) c.play()
        }
    }
    val queueUndoState = QueueScreenUndo.notice.collectAsStateWithLifecycle()
    val queueUndo by queueUndoState
    DisposableEffect(controller) {
        MusicVideoEngine.attach(controller)
        onDispose { MusicVideoEngine.attach(null) }
    }
    val awaitingPartyStart by ListenTogether.awaitingStart.collectAsStateWithLifecycle()
    val playPauseBusy = player.isLoading || awaitingPartyStart
    val controlsLocked = partyState.controlsLocked
    val queueNoticeState = remember { mutableStateOf<QueueActionNotice?>(null) }
    var queueNotice by queueNoticeState
    var queueNoticeId by remember { mutableIntStateOf(0) }
    val queueUndoNoticeState = remember { mutableStateOf<QueueActionNotice?>(null) }
    var queueUndoNotice by queueUndoNoticeState
    LaunchedEffect(queueUndo) {
        queueUndoNotice = queueUndo?.let { notice ->
            queueNoticeId += 1
            QueueActionNotice(queueNoticeId, notice.message)
        }
    }
    val showQueueNotice: (String) -> Unit = { message ->
        queueNoticeId += 1
        queueNotice = QueueActionNotice(queueNoticeId, message)
    }
    LaunchedEffect(queueNotice?.id) {
        val shown = queueNotice ?: return@LaunchedEffect
        delay(3_000)
        if (queueNotice?.id == shown.id) queueNotice = null
    }
    val hostOnlyMessage = stringResource(R.string.listen_together_host_only_notice)
    val showHostOnlyNotice: () -> Unit = { showQueueNotice(hostOnlyMessage) }

    /** Whether the host has taken the music, and say so if they have. */
    val refusedByHost: () -> Boolean = {
        val locked = ListenTogether.state.value.controlsLocked
        if (locked) showHostOnlyNotice()
        locked
    }

    /** The one play/pause every surface presses. */
    val togglePlayPause: () -> Unit = {
        controller?.let { c ->
            val party = ListenTogether.state.value
            if (party.controlsLocked && !party.playback.isPlaying && !c.isPlaying) {
                showHostOnlyNotice()
            } else if (c.isPlaying) {
                c.pause()
            } else {
                c.play()
            }
        }
    }
    val shuffleEnabledState = QueueShuffle.enabled.collectAsStateWithLifecycle()
    val shuffleEnabled by shuffleEnabledState
    return PlayerShellState(
        controller, player, studioFullScreen, roomFullScreen,
        queueUndoState, playPauseBusy, controlsLocked, queueNoticeState,
        queueUndoNoticeState, showQueueNotice, showHostOnlyNotice, refusedByHost,
        togglePlayPause, shuffleEnabledState,
    )
}

@Composable
internal fun rememberVersionLyricsState(
    viewModel: MainViewModel,
    player: com.lilybloom.music.playback.PlayerState,
    lyricsSnapshotRaw: com.lilybloom.music.ui.player.LyricsSnapshot,
): VersionLyricsState {
    val versionContext = LocalContext.current
    val missingVersions = remember { mutableStateListOf<String>() }
    val convertedFromVideoState = remember { mutableStateOf<Song?>(null) }
    var convertedFromVideo by convertedFromVideoState
    val convertedAudioIdState = remember { mutableStateOf<String?>(null) }
    var convertedAudioId by convertedAudioIdState
    val switchingAudioVersionState = remember { mutableStateOf(false) }
    var switchingAudioVersion by switchingAudioVersionState
    val keepVideoIdState = remember { mutableStateOf<String?>(null) }
    var keepVideoId by keepVideoIdState
    val convertedFromAudioState = remember { mutableStateOf<Song?>(null) }
    var convertedFromAudio by convertedFromAudioState
    val convertedVideoIdState = remember { mutableStateOf<String?>(null) }
    var convertedVideoId by convertedVideoIdState
    val optimisticVersionSongState = remember { mutableStateOf<Song?>(null) }
    var optimisticVersionSong by optimisticVersionSongState
    val pendingVersionSourceIdState = remember { mutableStateOf<String?>(null) }
    var pendingVersionSourceId by pendingVersionSourceIdState
    val pendingVersionTargetIdState = remember { mutableStateOf<String?>(null) }
    var pendingVersionTargetId by pendingVersionTargetIdState
    val pendingVersionIsVideoState = remember { mutableStateOf<Boolean?>(null) }
    var pendingVersionIsVideo by pendingVersionIsVideoState
    val pendingVersionQueueEntryIdState = remember { mutableStateOf<String?>(null) }
    var pendingVersionQueueEntryId by pendingVersionQueueEntryIdState
    // Stable resolve owner: recomposition reuses it, real dispose cancels.
    val versionResolveOwner = remember { VersionResolveOwner() }
    DisposableEffect(versionResolveOwner) {
        onDispose { versionResolveOwner.dispose() }
    }
    val versionCheckingState = remember { mutableStateOf(false) }
    var versionChecking by versionCheckingState
    // Which surface asked for the switch; only it shows the optimistic row.
    val versionOriginState = remember { mutableStateOf<PlayerSurface?>(null) }
    var versionOrigin by versionOriginState
    // Surface-local UI state, retained while the other surface is up.
    val portraitLyricsState = remember { LyricsTranslationStateHolder() }
    val glassStageUiState = remember { GlassStageUiState() }

    val restoredPair by viewModel.versionPair.collectAsStateWithLifecycle()
    LaunchedEffect(
        restoredPair?.generation, player.song?.videoId, player.song?.queueEntryId,
    ) {
        val pair = restoredPair ?: return@LaunchedEffect
        val current = player.song ?: return@LaunchedEffect
        val currentId = current.videoId
        if (!pair.involves(currentId)) return@LaunchedEffect
        // The pair belongs to one queue entry; a duplicate row elsewhere
        // never inherits its artwork, labels, or return path.
        if (pair.original.queueEntryId == null ||
            pair.original.queueEntryId != current.queueEntryId
        ) {
            return@LaunchedEffect
        }
        if (currentId == pair.counterpartId && pair.original.isVideoOrigin) {
            convertedFromVideo = pair.original; convertedAudioId = currentId
        } else if (currentId == pair.counterpartId) {
            convertedFromAudio = pair.original; convertedVideoId = currentId
        }
    }
    val syncedLyricsEnabled by AppSettings.syncedLyrics.collectAsStateWithLifecycle()
    val lyricsSources by AppSettings.lyricsSources.collectAsStateWithLifecycle()
    val lyricsSourceOrder by AppSettings.lyricsSourceOrder.collectAsStateWithLifecycle()
    val prioritizeSyllableSync by AppSettings.prioritizeSyllableSync.collectAsStateWithLifecycle()
    val lyricsOwnerIdState = remember { mutableStateOf<String?>(null) }
    var lyricsOwnerId by lyricsOwnerIdState
    // Audio/Video pair identity, kept both ways so returning never refetches.
    val pairStateState = viewModel.versionPair.collectAsStateWithLifecycle()
    val pairState by pairStateState
    val lyricsPair = pairState?.let { it.original to it.counterpartId }
    // One gated snapshot for both surfaces; stale documents never draw.
    val lyricsSnapshot = lyricsSnapshotRaw.forPlaying(
        playingId = player.song?.videoId,
        playingEntryId = player.song?.queueEntryId,
        pairOriginalId = pairState?.original?.videoId,
        pairCounterpartId = pairState?.counterpartId,
        pairEntryId = pairState?.original?.queueEntryId,
    )
    val lyrics = lyricsSnapshot.lines
    val lyricsSource = lyricsSnapshot.source
    val lyricsChecked = lyricsSnapshot.checked
    val lyricsProviderStates = lyricsSnapshot.providerStates
    // Document identity, shared by both surfaces' sub-lyrics state.
    val lyricsIdentity = remember(lyrics) {
        lyrics?.takeIf { it.isNotEmpty() }
            ?.let { LyricsTranslation.subLyricsIdentity("", it) }
    }
    val lyricsSettingsKeyState = remember { mutableStateOf<String?>(null) }
    var lyricsSettingsKey by lyricsSettingsKeyState
    LyricsLoadEffect(
        viewModel = viewModel,
        player = player,
        syncedLyricsEnabled = syncedLyricsEnabled,
        lyricsSources = lyricsSources,
        lyricsSourceOrder = lyricsSourceOrder,
        prioritizeSyllableSync = prioritizeSyllableSync,
        lyrics = lyrics,
        lyricsChecked = lyricsChecked,
        lyricsPair = lyricsPair,
        lyricsOwnerIdState = lyricsOwnerIdState,
        lyricsSettingsKeyState = lyricsSettingsKeyState,
        convertedFromAudioState = convertedFromAudioState,
        convertedVideoIdState = convertedVideoIdState,
        convertedFromVideoState = convertedFromVideoState,
        convertedAudioIdState = convertedAudioIdState,
    )
    return VersionLyricsState(
        versionContext, missingVersions, convertedFromVideoState, convertedAudioIdState,
        switchingAudioVersionState, keepVideoIdState, convertedFromAudioState, convertedVideoIdState,
        optimisticVersionSongState, pendingVersionSourceIdState, pendingVersionTargetIdState, pendingVersionIsVideoState,
        pendingVersionQueueEntryIdState, versionResolveOwner,
        versionCheckingState, versionOriginState, portraitLyricsState, glassStageUiState,
        pairStateState, lyrics, lyricsSource, lyricsChecked,
        lyricsProviderStates, lyricsIdentity,
    )
}
