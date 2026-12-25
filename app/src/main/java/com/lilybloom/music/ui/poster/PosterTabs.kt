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

@Composable
internal fun PhotoTab(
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

/** The finishing effect. */
@Composable
internal fun EffectsTab(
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

/** Background presets plus the user's own: a colour or gradient of their choosing. */
@Composable
internal fun BackgroundTab(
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
internal val POSTER_CUSTOM_COLORS = listOf(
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

/** The card style tab edits one song card at a time. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CardStyleTab(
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
    val currentOnApplyArrangement by rememberUpdatedState(onApplyArrangement)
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
                selected = transform.frontOfPhoto == false,
                modifier = Modifier.weight(1f),
            ) { update { it.copy(frontOfPhoto = false) } }
            ChoiceChip(
                label = stringResource(R.string.poster_card_front_photo),
                selected = transform.frontOfPhoto == true,
                modifier = Modifier.weight(1f),
            ) { update { it.copy(frontOfPhoto = true) } }
        }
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
internal fun arrangementLabelRes(preset: PosterArrangement): Int = when (preset) {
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

/** One arrangement preset as a tile: a mini preview of where the current cards would. */
@Composable
internal fun ArrangementTile(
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
internal fun CardsTab(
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

/** One pickable song in the cards tab. */
@Composable
internal fun PosterSongRow(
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
internal fun ExportSection(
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
internal fun posterFontLabelRes(font: PosterFont): Int = when (font) {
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
internal val POSTER_BUILTIN_FONTS = listOf(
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

/** The card font choice: a row naming the current face, opening the font popup. */
@Composable
internal fun PosterFontRow(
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

/** One face in the font popup: the sample line set in the face itself. */
@Composable
internal fun FontChoiceRow(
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

/** The song for the exported video, from the cards on the poster, recent plays. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AudioSongPickerDialog(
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

/** Whether the Appearance Liquid Glass setting is on and this device can draw it. */
@Composable
