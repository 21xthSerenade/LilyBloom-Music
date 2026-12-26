package com.lilybloom.music.ui.player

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
import androidx.core.content.FileProvider
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.Clock
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.transformer.DefaultAssetLoaderFactory
import androidx.media3.transformer.DefaultDecoderFactory
import com.lilybloom.music.data.DebugLog as Log
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.GaussianBlur
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbAdjustment
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.lilybloom.music.data.canvas.CanvasArtwork
import java.io.File
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.ceil
import kotlin.math.roundToLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext


/** A frame that can be drawn at any moment of the song, for the exporter. */
internal interface ShareFramePainter {
    val width: Int
    val height: Int

    /** The frame at [positionMs] (track time; null for the still frame). */
    fun render(positionMs: Long?, into: Bitmap? = null): Bitmap

    /** The frame at [positionMs] with its sub-millisecond part kept. */
    fun renderPrecise(positionMs: Float?, into: Bitmap? = null): Bitmap =
        render(positionMs?.roundToLong(), into)
}

/** The lyrics card as an MP4, ready for a story. */
@androidx.annotation.OptIn(UnstableApi::class)
internal suspend fun exportLyricsVideo(
    context: Context,
    request: LyricsShareRequest,
    clip: CanvasArtwork?,
    /** The card without its backdrop, drawn at any moment of the song. */
    painter: ShareFramePainter,
    /** A story: Apple's 3:4 rendition crops to 9:16 with less lost than its square one. */
    portrait: Boolean,
    onProgress: ((Int) -> Unit)? = null,
    /** Encoder bitrate; the lyric video studio asks by its quality choice. */
    bitrate: Int = VIDEO_BITRATE,
    /** A ready-made still for under the painter, when the painter draws its own opaque. */
    backdropBitmap: Bitmap? = null,
    fileName: String = VIDEO_FILE_NAME,
    /** Told whether the song itself made it in, so silence is never a surprise. */
    onAudioUsed: ((Boolean) -> Unit)? = null,
    /** Frames per second; the lyric video studio offers 24 to 120, ungated. */
    frameRate: Int = FRAME_RATE,
    /** The stretches that play, when the caller has already settled them (the lyric video. */
    timelineOverride: ShareTimeline? = null,
    /** How long an unsynced still is held, when the caller chose a length. */
    lengthOverrideMs: Long? = null,
): File? {
    val folder = File(context.cacheDir, SHARE_FOLDER).apply { mkdirs() }
    val out = File(folder, fileName)
    val timeline = timelineOverride ?: shareTimeline(request.lines)
    val width = painter.width and 1.inv()
    val height = painter.height and 1.inv()
    val overlay = SyncedOverlay(painter, timeline, width, height)
    val lengthMs = timeline?.durationMs ?: lengthOverrideMs ?: MIN_LENGTH_MS

    // The still backdrop, as an image the export can hold for the video's length.
    val backdrop = if (clip == null) {
        withContext(Dispatchers.IO) {
            runCatching {
                val file = File(folder, BACKDROP_FILE_NAME)
                val picture = backdropBitmap ?: renderLyricsShareBackdrop(request, height)
                file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
                file
            }.getOrNull()
        } ?: return null
    } else {
        null
    }
    val urls = clip?.let {
        listOfNotNull(it.portraitUrl.takeIf { portrait }, it.url, it.fallbackUrl).distinct()
    }

    val opus = timeline?.let { lyricSongAudioFor(request.song) }?.let { (factory, uri) ->
        ShareAudio(factory, uri, timeline)
    }

    suspend fun attempt(withAudio: Boolean): Boolean {
        val audio = if (withAudio) opus ?: return false else null
        if (backdrop != null) {
            val still = EditedMediaItem.Builder(
                MediaItem.Builder()
                    .setUri(Uri.fromFile(backdrop))
                    .setMimeType(MimeTypes.IMAGE_PNG)
                    .setImageDurationMs(lengthMs)
                    .build(),
            )
                .setFrameRate(frameRate)
                .setEffects(Effects(emptyList(), listOf(fit(width, height))))
                .build()
            return transform(context, EditedMediaItemSequence.Builder(still).build(), audio, overlay, out, width, height, onProgress, bitrate)
        }
        for (url in urls.orEmpty()) {
            val item = EditedMediaItem.Builder(MediaItem.fromUri(url))
                .setFrameRate(frameRate)
                .setRemoveAudio(true)
                .setEffects(clipEffects(width, height))
                .build()
            val video = if (audio != null) {
                EditedMediaItemSequence.Builder(item).setIsLooping(true).build()
            } else {
                val length = probeLengthMs(context, url) ?: continue
                val repeats = ceil(lengthMs / length.toDouble()).toInt().coerceAtLeast(1)
                EditedMediaItemSequence.Builder(List(repeats) { item }).build()
            }
            if (transform(context, video, audio, overlay, out, width, height, onProgress, bitrate)) return true
        }
        return false
    }

    if (opus != null && attempt(withAudio = true)) {
        onAudioUsed?.invoke(true)
        return out
    }
    val silent = attempt(withAudio = false)
    if (silent) onAudioUsed?.invoke(false)
    return if (silent) out else null
}

