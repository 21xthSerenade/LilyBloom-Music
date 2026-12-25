package com.lilybloom.music.ui.poster

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.CompiledModel
import com.google.android.gms.litert.LiteRt
import com.google.android.gms.litert.LiteRtDsl.initializationOptions
import com.google.android.gms.tasks.Tasks
import com.lilybloom.music.data.Http
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Request

/**
 * MI-GAN 512 Places2 LiteRT fp16, Picsart AI Research, MIT.
 * Model is downloaded once and verified before use.
 */
internal object MiGanInpainter {
    const val MODEL_BYTES = 16_312_640L
    private const val MODEL_SHA256 =
        "ef53f8dca69e5ce29629441128322c4d9a0a527b2a043703e0ab497f2463c25f"
    private const val MODEL_URL =
        "https://huggingface.co/litert-community/MI-GAN-512-Places2-LiteRT/resolve/" +
            "179a35d8e8a518f6253f9c42fc9b412c6438cf7c/migan_fp16.tflite?download=true"
    private const val SIZE = 512

    @Volatile
    private var verifiedSignature: String? = null

    @Volatile
    private var sessionDisabled = false

    private val workMutex = Mutex()

    fun isSessionDisabled(): Boolean = sessionDisabled

    private fun noteFailure(e: Throwable) {
        var cause: Throwable? = e
        while (cause != null) {
            if (cause is OutOfMemoryError) {
                sessionDisabled = true
                return
            }
            cause = cause.cause
        }
    }

    fun modelFile(context: Context): File =
        File(File(context.filesDir, "models"), "migan_fp16.tflite")

    suspend fun isModelReady(context: Context): Boolean = withContext(Dispatchers.IO) {
        try {
        val file = modelFile(context)
        if (!file.isFile || file.length() != MODEL_BYTES) return@withContext false
        val signature = "${file.absolutePath}:${file.length()}:${file.lastModified()}"
        if (verifiedSignature == signature) return@withContext true
        val valid = sha256(file) == MODEL_SHA256
        if (valid) {
            verifiedSignature = signature
        } else {
            file.delete()
            verifiedSignature = null
        }
        valid
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            noteFailure(e)
            false
        }
    }

