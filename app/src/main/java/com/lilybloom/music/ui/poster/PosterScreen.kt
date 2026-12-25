package com.lilybloom.music.ui.poster

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import android.graphics.Typeface
import android.widget.TextView
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GifBox
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MotionPhotosOn
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import coil3.compose.AsyncImage
import com.lilybloom.music.R
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.model.SearchFilter
import com.lilybloom.music.data.model.SearchResult
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.ui.components.IosAlertPopup
import com.lilybloom.music.ui.components.IosSwitch
import com.lilybloom.music.ui.components.LiquidBubbleSlider
import com.lilybloom.music.ui.components.LocalLiquidGlassEnabled
import com.lilybloom.music.ui.components.isGlassSupported
import com.lilybloom.music.ui.components.lightweightLiquidGlass
import com.lilybloom.music.ui.components.liquidGlassRim
import com.lilybloom.music.ui.components.StudioPillTab
import com.lilybloom.music.ui.components.StudioPillTabs
import com.lilybloom.music.ui.components.TopBarContentHeight
import com.lilybloom.music.ui.components.floatingBarInsets
import com.lilybloom.music.ui.replay.year.BestParts
import com.lilybloom.music.ui.watermark.WatermarkPosition
import com.lilybloom.music.ui.watermark.WatermarkPreference
import com.lilybloom.music.ui.watermark.labelRes
import com.lilybloom.music.data.model.POSTER_ART_PX
import com.lilybloom.music.data.model.ROW_ART_PX
import com.lilybloom.music.data.model.artworkAt
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import java.io.File
import java.util.Locale
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext

/** The song poster editor: up to five songs as floating cards, the user's own photo cut out in
 * front of them (or their video playing behind), and an export as image, moving photo or video
 * with the song on it. */


internal enum class PosterTab { PHOTO, CARDS, CARD_STYLE, BACKGROUND, EFFECTS }

internal enum class SongSource { CURRENT, RECENT, LIBRARY, SEARCH }

internal enum class ExportAction { SAVE, INSTAGRAM, SHARE }

