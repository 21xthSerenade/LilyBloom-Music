package com.lilybloom.music.ui.poster

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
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
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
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
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.util.Locale
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * Getting a finished poster out of the app: a still image, a motion photo
 * (a JPEG still with the rendered MP4 appended, described by XMP), an
 * animated GIF, or a video with the song on it. The video path follows the
 * lyrics share's Media3 Transformer pattern: a base sequence (the user's
 * video, or the poster's background held still), the cards and person drawn
 * over every frame by a [BitmapOverlay], and the song's audio clipped to the
 * stretch the user chose. The user picks quality, length and frame rate;
 * nothing here caps them, and progress is the exporter's own.
 */

internal data class PosterExportResult(
    val file: File,
    val mimeType: String,
    /** False when song audio was asked for but could not be had. */
    val audioIncluded: Boolean = true,
    /**
     * The frame rate the video actually encoded at. Lower than requested
     * only when this device's encoder refused the requested rate and the
     * export fell back; the editor says so instead of hiding it.
     */
    val frameRateUsed: Int = 0,
    /**
     * True for a motion photo, so the gallery save keeps the MP filename
     * pattern readers look for and the JPEG type galleries index.
     */
    val motionPhoto: Boolean = false,
)

private const val SHARE_FOLDER = "shared"

