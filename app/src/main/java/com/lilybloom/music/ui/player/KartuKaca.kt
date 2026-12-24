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
import androidx.compose.material.icons.rounded.PhotoLibrary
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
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

private enum class KartuOrientation { Portrait, Landscape }
private enum class KartuStyle { Default, Liquid, DarkLiquid }
private enum class KartuLayer { Above, Behind }
private enum class KartuTab { Playlist, Lyrics }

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
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var active by remember { mutableStateOf(false) }
    var orientation by remember { mutableStateOf(KartuOrientation.Portrait) }
    var style by remember { mutableStateOf(KartuStyle.Liquid) }
    var layer by remember { mutableStateOf(KartuLayer.Above) }
    var tab by remember { mutableStateOf(KartuTab.Playlist) }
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
    fun launchPicker(landscape: Boolean) {
        val request = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        if (landscape) pickLandscape.launch(request) else pickPortrait.launch(request)
    }

    BackHandler { if (active) active = false else onClose() }

    if (!active) {
        KartuSetup(
            song = song,
            orientation = orientation,
            style = style,
            layer = layer,
            portraitPhoto = portraitPhoto,
            landscapePhoto = landscapePhoto,
            onOrientation = { orientation = it },
            onStyle = { style = it },
            onLayer = { layer = it },
            onPickPhoto = { launchPicker(it) },
            onCancel = onClose,
            onStart = { active = true },
        )
        return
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

    val tilt = rememberKartuTilt()
    val backdrop = rememberLayerBackdrop()

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
            KartuBackground(song, photo, tilt, subjectOnly = false)
        }
        CompositionLocalProvider(LocalAppBackdrop provides backdrop) {
            val card: @Composable (Modifier) -> Unit = { modifier ->
                KartuSongCard(
                    song, style, isPlaying, position, durationMs,
                    onPlayPause, onNext, onPrevious, onSeekFraction,
                    modifier.graphicsLayer {
                        rotationY = tilt.x * if (orientation == KartuOrientation.Landscape) -7f else 5f
                        rotationX = -tilt.y * 5f
                        translationX = tilt.x * 10f
                        translationY = tilt.y * 8f
                        cameraDistance = 18f * density
                    },
                )
            }
            val panel: @Composable (Modifier) -> Unit = { modifier ->
                KartuPanel(
                    queue, queueIndex, lyrics, tab, style, position, durationMs,
                    onTab = { tab = it },
                    onJumpTo = onJumpTo,
                    onSeekFraction = onSeekFraction,
                    modifier = modifier.graphicsLayer {
                        rotationY = tilt.x * if (orientation == KartuOrientation.Landscape) 7f else -5f
                        rotationX = -tilt.y * 5f
                        translationX = tilt.x * 16f
                        translationY = tilt.y * 12f
                        cameraDistance = 18f * density
                    },
                )
            }
            val content: @Composable () -> Unit = {
                if (orientation == KartuOrientation.Portrait) {
                    Column(
                        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                            .padding(start = 16.dp, end = 16.dp, top = 56.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        card(Modifier.fillMaxWidth())
                        panel(Modifier.fillMaxWidth().weight(1f))
                    }
                } else {
                    Row(
                        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                            .padding(start = 16.dp, end = 16.dp, top = 56.dp, bottom = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        card(Modifier.weight(1f).fillMaxHeight())
                        Spacer(Modifier.weight(0.7f))
                        panel(Modifier.weight(1f).fillMaxHeight())
                    }
                }
            }
            if (layer == KartuLayer.Behind) {
                content()
                KartuBackground(song, photo, tilt, subjectOnly = true)
            } else {
                KartuBackground(song, photo, tilt, subjectOnly = true)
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
                onClick = { active = false },
                modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(16.dp),
            )
        }
    }
}

