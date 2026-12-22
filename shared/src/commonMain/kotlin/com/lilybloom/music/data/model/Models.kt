package com.lilybloom.music.data.model

/** Tier of an item in the playback queue. */
enum class QueueTier {
    /** Explicitly queued by user ("Play Next", "Add to Queue", or preserved user queue). */
    USER_QUEUE,
    /** Part of the active Album, Playlist, or Artist collection context. */
    CONTEXT,
    /** Dynamically generated radio recommendations appended when context/user queue ends. */
    AUTOPLAY,
}

/** Identity of one occurrence in a live queue, independent of its timeline index. */
data class QueueEntryIdentity(
    val mediaId: String,
    val queueEntryId: String?,
    /** Zero-based occurrence among entries with the same media and queue-entry ids. */
    val occurrence: Int,
)

/** One credited artist, as YouTube Music itself states them. */
data class ArtistRef(
    val name: String,
    val browseId: String? = null,
)

/** A playable YouTube Music track. */
data class Song(
    val videoId: String,
    val title: String,
    val artist: String,
    val thumbnailUrl: String?,
    val durationText: String? = null,
    /** Browse ids lifted from the row, used by the long-press actions. */
    val artistId: String? = null,
    /** Every credited artist, each with their own channel, where the row said so. [artistId] is the
     * lead's and nothing else, which is why a collaboration could only ever be opened at its first
     * name. */
    val artists: List<ArtistRef> = emptyList(),
    val albumId: String? = null,
    /** Names the album page header, which [albumId] alone can't. */
    val albumName: String? = null,
    /** A music-video upload rather than the catalogue track. */
    val isVideo: Boolean = false,
    /** True for a video upload and for its manually selected catalogue match. The latter remains
     * video-origin so playback policies such as AutoMix do not mistake a converted video for a
     * normal music track. */
    val isVideoOrigin: Boolean = isVideo,
    /**
     * A podcast episode rather than music, by the type YouTube's own row
     * states. Replay leaves these off its charts and counts only their minutes.
     */
    val isPodcast: Boolean = false,
    /** This track's identity *within one playlist*, which is not its [videoId]: the same song added
     * twice is two entries with two set-video-ids, and removing one of them is only expressible in
     * those terms. */
    val setVideoId: String? = null,
    /** Which queue tier this track belongs to in the playback timeline. */
    val queueTier: QueueTier = QueueTier.CONTEXT,
    /** Unique, strictly immutable queue-entry identity assigned when this track enters the player's
     * queue in QueueCoordinator. Preserved across all stream transformations and persistence. */
    val queueEntryId: String? = null,
    /** The seed title of an explicitly started radio queue. Every item in that queue carries the
     * same value, so the player can keep naming the station across skips and queue edits without
     * holding UI-only session state. */
    val radioName: String? = null,
    /**
     * Explicit content or file URI for local device tracks or downloaded audio.
     */
    val localUri: String? = null,
    /** A premium rendition marker recorded by LilyBloom Music for its Downloads list. */
    val downloadFormat: String? = null,
    /** Real filesystem path backing [localUri], when MediaStore exposes one. Lets playback swap a
     * content:// row for a raw file:// path on formats that need it — see
     * [com.lilybloom.music.playback.toMediaItem]. */
    val localPath: String? = null,
    /** MediaStore timestamps used only to sort device and downloaded libraries. */
    val localDateAddedSeconds: Long? = null,
    val localDateModifiedSeconds: Long? = null,
    /** Track number within its album, from the file's own tags (`TRACK` in MediaStore,
     * `CD_TRACK_NUMBER` via retriever). Null when the tags don't say — remote catalogue rows never
     * carry one. */
    val trackNumber: Int? = null,
    /** What a non-YouTube source says it can serve this recording at, as one of `LOSSLESS`, `HIGH`
     * or `LOW` — null for every row that didn't come from one. */
    val sourceQuality: String? = null,
    /** Whether a `LOSSLESS` [sourceQuality] row said it was the hi-res tier (`HI_RES_LOSSLESS`,
     * `hires-96`, `24-bit`). Display only — the resolver ranks on [sourceQuality], where 16-bit
     * and 24-bit are one tier. */
    val sourceHiRes: Boolean = false,
    /** Explicit-content state from the catalogue; null when that source does not say. */
    val isExplicit: Boolean? = null,
    /** The page, collection, or feed section that put this track in the queue. This is deliberately
     * separate from [albumName]: a song can belong to an album while it was actually played from
     * Search, History, a playlist, or a recommendation shelf. */
    val playbackSource: String? = null,
    /** Where tapping [playbackSource] should return in the app. */
    val playbackSourceType: PlaybackSourceType? = null,
    /** Browse id for an album, playlist, or other source page. */
    val playbackSourceId: String? = null,
    /** Feedback token extracted from the watch-queue row's menu — used to remove this entry from
     * the account's listening history on YouTube Music. Null on non-history rows (e.g. search
     * results, library). */
    val feedbackToken: String? = null,
) {
    /** Legacy derived property: true if and only if [queueTier] is [QueueTier.AUTOPLAY]. */
    val fromAutoplay: Boolean get() = queueTier == QueueTier.AUTOPLAY

    /** Backward-compatibility constructor for callers passing legacy [fromAutoplay]. */
    constructor(
        videoId: String,
        title: String,
        artist: String,
        thumbnailUrl: String?,
        durationText: String? = null,
        artistId: String? = null,
        artists: List<ArtistRef> = emptyList(),
        albumId: String? = null,
        albumName: String? = null,
        isVideo: Boolean = false,
        isVideoOrigin: Boolean = isVideo,
        setVideoId: String? = null,
        fromAutoplay: Boolean,
        radioName: String? = null,
        localUri: String? = null,
        downloadFormat: String? = null,
        localPath: String? = null,
        localDateAddedSeconds: Long? = null,
        localDateModifiedSeconds: Long? = null,
        trackNumber: Int? = null,
        sourceQuality: String? = null,
        isExplicit: Boolean? = null,
        playbackSource: String? = null,
        playbackSourceType: PlaybackSourceType? = null,
        playbackSourceId: String? = null,
    ) : this(
        videoId = videoId,
        title = title,
        artist = artist,
        thumbnailUrl = thumbnailUrl,
        durationText = durationText,
        artistId = artistId,
        artists = artists,
        albumId = albumId,
        albumName = albumName,
        isVideo = isVideo,
        isVideoOrigin = isVideoOrigin,
        setVideoId = setVideoId,
        queueTier = if (fromAutoplay) QueueTier.AUTOPLAY else QueueTier.CONTEXT,
        queueEntryId = null,
        radioName = radioName,
        localUri = localUri,
        downloadFormat = downloadFormat,
        localPath = localPath,
        localDateAddedSeconds = localDateAddedSeconds,
        localDateModifiedSeconds = localDateModifiedSeconds,
        trackNumber = trackNumber,
        sourceQuality = sourceQuality,
        isExplicit = isExplicit,
        playbackSource = playbackSource,
        playbackSourceType = playbackSourceType,
        playbackSourceId = playbackSourceId,
    )
}

