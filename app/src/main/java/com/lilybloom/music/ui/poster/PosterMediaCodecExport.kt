package com.lilybloom.music.ui.poster

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.opengl.GLUtils
import android.os.Build
import android.view.Surface
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * The poster's video through the device's hardware H.264 encoder,
 * directly: frames rendered by [PosterRenderer] on a background thread,
 * uploaded to the encoder's input surface over EGL, and muxed with
 * [MediaMuxer]. No part of this path runs on the main thread.
 *
 * This replaces the Media3 Transformer as the first choice for a still
 * backdrop because Transformer asks the encoder for an unbounded
 * operating rate, which several vendor encoders reject outright, and
 * because its failure arrived as one opaque error after a long chain of
 * silent retries at every frame rate. Here the encoder is chosen by
 * name from the hardware list, configured at exactly the frame rate
 * the user picked, and a refusal is reported with the encoder's name
 * and the stage that failed. The song's audio is cut by the existing
 * Media3 audio chain into an AAC file and remuxed beside the video;
 * if the audio cannot be had the silent video still succeeds and says
 * so. A user video behind the cards still goes through Transformer,
 * which owns decoding that clip, and Transformer remains the fallback
 * if this path fails on a device.
 */

/** An export stage failed, with the detail the editor can show. */
internal class PosterEncodeException(message: String, cause: Throwable? = null) :
    Exception(message, cause)

/** The chosen encoder refused its configuration before any frame ran. */
private class PosterEncoderConfigException(message: String, cause: Throwable? = null) :
    Exception(message, cause)

internal data class DirectVideoResult(
    val audioIncluded: Boolean,
    val frameRateUsed: Int,
    val encoderName: String,
    /** The frame the video actually encoded at; the request unless the ladder stepped down. */
    val widthUsed: Int = 0,
    val heightUsed: Int = 0,
)

/** How the encoder is told to spend its bits. */
internal enum class PosterBitrateMode { CBR, VBR, CQ }

/**
 * One rung of the encode ladder: a whole configuration an encoder is
 * asked to accept, not just a frame rate. A refusal moves to the next
 * rung, which changes the thing that was refused.
 */
internal data class PosterEncodeConfig(
    val width: Int,
    val height: Int,
    val frameRate: Int,
    val bitrate: Int,
    val mode: PosterBitrateMode,
)

/** True for a vendor hardware encoder name, false for the software ones. */
internal fun isHardwareEncoderName(name: String): Boolean {
    val lower = name.lowercase()
    return !lower.startsWith("omx.google") &&
        !lower.startsWith("c2.android") &&
        !lower.contains("software")
}

/**
 * Frame rates to try for [requested]: the request first, then the lower
 * offered rates in descending order. A lower rate is only ever reached
 * when an encoder refuses the higher one, and the result names the
 * rate that actually encoded.
 */
internal fun posterFrameRateAttempts(requested: Int): List<Int> =
    (listOf(requested) + POSTER_FRAME_RATES.filter { it < requested }.sortedDescending())
        .distinct()

/** [value] scaled by [numerator]/[denominator], even and never below 176. */
private fun scaledEven(value: Int, numerator: Int, denominator: Int): Int =
    ((value * numerator / denominator) and 1.inv()).coerceAtLeast(176)

