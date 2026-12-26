package com.lilybloom.music.data

import com.lilybloom.music.data.innertube.InnertubeParser
import com.lilybloom.music.data.model.HomeShelf
import com.lilybloom.music.data.model.Song

/** Steps 1 and 2 of [quickPicks], off a home feed already fetched. */
internal fun quickPicksFromHomeShelves(shelves: List<HomeShelf>, excludeSongIds: Set<String>): List<Song> {
    val qpShelf = shelves.firstOrNull {
        it.title.contains("quick", ignoreCase = true) ||
            it.title.contains("pick", ignoreCase = true) ||
            it.title.contains("mix", ignoreCase = true) ||
            it.title.contains("recommend", ignoreCase = true)
    }
    val qpSongs = qpShelf?.items?.mapNotNull { item ->
        item.videoId?.takeUnless { it in excludeSongIds }?.let { vid ->
            Song(
                videoId = vid,
                title = item.title,
                artist = InnertubeParser.artistFromSubtitle(item.subtitle),
                thumbnailUrl = item.thumbnailUrl,
            )
        }
    }.orEmpty()
    if (qpSongs.size >= MIN_QUICK_PICKS) return qpSongs

    val candidateShelves = if (shelves.size > 1) {
        shelves.drop(1).filterNot {
            it.title.contains("recent", ignoreCase = true) ||
                it.title.contains("history", ignoreCase = true) ||
                it.title.contains("listen again", ignoreCase = true)
        }
    } else shelves

    val homeShelfSongs = qpSongs + candidateShelves.flatMap { shelf ->
        shelf.items.mapNotNull { item ->
            item.videoId?.takeUnless { it in excludeSongIds }?.let { vid ->
                Song(
                    videoId = vid,
                    title = item.title,
                    artist = InnertubeParser.artistFromSubtitle(item.subtitle),
                    thumbnailUrl = item.thumbnailUrl,
                )
            }
        }
    }

    return homeShelfSongs.distinctBy { it.videoId }
}

internal const val MIN_QUICK_PICKS = 5
