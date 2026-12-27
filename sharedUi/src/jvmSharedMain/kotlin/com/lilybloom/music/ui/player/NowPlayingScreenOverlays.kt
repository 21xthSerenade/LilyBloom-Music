package com.lilybloom.music.ui.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.first
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lilybloom.music.ui.LyricsProviderState
import com.lilybloom.music.data.lyrics.LyricsSource
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import androidx.compose.runtime.MutableState


/** Queue shuffle, repeat and autoplay controls; see [NowPlayingScreen]. */
@Composable
@OptIn(ExperimentalHazeApi::class, ExperimentalHazeMaterialsApi::class)
internal fun NowPlayingQueuePlaybackControls(
    shuffleEnabled: Boolean,
    repeatMode: Int,
    autoplayEnabled: Boolean,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleAutoplay: () -> Unit,
    queueAutoMixControl: (@Composable (Modifier) -> Unit)?,
    queueCampurControl: (@Composable (Modifier) -> Unit)? = null,
) {
    QueuePlaybackControls(
        shuffleEnabled = shuffleEnabled,
        repeatMode = repeatMode,
        autoplayEnabled = autoplayEnabled,
        onToggleShuffle = onToggleShuffle,
        onCycleRepeat = onCycleRepeat,
        onToggleAutoplay = onToggleAutoplay,
        autoMixControl = queueAutoMixControl,
        campurControl = queueCampurControl,
    )
}