@Composable
private fun rememberKartuTilt(): Offset {
    val context = LocalContext.current
    var tilt by remember { mutableStateOf(Offset.Zero) }
    DisposableEffect(Unit) {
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
    return tilt
}

@Composable
private fun KartuBackground(song: Song, photo: KartuPhoto, tilt: Offset, subjectOnly: Boolean) {
    val bitmap = photo.bitmap
    if (bitmap == null) {
        if (!subjectOnly) {
            AsyncImage(
                model = song.thumbnailUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().blur(28.dp)
                    .graphicsLayer { translationX = tilt.x * -14f; translationY = tilt.y * -10f },
            )
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)))
        }
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val boxW = with(density) { maxWidth.toPx() }
        val boxH = with(density) { maxHeight.toPx() }
        val fitScale = minOf(boxW / bitmap.width, boxH / bitmap.height)
        val fitW = bitmap.width * fitScale
        val fitH = bitmap.height * fitScale
        val fitLeft = (boxW - fitW) / 2f
        val fitTop = (boxH - fitH) / 2f
        if (!subjectOnly) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().blur(30.dp)
                    .graphicsLayer { translationX = tilt.x * -10f; translationY = tilt.y * -8f },
            )
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier
                    .offset { IntOffset(fitLeft.roundToInt(), fitTop.roundToInt()) }
                    .size(with(density) { fitW.toDp() }, with(density) { fitH.toDp() })
                    .graphicsLayer {
                        scaleX = photo.scale; scaleY = photo.scale
                        translationX = photo.offsetX * boxW + tilt.x * -18f
                        translationY = photo.offsetY * boxH + tilt.y * -14f
                    },
            )
        } else {
            val cutout = photo.cutout ?: return@BoxWithConstraints
            val bounds = cutout.bounds
            val subjectW = (bounds.right - bounds.left) * fitW
            val subjectH = (bounds.bottom - bounds.top) * fitH
            Image(
                bitmap = cutout.person.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (fitLeft + bounds.left * fitW).roundToInt(),
                            (fitTop + bounds.top * fitH).roundToInt(),
                        )
                    }
                    .size(with(density) { subjectW.toDp() }, with(density) { subjectH.toDp() })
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
    modifier: Modifier = Modifier,
) {
    val ink = kartuInk(style)
    var scrubbing by remember { mutableStateOf<Float?>(null) }
    Column(
        modifier.kartuSurface(style, RoundedCornerShape(28.dp)).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        AsyncImage(
            model = song.thumbnailUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(20.dp)),
        )
        Text(song.title, style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold, color = ink, maxLines = 2,
            overflow = TextOverflow.Ellipsis)
        Text(song.artist, style = MaterialTheme.typography.bodyMedium,
            color = ink.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis)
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
            IconButton(onClick = onPrevious, modifier = Modifier.size(54.dp)) {
                Icon(Icons.Rounded.SkipPrevious, null, tint = ink, modifier = Modifier.size(34.dp))
            }
            Box(
                Modifier.size(68.dp).clip(CircleShape)
                    .background(ink.copy(alpha = 0.16f))
                    .clickable(onClick = onPlayPause),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    null, tint = ink, modifier = Modifier.size(38.dp),
                )
            }
            IconButton(onClick = onNext, modifier = Modifier.size(54.dp)) {
                Icon(Icons.Rounded.SkipNext, null, tint = ink, modifier = Modifier.size(34.dp))
            }
        }
    }
}

