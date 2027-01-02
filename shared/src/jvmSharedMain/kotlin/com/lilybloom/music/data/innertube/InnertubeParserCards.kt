package com.lilybloom.music.data.innertube

import com.lilybloom.music.data.model.ShelfItem
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull


internal fun parseTwoRowItem(renderer: JsonObject?): ShelfItem? {
    if (renderer == null) return null
    val title = renderer.o("title").runs()
    if (title.isBlank()) return null
    val endpoint = renderer.o("navigationEndpoint")
    val browseId = endpoint.o("browseEndpoint").s("browseId")
    val videoId = endpoint.o("watchEndpoint").s("videoId")
        ?: browseId?.takeIf { it.startsWith("MPED") }?.removePrefix("MPED")
    val resolvedBrowseId = browseId?.takeUnless { it.startsWith("MPED") }
    val thumbnails = renderer.o("thumbnailRenderer").o("musicThumbnailRenderer")
        .o("thumbnail").a("thumbnails")
    val subtitle = renderer.o("subtitle").runs()
    val videoType = renderer.musicVideoType().asVideoOrNull()
    val widescreen = thumbnails.isNotSquare() ||
        renderer.s("aspectRatio")?.contains("16_9") == true
    val isVideo = resolvedBrowseId == null && videoId != null && (videoType ?: widescreen)
    if (resolvedBrowseId != null &&
        !resolvedBrowseId.startsWith("VL") &&
        !resolvedBrowseId.startsWith("PL") &&
        !resolvedBrowseId.startsWith("MPRE") &&
        !resolvedBrowseId.startsWith("UC") &&
        (VIDEO_WORD.containsMatchIn(title) || VIDEO_WORD.containsMatchIn(subtitle))
    ) {
        return null
    }
    return ShelfItem(
        title = title,
        subtitle = subtitle,
        thumbnailUrl = thumbnails.best(),
        videoId = videoId,
        browseId = resolvedBrowseId,
        isVideo = isVideo,
        durationText = subtitle.split(" • ").firstNotNullOfOrNull { normalizedDuration(it) },
        isOfficialMusicVideo = renderer.musicVideoType() == MUSIC_VIDEO_TYPE_OMV,
        viewCount = parseViewCount(subtitle),
        isOfficialSource = renderer.musicVideoType().isOfficialSourceType(),
    )
}

/** Playlist-id prefixes nothing can be added to. */
internal val NOT_EDITABLE = listOf("LM", "SE", "RD", "OLAK", "MPRE")

/** YouTube nests this badge differently across search, album and queue renderers. */
internal fun JsonElement?.hasExplicitBadge(): Boolean? =
    true.takeIf {
        when (this) {
            is JsonPrimitive -> contentOrNull == "MUSIC_EXPLICIT_BADGE"
            is JsonArray -> any { it.hasExplicitBadge() == true }
            is JsonObject -> values.any { it.hasExplicitBadge() == true }
            null -> false
        }
    }

/** A runtime; some locales render the separator as a dot ("3.44"). */
internal val DURATION = Regex("""\d+(?:[:.][0-5]\d){1,2}""")

/** [DURATION] text in the colon form every other row states. */
internal fun normalizedDuration(text: String?): String? =
    text?.trim()?.takeIf { it.matches(DURATION) }?.replace('.', ':')
/** One unit of an episode's runtime — "2 hr", "43 min", "10 sec". */
internal val RUNTIME_PART = Regex("""(\d+)\s*(hours?|hr|min|sec)""", RegexOption.IGNORE_CASE)
internal val YEAR = Regex("""\d{4}""")
/** A counted quantity rather than a name — "12.4M plays", "13 songs", "1 hour, 4 minutes". */
internal val TALLY = Regex(
    """[\d.,]+\s*(?:[KMB]|rb|jt)?\s*(?:x\s*)?""" +
        """(plays|views|likes|songs|tracks|subscribers|ditonton|penayangan|""" +
        """hours?|minutes?|seconds?)\b.*""",
    RegexOption.IGNORE_CASE,
)
/** Header words that mark a page as a release, whose rows share its credit. */
internal val RELEASE_WORDS = setOf("album", "single", "ep")
internal val HEADER_RENDERERS = listOf(
    "musicResponsiveHeaderRenderer",
    "musicDetailHeaderRenderer",
)
/** Header lines that name the artist, in either header shape. */
internal val HEADER_CREDIT_LINES = listOf("straplineTextOne", "subtitle")
internal val TYPE_WORDS = setOf(
    "song", "video", "album", "single", "ep", "artist",
    "playlist", "podcast", "episode",
)
/** Flags a browse card as video content: "50 videos" in a subtitle (instead of "50. */
internal val VIDEO_WORD = Regex("""\bvideos?\b""", RegexOption.IGNORE_CASE)
