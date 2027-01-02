package com.lilybloom.music.data

import com.lilybloom.music.data.model.Song

/** Outcome of the pairing lookup: a song, a true absence, or an unavailable check. */
internal sealed interface OfficialVersion {
    data class Found(val song: Song) : OfficialVersion
    data object NotPaired : OfficialVersion
    data class Unavailable(val miss: VersionLookupMiss) : OfficialVersion
}

/** Version of the video-matching rules. */
const val VIDEO_MATCHER_VERSION = 12

/** A cached official video with the matcher version and evidence that chose it. */
internal data class CachedVideoVersion(
    val song: Song,
    val matcherVersion: Int,
    val evidence: String,
)