/**
 * The configurations to try, best first, for a poster video of
 * [width] by [height] at [frameRate] and [bitrate].
 *
 * A plain video keeps the old behaviour: variable bitrate at the
 * requested frame, stepping the rate down only on a refusal. A motion
 * photo ([constantBitrate], the budgeted export) gets the full
 * ladder, because its failure on a real device taught the lesson: the
 * budget hands the encoder constant bitrate at a lean bits-per-pixel
 * rate, and some vendor encoders reject that combination outright.
 * Stepping the frame rate down alone, which is all the old code did,
 * carried the same rejected mode and the same lean rate into every
 * attempt, so a 30, 60 or 90 fps request all died at the 24 fps last
 * rung with the same codec exception. The ladder therefore changes
 * one meaningful variable at a time, in the order that loses least:
 *
 * 1. Constant bitrate at the request, as before: devices that accept
 *    it land exactly on the estimated size.
 * 2. Variable bitrate at the same frame, rate and bitrate: the mode
 *    was the poison on encoders that do not offer constant bitrate,
 *    and the target bitrate still names the budget.
 * 3. Lower frame rates at variable bitrate: the same total bits over
 *    fewer frames is a richer bits-per-pixel rate, which clears an
 *    encoder floor stated per frame, inside the same budget.
 * 4. Smaller frames at variable bitrate, two thirds then half, for
 *    the same reason with more force. The still keeps the requested
 *    size; only the moving half steps down, and the result says so.
 * 5. Constant quality at the smaller frames, for encoders that offer
 *    neither bitrate mode at this size; the quality is derived from
 *    the budgeted bits per pixel, so a leaner retry asks for less.
 * 6. One desperate rung at half size and a raised bitrate: the hard
 *    budget must not be the thing that kills the export, so if every
 *    budgeted configuration was refused by every encoder, a finished
 *    motion photo over budget beats no motion photo at all. It is
 *    reached only after every compliant rung failed.
 *
 * The user's presets stay the first rung and the estimate's basis;
 * nothing here caps what they may pick, and every step down is named
 * in the result instead of hidden.
 */
internal fun posterEncodeLadder(
    width: Int,
    height: Int,
    frameRate: Int,
    bitrate: Int,
    constantBitrate: Boolean,
): List<PosterEncodeConfig> {
    if (!constantBitrate) {
        return posterFrameRateAttempts(frameRate).map { fps ->
            PosterEncodeConfig(width, height, fps, bitrate, PosterBitrateMode.VBR)
        }
    }
    val ladder = mutableListOf<PosterEncodeConfig>()
    fun add(w: Int, h: Int, fps: Int, rate: Int, mode: PosterBitrateMode) {
        val config = PosterEncodeConfig(w, h, fps, rate, mode)
        if (config !in ladder) ladder += config
    }
    add(width, height, frameRate, bitrate, PosterBitrateMode.CBR)
    add(width, height, frameRate, bitrate, PosterBitrateMode.VBR)
    for (fps in posterFrameRateAttempts(frameRate).drop(1)) {
        add(width, height, fps, bitrate, PosterBitrateMode.VBR)
    }
    val calmFps = minOf(frameRate, 30)
    for ((numerator, denominator) in listOf(2 to 3, 1 to 2)) {
        add(
            scaledEven(width, numerator, denominator),
            scaledEven(height, numerator, denominator),
            calmFps, bitrate, PosterBitrateMode.VBR,
        )
    }
    add(
        scaledEven(width, 1, 2), scaledEven(height, 1, 2),
        24, bitrate, PosterBitrateMode.VBR,
    )
    for ((numerator, denominator) in listOf(2 to 3, 1 to 2)) {
        add(
            scaledEven(width, numerator, denominator),
            scaledEven(height, numerator, denominator),
            calmFps, bitrate, PosterBitrateMode.CQ,
        )
    }
    add(
        scaledEven(width, 1, 2), scaledEven(height, 1, 2),
        24, maxOf(bitrate, 1_500_000), PosterBitrateMode.VBR,
    )
    return ladder
}

/**
 * The constant-quality value that spends about [bitrate] over a
 * [width] by [height] frame at [frameRate]: the budgeted bits per
 * pixel mapped onto the usual 0 to 100 quality scale, so the motion
 * photo's lean rate asks for a lean quality and a retry at a leaner
 * bitrate asks for less again instead of repeating the overshoot.
 */
internal fun posterCqQuality(
    width: Int,
    height: Int,
    frameRate: Int,
    bitrate: Int,
): Int {
    val bitsPerPixel = bitrate.toDouble() /
        (width.toLong() * height.toLong() * frameRate.coerceAtLeast(1))
    return when {
        bitsPerPixel >= 0.20 -> 88
        bitsPerPixel >= 0.12 -> 82
        bitsPerPixel >= 0.08 -> 76
        bitsPerPixel >= 0.05 -> 70
        bitsPerPixel >= 0.03 -> 62
        else -> 54
    }
}