/** The still poster at the chosen quality, written to the share folder. */
internal suspend fun exportPosterImage(
    context: Context,
    renderer: PosterRenderer,
    ratio: PosterRatio,
    shortSide: Int,
): PosterExportResult? = withContext(Dispatchers.Default) {
    runCatching {
        val (w, h) = ratio.size(shortSide)
        val bitmap = renderer.render(w, h, timeSeconds = 0f)
        val folder = File(context.cacheDir, SHARE_FOLDER).apply { mkdirs() }
        val file = File(folder, "poster.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        PosterExportResult(file, "image/png")
    }.getOrNull()
}

/**
 * The animated GIF of the poster's own animation. GIF is what every
 * gallery and chat app plays inline; it is capped at a 540 short side
 * and 12 frames a second because that is what the format carries well,
 * and the export says so by its size rather than pretending otherwise.
 * The motion photo choice beside it carries the full quality video.
 */
internal suspend fun exportPosterGif(
    context: Context,
    renderer: PosterRenderer,
    ratio: PosterRatio,
    durationSeconds: Int,
    onProgress: (Int) -> Unit,
): PosterExportResult? = withContext(Dispatchers.Default) {
    runCatching {
        val (w, h) = ratio.size(540)
        val fps = 12
        // A custom duration can be long; count frames in Long so the loop
        // itself never overflows, however long the user asked for.
        val frames = durationSeconds.toLong() * fps
        val folder = File(context.cacheDir, SHARE_FOLDER).apply { mkdirs() }
        val file = File(folder, "poster.gif")
        file.outputStream().buffered().use { out ->
            val gif = GifWriter(out, w, h)
            gif.writeHeader()
            var frame = 0L
            while (frame < frames) {
                val bitmap = renderer.render(w, h, timeSeconds = frame.toFloat() / fps)
                gif.writeFrame(bitmap, delayCentiseconds = 100 / fps)
                onProgress((((frame + 1) * 100) / frames).toInt())
                frame++
            }
            gif.writeTrailer()
        }
        PosterExportResult(file, "image/gif")
    }.getOrNull()
}

/**
 * The poster as a video. [userVideo] plays behind the cards when given;
 * otherwise the poster's background is held still and the cards and person
 * move over it. [song] supplies the audio from [audioStartMs] unless
 * [silent]; a song whose audio cannot be reached exports silent and says so
 * in the result instead of failing the whole export.
 */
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
): PosterExportResult? {
    val (width, height) = ratio.size(shortSide)
    val durationMs = durationSeconds * 1000L
    val folder = File(context.cacheDir, SHARE_FOLDER).apply { mkdirs() }
    val out = File(folder, "poster.mp4")

    // The still backdrop is written once; each frame-rate attempt below
    // builds its own base sequence over it.
    val backdropFile: File? = if (userVideo == null) {
        withContext(Dispatchers.IO) {
            runCatching {
                val file = File(folder, "poster-backdrop.png")
                val picture = renderer.render(width, height, mode = PosterRenderer.Mode.BACKGROUND)
                file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
                file
            }.getOrNull()
        } ?: return null
    } else {
        null
    }

    fun baseSequence(fps: Int): EditedMediaItemSequence = if (userVideo != null) {
        // The user's clip, cut or repeated to the chosen length, muted: the
        // song (or silence) is the poster's sound, never the clip's own.
        val clipMs = if (userVideoDurationMs > 0) minOf(userVideoDurationMs, durationMs) else durationMs
        val repeats = if (userVideoDurationMs > 0 && userVideoDurationMs < durationMs) {
            ((durationMs + userVideoDurationMs - 1) / userVideoDurationMs).toInt()
        } else {
            1
        }
        val items = List(repeats) { index ->
            val start = 0L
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
                            .setStartPositionMs(start)
                            .setEndPositionMs(end.coerceAtLeast(1L))
                            .build(),
                    )
                    .build(),
            )
                .setFrameRate(fps)
                .setRemoveAudio(true)
                .setEffects(
                    Effects(
                        emptyList(),
                        listOf(
                            Presentation.createForWidthAndHeight(
                                width, height, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP,
                            ),
                        ),
                    ),
                )
                .build()
        }
        EditedMediaItemSequence.Builder(items).build()
    } else {
        val still = EditedMediaItem.Builder(
            MediaItem.Builder()
                .setUri(Uri.fromFile(backdropFile!!))
                .setMimeType(MimeTypes.IMAGE_PNG)
                .setImageDurationMs(durationMs)
                .build(),
        )
            .setFrameRate(fps)
            .setEffects(
                Effects(
                    emptyList(),
                    listOf(
                        Presentation.createForWidthAndHeight(
                            width, height, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP,
                        ),
                    ),
                ),
            )
            .build()
        EditedMediaItemSequence.Builder(still).build()
    }

    val audio = if (!silent && song != null) posterAudioFor(song) else null

    suspend fun attempt(withAudio: Boolean, fps: Int): Boolean {
        val sequences = mutableListOf(baseSequence(fps))
        var songFactory: MediaSource.Factory = DefaultMediaSourceFactory(context)
        if (withAudio) {
            val source = audio ?: return false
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
        // The overlay, then a final presentation at exactly the picked
        // ratio, so the encoded frame is the preview's shape whatever the
        // base sequence was.
        val composition = Composition.Builder(sequences)
            .setEffects(
                Effects(
                    emptyList(),
                    listOf(
                        OverlayEffect(listOf(PosterOverlay(renderer, width, height, fps))),
                        Presentation.createForWidthAndHeight(
                            width, height, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP,
                        ),
                    ),
                ),
            )
            .build()
        // Portrait frames encoded as portrait, upright in the file itself.
        // Media3's default stores them landscape with a rotation flag, and
        // players that ignore the flag show the poster sideways. A device
        // whose encoder refuses true portrait falls back to that default
        // rather than failing the export.
        if (transformPoster(context, composition, songFactory, out, shortSide, fps, true, onProgress)) {
            return true
        }
        return height > width &&
            transformPoster(context, composition, songFactory, out, shortSide, fps, false, onProgress)
    }

    // Every frame rate is offered on every device. When this device's
    // encoder refuses the requested rate, the export steps down through
    // the lower rates instead of failing, and the result names the rate
    // that actually encoded so the editor can say so plainly. The song is
    // kept through the whole step-down before silence is tried at all.
    val frameRateAttempts =
        (listOf(frameRate) + POSTER_FRAME_RATES.filter { it < frameRate }.sortedDescending())
            .distinct()
    if (audio != null) {
        for (fps in frameRateAttempts) {
            if (attempt(withAudio = true, fps = fps)) {
                return PosterExportResult(
                    out, "video/mp4", audioIncluded = true, frameRateUsed = fps,
                )
            }
        }
    }
    for (fps in frameRateAttempts) {
        if (attempt(withAudio = false, fps = fps)) {
            return PosterExportResult(
                out, "video/mp4",
                audioIncluded = silent || song == null,
                frameRateUsed = fps,
            )
        }
    }
    return null
}

