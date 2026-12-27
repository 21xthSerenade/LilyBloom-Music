package com.lilybloom.music.data.model

fun Song.durationMillis(): Long = durationText.durationMillis()

/** As [Song.durationMillis], for `M:SS`, `H:MM:SS`, or locale-dotted `M.SS`. */
fun String?.durationMillis(): Long {
    val parts = this?.trim()?.takeIf { it.isNotEmpty() }?.split(':', '.') ?: return 0L
    val numbers = parts.map { it.trim().toLongOrNull() ?: return 0L }
    if (numbers.drop(1).any { it !in 0L..59L }) return 0L
    val seconds = when (numbers.size) {
        2 -> numbers[0] * 60 + numbers[1]
        3 -> numbers[0] * 3_600 + numbers[1] * 60 + numbers[2]
        else -> return 0L
    }
    return (seconds * 1_000).coerceAtLeast(0L)
}

/** As [Song.artworkAt], for artwork that isn't a track's. */
fun String?.artworkAt(px: Int): String? {
    if (this == null) return null
    if ("mzstatic.com/image/thumb/" in this) {
        val match = MZSTATIC_SIZE_REGEX.find(this)
        if (match != null) {
            val width = match.groupValues[1].toInt()
            val height = match.groupValues[2].toInt()
            val longest = maxOf(width, height)
            if (longest > 0) {
                val scaledWidth = (width.toLong() * px / longest).toInt().coerceAtLeast(1)
                val scaledHeight = (height.toLong() * px / longest).toInt().coerceAtLeast(1)
                return replaceRange(
                    match.range,
                    "/${scaledWidth}x${scaledHeight}${match.groupValues[3]}.${match.groupValues[4]}",
                )
            }
        }
        return this
    }
    if (hostEndsWith("scdn.co")) {
        val match = SPOTIFY_ART_REGEX.find(this)
        if (match != null) {
            val code = when {
                px >= 480 -> "0000b273"
                px >= 200 -> "00004851"
                else -> "00001e02"
            }
            return replaceRange(match.range, "ab67616d$code")
        }
        return this
    }
    if (hostEndsWith("dzcdn.net") || hostEndsWith("tidal.com")) {
        val match = SEGMENT_SIZE_REGEX.find(this)
        if (match != null) {
            val width = match.groupValues[1].toInt()
            val height = match.groupValues[2].toInt()
            val longest = maxOf(width, height)
            if (longest > 0) {
                val scaledWidth = (width.toLong() * px / longest).toInt().coerceAtLeast(1)
                val scaledHeight = (height.toLong() * px / longest).toInt().coerceAtLeast(1)
                return replaceRange(match.range, "/${scaledWidth}x${scaledHeight}")
            }
        }
        return this
    }
    val sized = this.replace(SIZE_HINT, "w$px-h$px")
    return when {
        isGoogleImageHost(this) -> {
            val paramSized = sized.replace(PARAM_SIZE_HINT, "=s$px")
            // Presence, not change: =s720 asked at 720 replaces to itself,
            // and appending =w720-h720 after it breaks the URL.
            if (PARAM_SIZE_HINT.containsMatchIn(sized) || SIZE_HINT.containsMatchIn(sized)) {
                paramSized
            } else {
                // No size hint at all: the server default is small, so
                // state the rung explicitly instead of upscaling it.
                val query = paramSized.indexOf('?')
                if (query >= 0) {
                    paramSized.substring(0, query) + "=w$px-h$px" +
                        paramSized.substring(query)
                } else {
                    "$paramSized=w$px-h$px"
                }
            }
        }
        isYouTubeThumbnailHost(this) -> upgradeYouTubeThumbnail(sized, px)
        else -> sized
    }
}

private val MZSTATIC_SIZE_REGEX = Regex("""/(\d+)x(\d+)([a-zA-Z][a-zA-Z0-9-]*)\.(jpg|jpeg|png|webp)(?=$|[?#])""")

/** Spotify album art: family `ab67616d` plus the 8-hex-digit size code. */
private val SPOTIFY_ART_REGEX = Regex("""ab67616d[0-9a-fA-F]{8}""")

/** A `500x500` size segment in the path, as Deezer and Tidal write it. */
private val SEGMENT_SIZE_REGEX = Regex("""/(\d+)x(\d+)(?=[/.?#]|$)""")

/** Whether this URL's host is [domain] or a subdomain of it. */
private fun String.hostEndsWith(domain: String): Boolean {
    val host = substringAfter("://", "")
        .ifEmpty { substringAfter("//", "") }
        .substringBefore('/')
        .substringBefore(':')
        .substringBefore('?')
        .lowercase()
    return host == domain || host.endsWith(".$domain")
}

private fun isGoogleImageHost(url: String): Boolean {
    val host = url.substringAfter("://", "")
        .ifEmpty { url.substringAfter("//", "") }
        .substringBefore('/')
        .substringBefore(':')
        .substringBefore('?')
        .lowercase()
    return host == "ggpht.com" || host.endsWith(".ggpht.com") ||
        host == "googleusercontent.com" || host.endsWith(".googleusercontent.com")
}