/** Scaled and cropped to fill the card's frame. */
@androidx.annotation.OptIn(UnstableApi::class)
private fun fit(width: Int, height: Int) =
    Presentation.createForWidthAndHeight(width, height, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP)

/** Blurred at a quarter of the size and scaled back up. */
@androidx.annotation.OptIn(UnstableApi::class)
private fun clipEffects(width: Int, height: Int) = Effects(
    emptyList(),
    listOf(
        fit((width / 4) and 1.inv(), (height / 4) and 1.inv()),
        GaussianBlur(BLUR_SIGMA),
        fit(width, height),
        RgbAdjustment.Builder().setRedScale(DIM).setGreenScale(DIM).setBlueScale(DIM).build(),
    ),
)

/** The card over every frame, drawn at the moment of the song that frame plays. */
@androidx.annotation.OptIn(UnstableApi::class)
private class SyncedOverlay(
    private val painter: ShareFramePainter,
    private val timeline: ShareTimeline?,
    width: Int,
    height: Int,
) : BitmapOverlay() {
    private val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    private var drawnAtUs: Long? = Long.MIN_VALUE

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        val key = if (timeline == null) null else presentationTimeUs
        if (key != drawnAtUs) {
            painter.renderPrecise(timeline?.trackMsAtFloat(presentationTimeUs), bitmap)
            drawnAtUs = key
        }
        return bitmap
    }
}

/** Which items are the song: those go through the player's chain, everything else. */
@androidx.annotation.OptIn(UnstableApi::class)
internal class RoutingSourceFactory(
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
        if (mediaItem.localConfiguration?.tag === SongAudio) song.createMediaSource(mediaItem)
        else plain.createMediaSource(mediaItem)
}


@androidx.annotation.OptIn(UnstableApi::class)
private suspend fun transform(
    context: Context,
    video: EditedMediaItemSequence,
    /** The Opus and the stretches to cut from it; null for a silent video. */
    audio: ShareAudio?,
    overlay: BitmapOverlay,
    out: File,
    width: Int,
    height: Int,
    onProgress: ((Int) -> Unit)? = null,
    bitrate: Int = VIDEO_BITRATE,
): Boolean {
    val sequences = mutableListOf(video)
    var songFactory: MediaSource.Factory = DefaultMediaSourceFactory(context)
    if (audio != null) {
        val pieces = audio.timeline.segments.map { (start, end) ->
            EditedMediaItem.Builder(
                MediaItem.Builder()
                    .setUri(audio.uri)
                    .setTag(SongAudio)
                    .setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(start.coerceAtLeast(0L))
                            .setEndPositionMs(end.coerceAtLeast(start + 1L))
                            .build(),
                    )
                    .build(),
            )
                .setRemoveVideo(true)
                .build()
        }
        sequences += EditedMediaItemSequence.Builder(pieces).build()
        songFactory = audio.factory?.let { DefaultMediaSourceFactory(it) }
            ?: DefaultMediaSourceFactory(context)
    }
    val composition = Composition.Builder(sequences)
        .setEffects(
            Effects(
                if (audio != null) {
                    listOf(EdgeFadeAudioProcessor(audio.timeline.durationMs))
                } else {
                    emptyList()
                },
                listOf(
                    OverlayEffect(listOf(overlay)),
                    Presentation.createForWidthAndHeight(
                        width, height, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP,
                    ),
                ),
            ),
        )
        .build()

    if (runTransform(context, composition, songFactory, out, true, onProgress, bitrate)) {
        return true
    }
    return height > width &&
        runTransform(context, composition, songFactory, out, false, onProgress, bitrate)
}

