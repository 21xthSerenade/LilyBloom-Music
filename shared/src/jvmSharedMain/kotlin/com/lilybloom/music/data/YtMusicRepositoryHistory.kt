package com.lilybloom.music.data

import com.lilybloom.music.data.DebugLog as Log
import com.lilybloom.music.data.innertube.Innertube
import com.lilybloom.music.data.innertube.InnertubeParser
import com.lilybloom.music.data.model.HomeShelf
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.model.Song
import kotlinx.coroutines.sync.withLock

/** The lead shelf: the account's listening history, newest first. */
internal suspend fun YtMusicRepository.recentlyPlayed(): HomeShelf? {
    val ytSongs = if (Innertube.cookie != null) {
        runCatching { fetchHistory() }.getOrDefault(emptyList())
    } else {
        emptyList()
    }

    val allSongs = ytSongs.distinctBy { it.videoId }.take(RECENT_LIMIT)
    if (allSongs.isEmpty()) return null
    return HomeShelf(
        title = RECENT_TITLE,
        items = allSongs.map {
            ShelfItem(
                title = it.title,
                subtitle = it.artist,
                thumbnailUrl = it.thumbnailUrl,
                videoId = it.videoId,
                browseId = null,
            )
        },
    )
}

/** The raw fetch behind both [recentlyPlayed] and [history]. */
internal suspend fun YtMusicRepository.fetchHistory(): List<Song> = historyLock.withLock {
    val cookie = Innertube.cookie
    historyMemo?.takeIf { it.cookie == cookie && System.currentTimeMillis() - it.at < HISTORY_SHARE_MS }
        ?.let { return@withLock it.songs }
    InnertubeParser.collectSongsDeep(Innertube.browse(HISTORY)).distinctBy { it.videoId }
        .also { historyMemo = HistoryMemo(cookie, System.currentTimeMillis(), it) }
}
