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

// The phone's halves of the shared Library page: its list of folders, what
// sits on its "On device" shelf, and the way in to Replay at its head.

/**
 * The phone's folders, drawn as tiles under the stats: Downloads, Local
 * Music, Cached Songs and History with their counts, then the remote
 * libraries it can reach as rows.
 */
@Composable
fun libraryLinks(historyCount: Int? = null): List<LibraryLink> {
    val webdavConfigured by AppSettings.webdavUrl.collectAsStateWithLifecycle()
    val smbHost by AppSettings.smbHost.collectAsStateWithLifecycle()
    val smbShare by AppSettings.smbShare.collectAsStateWithLifecycle()
    val spotifyConnected by AppSettings.spotifySpdcToken.collectAsStateWithLifecycle()
    // Tile counts. Downloads is a flow the app already keeps; local music and
    // the cache are counted once, off the main thread, when the page is first
    // composed — the same reads their own folders make, never per frame.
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
        value = runCatching { AudioCache.cachedSongs().size }.getOrNull()
    }
    fun link(
        title: String,
        subtitle: String,
        browseId: String,
        icon: ImageVector = deviceFolderIcon(browseId) ?: Icons.Rounded.Cloud,
        count: Int? = null,
    ) = LibraryLink(
        item = ShelfItem(
            title = title,
            subtitle = subtitle,
            thumbnailUrl = null,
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
        ),
        link(
            stringResource(R.string.local_music),
            stringResource(R.string.audio_files_on_device),
            "local:all",
            count = localCount,
        ),
        // Always on the page: what the song cache is holding from YouTube and
        // JioSaavn. See [com.lilybloom.music.playback.AudioCache.cachedSongs].
        link(
            stringResource(R.string.cached_songs),
            stringResource(R.string.cached_songs_subtitle),
            CACHE_FOLDER_BROWSE_ID,
            count = cachedCount,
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
            stringResource(R.string.history),
            stringResource(R.string.listening_history),
            HISTORY_BROWSE_ID,
            icon = Icons.Rounded.History,
            count = historyCount,
        ),
        // Only once set up in Sources; unconfigured, they'd just be dead ends.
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
        // Only while signed in to Spotify in Settings → Accounts; it opens that
        // account's playlists rather than a browse page.
        link(
            stringResource(R.string.spotify),
            stringResource(R.string.spotify_library_subtitle),
            SPOTIFY_BROWSE_ID,
        ).takeIf { spotifyConnected.isNotBlank() }?.copy(logo = Res.drawable.spotify_logo),
    )
}

/**
 * The phone's "On device" shelf: the playlists and albums downloaded whole —
 * the same promise the folders above it make, here, now, without a network.
 * Nothing is truncated: the shelf is a row that scrolls, so "all of them"
 * costs nothing.
 */
@Composable
fun libraryDeviceItems(downloadedReleases: List<SavedCollection>): List<ShelfItem> {
    val downloadedPlaylist = stringResource(R.string.downloaded_playlist)
    return downloadedReleases.map { release ->
        ShelfItem(
            title = release.title,
            // The credit the release was downloaded with, because this is also
            // what the page it opens bills itself by — see `headerLines`, which
            // reads the kind and the owner back out of it. Saying "Downloaded
            // playlist" here instead would make that header read "Downloaded
            // playlist" over "PLAYLIST • 12 SONGS", and the shelf this card is on
            // already says where it lives.
            subtitle = release.subtitle.ifBlank { if (release.playlist) downloadedPlaylist else "" },
            thumbnailUrl = release.thumbnailUrl,
            videoId = null,
            browseId = Downloads.pageIdFor(release.id),
        )
    }
}

/**
 * The glyph a device folder is drawn with — its row on the Library page, and
 * the placeholder cover its own page opens on. Null for anything that isn't
 * one of the folders.
 */
fun deviceFolderIcon(browseId: String): ImageVector? = when (browseId) {
    "local:downloads" -> Icons.Rounded.Download
    "local:all" -> Icons.Rounded.Folder
    CACHE_FOLDER_BROWSE_ID -> Icons.Rounded.Storage
    com.lilybloom.music.data.webdav.WebDavConfig.BROWSE_ID -> Icons.Rounded.Cloud
    com.lilybloom.music.data.smb.SmbConfig.BROWSE_ID -> Icons.Rounded.Lan
    else -> null
}

/** The Library row that opens the connected Spotify account; handled by the app, not a browse page. */
const val SPOTIFY_BROWSE_ID = "app:spotify"

/** The Library tile that opens listening history; handled by the app, not a browse page. */
const val HISTORY_BROWSE_ID = "app:history"

/** The Library tile that opens the song poster editor; handled by the app, not a browse page. */
const val POSTER_BROWSE_ID = "app:poster"

/** The Library tile that opens the lyric video studio; handled by the app, not a browse page. */
const val LYRIC_VIDEO_BROWSE_ID = "app:lyric-video"

/** The Cached songs folder's page id — one of the `local:` device folders. */
const val CACHE_FOLDER_BROWSE_ID = "local:cache"

/**
 * The phone's way in to Replay: its row of headline cards, placeholders for
 * them while the history is read, and nothing at all while there is not yet
 * enough listening to deal them — Settings still opens Replay either way.
 */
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
            contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
        )
    }
}
