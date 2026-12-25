package com.lilybloom.music.ui.components

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.lilybloom.music.R
import com.lilybloom.music.data.PlaylistCoverStore
import com.lilybloom.music.data.model.HomeShelf
import com.lilybloom.music.data.model.LibraryPage
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.model.UiState
import com.lilybloom.music.ui.poster.loadPosterPhoto
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The playlist whose cover is being changed, as the menu handed it over. */
data class PlaylistCoverTarget(
    /** Any id [PlaylistCoverStore.normalizedKey] accepts — a browse id. */
    val rawId: String,
    val title: String,
    /** The artwork the playlist shows without a custom cover. */
    val fallbackThumbnailUrl: String?,
    val heading: String? = null,
)

/**
 * The image model for the playlist [rawId] names, recomposing whenever any
 * cover changes so a save or reset shows on this surface immediately.
 */
@Composable
fun rememberPlaylistCoverModel(rawId: String?, fallback: String?): String? {
    val context = LocalContext.current
    remember(context) { PlaylistCoverStore.init(context) }
    val versions by PlaylistCoverStore.versions.collectAsStateWithLifecycle()
    return remember(rawId, fallback, versions) {
        PlaylistCoverStore.modelFor(rawId, fallback)
    }
}

/** This card with its playlist's custom cover, when it has one. */
fun ShelfItem.withPlaylistCover(): ShelfItem {
    val model = PlaylistCoverStore.modelFor(browseId, thumbnailUrl)
    return if (model == thumbnailUrl) this else copy(thumbnailUrl = model)
}

/** This shelf with every card's custom playlist cover applied. */
fun HomeShelf.withPlaylistCovers(): HomeShelf =
    copy(items = items.map { it.withPlaylistCover() })

/** The library page with every shelf's custom playlist covers applied. */
fun UiState<LibraryPage>.withPlaylistCovers(): UiState<LibraryPage> =
    if (this is UiState.Success) {
        UiState.Success(data.copy(shelves = data.shelves.map { it.withPlaylistCovers() }))
    } else {
        this
    }

/**
 * Changing one playlist's cover: pick from the gallery, move and zoom inside
 * a square frame, save to this device only — or take the custom cover off and
 * go back to the default artwork.
 */
@Composable
fun PlaylistCoverFlow(
    target: PlaylistCoverTarget,
    onDismiss: () -> Unit,
    onNotice: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    remember(context) { PlaylistCoverStore.init(context) }
    val versions by PlaylistCoverStore.versions.collectAsStateWithLifecycle()
    val hasCover = remember(target.rawId, versions) { PlaylistCoverStore.hasCover(target.rawId) }
    val currentModel = rememberPlaylistCoverModel(target.rawId, target.fallbackThumbnailUrl)

    var picked by remember(target.rawId) { mutableStateOf<Bitmap?>(null) }
    var loading by remember(target.rawId) { mutableStateOf(false) }
    var saving by remember(target.rawId) { mutableStateOf(false) }
    var crop by remember(target.rawId) { mutableStateOf<CoverCropTransform?>(null) }
    var cropFramePx by remember(target.rawId) { mutableStateOf(0f) }

    val failedText = stringResource(R.string.playlist_cover_failed)
    val savedText = stringResource(R.string.playlist_cover_saved)
    val resetText = stringResource(R.string.playlist_cover_reset)

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        loading = true
        scope.launch {
            // Bounded decode with EXIF orientation applied, as the poster
            // studio reads a picked photo: at most 2048px on the long side.
            val bitmap = loadPosterPhoto(context, uri, maxSide = COVER_DECODE_MAX_SIDE)
            loading = false
            if (bitmap == null) {
                onNotice(failedText)
            } else {
                crop = null
                picked = bitmap
            }
        }
    }

    fun save() {
        val bitmap = picked ?: return
        val transform = crop ?: return
        if (saving || cropFramePx <= 0f) return
        saving = true
        scope.launch {
            val cropped = withContext(Dispatchers.Default) {
                cropCoverBitmap(bitmap, transform, cropFramePx)
            }
            val saved = cropped != null &&
                PlaylistCoverStore.save(context, target.rawId, cropped)
            saving = false
            if (saved) {
                onNotice(savedText)
                onDismiss()
            } else {
                onNotice(failedText)
            }
        }
    }

    // A dialog, not a sheet: nothing here may steal the crop frame's drags.
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
        ),
    ) {
        BackHandler {
            if (picked != null && !saving) picked = null else if (!saving) onDismiss()
        }
        Column(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .navigationBarsPadding()
                // Scroll only while choosing; the crop frame owns its drags.
                .then(
                    if (picked == null) Modifier.verticalScroll(rememberScrollState())
                    else Modifier,
                ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { if (!saving) onDismiss() }) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.close),
                        tint = MaterialTheme.colorScheme.onBackground,
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = target.heading ?: stringResource(R.string.playlist_cover),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = target.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (picked != null) {
                    IconButton(onClick = ::save, enabled = !saving) {
                        Icon(
                            Icons.Rounded.Check,
                            contentDescription = stringResource(R.string.save),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)

            val bitmap = picked
            when {
                loading -> Box(
                    Modifier
                        .fillMaxWidth()
                        .height(240.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(26.dp),
                    )
                }

                bitmap != null -> {
                    Text(
                        text = stringResource(R.string.playlist_cover_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 22.dp, vertical = 16.dp),
                    )
                    CoverCropFrame(
                        bitmap = bitmap,
                        transform = crop,
                        onTransformChange = { crop = it },
                        onFramePxChange = { cropFramePx = it },
                        modifier = Modifier.padding(horizontal = 22.dp),
                    )
                    Spacer(Modifier.height(20.dp))
                    Button(
                        onClick = ::save,
                        enabled = !saving,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 22.dp),
                    ) {
                        if (saving) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.size(8.dp))
                        }
                        Text(stringResource(R.string.save))
                    }
                    Spacer(Modifier.height(28.dp))
                }

                else -> {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        val shape = RoundedCornerShape(16.dp)
                        Box(
                            Modifier
                                .size(168.dp)
                                .clip(shape)
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .border(0.5.dp, MaterialTheme.colorScheme.outline, shape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.Image,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(40.dp),
                            )
                            if (currentModel != null) {
                                AsyncImage(
                                    model = currentModel,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                    ActionRow(
                        icon = Icons.Rounded.PhotoLibrary,
                        label = stringResource(R.string.choose_from_gallery),
                        onClick = {
                            picker.launch(
                                PickVisualMediaRequest(
                                    ActivityResultContracts.PickVisualMedia.ImageOnly,
                                ),
                            )
                        },
                    )
                    if (hasCover) {
                        ActionRow(
                            icon = Icons.Rounded.RestartAlt,
                            label = stringResource(R.string.use_default_cover),
                            onClick = {
                                scope.launch {
                                    PlaylistCoverStore.reset(context, target.rawId)
                                    onNotice(resetText)
                                    onDismiss()
                                }
                            },
                        )
                    }
                    Spacer(Modifier.height(28.dp))
                }
            }
        }
    }
}

