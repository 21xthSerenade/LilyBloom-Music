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
    clearPosterExportError()
    val (width, height) = ratio.size(shortSide)
    onProgress(2)
    val jpeg = withContext(Dispatchers.Default) {
        runCatching {
            val still = stillRenderer.snapshot().render(width, height, timeSeconds = 0f)
            ByteArrayOutputStream().use { sink ->
                check(
                    still.compress(
                        Bitmap.CompressFormat.JPEG, MOTION_PHOTO_JPEG_QUALITY, sink,
                    ),
                ) {
                    "JPEG encode failed"
                }
                sink.toByteArray()
            }
        }.onFailure { error ->
            if (error is kotlinx.coroutines.CancellationException) throw error
            recordPosterExportError("motion still: ${error.message}")
        }.getOrNull()
    } ?: return null
    onProgress(8)
    // The video through the plain video export whole: user clip behind the cards, song or silence,
    // hardware encoder and all, budgeted from the still's exact size so the whole file lands
    // inside [MOTION_PHOTO_BUDGET_BYTES].
    var bitrateOverride: Int? = null
    var attempt = 0
    while (true) {
        attempt++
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
            motionPhoto = true,
            stillBytes = jpeg.size.toLong(),
            videoBitrateOverride = bitrateOverride,
            onProgress = { progress ->
                if (attempt == 1) {
                    onProgress(8 + (progress * 84) / 100)
                } else {
                    onProgress(92 + (progress * 7) / 100)
                }
            },
        ) ?: return null
        val result = withContext(Dispatchers.IO) {
            runCatching {
                check(video.file.length() > 0L) { "empty video" }
                val folder = File(context.cacheDir, SHARE_FOLDER).apply { mkdirs() }
                val file = File(folder, "poster.MP.jpg")
                file.outputStream().buffered().use { out ->
                    writeMotionPhoto(out, jpeg, video.file, presentationTimestampUs = 0L)
                }
                check(file.length() > video.file.length()) { "wrapped file is short" }
                runCatching { video.file.delete() }
                PosterExportResult(
                    file = file,
                    mimeType = "image/jpeg",
                    audioIncluded = video.audioIncluded,
                    frameRateUsed = video.frameRateUsed,
                    widthUsed = video.widthUsed,
                    heightUsed = video.heightUsed,
                    motionPhoto = true,
                )
            }.onFailure { error ->
                if (error is kotlinx.coroutines.CancellationException) throw error
                recordPosterExportError("motion wrap: ${error.message}")
            }.getOrNull()
        } ?: return null
        val actualBytes = result.file.length()
        if (actualBytes <= MOTION_PHOTO_BUDGET_BYTES || attempt >= 2) {
            if (actualBytes > MOTION_PHOTO_BUDGET_BYTES) {
                recordPosterExportError(
                    "motion photo $actualBytes bytes over the " +
                        "$MOTION_PHOTO_BUDGET_BYTES budget after retry",
                )
            }
            if (attempt > 1 && actualBytes <= MOTION_PHOTO_BUDGET_BYTES) {
                clearPosterExportError()
            }
            onProgress(100)
            return result
        }
        val currentBitrate = bitrateOverride ?: posterVideoBitrate(
            width, height, frameRate, durationSeconds, motionPhoto = true,
            silent = silent || song == null,
            stillBytes = jpeg.size.toLong(),
        )
        val leaner = motionPhotoRetryBitrate(
            currentBitrate = currentBitrate,
            actualFileBytes = actualBytes,
            stillBytes = jpeg.size.toLong(),
            durationSeconds = durationSeconds,
            silent = silent || song == null,
        )
        recordPosterExportError(
            "motion photo $actualBytes bytes over budget; " +
                "re-encoding at $leaner bps",
        )
        if (leaner >= currentBitrate) {
            onProgress(100)
            return result
        }
        bitrateOverride = leaner
    }
}

/** [jpeg] and the MP4 in [mp4File] written to [out] as one motion photo. */
internal fun writeMotionPhoto(
    out: OutputStream,
    jpeg: ByteArray,
    mp4File: File,
    presentationTimestampUs: Long,
) {
    val header = motionPhotoHeader(jpeg, mp4File.length(), presentationTimestampUs)
    out.write(header)
    mp4File.inputStream().buffered().use { it.copyTo(out) }
    out.flush()
}

/** The JPEG still with its XMP segment, ready for the MP4 to follow. */
internal fun motionPhotoHeader(
    jpeg: ByteArray,
    videoLength: Long,
    presentationTimestampUs: Long,
): ByteArray {
    require(jpeg.size > 4) { "jpeg too small" }
    require(videoLength > 0L) { "mp4 empty" }
    require(
        jpeg[0] == 0xFF.toByte() && jpeg[1] == 0xD8.toByte(),
    ) { "not a jpeg" }
    var eoi = -1
    for (i in jpeg.size - 2 downTo 2) {
        if (jpeg[i] == 0xFF.toByte() && jpeg[i + 1] == 0xD9.toByte()) {
            eoi = i
            break
        }
    }
    require(eoi > 0) { "jpeg has no end marker" }
    val stillLength = eoi + 2
    val xmp = motionPhotoXmp(videoLength, presentationTimestampUs)
        .toByteArray(Charsets.UTF_8)
    val identifier = "http://ns.adobe.com/xap/1.0/\u0000".toByteArray(Charsets.US_ASCII)
    val segmentLength = 2 + identifier.size + xmp.size
    require(segmentLength <= 0xFFFF) { "xmp too large for one APP1 segment" }
    val out = ByteArrayOutputStream(stillLength + segmentLength + 2)
    out.write(jpeg, 0, 2)
    out.write(0xFF)
    out.write(0xE1)
    out.write((segmentLength shr 8) and 0xFF)
    out.write(segmentLength and 0xFF)
    out.write(identifier)
    out.write(xmp)
    out.write(jpeg, 2, stillLength - 2)
    return out.toByteArray()
}

/** The Motion Photo XMP packet for a video of [videoLength] bytes whose still matches the. */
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

/** [jpeg] and [mp4] as one motion photo file. */
internal fun wrapMotionPhoto(
    jpeg: ByteArray,
    mp4: ByteArray,
    presentationTimestampUs: Long,
): ByteArray {
    require(mp4.isNotEmpty()) { "mp4 empty" }
    val header = motionPhotoHeader(jpeg, mp4.size.toLong(), presentationTimestampUs)
    val out = ByteArrayOutputStream(header.size + mp4.size)
    out.write(header)
    out.write(mp4)
    return out.toByteArray()
}
