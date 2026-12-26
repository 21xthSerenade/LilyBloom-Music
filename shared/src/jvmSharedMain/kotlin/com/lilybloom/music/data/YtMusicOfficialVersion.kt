package com.lilybloom.music.data

import com.lilybloom.music.data.model.Song

/** Outcome of the pairing lookup: a song, a true absence, or an unavailable check. */
internal sealed interface OfficialVersion {
    data class Found(val song: Song) : OfficialVersion
    data object NotPaired : OfficialVersion
    data class Unavailable(val miss: VersionLookupMiss) : OfficialVersion
}
