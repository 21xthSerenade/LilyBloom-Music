package com.lilybloom.music.ui.player

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.lilybloom.music.R
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.playback.PlaybackPosition
import com.lilybloom.music.ui.components.GlassMaterial
import com.lilybloom.music.ui.components.IosSwitch
import com.lilybloom.music.ui.components.LocalAppBackdrop
import com.lilybloom.music.ui.components.LocalLiquidGlassEnabled
import com.lilybloom.music.ui.components.backdrop.backdrops.layerBackdrop
import com.lilybloom.music.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.lilybloom.music.ui.components.liquidGlass
import com.lilybloom.music.ui.poster.PosterSubjectCutout
import com.lilybloom.music.ui.poster.cutOutPerson
import com.lilybloom.music.ui.poster.loadPosterPhoto
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class KartuStage { Display, Setup, Active }
private enum class KartuOrientation { Portrait, Landscape }
private enum class KartuStyle { Default, Liquid, DarkLiquid }
private enum class KartuLayer { Above, Behind }
private enum class KartuSource { Cover, Photo }

private class KartuPhoto {
    var bitmap by mutableStateOf<Bitmap?>(null)
    var cutout by mutableStateOf<PosterSubjectCutout?>(null)
    var scale by mutableFloatStateOf(1f)
    var offsetX by mutableFloatStateOf(0f)
    var offsetY by mutableFloatStateOf(0f)
}