/**
 * Encodes the poster video to [out]. [audio] is the song source to cut
 * from [audioStartMs], or null for silence. Throws [PosterEncodeException]
 * with a stage detail when the video itself cannot be encoded; an audio
 * failure alone never fails the export.
 */
internal suspend fun encodePosterVideoDirect(
    context: Context,
    renderer: PosterRenderer,
    width: Int,
    height: Int,
    durationSeconds: Int,
    frameRate: Int,
    videoBitrate: Int,
    audioBitrate: Int,
    constantBitrate: Boolean = false,
    iFrameIntervalSeconds: Int,
    audio: PosterAudio?,
    audioStartMs: Long,
    out: File,
    onProgress: (Int) -> Unit,
    // The most the video may spend and stay inside its budget: an
    // encoder whose own bitrate floor sits above the starting
    // bitrate may be raised as far as this ceiling and no further
    // on the budgeted rungs.
    bitrateCeiling: Int = videoBitrate,
): DirectVideoResult = withContext(Dispatchers.Default) {
    val folder = out.parentFile ?: context.cacheDir
    val silentFile = File(folder, "poster-video-silent.mp4")
    val videoShare = if (audio == null) 100 else 78
    var lastConfigError: Exception? = null
    var encoded: Pair<PosterEncodeConfig, String>? = null
    // A refused rung restarts its own progress; the bar the editor
    // shows only ever moves forward.
    var furthestProgress = -1
    fun report(progress: Int) {
        if (progress > furthestProgress) {
            furthestProgress = progress
            onProgress(progress)
        }
    }
    for (config in posterEncodeLadder(width, height, frameRate, videoBitrate, constantBitrate)) {
        try {
            val encoderName = encodeVideoOnly(
                renderer, config, durationSeconds, iFrameIntervalSeconds,
                bitrateCeiling, silentFile,
            ) { progress -> report(progress * videoShare / 100) }
            encoded = config to encoderName
            break
        } catch (e: PosterEncoderConfigException) {
            // This device's encoders refused this configuration; the
            // next rung changes the mode, the rate or the frame that
            // was refused, and the result names the rung that finally
            // encoded instead of hiding the step down.
            lastConfigError = e
        }
    }
    val (configUsed, encoderName) = encoded ?: throw PosterEncodeException(
        "No H.264 encoder accepted ${width}x$height: ${lastConfigError?.message}",
        lastConfigError,
    )
    if (audio == null) {
        moveFile(silentFile, out)
        onProgress(100)
        return@withContext DirectVideoResult(
            false, configUsed.frameRate, encoderName,
            configUsed.width, configUsed.height,
        )
    }
    // The song, cut to the chosen stretch as AAC, then remuxed beside
    // the video. Either stage failing leaves the silent video standing.
    val audioFile = File(folder, "poster-audio.m4a")
    val audioError = runCatching {
        val cut = transformPosterAudio(
            context, audio, audioStartMs, durationSeconds * 1000L, audioFile,
            { progress -> onProgress(videoShare + progress * 14 / 100) },
            audioBitrate,
        )
        if (!cut) throw PosterEncodeException("audio cut produced no file")
        remuxVideoAndAudio(silentFile, audioFile, out)
        check(out.length() > 0L) { "remuxed file is empty" }
    }.exceptionOrNull()
    runCatching { audioFile.delete() }
    if (audioError != null) {
        if (audioError is CancellationException) throw audioError
        recordPosterExportError("audio: ${audioError.message}")
        moveFile(silentFile, out)
        onProgress(100)
        return@withContext DirectVideoResult(
            false, configUsed.frameRate, encoderName,
            configUsed.width, configUsed.height,
        )
    }
    runCatching { silentFile.delete() }
    onProgress(100)
    DirectVideoResult(
        true, configUsed.frameRate, encoderName,
        configUsed.width, configUsed.height,
    )
}

private fun moveFile(from: File, to: File) {
    if (to.exists()) to.delete()
    if (!from.renameTo(to)) {
        from.inputStream().use { input -> to.outputStream().use { input.copyTo(it) } }
        from.delete()
    }
    check(to.length() > 0L) { "encoded file is empty" }
}

