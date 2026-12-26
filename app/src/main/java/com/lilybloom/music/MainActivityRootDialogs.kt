package com.lilybloom.music

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lilybloom.music.data.model.BrowseType
import com.lilybloom.music.data.model.openableArtists
import com.lilybloom.music.data.model.UserPlaylist
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.components.DacVolumeKeys
import com.lilybloom.music.ui.components.SpotifyImportAlert
import com.lilybloom.music.ui.components.ArtistPickerDialog
import com.lilybloom.music.data.PlaylistCoverStore
import com.lilybloom.music.ui.components.PlaylistCoverFlow
import com.lilybloom.music.ui.components.PlaylistCoverTarget
import com.lilybloom.music.ui.components.PlaylistPickerSheet
import com.lilybloom.music.ui.components.QueuePlaylistPicker
import com.lilybloom.music.ui.components.IosMenuPopover
import com.lilybloom.music.ui.components.HeldContextMenu
import com.lilybloom.music.ui.components.LocalLiquidGlassEnabled
import com.lilybloom.music.ui.components.liquidGlass
import com.lilybloom.music.ui.components.backdrop.backdrops.layerBackdrop
import com.lilybloom.music.ui.components.backdrop.backdrops.snapshotBackdropSource
import com.lilybloom.music.ui.components.isGlassSupported
import com.lilybloom.music.ui.components.RemoteBannerHost
import com.lilybloom.music.ui.components.IdentifySongHost
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.layout.onSizeChanged
import com.lilybloom.music.ui.player.LocalPlayerDock
import com.lilybloom.music.data.OfflinePlaylists
import com.lilybloom.music.ui.replay.ReplayShareSheet
import com.lilybloom.music.ui.replay.ReplayStories
import com.lilybloom.music.ui.utils.guardSheetFromContentTouches
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

