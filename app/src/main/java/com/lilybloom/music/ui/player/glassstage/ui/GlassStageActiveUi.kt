package com.lilybloom.music.ui.player

import com.styropyr0.prismal.sources.prismalGlassLayer

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween as animTween
import androidx.compose.ui.platform.LocalContext
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.lilybloom.music.R
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.model.PLAYER_ART_PX
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.playback.ReadOnlyPlaybackPosition
import com.lilybloom.music.ui.components.VisualPerformancePolicy

@Composable
internal fun GlassStageActive(
    song: Song,
    photo: GlassStagePhoto,
    source: GlassStageSource,
    depth: Boolean,
    motion3d: Boolean,
    depthModelReady: Boolean,
    calibrateRequest: Int,
    visualPolicy: VisualPerformancePolicy,
    coverReady: String?,
    onCoverReady: () -> Unit,
    style: GlassStageStyle,
    isPlaying: Boolean,
    positionState: State<ReadOnlyPlaybackPosition>,
    durationMs: Long,
    stablePlayPause: () -> Unit,
    stableNext: () -> Unit,
    stablePrevious: () -> Unit,
    stableSeek: (Float) -> Unit,
    liked: Boolean,
    stableLike: () -> Unit,
    isVideo: Boolean,
    stableSelectAudio: () -> Unit,
    stableSelectVideo: () -> Unit,
    versionPending: Boolean,
    versionChecking: Boolean,
    pendingIsVideo: Boolean?,
    videoBuffering: Boolean,
    bufferedPercentage: Int,
    uiState: GlassStageUiState,
    onModeMenu: () -> Unit,
    stableQueue: List<Song>,
    queueIndex: Int,
    stableLyrics: List<LyricLine>?,
    shownSubLines: List<LyricLine>?,
    lyricsChecked: Boolean,
    stableJump: (Int) -> Unit,
    panelTab: GlassStagePanelTab,
    onPanelTab: (GlassStagePanelTab) -> Unit,
    shownSubMode: String?,
    shownSubLoading: Boolean,
    onToggleLyricSub: (String) -> Unit,
    onSettings: () -> Unit,
    onExit: () -> Unit,
    showModeMenu: Boolean,
    onDismissModeMenu: () -> Unit,
    onClassic: () -> Unit,
    showModelConfirm: Boolean,
    onConfirmDownload: () -> Unit,
    onDeclineDownload: () -> Unit,
    onCancelDownload: () -> Unit,
) {
    // Photo without depth layers uses single-plane gyro motion.
    val tilt = rememberGlassStageTilt(
        glassStageMotionEnabled(
            motion3d = motion3d,
            photoSource = source == GlassStageSource.Photo,
            modelReady = depthModelReady,
            hasCutout = photo.cutout?.background != null,
        ),
        calibrateRequest,
    )
    var minimized by remember { mutableStateOf(false) }
    val kamui by animateFloatAsState(
        if (minimized) 1f else 0f,
        tween(520, easing = androidx.compose.animation.core.FastOutSlowInEasing),
        label = "kamui",
    )
    val usePhoto = source == GlassStageSource.Photo && photo.bitmap != null
    val useVideo = source == GlassStageSource.Video && photo.videoPath != null
    val depthOn = usePhoto && depth && photo.cutout?.background != null

    val stageBackdrop = com.styropyr0.prismal.sources.rememberPrismalGlassLayer()
    androidx.compose.runtime.CompositionLocalProvider(LocalGlassStageBackdrop provides stageBackdrop) {
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Box(Modifier.fillMaxSize().prismalGlassLayer(stageBackdrop)) {
            GlassStageBase(song, photo, usePhoto, depthOn, tilt, useVideo) { onCoverReady() }
            GlassStageDynamicBackground(song, isVideo, tilt)
        }
        Box(Modifier.fillMaxSize()) {
            BoxWithConstraints(
                Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                    .padding(start = 54.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
            ) {
                // Breakpoints from the width left after insets and padding.
                val layout = glassStageLayout(maxWidth.value)
                val cardWidth = layout.cardWidth.dp
                val panelWidth = layout.panelWidth.dp
                Row(
                    Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(layout.gap.dp),
                ) {
                    GlassStageSongCard(
                        song, style, isPlaying, positionState, durationMs,
                        stablePlayPause, stableNext, stablePrevious, stableSeek,
                        liked, stableLike, isVideo, stableSelectAudio, stableSelectVideo,
                        versionPending, versionChecking, pendingIsVideo,
                        videoBuffering, bufferedPercentage,
                        uiState = uiState,
                        onModeMenu = onModeMenu,
                        controlsHeld = showModeMenu,
                        modifier = Modifier.width(cardWidth).fillMaxHeight().graphicsLayer {
                            val k = kamui
                            rotationY = 11f + tilt.value.x * 4.16f
                            rotationX = -tilt.value.y * 3.64f
                            scaleX = 1f - k * 0.96f
                            scaleY = 1f - k * 0.96f
                            translationX = tilt.value.x * 16.9f + k * size.width * 2.2f
                            translationY = tilt.value.y * 13f - k * size.height * 0.42f
                            alpha = 1f - k
                            cameraDistance = 12f * density
                        },
                    )
                    Spacer(Modifier.weight(1f))
                    GlassStagePanel(
                        stableQueue, queueIndex, stableLyrics, shownSubLines, positionState,
                        durationMs, isPlaying, lyricsChecked,
                        stableJump, stableSeek, style, panelTab,
                        onPanelTab,
                        shownSubMode, shownSubLoading, onToggleLyricSub,
                        onSettings = onSettings,
                        onExit = onExit,
                        onMinimize = { minimized = true },
                        modifier = Modifier.width(panelWidth).fillMaxHeight().graphicsLayer {
                            val k = kamui
                            rotationY = -11f + tilt.value.x * 4.68f
                            rotationX = -tilt.value.y * 3.9f
                            scaleX = 1f - k * 0.96f
                            scaleY = 1f - k * 0.96f
                            translationX = tilt.value.x * 18.2f + k * size.width * 0.28f
                            translationY = tilt.value.y * 13.65f - k * size.height * 0.42f
                            alpha = 1f - k
                            cameraDistance = 12f * density
                        },
                    )
                }
            }
            if (kamui > 0.01f) {
                var dragTotal by remember { mutableStateOf(0f) }
                Box(
                    Modifier.fillMaxSize()
                        .clickable { minimized = false }
                        .pointerInput(Unit) {
                            detectHorizontalDragGestures(
                                onDragStart = { dragTotal = 0f },
                                onDragEnd = {
                                    when {
                                        dragTotal < -120f -> stableNext()
                                        dragTotal > 120f -> stablePrevious()
                                    }
                                },
                            ) { _, amount -> dragTotal += amount }
                        },
                )
            }
            AnimatedVisibility(
                visible = kamui > 0.5f,
                enter = fadeIn(animTween(320)),
                exit = fadeOut(animTween(240)),
                modifier = Modifier.fillMaxSize(),
            ) {
              Box(Modifier.fillMaxSize()) {
                val context = LocalContext.current
                var clock by remember { mutableStateOf("") }
                var battery by remember { mutableStateOf(-1) }
                LaunchedEffect(Unit) {
                    while (true) {
                        clock = SimpleDateFormat("HH:mm  EEE d MMM", Locale.getDefault())
                            .format(Date())
                        val intent = context.registerReceiver(
                            null, IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                        )
                        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
                        battery = if (level >= 0 && scale > 0) level * 100 / scale else -1
                        delay(10_000)
                    }
                }
                Row(
                    Modifier.align(Alignment.TopEnd).statusBarsPadding()
                        .padding(top = 12.dp, end = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        Modifier.glassStageSurface(style, RoundedCornerShape(50), nested = true)
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                    ) {
                        Text(
                            if (battery >= 0) "$clock  $battery%" else clock,
                            color = glassStageInk(style),
                            style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                        )
                    }
                    Box(
                        Modifier.size(48.dp).clip(CircleShape)
                            .semantics(mergeDescendants = true) { role = Role.Button }
                            .clickable { minimized = false },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier.size(40.dp).glassStageSurface(style, CircleShape, nested = true),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Add, null, tint = glassStageInk(style),
                                modifier = Modifier.size(20.dp))
                        }
                    }
                }
                val ink = glassStageInk(style)
                val positionMs = positionState.value.positionMs
                val activeLyric = stableLyrics
                    ?.lastOrNull { it.timeMs in 1..positionMs }?.text
                Column(
                    Modifier.align(Alignment.BottomCenter).navigationBarsPadding()
                        .padding(bottom = 16.dp).width(420.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (!activeLyric.isNullOrBlank()) {
                        Text(
                            activeLyric,
                            color = ink,
                            style = androidx.compose.material3.MaterialTheme.typography.titleMedium.copy(
                                shadow = Shadow(
                                    color = if (ink == Color.White) Color.Black else Color.White,
                                    offset = Offset(0f, 1f), blurRadius = 8f,
                                ),
                            ),
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                song.title, color = ink, maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                song.artist, color = ink.copy(alpha = 0.82f), maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(40.dp).clickable { stablePrevious() },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.SkipPrevious, null, tint = ink,
                                    modifier = Modifier.size(26.dp))
                            }
                            Box(
                                Modifier.size(44.dp).clickable { stablePlayPause() },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    null, tint = ink, modifier = Modifier.size(32.dp),
                                )
                            }
                            Box(
                                Modifier.size(40.dp).clickable { stableNext() },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.SkipNext, null, tint = ink,
                                    modifier = Modifier.size(26.dp))
                            }
                        }
                    }
                    var scrubbing by remember { mutableStateOf<Float?>(null) }
                    PlayerScrubber(
                        shown = {
                            scrubbing ?: if (durationMs > 0L) {
                                (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
                            } else 0f
                        },
                        durationMs = durationMs,
                        loading = false,
                        mixing = false,
                        transitionWindow = null,
                        onScrub = { scrubbing = it },
                        onScrubFinished = {
                            scrubbing?.let(stableSeek)
                            scrubbing = null
                        },
                        wavy = true,
                        isPlaying = isPlaying,
                        activeColor = ink,
                        inactiveColor = ink.copy(alpha = 0.3f),
                        labelColor = ink.copy(alpha = 0.82f),
                    )
                }
              }
            }
            if (showModeMenu) {
                GlassStageDisplaySheet(
                    song = song,
                    selectedMode = GlassStageMode.GlassStage,
                    onUpright = { onDismissModeMenu(); onExit() },
                    onClassic = { onDismissModeMenu(); onClassic() },
                    onGlassStage = { onDismissModeMenu() },
                    onDismiss = { onDismissModeMenu() },
                )
            }
            GlassStageDepthModelOverlay(
                photo, showModelConfirm,
                onConfirmDownload, onDeclineDownload,
                onCancelDownload,
            )
        }
    }
    }
}
