package com.lilybloom.music.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lilybloom.music.R
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Free crop for the custom cover image: one finger pans the photo, two
 * fingers zoom it, and the four corner handles resize the crop frame to
 * any aspect, so the saved image is not forced square.
 */
@Composable
internal fun CustomArtworkCropDialog(
    bitmap: Bitmap,
    onCancel: () -> Unit,
    onSave: (Bitmap) -> Unit,
) {
    var zoom by remember(bitmap) { mutableFloatStateOf(1f) }
    var offsetX by remember(bitmap) { mutableFloatStateOf(0f) }
    var offsetY by remember(bitmap) { mutableFloatStateOf(0f) }
    // Crop frame as fractions of the stage: left, top, right, bottom.
    var frameLeft by remember(bitmap) { mutableFloatStateOf(0.08f) }
    var frameTop by remember(bitmap) { mutableFloatStateOf(0.08f) }
    var frameRight by remember(bitmap) { mutableFloatStateOf(0.92f) }
    var frameBottom by remember(bitmap) { mutableFloatStateOf(0.92f) }
    val density = LocalDensity.current
    val image = remember(bitmap) { bitmap.asImageBitmap() }

    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(Modifier.fillMaxSize().padding(16.dp)) {
                Text(
                    text = stringResource(R.string.custom_artwork),
                    style = MaterialTheme.typography.titleLarge,
                )
                BoxWithConstraints(
                    Modifier.fillMaxWidth().weight(1f).padding(top = 16.dp, bottom = 72.dp),
                ) {
                    val stageW = with(density) { maxWidth.toPx() }
                    val stageH = with(density) { maxHeight.toPx() }
                    val fitScale = max(stageW / bitmap.width, stageH / bitmap.height)
                    val scale = fitScale * zoom
                    val drawnW = bitmap.width * scale
                    val drawnH = bitmap.height * scale
                    // Keep the photo covering the whole crop frame.
                    fun clampOffsets() {
                        val minX = frameRight * stageW - drawnW
                        val maxX = frameLeft * stageW
                        val minY = frameBottom * stageH - drawnH
                        val maxY = frameTop * stageH
                        offsetX = if (minX <= maxX) offsetX.coerceIn(minX, maxX)
                        else (minX + maxX) / 2f
                        offsetY = if (minY <= maxY) offsetY.coerceIn(minY, maxY)
                        else (minY + maxY) / 2f
                    }
                    val baseX = (stageW - drawnW) / 2f
                    val baseY = (stageH - drawnH) / 2f

                    Canvas(
                        Modifier
                            .fillMaxSize()
                            .background(Color.Black)
                            .pointerInput(bitmap, stageW, stageH) {
                                detectTransformGestures { _, pan, zoomChange, _ ->
                                    zoom = (zoom * zoomChange).coerceIn(1f, 6f)
                                    offsetX += pan.x
                                    offsetY += pan.y
                                    clampOffsets()
                                }
                            },
                    ) {
                        drawImage(
                            image = image,
                            dstOffset = IntOffset(
                                (baseX + offsetX).roundToInt(),
                                (baseY + offsetY).roundToInt(),
                            ),
                            dstSize = IntSize(
                                drawnW.roundToInt().coerceAtLeast(1),
                                drawnH.roundToInt().coerceAtLeast(1),
                            ),
                            filterQuality = FilterQuality.High,
                        )
                    }
                    // Crop frame outline.
                    Box(
                        Modifier
                            .offset(
                                x = with(density) { (frameLeft * stageW).toDp() },
                                y = with(density) { (frameTop * stageH).toDp() },
                            )
                            .size(
                                width = with(density) { ((frameRight - frameLeft) * stageW).toDp() },
                                height = with(density) { ((frameBottom - frameTop) * stageH).toDp() },
                            )
                            .border(2.dp, Color.White),
                    )
                    // Corner handles: free aspect resize, minimum 15% each side.
                    val corners = listOf(
                        Triple(frameLeft, frameTop, 0),
                        Triple(frameRight, frameTop, 1),
                        Triple(frameLeft, frameBottom, 2),
                        Triple(frameRight, frameBottom, 3),
                    )
                    corners.forEach { (fx, fy, index) ->
                        Box(
                            Modifier
                                .offset(
                                    x = with(density) { (fx * stageW).toDp() } - 18.dp,
                                    y = with(density) { (fy * stageH).toDp() } - 18.dp,
                                )
                                .size(36.dp)
                                .background(Color.White, CircleShape)
                                .border(2.dp, Color.Black.copy(alpha = 0.35f), CircleShape)
                                .pointerInput(index, stageW, stageH) {
                                    detectDragGestures { change, drag ->
                                        change.consume()
                                        val dx = drag.x / stageW
                                        val dy = drag.y / stageH
                                        when (index) {
                                            0 -> {
                                                frameLeft = (frameLeft + dx)
                                                    .coerceIn(0f, frameRight - 0.15f)
                                                frameTop = (frameTop + dy)
                                                    .coerceIn(0f, frameBottom - 0.15f)
                                            }
                                            1 -> {
                                                frameRight = (frameRight + dx)
                                                    .coerceIn(frameLeft + 0.15f, 1f)
                                                frameTop = (frameTop + dy)
                                                    .coerceIn(0f, frameBottom - 0.15f)
                                            }
                                            2 -> {
                                                frameLeft = (frameLeft + dx)
                                                    .coerceIn(0f, frameRight - 0.15f)
                                                frameBottom = (frameBottom + dy)
                                                    .coerceIn(frameTop + 0.15f, 1f)
                                            }
                                            else -> {
                                                frameRight = (frameRight + dx)
                                                    .coerceIn(frameLeft + 0.15f, 1f)
                                                frameBottom = (frameBottom + dy)
                                                    .coerceIn(frameTop + 0.15f, 1f)
                                            }
                                        }
                                        clampOffsets()
                                    }
                                },
                        )
                    }

                    // Save is wired below through the captured stage geometry.
                    CropSaveBar(
                        onCancel = onCancel,
                        onSave = {
                            val srcLeft = ((frameLeft * stageW - baseX - offsetX) / scale)
                                .roundToInt().coerceIn(0, bitmap.width - 1)
                            val srcTop = ((frameTop * stageH - baseY - offsetY) / scale)
                                .roundToInt().coerceIn(0, bitmap.height - 1)
                            val srcRight = ((frameRight * stageW - baseX - offsetX) / scale)
                                .roundToInt().coerceIn(srcLeft + 1, bitmap.width)
                            val srcBottom = ((frameBottom * stageH - baseY - offsetY) / scale)
                                .roundToInt().coerceIn(srcTop + 1, bitmap.height)
                            val cropped = Bitmap.createBitmap(
                                bitmap,
                                srcLeft,
                                srcTop,
                                srcRight - srcLeft,
                                srcBottom - srcTop,
                            )
                            val longest = max(cropped.width, cropped.height)
                            val saved = if (longest > 1600) {
                                val ratio = 1600f / longest
                                Bitmap.createScaledBitmap(
                                    cropped,
                                    max(1, (cropped.width * ratio).roundToInt()),
                                    max(1, (cropped.height * ratio).roundToInt()),
                                    true,
                                )
                            } else {
                                cropped
                            }
                            onSave(saved)
                        },
                        modifier = Modifier.align(Alignment.BottomCenter).offset(y = 64.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun CropSaveBar(
    onCancel: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(top = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onCancel) {
            Text(stringResource(R.string.cancel))
        }
        Button(onClick = onSave) {
            Text(stringResource(R.string.save))
        }
    }
}

/** Decodes a picked image down to a sane size for the crop stage. */
internal fun decodeCustomArtwork(
    context: android.content.Context,
    uri: android.net.Uri,
): Bitmap? {
    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use {
        android.graphics.BitmapFactory.decodeStream(it, null, bounds)
    }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 2048) sample *= 2
    val options = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
    return context.contentResolver.openInputStream(uri)?.use {
        android.graphics.BitmapFactory.decodeStream(it, null, options)
    }
}

internal fun saveCustomArtwork(context: android.content.Context, bitmap: Bitmap): String? =
    runCatching {
        val target = java.io.File(context.filesDir, "custom_artwork.img")
        target.outputStream().use { output ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 92, output)
        }
        target.absolutePath
    }.getOrNull()
