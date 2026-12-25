package com.lilybloom.music.ui.poster

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import androidx.core.content.FileProvider
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.Clock
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.transformer.AudioEncoderSettings
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultAssetLoaderFactory
import androidx.media3.transformer.DefaultDecoderFactory
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.playback.AudioCache
import com.lilybloom.music.ui.player.mp4Restamped
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** Getting a finished poster out of the app: a still image. */

/** The poster as a video. */
@androidx.annotation.OptIn(UnstableApi::class)
internal suspend fun exportPosterVideo(
    context: Context,
    renderer: PosterRenderer,
    ratio: PosterRatio,
    shortSide: Int,
    durationSeconds: Int,
    frameRate: Int,
    userVideo: Uri?,
    userVideoDurationMs: Long,
    song: Song?,
    silent: Boolean,
    audioStartMs: Long,
    onProgress: (Int) -> Unit,
    motionPhoto: Boolean = false,
    stillBytes: Long = -1L,
    videoBitrateOverride: Int? = null,
): PosterExportResult? {
    clearPosterExportError()
    val (width, height) = ratio.size(shortSide)
    val videoBitrate = videoBitrateOverride ?: posterVideoBitrate(
        width, height, frameRate, durationSeconds, motionPhoto,
        silent = silent || song == null,
        stillBytes = stillBytes,
    )
    val folder = File(context.cacheDir, SHARE_FOLDER).apply { mkdirs() }
    val out = File(folder, "poster.mp4")
    val audio = if (!silent && song != null) posterAudioFor(song) else null
    if (userVideo == null) {
        try {
            val direct = encodePosterVideoDirect(
                context = context,
                renderer = renderer.snapshot(),
                width = width,
                height = height,
                durationSeconds = durationSeconds,
                frameRate = frameRate,
                videoBitrate = videoBitrate,
                audioBitrate = posterAudioBitrate(motionPhoto),
                constantBitrate = motionPhoto,
                iFrameIntervalSeconds = if (motionPhoto) 2 else 1,
                audio = audio,
                audioStartMs = audioStartMs,
                out = out,
                onProgress = onProgress,
                bitrateCeiling = if (motionPhoto) {
                    maxOf(
                        videoBitrate,
                        motionPhotoBudgetBitrate(
                            width, height, durationSeconds,
                            silent = silent || song == null,
                            stillBytes = stillBytes,
                        ),
                    )
                } else {
                    videoBitrate
                },
            )
            return PosterExportResult(
                out, "video/mp4",
                audioIncluded = direct.audioIncluded || silent || song == null,
                frameRateUsed = direct.frameRateUsed,
                widthUsed = direct.widthUsed,
                heightUsed = direct.heightUsed,
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            recordPosterExportError(
                "direct encoder: ${e.message ?: e.javaClass.simpleName}; trying fallback",
            )
        }
    }
    return exportPosterVideoViaTransformer(
        context, renderer.snapshot(), width, height, durationSeconds,
        frameRate, userVideo, userVideoDurationMs, audio, silent || song == null,
        audioStartMs, out, onProgress, videoBitrate, posterAudioBitrate(motionPhoto),
        if (motionPhoto) 2f else 1f,
        constantBitrate = motionPhoto,
    )
}

/** The Transformer path: the user's clip behind the cards. */
@androidx.annotation.OptIn(UnstableApi::class)
private suspend fun exportPosterVideoViaTransformer(
    context: Context,
    renderer: PosterRenderer,
    width: Int,
    height: Int,
    durationSeconds: Int,
    frameRate: Int,
    userVideo: Uri?,
    userVideoDurationMs: Long,
    audio: PosterAudio?,
    silentExpected: Boolean,
    audioStartMs: Long,
    out: File,
    onProgress: (Int) -> Unit,
    videoBitrate: Int,
    audioBitrate: Int,
    iFrameIntervalSeconds: Float,
    constantBitrate: Boolean = false,
): PosterExportResult? {
    val durationMs = durationSeconds * 1000L
    val folder = out.parentFile ?: context.cacheDir
    val backdropFile: File? = if (userVideo == null) {
        withContext(Dispatchers.IO) {
            runCatching {
                val file = File(folder, "poster-backdrop.jpg")
                val picture = renderer.render(
                    width, height, mode = PosterRenderer.Mode.BACKGROUND,
                )
                file.outputStream().buffered().use { sink ->
                    check(picture.compress(Bitmap.CompressFormat.JPEG, 92, sink)) {
                        "backdrop JPEG encode failed"
                    }
                }
                file
            }.onFailure { error ->
                recordPosterExportError("backdrop: ${error.message}")
            }.getOrNull()
        } ?: return null
    } else {
        null
    }

    fun baseSequence(fps: Int): EditedMediaItemSequence = if (userVideo != null) {
        val clipMs = if (userVideoDurationMs > 0) minOf(userVideoDurationMs, durationMs) else durationMs
        val repeats = if (userVideoDurationMs > 0 && userVideoDurationMs < durationMs) {
            ((durationMs + userVideoDurationMs - 1) / userVideoDurationMs).toInt()
        } else {
            1
        }
        val items = List(repeats) { index ->
            val end = if (index == repeats - 1) {
                minOf(clipMs, durationMs - userVideoDurationMs * (repeats - 1))
            } else {
                clipMs
            }
            EditedMediaItem.Builder(
                MediaItem.Builder()
                    .setUri(userVideo)
                    .setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(0L)
                            .setEndPositionMs(end.coerceAtLeast(1L))
                            .build(),
                    )
                    .build(),
            )
                .setFrameRate(fps)
                .setRemoveAudio(true)
                .build()
        }
        EditedMediaItemSequence.Builder(items).build()
    } else {
        val still = EditedMediaItem.Builder(
            MediaItem.Builder()
                .setUri(Uri.fromFile(backdropFile!!))
                .setMimeType(MimeTypes.IMAGE_JPEG)
                .setImageDurationMs(durationMs)
                .build(),
        )
            .setFrameRate(fps)
            .build()
        EditedMediaItemSequence.Builder(still).build()
    }

    suspend fun attempt(
        withAudio: Boolean,
        config: PosterEncodeConfig,
    ): TransformOutcome {
        val sequences = mutableListOf(baseSequence(config.frameRate))
        var songFactory: MediaSource.Factory = DefaultMediaSourceFactory(context)
        if (withAudio) {
            val source = audio ?: return TransformOutcome(false, "no audio source", false)
            val item = EditedMediaItem.Builder(
                MediaItem.Builder()
                    .setUri(source.uri)
                    .setTag(PosterSongAudio)
                    .setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(audioStartMs)
                            .setEndPositionMs(audioStartMs + durationMs)
                            .build(),
                    )
                    .build(),
            )
                .setRemoveVideo(true)
                .build()
            sequences += EditedMediaItemSequence.Builder(item).build()
            source.factory?.let { songFactory = DefaultMediaSourceFactory(it) }
        }
        val composition = Composition.Builder(sequences)
            .setEffects(
                Effects(
                    emptyList(),
                    listOf(
                        OverlayEffect(
                            listOf(
                                PosterOverlay(
                                    renderer, config.width, config.height,
                                    config.frameRate,
                                ),
                            ),
                        ),
                        Presentation.createForWidthAndHeight(
                            config.width, config.height,
                            Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP,
                        ),
                    ),
                ),
            )
            .build()
        val portrait = transformPoster(
            context, composition, songFactory, out, config.bitrate, audioBitrate,
            iFrameIntervalSeconds, true, onProgress, config.mode,
        )
        if (portrait.success || config.height <= config.width ||
            !portrait.encoderRefusal
        ) {
            return portrait
        }
        return transformPoster(
            context, composition, songFactory, out, config.bitrate, audioBitrate,
            iFrameIntervalSeconds, false, onProgress, config.mode,
        )
    }

    var withAudio = audio != null
    val ladder = posterEncodeLadder(
        width, height, frameRate, videoBitrate, constantBitrate,
    ).filter { it.mode != PosterBitrateMode.CQ }
    for (config in ladder) {
        var outcome = attempt(withAudio, config)
        if (!outcome.success && withAudio && !outcome.encoderRefusal) {
            recordPosterExportError("video audio: ${outcome.error}; exporting silent")
            withAudio = false
            outcome = attempt(false, config)
        }
        if (outcome.success) {
            return PosterExportResult(
                out, "video/mp4",
                audioIncluded = withAudio || silentExpected,
                frameRateUsed = config.frameRate,
                widthUsed = config.width,
                heightUsed = config.height,
            )
        }
        recordPosterExportError(
            "video at ${config.frameRate} fps ${config.width}x${config.height} " +
                "${config.mode}: ${outcome.error}",
        )
        if (!outcome.encoderRefusal) return null
    }
    return null
}

/** One Transformer run: success, or the failure with its kind. */
internal data class TransformOutcome(
    val success: Boolean,
    val error: String?,
    /** True when an encoder refused, so a lower rate may succeed. */
    val encoderRefusal: Boolean,
)

/** The poster as a motion photo, in the Android Motion Photo format 1.0: the video is rendered
 * first by the same path the plain video export uses, then wrapped behind a JPEG still of the
 * poster's first frame. */
