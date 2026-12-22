package com.lilybloom.music.data.sources.addon

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/** The wire shapes of the addon protocol this app speaks. */

/** What an addon says it is and what it can do. */
@Serializable
data class AddonManifest(
    @SerialName("id") val id: String = "",
    @SerialName("name") val name: String = "",
    @SerialName("version") val version: String = "",
    @SerialName("resources") val resources: List<String> = emptyList(),
    /** The settings schema the addon declares, when it declares one. */
    @SerialName("settings") val settings: List<AddonSetting> = emptyList(),
    /** `allowDownloads` — whether the addon lets its streams be saved. `0` keeps it to. */
    @SerialName("allowDownloads") val allowDownloads: JsonElement? = null,
    /** `checkValidLossless` — whether the addon is only to be used when the phone has an. */
    @SerialName("checkValidLossless") val checkValidLossless: JsonElement? = null,
    /** `lilybloomAuth`: the addon only serves the genuine LilyBloom Music app. */
    @SerialName("lilybloomAuth") val lilybloomAuth: JsonElement? = null,
) {
    val requiresLilyBloomAuth: Boolean get() = lilybloomAuth.asFlag() ?: false

    val downloadsAllowed: Boolean get() = allowDownloads.asFlag() ?: true

    val requiresLosslessOutput: Boolean get() = checkValidLossless.asFlag() ?: false

    /** The renditions the listener can choose between, from a declared `quality` select. */
    val qualityOptions: List<AddonQualityOption>
        get() = settings.firstOrNull { it.key == AddonClient.QUALITY_KEY }
            ?.options.orEmpty()
            .mapNotNull { option ->
                val value = option.stringValue ?: return@mapNotNull null
                AddonQualityOption(value, option.labelText ?: value)
            }
            .distinctBy { it.value }
            .takeIf { it.size > 1 }
            .orEmpty()

    fun declares(resource: String): Boolean =
        resources.any { it.equals(resource, ignoreCase = true) }

    /** Whether this addon is worth asking anything. */
    val isPlayable: Boolean get() = resources.isEmpty() || declares("search")

    /** What to show when the user did not name the addon themselves. */
    val displayName: String get() = name.ifBlank { id }
}

/** One declared setting, reduced to the two things this app does with it. */
@Serializable
data class AddonSetting(
    @SerialName("key") val key: String = "",
    @SerialName("default") val default: JsonElement? = null,
    @SerialName("options") val options: List<AddonSettingOption> = emptyList(),
) {
    /** [default] as the string that would go in a query parameter, or null. */
    val defaultValue: String? get() = default?.asQueryValue()
}

/** One choice in a select. */
@Serializable
data class AddonSettingOption(
    @SerialName("value") val value: JsonElement? = null,
    /** Read as an element so an addon's odd label costs the label, not the whole manifest. */
    @SerialName("label") val label: JsonElement? = null,
) {
    val stringValue: String? get() = value?.asQueryValue()

    val labelText: String? get() = label?.asQueryValue()
}

/** One entry of an addon's quality picker, as stored with the source. */
@Serializable
data class AddonQualityOption(
    val value: String,
    val label: String,
)

/** A search answer. */
@Serializable
data class AddonSearchResponse(
    @SerialName("tracks") val tracks: List<AddonTrack> = emptyList(),
)

@Serializable
data class AddonTrack(
    @SerialName("id") val id: String = "",
    @SerialName("title") val title: String = "",
    @SerialName("artist") val artist: String = "",
    @SerialName("album") val album: String = "",
    /** Seconds. */
    @SerialName("duration") val duration: Double? = null,
    @SerialName("artworkURL") val artworkURL: String? = null,
    @SerialName("albumArtworkURL") val albumArtworkURL: String? = null,
    /** `mp3`, `flac`, `aac`, `m4a` — what the row is, when the addon says. */
    @SerialName("format") val format: String = "",
    /** Not in the spec, but several addons send it and it says the same thing. */
    @SerialName("audioQuality") val audioQuality: String = "",
    /** How the recording is mixed, when the catalogue distinguishes: `STEREO`, `DOLBY_ATMOS`. */
    @SerialName("audioMode") val audioMode: String? = null,
    @SerialName("audioModes") val audioModes: List<String> = emptyList(),
    /** Some addons state it outright instead of, or as well as, in [audioModes]. */
    @SerialName("atmos") val atmos: Boolean? = null,
    /** A stream URL for the row itself. */
    @SerialName("streamURL") val streamURL: String? = null,
) {
    val durationSec: Int? get() = duration?.takeIf { it > 0 }?.toInt()

    /** Whichever artwork the addon filled in. */
    val artwork: String? get() = artworkURL?.ifBlank { null } ?: albumArtworkURL?.ifBlank { null }

    /** Whether this row is the immersive mix rather than a stereo one. */
    val isDolbyAtmos: Boolean
        get() = atmos == true || ATMOS_HINT.containsMatchIn(
            "$audioQuality ${audioMode.orEmpty()} ${audioModes.joinToString(" ")} $format",
        )

    /** Whether the row names the hi-res tier — Tidal's `HI_RES_LOSSLESS`, `hires-96`, `24-bit`. */
    val isHiRes: Boolean get() = HI_RES_HINT.containsMatchIn("$audioQuality $format")
}

/** How a row spells the hi-res lossless tier in its quality label. */
private val HI_RES_HINT = Regex("""hi[-_ ]?res|24[-_ ]?bit""", RegexOption.IGNORE_CASE)

/** The spellings an addon uses for an immersive mix, in any free-text field. */
private val ATMOS_HINT = Regex("""atmos|dolby|eac3[_-]?joc|ec-?3""", RegexOption.IGNORE_CASE)

