package com.lilybloom.music.data

import com.lilybloom.music.data.DebugLog as Log
import com.lilybloom.music.data.innertube.Innertube
import com.lilybloom.music.data.innertube.InnertubeParser
import com.lilybloom.music.data.model.Account
import com.lilybloom.music.data.model.AccountChannel
import com.lilybloom.music.data.model.isExactArtistMatch
import com.lilybloom.music.data.model.normalizedArtistName
import com.lilybloom.music.data.model.ArtistPage
import com.lilybloom.music.data.model.BrowseType
import com.lilybloom.music.data.model.HomeFeed
import com.lilybloom.music.data.model.HomeShelf
import com.lilybloom.music.data.model.KeyedMix
import com.lilybloom.music.data.model.LibraryPage
import com.lilybloom.music.data.model.LibraryState
import com.lilybloom.music.data.model.LikeStatus
import com.lilybloom.music.data.model.MoodGenreSection
import com.lilybloom.music.data.model.playlistMoves
import com.lilybloom.music.data.model.PlaylistPrivacy
import com.lilybloom.music.data.model.SearchFilter
import com.lilybloom.music.data.model.SearchResult
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.SongMenu
import com.lilybloom.music.data.model.UserPlaylist
import com.lilybloom.music.data.model.VersionTimeMap
import com.lilybloom.music.data.model.WatchTarget
import com.lilybloom.music.data.sources.TrackMatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject

/** Suspend API over Innertube. */
object YtMusicRepository {

    internal const val TAG = "LilyBloom Music"
    private val moodGenreShelfCache = BoundedTtlCache<String, List<HomeShelf>>(64)
    private val audioVersionCache = BoundedTtlCache<String, Song>(256)

    /** Official replacement videos only; search/resolve never widen this. */
    private val videoVersionCache = BoundedTtlCache<String, Song>(256)

    /** Original video rows by audio counterpart id, OMV or not. */
    internal val originalVideoRows = BoundedTtlCache<String, Song>(256)

    /** Negative answers, partitioned by session so a sign-in retries at once. */
    internal val missingAudioVersions = BoundedTtlCache<String, VersionLookupMiss>(256)
    internal val missingVideoVersions = BoundedTtlCache<String, VersionLookupMiss>(256)

    internal val versionTimeMaps =
        BoundedTtlCache<Pair<String, String>, VersionTimeMap>(128)

    /** Original row and counterpart id for a resolved pair; survives Activity recreation. */
    internal val versionPairs = BoundedTtlCache<String, Pair<Song, String>>(128)

    /** Version lookups in flight, so switch, service and prefetch share one. */
    private val audioVersionFlight = SingleFlight<String, Song>()
    private val videoVersionFlight = SingleFlight<String, Song?>()

    internal const val VERSION_CACHE_TTL_MS = 12 * 60 * 60_000L
    internal const val MOOD_CACHE_TTL_MS = 60 * 60_000L


    fun cachedAudioVersion(videoId: String): Song? = audioVersionCache.get(videoId)
    fun cachedVideoVersion(videoId: String): Song? =
        videoVersionCache.get(videoId)?.takeIf { it.isOfficialMusicVideo }

    /** The video row [audioId] was converted from, even if not OMV. */
    fun originalVideoRow(audioId: String): Song? =
        originalVideoRows.get(audioId)?.takeIf { it.isVideo }

    /** True only while a completed lookup's negative answer is still fresh. */
    fun isVideoVersionMissing(videoId: String): Boolean =
        missingVideoVersions.get(missKey(videoId)) != null

    /** The pair recorded for either side, as original row to counterpart id. */
    fun versionPairFor(videoId: String): Pair<Song, String>? = versionPairs.get(videoId)


    /** Records the audio row chosen for [videoId] by a caller that did not find it through. */
    fun rememberAudioVersion(videoId: String, audio: Song) {
        missingAudioVersions.remove(missKey(videoId))
        audioVersionCache.put(videoId, audio, VERSION_CACHE_TTL_MS)
    }

