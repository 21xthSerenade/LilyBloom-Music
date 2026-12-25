package com.lilybloom.music.ui.poster

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.util.Log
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

    /** Largest tile side fed to the 512 model; see prepare(). */
    private const val MAX_TILE_SIDE = 896

    /** Above this dilated-hole share the alpha is not trusted. */
    internal const val MAX_HOLE_COVER = 0.65f

    /** Share of [dilated] marked as hole, 0..1. */
    internal fun holeCover(dilated: ByteArray): Float =
        if (dilated.isEmpty()) 0f
        else dilated.count { it.toInt() != 0 }.toFloat() / dilated.size

    internal fun holeTooLarge(cover: Float): Boolean = cover > MAX_HOLE_COVER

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
    suspend fun inpaint(
        context: Context,
        photo: Bitmap,
        subject: Bitmap,
        alphaSource: String = "unknown",
    ): Bitmap? =
        workMutex.withLock { inpaintLocked(context, photo, subject, alphaSource) }

    private suspend fun inpaintLocked(
        context: Context,
        photo: Bitmap,
        subject: Bitmap,
        alphaSource: String,
    ): Bitmap? {
        if (sessionDisabled) return null
        return try {
            if (photo.width != subject.width || photo.height != subject.height) return null
            if (!isModelReady(context)) return null
            val prepared = withContext(Dispatchers.Default) {
                try {
                    prepare(photo, subject, alphaSource)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    noteFailure(e)
                    null
                }
            } ?: return null
            // One model session and one set of buffers for every tile;
            // tiles composite incrementally, nothing per-tile is retained.
            var session: ModelSession? = null
            // CPU only until GPU parity is proven.
            var cpuOnly = true
            try {
                val out = photo.copy(Bitmap.Config.ARGB_8888, true)
                // Only the tile union is ever rewritten; holding the whole
                // frame as pixels cost another full-frame array.
                val pixels = IntArray(prepared.unionWidth * prepared.unionHeight)
                out.getPixels(
                    pixels, 0, prepared.unionWidth,
                    prepared.unionLeft, prepared.unionTop,
                    prepared.unionWidth, prepared.unionHeight,
                )
                val buffers = TileBuffers(prepared.side)
                // Overlap blend state over the tile union only: the packed
                // running average of generated colours and its weight sum.
                // First-tile-wins left a hard seam where tiles overlapped.
                val blend = BlendState(prepared)
                for (tile in prepared.tiles) {
                    currentCoroutineContext().ensureActive()
                    buildInput(photo, prepared, tile, buffers)
                    var output: FloatArray? = null
                    while (output == null) {
                        currentCoroutineContext().ensureActive()
                        output = try {
                            val active = session ?: withContext(Dispatchers.IO) {
                                ModelSession(context, cpuOnly)
                            }.also { session = it }
                            withContext(Dispatchers.IO) { active.run(buffers.input) }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Throwable) {
                            noteFailure(e)
                            session?.close()
                            session = null
                            if (cpuOnly || sessionDisabled) return null
                            // GPU path failed: one CPU session for the rest.
                            cpuOnly = true
                            null
                        }
                    }
                    currentCoroutineContext().ensureActive()
                    withContext(Dispatchers.Default) {
                        accumulateTile(photo, prepared, tile, output!!, buffers, blend)
                    }
                }
                withContext(Dispatchers.Default) {
                    compositeBlend(photo, prepared, pixels, blend)
                }
                out.setPixels(
                    pixels, 0, prepared.unionWidth,
                    prepared.unionLeft, prepared.unionTop,
                    prepared.unionWidth, prepared.unionHeight,
                )
                out
            } finally {
                session?.close()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            noteFailure(e)
            null
        }
    }

    /** Compiled model plus its input/output buffers, reused across tiles. */
    private class ModelSession(context: Context, cpuOnly: Boolean) {
        private val env = Tasks.await(
            LiteRt.initialize(
                context.applicationContext,
                initializationOptions { setEnableGpu(!cpuOnly) },
            ),
        )
        private val model: CompiledModel
        private val inputs: List<com.google.ai.edge.litert.TensorBuffer>
        private val outputs: List<com.google.ai.edge.litert.TensorBuffer>

        init {
            var created: CompiledModel? = null
            var createdInputs: List<com.google.ai.edge.litert.TensorBuffer> =
                emptyList()
            var createdOutputs: List<com.google.ai.edge.litert.TensorBuffer> =
                emptyList()
            try {
                created = CompiledModel.create(
                    modelFile(context).absolutePath,
                    if (cpuOnly) {
                        CompiledModel.Options(Accelerator.CPU)
                    } else {
                        CompiledModel.Options(Accelerator.GPU, Accelerator.CPU)
                    },
                    env,
                )
                createdInputs = created.createInputBuffers()
                createdOutputs = created.createOutputBuffers()
                require(createdInputs.size == 1 && createdOutputs.size == 1)
            } catch (e: Throwable) {
                createdInputs.forEach { runCatching { it.close() } }
                createdOutputs.forEach { runCatching { it.close() } }
                runCatching { created?.close() }
                runCatching { env.close() }
                throw e
            }
            model = created!!
            inputs = createdInputs
            outputs = createdOutputs
        }

        fun run(input: FloatArray): FloatArray {
            inputs[0].writeFloat(input)
            model.run(inputs, outputs)
            val output = outputs[0].readFloat()
            require(output.size == SIZE * SIZE * 3 && output.all { it.isFinite() })
            return output
        }

        fun close() {
            inputs.forEach { runCatching { it.close() } }
            outputs.forEach { runCatching { it.close() } }
            runCatching { model.close() }
            runCatching { env.close() }
        }
    }

    private class Tile(val left: Int, val top: Int)

    private class Prepared(
        val side: Int,
        /** Dilated hole, 0 or 255 per pixel, unsigned byte. */
        val dilated: ByteArray,
        /** Blurred hole edge, 0..255 per pixel, unsigned byte. */
        val feathered: ByteArray,
        val tiles: List<Tile>,
        /** Tile union bounds, the blend state's extent. */
        val unionLeft: Int,
        val unionTop: Int,
        val unionWidth: Int,
        val unionHeight: Int,
    )

    /**
     * Running weighted average of generated colours over the tile union.
     * The weight sum rides in the average's alpha byte (quantized by
     * [WEIGHT_SCALE], rounded up so a covered pixel never reads as
     * uncovered): 4 bytes per union pixel instead of 8.
     */
    private class BlendState(prepared: Prepared) {
        val average = IntArray(prepared.unionWidth * prepared.unionHeight)
    }

    /** Reused per-tile scratch, allocated once per session. */
    private class TileBuffers(side: Int) {
        val input = FloatArray(SIZE * SIZE * 4)
        val photoPixels = IntArray(SIZE * SIZE)
        /** Mask crop while building input, generated crop afterwards. */
        val sidePixels = IntArray(side * side)
        /** Scaled mask while building input, generated plane afterwards. */
        val planePixels = IntArray(SIZE * SIZE)
    }

    private const val WEIGHT_SCALE = 63f

    private fun prepare(photo: Bitmap, subject: Bitmap, alphaSource: String): Prepared? {
        val width = photo.width
        val height = photo.height
        // Alpha plane as bytes, read in strips: the IntArray version of
        // this plus its scratch copies held ~38 MB on a 2048x1152 photo
        // before the model even ran, and an OOM here silently disabled
        // MI-GAN for the session and left the blur fill in charge.
        val alpha = ByteArray(width * height)
        val strip = IntArray(width * minOf(256, height))
        var stripTop = 0
        while (stripTop < height) {
            val rows = minOf(256, height - stripTop)
            subject.getPixels(strip, 0, width, 0, stripTop, width, rows)
            for (i in 0 until width * rows) {
                alpha[stripTop * width + i] = Color.alpha(strip[i]).toByte()
            }
            stripTop += rows
        }
        // Tile placement follows the strong subject only. The hole keeps
        // the low threshold below, but stray low alpha (petals, cloud
        // wisps, min-max noise) must not stretch the tile grid over the
        // whole frame: that tiled generated patches across clean sky.
        var left = width
        var right = -1
        var top = height
        var bottom = -1
        var faintLeft = width
        var faintRight = -1
        var faintTop = height
        var faintBottom = -1
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                val a = alpha[row + x].toInt() and 0xFF
                if (a > 12) {
                    if (x < faintLeft) faintLeft = x
                    if (x > faintRight) faintRight = x
                    if (y < faintTop) faintTop = y
                    if (y > faintBottom) faintBottom = y
                    if (a > 64) {
                        if (x < left) left = x
                        if (x > right) right = x
                        if (y < top) top = y
                        if (y > bottom) bottom = y
                    }
                }
            }
        }
        if (right < left || bottom < top) {
            left = faintLeft; right = faintRight; top = faintTop; bottom = faintBottom
        }
        if (right < left || bottom < top) return null
        // Square tiles must cover the whole subject: one centred crop left
        // subject parts outside it in the background as residue. The side
        // is capped near the model's 512 input: a full-height tile is
        // generated at 512 and stretched back, which reads as smeared
        // tile texture. 896 keeps context and sharpness (VM contact
        // sheet on the Zenitsu sample: 1152 smeared, 640 ghosted).
        val side = minOf(width, height, MAX_TILE_SIDE)
        val radius = (minOf(width, height) / 48).coerceIn(12, 36)
        // Hole seed: the strong subject, plus faint alpha near it (thin
        // hair, petals touching the subject). Faint alpha far from the
        // subject is sky, cloud and distant petals: seeding the hole
        // from it dilated into squares across the whole sky (42% of the
        // Zenitsu sky region in the VM proof) and MI-GAN repainted them
        // as tile texture. Near-strong keeps the thin edge, drops sky.
        val strong = ByteArray(alpha.size)
        for (i in alpha.indices) {
            val a = alpha[i].toInt() and 0xFF
            strong[i] = if (a > 64) 255.toByte() else 0
        }
        val scratch = ByteArray(alpha.size)
        val nearStrong = ByteArray(alpha.size)
        dilateMask(strong, scratch, nearStrong, width, height, radius * 2)
        for (i in alpha.indices) {
            val a = alpha[i].toInt() and 0xFF
            val seed = a > 64 || (a > 12 && nearStrong[i].toInt() != 0)
            strong[i] = if (seed) 255.toByte() else 0
        }
        val dilated = ByteArray(alpha.size)
        dilateMask(strong, scratch, dilated, width, height, radius)
        val cover = holeCover(dilated)
        var holeLeft = width
        var holeRight = -1
        var holeTop = height
        var holeBottom = -1
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                if (dilated[row + x].toInt() != 0) {
                    if (x < holeLeft) holeLeft = x
                    if (x > holeRight) holeRight = x
                    if (y < holeTop) holeTop = y
                    if (y > holeBottom) holeBottom = y
                }
            }
        }
        val subjectBounds = "$left,$top,$right,$bottom"
        val holeBounds = "$holeLeft,$holeTop,$holeRight,$holeBottom"
        if (holeTooLarge(cover)) {
            // Untrusted alpha: blur fallback, never a cached MI-GAN fill.
            Log.w(
                "GlassStageDepth",
                "depth alpha=$alphaSource delegate=cpu cover=$cover " +
                    "bounds=$subjectBounds hole=$holeBounds tiles=[] rejected",
            )
            return null
        }
        // Feathered hole edge: blurred dilation, intermediate alpha at rim.
        val feathered = ByteArray(alpha.size)
        boxBlurMask(dilated, scratch, feathered, width, height, 8)
        val margin = (side * 0.12f).roundToInt()
        fun starts(lo: Int, hi: Int, limit: Int): List<Int> {
            // Evenly spaced: stepping then clamping produced a near
            // duplicate final tile (864 then 896) and a thin seam strip.
            val first = (lo - margin).coerceIn(0, limit - side)
            val last = (hi + margin - side).coerceIn(first, limit - side)
            if (last <= first) return listOf(first)
            val step = (side * 0.75f).roundToInt().coerceAtLeast(1)
            val count = (last - first + step - 1) / step + 1
            return List(count) { i ->
                first + (last - first) * i / (count - 1)
            }
        }
        val tiles = ArrayList<Tile>()
        for (cropTop in starts(top, bottom, height)) {
            for (cropLeft in starts(left, right, width)) {
                var holeCount = 0
                for (y in 0 until side) {
                    val sourceRow = (cropTop + y) * width + cropLeft
                    for (x in 0 until side) {
                        if (dilated[sourceRow + x].toInt() != 0) holeCount++
                    }
                }
                if (holeCount > 0) tiles += Tile(cropLeft, cropTop)
            }
        }
        if (tiles.isEmpty()) return null
        Log.i(
            "GlassStageDepth",
            "depth alpha=$alphaSource delegate=cpu cover=$cover " +
                "bounds=$subjectBounds hole=$holeBounds " +
                "tiles=${tiles.map { "${it.left},${it.top}" }}",
        )
        val unionLeft = tiles.minOf { it.left }
        val unionTop = tiles.minOf { it.top }
        return Prepared(
            side, dilated, feathered, tiles,
            unionLeft = unionLeft,
            unionTop = unionTop,
            unionWidth = tiles.maxOf { it.left } + side - unionLeft,
            unionHeight = tiles.maxOf { it.top } + side - unionTop,
        )
    }

    private fun buildInput(
        photo: Bitmap,
        prepared: Prepared,
        tile: Tile,
        buffers: TileBuffers,
    ) {
        val side = prepared.side
        val width = photo.width
        val crop = Bitmap.createBitmap(photo, tile.left, tile.top, side, side)
        val scaledPhoto = Bitmap.createScaledBitmap(crop, SIZE, SIZE, true)
        scaledPhoto.getPixels(buffers.photoPixels, 0, SIZE, 0, 0, SIZE, SIZE)
        if (scaledPhoto !== crop) scaledPhoto.recycle()
        crop.recycle()
        for (y in 0 until side) {
            val sourceRow = (tile.top + y) * width + tile.left
            val targetRow = y * side
            for (x in 0 until side) {
                val a = prepared.dilated[sourceRow + x].toInt() and 0xFF
                buffers.sidePixels[targetRow + x] = Color.rgb(a, a, a)
            }
        }
        val maskBitmap = Bitmap.createBitmap(
            buffers.sidePixels, side, side, Bitmap.Config.ARGB_8888,
        )
        val scaledMask = Bitmap.createScaledBitmap(maskBitmap, SIZE, SIZE, true)
        scaledMask.getPixels(buffers.planePixels, 0, SIZE, 0, 0, SIZE, SIZE)
        if (scaledMask !== maskBitmap) scaledMask.recycle()
        maskBitmap.recycle()
        val plane = SIZE * SIZE
        val input = buffers.input
        for (i in 0 until plane) {
            val keep = if (Color.red(buffers.planePixels[i]) > 8) 0f else 1f
            val pixel = buffers.photoPixels[i]
            input[i] = keep - 0.5f
            input[plane + i] = (Color.red(pixel) / 127.5f - 1f) * keep
            input[plane * 2 + i] = (Color.green(pixel) / 127.5f - 1f) * keep
            input[plane * 3 + i] = (Color.blue(pixel) / 127.5f - 1f) * keep
        }
    }

    /**
     * Folds one tile's generated colours into the blend average. Weight
     * ramps down toward tile edges that fall inside the photo, so
     * overlaps cross-fade instead of switching texture at a seam; edges
     * on the photo border keep full weight.
     */
    private fun accumulateTile(
        photo: Bitmap,
        prepared: Prepared,
        tile: Tile,
        output: FloatArray,
        buffers: TileBuffers,
        blend: BlendState,
    ) {
        val side = prepared.side
        val plane = SIZE * SIZE
        for (i in 0 until plane) {
            fun channel(value: Float): Int =
                ((value.coerceIn(-1f, 1f) + 1f) * 127.5f).roundToInt().coerceIn(0, 255)
            buffers.planePixels[i] = Color.rgb(
                channel(output[i]),
                channel(output[plane + i]),
                channel(output[plane * 2 + i]),
            )
        }
        val generated = Bitmap.createBitmap(
            buffers.planePixels, SIZE, SIZE, Bitmap.Config.ARGB_8888,
        )
        val scaled = Bitmap.createScaledBitmap(generated, side, side, true)
        scaled.getPixels(buffers.sidePixels, 0, side, 0, 0, side, side)
        if (scaled !== generated) scaled.recycle()
        generated.recycle()
        val ramp = (side / 6).coerceAtLeast(32).toFloat()
        fun edgeWeight(pos: Int, atPhotoEdge: Boolean): Float =
            if (atPhotoEdge) 1f else (pos / ramp).coerceIn(0.02f, 1f)
        for (y in 0 until side) {
            val photoY = tile.top + y
            val weightY = minOf(
                edgeWeight(y, tile.top == 0),
                edgeWeight(side - 1 - y, tile.top + side >= photo.height),
            )
            val blendRow = (photoY - prepared.unionTop) * prepared.unionWidth
            val holeRow = photoY * photo.width
            val sourceRow = y * side
            for (x in 0 until side) {
                val photoX = tile.left + x
                val holeIndex = holeRow + photoX
                if ((prepared.feathered[holeIndex].toInt() and 0xFF) <= 2 &&
                    prepared.dilated[holeIndex].toInt() == 0
                ) {
                    continue
                }
                val weight = weightY * minOf(
                    edgeWeight(x, tile.left == 0),
                    edgeWeight(side - 1 - x, tile.left + side >= photo.width),
                )
                val blendIndex = blendRow + (photoX - prepared.unionLeft)
                val old = blend.average[blendIndex]
                val oldWeight = Color.alpha(old) / WEIGHT_SCALE
                val total = oldWeight + weight
                val packedWeight = kotlin.math.ceil(total * WEIGHT_SCALE)
                    .toInt().coerceIn(1, 255)
                val generatedPixel = buffers.sidePixels[sourceRow + x]
                blend.average[blendIndex] = if (oldWeight <= 0f) {
                    Color.argb(
                        packedWeight, Color.red(generatedPixel),
                        Color.green(generatedPixel), Color.blue(generatedPixel),
                    )
                } else {
                    val share = weight / total
                    fun channel(a: Int, b: Int): Int =
                        (a + (b - a) * share).roundToInt().coerceIn(0, 255)
                    Color.argb(
                        packedWeight,
                        channel(Color.red(old), Color.red(generatedPixel)),
                        channel(Color.green(old), Color.green(generatedPixel)),
                        channel(Color.blue(old), Color.blue(generatedPixel)),
                    )
                }
            }
        }
    }

    /**
     * Writes the blended generation over the hole. Full replace inside
     * the dilated hole, feather only outside it: blending the original
     * back in at the rim left visible subject residue.
     */
    private fun compositeBlend(
        photo: Bitmap,
        prepared: Prepared,
        pixels: IntArray,
        blend: BlendState,
    ) {
        // pixels is the union rect only, indexed like the blend state.
        for (y in 0 until prepared.unionHeight) {
            val photoY = prepared.unionTop + y
            val blendRow = y * prepared.unionWidth
            val holeRow = photoY * photo.width
            for (x in 0 until prepared.unionWidth) {
                val blendIndex = blendRow + x
                if (Color.alpha(blend.average[blendIndex]) == 0) continue
                val index = holeRow + prepared.unionLeft + x
                val raw = ((prepared.feathered[index].toInt() and 0xFF) / 255f)
                    .coerceIn(0f, 1f)
                var t = raw * raw * (3f - 2f * raw)
                if (prepared.dilated[index].toInt() != 0) t = 1f
                if (t <= 0f) continue
                val from = pixels[blendIndex]
                val to = blend.average[blendIndex]
                fun channel(a: Int, b: Int): Int =
                    (a + (b - a) * t).roundToInt().coerceIn(0, 255)
                pixels[blendIndex] = Color.rgb(
                    channel(Color.red(from), Color.red(to)),
                    channel(Color.green(from), Color.green(to)),
                    channel(Color.blue(from), Color.blue(to)),
                )
            }
        }
    }

    /** Separable box blur over a byte mask, sliding window, edge clamped. */
    private fun boxBlurMask(
        alpha: ByteArray,
        horizontal: ByteArray,
        out: ByteArray,
        width: Int,
        height: Int,
        radius: Int,
    ) {
        fun ByteArray.u(index: Int): Int = this[index].toInt() and 0xFF
        for (y in 0 until height) {
            val row = y * width
            var sum = 0
            for (x in -radius..radius) sum += alpha.u(row + x.coerceIn(0, width - 1))
            for (x in 0 until width) {
                horizontal[row + x] = (sum / (radius * 2 + 1)).toByte()
                sum -= alpha.u(row + (x - radius).coerceIn(0, width - 1))
                sum += alpha.u(row + (x + radius + 1).coerceIn(0, width - 1))
            }
        }
        for (x in 0 until width) {
            var sum = 0
            for (y in -radius..radius) {
                sum += horizontal.u(y.coerceIn(0, height - 1) * width + x)
            }
            for (y in 0 until height) {
                out[y * width + x] = (sum / (radius * 2 + 1)).toByte()
                sum -= horizontal.u((y - radius).coerceIn(0, height - 1) * width + x)
                sum += horizontal.u((y + radius + 1).coerceIn(0, height - 1) * width + x)
            }
        }
    }

    /**
     * Separable dilation of a byte mask. Sliding-window maximum with a
     * monotone deque, O(width*height) at any radius: the naive version
     * rescanned 2*radius+1 taps per pixel per pass, which at radius 48
     * on a 2048x1152 photo was hundreds of millions of operations.
     */
    internal fun dilateMask(
        alpha: ByteArray,
        horizontal: ByteArray,
        out: ByteArray,
        width: Int,
        height: Int,
        radius: Int,
    ) {
        val deque = IntArray(maxOf(width, height) + radius + 2)
        // Horizontal pass: out row = max over [x-radius, x+radius], clamped.
        for (y in 0 until height) {
            val row = y * width
            var head = 0
            var tail = 0
            fun offer(index: Int) {
                val value = alpha[row + index].toInt() and 0xFF
                while (tail > head &&
                    (alpha[row + deque[tail - 1]].toInt() and 0xFF) <= value
                ) {
                    tail--
                }
                deque[tail++] = index
            }
            for (x in 0..minOf(radius, width - 1)) offer(x)
            for (x in 0 until width) {
                while (deque[head] < x - radius) head++
                horizontal[row + x] = alpha[row + deque[head]]
                val next = x + radius + 1
                if (next < width) offer(next)
            }
        }
        // Vertical pass over the horizontal result.
        for (x in 0 until width) {
            var head = 0
            var tail = 0
            fun offer(index: Int) {
                val value = horizontal[index * width + x].toInt() and 0xFF
                while (tail > head &&
                    (horizontal[deque[tail - 1] * width + x].toInt() and 0xFF) <= value
                ) {
                    tail--
                }
                deque[tail++] = index
            }
            for (y in 0..minOf(radius, height - 1)) offer(y)
            for (y in 0 until height) {
                while (deque[head] < y - radius) head++
                out[y * width + x] = horizontal[deque[head] * width + x]
                val next = y + radius + 1
                if (next < height) offer(next)
            }
        }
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
