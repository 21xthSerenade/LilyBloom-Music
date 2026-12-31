package com.lilybloom.music.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.window.Popup
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.lilybloom.music.R
import android.widget.Toast
import com.lilybloom.music.playback.MusicOnlyPlayback
import com.lilybloom.music.data.settings.AppSettings

/** Glass Stage's own artwork cache namespace; never the player's key. */

@Composable
internal fun GlassStageArtwork(
    thumbnailUrl: String?,
    audioThumbnailUrl: String?,
    videoId: String,
    isVideo: Boolean,
    shownIsVideo: Boolean,
    versionPending: Boolean,
    versionChecking: Boolean,
    pendingIsVideo: Boolean?,
    videoBuffering: Boolean,
    bufferedPercentage: Int,
    ink: Color,
    style: GlassStageStyle,
    videoControls: Boolean,
    controlsHeld: Boolean = false,
    onVideoControlsChange: (Boolean) -> Unit,
    onSelectAudio: () -> Unit,
    onSelectVideo: () -> Unit,
    onModeMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
        Box(
            modifier
                .clip(RoundedCornerShape(18.dp)),
        ) {
            val artworkIdentity = GlassStageArtworkPolicy.identity(
                videoId, isVideo, thumbnailUrl,
            )
            var videoRendered by remember(artworkIdentity) { mutableStateOf(false) }
            val videoUnavailable by MusicVideoEngine.unavailable.collectAsStateWithLifecycle()
            val context = LocalContext.current
            val videoUnavailableText = stringResource(R.string.video_cannot_play)
            LaunchedEffect(videoId, isVideo, videoId in videoUnavailable) {
                if (isVideo && videoId in videoUnavailable) {
                    Toast.makeText(context, videoUnavailableText, Toast.LENGTH_SHORT).show()
                }
            }
            val backgroundOwnsVideo by
                AppSettings.glassStageVideoBackground.collectAsStateWithLifecycle()
            val shownVideo = GlassStageArtworkPolicy.videoShown(isVideo, videoRendered) &&
                !backgroundOwnsVideo
            // Audio identity always owns this layer; a video still is
            // only a placeholder while Video mode has no frame yet.
            if (backgroundOwnsVideo ||
                GlassStageArtworkPolicy.artworkShown(isVideo, videoRendered)
            ) {
                key(artworkIdentity) {
                    AsyncImage(
                        model = rememberGlassArtRequest(if (backgroundOwnsVideo || (isVideo && videoId in videoUnavailable)) audioThumbnailUrl ?: thumbnailUrl else thumbnailUrl, 720),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            // The picture rule every other surface follows: a held music video shows
            // artwork, never a loading spinner for a frame that is not allowed to come.
            val pictureAllowed = !isVideo || MusicOnlyPlayback.showsPicture(videoId)
            if (isVideo && pictureAllowed && videoId !in videoUnavailable &&
                !backgroundOwnsVideo
            ) {
                AndroidMusicVideo(
                    videoId = videoId,
                    fit = false,
                    onRenderedChanged = { videoRendered = it },
                    modifier = Modifier.fillMaxSize(),
                    priority = 2,
                )
            }
            Box(Modifier.fillMaxSize().clickable {
                onVideoControlsChange(
                    if (versionPending || controlsHeld) true else !videoControls,
                )
            })
            val videoLoading = isVideo && pictureAllowed && !shownVideo &&
                videoId !in videoUnavailable && !backgroundOwnsVideo
            if (versionPending || videoLoading) {
                Box(
                    Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp)
                        if (!versionChecking && (pendingIsVideo == true || videoLoading) &&
                            videoBuffering && bufferedPercentage >= 0
                        ) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "$bufferedPercentage%",
                                color = Color.White,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
            // 48 dp touch target; the visual disc stays 30 dp.
            AnimatedVisibility(
                visible = videoControls || versionPending,
                modifier = Modifier.align(Alignment.TopEnd),
                enter = fadeIn(tween(220)),
                exit = fadeOut(tween(320)),
            ) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                if (isVideo) {
                    val quality by MusicVideoEngine.quality.collectAsStateWithLifecycle()
                    if (quality.heights.size >= 2) {
                        var qualityOpen by remember { mutableStateOf(false) }
                        val selected = if (quality.held == null || quality.held !in quality.heights) {
                            quality.activeHeight
                        } else quality.held
                        val label = selected?.let { height ->
                            when {
                                height >= 2160 -> "4K"
                                height >= 1440 -> "2K"
                                height >= 1080 -> "FullHD"
                                height >= 720 -> "HD"
                                else -> "${height}p"
                            }
                        } ?: "Auto"
                        Box {
                            Box(
                                Modifier.height(30.dp).widthIn(min = 44.dp)
                                    .glassStageSurface(style, RoundedCornerShape(8.dp), nested = true)
                                    .clickable { qualityOpen = true }
                                    .padding(horizontal = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(label, color = ink, style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                            if (qualityOpen) {
                                Popup(onDismissRequest = { qualityOpen = false }) {
                                    Column(
                                        Modifier.width(150.dp)
                                            .glassStageSurface(style, RoundedCornerShape(16.dp), nested = true)
                                            .padding(6.dp),
                                    ) {
                                        val rows = listOf<Int?>(null) + quality.heights
                                        rows.forEach { height ->
                                            val active = quality.held == height
                                            Box(
                                                Modifier.fillMaxWidth()
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(if (active) ink.copy(alpha = 0.16f) else Color.Transparent)
                                                    .clickable {
                                                        MusicVideoEngine.setQuality(height)
                                                        qualityOpen = false
                                                    }
                                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                            ) {
                                                Text(
                                                    if (height == null) "Auto" else "${height}p",
                                                    color = ink,
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
              Box(
                Modifier.size(48.dp).clip(CircleShape)
                    .semantics(mergeDescendants = true) { role = Role.Button }
                    .clickable(onClick = onModeMenu),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(30.dp).glassStageSurface(style, CircleShape, nested = true),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.MoreVert,
                        stringResource(R.string.glass_stage_player_display),
                        tint = ink, modifier = Modifier.size(17.dp))
                }
              }
              }
            }
            AnimatedVisibility(
                visible = videoControls || versionPending,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = fadeIn(tween(220)),
                exit = fadeOut(tween(320)),
            ) {
              Box {
                // Visual pill inset inside the 48 dp touch row.
                Box(
                    Modifier.matchParentSize().padding(vertical = 8.dp)
                        .glassStageSurface(style, RoundedCornerShape(50), nested = true),
                )
                VersionPill(
                    audioLabel = stringResource(R.string.glass_stage_audio),
                    videoLabel = stringResource(R.string.glass_stage_video),
                    selectedIsVideo = shownIsVideo,
                    pending = versionPending,
                    pendingIsVideo = pendingIsVideo,
                    onSelectVersion = { toVideo ->
                        onVideoControlsChange(true)
                        if (toVideo) {
                            // Already-video tap retries a given-up picture.
                            if (isVideo && videoId in videoUnavailable) {
                                MusicVideoEngine.retryExplicit(videoId)
                            }
                            onSelectVideo()
                        } else {
                            onSelectAudio()
                        }
                    },
                    ink = ink,
                    labelStyle = MaterialTheme.typography.labelMedium,
                )
              }
            }
        }
}

/** No card: lyrics and queue sit on the photo with a thin shadow. */