@androidx.annotation.OptIn(UnstableApi::class)
private suspend fun runTransform(
    context: Context,
    composition: Composition,
    songFactory: MediaSource.Factory,
    out: File,
    portraitEncoding: Boolean,
    onProgress: ((Int) -> Unit)?,
    bitrate: Int,
): Boolean {
    return withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { cont ->
            val progressHolder = ProgressHolder()
            val handler = Handler(Looper.getMainLooper())
            var lastProgress = -1
            var transformerRef: Transformer? = null
            val progressRunnable = object : Runnable {
                override fun run() {
                    if (!cont.isActive) return
                    val tf = transformerRef
                    if (tf != null) {
                        val state = tf.getProgress(progressHolder)
                        if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                            val p = progressHolder.progress
                            if (p != lastProgress) {
                                lastProgress = p
                                onProgress?.invoke(p)
                            }
                        }
                    }
                    handler.postDelayed(this, 100)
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
                        RoutingSourceFactory(DefaultMediaSourceFactory(context), songFactory),
                        DataSourceBitmapLoader(context),
                    ),
                )
                .setEncoderFactory(
                    DefaultEncoderFactory.Builder(context)
                        .setRequestedVideoEncoderSettings(
                            VideoEncoderSettings.Builder().setBitrate(bitrate).build(),
                        )
                        .build(),
                )
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        handler.removeCallbacks(progressRunnable)
                        onProgress?.invoke(100)
                        if (cont.isActive) cont.resume(true)
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException,
                    ) {
                        handler.removeCallbacks(progressRunnable)
                        Log.w(LYRICS_SHARE_TAG, "lyrics video export failed", exportException)
                        if (cont.isActive) cont.resume(false)
                    }
                })
                .build()
            transformerRef = transformer
            out.delete()
            transformer.start(composition, out.path)
            handler.post(progressRunnable)

            cont.invokeOnCancellation {
                handler.removeCallbacks(progressRunnable)
                Handler(Looper.getMainLooper()).post { transformer.cancel() }
            }
        }
    }
}


/** [video] handed to another app, through the same FileProvider folder the card goes. */
internal fun shareVideoIntent(context: Context, video: File): Intent? = runCatching {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", video)
    Intent(Intent.ACTION_SEND)
        .setType(VIDEO_MIME)
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
}.getOrNull()


/** The exported MP4 with its movie, track and media header creation and modification times. */
internal fun mp4Restamped(bytes: ByteArray, nowMs: Long): ByteArray {
    val out = bytes.copyOf()
    val macSeconds = nowMs / 1000 + 2_082_844_800L
    fun put32(at: Int, value: Long) {
        for (i in 0..3) out[at + i] = (value shr (24 - 8 * i)).toByte()
    }
    fun put64(at: Int, value: Long) {
        for (i in 0..7) out[at + i] = (value shr (56 - 8 * i)).toByte()
    }
    var i = 0
    while (i + 8 < out.size) {
        val type = String(out, i, 4, Charsets.US_ASCII)
        if (type == "mvhd" || type == "tkhd" || type == "mdhd") {
            when (out[i + 4].toInt()) {
                0 -> { put32(i + 8, macSeconds); put32(i + 12, macSeconds) }
                1 -> { put64(i + 8, macSeconds); put64(i + 16, macSeconds) }
            }
            i += 8
        } else {
            i++
        }
    }
    return out
}

