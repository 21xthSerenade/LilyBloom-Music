package com.lilybloom.music.ui

import com.lilybloom.music.auth.YouTubeProfile
import kotlinx.coroutines.flow.first
import com.lilybloom.music.data.spotify.SpotifyTrack
import com.lilybloom.music.data.lyrics.LyricsSource
import com.lilybloom.music.data.lyrics.LyricTimelineMapping
import com.lilybloom.music.auth.CapturedSession
import com.lilybloom.music.auth.WebSessionMode
import com.lilybloom.music.data.model.Account
import com.lilybloom.music.data.model.AccountChannel
import com.lilybloom.music.data.model.BrowseType
import com.lilybloom.music.data.model.DetailPage
import com.lilybloom.music.data.model.HomeChip
import com.lilybloom.music.data.model.LikeStatus
import com.lilybloom.music.data.model.MoodGenre
import com.lilybloom.music.data.model.PlaylistPrivacy
import com.lilybloom.music.data.model.SearchFilter
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.UserPlaylist
import com.lilybloom.music.data.model.SearchHistoryEntity
import com.lilybloom.music.data.settings.SearchHistory
import com.lilybloom.music.data.LocalGroup

/** What the Search tab searches: YouTube Music, or the Local Music folder on this device. */
enum class SearchSource { YOUTUBE, LIBRARY, ADDONS }

internal const val NAV_STACK_KEY = "nav_stack"

internal fun SpotifyTrack.asPendingSong() = asPendingSongImpl()

/** An album's track listing doesn't repeat the cover on every row. */
internal fun List<Song>.withArtwork(fallback: String?): List<Song> {
    if (fallback == null) return this
    return map { if (it.thumbnailUrl == null) it.copy(thumbnailUrl = fallback) else it }
}

/** The action side of [MainViewModel], split out so the class itself stays small. */
interface MainViewModelActions {
    fun removeAddonSearch(query: String) = SearchHistory.removeAddonQuery(query)

    fun clearAddonSearchHistory() = SearchHistory.clearAddonQueries()

    fun rememberVersionPair(original: Song, counterpartId: String, persist: Boolean) =
        (this as MainViewModel).rememberVersionPairImpl(original, counterpartId, persist)

    fun clearVersionPair(counterpartId: String? = null) =
        (this as MainViewModel).clearVersionPairImpl(counterpartId)

    fun lyricTimelineMappingFor(playingId: String): LyricTimelineMapping =
        (this as MainViewModel).lyricTimelineMappingForImpl(playingId)

    fun loadLyrics(
        videoId: String,
        title: String,
        artist: String,
        durationMs: Long,
        album: String? = null,
        localUri: String? = null,
        queueEntryId: String? = null,
    ): Boolean = (this as MainViewModel).loadLyricsImpl(videoId, title, artist, durationMs, album, localUri, queueEntryId)

    fun selectLyricsProvider(source: LyricsSource) =
        (this as MainViewModel).selectLyricsProviderImpl(source)

    /** Reads whether the release [browseId] is saved, once; a no-op if already known. */
    fun loadReleaseLibrary(browseId: String) =
        (this as MainViewModel).loadReleaseLibraryImpl(browseId)

    /** Saves the release [browseId] to the library or takes it out. */
    fun toggleReleaseLibrary(browseId: String) =
        (this as MainViewModel).toggleReleaseLibraryImpl(browseId)

    fun likeStatusOf(videoId: String): LikeStatus =
        (this as MainViewModel).likeStatuses.value[videoId] ?: LikeStatus.INDIFFERENT

    /** Sets (or clears) the thumbs rating on [videoId]. */
    fun setLike(videoId: String, status: LikeStatus) =
        (this as MainViewModel).setLikeImpl(videoId, status)

    /** The heart: liked becomes neutral, anything else becomes liked. */
    fun toggleLike(videoId: String) =
        (this as MainViewModel).toggleLikeImpl(videoId)

