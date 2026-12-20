package com.lilybloom.music.ui.poster

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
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
import com.lilybloom.music.ui.replay.year.BestParts
import com.lilybloom.music.data.model.ROW_ART_PX
import com.lilybloom.music.data.model.artworkAt
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The song poster editor: up to five songs as floating cards, the user's own
 * photo cut out in front of them (or their video playing behind), and an
 * export as image, moving photo or video with the song on it.
 *
 * Everything is processed on the device. The preview is the renderer's own
 * drawing animated, so the exported file matches what was on screen.
 */

private enum class PosterTab { PHOTO, CARDS, CARD_STYLE, BACKGROUND, EFFECTS }

private enum class SongSource { CURRENT, RECENT, LIBRARY, SEARCH }

private enum class ExportAction { SAVE, INSTAGRAM, SHARE }

/**
 * The poster's chosen state: white with near-black type in both themes,
 * outlined so it still reads on a light surface. Elegant and neutral,
 * never the theme's tinted container colour.
 */
private val PosterSelectedBackground = Color.White
private val PosterSelectedForeground = Color(0xFF111114)

@Composable
internal fun PosterScreen(
    seed: Song?,
    recent: List<Song>,
    // Songs picked before the editor opened — a playlist shortcut's pick, up
    // to five in pick order. They start selected, ahead of [seed].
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
    var design by remember { mutableStateOf(PosterDesign()) }
    var ratio by remember { mutableStateOf(PosterRatio.STORY) }
    var tab by remember { mutableStateOf(PosterTab.PHOTO) }

    var photoUri by remember { mutableStateOf<Uri?>(null) }
    var photo by remember { mutableStateOf<Bitmap?>(null) }
    var person by remember { mutableStateOf<Bitmap?>(null) }
    var cutoutOn by remember { mutableStateOf(true) }
    var cutting by remember { mutableStateOf(false) }
    var cutoutFailed by remember { mutableStateOf(false) }
    var enhance by remember { mutableStateOf(PosterEnhance.OFF) }
    var personSize by remember { mutableFloatStateOf(1f) }
    var personShift by remember { mutableFloatStateOf(0f) }
    var watermark by remember { mutableStateOf(true) }
    // A picture for the background alone, kept apart from the main photo so
    // the person is never drawn twice.
    var backgroundPhoto by remember { mutableStateOf<Bitmap?>(null) }
    var cardTransforms by remember { mutableStateOf<Map<String, PosterCardTransform>>(emptyMap()) }
    // The one song card the card style tab is editing, by video id.
    var editingCardId by remember { mutableStateOf<String?>(null) }
    // The card carrying the selection marker in the preview. Only this card
    // is active there; tapping it again puts the marker away.
    var activeCardId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(selected.map { it.videoId }) {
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
    LaunchedEffect(selected.map { it.videoId }) {
        // Only sleeves not already held are loaded, so adding a fifth song
        // never reloads the first four or flickers the preview.
        val missing = selected.filter { it.videoId !in artwork }
        if (missing.isNotEmpty()) {
            artwork = artwork + loadPosterArtwork(context, missing)
        }
    }

    // Enhancement is applied to copies, so turning it off restores the photo
    // exactly as picked.
    var shownPhoto by remember { mutableStateOf<Bitmap?>(null) }
    var shownPerson by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(photo, person, enhance, videoInfo) {
        val sourcePhoto = photo ?: videoInfo?.frame
        val sourcePerson = person
        val mode = enhance
        val enhanced = withContext(Dispatchers.Default) {
            (sourcePhoto?.let { enhancePhoto(it, mode) }) to
                (sourcePerson?.let { enhancePhoto(it, mode) })
        }
        shownPhoto = enhanced.first
        shownPerson = enhanced.second
    }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        videoUri = null
        videoInfo = null
        photoUri = uri
        cutoutFailed = false
        cutting = true
        scope.launch {
            val loaded = loadPosterPhoto(context, uri)
            photo = loaded
            person = null
            if (loaded == null) {
                cutting = false
                cutoutFailed = true
                return@launch
            }
            val cut = cutOutPerson(loaded)
            person = cut
            cutoutOn = cut != null
            cutoutFailed = cut == null
            cutting = false
        }
    }
    val videoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        photoUri = null
        photo = null
        person = null
        cutoutFailed = false
        videoUri = uri
        scope.launch { videoInfo = loadPosterVideo(context, uri) }
    }

    val backgroundPhotoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            backgroundPhoto = loadPosterPhoto(context, uri)
            if (backgroundPhoto != null) {
                design = design.copy(background = PosterBackground.PHOTO)
            }
        }
    }

    val scene = PosterScene(
        songs = selected,
        ratio = ratio,
        design = design,
        person = if (videoUri == null) shownPerson else null,
        photo = shownPhoto,
        cutout = cutoutOn && videoUri == null,
        personSize = personSize,
        personShift = personShift,
        backgroundPhoto = backgroundPhoto,
        cardTransforms = cardTransforms,
        overlayBrightness = videoUri != null,
        watermark = watermark,
    )
    // One renderer for the whole editing session, updated in place. Building
    // a new one per recomposition reran palette extraction on every drag
    // frame and slider move, which was the editor's main stall.
    val renderer = remember { PosterRenderer(context, scene, artwork) }
    SideEffect {
        renderer.scene = scene
        renderer.artwork = artwork
    }

    // Export choices. The user sets every one; nothing is capped for them.
    var exportKind by remember { mutableStateOf(PosterExportKind.VIDEO) }
    var durationSeconds by remember { mutableIntStateOf(10) }
    var silent by remember { mutableStateOf(false) }
    var audioStartSeconds by remember { mutableFloatStateOf(0f) }
    var shortSide by remember { mutableIntStateOf(1080) }
    var frameRate by remember { mutableIntStateOf(30) }
    var exporting by remember { mutableStateOf(false) }
    var exportProgress by remember { mutableIntStateOf(0) }
    // The song on the exported video, chosen apart from the cards: it starts
    // as the first card and can be any song the picker offers.
    var audioSong by remember(seed?.videoId) { mutableStateOf(seed) }
    LaunchedEffect(selected.map { it.videoId }) {
        if (audioSong == null) audioSong = selected.firstOrNull()
    }
    val audioPreview = remember { PosterAudioPreview(context) }
    var previewingAudio by remember { mutableStateOf(false) }
    // Where the running preview has reached in the song, in seconds. The
    // start slider's thumb and timer follow it while the preview plays.
    var previewPositionSeconds by remember { mutableFloatStateOf(0f) }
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
    // Changing the song or the length ends a running preview, so what is
    // heard always matches the current choices. Moving the start point
    // does not: dragging the slider seeks the preview instead (below).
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
            val result = try {
                when (exportKind) {
                    PosterExportKind.IMAGE -> exportPosterImage(context, renderer, ratio, shortSide)
                    PosterExportKind.MOVING -> exportPosterMoving(
                        context, renderer, ratio, durationSeconds,
                    ) { exportProgress = it }
                    PosterExportKind.VIDEO -> {
                        // Over the user's video only the cards move; the
                        // person is in the video itself.
                        val videoScene = if (videoUri != null) {
                            scene.copy(
                                person = null, photo = null, cutout = false,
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
                        ) { exportProgress = it }
                    }
                }
            } catch (e: Exception) {
                null
            }
            exporting = false
            if (result == null) {
                Toast.makeText(context, R.string.poster_export_failed, Toast.LENGTH_LONG).show()
                return@launch
            }
            if (!result.audioIncluded) {
                Toast.makeText(context, R.string.poster_audio_unavailable, Toast.LENGTH_LONG).show()
            }
            if (exportKind == PosterExportKind.VIDEO &&
                result.frameRateUsed in 1 until frameRate
            ) {
                // The encoder refused the requested rate and the export
                // stepped down; say which rate the file really carries.
                Toast.makeText(
                    context,
                    context.getString(
                        R.string.poster_fps_fallback, frameRate, result.frameRateUsed,
                    ),
                    Toast.LENGTH_LONG,
                ).show()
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

    // The preview stays pinned at the top and shrinks toward a third of
    // the screen as the controls below scroll, the way a video editor
    // keeps the frame in sight; scrolling back to the top grows it again.
    //
    // The studio takes no overscroll: the app's rubber band let the
    // controls travel past their last row and hang there, so the export
    // buttons ended a pull beyond the end of the scroll. With the effect
    // off every scroll in here — the controls, the chip rows, the song
    // picker — stops and clamps exactly at its end.
    val controlsScroll = rememberScrollState()
    CompositionLocalProvider(LocalOverscrollFactory provides null) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(contentPadding),
    ) {
        StickyPosterPreview(
            tab = tab,
            controlsScroll = controlsScroll,
            renderer = renderer,
            ratio = ratio,
            videoUri = videoUri,
            cutting = cutting,
            cardTransforms = cardTransforms,
            onCardTransform = { videoId, transform ->
                cardTransforms = cardTransforms + (videoId to transform)
            },
            personShift = personShift,
            personSize = personSize,
            onPersonChange = { shift, size ->
                personShift = shift
                personSize = size
            },
            activeCardId = activeCardId,
            onActiveCardChange = { videoId ->
                activeCardId = videoId
                if (videoId != null) editingCardId = videoId
            },
            onPreviewScroll = { deltaPx ->
                scope.launch { controlsScroll.scrollBy(deltaPx) }
            },
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(controlsScroll)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
        Spacer(Modifier.height(10.dp))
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
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable {
                        design = PosterDesign.random().copy(
                            customColor = design.customColor,
                            customGradient = design.customGradient,
                            backgroundBlur = design.backgroundBlur,
                            backgroundBrightness = design.backgroundBrightness,
                            customGradientAngle = design.customGradientAngle,
                            effectIntensity = design.effectIntensity,
                        )
                        cardTransforms = emptyMap()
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

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val tabs = listOf(
                PosterTab.PHOTO to R.string.poster_tab_photo,
                PosterTab.CARDS to R.string.poster_tab_cards,
                PosterTab.CARD_STYLE to R.string.poster_tab_card_style,
                PosterTab.BACKGROUND to R.string.poster_tab_background,
                PosterTab.EFFECTS to R.string.poster_tab_effects,
            )
            tabs.forEach { (option, label) ->
                ChoiceChip(
                    label = stringResource(label),
                    selected = tab == option,
                ) { tab = option }
            }
        }

        when (tab) {
            PosterTab.PHOTO -> PhotoTab(
                hasPhoto = photoUri != null,
                hasVideo = videoUri != null,
                cutoutOn = cutoutOn,
                cutoutAvailable = person != null,
                cutoutFailed = cutoutFailed,
                cutting = cutting,
                enhance = enhance,
                personSize = personSize,
                personShift = personShift,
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
                    photoUri = null
                    photo = null
                    person = null
                    videoUri = null
                    videoInfo = null
                    cutoutFailed = false
                },
                onCutoutChange = { cutoutOn = it },
                onRestoreBackground = { cutoutOn = false },
                onEnhanceChange = { enhance = it },
                onPersonSizeChange = { personSize = it },
                onPersonShiftChange = { personShift = it },
            )
            PosterTab.CARDS -> CardsTab(
                seed = seed,
                recent = recent,
                library = library,
                selected = selected,
                onToggle = { song ->
                    // A card's preset is its own, keyed by song id: removing
                    // the card drops the preset with it, and a card added
                    // fresh starts from the default preset, never from the
                    // preset of whichever card was edited before it.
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
                cardStyle = design.cardStyle,
                cardTransforms = cardTransforms,
                onEditingCardChange = { editingCardId = it; activeCardId = it },
                onCardTransform = { videoId, transform ->
                    cardTransforms = cardTransforms + (videoId to transform)
                },
                onResetAllCards = { cardTransforms = emptyMap() },
            )
            PosterTab.BACKGROUND -> BackgroundTab(
                design = design,
                hasBackgroundPhoto = backgroundPhoto != null,
                onDesignChange = { design = it },
                onPickBackgroundPhoto = {
                    backgroundPhotoPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                },
                onRemoveBackgroundPhoto = { backgroundPhoto = null },
            )
            PosterTab.EFFECTS -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ChoicePopupRow(
                    title = stringResource(R.string.poster_tab_effects),
                    options = listOf(
                        PosterEffect.NONE to R.string.poster_effect_none,
                        PosterEffect.GRAIN to R.string.poster_effect_grain,
                        PosterEffect.VIGNETTE to R.string.poster_effect_vignette,
                        PosterEffect.GLOW to R.string.poster_effect_glow,
                        PosterEffect.SPARKLES to R.string.poster_effect_sparkles,
                        PosterEffect.SHIMMER to R.string.poster_effect_shimmer,
                        PosterEffect.BOKEH to R.string.poster_effect_bokeh,
                    ),
                    selected = design.effect,
                ) { design = design.copy(effect = it) }
                if (design.effect != PosterEffect.NONE) {
                    SliderRow(
                        label = stringResource(R.string.poster_effect_intensity),
                        value = design.effectIntensity,
                        valueRange = 0f..1f,
                        neutralValue = 0f,
                    ) { design = design.copy(effectIntensity = it) }
                }
                SwitchRow(
                    label = stringResource(R.string.poster_watermark),
                    checked = watermark,
                    onCheckedChange = { watermark = it },
                )
            }
        }

        ExportSection(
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
            previewPositionSeconds = previewPositionSeconds,
            onAudioSeek = { targetSeconds ->
                // The drag lands on a new start point and the preview
                // jumps there and plays on for the chosen length, so
                // what is heard is the stretch that will be exported.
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
            exportProgress = exportProgress,
            onExport = ::runExport,
        )
        // Just enough air under the last row to clear the navigation
        // inset the shell already reserved — no reserved band for bars
        // that are not drawn over the studio.
        Spacer(Modifier.height(16.dp))
        }
    }
    }
}

