package com.lilybloom.music.playback

import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import kotlinx.coroutines.sync.withLock
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaSession
import kotlinx.coroutines.guava.await
import com.lilybloom.music.R
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.model.NOTIFICATION_ART_PX
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.model.youTubeThumbnailFallback
import com.lilybloom.music.data.LikeState
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.isUnresolvedSpotify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID


internal class ExpiredBrowseContextException :
    IllegalArgumentException("Browse context expired; reopen the folder")

/** A play request that found nothing to play, e.g. a voice search with no match. */
internal class NothingToPlayException : IllegalStateException("Nothing to play")

/** A locked party listener asked for something only the host can do. */
internal class PartyLockedException : IllegalStateException("Party controls are locked")

/** "Play music" answered by playing the queue already loaded; nothing to replace. */
internal class PlayedInPlaceException : IllegalStateException("Already queued; playing in place")

internal data class AutoBrowseContext(
    val page: YtMusicRepository.SongPage,
    val cookie: String?,
    val source: QueueSource,
)

/** Null when the fetch failed or timed out, which the car must not show as "no songs". */
internal suspend fun PlaybackService.cachedRecentsSongs(): List<Song>? = recentsMutex.withLock {
    val cookie = com.lilybloom.music.data.innertube.Innertube.identity
    cachedRecents?.let { (at, songs) ->
        if (SystemClock.elapsedRealtime() - at < RECENTS_CACHE_TTL_MS && songs.isNotEmpty() &&
            cachedRecentsCookie == cookie
        ) return songs
    }
    val songs = try {
        withTimeoutOrNull(4000L) {
            YtMusicRepository.history().getOrNull()
        }
    } catch (_: Exception) {
        null
    }
    if (cookie != com.lilybloom.music.data.innertube.Innertube.identity) return null
    if (!songs.isNullOrEmpty()) {
        cachedRecents = SystemClock.elapsedRealtime() to songs
        cachedRecentsCookie = cookie
        songs.forEach { songCache[it.videoId] = it }
    }
    songs
}

/** Null when the fetch failed or timed out, as with [cachedRecentsSongs]. */
internal suspend fun PlaybackService.cachedQuickPicksSongs(): List<Song>? = quickPicksMutex.withLock {
    val cookie = com.lilybloom.music.data.innertube.Innertube.identity
    cachedQuickPicks?.let { (at, songs) ->
        if (SystemClock.elapsedRealtime() - at < QUICK_PICKS_CACHE_TTL_MS && songs.isNotEmpty() &&
            cachedQuickPicksCookie == cookie
        ) return songs
    }
    if (SystemClock.elapsedRealtime() - quickPicksFailedAt < FAILURE_MEMO_MS) return null
    val recentsIds = snapshotRecents().mapTo(HashSet()) { it.videoId }
    val songs = try {
        withTimeoutOrNull(4000L) {
            val home = cachedHomeFeed()?.shelves
            YtMusicRepository.quickPicks(excludeSongIds = recentsIds, shelves = home).getOrNull()
        }
    } catch (_: Exception) {
        null
    }?.takeUnless {
        it.isEmpty()
    }
    if (songs == null) quickPicksFailedAt = SystemClock.elapsedRealtime()
    if (cookie != com.lilybloom.music.data.innertube.Innertube.identity) return null
    if (!songs.isNullOrEmpty()) {
        cachedQuickPicks = SystemClock.elapsedRealtime() to songs
        cachedQuickPicksCookie = cookie
        songs.forEach { songCache[it.videoId] = it }
    }
    songs
}

internal fun PlaybackService.autoBrowseItems(
    songs: List<Song>,
    source: QueueSource,
    continuation: String? = null,
    cookie: String? = com.lilybloom.music.data.innertube.Innertube.identity,
    withShuffle: Boolean = false,
): List<MediaItem> {
    if (songs.isEmpty()) return emptyList()
    val context = AutoBrowseContext(YtMusicRepository.SongPage(songs, continuation), cookie, source)
    val token = synchronized(autoBrowseContexts) {
        val existing = autoBrowseContexts.entries.firstOrNull { it.value == context }
        if (existing != null) {
            // Re-insert to refresh MRU order in LinkedHashMap
            autoBrowseContexts.remove(existing.key)
            autoBrowseContexts[existing.key] = context
            existing.key
        } else {
            UUID.randomUUID().toString().also { key ->
                if (autoBrowseContexts.size >= 32) autoBrowseContexts.remove(autoBrowseContexts.keys.first())
                autoBrowseContexts[key] = context
            }
        }
    }
    val rows = songs.mapIndexed { index, song ->
        song.toMediaItem().buildUpon()
            .setMediaId(autoBrowseRowId(token, index, song.videoId, source.id))
            .build()
    }
    return if (withShuffle && songs.count { !it.isUnresolvedSpotify } >= 2) listOf(shuffleRow(autoShuffleId(token, source.id))) + rows else rows
}

