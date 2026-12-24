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
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private enum class GlassCardStage { Display, Setup, Active }
private enum class GlassCardOrientation { Portrait, Landscape }
private enum class GlassCardStyle { Default, Liquid, DarkLiquid }
private enum class GlassCardLayer { Above, Behind }
private enum class GlassCardSource { Cover, Photo }
private enum class GlassCardPlayerBackground { CoverFog, SolidColor }
private enum class GlassCardPanelTab { Lyrics, UpNext }
private enum class GlassCardDepthState { Idle, Loading, Success, Failed, Cancelled }

private tailrec fun Context.findGlassCardActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findGlassCardActivity()
    else -> null
}

private class GlassCardPhoto {
    var bitmap by mutableStateOf<Bitmap?>(null)
    var cutout by mutableStateOf<PosterSubjectCutout?>(null)
    var depthState by mutableStateOf(GlassCardDepthState.Idle)
    val processing: Boolean get() = depthState == GlassCardDepthState.Loading
    var progress by mutableFloatStateOf(0f)
    var job: Job? = null
    var generation = 0
    var scale by mutableFloatStateOf(1f)
    var offsetX by mutableFloatStateOf(0f)
    var offsetY by mutableFloatStateOf(0f)
}

@Composable
fun GlassCardHost(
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
    liked: Boolean = false,
    onToggleLike: () -> Unit = {},
    isVideo: Boolean = false,
    onSelectAudio: () -> Unit = {},
    onSelectVideo: () -> Unit = {},
    onClose: () -> Unit,
    onClassic: () -> Unit = onClose,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("glass_card", Context.MODE_PRIVATE) }
    var stage by remember { mutableStateOf(GlassCardStage.Display) }
    var orientation by remember { mutableStateOf(
        runCatching { GlassCardOrientation.valueOf(prefs.getString("orientation", null) ?: "") }
            .getOrDefault(GlassCardOrientation.Landscape)) }
    var style by remember { mutableStateOf(
        runCatching { GlassCardStyle.valueOf(prefs.getString("style", null) ?: "") }
            .getOrDefault(GlassCardStyle.Liquid)) }
    var layer by remember { mutableStateOf(
        runCatching { GlassCardLayer.valueOf(prefs.getString("layer", null) ?: "") }
            .getOrDefault(GlassCardLayer.Above)) }
    var source by remember { mutableStateOf(
        runCatching { GlassCardSource.valueOf(prefs.getString("source", null) ?: "") }
            .getOrDefault(GlassCardSource.Cover)) }
    var playerBackground by remember { mutableStateOf(
        runCatching { GlassCardPlayerBackground.valueOf(prefs.getString("player_background", null) ?: "") }
            .getOrDefault(GlassCardPlayerBackground.CoverFog)) }
    var depth by remember { mutableStateOf(prefs.getBoolean("depth", true)) }
    var motion3d by remember { mutableStateOf(prefs.getBoolean("motion3d", true)) }
    var panelTab by remember { mutableStateOf(
        runCatching { GlassCardPanelTab.valueOf(prefs.getString("panel_tab", null) ?: "") }
            .getOrDefault(GlassCardPanelTab.Lyrics)) }
    val photo = remember { GlassCardPhoto().apply {
        scale = prefs.getFloat("photo_scale", 1f)
        offsetX = prefs.getFloat("photo_offset_x", 0f)
        offsetY = prefs.getFloat("photo_offset_y", 0f)
    } }
    LaunchedEffect(orientation, style, layer, source, playerBackground, depth, motion3d, panelTab) {
        prefs.edit().putString("orientation", orientation.name).putString("style", style.name)
            .putString("layer", layer.name).putString("source", source.name)
            .putString("player_background", playerBackground.name).putBoolean("depth", depth)
            .putBoolean("motion3d", motion3d).putString("panel_tab", panelTab.name).apply()
    }

    fun photoKey(bitmap: Bitmap): String {
        var hash = bitmap.width * 31 + bitmap.height
        val stepX = (bitmap.width / 16).coerceAtLeast(1)
        val stepY = (bitmap.height / 16).coerceAtLeast(1)
        var y = 0
        while (y < bitmap.height) {
            var x = 0
            while (x < bitmap.width) {
                hash = hash * 31 + bitmap.getPixel(x, y)
                x += stepX
            }
            y += stepY
        }
        return Integer.toHexString(hash)
    }
    fun startDepth(target: GlassCardPhoto) {
        val bitmap = target.bitmap ?: return
        target.job?.cancel()
        val generation = ++target.generation
        target.depthState = GlassCardDepthState.Loading
        target.progress = 0f
        target.job = scope.launch {
            val ticker = launch {
                while (isActive && target.progress < 0.92f) {
                    delay(160)
                    target.progress = (target.progress + 0.04f).coerceAtMost(0.92f)
                }
            }
            try {
                val dir = File(context.cacheDir, "glass-card").apply { mkdirs() }
                val key = photoKey(bitmap)
                val personFile = File(dir, "$key-v3-person.png")
                val backgroundFile = File(dir, "$key-v3-background.png")
                val boundsFile = File(dir, "$key-v3-bounds.txt")
                val cached = withContext(Dispatchers.IO) {
                    if (personFile.exists() && backgroundFile.exists() && boundsFile.exists()) {
                        val parts = runCatching {
                            boundsFile.readText().split(",").map { it.toFloat() }
                        }.getOrNull()
                        val person = BitmapFactory.decodeFile(personFile.path)
                        val background = BitmapFactory.decodeFile(backgroundFile.path)
                        if (parts?.size == 4 && person != null && background != null) {
                            PosterSubjectCutout(person,
                                com.lilybloom.music.ui.poster.PosterSubjectBounds(
                                    parts[0], parts[1], parts[2], parts[3]), background)
                        } else null
                    } else null
                }
                val result = cached ?: runCatching { cutOutPerson(bitmap) }.getOrNull()
                if (generation != target.generation || !isActive) return@launch
                if (result != null && cached == null) {
                    withContext(Dispatchers.IO) {
                        runCatching {
                            FileOutputStream(personFile).use {
                                result.person.compress(Bitmap.CompressFormat.PNG, 100, it)
                            }
                            result.background?.let { bg ->
                                FileOutputStream(backgroundFile).use {
                                    bg.compress(Bitmap.CompressFormat.PNG, 100, it)
                                }
                            }
                            val b = result.bounds
                            boundsFile.writeText("${b.left},${b.top},${b.right},${b.bottom}")
                        }
                    }
                }
                if (generation != target.generation || !isActive) return@launch
                target.cutout = result
                if (result != null) {
                    target.progress = 1f
                    target.depthState = GlassCardDepthState.Success
                } else {
                    target.progress = 0f
                    target.depthState = GlassCardDepthState.Failed
                }
            } finally {
                ticker.cancel()
                if (generation == target.generation &&
                    target.depthState == GlassCardDepthState.Loading) {
                    target.depthState = GlassCardDepthState.Cancelled
                    target.progress = 0f
                }
            }
        }
    }
    fun skipDepth(target: GlassCardPhoto) {
        target.generation++
        target.job?.cancel()
        target.job = null
        target.depthState = GlassCardDepthState.Cancelled
        target.progress = 0f
        target.cutout = null
    }
    fun persistPhoto(bitmap: Bitmap) {
        scope.launch(Dispatchers.IO) {
            runCatching {
                val file = File(context.filesDir, "glass-card-photo.jpg")
                FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                prefs.edit().putString("photo_path", file.absolutePath)
                    .putFloat("photo_scale", photo.scale)
                    .putFloat("photo_offset_x", photo.offsetX)
                    .putFloat("photo_offset_y", photo.offsetY).apply()
            }
        }
    }
    fun pickInto(target: GlassCardPhoto, uri: android.net.Uri?) {
        if (uri == null) return
        target.generation++
        target.job?.cancel()
        scope.launch {
            val bitmap = loadPosterPhoto(context, uri, 2048) ?: return@launch
            target.bitmap = bitmap
            target.cutout = null
            target.depthState = GlassCardDepthState.Idle
            target.scale = 1f
            target.offsetX = 0f
            target.offsetY = 0f
            persistPhoto(bitmap)
            if (depth) startDepth(target)
        }
    }
    val pickPhoto = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { pickInto(photo, it) }
    fun launchPicker() {
        pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }
    LaunchedEffect(Unit) {
        if (photo.bitmap == null) {
            val path = prefs.getString("photo_path", null)
            val bitmap = withContext(Dispatchers.IO) {
                path?.let { BitmapFactory.decodeFile(it) }
            }
            if (bitmap != null && photo.bitmap == null) {
                photo.bitmap = bitmap
                if (depth && source == GlassCardSource.Photo) startDepth(photo)
            }
        }
    }

    val activity = remember(context) { context.findGlassCardActivity() }
    val originalOrientation = remember(activity) { activity?.requestedOrientation }
    var exiting by remember { mutableStateOf(false) }
    fun forceOrientation(landscape: Boolean) {
        activity?.requestedOrientation = if (landscape) {
            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }
    fun exitToPortrait() {
        exiting = true
        forceOrientation(landscape = false)
        onClose()
    }
    fun classicLandscape() {
        exiting = true
        forceOrientation(landscape = true)
        onClassic()
    }
    DisposableEffect(stage, orientation) {
        if (stage != GlassCardStage.Display) {
            forceOrientation(orientation == GlassCardOrientation.Landscape)
        }
        onDispose { }
    }
    DisposableEffect(activity) {
        onDispose {
            if (!exiting) {
                originalOrientation?.let { activity?.requestedOrientation = it }
            }
        }
    }

    BackHandler {
        when (stage) {
            GlassCardStage.Active -> exitToPortrait()
            GlassCardStage.Setup -> stage = GlassCardStage.Active
            GlassCardStage.Display -> exitToPortrait()
        }
    }

    when (stage) {
        GlassCardStage.Display -> {
            GlassCardDisplaySheet(
                song = song,
                onUpright = { exitToPortrait() },
                onClassic = { classicLandscape() },
                playerBackground = playerBackground,
                onPlayerBackground = { playerBackground = it },
                onGlassCard = { stage = GlassCardStage.Active },
                onDismiss = { exitToPortrait() },
            )
            return
        }
        GlassCardStage.Setup -> {
            GlassCardSetup(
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
                onDepth = { depth = it; if (it && photo.bitmap != null && photo.cutout == null) startDepth(photo) },
                onMotion3d = { motion3d = it },
                onPickPhoto = { launchPicker() },
                playerBackground = playerBackground,
                onPlayerBackground = { playerBackground = it },
                onSkipDepth = { skipDepth(photo) },
                onRemovePhoto = {
                    skipDepth(photo)
                    photo.bitmap = null
                    photo.cutout = null
                    prefs.edit().remove("photo_path").apply()
                    scope.launch(Dispatchers.IO) {
                        runCatching { File(context.filesDir, "glass-card-photo.jpg").delete() }
                    }
                },
                onCancel = { stage = GlassCardStage.Active },
                onStart = { stage = GlassCardStage.Active },
            )
            return
        }
        GlassCardStage.Active -> Unit
    }


    val tilt = rememberGlassCardTilt(motion3d, orientation)
    val backdrop = rememberLayerBackdrop()
    val usePhoto = source == GlassCardSource.Photo && photo.bitmap != null
    val depthOn = usePhoto && depth && photo.cutout?.background != null

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
            GlassCardBase(song, photo, usePhoto, depthOn, orientation, tilt, playerBackground)
        }
        CompositionLocalProvider(LocalAppBackdrop provides backdrop) {
            BoxWithConstraints(
                Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, top = 58.dp, bottom = 16.dp),
            ) {
                val landscapeWide = orientation == GlassCardOrientation.Landscape &&
                    maxWidth >= 640.dp
                if (landscapeWide) {
                    var cardWidth = (maxWidth * 0.30f).coerceIn(200.dp, 300.dp)
                    var panelWidth = (maxWidth * 0.34f).coerceIn(220.dp, 372.dp)
                    val available = maxWidth - 32.dp
                    if (cardWidth + panelWidth > available) {
                        val scale = available / (cardWidth + panelWidth)
                        cardWidth *= scale
                        panelWidth *= scale
                    }
                    val subjectArea = Modifier.fillMaxSize()
                        .padding(start = cardWidth + 16.dp, end = panelWidth + 16.dp)
                    if (depthOn && layer == GlassCardLayer.Behind) {
                        GlassCardSubject(photo, tilt, subjectArea)
                    }
                    Row(
                        Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        GlassCardSongCard(
                            song, style, isPlaying, position, durationMs,
                            onPlayPause, onNext, onPrevious, onSeekFraction,
                            liked, onToggleLike, isVideo, onSelectAudio, onSelectVideo,
                            compact = false,
                            modifier = Modifier.width(cardWidth).fillMaxHeight().graphicsLayer {
                                rotationY = 11f + tilt.x * -7f
                                rotationX = -tilt.y * 5f
                                translationX = tilt.x * 10f
                                translationY = tilt.y * 8f
                                scaleX = 1f + kotlin.math.abs(tilt.x) * 0.012f
                                scaleY = 1f + kotlin.math.abs(tilt.y) * 0.012f
                                cameraDistance = 12f * density
                            },
                        )
                        Spacer(Modifier.weight(1f))
                        GlassCardPanel(
                            queue, queueIndex, lyrics, position, durationMs,
                            onJumpTo, onSeekFraction, style, panelTab,
                            { panelTab = it },
                            modifier = Modifier.width(panelWidth).fillMaxHeight().graphicsLayer {
                                rotationY = -11f + tilt.x * 6f
                                rotationX = -tilt.y * 5f
                                translationX = tilt.x * 12f
                                translationY = tilt.y * 8f
                                scaleX = 1f + kotlin.math.abs(tilt.x) * 0.012f
                                scaleY = 1f + kotlin.math.abs(tilt.y) * 0.012f
                                cameraDistance = 12f * density
                            },
                        )
                    }
                    if (depthOn && layer == GlassCardLayer.Above) {
                        GlassCardSubject(photo, tilt, subjectArea)
                    }
                } else {
                    Column(
                        Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        GlassCardSongCard(
                            song, style, isPlaying, position, durationMs,
                            onPlayPause, onNext, onPrevious, onSeekFraction,
                            liked, onToggleLike, isVideo, onSelectAudio, onSelectVideo,
                            compact = true,
                            modifier = Modifier.fillMaxWidth().graphicsLayer {
                                rotationX = -tilt.y * 5f
                                translationX = tilt.x * 6f
                                cameraDistance = 18f * density
                            },
                        )
                        Box(Modifier.fillMaxWidth().weight(0.8f)) {
                            if (depthOn) GlassCardSubject(photo, tilt, Modifier.fillMaxSize())
                        }
                        GlassCardPanel(
                            queue, queueIndex, lyrics, position, durationMs,
                            onJumpTo, onSeekFraction, style, panelTab,
                            { panelTab = it },
                            modifier = Modifier.fillMaxWidth().weight(1.2f),
                        )
                    }
                }
            }
            GlassCardPill(
                icon = { Icon(Icons.AutoMirrored.Rounded.ExitToApp, null, Modifier.size(18.dp)) },
                text = stringResource(R.string.glass_card_exit),
                style = style,
                onClick = { exitToPortrait() },
                modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(16.dp),
            )
            GlassCardPill(
                icon = { Icon(Icons.Rounded.Settings, null, Modifier.size(18.dp)) },
                text = stringResource(R.string.settings),
                style = style,
                onClick = { stage = GlassCardStage.Setup },
                modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(16.dp),
            )
        }
    }
}

