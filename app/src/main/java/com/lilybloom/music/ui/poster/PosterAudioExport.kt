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

/** The cards and person over every frame, on the video's own clock. */
@androidx.annotation.OptIn(UnstableApi::class)
internal class PosterOverlay(
    private val renderer: PosterRenderer,
    width: Int,
    height: Int,
    frameRate: Int,
) : BitmapOverlay() {
    private val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    private var drawnAtUs = Long.MIN_VALUE

    // Redrawn once per encoded frame at the chosen rate, so a 90 or 120 fps
    // export really moves at that rate; the overlay uploads on generation
    // change, so an unchanged bitmap costs nothing.
    private val redrawIntervalUs = (900_000L / frameRate.coerceAtLeast(1)).coerceAtLeast(1L)

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        if (presentationTimeUs - drawnAtUs >= redrawIntervalUs || drawnAtUs == Long.MIN_VALUE) {
            renderer.renderInto(bitmap, presentationTimeUs / 1_000_000f, PosterRenderer.Mode.OVERLAY)
            drawnAtUs = presentationTimeUs
        }
        return bitmap
    }
}

/** Marks the song's own items for [PosterRoutingSourceFactory]. */
internal object PosterSongAudio

internal class PosterAudio(val factory: DataSource.Factory?, val uri: Uri)

/** Where the first song's audio is read from: a device file directly. */
internal fun posterAudioFor(song: Song): PosterAudio? {
    song.localUri?.let { return PosterAudio(null, Uri.parse(it)) }
    val id = song.videoId
    if (id.isBlank() || id.contains("://") || id.contains(':')) return null
    val (factory, uri) = AudioCache.opusShareSource(id) ?: return null
    return PosterAudio(factory, uri)
}

/** The song's items through its own chain, everything else through a plain one. */
@androidx.annotation.OptIn(UnstableApi::class)
private class PosterRoutingSourceFactory(
    private val plain: MediaSource.Factory,
    private val song: MediaSource.Factory,
) : MediaSource.Factory {
    override fun setDrmSessionManagerProvider(provider: DrmSessionManagerProvider): MediaSource.Factory = apply {
        plain.setDrmSessionManagerProvider(provider)
        song.setDrmSessionManagerProvider(provider)
    }

    override fun setLoadErrorHandlingPolicy(policy: LoadErrorHandlingPolicy): MediaSource.Factory = apply {
        plain.setLoadErrorHandlingPolicy(policy)
        song.setLoadErrorHandlingPolicy(policy)
    }

    override fun getSupportedTypes(): IntArray = plain.supportedTypes

    override fun createMediaSource(mediaItem: MediaItem): MediaSource =
        if (mediaItem.localConfiguration?.tag === PosterSongAudio) song.createMediaSource(mediaItem)
        else plain.createMediaSource(mediaItem)
}

/** The song's chosen stretch as an AAC file, cut through the same source chain the video export
 * reads, for the direct encoder to remux beside its video. True only when a non-empty file stands. */
