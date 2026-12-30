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
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.ripple
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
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
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VolumeDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.State
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import com.lilybloom.music.R
import com.lilybloom.music.data.LocaleTags
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricsTranslation
import com.lilybloom.music.data.lyrics.LYRIC_WORD_LEAD_MS
import com.lilybloom.music.data.lyrics.lyricLineActivationMs
import com.lilybloom.music.data.lyrics.lyricWordPositionMs
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.model.PLAYER_ART_MEMORY_CACHE_KEY_EXTRA
import com.lilybloom.music.data.model.PLAYER_ART_PX
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.artworkAt
import android.widget.Toast
import com.lilybloom.music.playback.MusicOnlyPlayback
import com.lilybloom.music.playback.ReadOnlyPlaybackPosition
import com.lilybloom.music.ui.player.MotionLyricLine
import com.lilybloom.music.ui.components.GlassMaterial
import com.lilybloom.music.ui.components.IosSwitch
import com.lilybloom.music.ui.components.LocalAppBackdrop
import com.lilybloom.music.ui.components.LocalLiquidGlassEnabled
import com.lilybloom.music.ui.components.backdrop.backdrops.layerBackdrop
import com.lilybloom.music.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.lilybloom.music.ui.components.liquidGlass
import com.lilybloom.music.ui.components.LiquidGlassMaterialMode
import com.lilybloom.music.ui.components.LiquidGlassReach
import com.lilybloom.music.ui.components.LocalLiquidGlassStaticCache
import com.lilybloom.music.ui.components.rememberVisualPerformancePolicy
import com.lilybloom.music.ui.poster.MiGanInpainter
import com.lilybloom.music.ui.poster.OrmbgSegmenter
import com.lilybloom.music.ui.rememberIsForeground
import com.lilybloom.music.ui.poster.PosterSubjectCutout
import com.lilybloom.music.ui.poster.cutOutPerson
import com.lilybloom.music.ui.poster.loadPosterPhoto
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.roundToInt

/** Glass Stage's own artwork cache namespace; never the player's key. */

/** Mean luminance from a coarse sample, for the photo scrim only. */
internal fun photoLuminance(bitmap: Bitmap): Float {
    val stepX = (bitmap.width / 32).coerceAtLeast(1)
    val stepY = (bitmap.height / 32).coerceAtLeast(1)
    var total = 0f
    var count = 0
    var y = 0
    while (y < bitmap.height) {
        var x = 0
        while (x < bitmap.width) {
            val pixel = bitmap.getPixel(x, y)
            total += 0.2126f * android.graphics.Color.red(pixel) / 255f +
                0.7152f * android.graphics.Color.green(pixel) / 255f +
                0.0722f * android.graphics.Color.blue(pixel) / 255f
            count++
            x += stepX
        }
        y += stepY
    }
    return if (count == 0) 0f else total / count
}

/** Landscape photos cover the scene; portrait photos stay whole in the centre. */
internal data class FitRect(val left: Float, val top: Float, val width: Float, val height: Float)

internal fun isLandscapePhoto(bitmap: Bitmap): Boolean =
    bitmap.width >= bitmap.height * 1.2f

internal fun fitRect(bitmap: Bitmap, boxW: Float, boxH: Float): FitRect {
    val scale = if (isLandscapePhoto(bitmap)) {
        maxOf(boxW / bitmap.width, boxH / bitmap.height)
    } else {
        minOf(boxW / bitmap.width, boxH / bitmap.height)
    }
    val w = bitmap.width * scale
    val h = bitmap.height * scale
    return FitRect((boxW - w) / 2f, (boxH - h) / 2f, w, h)
}

/** Gradient alpha on every edge, so the fitted photo blends into the fill. */
internal fun Modifier.featherEdges(fraction: Float = 0.14f): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val fx = size.width * fraction
            val fy = size.height * fraction
            // Edge strips only: same pixels, a fraction of the DstIn area.
            drawRect(
                brush = Brush.horizontalGradient(
                    0f to Color.Transparent, 1f to Color.Black, startX = 0f, endX = fx,
                ),
                size = androidx.compose.ui.geometry.Size(fx, size.height),
                blendMode = BlendMode.DstIn,
            )
            drawRect(
                brush = Brush.horizontalGradient(
                    0f to Color.Black, 1f to Color.Transparent,
                    startX = size.width - fx, endX = size.width,
                ),
                topLeft = Offset(size.width - fx, 0f),
                size = androidx.compose.ui.geometry.Size(fx, size.height),
                blendMode = BlendMode.DstIn,
            )
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.Transparent, 1f to Color.Black, startY = 0f, endY = fy,
                ),
                size = androidx.compose.ui.geometry.Size(size.width, fy),
                blendMode = BlendMode.DstIn,
            )
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.Black, 1f to Color.Transparent,
                    startY = size.height - fy, endY = size.height,
                ),
                topLeft = Offset(0f, size.height - fy),
                size = androidx.compose.ui.geometry.Size(size.width, fy),
                blendMode = BlendMode.DstIn,
            )
        }