@Composable
fun KartuKacaHost(
    song: Song,
    queue: List<Song>,
    queueIndex: Int,
    lyrics: List<LyricLine>?,
    isPlaying: Boolean,
    position: PlaybackPosition,
    durationMs: Long,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    onJumpTo: (Int) -> Unit,
    onClose: () -> Unit,
    onClassic: () -> Unit = onClose,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var stage by remember { mutableStateOf(KartuStage.Display) }
    var orientation by remember { mutableStateOf(KartuOrientation.Landscape) }
    var style by remember { mutableStateOf(KartuStyle.Liquid) }
    var layer by remember { mutableStateOf(KartuLayer.Above) }
    var source by remember { mutableStateOf(KartuSource.Cover) }
    var depth by remember { mutableStateOf(true) }
    var motion3d by remember { mutableStateOf(true) }
    val portraitPhoto = remember { KartuPhoto() }
    val landscapePhoto = remember { KartuPhoto() }
    val photo = if (orientation == KartuOrientation.Portrait) portraitPhoto else landscapePhoto

    fun pickInto(target: KartuPhoto, uri: android.net.Uri?) {
        if (uri == null) return
        scope.launch {
            val bitmap = loadPosterPhoto(context, uri, 2048) ?: return@launch
            target.bitmap = bitmap
            target.cutout = null
            target.scale = 1f
            target.offsetX = 0f
            target.offsetY = 0f
            target.cutout = runCatching { cutOutPerson(bitmap) }.getOrNull()
        }
    }
    val pickPortrait = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { pickInto(portraitPhoto, it) }
    val pickLandscape = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { pickInto(landscapePhoto, it) }
    fun launchPicker() {
        val request = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        if (orientation == KartuOrientation.Landscape) {
            pickLandscape.launch(request)
        } else {
            pickPortrait.launch(request)
        }
    }

    BackHandler {
        when (stage) {
            KartuStage.Active -> stage = KartuStage.Setup
            KartuStage.Setup -> stage = KartuStage.Display
            KartuStage.Display -> onClose()
        }
    }

    when (stage) {
        KartuStage.Display -> {
            KartuDisplaySheet(
                song = song,
                onUpright = onClose,
                onClassic = onClassic,
                onKartuKaca = { stage = KartuStage.Setup },
                onDismiss = onClose,
            )
            return
        }
        KartuStage.Setup -> {
            KartuSetup(
                song = song,
                orientation = orientation,
                style = style,
                layer = layer,
                source = source,
                depth = depth,
                motion3d = motion3d,
                photo = photo,
                onOrientation = { orientation = it },
                onStyle = { style = it },
                onLayer = { layer = it },
                onSource = { source = it },
                onDepth = { depth = it },
                onMotion3d = { motion3d = it },
                onPickPhoto = { launchPicker() },
                onRemovePhoto = {
                    photo.bitmap = null
                    photo.cutout = null
                },
                onCancel = { stage = KartuStage.Display },
                onStart = { stage = KartuStage.Active },
            )
            return
        }
        KartuStage.Active -> Unit
    }

    val activity = context as? Activity
    DisposableEffect(orientation) {
        activity?.requestedOrientation = if (orientation == KartuOrientation.Landscape) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
        onDispose { activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }

    val tilt = rememberKartuTilt(motion3d)
    val backdrop = rememberLayerBackdrop()
    val usePhoto = source == KartuSource.Photo && photo.bitmap != null
    val depthOn = usePhoto && depth && photo.cutout?.background != null

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
            KartuBase(song, photo, usePhoto, depthOn, orientation, tilt)
        }
        CompositionLocalProvider(LocalAppBackdrop provides backdrop) {
            val content: @Composable () -> Unit = {
                if (orientation == KartuOrientation.Portrait) {
                    Column(
                        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                            .padding(start = 16.dp, end = 16.dp, top = 58.dp, bottom = 16.dp),
                    ) {
                        KartuSongCard(
                            song, style, isPlaying, position, durationMs,
                            onPlayPause, onNext, onPrevious, onSeekFraction,
                            compact = true,
                            modifier = Modifier.fillMaxWidth().graphicsLayer {
                                rotationX = -tilt.y * 4f
                                translationX = tilt.x * 8f
                                cameraDistance = 18f * density
                            },
                        )
                        Spacer(Modifier.height(150.dp))
                        KartuSidePanel(
                            queue, queueIndex, lyrics, position, durationMs,
                            onJumpTo, onSeekFraction,
                            modifier = Modifier.fillMaxWidth().weight(1f),
                        )
                    }
                } else {
                    Row(
                        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                            .padding(start = 16.dp, end = 16.dp, top = 58.dp, bottom = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        KartuSongCard(
                            song, style, isPlaying, position, durationMs,
                            onPlayPause, onNext, onPrevious, onSeekFraction,
                            compact = false,
                            modifier = Modifier.width(300.dp).fillMaxHeight().graphicsLayer {
                                rotationY = tilt.x * -6f
                                rotationX = -tilt.y * 4f
                                translationX = tilt.x * 10f
                                translationY = tilt.y * 8f
                                cameraDistance = 18f * density
                            },
                        )
                        Spacer(Modifier.weight(0.55f))
                        KartuSidePanel(
                            queue, queueIndex, lyrics, position, durationMs,
                            onJumpTo, onSeekFraction,
                            modifier = Modifier.weight(1.45f).fillMaxHeight().graphicsLayer {
                                rotationY = tilt.x * 5f
                                translationX = tilt.x * 14f
                                cameraDistance = 18f * density
                            },
                        )
                    }
                }
            }
            if (depthOn && layer == KartuLayer.Behind) {
                content()
                KartuSubject(photo, orientation, tilt)
            } else {
                if (depthOn) KartuSubject(photo, orientation, tilt)
                content()
            }
            KartuPill(
                icon = { Icon(Icons.AutoMirrored.Rounded.ExitToApp, null, Modifier.size(18.dp)) },
                text = stringResource(R.string.kartu_exit),
                style = style,
                onClick = onClose,
                modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(16.dp),
            )
            KartuPill(
                icon = { Icon(Icons.Rounded.Settings, null, Modifier.size(18.dp)) },
                text = stringResource(R.string.settings),
                style = style,
                onClick = { stage = KartuStage.Setup },
                modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(16.dp),
            )
        }
    }
}

