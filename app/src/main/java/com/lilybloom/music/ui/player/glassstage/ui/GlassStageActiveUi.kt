package com.lilybloom.music.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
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
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.playback.ReadOnlyPlaybackPosition
import com.lilybloom.music.ui.components.LocalAppBackdrop
import com.lilybloom.music.ui.components.backdrop.backdrops.layerBackdrop
import com.lilybloom.music.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.lilybloom.music.ui.components.LocalLiquidGlassStaticCache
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
    // Photo without depth layers stays static even if the motion
    // preference is on; the preference itself is kept for the cover
    // source and for when the models arrive.
    val tilt = rememberGlassStageTilt(
        glassStageMotionEnabled(
            motion3d = motion3d,
            photoSource = source == GlassStageSource.Photo,
            modelReady = depthModelReady,
            hasCutout = photo.cutout?.background != null,
        ),
        calibrateRequest,
    )
    val backdrop = rememberLayerBackdrop()
    val usePhoto = source == GlassStageSource.Photo && photo.bitmap != null
    val depthOn = usePhoto && depth && photo.cutout?.background != null

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Box(
            Modifier.fillMaxSize().layerBackdrop(
                backdrop,
                listOf(
                    song.artworkAt(PLAYER_ART_PX), usePhoto, depthOn, photo.bitmap,
                    photo.cutout?.background, photo.scale, photo.offsetX, photo.offsetY,
                    visualPolicy.fullscreenBlurScale, coverReady,
                ),
            ),
        ) {
            GlassStageBase(song, photo, usePhoto, depthOn, tilt) { onCoverReady() }
        }
        CompositionLocalProvider(LocalAppBackdrop provides backdrop, LocalLiquidGlassStaticCache provides true) {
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
                        modifier = Modifier.width(cardWidth).fillMaxHeight().graphicsLayer {
                            rotationY = 11f + tilt.value.x * 4.16f
                            rotationX = -tilt.value.y * 3.64f
                            translationX = tilt.value.x * 16.9f
                            translationY = tilt.value.y * 13f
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
                        modifier = Modifier.width(panelWidth).fillMaxHeight().graphicsLayer {
                            rotationY = -11f + tilt.value.x * 4.68f
                            rotationX = -tilt.value.y * 3.9f
                            translationX = tilt.value.x * 18.2f
                            translationY = tilt.value.y * 13.65f
                            cameraDistance = 12f * density
                        },
                    )
                }
            }
            // 48 dp touch target around the same visual pill.
            Box(
                Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(16.dp)
                    .heightIn(min = 48.dp).clip(RoundedCornerShape(50))
                    .semantics(mergeDescendants = true) { role = Role.Button }
                    .clickable { onExit() },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.glassStageSurface(style, RoundedCornerShape(50))
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ExitToApp,
                        stringResource(R.string.glass_stage_exit),
                        tint = Color.White, modifier = Modifier.size(20.dp))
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
