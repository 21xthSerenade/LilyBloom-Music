package com.lilybloom.music.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lilybloom.music.R
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.audioArtworkAt
import com.lilybloom.music.playback.ReadOnlyPlaybackPosition
import kotlinx.coroutines.delay

@Composable
internal fun GlassStageSongCard(
    song: Song,
    style: GlassStageStyle,
    isPlaying: Boolean,
    position: State<ReadOnlyPlaybackPosition>,
    durationMs: Long,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    liked: Boolean = false,
    onToggleLike: () -> Unit = {},
    isVideo: Boolean = false,
    onSelectAudio: () -> Unit = {},
    onSelectVideo: () -> Unit = {},
    versionPending: Boolean = false,
    versionChecking: Boolean = false,
    pendingIsVideo: Boolean? = null,
    videoBuffering: Boolean = false,
    bufferedPercentage: Int = 0,
    uiState: GlassStageUiState,
    onModeMenu: () -> Unit = {},
    controlsHeld: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val ink = glassStageInk(style)
    var scrubbing by remember { mutableStateOf<Float?>(null) }
    // Progress keeps its own duration while only the artwork swaps mode.
    var stableDurationMs by remember { mutableLongStateOf(durationMs) }
    LaunchedEffect(durationMs, versionPending) {
        if (!versionPending && durationMs > 0L) stableDurationMs = durationMs
    }
    var videoControls by uiState.videoControlsState
    LaunchedEffect(song.videoId) {
        if (uiState.videoControlsFor != song.videoId) {
            uiState.videoControlsFor = song.videoId
            videoControls = true
        }
    }
    val shownIsVideo = if (versionPending) pendingIsVideo ?: isVideo else isVideo
    LaunchedEffect(versionPending, isVideo) {
        if (versionPending) videoControls = true
    }
    // Pill and dots rest hidden in Audio and Video; artwork tap
    // toggles them, auto-hide rests them again after a few seconds.
    var videoControlTouches by remember(song.videoId, song.queueEntryId) { mutableIntStateOf(0) }
    LaunchedEffect(isVideo, versionPending, videoControls, videoControlTouches, controlsHeld) {
        if (!versionPending && !controlsHeld && videoControls) {
            delay(2_600)
            videoControls = false
        }
    }
    BoxWithConstraints(
        modifier.glassStageSurface(style, RoundedCornerShape(26.dp)),
    ) {
        val density = LocalDensity.current
        val compactHeight = maxHeight < 400.dp || density.fontScale > 1.2f
        val artworkHeight = glassStageArtworkHeightDp(
            maxHeight.value, density.fontScale,
        ).dp
        // 48 dp transport targets when the card width allows them.
        val roomyWidth = maxWidth >= 168.dp
        val sideButton = if (roomyWidth) 48.dp
            else ((maxWidth - 24.dp) / 3.4f).coerceIn(30.dp, 42.dp)
        val playButton = if (roomyWidth) 48.dp
            else ((maxWidth - 24.dp) / 2.9f).coerceIn(36.dp, 50.dp)
        val favoriteButton = if (maxWidth >= 160.dp) 48.dp else 40.dp
        val cardPadding = if (compactHeight) 10.dp else 12.dp
        val cardHeight = maxHeight
        // Short screens scroll instead of clipping the volume row;
        // the inner min height keeps controls at the bottom when it fits.
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(cardPadding),
        ) {
            Column(
                Modifier.heightIn(min = (cardHeight - cardPadding * 2).coerceAtLeast(0.dp)),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
            GlassStageArtwork(
                thumbnailUrl = GlassStageArtworkPolicy.coverUrl(song, 720, shownIsVideo),
                audioThumbnailUrl = song.audioArtworkAt(720),
                videoId = song.videoId,
                isVideo = isVideo,
                shownIsVideo = shownIsVideo,
                versionPending = versionPending,
                versionChecking = versionChecking,
                pendingIsVideo = pendingIsVideo,
                videoBuffering = videoBuffering,
                bufferedPercentage = bufferedPercentage,
                ink = ink,
                style = style,
                videoControls = videoControls,
                controlsHeld = controlsHeld,
                onVideoControlsChange = {
                    videoControls = it
                    videoControlTouches++
                },
                onSelectAudio = onSelectAudio,
                onSelectVideo = onSelectVideo,
                onModeMenu = onModeMenu,
                modifier = Modifier.fillMaxWidth().height(artworkHeight),
            )
            Spacer(Modifier.height(8.dp))
            Column(
                verticalArrangement = Arrangement.spacedBy(
                    if (compactHeight) 2.dp else 4.dp,
                ),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(song.title, style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold, color = ink, maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                        Text(song.artist, style = MaterialTheme.typography.bodySmall,
                            color = ink.copy(alpha = 0.82f), maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = onToggleLike, modifier = Modifier.size(favoriteButton)) {
                        Icon(
                            if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            stringResource(R.string.glass_stage_favorite),
                            tint = ink, modifier = Modifier.size(24.dp),
                        )
                    }
                }
                PlayerScrubber(
                    shown = {
                        scrubbing ?: if (stableDurationMs > 0L) {
                            (position.value.positionMs.toFloat() / stableDurationMs).coerceIn(0f, 1f)
                        } else 0f
                    },
                    durationMs = stableDurationMs,
                    loading = false,
                    mixing = false,
                    transitionWindow = null,
                    onScrub = { scrubbing = it },
                    onScrubFinished = {
                        scrubbing?.let(onSeekFraction)
                        scrubbing = null
                    },
                    wavy = true,
                    isPlaying = isPlaying,
                    activeColor = ink,
                    inactiveColor = ink.copy(alpha = 0.3f),
                    labelColor = ink.copy(alpha = 0.82f),
                )
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onPrevious, modifier = Modifier.size(sideButton)) {
                        Icon(Icons.Rounded.SkipPrevious,
                            stringResource(R.string.widget_previous),
                            tint = ink, modifier = Modifier.size(28.dp))
                    }
                    IconButton(onClick = onPlayPause, modifier = Modifier.size(playButton)) {
                        Icon(
                            if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            stringResource(if (isPlaying) R.string.pause else R.string.play),
                            tint = ink, modifier = Modifier.size(36.dp),
                        )
                    }
                    IconButton(onClick = onNext, modifier = Modifier.size(sideButton)) {
                        Icon(Icons.Rounded.SkipNext,
                            stringResource(R.string.widget_next),
                            tint = ink, modifier = Modifier.size(28.dp))
                    }
                }
                GlassStageVolume(ink)
            }
            }
        }
    }
}
