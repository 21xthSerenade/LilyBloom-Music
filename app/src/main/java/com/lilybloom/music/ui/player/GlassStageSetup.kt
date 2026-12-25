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
internal fun GlassStageDisplaySheet(
    song: Song,
    selectedMode: GlassStageMode,
    onUpright: () -> Unit,
    onClassic: () -> Unit,
    onGlassStage: () -> Unit,
    onDismiss: () -> Unit,
) {
    val ink = glassStageSheetInk()
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f))
            .clickable(
                onClickLabel = stringResource(R.string.close),
                onClick = onDismiss,
            )
            .statusBarsPadding().navigationBarsPadding().padding(16.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier.fillMaxWidth().widthIn(max = 720.dp)
                .glassStageSheet(RoundedCornerShape(30.dp))
                // Consume sheet taps; they must not reach onDismiss.
                .pointerInput(Unit) { detectTapGestures { } }
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                stringResource(R.string.glass_stage_player_display),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold, color = ink,
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                GlassStageDisplayOption(
                    song, stringResource(R.string.glass_stage_upright), selected = selectedMode == GlassStageMode.Portrait,
                    landscape = false, ink = ink, modifier = Modifier.weight(1f),
                    onClick = onUpright,
                )
                GlassStageDisplayOption(
                    song, stringResource(R.string.glass_stage_classic), selected = selectedMode == GlassStageMode.Classic,
                    landscape = true, ink = ink, modifier = Modifier.weight(1f),
                    onClick = onClassic,
                )
                GlassStageDisplayOption(
                    song, stringResource(R.string.glass_stage_name), selected = selectedMode == GlassStageMode.GlassStage,
                    landscape = true, ink = ink, modifier = Modifier.weight(1f),
                    onClick = onGlassStage,
                )
            }
        }
    }
}

@Composable
internal fun GlassStageDisplayOption(
    song: Song,
    label: String,
    selected: Boolean,
    landscape: Boolean,
    ink: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier.semantics(mergeDescendants = true) {
            role = Role.RadioButton
            this.selected = selected
        }.clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier.fillMaxWidth().height(if (landscape) 74.dp else 104.dp)
                .clip(RoundedCornerShape(14.dp))
                .border(
                    if (selected) 2.dp else 1.dp,
                    if (selected) ink else ink.copy(alpha = 0.25f),
                    RoundedCornerShape(14.dp),
                ),
        ) {
            AsyncImage(rememberGlassArtRequest(song.artworkAt(720), 720), null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize())
            if (landscape) {
                Row(
                    Modifier.fillMaxSize().padding(7.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(Modifier.weight(0.8f).fillMaxHeight()
                        .background(Color.White.copy(alpha = 0.35f), RoundedCornerShape(9.dp)))
                    Spacer(Modifier.weight(0.5f))
                    Box(Modifier.weight(1f).fillMaxHeight()
                        .background(Color.White.copy(alpha = 0.20f), RoundedCornerShape(9.dp)))
                }
            }
        }
        Text(label, color = ink, style = MaterialTheme.typography.labelLarge)
        Box(
            Modifier.size(20.dp).clip(CircleShape)
                .border(2.dp, ink.copy(alpha = if (selected) 1f else 0.4f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(ink))
            }
        }
    }
}