@Composable
private fun rememberKartuTilt(enabled: Boolean): Offset {
    val context = LocalContext.current
    var tilt by remember { mutableStateOf(Offset.Zero) }
    DisposableEffect(enabled) {
        if (!enabled) {
            tilt = Offset.Zero
            return@DisposableEffect onDispose { }
        }
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = manager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        var baseX: Float? = null
        var baseY: Float? = null
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val x = event.values.getOrNull(0) ?: return
                val y = event.values.getOrNull(1) ?: return
                if (baseX == null) { baseX = x; baseY = y }
                val target = Offset(
                    ((x - (baseX ?: x)) / 4.5f).coerceIn(-1f, 1f),
                    ((y - (baseY ?: y)) / 4.5f).coerceIn(-1f, 1f),
                )
                tilt = Offset(
                    tilt.x + (target.x - tilt.x) * 0.12f,
                    tilt.y + (target.y - tilt.y) * 0.12f,
                )
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        if (manager != null && sensor != null) {
            manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        }
        onDispose { manager?.unregisterListener(listener) }
    }
    return if (enabled) tilt else Offset.Zero
}

/** Fitted photo rect inside the scene; portrait keeps to the middle band. */
private data class FitRect(val left: Float, val top: Float, val width: Float, val height: Float)

private fun fitRect(
    bitmap: Bitmap,
    boxW: Float,
    boxH: Float,
    orientation: KartuOrientation,
): FitRect {
    val bandTop = if (orientation == KartuOrientation.Portrait) boxH * 0.34f else 0f
    val bandH = if (orientation == KartuOrientation.Portrait) boxH * 0.34f else boxH
    val scale = minOf(boxW / bitmap.width, bandH / bitmap.height)
    val w = bitmap.width * scale
    val h = bitmap.height * scale
    return FitRect((boxW - w) / 2f, bandTop + (bandH - h) / 2f, w, h)
}

/** Gradient alpha on every edge, so the fitted photo blends into the fill. */
private fun Modifier.featherEdges(fraction: Float = 0.14f): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val fx = size.width * fraction
            val fy = size.height * fraction
            drawRect(
                brush = Brush.horizontalGradient(
                    0f to Color.Transparent, 1f to Color.Black, startX = 0f, endX = fx,
                ),
                blendMode = BlendMode.DstIn,
            )
            drawRect(
                brush = Brush.horizontalGradient(
                    0f to Color.Black, 1f to Color.Transparent,
                    startX = size.width - fx, endX = size.width,
                ),
                blendMode = BlendMode.DstIn,
            )
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.Transparent, 1f to Color.Black, startY = 0f, endY = fy,
                ),
                blendMode = BlendMode.DstIn,
            )
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.Black, 1f to Color.Transparent,
                    startY = size.height - fy, endY = size.height,
                ),
                blendMode = BlendMode.DstIn,
            )
        }

@Composable
private fun KartuBase(
    song: Song,
    photo: KartuPhoto,
    usePhoto: Boolean,
    depthOn: Boolean,
    orientation: KartuOrientation,
    tilt: Offset,
) {
    val bitmap = photo.bitmap
    if (!usePhoto || bitmap == null) {
        AsyncImage(
            model = song.thumbnailUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().blur(30.dp)
                .graphicsLayer { translationX = tilt.x * -14f; translationY = tilt.y * -10f },
        )
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.42f)))
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val boxW = with(density) { maxWidth.toPx() }
        val boxH = with(density) { maxHeight.toPx() }
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().blur(34.dp)
                .graphicsLayer { translationX = tilt.x * -10f; translationY = tilt.y * -8f },
        )
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.30f)))
        val fitted = if (depthOn) photo.cutout?.background ?: bitmap else bitmap
        val rect = fitRect(bitmap, boxW, boxH, orientation)
        Image(
            bitmap = fitted.asImageBitmap(),
            contentDescription = null,
            modifier = Modifier
                .offset { IntOffset(rect.left.roundToInt(), rect.top.roundToInt()) }
                .size(with(density) { rect.width.toDp() }, with(density) { rect.height.toDp() })
                .featherEdges()
                .graphicsLayer {
                    scaleX = photo.scale; scaleY = photo.scale
                    translationX = photo.offsetX * boxW + tilt.x * -18f
                    translationY = photo.offsetY * boxH + tilt.y * -14f
                },
        )
    }
}