/**
 * Video only, at exactly [config]. Returns the encoder's name.
 * Throws [PosterEncoderConfigException] when every candidate encoder
 * refuses the configuration, at configure time or with a codec
 * exception once frames start, so the caller can move to the next
 * rung of the ladder; a renderer or file failure is a
 * [PosterEncodeException] and stops the export honestly.
 */
private suspend fun encodeVideoOnly(
    renderer: PosterRenderer,
    config: PosterEncodeConfig,
    durationSeconds: Int,
    iFrameIntervalSeconds: Int,
    bitrateCeiling: Int,
    out: File,
    onProgress: (Int) -> Unit,
): String {
    val candidates = avcEncodersFor(config, bitrateCeiling)
    if (candidates.isEmpty()) {
        throw PosterEncoderConfigException(
            "no surface H.264 encoder for ${config.width}x${config.height} " +
                "at ${config.frameRate} fps in ${config.mode} mode",
        )
    }
    var configError: Exception? = null
    for (candidate in candidates) {
        try {
            encodeWithEncoder(
                candidate, renderer, config, durationSeconds,
                iFrameIntervalSeconds, out, onProgress,
            )
            return candidate.name
        } catch (e: PosterEncoderConfigException) {
            configError = e
        }
    }
    throw PosterEncoderConfigException(
        "encoders refused ${config.width}x${config.height} at " +
            "${config.frameRate} fps in ${config.mode} mode: ${configError?.message}",
        configError,
    )
}

/** An encoder that claims [PosterEncodeConfig], with the rate it will be handed. */
private data class PosterEncoderChoice(
    val name: String,
    /** The bitrate after the encoder's own range had its say. */
    val bitrate: Int,
    /** The constant-quality value, clamped to the encoder's range; CQ only. */
    val quality: Int,
)

/**
 * Surface-capable H.264 encoders that claim this configuration,
 * hardware first. The claim is checked whole, not just size and rate:
 * the bitrate mode must be one the encoder offers, because handing a
 * constant-bitrate format to an encoder that only offers variable
 * bitrate is a configure-time codec exception on exactly the vendor
 * encoders a budgeted motion photo meets, and no frame-rate step
 * down changes that. The bitrate is clamped into the encoder's own
 * range, raised to its floor only as far as [bitrateCeiling] allows
 * so the budget is not spent past on a rung a smaller frame could
 * have saved; an encoder whose floor sits above the ceiling is not
 * a candidate for this rung at all. The software encoder stays in
 * the list last: a slow success beats a fast failure, and it is only
 * reached when every hardware encoder has refused.
 */
private fun avcEncodersFor(
    config: PosterEncodeConfig,
    bitrateCeiling: Int,
): List<PosterEncoderChoice> {
    val infos = runCatching {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.toList()
    }.getOrDefault(emptyList())
    val choices = mutableListOf<Pair<Boolean, PosterEncoderChoice>>()
    for (info in infos) {
        if (!info.isEncoder) continue
        val choice = runCatching {
            val caps = info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
            val surface = caps.colorFormats.any {
                it == MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface
            }
            val video = caps.videoCapabilities ?: return@runCatching null
            if (!surface || !video.isSizeSupported(config.width, config.height)) {
                return@runCatching null
            }
            val rateSupported = runCatching {
                video.getSupportedFrameRatesFor(config.width, config.height)
                    .contains(config.frameRate.toDouble())
            }.getOrDefault(true)
            if (!rateSupported) return@runCatching null
            val mode = when (config.mode) {
                PosterBitrateMode.CBR ->
                    MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR
                PosterBitrateMode.VBR ->
                    MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR
                PosterBitrateMode.CQ ->
                    MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CQ
            }
            val encoderCaps = caps.encoderCapabilities
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                encoderCaps != null && !encoderCaps.isBitrateModeSupported(mode)
            ) {
                return@runCatching null
            }
            // Constant quality needs the quality key and range, which
            // arrive with Android 12; below that the rung is skipped
            // rather than handed a format the encoder cannot read.
            if (config.mode == PosterBitrateMode.CQ &&
                Build.VERSION.SDK_INT < Build.VERSION_CODES.S
            ) {
                return@runCatching null
            }
            val range = video.bitrateRange
            val bitrate = when {
                config.bitrate < range.lower ->
                    if (range.lower <= maxOf(bitrateCeiling, config.bitrate)) {
                        range.lower
                    } else {
                        return@runCatching null
                    }
                config.bitrate > range.upper -> range.upper
                else -> config.bitrate
            }
            var quality = posterCqQuality(
                config.width, config.height, config.frameRate, config.bitrate,
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && encoderCaps != null) {
                val qualityRange = runCatching { encoderCaps.qualityRange }.getOrNull()
                if (qualityRange != null) {
                    quality = quality.coerceIn(qualityRange.lower, qualityRange.upper)
                }
            }
            PosterEncoderChoice(info.name, bitrate, quality)
        }.getOrNull() ?: continue
        val hardware = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            info.isHardwareAccelerated
        } else {
            isHardwareEncoderName(info.name)
        }
        choices += hardware to choice
    }
    return choices.sortedByDescending { it.first }.map { it.second }
}

