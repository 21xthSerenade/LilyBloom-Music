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
 * One separated subject: the cut-out [person], trimmed to their bounds,
 * and [bounds], where those bounds stand inside the original photo.
 * The bounds are what let the split-layer poster draw the subject back
 * into the photo at exactly its own place; without them the trimmed
 * cut-out could only stand wherever the editor put it.
 */
internal data class PosterSubjectCutout(
    val person: Bitmap,
    val bounds: PosterSubjectBounds,
)

/**
 * The person in [photo] with the background removed, trimmed to their bounds,
 * or null when no subject could be separated. ML Kit first, flood-fill second.
 */
internal suspend fun cutOutPerson(photo: Bitmap): PosterSubjectCutout? {
    val fromModel = runCatching { mlKitCutout(photo) }.getOrNull()
    val separated = when {
        fromModel != null && hasSubject(fromModel) -> fromModel
        else -> withContext(Dispatchers.Default) {
            runCatching { floodFillCutout(photo) }.getOrNull()
        }?.takeIf { hasSubject(it) }
    } ?: return null
    // The subject's colours are the photo's own, taken back from it
    // under the separation's alpha, so laying the subject over the
    // photo again rebuilds the photo exactly, feathered edge and all,
    // instead of showing whatever the model's foreground bitmap did
    // to the edge colours on its way through. The walk is a full frame
    // of pixels, so it runs off the caller's thread.
    return withContext(Dispatchers.Default) {
        val exact = runCatching {
            subjectColoursFromPhoto(photo, separated)
        }.getOrDefault(separated)
        trimToSubject(exact)
    }
}

/**
 * [separated] with its colours replaced by [photo]'s under the same
 * alpha, pixel for pixel. Only when the separation stands at the
 * photo's own size, as both the model and the flood-fill leave it; a
 * separation at any other size is returned as it came, since its
 * colours cannot be matched to the photo's without resampling one of
 * them and inventing the very edge this exists to keep exact.
 */
private fun subjectColoursFromPhoto(photo: Bitmap, separated: Bitmap): Bitmap {
    if (separated.width != photo.width || separated.height != photo.height) {
        return separated
    }
    val width = photo.width
    val height = photo.height
    val exact = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    // In strips of rows, never whole-frame pixel arrays: at the held
    // photo's largest size one such array is tens of megabytes, and
    // the photo and the separation are already standing beside it.
    val stripRows = 256
    val photoPixels = IntArray(width * stripRows)
    val subjectPixels = IntArray(width * stripRows)
    var top = 0
    while (top < height) {
        val rows = minOf(stripRows, height - top)
        photo.getPixels(photoPixels, 0, width, 0, top, width, rows)
        separated.getPixels(subjectPixels, 0, width, 0, top, width, rows)
        for (i in 0 until width * rows) {
            val alpha = Color.alpha(subjectPixels[i])
            subjectPixels[i] = if (alpha == 0) {
                Color.TRANSPARENT
            } else {
                Color.argb(
                    alpha,
                    Color.red(photoPixels[i]),
                    Color.green(photoPixels[i]),
                    Color.blue(photoPixels[i]),
                )
            }
        }
        exact.setPixels(subjectPixels, 0, width, 0, top, width, rows)
        top += rows
    }
    return exact
}

/**
 * Trims fully transparent borders, so the person fills their own frame,
 * and reports where that frame stands inside the untrimmed separation
 * as shares of its size. The pad keeps a breath of feathered edge
 * inside the frame instead of clipping it at the trim.
 */