    /** Switching [audioId] back to video returns to [video], the row it was converted from. */
    fun rememberVideoVersion(audioId: String, video: Song) {
        if (!video.isVideo || video.videoId == audioId) return
        missingVideoVersions.remove(missKey(audioId))
        // Original row always round-trips; only OMV joins the
        // official replacement cache that resolve/search read.
        originalVideoRows.put(audioId, video, VERSION_CACHE_TTL_MS)
        if (video.isOfficialMusicVideo) {
            videoVersionCache.put(audioId, video, VERSION_CACHE_TTL_MS)
        }
        rememberPair(video, audioId)
    }

    /** How a position in [fromId] maps into [toId]. */
    fun versionTimeMap(fromId: String, toId: String): VersionTimeMap? =
        versionTimeMaps.get(fromId to toId)

    /** The core personalised feed. */
    suspend fun home(chipParams: String? = null): Result<HomeFeed> =
        call(if (chipParams == null) "home" else "home:chip") {
            val home = Innertube.browse("FEmusic_home", chipParams)
            HomeFeed(
                shelves = InnertubeParser.parseHome(home),
                continuation = InnertubeParser.continuationToken(home),
                chips = InnertubeParser.parseHomeChips(home),
            )
        }

    /** Recently played is rendered independently, at the top of the Play page. */
    suspend fun homeRecentlyPlayed(): Result<HomeShelf?> = call("home:recent") { recentlyPlayed() }

    /** Extra Play shelves are independently fetchable so each can appear as soon as it arrives. */
    suspend fun homeSupplement(browseId: String): Result<List<HomeShelf>> = call("home:$browseId") {
        shelvesOf(browseId)
    }

    val HOME_SUPPLEMENT_BROWSE_IDS = listOf(
        "FEmusic_new_releases",
        "FEmusic_explore",
    )

    /** More Home shelves past [home]'s first page, following FEmusic_home's own continuation. */
    suspend fun moreHome(token: String): Result<HomeFeed> = call("home:more") {
        val response = Innertube.browseContinuation(token)
        HomeFeed(
            shelves = InnertubeParser.parseHomeContinuation(response),
            continuation = InnertubeParser.continuationToken(response),
        )
    }


    internal val historyLock = Mutex()

    /** Two requests for the history this close together are the same request. */
    internal const val HISTORY_SHARE_MS = 5_000L

    /** The account's listening history, in the order YouTube Music keeps it. */
    suspend fun history(): Result<List<Song>> = call("history") { fetchHistory() }

    /** Account listening history for the Recents feed. */
    suspend fun recents(): Result<List<Song>> = call("recents") {
        if (Innertube.cookie != null) {
            val history = runCatching { fetchHistory() }.getOrDefault(emptyList())
            if (history.isNotEmpty()) return@call history
        }
        emptyList()
    }

    /** Removes a track from the account's listening history via its feedback token. */
    suspend fun removeFromHistory(token: String): Result<Unit> = call("removeFromHistory") {
        Innertube.sendFeedback(token)
    }

    /** Invalidates the in-memory history cache so the next load fetches fresh data. */
    fun invalidateHistoryCache() {
        historyMemo = null
    }


    /** Steps 1 and 2 of [quickPicks], off a home feed already fetched. */
    internal fun quickPicksFromHome(shelves: List<HomeShelf>, excludeSongIds: Set<String>): List<Song> =
        quickPicksFromHomeShelves(shelves, excludeSongIds)

    /** Recommended discovery tracks for Quick Picks. */
    suspend fun quickPicks(
        excludeSongIds: Set<String> = emptySet(),
        shelves: List<HomeShelf>? = null,
    ): Result<List<Song>> = quickPicksImpl(excludeSongIds, shelves)

    const val RECENT_TITLE = "Recents"


    /** The server-defined mood and genre categories used by Explore. */
    suspend fun moodAndGenres(): Result<List<MoodGenreSection>> = call("moods-and-genres") {
        InnertubeParser.parseMoodAndGenres(Innertube.browse("FEmusic_moods_and_genres"))
    }

