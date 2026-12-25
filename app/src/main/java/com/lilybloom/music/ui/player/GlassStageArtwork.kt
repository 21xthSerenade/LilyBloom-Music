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
internal fun GlassStageDepthModelOverlay(
    photo: GlassStagePhoto,
    showConfirm: Boolean,
    onConfirmDownload: () -> Unit,
    onDeclineDownload: () -> Unit,
    onCancelDownload: () -> Unit,
) {
    val notice = photo.modelNotice
    if (!showConfirm && !photo.modelDownloading && notice == null) return
    val ink = glassStageSheetInk()
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.42f))
            .pointerInput(Unit) { detectTapGestures { } },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.widthIn(max = 460.dp).fillMaxWidth(0.72f)
                .glassStageSheet(RoundedCornerShape(28.dp))
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (showConfirm && !photo.modelDownloading) {
                Text(
                    stringResource(R.string.glass_stage_depth_model_confirm_title),
                    color = ink,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                Text(
                    stringResource(R.string.glass_stage_depth_model_confirm_body),
                    color = ink.copy(alpha = 0.82f),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                Text(
                    "ORMBG \u00b7 Apache-2.0 \u00b7 MI-GAN \u00b7 MIT",
                    color = ink.copy(alpha = 0.55f),
                    style = MaterialTheme.typography.labelSmall,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        Modifier.clip(RoundedCornerShape(50))
                            .border(1.dp, ink.copy(alpha = 0.35f), RoundedCornerShape(50))
                            .clickable(onClick = onDeclineDownload)
                            .padding(horizontal = 22.dp, vertical = 14.dp),
                    ) {
                        Text(
                            stringResource(R.string.cancel),
                            color = ink,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Box(
                        Modifier.clip(RoundedCornerShape(50))
                            .background(ink)
                            .clickable(onClick = onConfirmDownload)
                            .padding(horizontal = 22.dp, vertical = 14.dp),
                    ) {
                        Text(
                            stringResource(R.string.glass_stage_download_model),
                            color = if (ink == Color.White) Color.Black
                            else MaterialTheme.colorScheme.surface,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            } else if (photo.modelDownloading) {
                val total = OrmbgSegmenter.MODEL_BYTES + MiGanInpainter.MODEL_BYTES
                val downloaded = photo.modelDownloaded.coerceIn(0L, total)
                val percent = (downloaded * 100 / total).toInt()
                Text(
                    stringResource(R.string.glass_stage_depth_model_title),
                    color = ink,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    stringResource(R.string.glass_stage_depth_model_body),
                    color = ink.copy(alpha = 0.82f),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                LinearProgressIndicator(
                    progress = { downloaded.toFloat() / total.toFloat() },
                    modifier = Modifier.fillMaxWidth().height(6.dp)
                        .clip(RoundedCornerShape(50)),
                    color = ink,
                    trackColor = ink.copy(alpha = 0.18f),
                )
                Text(
                    stringResource(
                        R.string.glass_stage_depth_model_progress,
                        percent,
                        "%.1f".format(downloaded / 1_000_000f),
                        "%.1f".format(total / 1_000_000f),
                    ),
                    color = ink.copy(alpha = 0.82f),
                    style = MaterialTheme.typography.labelLarge,
                )
                Text(
                    "ORMBG \u00b7 Apache-2.0 \u00b7 MI-GAN \u00b7 MIT",
                    color = ink.copy(alpha = 0.55f),
                    style = MaterialTheme.typography.labelSmall,
                )
                Box(
                    Modifier.clip(RoundedCornerShape(50))
                        .border(1.dp, ink.copy(alpha = 0.35f), RoundedCornerShape(50))
                        .clickable(onClick = onCancelDownload)
                        .padding(horizontal = 22.dp, vertical = 14.dp),
                ) {
                    Text(
                        stringResource(R.string.cancel),
                        color = ink,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            } else if (notice != null) {
                Text(
                    stringResource(notice),
                    color = ink,
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                Box(
                    Modifier.clip(RoundedCornerShape(50))
                        .background(ink)
                        .clickable { photo.modelNotice = null }
                        .padding(horizontal = 24.dp, vertical = 14.dp),
                ) {
                    Text(
                        stringResource(R.string.got_it),
                        color = if (ink == Color.White) Color.Black
                        else MaterialTheme.colorScheme.surface,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
internal fun rememberGlassStageTilt(enabled: Boolean, calibrateRequest: Int = 0): State<Offset> {
    val context = LocalContext.current
    val policyState = rememberUpdatedState(rememberVisualPerformancePolicy())
    val foreground = rememberIsForeground()
    val tiltState = remember { mutableStateOf(Offset.Zero) }
    var tilt by tiltState
    // Calibration survives foreground and tier changes; only a new
    // calibrate request resets it.
    val calibration = remember {
        object {
            var request = -1
            var baseRoll: Float? = null
            var basePitch: Float? = null
            var samples = 0
        }
    }
    DisposableEffect(enabled, calibrateRequest, foreground) {
        if (!enabled || !foreground) {
            if (!enabled) tilt = Offset.Zero
            return@DisposableEffect onDispose { }
        }
        if (calibration.request != calibrateRequest) {
            calibration.request = calibrateRequest
            calibration.baseRoll = null
            calibration.basePitch = null
            calibration.samples = 0
        }
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = manager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            ?: manager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        var baseRoll = calibration.baseRoll
        var basePitch = calibration.basePitch
        var calibrationSamples = calibration.samples
        var lastWriteMs = 0L
        val rotationMatrix = FloatArray(9)
        val orientationAngles = FloatArray(3)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                // Roll drives horizontal parallax, pitch vertical. In
                // landscape the device axes swap, so map pitch and roll
                // onto the screen axes of the current orientation.
                val (roll, pitch) = if (event.sensor.type == Sensor.TYPE_ROTATION_VECTOR) {
                    SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                    SensorManager.getOrientation(rotationMatrix, orientationAngles)
                    val devicePitch = orientationAngles[1]
                    val deviceRoll = orientationAngles[2]
-devicePitch to deviceRoll
                } else {
                    val gx = event.values.getOrNull(0) ?: return
                    val gy = event.values.getOrNull(1) ?: return
(-gy / 9.81f) to (gx / 9.81f)
                }
                if (calibrationSamples < 16) {
                    // Neutral calibration from the first stable samples.
                    baseRoll = if (baseRoll == null) roll else
                        (baseRoll!! * calibrationSamples + roll) / (calibrationSamples + 1)
                    basePitch = if (basePitch == null) pitch else
                        (basePitch!! * calibrationSamples + pitch) / (calibrationSamples + 1)
                    calibrationSamples++
                    return
                }
                baseRoll = (baseRoll ?: roll) + (roll - (baseRoll ?: roll)) * 0.0002f
                basePitch = (basePitch ?: pitch) + (pitch - (basePitch ?: pitch)) * 0.0002f
                fun axis(delta: Float): Float {
                    val value = (delta / 0.2545f).coerceIn(-1f, 1f)
                    return if (kotlin.math.abs(value) < 0.012f) 0f else value
                }
                val target = Offset(
                    axis(roll - (baseRoll ?: roll)) * policyState.value.parallaxScale,
                    axis(pitch - (basePitch ?: pitch)) * policyState.value.parallaxScale,
                )
                // Low-pass smoothing: responsive, no jitter at rest.
                val next = Offset(
                    tilt.x + (target.x - tilt.x) * 0.308f,
                    tilt.y + (target.y - tilt.y) * 0.308f,
                )
                val nowMs = android.os.SystemClock.uptimeMillis()
                if ((kotlin.math.abs(next.x - tilt.x) > 0.002f ||
                    kotlin.math.abs(next.y - tilt.y) > 0.002f) &&
                    nowMs - lastWriteMs >= policyState.value.sensorMinIntervalMs
                ) {
                    lastWriteMs = nowMs
                    tilt = next
                }
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        if (manager != null && sensor != null) {
            manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        }
        onDispose {
            manager?.unregisterListener(listener)
            calibration.baseRoll = baseRoll
            calibration.basePitch = basePitch
            calibration.samples = calibrationSamples
        }
    }
    return tiltState
}

/** Mean luminance from a coarse sample, for adaptive contrast only. */
internal fun photoLuminance(bitmap: Bitmap, rightRegion: Boolean = false): Float {
    val stepX = (bitmap.width / 32).coerceAtLeast(1)
    val stepY = (bitmap.height / 32).coerceAtLeast(1)
    var total = 0f
    var count = 0
    var y = 0
    val startX = if (rightRegion) (bitmap.width * 0.58f).toInt() else 0
    while (y < bitmap.height) {
        var x = startX
        while (x < bitmap.width) {
            val pixel = bitmap.getPixel(x, y)
            total += 0.2126f * android.graphics.Color.red(pixel) / 255f +
                0.7152f * android.graphics.Color.green(pixel) / 255f +
                0.0722f * android.graphics.Color.blue(pixel) / 255f
            count++
            x += stepX
        }
        y += stepY
    }
    return if (count == 0) 0f else total / count
}

/** Landscape photos cover the scene; portrait photos stay whole in the centre. */
internal data class FitRect(val left: Float, val top: Float, val width: Float, val height: Float)

internal fun isLandscapePhoto(bitmap: Bitmap): Boolean =
    bitmap.width >= bitmap.height * 1.2f

internal fun fitRect(bitmap: Bitmap, boxW: Float, boxH: Float): FitRect {
    val scale = if (isLandscapePhoto(bitmap)) {
        maxOf(boxW / bitmap.width, boxH / bitmap.height)
    } else {
        minOf(boxW / bitmap.width, boxH / bitmap.height)
    }
    val w = bitmap.width * scale
    val h = bitmap.height * scale
    return FitRect((boxW - w) / 2f, (boxH - h) / 2f, w, h)
}

/** Gradient alpha on every edge, so the fitted photo blends into the fill. */
internal fun Modifier.featherEdges(fraction: Float = 0.14f): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val fx = size.width * fraction
            val fy = size.height * fraction
            // Edge strips only: same pixels, a fraction of the DstIn area.
            drawRect(
                brush = Brush.horizontalGradient(
                    0f to Color.Transparent, 1f to Color.Black, startX = 0f, endX = fx,
                ),
                size = androidx.compose.ui.geometry.Size(fx, size.height),
                blendMode = BlendMode.DstIn,
            )
            drawRect(
                brush = Brush.horizontalGradient(
                    0f to Color.Black, 1f to Color.Transparent,
                    startX = size.width - fx, endX = size.width,
                ),
                topLeft = Offset(size.width - fx, 0f),
                size = androidx.compose.ui.geometry.Size(fx, size.height),
                blendMode = BlendMode.DstIn,
            )
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.Transparent, 1f to Color.Black, startY = 0f, endY = fy,
                ),
                size = androidx.compose.ui.geometry.Size(size.width, fy),
                blendMode = BlendMode.DstIn,
            )
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.Black, 1f to Color.Transparent,
                    startY = size.height - fy, endY = size.height,
                ),
                topLeft = Offset(0f, size.height - fy),
                size = androidx.compose.ui.geometry.Size(size.width, fy),
                blendMode = BlendMode.DstIn,
            )
        }

@Composable
internal fun GlassStageBase(
    song: Song,
    photo: GlassStagePhoto,
    usePhoto: Boolean,
    depthOn: Boolean,
    tilt: State<Offset>,
    onCoverLoaded: () -> Unit = {},
) {
    val policy = rememberVisualPerformancePolicy()
    val coverRequest = rememberGlassCoverRequest(song)
    val bitmap = photo.bitmap
    if (!usePhoto || bitmap == null) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            AsyncImage(
                model = coverRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onSuccess = { onCoverLoaded() },
                modifier = Modifier.fillMaxSize().blur((30f * policy.fullscreenBlurScale).dp)
                    .graphicsLayer {
                        scaleX = 1.08f
                        scaleY = 1.08f
                    },
            )
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
            val artSize = minOf(maxHeight * 0.78f, maxWidth * 0.40f)
            AsyncImage(
                model = coverRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.align(Alignment.Center).offset(x = (-24).dp)
                    .size(artSize).clip(RoundedCornerShape(20.dp))
                    .graphicsLayer {
                        translationX = tilt.value.x * -20.9f
                        translationY = tilt.value.y * -14.3f
                    },
            )
        }
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val dens = LocalDensity.current
        val boxW = with(dens) { maxWidth.toPx() }
        val boxH = with(dens) { maxHeight.toPx() }
        val landscapeCover = isLandscapePhoto(bitmap)
        if (!landscapeCover) {
            // Portrait only: blurred fill covers the leftover sides.
            // Cleaned background when depth is on: the original here
            // leaves a blurred subject ghost around the sharp photo.
            Image(
                bitmap = (if (depthOn) photo.cutout?.background ?: bitmap else bitmap)
                    .asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().blur((34f * policy.fullscreenBlurScale).dp)
                    .graphicsLayer { scaleX = 1.10f; scaleY = 1.10f },
            )
        }
        val fitted = if (depthOn) photo.cutout?.background ?: bitmap else bitmap
        val base = fitRect(bitmap, boxW, boxH)
        val effectiveScale = if (landscapeCover) maxOf(photo.scale, 1f) else photo.scale
        val rectWidth = base.width * effectiveScale
        val rectHeight = base.height * effectiveScale
        val rawLeft = boxW / 2f - rectWidth / 2f + photo.offsetX * boxW
        val rawTop = boxH / 2f - rectHeight / 2f + photo.offsetY * boxH
        val rect = FitRect(
            left = if (landscapeCover) {
                rawLeft.coerceIn(minOf(0f, boxW - rectWidth), maxOf(0f, boxW - rectWidth))
            } else {
                rawLeft
            },
            top = if (landscapeCover) {
                rawTop.coerceIn(minOf(0f, boxH - rectHeight), maxOf(0f, boxH - rectHeight))
            } else {
                rawTop
            },
            width = rectWidth,
            height = rectHeight,
        )
        // Zoom is a layer transform over the fitted size, so the feather
        // offscreen layer stays viewport-sized instead of growing to 3x.
        Image(
            bitmap = fitted.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier
                .offset { IntOffset(base.left.roundToInt(), base.top.roundToInt()) }
                .requiredSize(with(dens) { base.width.toDp() }, with(dens) { base.height.toDp() })
                .then(if (landscapeCover) Modifier else Modifier.featherEdges(0.08f))
                .graphicsLayer {
                    val zoom = effectiveScale * if (landscapeCover) 1.04f else 1f
                    scaleX = zoom
                    scaleY = zoom
                    translationX = rect.left + rect.width / 2f -
                        (base.left + base.width / 2f) + tilt.value.x * -4.4f
                    translationY = rect.top + rect.height / 2f -
                        (base.top + base.height / 2f) + tilt.value.y * -3.3f
                },
        )
        val cutout = photo.cutout
        if (depthOn && cutout != null) {
            // Subject at its original place and size on the same photo canvas.
            val b = cutout.bounds
            // Same scale about the photo centre as the background, so the
            // subject stays registered over its inpainted hole at rest.
            val baseScale = if (landscapeCover) 1.04f else 1f
            val personLeft = rect.left + rect.width / 2f +
                (b.left * rect.width - rect.width / 2f) * baseScale
            val personTop = rect.top + rect.height / 2f +
                (b.top * rect.height - rect.height / 2f) * baseScale
            Image(
                bitmap = cutout.person.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier
                    .offset {
                        IntOffset(personLeft.roundToInt(), personTop.roundToInt())
                    }
                    .requiredSize(
                        with(dens) {
                            (rect.width * (b.right - b.left) * baseScale).toDp()
                        },
                        with(dens) {
                            (rect.height * (b.bottom - b.top) * baseScale).toDp()
                        },
                    )
                    .graphicsLayer {
                        rotationY = tilt.value.x * 3.08f
                        rotationX = -tilt.value.y * 2.64f
                        translationX = tilt.value.x * 13.2f
                        translationY = tilt.value.y * 9.9f
                        cameraDistance = 14f * density
                    },
            )
        }
        val luminance = remember(bitmap) { photoLuminance(bitmap) }
        val brightShare = ((luminance - 0.72f) / 0.23f).coerceIn(0f, 1f)
        val scrimAlpha = 0.18f + brightShare * 0.28f
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(
                    0f to Color.Black.copy(alpha = scrimAlpha),
                    0.42f to Color.Black.copy(alpha = scrimAlpha * 0.55f),
                    0.68f to Color.Black.copy(alpha = scrimAlpha * 0.72f),
                    1f to Color.Black.copy(alpha = scrimAlpha),
                ),
            ),
        )
    }
}

@Composable
internal fun Modifier.glassStageSurface(style: GlassStageStyle, shape: RoundedCornerShape): Modifier {
    val glassOn = LocalLiquidGlassEnabled.current
    return when {
        style == GlassStageStyle.Liquid && glassOn ->
            liquidGlass(shape, surfaceTint = Color.White.copy(alpha = 0.16f))
        style == GlassStageStyle.DarkLiquid && glassOn ->
            liquidGlass(
                shape,
                surfaceTint = Color.Black.copy(alpha = 0.46f),
                material = GlassMaterial.StrongDark,
            )
        style == GlassStageStyle.DarkLiquid ->
            background(Color.Black.copy(alpha = 0.78f), shape)
                .border(1.dp, Color.White.copy(alpha = 0.18f), shape)
        style == GlassStageStyle.Liquid ->
            background(Color.White.copy(alpha = 0.20f), shape)
                .border(1.dp, Color.White.copy(alpha = 0.30f), shape)
        else ->
            background(MaterialTheme.colorScheme.surface.copy(alpha = 0.94f), shape)
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f), shape)
    }
}

@Composable
internal fun glassStageInk(style: GlassStageStyle): Color =
    if (style == GlassStageStyle.Default) MaterialTheme.colorScheme.onSurface else Color.White

/** Sheet glass follows Appearance; off is flat surface. */
@Composable
internal fun Modifier.glassStageSheet(shape: RoundedCornerShape): Modifier {
    val glassOn = LocalLiquidGlassEnabled.current
    return if (glassOn) {
        liquidGlass(shape, surfaceTint = Color.Black.copy(alpha = 0.38f))
    } else {
        background(MaterialTheme.colorScheme.surface, shape)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f), shape)
    }
}