/** Longest side a picked cover photo is decoded to before cropping. */
private const val COVER_DECODE_MAX_SIDE = 2048

/** The square a cover is saved at, at most. */
private const val COVER_SAVE_MAX_SIDE = 1024

/**
 * The square crop frame: the photo fills it (cover fit), one finger moves it,
 * two fingers zoom about their centroid, and the photo's edges never enter
 * the frame. [transform] is hoisted so the save button reads the same value
 * the frame draws; null means "centred, unzoomed" until the frame is sized.
 */
@Composable
private fun CoverCropFrame(
    bitmap: Bitmap,
    transform: CoverCropTransform?,
    onTransformChange: (CoverCropTransform) -> Unit,
    onFramePxChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val framePx = with(density) { maxWidth.toPx() }
        val current = transform ?: initialCoverTransform(framePx, bitmap.width, bitmap.height)
        // Report the sized frame and the centred start once per photo, so the
        // hoisted transform is never null by the time Save is tapped.
        LaunchedEffect(bitmap, framePx) {
            onFramePxChange(framePx)
            if (transform == null) onTransformChange(current)
        }
        // The gesture block outlives recompositions, so it reads the latest
        // transform through these rather than capturing a stale one.
        val latestTransform by rememberUpdatedState(current)
        val latestOnTransformChange by rememberUpdatedState(onTransformChange)
        val scale = coverScale(framePx, bitmap.width, bitmap.height, current.zoom)
        val image = remember(bitmap) { bitmap.asImageBitmap() }
        val shape = RoundedCornerShape(16.dp)
        Canvas(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(0.5.dp, MaterialTheme.colorScheme.outline, shape)
                .pointerInput(bitmap, framePx) {
                    detectTransformGestures { centroid, pan, zoom, _ ->
                        latestOnTransformChange(
                            transformCover(
                                current = latestTransform,
                                framePx = framePx,
                                bitmapWidth = bitmap.width,
                                bitmapHeight = bitmap.height,
                                centroid = centroid,
                                pan = pan,
                                zoomChange = zoom,
                            ),
                        )
                    }
                },
        ) {
            drawImage(
                image = image,
                dstOffset = IntOffset(current.offsetX.roundToInt(), current.offsetY.roundToInt()),
                dstSize = IntSize(
                    (bitmap.width * scale).roundToInt().coerceAtLeast(1),
                    (bitmap.height * scale).roundToInt().coerceAtLeast(1),
                ),
                filterQuality = FilterQuality.High,
            )
        }
    }
}

