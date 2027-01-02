package com.lilybloom.music.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

@Composable
internal fun rememberPartyChatImagePicker(
    onPicked: (String) -> Unit,
): ManagedActivityResultLauncher<PickVisualMediaRequest, Uri?> {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    return rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val bytes = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    }.getOrNull()
                } ?: return@launch
                val dataUrl = encodeChatMedia(context, bytes)
                if (dataUrl != null) onPicked(dataUrl)
            }
        }
    }
}

private suspend fun encodeChatMedia(context: Context, bytes: ByteArray): String? {
    val isGif = bytes.size > 6 &&
        String(bytes, 0, 6, Charsets.US_ASCII).startsWith("GIF8")
    if (isGif && bytes.size <= 700_000) {
        return "data:image/gif;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
    }
    val motion = extractMotionVideo(bytes)
    if (motion != null) {
        val small = if (motion.size <= 700_000) motion else transcodeMotion(context, motion)
        if (small != null && small.size <= 700_000) {
            return "data:video/mp4;base64," + Base64.encodeToString(small, Base64.NO_WRAP)
        }
    }
    return withContext(Dispatchers.IO) {
        runCatching {
            var bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                ?: return@runCatching null
            val orientation = runCatching {
                ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
            val matrix = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> {
                    matrix.postRotate(90f)
                    matrix.postScale(-1f, 1f)
                }
                ExifInterface.ORIENTATION_TRANSVERSE -> {
                    matrix.postRotate(270f)
                    matrix.postScale(-1f, 1f)
                }
            }
            if (!matrix.isIdentity) {
                bitmap = Bitmap.createBitmap(
                    bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true,
                )
            }
            val maxSide = 1600
            if (bitmap.width > maxSide || bitmap.height > maxSide) {
                val scale = maxSide.toFloat() / maxOf(bitmap.width, bitmap.height)
                bitmap = Bitmap.createScaledBitmap(
                    bitmap,
                    (bitmap.width * scale).toInt().coerceAtLeast(1),
                    (bitmap.height * scale).toInt().coerceAtLeast(1),
                    true,
                )
            }
            var quality = 88
            var out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            while (out.size() > 700_000 && quality > 55) {
                quality -= 8
                out = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            }
            "data:image/jpeg;base64," +
                Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        }.getOrNull()
    }
}

/** Shrinks a motion photo's MP4 to chat size: 480p, no audio. */
private suspend fun transcodeMotion(context: Context, motion: ByteArray): ByteArray? {
    val input = File(context.cacheDir, "party-motion-in.mp4")
    val output = File(context.cacheDir, "party-motion-out.mp4")
    return try {
        withContext(Dispatchers.IO) {
            input.writeBytes(motion)
            output.delete()
        }
        val done = withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { cont ->
                val transformer = Transformer.Builder(context)
                    .setVideoMimeType(MimeTypes.VIDEO_H264)
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(
                            composition: Composition,
                            result: ExportResult,
                        ) {
                            if (cont.isActive) cont.resume(true)
                        }

                        override fun onError(
                            composition: Composition,
                            result: ExportResult,
                            exception: ExportException,
                        ) {
                            if (cont.isActive) cont.resume(false)
                        }
                    })
                    .build()
                val edited = EditedMediaItem.Builder(
                    MediaItem.fromUri(Uri.fromFile(input)),
                )
                    .setRemoveAudio(true)
                    .setEffects(
                        Effects(
                            emptyList(),
                            listOf(Presentation.createForHeight(480)),
                        ),
                    )
                    .build()
                transformer.start(edited, output.absolutePath)
                cont.invokeOnCancellation { transformer.cancel() }
            }
        }
        if (!done) return null
        withContext(Dispatchers.IO) {
            output.takeIf { it.exists() && it.length() > 0 }?.readBytes()
        }
    } catch (e: Exception) {
        null
    } finally {
        input.delete()
        output.delete()
    }
}

/** Embedded MP4 of a motion photo, or null for a plain image. */
private fun extractMotionVideo(bytes: ByteArray): ByteArray? {
    val marker = "ftyp".toByteArray(Charsets.US_ASCII)
    var index = -1
    for (i in 4 until bytes.size - 4) {
        if (bytes[i] == marker[0] && bytes[i + 1] == marker[1] &&
            bytes[i + 2] == marker[2] && bytes[i + 3] == marker[3]
        ) {
            index = i - 4
            break
        }
    }
    if (index <= 0) return null
    val video = bytes.copyOfRange(index, bytes.size)
    return video.takeIf { it.size > 1024 }
}
