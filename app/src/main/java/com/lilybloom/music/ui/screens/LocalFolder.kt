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

/** The Artists or Albums tab's entries, narrowed by [query]. */
@Composable
fun rememberLocalFolderGroups(
    browseId: String,
    folder: LocalFolder,
    tab: LocalFolderTab,
    songs: List<Song>,
    query: String,
): List<LocalGroup> = remember(browseId, tab, songs, folder.collections, folder.playlists, query) {
    fun LocalGroup.matches() = query.isBlank() ||
        title.contains(query, ignoreCase = true) ||
        subtitle.contains(query, ignoreCase = true)
    when (tab) {
        LocalFolderTab.SONGS, LocalFolderTab.VIDEO -> emptyList()
        LocalFolderTab.ARTISTS -> LocalGroups.artistsOf(browseId, songs).filter { it.matches() }
        LocalFolderTab.ALBUMS -> LocalGroups.albumsOf(browseId, songs, folder.collections).filter { it.matches() }
        LocalFolderTab.PLAYLISTS -> folder.playlists.filter { it.matches() }
        LocalFolderTab.FOLDERS -> LocalGroups.foldersOf(browseId, songs).filter { it.matches() }
    }
}

/** The folder's part of the release page's list, from the tab control down. */
internal fun LazyListScope.localFolderItems(
    folder: LocalFolder,
    state: LocalFolderState,
    songs: List<Song>,
    groups: List<LocalGroup>,
    query: String,
    columns: Int,
    palette: ArtworkPalette,
    currentSong: Song?,
    isPlaying: Boolean,
    onSongClick: (List<Song>, Int) -> Unit,
    onSongLongPress: (Song) -> Unit,
    onSongSwipe: (Song) -> Unit,
) {
    val tabs = folder.tabs
    item(key = "folder-tabs") {
        SegmentedControl(
            options = tabs.map { it.label() },
            selectedIndex = tabs.indexOf(state.tab).coerceAtLeast(0),
            onSelect = { state.tab = tabs[it] },
            modifier = Modifier.padding(start = PAGE_GUTTER, end = PAGE_GUTTER, bottom = 14.dp),
        )
    }

    if (state.tab == LocalFolderTab.PLAYLISTS && query.isBlank()) {
        folder.onCreatePlaylist?.let { create ->
            item(key = "folder-new-playlist") {
                NewPlaylistRow(palette, onClick = create)
                FolderDivider(palette)
            }
        }
    }

    val grid = folder.viewType == LibraryViewType.GRID
    val visibleSongs = when {
        LocalFolderTab.VIDEO !in tabs -> songs
        state.tab == LocalFolderTab.VIDEO -> songs.filter { it.isVideo }
        state.tab == LocalFolderTab.SONGS -> songs.filterNot { it.isVideo }
        else -> songs
    }
    val empty = when (state.tab) {
        LocalFolderTab.SONGS, LocalFolderTab.VIDEO -> visibleSongs.isEmpty()
        else -> groups.isEmpty()
    }
    if (empty) {
        item(key = "folder-empty") {
            MessageState(
                if (query.isNotBlank()) {
                    stringResource(R.string.nothing_matches, query)
                } else if (state.tab == LocalFolderTab.VIDEO) {
                    stringResource(R.string.cached_videos_empty)
                } else if (state.tab == LocalFolderTab.ALBUMS) {
                    stringResource(R.string.no_local_albums)
                } else if (state.tab == LocalFolderTab.FOLDERS) {
                    stringResource(R.string.no_local_folders)
                } else {
                    stringResource(R.string.no_tracks_here)
                },
            )
        }
        return
    }

    val songClick: (Int) -> Unit = { index ->
        if (state.selecting) state.toggle(visibleSongs[index]) else onSongClick(visibleSongs, index)
    }
    val songHold: (Song) -> Unit = { song ->
        if (folder.selectable) state.select(song) else onSongLongPress(song)
    }
    val groupClick: (LocalGroup) -> Unit = { group ->
        if (state.selecting && group.type != BrowseType.OTHER) state.toggle(group) else folder.onOpenGroup(group)
    }
    val groupHold: (LocalGroup) -> Unit = { group ->
        if (folder.selectable && group.type != BrowseType.OTHER) state.select(group) else folder.onGroupLongPress(group)
    }

    val isCurrentRow = playingRowMatcher(visibleSongs, currentSong)
    when (state.tab) {
        LocalFolderTab.SONGS, LocalFolderTab.VIDEO -> if (grid) {
            gridRows(visibleSongs.indices.toList(), columns, key = { "song-${visibleSongs[it].videoId}-$it" }) { index ->
                val song = visibleSongs[index]
                SongGridCard(
                    song = song,
                    selected = song.videoId in state.selectedIds,
                    isCurrent = isCurrentRow(song),
                    isPlaying = isCurrentRow(song) && isPlaying,
                    palette = palette,
                    onClick = { songClick(index) },
                    onLongPress = { songHold(song) },
                )
            }
        } else {
            itemsIndexed(visibleSongs, key = { index, song -> "song-${song.videoId}-$index" }) { index, song ->
                SongRow(
                    song = song,
                    selected = song.videoId in state.selectedIds,
                    isCurrent = isCurrentRow(song),
                    isPlaying = isCurrentRow(song) && isPlaying,
                    searchPlayingStyle = true,
                    showSourceQuality = true,
                    activeTint = palette.accent,
                    subtitleColor = palette.onBackgroundVariant,
                    rowBackground = Color.Transparent,
                    downloadedTint = null,
                    onClick = { songClick(index) },
                    onLongPress = { songHold(song) },
                    onMore = { onSongLongPress(song) },
                    onSwipeToQueue = { onSongSwipe(song) },
                    trailing = folder.onDownload?.takeUnless { song.isVideo }?.let { download ->
                        { RowDownloadButton(song, palette) { download(listOf(song)) } }
                    },
                )
                if (index < visibleSongs.lastIndex) FolderDivider(palette)
            }
        }

        LocalFolderTab.ARTISTS -> if (grid) {
            gridRows(groups, columns, key = { it.browseId }) { group ->
                ArtistGridCard(group, palette, onClick = { groupClick(group) }, onLongPress = { groupHold(group) })
            }
        } else {
            items(groups, key = { it.browseId }) { group ->
                ArtistRow(group, palette, onClick = { groupClick(group) }, onLongPress = { groupHold(group) })
                FolderDivider(palette)
            }
        }

        LocalFolderTab.ALBUMS, LocalFolderTab.PLAYLISTS, LocalFolderTab.FOLDERS -> if (grid) {
            gridRows(groups, columns, key = { it.browseId }) { group ->
                AlbumGridCard(
                    group = group,
                    palette = palette,
                    selected = group.browseId in state.selectedGroups,
                    onClick = groupClick,
                    onLongPress = { groupHold(group) },
                )
            }
        } else {
            items(groups, key = { it.browseId }) { group ->
                AlbumRow(
                    group = group,
                    palette = palette,
                    selected = group.browseId in state.selectedGroups,
                    onClick = groupClick,
                    onLongPress = { groupHold(group) },
                )
                FolderDivider(palette)
            }
        }
    }
}