@Composable
internal fun GlassStageSetup(
    source: GlassStageSource,
    depth: Boolean,
    motion3d: Boolean,
    photo: GlassStagePhoto,
    onApply: (GlassStageSource, Boolean, Boolean, Boolean) -> Unit,
    onSkipDepth: () -> Unit,
    depthModelReady: Boolean,
    onDownloadModel: () -> Unit,
    onPickPhoto: () -> Unit,
    onEditFraming: () -> Unit,
    onRemovePhoto: () -> Unit,
    onCancel: () -> Unit,
) {
    val ink = glassStageSheetInk()
    var pendingSource by remember(source) { mutableStateOf(source) }
    var pendingDepth by remember(depth) { mutableStateOf(depth) }
    var pendingMotion by remember(motion3d) { mutableStateOf(motion3d) }
    var pendingCalibrate by remember { mutableStateOf(false) }
    val consumeOverscroll = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset = available
            override suspend fun onPostFling(
                consumed: Velocity,
                available: Velocity,
            ): Velocity = available
        }
    }
    var dragDown by remember { mutableFloatStateOf(0f) }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f))
            .nestedScroll(consumeOverscroll)
            .statusBarsPadding().navigationBarsPadding().padding(12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.widthIn(max = 580.dp).fillMaxWidth(0.82f)
                .glassStageSheet(RoundedCornerShape(28.dp))
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().pointerInput(onCancel) {
                    detectVerticalDragGestures(
                        onDragEnd = { dragDown = 0f },
                        onDragCancel = { dragDown = 0f },
                    ) { _, amount ->
                        dragDown += amount
                        if (dragDown > 90f) {
                            dragDown = 0f
                            onCancel()
                        }
                    }
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onCancel) {
                    Icon(Icons.Rounded.Close, stringResource(R.string.close), tint = ink)
                }
                Text(
                    stringResource(R.string.glass_stage_name),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold, color = ink,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = {
                    onApply(pendingSource, pendingDepth, pendingMotion, pendingCalibrate)
                }) {
                    Icon(Icons.Rounded.Check, stringResource(R.string.done), tint = ink)
                }
            }
            Row(
                Modifier.align(Alignment.CenterHorizontally)
                    .widthIn(max = 340.dp).fillMaxWidth()
                    .clip(RoundedCornerShape(50))
                    .background(ink.copy(alpha = 0.08f)).padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                GlassStageSegment(
                    stringResource(R.string.glass_stage_cover),
                    pendingSource == GlassStageSource.Cover, ink, Modifier.weight(1f),
                ) { pendingSource = GlassStageSource.Cover }
                GlassStageSegment(
                    stringResource(R.string.glass_stage_own_photo),
                    pendingSource == GlassStageSource.Photo, ink, Modifier.weight(1f),
                ) { pendingSource = GlassStageSource.Photo }
            }
            Row(
                Modifier.align(Alignment.CenterHorizontally)
                    .widthIn(max = 450.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                GlassStageSetupButton(
                    stringResource(R.string.glass_stage_change_photo),
                    ink, filled = true, enabled = true,
                    modifier = Modifier.weight(1.15f),
                    onClick = {
                        pendingSource = GlassStageSource.Photo
                        onPickPhoto()
                    },
                )
                GlassStageSetupButton(
                    stringResource(R.string.glass_stage_remove_photo),
                    ink, filled = false, enabled = photo.bitmap != null,
                    modifier = Modifier.weight(1f),
                    onClick = onRemovePhoto,
                )
                GlassStageSetupButton(
                    stringResource(R.string.glass_stage_edit_framing),
                    ink, filled = false, enabled = photo.bitmap != null,
                    modifier = Modifier.weight(1.15f),
                    onClick = onEditFraming,
                )
            }
            if (photo.processing) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        stringResource(
                            R.string.glass_stage_separating_subject,
                            (photo.progress * 100).roundToInt(),
                        ),
                        color = ink, style = MaterialTheme.typography.bodyMedium,
                    )
                    LinearProgressIndicator(
                        progress = { photo.progress },
                        modifier = Modifier.weight(1f),
                        color = ink,
                        trackColor = ink.copy(alpha = 0.18f),
                    )
                    Text(
                        stringResource(R.string.glass_stage_skip),
                        color = ink, style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.clickable(onClick = onSkipDepth)
                            .padding(horizontal = 12.dp, vertical = 14.dp),
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Box(Modifier.weight(1f)) {
                    GlassStageToggleRow(
                        stringResource(R.string.glass_stage_depth_effect),
                        pendingDepth, ink,
                    ) { pendingDepth = it }
                }
                Box(Modifier.weight(1f)) {
                    // No models and no cached cutout: a photo has no
                    // depth layers to move, so the toggle is held.
                    // The stored preference is not overwritten.
                    GlassStageToggleRow(
                        stringResource(R.string.glass_stage_motion_3d),
                        pendingMotion, ink,
                        enabled = glassStageMotionEnabled(
                            motion3d = true,
                            photoSource =
                                pendingSource == GlassStageSource.Photo,
                            modelReady = depthModelReady,
                            hasCutout = photo.cutout?.background != null,
                        ),
                    ) { pendingMotion = it }
                }
            }
            if (!depthModelReady) {
                GlassStageSetupButton(
                    stringResource(R.string.glass_stage_download_model),
                    ink, filled = false, enabled = !photo.modelDownloading,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                        .widthIn(max = 220.dp).fillMaxWidth(),
                    onClick = onDownloadModel,
                )
            }
            GlassStageSetupButton(
                stringResource(
                    if (pendingCalibrate) R.string.glass_stage_gyro_calibrated
                    else R.string.glass_stage_calibrate_gyro,
                ),
                ink, filled = pendingCalibrate, enabled = pendingMotion,
                modifier = Modifier.align(Alignment.CenterHorizontally)
                    .widthIn(max = 220.dp).fillMaxWidth(),
                onClick = { pendingCalibrate = true },
            )
        }
    }
}