/** Copies [video] into the device's Movies/LilyBloom Music, where a gallery will find it. */
internal suspend fun saveVideoToGallery(context: Context, video: File, label: String): Boolean =
    withContext(Dispatchers.IO) {
        val stampMs = System.currentTimeMillis()
        val name = "lilybloom-lyrics-${label.replace(' ', '-').lowercase(Locale.ROOT)}-$stampMs.mp4"
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val nowMs = stampMs
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, name)
                    put(MediaStore.Video.Media.MIME_TYPE, VIDEO_MIME)
                    put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/LilyBloom Music")
                    put(MediaStore.Video.Media.DATE_TAKEN, nowMs)
                    put(MediaStore.Video.Media.DATE_ADDED, nowMs / 1000)
                    put(MediaStore.Video.Media.DATE_MODIFIED, nowMs / 1000)
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val uri: Uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("no row")
                try {
                    val written = resolver.openOutputStream(uri)?.use { sink ->
                        sink.write(mp4Restamped(video.readBytes(), nowMs))
                        video.length()
                    } ?: error("no stream")
                    check(written == video.length()) { "short write" }
                    val published = resolver.update(
                        uri,
                        ContentValues().apply {
                            put(MediaStore.Video.Media.IS_PENDING, 0)
                            put(MediaStore.Video.Media.DATE_TAKEN, nowMs)
                            put(MediaStore.Video.Media.DATE_ADDED, nowMs / 1000)
                            put(MediaStore.Video.Media.DATE_MODIFIED, nowMs / 1000)
                        },
                        null,
                        null,
                    )
                    check(published == 1) { "not published" }
                } catch (e: Throwable) {
                    runCatching { resolver.delete(uri, null, null) }
                    throw e
                }
            } else {
                @Suppress("DEPRECATION")
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "LilyBloom Music")
                dir.mkdirs()
                File(dir, name).apply {
                    writeBytes(mp4Restamped(video.readBytes(), stampMs))
                    setLastModified(stampMs)
                }
            }
            true
        }.getOrDefault(false)
    }

private const val SHARE_FOLDER = "shared"
private const val VIDEO_FILE_NAME = "lyrics.mp4"
private const val VIDEO_MIME = "video/mp4"

/** Long enough to read five lines in a story before it loops. */
private const val MIN_LENGTH_MS = 10_000L

/** The longest a share clip runs, as a guard against a runaway export. */
internal const val MAX_SHARE_MS = 180_000L

/** Shorter than this and a "line" is a stamp glitch, not something sung. */
internal const val MIN_LINE_MS = 300L

/** Air before a cut stretch, so the first consonant is never clipped. */
internal const val HEAD_PAD_MS = 150L

/** Air after a cut stretch, for the last word's tail and reverb. */
internal const val TAIL_PAD_MS = 300L

/** The export's edge fades, matched by the preview player's volume ramp. */
internal const val EDGE_FADE_IN_MS = 80L
internal const val EDGE_FADE_OUT_MS = 200L

private const val FRAME_RATE = 60
private const val BACKDROP_FILE_NAME = "lyrics-backdrop.png"
private const val LYRICS_SHARE_TAG = "LyricsShareVideo"
internal const val PROBE_TIMEOUT_MS = 10_000L

/** At quarter size: about the blur the preview draws at full size. */
private const val BLUR_SIGMA = 12f

/** The clip at 60%: about as dark as the player's own backdrop. */
private const val DIM = 0.6f

/** Comfortably past what Instagram re-encodes a 1080p story to. */
private const val VIDEO_BITRATE = 10_000_000
