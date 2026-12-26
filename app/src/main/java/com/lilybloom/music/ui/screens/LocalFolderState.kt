package com.lilybloom.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lilybloom.music.R
import com.lilybloom.music.data.LocalGroup
import com.lilybloom.music.data.LocalGroups
import com.lilybloom.music.data.model.BrowseType
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.playingRowMatcher
import com.lilybloom.music.data.settings.LibraryViewType
import com.lilybloom.music.data.settings.LocalMusicSort
import com.lilybloom.music.download.DownloadedCollection
import com.lilybloom.music.download.Downloads
import com.lilybloom.music.ui.components.LIBRARY_GRID_SPACING
import com.lilybloom.music.ui.components.MessageState
import com.lilybloom.music.ui.components.PAGE_GUTTER
import com.lilybloom.music.ui.components.SongRow
import com.lilybloom.music.ui.icons.LilyBloomIcons
import com.lilybloom.music.ui.theme.ArtworkPalette

/** What a device folder — Downloads, Local Music, the song cache, a file server. */
class LocalFolder(
    /** Held by the caller beside the page's scroll position. */
    val state: LocalFolderState,
    /** The running order, from the top bar's sort menu. */
    val sort: LocalMusicSort,
    val viewType: LibraryViewType,
    /** Downloads only: the releases those files were asked for as — see [LocalGroups.albumsOf]. */
    val collections: List<DownloadedCollection> = emptyList(),
    /** Downloads only: holding a song or an album selects it. */
    val selectable: Boolean = false,
    val onOpenGroup: (LocalGroup) -> Unit,
    /** An album or artist held — its menu, with the rows it covers in hand. */
    val onGroupLongPress: (LocalGroup) -> Unit,
    val onDelete: ((List<Song>) -> Unit)? = null,
    /** Copies the selection to WebDAV; null (no server configured) hides the action. */
    val onUpload: ((List<Song>) -> Unit)? = null,
    /** Cached songs only: saves tracks to Downloads straight from the song cache. */
    val onDownload: ((List<Song>) -> Unit)? = null,
    /** Cached songs only: takes the selection out of the song cache. */
    val onRemoveFromCache: ((List<Song>) -> Unit)? = null,
    /** Which ways of looking at the tracks this folder offers, in order. */
    val tabs: List<LocalFolderTab> = LocalFolderTab.BASIC,
    /** Local Music only: the offline player's own playlists, Liked first. */
    val playlists: List<LocalGroup> = emptyList(),
    /** Puts "New playlist" at the head of the Playlists tab. */
    val onCreatePlaylist: (() -> Unit)? = null,
)

enum class LocalFolderTab {
    SONGS,
    VIDEO,
    ARTISTS,
    ALBUMS,

    /** Playlists made on this device, of files on this device. */
    PLAYLISTS,

    /** The device's own directories, as a file manager shows them. */
    FOLDERS,
    ;

    companion object {
        /** Every folder's: the three readings any set of tracks has. */
        val BASIC = listOf(SONGS, ARTISTS, ALBUMS)

        /** Cached songs: audio and music videos in one pool. */
        val CACHE = listOf(SONGS, VIDEO, ARTISTS, ALBUMS)

        /** Local Music's: the whole device, so its playlists and directories too. */
        val DEVICE = listOf(SONGS, ARTISTS, ALBUMS, PLAYLISTS, FOLDERS)
    }
}

/** A folder's own state while its page is on the stack: the tab showing. */
@Stable
class LocalFolderState {
    var tab by mutableStateOf(LocalFolderTab.SONGS)

    var selectedIds by mutableStateOf<Set<String>>(emptySet())
        private set
    var selectedGroups by mutableStateOf<Set<String>>(emptySet())
        private set
    val selecting: Boolean get() = selectedIds.isNotEmpty()

    fun select(song: Song) {
        selectedIds = selectedIds + song.videoId
    }

    fun toggle(song: Song) {
        selectedIds = if (song.videoId in selectedIds) selectedIds - song.videoId else selectedIds + song.videoId
    }

    fun select(group: LocalGroup) {
        selectedGroups = selectedGroups + group.browseId
        selectedIds = selectedIds + group.songs.map { it.videoId }
    }

    fun toggle(group: LocalGroup) {
        if (group.browseId in selectedGroups) {
            selectedGroups = selectedGroups - group.browseId
            selectedIds = selectedIds - group.songs.mapTo(HashSet()) { it.videoId }
        } else {
            select(group)
        }
    }

    fun selectAll(songs: List<Song>) {
        selectedIds = songs.mapTo(linkedSetOf()) { it.videoId }
    }

    fun clear() {
        selectedIds = emptySet()
        selectedGroups = emptySet()
    }
}