@Composable
internal fun GlassStageBase(
    song: Song,
    photo: GlassStagePhoto,
    usePhoto: Boolean,
    depthOn: Boolean,
    tilt: State<Offset>,
    onCoverLoaded: () -> Unit = {},
) {
    val policy = rememberVisualPerformancePolicy()
    val coverRequest = rememberGlassCoverRequest(song)
    val bitmap = photo.bitmap
    if (!usePhoto || bitmap == null) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            AsyncImage(
                model = coverRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onSuccess = { onCoverLoaded() },
                modifier = Modifier.fillMaxSize().blur((30f * policy.fullscreenBlurScale).dp)
                    .graphicsLayer {
                        scaleX = 1.08f
                        scaleY = 1.08f
                    },
            )
            Box(
                Modifier.fillMaxSize().background(
                    Color.Black.copy(
                        alpha = if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) {
                            0.04f
                        } else {
                            0.35f
                        },
                    ),
                ),
            )
            val artSize = minOf(maxHeight * 0.78f, maxWidth * 0.40f)
            AsyncImage(
                model = coverRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.align(Alignment.Center).offset(x = (-24).dp)
                    .size(artSize).clip(RoundedCornerShape(20.dp))
                    .graphicsLayer {
                        translationX = tilt.value.x * -24.7f
                        translationY = tilt.value.y * -16.9f
                    },
            )
        }
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val dens = LocalDensity.current
        val boxW = with(dens) { maxWidth.toPx() }
        val boxH = with(dens) { maxHeight.toPx() }
        val landscapeCover = isLandscapePhoto(bitmap)
        if (!landscapeCover) {
            // Portrait only: blurred fill covers the leftover sides.
            // Cleaned background when depth is on: the original here
            // leaves a blurred subject ghost around the sharp photo.
            Image(
                bitmap = (if (depthOn) photo.cutout?.background ?: bitmap else bitmap)
                    .asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().blur((34f * policy.fullscreenBlurScale).dp)
                    .graphicsLayer { scaleX = 1.10f; scaleY = 1.10f },
            )
        }
        val fitted = if (depthOn) photo.cutout?.background ?: bitmap else bitmap
        val base = fitRect(bitmap, boxW, boxH)
        val effectiveScale = if (landscapeCover) maxOf(photo.scale, 1f) else photo.scale
        val rectWidth = base.width * effectiveScale
        val rectHeight = base.height * effectiveScale
        val rawLeft = boxW / 2f - rectWidth / 2f + photo.offsetX * boxW
        val rawTop = boxH / 2f - rectHeight / 2f + photo.offsetY * boxH
        val rect = FitRect(
            left = if (landscapeCover) {
                rawLeft.coerceIn(minOf(0f, boxW - rectWidth), maxOf(0f, boxW - rectWidth))
            } else {
                rawLeft
            },
            top = if (landscapeCover) {
                rawTop.coerceIn(minOf(0f, boxH - rectHeight), maxOf(0f, boxH - rectHeight))
            } else {
                rawTop
            },
            width = rectWidth,
            height = rectHeight,
        )
        // Zoom is a layer transform over the fitted size, so the feather
        // offscreen layer stays viewport-sized instead of growing to 3x.
        Image(
            bitmap = fitted.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier
                .offset { IntOffset(base.left.roundToInt(), base.top.roundToInt()) }
                .requiredSize(with(dens) { base.width.toDp() }, with(dens) { base.height.toDp() })
                .then(if (landscapeCover) Modifier else Modifier.featherEdges(0.08f))
                .graphicsLayer {
                    val reserve = if (landscapeCover) 1.12f else 1.10f
                    val zoom = effectiveScale * reserve
                    scaleX = zoom
                    scaleY = zoom
                    val reserveX = base.width * (zoom - effectiveScale) / 2f
                    val reserveY = base.height * (zoom - effectiveScale) / 2f
                    val gyroX = -minOf(
                        if (depthOn) boxW * 0.015f else boxW * 0.045f,
                        reserveX * 0.85f,
                    )
                    val gyroY = -minOf(
                        if (depthOn) boxH * 0.012f else boxH * 0.040f,
                        reserveY * 0.85f,
                    )
                    translationX = rect.left + rect.width / 2f -
                        (base.left + base.width / 2f) + tilt.value.x * gyroX
                    translationY = rect.top + rect.height / 2f -
                        (base.top + base.height / 2f) + tilt.value.y * gyroY
                },
        )
        val cutout = photo.cutout
        if (depthOn && cutout != null) {
            // Subject at its original place and size on the same photo canvas.
            val b = cutout.bounds
            // Same scale about the photo centre as the background, so the
            // subject stays registered over its inpainted hole at rest.
            val baseScale = if (landscapeCover) 1.12f else 1.10f
            val personLeft = rect.left + rect.width / 2f +
                (b.left * rect.width - rect.width / 2f) * baseScale
            val personTop = rect.top + rect.height / 2f +
                (b.top * rect.height - rect.height / 2f) * baseScale
            Image(
                bitmap = cutout.person.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier
                    .offset {
                        IntOffset(personLeft.roundToInt(), personTop.roundToInt())
                    }
                    .requiredSize(
                        with(dens) {
                            (rect.width * (b.right - b.left) * baseScale).toDp()
                        },
                        with(dens) {
                            (rect.height * (b.bottom - b.top) * baseScale).toDp()
                        },
                    )
                    .graphicsLayer {
                        rotationY = tilt.value.x * 3.64f
                        rotationX = -tilt.value.y * 3.12f
                        translationX = tilt.value.x * 15.6f
                        translationY = tilt.value.y * 11.7f
                        cameraDistance = 14f * density
                    },
            )
        }
        val luminance = remember(bitmap) { photoLuminance(bitmap) }
        val brightShare = ((luminance - 0.72f) / 0.23f).coerceIn(0f, 1f)
        val scrimAlpha = 0.10f - brightShare * 0.08f
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(
                    0f to Color.Black.copy(alpha = scrimAlpha),
                    0.42f to Color.Black.copy(alpha = scrimAlpha * 0.55f),
                    0.68f to Color.Black.copy(alpha = scrimAlpha * 0.72f),
                    1f to Color.Black.copy(alpha = scrimAlpha),
                ),
            ),
        )
    }
}

