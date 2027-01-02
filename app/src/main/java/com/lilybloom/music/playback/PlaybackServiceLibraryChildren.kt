package com.lilybloom.music.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.guava.future
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.R
import com.lilybloom.music.data.LocalMediaRepository
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.model.PlaybackSourceType
import com.lilybloom.music.download.Downloads
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull

internal fun PlaybackService.libraryGetChildren(
    session: MediaLibrarySession,
    browser: MediaSession.ControllerInfo,
    parentId: String,
    page: Int,
    pageSize: Int,
    params: LibraryParams?,
): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future(Dispatchers.IO) {
    val isGridFolder = parentId == MEDIA_ROOT_ID || parentId == MEDIA_PLAYLISTS_ID || parentId == MEDIA_PARTY_ID ||
        parseMoodMediaId(parentId) != null
    val items: List<MediaItem> = when (parentId) {
        MEDIA_ROOT_ID -> listOf(
            createFolderItem(MEDIA_QUICK_PICKS_ID, getString(R.string.shelf_quick_picks), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS),
            createFolderItem(MEDIA_RECENTS_ID, getString(R.string.shelf_recents), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS),
            createFolderItem(MEDIA_LIKED_ID, getString(R.string.auto_liked), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS),
            createFolderItem(MEDIA_MORE_ID, getString(R.string.library), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
        )
        MEDIA_MORE_ID -> listOfNotNull(
            partyFolderItem(),
            createFolderItem(MEDIA_PLAYLISTS_ID, getString(R.string.playlists), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS, isGrid = true),
            createFolderItem(MEDIA_EXPLORE_ID, getString(R.string.explore), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
            createFolderItem(MEDIA_DOWNLOADS_ID, getString(R.string.downloads), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
            createFolderItem(MEDIA_LOCAL_MUSIC_ID, getString(R.string.local_music), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
        )
        MEDIA_PARTY_ID -> partyItems()
        MEDIA_PARTY_LISTENERS_ID -> if (ListenTogether.state.value.inParty) partyListeners()
            else listOf(createInfoItem("msg:party_ended", getString(R.string.auto_party_ended)))
        MEDIA_EXPLORE_ID -> {
            val sections = cachedExploreSections()
            when {
                sections == null -> listOf(loadFailedItem(parentId))
                sections.none { it.items.isNotEmpty() } -> listOf(createInfoItem("msg:empty_explore", getString(R.string.nothing_to_explore)))
                else -> sections.flatMap { section ->
                    section.items.map { mood ->
                        createFolderItem(moodMediaId(mood.browseId, mood.params), mood.title, mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS, isGrid = true)
                            .inGroup(section.title)
                    }
                }
            }
        }
        MEDIA_RESUME_ID -> listOfNotNull(resumeItem())
        MEDIA_RECENTS_ID -> if (com.lilybloom.music.data.innertube.Innertube.identity == null) {
            listOf(createLoginPromptItem()).also { promptSignIn() }
        } else {
            val snapshot = snapshotRecents()
            val songs = if (snapshot.isNotEmpty()) {
                if (!isRecentsFresh()) {
                    refreshFolderInBackground(session, browser, parentId, params) {
                        cachedRecentsSongs()?.size ?: 0
                    }
                }
                snapshot
            } else {
                val asked = com.lilybloom.music.data.innertube.Innertube.identity
                cachedRecentsSongs() ?: if (asked != com.lilybloom.music.data.innertube.Innertube.identity && com.lilybloom.music.data.innertube.Innertube.identity != null) cachedRecentsSongs() else null
            }
            songs?.forEach { songCache[it.videoId] = it }
            if (songs == null && com.lilybloom.music.data.innertube.Innertube.identity == null) listOf(createLoginPromptItem()).also { promptSignIn() }
            else if (songs == null) listOf(loadFailedItem(parentId)) else if (songs.isNotEmpty()) autoBrowseItems(songs, QueueSource(getString(R.string.shelf_recents), PlaybackSourceType.BROWSE, parentId)) else listOf(
                createInfoItem(
                    "msg:empty_recents",
                    getString(R.string.auto_empty_recents_title),
                    getString(R.string.auto_empty_recents_subtitle),
                ),
            )
        }
        MEDIA_QUICK_PICKS_ID -> {
            val snapshot = snapshotQuickPicks()
            val songs = if (snapshot.isNotEmpty()) {
                if (!isQuickPicksFresh()) {
                    refreshFolderInBackground(session, browser, parentId, params) {
                        cachedQuickPicksSongs()?.size ?: 0
                    }
                }
                snapshot
            } else {
                val asked = com.lilybloom.music.data.innertube.Innertube.identity
                val fetched = cachedQuickPicksSongs() ?: if (asked != com.lilybloom.music.data.innertube.Innertube.identity) cachedQuickPicksSongs() else null
                if (fetched == null) {
                    refreshFolderInBackground(session, browser, parentId, params) {
                        delay(FAILURE_MEMO_MS)
                        cachedQuickPicksSongs()?.size ?: 0
                    }
                }
                fetched.orEmpty().ifEmpty {
                    snapshotHome()?.shelves?.flatMap { it.items }
                        ?.mapNotNull { it.toSongOrNull() }
                        ?.distinctBy { it.videoId }
                        .orEmpty()
                }.ifEmpty {
                    Downloads.getDownloadedSongs(this@libraryGetChildren).take(MAX_AUTO_PAGE_SIZE)
                }
            }
            songs.forEach { songCache[it.videoId] = it }
            if (songs.isNotEmpty()) autoBrowseItems(songs, QueueSource(getString(R.string.shelf_quick_picks), PlaybackSourceType.BROWSE, parentId)) else listOf(loadFailedItem(parentId))
        }
        MEDIA_LIKED_ID -> {
            if (com.lilybloom.music.data.innertube.Innertube.identity == null) {
                listOf(createLoginPromptItem()).also { promptSignIn() }
            } else {
                val snapshot = snapshotLiked()
                var page = cachedLikedPage
                var pageCookie = cachedLikedCookie
                val songs = if (snapshot.isNotEmpty()) {
                    if (!isLikedFresh()) {
                        refreshFolderInBackground(session, browser, parentId, params) {
                            cachedLikedSongs()?.size ?: 0
                        }
                    }
                    snapshot
                } else {
                    val asked = com.lilybloom.music.data.innertube.Innertube.identity
                    (cachedLikedSongs() ?: if (asked != com.lilybloom.music.data.innertube.Innertube.identity && com.lilybloom.music.data.innertube.Innertube.identity != null) cachedLikedSongs() else null).also {
                        page = cachedLikedPage
                        pageCookie = cachedLikedCookie
                    }
                }
                songs?.forEach { songCache[it.videoId] = it }
                if (songs == null && com.lilybloom.music.data.innertube.Innertube.identity == null) {
                    listOf(createLoginPromptItem()).also { promptSignIn() }
                } else if (songs == null) {
                    listOf(loadFailedItem(parentId))
                } else if (songs.isNotEmpty()) {
                    if (pageCookie != com.lilybloom.music.data.innertube.Innertube.identity) listOf(unavailableItem(parentId))
                    else autoBrowseItems(
                        page?.songs ?: songs,
                        QueueSource(getString(R.string.auto_liked), PlaybackSourceType.BROWSE, YtMusicRepository.LIKED_MUSIC),
                        page?.continuation,
                        pageCookie,
                        withShuffle = true,
                    )
                } else {
                    listOf(
                        createInfoItem(
                            "msg:empty_liked",
                            getString(R.string.auto_empty_liked_title),
                            getString(R.string.auto_empty_liked_subtitle),
                        ),
                    )
                }
            }
        }
        MEDIA_DOWNLOADS_ID -> {
            val downloaded = Downloads.getDownloadedSongs(this@libraryGetChildren)
            downloaded.forEach { songCache[it.videoId] = it }
            if (downloaded.isNotEmpty()) autoBrowseItems(downloaded, QueueSource(getString(R.string.downloads), PlaybackSourceType.BROWSE, parentId), cookie = null, withShuffle = true) else listOf(
                createInfoItem(
                    "msg:empty_downloads",
                    getString(R.string.auto_empty_offline_title),
                    getString(R.string.auto_empty_offline_subtitle),
                ),
            )
        }
        MEDIA_PLAYLISTS_ID -> {
            if (com.lilybloom.music.data.innertube.Innertube.identity == null) {
                listOf(createLoginPromptItem()).also { promptSignIn() }
            } else {
                val snapshot = snapshotPlaylistCards()
                val playlists = if (snapshot.isNotEmpty()) {
                    if (!isPlaylistsFresh()) {
                        refreshFolderInBackground(session, browser, parentId, params) {
                            cachedPlaylistCards()?.size ?: 0
                        }
                    }
                    snapshot
                } else {
                    val asked = com.lilybloom.music.data.innertube.Innertube.identity
                    cachedPlaylistCards() ?: if (asked != com.lilybloom.music.data.innertube.Innertube.identity && com.lilybloom.music.data.innertube.Innertube.identity != null) cachedPlaylistCards() else null
                }
                if (playlists == null && com.lilybloom.music.data.innertube.Innertube.identity == null) {
                    listOf(createLoginPromptItem()).also { promptSignIn() }
                } else if (playlists == null) {
                    listOf(loadFailedItem(parentId))
                } else if (playlists.any { !it.isLikedMusic() }) {
                    playlists.filterNot { it.isLikedMusic() }.map({ shelfToGridPlaylistItem(it) })
                } else {
                    listOf(createInfoItem("msg:empty_playlists", getString(R.string.auto_empty_playlists_title)))
                }
            }
        }
        MEDIA_LOCAL_MUSIC_ID -> {
            val local = LocalMediaRepository.getLocalMusic(this@libraryGetChildren)
            local.forEach { songCache[it.videoId] = it }
            if (local.isNotEmpty()) {
                autoBrowseItems(local, QueueSource(getString(R.string.local_music), PlaybackSourceType.BROWSE, parentId), cookie = null, withShuffle = true)
            } else if (!LocalMediaRepository.hasStoragePermission(this@libraryGetChildren)) {
                listOf(
                    createInfoItem(
                        "msg:local_permission",
                        getString(R.string.auto_local_permission_title),
                        getString(R.string.auto_local_permission_subtitle),
                    ),
                )
            } else {
                listOf(
                    createInfoItem(
                        "msg:empty_local",
                        getString(R.string.no_local_audio_found),
                    ),
                )
            }
        }
        else -> {
            when {
                parseMoodMediaId(parentId) != null -> {
                    val (browseId, moodParams) = parseMoodMediaId(parentId)!!
                    val shelves = withTimeoutOrNull(4000L) { YtMusicRepository.moodGenreShelves(browseId, moodParams).getOrNull() }
                    val rows = shelves?.flatMap { shelf ->
                        shelf.items.filter { it.browseId != null }.map { shelfToGridPlaylistItem(it.copy(subtitle = "")).inGroup(shelf.title) }
                    }
                    when {
                        rows == null -> listOf(loadFailedItem(parentId))
                        rows.isEmpty() -> listOf(createInfoItem("msg:empty|$parentId", getString(R.string.nothing_to_explore)))
                        else -> rows
                    }
                }
                parentId.startsWith("playlist:") || parentId.startsWith("browse:") -> {
                    val id = parentId.substringAfter(':')
                    val browseId = if (parentId.startsWith("playlist:")) "VL$id" else id
                    val cookie = com.lilybloom.music.data.innertube.Innertube.identity
                    val (songPage, artistName) = browsePage(id, browseId)
                    val rows = songPage?.let {
                        it.songs.forEach { song -> songCache[song.videoId] = song }
                        val source = QueueSource(
                            artistName ?: it.header?.title ?: getString(R.string.playlists),
                            PlaybackSourceType.BROWSE,
                            browseId,
                        )
                        autoBrowseItems(it.songs, source, it.continuation, cookie, withShuffle = true).let { rows ->
                            if (artistName == null) rows else rows.map { row ->
                                val index = parseAutoBrowseRowId(row.mediaId)?.index
                                index?.let { i -> row.onArtistPage(it.songs[i], artistName) } ?: row
                            }
                        }
                    }
                    when {
                        rows == null -> listOf(loadFailedItem(parentId))
                        rows.isEmpty() -> listOf(
                            createInfoItem(
                                "msg:empty|$parentId",
                                getString(if (parentId.startsWith("playlist:")) R.string.spotify_empty_tracks else R.string.no_results),
                            ),
                        )
                        else -> rows
                    }
                }
                else -> {
                    val cachedSong = songCache[parentId]
                    if (cachedSong != null) {
                        listOf(cachedSong.toMediaItem())
                    } else {
                        listOf(unavailableItem(parentId))
                    }
                }
            }
        }
    }
    val returnParams = LibraryParams.Builder().setExtras(
        buildContentStyleBundle(
            if (isGridFolder) CONTENT_STYLE_GRID_ITEM_HINT_VALUE else CONTENT_STYLE_LIST_ITEM_HINT_VALUE,
            playableStyleFor(parentId),
        ),
    ).build()
    LibraryResult.ofItemList(ImmutableList.copyOf(withInlineCovers(paginate(items, page, pageSize)).map { forCar(it) }), returnParams)
}