/** Null when the fetch failed or timed out, as with the other car lists. */
internal suspend fun PlaybackService.cachedExploreSections(): List<com.lilybloom.music.data.model.MoodGenreSection>? {
    val identity = com.lilybloom.music.data.innertube.Innertube.identity
    cachedExplore?.takeIf { it.first == identity }?.let { return it.second }
    val sections = withTimeoutOrNull(4000L) { YtMusicRepository.moodAndGenres().getOrNull() } ?: return null
    if (identity == com.lilybloom.music.data.innertube.Innertube.identity && sections.isNotEmpty()) cachedExplore = identity to sections
    return sections
}

/** "Shuffle" at the head of a song list (#856): the whole list in random order. */
internal fun PlaybackService.shuffleRow(mediaId: String): MediaItem = MediaItem.Builder()
    .setMediaId(mediaId)
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(getString(R.string.shuffle))
            .setArtworkUri(Uri.parse("android.resource://$packageName/${R.drawable.ic_auto_shuffle_tile}"))
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .setExtras(
                Bundle().apply {
                    putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_SINGLE_ITEM, CONTENT_STYLE_LIST_ITEM_HINT_VALUE)
                },
            )
            .build(),
    )
    .build()

internal suspend fun PlaybackService.cachedLikedSongs(): List<Song>? = likedMutex.withLock {
    val cookie = com.lilybloom.music.data.innertube.Innertube.identity
    if (cookie == null) {
        cachedLiked = null
        cachedLikedPage = null
        cachedLikedCookie = null
        return null
    }
    if (cachedLikedCookie != null && cachedLikedCookie != cookie) {
        cachedLikedPage = null
        cachedLiked = null
    }
    cachedLiked?.let { (at, songs) ->
        if (SystemClock.elapsedRealtime() - at < LIKED_CACHE_TTL_MS && songs.isNotEmpty()) return songs
    }
    val page = try {
        withTimeoutOrNull(4000L) {
            val liked = YtMusicRepository.browseSongs(YtMusicRepository.LIKED_MUSIC)
            liked.getOrNull()?.takeIf { it.songs.isNotEmpty() }
                ?: YtMusicRepository.browseSongs("LM").getOrNull()?.takeIf { it.songs.isNotEmpty() }
                ?: run {
                    val libPlaylists = YtMusicRepository.libraryPlaylists().getOrNull()
                    val likedCard = libPlaylists?.firstOrNull {
                        it.browseId == "VLLM" || it.title.contains("liked", ignoreCase = true)
                    }
                    val likedBrowseId = likedCard?.browseId
                    if (likedBrowseId != null) {
                        YtMusicRepository.browseSongs(likedBrowseId).getOrNull()?.takeIf { it.songs.isNotEmpty() }
                    } else null
                }
                ?: YtMusicRepository.browseSongs("FEmusic_liked_videos").getOrNull()?.takeIf { it.songs.isNotEmpty() }
                ?: if (liked.isFailure) null else YtMusicRepository.SongPage(emptyList(), null)
        }
    } catch (_: Exception) {
        null
    }
    if (cookie != com.lilybloom.music.data.innertube.Innertube.identity) return null
    val songs = page?.songs ?: return null
    if (songs.isNotEmpty()) {
        cachedLikedPage = page
        cachedLiked = SystemClock.elapsedRealtime() to songs
        cachedLikedCookie = cookie
        songs.forEach { songCache[it.videoId] = it }
        LikeState.seedLiked(songs.mapTo(HashSet()) { it.videoId })
    }
    songs
}

