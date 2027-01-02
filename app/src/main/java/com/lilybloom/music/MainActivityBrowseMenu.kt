package com.lilybloom.music

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.model.UiState
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.download.Downloads
import com.lilybloom.music.data.LocalGroups
import com.lilybloom.music.data.OfflinePlaylists
import kotlinx.coroutines.launch
import android.widget.Toast
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lilybloom.music.data.model.BrowseType
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.UserPlaylist
import com.lilybloom.music.playback.QueueShuffle
import com.lilybloom.music.download.DownloadTarget
import com.lilybloom.music.ui.components.BrowseActionsMenu
import com.lilybloom.music.ui.components.BrowseTarget
import com.lilybloom.music.data.PlaylistCoverStore
import com.lilybloom.music.ui.components.PlaylistCoverTarget

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LilyBloomAppState.BrowseMenuBody(target: BrowseTarget) {
    val act: ((List<Song>) -> Unit) -> () -> Unit = { action ->
        {
            browseActions = null
            withBrowseSongs(target, action)
        }
    }
    LaunchedEffect(target.browseId) {
        viewModel.resolvePlaylistOwnership(target.browseId)
    }
    val ownedPlaylists by viewModel.playlistOwned.collectAsStateWithLifecycle()
    val playlist = target.browseId
        ?.takeIf { signedIn && ownedPlaylists[it] == true }
        ?.let { id -> playlists.firstOrNull { it.browseId == id } }
    val remote = target.browseId?.startsWith("local:") == false
    val downloadable = remote ||
        target.browseId?.startsWith("local:playlist:sp_local_") == true
    val pinnedPlaylists by AppSettings.pinnedPlaylists.collectAsStateWithLifecycle()
    val pinnableId = target.browseId?.takeIf {
        target.type == BrowseType.PLAYLIST &&
            !it.startsWith(OfflinePlaylists.PREFIX) && !it.startsWith(LocalGroups.PREFIX)
    }
    val offlineEditable = OfflinePlaylists.get(target.browseId)?.takeUnless { it.isLiked }
    val importEditable = localPlaylists.firstOrNull { it.browseId == target.browseId }
    BrowseActionsMenu(
        target = target.copy(
            playlist = playlist ?: offlineEditable?.let {
                UserPlaylist(playlistId = it.id, title = it.title, subtitle = "", thumbnailUrl = null)
            } ?: importEditable?.let {
                UserPlaylist(playlistId = it.id, title = it.title, subtitle = "", thumbnailUrl = null)
            },
        ),
        onRenameInSheet = {
            browseRenameInSheet = true
            browseMenuOrigin = null
        },
        startRenaming = browseRenameInSheet,
        onPlayNext = act(playSongsNext),
        onAddToQueue = act(addSongsToQueue),
        onPlay = act { songs ->
            QueueShuffle.disableForNextQueue()
            play(songs, 0)
        }.takeIf { target.fromCard },
        onShuffle = act { songs ->
            QueueShuffle.enableForNextQueue()
            play(songs, songs.indices.random())
        }.takeIf { target.fromCard },
        onAddToPlaylists = if (target.type == BrowseType.ALBUM && target.browseId != null && signedIn) {
            {
                browseActions = null
                viewModel.loadPlaylists()
                withBrowseSongs(target) { songs ->
                    if (songs.isNotEmpty()) albumPlaylistTarget = target.copy(songs = songs)
                }
            }
        } else {
            null
        },
        onOpen = target.browseId
            ?.takeIf { target.fromCard }
            ?.let { id ->
                {
                    browseActions = null
                    viewModel.openDetail(
                        browseId = id,
                        title = target.title,
                        subtitle = target.subtitle,
                        thumbnailUrl = target.thumbnailUrl,
                        type = target.type,
                    )
                }
            },
        onDownloadAll = act { songs ->
            startDownload(
                songs,
                target.browseId
                    ?.takeIf { target.type != BrowseType.ARTIST }
                    ?.let { id ->
                        DownloadTarget(
                            id = id,
                            title = target.title,
                            subtitle = target.subtitle,
                            thumbnailUrl = target.thumbnailUrl,
                            playlist = target.type == BrowseType.PLAYLIST,
                        )
                    },
            )
        }.takeIf { downloadable },
        onShare = target.browseId
            ?.takeIf { remote && (target.type == BrowseType.ALBUM || target.type == BrowseType.PLAYLIST) }
            ?.let { id ->
                {
                    val url = if (target.type == BrowseType.PLAYLIST) {
                        "https://music.youtube.com/playlist?list=${id.removePrefix("VL")}"
                    } else {
                        "https://music.youtube.com/browse/$id"
                    }
                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, url)
                    }
                    context.startActivity(Intent.createChooser(sendIntent, target.title))
                    browseActions = null
                }
            },
        isPinned = pinnableId != null && pinnableId in pinnedPlaylists,
        onTogglePin = pinnableId?.let { id ->
            {
                val nowPinned = AppSettings.togglePinnedPlaylist(id)
                if (!nowPinned && id !in pinnedPlaylists) {
                    Toast.makeText(
                        context,
                        context.getString(
                            R.string.pinned_playlist_limit,
                            AppSettings.MAX_PINNED_PLAYLISTS,
                        ),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
                browseActions = null
            }
        },
        onRename = playlist?.let { p ->
            { name: String ->
                browseActions = null
                viewModel.renamePlaylist(p, name)
            }
        } ?: offlineEditable?.let { p ->
            { name: String ->
                browseActions = null
                OfflinePlaylists.rename(p.browseId, name)
                viewModel.retitleDetail(p.browseId, name.trim())
            }
        } ?: importEditable?.let { p ->
            { name: String ->
                browseActions = null
                com.lilybloom.music.data.spotify.LocalPlaylistStore.renamePlaylist(p.browseId, name.trim())
                viewModel.retitleDetail(p.browseId, name.trim())
            }
        },
        onReorder = playlist?.let { p ->
            {
                browseActions = null
                if (detail?.browseId != p.browseId) {
                    viewModel.openDetail(
                        browseId = p.browseId,
                        title = p.title,
                        subtitle = p.subtitle,
                        thumbnailUrl = p.thumbnailUrl,
                        type = BrowseType.PLAYLIST,
                    )
                }
                detailSearching = false
                reorderTarget = p
                reorderEntries = UiState.Loading
                reorderSaving = false
                viewModel.loadPlaylistEntries(p) { result ->
                    if (reorderTarget != p) return@loadPlaylistEntries
                    reorderEntries = result.fold(
                        onSuccess = { UiState.Success(it) },
                        onFailure = { UiState.Error(context.getString(R.string.failed)) },
                    )
                }
            }
        },
        onChangeCover = target.browseId
            ?.takeIf { playlist != null || offlineEditable != null || importEditable != null }
            ?.let { browseId ->
                {
                    browseActions = null
                    coverTarget = PlaylistCoverTarget(
                        rawId = browseId,
                        title = target.title,
                        fallbackThumbnailUrl = target.thumbnailUrl,
                    )
                }
            },
        onDelete = playlist?.let { p ->
            {
                browseActions = null
                viewModel.deletePlaylist(p)
                scope.launch { PlaylistCoverStore.reset(context, p.browseId) }
            }
        } ?: offlineEditable?.let { p ->
            {
                browseActions = null
                if (detail?.browseId == p.browseId) viewModel.closeDetail()
                OfflinePlaylists.delete(p.browseId)
                scope.launch { PlaylistCoverStore.reset(context, p.browseId) }
            }
        } ?: importEditable?.let { p ->
            {
                browseActions = null
                if (detail?.browseId == p.browseId) viewModel.closeDetail()
                com.lilybloom.music.data.spotify.LocalPlaylistStore.deletePlaylist(p.browseId)
                scope.launch { PlaylistCoverStore.reset(context, p.browseId) }
            }
        },
        onDeleteDownload = target.downloadId?.let { id ->
            {
                browseActions = null
                scope.launch { Downloads.deleteCollection(context, id) }
            }
        },
    )
}