@Composable
internal fun glassStageSheetInk(): Color =
    if (LocalLiquidGlassEnabled.current) Color.White else MaterialTheme.colorScheme.onSurface

/**
 * Isolated artwork media: Audio/Video fetching, loading and rendering live
 * here only. Timer, lyrics, progress, volume and playback state stay outside.
 */
/** Audio/Video choice: 48 dp touch, compact visual label. */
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
            var videoRendered by remember(videoId) { mutableStateOf(false) }
            val videoUnavailable by MusicVideoEngine.unavailable.collectAsStateWithLifecycle()
            val videoDiagnostics by MusicVideoEngine.diagnostics.collectAsStateWithLifecycle()
            // Thumbnail only until frames land; never over the picture.
            if (!videoRendered) AsyncImage(
                model = rememberGlassArtRequest(thumbnailUrl, 720),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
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
            val videoLoading = isVideo && pictureAllowed && !videoRendered &&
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
            val diagnostics = videoDiagnostics?.takeIf { it.videoId == videoId }
            if (isVideo && !videoRendered && diagnostics != null &&
                (videoId in videoUnavailable || videoLoading || versionPending)
            ) {
                Text(
                    "${diagnostics.stage}: " +
                        diagnostics.detail.lineSequence().firstOrNull().orEmpty(),
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.BottomStart)
                        .padding(start = 8.dp, bottom = 56.dp)
                        .widthIn(max = 260.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                )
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