private suspend fun encodeWithEncoder(
    choice: PosterEncoderChoice,
    renderer: PosterRenderer,
    config: PosterEncodeConfig,
    durationSeconds: Int,
    iFrameIntervalSeconds: Int,
    out: File,
    onProgress: (Int) -> Unit,
) {
    val encoderName = choice.name
    val width = config.width
    val height = config.height
    val frameRate = config.frameRate
    // Chosen by posterVideoBitrate for this frame, rate and duration,
    // then clamped to this encoder's own range: a motion photo
    // arrives budgeted whole, so the encoder cannot spend past its
    // share on the rungs that keep the budget, and a step down the
    // ladder keeps the same total bitrate over fewer frames or a
    // smaller frame, so the file size the editor estimated is the
    // file size that lands.
    val bitrate = choice.bitrate
    val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height)
        .apply {
            setInteger(
                MediaFormat.KEY_COLOR_FORMAT,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface,
            )
            // Constant quality is told a quality, not a bitrate;
            // handing it both is a format some encoders refuse.
            if (config.mode == PosterBitrateMode.CQ) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setInteger(MediaFormat.KEY_QUALITY, choice.quality)
                }
            } else {
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
            }
            setInteger(MediaFormat.KEY_FRAME_RATE, frameRate)
            // A motion photo plays from its first frame in the
            // gallery, so its keyframes stand two seconds apart
            // instead of one: half the full frames in a file whose
            // whole point is staying small. A plain video keeps
            // one second seeks.
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, iFrameIntervalSeconds)
            setInteger(
                MediaFormat.KEY_BITRATE_MODE,
                when (config.mode) {
                    PosterBitrateMode.CBR ->
                        MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR
                    PosterBitrateMode.VBR ->
                        MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR
                    PosterBitrateMode.CQ ->
                        MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CQ
                },
            )
            // Exactly the picked rate, never an unbounded operating
            // rate: vendor encoders that reject the latter accept this.
            setInteger(MediaFormat.KEY_OPERATING_RATE, frameRate)
            setInteger(MediaFormat.KEY_PRIORITY, 1)
            val profiles = runCatching {
                MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
                    .firstOrNull { it.name == encoderName }
                    ?.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
                    ?.profileLevels?.map { it.profile }.orEmpty()
            }.getOrDefault(emptyList())
            val profile = when {
                profiles.contains(MediaCodecInfo.CodecProfileLevel.AVCProfileHigh) ->
                    MediaCodecInfo.CodecProfileLevel.AVCProfileHigh
                profiles.contains(MediaCodecInfo.CodecProfileLevel.AVCProfileMain) ->
                    MediaCodecInfo.CodecProfileLevel.AVCProfileMain
                else -> MediaCodecInfo.CodecProfileLevel.AVCProfileBaseline
            }
            setInteger(MediaFormat.KEY_PROFILE, profile)
        }
    val codec = try {
        MediaCodec.createByCodecName(encoderName).apply {
            configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        }
    } catch (e: Exception) {
        throw PosterEncoderConfigException("$encoderName configure: ${e.message}", e)
    }
    var muxer: MediaMuxer? = null
    var egl: EncoderEgl? = null
    var started = false
    try {
        val surface = codec.createInputSurface()
        codec.start()
        started = true
        egl = EncoderEgl(surface, width, height)
        if (out.exists()) out.delete()
        muxer = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val drain = EncoderDrain(codec, muxer)
        val totalFrames = (durationSeconds.toLong() * frameRate).coerceAtLeast(1L)
        var lastProgress = -1
        // Two frame bitmaps in a pipeline: while the encoder surface
        // uploads and drains one frame, the next already renders into
        // the other on a second thread. Rendering a full poster frame
        // in software and then waiting on the upload, strictly in
        // series, was the export's pace; the static layers inside the
        // renderer are cached either way, and every frame still
        // renders at its own moment on the poster's clock.
        coroutineScope {
            val frames = List(2) {
                Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            }
            fun renderAsync(index: Long): Deferred<Bitmap> =
                async(Dispatchers.Default) {
                    val bitmap = frames[(index % 2L).toInt()]
                    renderer.renderInto(bitmap, index.toFloat() / frameRate)
                    bitmap
                }
            var pending = renderAsync(0L)
            var index = 0L
            while (index < totalFrames) {
                currentCoroutineContext().ensureActive()
                val frame = pending.await()
                if (index + 1L < totalFrames) {
                    pending = renderAsync(index + 1L)
                }
                egl.drawFrame(frame)
                egl.setPresentationTime(index * 1_000_000_000L / frameRate)
                egl.swapBuffers()
                drain.drain(endOfStream = false)
                index++
                val progress = (index * 100 / totalFrames).toInt()
                if (progress != lastProgress) {
                    lastProgress = progress
                    onProgress(progress)
                }
            }
        }
        codec.signalEndOfInputStream()
        drain.drain(endOfStream = true)
        if (!drain.muxerStarted || drain.samplesWritten == 0L) {
            throw PosterEncoderConfigException("$encoderName produced no samples")
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: PosterEncoderConfigException) {
        throw e
    } catch (e: MediaCodec.CodecException) {
        // The encoder accepted the format and then refused it once
        // frames ran, which is the same refusal arriving late: the
        // next rung changes the configuration instead of the export
        // dying here with the codec exception as its whole story.
        throw PosterEncoderConfigException("$encoderName encode: ${e.message}", e)
    } catch (e: PosterEncodeException) {
        throw e
    } catch (e: Exception) {
        throw PosterEncodeException("$encoderName encode: ${e.message}", e)
    } finally {
        runCatching { egl?.release() }
        if (started) runCatching { codec.stop() }
        runCatching { codec.release() }
        runCatching { muxer?.stop() }
        runCatching { muxer?.release() }
    }
    if (out.length() == 0L) {
        throw PosterEncoderConfigException("$encoderName wrote an empty file")
    }
}

