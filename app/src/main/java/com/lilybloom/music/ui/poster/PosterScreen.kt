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

@OptIn(ExperimentalMaterial3Api::class)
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
    // The imported font selection is shared app-wide: a font selected in
    // another studio is this poster's imported choice, and picking one
    // here writes the same selection back. A selected file that is gone
    // or unreadable falls back to the app face, never to a broken state.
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
    // The arrangement preset last applied, for its tile's selected state.
    var arrangement by remember { mutableStateOf<PosterArrangement?>(null) }
    // A preset (or the shuffle) lands as a morph, not a snap: the cards
    // travel from where they stand to the preset's slots on one eased
    // run, each keeping its own style and layer. A finger on a card, or
    // another preset, cancels the run where it stands.
    var transformAnimJob by remember { mutableStateOf<Job?>(null) }

    var photoUri by remember { mutableStateOf<Uri?>(null) }
    var photo by remember { mutableStateOf<Bitmap?>(null) }
    var person by remember { mutableStateOf<Bitmap?>(null) }
    // The photo state machine rests in exactly two states: original
    // (cut-out off, the picked photo whole) and cut-out (person in
    // front). It starts original and only a successful cut moves it.
    var cutoutOn by remember { mutableStateOf(false) }
    // Split layers stand as the third resting state beside original
    // and cut-out, never on top of either: switching it on puts the
    // cut-out choice away, and switching it off, or asking for the
    // cut-out again, returns to the subject standing in front. The
    // bounds are where the subject stands in the photo, held from the
    // separation so the subject layer can lock back into the photo.
    var splitLayers by remember { mutableStateOf(false) }
    var subjectBounds by remember { mutableStateOf<PosterSubjectBounds?>(null) }
    var cutting by remember { mutableStateOf(false) }
    var cutoutFailed by remember { mutableStateOf(false) }
    var enhance by remember { mutableStateOf(PosterEnhance.OFF) }
    val personSizeState = remember { mutableFloatStateOf(1f) }
    var personSize by personSizeState
    val personShiftState = remember { mutableFloatStateOf(0f) }
    var personShift by personShiftState
    // The split photo's own free transform, apart from the person's
    // size and shift above: shrinking or carrying the split photo
    // never resizes the standing cut-out, switching the split off
    // returns to that cut-out exactly as it was left, and switching
    // it back on finds the photo where it was carried to. The first
    // split of a photo seeds it from the framing the photo already
    // stands in, so enabling the split never jumps the picture.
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
    // The watermark is part of the poster, not an option: there is no
    // switch for it anywhere in the studio, and the scene always carries
    // it. Only its template position can move, from the one preference
    // the lyric video studio shares, bottom centre until picked otherwise.
    var watermarkPosition by remember {
        mutableStateOf(WatermarkPreference.read(context))
    }
    // A picture for the background alone, kept apart from the main photo so
    // the person is never drawn twice.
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
    // The one song card the card style tab is editing, by video id.
    var editingCardId by remember { mutableStateOf<String?>(null) }
    // The card carrying the selection marker in the preview. Only this card
    // is active there; tapping it again puts the marker away.
    val activeCardIdState = remember { mutableStateOf<String?>(null) }
    var activeCardId by activeCardIdState
    // One stable id list per selection, so effects keyed on it do not
    // restart on every recomposition a slider drag causes.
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
    // Sleeves held for the session, by song id with the rung they were
    // loaded at, least recently used first. Re-picking a song the user
    // just removed is instant, and the cap keeps a long picking session
    // from holding every sleeve it ever touched at poster size.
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
    // One song's sleeve in two stages, the way the player and island
    // fetch: the small copy the rows already cached goes up first as a
    // blurred placeholder, so the card shows the song's own colours at
    // once even on weak wifi, then the poster rung replaces it sharp.
    // Both stages go through the shared image cache, disk and memory,
    // so a sleeve any surface has seen is never fetched twice. Loads
    // run in the screen's scope rather than the selection effect, so
    // adding a song never cancels the sleeves still on their way.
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
    // The songs beside the picked ones in recent and the library: the
    // queue neighbours a user reaches for next. Their sleeves are
    // warmed through the shared cache after the picked songs land, at
    // lower priority and without holding the bitmaps here, so picking
    // one shows its sleeve with the song instead of after it.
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
                // Neighbours in pairs, so warming them never competes
                // with the picked sleeves for a weak connection.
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

    // Enhancement is applied to copies, so turning it off restores the
    // original photo object exactly as picked. The enhanced copies are
    // held against the very bitmaps they were made from: while a new
    // photo is being enhanced the raw original shows, never the previous
    // photo's enhanced copy left standing in its place.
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

    // One token per media pick: a slow decode or cut-out from a pick the
    // user has already replaced can never land over the newer photo.
    var mediaToken by remember { mutableIntStateOf(0) }
    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val token = ++mediaToken
        videoUri = null
        videoInfo = null
        photoUri = uri
        // Rest in the original state from the first frame: the picked
        // photo whole, until a cut-out actually exists to stand in front.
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
            // A background photo fills the exported frame, so it is held
            // near its original resolution, at full colour depth; the
            // same bitmap backs preview and export.
            val loaded = loadPosterPhoto(context, uri, MAX_BACKGROUND_PHOTO_SIDE)
            if (token != backgroundToken) return@launch
            if (loaded != null) {
                backgroundPhoto = loaded
                design = design.copy(background = PosterBackground.PHOTO)
            }
        }
    }

    // The scene is built outside composition and pushed into the
    // renderer by snapshotFlow: reading every editing value here to
    // build it subscribed the whole studio to each one, so a card
    // drag, a person drag or any slider tick recomposed every tab,
    // chip and export row around the preview. Now only the control
    // being touched and the preview canvas move.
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
    // One renderer for the whole editing session, updated in place. Building
    // a new one per recomposition reran palette extraction on every drag
    // frame and slider move, which was the editor's main stall.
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
    // Bumped on every scene change so the preview redraws the moment
    // an edit lands, while its idle animation clock runs at thirty
    // frames a second below. Without this the two were one clock at
    // full refresh rate, and the software renderer repainted the
    // whole poster on the main thread sixty or more times a second
    // whether anything had changed or not.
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
    // The song on the exported video, chosen apart from the cards: it starts
    // as the first card and can be any song the picker offers.
    var audioSong by remember(seed?.videoId) { mutableStateOf(seed) }
    LaunchedEffect(selectedIds) {
        if (audioSong == null) audioSong = selected.firstOrNull()
    }
    val audioPreview = remember { PosterAudioPreview(context) }
    var previewingAudio by remember { mutableStateOf(false) }
    // Where the running preview has reached in the song, in seconds. The
    // start slider's thumb and timer follow it while the preview plays.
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
            // The file gets the sharp sleeve even when the preview is
            // still showing the blurred placeholder on a slow
            // connection: any picked sleeve below poster rung is
            // finished first, through the same cache the prefetch
            // warmed, and the renderer is handed the result outright
            // rather than waiting for the next recomposition.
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
                        // The still keeps the whole scene, the user's
                        // video frame as its backdrop included; the
                        // moving half is the video export's own overlay
                        // scene, wrapped behind that still as a JPEG.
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
                        // Over the user's video only the cards move; the
                        // person is in the video itself.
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
    // The preview's travel, known here so the controls can reserve the
    // same distance at their foot: as the frame shrinks the controls'
    // viewport grows by exactly that much, and without the reserve the
    // scroll range would shrink under the finger and clamp the frame
    // back tall near the end — the preview reading as stuck.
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
                // The preview's top edge stands level with the back
                // button: the shell reserves the whole top bar above the
                // studio, and the button itself sits centred in that bar,
                // half its own height below the bar's top. Lifting the
                // studio by the bar's content height puts the frame's
                // top on the button's top, the floating chrome over it.
                top = (contentPadding.calculateTopPadding() - TopBarContentHeight)
                    .coerceAtLeast(0.dp),
                bottom = contentPadding.calculateBottomPadding(),
            ),
    ) {
    Column(Modifier.fillMaxSize()) {
        // The preview takes its moving values as state and its
        // callbacks remembered once: a card drag, a person drag or a
        // slider tick then redraws the preview's canvas without
        // recomposing the whole studio around it.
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
                    // Straight into the scroll, in the gesture's own
                    // frame: queuing a coroutine per move let the
                    // controls trail the finger and fight each other
                    // for the scroll lock.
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
                        // The shuffle re-rolls the design and the deck's
                        // places; a layer the user chose is theirs and
                        // survives it, unchosen stays unchosen.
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
                // Removing the background is only ever offered from a
                // cut-out that exists; restoring always returns to the
                // original photo object, untouched. Asking for the
                // cut-out while the layers are split leaves the split
                // behind, and splitting puts the cut-out away: the
                // three states are one choice, never stacked.
                onCutoutChange = { wanted ->
                    if (wanted) splitLayers = false
                    cutoutOn = wanted && person != null
                },
                onSplitLayersChange = { wanted ->
                    splitLayers = wanted && person != null && subjectBounds != null
                    cutoutOn = !splitLayers && person != null
                    // The first split of this photo stands where the
                    // photo already stands: the cover framing the size
                    // and shift gave it, with the size held at the
                    // cover fit it was drawn at and the shift held to
                    // the overflow it could actually travel, so
                    // enabling the split never jumps the picture.
                    // After that the split photo keeps its own place
                    // across every toggle, and the person's size and
                    // shift are never written here.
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
                    // A preset lands exactly on its slots only with the
                    // rolled deck settled: scatter to zero takes the
                    // jitter and tilt out from under the offsets.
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

        // Air under the last row, plus the preview's shrink travel
        // reserved whole (see above) and room for the floating pill:
        // the last rows can always be scrolled clear of both, and the
        // scroll clamps exactly at its end with the frame still shrunk.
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
        // The tabs as a floating pill at the foot, in the Home pill's
        // shape: Foto, Lagu, Kartu, Latar, Efek. The shell already pads
        // this studio's foot by the navigation inset, so the pill's own
        // 10dp is its lift above the gesture bar — except with the
        // gesture hint switched off, when that inset is zero and the
        // pill would drop to the screen's very edge. Top the lift up to
        // the floating bars' floor in that case alone, matching the
        // lyric video studio; with the hint, or three-button
        // navigation, showing, nothing changes.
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
            // Liquid Glass thins the sheet to a translucent tint over its
            // scrim; the controls inside carry the rim. Off, the plain
            // surface it always was.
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
                exportProgress = exportProgressState,
                onExport = ::runExport,
            )
            }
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
 * The frame's two heights at [ratio]: large at the top of the scroll,
 * mini once the controls have moved. The mini height is the lyric video
 * studio's preview height, so both studios settle to the same frame;
 * the large height uses the room the top-aligned frame gains. A wide
 * ratio is already mini at full width and does not travel.
 */
private fun posterPreviewHeights(
    configuration: android.content.res.Configuration,
    ratio: PosterRatio,
): Pair<Float, Float> {
    val screenHeight = configuration.screenHeightDp.toFloat()
    val availableWidth = (configuration.screenWidthDp - 36).coerceAtLeast(1).toFloat()
    val heightByWidth = availableWidth * ratio.heightRatio / ratio.widthRatio
    val expanded = minOf(screenHeight * 0.58f, heightByWidth)
    val collapsed = minOf(screenHeight * 0.30f, heightByWidth, expanded)
    return expanded to collapsed
}

/**
 * The preview pinned over the controls, the lyric video studio's shape
 * with the travel the poster needs: it stands large at the top, its top
 * edge level with the back button, and scrolling the setup below shrinks
 * it one-to-one to the mini preview stuck at the top, setup roomy under
 * it; scrolling back to the top grows it again. The size is set outright
 * rather than left to aspect-ratio constraints, which could hold the
 * frame at its tall size while the controls scrolled under it.
 */
@Composable
private fun StickyPosterPreview(
    tab: PosterTab,
    controlsScroll: ScrollState,
    renderer: PosterRenderer,
    sceneVersion: State<Int>,
    ratio: PosterRatio,
    videoUri: Uri?,
    cutting: Boolean,
    cardTransforms: State<Map<String, PosterCardTransform>>,
    onCardTransform: (String, PosterCardTransform) -> Unit,
    personShift: State<Float>,
    personSize: State<Float>,
    onPersonChange: (Float, Float) -> Unit,
    splitPhotoScale: State<Float>,
    splitPhotoOffsetX: State<Float>,
    splitPhotoOffsetY: State<Float>,
    onSplitPhotoChange: (Float, Float, Float) -> Unit,
    activeCardId: State<String?>,
    onActiveCardChange: (String?) -> Unit,
    onPreviewScroll: (Float) -> Unit,
) {
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val (expandedHeight, collapsedHeight) = posterPreviewHeights(configuration, ratio)
    val shrinkDistanceDp = (expandedHeight - collapsedHeight).coerceAtLeast(0f)
    // Derived from the scroll in half dp steps, so this wrapper alone
    // recomposes as the controls move, at most once per step the eye
    // can see, and the frame still follows the finger with no
    // animation trailing behind it.
    val shrinkDistancePx = with(density) { shrinkDistanceDp.dp.toPx() }
    val previewHeight by remember(expandedHeight, collapsedHeight, shrinkDistancePx) {
        derivedStateOf {
            val fraction = if (shrinkDistancePx > 0f) {
                (controlsScroll.value / shrinkDistancePx).coerceIn(0f, 1f)
            } else {
                0f
            }
            val height = expandedHeight - shrinkDistanceDp * fraction
            (height * 2f).roundToInt() / 2f
        }
    }
    val previewWidth = previewHeight * ratio.widthRatio / ratio.heightRatio
    // The preview bitmap's short side at the size the expanded frame is
    // actually shown, capped where it always was: a low density phone
    // no longer renders pixels its screen cannot show, and the bitmap
    // never resizes mid-scroll, which would thrash the background
    // cache under the finger.
    val expandedWidth = expandedHeight * ratio.widthRatio / ratio.heightRatio
    val bitmapShortSidePx = remember(expandedWidth, expandedHeight, density.density) {
        (minOf(expandedWidth, expandedHeight) * density.density)
            .roundToInt().coerceIn(360, 720)
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        PosterPreview(
            renderer = renderer,
            sceneVersion = sceneVersion,
            ratio = ratio,
            videoUri = videoUri,
            cutting = cutting,
            cardTransforms = cardTransforms,
            onCardTransform = onCardTransform,
            personShift = personShift,
            personSize = personSize,
            onPersonChange = onPersonChange,
            splitPhotoScale = splitPhotoScale,
            splitPhotoOffsetX = splitPhotoOffsetX,
            splitPhotoOffsetY = splitPhotoOffsetY,
            onSplitPhotoChange = onSplitPhotoChange,
            activeCardId = activeCardId,
            onActiveCardChange = onActiveCardChange,
            previewWidthDp = previewWidth,
            previewHeightDp = previewHeight,
            bitmapShortSidePx = bitmapShortSidePx,
            // Strict tab locking, one thing editable at a time: the
            // photo only on the photo tab, the cards only on the card
            // style tab, and on every other tab — cards, background,
            // effects — both are locked in the preview and a finger
            // there scrolls the setup instead of moving the poster.
            lockPerson = tab != PosterTab.PHOTO,
            lockCards = tab != PosterTab.CARD_STYLE,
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
    sceneVersion: State<Int>,
    ratio: PosterRatio,
    videoUri: Uri?,
    cutting: Boolean,
    cardTransforms: State<Map<String, PosterCardTransform>>,
    onCardTransform: (String, PosterCardTransform) -> Unit,
    personShift: State<Float>,
    personSize: State<Float>,
    onPersonChange: (Float, Float) -> Unit,
    splitPhotoScale: State<Float>,
    splitPhotoOffsetX: State<Float>,
    splitPhotoOffsetY: State<Float>,
    onSplitPhotoChange: (Float, Float, Float) -> Unit,
    activeCardId: State<String?>,
    onActiveCardChange: (String?) -> Unit,
    previewWidthDp: Float,
    previewHeightDp: Float,
    bitmapShortSidePx: Int,
    lockPerson: Boolean,
    lockCards: Boolean,
    onPreviewScroll: (Float) -> Unit,
) {
    // The preview renders on a background thread into a triple buffer
    // and publishes finished frames; the canvas below only blits the
    // newest one. Rendering the whole poster in software inside the
    // draw phase put every frame on the main thread, where scroll,
    // sliders and touches queued behind it: that was the studio's lag,
    // however well the layers were cached. The clock is unchanged:
    // thirty frames a second idle, the same bob, sway and effects at
    // the same speed, and an edit wakes the loop at once instead of
    // waiting for the next tick, so a drag still answers in the frame
    // it lands. Edits that land mid-frame conflate to the newest
    // scene, never a queue of stale ones. Three buffers mean the
    // published frame is never the one being drawn into, nor the one
    // drawn into next, so the canvas can never read a half frame.
    val (previewW, previewH) = ratio.size(bitmapShortSidePx)
    val previewFrameState = remember {
        mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null)
    }
    val previewStartNanos = remember { System.nanoTime() }
    val currentVideoUri by rememberUpdatedState(videoUri)
    LaunchedEffect(renderer, previewW, previewH) {
        withContext(Dispatchers.Default) {
            val buffers = List(3) {
                Bitmap.createBitmap(previewW, previewH, Bitmap.Config.ARGB_8888)
            }
            val images = buffers.map { it.asImageBitmap() }
            var nextBuffer = 0
            var nextFrameAt = System.nanoTime()
            while (isActive) {
                val version = sceneVersion.value
                val mode = if (currentVideoUri != null) {
                    PosterRenderer.Mode.OVERLAY
                } else {
                    PosterRenderer.Mode.FULL
                }
                val buffer = buffers[nextBuffer]
                val image = images[nextBuffer]
                nextBuffer = (nextBuffer + 1) % buffers.size
                renderer.renderInto(
                    buffer,
                    (System.nanoTime() - previewStartNanos) / 1_000_000_000f,
                    mode,
                )
                if (!isActive) break
                previewFrameState.value = image
                nextFrameAt = maxOf(
                    nextFrameAt + 33_333_333L,
                    System.nanoTime(),
                )
                val waitMs = ((nextFrameAt - System.nanoTime()) / 1_000_000L)
                    .coerceIn(1L, 34L)
                // Sleep until the next tick, or wake the moment an
                // edit bumps the scene version, whichever comes first.
                withTimeoutOrNull(waitMs) {
                    snapshotFlow { sceneVersion.value }.first { it != version }
                }
            }
        }
    }
    // The gesture reads the latest values straight from state without
    // restarting mid-drag, and without subscribing this composition to
    // values that change on every drag frame.
    val currentRenderer by rememberUpdatedState(renderer)
    val currentOnCardTransform by rememberUpdatedState(onCardTransform)
    val currentOnPersonChange by rememberUpdatedState(onPersonChange)
    val currentOnSplitPhotoChange by rememberUpdatedState(onSplitPhotoChange)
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
                    // Read once, with the hit frames below: while the
                    // layers are split the photo rectangle is the drag
                    // target and the gesture writes the split photo's
                    // own transform, never the person's.
                    val splitActive = currentRenderer.scene.splitActive
                    val transformsNow = cardTransforms.value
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
                    val wasActive = hitCard != null && hitCard.videoId == activeCardId.value
                    if (hitCard != null && !wasActive) {
                        currentOnActiveCardChange(hitCard.videoId)
                    }
                    // Only the already active card moves. Touching another
                    // card selects it first; the next drag moves it, so a
                    // stray finger never shoves a card that was not chosen.
                    val cardLocked = hitCard != null && !wasActive
                    down.consume()
                    var transform = hitCard?.let {
                        cardTransforms.value[it.videoId] ?: PosterCardTransform()
                    } ?: PosterCardTransform()
                    var shift = personShift.value
                    var personScale = personSize.value
                    var splitOffsetX = splitPhotoOffsetX.value
                    var splitOffsetY = splitPhotoOffsetY.value
                    var splitScale = splitPhotoScale.value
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
                        } else if (splitActive) {
                            // The whole split photo, freely: carried in
                            // either direction over the chosen ground
                            // and pinched below its cover size as well
                            // as past it, subject locked inside it.
                            // The turn a card would take is not the
                            // photo's, exactly as the person's never was.
                            splitOffsetX = (splitOffsetX + moveX).coerceIn(
                                -SPLIT_PHOTO_MAX_OFFSET, SPLIT_PHOTO_MAX_OFFSET,
                            )
                            splitOffsetY = (splitOffsetY + moveY).coerceIn(
                                -SPLIT_PHOTO_MAX_OFFSET, SPLIT_PHOTO_MAX_OFFSET,
                            )
                            splitScale = (splitScale * zoom).coerceIn(
                                SPLIT_PHOTO_MIN_SCALE, SPLIT_PHOTO_MAX_SCALE,
                            )
                            currentOnSplitPhotoChange(
                                splitOffsetX, splitOffsetY, splitScale,
                            )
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
            // Read in the draw phase: a published frame invalidates
            // this canvas alone, never the studio around it. The
            // rendering itself already happened off the main thread.
            val frame = previewFrameState.value
            if (frame != null) drawImage(
                image = frame,
                dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                // Bilinear with mipmaps. Cubic filtering of the whole
                // frame on a weak GPU bought nothing a photographic
                // poster can show and cost a pass every frame.
                filterQuality = FilterQuality.Medium,
            )
            // The active card's marker, preview only: it never reaches an
            // export. A white outline with corner points, following the
            // card's tilt and its projected 3D width.
            val activeFrame = activeCardId.value?.let { id ->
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
        if (lockPerson && lockCards) {
            // With both sides locked the frame says so itself, so a drag
            // that scrolls the setup never reads as the editor ignoring
            // a finger. On the photo and card style tabs the one
            // editable side is the tab's own subject and needs no badge.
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
    splitLayers: Boolean,
    cutoutAvailable: Boolean,
    cutoutFailed: Boolean,
    cutting: Boolean,
    enhance: PosterEnhance,
    personSize: State<Float>,
    personShift: State<Float>,
    onChangePhoto: () -> Unit,
    onChooseVideo: () -> Unit,
    onRemoveMedia: () -> Unit,
    onCutoutChange: (Boolean) -> Unit,
    onSplitLayersChange: (Boolean) -> Unit,
    onRestoreBackground: () -> Unit,
    design: State<PosterDesign>,
    onDesignChange: (PosterDesign) -> Unit,
    onEnhanceChange: (PosterEnhance) -> Unit,
    onPersonSizeChange: (Float) -> Unit,
    onPersonShiftChange: (Float) -> Unit,
    splitPhotoScale: State<Float>,
    splitPhotoOffsetX: State<Float>,
    splitPhotoOffsetY: State<Float>,
    onSplitPhotoChange: (Float, Float, Float) -> Unit,
) {
    // Read inside the tab: the subject-blend slider then recomposes this
    // tab alone, never the studio around the preview.
    val designNow = design.value
    val subjectBlend = designNow.subjectBlend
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
            // The photo split into its background and subject layers,
            // cards between them, the picture itself left whole and
            // sharp over the background tab's ground, at whatever size
            // and place the drag, pinch and sliders below give it. The
            // same iOS switch row as the cut-out above it, glass and
            // all, and only ever offered once a subject exists to
            // separate. While it stands, the cut-out switch above
            // rests off and the blend below rests with it; asking for
            // either again leaves the split behind.
            SwitchRow(
                label = stringResource(R.string.poster_split_layers),
                checked = splitLayers,
                enabled = cutoutAvailable && !cutting,
                onCheckedChange = onSplitLayersChange,
            )
            if (splitLayers) {
                Text(
                    stringResource(R.string.poster_split_layers_note),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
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
            if (cutoutAvailable) {
                // Optional, off by default: feather the subject into
                // the background instead of the crisp cut. Remove and
                // restore background above keep working either way,
                // and so does any custom background behind them.
                SwitchRow(
                    label = stringResource(R.string.poster_subject_blend),
                    checked = subjectBlend,
                    enabled = cutoutOn && !cutting,
                    onCheckedChange = { onDesignChange(designNow.copy(subjectBlend = it)) },
                )
                if (subjectBlend && cutoutOn) {
                    SliderRow(
                        label = stringResource(R.string.poster_subject_blend_amount),
                        value = designNow.subjectBlendAmount,
                        valueRange = 0f..1f,
                        neutralValue = 0.6f,
                        onValueChange = {
                            onDesignChange(designNow.copy(subjectBlendAmount = it))
                        },
                    )
                }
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
        if (hasPhoto && splitLayers) {
            // The split photo's own size and place, the same transform
            // the preview drag and pinch write: below the cover size
            // the whole photo stands over the background tab's ground,
            // and it travels in either direction. The person's sliders
            // rest untouched underneath, for the moment the split is
            // switched off.
            SliderRow(
                label = stringResource(R.string.poster_size),
                value = splitPhotoScale.value,
                valueRange = SPLIT_PHOTO_MIN_SCALE..SPLIT_PHOTO_MAX_SCALE,
                neutralValue = 1f,
                onValueChange = {
                    onSplitPhotoChange(
                        splitPhotoOffsetX.value, splitPhotoOffsetY.value, it,
                    )
                },
            )
            SliderRow(
                label = stringResource(R.string.poster_card_offset_x),
                value = splitPhotoOffsetX.value,
                valueRange = -SPLIT_PHOTO_MAX_OFFSET..SPLIT_PHOTO_MAX_OFFSET,
                onValueChange = {
                    onSplitPhotoChange(it, splitPhotoOffsetY.value, splitPhotoScale.value)
                },
            )
            SliderRow(
                label = stringResource(R.string.poster_card_offset_y),
                value = splitPhotoOffsetY.value,
                valueRange = -SPLIT_PHOTO_MAX_OFFSET..SPLIT_PHOTO_MAX_OFFSET,
                onValueChange = {
                    onSplitPhotoChange(splitPhotoOffsetX.value, it, splitPhotoScale.value)
                },
            )
        } else if (hasPhoto) {
            SliderRow(
                label = stringResource(R.string.poster_size),
                value = personSize.value,
                valueRange = 0.6f..1.4f,
                neutralValue = 1f,
                onValueChange = onPersonSizeChange,
            )
            SliderRow(
                label = stringResource(R.string.poster_shift),
                value = personShift.value,
                valueRange = -0.3f..0.3f,
                onValueChange = onPersonShiftChange,
            )
        }
    }
}

/**
 * The finishing effect. Design arrives as state and is read here, so
 * the intensity slider recomposes this tab alone. The watermark is
 * mandatory and has no switch here or anywhere else; its template
 * position is the one watermark choice, shared with the lyric video
 * studio, and every option still draws the mark.
 */
@Composable
private fun EffectsTab(
    design: State<PosterDesign>,
    onDesignChange: (PosterDesign) -> Unit,
    watermarkPosition: WatermarkPosition,
    onWatermarkPositionChange: (WatermarkPosition) -> Unit,
) {
    val current = design.value
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ChoicePopupRow(
            title = stringResource(R.string.poster_tab_effects),
            options = remember {
                listOf(
                    PosterEffect.NONE to R.string.poster_effect_none,
                    PosterEffect.GRAIN to R.string.poster_effect_grain,
                    PosterEffect.VIGNETTE to R.string.poster_effect_vignette,
                    PosterEffect.GLOW to R.string.poster_effect_glow,
                    PosterEffect.SPARKLES to R.string.poster_effect_sparkles,
                    PosterEffect.SHIMMER to R.string.poster_effect_shimmer,
                    PosterEffect.BOKEH to R.string.poster_effect_bokeh,
                )
            },
            selected = current.effect,
        ) { onDesignChange(current.copy(effect = it)) }
        if (current.effect != PosterEffect.NONE) {
            SliderRow(
                label = stringResource(R.string.poster_effect_intensity),
                value = current.effectIntensity,
                valueRange = 0f..1f,
                // The settled default stands at the centre, 0%.
                neutralValue = 0.7f,
            ) { value -> onDesignChange(current.copy(effectIntensity = value)) }
        }
        ChoicePopupRow(
            title = stringResource(R.string.watermark_position),
            options = remember {
                WatermarkPosition.entries.map { it to it.labelRes }
            },
            selected = watermarkPosition,
        ) { onWatermarkPositionChange(it) }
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
    designState: State<PosterDesign>,
    hasBackgroundPhoto: Boolean,
    onDesignChange: (PosterDesign) -> Unit,
    onPickBackgroundPhoto: () -> Unit,
    onRemoveBackgroundPhoto: () -> Unit,
) {
    // Read inside the tab: a background slider then recomposes this
    // tab alone, not the preview wrapper or the export rows.
    val design = designState.value
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ChoicePopupRow(
            title = stringResource(R.string.poster_tab_background),
            options = remember {
                listOf(
                    PosterBackground.GRADIENT to R.string.poster_bg_gradient,
                    PosterBackground.MESH to R.string.poster_bg_mesh,
                    PosterBackground.BLURRED_ARTWORK to R.string.poster_bg_blur,
                    // The lyric video studio's own names for the same
                    // two grounds, reused so both studios call them
                    // the same thing in every language.
                    PosterBackground.SHARP_ARTWORK to
                        R.string.lyric_video_background_artwork_sharp,
                    PosterBackground.MONO_ARTWORK to
                        R.string.lyric_video_background_artwork_mono,
                    PosterBackground.AURORA to R.string.poster_bg_aurora,
                    PosterBackground.SUNSET to R.string.poster_bg_sunset,
                    PosterBackground.NOIR to R.string.poster_bg_noir,
                    PosterBackground.DARK to R.string.poster_bg_dark,
                    PosterBackground.LIGHT to R.string.poster_bg_light,
                    PosterBackground.PHOTO to R.string.poster_bg_photo,
                    PosterBackground.CUSTOM to R.string.poster_bg_custom,
                )
            },
            selected = design.background,
        ) { picked ->
            onDesignChange(design.copy(background = picked))
            if (picked == PosterBackground.PHOTO && !hasBackgroundPhoto) {
                onPickBackgroundPhoto()
            }
        }
        if (design.background == PosterBackground.CUSTOM) {
            SectionLabel(stringResource(R.string.poster_bg_color))
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(POSTER_CUSTOM_COLORS, key = { it }) { colour ->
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
    design: State<PosterDesign>,
    cardTransforms: State<Map<String, PosterCardTransform>>,
    importedFontPath: String?,
    onFontChange: (PosterFont, String?) -> Unit,
    onImportedFontDeleted: (String) -> Unit,
    onEditingCardChange: (String) -> Unit,
    onCardTransform: (String, PosterCardTransform) -> Unit,
    onDesignChange: (PosterDesign) -> Unit,
    onCardTransformsChange: (Map<String, PosterCardTransform>) -> Unit,
    onCardTransforms: (Map<String, PosterCardTransform>) -> Unit,
    arrangement: PosterArrangement?,
    onApplyArrangement: (PosterArrangement) -> Unit,
    onResetAllCards: () -> Unit,
) {
    var pickerOpen by remember { mutableStateOf(false) }
    // Stable tile clicks: an unstable lambda per tile recomposed every
    // tile's canvas on each slider tick in this tab.
    val currentOnApplyArrangement by rememberUpdatedState(onApplyArrangement)
    // Which bulk-apply button just landed, for its white check feedback:
    // it turns white with the check, holds a beat, then settles back dark.
    var bulkApplied by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(bulkApplied) {
        if (bulkApplied != null) {
            delay(1300L)
            bulkApplied = null
        }
    }
    var bulkScope by remember { mutableStateOf(PosterBulkScope.THIS_CARD) }
    var bulkSelectedIds by remember(songs.map { it.videoId }) {
        mutableStateOf<Set<String>>(emptySet())
    }
    // Read here, inside the tab, so a card slider recomposes this tab
    // alone rather than the studio around it.
    val designNow = design.value
    val cardStyle = designNow.cardStyle
    val font = designNow.font
    val transforms = cardTransforms.value
    val editing = songs.firstOrNull { it.videoId == editingCardId } ?: songs.firstOrNull()
    if (editing == null) {
        Text(
            stringResource(R.string.poster_need_song),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    val transform = transforms[editing.videoId] ?: PosterCardTransform()
    // The cards a change lands on, by scope. Each keeps its own transform
    // and only the changed field is written across, so a bulk size does
    // not flatten positions a preset or a drag gave each card.
    fun bulkTargets(): List<String> = when (bulkScope) {
        PosterBulkScope.THIS_CARD -> listOf(editing.videoId)
        PosterBulkScope.ALL_CARDS -> songs.map { it.videoId }
        PosterBulkScope.SELECTED_CARDS ->
            songs.map { it.videoId }.filter { it in bulkSelectedIds }
                .ifEmpty { listOf(editing.videoId) }
    }
    fun update(change: (PosterCardTransform) -> PosterCardTransform) {
        val targets = bulkTargets()
        if (targets.size == 1) {
            onCardTransform(
                targets.first(),
                change(transforms[targets.first()] ?: PosterCardTransform()),
            )
        } else {
            onCardTransforms(
                targets.associateWith { id ->
                    change(transforms[id] ?: PosterCardTransform())
                },
            )
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .lightweightLiquidGlass(
                    shape = RoundedCornerShape(16.dp),
                    fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    glassAlpha = 0.42f,
                )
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
        SectionLabel(stringResource(R.string.poster_arrangement))
        Text(
            stringResource(R.string.poster_arrangement_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(PosterArrangement.entries, key = { it.name }) { preset ->
                ArrangementTile(
                    preset = preset,
                    cardCount = songs.size,
                    selected = arrangement == preset,
                    onClick = remember(preset) {
                        { currentOnApplyArrangement(preset) }
                    },
                )
            }
        }
        SectionLabel(stringResource(R.string.poster_bulk_scope))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceChip(
                label = stringResource(R.string.poster_bulk_this),
                selected = bulkScope == PosterBulkScope.THIS_CARD,
                modifier = Modifier.weight(1f),
            ) { bulkScope = PosterBulkScope.THIS_CARD }
            ChoiceChip(
                label = stringResource(R.string.poster_bulk_all),
                selected = bulkScope == PosterBulkScope.ALL_CARDS,
                modifier = Modifier.weight(1f),
            ) { bulkScope = PosterBulkScope.ALL_CARDS }
            ChoiceChip(
                label = stringResource(R.string.poster_bulk_selected),
                selected = bulkScope == PosterBulkScope.SELECTED_CARDS,
                modifier = Modifier.weight(1f),
            ) {
                bulkScope = PosterBulkScope.SELECTED_CARDS
                if (bulkSelectedIds.isEmpty()) {
                    bulkSelectedIds = setOf(editing.videoId)
                }
            }
        }
        if (bulkScope == PosterBulkScope.SELECTED_CARDS) {
            Text(
                stringResource(R.string.poster_bulk_pick_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(songs, key = { it.videoId }) { song ->
                    val picked = song.videoId in bulkSelectedIds
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .border(
                                width = if (picked) 2.dp else 1.dp,
                                color = if (picked) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                },
                                shape = RoundedCornerShape(12.dp),
                            )
                            .clickable {
                                bulkSelectedIds = if (picked) {
                                    bulkSelectedIds - song.videoId
                                } else {
                                    bulkSelectedIds + song.videoId
                                }
                            },
                    ) {
                        AsyncImage(
                            model = song.artworkAt(ROW_ART_PX),
                            contentDescription = song.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                        )
                        if (picked) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(3.dp)
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(PosterSelectedBackground),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = PosterSelectedForeground,
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
        ChoicePopupRow(
            title = stringResource(R.string.poster_tab_card_style),
            options = remember { listOf(
                PosterCardStyle.PLAYER to R.string.poster_card_style_player,
                PosterCardStyle.GLASS to R.string.poster_card_style_glass,
                PosterCardStyle.SOLID to R.string.poster_card_style_solid,
                PosterCardStyle.OUTLINE to R.string.poster_card_style_outline,
                PosterCardStyle.MINIMAL to R.string.poster_card_style_minimal,
            ) },
            selected = transform.style ?: cardStyle,
        ) { update { t -> t.copy(style = it) } }
        val cardEffect = transform.resolvedEffect(designNow)
        val cardEffectIntensity = transform.resolvedEffectIntensity(designNow)
        val cardEffectSpeed = transform.resolvedEffectSpeed(designNow)
        ChoicePopupRow(
            title = stringResource(R.string.poster_card_effect),
            options = remember { listOf(
                PosterCardEffect.NONE to R.string.poster_effect_none,
                PosterCardEffect.GLASS_SHINE to R.string.poster_card_effect_glass_shine,
                PosterCardEffect.BUBBLES to R.string.poster_card_effect_bubbles,
                PosterCardEffect.HOLOGRAM to R.string.poster_card_effect_hologram,
                PosterCardEffect.RIM to R.string.poster_card_effect_rim,
                PosterCardEffect.MATTE to R.string.poster_card_effect_matte,
            ) },
            selected = cardEffect,
        ) { update { t -> t.copy(effect = it) } }
        if (cardEffect != PosterCardEffect.NONE) {
            SliderRow(
                label = stringResource(R.string.poster_effect_intensity),
                value = cardEffectIntensity,
                valueRange = 0f..1f,
                neutralValue = 0.7f,
            ) { update { t -> t.copy(effectIntensity = it) } }
            SliderRow(
                label = stringResource(R.string.poster_card_effect_speed),
                value = cardEffectSpeed,
                valueRange = 0f..2f,
                neutralValue = 1f,
            ) { update { t -> t.copy(effectSpeed = it) } }
        }
        PosterFontRow(
            font = font,
            importedFontPath = importedFontPath,
            sample = editing.title,
            onFontChange = onFontChange,
            onImportedFontDeleted = onImportedFontDeleted,
        )
        SliderRow(
            label = stringResource(R.string.poster_card_offset_x),
            value = transform.offsetX,
            valueRange = -0.65f..0.65f,
        ) { value -> update { it.copy(offsetX = value) } }
        SliderRow(
            label = stringResource(R.string.poster_card_offset_y),
            value = transform.offsetY,
            valueRange = -0.65f..0.65f,
        ) { value -> update { it.copy(offsetY = value) } }
        SliderRow(
            label = stringResource(R.string.poster_size),
            value = transform.scale,
            valueRange = 0.45f..2.2f,
            neutralValue = 1f,
        ) { value -> update { it.copy(scale = value) } }
        SliderRow(
            label = stringResource(R.string.poster_card_angle),
            value = transform.rotation,
            valueRange = -60f..60f,
        ) { value -> update { it.copy(rotation = value) } }
        SliderRow(
            label = stringResource(R.string.poster_card_angle_3d),
            value = transform.tilt3d,
            valueRange = -45f..45f,
        ) { value -> update { it.copy(tilt3d = value) } }
        SectionLabel(stringResource(R.string.poster_card_layer))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceChip(
                label = stringResource(R.string.poster_card_behind_photo),
                // Both layer buttons stand off until the user picks a
                // side: behind is selected only on an explicit false.
                selected = transform.frontOfPhoto == false,
                modifier = Modifier.weight(1f),
            ) { update { it.copy(frontOfPhoto = false) } }
            ChoiceChip(
                label = stringResource(R.string.poster_card_front_photo),
                selected = transform.frontOfPhoto == true,
                modifier = Modifier.weight(1f),
            ) { update { it.copy(frontOfPhoto = true) } }
        }
        // Bulk apply of this card's style and effect. To all cards it
        // becomes the shared look and a card with its own override
        // keeps that override; to the selected cards it lands as each
        // picked card's own override, placement and layer preserved.
        SectionLabel(stringResource(R.string.poster_bulk_apply))
        if (songs.size > 1) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(songs, key = { it.videoId }) { song ->
                    val picked = song.videoId in bulkSelectedIds
                    ChoiceChip(
                        label = song.title.take(18),
                        selected = picked,
                    ) {
                        bulkSelectedIds = if (picked) {
                            bulkSelectedIds - song.videoId
                        } else {
                            bulkSelectedIds + song.videoId
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionChip(
                icon = Icons.Rounded.Check,
                label = stringResource(R.string.poster_bulk_apply_all),
                modifier = Modifier.weight(1f),
                success = bulkApplied == "all",
            ) {
                bulkApplied = "all"
                onDesignChange(
                    applyCardLookToAll(
                        designNow,
                        transform.resolvedStyle(designNow),
                        cardEffect,
                        cardEffectIntensity,
                        cardEffectSpeed,
                    ),
                )
            }
            ActionChip(
                icon = Icons.Rounded.Check,
                label = stringResource(R.string.poster_bulk_apply_selected),
                modifier = Modifier.weight(1f),
                enabled = bulkSelectedIds.isNotEmpty(),
                success = bulkApplied == "selected",
            ) {
                bulkApplied = "selected"
                onCardTransformsChange(
                    applyCardLookToCards(
                        transforms,
                        bulkSelectedIds,
                        transform.resolvedStyle(designNow),
                        cardEffect,
                        cardEffectIntensity,
                        cardEffectSpeed,
                    ),
                )
            }
        }
        if (transform.style != null || transform.effect != null ||
            transform.effectIntensity != null || transform.effectSpeed != null
        ) {
            ActionChip(
                icon = Icons.Rounded.RestartAlt,
                label = stringResource(R.string.poster_card_follow_shared),
                modifier = Modifier.fillMaxWidth(),
            ) {
                onCardTransformsChange(
                    clearCardLookOverrides(transforms, listOf(editing.videoId)),
                )
            }
        }
        ActionChip(
            icon = Icons.Rounded.RestartAlt,
            label = stringResource(R.string.poster_card_reset),
            modifier = Modifier.fillMaxWidth(),
        ) {
            // The scoped cards, back to the default preset whole:
            // position, size, both angles, layer and style. Cards
            // outside the scope keep the preset under their own song id.
            update { PosterCardTransform() }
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
                            .liquidGlassRim(RoundedCornerShape(14.dp))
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

/** The name a preset tile carries. */
private fun arrangementLabelRes(preset: PosterArrangement): Int = when (preset) {
    PosterArrangement.GRID -> R.string.poster_arrange_grid
    PosterArrangement.SHELF -> R.string.poster_arrange_shelf
    PosterArrangement.TOWER -> R.string.poster_arrange_tower
    PosterArrangement.HERO -> R.string.poster_arrange_hero
    PosterArrangement.RING -> R.string.poster_arrange_ring
    PosterArrangement.CAROUSEL -> R.string.poster_arrange_carousel
    PosterArrangement.STACK -> R.string.poster_arrange_stack
    PosterArrangement.STAIRS -> R.string.poster_arrange_stairs
    PosterArrangement.DIAGONAL -> R.string.poster_arrange_diagonal
    PosterArrangement.FAN -> R.string.poster_arrange_fan
    PosterArrangement.VORTEX -> R.string.poster_arrange_vortex
    PosterArrangement.GALLERY -> R.string.poster_arrange_gallery
    PosterArrangement.POLAROID -> R.string.poster_arrange_polaroid
    PosterArrangement.MAGAZINE -> R.string.poster_arrange_magazine
    PosterArrangement.CONCERT -> R.string.poster_arrange_concert
    PosterArrangement.RANDOM -> R.string.poster_arrange_random
}

/**
 * One arrangement preset as a tile: a mini preview of where the current
 * cards would stand, drawn from the very slots applying it writes, over
 * its name. The chosen tile carries the white selected surface.
 */
@Composable
private fun ArrangementTile(
    preset: PosterArrangement,
    cardCount: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val cardColor by animateColorAsState(
        targetValue = if (selected) {
            PosterSelectedForeground
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(240),
        label = "arrangementCard",
    )
    val leadColor by animateColorAsState(
        targetValue = if (selected) {
            PosterSelectedForeground.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
        },
        animationSpec = tween(240),
        label = "arrangementLead",
    )
    val glassOn = posterGlassOn()
    val tileBackground by animateColorAsState(
        targetValue = if (selected) {
            PosterSelectedBackground
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (glassOn) 0.36f else 0.55f)
        },
        animationSpec = tween(240),
        label = "arrangementBackground",
    )
    val pop by animateFloatAsState(
        targetValue = if (selected) 1.05f else 1f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 420f),
        label = "arrangementPop",
    )
    // The mini deck's slots, held: recomputing them in the draw phase
    // re-rolled the preset geometry on every redraw of the tile.
    val places = remember(preset, cardCount) {
        preset.slots(cardCount.coerceAtLeast(1))
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(72.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .size(width = 72.dp, height = 96.dp)
                .graphicsLayer {
                    scaleX = pop
                    scaleY = pop
                }
                .clip(RoundedCornerShape(16.dp))
                .background(tileBackground)
                .border(
                    width = 1.dp,
                    color = if (selected) {
                        MaterialTheme.colorScheme.outlineVariant
                    } else {
                        Color.Transparent
                    },
                    shape = RoundedCornerShape(16.dp),
                )
                .liquidGlassRim(RoundedCornerShape(16.dp))
                .clickable(onClick = onClick),
        ) {
            Canvas(Modifier.fillMaxSize()) {
                // Back of the deck first, lead card foremost, as rendered.
                for (index in places.indices.reversed()) {
                    val place = places[index]
                    val cardW = place.widthShare * size.width * 0.92f
                    val cardH = cardW * 1.42f * 0.72f
                    val center = Offset(
                        place.centerX * size.width,
                        place.centerY * size.height,
                    )
                    rotate(place.rotation, center) {
                        drawRoundRect(
                            color = if (index == 0) leadColor else cardColor.copy(alpha = 0.45f),
                            topLeft = Offset(center.x - cardW / 2f, center.y - cardH / 2f),
                            size = Size(cardW, cardH),
                            cornerRadius = CornerRadius(cardW * 0.14f, cardW * 0.14f),
                        )
                    }
                }
            }
        }
        Text(
            stringResource(arrangementLabelRes(preset)),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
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

    // Held per source: re-deriving the list on every recomposition gave
    // every row a fresh identity and defeated row skipping.
    val songs = remember(source, seed, recent, library, searchResults) {
        when (source) {
            SongSource.CURRENT -> listOfNotNull(seed)
            SongSource.RECENT -> recent
            SongSource.LIBRARY -> library
            SongSource.SEARCH -> searchResults
        }.distinctBy { it.videoId }.take(40)
    }
    val selectedIds = remember(selected) { selected.map { it.videoId }.toSet() }
    val currentOnToggle by rememberUpdatedState(onToggle)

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
            key(song.videoId) {
                PosterSongRow(
                    song = song,
                    isSelected = song.videoId in selectedIds,
                    onToggle = remember(song.videoId) {
                        { currentOnToggle(song) }
                    },
                )
            }
        }
    }
}

/**
 * One pickable song in the cards tab. Split out with stable parameters
 * so toggling one song recomposes that row alone, not the whole list of
 * sleeves under it.
 */
@Composable
private fun PosterSongRow(
    song: Song,
    isSelected: Boolean,
    onToggle: () -> Unit,
) {
    val glassOn = posterGlassOn()
    val background by animateColorAsState(
        targetValue = if (isSelected) {
            PosterSelectedBackground
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (glassOn) 0.36f else 0.55f)
        },
        animationSpec = tween(220),
        label = "posterSongRowBackground",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(background)
            .liquidGlassRim(RoundedCornerShape(14.dp))
            .clickable(onClick = onToggle)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AsyncImage(
            model = remember(song.videoId) { song.artworkAt(ROW_ART_PX) },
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

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun ExportSection(
    ratio: PosterRatio,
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
    previewPositionSeconds: State<Float>,
    onAudioSeek: (Float) -> Unit,
    shortSide: Int,
    onShortSideChange: (Int) -> Unit,
    frameRate: Int,
    onFrameRateChange: (Int) -> Unit,
    exporting: Boolean,
    exportProgress: State<Int>,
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
        // The export format as an even 2x2 grid: image, motion photo,
        // GIF, video, every cell the same width whatever its label.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ChoiceChip(
                label = stringResource(R.string.poster_export_image),
                selected = kind == PosterExportKind.IMAGE,
                modifier = Modifier.weight(1f),
            ) { onKindChange(PosterExportKind.IMAGE) }
            ChoiceChip(
                label = stringResource(R.string.poster_export_motion_photo),
                selected = kind == PosterExportKind.MOTION,
                modifier = Modifier.weight(1f),
            ) { onKindChange(PosterExportKind.MOTION) }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ChoiceChip(
                label = stringResource(R.string.poster_export_gif),
                selected = kind == PosterExportKind.GIF,
                modifier = Modifier.weight(1f),
            ) { onKindChange(PosterExportKind.GIF) }
            ChoiceChip(
                label = stringResource(R.string.poster_export_video),
                selected = kind == PosterExportKind.VIDEO,
                modifier = Modifier.weight(1f),
            ) { onKindChange(PosterExportKind.VIDEO) }
        }
        if (kind == PosterExportKind.MOTION) {
            Text(
                stringResource(R.string.poster_export_motion_note),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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
        if (kind == PosterExportKind.VIDEO || kind == PosterExportKind.MOTION) {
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
                        previewPositionSeconds.value.coerceIn(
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
                PosterIosSlider(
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
                    bubbleLabel = formatClock(shownStart),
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
        if (kind != PosterExportKind.GIF) {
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
        if (kind != PosterExportKind.IMAGE) {
            // The size this choice lands near, from the same budget
            // the encoder is handed, so a long or fast motion photo
            // or GIF is a few megabytes the user can see coming
            // rather than a surprise in the gallery. The GIF figure
            // is the modelled size of the plan a typical poster
            // gets, capped at the hard budget the export enforces;
            // the export probes the real poster and re-plans from
            // its measured motion to land near it.
            val estimateMb = if (kind == PosterExportKind.GIF) {
                posterGifEstimateBytes(durationSeconds, ratio) / 1_000_000f
            } else {
                val (estimateW, estimateH) = ratio.size(shortSide)
                posterExportEstimateBytes(
                    width = estimateW,
                    height = estimateH,
                    frameRate = frameRate,
                    durationSeconds = durationSeconds,
                    motionPhoto = kind == PosterExportKind.MOTION,
                    silent = silent,
                ) / 1_000_000f
            }
            Text(
                stringResource(
                    R.string.poster_export_estimate,
                    String.format(Locale.getDefault(), "%.1f", estimateMb),
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (exporting) {
            LinearProgressIndicator(
                progress = { exportProgress.value / 100f },
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                stringResource(R.string.poster_exporting, exportProgress.value),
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
                    PosterExportKind.MOTION -> Icons.Rounded.MotionPhotosOn
                    PosterExportKind.GIF -> Icons.Rounded.GifBox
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

/** The label for a built-in face; imported faces carry their file name. */
private fun posterFontLabelRes(font: PosterFont): Int = when (font) {
    PosterFont.APP -> R.string.poster_font_app
    PosterFont.SERIF -> R.string.poster_font_serif
    PosterFont.SYSTEM_SANS -> R.string.poster_font_system_sans
    PosterFont.SYSTEM_LIGHT -> R.string.poster_font_system_light
    PosterFont.SYSTEM_MEDIUM -> R.string.poster_font_system_medium
    PosterFont.SYSTEM_BLACK -> R.string.poster_font_system_black
    PosterFont.SYSTEM_SERIF -> R.string.poster_font_system_serif
    PosterFont.MONO -> R.string.poster_font_mono
    PosterFont.CONDENSED -> R.string.poster_font_condensed
    PosterFont.CURSIVE -> R.string.poster_font_cursive
    PosterFont.CASUAL -> R.string.poster_font_casual
    PosterFont.IMPORTED -> R.string.poster_font_imported
}

/** Built-in faces in picker order: the app's own, then the system's. */
private val POSTER_BUILTIN_FONTS = listOf(
    PosterFont.APP,
    PosterFont.SERIF,
    PosterFont.SYSTEM_SANS,
    PosterFont.SYSTEM_LIGHT,
    PosterFont.SYSTEM_MEDIUM,
    PosterFont.SYSTEM_BLACK,
    PosterFont.SYSTEM_SERIF,
    PosterFont.MONO,
    PosterFont.CONDENSED,
    PosterFont.CURSIVE,
    PosterFont.CASUAL,
)

/**
 * The card font choice: a row naming the current face, opening the font
 * popup. The choice is the poster's, shared by every card, and an
 * imported pick writes the shared selected_font_path selection, so the
 * same imported face is selected wherever the app offers one. When the
 * selected imported file is gone the row falls back to naming the app
 * face, which is what the renderer draws.
 */
@Composable
private fun PosterFontRow(
    font: PosterFont,
    importedFontPath: String?,
    sample: String,
    onFontChange: (PosterFont, String?) -> Unit,
    onImportedFontDeleted: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var importedFiles by remember { mutableStateOf(importedFontFiles(context)) }
    var importing by remember { mutableStateOf(false) }

    val importPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        importing = true
        scope.launch {
            val imported = importPosterFont(context, uri)
            importing = false
            if (imported == null) {
                Toast.makeText(
                    context, R.string.poster_font_import_failed, Toast.LENGTH_LONG,
                ).show()
            } else {
                importedFiles = importedFontFiles(context)
                onFontChange(PosterFont.IMPORTED, imported.absolutePath)
            }
        }
    }

    val importedHeld = importedFontPath?.let { File(it) }?.takeIf { it.isFile }
    val currentLabel = if (font == PosterFont.IMPORTED && importedHeld != null) {
        importedHeld.nameWithoutExtension
    } else {
        stringResource(posterFontLabelRes(font))
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .lightweightLiquidGlass(
                shape = RoundedCornerShape(16.dp),
                fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                glassAlpha = 0.42f,
            )
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(16.dp),
            )
            .clickable {
                importedFiles = importedFontFiles(context)
                query = ""
                open = true
            }
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            Icons.Rounded.TextFields,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.poster_font),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            Text(
                currentLabel,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            Icons.Rounded.KeyboardArrowDown,
            contentDescription = stringResource(R.string.poster_font),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
    }

    if (open) {
        // The font popup proper: search across app, system and imported
        // faces, every row previewed in its own face with the song's
        // title as the sample line, and import, delete and reset held
        // inside the popup so choosing type never leaves it.
        IosAlertPopup(onDismiss = { open = false }, widthFraction = 0.9f) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    stringResource(R.string.poster_font),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                )
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = {
                        Text(stringResource(R.string.poster_font_search_hint))
                    },
                    leadingIcon = {
                        Icon(Icons.Rounded.Search, contentDescription = null)
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                val needle = query.trim()
                val builtins = POSTER_BUILTIN_FONTS.filter { option ->
                    needle.isBlank() ||
                        context.getString(posterFontLabelRes(option))
                            .contains(needle, ignoreCase = true)
                }
                val imported = importedFiles.filter { file ->
                    needle.isBlank() || file.name.contains(needle, ignoreCase = true)
                }
                Column(
                    modifier = Modifier
                        .heightIn(max = 400.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    builtins.forEach { option ->
                        FontChoiceRow(
                            label = stringResource(posterFontLabelRes(option)),
                            sample = sample,
                            typeface = posterTypeface(context, option, null, bold = true),
                            selected = font == option,
                            onPick = {
                                onFontChange(option, null)
                                open = false
                            },
                            onDelete = null,
                        )
                    }
                    imported.forEach { file ->
                        FontChoiceRow(
                            label = file.nameWithoutExtension,
                            sample = sample,
                            typeface = posterTypeface(
                                context, PosterFont.IMPORTED, file.absolutePath,
                                bold = true,
                            ),
                            selected = font == PosterFont.IMPORTED &&
                                importedFontPath == file.absolutePath,
                            onPick = {
                                onFontChange(PosterFont.IMPORTED, file.absolutePath)
                                open = false
                            },
                            onDelete = {
                                val path = file.absolutePath
                                scope.launch(Dispatchers.IO) { file.delete() }
                                importedFiles = importedFiles.filterNot {
                                    it.absolutePath == path
                                }
                                onImportedFontDeleted(path)
                            },
                        )
                    }
                    if (builtins.isEmpty() && imported.isEmpty()) {
                        Text(
                            stringResource(R.string.poster_font_no_results),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionChip(
                        icon = Icons.Rounded.Download,
                        label = stringResource(
                            if (importing) {
                                R.string.poster_font_importing
                            } else {
                                R.string.poster_font_import
                            },
                        ),
                        modifier = Modifier.weight(1f),
                        enabled = !importing,
                    ) {
                        importPicker.launch(arrayOf("*/*"))
                    }
                    ActionChip(
                        icon = Icons.Rounded.RestartAlt,
                        label = stringResource(R.string.poster_font_reset),
                        modifier = Modifier.weight(1f),
                    ) {
                        onFontChange(PosterFont.APP, null)
                        open = false
                    }
                }
            }
        }
    }
}

/**
 * One face in the font popup: the sample line set in the face itself —
 * the very typeface the renderer will draw the card with — over its
 * name, the chosen row on the white selected surface with its check,
 * and a delete affordance on imported faces alone.
 */
@Composable
private fun FontChoiceRow(
    label: String,
    sample: String,
    typeface: Typeface?,
    selected: Boolean,
    onPick: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    val fallbackSample = stringResource(R.string.poster_font_preview)
    val sampleText = sample.ifBlank { fallbackSample }
    val ink = if (selected) {
        PosterSelectedForeground
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val inkArgb = ink.toArgb()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (selected) {
                    PosterSelectedBackground
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                },
            )
            .liquidGlassRim(RoundedCornerShape(14.dp))
            .clickable(onClick = onPick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            AndroidView(
                factory = { ctx ->
                    TextView(ctx).apply {
                        maxLines = 1
                        ellipsize = android.text.TextUtils.TruncateAt.END
                        textSize = 19f
                        includeFontPadding = false
                    }
                },
                update = { view ->
                    view.text = sampleText
                    view.setTextColor(inkArgb)
                    view.typeface = typeface ?: Typeface.DEFAULT_BOLD
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                color = if (selected) {
                    PosterSelectedForeground.copy(alpha = 0.62f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (selected) {
            Icon(
                Icons.Rounded.Check,
                contentDescription = null,
                tint = PosterSelectedForeground,
                modifier = Modifier.size(20.dp),
            )
        }
        if (onDelete != null) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDelete),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Delete,
                    contentDescription = stringResource(R.string.poster_font_delete),
                    tint = if (selected) {
                        PosterSelectedForeground.copy(alpha = 0.62f)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(18.dp),
                )
            }
        }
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
                            .liquidGlassRim(RoundedCornerShape(14.dp))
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

/**
 * Whether the Appearance Liquid Glass setting is on and this device can
 * draw it. The studio's control surfaces read it to thin their fills and
 * wear the glass rim (see [liquidGlassRim]); the selected white state is
 * untouched either way, and nothing here samples the backdrop, so the
 * preview's frame budget is spent on the preview.
 */
@Composable
private fun posterGlassOn(): Boolean =
    LocalLiquidGlassEnabled.current && isGlassSupported()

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
    val glassOn = posterGlassOn()
    val background by animateColorAsState(
        targetValue = if (selected) {
            PosterSelectedBackground
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (glassOn) 0.40f else 0.65f)
        },
        animationSpec = tween(220),
        label = "choiceChipBackground",
    )
    val foreground by animateColorAsState(
        targetValue = if (selected) {
            PosterSelectedForeground
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(220),
        label = "choiceChipForeground",
    )
    val pop by animateFloatAsState(
        targetValue = if (selected) 1.04f else 1f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 420f),
        label = "choiceChipPop",
    )
    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = pop
                scaleY = pop
            }
            .clip(RoundedCornerShape(50))
            .background(background)
            .border(
                width = 1.dp,
                color = if (selected) {
                    MaterialTheme.colorScheme.outlineVariant
                } else {
                    Color.Transparent
                },
                shape = RoundedCornerShape(50),
            )
            .liquidGlassRim(RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = foreground,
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
    /** Just landed: white with its check for a beat, then back dark. */
    success: Boolean = false,
    onClick: () -> Unit,
) {
    val lit = primary || success
    val glassOn = posterGlassOn()
    val background by animateColorAsState(
        targetValue = if (lit) {
            PosterSelectedBackground
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (glassOn) 0.40f else 0.65f)
        },
        animationSpec = tween(240),
        label = "actionChipBackground",
    )
    val foreground by animateColorAsState(
        targetValue = if (lit) {
            PosterSelectedForeground
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        animationSpec = tween(240),
        label = "actionChipForeground",
    )
    val iconTint by animateColorAsState(
        targetValue = if (lit) {
            PosterSelectedForeground
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(240),
        label = "actionChipIcon",
    )
    val pop by animateFloatAsState(
        targetValue = if (success) 1.05f else 1f,
        animationSpec = spring(dampingRatio = 0.58f, stiffness = 420f),
        label = "actionChipPop",
    )
    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = pop
                scaleY = pop
            }
            .clip(RoundedCornerShape(14.dp))
            .background(background)
            .border(
                width = 1.dp,
                color = if (lit) {
                    MaterialTheme.colorScheme.outlineVariant
                } else {
                    Color.Transparent
                },
                shape = RoundedCornerShape(14.dp),
            )
            .liquidGlassRim(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(19.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            label,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = foreground,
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
            .lightweightLiquidGlass(
                shape = RoundedCornerShape(14.dp),
                fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                glassAlpha = 0.42f,
            )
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
 * The poster's slider: the shared liquid bubble slider, so a held thumb
 * grows its glass bubble with the value in both studios alike.
 */
@Composable
private fun PosterIosSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChangeFinished: (() -> Unit)? = null,
    centreMark: Boolean = false,
    bubbleLabel: String? = null,
) {
    LiquidBubbleSlider(
        value = value,
        onValueChange = onValueChange,
        valueRange = valueRange,
        onValueChangeFinished = onValueChangeFinished,
        centreMark = centreMark,
        bubbleLabel = bubbleLabel,
    )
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
        PosterIosSlider(
            value = normalised,
            onValueChange = { raw ->
                // A gentle catch at the centre, so 0% is a place the
                // thumb can rest exactly, not a value slid past.
                val caught = if (neutral > start && kotlin.math.abs(raw) < 0.02f) {
                    0f
                } else {
                    raw
                }
                onValueChange(fromNormalised(caught))
            },
            valueRange = if (neutral <= start) 0f..1f else -1f..1f,
            centreMark = neutral > start,
            bubbleLabel = if (percent > 0) "+$percent%" else "$percent%",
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
            .lightweightLiquidGlass(
                shape = RoundedCornerShape(16.dp),
                fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                glassAlpha = 0.42f,
            )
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
                        val rowBackground by animateColorAsState(
                            targetValue = if (isSelected) {
                                PosterSelectedBackground
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                                    .copy(alpha = 0.55f)
                            },
                            animationSpec = tween(220),
                            label = "choicePopupRowBackground",
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(rowBackground)
                                .liquidGlassRim(RoundedCornerShape(14.dp))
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
