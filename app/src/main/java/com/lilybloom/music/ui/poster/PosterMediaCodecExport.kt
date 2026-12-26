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


/** The poster's video through the device's hardware H.264 encoder. */

/** An export stage failed, with the detail the editor can show. */
internal class PosterEncodeException(message: String, cause: Throwable? = null) :
    Exception(message, cause)

/** The chosen encoder refused its configuration before any frame ran. */
internal class PosterEncoderConfigException(message: String, cause: Throwable? = null) :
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

/** One rung of the encode ladder: a whole configuration an encoder is asked to accept. */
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

/** Frame rates to try for [requested]: the request first. */
internal fun posterFrameRateAttempts(requested: Int): List<Int> =
    (listOf(requested) + POSTER_FRAME_RATES.filter { it < requested }.sortedDescending())
        .distinct()

/** [value] scaled by [numerator]/[denominator], even and never below 176. */
private fun scaledEven(value: Int, numerator: Int, denominator: Int): Int =
    ((value * numerator / denominator) and 1.inv()).coerceAtLeast(176)

/** The configurations to try, best first, for a poster video of [width] by [height] at. */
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
        // The half frame at 24 fps is the final rung below, after CQ.
        if (denominator == 2 && calmFps == 24) continue
        add(
            scaledEven(width, numerator, denominator),
            scaledEven(height, numerator, denominator),
            calmFps, bitrate, PosterBitrateMode.VBR,
        )
    }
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

/** The constant-quality value that spends about [bitrate] over a [width] by [height] frame. */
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

/** Encodes the poster video to [out]. */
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
    bitrateCeiling: Int = videoBitrate,
): DirectVideoResult = withContext(Dispatchers.Default) {
    val folder = out.parentFile ?: context.cacheDir
    val silentFile = File(folder, "poster-video-silent.mp4")
    val videoShare = if (audio == null) 100 else 78
    var lastConfigError: Exception? = null
    var encoded: Pair<PosterEncodeConfig, String>? = null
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
