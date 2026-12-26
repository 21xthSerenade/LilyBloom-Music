package com.lilybloom.music.ui.poster

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.ui.components.TopBarContentHeight
import com.lilybloom.music.ui.watermark.WatermarkPreference
import com.lilybloom.music.data.model.POSTER_ART_PX
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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

    val selectedState = remember(seed?.videoId, seeds.map { it.videoId }) {
        mutableStateOf(seeds.distinctBy { it.videoId }.take(5).ifEmpty { listOfNotNull(seed) })
    }
    var selected by selectedState
    val importedFontPathState = remember {
        mutableStateOf(
            selectedImportedFont(context)
                ?.takeIf { importedTypeface(it) != null }
                ?.absolutePath,
        )
    }
    var importedFontPath by importedFontPathState
    val designState = remember {
        mutableStateOf(
            PosterDesign(
                font = if (importedFontPath != null) PosterFont.IMPORTED else PosterFont.APP,
            ),
        )
    }
    var design by designState
    val ratioState = remember { mutableStateOf(PosterRatio.STORY) }
    var ratio by ratioState
    val tabState = remember { mutableStateOf(PosterTab.PHOTO) }
    var tab by tabState
    // The export choices live behind the check at the top right, in a
    // bottom sheet, so the setup below the preview is only editing.
    val exportSheetOpenState = remember { mutableStateOf(false) }
    var exportSheetOpen by exportSheetOpenState
    val arrangementState = remember { mutableStateOf<PosterArrangement?>(null) }
    var arrangement by arrangementState
    val transformAnimJobState = remember { mutableStateOf<Job?>(null) }
    var transformAnimJob by transformAnimJobState

    val photoUriState = remember { mutableStateOf<Uri?>(null) }
    var photoUri by photoUriState
    val photoState = remember { mutableStateOf<Bitmap?>(null) }
    var photo by photoState
    val personState = remember { mutableStateOf<Bitmap?>(null) }
    var person by personState
    val cutoutOnState = remember { mutableStateOf(false) }
    var cutoutOn by cutoutOnState
    val splitLayersState = remember { mutableStateOf(false) }
    var splitLayers by splitLayersState
    val subjectBoundsState = remember { mutableStateOf<PosterSubjectBounds?>(null) }
    var subjectBounds by subjectBoundsState
    val cuttingState = remember { mutableStateOf(false) }
    var cutting by cuttingState
    val cutoutFailedState = remember { mutableStateOf(false) }
    var cutoutFailed by cutoutFailedState
    val enhanceState = remember { mutableStateOf(PosterEnhance.OFF) }
    var enhance by enhanceState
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
    val splitTransformSeededState = remember { mutableStateOf(false) }
    var splitTransformSeeded by splitTransformSeededState
    fun resetSplitPhotoTransform() {
        splitPhotoScale = 1f
        splitPhotoOffsetX = 0f
        splitPhotoOffsetY = 0f
        splitTransformSeeded = false
    }
    val watermarkPositionState = remember {
        mutableStateOf(WatermarkPreference.read(context))
    }
    var watermarkPosition by watermarkPositionState
    val backgroundPhotoState = remember { mutableStateOf<Bitmap?>(null) }
    var backgroundPhoto by backgroundPhotoState
    val cardTransformsState = remember {
        mutableStateOf<Map<String, PosterCardTransform>>(emptyMap())
    }
    var cardTransforms by cardTransformsState
    fun animateCardTransforms(target: Map<String, PosterCardTransform>) {
        animatePosterCardTransforms(scope, transformAnimJobState, cardTransformsState, target)
    }

    val editingCardIdState = remember { mutableStateOf<String?>(null) }
    var editingCardId by editingCardIdState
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

    val videoUriState = remember { mutableStateOf<Uri?>(null) }
    var videoUri by videoUriState
    val videoInfoState = remember { mutableStateOf<PosterVideoInfo?>(null) }
    var videoInfo by videoInfoState

    val artworkState = remember { mutableStateOf<Map<String, Bitmap>>(emptyMap()) }
    var artwork by artworkState
    val artworkCache = remember {
        LinkedHashMap<String, Pair<Int, Bitmap>>(16, 0.75f, true)
    }
    val artworkInFlight = remember { mutableSetOf<String>() }
    val currentSelected by rememberUpdatedState(selected)
    fun publishArtwork() =
        publishPosterArtwork(artworkState, artworkCache) { currentSelected }
    fun trimArtworkCache() =
        trimPosterArtworkCache(artworkCache) { currentSelected }
    fun prefetchArtwork(songs: List<Song>): List<Job> = prefetchPosterArtwork(
        context, scope, artworkState, artworkCache, artworkInFlight, { currentSelected }, songs,
    )
    fun neighbourSongs(): List<Song> =
        posterNeighbourSongs(currentSelected, recent, library)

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

    val mediaTokenState = remember { mutableIntStateOf(0) }
    var mediaToken by mediaTokenState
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

    fun buildScene(): PosterScene = buildPosterScene(
        photo = photo, videoInfo = videoInfo, enhance = enhance,
        enhancedPhoto = enhancedPhoto, person = person, enhancedPerson = enhancedPerson,
        selected = selected, ratio = ratio, design = design, videoUri = videoUri,
        cutoutOn = cutoutOn, splitLayers = splitLayers, subjectBounds = subjectBounds,
        splitPhotoScale = splitPhotoScale, splitPhotoOffsetX = splitPhotoOffsetX,
        splitPhotoOffsetY = splitPhotoOffsetY, personSize = personSize,
        personShift = personShift, backgroundPhoto = backgroundPhoto,
        cardTransforms = cardTransforms, watermarkPosition = watermarkPosition,
        importedFontPath = importedFontPath,
    )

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
    val exportKindState = remember { mutableStateOf(PosterExportKind.VIDEO) }
    var exportKind by exportKindState
    val durationSecondsState = remember { mutableIntStateOf(10) }
    var durationSeconds by durationSecondsState
    val silentState = remember { mutableStateOf(false) }
    var silent by silentState
    val audioStartSecondsState = remember { mutableFloatStateOf(0f) }
    var audioStartSeconds by audioStartSecondsState
    val shortSideState = remember { mutableIntStateOf(1080) }
    var shortSide by shortSideState
    val frameRateState = remember { mutableIntStateOf(30) }
    var frameRate by frameRateState
    val exportingState = remember { mutableStateOf(false) }
    var exporting by exportingState
    // The honest note when this device's encoder could not use the
    // chosen settings and the export stepped down; shown in the
    // app's own elegant popup, never a stock dialog.
    val exportFallbackNoteState = remember { mutableStateOf<String?>(null) }
    var exportFallbackNote by exportFallbackNoteState
    val exportProgressState = remember { mutableIntStateOf(0) }
    var exportProgress by exportProgressState
    val audioSongState = remember(seed?.videoId) { mutableStateOf(seed) }
    var audioSong by audioSongState
    LaunchedEffect(selectedIds) {
        if (audioSong == null) audioSong = selected.firstOrNull()
    }
    val audioPreview = remember { PosterAudioPreview(context) }
    val previewingAudioState = remember { mutableStateOf(false) }
    var previewingAudio by previewingAudioState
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
        runPosterExport(
            action = action, context = context, scope = scope,
            selectedState = selectedState, exportingState = exportingState,
            exportProgressState = exportProgressState, artworkCache = artworkCache,
            artworkState = artworkState, renderer = renderer,
            buildScene = ::buildScene, trimArtworkCache = ::trimArtworkCache,
            publishArtwork = ::publishArtwork, exportKindState = exportKindState,
            ratioState = ratioState, shortSideState = shortSideState,
            durationSecondsState = durationSecondsState, frameRateState = frameRateState,
            videoUriState = videoUriState, videoInfoState = videoInfoState,
            audioSongState = audioSongState, silentState = silentState,
            audioStartSecondsState = audioStartSecondsState,
            exportFallbackNoteState = exportFallbackNoteState,
        )
    }

    exportFallbackNote?.let { note ->
        PosterExportFallbackPopup(note) { exportFallbackNote = null }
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
        PosterControlsContent(
            context = context,
            seed = seed,
            recent = recent,
            library = library,
            tab = tab,
            selectedIds = selectedIds,
            shrinkReserveDp = shrinkReserveDp,
            ratioState = ratioState,
            designState = designState,
            cardTransformsState = cardTransformsState,
            personSizeState = personSizeState,
            personShiftState = personShiftState,
            splitPhotoScaleState = splitPhotoScaleState,
            splitPhotoOffsetXState = splitPhotoOffsetXState,
            splitPhotoOffsetYState = splitPhotoOffsetYState,
            activeCardIdState = activeCardIdState,
            selectedState = selectedState,
            importedFontPathState = importedFontPathState,
            arrangementState = arrangementState,
            photoUriState = photoUriState,
            photoState = photoState,
            personState = personState,
            cutoutOnState = cutoutOnState,
            splitLayersState = splitLayersState,
            subjectBoundsState = subjectBoundsState,
            cuttingState = cuttingState,
            cutoutFailedState = cutoutFailedState,
            enhanceState = enhanceState,
            splitTransformSeededState = splitTransformSeededState,
            watermarkPositionState = watermarkPositionState,
            backgroundPhotoState = backgroundPhotoState,
            editingCardIdState = editingCardIdState,
            videoUriState = videoUriState,
            videoInfoState = videoInfoState,
            mediaTokenState = mediaTokenState,
            photoPicker = photoPicker,
            videoPicker = videoPicker,
            backgroundPhotoPicker = backgroundPhotoPicker,
            resetSplitPhotoTransform = resetSplitPhotoTransform,
            animateCardTransforms = animateCardTransforms,
        )
        }
    }
        PosterScreenChrome(
            contentPadding = contentPadding,
            tabState = tabState,
            exportSheetOpenState = exportSheetOpenState,
        )
    }
    PosterExportSheet(
        context = context,
        ratio = ratio,
        recent = recent,
        library = library,
        selected = selected,
        audioPreview = audioPreview,
        previewPositionState = previewPositionState,
        exportProgressState = exportProgressState,
        runExportAction = ::runExport,
        exportSheetOpenState = exportSheetOpenState,
        exportKindState = exportKindState,
        durationSecondsState = durationSecondsState,
        silentState = silentState,
        audioSongState = audioSongState,
        previewingAudioState = previewingAudioState,
        audioStartSecondsState = audioStartSecondsState,
        shortSideState = shortSideState,
        frameRateState = frameRateState,
        exportingState = exportingState,
    )
    }
}
