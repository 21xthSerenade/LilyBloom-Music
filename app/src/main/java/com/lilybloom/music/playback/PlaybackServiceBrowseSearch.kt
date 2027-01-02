package com.lilybloom.music.playback

import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaConstants
import kotlinx.coroutines.guava.await
import com.lilybloom.music.R
import com.lilybloom.music.data.LocalMediaRepository
import com.lilybloom.music.data.innertube.InnertubeParser
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.model.SearchFilter
import com.lilybloom.music.data.model.SearchResult
import com.lilybloom.music.data.model.BrowseItem
import com.lilybloom.music.data.model.BrowseType
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.download.Downloads
import com.lilybloom.music.data.model.Song
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull

/** Songs and albums/artists/playlists in YouTube's own ranking, so a top-hit artist leads. */
internal suspend fun PlaybackService.searchAll(query: String): List<SearchResult> {
    val safeQuery = query.trim().take(MAX_AUTO_SEARCH_QUERY_CHARS)
    if (safeQuery.isEmpty()) return emptyList()
    val results = try {
        withTimeoutOrNull(3_500L) {
            YtMusicRepository.search(safeQuery, SearchFilter.ALL).getOrNull()
        } ?: emptyList()
    } catch (_: Exception) {
        emptyList()
    }
    return results.filter { it.song != null || it is SearchResult.Browse }
        .distinctBy { it.song?.videoId ?: (it as SearchResult.Browse).item.browseId }
}

internal fun PlaybackService.storeSearchResults(query: String, ranked: List<SearchResult>) {
    if (ranked.isEmpty()) {
        if (searchEmptyAt.size >= MAX_AUTO_SEARCH_CACHE_ENTRIES) searchEmptyAt.clear()
        searchEmptyAt[query] = SystemClock.elapsedRealtime()
        return
    }
    while (searchRanked.size >= MAX_AUTO_SEARCH_CACHE_ENTRIES) {
        searchRanked.remove(searchRanked.keys.firstOrNull() ?: break)
    }
    searchRanked[query] = ranked
    ranked.forEach { r -> r.song?.let { songCache[it.videoId] = it } }
}

/** What the car lists for a search: YouTube's results. */
internal suspend fun PlaybackService.searchItems(query: String, ranked: List<SearchResult>): List<MediaItem> {
    val top = (ranked.firstOrNull() as? SearchResult.Browse)?.takeIf { it.song == null }
    val topTitle = when (top?.item?.type) {
        BrowseType.ARTIST -> R.string.top_artist
        BrowseType.ALBUM -> R.string.top_album
        else -> null
    }
    val lead = if (topTitle != null) listOf(topTitle to listOf<SearchResult>(top!!)) else emptyList()
    val rest = (if (topTitle != null) ranked.drop(1) else ranked).groupBy({ searchSectionOf(it) }).toList()
        .sortedBy { (section, _) -> if (section == R.string.songs) 0 else 1 }
    return (lead + rest).flatMap { (section, results) ->
        results.map { r ->
            val item = r.song?.toMediaItem() ?: browseItemToGridItem((r as SearchResult.Browse).item)
            section?.let { item.inGroup(getString(it)) } ?: item
        }
    }
        .ifEmpty { offlineMatches(query).map { it.toMediaItem() } }
        .ifEmpty { listOf(createInfoItem("msg:no_results", getString(R.string.no_results))) }
}

/** The section a search result is listed under. */
internal fun PlaybackService.searchSectionOf(result: SearchResult): Int? = when {
    result.song?.isPodcast == true -> R.string.episodes
    result.song != null -> R.string.songs
    else -> when ((result as SearchResult.Browse).item.type) {
        BrowseType.ARTIST -> R.string.artists
        BrowseType.ALBUM -> R.string.albums
        BrowseType.PLAYLIST -> R.string.playlists
        else -> null
    }
}

/** Android Auto's section header for consecutive rows sharing [title]. */
internal fun MediaItem.inGroup(title: String): MediaItem = buildUpon().setMediaMetadata(
    mediaMetadata.buildUpon().setExtras(
        Bundle(mediaMetadata.extras ?: Bundle.EMPTY).apply { putString(CONTENT_STYLE_GROUP_TITLE, title) },
    ).build(),
).build()

/** Downloads and device files whose title and artist hold every word of [query]. */
internal suspend fun PlaybackService.offlineMatches(query: String): List<Song> {
    if (query.isBlank()) return emptyList()
    return (Downloads.getDownloadedSongs(this) + LocalMediaRepository.getLocalMusic(this))
        .filter { offlineQueryMatches(query, it.title, it.artist) }
        .sortedByDescending { offlineMatchScore(query, it.title, it.artist) }
        .distinctBy { it.videoId }
        .take(MAX_AUTO_PAGE_SIZE)
        .onEach { songCache[it.videoId] = it }
}

/** A voice request's queue. "Play <artist|album|playlist>" plays that top hit's songs. */
internal suspend fun PlaybackService.voiceSongs(query: String): List<Song> = coroutineScope {
    val songSearch = async {
        withTimeoutOrNull(3000L) {
            runCatching { YtMusicRepository.search(query, SearchFilter.SONGS).getOrNull() }.getOrNull()
                ?.mapNotNull { (it as? SearchResult.Track)?.song }
        }.orEmpty()
    }
    val ranked = searchRanked[query] ?: searchAll(query).also { storeSearchResults(query, it) }
    val topHit = (ranked.firstOrNull() as? SearchResult.Browse)?.item
    val fromTopHit = topHit?.let { browsePage(it.browseId).first?.songs }.orEmpty()
    if (fromTopHit.isNotEmpty()) songSearch.cancel()
    fromTopHit.ifEmpty { songSearch.await() }
        .ifEmpty { offlineMatches(query) }
        .onEach { songCache[it.videoId] = it }
}

