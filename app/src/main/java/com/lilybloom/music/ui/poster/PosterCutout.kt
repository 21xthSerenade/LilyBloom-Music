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

/** One separated subject: the cut-out [person], trimmed to their bounds, and [bounds]. */
internal data class PosterSubjectCutout(
    val person: Bitmap,
    val bounds: PosterSubjectBounds,
    val background: Bitmap? = null,
)

/** The person in [photo] with the background removed, trimmed to their bounds. */
internal suspend fun cutOutPerson(
    photo: Bitmap,
    backgroundCleaner: (suspend (Bitmap, Bitmap) -> Bitmap?)? = null,
    precomputedSubject: Bitmap? = null,
): PosterSubjectCutout? {
    // Glass Stage passes the ormbg subject; ML Kit stays the fallback.
    val fromModel = precomputedSubject?.takeIf {
        it.width == photo.width && it.height == photo.height
    } ?: runCatching { mlKitCutout(photo) }.getOrNull()
    val separated = when {
        fromModel != null && hasSubject(fromModel) -> fromModel
        else -> withContext(Dispatchers.Default) {
            runCatching { floodFillCutout(photo) }.getOrNull()
        }?.takeIf { hasSubject(it) }
    } ?: return null
    return withContext(Dispatchers.Default) {
        val exact = runCatching {
            subjectColoursFromPhoto(photo, separated)
        }.getOrDefault(separated)
        val trimmed = trimToSubject(exact)
        val cleaned = try {
            backgroundCleaner?.invoke(photo, separated)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            null
        }
        trimmed.copy(
            background = cleaned
                ?: runCatching { cleanBackground(photo, separated) }.getOrNull(),
        )
    }
}

/** [separated] with photo colours, mask eroded and feathered inward so no halo. */
private fun subjectColoursFromPhoto(photo: Bitmap, separated: Bitmap): Bitmap {
    if (separated.width != photo.width || separated.height != photo.height) {
        return separated
    }
    val width = photo.width
    val height = photo.height
    val photoPixels = IntArray(width * height)
    val subjectPixels = IntArray(width * height)
    photo.getPixels(photoPixels, 0, width, 0, 0, width, height)
    separated.getPixels(subjectPixels, 0, width, 0, 0, width, height)
    // Alpha in place, result in place: two fewer full-frame arrays.
    for (i in subjectPixels.indices) {
        subjectPixels[i] = Color.alpha(subjectPixels[i])
    }
    val radius = (minOf(width, height) / 400).coerceIn(2, 6)
    val blurred = boxBlurAlpha(subjectPixels, width, height, radius)
    for (i in subjectPixels.indices) {
        // Erode: edge alpha only survives where the neighbourhood is solid.
        val inner = ((blurred[i] - 32) * 255 / 191).coerceIn(0, 255)
        val a = minOf(subjectPixels[i], inner)
        subjectPixels[i] = if (a == 0) {
            Color.TRANSPARENT
        } else {
            Color.argb(a, Color.red(photoPixels[i]),
                Color.green(photoPixels[i]), Color.blue(photoPixels[i]))
        }
    }
    return Bitmap.createBitmap(subjectPixels, width, height, Bitmap.Config.ARGB_8888)
}

/** Trims fully transparent borders, so the person fills their own frame. */
private fun trimToSubject(source: Bitmap): PosterSubjectCutout {
    val width = source.width
    val height = source.height
    var left = width
    var right = -1
    var top = height
    var bottom = -1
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
internal fun hasSubject(bitmap: Bitmap): Boolean {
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

/** The fallback: flood-fill inwards from the frame's edges through pixels close to the. */
private fun floodFillCutout(photo: Bitmap): Bitmap? {
    val width = photo.width
    val height = photo.height
    if (width < 8 || height < 8) return null
    val pixels = IntArray(width * height)
    photo.getPixels(pixels, 0, width, 0, 0, width, height)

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
            val nearest = seeds.minOfOrNull { distance(pixels[i], it) } ?: threshold
            val alpha = ((nearest - threshold * 0.55f) / (threshold * 0.9f) * 255f)
                .roundToInt().coerceIn(0, 255)
            Color.argb(alpha, Color.red(pixels[i]), Color.green(pixels[i]), Color.blue(pixels[i]))
        }
    }
    return Bitmap.createBitmap(out, width, height, Bitmap.Config.ARGB_8888)
}

/** The cut-out subject blended into whatever stands behind them. */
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

/** One pixel's alpha after the blend feather. */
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

/** The photo with the subject removed: subject pixels are filled from the
 * surrounding background, edges feathered, so depth layers never double. */
