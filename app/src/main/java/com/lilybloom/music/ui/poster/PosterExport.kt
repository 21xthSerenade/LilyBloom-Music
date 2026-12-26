package com.lilybloom.music.ui.poster

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import java.io.File
import kotlinx.coroutines.Dispatchers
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