/** The poster's chosen state: white with near-black type in both themes. */
internal val PosterSelectedBackground = Color.White
internal val PosterSelectedForeground = Color(0xFF111114)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PosterScreen(
    seed: Song?,
    recent: List<Song>,
    seeds: List<Song> = emptyList(),
    library: List<Song>,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selected by remember(seed?.videoId, seeds.map { it.videoId }) {
        mutableStateOf(seeds.distinctBy { it.videoId }.take(5).ifEmpty { listOfNotNull(seed) })
    }
    var importedFontPath by remember {
        mutableStateOf(
            selectedImportedFont(context)
                ?.takeIf { importedTypeface(it) != null }
                ?.absolutePath,
        )
    }
    val designState = remember {
        mutableStateOf(
            PosterDesign(
                font = if (importedFontPath != null) PosterFont.IMPORTED else PosterFont.APP,
            ),
        )
    }
    var design by designState
    var ratio by remember { mutableStateOf(PosterRatio.STORY) }
    var tab by remember { mutableStateOf(PosterTab.PHOTO) }
    // The export choices live behind the check at the top right, in a
    // bottom sheet, so the setup below the preview is only editing.
    var exportSheetOpen by remember { mutableStateOf(false) }
    var arrangement by remember { mutableStateOf<PosterArrangement?>(null) }
    var transformAnimJob by remember { mutableStateOf<Job?>(null) }

    var photoUri by remember { mutableStateOf<Uri?>(null) }
    var photo by remember { mutableStateOf<Bitmap?>(null) }
    var person by remember { mutableStateOf<Bitmap?>(null) }
    var cutoutOn by remember { mutableStateOf(false) }
    var splitLayers by remember { mutableStateOf(false) }
    var subjectBounds by remember { mutableStateOf<PosterSubjectBounds?>(null) }
    var cutting by remember { mutableStateOf(false) }
    var cutoutFailed by remember { mutableStateOf(false) }
    var enhance by remember { mutableStateOf(PosterEnhance.OFF) }
    val personSizeState = remember { mutableFloatStateOf(1f) }
    var personSize by personSizeState
    val personShiftState = remember { mutableFloatStateOf(0f) }
    var personShift by personShiftState
    val splitPhotoScaleState = remember { mutableFloatStateOf(1f) }
    var splitPhotoScale by splitPhotoScaleState
    val splitPhotoOffsetXState = remember { mutableFloatStateOf(0f) }
    var splitPhotoOffsetX by splitPhotoOffsetXState
    val splitPhotoOffsetYState = remember { mutableFloatStateOf(0f) }
    var splitPhotoOffsetY by splitPhotoOffsetYState
    var splitTransformSeeded by remember { mutableStateOf(false) }
    fun resetSplitPhotoTransform() {
        splitPhotoScale = 1f
        splitPhotoOffsetX = 0f
        splitPhotoOffsetY = 0f
        splitTransformSeeded = false
    }
    var watermarkPosition by remember {
        mutableStateOf(WatermarkPreference.read(context))
    }
    var backgroundPhoto by remember { mutableStateOf<Bitmap?>(null) }
    val cardTransformsState = remember {
        mutableStateOf<Map<String, PosterCardTransform>>(emptyMap())
    }
    var cardTransforms by cardTransformsState
    fun animateCardTransforms(target: Map<String, PosterCardTransform>) {
        transformAnimJob?.cancel()
        val from = cardTransforms
        if (from == target) return
        transformAnimJob = scope.launch {
            val progress = Animatable(0f)
            progress.animateTo(
                1f,
                tween(durationMillis = 460, easing = FastOutSlowInEasing),
            ) {
                val fraction = value
                cardTransforms = (from.keys + target.keys).associateWith { id ->
                    val start = from[id] ?: PosterCardTransform()
                    val end = target[id] ?: PosterCardTransform()
                    end.copy(
                        offsetX = lerp(start.offsetX, end.offsetX, fraction),
                        offsetY = lerp(start.offsetY, end.offsetY, fraction),
                        scale = lerp(start.scale, end.scale, fraction),
                        rotation = lerp(start.rotation, end.rotation, fraction),
                        tilt3d = lerp(start.tilt3d, end.tilt3d, fraction),
                    )
                }
            }
            cardTransforms = target
        }
    }
    var editingCardId by remember { mutableStateOf<String?>(null) }
    val activeCardIdState = remember { mutableStateOf<String?>(null) }
    var activeCardId by activeCardIdState
    val selectedIds = remember(selected) { selected.map { it.videoId } }
    LaunchedEffect(selectedIds) {
        if (selected.none { it.videoId == editingCardId }) {
            editingCardId = selected.firstOrNull()?.videoId
        }
        if (selected.none { it.videoId == activeCardId }) {
            activeCardId = null
        }
    }

    var videoUri by remember { mutableStateOf<Uri?>(null) }
    var videoInfo by remember { mutableStateOf<PosterVideoInfo?>(null) }

    var artwork by remember { mutableStateOf<Map<String, Bitmap>>(emptyMap()) }
    val artworkCache = remember {
        LinkedHashMap<String, Pair<Int, Bitmap>>(16, 0.75f, true)
    }
    val artworkInFlight = remember { mutableSetOf<String>() }
    val currentSelected by rememberUpdatedState(selected)
    fun publishArtwork() {
        artwork = currentSelected.mapNotNull { song ->
            artworkCache[song.videoId]?.let { song.videoId to it.second }
        }.toMap()
    }
    fun trimArtworkCache() {
        val keep = currentSelected.map { it.videoId }.toSet()
        val iterator = artworkCache.entries.iterator()
        while (artworkCache.size > 8 && iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.key !in keep) iterator.remove()
        }
    }
    fun prefetchArtwork(songs: List<Song>): List<Job> = songs.mapNotNull { song ->
        val held = artworkCache[song.videoId]
        if (held != null && held.first >= POSTER_ART_PX) return@mapNotNull null
        if (!artworkInFlight.add(song.videoId)) return@mapNotNull null
        scope.launch {
            try {
                if (held == null) {
                    loadPosterArtwork(context, listOf(song), ROW_ART_PX)[song.videoId]
                        ?.let { small ->
                            val placeholder = withContext(Dispatchers.Default) {
                                blurredPlaceholder(small)
                            }
                            artworkCache[song.videoId] = ROW_ART_PX to placeholder
                            publishArtwork()
                        }
                }
                loadPosterArtwork(context, listOf(song), POSTER_ART_PX)[song.videoId]
                    ?.let { sharp ->
                        artworkCache[song.videoId] = POSTER_ART_PX to sharp
                        trimArtworkCache()
                        publishArtwork()
                    }
            } finally {
                artworkInFlight.remove(song.videoId)
            }
        }
    }
    fun neighbourSongs(): List<Song> {
        val picked = currentSelected.map { it.videoId }.toSet()
        val neighbours = LinkedHashMap<String, Song>()
        for (list in listOf(recent, library)) {
            list.forEachIndexed { index, song ->
                if (song.videoId in picked) {
                    for (near in listOf(index - 1, index + 1)) {
                        list.getOrNull(near)?.let { neighbour ->
                            if (neighbour.videoId !in picked) {
                                neighbours[neighbour.videoId] = neighbour
                            }
                        }
                    }
                }
            }
        }
        return neighbours.values.take(6)
    }
    LaunchedEffect(selectedIds) {
        publishArtwork()
        val pickedJobs = prefetchArtwork(selected)
        if (pickedJobs.isNotEmpty()) {
            scope.launch {
                pickedJobs.joinAll()
                neighbourSongs().chunked(2).forEach { pair ->
                    pair.map { neighbour ->
                        scope.launch {
                            loadPosterArtwork(
                                context, listOf(neighbour), POSTER_ART_PX,
                            )
                        }
                    }.joinAll()
                }
            }
        }
    }

    val sourcePhoto = photo ?: videoInfo?.frame
    var enhancedPhoto by remember { mutableStateOf<Pair<Bitmap, Bitmap>?>(null) }
    var enhancedPerson by remember { mutableStateOf<Pair<Bitmap, Bitmap>?>(null) }
    LaunchedEffect(sourcePhoto, person, enhance) {
        if (enhance == PosterEnhance.OFF) return@LaunchedEffect
        val mode = enhance
        val fromPhoto = sourcePhoto
        val fromPerson = person
        val enhanced = withContext(Dispatchers.Default) {
            (fromPhoto?.let { it to enhancePhoto(it, mode) }) to
                (fromPerson?.let { it to enhancePhoto(it, mode) })
        }
        enhancedPhoto = enhanced.first
        enhancedPerson = enhanced.second
    }

    var mediaToken by remember { mutableIntStateOf(0) }
    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val token = ++mediaToken
        videoUri = null
        videoInfo = null
        photoUri = uri
        cutoutOn = false
        splitLayers = false
        subjectBounds = null
        person = null
        personSize = 1f
        personShift = 0f
        resetSplitPhotoTransform()
        cutoutFailed = false
        cutting = true
        scope.launch {
            val loaded = loadPosterPhoto(context, uri)
            if (token != mediaToken) return@launch
            photo = loaded
            if (loaded == null) {
                cutting = false
                cutoutFailed = true
                return@launch
            }
            val cut = cutOutPerson(loaded)
            if (token != mediaToken) return@launch
            person = cut?.person
            subjectBounds = cut?.bounds
            cutoutOn = cut != null
            cutoutFailed = cut == null
            cutting = false
        }
    }
    val videoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val token = ++mediaToken
        photoUri = null
        photo = null
        person = null
        subjectBounds = null
        splitLayers = false
        cutoutOn = false
        resetSplitPhotoTransform()
        cutting = false
        cutoutFailed = false
        videoUri = uri
        scope.launch {
            val info = loadPosterVideo(context, uri)
            if (token == mediaToken) videoInfo = info
        }
    }

    var backgroundToken by remember { mutableIntStateOf(0) }
    val backgroundPhotoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val token = ++backgroundToken
        scope.launch {
            val loaded = loadPosterPhoto(context, uri, MAX_BACKGROUND_PHOTO_SIDE)
            if (token != backgroundToken) return@launch
            if (loaded != null) {
                backgroundPhoto = loaded
                design = design.copy(background = PosterBackground.PHOTO)
            }
        }
    }

    fun buildScene(): PosterScene {
        val source = photo ?: videoInfo?.frame
        val shownPhoto = if (enhance == PosterEnhance.OFF) {
            source
        } else {
            enhancedPhoto?.takeIf { it.first === source }?.second ?: source
        }
        val shownPerson = if (enhance == PosterEnhance.OFF) {
            person
        } else {
            enhancedPerson?.takeIf { it.first === person }?.second ?: person
        }
        return PosterScene(
            songs = selected,
            ratio = ratio,
            design = design,
            person = if (videoUri == null) shownPerson else null,
            photo = shownPhoto,
            cutout = cutoutOn && videoUri == null,
            splitLayers = splitLayers && videoUri == null,
            subjectBounds = if (videoUri == null) subjectBounds else null,
            splitPhotoScale = splitPhotoScale,
            splitPhotoOffsetX = splitPhotoOffsetX,
            splitPhotoOffsetY = splitPhotoOffsetY,
            personSize = personSize,
            personShift = personShift,
            backgroundPhoto = backgroundPhoto,
            cardTransforms = cardTransforms,
            overlayBrightness = videoUri != null,
            watermarkPosition = watermarkPosition,
            importedFontPath = importedFontPath,
        )
    }
    val renderer = remember {
        PosterRenderer(
            context,
            PosterScene(
                songs = seeds.distinctBy { it.videoId }.take(5)
                    .ifEmpty { listOfNotNull(seed) },
            ),
            emptyMap(),
        )
    }
    val sceneVersionState = remember { mutableIntStateOf(0) }
    LaunchedEffect(renderer) {
        snapshotFlow { buildScene() to artwork }.collect { (scene, sleeves) ->
            renderer.scene = scene
            renderer.artwork = sleeves
            sceneVersionState.intValue++
        }
    }

    // Export choices. The user sets every one; nothing is capped for them.
    var exportKind by remember { mutableStateOf(PosterExportKind.VIDEO) }
    var durationSeconds by remember { mutableIntStateOf(10) }
    var silent by remember { mutableStateOf(false) }
    var audioStartSeconds by remember { mutableFloatStateOf(0f) }
    var shortSide by remember { mutableIntStateOf(1080) }
    var frameRate by remember { mutableIntStateOf(30) }
    var exporting by remember { mutableStateOf(false) }
    // The honest note when this device's encoder could not use the
    // chosen settings and the export stepped down; shown in the
    // app's own elegant popup, never a stock dialog.
    var exportFallbackNote by remember { mutableStateOf<String?>(null) }
    val exportProgressState = remember { mutableIntStateOf(0) }
    var exportProgress by exportProgressState
    var audioSong by remember(seed?.videoId) { mutableStateOf(seed) }
    LaunchedEffect(selectedIds) {
        if (audioSong == null) audioSong = selected.firstOrNull()
    }
    val audioPreview = remember { PosterAudioPreview(context) }
    var previewingAudio by remember { mutableStateOf(false) }
    val previewPositionState = remember { mutableFloatStateOf(0f) }
    var previewPositionSeconds by previewPositionState
    DisposableEffect(Unit) {
        onDispose { audioPreview.release() }
    }
    SideEffect {
        audioPreview.onEnded = {
            previewingAudio = false
            previewPositionSeconds = audioStartSeconds
        }
    }
    LaunchedEffect(previewingAudio) {
        while (previewingAudio) {
            previewPositionSeconds = audioPreview.positionMs() / 1000f
            delay(50L)
        }
    }
    LaunchedEffect(audioSong?.videoId, durationSeconds, silent) {
        if (previewingAudio) {
            audioPreview.stop()
            previewingAudio = false
            previewPositionSeconds = audioStartSeconds
        }
    }
    LaunchedEffect(audioSong?.videoId, durationSeconds) {
        val songSeconds = parseDurationSeconds(audioSong?.durationText) ?: 240
        val maxStart = (songSeconds - durationSeconds).coerceAtLeast(0).toFloat()
        if (audioStartSeconds > maxStart) audioStartSeconds = maxStart
    }

    fun runExport(action: ExportAction) {
        if (selected.isEmpty()) {
            Toast.makeText(context, R.string.poster_need_song, Toast.LENGTH_SHORT).show()
            return
        }
        if (exporting) return
        exporting = true
        exportProgress = 0
        scope.launch {
            val unfinished = selected.filter {
                (artworkCache[it.videoId]?.first ?: 0) < POSTER_ART_PX
            }
            if (unfinished.isNotEmpty()) {
                loadPosterArtwork(context, unfinished, POSTER_ART_PX)
                    .forEach { (videoId, sleeve) ->
                        artworkCache[videoId] = POSTER_ART_PX to sleeve
                    }
                trimArtworkCache()
                publishArtwork()
            }
            val scene = buildScene()
            renderer.scene = scene
            renderer.artwork = artwork
            val result = try {
                when (exportKind) {
                    PosterExportKind.IMAGE -> exportPosterImage(context, renderer, ratio, shortSide)
                    PosterExportKind.GIF -> exportPosterGif(
                        context, renderer, ratio, durationSeconds,
                    ) { exportProgress = it }
                    PosterExportKind.MOTION -> {
                        val videoScene = if (videoUri != null) {
                            scene.copy(
                                person = null, photo = null, cutout = false,
                                splitLayers = false, subjectBounds = null,
                                overlayBrightness = true,
                            )
                        } else {
                            scene
                        }
                        exportPosterMotionPhoto(
                            context = context,
                            stillRenderer = PosterRenderer(context, scene, artwork),
                            videoRenderer = PosterRenderer(context, videoScene, artwork),
                            ratio = ratio,
                            shortSide = shortSide,
                            durationSeconds = durationSeconds,
                            frameRate = frameRate,
                            userVideo = videoUri,
                            userVideoDurationMs = videoInfo?.durationMs ?: 0L,
                            song = audioSong ?: selected.firstOrNull(),
                            silent = silent,
                            audioStartMs = (audioStartSeconds * 1000).toLong(),
                            onProgress = { exportProgress = it },
                        )
                    }
                    PosterExportKind.VIDEO -> {
                        val videoScene = if (videoUri != null) {
                            scene.copy(
                                person = null, photo = null, cutout = false,
                                splitLayers = false, subjectBounds = null,
                                overlayBrightness = true,
                            )
                        } else {
                            scene
                        }
                        exportPosterVideo(
                            context = context,
                            renderer = PosterRenderer(context, videoScene, artwork),
                            ratio = ratio,
                            shortSide = shortSide,
                            durationSeconds = durationSeconds,
                            frameRate = frameRate,
                            userVideo = videoUri,
                            userVideoDurationMs = videoInfo?.durationMs ?: 0L,
                            song = audioSong ?: selected.firstOrNull(),
                            silent = silent,
                            audioStartMs = (audioStartSeconds * 1000).toLong(),
                            onProgress = { exportProgress = it },
                        )
                    }
                }
            } catch (e: Exception) {
                null
            }
            exporting = false
            if (result == null) {
                Toast.makeText(context, posterExportLastError()?.let { context.getString(R.string.poster_export_failed_detail, it) } ?: context.getString(R.string.poster_export_failed), Toast.LENGTH_LONG).show()
                return@launch
            }
            if (!result.audioIncluded) {
                Toast.makeText(context, R.string.poster_audio_unavailable, Toast.LENGTH_LONG).show()
            }
            if (exportKind == PosterExportKind.VIDEO ||
                exportKind == PosterExportKind.MOTION
            ) {
                // The encoder refused the requested settings and the
                // export stepped down the ladder; say what the file
                // really carries instead of hiding the step.
                val requestedWidth = ratio.size(shortSide).first
                if (result.frameRateUsed in 1 until frameRate ||
                    result.widthUsed in 1 until requestedWidth
                ) {
                    exportFallbackNote = context.getString(
                        R.string.poster_encoder_fallback,
                        result.widthUsed, result.heightUsed,
                        result.frameRateUsed,
                    )
                }
            }
            val label = selected.firstOrNull()?.title ?: "poster"
            when (action) {
                ExportAction.SAVE -> {
                    val saved = savePosterToGallery(context, result, label)
                    Toast.makeText(
                        context,
                        if (saved) R.string.poster_saved else R.string.poster_export_failed,
                        Toast.LENGTH_SHORT,
                    ).show()
                }
                ExportAction.INSTAGRAM -> sharePosterToInstagramStory(
                    context, result, context.getString(R.string.poster_share_instagram),
                )
                ExportAction.SHARE -> sharePoster(
                    context, result, context.getString(R.string.poster_share_other),
                )
            }
        }
    }

    exportFallbackNote?.let { note ->
        IosAlertPopup(
            onDismiss = { exportFallbackNote = null },
            widthFraction = 0.86f,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    note,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    stringResource(R.string.karaoke_failed_ok),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .align(Alignment.End)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { exportFallbackNote = null }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
    }

    val controlsScroll = rememberScrollState()
    val configuration = LocalConfiguration.current
    val previewHeights = posterPreviewHeights(configuration, ratio)
    val shrinkReserveDp = (previewHeights.first - previewHeights.second)
        .coerceAtLeast(0f)
    CompositionLocalProvider(LocalOverscrollFactory provides null) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(
                start = contentPadding.calculateLeftPadding(LocalLayoutDirection.current),
                end = contentPadding.calculateRightPadding(LocalLayoutDirection.current),
                top = (contentPadding.calculateTopPadding() - TopBarContentHeight)
                    .coerceAtLeast(0.dp),
                bottom = contentPadding.calculateBottomPadding(),
            ),
    ) {
    Column(Modifier.fillMaxSize()) {
        StickyPosterPreview(
            tab = tab,
            controlsScroll = controlsScroll,
            renderer = renderer,
            sceneVersion = sceneVersionState,
            ratio = ratio,
            videoUri = videoUri,
            cutting = cutting,
            cardTransforms = cardTransformsState,
            onCardTransform = remember {
                { videoId: String, transform: PosterCardTransform ->
                    transformAnimJob?.cancel()
                    cardTransforms = cardTransforms + (videoId to transform)
                }
            },
            personShift = personShiftState,
            personSize = personSizeState,
            onPersonChange = remember {
                { shift: Float, size: Float ->
                    personShift = shift
                    personSize = size
                }
            },
            splitPhotoScale = splitPhotoScaleState,
            splitPhotoOffsetX = splitPhotoOffsetXState,
            splitPhotoOffsetY = splitPhotoOffsetYState,
            onSplitPhotoChange = remember {
                { offsetX: Float, offsetY: Float, scale: Float ->
                    splitPhotoOffsetX = offsetX
                    splitPhotoOffsetY = offsetY
                    splitPhotoScale = scale
                }
            },
            activeCardId = activeCardIdState,
            onActiveCardChange = remember {
                { videoId: String? ->
                    activeCardId = videoId
                    if (videoId != null) editingCardId = videoId
                }
            },
            onPreviewScroll = remember {
                { deltaPx: Float ->
                    controlsScroll.dispatchRawDelta(deltaPx)
                }
            },
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(controlsScroll)
                .padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(R.string.poster_drag_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PosterRatio.entries.forEach { option ->
                ChoiceChip(
                    label = option.label,
                    selected = ratio == option,
                    modifier = Modifier.weight(1f),
                ) { ratio = option }
            }
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .lightweightLiquidGlass(
                        shape = CircleShape,
                        fallbackColor = MaterialTheme.colorScheme.surfaceVariant,
                        glassAlpha = 0.50f,
                    )
                    .clickable {
                        design = PosterDesign.random().copy(
                            customColor = design.customColor,
                            customGradient = design.customGradient,
                            backgroundBlur = design.backgroundBlur,
                            backgroundBrightness = design.backgroundBrightness,
                            customGradientAngle = design.customGradientAngle,
                            effectIntensity = design.effectIntensity,
                            cardEffect = design.cardEffect,
                            cardEffectIntensity = design.cardEffectIntensity,
                            cardEffectSpeed = design.cardEffectSpeed,
                            subjectBlend = design.subjectBlend,
                            subjectBlendAmount = design.subjectBlendAmount,
                            font = design.font,
                        )
                        animateCardTransforms(
                            resetPosterPlacementKeepingLayer(cardTransforms),
                        )
                        arrangement = null
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Shuffle,
                    contentDescription = stringResource(R.string.poster_randomize),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        when (tab) {
            PosterTab.PHOTO -> PhotoTab(
                hasPhoto = photoUri != null,
                hasVideo = videoUri != null,
                cutoutOn = cutoutOn,
                splitLayers = splitLayers,
                cutoutAvailable = person != null,
                cutoutFailed = cutoutFailed,
                cutting = cutting,
                enhance = enhance,
                personSize = personSizeState,
                personShift = personShiftState,
                splitPhotoScale = splitPhotoScaleState,
                splitPhotoOffsetX = splitPhotoOffsetXState,
                splitPhotoOffsetY = splitPhotoOffsetYState,
                onChangePhoto = {
                    photoPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                },
                onChooseVideo = {
                    videoPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly),
                    )
                },
                onRemoveMedia = {
                    mediaToken++
                    photoUri = null
                    photo = null
                    person = null
                    subjectBounds = null
                    splitLayers = false
                    cutoutOn = false
                    cutting = false
                    personSize = 1f
                    personShift = 0f
                    resetSplitPhotoTransform()
                    videoUri = null
                    videoInfo = null
                    cutoutFailed = false
                },
                onCutoutChange = { wanted ->
                    if (wanted) splitLayers = false
                    cutoutOn = wanted && person != null
                },
                onSplitLayersChange = { wanted ->
                    splitLayers = wanted && person != null && subjectBounds != null
                    cutoutOn = !splitLayers && person != null
                    if (splitLayers && !splitTransformSeeded) {
                        val seededScale = personSize.coerceIn(1f, SPLIT_PHOTO_MAX_SCALE)
                        splitPhotoScale = seededScale
                        splitPhotoOffsetX = photo?.let { held ->
                            val frameWidth = ratio.widthRatio.toFloat()
                            val frameHeight = ratio.heightRatio.toFloat()
                            val resting = posterCoverFrame(
                                frameWidth, frameHeight,
                                held.width, held.height, seededScale,
                            )
                            val shifted = posterCoverFrame(
                                frameWidth, frameHeight,
                                held.width, held.height, seededScale, personShift,
                            )
                            ((shifted[0] - resting[0]) / frameWidth).coerceIn(
                                -SPLIT_PHOTO_MAX_OFFSET, SPLIT_PHOTO_MAX_OFFSET,
                            )
                        } ?: 0f
                        splitPhotoOffsetY = 0f
                        splitTransformSeeded = true
                    }
                },
                onRestoreBackground = { cutoutOn = false },
                design = designState,
                onDesignChange = remember { { design = it } },
                onEnhanceChange = { enhance = it },
                onPersonSizeChange = { personSize = it },
                onPersonShiftChange = { personShift = it },
                onSplitPhotoChange = { offsetX, offsetY, scale ->
                    splitPhotoOffsetX = offsetX
                    splitPhotoOffsetY = offsetY
                    splitPhotoScale = scale
                },
            )
            PosterTab.CARDS -> CardsTab(
                seed = seed,
                recent = recent,
                library = library,
                selected = selected,
                onToggle = { song ->
                    selected = when {
                        selected.any { it.videoId == song.videoId } -> {
                            cardTransforms = cardTransforms - song.videoId
                            selected.filterNot { it.videoId == song.videoId }
                        }
                        selected.size >= POSTER_MAX_SONGS -> {
                            Toast.makeText(
                                context, R.string.poster_max_songs, Toast.LENGTH_SHORT,
                            ).show()
                            selected
                        }
                        else -> {
                            cardTransforms = cardTransforms - song.videoId
                            selected + song
                        }
                    }
                },
            )
            PosterTab.CARD_STYLE -> CardStyleTab(
                songs = selected,
                editingCardId = editingCardId,
                design = designState,
                cardTransforms = cardTransformsState,
                importedFontPath = importedFontPath,
                onFontChange = { picked, path ->
                    design = design.copy(font = picked)
                    if (picked == PosterFont.IMPORTED && path != null) {
                        importedFontPath = path
                        selectImportedFont(context, File(path))
                    }
                },
                onImportedFontDeleted = { deletedPath ->
                    if (importedFontPath == deletedPath) {
                        importedFontPath = null
                        selectImportedFont(context, null)
                        if (design.font == PosterFont.IMPORTED) {
                            design = design.copy(font = PosterFont.APP)
                        }
                    }
                },
                onEditingCardChange = { editingCardId = it; activeCardId = it },
                onCardTransform = { videoId, transform ->
                    cardTransforms = cardTransforms + (videoId to transform)
                },
                onDesignChange = { design = it },
                onCardTransformsChange = { cardTransforms = it },
                onCardTransforms = { updates ->
                    cardTransforms = cardTransforms + updates
                },
                arrangement = arrangement,
                onApplyArrangement = { picked ->
                    arrangement = picked
                    design = design.copy(scatter = 0f)
                    val wide = ratio.widthRatio > ratio.heightRatio * 1.05f
                    val personInFront = !splitLayers && cutoutOn && person != null && videoUri == null
                    val hasBackdrop = photo != null || backgroundPhoto != null ||
                        videoInfo?.frame != null
                    animateCardTransforms(picked.applyTo(
                        songIds = selectedIds,
                        existing = cardTransforms,
                        ratio = ratio,
                        anchorX = if (wide && personInFront) 0.40f else 0.50f,
                        anchorY = when {
                            wide -> 0.50f
                            personInFront || hasBackdrop -> 0.40f
                            else -> 0.47f
                        },
                        seed = System.currentTimeMillis(),
                    ))
                },
                onResetAllCards = {
                    animateCardTransforms(emptyMap())
                    arrangement = null
                },
            )
            PosterTab.BACKGROUND -> BackgroundTab(
                designState = designState,
                hasBackgroundPhoto = backgroundPhoto != null,
                onDesignChange = remember { { design = it } },
                onPickBackgroundPhoto = remember {
                    {
                        backgroundPhotoPicker.launch(
                            PickVisualMediaRequest(
                                ActivityResultContracts.PickVisualMedia.ImageOnly,
                            ),
                        )
                    }
                },
                onRemoveBackgroundPhoto = remember { { backgroundPhoto = null } },
            )
            PosterTab.EFFECTS -> EffectsTab(
                design = designState,
                onDesignChange = remember { { design = it } },
                watermarkPosition = watermarkPosition,
                onWatermarkPositionChange = { picked ->
                    watermarkPosition = picked
                    WatermarkPreference.write(context, picked)
                },
            )
        }

        Spacer(Modifier.height((120f + shrinkReserveDp).dp))
        }
    }
        // The check at the top right, level with the back button: it
        // opens the export sheet, the studio's one finishing action.
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = 18.dp)
                .size(44.dp)
                .shadow(10.dp, CircleShape, clip = false)
                .clip(CircleShape)
                .background(PosterSelectedBackground)
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant,
                    shape = CircleShape,
                )
                .liquidGlassRim(CircleShape)
                .clickable { exportSheetOpen = true },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.Check,
                contentDescription = stringResource(R.string.poster_export_options),
                tint = PosterSelectedForeground,
                modifier = Modifier.size(24.dp),
            )
        }
        val pillFloorTopUp = (
            floatingBarInsets.asPaddingValues().calculateBottomPadding() -
                contentPadding.calculateBottomPadding()
            ).coerceAtLeast(0.dp)
        StudioPillTabs(
            tabs = listOf(
                StudioPillTab(
                    PosterTab.PHOTO,
                    stringResource(R.string.poster_pill_photo),
                    Icons.Rounded.PhotoLibrary,
                ),
                StudioPillTab(
                    PosterTab.CARDS,
                    stringResource(R.string.poster_pill_songs),
                    Icons.Rounded.MusicNote,
                ),
                StudioPillTab(
                    PosterTab.CARD_STYLE,
                    stringResource(R.string.poster_pill_cards),
                    Icons.Rounded.Style,
                ),
                StudioPillTab(
                    PosterTab.BACKGROUND,
                    stringResource(R.string.poster_pill_backdrop),
                    Icons.Rounded.Wallpaper,
                ),
                StudioPillTab(
                    PosterTab.EFFECTS,
                    stringResource(R.string.poster_pill_effects),
                    Icons.Rounded.AutoAwesome,
                ),
            ),
            selected = tab,
            onSelect = { tab = it },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 19.dp)
                .padding(bottom = 10.dp + pillFloorTopUp),
        )
    }
    if (exportSheetOpen) {
        // The elegant sheet: rounded top, the app's own surface, every
        // export choice (format, quality, duration, sound) and the save
        // and share actions, wired to the same export as before.
        ModalBottomSheet(
            onDismissRequest = { exportSheetOpen = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = MaterialTheme.colorScheme.surface.copy(
                alpha = if (posterGlassOn()) 0.86f else 1f,
            ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 640.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 28.dp),
            ) {
            ExportSection(
                ratio = ratio,
                kind = exportKind,
                onKindChange = { exportKind = it },
                durationSeconds = durationSeconds,
                onDurationChange = { durationSeconds = it },
                silent = silent,
                onSilentChange = { silent = it },
                audioSong = audioSong,
                onAudioSongChange = { audioSong = it },
                selectedSongs = selected,
                recent = recent,
                library = library,
                previewingAudio = previewingAudio,
                onToggleAudioPreview = {
                    if (previewingAudio) {
                        audioPreview.stop()
                        previewingAudio = false
                        previewPositionSeconds = audioStartSeconds
                    } else {
                        val song = audioSong ?: selected.firstOrNull()
                        val started = song != null && audioPreview.play(
                            song = song,
                            startMs = (audioStartSeconds * 1000).toLong(),
                            durationMs = durationSeconds * 1000L,
                        )
                        if (started) {
                            previewPositionSeconds = audioStartSeconds
                            previewingAudio = true
                        } else {
                            Toast.makeText(
                                context,
                                R.string.poster_audio_unavailable,
                                Toast.LENGTH_LONG,
                            ).show()
                        }
                    }
                },
                audioStartSeconds = audioStartSeconds,
                onAudioStartChange = { audioStartSeconds = it },
                previewPositionSeconds = previewPositionState,
                onAudioSeek = { targetSeconds ->
                    audioStartSeconds = targetSeconds
                    previewPositionSeconds = targetSeconds
                    val song = audioSong ?: selected.firstOrNull()
                    val started = song != null && audioPreview.play(
                        song = song,
                        startMs = (targetSeconds * 1000).toLong(),
                        durationMs = durationSeconds * 1000L,
                    )
                    if (!started) {
                        previewingAudio = false
                        Toast.makeText(
                            context,
                            R.string.poster_audio_unavailable,
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                },
                shortSide = shortSide,
                onShortSideChange = { shortSide = it },
                frameRate = frameRate,
                onFrameRateChange = { frameRate = it },
                exporting = exporting,
                exportProgress = exportProgressState,
                onExport = ::runExport,
            )
            }
        }
    }
    }
}

/** "3:45" to seconds, or null when the row never said. */