/** Artwork at a given pixel size. YouTube serves every size from one URL via a `w<n>-h<n>` hint, so
 * the size an image is fetched at is the caller's to choose, and worth choosing in both
 * directions. */
fun Song.artworkAt(px: Int): String? {
    // A video row's signed thumbnail URL (sqp/rs query) expires and then every wide thumbnail in a
    // list loads as an empty box, while the square song covers beside it still show.
    if (isVideo && YOUTUBE_VIDEO_ID.matches(videoId)) {
        val rendition = if (px >= 480) "maxresdefault" else "hqdefault"
        return "https://i.ytimg.com/vi/$videoId/$rendition.jpg"
    }
    return thumbnailUrl.artworkAt(px)
}

private val YOUTUBE_VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")

/** Whether a row is the track the player is on, for the now-playing highlight. Title and credit,
 * matched exactly, and nothing else. */
fun Song.isSameTrackAs(other: Song?): Boolean {
    other ?: return false
    return title == other.title && artist == other.artist
}

/** Which rows of one list get the now-playing highlight: the row that was played, not every row
 * that shares its name. */
fun playingRowMatcher(rows: List<Song>, current: Song?): (Song) -> Boolean {
    current ?: return { false }
    val sameId = rows.filter { it.videoId == current.videoId }
    if (sameId.isNotEmpty()) {
        // A playlist holding the song twice: its slot says which one.
        val slot = current.setVideoId
        if (slot != null && sameId.any { it.setVideoId == slot }) {
            return { it.videoId == current.videoId && it.setVideoId == slot }
        }
        return { it.videoId == current.videoId }
    }
    val byName = rows.firstOrNull { it.isSameTrackAs(current) } ?: return { false }
    return { it == byName }
}

