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

/** Longest side a picked photo is decoded to: plenty for a 1080p poster. */
private const val MAX_PHOTO_SIDE = 2048

/** Decodes [uri] upright (EXIF rotation applied), bounded to [MAX_PHOTO_SIDE]. */
internal suspend fun loadPosterPhoto(context: Context, uri: Uri): Bitmap? =
    withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_PHOTO_SIDE) {
                sample *= 2
            }
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            var bitmap = resolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, options)
            } ?: return@runCatching null
            val rotation = resolver.openInputStream(uri)?.use { stream ->
                when (ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
            if (rotation != 0f) {
                val matrix = Matrix().apply { postRotate(rotation) }
                bitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            }
            if (maxOf(bitmap.width, bitmap.height) > MAX_PHOTO_SIDE) {
                val scale = MAX_PHOTO_SIDE.toFloat() / maxOf(bitmap.width, bitmap.height)
                bitmap = Bitmap.createScaledBitmap(
                    bitmap,
                    (bitmap.width * scale).roundToInt().coerceAtLeast(1),
                    (bitmap.height * scale).roundToInt().coerceAtLeast(1),
                    true,
                )
            }
            bitmap
        }.getOrNull()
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