@Composable
private fun KartuSubject(photo: KartuPhoto, orientation: KartuOrientation, tilt: Offset) {
    val bitmap = photo.bitmap ?: return
    val cutout = photo.cutout ?: return
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val boxW = with(density) { maxWidth.toPx() }
        val boxH = with(density) { maxHeight.toPx() }
        val rect = fitRect(bitmap, boxW, boxH, orientation)
        val bounds = cutout.bounds
        val subjectW = (bounds.right - bounds.left) * rect.width
        val subjectH = (bounds.bottom - bounds.top) * rect.height
        // Portrait: clipped to the middle band, never over title or tabs.
        val clipModifier = if (orientation == KartuOrientation.Portrait) {
            Modifier
                .offset { IntOffset(0, (boxH * 0.30f).roundToInt()) }
                .size(maxWidth, with(density) { (boxH * 0.42f).toDp() })
                .clip(RoundedCornerShape(0.dp))
        } else {
            Modifier.fillMaxSize()
        }
        Box(clipModifier) {
            Image(
                bitmap = cutout.person.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier
                    .offset {
                        val topShift = if (orientation == KartuOrientation.Portrait) {
                            boxH * 0.30f
                        } else {
                            0f
                        }
                        IntOffset(
                            (rect.left + bounds.left * rect.width).roundToInt(),
                            (rect.top + bounds.top * rect.height - topShift).roundToInt(),
                        )
                    }
                    .size(
                        with(density) { subjectW.toDp() },
                        with(density) { subjectH.toDp() },
                    )
                    .graphicsLayer {
                        scaleX = photo.scale; scaleY = photo.scale
                        translationX = photo.offsetX * boxW + tilt.x * 26f
                        translationY = photo.offsetY * boxH + tilt.y * 20f
                    },
            )
        }
    }
}

@Composable
private fun Modifier.kartuSurface(style: KartuStyle, shape: RoundedCornerShape): Modifier {
    val glassOn = LocalLiquidGlassEnabled.current
    return when {
        style == KartuStyle.Liquid && glassOn ->
            liquidGlass(shape, surfaceTint = Color.White.copy(alpha = 0.16f))
        style == KartuStyle.DarkLiquid && glassOn ->
            liquidGlass(shape, surfaceTint = Color.Black.copy(alpha = 0.42f), material = GlassMaterial.Clear)
        style == KartuStyle.DarkLiquid ->
            background(Color.Black.copy(alpha = 0.72f), shape)
                .border(1.dp, Color.White.copy(alpha = 0.18f), shape)
        style == KartuStyle.Liquid ->
            background(Color.White.copy(alpha = 0.20f), shape)
                .border(1.dp, Color.White.copy(alpha = 0.30f), shape)
        else ->
            background(MaterialTheme.colorScheme.surface.copy(alpha = 0.94f), shape)
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f), shape)
    }
}

@Composable
private fun kartuInk(style: KartuStyle): Color =
    if (style == KartuStyle.Default) MaterialTheme.colorScheme.onSurface else Color.White

@Composable
private fun KartuPill(
    icon: @Composable () -> Unit,
    text: String,
    style: KartuStyle,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.kartuSurface(style, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides kartuInk(style),
        ) {
            icon()
            Text(text, style = MaterialTheme.typography.labelLarge, color = kartuInk(style))
        }
    }
}

