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
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.padding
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
import com.lilybloom.music.ui.components.IosSwitch
import com.lilybloom.music.ui.components.LocalAppBackdrop
import com.lilybloom.music.ui.components.LocalLiquidGlassEnabled
import com.lilybloom.music.ui.components.backdrop.backdrops.layerBackdrop
import com.lilybloom.music.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.lilybloom.music.ui.components.liquidGlass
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
        if (true) {
            val prismalBackdrop = com.styropyr0.prismal.sources.emptyGlassSource()
            var localValue by androidx.compose.runtime.remember(value) {
                androidx.compose.runtime.mutableFloatStateOf(value)
            }
            com.styropyr0.prismal.components.PrismalGlassSlider(
                value = { localValue },
                onValueChange = { localValue = it; onValueChange(it) },
                valueRange = range,
                visibilityThreshold = 0.001f,
            chromaticAberration = 1.5f,
                backdrop = prismalBackdrop,
                accentColor = Color.White,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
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
                activeColor = Color(0xFF34C759),
                inactiveColor = ink.copy(alpha = 0.30f),
                modifier = Modifier.fillMaxWidth(),
            )
        }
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
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label, color = ink, style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp)
                .basicMarquee(iterations = Int.MAX_VALUE, repeatDelayMillis = 1600),
        )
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