    /** As [toggleLike], for the thumb-down. */
    fun toggleDislike(videoId: String): LikeStatus? =
        (this as MainViewModel).toggleDislikeImpl(videoId)

    /** Saves the album or playlist [browseId] to the library, or takes it out. */
    fun toggleLibrary(browseId: String) =
        (this as MainViewModel).toggleLibraryImpl(browseId)

    /** Subscribes to the artist page [browseId]'s channel, or unsubscribes. */
    fun toggleSubscription(browseId: String) =
        (this as MainViewModel).toggleSubscriptionImpl(browseId)

    /** Loads the account state behind an opening track menu. */
    fun loadSongMenu(videoId: String?) =
        (this as MainViewModel).loadSongMenuImpl(videoId)

    /** Re-fetched rather than cached for the session: playlists are edited here. */
    fun loadPlaylists() =
        (this as MainViewModel).loadPlaylistsImpl()

    /** Adds [song] to every playlist in [playlists] — the picker's ticked rows. */
    fun addToPlaylists(
        playlists: List<UserPlaylist>,
        song: Song,
        onResult: (added: Int, alreadyThere: Int, failed: Int) -> Unit = { _, _, _ -> },
    ) =
        (this as MainViewModel).addToPlaylistsImpl(playlists, song, onResult)

    /** Adds every distinct song in [songs] to each selected playlist, serially. */
    fun addSongsToPlaylists(
        playlists: List<UserPlaylist>,
        songs: List<Song>,
        onResult: (added: Int, alreadyThere: Int, failed: Int) -> Unit = { _, _, _ -> },
    ) =
        (this as MainViewModel).addSongsToPlaylistsImpl(playlists, songs, onResult)

    /** Creates a playlist, seeded with [song] when the flow started from a track's menu. */
    fun createPlaylist(title: String, privacy: PlaylistPrivacy, song: Song? = null) =
        (this as MainViewModel).createPlaylistImpl(title, privacy, song)

    /** Account-only batch create; never falls back to a different destination. */
    fun createPlaylist(
        title: String,
        privacy: PlaylistPrivacy,
        songs: List<Song>,
        onResult: (added: Int, alreadyThere: Int, failed: Int) -> Unit,
    ) =
        (this as MainViewModel).createPlaylistImpl(title, privacy, songs, onResult)

    fun createPlaylistWithVideoIds(
        title: String,
        privacy: PlaylistPrivacy,
        videoIds: List<String>,
        songs: List<Song> = emptyList(),
        /** [savedLocally] is true when the playlist went to this device, not YouTube Music. */
        onResult: ((browseId: String?, title: String, savedLocally: Boolean) -> Unit)? = null,
    ) =
        (this as MainViewModel).createPlaylistWithVideoIdsImpl(title, privacy, videoIds, songs, onResult)

    /** Drops [song] from the playlist page it is being read on. */
    fun removeFromPlaylist(browseId: String, song: Song) =
        (this as MainViewModel).removeFromPlaylistImpl(browseId, song)

    /** Adds one of [DetailPage.suggestedSongs] to the playlist it was suggested for. */
    fun addSuggestedSong(browseId: String, song: Song) =
        (this as MainViewModel).addSuggestedSongImpl(browseId, song)

    /** Renames a playlist, and says so everywhere it is named — see [setPlaylistTitle]. */
    fun renamePlaylist(playlist: UserPlaylist, title: String) =
        (this as MainViewModel).renamePlaylistImpl(playlist, title)

    /** The playlist's entries as they stand on YouTube, for the reorder page. */
    fun loadPlaylistEntries(playlist: UserPlaylist, onResult: (Result<List<Song>>) -> Unit) =
        (this as MainViewModel).loadPlaylistEntriesImpl(playlist, onResult)

