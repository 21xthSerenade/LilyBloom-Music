package com.lilybloom.music.ui.poster

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.lilybloom.music.R
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.ui.components.IosAlertPopup
import com.lilybloom.music.ui.watermark.WatermarkPosition
import com.lilybloom.music.data.model.POSTER_ART_PX
import com.lilybloom.music.data.model.ROW_ART_PX
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.content.Context
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import kotlinx.coroutines.CoroutineScope


internal fun animatePosterCardTransforms(
    scope: CoroutineScope,
    transformAnimJobState: MutableState<Job?>,
    cardTransformsState: MutableState<Map<String, PosterCardTransform>>,
    target: Map<String, PosterCardTransform>,
) {
    transformAnimJobState.value?.cancel()
    val from = cardTransformsState.value
    if (from == target) return
    transformAnimJobState.value = scope.launch {
        val progress = Animatable(0f)
        progress.animateTo(
            1f,
            tween(durationMillis = 460, easing = FastOutSlowInEasing),
        ) {
            val fraction = value
            cardTransformsState.value = (from.keys + target.keys).associateWith { id ->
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
        cardTransformsState.value = target
    }
}

internal fun publishPosterArtwork(
    artworkState: MutableState<Map<String, Bitmap>>,
    artworkCache: MutableMap<String, Pair<Int, Bitmap>>,
    currentSelected: () -> List<Song>,
) {
    artworkState.value = currentSelected().mapNotNull { song ->
        artworkCache[song.videoId]?.let { song.videoId to it.second }
    }.toMap()
}
internal fun trimPosterArtworkCache(
    artworkCache: MutableMap<String, Pair<Int, Bitmap>>,
    currentSelected: () -> List<Song>,
) {
    val keep = currentSelected().map { it.videoId }.toSet()
    val iterator = artworkCache.entries.iterator()
    while (artworkCache.size > 8 && iterator.hasNext()) {
        val entry = iterator.next()
        if (entry.key !in keep) iterator.remove()
    }
}
internal fun prefetchPosterArtwork(
    context: Context,
    scope: CoroutineScope,
    artworkState: MutableState<Map<String, Bitmap>>,
    artworkCache: MutableMap<String, Pair<Int, Bitmap>>,
    artworkInFlight: MutableSet<String>,
    currentSelected: () -> List<Song>,
    songs: List<Song>,
): List<Job> = songs.mapNotNull { song ->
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
                        publishPosterArtwork(artworkState, artworkCache, currentSelected)
                    }
            }
            loadPosterArtwork(context, listOf(song), POSTER_ART_PX)[song.videoId]
                ?.let { sharp ->
                    artworkCache[song.videoId] = POSTER_ART_PX to sharp
                    trimPosterArtworkCache(artworkCache, currentSelected)
                    publishPosterArtwork(artworkState, artworkCache, currentSelected)
                }
        } finally {
            artworkInFlight.remove(song.videoId)
        }
    }
}
internal fun posterNeighbourSongs(
    currentSelected: List<Song>,
    recent: List<Song>,
    library: List<Song>,
): List<Song> {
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

internal fun buildPosterScene(
    photo: Bitmap?,
    videoInfo: PosterVideoInfo?,
    enhance: PosterEnhance,
    enhancedPhoto: Pair<Bitmap, Bitmap>?,
    person: Bitmap?,
    enhancedPerson: Pair<Bitmap, Bitmap>?,
    selected: List<Song>,
    ratio: PosterRatio,
    design: PosterDesign,
    videoUri: Uri?,
    cutoutOn: Boolean,
    splitLayers: Boolean,
    subjectBounds: PosterSubjectBounds?,
    splitPhotoScale: Float,
    splitPhotoOffsetX: Float,
    splitPhotoOffsetY: Float,
    personSize: Float,
    personShift: Float,
    backgroundPhoto: Bitmap?,
    cardTransforms: Map<String, PosterCardTransform>,
    watermarkPosition: WatermarkPosition,
    importedFontPath: String?,
): PosterScene {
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

internal fun runPosterExport(
    action: ExportAction,
    context: Context,
    scope: CoroutineScope,
    selectedState: MutableState<List<Song>>,
    exportingState: MutableState<Boolean>,
    exportProgressState: MutableIntState,
    artworkCache: MutableMap<String, Pair<Int, Bitmap>>,
    artworkState: MutableState<Map<String, Bitmap>>,
    renderer: PosterRenderer,
    buildScene: () -> PosterScene,
    trimArtworkCache: () -> Unit,
    publishArtwork: () -> Unit,
    exportKindState: MutableState<PosterExportKind>,
    ratioState: MutableState<PosterRatio>,
    shortSideState: MutableIntState,
    durationSecondsState: MutableIntState,
    frameRateState: MutableIntState,
    videoUriState: MutableState<Uri?>,
    videoInfoState: MutableState<PosterVideoInfo?>,
    audioSongState: MutableState<Song?>,
    silentState: MutableState<Boolean>,
    audioStartSecondsState: MutableFloatState,
    exportFallbackNoteState: MutableState<String?>,
) {
    if (selectedState.value.isEmpty()) {
        Toast.makeText(context, R.string.poster_need_song, Toast.LENGTH_SHORT).show()
        return
    }
    if (exportingState.value) return
    exportingState.value = true
    exportProgressState.intValue = 0
    scope.launch {
        val unfinished = selectedState.value.filter {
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
        renderer.artwork = artworkState.value
        val result = try {
            when (exportKindState.value) {
                PosterExportKind.IMAGE -> exportPosterImage(context, renderer, ratioState.value, shortSideState.intValue)
                PosterExportKind.GIF -> exportPosterGif(
                    context, renderer, ratioState.value, durationSecondsState.intValue,
                ) { exportProgressState.intValue = it }
                PosterExportKind.MOTION -> {
                    val videoScene = if (videoUriState.value != null) {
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
                        stillRenderer = PosterRenderer(context, scene, artworkState.value),
                        videoRenderer = PosterRenderer(context, videoScene, artworkState.value),
                        ratio = ratioState.value,
                        shortSide = shortSideState.intValue,
                        durationSeconds = durationSecondsState.intValue,
                        frameRate = frameRateState.intValue,
                        userVideo = videoUriState.value,
                        userVideoDurationMs = videoInfoState.value?.durationMs ?: 0L,
                        song = audioSongState.value ?: selectedState.value.firstOrNull(),
                        silent = silentState.value,
                        audioStartMs = (audioStartSecondsState.floatValue * 1000).toLong(),
                        onProgress = { exportProgressState.intValue = it },
                    )
                }
                PosterExportKind.VIDEO -> {
                    val videoScene = if (videoUriState.value != null) {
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
                        renderer = PosterRenderer(context, videoScene, artworkState.value),
                        ratio = ratioState.value,
                        shortSide = shortSideState.intValue,
                        durationSeconds = durationSecondsState.intValue,
                        frameRate = frameRateState.intValue,
                        userVideo = videoUriState.value,
                        userVideoDurationMs = videoInfoState.value?.durationMs ?: 0L,
                        song = audioSongState.value ?: selectedState.value.firstOrNull(),
                        silent = silentState.value,
                        audioStartMs = (audioStartSecondsState.floatValue * 1000).toLong(),
                        onProgress = { exportProgressState.intValue = it },
                    )
                }
            }
        } catch (e: Exception) {
            null
        }
        exportingState.value = false
        if (result == null) {
            Toast.makeText(context, posterExportLastError()?.let { context.getString(R.string.poster_export_failed_detail, it) } ?: context.getString(R.string.poster_export_failed), Toast.LENGTH_LONG).show()
            return@launch
        }
        if (!result.audioIncluded) {
            Toast.makeText(context, R.string.poster_audio_unavailable, Toast.LENGTH_LONG).show()
        }
        if (exportKindState.value == PosterExportKind.VIDEO ||
            exportKindState.value == PosterExportKind.MOTION
        ) {
            // The encoder refused the requested settings and the
            // export stepped down the ladder; say what the file
            // really carries instead of hiding the step.
            val requestedWidth = ratioState.value.size(shortSideState.intValue).first
            if (result.frameRateUsed in 1 until frameRateState.intValue ||
                result.widthUsed in 1 until requestedWidth
            ) {
                exportFallbackNoteState.value = context.getString(
                    R.string.poster_encoder_fallback,
                    result.widthUsed, result.heightUsed,
                    result.frameRateUsed,
                )
            }
        }
        val label = selectedState.value.firstOrNull()?.title ?: "poster"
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

@Composable
internal fun PosterExportFallbackPopup(note: String, onDismiss: () -> Unit) {
IosAlertPopup(
    onDismiss = onDismiss,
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
                .clickable { onDismiss() }
                .padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}
}