/** [Song.durationText] in milliseconds, or 0 when the row didn't state one. A row's duration is a
 * display string — YouTube sends `"3:45"`, not a number — and anything that has to *reason* about
 * the length rather than draw it needs it back as a quantity. */
fun Song.durationMillis(): Long = durationText.durationMillis()

/** As [Song.durationMillis], for a `M:SS` or `H:MM:SS` string on its own. */
fun String?.durationMillis(): Long {
    val parts = this?.trim()?.takeIf { it.isNotEmpty() }?.split(":") ?: return 0L
    val numbers = parts.map { it.trim().toLongOrNull() ?: return 0L }
    val seconds = when (numbers.size) {
        2 -> numbers[0] * 60 + numbers[1]
        3 -> numbers[0] * 3_600 + numbers[1] * 60 + numbers[2]
        else -> return 0L
    }
    return (seconds * 1_000).coerceAtLeast(0L)
}

/** As [Song.artworkAt], for artwork that isn't a track's. */
fun String?.artworkAt(px: Int): String? {
    if (this == null) return null
    // Apple artwork names its size in the last path segment (`.../image/thumb/.../300x300bb.jpg`),
    // and the stored copy is often the small catalogue one.
    if ("mzstatic.com/image/thumb/" in this) {
        val match = MZSTATIC_SIZE_REGEX.find(this)
        if (match != null) {
            val width = match.groupValues[1].toInt()
            val height = match.groupValues[2].toInt()
            val longest = maxOf(width, height)
            if (longest > 0) {
                val scaledWidth = (width.toLong() * px / longest).toInt().coerceAtLeast(1)
                val scaledHeight = (height.toLong() * px / longest).toInt().coerceAtLeast(1)
                return replaceRange(
                    match.range,
                    "/${scaledWidth}x${scaledHeight}${match.groupValues[3]}.${match.groupValues[4]}",
                )
            }
        }
        return this
    }
    // Spotify encodes the rendition in the image id itself (`ab67616d00001e02…` is the 64px copy,
    // `…00004851…` 300px, `…0000b273…` 640px), and catalogue rows routinely carry the small one.
    if (hostEndsWith("scdn.co")) {
        val match = SPOTIFY_ART_REGEX.find(this)
        if (match != null) {
            val code = when {
                px >= 480 -> "0000b273"
                px >= 200 -> "00004851"
                else -> "00001e02"
            }
            return replaceRange(match.range, "ab67616d$code")
        }
        return this
    }
    // Deezer and Tidal name the size as a `500x500` path segment. The stored copy is whatever the
    // catalogue listed, often below the rung a card or header draws, so it was upscaled and soft.
    // Aspect is kept the way the Apple branch keeps it.
    if (hostEndsWith("dzcdn.net") || hostEndsWith("tidal.com")) {
        val match = SEGMENT_SIZE_REGEX.find(this)
        if (match != null) {
            val width = match.groupValues[1].toInt()
            val height = match.groupValues[2].toInt()
            val longest = maxOf(width, height)
            if (longest > 0) {
                val scaledWidth = (width.toLong() * px / longest).toInt().coerceAtLeast(1)
                val scaledHeight = (height.toLong() * px / longest).toInt().coerceAtLeast(1)
                return replaceRange(match.range, "/${scaledWidth}x${scaledHeight}")
            }
        }
        return this
    }
    val sized = this.replace(SIZE_HINT, "w$px-h$px")
    return when {
        isGoogleImageHost(this) -> sized.replace(PARAM_SIZE_HINT, "=s$px")
        isYouTubeThumbnailHost(this) -> upgradeYouTubeThumbnail(sized, px)
        else -> sized
    }
}

