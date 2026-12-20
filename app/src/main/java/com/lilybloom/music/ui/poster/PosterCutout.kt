package com.lilybloom.music.ui.poster

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import java.util.ArrayDeque
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * The user's photo or video, read on device, and the person cut out of it.
 *
 * The cut-out is ML Kit subject segmentation: the model runs on the phone,
 * delivered as an unbundled Google Play services module (about 200 KB of
 * library; the model itself downloads through Play services). It is the same
 * Play services family the app already links for Cast, Wear and sign-in, and
 * it is credited in NOTICE.md. Nothing about the photo leaves the device.
 *
 * Where Play services or the model is unavailable, a plain edge flood-fill
 * stands in: it removes the background colour that touches the frame's edges
 * and feathers the boundary. It is honestly weaker than the model, and when
 * even that finds no clear subject the original photo is used as it is.
 */

/**
 * Longest side a picked main photo is decoded to. The cut-out model and
 * the flood-fill both walk every pixel, so the main photo keeps a high
 * but bounded side; a background photo is only ever drawn, so it keeps
 * more of the original (below).
 */
internal const val MAX_PHOTO_SIDE = 3072

/**
 * Longest side an uploaded background photo is decoded to. A background
 * fills the whole exported frame and is cropped by the cover fit, so it
 * is held close to the original resolution: a 1080-wide story export
 * crops a tall slice out of it, and a small decode would be stretched
 * back up over that slice and read as soft, banded, eight-bit colour.
 * The bound is a performance guard, not a quality step-down — together
 * with the pixel budget below it caps the held bitmap near 64 MB in the
 * worst case while ordinary phone photos pass through untouched.
 */
internal const val MAX_BACKGROUND_PHOTO_SIDE = 4096

/** Held-pixel budget for any picked photo, whatever its shape. */
private const val MAX_PHOTO_PIXELS = 16_000_000L

/**
 * Decodes [uri] upright (EXIF orientation applied, flips included),
 * bounded to [maxSide] and the pixel budget. The decode is full colour
 * depth (ARGB_8888, never a 565 or alpha-only step-down) and unscaled by
 * density, so what is held is the photo as picked; when a bound does
 * bite, the shrink steps down by halves before the final size, which
 * keeps edges and gradients clean instead of aliasing them in one jump.
 * The same held bitmap backs the preview and the export.
 */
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
            // The largest size the bounds allow: the side bound and the
            // pixel budget, whichever bites first, aspect untouched.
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
            // Sample by powers of two only while the sampled decode still
            // stands at or above the target, so the decoder never throws
            // away resolution the target would have kept.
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
            // Bounds were read unrotated; a quarter turn swaps the target.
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

/**
 * Shrinks [source] to fit [targetW] by [targetH] in halving steps before
 * the final size. One bilinear jump from a large photo aliases edges and
 * bands gradients; stepping down keeps the result sharp and full-toned.
 */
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
        // Keep the source aspect: the target was derived from it, so this
        // only trims the decoder's sampling remainder.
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

/**
 * The person in [photo] with the background removed, trimmed to their bounds,
 * or null when no subject could be separated. ML Kit first, flood-fill second.
 */
internal suspend fun cutOutPerson(photo: Bitmap): Bitmap? {
    val fromModel = runCatching { mlKitCutout(photo) }.getOrNull()
    if (fromModel != null && hasSubject(fromModel)) return trimTransparent(fromModel)
    val fromFlood = withContext(Dispatchers.Default) {
        runCatching { floodFillCutout(photo) }.getOrNull()
    }
    return if (fromFlood != null && hasSubject(fromFlood)) trimTransparent(fromFlood) else null
}

/** A cut-out counts only if a real share of the frame survived as subject. */
private fun hasSubject(bitmap: Bitmap): Boolean {
    val stepX = (bitmap.width / 64).coerceAtLeast(1)
    val stepY = (bitmap.height / 64).coerceAtLeast(1)
    var seen = 0
    var kept = 0
    var y = 0
    while (y < bitmap.height) {
        var x = 0
        while (x < bitmap.width) {
            seen++
            if (Color.alpha(bitmap.getPixel(x, y)) > 128) kept++
            x += stepX
        }
        y += stepY
    }
    if (seen == 0) return false
    val share = kept.toFloat() / seen
    return share in 0.02f..0.97f
}

private suspend fun mlKitCutout(photo: Bitmap): Bitmap? {
    val options = SubjectSegmenterOptions.Builder()
        .enableForegroundBitmap()
        .build()
    val segmenter = SubjectSegmentation.getClient(options)
    return try {
        suspendCancellableCoroutine { continuation ->
            segmenter.process(InputImage.fromBitmap(photo, 0))
                .addOnSuccessListener { result ->
                    if (continuation.isActive) continuation.resume(result.foregroundBitmap)
                }
                .addOnFailureListener {
                    if (continuation.isActive) continuation.resume(null)
                }
        }
    } finally {
        runCatching { segmenter.close() }
    }
}

/**
 * The fallback: flood-fill inwards from the frame's edges through pixels
 * close to the edge colours, then feather what is left. Works on the plain
 * backgrounds phone portraits usually have; busy scenes keep their photo.
 */
private fun floodFillCutout(photo: Bitmap): Bitmap? {
    val width = photo.width
    val height = photo.height
    if (width < 8 || height < 8) return null
    val pixels = IntArray(width * height)
    photo.getPixels(pixels, 0, width, 0, 0, width, height)

    // The background's colours, sampled around the border.
    val seeds = mutableListOf<Int>()
    val step = maxOf(1, minOf(width, height) / 24)
    var x = 0
    while (x < width) {
        seeds += pixels[x]
        seeds += pixels[(height - 1) * width + x]
        x += step
    }
    var y = 0
    while (y < height) {
        seeds += pixels[y * width]
        seeds += pixels[y * width + width - 1]
        y += step
    }

    fun distance(a: Int, b: Int): Float {
        val dr = Color.red(a) - Color.red(b)
        val dg = Color.green(a) - Color.green(b)
        val db = Color.blue(a) - Color.blue(b)
        return sqrt((dr * dr + dg * dg + db * db).toFloat())
    }

    val threshold = 42f
    val background = BooleanArray(width * height)
    val queue = ArrayDeque<Int>()
    fun offer(index: Int) {
        if (background[index]) return
        val colour = pixels[index]
        if (seeds.any { distance(colour, it) < threshold }) {
            background[index] = true
            queue.add(index)
        }
    }
    for (i in 0 until width) {
        offer(i)
        offer((height - 1) * width + i)
    }
    for (i in 0 until height) {
        offer(i * width)
        offer(i * width + width - 1)
    }
    while (!queue.isEmpty()) {
        val index = queue.removeFirst()
        val px = index % width
        val py = index / width
        if (px > 0) offer(index - 1)
        if (px < width - 1) offer(index + 1)
        if (py > 0) offer(index - width)
        if (py < height - 1) offer(index + width)
    }

    val out = IntArray(width * height)
    for (i in pixels.indices) {
        out[i] = if (background[i]) {
            Color.TRANSPARENT
        } else {
            // Feather: pixels near a background colour fade by their distance.
            val nearest = seeds.minOfOrNull { distance(pixels[i], it) } ?: threshold
            val alpha = ((nearest - threshold * 0.55f) / (threshold * 0.9f) * 255f)
                .roundToInt().coerceIn(0, 255)
            Color.argb(alpha, Color.red(pixels[i]), Color.green(pixels[i]), Color.blue(pixels[i]))
        }
    }
    return Bitmap.createBitmap(out, width, height, Bitmap.Config.ARGB_8888)
}
