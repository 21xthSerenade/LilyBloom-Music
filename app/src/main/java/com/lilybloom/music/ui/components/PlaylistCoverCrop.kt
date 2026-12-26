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
internal const val COVER_SAVE_MAX_SIDE = 1024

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
