package com.lilybloom.music.data.songguess

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import com.lilybloom.music.LilyBloomApplication
import com.lilybloom.music.data.LocalProfileAvatarStore
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Builds the room avatar payload from the main LilyBloom identity.
 *
 * A custom local picture is center-cropped and compressed on-device before it
 * leaves the phone. Without one, the active YouTube/Google profile URL is the
 * fallback; the Worker independently allowlists that host.
 */
object SongGuessAvatar {
    private const val SIZE = 192
    private const val MAX_BYTES = 24 * 1024

    suspend fun payload(context: Context): GuessAvatarPayload? = withContext(Dispatchers.IO) {
        customPayload(context) ?: youtubePayload()?.let { GuessAvatarPayload(avatarUrl = it) }
    }

    private fun customPayload(context: Context): GuessAvatarPayload? {
        val model = LocalProfileAvatarStore.model(context) ?: return null
        val path = runCatching { Uri.parse(model).path }.getOrNull() ?: return null
        val file = File(path).takeIf { it.isFile } ?: return null
        val source = BitmapFactory.decodeFile(file.absolutePath) ?: return null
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
        return try {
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
                GuessAvatarPayload(
                    avatarDataUrl = "data:image/jpeg;base64," +
                        Base64.encodeToString(bytes, Base64.NO_WRAP),
                )
            }
        } finally {
            if (!square.isRecycled) square.recycle()
        }
    }

    private fun youtubePayload(): String? {
        val account = runCatching { LilyBloomApplication.authStore.activeSession }.getOrNull()
            ?: return null
        val profile = account.profiles.firstOrNull { it.profileId == account.activeProfileId }
            ?: account.profiles.firstOrNull()
        return profile?.avatar?.takeIf { it.startsWith("https://") }
    }
}
