package com.lilybloom.music.data.model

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
