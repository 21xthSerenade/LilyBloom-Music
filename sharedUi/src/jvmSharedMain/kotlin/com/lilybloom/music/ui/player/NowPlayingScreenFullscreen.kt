package com.lilybloom.music.ui.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.model.Song
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import androidx.compose.runtime.MutableState


/** Fullscreen video Now Playing; see [NowPlayingScreen]. */
@Composable
@OptIn(ExperimentalHazeApi::class, ExperimentalHazeMaterialsApi::class)
internal fun NowPlayingVideoFullscreen(
    song: Song,
    isPlaying: Boolean,
    isLoading: Boolean,
    art: PlayerArtwork,
    videoRenderedState: MutableState<Boolean>,
    exitFullscreen: () -> Unit,
    showVideoQualityState: MutableState<Boolean>,
    shown: () -> Float,
    durationMs: Long,
    audioVersionSwitching: Boolean,
    showVersionAligning: Boolean,
    mixing: Boolean,
    scrub: PlayerScrub,
    onScrub: (Float) -> Unit,
    onScrubFinished: () -> Unit,
    controlsLocked: Boolean,
    hasPrevious: Boolean,
    pastRestartPoint: Boolean,
    hasNext: Boolean,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    dockHost: Modifier,
) {
    var videoRendered by videoRenderedState
    var showVideoQuality by showVideoQualityState
    val versionAligningFlow by PlayerSettings.versionAlignmentInProgress.collectAsStateWithLifecycle()
    val versionAligning = showVersionAligning && versionAligningFlow
    val transitionWindow by PlayerSettings.smartTransitionWindow.collectAsStateWithLifecycle()
    Box(modifier = Modifier.fillMaxSize().then(dockHost)) {
        FullscreenVideoPlayer(
            song = song,
            isPlaying = isPlaying,
            artRequest = art.request,
            rendered = videoRendered,
            onRenderedChanged = { videoRendered = it },
            onExitFullscreen = exitFullscreen,
            onOpenQuality = { showVideoQuality = true },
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
                        isLoading = isLoading,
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
                    previousEnabled = !controlsLocked && (hasPrevious || pastRestartPoint),
                    nextEnabled = !controlsLocked && hasNext,
                    onPrevious = onPrevious,
                    onPlayPause = onPlayPause,
                    onNext = onNext,
                    compact = true,
                )
            },
        )
    }
}
