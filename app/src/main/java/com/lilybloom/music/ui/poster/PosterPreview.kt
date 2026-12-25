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

internal fun parseDurationSeconds(durationText: String?): Int? {
    val parts = durationText?.split(':')?.map { it.toIntOrNull() ?: return null } ?: return null
    return when (parts.size) {
        2 -> parts[0] * 60 + parts[1]
        3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
        else -> null
    }
}

internal fun formatClock(seconds: Float): String {
    val total = seconds.roundToInt().coerceAtLeast(0)
    return if (total >= 3600) {
        "%d:%02d:%02d".format(total / 3600, (total % 3600) / 60, total % 60)
    } else {
        "%d:%02d".format(total / 60, total % 60)
    }
}

/** The frame's two heights at [ratio]: large at the top of the scroll. */
internal fun posterPreviewHeights(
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

/** The preview pinned over the controls, the lyric video studio's shape with the travel. */
@Composable
internal fun StickyPosterPreview(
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
            lockPerson = tab != PosterTab.PHOTO,
            lockCards = tab != PosterTab.CARD_STYLE,
            onPreviewScroll = onPreviewScroll,
        )
    }
}

/** The poster, alive: the renderer's drawing on its own clock. */
@Composable
internal fun PosterPreview(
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
                withTimeoutOrNull(waitMs) {
                    snapshotFlow { sceneVersion.value }.first { it != version }
                }
            }
        }
    }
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
            val frame = previewFrameState.value
            if (frame != null) drawImage(
                image = frame,
                dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                filterQuality = FilterQuality.Medium,
            )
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
