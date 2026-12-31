package com.lilybloom.music.ui.screens

import android.net.Uri

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.foundation.Image as ComposeImage
import androidx.compose.ui.platform.LocalContext
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import java.io.ByteArrayInputStream
import android.util.Base64
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch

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
                val dataUrl = withContext(Dispatchers.IO) {
                    runCatching {
                        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            ?: return@runCatching null
                        val isGif = bytes.size > 6 &&
                            String(bytes, 0, 6, Charsets.US_ASCII).startsWith("GIF8")
                        if (isGif && bytes.size <= 700_000) {
                            return@runCatching "data:image/gif;base64," +
                                Base64.encodeToString(bytes, Base64.NO_WRAP)
                        }
                        val motion = extractMotionVideo(bytes)
                        if (motion != null && motion.size <= 700_000) {
                            return@runCatching "data:video/mp4;base64," +
                                Base64.encodeToString(motion, Base64.NO_WRAP)
                        }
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
                if (dataUrl != null) onPicked(dataUrl)
            }
        }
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