/** "3:45" to seconds, or null when the row never said. */
private fun parseDurationSeconds(durationText: String?): Int? {
    val parts = durationText?.split(':')?.map { it.toIntOrNull() ?: return null } ?: return null
    return when (parts.size) {
        2 -> parts[0] * 60 + parts[1]
        3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
        else -> null
    }
}

private fun formatClock(seconds: Float): String {
    val total = seconds.roundToInt().coerceAtLeast(0)
    return if (total >= 3600) {
        "%d:%02d:%02d".format(total / 3600, (total % 3600) / 60, total % 60)
    } else {
        "%d:%02d".format(total / 60, total % 60)
    }
}

/**
 * The preview pinned over the controls. It stands tall at the top of the
 * scroll and settles to about a third of the screen once the controls move,
 * still large enough to drag a card in, the way a video editor keeps the
 * frame lifted in sight. The shrink is one-to-one with the scroll itself:
 * the frame gives up exactly the height the controls gain, so nothing jumps,
 * and scrolling back to the top grows it again. The size is set outright
 * rather than left to aspect-ratio constraints, which could hold the frame
 * at its tall size while the controls scrolled under it.
 */
@Composable
private fun StickyPosterPreview(
    tab: PosterTab,
    controlsScroll: ScrollState,
    renderer: PosterRenderer,
    ratio: PosterRatio,
    videoUri: Uri?,
    cutting: Boolean,
    cardTransforms: Map<String, PosterCardTransform>,
    onCardTransform: (String, PosterCardTransform) -> Unit,
    personShift: Float,
    personSize: Float,
    onPersonChange: (Float, Float) -> Unit,
    activeCardId: String?,
    onActiveCardChange: (String?) -> Unit,
    onPreviewScroll: (Float) -> Unit,
) {
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val screenHeight = configuration.screenHeightDp.toFloat()
    val availableWidth = (configuration.screenWidthDp - 32).coerceAtLeast(1).toFloat()
    // The tallest the frame can stand at this ratio inside the margins, and
    // the two heights it travels between: tall at the top of the scroll,
    // a third of the screen once the controls have moved.
    val heightByWidth = availableWidth * ratio.heightRatio / ratio.widthRatio
    val expandedHeight = minOf(screenHeight * 0.52f, heightByWidth)
    val collapsedHeight = minOf(screenHeight / 3f, heightByWidth)
    val shrinkDistanceDp = (expandedHeight - collapsedHeight).coerceAtLeast(0f)
    // Read straight from the scroll, quantised to a couple of pixels, so
    // this wrapper alone recomposes as the controls move and the frame
    // follows the finger with no animation trailing behind it.
    val scrollPx = (controlsScroll.value / 2) * 2
    val shrinkFraction = if (shrinkDistanceDp > 0f) {
        val shrinkDistancePx = with(density) { shrinkDistanceDp.dp.toPx() }
        (scrollPx / shrinkDistancePx).coerceIn(0f, 1f)
    } else {
        0f
    }
    val previewHeight = expandedHeight - shrinkDistanceDp * shrinkFraction
    val previewWidth = previewHeight * ratio.widthRatio / ratio.heightRatio
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = 16.dp,
                end = 16.dp,
                // Lifted to the very top once shrunk; a little air while tall.
                top = (8f * (1f - shrinkFraction)).dp,
            ),
        contentAlignment = Alignment.TopCenter,
    ) {
        PosterPreview(
            renderer = renderer,
            ratio = ratio,
            videoUri = videoUri,
            cutting = cutting,
            cardTransforms = cardTransforms,
            onCardTransform = onCardTransform,
            personShift = personShift,
            personSize = personSize,
            onPersonChange = onPersonChange,
            activeCardId = activeCardId,
            onActiveCardChange = onActiveCardChange,
            previewWidthDp = previewWidth,
            previewHeightDp = previewHeight,
            // One thing moves at a time: on the card style tab the photo
            // is locked and only the cards drag; on the photo tab the
            // cards are locked and only the photo drags.
            lockPerson = tab == PosterTab.CARD_STYLE,
            lockCards = tab == PosterTab.PHOTO,
            onPreviewScroll = onPreviewScroll,
        )
    }
}