@Composable
private fun KartuSongCard(
    song: Song,
    style: KartuStyle,
    isPlaying: Boolean,
    position: PlaybackPosition,
    durationMs: Long,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val ink = kartuInk(style)
    var scrubbing by remember { mutableStateOf<Float?>(null) }
    Column(
        modifier.kartuSurface(style, RoundedCornerShape(26.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (compact) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AsyncImage(
                    model = song.thumbnailUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(88.dp).clip(RoundedCornerShape(16.dp)),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(song.title, style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold, color = ink, maxLines = 2,
                        overflow = TextOverflow.Ellipsis)
                    Text(song.artist, style = MaterialTheme.typography.bodyMedium,
                        color = ink.copy(alpha = 0.75f), maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                }
            }
        } else {
            AsyncImage(
                model = song.thumbnailUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false)
                    .height(240.dp).clip(RoundedCornerShape(18.dp)),
            )
            Text(song.title, style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold, color = ink, maxLines = 2,
                overflow = TextOverflow.Ellipsis)
            Text(song.artist, style = MaterialTheme.typography.bodyMedium,
                color = ink.copy(alpha = 0.75f), maxLines = 1,
                overflow = TextOverflow.Ellipsis)
        }
        PlayerScrubber(
            shown = {
                scrubbing ?: if (durationMs > 0L) {
                    (position.positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
                } else 0f
            },
            durationMs = durationMs,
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
            IconButton(onClick = onPrevious, modifier = Modifier.size(52.dp)) {
                Icon(Icons.Rounded.SkipPrevious, null, tint = ink, modifier = Modifier.size(34.dp))
            }
            IconButton(onClick = onPlayPause, modifier = Modifier.size(64.dp)) {
                Icon(
                    if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    null, tint = ink, modifier = Modifier.size(42.dp),
                )
            }
            IconButton(onClick = onNext, modifier = Modifier.size(52.dp)) {
                Icon(Icons.Rounded.SkipNext, null, tint = ink, modifier = Modifier.size(34.dp))
            }
        }
    }
}

/** Right side, no big glass panel: lyrics left, queue right, plain on the photo. */
@Composable
private fun KartuSidePanel(
    queue: List<Song>,
    queueIndex: Int,
    lyrics: List<LyricLine>?,
    position: PlaybackPosition,
    durationMs: Long,
    onJumpTo: (Int) -> Unit,
    onSeekFraction: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        KartuLyricsColumn(lyrics, position, durationMs, onSeekFraction, Modifier.weight(1.1f).fillMaxHeight())
        KartuQueueColumn(queue, queueIndex, onJumpTo, Modifier.weight(1f).fillMaxHeight())
    }
}

@Composable
private fun KartuColumnHeader(text: String) {
    Box(
        Modifier.clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.22f))
            .padding(horizontal = 14.dp, vertical = 6.dp),
    ) {
        Text(text, color = Color.White, style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold)
    }
}

private val kartuTextShadow = Shadow(Color.Black.copy(alpha = 0.55f), Offset(0f, 2f), 8f)

