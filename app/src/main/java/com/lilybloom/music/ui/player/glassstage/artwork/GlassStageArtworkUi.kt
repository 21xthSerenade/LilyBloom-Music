package com.lilybloom.music.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.ripple
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.lilybloom.music.R
import android.widget.Toast
import com.lilybloom.music.playback.MusicOnlyPlayback

/** Glass Stage's own artwork cache namespace; never the player's key. */

@Composable
internal fun GlassStageArtworkOption(
    label: String,
    selected: Boolean,
    ink: Color,
    onClick: () -> Unit,
) {
    Box(
        Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(50))
            .semantics(mergeDescendants = true) {
                role = Role.Button
                this.selected = selected
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(color = ink),
                onClick = onClick,
            )
            .padding(horizontal = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = ink, style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier.clip(RoundedCornerShape(50))
                .background(if (selected) ink.copy(alpha = 0.22f) else Color.Transparent)
                .padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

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
            val shownVideo = GlassStageArtworkPolicy.videoShown(isVideo, videoRendered)
            // Audio identity always owns this layer; a video still is
            // only a placeholder while Video mode has no frame yet.
            if (GlassStageArtworkPolicy.artworkShown(isVideo, videoRendered)) {
                key(artworkIdentity) {
                    AsyncImage(
                        model = rememberGlassArtRequest(if (isVideo && videoId in videoUnavailable) audioThumbnailUrl ?: thumbnailUrl else thumbnailUrl, 720),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            // The picture rule every other surface follows: a held music
            // video shows artwork, never a loading spinner for a frame
            // that is not allowed to come.
            val pictureAllowed = !isVideo || MusicOnlyPlayback.showsPicture(videoId)
            if (isVideo && pictureAllowed && videoId !in videoUnavailable) {
                AndroidMusicVideo(
                    videoId = videoId,
                    fit = false,
                    onRenderedChanged = { videoRendered = it },
                    modifier = Modifier.fillMaxSize(),
                    priority = 2,
                )
                Box(Modifier.fillMaxSize().clickable { onVideoControlsChange(!videoControls) })
            }
            val videoLoading = isVideo && pictureAllowed && !shownVideo &&
                videoId !in videoUnavailable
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
            if (!isVideo || videoControls) Box(
                Modifier.align(Alignment.TopEnd).size(48.dp).clip(CircleShape)
                    .semantics(mergeDescendants = true) { role = Role.Button }
                    .clickable(onClick = onModeMenu),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(30.dp).glassStageSurface(style, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.MoreVert,
                        stringResource(R.string.glass_stage_player_display),
                        tint = ink, modifier = Modifier.size(17.dp))
                }
            }
            if (!isVideo || videoControls) Box(
                Modifier.align(Alignment.BottomCenter),
            ) {
                // Visual pill inset inside the 48 dp touch row.
                Box(
                    Modifier.matchParentSize().padding(vertical = 8.dp)
                        .glassStageSurface(style, RoundedCornerShape(50)),
                )
                Row(
                    Modifier.padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassStageArtworkOption(
                        stringResource(R.string.glass_stage_audio),
                        selected = !shownIsVideo, ink = ink,
                    ) { onVideoControlsChange(true); onSelectAudio() }
                    Text("|", color = ink.copy(alpha = 0.6f),
                        style = MaterialTheme.typography.labelMedium)
                    GlassStageArtworkOption(
                        stringResource(R.string.glass_stage_video),
                        selected = shownIsVideo, ink = ink,
                    ) {
                        onVideoControlsChange(true)
                        // Already-video tap retries a given-up picture.
                        if (isVideo && videoId in videoUnavailable) {
                            MusicVideoEngine.retryExplicit(videoId)
                        }
                        onSelectVideo()
                    }
                }
            }
        }
}

/** No card: lyrics and queue sit on the photo with a thin shadow. */