    /** Saves a new running order for [playlist], sent as the fewest moves that get from. */
    fun reorderPlaylist(
        playlist: UserPlaylist,
        original: List<Song>,
        reordered: List<Song>,
        onResult: (Boolean) -> Unit = {},
    ) =
        (this as MainViewModel).reorderPlaylistImpl(playlist, original, reordered, onResult)

    fun deletePlaylist(playlist: UserPlaylist) =
        (this as MainViewModel).deletePlaylistImpl(playlist)

    /** Whether [browseId] is a playlist this account can be asked to edit. */
    fun editablePlaylist(browseId: String?): UserPlaylist? =
        (this as MainViewModel).editablePlaylistImpl(browseId)

    /** Finds out who made the playlist at [browseId], if it isn't already known. */
    fun resolvePlaylistOwnership(browseId: String?) =
        (this as MainViewModel).resolvePlaylistOwnershipImpl(browseId)

    /** Call when the library tab becomes visible. */
    fun onLibraryShown() =
        (this as MainViewModel).onLibraryShownImpl()

    /** Call when the home tab becomes visible. */
    fun onHomeShown() =
        (this as MainViewModel).onHomeShownImpl()

    /** Re-fetches [feed] in place. */
    fun refresh(feed: MainViewModel.Feed) =
        (this as MainViewModel).refreshImpl(feed)

    fun loadExplore() =
        (this as MainViewModel).loadExploreImpl()

    /** Call when the Explore tab becomes visible; loads it the first time. */
    fun onExploreShown() =
        (this as MainViewModel).onExploreShownImpl()

    fun loadMixes() =
        (this as MainViewModel).loadMixesImpl()

    /** Call when the mixes page becomes visible, and again whenever the account may have. */
    fun onMixesShown() =
        (this as MainViewModel).onMixesShownImpl()

    fun openMoodGenre(item: MoodGenre) =
        (this as MainViewModel).openMoodGenreImpl(item)

    fun closeMoodGenre(): Boolean =
        (this as MainViewModel).closeMoodGenreImpl()

    /** Tapping a tab should leave any pushed page behind. */
    fun clearDetail() =
        (this as MainViewModel).clearDetailImpl()

    fun loadHome() =
        (this as MainViewModel).loadHomeImpl()

    /** Called when the app comes back to the foreground. */
    fun refreshTopPicksIfStale() =
        (this as MainViewModel).refreshTopPicksIfStaleImpl()

    /** Called as the Home list nears its end. */
    fun loadMoreHome() =
        (this as MainViewModel).loadMoreHomeImpl()

    /** Narrows Home to [chip], or back to the whole feed for null. */
    fun selectHomeChip(chip: HomeChip?) =
        (this as MainViewModel).selectHomeChipImpl(chip)

    /** [loadMoreHome] for the selected chip's feed. */
    fun loadMoreHomeChip() =
        (this as MainViewModel).loadMoreHomeChipImpl()

    fun loadLibrary() =
        (this as MainViewModel).loadLibraryImpl()

    /** The account's listening history. */
    fun loadHistory() =
        (this as MainViewModel).loadHistoryImpl()

    /** Removes a track from the account's listening history via its feedback token. */
    fun removeFromHistory(token: String, onSuccess: () -> Unit = {}, onFailure: (Throwable) -> Unit = {}) =
        (this as MainViewModel).removeFromHistoryImpl(token, onSuccess)

    /** Records a full entity payload in the history. */
    fun recordEntity(entity: SearchHistoryEntity) = SearchHistory.record(entity)

    /** Records a track entity from a search hit. */
    fun recordSearch() =
        (this as MainViewModel).recordSearchImpl()

    /** Runs a term the user picked out of a list rather than typed. */
    fun searchFor(term: String) =
        (this as MainViewModel).searchForImpl(term)

    fun removeSearch(id: String) = SearchHistory.remove(id)

    fun clearSearchHistory() = SearchHistory.clear()

    fun onQueryChange(newValue: String) =
        (this as MainViewModel).onQueryChangeImpl(newValue)