/** What is on the end of a `/stream/{id}` call. */
@Serializable
data class AddonStream(
    @SerialName("url") val url: String = "",
    /** Free text: `mp3`, `flac`, `dash`. */
    @SerialName("format") val format: String = "",
    @SerialName("quality") val quality: String = "",
    /** Non-standard spellings of [quality] that addons in the wild send instead. */
    @SerialName("streamQuality") val streamQuality: String = "",
    @SerialName("audioQuality") val audioQuality: String = "",
    @SerialName("codec") val codec: String? = null,
    @SerialName("fileCodec") val fileCodec: String? = null,
    @SerialName("container") val container: String? = null,
    @SerialName("containerFormat") val containerFormat: String? = null,
    /** `none`, `hls` or `dash` — what the URL points at. */
    @SerialName("manifest") val manifest: String? = null,
    /** An older spelling some addons send in place of [manifest]. */
    @SerialName("mediaType") val mediaType: String? = null,
    @SerialName("mimeType") val mimeType: String? = null,
    /** `false`, or the name of a DRM scheme. */
    @SerialName("encrypted") val encrypted: JsonElement? = null,
    @SerialName("sampleRate") val sampleRate: Double? = null,
    @SerialName("bitDepth") val bitDepth: Double? = null,
    /** Bits per second, per the spec's neighbours; normalised in [kbps]. */
    @SerialName("bitrate") val bitrate: Double? = null,
    @SerialName("audioMode") val audioMode: String? = null,
    @SerialName("audioModes") val audioModes: List<String> = emptyList(),
    /** Why there is no [url], when the addon bothered to say. */
    @SerialName("error") val error: String? = null,
) {
    /** Whichever codec field the addon filled in, lowercased. */
    val statedCodec: String?
        get() = (codec?.ifBlank { null } ?: fileCodec?.ifBlank { null })?.lowercase()

    /** Whichever container field the addon filled in, lowercased. */
    val statedContainer: String?
        get() = (container?.ifBlank { null } ?: containerFormat?.ifBlank { null })?.lowercase()

    /** Every free-text quality field at once, for the label readers to scan. */
    val qualityText: String get() = "$quality $streamQuality $audioQuality $format"

    /** Whether this rendition is behind a DRM scheme. */
    val isEncrypted: Boolean
        get() {
            val element = encrypted as? JsonPrimitive ?: return false
            element.booleanOrNull?.let { return it }
            return element.content.isNotBlank() &&
                !element.content.equals("false", ignoreCase = true) &&
                !element.content.equals("none", ignoreCase = true)
        }

    /** The transport the addon declares, normalised. */
    val transport: String?
        get() {
            val stated = manifest?.ifBlank { null }
                ?: mediaType?.ifBlank { null }
                ?: format.ifBlank { null }
                ?: return null
            return when (stated.lowercase()) {
                "hls", "m3u8", "application/x-mpegurl", "application/vnd.apple.mpegurl" -> HLS
                "dash", "mpd", "application/dash+xml" -> DASH
                else -> null
            }
        }

    /** The sample rate, from the field if the addon filled it in and from its own quality. */
    val sampleRateHz: Int?
        get() = sampleRate?.takeIf { it > 0 }?.let {
            if (it < 1000) (it * 1000).toInt() else it.toInt()
        } ?: KHZ_LABEL.find(qualityText)?.groupValues?.get(1)?.toDoubleOrNull()
            ?.takeIf { it > 0 }?.let { (it * 1000).toInt() }

    /** As [sampleRateHz], for bit depth: the number in `24-bit` when there is no field. */
    val bits: Int?
        get() = bitDepth?.takeIf { it > 0 }?.toInt()
            ?: BIT_DEPTH_LABEL.find(qualityText)?.groupValues?.get(1)?.toIntOrNull()
                ?.takeIf { it in 8..32 }

    /** The bitrate in kbps, whichever unit the addon used. */
    val kbps: Int?
        get() = bitrate?.takeIf { it > 0 }?.let { if (it > 3_000) (it / 1000).toInt() else it.toInt() }
            ?: KBPS_LABEL.find(qualityText)?.groupValues?.get(1)?.toIntOrNull()

    /** Whether the addon says this is the immersive mix rather than a stereo one. */
    val isDolbyAtmos: Boolean
        get() = ATMOS_HINT.containsMatchIn(
            "$qualityText ${audioMode.orEmpty()} ${audioModes.joinToString(" ")} ${statedCodec.orEmpty()}",
        )

    companion object {
        const val HLS = "hls"
        const val DASH = "dash"

        private val KBPS_LABEL = Regex("""(\d{2,4})\s*kbps""", RegexOption.IGNORE_CASE)
        private val KHZ_LABEL = Regex("""([\d.]+)\s*kHz""", RegexOption.IGNORE_CASE)
        private val BIT_DEPTH_LABEL = Regex("""(\d{1,2})\s*-?\s*bit""", RegexOption.IGNORE_CASE)
    }
}

/** A JSON scalar as the string that would go in a query parameter. */
/** A manifest switch, however the addon wrote it: `1`/`0`, `true`/`false`. */
internal fun JsonElement?.asFlag(): Boolean? {
    val primitive = this as? JsonPrimitive ?: return null
    if (primitive is JsonNull) return null
    primitive.booleanOrNull?.let { return it }
    return when (primitive.content.trim().lowercase()) {
        "1", "true", "yes", "on" -> true
        "0", "false", "no", "off" -> false
        else -> primitive.content.toDoubleOrNull()?.let { it != 0.0 }
    }
}

private fun JsonElement.asQueryValue(): String? {
    if (this is JsonNull) return null
    val primitive = this as? JsonPrimitive ?: return null
    return primitive.content.ifBlank { null }
}