private fun cleanBackground(photo: Bitmap, subject: Bitmap): Bitmap? {
    if (subject.width != photo.width || subject.height != photo.height) return null
    val width = photo.width
    val height = photo.height
    val pixels = IntArray(width * height)
    photo.getPixels(pixels, 0, width, 0, 0, width, height)
    val alpha = IntArray(width * height)
    subject.getPixels(alpha, 0, width, 0, 0, width, height)
    for (i in alpha.indices) alpha[i] = Color.alpha(alpha[i])
    val dilateRadius = (minOf(width, height) / 55).coerceIn(10, 48)
    val dilated = boxBlurAlpha(alpha, width, height, dilateRadius)

    // Push-pull fill on a coarse grid of background-only averages.
    val cell = 8
    val gridW = (width + cell - 1) / cell
    val gridH = (height + cell - 1) / cell
    val sums = LongArray(gridW * gridH * 3)
    val counts = IntArray(gridW * gridH)
    for (y in 0 until height) {
        val row = y * width
        val gridRow = (y / cell) * gridW
        for (x in 0 until width) {
            // Alpha at or below the noise floor is background, not
            // subject: excluding it starved the fill grid and the
            // push-pull average then greyed the whole sky.
            if (alpha[row + x] > 32 || dilated[row + x] > 32) continue
            val g = gridRow + x / cell
            val colour = pixels[row + x]
            sums[g * 3] += Color.red(colour)
            sums[g * 3 + 1] += Color.green(colour)
            sums[g * 3 + 2] += Color.blue(colour)
            counts[g]++
        }
    }
    val filled = BooleanArray(gridW * gridH) { counts[it] > 0 }
    var remaining = filled.count { !it }
    var guard = 0
    while (remaining > 0 && guard++ < gridW + gridH) {
        val next = filled.copyOf()
        for (gy in 0 until gridH) {
            for (gx in 0 until gridW) {
                val g = gy * gridW + gx
                if (filled[g]) continue
                var r = 0L; var gg = 0L; var b = 0L; var n = 0
                for ((dx, dy) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
                    val nx = gx + dx; val ny = gy + dy
                    if (nx !in 0 until gridW || ny !in 0 until gridH) continue
                    val ng = ny * gridW + nx
                    if (!filled[ng] || counts[ng] == 0) continue
                    r += sums[ng * 3] / counts[ng]
                    gg += sums[ng * 3 + 1] / counts[ng]
                    b += sums[ng * 3 + 2] / counts[ng]
                    n++
                }
                if (n > 0) {
                    sums[g * 3] = r / n; sums[g * 3 + 1] = gg / n; sums[g * 3 + 2] = b / n
                    counts[g] = 1
                    next[g] = true
                    remaining--
                }
            }
        }
        next.copyInto(filled)
    }
    val coarse = Bitmap.createBitmap(gridW, gridH, Bitmap.Config.ARGB_8888)
    val coarsePixels = IntArray(gridW * gridH) { g ->
        if (counts[g] == 0) Color.BLACK else Color.rgb(
            (sums[g * 3] / counts[g]).toInt().coerceIn(0, 255),
            (sums[g * 3 + 1] / counts[g]).toInt().coerceIn(0, 255),
            (sums[g * 3 + 2] / counts[g]).toInt().coerceIn(0, 255),
        )
    }
    coarse.setPixels(coarsePixels, 0, gridW, 0, 0, gridW, gridH)
    // Smooth the coarse fill through a downscale round trip: bilinear
    // straight from the 8px grid left a kink at every cell edge, which
    // read as tile texture across flat sky.
    val softened = Bitmap.createScaledBitmap(
        coarse,
        (gridW / 4).coerceAtLeast(1),
        (gridH / 4).coerceAtLeast(1),
        true,
    )
    val fill = Bitmap.createScaledBitmap(softened, width, height, true)
    if (softened !== coarse && softened !== fill) softened.recycle()
    if (coarse !== fill) coarse.recycle()
    val fillPixels = IntArray(width * height)
    fill.getPixels(fillPixels, 0, width, 0, 0, width, height)

    for (i in pixels.indices) {
        // Dilated mask fully replaces subject pixels; only a thin outer
        // band blends, so no residual subject colour survives. The
        // blend starts above the alpha noise floor: starting at zero
        // let faint background noise tint the fill across clean sky,
        // which is the grey texture the phone showed and the VM (clean
        // alpha, MI-GAN succeeding) never did.
        val raw = ((dilated[i] - 32) / 48f).coerceIn(0f, 1f)
        val t = raw * raw * (3f - 2f * raw)
        if (t <= 0f) continue
        val from = pixels[i]
        val to = fillPixels[i]
        fun channel(a: Int, b: Int): Int =
            (a + (b - a) * t).roundToInt().coerceIn(0, 255)
        pixels[i] = Color.rgb(
            channel(Color.red(from), Color.red(to)),
            channel(Color.green(from), Color.green(to)),
            channel(Color.blue(from), Color.blue(to)),
        )
    }
    return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
}