@androidx.annotation.OptIn(UnstableApi::class)
internal suspend fun transformPosterAudio(
    context: Context,
    audio: PosterAudio,
    audioStartMs: Long,
    durationMs: Long,
    out: File,
    onProgress: (Int) -> Unit,
    audioBitrate: Int = POSTER_VIDEO_AUDIO_BITRATE,
): Boolean {
    val item = EditedMediaItem.Builder(
        MediaItem.Builder()
            .setUri(audio.uri)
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
    val composition = Composition.Builder(
        listOf(EditedMediaItemSequence.Builder(item).build()),
    ).build()
    val songFactory: MediaSource.Factory = audio.factory
        ?.let { DefaultMediaSourceFactory(it) }
        ?: DefaultMediaSourceFactory(context)
    val outcome = transformPoster(
        context, composition, songFactory, out, 0, audioBitrate, 1f, true,
        onProgress,
    )
    if (!outcome.success) {
        recordPosterExportError("audio cut: ${outcome.error}")
        return false
    }
    return out.length() > 0L
}

@androidx.annotation.OptIn(UnstableApi::class)
internal suspend fun transformPoster(
    context: Context,
    composition: Composition,
    songFactory: MediaSource.Factory,
    out: File,
    videoBitrate: Int,
    audioBitrate: Int,
    iFrameIntervalSeconds: Float,
    portraitEncoding: Boolean,
    onProgress: (Int) -> Unit,
    mode: PosterBitrateMode = PosterBitrateMode.VBR,
): TransformOutcome = withContext(Dispatchers.Main) {
    suspendCancellableCoroutine { continuation ->
        val progressHolder = ProgressHolder()
        val handler = Handler(Looper.getMainLooper())
        var lastProgress = -1
        var transformerRef: Transformer? = null
        val progressRunnable = object : Runnable {
            override fun run() {
                if (!continuation.isActive) return
                val transformer = transformerRef
                if (transformer != null) {
                    val state = transformer.getProgress(progressHolder)
                    if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                        val progress = progressHolder.progress
                        if (progress != lastProgress) {
                            lastProgress = progress
                            onProgress(progress)
                        }
                    }
                }
                handler.postDelayed(this, 120)
            }
        }
        val transformer = Transformer.Builder(context)
            .setPortraitEncodingEnabled(portraitEncoding)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .setAssetLoaderFactory(
                DefaultAssetLoaderFactory(
                    context,
                    DefaultDecoderFactory.Builder(context).build(),
                    Clock.DEFAULT,
                    PosterRoutingSourceFactory(DefaultMediaSourceFactory(context), songFactory),
                    DataSourceBitmapLoader(context),
                ),
            )
            .setEncoderFactory(
                DefaultEncoderFactory.Builder(context)
                    .setEnableFallback(true)
                    .setRequestedVideoEncoderSettings(
                        VideoEncoderSettings.Builder()
                            .setBitrate(videoBitrate.coerceAtLeast(200_000))
                            .setBitrateMode(
                                when (mode) {
                                    PosterBitrateMode.CBR ->
                                        android.media.MediaCodecInfo
                                            .EncoderCapabilities.BITRATE_MODE_CBR
                                    PosterBitrateMode.CQ ->
                                        android.media.MediaCodecInfo
                                            .EncoderCapabilities.BITRATE_MODE_CQ
                                    PosterBitrateMode.VBR ->
                                        android.media.MediaCodecInfo
                                            .EncoderCapabilities.BITRATE_MODE_VBR
                                },
                            )
                            .setiFrameIntervalSeconds(iFrameIntervalSeconds)
                            .build(),
                    )
                    .setRequestedAudioEncoderSettings(
                        AudioEncoderSettings.Builder()
                            .setBitrate(audioBitrate)
                            .build(),
                    )
                    .build(),
            )
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    handler.removeCallbacks(progressRunnable)
                    onProgress(100)
                    if (continuation.isActive) {
                        continuation.resume(TransformOutcome(true, null, false))
                    }
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException,
                ) {
                    handler.removeCallbacks(progressRunnable)
                    if (continuation.isActive) {
                        val detail = buildString {
                            append("code ")
                            append(exportException.errorCode)
                            exportException.message?.let { append(": ").append(it) }
                            exportException.cause?.message?.let {
                                append(" (").append(it).append(')')
                            }
                        }
                        val encoderRefusal =
                            exportException.errorCode == ExportException.ERROR_CODE_ENCODER_INIT_FAILED ||
                                exportException.errorCode == ExportException.ERROR_CODE_ENCODING_FAILED ||
                                exportException.errorCode == ExportException.ERROR_CODE_ENCODING_FORMAT_UNSUPPORTED
                        continuation.resume(
                            TransformOutcome(false, detail, encoderRefusal),
                        )
                    }
                }
            })
            .build()
        transformerRef = transformer
        out.delete()
        transformer.start(composition, out.path)
        handler.post(progressRunnable)
        continuation.invokeOnCancellation {
            handler.removeCallbacks(progressRunnable)
            Handler(Looper.getMainLooper()).post { transformer.cancel() }
        }
    }
}