/**
 * The poster as a motion photo, in the Android Motion Photo format 1.0:
 * the video is rendered first by the same path the plain video export
 * uses, then wrapped behind a JPEG still of the poster's first frame.
 * The still carries Camera and Container XMP naming the presentation
 * timestamp of the frame it matches and the exact byte length of the
 * appended MP4, and the file keeps the MP filename pattern, so a
 * gallery that knows the format plays the motion on a long press while
 * every other viewer simply shows the still. Duration, frame rate,
 * quality and the song are the user's choices, exactly as for video;
 * nothing here caps them.
 *
 * [stillRenderer] draws the JPEG: over the user's own video that is the
 * scene with the video's first frame as its backdrop, while
 * [videoRenderer] draws the moving overlay. Without a user video both
 * are the same renderer.
 */
internal suspend fun exportPosterMotionPhoto(
    context: Context,
    stillRenderer: PosterRenderer,
    videoRenderer: PosterRenderer,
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
): PosterExportResult? {
    // The video first, through the plain video export whole: user clip
    // behind the cards, song or silence, frame rate step-down and all.
    // Its progress is mapped onto most of the bar; the wrap is quick.
    val video = exportPosterVideo(
        context = context,
        renderer = videoRenderer,
        ratio = ratio,
        shortSide = shortSide,
        durationSeconds = durationSeconds,
        frameRate = frameRate,
        userVideo = userVideo,
        userVideoDurationMs = userVideoDurationMs,
        song = song,
        silent = silent,
        audioStartMs = audioStartMs,
    ) { progress -> onProgress((progress * 92) / 100) } ?: return null
    return withContext(Dispatchers.IO) {
        runCatching {
            val (width, height) = ratio.size(shortSide)
            // The still is the poster's first frame, the very frame the
            // video opens on, so its presentation timestamp is zero.
            val still = stillRenderer.render(width, height, timeSeconds = 0f)
            val jpeg = ByteArrayOutputStream().use { sink ->
                check(still.compress(Bitmap.CompressFormat.JPEG, 95, sink)) {
                    "jpeg encode failed"
                }
                sink.toByteArray()
            }
            val mp4 = video.file.readBytes()
            check(mp4.isNotEmpty()) { "empty video" }
            val wrapped = wrapMotionPhoto(jpeg, mp4, presentationTimestampUs = 0L)
            val folder = File(context.cacheDir, SHARE_FOLDER).apply { mkdirs() }
            val file = File(folder, "poster.MP.jpg")
            file.writeBytes(wrapped)
            // The plain MP4 was only the motion photo's moving half;
            // it does not linger as a second export beside it.
            runCatching { video.file.delete() }
            onProgress(100)
            PosterExportResult(
                file = file,
                mimeType = "image/jpeg",
                audioIncluded = video.audioIncluded,
                frameRateUsed = video.frameRateUsed,
                motionPhoto = true,
            )
        }.getOrNull()
    }
}

/**
 * The Motion Photo XMP packet for a video of [videoLength] bytes whose
 * still matches the frame at [presentationTimestampUs]. Camera metadata
 * marks the file as a motion photo at format version 1; the container
 * directory lists the primary JPEG first with length zero (its length
 * is read from the JPEG itself) and the MP4 second with its exact byte
 * length, tightly packed behind the still with no padding. Namespace
 * URIs are the specification's; the GCamera prefix is the form Google
 * Camera writes and gallery readers look for.
 */