@Composable
private fun rememberGlassCardTilt(
    enabled: Boolean,
    orientation: GlassCardOrientation,
): Offset {
    val context = LocalContext.current
    var tilt by remember { mutableStateOf(Offset.Zero) }
    DisposableEffect(enabled, orientation) {
        if (!enabled) {
            tilt = Offset.Zero
            return@DisposableEffect onDispose { }
        }
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = manager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            ?: manager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        var baseRoll: Float? = null
        var basePitch: Float? = null
        var calibrationSamples = 0
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                // Roll drives horizontal parallax, pitch vertical. In
                // landscape the device axes swap, so map pitch and roll
                // onto the screen axes of the current orientation.
                val (roll, pitch) = if (event.sensor.type == Sensor.TYPE_ROTATION_VECTOR) {
                    val matrix = FloatArray(9)
                    val angles = FloatArray(3)
                    SensorManager.getRotationMatrixFromVector(matrix, event.values)
                    SensorManager.getOrientation(matrix, angles)
                    val devicePitch = angles[1]
                    val deviceRoll = angles[2]
                    if (orientation == GlassCardOrientation.Landscape) {
                        devicePitch to -deviceRoll
                    } else {
                        deviceRoll to devicePitch
                    }
                } else {
                    val gx = event.values.getOrNull(0) ?: return
                    val gy = event.values.getOrNull(1) ?: return
                    if (orientation == GlassCardOrientation.Landscape) {
                        (gy / 9.81f) to (-gx / 9.81f)
                    } else {
                        (gx / 9.81f) to (gy / 9.81f)
                    }
                }
                if (calibrationSamples < 8) {
                    // Neutral calibration from the first stable samples.
                    baseRoll = if (baseRoll == null) roll else
                        (baseRoll!! * calibrationSamples + roll) / (calibrationSamples + 1)
                    basePitch = if (basePitch == null) pitch else
                        (basePitch!! * calibrationSamples + pitch) / (calibrationSamples + 1)
                    calibrationSamples++
                    return
                }
                baseRoll = (baseRoll ?: roll) + (roll - (baseRoll ?: roll)) * 0.002f
                basePitch = (basePitch ?: pitch) + (pitch - (basePitch ?: pitch)) * 0.002f
                fun axis(delta: Float): Float {
                    val value = (delta / 0.42f).coerceIn(-1f, 1f)
                    return if (kotlin.math.abs(value) < 0.015f) 0f else value
                }
                val target = Offset(
                    axis(roll - (baseRoll ?: roll)),
                    axis(pitch - (basePitch ?: pitch)),
                )
                // Low-pass smoothing: responsive, no jitter at rest.
                tilt = Offset(
                    tilt.x + (target.x - tilt.x) * 0.28f,
                    tilt.y + (target.y - tilt.y) * 0.28f,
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
    orientation: GlassCardOrientation,
): FitRect {
    val bandTop = 0f
    val bandH = boxH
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
private fun GlassCardBase(
    song: Song,
    photo: GlassCardPhoto,
    usePhoto: Boolean,
    depthOn: Boolean,
    orientation: GlassCardOrientation,
    tilt: Offset,
    playerBackground: GlassCardPlayerBackground = GlassCardPlayerBackground.CoverFog,
) {
    val bitmap = photo.bitmap
    if (!usePhoto || bitmap == null) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            if (playerBackground == GlassCardPlayerBackground.CoverFog) {
                AsyncImage(
                    model = song.thumbnailUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().blur(30.dp)
                        .graphicsLayer {
                            translationX = tilt.x * -14f
                            translationY = tilt.y * -10f
                        },
                )
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
            } else {
                Box(Modifier.fillMaxSize().background(Color(0xFF17171A)))
            }
            val artSize = if (orientation == GlassCardOrientation.Landscape) {
                minOf(maxHeight * 0.78f, maxWidth * 0.40f)
            } else {
                minOf(maxWidth * 0.86f, maxHeight * 0.42f)
            }
            AsyncImage(
                model = song.thumbnailUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.align(Alignment.Center)
                    .offset(x = if (orientation == GlassCardOrientation.Landscape) (-24).dp else 0.dp)
                    .size(artSize)
                    .clip(RoundedCornerShape(20.dp))
                    .graphicsLayer {
                        translationX = tilt.x * -18f
                        translationY = tilt.y * -12f
                    },
            )
        }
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
                .graphicsLayer { translationX = tilt.x * -12f; translationY = tilt.y * -9f },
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
                    translationX = photo.offsetX * boxW + tilt.x * -22f
                    translationY = photo.offsetY * boxH + tilt.y * -16f
                },
        )
    }
}

