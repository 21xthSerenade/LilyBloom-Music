package com.lilybloom.music.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import com.lilybloom.music.data.canvas.CanvasArtwork
import com.lilybloom.music.data.settings.LibrarySort
import kotlinx.coroutines.flow.StateFlow

/** What the shared pages — Home, Explore, Library, Search and the rows they are built from — need
 * from the app around them: a handful of the user's settings and which tracks are on disk. */
interface AppUiHost {
    /** A swipe on a track row plays it next rather than adding it to the end of the queue. */
    val swipeToPlayNext: StateFlow<Boolean>

    /** Playlist browse ids pinned to the front of the Library's Playlists shelf, in pin order. */
    val pinnedPlaylists: StateFlow<List<String>>

    /** How a Library "Show all" grid is ordered. */
    val librarySort: StateFlow<LibrarySort>

    /** Video ids of the tracks already downloaded, for the mark on their rows. */
    @Composable
    fun downloadedIds(): Set<String>

    /** A release's motion cover, for Home's Top Picks — the same lookup the album page makes. Null
     * is the normal answer, and the only one where the user has animated artwork off or the
     * platform has no lookup. */
    suspend fun releaseMotion(album: String, artist: String): CanvasArtwork? = null

    /**
     * Apple Music's looping clip of the YouTube artist [browseId], billed as
     * [artistName], for Home's Top Picks. Null as for [releaseMotion].
     */
    suspend fun artistMotion(browseId: String, artistName: String): CanvasArtwork? = null
}

object AppUi {
    @Volatile
    private var installed: AppUiHost? = null

    fun install(host: AppUiHost) {
        installed = host
    }

    val host: AppUiHost
        get() = checkNotNull(installed) { "AppUi.install was not called" }
}

/** Whether the feeds answer a pull at the top with a refresh. On a phone that is a drag with a
 * finger. */
val LocalPullToRefreshEnabled = staticCompositionLocalOf { true }
