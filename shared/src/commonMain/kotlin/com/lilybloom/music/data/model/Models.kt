package com.lilybloom.music.data.model

enum class BrowseType { ALBUM, ARTIST, PLAYLIST, OTHER }

/** A queue-level origin shown above Now Playing, in the style of Spotify. */
enum class PlaybackSourceType {
    HOME,
    SEARCH,
    HISTORY,
    REPLAY,
    EXPLORE,
    BROWSE,
    SHARED_LINK,
    QUEUE,
}

/** A non-track search result: album, artist or playlist. */
data class BrowseItem(
    val browseId: String,
    val title: String,
    val subtitle: String,
    val thumbnailUrl: String?,
    val type: BrowseType,
)

/** Search rows are heterogeneous once filters other than "Songs" are used. */
sealed interface SearchResult {
    /** The promoted card returned only at the head of an unfiltered search. */
    data class TopTrack(val song: Song) : SearchResult
    data class Track(val song: Song) : SearchResult
    data class Browse(val item: BrowseItem) : SearchResult
}

enum class SearchFilter(
    val label: String,
    val params: String?,
    val requiresAuth: Boolean = false,
) {
    /** YouTube Music's mixed search page: songs, artists, albums and playlists. */
    ALL("All", null),
    SONGS("Songs", "EgWKAQIIAWoKEAkQChAFEAMQBA=="),
    VIDEOS("Videos", "EgWKAQIQAWoKEAkQChAFEAMQBA=="),
    ALBUMS("Albums", "EgWKAQIYAWoKEAkQChAFEAMQBA=="),
    ARTISTS("Artists", "EgWKAQIgAWoKEAkQChAFEAMQBA=="),
    PLAYLISTS("Playlists", "EgWKAQIoAWoKEAkQChAFEAMQBA=="),
    LIBRARY("Library", "agIYBA==", requiresAuth = true);
}

/** A card in a home-feed carousel: either a track (videoId) or an album/playlist. */
data class ShelfItem(
    val title: String,
    val subtitle: String,
    val thumbnailUrl: String?,
    val videoId: String?,
    val browseId: String?,
    /** A music-video upload rather than a catalogue track: widescreen art. */
    val isVideo: Boolean = false,
)

/** A "Mixed for you" card and its English title. */
data class KeyedMix(val item: ShelfItem, val englishTitle: String)

/** How a shelf's items are laid out — the web player's `ShelfLayout`, by the same rules. */
enum class ShelfLayout {
    /** Square cards in one scrolling row. */
    CARDS,

    /** Track rows, four to a column — Quick picks, Listen again, Recents. */
    LIST,

    /** Widescreen cards for music videos. */
    VIDEO,
}

/** The signed-in Google account, as YouTube Music reports it. */
data class Account(
    val name: String,
    val email: String,
    val thumbnailUrl: String?,
)

/** One identity the signed-in session can act as: the Google account's own channel. */
data class AccountChannel(
    val name: String,
    val subtitle: String,
    val thumbnailUrl: String?,
    val pageId: String?,
    val dataSyncId: String?,
    /** Whether YouTube's own switcher marks this as the session's active one. */
    val activeOnWeb: Boolean,
) {
    /** Identity of the selection, stable across refetches of the list. */
    val key: String get() = pageId ?: dataSyncId ?: name
}

data class HomeShelf(
    val title: String,
    val items: List<ShelfItem>,
    /** YouTube's "strapline" — the grey line Apple Music runs under a heading. */
    val subtitle: String = "",
    val moreBrowseId: String? = null,
    val moreParams: String? = null,
    val layout: ShelfLayout = ShelfLayout.CARDS,
)

/** These shelves without their music videos, and without any shelf that leaves empty. */
fun List<HomeShelf>.withoutVideos(): List<HomeShelf> = mapNotNull { shelf ->
    if (shelf.layout == ShelfLayout.VIDEO) return@mapNotNull null
    val items = shelf.items.filterNot { it.isVideo }
    if (items.isEmpty()) null else shelf.copy(items = items)
}

/** The layout a shelf of [items] gets, as the web player decides it. */
fun shelfLayoutFor(title: String, items: List<ShelfItem>, fromList: Boolean): ShelfLayout {
    if (items.isEmpty()) return ShelfLayout.CARDS
    val first = items.first()
    if (fromList && first.videoId != null) return ShelfLayout.LIST
    if (title.trim().equals("Listen again", ignoreCase = true)) return ShelfLayout.LIST
    if (items.count { it.isVideo } * 2 > items.size) return ShelfLayout.VIDEO
    return ShelfLayout.CARDS
}

/** These shelves minus any that mostly repeat one already on the page. */
fun List<HomeShelf>.withoutRepeatsOf(existing: List<HomeShelf>): List<HomeShelf> {
    val shown = existing.toMutableList()
    return filter { shelf ->
        val keys = shelf.browseKeys()
        val repeat = keys.isNotEmpty() && shown.any { other ->
            val shared = other.browseKeys().count { it in keys }
            shared > 0 && shared >= REPEAT_SHELF_SHARE * minOf(shelf.items.size, other.items.size)
        }
        if (!repeat) shown += shelf
        !repeat
    }
}

