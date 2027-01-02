package com.lilybloom.music

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.rounded.History
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lilybloom.music.data.LocalMediaRepository
import com.lilybloom.music.playback.PlayerState
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import com.lilybloom.music.data.model.durationMillis
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.navigation.AppRoute
import com.lilybloom.music.ui.lyricvideo.prefetchLyricVideo
import com.lilybloom.music.ui.screens.SPOTIFY_BROWSE_ID
import com.lilybloom.music.ui.screens.localizedDisplayName
import com.lilybloom.music.ui.screens.HISTORY_BROWSE_ID
import com.lilybloom.music.ui.screens.LYRIC_VIDEO_BROWSE_ID
import com.lilybloom.music.ui.screens.POSTER_BROWSE_ID
import com.lilybloom.music.ui.screens.SONG_GUESS_BROWSE_ID
import com.lilybloom.music.playback.AudioCache
import com.lilybloom.music.download.DownloadStore
import com.lilybloom.music.download.MediaTagger
import com.lilybloom.music.download.DownloadTarget
import com.lilybloom.music.download.Downloads
import androidx.media3.session.MediaController
import com.lilybloom.music.ui.MainViewModel
import com.lilybloom.music.ui.navigation.AppNavigator
import com.lilybloom.music.ui.SearchSource
import com.lilybloom.music.data.sources.SourceRegistry
import com.lilybloom.music.ui.player.QueueBulkAction
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch

/** Downloading and the actions that hang off it: the two permission launchers. */
internal data class DownloadActions(
    val onSearchSourceChange: (SearchSource) -> Unit,
    val openLyricVideoStudio: (Song, Long, Long) -> Unit,
    val onLibraryItemClick: (ShelfItem) -> Unit,
    val startDownload: (List<Song>, DownloadTarget?) -> Unit,
    val downloadFromCache: (List<Song>) -> Unit,
    val removeFromCache: (List<Song>) -> Unit,
    val downloadSong: (Song) -> Unit,
    val performQueueBulkAction: suspend (List<Song>, QueueBulkAction) -> Boolean,
)