/**
 * Replay, menus and picker dialogs over the root window. Split out of
 * [RootBox] verbatim; [playerRaised] is the only local it read.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LilyBloomAppState.RootDialogs(playerRaised: Boolean) {
replayStory?.let { start ->
    replay.summary?.takeUnless { it.isEmpty }?.let { summary ->
        ReplayStories(
            summary = summary,
            start = start,
            onClose = { replayStory = null },
            onShare = { card ->
                replaySharePage = card
                showReplayShare = true
            },
            paused = showReplayShare,
        )
    }
}

// ---- Share the Replay ----
if (showReplayShare) {
    replay.summary?.takeUnless { it.isEmpty }?.let { summary ->
        ModalBottomSheet(
            onDismissRequest = { showReplayShare = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.background,
        ) {
            ReplayShareSheet(
                summary = summary,
                holder = account?.name.orEmpty(),
                memberSince = replay.memberSince,
                page = replaySharePage,
                onDismiss = { showReplayShare = false },
            )
        }
    }
}

com.lilybloom.music.ui.replay.year.ReplayYearHost(
    year = replayYear,
    open = yearStoryOpen,
    onClose = { yearStoryOpen = false },
)

Isolated {
    HeldContextMenu(
        item = songActions?.takeUnless { menuFromPlayer && playerRaised },
        held = songMenuOrigin,
        hazeState = hazeState,
        onDismiss = { songActions = null },
        preview = if (menuFromQueue) {
            { song -> com.lilybloom.music.ui.player.QueueSongPreview(song) }
        } else null,
        onPreviewClick = { song ->
            song.albumId?.let { id ->
                songActions = null
                dismissPlayer()
                viewModel.openDetail(id, song.albumName ?: song.title, song.artist, song.thumbnailUrl, BrowseType.ALBUM)
            }
        },
    ) { song ->
        SongMenuBody(song)
    }
    LaunchedEffect(playerRaised) {
        if (!playerRaised && menuFromPlayer) songActions = null
    }
    IosMenuPopover(
        item = songActions?.takeIf { songMenuOrigin == null && !(menuFromPlayer && playerRaised) },
        anchor = songMenuAnchor,
        onDismiss = { songActions = null },
        backdrop = pageBackdrop,
        hazeState = hazeState,
    ) { song ->
        SongMenuBody(song)
    }
    LaunchedEffect(songActions == null) {
        if (songActions == null) {
            songMenuOrigin = null
            songMenuAnchor = null
            menuFromQueue = false
            menuFromHistory = false
        }
    }
}

queuePlaylistSongs?.let { targets ->
    val completion = queuePlaylistCompletion
    val finish: (Boolean) -> Unit = { completed ->
        completion?.complete(completed)
        if (queuePlaylistCompletion === completion) queuePlaylistSongs = null
    }
    key(completion) {
        QueuePlaylistPicker(
            songs = targets,
            viewModel = viewModel,
            onNotice = { message -> Toast.makeText(context, message, Toast.LENGTH_LONG).show() },
            onComplete = { finish(true) },
            onDismiss = { finish(false) },
        )
    }
}

artistPickerTarget?.let { target ->
    ArtistPickerDialog(
        song = target,
        artists = target.openableArtists(),
        onDismiss = { artistPickerTarget = null },
        onPick = { artist ->
            artistPickerTarget = null
            artist.browseId?.let { id ->
                dismissPlayer()
                viewModel.openDetail(
                    browseId = id,
                    title = artist.name,
                    subtitle = context.getString(R.string.artist),
                    thumbnailUrl = null,
                    type = BrowseType.ARTIST,
                )
            }
        },
    )
}

if (playlistTarget != null || creatingPlaylist) {
    val target = playlistTarget
    val dismiss = {
        playlistTarget = null
        creatingPlaylist = false
    }
    PlaylistPickerSheet(
        playlists = playlists,
        loading = playlistsLoading,
        song = target,
        startCreating = target == null,
        onDismiss = dismiss,
        onAdd = { picked ->
            target?.let { song ->
                viewModel.addToPlaylists(picked, song) { added, alreadyThere, failed ->
                    showQueueNotice(
                        when {
                            added > 1 -> context.resources.getQuantityString(
                                R.plurals.added_to_playlists_notice, added, added,
                            )
                            added == 1 -> context.getString(R.string.song_added_to_playlist)
                            alreadyThere > 0 && failed == 0 ->
                                context.getString(R.string.song_already_in_playlist)
                            else -> context.getString(R.string.failed)
                        },
                    )
                }
            }
        },
        onCreate = { title, privacy ->
            viewModel.createPlaylist(title, privacy, target)
        },
    )
}

albumPlaylistTarget?.let { target ->
    PlaylistPickerSheet(
        playlists = playlists,
        loading = playlistsLoading,
        song = target.songs.firstOrNull(),
        headerTitle = target.title,
        onDismiss = { albumPlaylistTarget = null },
        onAdd = { picked ->
            viewModel.addSongsToPlaylists(picked, target.songs) { added, alreadyThere, failed ->
                showQueueNotice(
                    when {
                        added > 0 -> context.getString(R.string.song_added_to_playlist)
                        alreadyThere > 0 && failed == 0 -> context.getString(R.string.song_already_in_playlist)
                        else -> context.getString(R.string.failed)
                    },
                )
            }
        },
        onCreate = { title, privacy ->
            viewModel.createPlaylistWithVideoIds(
                title = title,
                privacy = privacy,
                videoIds = target.songs.map { it.videoId },
                songs = target.songs,
            )
        },
    )
}

if (offlinePlaylistTarget != null || creatingOfflinePlaylist) {
    val target = offlinePlaylistTarget
    val dismiss = {
        offlinePlaylistTarget = null
        creatingOfflinePlaylist = false
    }
    val choices = remember(offlinePlaylists) {
        offlinePlaylists.map { playlist ->
            UserPlaylist(
                playlistId = playlist.id,
                title = playlist.title,
                subtitle = context.resources.getQuantityString(
                    R.plurals.song_count_plural,
                    playlist.songs.size,
                    playlist.songs.size,
                ),
                thumbnailUrl = playlist.songs.firstNotNullOfOrNull { it.thumbnailUrl }
                    .takeUnless { playlist.isLiked },
            )
        }
    }
    PlaylistPickerSheet(
        playlists = choices,
        loading = false,
        song = target,
        startCreating = target == null,
        offline = true,
        onDismiss = dismiss,
        onAdd = { picked ->
            target?.let { song ->
                val result = OfflinePlaylists.add(picked.mapTo(HashSet()) { it.playlistId }, listOf(song))
                showQueueNotice(
                    when {
                        result.added > 1 -> context.resources.getQuantityString(
                            R.plurals.added_to_playlists_notice, result.added, result.added,
                        )
                        result.added == 1 -> context.getString(R.string.song_added_to_playlist)
                        result.alreadyThere > 0 -> context.getString(R.string.song_already_in_playlist)
                        else -> context.getString(R.string.failed)
                    },
                )
            }
        },
        onCreate = { title, _ ->
            OfflinePlaylists.create(title, listOfNotNull(target))
            if (target != null) showQueueNotice(context.getString(R.string.song_added_to_playlist))
        },
    )
}

if (showSpotifyImportDialog) {
    BackHandler { showSpotifyImportDialog = false }
    SpotifyImportAlert(
        hazeState = hazeState,
        signedIn = signedIn,
        onImported = { title, privacy, songs ->
            viewModel.createPlaylistWithVideoIds(
                title,
                privacy,
                songs.map { it.videoId },
                songs,
            ) { browseId, pTitle, savedLocally ->
                showQueueNotice(
                    context.getString(
                        if (savedLocally && signedIn) R.string.spotify_import_local_fallback
                        else R.string.spotify_import_done,
                        pTitle,
                    ),
                )
                browseId?.let { id ->
                    viewModel.openDetail(id, pTitle, "${songs.size} songs", songs.firstOrNull()?.thumbnailUrl)
                }
            }
        },
        onDismiss = { showSpotifyImportDialog = false },
    )
}

Isolated {
    browseActions?.takeIf { browseRenameInSheet }?.let { target ->
        ModalBottomSheet(
            onDismissRequest = { browseActions = null },
            containerColor = MaterialTheme.colorScheme.background,
        ) {
            BrowseMenuBody(target)
        }
    }
    HeldContextMenu(
        item = browseActions,
        held = browseMenuOrigin,
        hazeState = hazeState,
        onDismiss = { browseActions = null },
        onPreviewClick = { target ->
            target.browseId?.let { id ->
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
    ) { target ->
        BrowseMenuBody(target)
    }
    IosMenuPopover(
        item = browseActions?.takeIf { browseMenuOrigin == null && !browseRenameInSheet },
        anchor = browseMenuAnchor,
        onDismiss = { browseActions = null },
        backdrop = pageBackdrop,
        hazeState = hazeState,
    ) { target ->
        BrowseMenuBody(target)
    }
    LaunchedEffect(browseActions == null) {
        if (browseActions == null) {
            browseMenuOrigin = null
            browseMenuAnchor = null
            browseRenameInSheet = false
        }
    }
}

libraryCardMenu?.let { item ->
    val shape = RoundedCornerShape(24.dp)
    Dialog(onDismissRequest = { libraryCardMenu = null }) {
        Column(
            Modifier
                .width(300.dp)
                .then(
                    if (LocalLiquidGlassEnabled.current) Modifier.liquidGlass(shape)
                    else Modifier.background(MaterialTheme.colorScheme.surface, shape),
                )
                .padding(10.dp),
        ) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            )
            Text(
                text = stringResource(R.string.change_image),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth().clickable {
                    libraryCardMenu = null
                    coverTarget = PlaylistCoverTarget(
                        rawId = item.browseId.orEmpty(),
                        title = item.title,
                        fallbackThumbnailUrl = null,
                        heading = context.getString(R.string.library_card_image),
                    )
                }.padding(horizontal = 14.dp, vertical = 13.dp),
            )
            if (PlaylistCoverStore.hasCover(item.browseId)) {
                Text(
                    text = stringResource(R.string.use_default_cover),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth().clickable {
                        libraryCardMenu = null
                        scope.launch {
                            PlaylistCoverStore.reset(context, item.browseId)
                            showQueueNotice(context.getString(R.string.playlist_cover_reset))
                        }
                    }.padding(horizontal = 14.dp, vertical = 13.dp),
                )
            }
        }
    }
}

coverTarget?.let { target ->
    PlaylistCoverFlow(
        target = target,
        onDismiss = { coverTarget = null },
        onNotice = showQueueNotice,
    )
}
}
