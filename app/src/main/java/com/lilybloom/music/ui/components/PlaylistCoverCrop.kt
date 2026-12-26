package com.lilybloom.music.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** Longest side a picked cover photo is decoded to before cropping. */
internal const val COVER_DECODE_MAX_SIDE = 2048

/** The square a cover is saved at, at most. */
private const val COVER_SAVE_MAX_SIDE = 1024

/**
 * The square crop frame: the photo fills it (cover fit), one finger moves it,
 * two fingers zoom about their centroid, and the photo's edges never enter
 * the frame. [transform] is hoisted so the save button reads the same value
 * the frame draws; null means "centred, unzoomed" until the frame is sized.
 */
@Composable
internal fun CoverCropFrame(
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
internal fun cropCoverBitmap(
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
