package com.lilybloom.music.data

import com.lilybloom.music.data.model.Song

internal const val HISTORY = "FEmusic_history"

/** Enough to scroll through, short of turning the shelf into the history page. */
internal const val RECENT_LIMIT = 20

internal class HistoryMemo(val cookie: String?, val at: Long, val songs: List<Song>)