    /** Commits the current query text: clears suggestions/typeahead, runs the full search. */
    fun submitSearch() =
        (this as MainViewModel).submitSearchImpl()

    /** Points the Search tab at YouTube Music or at the Local Music folder. */
    fun setSearchSource(source: SearchSource) =
        (this as MainViewModel).setSearchSourceImpl(source)

    /** Reads the Local Music folder for the Library source. */
    fun loadLibrarySongs() =
        (this as MainViewModel).loadLibrarySongsImpl()

    fun onFilterChange(value: SearchFilter) =
        (this as MainViewModel).onFilterChangeImpl(value)

    /** Continues the visible search only when the list reaches its end. */
    fun loadMoreSearchResults() =
        (this as MainViewModel).loadMoreSearchResultsImpl()

    fun openDetail(
        browseId: String,
        title: String,
        subtitle: String = "",
        thumbnailUrl: String? = null,
        type: BrowseType = BrowseType.OTHER,
    ) =
        (this as MainViewModel).openDetailImpl(browseId, title, subtitle, thumbnailUrl, type)

    /** Pushes one album, playlist or artist out of a device folder as a page of its own. */
    fun openLocalGroup(group: LocalGroup) =
        (this as MainViewModel).openLocalGroupImpl(group)

    /** Renames an open page in place — a device playlist, whose title is the store's. */
    fun retitleDetail(browseId: String, title: String) =
        (this as MainViewModel).retitleDetailImpl(browseId, title)

    fun reloadLocalDetail(browseId: String) =
        (this as MainViewModel).reloadLocalDetailImpl(browseId)

    /** Returns the newest page snapshot for a bounded playback handoff. */
    fun takePlaybackContext(browseId: String): DetailPage? =
        (this as MainViewModel).takePlaybackContextImpl(browseId)

    /** Home and Explore cards don't say what they point at. */
    fun browseTypeOf(browseId: String, fallback: BrowseType = BrowseType.OTHER): BrowseType =
        mainViewModelBrowseTypeOf(browseId, fallback)

    /** Every track behind an album or playlist, handed to [onResult] once it is all in. */
    fun collectSongs(
        browseId: String,
        artworkFallback: String? = null,
        onResult: (Result<List<Song>>) -> Unit,
    ) =
        (this as MainViewModel).collectSongsImpl(browseId, artworkFallback, onResult)

    /** Pops one page; returns false when there was nothing to pop. */
    fun closeDetail(): Boolean =
        (this as MainViewModel).closeDetailImpl()

    /** Loads the channel list, unless it is already in hand. */
    fun loadChannels(force: Boolean = false) =
        (this as MainViewModel).loadChannelsImpl(force)

    /** Acts as [channel] from here on. */
    fun selectChannel(channel: AccountChannel) =
        (this as MainViewModel).selectChannelImpl(channel)

    /** A session lifted out of the in-app browser. */
    fun onWebSession(
        session: CapturedSession,
        mode: WebSessionMode,
        onComplete: (Boolean) -> Unit = {},
    ) =
        (this as MainViewModel).onWebSessionImpl(session, mode, onComplete)

    /** Selects an identity without ever allowing a response to replace it. */
    fun selectProfile(accountId: String, selectedProfileId: String, supplied: YouTubeProfile? = null) =
        (this as MainViewModel).selectProfileImpl(accountId, selectedProfileId, supplied)

    /** Returns false at an edge, allowing the avatar to play its elastic cue. */
    fun stepProfile(forward: Boolean): Boolean =
        (this as MainViewModel).stepProfileImpl(forward)

    fun removeAccount(accountId: String) =
        (this as MainViewModel).removeAccountImpl(accountId)

    /** Switches the active account without deleting the one being left. */
    fun switchAccount(targetAccountId: String) =
        (this as MainViewModel).switchAccountImpl(targetAccountId)

    fun signOut() =
        (this as MainViewModel).signOutImpl()
}
