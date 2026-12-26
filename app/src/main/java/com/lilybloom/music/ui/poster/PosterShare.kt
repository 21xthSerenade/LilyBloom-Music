package com.lilybloom.music.ui.poster

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.lilybloom.music.ui.player.mp4Restamped
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Getting a finished poster out of the app: a still image. */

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
        val cleanLabel = label.lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .take(48)
            .ifEmpty { "poster" }
        val stamp = System.currentTimeMillis()
        val stem = "lilybloom-poster-$cleanLabel-$stamp"
        val name = if (result.motionPhoto) "${stem}MP.$extension" else "$stem.$extension"
        val collection = if (isVideo) {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }
        val resolver = context.contentResolver
        // Dated now, explicitly, and the MP4 header boxes restamped to match: the muxer stamps its
        // file with a fixed old date and the gallery believes the file over the row, filing a
        // fresh poster export under that old month.
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, result.mimeType)
            put(MediaStore.Images.Media.DATE_TAKEN, stamp)
            put(MediaStore.Images.Media.DATE_ADDED, stamp / 1000)
            put(MediaStore.Images.Media.DATE_MODIFIED, stamp / 1000)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val folder = if (isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES
                put(MediaStore.Images.Media.RELATIVE_PATH, "$folder/LilyBloom Music")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(collection, values) ?: error("no row")
        try {
            val written = resolver.openOutputStream(uri)?.use { sink ->
                if (isVideo || result.motionPhoto) {
                    val bytes = mp4Restamped(result.file.readBytes(), stamp)
                    sink.write(bytes)
                    bytes.size.toLong()
                } else {
                    result.file.inputStream().use { it.copyTo(sink) }
                }
            } ?: error("no stream")
            check(written == result.file.length()) { "short write" }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                resolver.update(
                    uri,
                    ContentValues().apply {
                        put(MediaStore.Images.Media.IS_PENDING, 0)
                        put(MediaStore.Images.Media.DATE_TAKEN, stamp)
                        put(MediaStore.Images.Media.DATE_ADDED, stamp / 1000)
                        put(MediaStore.Images.Media.DATE_MODIFIED, stamp / 1000)
                    },
                    null,
                    null,
                )
            }
        } catch (e: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
        true
    }.onFailure { error ->
        recordPosterExportError("save to gallery: ${error.message ?: error.javaClass.simpleName}")
    }.getOrDefault(false)
}

private fun posterShareUri(context: Context, result: PosterExportResult): Uri? = runCatching {
    check(result.file.exists() && result.file.length() > 0L) { "export file is missing" }
    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", result.file)
}.onFailure { error ->
    recordPosterExportError("share: ${error.message ?: error.javaClass.simpleName}")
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

/** Straight into Instagram's story composer when Instagram is installed. */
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