/**
 * One material family for every Glass Stage panel and the pills nested
 * in it, whichever photo is behind: dark theme clear dark glass, light
 * theme white frost, same blur, no dispersion. A nested pill takes a
 * stronger tint of the same family so it separates without inverting.
 * Without blur the tint goes near-opaque so ink stays readable.
 */
@Composable
internal fun Modifier.glassStageSurface(
    style: GlassStageStyle,
    shape: RoundedCornerShape,
    nested: Boolean = false,
): Modifier {
    val glassOn = LocalLiquidGlassEnabled.current
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val light = style == GlassStageStyle.LightFrost
    val rim = if (light) {
        Color.Black.copy(alpha = 0.10f)
    } else {
        Color.White.copy(alpha = 0.18f)
    }
    if (!glassOn || reduceDynamicBlur) {
        val fallback = if (light) {
            Color.White.copy(alpha = if (nested) 0.98f else 0.96f)
        } else {
            Color.Black.copy(alpha = if (nested) 0.86f else 0.78f)
        }
        return background(fallback, shape).border(1.dp, rim, shape)
    }
    val tint = if (light) {
        Color.White.copy(alpha = if (nested) 0.90f else 0.84f)
    } else {
        Color.Black.copy(alpha = if (nested) 0.62f else 0.46f)
    }
    return liquidGlass(
        shape,
        surfaceTint = tint,
        material = GlassMaterial.FrostThin,
        mode = LiquidGlassMaterialMode.BLURRED,
        reach = LiquidGlassReach.BACKDROP_BLUR,
        dispersionScale = 0f,
        resolutionScaleFloor = 0.5f,
    ).border(1.dp, rim, shape)
}

/** Ink for [glassStageSurface]: dark on light frost, white on dark clear. */
internal fun glassStageInk(style: GlassStageStyle): Color =
    if (style == GlassStageStyle.LightFrost) Color(0xFF111111) else Color.White

/** Sheet glass is the panel material; off is flat surface. */
@Composable
internal fun Modifier.glassStageSheet(shape: RoundedCornerShape): Modifier {
    val style = if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) {
        GlassStageStyle.LightFrost
    } else {
        GlassStageStyle.DarkClear
    }
    return if (LocalLiquidGlassEnabled.current) {
        glassStageSurface(style, shape)
    } else {
        background(MaterialTheme.colorScheme.surface, shape)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f), shape)
    }
}

@Composable
internal fun glassStageSheetInk(): Color = when {
    !LocalLiquidGlassEnabled.current -> MaterialTheme.colorScheme.onSurface
    MaterialTheme.colorScheme.surface.luminance() > 0.5f -> Color(0xFF111111)
    else -> Color.White
}

/**
 * Isolated artwork media: Audio/Video fetching, loading and rendering live
 * here only. Timer, lyrics, progress, volume and playback state stay outside.
 */
/** Audio/Video choice: 48 dp touch, compact visual label. */
