package com.lilybloom.music.data

import com.lilybloom.music.data.innertube.Innertube
import com.lilybloom.music.data.innertube.InnertubeParser
import com.lilybloom.music.data.model.HomeShelf
import com.lilybloom.music.data.model.SearchResult

internal suspend fun shelvesOf(browseId: String): List<HomeShelf> =
    InnertubeParser.parseHome(Innertube.browse(browseId))

internal fun SearchResult.identityKey(): String = when (this) {
    is SearchResult.TopTrack -> "v:${song.videoId}"
    is SearchResult.Track -> "v:${song.videoId}"
    is SearchResult.Browse -> "b:${item.browseId}"
}