/** Pulls encoded samples out of [codec] into [muxer] as they arrive. */
private class EncoderDrain(
    private val codec: MediaCodec,
    private val muxer: MediaMuxer,
) {
    private val info = MediaCodec.BufferInfo()
    private var trackIndex = -1
    var muxerStarted = false
        private set
    var samplesWritten = 0L
        private set

    fun drain(endOfStream: Boolean) {
        while (true) {
            val index = codec.dequeueOutputBuffer(info, if (endOfStream) 10_000L else 0L)
            when {
                index == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) return
                    // At end of stream a silent encoder is a failure the
                    // caller hears about through the sample count.
                    if (samplesWritten > 0L && muxerStarted) return
                    throw PosterEncoderConfigException("encoder stalled at end of stream")
                }
                index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    check(!muxerStarted) { "encoder format changed twice" }
                    trackIndex = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                    muxerStarted = true
                }
                index >= 0 -> {
                    val buffer = codec.getOutputBuffer(index)
                    if (buffer != null && info.size > 0 &&
                        info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0
                    ) {
                        check(muxerStarted) { "sample before encoder format" }
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        muxer.writeSampleData(trackIndex, buffer, info)
                        samplesWritten++
                    }
                    codec.releaseOutputBuffer(index, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
                else -> Unit
            }
        }
    }
}

