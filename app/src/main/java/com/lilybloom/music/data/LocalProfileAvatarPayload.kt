package com.lilybloom.music.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The custom LilyBloom profile picture, compressed for a room server.
 *
 * Center-cropped to a small JPEG on-device so the original local file never
 * leaves the phone. Room servers independently validate size and dimensions.
 */
object LocalProfileAvatarPayload {
    private const val SIZE = 192
    private const val MAX_BYTES = 24 * 1024

    suspend fun customDataUrl(context: Context): String? = withContext(Dispatchers.IO) {
        val model = LocalProfileAvatarStore.model(context) ?: return@withContext null
        val path = runCatching { Uri.parse(model).path }.getOrNull() ?: return@withContext null
        val file = File(path).takeIf { it.isFile } ?: return@withContext null
        val source = BitmapFactory.decodeFile(file.absolutePath) ?: return@withContext null
        val square = try {
            val side = min(source.width, source.height)
            val cropped = Bitmap.createBitmap(
                source,
                (source.width - side) / 2,
                (source.height - side) / 2,
                side,
                side,
            )
            Bitmap.createScaledBitmap(cropped, SIZE, SIZE, true).also {
                if (cropped !== source && it !== cropped) cropped.recycle()
            }
        } finally {
            if (!source.isRecycled) source.recycle()
        }
        try {
            var quality = 82
            var bytes: ByteArray
            do {
                bytes = ByteArrayOutputStream().use { out ->
                    square.compress(Bitmap.CompressFormat.JPEG, quality, out)
                    out.toByteArray()
                }
                quality -= 10
            } while (bytes.size > MAX_BYTES && quality >= 32)
            if (bytes.size > MAX_BYTES) {
                null
            } else {
                "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
            }
        } finally {
            if (!square.isRecycled) square.recycle()
        }
    }
}