private val MZSTATIC_SIZE_REGEX = Regex("""/(\d+)x(\d+)([a-zA-Z][a-zA-Z0-9-]*)\.(jpg|jpeg|png|webp)(?=$|[?#])""")

/** Spotify album art: family `ab67616d` plus the 8-hex-digit size code. */
private val SPOTIFY_ART_REGEX = Regex("""ab67616d[0-9a-fA-F]{8}""")

/** A `500x500` size segment in the path, as Deezer and Tidal write it. */
private val SEGMENT_SIZE_REGEX = Regex("""/(\d+)x(\d+)(?=[/.?#]|$)""")

/** Whether this URL's host is [domain] or a subdomain of it. */
private fun String.hostEndsWith(domain: String): Boolean {
    val host = substringAfter("://", "")
        .ifEmpty { substringAfter("//", "") }
        .substringBefore('/')
        .substringBefore(':')
        .substringBefore('?')
        .lowercase()
    return host == domain || host.endsWith(".$domain")
}

private fun isGoogleImageHost(url: String): Boolean {
    val host = url.substringAfter("://", "")
        .ifEmpty { url.substringAfter("//", "") }
        .substringBefore('/')
        .substringBefore(':')
        .substringBefore('?')
        .lowercase()
    return host == "ggpht.com" || host.endsWith(".ggpht.com") ||
        host == "googleusercontent.com" || host.endsWith(".googleusercontent.com")
}

internal fun isYouTubeThumbnailHost(url: String): Boolean {
    val host = url.substringAfter("://", "")
        .ifEmpty { url.substringAfter("//", "") }
        .substringBefore('/')
        .substringBefore(':')
        .substringBefore('?')
        .lowercase()
    return host == "i.ytimg.com" || host.endsWith(".ytimg.com") ||
        host == "img.youtube.com" || host.endsWith(".youtube.com")
}

/** YouTube's thumbnail renditions, smallest to largest. Every video has `hqdefault`. */
private val YT_THUMB_NAME_REGEX = Regex("/(default|mqdefault|hqdefault|sddefault|hq720|maxresdefault)\\.([a-zA-Z0-9]+)")

/** The renditions an old or low-resolution upload doesn't have: each answers 404 for it. */
private val YT_UPGRADED_RENDITIONS = setOf("sddefault", "hq720", "maxresdefault")

internal fun upgradeYouTubeThumbnail(url: String, px: Int): String {
    val match = YT_THUMB_NAME_REGEX.find(url) ?: return url
    val current = match.groupValues[1]
    val target = when {
        px >= 480 -> "maxresdefault"
        px >= 240 -> "sddefault"
        // A row keeps the small copy it came with, but an upgraded URL — one
        // read back off the lock screen's artwork, say — comes back down to
        // the one every video has, rather than a list row loading a 1280px
        // cover, or nothing, where the video has no such size.
        current in YT_UPGRADED_RENDITIONS -> "hqdefault"
        else -> return url
    }
    return if (target == current) url else withRendition(url, match, target)
}

/** The copy every YouTube video has, for a thumbnail [artworkAt] asked a larger rendition of; null
 * when [url] is no such thumbnail. */
fun youTubeThumbnailFallback(url: String): String? {
    if (!isYouTubeThumbnailHost(url)) return null
    val match = YT_THUMB_NAME_REGEX.find(url) ?: return null
    if (match.groupValues[1] !in YT_UPGRADED_RENDITIONS) return null
    return withRendition(url, match, "hqdefault")
}

/**
 * [url] naming [rendition] instead. The query (`sqp=…&rs=…`) is dropped: it
 * signs the rendition it came with, and the bare path serves any of them.
 */