/** [fetchBrowsePage], served again for a minute. */
internal suspend fun PlaybackService.browsePage(id: String, browseId: String = id): Pair<YtMusicRepository.SongPage?, String?> {
    val identity = com.lilybloom.music.data.innertube.Innertube.identity
    val key = "$identity|$id|$browseId"
    browsePages.get(key)?.let { return it }
    val (page, artistName, complete) = fetchBrowsePage(id, browseId)
    if (complete && page != null && page.songs.isNotEmpty() &&
        identity == com.lilybloom.music.data.innertube.Innertube.identity
    ) {
        browsePages.put(key, page to artistName)
    }
    return page to artistName
}

/** A browse folder's first page of songs, plus the artist's name when [id] is an artist. */
/** The page, the artist's name for an artist, and false when the page is only a fallback. */
internal suspend fun PlaybackService.fetchBrowsePage(id: String, browseId: String): Triple<YtMusicRepository.SongPage?, String?, Boolean> {
    var artistName: String? = null
    var complete = true
    val page = withTimeoutOrNull(2500L) {
        if (id.startsWith("UC")) {
            val landing = YtMusicRepository.artistLanding(id).getOrNull() ?: return@withTimeoutOrNull null
            artistName = landing.name
            landing.moreSongsBrowseId
                ?.let { withTimeoutOrNull(1500L) { YtMusicRepository.browseSongs(it).getOrNull() } }
                ?.takeIf { it.songs.isNotEmpty() }
                ?: YtMusicRepository.SongPage(landing.songs, null).also { complete = false }
        } else {
            YtMusicRepository.browseSongs(browseId).getOrNull()
                ?: if (browseId != id) YtMusicRepository.browseSongs(id).getOrNull() else null
        }
    }
    return Triple(page, artistName, complete)
}

internal fun PlaybackService.browseItemToGridItem(item: BrowseItem): MediaItem = createGridPlaylistItem(
    mediaId = "browse:${item.browseId}",
    title = item.title,
    subtitle = item.subtitle,
    artworkUrl = item.thumbnailUrl,
    mediaType = when (item.type) {
        BrowseType.ALBUM -> MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS
        BrowseType.ARTIST -> MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS
        else -> MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS
    },
)

/** How a folder's songs are laid out. */
internal fun PlaybackService.playableStyleFor(folderId: String): Int =
    if (folderId == MEDIA_QUICK_PICKS_ID || folderId == MEDIA_RECENTS_ID) CONTENT_STYLE_GRID_ITEM_HINT_VALUE
    else CONTENT_STYLE_LIST_ITEM_HINT_VALUE

internal fun PlaybackService.createFolderItem(
    mediaId: String,
    title: String,
    subtitle: String? = null,
    mediaType: Int = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
    isGrid: Boolean = false,
): MediaItem {
    val style = if (isGrid) CONTENT_STYLE_GRID_ITEM_HINT_VALUE else CONTENT_STYLE_LIST_ITEM_HINT_VALUE
    val extras = buildContentStyleBundle(style, playableStyleFor(mediaId))
    val icon = when (mediaId) {
        MEDIA_QUICK_PICKS_ID -> R.drawable.ic_auto_tab_quick_picks
        MEDIA_RECENTS_ID -> R.drawable.ic_auto_tab_recent
        MEDIA_LIKED_ID -> R.drawable.ic_auto_tab_liked
        MEDIA_MORE_ID -> R.drawable.ic_auto_tab_library
        MEDIA_PLAYLISTS_ID -> R.drawable.ic_auto_row_playlists
        MEDIA_EXPLORE_ID -> R.drawable.ic_auto_row_explore
        MEDIA_DOWNLOADS_ID -> R.drawable.ic_auto_row_downloads
        MEDIA_LOCAL_MUSIC_ID -> R.drawable.ic_auto_row_on_device
        MEDIA_PARTY_ID -> R.drawable.ic_auto_row_party
        else -> null
    }
    return MediaItem.Builder()
        .setMediaId(mediaId)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setArtworkUri(icon?.let { Uri.parse("android.resource://$packageName/$it") })
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(if (isGrid && mediaType == MediaMetadata.MEDIA_TYPE_FOLDER_MIXED) MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS else mediaType)
                .setExtras(extras)
                .build(),
        )
        .build()
}

internal fun ShelfItem.toSongOrNull(): Song? {
    val id = videoId ?: return null
    return Song(
        videoId = id,
        title = title,
        artist = InnertubeParser.artistFromSubtitle(subtitle),
        thumbnailUrl = thumbnailUrl,
        durationText = durationText,
        artistId = artistId,
        albumId = albumId,
        albumName = albumName,
        isVideo = isVideo,
        isVideoOrigin = isVideoOrigin,
        isOfficialMusicVideo = isOfficialMusicVideo,
        thumbnailFromOriginalVideo = thumbnailFromOriginalVideo,
    )
}

internal fun PlaybackService.createLoginPromptItem(): MediaItem =
    createInfoItem("msg:login_required", getString(R.string.auto_login_title), getString(R.string.auto_login_subtitle))

internal fun PlaybackService.createInfoItem(mediaId: String, title: String, subtitle: String? = null): MediaItem =
    MediaItem.Builder()
        .setMediaId(mediaId)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setIsBrowsable(false)
                .setIsPlayable(false)
                .setExtras(
                    buildContentStyleBundle(CONTENT_STYLE_LIST_ITEM_HINT_VALUE, CONTENT_STYLE_LIST_ITEM_HINT_VALUE).apply {
                        putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_SINGLE_ITEM, CONTENT_STYLE_LIST_ITEM_HINT_VALUE)
                    },
                )
                .build(),
        )
        .build()