/** Copies the video track of [videoFile] and the audio of [audioFile] into [out]. */
private fun remuxVideoAndAudio(videoFile: File, audioFile: File, out: File) {
    val videoExtractor = MediaExtractor()
    val audioExtractor = MediaExtractor()
    var muxer: MediaMuxer? = null
    try {
        videoExtractor.setDataSource(videoFile.path)
        audioExtractor.setDataSource(audioFile.path)
        val videoTrack = selectTrack(videoExtractor, "video/")
            ?: throw PosterEncodeException("encoded video has no video track")
        val audioTrack = selectTrack(audioExtractor, "audio/")
            ?: throw PosterEncodeException("cut audio has no audio track")
        if (out.exists()) out.delete()
        muxer = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val videoOut = muxer.addTrack(videoExtractor.getTrackFormat(videoTrack))
        val audioOut = muxer.addTrack(audioExtractor.getTrackFormat(audioTrack))
        muxer.start()
        copyInterleaved(videoExtractor, videoOut, audioExtractor, audioOut, muxer)
    } finally {
        runCatching { muxer?.stop() }
        runCatching { muxer?.release() }
        videoExtractor.release()
        audioExtractor.release()
    }
}

private fun selectTrack(extractor: MediaExtractor, prefix: String): Int? {
    for (index in 0 until extractor.trackCount) {
        val mime = extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME) ?: continue
        if (mime.startsWith(prefix)) {
            extractor.selectTrack(index)
            return index
        }
    }
    return null
}

private fun copyInterleaved(
    first: MediaExtractor,
    firstOut: Int,
    second: MediaExtractor,
    secondOut: Int,
    muxer: MediaMuxer,
) {
    val buffer = ByteBuffer.allocate(4 * 1024 * 1024)
    val info = MediaCodec.BufferInfo()
    var firstDone = false
    var secondDone = false
    while (!firstDone || !secondDone) {
        val takeFirst = when {
            firstDone -> false
            secondDone -> true
            else -> first.sampleTime <= second.sampleTime
        }
        val extractor = if (takeFirst) first else second
        buffer.clear()
        val size = extractor.readSampleData(buffer, 0)
        if (size < 0) {
            if (takeFirst) firstDone = true else secondDone = true
            continue
        }
        info.offset = 0
        info.size = size
        info.presentationTimeUs = extractor.sampleTime.coerceAtLeast(0L)
        info.flags = if (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) {
            MediaCodec.BUFFER_FLAG_KEY_FRAME
        } else {
            0
        }
        muxer.writeSampleData(if (takeFirst) firstOut else secondOut, buffer, info)
        extractor.advance()
    }
}

/**
 * The encoder input surface over EGL: one textured quad, the rendered
 * bitmap uploaded per frame. The bitmap is the renderer's own cached
 * composition, so the upload is the only full-frame cost left here.
 */
private class EncoderEgl(surface: Surface, private val width: Int, private val height: Int) {
    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var context: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var program = 0
    private var texture = 0
    private var textureUploaded = false
    private val vertices: FloatBuffer = floatBuffer(
        floatArrayOf(
            -1f, -1f, 0f, 1f,
            1f, -1f, 1f, 1f,
            -1f, 1f, 0f, 0f,
            1f, 1f, 1f, 0f,
        ),
    )