/**
 * The poster, alive: the renderer's drawing on its own clock, with the
 * user's video playing muted behind the overlay when one is chosen.
 */
@Composable
private fun PosterPreview(
    renderer: PosterRenderer,
    ratio: PosterRatio,
    videoUri: Uri?,
    cutting: Boolean,
    cardTransforms: Map<String, PosterCardTransform>,
    onCardTransform: (String, PosterCardTransform) -> Unit,
    personShift: Float,
    personSize: Float,
    onPersonChange: (Float, Float) -> Unit,
    activeCardId: String?,
    onActiveCardChange: (String?) -> Unit,
    previewWidthDp: Float,
    previewHeightDp: Float,
    lockPerson: Boolean,
    lockCards: Boolean,
    onPreviewScroll: (Float) -> Unit,
) {
    var elapsedNanos by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while (true) withFrameNanos { elapsedNanos = it - start }
    }
    val (previewW, previewH) = ratio.size(448)
    val previewBitmap = remember(previewW, previewH) {
        Bitmap.createBitmap(previewW, previewH, Bitmap.Config.ARGB_8888)
    }
    // The gesture reads the latest values without restarting mid-drag when a
    // drag itself changes them.
    val currentRenderer by rememberUpdatedState(renderer)
    val currentTransforms by rememberUpdatedState(cardTransforms)
    val currentOnCardTransform by rememberUpdatedState(onCardTransform)
    val currentPersonShift by rememberUpdatedState(personShift)
    val currentPersonSize by rememberUpdatedState(personSize)
    val currentOnPersonChange by rememberUpdatedState(onPersonChange)
    val currentActiveCardId by rememberUpdatedState(activeCardId)
    val currentOnActiveCardChange by rememberUpdatedState(onActiveCardChange)
    val currentOnPreviewScroll by rememberUpdatedState(onPreviewScroll)
    val currentLockPerson by rememberUpdatedState(lockPerson)
    val currentLockCards by rememberUpdatedState(lockCards)
    Box(
        modifier = Modifier
            .size(previewWidthDp.dp, previewHeightDp.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .pointerInput(ratio) {
                // The first finger owns the drag and the card follows it
                // exactly. A second finger only pinches and turns around
                // that anchor: landing or lifting it never re-anchors the
                // gesture, so the card cannot jump to the second finger or
                // snap back when it leaves. Only the active card carries
                // the marker; tapping it again puts the marker away. A
                // touch that misses card and person scrolls the controls.
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val scaleX = previewW / size.width.toFloat()
                    val scaleY = previewH / size.height.toFloat()
                    fun toFrame(position: Offset) = Offset(position.x * scaleX, position.y * scaleY)
                    val start = toFrame(down.position)
                    val frames = currentRenderer.cardFrames(previewW.toFloat(), previewH.toFloat())
                    fun hits(frame: PosterRenderer.CardFrame): Boolean {
                        val dx = start.x - frame.centerX
                        val dy = start.y - frame.centerY
                        val radians = Math.toRadians(-frame.rotation.toDouble())
                        val localX = dx * cos(radians) - dy * sin(radians)
                        val localY = dx * sin(radians) + dy * cos(radians)
                        val projectedWidth = frame.width *
                            cos(Math.toRadians(frame.tilt3d.toDouble())).toFloat()
                                .coerceIn(0.45f, 1f)
                        return kotlin.math.abs(localX) <= projectedWidth / 2f &&
                            kotlin.math.abs(localY) <= frame.height / 2f
                    }
                    // Front-layer cards first, then the person, then the
                    // cards behind them: the finger lands on what is seen.
                    // A locked side is passed straight through: with the
                    // photo locked a card behind it still takes the drag,
                    // and with the cards locked the photo takes it instead.
                    val transformsNow = currentTransforms
                    val hitCard = if (currentLockCards) {
                        null
                    } else {
                        frames.firstOrNull {
                            (transformsNow[it.videoId]?.frontOfPhoto == true) && hits(it)
                        } ?: run {
                            val personRect = currentRenderer.personFrame(
                                previewW.toFloat(), previewH.toFloat(),
                            )
                            val hitPersonFirst = !currentLockPerson &&
                                personRect != null &&
                                start.x in personRect.left..personRect.right &&
                                start.y in personRect.top..personRect.bottom
                            if (hitPersonFirst) {
                                null
                            } else {
                                frames.firstOrNull { hits(it) }
                            }
                        }
                    }
                    val personRect = currentRenderer.personFrame(
                        previewW.toFloat(), previewH.toFloat(),
                    )
                    val hitPerson = !currentLockPerson && hitCard == null &&
                        personRect != null &&
                        start.x in personRect.left..personRect.right &&
                        start.y in personRect.top..personRect.bottom
                    if (hitCard == null && !hitPerson) {
                        var lastY = down.position.y
                        var travel = 0f
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                            if (change == null || !change.pressed) break
                            val deltaY = change.position.y - lastY
                            lastY = change.position.y
                            travel += kotlin.math.abs(deltaY)
                            if (travel > 6f) {
                                change.consume()
                                currentOnPreviewScroll(-deltaY)
                            }
                        }
                        return@awaitEachGesture
                    }
                    val wasActive = hitCard != null && hitCard.videoId == currentActiveCardId
                    if (hitCard != null && !wasActive) {
                        currentOnActiveCardChange(hitCard.videoId)
                    }
                    // Only the already active card moves. Touching another
                    // card selects it first; the next drag moves it, so a
                    // stray finger never shoves a card that was not chosen.
                    val cardLocked = hitCard != null && !wasActive
                    down.consume()
                    var transform = hitCard?.let {
                        currentTransforms[it.videoId] ?: PosterCardTransform()
                    } ?: PosterCardTransform()
                    var shift = currentPersonShift
                    var personScale = currentPersonSize
                    var primaryId = down.id
                    var secondaryId: androidx.compose.ui.input.pointer.PointerId? = null
                    var previousPrimary = start
                    var previousDistance = 0f
                    var previousAngle = 0f
                    var primaryTravel = 0f
                    fun distanceBetween(a: Offset, b: Offset): Float {
                        val dx = b.x - a.x
                        val dy = b.y - a.y
                        return sqrt(dx * dx + dy * dy)
                    }
                    fun angleBetween(a: Offset, b: Offset): Float = Math.toDegrees(
                        atan2((b.y - a.y).toDouble(), (b.x - a.x).toDouble()),
                    ).toFloat()
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break
                        // A newly landed second finger anchors the pinch at
                        // its landing place; nothing moves because of it.
                        for (change in pressed) {
                            if (change.id != primaryId && secondaryId == null) {
                                secondaryId = change.id
                                val secondaryPos = toFrame(change.position)
                                previousDistance = distanceBetween(previousPrimary, secondaryPos)
                                previousAngle = angleBetween(previousPrimary, secondaryPos)
                            }
                        }
                        val primaryChange = pressed.firstOrNull { it.id == primaryId }
                        if (primaryChange == null) {
                            // The dragging finger lifted first: the other
                            // finger takes over from where it already is,
                            // so the card stays exactly where it was.
                            val promoted = pressed.firstOrNull { it.id == secondaryId }
                                ?: pressed.first()
                            primaryId = promoted.id
                            secondaryId = null
                            previousPrimary = toFrame(promoted.position)
                            previousDistance = 0f
                            pressed.forEach { it.consume() }
                            continue
                        }
                        val primaryPos = toFrame(primaryChange.position)
                        val dragDelta = primaryPos - previousPrimary
                        previousPrimary = primaryPos
                        primaryTravel += dragDelta.getDistance()
                        var zoom = 1f
                        var turn = 0f
                        val secondaryChange = secondaryId?.let { id ->
                            pressed.firstOrNull { it.id == id }
                        }
                        if (secondaryChange != null) {
                            val secondaryPos = toFrame(secondaryChange.position)
                            val distance = distanceBetween(primaryPos, secondaryPos)
                            val angle = angleBetween(primaryPos, secondaryPos)
                            if (previousDistance > 0f && distance > 0f) {
                                zoom = distance / previousDistance
                                turn = angle - previousAngle
                                if (turn > 180f) turn -= 360f
                                if (turn < -180f) turn += 360f
                            }
                            previousDistance = distance
                            previousAngle = angle
                        } else if (secondaryId != null) {
                            // The pinch finger left: the drag carries on
                            // from the first finger alone, with no jump.
                            secondaryId = null
                            previousDistance = 0f
                        }
                        val moveX = dragDelta.x / previewW
                        val moveY = dragDelta.y / previewH
                        if (hitCard != null) {
                            if (!cardLocked) {
                            transform = transform.copy(
                                offsetX = (transform.offsetX + moveX).coerceIn(-0.65f, 0.65f),
                                offsetY = (transform.offsetY + moveY).coerceIn(-0.65f, 0.65f),
                                scale = (transform.scale * zoom).coerceIn(0.45f, 2.2f),
                                rotation = (transform.rotation + turn).coerceIn(-60f, 60f),
                            )
                            currentOnCardTransform(hitCard.videoId, transform)
                            }
                        } else {
                            shift = (shift + moveX).coerceIn(-0.45f, 0.45f)
                            personScale = (personScale * zoom).coerceIn(0.6f, 1.4f)
                            currentOnPersonChange(shift, personScale)
                        }
                        pressed.forEach { it.consume() }
                    }
                    // A tap on the already active card puts its marker away;
                    // a drag that started on it keeps it.
                    if (hitCard != null && wasActive && primaryTravel < previewW * 0.02f) {
                        currentOnActiveCardChange(null)
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (videoUri != null) {
            AndroidView(
                factory = { ctx ->
                    VideoView(ctx).apply {
                        setVideoURI(videoUri)
                        setOnPreparedListener { player ->
                            player.isLooping = true
                            player.setVolume(0f, 0f)
                            start()
                        }
                    }
                },
                update = { view ->
                    if (view.tag != videoUri) {
                        view.tag = videoUri
                        view.setVideoURI(videoUri)
                        view.setOnPreparedListener { player ->
                            player.isLooping = true
                            player.setVolume(0f, 0f)
                            view.start()
                        }
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
        Canvas(Modifier.fillMaxSize()) {
            val mode = if (videoUri != null) {
                PosterRenderer.Mode.OVERLAY
            } else {
                PosterRenderer.Mode.FULL
            }
            renderer.renderInto(previewBitmap, elapsedNanos / 1_000_000_000f, mode)
            drawImage(
                image = previewBitmap.asImageBitmap(),
                dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                filterQuality = FilterQuality.Medium,
            )
            // The active card's marker, preview only: it never reaches an
            // export. A white outline with corner points, following the
            // card's tilt and its projected 3D width.
            val activeFrame = activeCardId?.let { id ->
                renderer.cardFrames(previewW.toFloat(), previewH.toFloat())
                    .firstOrNull { it.videoId == id }
            }
            if (activeFrame != null) {
                val scaleX = size.width / previewW
                val scaleY = size.height / previewH
                val center = Offset(activeFrame.centerX * scaleX, activeFrame.centerY * scaleY)
                val markerWidth = activeFrame.width * scaleX *
                    cos(Math.toRadians(activeFrame.tilt3d.toDouble())).toFloat()
                        .coerceIn(0.45f, 1f)
                val markerHeight = activeFrame.height * scaleY
                rotate(activeFrame.rotation, center) {
                    drawRoundRect(
                        color = Color.White,
                        topLeft = Offset(
                            center.x - markerWidth / 2f,
                            center.y - markerHeight / 2f,
                        ),
                        size = androidx.compose.ui.geometry.Size(markerWidth, markerHeight),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(
                            markerWidth * 0.075f, markerWidth * 0.075f,
                        ),
                        style = Stroke(width = (size.width * 0.006f).coerceAtLeast(2f)),
                    )
                    val dotRadius = (size.width * 0.014f).coerceAtLeast(4f)
                    listOf(
                        Offset(center.x - markerWidth / 2f, center.y - markerHeight / 2f),
                        Offset(center.x + markerWidth / 2f, center.y - markerHeight / 2f),
                        Offset(center.x + markerWidth / 2f, center.y + markerHeight / 2f),
                        Offset(center.x - markerWidth / 2f, center.y + markerHeight / 2f),
                    ).forEach { corner ->
                        drawCircle(Color.White, dotRadius, corner)
                        drawCircle(Color(0xFF111114), dotRadius * 0.45f, corner)
                    }
                }
            }
        }
        if (cutting) {
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.88f))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                Text(
                    stringResource(R.string.poster_cutting_out),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        if (lockPerson || lockCards) {
            // The locked side says so on the frame itself, so a drag that
            // passes through it never reads as the editor ignoring a finger.
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .clip(CircleShape)
                    .background(Color(0x8C111114))
                    .padding(7.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
    }
}

@Composable
private fun PhotoTab(
    hasPhoto: Boolean,
    hasVideo: Boolean,
    cutoutOn: Boolean,
    cutoutAvailable: Boolean,
    cutoutFailed: Boolean,
    cutting: Boolean,
    enhance: PosterEnhance,
    personSize: Float,
    personShift: Float,
    onChangePhoto: () -> Unit,
    onChooseVideo: () -> Unit,
    onRemoveMedia: () -> Unit,
    onCutoutChange: (Boolean) -> Unit,
    onRestoreBackground: () -> Unit,
    onEnhanceChange: (PosterEnhance) -> Unit,
    onPersonSizeChange: (Float) -> Unit,
    onPersonShiftChange: (Float) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            stringResource(
                if (hasVideo) R.string.poster_video_note else R.string.poster_photo_note,
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionChip(
                icon = Icons.Rounded.PhotoLibrary,
                label = stringResource(
                    if (hasPhoto) R.string.poster_change_photo else R.string.poster_add_photo,
                ),
                modifier = Modifier.weight(1f),
                onClick = onChangePhoto,
            )
            ActionChip(
                icon = Icons.Rounded.VideoLibrary,
                label = stringResource(R.string.poster_choose_video),
                modifier = Modifier.weight(1f),
                onClick = onChooseVideo,
            )
        }
        if (hasPhoto || hasVideo) {
            ActionChip(
                icon = Icons.Rounded.Delete,
                label = stringResource(
                    if (hasVideo) R.string.poster_remove_video else R.string.poster_remove_photo,
                ),
                modifier = Modifier.fillMaxWidth(),
                onClick = onRemoveMedia,
            )
        }
        if (hasPhoto) {
            SwitchRow(
                label = stringResource(R.string.poster_cutout),
                checked = cutoutOn,
                enabled = cutoutAvailable && !cutting,
                onCheckedChange = onCutoutChange,
            )
            if (cutoutFailed) {
                Text(
                    stringResource(R.string.poster_cutout_failed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (cutoutAvailable && !cutoutOn) {
                ActionChip(
                    icon = Icons.Rounded.RestartAlt,
                    label = stringResource(R.string.poster_cutout),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onCutoutChange(true) },
                )
            }
            if (cutoutAvailable && cutoutOn) {
                ActionChip(
                    icon = Icons.Rounded.Image,
                    label = stringResource(R.string.poster_restore_background),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onRestoreBackground,
                )
            }
        }
        if (hasPhoto || hasVideo) {
            SectionLabel(stringResource(R.string.poster_enhance))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceChip(
                    label = stringResource(R.string.poster_enhance_off),
                    selected = enhance == PosterEnhance.OFF,
                    modifier = Modifier.weight(1f),
                ) { onEnhanceChange(PosterEnhance.OFF) }
                ChoiceChip(
                    label = stringResource(R.string.poster_enhance_sharp),
                    selected = enhance == PosterEnhance.SHARP,
                    modifier = Modifier.weight(1f),
                ) { onEnhanceChange(PosterEnhance.SHARP) }
                ChoiceChip(
                    label = stringResource(R.string.poster_enhance_hd),
                    selected = enhance == PosterEnhance.HD,
                    modifier = Modifier.weight(1f),
                ) { onEnhanceChange(PosterEnhance.HD) }
            }
        }
        if (hasPhoto) {
            SliderRow(
                label = stringResource(R.string.poster_size),
                value = personSize,
                valueRange = 0.6f..1.4f,
                neutralValue = 1f,
                onValueChange = onPersonSizeChange,
            )
            SliderRow(
                label = stringResource(R.string.poster_shift),
                value = personShift,
                valueRange = -0.3f..0.3f,
                onValueChange = onPersonShiftChange,
            )
        }
    }
}

/**
 * Background presets plus the user's own: a colour or gradient of their
 * choosing, a photograph picked for the background alone (never the main
 * photo, so the person is not drawn twice), and blur and brightness over
 * whichever background is showing.
 */
@Composable
private fun BackgroundTab(
    design: PosterDesign,
    hasBackgroundPhoto: Boolean,
    onDesignChange: (PosterDesign) -> Unit,
    onPickBackgroundPhoto: () -> Unit,
    onRemoveBackgroundPhoto: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ChoicePopupRow(
            title = stringResource(R.string.poster_tab_background),
            options = listOf(
                PosterBackground.GRADIENT to R.string.poster_bg_gradient,
                PosterBackground.MESH to R.string.poster_bg_mesh,
                PosterBackground.BLURRED_ARTWORK to R.string.poster_bg_blur,
                PosterBackground.AURORA to R.string.poster_bg_aurora,
                PosterBackground.SUNSET to R.string.poster_bg_sunset,
                PosterBackground.NOIR to R.string.poster_bg_noir,
                PosterBackground.DARK to R.string.poster_bg_dark,
                PosterBackground.LIGHT to R.string.poster_bg_light,
                PosterBackground.PHOTO to R.string.poster_bg_photo,
                PosterBackground.CUSTOM to R.string.poster_bg_custom,
            ),
            selected = design.background,
        ) { picked ->
            onDesignChange(design.copy(background = picked))
            if (picked == PosterBackground.PHOTO && !hasBackgroundPhoto) {
                onPickBackgroundPhoto()
            }
        }
        if (design.background == PosterBackground.CUSTOM) {
            SectionLabel(stringResource(R.string.poster_bg_color))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                POSTER_CUSTOM_COLORS.forEach { colour ->
                    val isSelected = design.customColor == colour
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(Color(colour))
                            .border(
                                width = if (isSelected) 3.dp else 1.dp,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                },
                                shape = CircleShape,
                            )
                            .clickable { onDesignChange(design.copy(customColor = colour)) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isSelected) {
                            Icon(
                                Icons.Rounded.Check,
                                contentDescription = stringResource(R.string.poster_bg_color),
                                tint = Color.White,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
            SwitchRow(
                label = stringResource(R.string.poster_bg_custom_gradient),
                checked = design.customGradient,
            ) { onDesignChange(design.copy(customGradient = it)) }
            if (design.customGradient) {
                SliderRow(
                    label = stringResource(R.string.poster_bg_gradient_angle),
                    value = design.customGradientAngle,
                    valueRange = 0f..360f,
                    neutralValue = 0f,
                ) { onDesignChange(design.copy(customGradientAngle = it)) }
            }
        }
        ActionChip(
            icon = Icons.Rounded.Wallpaper,
            label = stringResource(
                if (hasBackgroundPhoto) {
                    R.string.poster_bg_change_photo
                } else {
                    R.string.poster_bg_pick_photo
                },
            ),
            modifier = Modifier.fillMaxWidth(),
            onClick = onPickBackgroundPhoto,
        )
        if (hasBackgroundPhoto) {
            ActionChip(
                icon = Icons.Rounded.Delete,
                label = stringResource(R.string.poster_bg_remove_photo),
                modifier = Modifier.fillMaxWidth(),
                onClick = onRemoveBackgroundPhoto,
            )
        }
        SliderRow(
            label = stringResource(R.string.poster_bg_blur_amount),
            value = design.backgroundBlur,
            valueRange = 0f..1f,
            neutralValue = 0f,
        ) { onDesignChange(design.copy(backgroundBlur = it)) }
        SliderRow(
            label = stringResource(R.string.poster_bg_brightness),
            value = design.backgroundBrightness,
            valueRange = -1f..1f,
        ) { onDesignChange(design.copy(backgroundBrightness = it)) }
    }
}

/** Elegant deep colours for a custom background; white type reads on all. */
private val POSTER_CUSTOM_COLORS = listOf(
    0xFF123B3C.toInt(),
    0xFF1B2A4A.toInt(),
    0xFF3A1C4E.toInt(),
    0xFF4E1F2E.toInt(),
    0xFF5C3317.toInt(),
    0xFF1E3A24.toInt(),
    0xFF101014.toInt(),
    0xFF6E2434.toInt(),
    0xFF274156.toInt(),
    0xFF4A3B12.toInt(),
    0xFF2E1A47.toInt(),
    0xFF0F2E3D.toInt(),
    0xFF3D2C1E.toInt(),
    0xFF40222E.toInt(),
    0xFF17352B.toInt(),
    0xFF232946.toInt(),
)

/**
 * The card style tab edits one song card at a time. The card at the top
 * names the song being edited; tapping it opens the picker, and every
 * control below then belongs to that card alone.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CardStyleTab(
    songs: List<Song>,
    editingCardId: String?,
    cardStyle: PosterCardStyle,
    cardTransforms: Map<String, PosterCardTransform>,
    onEditingCardChange: (String) -> Unit,
    onCardTransform: (String, PosterCardTransform) -> Unit,
    onResetAllCards: () -> Unit,
) {
    var pickerOpen by remember { mutableStateOf(false) }
    val editing = songs.firstOrNull { it.videoId == editingCardId } ?: songs.firstOrNull()
    if (editing == null) {
        Text(
            stringResource(R.string.poster_need_song),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    val transform = cardTransforms[editing.videoId] ?: PosterCardTransform()
    fun update(next: PosterCardTransform) = onCardTransform(editing.videoId, next)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant,
                    shape = RoundedCornerShape(16.dp),
                )
                .clickable { pickerOpen = true }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AsyncImage(
                model = editing.thumbnailUrl.artworkAt(ROW_ART_PX),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
            Column(Modifier.weight(1f)) {
                Text(
                    editing.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    editing.artist,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                Icons.Rounded.KeyboardArrowDown,
                contentDescription = stringResource(R.string.poster_select_song_card),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        }
        ChoicePopupRow(
            title = stringResource(R.string.poster_tab_card_style),
            options = listOf(
                PosterCardStyle.PLAYER to R.string.poster_card_style_player,
                PosterCardStyle.GLASS to R.string.poster_card_style_glass,
                PosterCardStyle.SOLID to R.string.poster_card_style_solid,
                PosterCardStyle.OUTLINE to R.string.poster_card_style_outline,
                PosterCardStyle.MINIMAL to R.string.poster_card_style_minimal,
            ),
            selected = transform.style ?: cardStyle,
        ) { update(transform.copy(style = it)) }
        SliderRow(
            label = stringResource(R.string.poster_card_offset_x),
            value = transform.offsetX,
            valueRange = -0.65f..0.65f,
        ) { update(transform.copy(offsetX = it)) }
        SliderRow(
            label = stringResource(R.string.poster_card_offset_y),
            value = transform.offsetY,
            valueRange = -0.65f..0.65f,
        ) { update(transform.copy(offsetY = it)) }
        SliderRow(
            label = stringResource(R.string.poster_size),
            value = transform.scale,
            valueRange = 0.45f..2.2f,
            neutralValue = 1f,
        ) { update(transform.copy(scale = it)) }
        SliderRow(
            label = stringResource(R.string.poster_card_angle),
            value = transform.rotation,
            valueRange = -60f..60f,
        ) { update(transform.copy(rotation = it)) }
        SliderRow(
            label = stringResource(R.string.poster_card_angle_3d),
            value = transform.tilt3d,
            valueRange = -45f..45f,
        ) { update(transform.copy(tilt3d = it)) }
        SectionLabel(stringResource(R.string.poster_card_layer))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceChip(
                label = stringResource(R.string.poster_card_behind_photo),
                selected = !transform.frontOfPhoto,
                modifier = Modifier.weight(1f),
            ) { update(transform.copy(frontOfPhoto = false)) }
            ChoiceChip(
                label = stringResource(R.string.poster_card_front_photo),
                selected = transform.frontOfPhoto,
                modifier = Modifier.weight(1f),
            ) { update(transform.copy(frontOfPhoto = true)) }
        }
        ActionChip(
            icon = Icons.Rounded.RestartAlt,
            label = stringResource(R.string.poster_card_reset),
            modifier = Modifier.fillMaxWidth(),
        ) {
            // This card alone, back to its own default preset whole:
            // position, size, both angles, layer and style. Every other
            // card keeps the preset saved under its own song id.
            update(PosterCardTransform())
        }
        ActionChip(
            icon = Icons.Rounded.RestartAlt,
            label = stringResource(R.string.poster_reset_cards),
            modifier = Modifier.fillMaxWidth(),
            onClick = onResetAllCards,
        )
    }

    if (pickerOpen) {
        // The popup rule: the updater alert's card, wide enough for a
        // full title and artist, never a stock dialog.
        IosAlertPopup(onDismiss = { pickerOpen = false }, widthFraction = 0.86f) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    stringResource(R.string.poster_select_song_card),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                )
                songs.forEach { song ->
                    val isEditing = song.videoId == editing.videoId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (isEditing) {
                                    PosterSelectedBackground
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                },
                            )
                            .clickable {
                                onEditingCardChange(song.videoId)
                                pickerOpen = false
                            }
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        AsyncImage(
                            model = song.artworkAt(ROW_ART_PX),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(52.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                song.title,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Bold,
                                color = if (isEditing) {
                                    PosterSelectedForeground
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1,
                                modifier = Modifier.basicMarquee(),
                            )
                            Text(
                                song.artist,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (isEditing) {
                                    PosterSelectedForeground.copy(alpha = 0.62f)
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                modifier = Modifier.basicMarquee(),
                            )
                        }
                        if (isEditing) {
                            Icon(
                                Icons.Rounded.Check,
                                contentDescription = null,
                                tint = PosterSelectedForeground,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CardsTab(
    seed: Song?,
    recent: List<Song>,
    library: List<Song>,
    selected: List<Song>,
    onToggle: (Song) -> Unit,
) {
    var source by remember { mutableStateOf(if (seed != null) SongSource.CURRENT else SongSource.RECENT) }
    var query by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<Song>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }

    LaunchedEffect(query, source) {
        if (source != SongSource.SEARCH || query.isBlank()) {
            searchResults = emptyList()
            searching = false
            return@LaunchedEffect
        }
        searching = true
        delay(400)
        val results = runCatching {
            YtMusicRepository.search(query.trim(), SearchFilter.SONGS).getOrNull()
        }.getOrNull().orEmpty()
        searchResults = results.mapNotNull { result ->
            when (result) {
                is SearchResult.Track -> result.song
                is SearchResult.TopTrack -> result.song
                is SearchResult.Browse -> null
            }
        }
        searching = false
    }

    val songs = when (source) {
        SongSource.CURRENT -> listOfNotNull(seed)
        SongSource.RECENT -> recent
        SongSource.LIBRARY -> library
        SongSource.SEARCH -> searchResults
    }.distinctBy { it.videoId }.take(40)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.poster_choose_songs),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                stringResource(R.string.poster_songs_selected, selected.size, POSTER_MAX_SONGS),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ChoiceChip(stringResource(R.string.poster_current), source == SongSource.CURRENT) {
                source = SongSource.CURRENT
            }
            ChoiceChip(stringResource(R.string.poster_recent), source == SongSource.RECENT) {
                source = SongSource.RECENT
            }
            ChoiceChip(stringResource(R.string.library), source == SongSource.LIBRARY) {
                source = SongSource.LIBRARY
            }
            ChoiceChip(stringResource(R.string.poster_search_songs), source == SongSource.SEARCH) {
                source = SongSource.SEARCH
            }
        }
        if (source == SongSource.SEARCH) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.poster_search_hint)) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (searching) {
            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
        } else if (songs.isEmpty()) {
            Text(
                stringResource(R.string.poster_no_songs),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        songs.forEach { song ->
            val isSelected = selected.any { it.videoId == song.videoId }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (isSelected) {
                            PosterSelectedBackground
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                        },
                    )
                    .clickable { onToggle(song) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AsyncImage(
                    model = song.artworkAt(ROW_ART_PX),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        song.title,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isSelected) {
                            PosterSelectedForeground
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        song.artist,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isSelected) {
                            PosterSelectedForeground.copy(alpha = 0.62f)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (isSelected) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(PosterSelectedForeground),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.Check,
                            contentDescription = null,
                            tint = PosterSelectedBackground,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun ExportSection(
    kind: PosterExportKind,
    onKindChange: (PosterExportKind) -> Unit,
    durationSeconds: Int,
    onDurationChange: (Int) -> Unit,
    silent: Boolean,
    onSilentChange: (Boolean) -> Unit,
    audioSong: Song?,
    onAudioSongChange: (Song) -> Unit,
    selectedSongs: List<Song>,
    recent: List<Song>,
    library: List<Song>,
    previewingAudio: Boolean,
    onToggleAudioPreview: () -> Unit,
    audioStartSeconds: Float,
    onAudioStartChange: (Float) -> Unit,
    previewPositionSeconds: Float,
    onAudioSeek: (Float) -> Unit,
    shortSide: Int,
    onShortSideChange: (Int) -> Unit,
    frameRate: Int,
    onFrameRateChange: (Int) -> Unit,
    exporting: Boolean,
    exportProgress: Int,
    onExport: (ExportAction) -> Unit,
) {
    val context = LocalContext.current
    var customDurationOpen by remember { mutableStateOf(false) }
    var customDurationText by remember(durationSeconds) {
        mutableStateOf(durationSeconds.toString())
    }
    var audioPickerOpen by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionLabel(stringResource(R.string.poster_export))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceChip(
                label = stringResource(R.string.poster_export_image),
                selected = kind == PosterExportKind.IMAGE,
                modifier = Modifier.weight(1f),
            ) { onKindChange(PosterExportKind.IMAGE) }
            ChoiceChip(
                label = stringResource(R.string.poster_export_moving),
                selected = kind == PosterExportKind.MOVING,
                modifier = Modifier.weight(1f),
            ) { onKindChange(PosterExportKind.MOVING) }
            ChoiceChip(
                label = stringResource(R.string.poster_export_video),
                selected = kind == PosterExportKind.VIDEO,
                modifier = Modifier.weight(1f),
            ) { onKindChange(PosterExportKind.VIDEO) }
        }
        if (kind != PosterExportKind.IMAGE) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionLabel(stringResource(R.string.poster_duration))
                Text(
                    formatClock(durationSeconds.toFloat()),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                POSTER_DURATIONS.forEach { seconds ->
                    ChoiceChip(
                        label = stringResource(R.string.poster_seconds, seconds),
                        selected = durationSeconds == seconds && !customDurationOpen,
                        modifier = Modifier.weight(1f),
                    ) {
                        customDurationOpen = false
                        onDurationChange(seconds)
                    }
                }
                ChoiceChip(
                    label = stringResource(R.string.poster_duration_custom),
                    selected = customDurationOpen || durationSeconds !in POSTER_DURATIONS,
                    modifier = Modifier.weight(1f),
                ) { customDurationOpen = true }
            }
            if (customDurationOpen) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = customDurationText,
                        onValueChange = { input ->
                            customDurationText = input.filter { it.isDigit() }.take(9)
                        },
                        placeholder = {
                            Text(stringResource(R.string.poster_duration_custom_hint))
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    ChoiceChip(
                        label = stringResource(R.string.done),
                        selected = true,
                        modifier = Modifier.weight(0.45f),
                    ) {
                        // Any positive length stands; the only check is that
                        // it is a real number of seconds above zero.
                        val seconds = customDurationText.toIntOrNull()
                        if (seconds == null || seconds <= 0) {
                            Toast.makeText(
                                context,
                                R.string.poster_duration_invalid,
                                Toast.LENGTH_SHORT,
                            ).show()
                        } else {
                            onDurationChange(seconds)
                        }
                    }
                }
            }
        }
        if (kind == PosterExportKind.VIDEO) {
            SectionLabel(stringResource(R.string.poster_sound))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceChip(
                    label = stringResource(R.string.poster_sound_song),
                    selected = !silent,
                    modifier = Modifier.weight(1f),
                ) { onSilentChange(false) }
                ChoiceChip(
                    label = stringResource(R.string.poster_sound_silent),
                    selected = silent,
                    modifier = Modifier.weight(1f),
                ) { onSilentChange(true) }
            }
            if (!silent) {
                val song = audioSong ?: selectedSongs.firstOrNull()
                if (song != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                            .border(
                                width = 1.dp,
                                color = MaterialTheme.colorScheme.outlineVariant,
                                shape = RoundedCornerShape(16.dp),
                            )
                            .clickable { audioPickerOpen = true }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        AsyncImage(
                            model = song.artworkAt(ROW_ART_PX),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                song.title,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                modifier = Modifier.basicMarquee(),
                            )
                            Text(
                                song.artist,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                modifier = Modifier.basicMarquee(),
                            )
                        }
                        Icon(
                            Icons.Rounded.KeyboardArrowDown,
                            contentDescription = stringResource(
                                R.string.poster_sound_choose_song,
                            ),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                val songDurationSeconds = parseDurationSeconds(song?.durationText)
                val songSeconds = (songDurationSeconds ?: 240).toFloat()
                val maxStart = (songSeconds - durationSeconds).coerceAtLeast(0f)
                // Best Part: the same start the player and the year story
                // use, from YouTube's most-replayed curve and the first
                // chorus in the synced lyrics, set straight onto the
                // slider. While a preview is running it jumps there and
                // plays on, so the chorus is heard, not just pointed at.
                var findingBestPart by remember { mutableStateOf(false) }
                val exportScope = rememberCoroutineScope()
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionChip(
                        icon = if (previewingAudio) {
                            Icons.Rounded.Stop
                        } else {
                            Icons.Rounded.PlayArrow
                        },
                        label = stringResource(
                            if (previewingAudio) {
                                R.string.poster_sound_stop_preview
                            } else {
                                R.string.poster_sound_preview
                            },
                        ),
                        modifier = Modifier.weight(1f),
                    ) { onToggleAudioPreview() }
                    ActionChip(
                        icon = Icons.Rounded.Star,
                        // Needs poster_best_part in strings; held as a
                        // literal here so this lane touches no strings file.
                        label = if (findingBestPart) stringResource(R.string.poster_best_part) + "…" else stringResource(R.string.poster_best_part),
                        modifier = Modifier.weight(1f),
                        enabled = !findingBestPart && song != null,
                    ) {
                        val target = song ?: return@ActionChip
                        findingBestPart = true
                        exportScope.launch {
                            val best = runCatching {
                                BestParts.startFor(context, target)
                            }.getOrNull()
                            findingBestPart = false
                            if (best != null) {
                                val start = (best.startMs / 1000f)
                                    .roundToInt()
                                    .toFloat()
                                    .coerceIn(0f, maxStart)
                                if (previewingAudio) {
                                    onAudioSeek(start)
                                } else {
                                    onAudioStartChange(start)
                                }
                            }
                        }
                    }
                }
                // The slider is the song's own clock, on one fixed scale
                // the whole song long whether the preview is running or
                // not, so the thumb never rescales under the finger: at
                // rest it stands on the start point, while the preview
                // plays it runs with the music and the timer counts with
                // it. Dragging or tapping lands on a new start point a
                // whole second at a time, across seconds or minutes as
                // far as the finger travels, and a running preview jumps
                // there on release. A bare track and a round thumb: no
                // step ticks and no end-stop dot along it.
                var dragSeconds by remember { mutableStateOf<Float?>(null) }
                LaunchedEffect(previewingAudio) { dragSeconds = null }
                val shownStart = dragSeconds ?: audioStartSeconds
                val currentSeconds = dragSeconds
                    ?: if (previewingAudio) {
                        previewPositionSeconds.coerceIn(
                            audioStartSeconds,
                            audioStartSeconds + durationSeconds,
                        )
                    } else {
                        audioStartSeconds
                    }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.poster_start_point),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        stringResource(
                            R.string.poster_sound_range,
                            formatClock(shownStart),
                            formatClock(shownStart + durationSeconds),
                        ),
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontFeatureSettings = "tnum",
                        ),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                val sliderColors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.onSurface,
                    activeTrackColor = MaterialTheme.colorScheme.onSurface,
                    inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
                Slider(
                    value = currentSeconds.coerceIn(0f, songSeconds.coerceAtLeast(1f)),
                    onValueChange = { raw ->
                        val target = raw.roundToInt().toFloat()
                            .coerceIn(0f, maxStart)
                        dragSeconds = target
                        if (!previewingAudio) onAudioStartChange(target)
                    },
                    onValueChangeFinished = {
                        val target = dragSeconds
                        dragSeconds = null
                        if (previewingAudio && target != null) onAudioSeek(target)
                    },
                    valueRange = 0f..songSeconds.coerceAtLeast(1f),
                    colors = sliderColors,
                    thumb = {
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.onSurface)
                                .border(
                                    width = 2.dp,
                                    color = MaterialTheme.colorScheme.surface,
                                    shape = CircleShape,
                                ),
                        )
                    },
                    track = { state ->
                        SliderDefaults.Track(
                            sliderState = state,
                            colors = sliderColors,
                            drawStopIndicator = null,
                            drawTick = { _, _ -> },
                        )
                    },
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        formatClock(currentSeconds),
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontFeatureSettings = "tnum",
                        ),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        formatClock(shownStart + durationSeconds),
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontFeatureSettings = "tnum",
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            SectionLabel(stringResource(R.string.poster_fps))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                POSTER_FRAME_RATES.forEach { fps ->
                    ChoiceChip(
                        label = "$fps",
                        selected = frameRate == fps,
                        modifier = Modifier.weight(1f),
                    ) { onFrameRateChange(fps) }
                }
            }
        }
        if (kind != PosterExportKind.MOVING) {
            SectionLabel(stringResource(R.string.poster_quality))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceChip(
                    label = "720p",
                    selected = shortSide == 720,
                    modifier = Modifier.weight(1f),
                ) { onShortSideChange(720) }
                ChoiceChip(
                    label = "1080p",
                    selected = shortSide == 1080,
                    modifier = Modifier.weight(1f),
                ) { onShortSideChange(1080) }
            }
        }
        if (exporting) {
            LinearProgressIndicator(
                progress = { exportProgress / 100f },
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                stringResource(R.string.poster_exporting, exportProgress),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        ActionChip(
            icon = Icons.Rounded.Download,
            label = stringResource(R.string.poster_save_gallery),
            modifier = Modifier.fillMaxWidth(),
            enabled = !exporting,
            primary = true,
        ) { onExport(ExportAction.SAVE) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionChip(
                icon = ImageVector.vectorResource(R.drawable.ic_instagram),
                label = stringResource(R.string.poster_share_instagram),
                modifier = Modifier.weight(1f),
                enabled = !exporting,
            ) { onExport(ExportAction.INSTAGRAM) }
            ActionChip(
                icon = Icons.Rounded.IosShare,
                label = stringResource(R.string.poster_share_other),
                modifier = Modifier.weight(1f),
                enabled = !exporting,
            ) { onExport(ExportAction.SHARE) }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                when (kind) {
                    PosterExportKind.IMAGE -> Icons.Rounded.Image
                    PosterExportKind.MOVING -> Icons.Rounded.Animation
                    PosterExportKind.VIDEO -> Icons.Rounded.Movie
                },
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Icon(
                Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Text(
                "LilyBloom Music",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (audioPickerOpen) {
        AudioSongPickerDialog(
            selectedSongs = selectedSongs,
            recent = recent,
            library = library,
            current = audioSong ?: selectedSongs.firstOrNull(),
            onPick = { song ->
                onAudioSongChange(song)
                audioPickerOpen = false
            },
            onDismiss = { audioPickerOpen = false },
        )
    }
}

/**
 * The song for the exported video, from the cards on the poster, recent
 * plays, the library, or search. The same wide, centred popup shape as the
 * card picker, with the chosen song checked at the right.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AudioSongPickerDialog(
    selectedSongs: List<Song>,
    recent: List<Song>,
    library: List<Song>,
    current: Song?,
    onPick: (Song) -> Unit,
    onDismiss: () -> Unit,
) {
    var source by remember { mutableStateOf(SongSource.CURRENT) }
    var query by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<Song>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    LaunchedEffect(query, source) {
        if (source != SongSource.SEARCH || query.isBlank()) {
            searchResults = emptyList()
            searching = false
            return@LaunchedEffect
        }
        searching = true
        delay(400)
        val results = runCatching {
            YtMusicRepository.search(query.trim(), SearchFilter.SONGS).getOrNull()
        }.getOrNull().orEmpty()
        searchResults = results.mapNotNull { result ->
            when (result) {
                is SearchResult.Track -> result.song
                is SearchResult.TopTrack -> result.song
                is SearchResult.Browse -> null
            }
        }
        searching = false
    }
    val songs = when (source) {
        SongSource.CURRENT -> selectedSongs
        SongSource.RECENT -> recent
        SongSource.LIBRARY -> library
        SongSource.SEARCH -> searchResults
    }.distinctBy { it.videoId }.take(40)
    IosAlertPopup(onDismiss = onDismiss, widthFraction = 0.86f) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                stringResource(R.string.poster_sound_choose_song),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ChoiceChip(stringResource(R.string.poster_tab_cards), source == SongSource.CURRENT) {
                    source = SongSource.CURRENT
                }
                ChoiceChip(stringResource(R.string.poster_recent), source == SongSource.RECENT) {
                    source = SongSource.RECENT
                }
                ChoiceChip(stringResource(R.string.library), source == SongSource.LIBRARY) {
                    source = SongSource.LIBRARY
                }
                ChoiceChip(stringResource(R.string.poster_search_songs), source == SongSource.SEARCH) {
                    source = SongSource.SEARCH
                }
            }
            if (source == SongSource.SEARCH) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.poster_search_hint)) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (searching) {
                CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
            } else if (songs.isEmpty()) {
                Text(
                    stringResource(R.string.poster_no_songs),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(
                modifier = Modifier
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                songs.forEach { song ->
                    val isCurrent = song.videoId == current?.videoId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (isCurrent) {
                                    PosterSelectedBackground
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                },
                            )
                            .clickable { onPick(song) }
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        AsyncImage(
                            model = song.artworkAt(ROW_ART_PX),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(52.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                song.title,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Bold,
                                color = if (isCurrent) {
                                    PosterSelectedForeground
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1,
                                modifier = Modifier.basicMarquee(),
                            )
                            Text(
                                song.artist,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (isCurrent) {
                                    PosterSelectedForeground.copy(alpha = 0.62f)
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                modifier = Modifier.basicMarquee(),
                            )
                        }
                        if (isCurrent) {
                            Icon(
                                Icons.Rounded.Check,
                                contentDescription = null,
                                tint = PosterSelectedForeground,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun ChoiceChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(
                if (selected) {
                    PosterSelectedBackground
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                },
            )
            .border(
                width = 1.dp,
                color = if (selected) {
                    MaterialTheme.colorScheme.outlineVariant
                } else {
                    Color.Transparent
                },
                shape = RoundedCornerShape(50),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) {
                PosterSelectedForeground
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
        )
    }
}

@Composable
private fun ActionChip(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(
                when {
                    primary -> PosterSelectedBackground
                    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                },
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (primary) {
                PosterSelectedForeground
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.size(19.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            label,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (primary) {
                PosterSelectedForeground
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SwitchRow(
    label: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        IosSwitch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

/**
 * One non-time slider with its signed percent beside the label. The
 * neutral value stands at the middle of the track and reads 0%: left of
 * it reads minus, right of it plus, down to -100% and up to +100% at the
 * ends, whatever the underlying range is. A one-way slider passes its
 * start as the neutral value and simply reads 0% to 100%. Time sliders
 * keep their mm:ss timer instead.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SliderRow(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    neutralValue: Float = (valueRange.start + valueRange.endInclusive) / 2f,
    onValueChange: (Float) -> Unit,
) {
    val start = valueRange.start
    val end = valueRange.endInclusive
    val neutral = neutralValue.coerceIn(start, end)
    // The thumb travels a normalised track, -1 at the start, 0 at the
    // neutral value, +1 at the end, mapped piecewise onto the real range
    // so the middle of the track is always the neutral value itself.
    fun toNormalised(raw: Float): Float = when {
        raw < neutral && neutral > start -> (raw - neutral) / (neutral - start)
        raw > neutral && end > neutral -> (raw - neutral) / (end - neutral)
        else -> 0f
    }
    fun fromNormalised(normalised: Float): Float = when {
        normalised < 0f -> neutral + normalised * (neutral - start)
        normalised > 0f -> neutral + normalised * (end - neutral)
        else -> neutral
    }
    val normalised = toNormalised(value.coerceIn(start, end))
    val percent = (normalised * 100f).roundToInt().coerceIn(-100, 100)
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                if (percent > 0) "+$percent%" else "$percent%",
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontFeatureSettings = "tnum",
                ),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val sliderColors = SliderDefaults.colors(
            thumbColor = MaterialTheme.colorScheme.onSurface,
            activeTrackColor = MaterialTheme.colorScheme.onSurface,
            inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant,
        )
        Slider(
            value = normalised,
            onValueChange = { onValueChange(fromNormalised(it)) },
            valueRange = if (neutral <= start) 0f..1f else -1f..1f,
            colors = sliderColors,
            thumb = {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurface)
                        .border(
                            width = 2.dp,
                            color = MaterialTheme.colorScheme.surface,
                            shape = CircleShape,
                        ),
                )
            },
            track = { state ->
                SliderDefaults.Track(
                    sliderState = state,
                    colors = sliderColors,
                    drawStopIndicator = null,
                    drawTick = { _, _ -> },
                )
            },
        )
    }
}

/**
 * One choice among a few, picked from the app's own elegant popup, the
 * same shape as the song card picker, instead of a list running down the
 * tab. The row in the tab names the current choice; tapping it opens the
 * popup, and the chosen row there carries the white selected surface and
 * its check.
 */
@Composable
private fun <T> ChoicePopupRow(
    title: String,
    options: List<Pair<T, Int>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val selectedLabel = options.firstOrNull { it.first == selected }?.second
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(16.dp),
            )
            .clickable { open = true }
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            if (selectedLabel != null) {
                Text(
                    stringResource(selectedLabel),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Icon(
            Icons.Rounded.KeyboardArrowDown,
            contentDescription = title,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
    }
    if (open) {
        IosAlertPopup(onDismiss = { open = false }, widthFraction = 0.86f) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                )
                Column(
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    options.forEach { (option, label) ->
                        val isSelected = option == selected
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (isSelected) {
                                        PosterSelectedBackground
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                            .copy(alpha = 0.55f)
                                    },
                                )
                                .clickable {
                                    onSelect(option)
                                    open = false
                                }
                                .padding(horizontal = 14.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                stringResource(label),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (isSelected) {
                                    FontWeight.SemiBold
                                } else {
                                    FontWeight.Normal
                                },
                                color = if (isSelected) {
                                    PosterSelectedForeground
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.weight(1f),
                            )
                            if (isSelected) {
                                Icon(
                                    Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = PosterSelectedForeground,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Hears the exported video's song before exporting: the chosen stretch,
 * from the start point for the chosen length, on a player of its own so the
 * preview leaves no trace in the queue, the history or the notification.
 * Audio focus is not requested, matching the year story's clips; the main
 * player is the user's to pause.
 */
@androidx.annotation.OptIn(UnstableApi::class)
private class PosterAudioPreview(private val context: android.content.Context) {
    var onEnded: (() -> Unit)? = null

    /** Where the current clip starts in the song, in milliseconds. */
    private var clipStartMs = 0L

    private val playerDelegate = lazy {
        ExoPlayer.Builder(context.applicationContext).build().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                false,
            )
            repeatMode = Player.REPEAT_MODE_OFF
            addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_ENDED) onEnded?.invoke()
                }
            })
        }
    }
    private val player: ExoPlayer by playerDelegate

    /** True when [song]'s audio could be opened and the preview started. */
    fun play(song: Song, startMs: Long, durationMs: Long): Boolean {
        val source = posterAudioFor(song) ?: return false
        val item = MediaItem.Builder()
            .setUri(source.uri)
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(startMs.coerceAtLeast(0L))
                    .setEndPositionMs(startMs.coerceAtLeast(0L) + durationMs.coerceAtLeast(1L))
                    .build(),
            )
            .build()
        val mediaSource = if (source.factory != null) {
            DefaultMediaSourceFactory(source.factory).createMediaSource(item)
        } else {
            DefaultMediaSourceFactory(context).createMediaSource(item)
        }
        clipStartMs = startMs.coerceAtLeast(0L)
        player.setMediaSource(mediaSource)
        player.prepare()
        player.play()
        return true
    }

    /**
     * Where the preview has reached in the song, in milliseconds. The
     * player's own position counts from the clip's start, so the clip's
     * offset in the song is added back for the timer and the thumb.
     */
    fun positionMs(): Long {
        if (!playerDelegate.isInitialized()) return clipStartMs
        return clipStartMs + player.currentPosition.coerceAtLeast(0L)
    }

    fun stop() {
        if (!playerDelegate.isInitialized()) return
        runCatching {
            player.pause()
            player.stop()
        }
    }

    fun release() {
        if (playerDelegate.isInitialized()) {
            runCatching { player.release() }
        }
    }
}