@Composable
private fun GlassCardSubject(photo: GlassCardPhoto, tilt: Offset, modifier: Modifier = Modifier) {
    val cutout = photo.cutout ?: return
    Box(modifier, contentAlignment = Alignment.BottomCenter) {
        Image(
            bitmap = cutout.person.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().graphicsLayer {
                scaleX = photo.scale * 1.03f; scaleY = photo.scale * 1.03f
                rotationY = tilt.x * 4f
                rotationX = -tilt.y * 3f
                translationX = tilt.x * 36f
                translationY = tilt.y * 27f
                cameraDistance = 14f * density
            },
        )
    }
}

@Composable
private fun Modifier.glassCardSurface(style: GlassCardStyle, shape: RoundedCornerShape): Modifier {
    val glassOn = LocalLiquidGlassEnabled.current
    return when {
        style == GlassCardStyle.Liquid && glassOn ->
            liquidGlass(shape, surfaceTint = Color.White.copy(alpha = 0.16f))
        style == GlassCardStyle.DarkLiquid && glassOn ->
            liquidGlass(shape, surfaceTint = Color.Black.copy(alpha = 0.42f), material = GlassMaterial.Clear)
        style == GlassCardStyle.DarkLiquid ->
            background(Color.Black.copy(alpha = 0.72f), shape)
                .border(1.dp, Color.White.copy(alpha = 0.18f), shape)
        style == GlassCardStyle.Liquid ->
            background(Color.White.copy(alpha = 0.20f), shape)
                .border(1.dp, Color.White.copy(alpha = 0.30f), shape)
        else ->
            background(MaterialTheme.colorScheme.surface.copy(alpha = 0.94f), shape)
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f), shape)
    }
}