@Composable
private fun KartuPanel(
    queue: List<Song>,
    queueIndex: Int,
    lyrics: List<LyricLine>?,
    tab: KartuTab,
    style: KartuStyle,
    position: PlaybackPosition,
    durationMs: Long,
    onTab: (KartuTab) -> Unit,
    onJumpTo: (Int) -> Unit,
    onSeekFraction: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ink = kartuInk(style)
    Column(
        modifier.kartuSurface(style, RoundedCornerShape(28.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KartuChip(stringResource(R.string.kartu_playlist), tab == KartuTab.Playlist, ink) {
                onTab(KartuTab.Playlist)
            }
            KartuChip(stringResource(R.string.kartu_lyrics), tab == KartuTab.Lyrics, ink) {
                onTab(KartuTab.Lyrics)
            }
        }
        if (tab == KartuTab.Playlist) {
            val listState = rememberLazyListState()
            LaunchedEffect(queueIndex) {
                if (queueIndex in queue.indices) listState.scrollToItem(queueIndex)
            }
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                itemsIndexed(queue, key = { index, item -> "$index-${item.videoId}" }) { index, item ->
                    val current = index == queueIndex
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                            .background(if (current) ink.copy(alpha = 0.16f) else Color.Transparent)
                            .clickable { onJumpTo(index) }
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        AsyncImage(item.thumbnailUrl, null, contentScale = ContentScale.Crop,
                            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)))
                        Column(Modifier.weight(1f)) {
                            Text(item.title, color = ink, maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal)
                            Text(item.artist, color = ink.copy(alpha = 0.7f), maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        } else {
            val lines = lyrics.orEmpty().filter { it.text.isNotBlank() }
            if (lines.isEmpty()) {
                Text(stringResource(R.string.kartu_no_lyrics), color = ink.copy(alpha = 0.75f))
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
                            color = if (current) ink else ink.copy(alpha = 0.55f),
                            style = if (current) MaterialTheme.typography.titleMedium
                            else MaterialTheme.typography.bodyLarge,
                            fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    if (durationMs > 0L) {
                                        onSeekFraction(
                                            (line.timeMs.toFloat() / durationMs).coerceIn(0f, 1f),
                                        )
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                        )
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
private fun KartuSetup(
    song: Song,
    orientation: KartuOrientation,
    style: KartuStyle,
    layer: KartuLayer,
    portraitPhoto: KartuPhoto,
    landscapePhoto: KartuPhoto,
    onOrientation: (KartuOrientation) -> Unit,
    onStyle: (KartuStyle) -> Unit,
    onLayer: (KartuLayer) -> Unit,
    onPickPhoto: (Boolean) -> Unit,
    onCancel: () -> Unit,
    onStart: () -> Unit,
) {
    val ink = MaterialTheme.colorScheme.onSurface
    val selectedPhoto = if (orientation == KartuOrientation.Portrait) portraitPhoto else landscapePhoto
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f))
            .statusBarsPadding().navigationBarsPadding().padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.fillMaxWidth().height(640.dp)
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
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    KartuPreview(song, portraitPhoto, false, Modifier.weight(0.62f).height(190.dp))
                    KartuPreview(song, landscapePhoto, true, Modifier.weight(1f).height(150.dp))
                }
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
                KartuPhotoRow(
                    label = stringResource(R.string.kartu_photo_portrait),
                    hasPhoto = portraitPhoto.bitmap != null, ink = ink,
                ) { onPickPhoto(false) }
                KartuPhotoRow(
                    label = stringResource(R.string.kartu_photo_landscape),
                    hasPhoto = landscapePhoto.bitmap != null, ink = ink,
                ) { onPickPhoto(true) }
                if (selectedPhoto.bitmap != null) {
                    Text(stringResource(R.string.kartu_pinch_note),
                        color = ink.copy(alpha = 0.7f),
                        style = MaterialTheme.typography.bodySmall)
                    Box(
                        Modifier.fillMaxWidth()
                            .height(if (orientation == KartuOrientation.Portrait) 300.dp else 200.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(Color.Black)
                            .pointerInput(selectedPhoto) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    selectedPhoto.scale =
                                        (selectedPhoto.scale * zoom).coerceIn(1f, 3f)
                                    selectedPhoto.offsetX =
                                        (selectedPhoto.offsetX + pan.x / size.width)
                                            .coerceIn(-0.6f, 0.6f)
                                    selectedPhoto.offsetY =
                                        (selectedPhoto.offsetY + pan.y / size.height)
                                            .coerceIn(-0.6f, 0.6f)
                                }
                            },
                    ) {
                        Image(
                            bitmap = selectedPhoto.bitmap!!.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().graphicsLayer {
                                scaleX = selectedPhoto.scale
                                scaleY = selectedPhoto.scale
                                translationX = selectedPhoto.offsetX * size.width
                                translationY = selectedPhoto.offsetY * size.height
                            },
                        )
                    }
                }
                Text(stringResource(R.string.kartu_landscape_note),
                    color = ink.copy(alpha = 0.7f),
                    style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun KartuPreview(song: Song, photo: KartuPhoto, landscape: Boolean, modifier: Modifier) {
    Box(modifier.clip(RoundedCornerShape(20.dp)).background(Color.Black)) {
        val bitmap = photo.bitmap
        if (bitmap != null) {
            Image(bitmap.asImageBitmap(), null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize())
        } else {
            AsyncImage(song.thumbnailUrl, null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize())
        }
        if (landscape) {
            Row(
                Modifier.fillMaxSize().padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.weight(1f).fillMaxHeight()
                    .background(Color.White.copy(alpha = 0.28f), RoundedCornerShape(14.dp)))
                Spacer(Modifier.weight(0.7f))
                Box(Modifier.weight(1f).fillMaxHeight()
                    .background(Color.White.copy(alpha = 0.28f), RoundedCornerShape(14.dp)))
            }
        } else {
            Column(
                Modifier.fillMaxSize().padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.fillMaxWidth().weight(1f)
                    .background(Color.White.copy(alpha = 0.28f), RoundedCornerShape(14.dp)))
                Box(Modifier.fillMaxWidth().weight(1f)
                    .background(Color.White.copy(alpha = 0.28f), RoundedCornerShape(14.dp)))
            }
        }
    }
}

@Composable
private fun KartuPhotoRow(label: String, hasPhoto: Boolean, ink: Color, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(ink.copy(alpha = 0.07f)).clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(Icons.Rounded.PhotoLibrary, null, tint = ink)
        Text(label, color = ink, modifier = Modifier.weight(1f))
        Text(
            stringResource(
                if (hasPhoto) R.string.kartu_change_photo else R.string.kartu_choose_photo,
            ),
            color = ink.copy(alpha = 0.75f),
            style = MaterialTheme.typography.labelLarge,
        )
    }
}