    /** The playlist shelves behind one mood/genre category. */
    suspend fun moodGenreShelves(browseId: String, params: String?): Result<List<HomeShelf>> {
        val key = "$browseId:${params.orEmpty()}"
        moodGenreShelfCache.get(key)?.let { return Result.success(it) }
        return call("mood-genre:$browseId") {
            InnertubeParser.parseHome(Innertube.browse(browseId, params))
        }.also { result -> result.getOrNull()?.let { moodGenreShelfCache.put(key, it, MOOD_CACHE_TTL_MS) } }
    }

    /** A category card borrows the first real cover from the playlists it opens. */
    suspend fun moodGenreArtwork(browseId: String, params: String?): Result<String?> =
        moodGenreShelves(browseId, params).map { shelves ->
            shelves.asSequence().flatMap { it.items.asSequence() }
                .mapNotNull(ShelfItem::thumbnailUrl)
                .firstOrNull()
        }

    /** One page of a search response, with the token for its next page if present. */
    data class SearchPage(
        val rows: List<SearchResult>,
        val continuation: String?,
    )

    /** Fetches only the first search page. */
    suspend fun searchPage(query: String, filter: SearchFilter, anonymous: Boolean = true): Result<SearchPage> =
        call("search:${filter.name}") {
            InnertubeParser.parseSearchPage(
                Innertube.search(query, filter.params, anonymous),
                includeVideos = filter == SearchFilter.VIDEOS,
            ).let { page ->
                SearchPage(page.rows.distinctBy { it.identityKey() }, page.continuation)
            }
        }

    /** Fetches the next page of a search only when the result list needs it. */
    suspend fun searchContinuation(token: String, filter: SearchFilter): Result<SearchPage> = call("search:continuation") {
        InnertubeParser.parseSearchPage(
            Innertube.searchContinuation(token),
            includeVideos = filter == SearchFilter.VIDEOS,
        ).let { page ->
            SearchPage(page.rows.distinctBy { it.identityKey() }, page.continuation)
        }
    }

    /** Compatibility helper for callers that need candidates but not a scrolling result screen. */
    suspend fun search(query: String, filter: SearchFilter): Result<List<SearchResult>> =
        searchPage(query, filter).map { it.rows }


    /** What YouTube Music would suggest completing [input] to. */
    suspend fun searchSuggestions(input: String): Result<List<String>> =
        call("suggest") {
            InnertubeParser.parseSearchSuggestions(Innertube.searchSuggestions(input))
        }

    /** Live media results for the typeahead phase: tracks. */
    suspend fun searchTypeahead(input: String): Result<SearchPage> =
        call("typeahead:$input") {
            val cards = InnertubeParser.parseSearchSuggestionEntities(Innertube.searchSuggestions(input))
                .distinctBy { it.identityKey() }
            if (cards.isNotEmpty()) return@call SearchPage(cards, continuation = null)
            InnertubeParser.parseSearchPage(
                Innertube.searchTypeahead(input),
                includeVideos = false,
            ).let { page ->
                SearchPage(page.rows.distinctBy { it.identityKey() }, page.continuation)
            }
        }


    /** The catalogue (audio-only) release of a music-video upload. */
    suspend fun resolveAudio(song: Song): Song {
        if (!song.isVideo) return song
        cachedAudioVersion(song.videoId)?.let { return it }
        if (missingAudioVersions.get(missKey(song.videoId)) != null) return song
        return audioVersionFlight.run(song.videoId) { resolveAudioUncached(song) }
    }


    /** The inverse of [resolveAudio]: finds the video/music-video version of an audio-only. */
    suspend fun resolveVideo(song: Song): Song? {
        if (song.isVideo) return null
        // Known original row first; only the search below is OMV-only.
        originalVideoRow(song.videoId)?.let { return it }
        cachedVideoVersion(song.videoId)?.let { return it }
        if (isVideoVersionMissing(song.videoId)) return null
        return videoVersionFlight.run(song.videoId) { resolveVideoUncached(song) }
    }


    /** Signed-in profile for the settings header. */
    suspend fun account(): Result<Account> = call("account") {
        InnertubeParser.parseAccount(Innertube.accountMenu())
            ?: error("No account details")
    }

