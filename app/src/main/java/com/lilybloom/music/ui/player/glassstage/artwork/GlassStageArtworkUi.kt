package com.lilybloom.music.ui.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.activity.compose.BackHandler
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.ripple
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VolumeDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.State
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import com.lilybloom.music.R
import com.lilybloom.music.data.LocaleTags
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricsTranslation
import com.lilybloom.music.data.lyrics.LYRIC_WORD_LEAD_MS
import com.lilybloom.music.data.lyrics.lyricLineActivationMs
import com.lilybloom.music.data.lyrics.lyricWordPositionMs
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.model.PLAYER_ART_MEMORY_CACHE_KEY_EXTRA
import com.lilybloom.music.data.model.PLAYER_ART_PX
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.model.audioArtworkAt
import android.widget.Toast
import com.lilybloom.music.playback.MusicOnlyPlayback
import com.lilybloom.music.playback.ReadOnlyPlaybackPosition
import com.lilybloom.music.ui.player.MotionLyricLine
import com.lilybloom.music.ui.components.GlassMaterial
import com.lilybloom.music.ui.components.IosSwitch
import com.lilybloom.music.ui.components.LocalAppBackdrop
import com.lilybloom.music.ui.components.LocalLiquidGlassEnabled
import com.lilybloom.music.ui.components.backdrop.backdrops.layerBackdrop
import com.lilybloom.music.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.lilybloom.music.ui.components.liquidGlass
import com.lilybloom.music.ui.components.LocalLiquidGlassStaticCache
import com.lilybloom.music.ui.components.rememberVisualPerformancePolicy
import com.lilybloom.music.ui.poster.MiGanInpainter
import com.lilybloom.music.ui.poster.OrmbgSegmenter
import com.lilybloom.music.ui.rememberIsForeground
import com.lilybloom.music.ui.poster.PosterSubjectCutout
import com.lilybloom.music.ui.poster.cutOutPerson
import com.lilybloom.music.ui.poster.loadPosterPhoto
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.roundToInt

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
            val videoUnavailableText = stringResource(R.string.no_video_version)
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
                        model = rememberGlassArtRequest(if (isVideo && videoId in videoUnavailable) audioThumbnailUrl else thumbnailUrl, 720),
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
            if (isVideo) {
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
            videoControls = !isVideo
        }
    }
    val shownIsVideo = if (versionPending) pendingIsVideo ?: isVideo else isVideo
    LaunchedEffect(versionPending, isVideo) {
        if (versionPending || !isVideo) videoControls = true
    }
    // Video rule: pill and dots hide once the picture is the show; a tap
    // on the video brings them back for a few seconds.
    LaunchedEffect(isVideo, versionPending, videoControls) {
        if (isVideo && !versionPending && videoControls) {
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
                thumbnailUrl = song.artworkAt(720),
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
                onVideoControlsChange = { videoControls = it },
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
                            color = ink.copy(alpha = 0.75f), maxLines = 1,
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
                    labelColor = ink.copy(alpha = 0.75f),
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

@Composable
internal fun GlassStageVolume(ink: Color) {
    val context = LocalContext.current
    val audio = remember {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    var level by remember {
        mutableFloatStateOf(
            audio?.let {
                val max = it.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                it.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
            } ?: 0.5f,
        )
    }
    var dragging by remember { mutableStateOf(false) }
    val foreground = rememberIsForeground()
    // No public stream-volume callback exists; poll only in foreground.
    LaunchedEffect(audio, foreground) {
        if (!foreground) return@LaunchedEffect
        while (isActive) {
            if (!dragging) {
                audio?.let {
                    val max = it.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                    val next = it.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
                    if (next != level) level = next
                }
            }
            delay(500)
        }
    }
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Rounded.VolumeDown, null, tint = ink, modifier = Modifier.size(18.dp))
        ThinSlider(
            value = level,
            onValueChange = { value ->
                dragging = true
                level = value
                audio?.let {
                    val max = it.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                    it.setStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        (value * max).roundToInt().coerceIn(0, max),
                        0,
                    )
                }
            },
            onValueChangeFinished = { dragging = false },
            idleHeight = 10.dp,
            activeHeight = 10.dp,
            activeColor = ink,
            inactiveColor = ink.copy(alpha = 0.30f),
            modifier = Modifier.weight(1f),
        )
        Icon(Icons.Rounded.VolumeUp, null, tint = ink, modifier = Modifier.size(20.dp))
    }
}

/** No card: lyrics and queue sit on the photo with a thin shadow. */
