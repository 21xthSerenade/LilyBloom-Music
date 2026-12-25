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

internal data class PosterExportResult(
    val file: File,
    val mimeType: String,
    /** False when song audio was asked for but could not be had. */
    val audioIncluded: Boolean = true,
    /** The frame rate the video actually encoded at. Lower than requested only when this device's
     * encoder refused the requested rate and the export fell back; the editor says so instead of
     * hiding it. */
    val frameRateUsed: Int = 0,
    /** The frame the moving half actually encoded at. */
    val widthUsed: Int = 0,
    val heightUsed: Int = 0,
    /** True for a motion photo, so the gallery save keeps the MP filename pattern readers look. */
    val motionPhoto: Boolean = false,
)

internal const val SHARE_FOLDER = "shared"
internal const val EXPORT_TAG = "PosterExport"

/** The last export failure in plain detail: stage, encoder and cause. */
@Volatile
private var lastPosterExportError: String? = null

internal fun posterExportLastError(): String? = lastPosterExportError

internal fun recordPosterExportError(detail: String) {
    lastPosterExportError = detail
    Log.e(EXPORT_TAG, detail)
}

internal fun clearPosterExportError() {
    lastPosterExportError = null
}

/** The still poster at the chosen quality, written to the share folder. */
internal suspend fun exportPosterImage(
    context: Context,
    renderer: PosterRenderer,
    ratio: PosterRatio,
    shortSide: Int,
    onProgress: (Int) -> Unit = {},
): PosterExportResult? = withContext(Dispatchers.Default) {
    clearPosterExportError()
    onProgress(5)
    runCatching {
        val (w, h) = ratio.size(shortSide)
        val bitmap = renderer.snapshot().render(w, h, timeSeconds = 0f)
        onProgress(55)
        val folder = File(context.cacheDir, SHARE_FOLDER).apply { mkdirs() }
        val file = File(folder, "poster.jpg")
        file.outputStream().buffered().use { out ->
            check(bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)) {
                "JPEG encode failed"
            }
        }
        check(file.length() > 0L) { "image file is empty" }
        onProgress(100)
        PosterExportResult(file, "image/jpeg")
    }.onFailure { error ->
        if (error is kotlinx.coroutines.CancellationException) throw error
        recordPosterExportError("image: ${error.message ?: error.javaClass.simpleName}")
    }.getOrNull()
}

/** A GIF export is budgeted whole, and the budget is hard. Ten seconds lands inside eight
 * megabytes, the size a chat app will actually send; shorter stretches get less, longer ones more. */