private fun withRendition(url: String, match: MatchResult, rendition: String): String =
    (url.substring(0, match.range.first) + "/$rendition.${match.groupValues[2]}" + url.substring(match.range.last + 1))
        .substringBefore('?')

private val SIZE_HINT = Regex("""w\d+-h\d+""")
private val PARAM_SIZE_HINT = Regex("""=s\d+""")

/** Artwork for a list row. The square sleeve is 52dp, but a music-video row draws 16:9 at about
 * 92dp wide and the search hero row 72dp, so on a 3x screen the widest row asks for roughly 280px. */
const val ROW_ART_PX = 320

/** Artwork for an avatar or channel face: at most 72dp drawn, so about 216px on a 3x screen, and
 * most are drawn at 28-52dp. */
const val AVATAR_ART_PX = 192

/** Artwork for a shelf card: 150dp wide, so about 450px at 3x. */
const val CARD_ART_PX = 480

/** Artwork for a page header, drawn near enough full width: about 360dp, so roughly 1080px on a 3x
 * screen. The old 720px rung was upscaled by half again there. */
const val HEADER_ART_PX = 1080

/** Artwork handed to the media session — the lock screen, the notification, Android Auto. Generous
 * because those surfaces draw it large and take one copy: unlike a list row, nothing goes back for
 * a better one later. */
const val NOTIFICATION_ART_PX = 720

/** Artwork for the full player — the sleeve and the full-bleed banner both, and the largest rung on
 * the ladder. */
const val PLAYER_ART_PX = 1200

/** Artwork for a poster or share card sleeve, drawn up to about 900px wide inside a 1080px-wide
 * export. */
const val POSTER_ART_PX = 960

/** Memory-cache namespace shared by the player and same-resolution widgets. */
const val PLAYER_ART_MEMORY_CACHE_KEY_EXTRA = "lilybloom_player_art_px"

/** The smallest rung of the artwork ladder that still covers [drawnPx] drawn pixels, so a surface
 * fetches the size it draws and no more. */
fun artworkRungFor(drawnPx: Int): Int = when {
    drawnPx <= AVATAR_ART_PX -> AVATAR_ART_PX
    drawnPx <= ROW_ART_PX -> ROW_ART_PX
    drawnPx <= CARD_ART_PX -> CARD_ART_PX
    drawnPx <= NOTIFICATION_ART_PX -> NOTIFICATION_ART_PX
    drawnPx <= HEADER_ART_PX -> HEADER_ART_PX
    else -> PLAYER_ART_PX
}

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

/** A card in a home-feed carousel: either a track (videoId) or an album/playlist (browseId). */
data class ShelfItem(
    val title: String,
    val subtitle: String,
    val thumbnailUrl: String?,
    val videoId: String?,
    val browseId: String?,
    /**
     * A music-video upload rather than a catalogue track: widescreen art, and a
     * picture the player can show. Drawn as a 16:9 card, as the web player does.
     */
    val isVideo: Boolean = false,
)

/** A "Mixed for you" card and its English title, which is what says what kind of mix it is whatever
 * language [item] is shown in — see [com.lilybloom.music.data.YtMusicRepository.mixedForYouKeyed]. */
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

/** One identity the signed-in session can act as: the Google account's own channel, plus any brand
 * channel it owns. */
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

/** The layout a shelf of [items] gets, as the web player decides it: rows when YouTube itself
 * listed tracks as rows (or the shelf is Listen again, which the web player shows that way),
 * widescreen cards when most of it is videos. */
fun shelfLayoutFor(title: String, items: List<ShelfItem>, fromList: Boolean): ShelfLayout {
    if (items.isEmpty()) return ShelfLayout.CARDS
    val first = items.first()
    if (fromList && first.videoId != null) return ShelfLayout.LIST
    if (title.trim().equals("Listen again", ignoreCase = true)) return ShelfLayout.LIST
    if (items.count { it.isVideo } * 2 > items.size) return ShelfLayout.VIDEO
    return ShelfLayout.CARDS
}

/** These shelves minus any that mostly repeat one already on the page, or one earlier in this
 * batch. */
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

/** Share of the smaller shelf's items both must hold for one to count as a repeat of the other. */
private const val REPEAT_SHELF_SHARE = 0.6