internal fun motionPhotoXmp(videoLength: Long, presentationTimestampUs: Long): String =
    """<?xpacket begin="﻿" id="W5M0MpCehiHzreSzNTczkc9d"?>
<x:xmpmeta xmlns:x="adobe:ns:meta/" x:xmptk="LilyBloom Music">
 <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
  <rdf:Description rdf:about=""
    xmlns:GCamera="http://ns.google.com/photos/1.0/camera/"
    xmlns:Container="http://ns.google.com/photos/1.0/container/"
    xmlns:Item="http://ns.google.com/photos/1.0/container/item/"
    GCamera:MotionPhoto="1"
    GCamera:MotionPhotoVersion="1"
    GCamera:MotionPhotoPresentationTimestampUs="$presentationTimestampUs">
   <Container:Directory>
    <rdf:Seq>
     <rdf:li rdf:parseType="Resource">
      <Container:Item Item:Mime="image/jpeg" Item:Semantic="Primary" Item:Length="0" Item:Padding="0"/>
     </rdf:li>
     <rdf:li rdf:parseType="Resource">
      <Container:Item Item:Mime="video/mp4" Item:Semantic="MotionPhoto" Item:Length="$videoLength" Item:Padding="0"/>
     </rdf:li>
    </rdf:Seq>
   </Container:Directory>
  </rdf:Description>
 </rdf:RDF>
</x:xmpmeta>
<?xpacket end="w"?>"""

/**
 * [jpeg] and [mp4] as one motion photo file: the XMP packet inserted as
 * an APP1 segment immediately after the JPEG start-of-image marker,
 * then the MP4 appended directly behind the JPEG end-of-image marker
 * with nothing between them, exactly as the container directory
 * describes. Anything trailing the JPEG's end marker is dropped, so
 * the declared video length and the file size always agree.
 */
internal fun wrapMotionPhoto(
    jpeg: ByteArray,
    mp4: ByteArray,
    presentationTimestampUs: Long,
): ByteArray {
    require(jpeg.size > 4) { "jpeg too small" }
    require(mp4.isNotEmpty()) { "mp4 empty" }
    require(
        jpeg[0] == 0xFF.toByte() && jpeg[1] == 0xD8.toByte(),
    ) { "not a jpeg" }
    // The end-of-image marker: the last FF D9 in the file. Entropy data
    // stuffs a zero after every FF, so no earlier pair can be mistaken
    // for it inside the scan.
    var eoi = -1
    for (i in jpeg.size - 2 downTo 2) {
        if (jpeg[i] == 0xFF.toByte() && jpeg[i + 1] == 0xD9.toByte()) {
            eoi = i
            break
        }
    }
    require(eoi > 0) { "jpeg has no end marker" }
    val stillLength = eoi + 2
    val xmp = motionPhotoXmp(mp4.size.toLong(), presentationTimestampUs)
        .toByteArray(Charsets.UTF_8)
    val identifier = "http://ns.adobe.com/xap/1.0/\u0000".toByteArray(Charsets.US_ASCII)
    // Segment length counts its own two bytes and must fit a JPEG APP1.
    val segmentLength = 2 + identifier.size + xmp.size
    require(segmentLength <= 0xFFFF) { "xmp too large for one APP1 segment" }
    val out = ByteArrayOutputStream(stillLength + segmentLength + 2 + mp4.size)
    out.write(jpeg, 0, 2)
    out.write(0xFF)
    out.write(0xE1)
    out.write((segmentLength shr 8) and 0xFF)
    out.write(segmentLength and 0xFF)
    out.write(identifier)
    out.write(xmp)
    out.write(jpeg, 2, stillLength - 2)
    out.write(mp4)
    return out.toByteArray()
}