    /** The channels this login can act as — its own, plus any brand channels. */
    suspend fun accountChannels(): Result<List<AccountChannel>> = call("channels") {
        val viaInnertube = runCatching {
            InnertubeParser.parseAccountChannels(Innertube.accountsList())
        }.onFailure { Log.w(TAG, "accounts_list unavailable: ${it.message}") }
            .getOrNull()
            .orEmpty()
        if (viaInnertube.isNotEmpty()) return@call viaInnertube
        InnertubeParser.parseAccountChannels(Innertube.accountSwitcher())
    }

    /** The whole library in one shot — requires a signed-in session. */
    suspend fun library(): Result<LibraryPage> = libraryImpl()

    /** Finishes syncing the liked collection into [LikeState]. */
    suspend fun syncLikedMusic(
        firstToken: String?,
        loadNext: suspend (String) -> SongPage? = { moreSongs(it).getOrNull() },
    ) {
        if (firstToken == null) return
        val seen = HashSet<String>()
        var next: String? = firstToken
        while (next != null && seen.add(next)) {
            val page = loadNext(next) ?: return
            LikeState.seedLiked(page.songs.mapTo(HashSet()) { it.videoId })
            next = page.continuation
        }
    }

    /** What YouTube Music would play on after [videoId]. */
    suspend fun radio(videoId: String, preferVideo: Boolean = false): Result<List<Song>> =
        call("radio:$videoId:$preferVideo") {
            InnertubeParser.parseWatchQueue(Innertube.next(videoId), preferVideo = preferVideo)
        }

    /** The page of the artist called exactly [name], or null when there is none. */
    suspend fun findArtistPageId(name: String): Result<String?> = call("artistByName:$name") {
        if (normalizedArtistName(name).isEmpty()) return@call null
        val filter = SearchFilter.ARTISTS
        InnertubeParser.parseSearchPage(Innertube.search(name, filter.params)).rows
            .filterIsInstance<SearchResult.Browse>()
            .map { it.item }
            .firstOrNull { it.type == BrowseType.ARTIST && isExactArtistMatch(it.title, name) }
            ?.browseId
    }

    /** The artist and album pages a track links out to. */
    suspend fun trackLinks(videoId: String): Result<Song> = call("links:$videoId") {
        InnertubeParser.parseWatchQueue(Innertube.next(videoId))
            .firstOrNull { it.videoId == videoId }
            ?: error("no watch entry for $videoId")
    }

    /** One page of a browse feed's tracks, and the token for the page after it. */
    data class SongPage(
        val songs: List<Song>,
        val continuation: String?,
        val suggested: List<Song> = emptyList(),
        /** Whether the release this page describes is in the library. */
        val library: LibraryState? = null,
        /** Whether this page's playlist is one the account made rather than one it saved. */
        val owned: Boolean? = null,
        /** What the page calls itself — only needed by callers that opened it with nothing but a. */
        val header: InnertubeParser.BrowseHeader? = null,
        /** The editorial blurb YouTube Music writes for the release, when it has one. */
        val description: String? = null,
    )

    /** The first page of an album/playlist's tracks, and nothing more. */
    suspend fun browseSongs(browseId: String): Result<SongPage> = call("browse:$browseId") {
        val response = Innertube.browse(browseId)
        val page = if (browseId.startsWith("MPREb")) {
            albumPageOf(response)
        } else {
            pageOf(response)
        }
        if (!browseId.startsWith("VL")) page
        else page.copy(owned = InnertubeParser.parsePlaylistOwned(response))
    }


    /** The page [SongPage.continuation] points at. */
    suspend fun moreSongs(token: String): Result<SongPage> = call("browse:more") {
        pageOf(Innertube.browseContinuation(token), showByToken.get(token))
    }

    /** The podcast each continuation token pages through — see [InnertubeParser.podcastShow]. */
    internal val showByToken = BoundedTtlCache<String, String>(128)

    /** Whether [browseId] is a playlist the account made. */
    suspend fun playlistOwned(browseId: String): Result<Boolean?> = call("owner:$browseId") {
        InnertubeParser.parsePlaylistOwned(Innertube.browse(browseId))
    }


