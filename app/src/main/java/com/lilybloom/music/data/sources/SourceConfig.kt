package com.lilybloom.music.data.sources

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.util.Log
import com.lilybloom.music.auth.EncryptedPrefs
import com.lilybloom.music.data.Http
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.proxy.ProxyConfig
import com.lilybloom.music.data.proxy.ProxyRouter
import com.lilybloom.music.data.proxy.SourceProxy
import com.lilybloom.music.data.proxy.SourceRoute
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.permits
import com.lilybloom.music.data.sources.addon.AddonAuth
import com.lilybloom.music.data.sources.addon.AddonClient
import com.lilybloom.music.data.sources.addon.AddonException
import com.lilybloom.music.data.sources.addon.AddonQualityOption
import com.lilybloom.music.data.sources.addon.AddonUrlCodec
import com.lilybloom.music.data.sources.addon.DetectedFormat
import com.lilybloom.music.data.sources.addon.SourceFormats
import com.lilybloom.music.data.settings.AudioQuality
import com.lilybloom.music.playback.audio.LosslessOutput
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import java.util.UUID

/** One configured source: which protocol, which index. */
@Serializable
data class SourceConfig(
    val id: String = UUID.randomUUID().toString(),
    val kind: SourceKind,
    /** What the user called it. */
    val label: String = "",
    val baseUrl: String = "",
    /** This source's own proxy decision. */
    val proxy: SourceProxy = SourceProxy(),
    /** JioSaavn is opt-in because catalogue matches can select the wrong recording. */
    val enabled: Boolean = kind != SourceKind.JIOSAAVN,
    /** The addon's `allowDownloads`, as its manifest last said. */
    val allowDownloads: Boolean = true,
    /** The addon's `checkValidLossless`, as its manifest last said. */
    val checkValidLossless: Boolean = false,
    /** The addon's `quality` choices, as its manifest last said. */
    val qualityOptions: List<AddonQualityOption> = emptyList(),
    /** Which of [qualityOptions] the user chose, or null for the first one listed. */
    val pickedQuality: String? = null,
    /** Whether the addon's manifest declares `lilybloomAuth`, as it last said. */
    val lilybloomAuth: Boolean? = null,
) {
    /** The entry of [qualityOptions] in force: the pick while the addon still lists it. */
    val activeQuality: AddonQualityOption?
        get() = qualityOptions.firstOrNull { it.value == pickedQuality } ?: qualityOptions.firstOrNull()

    /** Whether this source is shut out right now because it needs an output that isn't. */
    val awaitsLosslessOutput: Boolean
        get() = checkValidLossless && !LosslessOutput.capable

    /** Whether this is an addon known to be out of date. */
    val needsAddonUpdate: Boolean
        get() = kind == SourceKind.ADDON && lilybloomAuth == false

    /** What the manifest last said, without the parts of the config the user set. */
    internal fun withPolicyOf(other: SourceConfig) =
        copy(
            allowDownloads = other.allowDownloads,
            checkValidLossless = other.checkValidLossless,
            qualityOptions = other.qualityOptions,
            lilybloomAuth = other.lilybloomAuth,
        )

    /** What the sources screen and the player show. */
    val displayName: String
        get() = label.ifBlank {
            baseUrl.takeIf { it.isNotBlank() }
                ?.let { runCatching { Uri.parse(it).host }.getOrNull() }
                ?: kind.label
        }

    /** Whether this has enough filled in to be worth contacting at all. */
    val isComplete: Boolean
        get() = !kind.needsServer || baseUrl.isNotBlank()
}