internal fun isYouTubeThumbnailHost(url: String): Boolean {
    val host = url.substringAfter("://", "")
        .ifEmpty { url.substringAfter("//", "") }
        .substringBefore('/')
        .substringBefore(':')
        .substringBefore('?')
        .lowercase()
    return host == "i.ytimg.com" || host.endsWith(".ytimg.com") ||
        host == "img.youtube.com" || host.endsWith(".youtube.com")
}

/** YouTube's thumbnail renditions, smallest to largest. */
private val YT_THUMB_NAME_REGEX = Regex("/(default|mqdefault|hqdefault|sddefault|hq720|maxresdefault)\\.([a-zA-Z0-9]+)")

/** The renditions an old or low-resolution upload doesn't have: each answers 404 for it. */
private val YT_UPGRADED_RENDITIONS = setOf("sddefault", "hq720", "maxresdefault")

internal fun upgradeYouTubeThumbnail(url: String, px: Int): String {
    val match = YT_THUMB_NAME_REGEX.find(url) ?: return url
    val current = match.groupValues[1]
    // A still is drawn cropped, so its height is the sharpness that counts:
    // hqdefault is 480x360, sddefault 640x480, maxresdefault 1280x720. A row
    // asking for 320px is sharp at hqdefault; sddefault only doubles the
    // bytes on a weak signal, and a 480px card needs sddefault, not maxres.
    val target = when {
        px > 480 -> "maxresdefault"
        px > 360 -> "sddefault"
        px > 180 -> "hqdefault"
        current in YT_UPGRADED_RENDITIONS -> "hqdefault"
        else -> return url
    }
    return if (target == current) url else withRendition(url, match, target)
}

private val YT_THUMB_VIDEO_ID = Regex("""/vi(?:_webp)?/([A-Za-z0-9_-]{11})/""")

/**
 * Identity of a proven-missing large rendition. The large renditions of
 * one video exist or miss together, so one 404 settles every rung of
 * that video instead of each surface paying its own.
 */
fun youTubeThumbnailMissingKey(url: String): String =
    youTubeThumbnailVideoId(url) ?: url

/** The video a YouTube thumbnail URL names, when it names one. */
internal fun youTubeThumbnailVideoId(url: String): String? =
    if (isYouTubeThumbnailHost(url)) {
        YT_THUMB_VIDEO_ID.find(url)?.groupValues?.get(1)
    } else {
        null
    }

/** The copy every YouTube video has, for a thumbnail [artworkAt] asked a larger rendition. */
fun youTubeThumbnailFallback(url: String): String? {
    if (!isYouTubeThumbnailHost(url)) return null
    val match = YT_THUMB_NAME_REGEX.find(url) ?: return null
    if (match.groupValues[1] !in YT_UPGRADED_RENDITIONS) return null
    return withRendition(url, match, "hqdefault")
}

/** [url] naming [rendition] instead. */
private fun withRendition(url: String, match: MatchResult, rendition: String): String =
    (url.substring(0, match.range.first) + "/$rendition.${match.groupValues[2]}" + url.substring(match.range.last + 1))
        .substringBefore('?')

private val SIZE_HINT = Regex("""w\d+-h\d+""")
private val PARAM_SIZE_HINT = Regex("""=s\d+""")

/** Artwork for a list row. */
const val ROW_ART_PX = 320

/** Artwork for an avatar or channel face: at most 72dp drawn. */
const val AVATAR_ART_PX = 192

/** Artwork for a shelf card: 150dp wide, so about 450px at 3x. */
const val CARD_ART_PX = 480

/** Artwork for a page header, drawn near enough full width: about 360dp. */
const val HEADER_ART_PX = 1080

/** Artwork handed to the media session — the lock screen, the notification, Android Auto. */
const val NOTIFICATION_ART_PX = 720

/** Artwork for the full player — the sleeve and the full-bleed banner both. */
const val PLAYER_ART_PX = 1200

/** Artwork for a poster or share card sleeve. */
const val POSTER_ART_PX = 960

/** Memory-cache namespace shared by the player and same-resolution widgets. */
const val PLAYER_ART_MEMORY_CACHE_KEY_EXTRA = "lilybloom_player_art_px"

/** The smallest rung of the artwork ladder that still covers [drawnPx] drawn pixels. */
fun artworkRungFor(drawnPx: Int): Int = when {
    drawnPx <= AVATAR_ART_PX -> AVATAR_ART_PX
    drawnPx <= ROW_ART_PX -> ROW_ART_PX
    drawnPx <= CARD_ART_PX -> CARD_ART_PX
    drawnPx <= NOTIFICATION_ART_PX -> NOTIFICATION_ART_PX
    drawnPx <= HEADER_ART_PX -> HEADER_ART_PX
    else -> PLAYER_ART_PX
}