    suspend fun download(
        context: Context,
        onProgress: (downloaded: Long, total: Long) -> Unit,
    ): Boolean = workMutex.withLock {
        withContext(Dispatchers.IO) {
        if (isModelReady(context)) {
            onProgress(MODEL_BYTES, MODEL_BYTES)
            return@withContext true
        }
        val target = modelFile(context)
        target.parentFile?.mkdirs()
        val partial = File(target.parentFile, "migan_fp16.tflite.part")
        partial.delete()
        val request = Request.Builder().url(MODEL_URL).build()
        val call = Http.transportClient.newCall(request)
        val cancellation = coroutineContext.job.invokeOnCompletion { cause ->
            if (cause is CancellationException) call.cancel()
        }
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) return@withContext false
                val body = response.body ?: return@withContext false
                val digest = MessageDigest.getInstance("SHA-256")
                var downloaded = 0L
                var lastPercent = -1
                body.byteStream().use { input ->
                    FileOutputStream(partial).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            if (read == 0) continue
                            downloaded += read
                            if (downloaded > MODEL_BYTES) {
                                partial.delete()
                                return@withContext false
                            }
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            val percent = (downloaded * 100 / MODEL_BYTES).toInt()
                            if (percent != lastPercent) {
                                lastPercent = percent
                                onProgress(downloaded, MODEL_BYTES)
                            }
                        }
                    }
                }
                ensureActive()
                val hash = digest.digest().joinToString("") { "%02x".format(it) }
                if (downloaded != MODEL_BYTES || hash != MODEL_SHA256) {
                    partial.delete()
                    return@withContext false
                }
                if (target.exists()) target.delete()
                if (!partial.renameTo(target)) {
                    partial.copyTo(target, overwrite = true)
                    partial.delete()
                }
                verifiedSignature =
                    "${target.absolutePath}:${target.length()}:${target.lastModified()}"
                onProgress(MODEL_BYTES, MODEL_BYTES)
                true
            }
        } catch (e: Throwable) {
            noteFailure(e)
            runCatching { partial.delete() }
            if (e is CancellationException) throw e
            false
        } finally {
            cancellation.dispose()
        }
        }
    }

    /** Inpaints only the dilated subject hole, focused on a crop around it. */
    suspend fun inpaint(context: Context, photo: Bitmap, subject: Bitmap): Bitmap? =
        workMutex.withLock { inpaintLocked(context, photo, subject) }

    private suspend fun inpaintLocked(context: Context, photo: Bitmap, subject: Bitmap): Bitmap? {
        if (sessionDisabled) return null
        return try {
            if (photo.width != subject.width || photo.height != subject.height) return null
            if (!isModelReady(context)) return null
            val prepared = withContext(Dispatchers.Default) {
                try {
                    prepare(photo, subject)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    noteFailure(e)
                    null
                }
            } ?: return null
            val outputs = ArrayList<FloatArray>(prepared.size)
            for (tile in prepared) {
                val output = withContext(Dispatchers.IO) {
                    val gpuOutput = try {
                        runModel(context, tile.input)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        noteFailure(e)
                        null
                    }
                    ensureActive()
                    gpuOutput ?: if (sessionDisabled) {
                        null
                    } else {
                        try {
                            runModel(context, tile.input, cpuOnly = true)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Throwable) {
                            noteFailure(e)
                            null
                        }
                    }
                } ?: return null
                outputs += output
            }
            withContext(Dispatchers.Default) {
                try {
                    composite(photo, prepared, outputs)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    noteFailure(e)
                    null
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            noteFailure(e)
            null
        }
    }

    private class Prepared(
        val input: FloatArray,
        val left: Int,
        val top: Int,
        val cropWidth: Int,
        val cropHeight: Int,
        val holeAlpha: IntArray,
    )

    private fun prepare(photo: Bitmap, subject: Bitmap): List<Prepared>? {
        val width = photo.width
        val height = photo.height
        val subjectPixels = IntArray(width * height)
        subject.getPixels(subjectPixels, 0, width, 0, 0, width, height)
        val alpha = IntArray(subjectPixels.size) {
            if (Color.alpha(subjectPixels[it]) > 12) 255 else 0
        }
        var left = width
        var right = -1
        var top = height
        var bottom = -1
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                if (alpha[row + x] > 12) {
                    if (x < left) left = x
                    if (x > right) right = x
                    if (y < top) top = y
                    if (y > bottom) bottom = y
                }
            }
        }
        if (right < left || bottom < top) return null
        // Square tiles must cover the whole subject: one centred crop left
        // subject parts outside it in the background as residue.
        val side = minOf(width, height)
        val radius = (side / 48).coerceIn(12, 36)
        val dilated = dilateAlpha(alpha, width, height, radius)
        // Feathered hole edge: blurred dilation, intermediate alpha at rim.
        val feathered = boxBlurAlpha(dilated, width, height, 8)
        val margin = (side * 0.12f).roundToInt()
        fun starts(lo: Int, hi: Int, limit: Int): List<Int> {
            val start = (lo - margin).coerceAtLeast(0)
            val end = (hi + margin).coerceAtMost(limit)
            if (end - start <= side) return listOf(start.coerceAtMost(limit - side))
            val out = ArrayList<Int>()
            var x = start
            while (true) {
                x = x.coerceAtMost(limit - side)
                out += x
                if (x + side >= end) break
                x += (side * 0.75f).roundToInt()
            }
            return out
        }
        val tiles = ArrayList<Prepared>()
        for (cropTop in starts(top, bottom, height)) {
            for (cropLeft in starts(left, right, width)) {
                val crop = Bitmap.createBitmap(photo, cropLeft, cropTop, side, side)
                val scaledPhoto = Bitmap.createScaledBitmap(crop, SIZE, SIZE, true)
                val photoPixels = IntArray(SIZE * SIZE)
                scaledPhoto.getPixels(photoPixels, 0, SIZE, 0, 0, SIZE, SIZE)
                val maskPixels = IntArray(side * side)
                var holeCount = 0
                for (y in 0 until side) {
                    val sourceRow = (cropTop + y) * width + cropLeft
                    val targetRow = y * side
                    for (x in 0 until side) {
                        val a = dilated[sourceRow + x]
                        if (a > 2) holeCount++
                        maskPixels[targetRow + x] = Color.rgb(a, a, a)
                    }
                }
                if (holeCount == 0) continue
                val maskBitmap = Bitmap.createBitmap(
                    maskPixels, side, side, Bitmap.Config.ARGB_8888,
                )
                val scaledMask = Bitmap.createScaledBitmap(maskBitmap, SIZE, SIZE, true)
                val scaledMaskPixels = IntArray(SIZE * SIZE)
                scaledMask.getPixels(scaledMaskPixels, 0, SIZE, 0, 0, SIZE, SIZE)
                val plane = SIZE * SIZE
                val input = FloatArray(plane * 4)
                for (i in 0 until plane) {
                    val keep = if (Color.red(scaledMaskPixels[i]) > 8) 0f else 1f
                    val pixel = photoPixels[i]
                    input[i] = keep - 0.5f
                    input[plane + i] = (Color.red(pixel) / 127.5f - 1f) * keep
                    input[plane * 2 + i] = (Color.green(pixel) / 127.5f - 1f) * keep
                    input[plane * 3 + i] = (Color.blue(pixel) / 127.5f - 1f) * keep
                }
                val holeAlpha = IntArray(side * side)
                for (y in 0 until side) {
                    val sourceRow = (cropTop + y) * width + cropLeft
                    System.arraycopy(feathered, sourceRow, holeAlpha, y * side, side)
                }
                tiles += Prepared(input, cropLeft, cropTop, side, side, holeAlpha)
            }
        }
        return tiles.takeIf { it.isNotEmpty() }
    }

    private fun runModel(
        context: Context,
        input: FloatArray,
        cpuOnly: Boolean = false,
    ): FloatArray? {
        val options = initializationOptions { setEnableGpu(!cpuOnly) }
        val env = Tasks.await(LiteRt.initialize(context.applicationContext, options))
        var model: CompiledModel? = null
        var inputs: List<com.google.ai.edge.litert.TensorBuffer> = emptyList()
        var outputs: List<com.google.ai.edge.litert.TensorBuffer> = emptyList()
        try {
            model = CompiledModel.create(
                modelFile(context).absolutePath,
                if (cpuOnly) {
                    CompiledModel.Options(Accelerator.CPU)
                } else {
                    CompiledModel.Options(Accelerator.GPU, Accelerator.CPU)
                },
                env,
            )
            inputs = model.createInputBuffers()
            outputs = model.createOutputBuffers()
            if (inputs.size != 1 || outputs.size != 1) return null
            inputs[0].writeFloat(input)
            model.run(inputs, outputs)
            val output = outputs[0].readFloat()
            if (output.size != SIZE * SIZE * 3 || output.any { !it.isFinite() }) return null
            return output
        } finally {
            inputs.forEach { runCatching { it.close() } }
            outputs.forEach { runCatching { it.close() } }
            runCatching { model?.close() }
            runCatching { env.close() }
        }
    }

    private fun composite(
        photo: Bitmap,
        tiles: List<Prepared>,
        outputs: List<FloatArray>,
    ): Bitmap {
        val plane = SIZE * SIZE
        val out = photo.copy(Bitmap.Config.ARGB_8888, true)
        val pixels = IntArray(photo.width * photo.height)
        out.getPixels(pixels, 0, photo.width, 0, 0, photo.width, photo.height)
        tiles.forEachIndexed { index, prepared ->
            val output = outputs[index]
            val generatedPixels = IntArray(plane)
            for (i in 0 until plane) {
                fun channel(value: Float): Int =
                    ((value.coerceIn(-1f, 1f) + 1f) * 127.5f).roundToInt().coerceIn(0, 255)
                generatedPixels[i] = Color.rgb(
                    channel(output[i]),
                    channel(output[plane + i]),
                    channel(output[plane * 2 + i]),
                )
            }
            val generated = Bitmap.createBitmap(
                generatedPixels, SIZE, SIZE, Bitmap.Config.ARGB_8888,
            )
            val scaled = Bitmap.createScaledBitmap(
                generated, prepared.cropWidth, prepared.cropHeight, true,
            )
            val generatedCrop = IntArray(prepared.cropWidth * prepared.cropHeight)
            scaled.getPixels(
                generatedCrop, 0, prepared.cropWidth, 0, 0,
                prepared.cropWidth, prepared.cropHeight,
            )
            // Feather interior tile edges so overlaps blend, not seam.
            val ramp = 160
            fun edge(pos: Int, size: Int, atStart: Boolean, atEnd: Boolean): Float {
                var w = 1f
                if (!atStart && pos < ramp) w = minOf(w, pos / ramp.toFloat())
                if (!atEnd && pos >= size - ramp) {
                    w = minOf(w, (size - 1 - pos) / ramp.toFloat())
                }
                return w.coerceIn(0f, 1f)
            }
            for (y in 0 until prepared.cropHeight) {
                val targetRow = (prepared.top + y) * photo.width + prepared.left
                val sourceRow = y * prepared.cropWidth
                val wy = edge(
                    y, prepared.cropHeight,
                    prepared.top == 0, prepared.top + prepared.cropHeight >= photo.height,
                )
                for (x in 0 until prepared.cropWidth) {
                    val hole = prepared.holeAlpha[sourceRow + x]
                    if (hole <= 2) continue
                    val wx = edge(
                        x, prepared.cropWidth,
                        prepared.left == 0, prepared.left + prepared.cropWidth >= photo.width,
                    )
                    val raw = (hole / 255f).coerceIn(0f, 1f)
                    val t = raw * raw * (3f - 2f * raw) * wx * wy
                    if (t <= 0f) continue
                    val from = pixels[targetRow + x]
                    val to = generatedCrop[sourceRow + x]
                    fun channel(a: Int, b: Int): Int =
                        (a + (b - a) * t).roundToInt().coerceIn(0, 255)
                    pixels[targetRow + x] = Color.rgb(
                        channel(Color.red(from), Color.red(to)),
                        channel(Color.green(from), Color.green(to)),
                        channel(Color.blue(from), Color.blue(to)),
                    )
                }
            }
        }
        out.setPixels(pixels, 0, photo.width, 0, 0, photo.width, photo.height)
        return out
    }

    private fun boxBlurAlpha(alpha: IntArray, width: Int, height: Int, radius: Int): IntArray {
        val horizontal = IntArray(alpha.size)
        for (y in 0 until height) {
            val row = y * width
            var sum = 0
            for (x in -radius..radius) sum += alpha[row + x.coerceIn(0, width - 1)]
            for (x in 0 until width) {
                horizontal[row + x] = sum / (radius * 2 + 1)
                sum -= alpha[row + (x - radius).coerceIn(0, width - 1)]
                sum += alpha[row + (x + radius + 1).coerceIn(0, width - 1)]
            }
        }
        val out = IntArray(alpha.size)
        for (x in 0 until width) {
            var sum = 0
            for (y in -radius..radius) sum += horizontal[y.coerceIn(0, height - 1) * width + x]
            for (y in 0 until height) {
                out[y * width + x] = sum / (radius * 2 + 1)
                sum -= horizontal[(y - radius).coerceIn(0, height - 1) * width + x]
                sum += horizontal[(y + radius + 1).coerceIn(0, height - 1) * width + x]
            }
        }
        return out
    }

    private fun dilateAlpha(alpha: IntArray, width: Int, height: Int, radius: Int): IntArray {
        val horizontal = IntArray(alpha.size)
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                var max = 0
                for (dx in -radius..radius) {
                    val value = alpha[row + (x + dx).coerceIn(0, width - 1)]
                    if (value > max) max = value
                }
                horizontal[row + x] = max
            }
        }
        val out = IntArray(alpha.size)
        for (y in 0 until height) {
            for (x in 0 until width) {
                var max = 0
                for (dy in -radius..radius) {
                    val value = horizontal[(y + dy).coerceIn(0, height - 1) * width + x]
                    if (value > max) max = value
                }
                out[y * width + x] = max
            }
        }
        return out
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (read > 0) digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