/** The player's action row and output caption; see [NowPlayingScreen]. */
@Composable
@OptIn(ExperimentalHazeApi::class, ExperimentalHazeMaterialsApi::class)
internal fun NowPlayingPlayerActions(
    lyricsOpen: Boolean,
    queueOpen: Boolean,
    repeatMode: Int,
    shuffleEnabled: Boolean,
    queueRepeatBadgePresence: State<Float>,
    toggleLyrics: () -> Unit,
    toggleQueue: () -> Unit,
    openAudioOutput: () -> Unit,
    onListenTogether: () -> Unit,
    openListenTogetherMembers: () -> Unit,
    sideways: Boolean,
    fullscreenInPlace: Boolean,
    accountName: String?,
) {
    PlayerActionRow(
        lyricsOpen = lyricsOpen,
        queueOpen = queueOpen,
        repeatMode = repeatMode,
        shuffleEnabled = shuffleEnabled,
        queueRepeatBadgePresence = queueRepeatBadgePresence,
        onToggleLyrics = toggleLyrics,
        onToggleQueue = toggleQueue,
        onOpenOutput = openAudioOutput,
        onListenTogether = onListenTogether,
        onOpenListenTogetherMembers = openListenTogetherMembers,
    )
    if (!(sideways && !fullscreenInPlace)) {
        Spacer(Modifier.height(12.dp))
        Box(
            modifier = Modifier.fillMaxWidth().height(20.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            OutputCaption(
                accountName = accountName,
                onOpenOutput = openAudioOutput,
                onOpenMembers = openListenTogetherMembers,
            )
        }
    }
}

/** Sheets and dialogs over the player; see [NowPlayingScreen]. */
@Composable
@OptIn(ExperimentalHazeApi::class, ExperimentalHazeMaterialsApi::class)
internal fun NowPlayingPlayerOverlays(
    playerHaze: HazeState,
    showVideoQualityState: MutableState<Boolean>,
    showAudioOutputState: MutableState<Boolean>,
    accountName: String?,
    showAudioPipelineState: MutableState<Boolean>,
    showCastState: MutableState<Boolean>,
    showLyricsProvidersState: MutableState<Boolean>,
    lyricsSource: LyricsSource?,
    lyricsProviderStates: Map<LyricsSource, LyricsProviderState>,
    onSelectLyricsProvider: (LyricsSource) -> Unit,
    isPlaying: Boolean,
    showListenTogetherMembersState: MutableState<Boolean>,
    onListenTogether: () -> Unit,
    lyricsOffsetOpen: Boolean,
    onDismissLyricsOffset: () -> Unit,
    lyricsShareState: MutableState<LyricsShareRequest?>,
) {
    var showVideoQuality by showVideoQualityState
    var showAudioOutput by showAudioOutputState
    var showAudioPipeline by showAudioPipelineState
    var showCast by showCastState
    var showLyricsProviders by showLyricsProvidersState
    var showListenTogetherMembers by showListenTogetherMembersState
    var lyricsShare by lyricsShareState
    if (showVideoQuality) {
        VideoQualitySheet(
            hazeState = playerHaze,
            onDismiss = { showVideoQuality = false },
        )
    }
    if (showAudioOutput) {
        AudioOutputSheet(
            hazeState = playerHaze,
            accountName = accountName,
            onDismiss = { showAudioOutput = false },
            onOpenPipeline = { showAudioPipeline = true },
            onOpenCast = { showCast = true },
        )
    }
    if (showLyricsProviders) {
        LyricsProviderSheet(
            hazeState = playerHaze,
            currentSource = lyricsSource,
            states = lyricsProviderStates,
            onSelect = onSelectLyricsProvider,
            onDismiss = { showLyricsProviders = false },
        )
    }
    if (showAudioPipeline) {
        AudioPipelineDialog(
            hazeState = playerHaze,
            isPlaying = isPlaying,
            onDismiss = { showAudioPipeline = false },
        )
    }
    if (showCast) {
        PlayerPlatform.host.CastDialog(
            hazeState = playerHaze,
            onDismiss = { showCast = false },
        )
    }
    if (showListenTogetherMembers) {
        ListenTogetherMembersSheet(
            hazeState = playerHaze,
            onDismiss = { showListenTogetherMembers = false },
            onManage = {
                showListenTogetherMembers = false
                onListenTogether()
            },
        )
    }
    if (lyricsOffsetOpen) {
        LyricsOffsetSheet(
            hazeState = playerHaze,
            onDismiss = onDismissLyricsOffset,
        )
    }
    lyricsShare?.let { request ->
        PlayerPlatform.host.LyricsShareSheet(
            hazeState = playerHaze,
            request = request,
            onDismiss = { lyricsShare = null },
        )
    }
    MixViewOverlay(hazeState = playerHaze)
}

/** Back presses over the player, innermost first; see [NowPlayingScreen]. */
@Composable
@OptIn(ExperimentalHazeApi::class, ExperimentalHazeMaterialsApi::class)
internal fun NowPlayingBackHandlers(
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
    showAudioOutputState: MutableState<Boolean>,
    showVideoQualityState: MutableState<Boolean>,
    showLyricsProvidersState: MutableState<Boolean>,
    showListenTogetherMembersState: MutableState<Boolean>,
    showAudioPipelineState: MutableState<Boolean>,
    showCastState: MutableState<Boolean>,
    lyricsOffsetOpen: Boolean,
    onDismissLyricsOffset: () -> Unit,
    lyricsShareState: MutableState<LyricsShareRequest?>,
    lyricPicker: LyricsPicker,
) {
    var lyricsOpen by lyricsOpenState
    var queueOpen by queueOpenState
    var showAudioOutput by showAudioOutputState
    var showVideoQuality by showVideoQualityState
    var showLyricsProviders by showLyricsProvidersState
    var showListenTogetherMembers by showListenTogetherMembersState
    var showAudioPipeline by showAudioPipelineState
    var showCast by showCastState
    var lyricsShare by lyricsShareState
    // Back leaves only an explicitly requested full screen. Classic's
    // landscape artwork is not full screen, so Back there keeps its
    // ordinary meaning instead of forcing Portrait.
    PlayerBackHandler(
        enabled = videoFullscreen || (!fullscreenInPlace && fullscreenRequested),
        onBack = exitFullscreen,
    )

    PlayerBackHandler(enabled = lyricsOpen, onBack = closeLyrics)

    PlayerBackHandler(enabled = queueOpen) {
        if (queueSelection.active) queueSelection.clear() else queueOpen = false
    }

    PlayerBackHandler(enabled = showAudioOutput) { showAudioOutput = false }

    PlayerBackHandler(enabled = showVideoQuality) { showVideoQuality = false }

    PlayerBackHandler(enabled = showLyricsProviders) { showLyricsProviders = false }

    PlayerBackHandler(enabled = showListenTogetherMembers) { showListenTogetherMembers = false }

    PlayerBackHandler(enabled = showAudioPipeline) { showAudioPipeline = false }

    PlayerBackHandler(enabled = showCast) { showCast = false }

    PlayerBackHandler(enabled = lyricsOffsetOpen, onBack = onDismissLyricsOffset)

    PlayerBackHandler(enabled = lyricsShare != null) { lyricsShare = null }

    PlayerBackHandler(enabled = lyricPicker.picking) { lyricPicker.cancel() }
}
