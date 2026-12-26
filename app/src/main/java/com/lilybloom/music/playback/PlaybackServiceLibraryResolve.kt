package com.lilybloom.music.playback

import androidx.media3.common.MediaItem
import com.lilybloom.music.R
import com.lilybloom.music.data.LocalMediaRepository
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.download.Downloads
import com.lilybloom.music.data.model.Song
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull

internal fun PlaybackService.autoBrowseSelection(mediaId: String): Pair<AutoBrowseContext, Int> {
    val row = requireNotNull(parseAutoBrowseRowId(mediaId)) { "Invalid browse id" }
    val context = synchronized(autoBrowseContexts) { autoBrowseContexts[row.token] }
    if (context == null) throw ExpiredBrowseContextException()
    if (context.cookie != null && context.cookie != com.lilybloom.music.data.innertube.Innertube.identity) throw ExpiredBrowseContextException()
    val index = row.index
    require(index in context.page.songs.indices) { "Invalid browse index" }
    return context to index
}

/** A Shuffle row's list, and the random song it starts from. */
internal fun PlaybackService.autoShuffleSelection(mediaId: String): Pair<AutoBrowseContext, Int> {
    val token = requireNotNull(parseAutoShuffleId(mediaId)) { "Invalid shuffle id" }.first
    val context = synchronized(autoBrowseContexts) { autoBrowseContexts[token] }
        ?: throw ExpiredBrowseContextException()
    if (context.cookie != null && context.cookie != com.lilybloom.music.data.innertube.Innertube.identity) throw ExpiredBrowseContextException()
    val index = shuffleStartIndex(context.page.songs) ?: throw NothingToPlayException()
    return context to index
}

internal suspend fun PlaybackService.resolveMediaItems(mediaItems: List<MediaItem>): List<MediaItem> {
    val resolved = mutableListOf<MediaItem>()
    for (item in mediaItems) {
        val id = item.mediaId
        val searchQuery = item.requestMetadata.searchQuery
        when {
            id.startsWith("auto-browse:") -> {
                val selection = runCatching { autoBrowseSelection(id) }.getOrNull()
                if (selection != null) {
                    val (context, index) = selection
                    resolved.add(context.page.songs[index].toMediaItem())
                }
            }
            !searchQuery.isNullOrBlank() -> {
                resolved.addAll(voiceSongs(searchQuery).map { it.toMediaItem() })
            }
            id.startsWith("playlist:") -> {
                val playlistId = id.removePrefix("playlist:")
                val songs = try {
                    withTimeoutOrNull(3000L) {
                        YtMusicRepository.browseSongs("VL$playlistId").getOrNull()?.songs
                            ?: YtMusicRepository.browseSongs(playlistId).getOrNull()?.songs
                    } ?: emptyList()
                } catch (_: Exception) {
                    emptyList()
                }
                songs.forEach { songCache[it.videoId] = it }
                resolved.addAll(songs.map { it.toMediaItem() })
            }
            id.startsWith("browse:") -> {
                val browseId = id.removePrefix("browse:")
                val songs = try {
                    withTimeoutOrNull(3000L) {
                        YtMusicRepository.browseSongs(browseId).getOrNull()?.songs
                    } ?: emptyList()
                } catch (_: Exception) {
                    emptyList()
                }
                songs.forEach { songCache[it.videoId] = it }
                resolved.addAll(songs.map { it.toMediaItem() })
            }
            id == MEDIA_RESUME_ID -> {
                LastPlayed.load()?.let { resolved.add(it.songs[it.index].toMediaItem()) }
            }
            id == MEDIA_ROOT_ID || id == MEDIA_RECENTS_ID -> {
                val songs = cachedRecentsSongs().orEmpty()
                resolved.addAll(songs.map { it.toMediaItem() })
            }
            id == MEDIA_QUICK_PICKS_ID -> {
                val songs = cachedQuickPicksSongs().orEmpty()
                resolved.addAll(songs.map { it.toMediaItem() })
            }
            id == MEDIA_LIKED_ID -> {
                val songs = cachedLikedSongs().orEmpty()
                if (songs.isNotEmpty()) {
                    resolved.addAll(songs.map { it.toMediaItem() })
                }
            }
            id == MEDIA_DOWNLOADS_ID -> {
                val downloaded = Downloads.getDownloadedSongs(this@createMediaLibraryCallback)
                downloaded.forEach { songCache[it.videoId] = it }
                resolved.addAll(downloaded.map { it.toMediaItem() })
            }
            id == MEDIA_PLAYLISTS_ID -> {
                val songs = try {
                    withTimeoutOrNull(2500L) {
                        val playlists = YtMusicRepository.userPlaylists().getOrNull() ?: emptyList()
                        val first = playlists.firstOrNull()
                        if (first != null) {
                            YtMusicRepository.browseSongs("VL${first.playlistId}").getOrNull()?.songs
                                ?: YtMusicRepository.browseSongs(first.playlistId).getOrNull()?.songs
                        } else null
                    } ?: emptyList()
                } catch (_: Exception) {
                    emptyList()
                }
                songs.forEach { songCache[it.videoId] = it }
                resolved.addAll(songs.map { it.toMediaItem() })
            }
            id == MEDIA_LOCAL_MUSIC_ID -> {
                val local = LocalMediaRepository.getLocalMusic(this@createMediaLibraryCallback)
                local.forEach { songCache[it.videoId] = it }
                resolved.addAll(local.map { it.toMediaItem() })
            }
            item.mediaMetadata.extras?.getString(EXTRA_QUEUE_ENTRY_ID) != null -> {
                resolved.add(if (item.localConfiguration != null) item else item.toSong().toMediaItem())
            }
            songCache.containsKey(id) -> {
                resolved.add(songCache[id]!!.toMediaItem())
            }
            item.localConfiguration != null -> {
                resolved.add(item)
            }
            item.requestMetadata.mediaUri != null -> {
                val uri = item.requestMetadata.mediaUri!!
                val videoId = uri.getQueryParameter("v") ?: uri.lastPathSegment.orEmpty()
                if (videoId.isNotEmpty() && !videoId.startsWith("http")) {
                    val cached = songCache[videoId]
                    if (cached != null) {
                        resolved.add(cached.toMediaItem())
                    } else {
                        resolved.add(Song(videoId = videoId, title = item.mediaMetadata.title?.toString() ?: videoId, artist = item.mediaMetadata.artist?.toString() ?: getString(R.string.unknown_artist), thumbnailUrl = null).toMediaItem())
                    }
                } else {
                    resolved.add(item.buildUpon().setUri(uri).build())
                }
            }
            else -> {
                val cached = songCache[id]
                if (cached != null) {
                    resolved.add(cached.toMediaItem())
                } else {
                    val song = item.toSong()
                    resolved.add(song.toMediaItem())
                }
            }
        }
    }
    return resolved
}