    /** The complete track listing behind an album or playlist browse id. */
    suspend fun allSongs(browseId: String): Result<List<Song>> = call("all:$browseId") {
        songsPaged(browseId).ifEmpty { error("No tracks here") }
    }


    const val MAX_PAGES = 10

    /** Liked Music: the `LM` auto-playlist, addressed as a playlist browse id. */
    const val LIKED_MUSIC = "VLLM"

    /** Songs explicitly added to the library — distinct from Liked Music. */
    internal const val LIBRARY_SONGS = "FEmusic_liked_videos"

    /** Saved and own playlists; also what the "add to playlist" picker lists. */
    private const val LIBRARY_PLAYLISTS = "FEmusic_liked_playlists"

    /** What the playlists shelf is called in a [LibraryPage]. */
    const val PLAYLISTS_SHELF = "Playlists"

    internal val LIBRARY_FEEDS = listOf(
        PLAYLISTS_SHELF to LIBRARY_PLAYLISTS,
        "Albums" to "FEmusic_liked_albums",
        "Artists" to "FEmusic_library_corpus_track_artists",
        "Subscriptions" to "FEmusic_library_corpus_artists",
        "Podcasts" to "FEmusic_library_non_music_audio_list",
    )

    /** The account's own state for one track — rating and library membership. */
    suspend fun songMenu(videoId: String): Result<SongMenu> = call("menu:$videoId") {
        InnertubeParser.parseSongMenu(Innertube.next(videoId), videoId)
            ?: error("no menu for $videoId")
    }

    suspend fun rate(videoId: String, status: LikeStatus): Result<Unit> =
        call("rate:$videoId") { Innertube.rate(videoId, status) }

    /** Adds or removes a track from the library; [token] says which. */
    suspend fun setLibraryStatus(token: String): Result<Unit> =
        call("library:feedback") { Innertube.sendFeedback(token) }

    /** Saves an album or playlist to the library, or removes it. */
    /** Whether the release at [browseId] is in the library. */
    suspend fun releaseLibraryState(browseId: String): Result<LibraryState?> =
        call("library-state:$browseId") { InnertubeParser.parseLibraryState(Innertube.browse(browseId)) }

    suspend fun setSaved(playlistId: String, saved: Boolean): Result<Unit> =
        call("library:$playlistId") { Innertube.ratePlaylist(playlistId, saved) }

    /** Subscribes to an artist's channel, or unsubscribes. */
    suspend fun setSubscribed(channelId: String, subscribed: Boolean): Result<Unit> =
        call("subscription:$channelId") { Innertube.setSubscribed(channelId, subscribed) }

    /** The playlists a track can be added to. */
    suspend fun userPlaylists(): Result<List<UserPlaylist>> = call("playlists") {
        InnertubeParser.parseUserPlaylists(libraryItemsPaged(LIBRARY_PLAYLISTS))
    }

    /** All playlists in user library (including Liked Music and saved playlists). */
    suspend fun libraryPlaylists(): Result<List<ShelfItem>> = call("libraryPlaylists") {
        InnertubeParser.parseLibraryItems(Innertube.browse(LIBRARY_PLAYLISTS))
    }

    /** Creates a playlist, optionally seeded with [videoIds]; returns its id. */
    suspend fun createPlaylist(
        title: String,
        privacy: PlaylistPrivacy,
        videoIds: List<String> = emptyList(),
    ): Result<String> = call("playlist:create") {
        Innertube.createPlaylist(title, privacy, videoIds = videoIds)
    }

    /** Adds tracks to a playlist. */
    suspend fun addToPlaylist(
        playlistId: String,
        videoIds: List<String>,
    ): Result<Map<String, String>> =
        call("playlist:add") { Innertube.addToPlaylist(playlistId, videoIds) }

    /** [entries] are (setVideoId, videoId) pairs — see [Song.setVideoId]. */
    suspend fun removeFromPlaylist(
        playlistId: String,
        entries: List<Pair<String, String>>,
    ): Result<Unit> = call("playlist:remove") {
        Innertube.removeFromPlaylist(playlistId, entries)
    }

