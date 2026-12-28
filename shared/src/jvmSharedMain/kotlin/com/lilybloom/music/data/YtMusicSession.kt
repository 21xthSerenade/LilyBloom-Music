package com.lilybloom.music.data

import com.lilybloom.music.data.innertube.Innertube

/** Hash of the acting session; the cookie itself is never stored or logged. */
internal fun sessionKey(): String {
    val identity = Innertube.identity ?: return "guest"
    val digest = java.security.MessageDigest.getInstance("SHA-256")
        .digest(identity.toByteArray(Charsets.UTF_8))
    return digest.take(8).joinToString("") { "%02x".format(it) }
}

internal fun missKey(videoId: String): String = "${sessionKey()}|$videoId"

/** Positive video picks belong to the acting session that ranked them. */
internal fun positiveVideoKey(videoId: String): String = missKey(videoId)

/** Video misses are matcher-versioned: a matcher change revalidates them. */
internal fun videoMissKey(videoId: String): String =
    "${missKey(videoId)}|video-matcher-$VIDEO_MATCHER_VERSION"