private fun trimToSubject(source: Bitmap): PosterSubjectCutout {
    val width = source.width
    val height = source.height
    var left = width
    var right = -1
    var top = height
    var bottom = -1
    // In strips of rows, for the same reason as the colour walk above.
    val stripRows = 256
    val pixels = IntArray(width * stripRows)
    var stripTop = 0
    while (stripTop < height) {
        val rows = minOf(stripRows, height - stripTop)
        source.getPixels(pixels, 0, width, 0, stripTop, width, rows)
        for (y in 0 until rows) {
            for (x in 0 until width) {
                if (Color.alpha(pixels[y * width + x]) > 12) {
                    if (x < left) left = x
                    if (x > right) right = x
                    if (stripTop + y < top) top = stripTop + y
                    if (stripTop + y > bottom) bottom = stripTop + y
                }
            }
        }
        stripTop += rows
    }
    if (right < left || bottom < top) {
        return PosterSubjectCutout(
            source,
            PosterSubjectBounds(0f, 0f, 1f, 1f),
        )
    }
    val pad = 4
    left = (left - pad).coerceAtLeast(0)
    top = (top - pad).coerceAtLeast(0)
    right = (right + pad).coerceAtMost(width - 1)
    bottom = (bottom + pad).coerceAtMost(height - 1)
    return PosterSubjectCutout(
        person = Bitmap.createBitmap(
            source, left, top, right - left + 1, bottom - top + 1,
        ),
        bounds = PosterSubjectBounds(
            left = left.toFloat() / width,
            top = top.toFloat() / height,
            right = (right + 1).toFloat() / width,
            bottom = (bottom + 1).toFloat() / height,
        ),
    )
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

/**
 * The cut-out subject blended into whatever stands behind them: the
 * silhouette edge feathers inward and the subject takes a touch of the
 * background's own light, so they sit in the scene instead of reading
 * as a sticker pasted over it. Optional and off by default in the
 * design; the crisp cut-out is untouched when it is off, and removing
 * or restoring the background and any custom background behave exactly
 * as before either way. [tint] is the light the subject borrows, the
 * renderer's accent from the sleeve palette.
 *
 * The feather multiplies each pixel's alpha by its blurred neighbourhood
 * alpha: deep inside the subject the blur is full and nothing changes,
 * while the band near the edge fades smoothly into the background.
 * Colour mixing is kept small so skin and clothes stay themselves.
 */
internal fun blendSubjectIntoBackground(person: Bitmap, amount: Float, tint: Int): Bitmap {
    val strength = amount.coerceIn(0f, 1f)
    if (strength <= 0f) return person
    val width = person.width
    val height = person.height
    if (width < 4 || height < 4) return person
    val pixels = IntArray(width * height)
    person.getPixels(pixels, 0, width, 0, 0, width, height)
    val alpha = IntArray(pixels.size) { Color.alpha(pixels[it]) }
    // The feather band rides on the subject's own size, so the preview
    // copy and the export copy blend by the same share of the person.
    val radius = (minOf(width, height) * (0.004f + 0.010f * strength))
        .roundToInt().coerceIn(2, 32)
    val blurred = boxBlurAlpha(alpha, width, height, radius)
    val tintR = Color.red(tint)
    val tintG = Color.green(tint)
    val tintB = Color.blue(tint)
    val out = IntArray(pixels.size)
    for (i in pixels.indices) {
        val a = alpha[i]
        if (a == 0) {
            out[i] = Color.TRANSPARENT
            continue
        }
        val feathered = featheredAlpha(a, blurred[i], strength)
        if (feathered == 0) {
            out[i] = Color.TRANSPARENT
            continue
        }
        val colour = pixels[i]
        // Ambient light: a small pull toward the background tint over
        // the whole subject, a little more at the edge where the
        // background's light wraps around them.
        val edge = 1f - blurred[i] / 255f
        val mix = (0.05f + 0.10f * edge) * strength
        fun channel(value: Int, target: Int): Int =
            (value + (target - value) * mix).roundToInt().coerceIn(0, 255)
        out[i] = Color.argb(
            feathered,
            channel(Color.red(colour), tintR),
            channel(Color.green(colour), tintG),
            channel(Color.blue(colour), tintB),
        )
    }
    return Bitmap.createBitmap(out, width, height, Bitmap.Config.ARGB_8888)
}

/**
 * One pixel's alpha after the blend feather: its own alpha scaled by
 * the blurred neighbourhood alpha, raised a little past linear as the
 * strength grows so a full blend really melts the edge. A pixel deep
 * inside the subject (blurred alpha full) keeps its alpha exactly.
 */
internal fun featheredAlpha(alpha: Int, blurredAlpha: Int, amount: Float): Int {
    if (alpha <= 0) return 0
    val neighbourhood = (blurredAlpha.coerceIn(0, 255) / 255f)
    val exponent = 0.7f + 0.9f * amount.coerceIn(0f, 1f)
    val scaled = alpha * Math.pow(neighbourhood.toDouble(), exponent.toDouble()).toFloat()
    return scaled.roundToInt().coerceIn(0, 255)
}

/** Separable box blur over an alpha plane, sliding window, edge clamped. */
private fun boxBlurAlpha(alpha: IntArray, width: Int, height: Int, radius: Int): IntArray {
    if (radius <= 0) return alpha.copyOf()
    val horizontal = IntArray(alpha.size)
    val window = radius * 2 + 1
    for (y in 0 until height) {
        val row = y * width
        var sum = 0
        for (x in -radius..radius) {
            sum += alpha[row + x.coerceIn(0, width - 1)]
        }
        for (x in 0 until width) {
            horizontal[row + x] = sum / window
            val leaving = alpha[row + (x - radius).coerceIn(0, width - 1)]
            val entering = alpha[row + (x + radius + 1).coerceIn(0, width - 1)]
            sum += entering - leaving
        }
    }
    val out = IntArray(alpha.size)
    for (x in 0 until width) {
        var sum = 0
        for (y in -radius..radius) {
            sum += horizontal[y.coerceIn(0, height - 1) * width + x]
        }
        for (y in 0 until height) {
            out[y * width + x] = sum / window
            val leaving = horizontal[(y - radius).coerceIn(0, height - 1) * width + x]
            val entering = horizontal[(y + radius + 1).coerceIn(0, height - 1) * width + x]
            sum += entering - leaving
        }
    }
    return out
}
