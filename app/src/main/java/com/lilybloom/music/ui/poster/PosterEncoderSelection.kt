package com.lilybloom.music.ui.poster

import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.view.Surface
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal fun moveFile(from: File, to: File) {
    if (to.exists()) to.delete()
    if (!from.renameTo(to)) {
        from.inputStream().use { input -> to.outputStream().use { input.copyTo(it) } }
        from.delete()
    }
    check(to.length() > 0L) { "encoded file is empty" }
}

/** Video only, at exactly [config]. */
internal suspend fun encodeVideoOnly(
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

/** Surface-capable H.264 encoders that claim this configuration, hardware first. */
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

internal suspend fun encodeWithEncoder(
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
    val bitrate = choice.bitrate
    val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height)
        .apply {
            setInteger(
                MediaFormat.KEY_COLOR_FORMAT,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface,
            )
            if (config.mode == PosterBitrateMode.CQ) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setInteger(MediaFormat.KEY_QUALITY, choice.quality)
                }
            } else {
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
            }
            setInteger(MediaFormat.KEY_FRAME_RATE, frameRate)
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