@Composable
private fun glassCardInk(style: GlassCardStyle): Color =
    if (style == GlassCardStyle.Default) MaterialTheme.colorScheme.onSurface else Color.White

@Composable
private fun GlassCardPill(
    icon: @Composable () -> Unit,
    text: String,
    style: GlassCardStyle,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.glassCardSurface(style, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides glassCardInk(style),
        ) {
            icon()
            Text(text, style = MaterialTheme.typography.labelLarge, color = glassCardInk(style))
        }
    }
}

@Composable
private fun GlassCardSongCard(
    song: Song,
    style: GlassCardStyle,
    isPlaying: Boolean,
    position: PlaybackPosition,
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
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val ink = glassCardInk(style)
    var scrubbing by remember { mutableStateOf<Float?>(null) }
    Column(
        modifier.glassCardSurface(style, RoundedCornerShape(26.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AsyncImage(
                model = song.thumbnailUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(if (compact) 104.dp else 120.dp)
                    .clip(RoundedCornerShape(28.dp)),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(song.title, style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold, color = ink, maxLines = 2,
                    overflow = TextOverflow.Ellipsis)
                Text(song.artist, style = MaterialTheme.typography.bodyMedium,
                    color = ink.copy(alpha = 0.75f), maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onToggleLike, modifier = Modifier.size(44.dp)) {
                Icon(
                    if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    stringResource(R.string.glass_card_favorite),
                    tint = ink, modifier = Modifier.size(26.dp),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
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
        GlassCardVolume(ink)
    }
}

@Composable
private fun GlassCardVolume(ink: Color) {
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
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Rounded.VolumeUp, null, tint = ink, modifier = Modifier.size(20.dp))
        Slider(
            value = level,
            onValueChange = { value ->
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
            modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(
                thumbColor = ink,
                activeTrackColor = ink,
                inactiveTrackColor = ink.copy(alpha = 0.30f),
            ),
        )
        Text(
            "${(level * 100).roundToInt()}%",
            color = ink.copy(alpha = 0.8f),
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

/** One panel, Lyrics and Up next tabs alternate. */
@Composable
private fun GlassCardPanel(
    queue: List<Song>,
    queueIndex: Int,
    lyrics: List<LyricLine>?,
    position: PlaybackPosition,
    durationMs: Long,
    onJumpTo: (Int) -> Unit,
    onSeekFraction: (Float) -> Unit,
    style: GlassCardStyle,
    tab: GlassCardPanelTab,
    onTab: (GlassCardPanelTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ink = glassCardInk(style)
    Column(
        modifier.glassCardSurface(style, RoundedCornerShape(26.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(50))
                .background(ink.copy(alpha = 0.10f)).padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            GlassCardSegment(
                stringResource(R.string.glass_card_lyrics),
                tab == GlassCardPanelTab.Lyrics, ink, Modifier.weight(1f),
            ) { onTab(GlassCardPanelTab.Lyrics) }
            GlassCardSegment(
                stringResource(R.string.glass_card_up_next),
                tab == GlassCardPanelTab.UpNext, ink, Modifier.weight(1f),
            ) { onTab(GlassCardPanelTab.UpNext) }
        }
        when (tab) {
            GlassCardPanelTab.Lyrics -> GlassCardLyricsColumn(
                lyrics, position, durationMs, onSeekFraction,
                Modifier.fillMaxWidth().weight(1f),
            )
            GlassCardPanelTab.UpNext -> GlassCardQueueColumn(
                queue, queueIndex, onJumpTo,
                Modifier.fillMaxWidth().weight(1f),
            )
        }
    }
}

private val glassCardTextShadow = Shadow(Color.Black.copy(alpha = 0.55f), Offset(0f, 2f), 8f)

@Composable
private fun GlassCardLyricsColumn(
    lyrics: List<LyricLine>?,
    position: PlaybackPosition,
    durationMs: Long,
    onSeekFraction: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val lines = lyrics.orEmpty().filter { it.text.isNotBlank() }
        if (lines.isEmpty()) {
            Text(
                stringResource(R.string.glass_card_no_lyrics),
                color = Color.White.copy(alpha = 0.8f),
                style = MaterialTheme.typography.bodyLarge.copy(shadow = glassCardTextShadow),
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
                        else MaterialTheme.typography.bodyLarge).copy(shadow = glassCardTextShadow),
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
private fun GlassCardQueueColumn(
    queue: List<Song>,
    queueIndex: Int,
    onJumpTo: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                            style = MaterialTheme.typography.bodyLarge.copy(shadow = glassCardTextShadow),
                            fontWeight = if (current) FontWeight.Bold else FontWeight.Normal)
                        Text(item.artist, color = Color.White.copy(alpha = 0.72f), maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall.copy(shadow = glassCardTextShadow))
                    }
                }
            }
        }
    }
}

@Composable
private fun GlassCardChip(label: String, selected: Boolean, ink: Color, onClick: () -> Unit) {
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
private fun GlassCardDisplaySheet(
    song: Song,
    playerBackground: GlassCardPlayerBackground,
    onPlayerBackground: (GlassCardPlayerBackground) -> Unit,
    onUpright: () -> Unit,
    onClassic: () -> Unit,
    onGlassCard: () -> Unit,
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
            Modifier.fillMaxWidth().widthIn(max = 720.dp)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(30.dp))
                .clickable(enabled = false) {}
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                stringResource(R.string.glass_card_player_display),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold, color = ink,
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                GlassCardDisplayOption(
                    song, stringResource(R.string.glass_card_upright), selected = true,
                    landscape = false, ink = ink, modifier = Modifier.weight(1f),
                    onClick = onUpright,
                )
                GlassCardDisplayOption(
                    song, stringResource(R.string.glass_card_classic), selected = false,
                    landscape = true, ink = ink, modifier = Modifier.weight(1f),
                    onClick = onClassic,
                )
                GlassCardDisplayOption(
                    song, stringResource(R.string.glass_card_kaca), selected = false,
                    landscape = true, ink = ink, modifier = Modifier.weight(1f),
                    onClick = onGlassCard,
                )
            }
            Text(
                stringResource(R.string.glass_card_player_background),
                color = ink, style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(50))
                    .background(ink.copy(alpha = 0.08f)).padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                GlassCardSegment(
                    stringResource(R.string.glass_card_cover_fog),
                    playerBackground == GlassCardPlayerBackground.CoverFog, ink,
                    Modifier.weight(1f),
                ) { onPlayerBackground(GlassCardPlayerBackground.CoverFog) }
                GlassCardSegment(
                    stringResource(R.string.glass_card_solid_color),
                    playerBackground == GlassCardPlayerBackground.SolidColor, ink,
                    Modifier.weight(1f),
                ) { onPlayerBackground(GlassCardPlayerBackground.SolidColor) }
            }
        }
    }
}

