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
 * ormbg (ISNet) dynamic int8, Apache-2.0. Downloaded once with MI-GAN
 * after user confirmation; verified by size and SHA-256 before use.
 */
internal object OrmbgSegmenter {
    const val MODEL_BYTES = 44_445_312L
    private const val MODEL_SHA256 =
        "55aeaff5ba226cc696374d69f5e45a998514c13a85d2f9ddce8edf86952a99ec"
    private const val MODEL_URL =
        "https://raw.githubusercontent.com/21xthSerenade/LilyBloom-Music/" +
            "f008290b273119daab87c828a8c5451ee48b6c4d/models/ormbg-dynamic-int8.tflite"
    private const val SIZE = 1024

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

    private fun modelFile(context: Context): File =
        File(File(context.filesDir, "models"), "ormbg-dynamic-int8.tflite")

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

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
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
            val partial = File(target.parentFile, "ormbg-dynamic-int8.tflite.part")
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

    /**
     * Subject bitmap at photo size: original colours, ormbg alpha.
     * Preprocess matches the VM proof: reflect-pad square, pixels / 255,
     * min-max normalized alpha.
     */
    suspend fun segment(context: Context, photo: Bitmap): Bitmap? =
        workMutex.withLock {
            if (sessionDisabled) return@withLock null
            try {
                if (!isModelReady(context)) return@withLock null
                val input = withContext(Dispatchers.Default) { buildInput(photo) }
                currentCoroutineContext().ensureActive()
                val output = try {
                    withContext(Dispatchers.IO) { runModel(context, cpuOnly = false, input) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    noteFailure(e)
                    if (sessionDisabled) return@withLock null
                    // Dynamic int8 may not run on GPU; one CPU retry.
                    withContext(Dispatchers.IO) { runModel(context, cpuOnly = true, input) }
                }
                currentCoroutineContext().ensureActive()
                withContext(Dispatchers.Default) { subjectBitmap(photo, output) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                noteFailure(e)
                null
            }
        }

    private class PreparedInput(val input: FloatArray, val padX: Int, val padY: Int,
        val scaledW: Int, val scaledH: Int)

    private fun buildInput(photo: Bitmap): PreparedInput {
        val scale = SIZE.toFloat() / maxOf(photo.width, photo.height)
        val scaledW = (photo.width * scale).roundToInt().coerceIn(1, SIZE)
        val scaledH = (photo.height * scale).roundToInt().coerceIn(1, SIZE)
        val padX = (SIZE - scaledW) / 2
        val padY = (SIZE - scaledH) / 2
        val scaled = Bitmap.createScaledBitmap(photo, scaledW, scaledH, true)
        val pixels = IntArray(scaledW * scaledH)
        scaled.getPixels(pixels, 0, scaledW, 0, 0, scaledW, scaledH)
        if (scaled !== photo) scaled.recycle()
        val plane = SIZE * SIZE
        val input = FloatArray(plane * 3)
        for (y in 0 until SIZE) {
            // Reflect padding, matching the VM proof.
            val sy = reflect(y - padY, scaledH)
            for (x in 0 until SIZE) {
                val sx = reflect(x - padX, scaledW)
                val pixel = pixels[sy * scaledW + sx]
                val i = y * SIZE + x
                input[i] = Color.red(pixel) / 255f
                input[plane + i] = Color.green(pixel) / 255f
                input[plane * 2 + i] = Color.blue(pixel) / 255f
            }
        }
        return PreparedInput(input, padX, padY, scaledW, scaledH)
    }

    private fun reflect(index: Int, size: Int): Int {
        if (size <= 1) return 0
        val period = (size - 1) * 2
        var i = index % period
        if (i < 0) i += period
        return if (i < size) i else period - i
    }

    private fun runModel(context: Context, cpuOnly: Boolean, prepared: PreparedInput): FloatArray {
        val env = Tasks.await(
            LiteRt.initialize(
                context.applicationContext,
                initializationOptions { setEnableGpu(!cpuOnly) },
            ),
        )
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
            require(inputs.size == 1 && outputs.size == 1)
            inputs[0].writeFloat(prepared.input)
            model.run(inputs, outputs)
            val output = outputs[0].readFloat()
            require(output.size == SIZE * SIZE && output.all { it.isFinite() })
            return output
        } finally {
            inputs.forEach { runCatching { it.close() } }
            outputs.forEach { runCatching { it.close() } }
            runCatching { model?.close() }
            runCatching { env.close() }
        }
    }

    /**
     * Min-max normalization stretches background noise up from zero; on
     * device that noise read as a faint subject over the whole sky and
     * the background fill bled across it. Subtract the noise floor,
     * keep the top of the scale so strong alpha still means strong.
     */
    internal fun sanitizedAlpha(normalized: Float): Int =
        ((normalized - 12f / 255f) * 255f / 243f).coerceIn(0f, 1f)
            .let { (it * 255f).roundToInt() }

    private fun subjectBitmap(photo: Bitmap, output: FloatArray): Bitmap? {
        // Recompute the pad geometry used for the input.
        val scale = SIZE.toFloat() / maxOf(photo.width, photo.height)
        val scaledW = (photo.width * scale).roundToInt().coerceIn(1, SIZE)
        val scaledH = (photo.height * scale).roundToInt().coerceIn(1, SIZE)
        val padX = (SIZE - scaledW) / 2
        val padY = (SIZE - scaledH) / 2
        var min = Float.MAX_VALUE
        var max = -Float.MAX_VALUE
        for (value in output) {
            if (value < min) min = value
            if (value > max) max = value
        }
        val range = (max - min).coerceAtLeast(1e-6f)
        val alphaPixels = IntArray(scaledW * scaledH)
        for (y in 0 until scaledH) {
            val sourceRow = (padY + y) * SIZE + padX
            for (x in 0 until scaledW) {
                val a = ((output[sourceRow + x] - min) / range)
                    .coerceIn(0f, 1f)
                val v = sanitizedAlpha(a)
                alphaPixels[y * scaledW + x] = Color.rgb(v, v, v)
            }
        }
        val alphaSmall = Bitmap.createBitmap(
            alphaPixels, scaledW, scaledH, Bitmap.Config.ARGB_8888,
        )
        val alphaFull = Bitmap.createScaledBitmap(
            alphaSmall, photo.width, photo.height, true,
        )
        if (alphaFull !== alphaSmall) alphaSmall.recycle()
        val photoPixels = IntArray(photo.width * photo.height)
        val alphaValues = IntArray(photo.width * photo.height)
        photo.getPixels(photoPixels, 0, photo.width, 0, 0, photo.width, photo.height)
        alphaFull.getPixels(alphaValues, 0, photo.width, 0, 0, photo.width, photo.height)
        alphaFull.recycle()
        // Compose in place over the alpha plane: one less full-frame array.
        for (i in alphaValues.indices) {
            val a = Color.red(alphaValues[i])
            alphaValues[i] = if (a == 0) {
                Color.TRANSPARENT
            } else {
                Color.argb(
                    a, Color.red(photoPixels[i]),
                    Color.green(photoPixels[i]), Color.blue(photoPixels[i]),
                )
            }
        }
        return Bitmap.createBitmap(
            alphaValues, photo.width, photo.height, Bitmap.Config.ARGB_8888,
        )
    }
}
