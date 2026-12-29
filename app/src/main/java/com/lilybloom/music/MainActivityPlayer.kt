package com.lilybloom.music

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.island.DynamicIslandController
import com.lilybloom.music.island.islandPlayerSuppressed
import com.lilybloom.music.data.model.BrowseType
import com.lilybloom.music.data.model.LikeStatus
import com.lilybloom.music.data.model.PlaybackSourceType
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.navigation.AppRoute
import com.lilybloom.music.playback.moveQueueEntryToUser
import com.lilybloom.music.playback.replayFromHistory
import com.lilybloom.music.playback.removeQueueItemWithUndo
import com.lilybloom.music.playback.removeQueueEntriesWithUndo
import com.lilybloom.music.playback.clearUserQueueWithUndo
import com.lilybloom.music.playback.undoQueueEdit
import com.lilybloom.music.playback.toSong
import com.lilybloom.music.playback.toggleAutoplay
import com.lilybloom.music.playback.toggleShuffle
import com.lilybloom.music.ui.components.LongPressOrigin
import com.lilybloom.music.ui.components.MenuAnchor
import com.lilybloom.music.playback.setQueueDragActive
import com.lilybloom.music.ui.components.QueueActionNoticeHost
import androidx.media3.common.Player
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.ui.player.MusicVideoEngine
import com.lilybloom.music.ui.player.AndroidPlayerHost
import com.lilybloom.music.ui.player.NowPlayingScreen
import com.lilybloom.music.ui.player.PlayerPlatform
import com.lilybloom.music.ui.player.GlassStageHost
import com.lilybloom.music.ui.player.GlassStageLyricTimeline
import com.lilybloom.music.ui.player.PlaybackCommands
import com.lilybloom.music.ui.player.PlayerSurface
import com.lilybloom.music.ui.player.SurfacePlaybackSnapshot
import com.lilybloom.music.ui.player.portraitSongWithOriginalAudioArtwork
import com.lilybloom.music.ui.player.surfaceDisplayedSong
import com.lilybloom.music.ui.player.versionPresentationFor
import com.lilybloom.music.data.lyrics.LyricTimelineMapping
import com.lilybloom.music.ui.player.QueueAutoMixPill
import com.lilybloom.music.ui.player.QueueMixPill
import com.lilybloom.music.playback.audio.bitperfect.BitPerfectOutput
import com.lilybloom.music.ui.player.QueueBulkAction
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lilybloom.music.ui.replay.ReplayStoryPage
import kotlinx.coroutines.launch