@Composable
private fun GlassCardDisplayOption(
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
private fun GlassCardSetup(
    song: Song,
    orientation: GlassCardOrientation,
    style: GlassCardStyle,
    layer: GlassCardLayer,
    source: GlassCardSource,
    depth: Boolean,
    motion3d: Boolean,
    photo: GlassCardPhoto,
    onOrientation: (GlassCardOrientation) -> Unit,
    onStyle: (GlassCardStyle) -> Unit,
    onLayer: (GlassCardLayer) -> Unit,
    onSource: (GlassCardSource) -> Unit,
    onDepth: (Boolean) -> Unit,
    onMotion3d: (Boolean) -> Unit,
    playerBackground: GlassCardPlayerBackground,
    onPlayerBackground: (GlassCardPlayerBackground) -> Unit,
    onSkipDepth: () -> Unit,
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
            Modifier.fillMaxWidth().widthIn(max = 680.dp)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(30.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onCancel) { Icon(Icons.Rounded.Close, null, tint = ink) }
                Text(
                    stringResource(R.string.glass_card_kaca),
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
                    GlassCardChip(stringResource(R.string.glass_card_portrait),
                        orientation == GlassCardOrientation.Portrait, ink) {
                        onOrientation(GlassCardOrientation.Portrait)
                    }
                    GlassCardChip(stringResource(R.string.glass_card_landscape),
                        orientation == GlassCardOrientation.Landscape, ink) {
                        onOrientation(GlassCardOrientation.Landscape)
                    }
                }
                Text(stringResource(R.string.glass_card_player_background), color = ink,
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(50))
                        .background(ink.copy(alpha = 0.08f)).padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    GlassCardSegment(stringResource(R.string.glass_card_cover_fog),
                        playerBackground == GlassCardPlayerBackground.CoverFog, ink,
                        Modifier.weight(1f)) {
                        onPlayerBackground(GlassCardPlayerBackground.CoverFog)
                    }
                    GlassCardSegment(stringResource(R.string.glass_card_solid_color),
                        playerBackground == GlassCardPlayerBackground.SolidColor, ink,
                        Modifier.weight(1f)) {
                        onPlayerBackground(GlassCardPlayerBackground.SolidColor)
                    }
                }
                Text(stringResource(R.string.glass_card_card_background), color = ink,
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(50))
                        .background(ink.copy(alpha = 0.08f)).padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    GlassCardSegment(stringResource(R.string.glass_card_cover),
                        source == GlassCardSource.Cover, ink, Modifier.weight(1f)) {
                        onSource(GlassCardSource.Cover)
                    }
                    GlassCardSegment(stringResource(R.string.glass_card_own_photo),
                        source == GlassCardSource.Photo, ink, Modifier.weight(1f)) {
                        onSource(GlassCardSource.Photo)
                    }
                }
                if (source == GlassCardSource.Photo) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            Modifier.weight(1f).height(54.dp)
                                .clip(RoundedCornerShape(50))
                                .background(ink)
                                .clickable(onClick = onPickPhoto),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                stringResource(R.string.glass_card_change_photo),
                                color = MaterialTheme.colorScheme.surface,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        if (photo.bitmap != null) {
                            Box(
                                Modifier.weight(1f).height(54.dp)
                                    .clip(RoundedCornerShape(50))
                                    .border(1.dp, ink.copy(alpha = 0.35f), RoundedCornerShape(50))
                                    .clickable(onClick = onRemovePhoto),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    stringResource(R.string.glass_card_remove_photo),
                                    color = ink,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                    if (photo.bitmap != null) {
                        Text(stringResource(R.string.glass_card_pinch_note),
                            color = ink.copy(alpha = 0.7f),
                            style = MaterialTheme.typography.bodySmall)
                        Box(
                            Modifier.fillMaxWidth()
                                .height(if (orientation == GlassCardOrientation.Portrait) 280.dp else 190.dp)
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
                    GlassCardToggleRow(stringResource(R.string.glass_card_depth_effect), depth, ink, onDepth)
                    if (photo.processing) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    stringResource(
                                        R.string.glass_card_separating_subject,
                                        (photo.progress * 100).roundToInt(),
                                    ),
                                    color = ink, style = MaterialTheme.typography.bodyMedium,
                                )
                                LinearProgressIndicator(
                                    progress = { photo.progress },
                                    modifier = Modifier.fillMaxWidth(),
                                    color = ink,
                                    trackColor = ink.copy(alpha = 0.18f),
                                )
                            }
                            Text(
                                stringResource(R.string.glass_card_skip),
                                color = ink, style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.clickable(onClick = onSkipDepth)
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
                GlassCardToggleRow(stringResource(R.string.glass_card_motion_3d), motion3d, ink, onMotion3d)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassCardChip(stringResource(R.string.glass_card_style_default),
                        style == GlassCardStyle.Default, ink) { onStyle(GlassCardStyle.Default) }
                    GlassCardChip(stringResource(R.string.glass_card_style_liquid),
                        style == GlassCardStyle.Liquid, ink) { onStyle(GlassCardStyle.Liquid) }
                    GlassCardChip(stringResource(R.string.glass_card_style_dark_liquid),
                        style == GlassCardStyle.DarkLiquid, ink) { onStyle(GlassCardStyle.DarkLiquid) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassCardChip(stringResource(R.string.glass_card_layer_above),
                        layer == GlassCardLayer.Above, ink) { onLayer(GlassCardLayer.Above) }
                    GlassCardChip(stringResource(R.string.glass_card_layer_behind),
                        layer == GlassCardLayer.Behind, ink) { onLayer(GlassCardLayer.Behind) }
                }
                Text(stringResource(R.string.glass_card_landscape_note),
                    color = ink.copy(alpha = 0.7f),
                    style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun GlassCardSegment(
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
private fun GlassCardToggleRow(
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