internal suspend fun PlaybackService.cachedHomeFeed(): com.lilybloom.music.data.model.HomeFeed? = homeMutex.withLock {
    val cookie = com.lilybloom.music.data.innertube.Innertube.identity
    cachedHome?.let { (at, feed) ->
        if (SystemClock.elapsedRealtime() - at < HOME_CACHE_TTL_MS && cachedHomeCookie == cookie) return feed
    }
    val feed = try {
        withTimeoutOrNull(HOME_NETWORK_TIMEOUT_MS) {
            YtMusicRepository.home().getOrNull()
        }
    } catch (_: Exception) {
        null
    } ?: return null
    if (cookie != com.lilybloom.music.data.innertube.Innertube.identity) return null
    cachedHome = SystemClock.elapsedRealtime() to feed
    cachedHomeCookie = cookie
    feed
}

/** Null when the fetch failed or timed out, as with [cachedRecentsSongs]. */
internal suspend fun PlaybackService.fetchPlaylistCards(): List<ShelfItem>? = try {
    withTimeoutOrNull(3_000L) {
        YtMusicRepository.libraryPlaylists().getOrNull()
            ?: YtMusicRepository.userPlaylists().getOrNull()?.map {
                ShelfItem(
                    title = it.title,
                    subtitle = it.subtitle,
                    thumbnailUrl = it.thumbnailUrl,
                    videoId = null,
                    browseId = "VL${it.playlistId}",
                )
            }
    }
} catch (_: Exception) {
    null
}

internal suspend fun PlaybackService.cachedPlaylistCards(): List<ShelfItem>? = playlistsMutex.withLock {
    val cookie = com.lilybloom.music.data.innertube.Innertube.identity
    if (cookie == null) {
        cachedPlaylistCards = null
        cachedPlaylistCookie = null
        return null
    }
    if (cachedPlaylistCookie != null && cachedPlaylistCookie != cookie) {
        cachedPlaylistCards = null
    }
    cachedPlaylistCards?.let { (at, cards) ->
        if (SystemClock.elapsedRealtime() - at < PLAYLISTS_CACHE_TTL_MS && cards.isNotEmpty()) return cards
    }
    val cards = fetchPlaylistCards()
    if (cookie != com.lilybloom.music.data.innertube.Innertube.identity) return null
    if (!cards.isNullOrEmpty()) {
        cachedPlaylistCards = SystemClock.elapsedRealtime() to cards
        cachedPlaylistCookie = cookie
    }
    cards
}

internal fun PlaybackService.snapshotRecents(): List<Song> =
    ofAccount(cachedRecents?.second, cachedRecentsCookie, com.lilybloom.music.data.innertube.Innertube.identity).orEmpty()

internal fun PlaybackService.snapshotQuickPicks(): List<Song> =
    ofAccount(cachedQuickPicks?.second, cachedQuickPicksCookie, com.lilybloom.music.data.innertube.Innertube.identity).orEmpty()

internal fun PlaybackService.snapshotLiked(): List<Song> =
    com.lilybloom.music.data.innertube.Innertube.identity?.let { ofAccount(cachedLiked?.second, cachedLikedCookie, it) }.orEmpty()

internal fun PlaybackService.snapshotPlaylistCards(): List<ShelfItem> =
    com.lilybloom.music.data.innertube.Innertube.identity?.let { ofAccount(cachedPlaylistCards?.second, cachedPlaylistCookie, it) }.orEmpty()

internal fun PlaybackService.snapshotHome(): com.lilybloom.music.data.model.HomeFeed? =
    ofAccount(cachedHome?.second, cachedHomeCookie, com.lilybloom.music.data.innertube.Innertube.identity)

internal fun PlaybackService.isFresh(at: Long, ttlMs: Long): Boolean =
    SystemClock.elapsedRealtime() - at < ttlMs

internal fun PlaybackService.isRecentsFresh(): Boolean =
    cachedRecents?.let { (at, songs) -> songs.isNotEmpty() && isFresh(at, RECENTS_CACHE_TTL_MS) } ?: false

internal fun PlaybackService.isQuickPicksFresh(): Boolean =
    cachedQuickPicks?.let { (at, songs) -> songs.isNotEmpty() && isFresh(at, QUICK_PICKS_CACHE_TTL_MS) } ?: false

internal fun PlaybackService.isLikedFresh(): Boolean =
    snapshotLiked().isNotEmpty() && cachedLiked?.let { (at, _) -> isFresh(at, LIKED_CACHE_TTL_MS) } == true

internal fun PlaybackService.isPlaylistsFresh(): Boolean =
    snapshotPlaylistCards().isNotEmpty() && cachedPlaylistCards?.let { (at, _) -> isFresh(at, PLAYLISTS_CACHE_TTL_MS) } == true

