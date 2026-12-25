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

/** JPEG quality of a motion photo's still: gallery grade, not archive grade. */
internal const val MOTION_PHOTO_JPEG_QUALITY = 88

/** AAC bitrate inside a motion photo; the song stays clear at this rate. */
internal const val MOTION_PHOTO_AUDIO_BITRATE = 96_000

/** AAC bitrate inside a plain poster video. */
internal const val POSTER_VIDEO_AUDIO_BITRATE = 128_000

/** A motion photo is budgeted whole, and the budget is hard. */
internal const val MOTION_PHOTO_BUDGET_BYTES = 8_000_000L

/** The moving half's own sub-cap inside the whole-file budget. */
internal const val MOTION_PHOTO_VIDEO_BUDGET_BYTES = 6_000_000L

/** Bytes held back for the MP4 container, the XMP packet and slack. */
internal const val MOTION_PHOTO_CONTAINER_RESERVE_BYTES = 64_000L

/** Estimated JPEG still size at [MOTION_PHOTO_JPEG_QUALITY] for a frame of [width] by. */
internal fun motionPhotoStillEstimateBytes(width: Int, height: Int): Long =
    (width.toLong() * height.toLong() * 0.22f).toLong()

/** H.264 bitrate for a poster frame of [width] by [height] at [frameRate] over. */
internal fun posterVideoBitrate(
    width: Int,
    height: Int,
    frameRate: Int,
    durationSeconds: Int,
    motionPhoto: Boolean,
    silent: Boolean = false,
    stillBytes: Long = -1L,
): Int {
    val pixels = width.toLong() * height.toLong()
    val fps = frameRate.coerceAtLeast(1).toFloat()
    val effectiveFps = if (fps <= 30f) fps else 30f * sqrt(fps / 30f)
    val bitsPerPixel = if (motionPhoto) 0.06f else 0.10f
    var bitrate = pixels * effectiveFps * bitsPerPixel
    if (motionPhoto) {
        val budgetBitrate = motionPhotoBudgetBitrate(
            width, height, durationSeconds, silent, stillBytes,
        ).toFloat()
        bitrate = minOf(bitrate, budgetBitrate, 6_000_000f)
    } else {
        bitrate = minOf(bitrate, 12_000_000f)
    }
    val rounded = if (motionPhoto) floor(bitrate).toInt() else bitrate.roundToInt()
    return rounded.coerceAtLeast(200_000)
}

/** The most a motion photo's video may spend per second and stay inside the whole-file. */
internal fun motionPhotoBudgetBitrate(
    width: Int,
    height: Int,
    durationSeconds: Int,
    silent: Boolean = false,
    stillBytes: Long = -1L,
): Int {
    val seconds = durationSeconds.coerceAtLeast(1).toLong()
    val still = if (stillBytes >= 0L) {
        stillBytes
    } else {
        motionPhotoStillEstimateBytes(width, height)
    }
    val audioBytes = if (silent) {
        0L
    } else {
        MOTION_PHOTO_AUDIO_BITRATE.toLong() * seconds / 8L
    }
    val videoBudgetBytes = minOf(
        MOTION_PHOTO_VIDEO_BUDGET_BYTES,
        MOTION_PHOTO_BUDGET_BYTES - still - audioBytes -
            MOTION_PHOTO_CONTAINER_RESERVE_BYTES,
    ).coerceAtLeast(0L)
    return floor(videoBudgetBytes * 8f / seconds).toInt()
}

/** The bitrate a motion photo re-encodes at after landing over budget. */
internal fun motionPhotoRetryBitrate(
    currentBitrate: Int,
    actualFileBytes: Long,
    stillBytes: Long,
    durationSeconds: Int,
    silent: Boolean,
): Int {
    val seconds = durationSeconds.coerceAtLeast(1).toLong()
    val audioBytes = if (silent) {
        0L
    } else {
        MOTION_PHOTO_AUDIO_BITRATE.toLong() * seconds / 8L
    }
    val targetVideoBytes = (MOTION_PHOTO_BUDGET_BYTES - stillBytes -
        audioBytes - MOTION_PHOTO_CONTAINER_RESERVE_BYTES).coerceAtLeast(0L)
    val actualVideoBytes = (actualFileBytes - stillBytes - audioBytes)
        .coerceAtLeast(1L)
    val scaled = currentBitrate.toDouble() * targetVideoBytes /
        actualVideoBytes * 0.90
    return floor(scaled).toInt().coerceIn(200_000, currentBitrate)
}

/** The AAC bitrate an export of this kind carries beside its video. */
internal fun posterAudioBitrate(motionPhoto: Boolean): Int =
    if (motionPhoto) MOTION_PHOTO_AUDIO_BITRATE else POSTER_VIDEO_AUDIO_BITRATE

/** Estimated finished size in bytes for a video or motion photo export, from the same bitrate,
 * duration, audio rate and still estimate the encoder is handed, so the number the editor shows
 * before the export is the number the file lands near. */
internal fun posterExportEstimateBytes(
    width: Int,
    height: Int,
    frameRate: Int,
    durationSeconds: Int,
    motionPhoto: Boolean,
    silent: Boolean,
): Long {
    val seconds = durationSeconds.coerceAtLeast(1).toLong()
    val video = posterVideoBitrate(
        width, height, frameRate, durationSeconds, motionPhoto, silent,
    ).toLong() * seconds / 8L
    val audio = if (silent) {
        0L
    } else {
        posterAudioBitrate(motionPhoto).toLong() * seconds / 8L
    }
    val still = if (motionPhoto) {
        motionPhotoStillEstimateBytes(width, height)
    } else {
        0L
    }
    val container = if (motionPhoto) {
        MOTION_PHOTO_CONTAINER_RESERVE_BYTES
    } else {
        (video + audio) / 100L
    }
    return video + audio + still + container
}
