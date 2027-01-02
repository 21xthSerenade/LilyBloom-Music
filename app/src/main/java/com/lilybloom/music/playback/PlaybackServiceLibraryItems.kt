package com.lilybloom.music.playback

import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.guava.future
import com.lilybloom.music.R
import com.lilybloom.music.data.LocalMediaRepository
import com.lilybloom.music.data.model.SearchResult
import com.lilybloom.music.download.Downloads
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal fun PlaybackService.libraryGetItem(
    session: MediaLibrarySession,
    browser: MediaSession.ControllerInfo,
    mediaId: String,
): ListenableFuture<LibraryResult<MediaItem>> = scope.future(Dispatchers.IO) {
    if (mediaId.startsWith(AUTO_SHUFFLE_PREFIX)) {
        return@future LibraryResult.ofItem(shuffleRow(mediaId), null)
    }
    if (mediaId.startsWith("auto-browse:")) {
        val selection = runCatching { autoBrowseSelection(mediaId) }.getOrNull()
        if (selection != null) {
            val (context, index) = selection
            return@future LibraryResult.ofItem(
                forCar(context.page.songs[index].toMediaItem().buildUpon().setMediaId(mediaId).build()), null,
            )
        }
    }
    val item = when (mediaId) {
        MEDIA_ROOT_ID -> MediaItem.Builder()
            .setMediaId(MEDIA_ROOT_ID)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(getString(R.string.app_name))
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                    .build(),
            ).build()
        MEDIA_RECENTS_ID -> createFolderItem(MEDIA_RECENTS_ID, getString(R.string.shelf_recents), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS)
        MEDIA_QUICK_PICKS_ID -> createFolderItem(MEDIA_QUICK_PICKS_ID, getString(R.string.shelf_quick_picks), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS)
        MEDIA_PLAYLISTS_ID -> createFolderItem(MEDIA_PLAYLISTS_ID, getString(R.string.playlists), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS, isGrid = true)
        MEDIA_EXPLORE_ID -> createFolderItem(MEDIA_EXPLORE_ID, getString(R.string.explore), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
        MEDIA_MORE_ID -> createFolderItem(MEDIA_MORE_ID, getString(R.string.library), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
        MEDIA_LIKED_ID -> createFolderItem(MEDIA_LIKED_ID, getString(R.string.auto_liked), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS)
        MEDIA_DOWNLOADS_ID -> createFolderItem(MEDIA_DOWNLOADS_ID, getString(R.string.downloads))
        MEDIA_LOCAL_MUSIC_ID -> createFolderItem(MEDIA_LOCAL_MUSIC_ID, getString(R.string.local_music))
        "msg:login_required" -> createLoginPromptItem()
        MEDIA_RESUME_ID -> resumeItem() ?: unavailableItem(mediaId)
        MEDIA_PARTY_ID -> partyFolderItem() ?: unavailableItem(mediaId)
        MEDIA_PARTY_LISTENERS_ID -> partyInviteTile() ?: unavailableItem(mediaId)
        else -> {
            if (mediaId.startsWith("msg:")) {
                createInfoItem(
                    mediaId,
                    getString(R.string.auto_unavailable_title),
                    getString(R.string.auto_unavailable_subtitle),
                )
            } else {
                val cached = songCache[mediaId]
                if (cached != null) {
                    cached.toMediaItem()
                } else if (mediaId.startsWith("playlist:") || mediaId.startsWith("browse:")) {
                    val browseId = mediaId.substringAfter(':')
                    searchRanked.values.asSequence().flatten().mapNotNull { (it as? SearchResult.Browse)?.item }.firstOrNull { it.browseId == browseId }
                        ?.let({ browseItemToGridItem(it) })
                        ?: snapshotPlaylistCards().map({ shelfToGridPlaylistItem(it) }).firstOrNull { it.mediaId == mediaId }
                        ?: createGridPlaylistItem(
                        mediaId = mediaId,
                        title = getString(if (mediaId.contains("MPREb_")) R.string.song_info_album else R.string.playlists),
                        mediaType = if (mediaId.contains("MPREb_")) MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS else MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS,
                    )
                } else if (parseMoodMediaId(mediaId) != null) {
                    val title = cachedExplore?.second?.flatMap { it.items }
                        ?.firstOrNull { moodMediaId(it.browseId, it.params) == mediaId }?.title
                    createFolderItem(mediaId, title ?: getString(R.string.explore), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS, isGrid = true)
                } else {
                    unavailableItem(mediaId)
                }
            }
        }
    }
    LibraryResult.ofItem(forCar(item), null)
}

internal fun PlaybackService.libraryPlaybackResumption(
    mediaSession: MediaSession,
    controller: MediaSession.ControllerInfo,
    isForPlayback: Boolean,
): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = scope.future(Dispatchers.IO) {
    val fromQueue = withContext(Dispatchers.Main) {
        val activePlayer = player
        if (activePlayer == null || activePlayer.mediaItemCount == 0) return@withContext null
        val count = activePlayer.mediaItemCount
        val currentIndex = activePlayer.currentMediaItemIndex.coerceIn(0, count - 1)
        val window = LastPlayed.window(count, currentIndex)
        MediaSession.MediaItemsWithStartPosition(
            ImmutableList.copyOf(window.map { activePlayer.getMediaItemAt(it) }),
            currentIndex - window.first,
            activePlayer.currentPosition.coerceAtLeast(0L),
        )
    }
    if (fromQueue != null) return@future fromQueue

    val downloaded = Downloads.getDownloadedSongs(this@libraryPlaybackResumption)
    if (downloaded.isNotEmpty()) {
        val items = downloaded.take(BoundedQueuePlanner.MAX_PHYSICAL_CONTEXT).map { it.toMediaItem() }
        return@future MediaSession.MediaItemsWithStartPosition(
            ImmutableList.copyOf(items),
            0,
            0L,
        )
    }

    // 3. Fallback to device local music
    val localSongs = LocalMediaRepository.getLocalMusic(this@libraryPlaybackResumption)
    if (localSongs.isNotEmpty()) {
        val items = localSongs.take(BoundedQueuePlanner.MAX_PHYSICAL_CONTEXT).map { it.toMediaItem() }
        return@future MediaSession.MediaItemsWithStartPosition(
            ImmutableList.copyOf(items),
            0,
            0L,
        )
    }

    val fallbackSongs = if (!isForPlayback) emptyList() else try {
        withTimeoutOrNull(2500L) {
            cachedHomeFeed()?.shelves?.flatMap { shelf ->
                shelf.items.mapNotNull { it.toSongOrNull()?.toMediaItem() }
            }?.distinctBy { it.mediaId }
        } ?: emptyList()
    } catch (_: Exception) {
        emptyList()
    }

    if (fallbackSongs.isNotEmpty()) {
        return@future MediaSession.MediaItemsWithStartPosition(
            ImmutableList.copyOf(fallbackSongs),
            0,
            0L,
        )
    }

    MediaSession.MediaItemsWithStartPosition(
        ImmutableList.of(),
        0,
        0L,
    )
}

internal fun PlaybackService.librarySearch(
    session: MediaLibrarySession,
    browser: MediaSession.ControllerInfo,
    query: String,
    params: LibraryParams?,
): ListenableFuture<LibraryResult<Void>> = scope.future(Dispatchers.IO) {
    val ranked = searchAll(query)
    storeSearchResults(query, ranked)
    val count = ranked.size.coerceAtLeast(1)
    withContext(Dispatchers.Main) { session.notifySearchResultChanged(browser, query, count, params) }
    LibraryResult.ofVoid(params)
}

internal fun PlaybackService.libraryGetSearchResult(
    session: MediaLibrarySession,
    browser: MediaSession.ControllerInfo,
    query: String,
    page: Int,
    pageSize: Int,
    params: LibraryParams?,
): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future(Dispatchers.IO) {
    val justEmpty = SystemClock.elapsedRealtime() - (searchEmptyAt[query] ?: Long.MIN_VALUE / 2) < FAILURE_MEMO_MS
    val ranked = searchRanked[query]
        ?: if (justEmpty) emptyList() else searchAll(query).also { storeSearchResults(query, it) }
    val items = searchItems(query, ranked)
    LibraryResult.ofItemList(ImmutableList.copyOf(withInlineCovers(paginate(items, page, pageSize)).map { forCar(it) }), params)
}