internal fun PlaybackService.refreshFolderInBackground(
    session: MediaLibrarySession,
    browser: MediaSession.ControllerInfo,
    parentId: String,
    params: LibraryParams?,
    fetch: suspend () -> Int,
) {
    scope.launch(Dispatchers.IO) {
        try {
            val freshCount = fetch()
            if (freshCount > 0) {
                withContext(Dispatchers.Main) { session.notifyChildrenChanged(browser, parentId, freshCount, params) }
            }
        } catch (_: Exception) {
        }
    }
}

internal fun PlaybackService.buildContentStyleBundle(browsableHint: Int, playableHint: Int): Bundle =
    Bundle().apply {
        putInt(EXTRA_CONTENT_STYLE_BROWSABLE_HINT, browsableHint)
        putInt(EXTRA_CONTENT_STYLE_PLAYABLE_HINT, playableHint)
        putInt(EXTRA_CONTENT_STYLE_BROWSABLE_HINT_AX, browsableHint)
        putInt(EXTRA_CONTENT_STYLE_PLAYABLE_HINT_AX, playableHint)
        putInt(EXTRA_CONTENT_STYLE_BROWSABLE_HINT_LEGACY, browsableHint)
        putInt(EXTRA_CONTENT_STYLE_PLAYABLE_HINT_LEGACY, playableHint)
        putInt("android.media.extras.CONTENT_STYLE_BROWSABLE_HINT", browsableHint)
        putInt("android.media.extras.CONTENT_STYLE_PLAYABLE_HINT", playableHint)
        putInt("android.media.browse.CONTENT_STYLE_BROWSABLE_HINT", browsableHint)
        putInt("android.media.browse.CONTENT_STYLE_PLAYABLE_HINT", playableHint)
        putBoolean(EXTRA_CONTENT_STYLE_SUPPORTED, true)
        putBoolean(EXTRA_CONTENT_STYLE_SUPPORTED_AX, true)
    }

internal fun <T> PlaybackService.paginate(items: List<T>, page: Int, pageSize: Int): List<T> {
    if (page < 0 || pageSize <= 0 || items.isEmpty()) return emptyList()
    val safePageSize = pageSize.coerceAtMost(MAX_AUTO_PAGE_SIZE)
    val fromLong = page.toLong() * pageSize.toLong()
    if (fromLong >= items.size.toLong()) return emptyList()
    val from = fromLong.toInt()
    val to = (fromLong + safePageSize).coerceAtMost(items.size.toLong()).toInt()
    return items.subList(from, to)
}

internal fun PlaybackService.createGridPlaylistItem(
    mediaId: String,
    title: String,
    subtitle: String? = null,
    artworkUrl: String? = null,
    mediaType: Int = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS,
): MediaItem = MediaItem.Builder()
    .setMediaId(mediaId)
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setArtworkUri(
                // No Coil fallback out here: ask for the copy that exists.
                artworkUrl?.artworkAt(NOTIFICATION_ART_PX)
                    ?.let { youTubeThumbnailFallback(it) ?: it }?.let(Uri::parse),
            )
            .setIsBrowsable(true)
            .setIsPlayable(false)
            .setMediaType(mediaType)
            .setExtras(buildContentStyleBundle(CONTENT_STYLE_GRID_ITEM_HINT_VALUE, CONTENT_STYLE_LIST_ITEM_HINT_VALUE))
            .build(),
    )
    .build()

/** Under an artist's own name every row saying that name again is noise. */
internal fun MediaItem.onArtistPage(song: Song, artistName: String): MediaItem {
    val subtitle = song.albumName?.takeIf { it.isNotBlank() && it != song.title }
        ?: song.artist.takeUnless { it.equals(artistName, ignoreCase = true) }
    return buildUpon().setMediaMetadata(
        mediaMetadata.buildUpon().setDisplayTitle(song.title).setSubtitle(subtitle).build(),
    ).build()
}

internal fun ShelfItem.isLikedMusic(): Boolean = browseId == "VLLM" || browseId == "LM"

internal fun PlaybackService.shelfToGridPlaylistItem(playlist: ShelfItem): MediaItem {
    val browseId = playlist.browseId ?: "VL${playlist.videoId}"
    val mediaId = if (browseId.startsWith("VL")) "playlist:${browseId.removePrefix("VL")}" else "browse:$browseId"
    return createGridPlaylistItem(
        mediaId = mediaId,
        title = playlist.title,
        subtitle = playlist.subtitle,
        artworkUrl = playlist.thumbnailUrl,
    )
}