@Composable
internal fun LocalFolderTab.label(): String = stringResource(
    when (this) {
        LocalFolderTab.SONGS -> R.string.songs
        LocalFolderTab.VIDEO -> R.string.videos
        LocalFolderTab.ARTISTS -> R.string.artists
        LocalFolderTab.ALBUMS -> R.string.albums
        LocalFolderTab.PLAYLISTS -> R.string.playlists
        LocalFolderTab.FOLDERS -> R.string.folders
    },
)

@Composable
private fun NewPlaylistRow(palette: ArtworkPalette, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = PAGE_GUTTER, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(shape)
                .background(palette.accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                LilyBloomIcons.Plus,
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.width(16.dp))
        Text(
            text = stringResource(R.string.new_playlist),
            style = MaterialTheme.typography.titleMedium,
            color = palette.onBackground,
            modifier = Modifier.weight(1f),
        )
    }
}

/** [items] as rows of [columns] cards, each row one item of the page's list. */
private fun <T> LazyListScope.gridRows(
    items: List<T>,
    columns: Int,
    key: (T) -> Any,
    card: @Composable (T) -> Unit,
) {
    val rows = items.chunked(columns.coerceAtLeast(1))
    items(rows.size, key = { "grid-$it-${key(rows[it].first())}" }) { row ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = PAGE_GUTTER)
                .padding(bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(LIBRARY_GRID_SPACING),
        ) {
            rows[row].forEach { entry -> Box(Modifier.weight(1f)) { card(entry) } }
            repeat(columns - rows[row].size) { Spacer(Modifier.weight(1f)) }
        }
    }
}