/** Share of the smaller shelf's items both must hold for one to count as a repeat of the. */
private const val REPEAT_SHELF_SHARE = 0.6

private fun HomeShelf.browseKeys(): Set<String> = items.mapNotNullTo(HashSet()) { it.browseId }

/** A page of the Home feed, plus the token for the next one — null once exhausted. */
data class HomeFeed(
    val shelves: List<HomeShelf>,
    val continuation: String?,
    /** The mood chips across the top of YouTube Music's Home; only the first page has them. */
    val chips: List<HomeChip> = emptyList(),
)

/** One of the chips across the top of YouTube Music's Home: Energize, Workout, Relax. */
data class HomeChip(
    val title: String,
    val params: String,
)

/** One server-defined group of the buttons shown on Explore. */
data class MoodGenreSection(
    val title: String,
    val items: List<MoodGenre>,
)

/** A mood or genre button and the exact browse request that it represents. */
data class MoodGenre(
    val title: String,
    val browseId: String,
    val params: String?,
    /** First real cover from the category's playlist shelves, loaded in the background. */
    val thumbnailUrl: String? = null,
    /** YouTube Music's own stripe colour for the button, as ARGB. */
    val stripeColor: Long? = null,
)

/** The signed-in library, as YouTube Music splits it. */
data class LibraryPage(
    val likedSongs: List<Song>,
    val librarySongs: List<Song>,
    val shelves: List<HomeShelf>,
    /** The continuation token behind [likedSongs]' first page. */
    val likedContinuation: String? = null,
) {
    val isEmpty: Boolean
        get() = likedSongs.isEmpty() && librarySongs.isEmpty() && shelves.isEmpty()
}

/** A browsed album / artist / playlist page. */
data class DetailPage(
    val browseId: String,
    val title: String,
    val subtitle: String,
    val thumbnailUrl: String?,
    val songs: UiState<List<Song>>,
    val type: BrowseType = BrowseType.OTHER,
    /** Continuation behind the currently visible songs, if the listing can grow. */
    val continuation: String? = null,
    /** Albums / singles carousels, populated for artist pages. */
    val sections: List<HomeShelf> = emptyList(),
    /** Tracks YouTube offers to round out a playlist but that were never added. */
    val suggestedSongs: List<Song> = emptyList(),
    /** Whether this release can be saved to the library and whether it already is. */
    val library: LibraryState? = null,
    /** The editorial blurb YouTube Music writes for a release or an artist. */
    val description: String? = null,
    /** "1.2M subscribers" off an artist page's header — see [ArtistPage.subscriberCountText]. */
    val subscriberCountText: String? = null,
    /** "3.4M monthly listeners" off an artist page's header. */
    val monthlyListenerCount: String? = null,
    /** Whether this artist's channel can be subscribed to and whether it already is. */
    val subscription: SubscriptionState? = null,
)

/** Whether an album or playlist is in the library, and the id that changes that. */
data class LibraryState(
    val playlistId: String,
    val saved: Boolean,
)

/** Whether an artist's channel is subscribed to, and the channel that changes. */
data class SubscriptionState(
    val channelId: String,
    val subscribed: Boolean,
)

/** Parsed artist landing page. */
data class ArtistPage(
    val songs: List<Song>,
    /** Playlist holding the artist's full song list, when the page links one. */
    val moreSongsBrowseId: String?,
    val sections: List<HomeShelf>,
    /** The artist's own picture, off the page header. */
    val thumbnailUrl: String? = null,
    /** The single artist this page is for, as the header bills them. */
    val name: String? = null,
    /** The artist bio YouTube Music writes for the page, when it has one. */
    val description: String? = null,
    /** "1.2M subscribers" — the artist's YouTube channel, when subscribed counts are shown. */
    val subscriberCountText: String? = null,
    /** "3.4M monthly listeners", off the same header. */
    val monthlyListenerCount: String? = null,
    /** The header's subscribe button, when the page carries one. */
    val subscription: SubscriptionState? = null,
    /** The header's Mix button: the artist's radio, them and the artists around them. */
    val radio: WatchTarget? = null,
    /** The header's Shuffle button: the artist's own catalogue, shuffled. */
    val shuffle: WatchTarget? = null,
)

/** A track's thumbs rating on the signed-in account. */
enum class LikeStatus { LIKE, DISLIKE, INDIFFERENT }

/** Who can see a playlist. */
enum class PlaylistPrivacy(val label: String, val apiValue: String) {
    PRIVATE("Private", "PRIVATE"),
    UNLISTED("Unlisted", "UNLISTED"),
    PUBLIC("Public", "PUBLIC"),
}

/** One of the account's own playlists, as the picker lists them. */
data class UserPlaylist(
    val playlistId: String,
    val title: String,
    val subtitle: String,
    val thumbnailUrl: String?,
) {
    val browseId: String get() = "VL$playlistId"
}

/** The per-track state that only YouTube can answer: its rating. */
data class SongMenu(
    /** The rating YouTube states on this row, or null when the row states none. */
    val likeStatus: LikeStatus?,
    val inLibrary: Boolean,
    val addToLibraryToken: String?,
    val removeFromLibraryToken: String?,
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