    /** A playlist's entries in their current order, every page of them, for rearranging. */
    suspend fun playlistEntries(browseId: String): Result<List<Song>> = call("entries:$browseId") {
        val out = LinkedHashMap<String, Song>()
        var response = Innertube.browse(browseId)
        var page = 1
        while (true) {
            val shelf = InnertubeParser.parsePlaylistShelf(response) ?: break
            shelf.songs.forEach { song ->
                val setVideoId = song.setVideoId ?: error("playlist entry without an id")
                out.putIfAbsent(setVideoId, song)
            }
            val token = shelf.continuation ?: break
            if (page++ >= MAX_PAGES) error("playlist too long to reorder")
            response = Innertube.browseContinuation(token)
        }
        out.values.toList()
    }

    /** Rearranges a playlist from [current] to [target], both its entries' set-video-ids. */
    suspend fun reorderPlaylist(
        playlistId: String,
        current: List<String>,
        target: List<String>,
    ): Result<Unit> = call("playlist:reorder") {
        playlistMoves(current, target).chunked(MOVE_BATCH).forEach { batch ->
            Innertube.movePlaylistItems(playlistId, batch)
        }
    }

    private const val MOVE_BATCH = 50

    suspend fun renamePlaylist(playlistId: String, title: String): Result<Unit> =
        call("playlist:rename") { Innertube.renamePlaylist(playlistId, title) }

    suspend fun deletePlaylist(playlistId: String): Result<Unit> =
        call("playlist:delete") { Innertube.deletePlaylist(playlistId) }

    /** Artist page. */
    suspend fun artistPage(browseId: String): Result<ArtistPage> = artistPageImpl(browseId)

    /** The artist's landing page alone — one request. */
    suspend fun artistLanding(browseId: String): Result<ArtistPage> = call("artistLanding:$browseId") {
        InnertubeParser.parseArtistPage(Innertube.browse(browseId))
    }

    /** The queue a watch target starts — a mix, a playlist radio. */
    suspend fun watchQueue(target: WatchTarget): Result<List<Song>> = call("watch:${target.playlistId}") {
        InnertubeParser.parseWatchQueue(
            Innertube.nextPlaylist(target.playlistId, target.videoId, target.params),
        ).filterNot { it.isVideo }
    }

    /** A playlist's tracks as a watch queue, each one as audio where YouTube can say what the. */
    suspend fun playlistAsAudio(playlistId: String): Result<List<Song>> = call("watchAudio:$playlistId") {
        val response = Innertube.nextPlaylist(playlistId)
        val songs = InnertubeParser.parseWatchQueue(response, preferAudio = true)
        val (pairs, audioPairs) = InnertubeParser.watchQueuePairs(response)
        Log.d(TAG, "watchAudio $playlistId rows=${songs.size} pairs=$pairs audioPairs=$audioPairs videosLeft=${songs.count { it.isVideo }}")
        songs
    }

    /** The cards of the signed-in "Mixed for you" page. */
    suspend fun mixedForYou(): Result<List<ShelfItem>> = call("mixedForYou") {
        if (Innertube.cookie == null) return@call emptyList()
        InnertubeParser.parseTwoRowItemsDeep(Innertube.browse("FEmusic_mixed_for_you"))
    }

    /** [mixedForYou], each card beside its English title. */
    suspend fun mixedForYouKeyed(): Result<List<KeyedMix>> = mixedForYouKeyedImpl()

    /** Listening history for a caller that can live with it being a minute or two old. */
    suspend fun recentHistory(): Result<List<Song>> = call("history:recent") {
        if (Innertube.cookie == null) return@call emptyList()
        val memo = historyMemo
        if (memo != null && memo.cookie == Innertube.cookie &&
            System.currentTimeMillis() - memo.at < HISTORY_MEMO_MS
        ) {
            memo.songs
        } else {
            fetchHistory()
        }
    }


    @Volatile
    internal var historyMemo: HistoryMemo? = null

    private const val HISTORY_MEMO_MS = 120_000L

}