    init {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        check(display != EGL14.EGL_NO_DISPLAY) { "no EGL display" }
        val version = IntArray(2)
        check(EGL14.eglInitialize(display, version, 0, version, 1)) { "EGL init failed" }
        val configAttribs = intArrayOf(
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL_RECORDABLE_ANDROID, 1,
            EGL14.EGL_NONE,
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        check(
            EGL14.eglChooseConfig(display, configAttribs, 0, configs, 0, 1, count, 0) &&
                count[0] > 0,
        ) { "no recordable EGL config" }
        val config = configs[0]
        context = EGL14.eglCreateContext(
            display, config, EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0,
        )
        check(context != EGL14.EGL_NO_CONTEXT) { "EGL context failed" }
        eglSurface = EGL14.eglCreateWindowSurface(
            display, config, surface, intArrayOf(EGL14.EGL_NONE), 0,
        )
        check(eglSurface != EGL14.EGL_NO_SURFACE) { "EGL surface failed" }
        check(EGL14.eglMakeCurrent(display, eglSurface, eglSurface, context)) {
            "EGL make current failed"
        }
        program = buildProgram()
        val textures = IntArray(1)
        GLES20.glGenTextures(1, textures, 0)
        texture = textures[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture)
        GLES20.glTexParameteri(
            GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR,
        )
        GLES20.glTexParameteri(
            GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR,
        )
        GLES20.glTexParameteri(
            GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE,
        )
        GLES20.glTexParameteri(
            GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE,
        )
        GLES20.glViewport(0, 0, width, height)
    }

    fun drawFrame(bitmap: Bitmap) {
        GLES20.glUseProgram(program)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture)
        if (textureUploaded) {
            GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, bitmap)
        } else {
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
            textureUploaded = true
        }
        val position = GLES20.glGetAttribLocation(program, "aPosition")
        val texCoord = GLES20.glGetAttribLocation(program, "aTexCoord")
        vertices.position(0)
        GLES20.glEnableVertexAttribArray(position)
        GLES20.glVertexAttribPointer(position, 2, GLES20.GL_FLOAT, false, 16, vertices)
        vertices.position(2)
        GLES20.glEnableVertexAttribArray(texCoord)
        GLES20.glVertexAttribPointer(texCoord, 2, GLES20.GL_FLOAT, false, 16, vertices)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(position)
        GLES20.glDisableVertexAttribArray(texCoord)
    }

    fun setPresentationTime(nanos: Long) {
        android.opengl.EGLExt.eglPresentationTimeANDROID(display, eglSurface, nanos)
    }

    fun swapBuffers() {
        check(EGL14.eglSwapBuffers(display, eglSurface)) { "encoder surface swap failed" }
    }

    fun release() {
        if (display != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(
                display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT,
            )
            if (eglSurface != EGL14.EGL_NO_SURFACE) {
                EGL14.eglDestroySurface(display, eglSurface)
            }
            if (context != EGL14.EGL_NO_CONTEXT) {
                EGL14.eglDestroyContext(display, context)
            }
            EGL14.eglTerminate(display)
        }
        display = EGL14.EGL_NO_DISPLAY
        context = EGL14.EGL_NO_CONTEXT
        eglSurface = EGL14.EGL_NO_SURFACE
    }

    private fun buildProgram(): Int {
        val vertex = compileShader(
            GLES20.GL_VERTEX_SHADER,
            """
            attribute vec4 aPosition;
            attribute vec2 aTexCoord;
            varying vec2 vTexCoord;
            void main() {
                gl_Position = aPosition;
                vTexCoord = aTexCoord;
            }
            """.trimIndent(),
        )
        val fragment = compileShader(
            GLES20.GL_FRAGMENT_SHADER,
            """
            precision mediump float;
            varying vec2 vTexCoord;
            uniform sampler2D uTexture;
            void main() {
                gl_FragColor = texture2D(uTexture, vTexCoord);
            }
            """.trimIndent(),
        )
        val id = GLES20.glCreateProgram()
        GLES20.glAttachShader(id, vertex)
        GLES20.glAttachShader(id, fragment)
        GLES20.glLinkProgram(id)
        val status = IntArray(1)
        GLES20.glGetProgramiv(id, GLES20.GL_LINK_STATUS, status, 0)
        check(status[0] != 0) { "GL program link failed" }
        return id
    }

    private fun compileShader(type: Int, source: String): Int {
        val id = GLES20.glCreateShader(type)
        GLES20.glShaderSource(id, source)
        GLES20.glCompileShader(id)
        val status = IntArray(1)
        GLES20.glGetShaderiv(id, GLES20.GL_COMPILE_STATUS, status, 0)
        check(status[0] != 0) { "GL shader compile failed" }
        return id
    }

    private fun floatBuffer(values: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(values.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(values)
                position(0)
            }

    private companion object {
        const val EGL_RECORDABLE_ANDROID = 0x3142
    }
}
