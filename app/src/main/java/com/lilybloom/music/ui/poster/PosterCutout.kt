package com.lilybloom.music.ui.poster

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The user's photo or video, read on device, and the person cut out of it. */

/** Longest side a picked main photo is decoded to. */
internal const val MAX_PHOTO_SIDE = 3072

/** Longest side an uploaded background photo is decoded to. A background fills the whole exported
 * frame and is cropped by the cover fit, so it is held close to the original resolution: a
 * 1080-wide story export crops a tall slice out of it. */
internal const val MAX_BACKGROUND_PHOTO_SIDE = 4096

/** Held-pixel budget for any picked photo, whatever its shape. */
private const val MAX_PHOTO_PIXELS = 16_000_000L

/** Decodes [uri] upright (EXIF orientation applied, flips included). */
internal suspend fun loadPosterPhoto(
    context: Context,
    uri: Uri,
    maxSide: Int = MAX_PHOTO_SIDE,
): Bitmap? =
    withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            var targetW = bounds.outWidth
            var targetH = bounds.outHeight
            val sideScale = maxSide.toFloat() / maxOf(targetW, targetH)
            if (sideScale < 1f) {
                targetW = (targetW * sideScale).roundToInt().coerceAtLeast(1)
                targetH = (targetH * sideScale).roundToInt().coerceAtLeast(1)
            }
            val pixels = targetW.toLong() * targetH.toLong()
            if (pixels > MAX_PHOTO_PIXELS) {
                val budgetScale = sqrt(MAX_PHOTO_PIXELS.toDouble() / pixels).toFloat()
                targetW = (targetW * budgetScale).roundToInt().coerceAtLeast(1)
                targetH = (targetH * budgetScale).roundToInt().coerceAtLeast(1)
            }
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= targetW &&
                bounds.outHeight / (sample * 2) >= targetH
            ) {
                sample *= 2
            }
            val options = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inScaled = false
            }
            var bitmap = resolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, options)
            } ?: return@runCatching null
            val orientation = resolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
            val matrix = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> {
                    matrix.postRotate(90f)
                    matrix.postScale(-1f, 1f)
                }
                ExifInterface.ORIENTATION_TRANSVERSE -> {
                    matrix.postRotate(270f)
                    matrix.postScale(-1f, 1f)
                }
            }
            if (!matrix.isIdentity) {
                val upright = Bitmap.createBitmap(
                    bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true,
                )
                if (upright !== bitmap) bitmap = upright
            }
            val turned = orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
                orientation == ExifInterface.ORIENTATION_ROTATE_270 ||
                orientation == ExifInterface.ORIENTATION_TRANSPOSE ||
                orientation == ExifInterface.ORIENTATION_TRANSVERSE
            val finalW = if (turned) targetH else targetW
            val finalH = if (turned) targetW else targetH
            if (bitmap.width > finalW || bitmap.height > finalH) {
                bitmap = scaleDownCleanly(bitmap, finalW, finalH)
            }
            bitmap
        }.getOrNull()
    }

/** Shrinks [source] to fit [targetW] by [targetH] in halving steps before the final size. */
private fun scaleDownCleanly(source: Bitmap, targetW: Int, targetH: Int): Bitmap {
    var bitmap = source
    while (bitmap.width > targetW * 2 && bitmap.height > targetH * 2) {
        bitmap = Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width / 2).coerceAtLeast(1),
            (bitmap.height / 2).coerceAtLeast(1),
            true,
        )
    }
    if (bitmap.width != targetW || bitmap.height != targetH) {
        val scale = minOf(
            targetW.toFloat() / bitmap.width,
            targetH.toFloat() / bitmap.height,
        )
        if (scale < 1f) {
            bitmap = Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).roundToInt().coerceAtLeast(1),
                (bitmap.height * scale).roundToInt().coerceAtLeast(1),
                true,
            )
        }
    }
    return bitmap
}

/** A picked video's first frame and length, for the preview and the export. */
internal data class PosterVideoInfo(val frame: Bitmap?, val durationMs: Long)

internal suspend fun loadPosterVideo(context: Context, uri: Uri): PosterVideoInfo =
    withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val duration = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val frame = runCatching {
                retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }.getOrNull()
            PosterVideoInfo(frame, duration)
        } catch (e: Exception) {
            PosterVideoInfo(null, 0L)
        } finally {
            runCatching { retriever.release() }
        }
    }