/** The cards and person over every frame, on the video's own clock. */
@androidx.annotation.OptIn(UnstableApi::class)
private class PosterOverlay(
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
private object PosterSongAudio

internal class PosterAudio(val factory: DataSource.Factory?, val uri: Uri)

/**
 * Where the first song's audio is read from: a device file directly, a
 * YouTube track through the same Opus share source the lyrics video cuts
 * from. Addon and JioSaavn rows carry no plain YouTube id and get no audio
 * here rather than a wrong recording; the export then says it is silent.
 */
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

@androidx.annotation.OptIn(UnstableApi::class)
private suspend fun transformPoster(
    context: Context,
    composition: Composition,
    songFactory: MediaSource.Factory,
    out: File,
    shortSide: Int,
    frameRate: Int,
    portraitEncoding: Boolean,
    onProgress: (Int) -> Unit,
): Boolean = withContext(Dispatchers.Main) {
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
                    .setRequestedVideoEncoderSettings(
                        VideoEncoderSettings.Builder()
                            // The bitrate follows the frame rate, so a
                            // 120 fps export is not starved to a 30 fps
                            // budget; the encoder still has the last word.
                            .setBitrate(
                                ((if (shortSide >= 1080) 12_000_000 else 7_000_000) *
                                    (frameRate / 30f).coerceIn(1f, 2.5f)).toInt(),
                            )
                            .build(),
                    )
                    .build(),
            )
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    handler.removeCallbacks(progressRunnable)
                    onProgress(100)
                    if (continuation.isActive) continuation.resume(true)
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException,
                ) {
                    handler.removeCallbacks(progressRunnable)
                    if (continuation.isActive) continuation.resume(false)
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

// ---- Handing the file out ---------------------------------------------------

/** Copies an exported poster into Pictures or Movies, where galleries look. */
internal suspend fun savePosterToGallery(
    context: Context,
    result: PosterExportResult,
    label: String,
): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        val isVideo = result.mimeType.startsWith("video/")
        val extension = when (result.mimeType) {
            "image/gif" -> "gif"
            "video/mp4" -> "mp4"
            "image/jpeg" -> "jpg"
            else -> "png"
        }
        // A motion photo keeps the MP filename pattern the format
        // specification asks writers for; readers may ignore the
        // appended video when the name does not carry it.
        val stem = "lilybloom-poster-${label.replace(' ', '-').lowercase(Locale.ROOT)}"
        val name = if (result.motionPhoto) "${stem}MP.$extension" else "$stem.$extension"
        val collection = if (isVideo) {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, result.mimeType)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val folder = if (isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES
                put(MediaStore.Images.Media.RELATIVE_PATH, "$folder/LilyBloom Music")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(collection, values) ?: error("no row")
        try {
            val written = resolver.openOutputStream(uri)?.use { sink ->
                result.file.inputStream().use { it.copyTo(sink) }
            } ?: error("no stream")
            check(written == result.file.length()) { "short write" }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                resolver.update(
                    uri,
                    ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) },
                    null,
                    null,
                )
            }
        } catch (e: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
        true
    }.getOrDefault(false)
}

private fun posterShareUri(context: Context, result: PosterExportResult): Uri? = runCatching {
    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", result.file)
}.getOrNull()

/** The system share sheet, for any app that takes the poster's type. */
internal fun sharePoster(context: Context, result: PosterExportResult, chooserTitle: String): Boolean {
    val uri = posterShareUri(context, result) ?: return false
    val send = Intent(Intent.ACTION_SEND)
        .setType(result.mimeType)
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    return runCatching {
        context.startActivity(Intent.createChooser(send, chooserTitle))
        true
    }.getOrDefault(false)
}

/**
 * Straight into Instagram's story composer when Instagram is installed;
 * the plain share sheet when it is not, so the button never dead-ends.
 */
internal fun sharePosterToInstagramStory(
    context: Context,
    result: PosterExportResult,
    chooserTitle: String,
): Boolean {
    val uri = posterShareUri(context, result) ?: return false
    val story = Intent("com.instagram.share.ADD_TO_STORY")
        .setType(result.mimeType)
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    val resolved = runCatching {
        context.packageManager.resolveActivity(story, 0)
    }.getOrNull()
    if (resolved == null) return sharePoster(context, result, chooserTitle)
    return runCatching {
        context.startActivity(story)
        true
    }.getOrDefault(false) || sharePoster(context, result, chooserTitle)
}