/** Where the photo sits in the crop frame: zoom over the cover fit, and the
 * photo's top-left corner relative to the frame's, in frame pixels. */
internal data class CoverCropTransform(
    val zoom: Float,
    val offsetX: Float,
    val offsetY: Float,
)

/** The scale at which the photo just fills the square frame. */
internal fun coverBaseScale(framePx: Float, bitmapWidth: Int, bitmapHeight: Int): Float =
    framePx / minOf(bitmapWidth, bitmapHeight).toFloat()

/** The photo's drawn scale at [zoom] over the cover fit. */
internal fun coverScale(
    framePx: Float,
    bitmapWidth: Int,
    bitmapHeight: Int,
    zoom: Float,
): Float = coverBaseScale(framePx, bitmapWidth, bitmapHeight) * zoom

/** Centred and unzoomed: the crop a fresh pick starts from. */
internal fun initialCoverTransform(
    framePx: Float,
    bitmapWidth: Int,
    bitmapHeight: Int,
): CoverCropTransform {
    val scale = coverBaseScale(framePx, bitmapWidth, bitmapHeight)
    return CoverCropTransform(
        zoom = 1f,
        offsetX = clampCoverOffset((framePx - bitmapWidth * scale) / 2f, framePx, bitmapWidth * scale),
        offsetY = clampCoverOffset((framePx - bitmapHeight * scale) / 2f, framePx, bitmapHeight * scale),
    )
}

/**
 * One gesture step: zoom about [centroid] (the photo point under the fingers
 * stays under them), then [pan], then clamp so no edge enters the frame.
 * Zoom is held between the cover fit and [COVER_MAX_ZOOM] times it.
 */
internal fun transformCover(
    current: CoverCropTransform,
    framePx: Float,
    bitmapWidth: Int,
    bitmapHeight: Int,
    centroid: Offset,
    pan: Offset,
    zoomChange: Float,
): CoverCropTransform {
    val zoom = (current.zoom * zoomChange).coerceIn(1f, COVER_MAX_ZOOM)
    val ratio = zoom / current.zoom
    val scale = coverScale(framePx, bitmapWidth, bitmapHeight, zoom)
    return CoverCropTransform(
        zoom = zoom,
        offsetX = clampCoverOffset(
            centroid.x - (centroid.x - current.offsetX) * ratio + pan.x,
            framePx,
            bitmapWidth * scale,
        ),
        offsetY = clampCoverOffset(
            centroid.y - (centroid.y - current.offsetY) * ratio + pan.y,
            framePx,
            bitmapHeight * scale,
        ),
    )
}

/** An offset that keeps the photo covering the frame on one axis. */
internal fun clampCoverOffset(offset: Float, framePx: Float, displayedPx: Float): Float =
    offset.coerceIn(framePx - displayedPx, 0f)

/** The square of the photo the frame is showing, in photo pixels. */
internal data class CoverSourceRect(val left: Int, val top: Int, val side: Int)

internal fun coverSourceRect(
    transform: CoverCropTransform,
    framePx: Float,
    bitmapWidth: Int,
    bitmapHeight: Int,
): CoverSourceRect {
    val scale = coverScale(framePx, bitmapWidth, bitmapHeight, transform.zoom)
    val side = (framePx / scale).roundToInt()
        .coerceIn(1, minOf(bitmapWidth, bitmapHeight))
    return CoverSourceRect(
        left = (-transform.offsetX / scale).roundToInt()
            .coerceIn(0, bitmapWidth - side),
        top = (-transform.offsetY / scale).roundToInt()
            .coerceIn(0, bitmapHeight - side),
        side = side,
    )
}

/** The framed square cut out of [bitmap], at most [COVER_SAVE_MAX_SIDE] across. */
private fun cropCoverBitmap(
    bitmap: Bitmap,
    transform: CoverCropTransform,
    framePx: Float,
): Bitmap? = runCatching {
    val rect = coverSourceRect(transform, framePx, bitmap.width, bitmap.height)
    val cropped = Bitmap.createBitmap(bitmap, rect.left, rect.top, rect.side, rect.side)
    if (rect.side <= COVER_SAVE_MAX_SIDE) {
        cropped
    } else {
        Bitmap.createScaledBitmap(cropped, COVER_SAVE_MAX_SIDE, COVER_SAVE_MAX_SIDE, true)
    }
}.getOrNull()

private const val COVER_MAX_ZOOM = 4f