private fun HomeShelf.browseKeys(): Set<String> = items.mapNotNullTo(HashSet()) { it.browseId }

/** A page of the Home feed, plus the token for the next one — null once exhausted. */
data class HomeFeed(
    val shelves: List<HomeShelf>,
    val continuation: String?,
    /** The mood chips across the top of YouTube Music's Home; only the first page has them. */
    val chips: List<HomeChip> = emptyList(),
)

/** One of the chips across the top of YouTube Music's Home: Energize, Workout, Relax, Podcasts and
 * the rest. They're the server's own, named in the listener's language. [params] asks FEmusic_home
 * for that chip's feed. */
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
    /** YouTube Music's own stripe colour for the button, as ARGB; null when the button carries none. */
    val stripeColor: Long? = null,
)

/** The signed-in library, as YouTube Music splits it: the auto-generated Liked Music playlist, the
 * tracks explicitly added to the library, and a shelf per saved collection (playlists, albums,
 * artists, subscriptions, podcasts). */
data class LibraryPage(
    val likedSongs: List<Song>,
    val librarySongs: List<Song>,
    val shelves: List<HomeShelf>,
    /** The continuation token behind [likedSongs]' first page, when Liked Music has more tracks
     * than that one page held. */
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
    /** Tracks YouTube offers to round out a playlist but that were never added — see
     * [com.lilybloom.music.data.innertube.InnertubeParser.parsePlaylistShelf]. */
    val suggestedSongs: List<Song> = emptyList(),
    /** Whether this release can be saved to the library and whether it already is — null when the
     * page doesn't offer it at all. Only ever set for an album or playlist fetched with a session;
     * see [LibraryState]. */
    val library: LibraryState? = null,
    /** The editorial blurb YouTube Music writes for a release or an artist — absent for most
     * playlists, which is also why the "About" section only ever shows for an album or an artist
     * page. */
    val description: String? = null,
    /** "1.2M subscribers" off an artist page's header — see [ArtistPage.subscriberCountText]. */
    val subscriberCountText: String? = null,
    /** "3.4M monthly listeners" off an artist page's header. */
    val monthlyListenerCount: String? = null,
    /** Whether this artist's channel can be subscribed to and whether it already is — null when the
     * page doesn't offer it. Only ever set for an artist page fetched with a session; see
     * [SubscriptionState]. */
    val subscription: SubscriptionState? = null,
)

/** Whether an album or playlist is in the library, and the id that changes that. */
data class LibraryState(
    val playlistId: String,
    val saved: Boolean,
)

/** Whether an artist's channel is subscribed to, and the channel that changes. An artist page is a
 * channel page underneath, and subscribing is the YouTube verb rather than a Music one: it takes
 * the `UC…` channel id, which is also the page's own browse id. */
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

/** A track's thumbs rating on the signed-in account. [INDIFFERENT] is YouTube's own word for
 * "neither", and is a real state rather than the absence of one — clearing a like is a request in
 * its own right (`like/removelike`), not the omission of one. */
enum class LikeStatus { LIKE, DISLIKE, INDIFFERENT }

/** Who can see a playlist. YouTube's own three values, sent verbatim. */
enum class PlaylistPrivacy(val label: String, val apiValue: String) {
    PRIVATE("Private", "PRIVATE"),
    UNLISTED("Unlisted", "UNLISTED"),
    PUBLIC("Public", "PUBLIC"),
}

/** One of the account's own playlists, as the picker lists them. [playlistId] is the raw id (no
 * `VL`), because that is what the edit endpoint takes; [browseId] is the same playlist addressed
 * as a page. */
data class UserPlaylist(
    val playlistId: String,
    val title: String,
    val subtitle: String,
    val thumbnailUrl: String?,
) {
    val browseId: String get() = "VL$playlistId"
}

/** The per-track state that only YouTube can answer: its rating, and whether it is in the library. */
data class SongMenu(
    /** The rating YouTube states on this row, or null when the row states none — which is common,
     * and is *not* the same as INDIFFERENT. */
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