@Composable
internal fun GlassStageSetupButton(
    label: String,
    ink: Color,
    filled: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier.height(48.dp)
            .clip(RoundedCornerShape(50))
            .then(
                if (filled) Modifier.background(ink.copy(alpha = if (enabled) 1f else 0.35f))
                else Modifier.border(
                    1.dp, ink.copy(alpha = if (enabled) 0.35f else 0.15f),
                    RoundedCornerShape(50),
                ),
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = when {
                filled && ink == Color.White -> Color.Black
                filled -> MaterialTheme.colorScheme.surface
                else -> ink.copy(alpha = if (enabled) 1f else 0.4f)
            },
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun GlassStageFraming(
    photo: GlassStagePhoto,
    onCancel: () -> Unit,
    onDone: (Float, Float, Float) -> Unit,
) {
    val ink = Color.White
    val policy = rememberVisualPerformancePolicy()
    val bitmap = photo.bitmap
    val landscape = bitmap?.let(::isLandscapePhoto) == true
    var scale by remember(photo) {
        mutableFloatStateOf(if (landscape) maxOf(photo.scale, 1f) else photo.scale)
    }
    var offsetX by remember(photo) { mutableFloatStateOf(photo.offsetX) }
    var offsetY by remember(photo) { mutableFloatStateOf(photo.offsetY) }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Box(Modifier.fillMaxSize()) {
            if (bitmap != null) {
                if (!landscape) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().blur((34f * policy.fullscreenBlurScale).dp),
                    )
                }
                BoxWithConstraints(
                    Modifier.fillMaxSize().pointerInput(photo, landscape) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val minScale = if (landscape) 1f else 0.5f
                            scale = (scale * zoom).coerceIn(minScale, 3f)
                            offsetX = (offsetX + pan.x / size.width).coerceIn(-0.6f, 0.6f)
                            offsetY = (offsetY + pan.y / size.height).coerceIn(-0.6f, 0.6f)
                        }
                    },
                ) {
                    val density = LocalDensity.current
                    val boxW = with(density) { maxWidth.toPx() }
                    val boxH = with(density) { maxHeight.toPx() }
                    val base = fitRect(bitmap, boxW, boxH)
                    // Pinch reads stay in the layer: no relayout, and the
                    // feather layer is bounded by the fitted size.
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier
                            .offset {
                                IntOffset(base.left.roundToInt(), base.top.roundToInt())
                            }
                            .requiredSize(
                                with(density) { base.width.toDp() },
                                with(density) { base.height.toDp() },
                            )
                            .then(
                                if (landscape) Modifier
                                else Modifier.featherEdges(0.08f),
                            )
                            .graphicsLayer {
                                val rectWidth = base.width * scale
                                val rectHeight = base.height * scale
                                val rawLeft = boxW / 2f - rectWidth / 2f + offsetX * boxW
                                val rawTop = boxH / 2f - rectHeight / 2f + offsetY * boxH
                                val left = if (landscape) {
                                    rawLeft.coerceIn(
                                        minOf(0f, boxW - rectWidth),
                                        maxOf(0f, boxW - rectWidth),
                                    )
                                } else rawLeft
                                val top = if (landscape) {
                                    rawTop.coerceIn(
                                        minOf(0f, boxH - rectHeight),
                                        maxOf(0f, boxH - rectHeight),
                                    )
                                } else rawTop
                                scaleX = scale
                                scaleY = scale
                                translationX = left + rectWidth / 2f -
                                    (base.left + base.width / 2f)
                                translationY = top + rectHeight / 2f -
                                    (base.top + base.height / 2f)
                            },
                    )
                }
            }
        }
        Column(
            Modifier.align(Alignment.CenterStart).width(288.dp).fillMaxHeight()
                .background(Color.Black.copy(alpha = 0.58f), RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp))
                .statusBarsPadding().navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                stringResource(R.string.glass_stage_edit_framing), color = ink,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
            GlassStageFramingSlider(
                stringResource(R.string.glass_stage_zoom), scale,
                if (landscape) 1f..3f else 0.5f..3f, ink,
            ) { scale = it }
            GlassStageFramingSlider(
                stringResource(R.string.glass_stage_move_horizontal),
                offsetX, -0.6f..0.6f, ink,
            ) { offsetX = it }
            GlassStageFramingSlider(
                stringResource(R.string.glass_stage_move_vertical),
                offsetY, -0.6f..0.6f, ink,
            ) { offsetY = it }
            Spacer(Modifier.weight(1f))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.cancel), color = ink,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.clickable(onClick = onCancel)
                        .padding(horizontal = 12.dp, vertical = 14.dp),
                )
                Text(
                    stringResource(R.string.done), color = ink,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { onDone(scale, offsetX, offsetY) }
                        .padding(horizontal = 12.dp, vertical = 14.dp),
                )
            }
        }
    }
}

@Composable
internal fun GlassStageFramingSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    ink: Color,
    onValueChange: (Float) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            label, color = ink, style = MaterialTheme.typography.labelLarge,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        ThinSlider(
            value = ((value - range.start) / (range.endInclusive - range.start))
                .coerceIn(0f, 1f),
            onValueChange = { fraction ->
                onValueChange(
                    range.start + fraction.coerceIn(0f, 1f) *
                        (range.endInclusive - range.start),
                )
            },
            idleHeight = 10.dp,
            activeHeight = 10.dp,
            activeColor = ink,
            inactiveColor = ink.copy(alpha = 0.30f),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
internal fun GlassStageSegment(
    label: String,
    selected: Boolean,
    ink: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val segmentColor by animateColorAsState(
        if (selected) ink.copy(alpha = 0.22f) else Color.Transparent,
        animationSpec = tween(280),
        label = "glassStageSegment",
    )
    Box(
        modifier.clip(RoundedCornerShape(50))
            .background(segmentColor)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                this.selected = selected
            }
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = ink, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
internal fun GlassStageToggleRow(
    label: String,
    checked: Boolean,
    ink: Color,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            color = ink.copy(alpha = if (enabled) 1f else 0.4f),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        IosSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
        )
    }
}