@Composable
private fun KartuLyricsColumn(
    lyrics: List<LyricLine>?,
    position: PlaybackPosition,
    durationMs: Long,
    onSeekFraction: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        KartuColumnHeader(stringResource(R.string.kartu_lyrics))
        val lines = lyrics.orEmpty().filter { it.text.isNotBlank() }
        if (lines.isEmpty()) {
            Text(
                stringResource(R.string.kartu_no_lyrics),
                color = Color.White.copy(alpha = 0.8f),
                style = MaterialTheme.typography.bodyLarge.copy(shadow = kartuTextShadow),
            )
        } else {
            val currentIndex = lines.indexOfLast { it.timeMs <= position.positionMs }
            val listState = rememberLazyListState()
            LaunchedEffect(currentIndex) {
                if (currentIndex >= 0) {
                    listState.animateScrollToItem((currentIndex - 2).coerceAtLeast(0))
                }
            }
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                itemsIndexed(lines, key = { index, line -> "$index-${line.timeMs}" }) { index, line ->
                    val current = index == currentIndex
                    Text(
                        line.text,
                        color = if (current) Color.White else Color.White.copy(alpha = 0.62f),
                        style = (if (current) MaterialTheme.typography.titleMedium
                        else MaterialTheme.typography.bodyLarge).copy(shadow = kartuTextShadow),
                        fontWeight = if (current) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                            .clickable {
                                if (durationMs > 0L) {
                                    onSeekFraction(
                                        (line.timeMs.toFloat() / durationMs).coerceIn(0f, 1f),
                                    )
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 7.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun KartuQueueColumn(
    queue: List<Song>,
    queueIndex: Int,
    onJumpTo: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        KartuColumnHeader(stringResource(R.string.kartu_up_next))
        val listState = rememberLazyListState()
        LaunchedEffect(queueIndex) {
            if (queueIndex in queue.indices) listState.scrollToItem(queueIndex)
        }
        // Autoplay radio refills this queue in the playback service when it runs out.
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
            itemsIndexed(queue, key = { index, item -> "$index-${item.videoId}" }) { index, item ->
                val current = index == queueIndex
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .background(if (current) Color.White.copy(alpha = 0.20f) else Color.Transparent)
                        .clickable { onJumpTo(index) }
                        .padding(7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    AsyncImage(item.thumbnailUrl, null, contentScale = ContentScale.Crop,
                        modifier = Modifier.size(42.dp).clip(RoundedCornerShape(9.dp)))
                    Column(Modifier.weight(1f)) {
                        Text(item.title, color = Color.White, maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyLarge.copy(shadow = kartuTextShadow),
                            fontWeight = if (current) FontWeight.Bold else FontWeight.Normal)
                        Text(item.artist, color = Color.White.copy(alpha = 0.72f), maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall.copy(shadow = kartuTextShadow))
                    }
                }
            }
        }
    }
}

@Composable
private fun KartuChip(label: String, selected: Boolean, ink: Color, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(50))
            .background(if (selected) ink.copy(alpha = 0.22f) else ink.copy(alpha = 0.08f))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
    ) {
        Text(label, color = ink, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun KartuDisplaySheet(
    song: Song,
    onUpright: () -> Unit,
    onClassic: () -> Unit,
    onKartuKaca: () -> Unit,
    onDismiss: () -> Unit,
) {
    val ink = MaterialTheme.colorScheme.onSurface
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f))
            .clickable(onClick = onDismiss)
            .statusBarsPadding().navigationBarsPadding().padding(16.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier.fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(30.dp))
                .clickable(enabled = false) {}
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                stringResource(R.string.kartu_player_display),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold, color = ink,
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                KartuDisplayOption(
                    song, stringResource(R.string.kartu_upright), selected = true,
                    landscape = false, ink = ink, modifier = Modifier.weight(1f),
                    onClick = onUpright,
                )
                KartuDisplayOption(
                    song, stringResource(R.string.kartu_classic), selected = false,
                    landscape = true, ink = ink, modifier = Modifier.weight(1f),
                    onClick = onClassic,
                )
                KartuDisplayOption(
                    song, stringResource(R.string.kartu_kaca), selected = false,
                    landscape = true, ink = ink, modifier = Modifier.weight(1f),
                    onClick = onKartuKaca,
                )
            }
        }
    }
}