@Composable
internal fun rememberDownloadActions(
    viewModel: MainViewModel,
    navigator: AppNavigator,
    player: PlayerState,
    controller: MediaController?,
    scope: CoroutineScope,
    showQueueNotice: (String) -> Unit,
    onAddonLeftOut: (Pair<String, SourceRegistry.DownloadExclusion>) -> Unit,
    queuePlaylistSongs: () -> List<Song>?,
    onQueuePlaylistSongsChange: (List<Song>?) -> Unit,
    queuePlaylistCompletion: () -> CompletableDeferred<Boolean>?,
    onQueuePlaylistCompletionChange: (CompletableDeferred<Boolean>?) -> Unit,
): DownloadActions {
    val context = LocalContext.current
    var downloadPending by remember { mutableStateOf<List<Song>>(emptyList()) }
    /** What the pending batch was asked for as, held alongside it for the same reason. */
    var downloadPendingFrom by remember { mutableStateOf<DownloadTarget?>(null) }
    val notifyPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }
    val storagePermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val songs = downloadPending
        val from = downloadPendingFrom
        downloadPending = emptyList()
        downloadPendingFrom = null
        when {
            songs.isEmpty() -> Unit
            granted -> {
                songs.forEach { Downloads.enqueue(context, it, from?.title) }
                if (from != null) Downloads.markRequested(from.id, songs.map { it.videoId })
            }
            else -> Toast
                .makeText(context, context.getString(R.string.storage_required_save), Toast.LENGTH_SHORT)
                .show()
        }
    }
    val mediaPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            viewModel.reloadLocalDetail("local:all")
            viewModel.reloadLocalDetail("local:downloads")
            viewModel.loadLibrarySongs()
        } else {
            Toast.makeText(context, context.getString(R.string.storage_required_read), Toast.LENGTH_SHORT).show()
        }
    }
    val mediaPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    val onSearchSourceChange: (SearchSource) -> Unit = { source ->
        if (source == SearchSource.LIBRARY && !LocalMediaRepository.hasStoragePermission(context)) {
            mediaPermissionLauncher.launch(mediaPermission)
        }
        viewModel.setSearchSource(source)
    }
    val openLyricVideoStudio: (Song, Long, Long) -> Unit = { song, durationMs, positionMs ->
        prefetchLyricVideo(context, listOf(song))
        navigator.push(AppRoute.LyricVideo(song, durationMs, positionMs))
    }
    val onLibraryItemClick: (ShelfItem) -> Unit = { item ->
        item.browseId?.let { id ->
            if (id == SPOTIFY_BROWSE_ID) {
                navigator.push(AppRoute.Spotify)
                return@let
            }
            if (id == POSTER_BROWSE_ID) {
                navigator.push(AppRoute.Poster(player.song))
                viewModel.loadHistory()
                return@let
            }
            if (id == LYRIC_VIDEO_BROWSE_ID) {
                val song = player.song
                if (song != null) {
                    openLyricVideoStudio(
                        song,
                        controller?.duration?.takeIf { it > 0L } ?: song.durationMillis(),
                        controller?.currentPosition?.coerceAtLeast(0L) ?: 0L,
                    )
                } else {
                    Toast.makeText(
                        context,
                        R.string.lyric_video_library_no_song,
                        Toast.LENGTH_SHORT,
                    ).show()
                }
                return@let
            }
            if (id == SONG_GUESS_BROWSE_ID) {
                navigator.push(AppRoute.SongGuess())
                viewModel.loadHistory()
                viewModel.loadPlaylists()
                return@let
            }
            if (id == HISTORY_BROWSE_ID) {
                navigator.push(AppRoute.History)
                viewModel.loadHistory()
                return@let
            }
            if ((id == "local:all" || id == "local:downloads") && !LocalMediaRepository.hasStoragePermission(context)) {
                mediaPermissionLauncher.launch(mediaPermission)
            }
            viewModel.openDetail(
                browseId = id,
                title = item.title,
                subtitle = item.subtitle,
                thumbnailUrl = item.thumbnailUrl,
            )
        }
    }
    val startDownload: (List<Song>, DownloadTarget?) -> Unit = { requested, from ->
        val saved = Downloads.saved.value
        val songs = requested
            .filter { it.videoId !in saved }
            .map { song ->
                val cover = from?.thumbnailUrl
                if (song.thumbnailUrl.isNullOrBlank() && !cover.isNullOrBlank()) {
                    song.copy(thumbnailUrl = cover)
                } else {
                    song
                }
            }
        val blocked = songs.isNotEmpty() && !AppSettings.downloadsAllowedNow &&
            songs.none { Downloads.servableFromCache(it.videoId) }
        if (songs.isNotEmpty() && !blocked) {
            val needsStorage = AppSettings.downloadLocation.value == com.lilybloom.music.data.settings.DownloadLocation.MUSIC && DownloadStore.needsLegacyPermission() &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE,
                ) != PackageManager.PERMISSION_GRANTED

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }

            if (needsStorage) {
                downloadPending = songs
                downloadPendingFrom = from
                storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            } else {
                songs.forEach { Downloads.enqueue(context, it, from?.title) }
                if (from != null) Downloads.markRequested(from.id, songs.map { it.videoId })
            }
            if (!songs.all { Downloads.servableFromCache(it.videoId) }) {
                SourceRegistry.addonsLeftOutOfDownloads()
                    .firstOrNull { (config, why) -> explainedDownloadExclusions.add("${config.id}:$why") }
                    ?.let { (config, why) -> onAddonLeftOut(config.localizedDisplayName(context) to why) }
            }
        }
        if (from != null && !blocked) {
            Downloads.rememberCollection(from, requested)
            if (!from.thumbnailUrl.isNullOrBlank()) {
                scope.launch(Dispatchers.IO) {
                    MediaTagger.cacheArtwork(context.applicationContext, from.thumbnailUrl)
                        ?.let { Downloads.rememberCollectionArtwork(from.id, it) }
                }
            }
        }
        when {
            blocked -> Toast.makeText(
                context,
                context.getString(R.string.wifi_only_download_refusal),
                Toast.LENGTH_LONG,
            ).show()
            requested.size > 1 -> {
                val message = if (songs.isEmpty()) {
                    context.getString(R.string.already_downloaded)
                } else {
                    context.resources.getQuantityString(
                        R.plurals.downloading_song_count,
                        songs.size,
                        songs.size,
                    )
                }
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            }
        }
    }
    val downloadFromCache: (List<Song>) -> Unit = { songs ->
        val cleaned = songs.map { it.copy(downloadFormat = null, localDateAddedSeconds = null) }
        Downloads.preferCachedCopy(cleaned.map { it.videoId })
        startDownload(cleaned, null)
    }
    val removedFromCacheMessage = stringResource(R.string.removed_from_cache)
    val removeFromCache: (List<Song>) -> Unit = { songs ->
        scope.launch {
            val removed = songs.sumOf { AudioCache.remove(it.videoId) }
            if (removed > 0) showQueueNotice(removedFromCacheMessage)
        }
    }
    /** One track on its own, which is never a release. */
    val downloadSong: (Song) -> Unit = { song ->
        val withDuration = if (song.durationMillis() <= 0L &&
            player.song?.videoId == song.videoId && player.durationMs > 0L
        ) {
            song.copy(durationText = formatDurationText(player.durationMs))
        } else {
            song
        }
        startDownload(listOf(withDuration), null)
    }

    val performQueueBulkAction: suspend (List<Song>, QueueBulkAction) -> Boolean = { songs, action ->
        try {
            when (action) {
                QueueBulkAction.PLAYLIST -> if (queuePlaylistSongs() != null) false else {
                    val completion = CompletableDeferred<Boolean>()
                    onQueuePlaylistCompletionChange(completion)
                    onQueuePlaylistSongsChange(songs)
                    try {
                        completion.await()
                    } finally {
                        if (queuePlaylistCompletion() === completion) {
                            onQueuePlaylistCompletionChange(null)
                            onQueuePlaylistSongsChange(null)
                        }
                    }
                }
                QueueBulkAction.DOWNLOAD -> {
                    val requested = songs.filter { it.localUri == null }.distinctBy { it.videoId }
                    if (requested.isEmpty()) {
                        Toast.makeText(context, R.string.already_downloaded, Toast.LENGTH_SHORT).show()
                    } else startDownload(requested, null)
                    true
                }
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            Toast.makeText(context, R.string.failed, Toast.LENGTH_SHORT).show()
            false
        }
    }

    return DownloadActions(
        onSearchSourceChange = onSearchSourceChange,
        openLyricVideoStudio = openLyricVideoStudio,
        onLibraryItemClick = onLibraryItemClick,
        startDownload = startDownload,
        downloadFromCache = downloadFromCache,
        removeFromCache = removeFromCache,
        downloadSong = downloadSong,
        performQueueBulkAction = performQueueBulkAction,
    )
}
