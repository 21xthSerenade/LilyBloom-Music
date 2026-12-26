package com.lilybloom.music

import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.sources.TrackMatcher

/** Shared song/matching fixture for the source-layer tests split out of SourcesTest. */
abstract class SourcesTestBase {

    internal fun song(title: String, artist: String, duration: String? = null, album: String? = null) =
        Song(videoId = "x", title = title, artist = artist, thumbnailUrl = null, durationText = duration, albumName = album)

    internal fun matches(candidate: Song, title: String, artist: String, durationSec: Int? = null) =
        TrackMatcher.matches(candidate, title, artist, durationSec)
}
