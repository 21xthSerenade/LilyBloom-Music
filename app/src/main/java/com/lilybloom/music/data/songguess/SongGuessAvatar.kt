package com.lilybloom.music.data.songguess

import android.content.Context
import com.lilybloom.music.LilyBloomApplication
import com.lilybloom.music.data.LocalProfileAvatarPayload

/**
 * Builds the room avatar payload from the main LilyBloom identity.
 *
 * A custom local picture is center-cropped and compressed on-device before it
 * leaves the phone. Without one, the active YouTube/Google profile URL is the
 * fallback; the Worker independently allowlists that host.
 */
object SongGuessAvatar {
    suspend fun payload(context: Context): GuessAvatarPayload? =
        LocalProfileAvatarPayload.customDataUrl(context)
            ?.let { GuessAvatarPayload(avatarDataUrl = it) }
            ?: youtubePayload()?.let { GuessAvatarPayload(avatarUrl = it) }

    private fun youtubePayload(): String? {
        val account = runCatching { LilyBloomApplication.authStore.activeSession }.getOrNull()
            ?: return null
        val profile = account.profiles.firstOrNull { it.profileId == account.activeProfileId }
            ?: account.profiles.firstOrNull()
        return profile?.avatar?.takeIf { it.startsWith("https://") }
    }
}