@Composable
private fun KartuDisplayOption(
    song: Song,
    label: String,
    selected: Boolean,
    landscape: Boolean,
    ink: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier.clickable(onClick = onClick),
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
            AsyncImage(song.thumbnailUrl, null, contentScale = ContentScale.Crop,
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
private fun KartuSetup(
    song: Song,
    orientation: KartuOrientation,
    style: KartuStyle,
    layer: KartuLayer,
    source: KartuSource,
    depth: Boolean,
    motion3d: Boolean,
    photo: KartuPhoto,
    onOrientation: (KartuOrientation) -> Unit,
    onStyle: (KartuStyle) -> Unit,
    onLayer: (KartuLayer) -> Unit,
    onSource: (KartuSource) -> Unit,
    onDepth: (Boolean) -> Unit,
    onMotion3d: (Boolean) -> Unit,
    onPickPhoto: () -> Unit,
    onRemovePhoto: () -> Unit,
    onCancel: () -> Unit,
    onStart: () -> Unit,
) {
    val ink = MaterialTheme.colorScheme.onSurface
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f))
            .statusBarsPadding().navigationBarsPadding().padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(30.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onCancel) { Icon(Icons.Rounded.Close, null, tint = ink) }
                Text(
                    stringResource(R.string.kartu_kaca),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold, color = ink,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onStart) { Icon(Icons.Rounded.Check, null, tint = ink) }
            }
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KartuChip(stringResource(R.string.kartu_portrait),
                        orientation == KartuOrientation.Portrait, ink) {
                        onOrientation(KartuOrientation.Portrait)
                    }
                    KartuChip(stringResource(R.string.kartu_landscape),
                        orientation == KartuOrientation.Landscape, ink) {
                        onOrientation(KartuOrientation.Landscape)
                    }
                }
                Text(stringResource(R.string.kartu_card_background), color = ink,
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(50))
                        .background(ink.copy(alpha = 0.08f)).padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    KartuSegment(stringResource(R.string.kartu_cover),
                        source == KartuSource.Cover, ink, Modifier.weight(1f)) {
                        onSource(KartuSource.Cover)
                    }
                    KartuSegment(stringResource(R.string.kartu_own_photo),
                        source == KartuSource.Photo, ink, Modifier.weight(1f)) {
                        onSource(KartuSource.Photo)
                    }
                }
                if (source == KartuSource.Photo) {
                    Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        Text(
                            stringResource(R.string.kartu_change_photo),
                            color = ink, style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.clickable(onClick = onPickPhoto)
                                .padding(vertical = 6.dp),
                        )
                        if (photo.bitmap != null) {
                            Text(
                                stringResource(R.string.kartu_remove_photo),
                                color = ink.copy(alpha = 0.75f),
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.clickable(onClick = onRemovePhoto)
                                    .padding(vertical = 6.dp),
                            )
                        }
                    }
                    if (photo.bitmap != null) {
                        Text(stringResource(R.string.kartu_pinch_note),
                            color = ink.copy(alpha = 0.7f),
                            style = MaterialTheme.typography.bodySmall)
                        Box(
                            Modifier.fillMaxWidth()
                                .height(if (orientation == KartuOrientation.Portrait) 280.dp else 190.dp)
                                .clip(RoundedCornerShape(22.dp))
                                .background(Color.Black)
                                .pointerInput(photo) {
                                    detectTransformGestures { _, pan, zoom, _ ->
                                        photo.scale = (photo.scale * zoom).coerceIn(1f, 3f)
                                        photo.offsetX = (photo.offsetX + pan.x / size.width)
                                            .coerceIn(-0.6f, 0.6f)
                                        photo.offsetY = (photo.offsetY + pan.y / size.height)
                                            .coerceIn(-0.6f, 0.6f)
                                    }
                                },
                        ) {
                            Image(
                                bitmap = photo.bitmap!!.asImageBitmap(),
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize().graphicsLayer {
                                    scaleX = photo.scale
                                    scaleY = photo.scale
                                    translationX = photo.offsetX * size.width
                                    translationY = photo.offsetY * size.height
                                },
                            )
                        }
                    }
                    KartuToggleRow(stringResource(R.string.kartu_depth_effect), depth, ink, onDepth)
                }
                KartuToggleRow(stringResource(R.string.kartu_motion_3d), motion3d, ink, onMotion3d)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KartuChip(stringResource(R.string.kartu_style_default),
                        style == KartuStyle.Default, ink) { onStyle(KartuStyle.Default) }
                    KartuChip(stringResource(R.string.kartu_style_liquid),
                        style == KartuStyle.Liquid, ink) { onStyle(KartuStyle.Liquid) }
                    KartuChip(stringResource(R.string.kartu_style_dark_liquid),
                        style == KartuStyle.DarkLiquid, ink) { onStyle(KartuStyle.DarkLiquid) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KartuChip(stringResource(R.string.kartu_layer_above),
                        layer == KartuLayer.Above, ink) { onLayer(KartuLayer.Above) }
                    KartuChip(stringResource(R.string.kartu_layer_behind),
                        layer == KartuLayer.Behind, ink) { onLayer(KartuLayer.Behind) }
                }
                Text(stringResource(R.string.kartu_landscape_note),
                    color = ink.copy(alpha = 0.7f),
                    style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun KartuSegment(
    label: String,
    selected: Boolean,
    ink: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier.clip(RoundedCornerShape(50))
            .background(if (selected) ink.copy(alpha = 0.22f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = ink, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun KartuToggleRow(
    label: String,
    checked: Boolean,
    ink: Color,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = ink, style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f))
        IosSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