/** The Now Playing surface, Portrait and Glass Stage alike, drawn over the root. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LilyBloomAppState.NowPlayingContent(song: Song) {
    // Glass Stage and the landscape Classic player are the picture; the
    // island steps aside on this explicit signal, not the foreground
    // flag that races rotation and the Glass Stage dialog. Portrait
    // never suppresses, and leaving the player clears it.
    val islandSuppressed = islandPlayerSuppressed(
        showGlassStage = showGlassStage,
        playerLandscape = windowWidth > windowHeight,
    )
    DisposableEffect(islandSuppressed) {
        DynamicIslandController.setPlayerSuppressed(islandSuppressed)
        onDispose { DynamicIslandController.setPlayerSuppressed(false) }
    }
    // The sound sheet's Equalizer link lands where the overflow menu's does.
    DisposableEffect(Unit) {
        val host = PlayerPlatform.host as? AndroidPlayerHost
        host?.onOpenEqualizer = {
            showLyricsOffset = false
            dismissPlayer()
            navigator.push(AppRoute.Equalizer)
        }
        onDispose { host?.onOpenEqualizer = null }
    }
    // Each surface displays its own row; playback truth is shared.
    fun displayedFor(surface: PlayerSurface): Song {
        val effective = surfaceDisplayedSong(
            surface = surface,
            origin = versionOrigin,
            optimistic = optimisticVersionSong,
            fallback = song,
            convertedAudioId = convertedAudioId,
            convertedVideoId = convertedVideoId,
            keepVideoId = keepVideoId,
            cachedAudioId = YtMusicRepository.cachedAudioVersion(song.videoId)?.videoId,
            cachedVideoId = YtMusicRepository.cachedVideoVersion(song.videoId)?.videoId,
        )
        return activeRadioSeed
            ?.takeIf { (videoId, _) -> effective.radioName == null && videoId == effective.videoId }
            ?.let { (videoId, name) ->
                effective.copy(
                    radioName = name,
                    playbackSource = name,
                    playbackSourceType = PlaybackSourceType.SHARED_LINK,
                    playbackSourceId = videoId,
                )
            }
            ?: effective
    }
    val portraitSong = displayedFor(PlayerSurface.Portrait)
    // Leaving Glass Stage on an unavailable video counterpart lands
    // here: Portrait restores the original audio cover for that same
    // queue entry instead of the dark placeholder.
    val videoUnavailable by MusicVideoEngine.unavailable.collectAsStateWithLifecycle()
    val displayedSong = portraitSongWithOriginalAudioArtwork(
        displayed = portraitSong,
        originalAudio = convertedFromAudio,
        convertedVideoId = convertedVideoId,
        videoUnavailable = portraitSong.videoId in videoUnavailable,
    )
    val glassSong = displayedFor(PlayerSurface.GlassStage)
    // Glass Stage follows the same hierarchy: an unavailable paired
    // MV shows the original declared Audio cover, not its thumbnail.
    val glassDisplayedSong = portraitSongWithOriginalAudioArtwork(
        displayed = glassSong,
        originalAudio = convertedFromAudio,
        convertedVideoId = convertedVideoId,
        videoUnavailable = glassSong.videoId in videoUnavailable,
    )
    // Eager Video preparation is playback-owned; this surface only observes it.
    val lyricsTimelineMapping = player.song?.videoId
        ?.let { viewModel.lyricTimelineMappingFor(it) }
        ?: LyricTimelineMapping.Identity
    if (GlassStageLyricTimeline.mapping.value != lyricsTimelineMapping) {
        GlassStageLyricTimeline.mapping.value = lyricsTimelineMapping
    }
    // Portrait and Classic read the same pending presentation Glass
    // Stage does, scoped to their own surface as origin.
    val portraitVersion = versionPresentationFor(
        surface = PlayerSurface.Portrait,
        origin = versionOrigin,
        pendingIsVideo = pendingVersionIsVideo,
        pendingTargetId = pendingVersionTargetId,
        playingId = player.song?.videoId,
        checking = versionChecking,
        buffering = false,
        bufferedPercentage = -1,
        playingIsVideo = player.song?.isVideo,
        pendingQueueEntryId = pendingVersionQueueEntryId,
        playingQueueEntryId = player.song?.queueEntryId,
    )
    val commands = PlaybackCommands(
        playPause = { togglePlayPause() },
        next = { controller?.seekToNextMediaItem() },
        previous = { controller?.seekToPrevious() },
        seekFraction = { fraction ->
            controller?.let { c ->
                val duration = c.duration
                if (duration > 0) {
                    c.seekTo(
                        (fraction * duration).toLong()
                            .coerceIn(0L, (duration - SEEK_END_GUARD_MS).coerceAtLeast(0L)),
                    )
                }
            }
        },
        jumpTo = { index ->
            controller?.let { c ->
                c.seekTo(index, 0L)
                c.play()
            }
        },
        toggleLike = { target -> toggleLikeOf(target) },
        selectVersion = { surface, displayed, toVideo ->
            playbackActions.selectGlassVersion(displayed, toVideo, surface)
        },
    )
    val playedBy = partyState
        .takeIf {
            it.inParty && it.playback.track?.videoId == displayedSong.videoId
        }
        ?.playback
        ?.let { playback ->
            playback.startedByName?.takeIf(String::isNotBlank)
                ?: partyState.members.firstOrNull {
                    it.memberId == playback.startedBy
                }?.displayName?.takeIf(String::isNotBlank)
        }
    if (!showGlassStage) {
    NowPlayingScreen(
        song = displayedSong,
        playedBy = playedBy,
        accountName = account?.name,
        windowWidth = windowWidth,
        windowHeight = windowHeight,
        menuOpen = { songActions != null && menuFromPlayer && songMenuOrigin == null },
        onLiveCanvasChanged = { playerLiveCanvas = it },
        onArtworkLongPress = { glassStageDirect = false; showGlassStage = true },
        onSelectVersion = { toVideo ->
            playbackActions.selectGlassVersion(displayedSong, toVideo, PlayerSurface.Portrait)
        },
        isPlaying = player.isPlaying,
        isLoading = playPauseBusy,
        position = player.position,
        durationMs = player.durationMs,
        audioVersionSwitching = switchingAudioVersion &&
            versionOrigin == PlayerSurface.Portrait,
        showVersionAligning = versionOrigin != PlayerSurface.GlassStage,
        versionPending = portraitVersion.pending,
        versionPendingIsVideo = portraitVersion.pendingIsVideo,
        qualityUpgraded = player.isQualityUpgraded,
        onPlayPause = commands.playPause,
        onNext = commands.next,
        onPrevious = commands.previous,
        previousRestarts = {
            controller?.let {
                it.currentPosition > it.maxSeekToPreviousPosition || !it.hasPreviousMediaItem()
            } ?: true
        },
        currentPlaybackSong = { controller?.currentMediaItem?.toSong() },
        onBlockedControl = showHostOnlyNotice,
        onSeekFraction = commands.seekFraction,
        onSeek = { target ->
            controller?.let { player ->
                val duration = player.duration
                player.seekTo(
                    if (duration > 0) {
                        target.coerceIn(0L, (duration - SEEK_END_GUARD_MS).coerceAtLeast(0L))
                    } else {
                        target.coerceAtLeast(0L)
                    },
                )
            }
        },
        queue = player.queue,
        queueIndex = player.queueIndex,
        hasPrevious = player.hasPrevious,
        hasNext = player.hasNext,
        repeatMode = if (partyState.inParty) {
            when (partyState.playback.repeatMode) {
                "all" -> Player.REPEAT_MODE_ALL
                "one" -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        } else {
            player.repeatMode
        },
        queueRepeatMode = player.queueRepeatMode,
        queuePresentationPending = player.queuePresentationPending,
        shuffleEnabled = shuffleEnabled,
        autoplayEnabled = autoplayEnabled,
        signedIn = signedIn,
        likeStatus = likeStatusOf(song),
        onToggleLike = { toggleLikeOf(song) },
        onToggleShuffle = { if (!refusedByHost()) controller?.toggleShuffle() },
        onCycleRepeat = {
            val party = ListenTogether.state.value
            if (party.inParty) {
                // In a party the repeat button drives the party repeat,
                // never the persisted local mode, which PartySync holds
                // off so a track cannot loop behind the room's back.
                if (!refusedByHost()) {
                    ListenTogether.setRepeat(
                        when (party.playback.repeatMode) {
                            "off" -> "all"
                            "all" -> "one"
                            else -> "off"
                        },
                    )
                }
            } else {
                controller?.let {
                    val next = when (it.repeatMode) {
                        Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                        Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                        else -> Player.REPEAT_MODE_OFF
                    }
                    AppSettings.setRepeatMode(next)
                    it.repeatMode = next
                }
            }
        },
        onToggleAutoplay = {
            if (!refusedByHost()) controller?.toggleAutoplay()
        },
        queueAutoMixControl = { pillModifier ->
            val autoMix by AppSettings.smartFadeEnabled.collectAsStateWithLifecycle()
            val bitPerfectReady by BitPerfectOutput.ready.collectAsStateWithLifecycle()
            QueueAutoMixPill(
                checked = autoMix,
                enabled = !bitPerfectReady,
                onToggle = {
                    if (!BitPerfectOutput.ready.value) {
                        AppSettings.setSmartFadeEnabled(!AppSettings.smartFadeEnabled.value)
                    }
                },
                modifier = pillModifier,
            )
        },
        queueMixControl = { pillModifier ->
            val mix by AppSettings.mixEnabled.collectAsStateWithLifecycle()
            val bitPerfectReady by BitPerfectOutput.ready.collectAsStateWithLifecycle()
            QueueMixPill(
                checked = mix,
                enabled = !bitPerfectReady && !partyState.inParty && !displayedSong.isVideo,
                onToggle = {
                    if (!BitPerfectOutput.ready.value) {
                        AppSettings.setMixEnabled(!AppSettings.mixEnabled.value)
                    }
                },
                modifier = pillModifier,
            )
        },
        onJumpTo = { index ->
            controller?.let { c ->
                val historySong = player.queue.getOrNull(index)
                    ?.takeIf { index < c.currentMediaItemIndex }
                if (historySong == null) {
                    c.seekTo(index, 0L)
                    c.play()
                } else {
                    scope.launch {
                        if (!c.replayFromHistory(index, historySong)) c.seekTo(index, 0L)
                        c.play()
                    }
                }
            }
        },
        onRemoveFromQueue = { index ->
            val queueSong = player.queue.getOrNull(index)
            val c = controller
            if (c != null && queueSong != null) scope.launch { c.removeQueueItemWithUndo(index, queueSong) }
        },
        onQueueSwipeToQueue = { index, queueSong -> controller?.moveQueueEntryToUser(index, queueSong) ?: false },
        onQueueBulkAction = performQueueBulkAction,
        onQueueRemoveEntries = { entries ->
            controller?.removeQueueEntriesWithUndo(entries)
            Unit
        },
        onQueueAddAllToPlaylist = { songs ->
            scope.launch { performQueueBulkAction(songs, QueueBulkAction.PLAYLIST) }
        },
        queueUndoNotice = { queueHaze ->
            QueueActionNoticeHost(
                notice = queueUndoNotice,
                hazeState = queueHaze,
                modifier = Modifier.navigationBarsPadding(),
                actionLabel = stringResource(R.string.queue_undo_action),
                onAction = {
                    val token = queueUndo?.token
                    val c = controller
                    if (c != null && token != null) scope.launch { c.undoQueueEdit(token) }
                },
            )
        },
        onMoveInQueue = { from, to -> controller?.moveMediaItem(from, to) },
        onQueueDragActiveChange = { active -> controller?.setQueueDragActive(active) },
        onQueueSongMenu = { _, queueSong ->
            menuFromQueue = true
            menuFromPlayer = true
            songMenuOrigin = LongPressOrigin.consume()
            songMenuAnchor = MenuAnchor.consume()
            songActions = queueSong
            if (!AppSettings.reduceDynamicBlur.value && !playerLiveCanvas) playerBackdrop.capture()
        },
        onOpenMenu = {
            menuFromQueue = false
            menuFromPlayer = true
            songMenuOrigin = null
            songMenuAnchor = MenuAnchor.consume()
            songActions = song
            if (!AppSettings.reduceDynamicBlur.value && !playerLiveCanvas) playerBackdrop.capture()
        },
        onOpenAlbum = { id ->
            dismissPlayer()
            viewModel.openDetail(
                id,
                song.albumName ?: song.title,
                song.artist,
                song.thumbnailUrl,
                BrowseType.ALBUM,
            )
        },
        onOpenArtist = { id, name ->
            dismissPlayer()
            if (id != null) {
                viewModel.openDetail(
                    id,
                    name,
                    context.getString(R.string.artist),
                    null,
                    BrowseType.ARTIST,
                )
            } else {
                scope.launch {
                    val found = YtMusicRepository.findArtistPageId(name).getOrNull()
                    if (found != null) {
                        viewModel.openDetail(
                            found,
                            name,
                            context.getString(R.string.artist),
                            null,
                            BrowseType.ARTIST,
                        )
                    } else {
                        Toast.makeText(
                            context,
                            context.getString(R.string.couldnt_find, name),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
            }
        },
        onOpenPlaybackSource = openSource@{
            val sourceType = displayedSong.playbackSourceType ?: PlaybackSourceType.QUEUE
            val sourceTitle = displayedSong.playbackSource
                ?: displayedSong.albumName
                ?: queueLabel
            val sourceId = displayedSong.playbackSourceId

            dismissPlayer()
            navigator.clear()

            when (sourceType) {
                PlaybackSourceType.BROWSE -> {
                    val id = sourceId ?: return@openSource
                    viewModel.closeMoodGenre()
                    viewModel.openDetail(id, sourceTitle)
                }
                PlaybackSourceType.HOME -> {
                    viewModel.closeMoodGenre()
                    selectedTab = TAB_HOME
                }
                PlaybackSourceType.SEARCH -> {
                    viewModel.closeMoodGenre()
                    selectedTab = TAB_SEARCH
                }
                PlaybackSourceType.HISTORY -> {
                    navigator.push(AppRoute.History)
                    viewModel.loadHistory()
                }
                PlaybackSourceType.REPLAY -> {
                    replayLandingPage = ReplayStoryPage.INTRO
                    navigator.push(AppRoute.Replay)
                }
                PlaybackSourceType.EXPLORE -> selectedTab = TAB_EXPLORE
                PlaybackSourceType.SHARED_LINK -> {
                    val id = sourceId ?: return@openSource
                    context.startActivity(
                        Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse("https://music.youtube.com/watch?v=$id"),
                        ),
                    )
                }
                PlaybackSourceType.QUEUE -> Unit
            }
        },
        lyrics = lyrics,
        lyricsIdentity = lyricsIdentity,
        lyricsTimelineMapping = lyricsTimelineMapping,
        lyricsTranslationState = portraitLyricsState,
        lyricsSource = lyricsSource,
        lyricsProviderStates = lyricsProviderStates,
        onSelectLyricsProvider = viewModel::selectLyricsProvider,
        lyricsUnavailable = lyricsChecked && lyrics.isNullOrEmpty(),
        lyricsOffsetOpen = showLyricsOffset,
        onDismissLyricsOffset = { showLyricsOffset = false },
        onListenTogether = {
            dismissPlayer()
            navigator.pushAll(AppRoute.Settings, AppRoute.ListenTogether)
        },
        onClearQueue = {
            controller?.let { c ->
                scope.launch { c.clearUserQueueWithUndo() }
            }
        },
    )
    } else {
        Box(Modifier.fillMaxSize().background(Color.Black))
    }
    if (showGlassStage) {
        // Separate full-screen window, not the player bottom sheet:
        // pulling from the top can only reveal the status bar.
        Dialog(
            onDismissRequest = { showGlassStage = false },
            properties = DialogProperties(
                dismissOnBackPress = false,
                dismissOnClickOutside = false,
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
        ) {
        GlassStageHost(
            snapshot = SurfacePlaybackSnapshot(
                surface = PlayerSurface.GlassStage,
                song = glassDisplayedSong,
                queue = player.queue,
                queueIndex = player.queueIndex,
                isPlaying = player.isPlaying,
                position = player.position,
                durationMs = player.durationMs,
                liked = likeStatusOf(glassDisplayedSong) == LikeStatus.LIKE,
                version = versionPresentationFor(
                    surface = PlayerSurface.GlassStage,
                    origin = versionOrigin,
                    pendingIsVideo = pendingVersionIsVideo,
                    pendingTargetId = pendingVersionTargetId,
                    playingId = player.song?.videoId,
                    checking = versionChecking,
                    buffering = player.isLoading,
                    bufferedPercentage = player.bufferedPercentage,
                    playingIsVideo = player.song?.isVideo,
                    pendingQueueEntryId = pendingVersionQueueEntryId,
                    playingQueueEntryId = player.song?.queueEntryId,
                ),
            ),
            lyrics = lyrics,
            lyricsChecked = lyricsChecked,
            lyricsIdentity = lyricsIdentity,
            commands = commands,
            uiState = glassStageUiState,
            startActive = glassStageDirect,
            onClose = {
                // Exit lands on the expanded Portrait player, not mini.
                showGlassStage = false
                glassStageDirect = false
                if (reducePlayerMotion) showNowPlaying = true
                else playerSheetMotion.open()
            },
            onClassic = {
                showGlassStage = false
                glassStageDirect = false
                if (reducePlayerMotion) showNowPlaying = true
                else playerSheetMotion.open()
                (context as? android.app.Activity)?.requestedOrientation =
                    android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            },
        )
        }
    }
}
