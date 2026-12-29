package com.lilybloom.music.ui.screens

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.R
import com.lilybloom.music.sharedui.resources.Res
import com.lilybloom.music.sharedui.resources.spotify_logo
import com.lilybloom.music.data.LocalMediaRepository
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.playback.AudioCache
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.download.Downloads
import com.lilybloom.music.download.SavedCollection
import com.lilybloom.music.ui.components.PAGE_GUTTER
import com.lilybloom.music.ui.components.ReplayCardRowSkeleton
import com.lilybloom.music.ui.replay.ReplayCardRow
import com.lilybloom.music.ui.replay.ReplayHeroCard
import com.lilybloom.music.ui.replay.ReplayStoryPage
import com.lilybloom.music.ui.components.rememberPlaylistCoverModel

/** The phone's folders, drawn as tiles under the stats: Downloads, Local Music. */
@Composable
fun libraryLinks(historyCount: Int? = null): List<LibraryLink> {
    val webdavConfigured by AppSettings.webdavUrl.collectAsStateWithLifecycle()
    val smbHost by AppSettings.smbHost.collectAsStateWithLifecycle()
    val smbShare by AppSettings.smbShare.collectAsStateWithLifecycle()
    val spotifyConnected by AppSettings.spotifySpdcToken.collectAsStateWithLifecycle()
    val downloads by Downloads.saved.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val localCount by produceState<Int?>(initialValue = null) {
        value = if (LocalMediaRepository.hasStoragePermission(context)) {
            runCatching { LocalMediaRepository.getLocalMusic(context).size }.getOrNull()
        } else {
            null
        }
    }
    val cachedCount by produceState<Int?>(initialValue = null) {
        value = runCatching { AudioCache.cachedSongs().size + AudioCache.cachedVideos().size }.getOrNull()
    }
    val downloadsImage = rememberPlaylistCoverModel("local:downloads", null)
    val localImage = rememberPlaylistCoverModel("local:all", null)
    val cacheImage = rememberPlaylistCoverModel(CACHE_FOLDER_BROWSE_ID, null)
    val historyImage = rememberPlaylistCoverModel(HISTORY_BROWSE_ID, null)
    fun link(
        title: String,
        subtitle: String,
        browseId: String,
        icon: ImageVector = deviceFolderIcon(browseId) ?: Icons.Rounded.Cloud,
        count: Int? = null,
        image: String? = null,
    ) = LibraryLink(
        item = ShelfItem(
            title = title,
            subtitle = subtitle,
            thumbnailUrl = image,
            videoId = null,
            browseId = browseId,
        ),
        icon = icon,
        count = count,
    )
    return listOfNotNull(
        link(
            stringResource(R.string.downloads),
            stringResource(R.string.downloaded_songs),
            "local:downloads",
            count = downloads.size,
            image = downloadsImage,
        ),
        link(
            stringResource(R.string.local_music),
            stringResource(R.string.audio_files_on_device),
            "local:all",
            count = localCount,
            image = localImage,
        ),
        link(
            stringResource(R.string.cached_songs),
            stringResource(R.string.cached_songs_subtitle),
            CACHE_FOLDER_BROWSE_ID,
            count = cachedCount,
            image = cacheImage,
        ),
        link(
            stringResource(R.string.poster_title),
            stringResource(R.string.poster_library_subtitle),
            POSTER_BROWSE_ID,
            icon = Icons.Rounded.PhotoLibrary,
        ),
        link(
            stringResource(R.string.lyric_video_title),
            stringResource(R.string.lyric_video_library_subtitle),
            LYRIC_VIDEO_BROWSE_ID,
            icon = Icons.Rounded.Movie,
        ),
        link(
            stringResource(R.string.song_guess_title),
            stringResource(R.string.song_guess_library_subtitle),
            SONG_GUESS_BROWSE_ID,
            icon = Icons.Rounded.SportsEsports,
        ),
        link(
            stringResource(R.string.history),
            stringResource(R.string.listening_history),
            HISTORY_BROWSE_ID,
            icon = Icons.Rounded.History,
            count = historyCount,
            image = historyImage,
        ),
        link(
            stringResource(R.string.webdav),
            stringResource(R.string.webdav_subtitle),
            com.lilybloom.music.data.webdav.WebDavConfig.BROWSE_ID,
        ).takeIf { webdavConfigured.isNotBlank() },
        link(
            stringResource(R.string.smb),
            stringResource(R.string.smb_subtitle),
            com.lilybloom.music.data.smb.SmbConfig.BROWSE_ID,
        ).takeIf { smbHost.isNotBlank() && smbShare.isNotBlank() },
        link(
            stringResource(R.string.spotify),
            stringResource(R.string.spotify_library_subtitle),
            SPOTIFY_BROWSE_ID,
        ).takeIf { spotifyConnected.isNotBlank() }?.copy(logo = Res.drawable.spotify_logo),
    )
}

/** The phone's "On device" shelf: the playlists and albums downloaded whole. */
@Composable
fun libraryDeviceItems(downloadedReleases: List<SavedCollection>): List<ShelfItem> {
    val downloadedPlaylist = stringResource(R.string.downloaded_playlist)
    return downloadedReleases.map { release ->
        ShelfItem(
            title = release.title,
            subtitle = release.subtitle.ifBlank { if (release.playlist) downloadedPlaylist else "" },
            thumbnailUrl = release.thumbnailUrl,
            videoId = null,
            browseId = Downloads.pageIdFor(release.id),
        )
    }
}

/** The glyph a device folder is drawn with — its row on the Library page. */
fun deviceFolderIcon(browseId: String): ImageVector? = when (browseId) {
    "local:downloads" -> Icons.Rounded.Download
    "local:all" -> Icons.Rounded.Folder
    CACHE_FOLDER_BROWSE_ID -> Icons.Rounded.Storage
    HISTORY_BROWSE_ID -> Icons.Rounded.History
    com.lilybloom.music.data.webdav.WebDavConfig.BROWSE_ID -> Icons.Rounded.Cloud
    com.lilybloom.music.data.smb.SmbConfig.BROWSE_ID -> Icons.Rounded.Lan
    else -> null
}

/** The Library row that opens the connected Spotify account. */
const val SPOTIFY_BROWSE_ID = "app:spotify"

/** The Library tile that opens listening history; handled by the app, not a browse page. */
const val HISTORY_BROWSE_ID = "app:history"

/** The Library tile that opens the song poster editor. */
const val POSTER_BROWSE_ID = "app:poster"

/** The Library tile that opens the lyric video studio. */
const val LYRIC_VIDEO_BROWSE_ID = "app:lyric-video"

/** The Library row that opens Guess the Song. */
const val SONG_GUESS_BROWSE_ID = "app:song-guess"

/** The Cached songs folder's page id — one of the `local:` device folders. */
const val CACHE_FOLDER_BROWSE_ID = "local:cache"

/** The phone's way in to Replay: its row of headline cards. */
@Composable
fun LibraryReplayEntry(
    cards: List<ReplayHeroCard>,
    loading: Boolean,
    holder: String,
    memberSince: String?,
    onOpenReplay: (ReplayStoryPage) -> Unit,
) {
    if (loading) {
        ReplayCardRowSkeleton()
    } else if (cards.isNotEmpty()) {
        ReplayCardRow(
            cards = cards,
            holder = holder,
            memberSince = memberSince,
            onCardClick = onOpenReplay,
            modifier = Modifier.padding(vertical = 6.dp),
            carousel = true,
        )
    }
}