// ---- Animated GIF -----------------------------------------------------------

/**
 * A small GIF89a writer: 3-3-2 colour, LZW, looping forever. Written here
 * rather than pulled in as a dependency, since the moving photo is the only
 * place the app encodes a GIF.
 */
private class GifWriter(
    private val out: OutputStream,
    private val width: Int,
    private val height: Int,
) {
    fun writeHeader() {
        out.write("GIF89a".toByteArray(Charsets.US_ASCII))
        writeShort(width)
        writeShort(height)
        out.write(0xF7) // global colour table, 8-bit colour resolution, 256 entries
        out.write(0) // background colour index
        out.write(0) // pixel aspect ratio
        for (i in 0 until 256) {
            val r = ((i shr 5) and 0x07) * 255 / 7
            val g = ((i shr 2) and 0x07) * 255 / 7
            val b = (i and 0x03) * 255 / 3
            out.write(r)
            out.write(g)
            out.write(b)
        }
        // NETSCAPE2.0 loop extension, forever.
        out.write(0x21)
        out.write(0xFF)
        out.write(11)
        out.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
        out.write(3)
        out.write(1)
        writeShort(0)
        out.write(0)
    }

    fun writeFrame(bitmap: Bitmap, delayCentiseconds: Int) {
        // Graphics control extension: disposal 1 (leave in place), the delay.
        out.write(0x21)
        out.write(0xF9)
        out.write(4)
        out.write(0x04)
        writeShort(delayCentiseconds)
        out.write(0)
        out.write(0)
        // Image descriptor.
        out.write(0x2C)
        writeShort(0)
        writeShort(0)
        writeShort(width)
        writeShort(height)
        out.write(0)
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val indices = ByteArray(pixels.size)
        for (i in pixels.indices) {
            val colour = pixels[i]
            indices[i] = (((Color.red(colour) shr 5) shl 5) or
                ((Color.green(colour) shr 5) shl 2) or
                (Color.blue(colour) shr 6)).toByte()
        }
        out.write(8) // LZW minimum code size
        val compressed = lzwCompress(indices)
        var offset = 0
        while (offset < compressed.size) {
            val block = minOf(255, compressed.size - offset)
            out.write(block)
            out.write(compressed, offset, block)
            offset += block
        }
        out.write(0)
    }

    fun writeTrailer() {
        out.write(0x3B)
        out.flush()
    }

    private fun writeShort(value: Int) {
        out.write(value and 0xFF)
        out.write((value shr 8) and 0xFF)
    }

    private fun lzwCompress(indices: ByteArray): ByteArray {
        val clearCode = 256
        val endCode = 257
        val output = ByteArrayOutputStream()
        var bitBuffer = 0
        var bitCount = 0
        var codeSize = 9
        var nextCode = 258
        val table = HashMap<Int, Int>()

        fun emit(code: Int) {
            bitBuffer = bitBuffer or (code shl bitCount)
            bitCount += codeSize
            while (bitCount >= 8) {
                output.write(bitBuffer and 0xFF)
                bitBuffer = bitBuffer ushr 8
                bitCount -= 8
            }
        }

        emit(clearCode)
        if (indices.isEmpty()) {
            emit(endCode)
        } else {
            var prefix = indices[0].toInt() and 0xFF
            for (i in 1 until indices.size) {
                val next = indices[i].toInt() and 0xFF
                val key = (prefix shl 8) or next
                val existing = table[key]
                if (existing != null) {
                    prefix = existing
                } else {
                    emit(prefix)
                    if (nextCode < 4096) {
                        table[key] = nextCode++
                        if (nextCode > (1 shl codeSize) && codeSize < 12) codeSize++
                    } else {
                        emit(clearCode)
                        table.clear()
                        codeSize = 9
                        nextCode = 258
                    }
                    prefix = next
                }
            }
            emit(prefix)
            emit(endCode)
        }
        if (bitCount > 0) output.write(bitBuffer and 0xFF)
        return output.toByteArray()
    }
}
