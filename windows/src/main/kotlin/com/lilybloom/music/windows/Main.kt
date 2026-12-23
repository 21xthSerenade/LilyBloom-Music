package com.lilybloom.music.windows

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.innertube.StreamResolver
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricsRepository
import com.lilybloom.music.data.model.Account
import com.lilybloom.music.data.model.ArtistPage
import com.lilybloom.music.data.model.BrowseItem
import com.lilybloom.music.data.model.BrowseType
import com.lilybloom.music.data.model.HomeChip
import com.lilybloom.music.data.model.HomeFeed
import com.lilybloom.music.data.model.HomeShelf
import com.lilybloom.music.data.model.LibraryPage
import com.lilybloom.music.data.model.LikeStatus
import com.lilybloom.music.data.model.MoodGenre
import com.lilybloom.music.data.model.MoodGenreSection
import com.lilybloom.music.data.model.SearchFilter
import com.lilybloom.music.data.model.SearchResult
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.model.ShelfLayout
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.UiState
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.model.durationMillis
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.prefs.Preferences
import javax.swing.JFileChooser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val LilyTeal = Color(0xFF39C5BB)
private val LilyPurple = Color(0xFF7C4DFF)
private val PageGutter = 32.dp
private val MobileGutter = 16.dp
private val ShelfCardWidth = 150.dp
private val ShelfCardShape = RoundedCornerShape(24.dp)
private val HeroShape = RoundedCornerShape(32.dp)
private val ChipShape = RoundedCornerShape(999.dp)
private val RowArtShape = RoundedCornerShape(8.dp)
private val CompactRowArtShape = RoundedCornerShape(18.dp)
private val LibraryCardShape = RoundedCornerShape(24.dp)
private val GlassTint = Color(0xFF121212)
private const val GlassSurfaceOpacity = 0.4f

private enum class Destination(val label: String, val icon: ImageVector) {
    Home("Home", Icons.Filled.Home),
    Explore("Explore", Icons.Filled.Explore),
    Search("Search", Icons.Filled.Search),
    Library("Library", Icons.Filled.LibraryMusic),
    NowPlaying("Now playing", Icons.Filled.GraphicEq),
    Settings("Settings", Icons.Filled.Settings),
}

private data class QueueTrack(
    val id: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val artworkUrl: String? = null,
    val durationMs: Long = 0,
    val videoId: String? = null,
    val localPath: String? = null,
    val isVideo: Boolean = false,
)

private data class DetailState(
    val browseId: String,
    val title: String,
    val subtitle: String,
    val artworkUrl: String?,
    val type: BrowseType = BrowseType.OTHER,
    val songs: List<Song> = emptyList(),
    val shelves: List<HomeShelf> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null,
)

private fun Song.toQueueTrack() = QueueTrack(
    id = "yt:$videoId",
    title = title,
    artist = artist,
    album = albumName.orEmpty(),
    artworkUrl = artworkAt(720),
    durationMs = durationMillis(),
    videoId = videoId,
    isVideo = isVideo,
)

private fun LocalTrack.toQueueTrack() = QueueTrack(
    id = "local:$path",
    title = title,
    artist = artist.ifBlank { "Local Music" },
    album = album,
    durationMs = durationMs,
    localPath = path,
)

private fun ShelfItem.toSong() = Song(
    videoId = videoId.orEmpty(),
    title = title,
    artist = subtitle,
    thumbnailUrl = thumbnailUrl,
    isVideo = isVideo,
)

private object CoverCache {
    private const val MaxImages = 80
    private val cache = object : LinkedHashMap<String, ImageBitmap>(MaxImages, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>) =
            size > MaxImages
    }
    private val client: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(8))
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build()

    suspend fun load(url: String): ImageBitmap? = withContext(Dispatchers.IO) {
        synchronized(cache) { cache[url] }?.let { return@withContext it }
        runCatching {
            val request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(15))
                .header("User-Agent", "LilyBloom Music")
                .GET()
                .build()
            val response = client.send(request, HttpResponse.BodyHandlers.ofInputStream())
            if (response.statusCode() !in 200..299) return@runCatching null
            val bitmap = response.body().use { loadImageBitmap(it) }
            synchronized(cache) { cache[url] = bitmap }
            bitmap
        }.getOrNull()
    }
}

@Composable
private fun rememberCover(url: String?): ImageBitmap? {
    val state = produceState<ImageBitmap?>(initialValue = null, url) {
        value = url?.takeIf { it.isNotBlank() }?.let { CoverCache.load(it) }
    }
    return state.value
}

@Composable
private fun CoverImage(
    url: String?,
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RowArtShape,
    circle: Boolean = false,
) {
    val bitmap = rememberCover(url)
    Box(
        modifier = modifier
            .clip(if (circle) CircleShape else shape)
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                Icons.Filled.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

/** Desktop form of mobile liquid glass: one shared blurred backdrop, tint, rim and highlight. */
private fun Modifier.liquidGlassSurface(
    shape: RoundedCornerShape,
    enabled: Boolean,
    fallback: Color = Color(0xFF121212),
): Modifier {
    if (!enabled) {
        return clip(shape)
            .background(fallback, shape)
            .border(0.5.dp, Color.White.copy(alpha = 0.10f), shape)
    }
    val rim = Brush.verticalGradient(
        listOf(
            Color.White.copy(alpha = 0.38f),
            Color.White.copy(alpha = 0.10f),
            Color.Black.copy(alpha = 0.22f),
        ),
    )
    return shadow(14.dp, shape, clip = false)
        .clip(shape)
        .background(GlassTint.copy(alpha = GlassSurfaceOpacity), shape)
        .drawWithContent {
            drawContent()
            drawLine(
                color = Color.White.copy(alpha = 0.18f),
                start = Offset(size.width * 0.08f, 1f),
                end = Offset(size.width * 0.92f, 1f),
                strokeWidth = 1f,
            )
        }
        .border(0.5.dp, rim, shape)
}

fun main() = application {
    val windowState = rememberWindowState(size = DpSize(1280.dp, 800.dp))
    Window(
        onCloseRequest = ::exitApplication,
        state = windowState,
        title = "LilyBloom Music",
    ) {
        LilyBloomWindowsApp()
    }
}

@Composable
private fun LilyBloomWindowsApp() {
    val colors = darkColorScheme(
        primary = Color.White,
        onPrimary = Color.Black,
        secondary = LilyTeal,
        tertiary = LilyPurple,
        background = Color.Black,
        onBackground = Color.White,
        surface = Color.Black,
        onSurface = Color.White,
        surfaceVariant = Color(0xFF1C1C1E),
        onSurfaceVariant = Color(0xFF8E8E93),
        outline = Color(0xFF2C2C2E),
    )
    val typography = Typography(
        displayLarge = TextStyle(color = Color.White, fontWeight = FontWeight.W800, fontSize = 34.sp, letterSpacing = (-0.5).sp),
        headlineLarge = TextStyle(color = Color.White, fontWeight = FontWeight.W800, fontSize = 30.sp, letterSpacing = (-0.4).sp),
        headlineMedium = TextStyle(color = Color.White, fontWeight = FontWeight.W700, fontSize = 22.sp, letterSpacing = (-0.25).sp),
        titleLarge = TextStyle(color = Color.White, fontWeight = FontWeight.W700, fontSize = 20.sp, letterSpacing = (-0.2).sp),
        titleMedium = TextStyle(color = Color.White, fontWeight = FontWeight.W600, fontSize = 16.sp, letterSpacing = 0.05.sp),
        bodyLarge = TextStyle(color = Color.White, fontWeight = FontWeight.W400, fontSize = 16.sp, letterSpacing = 0.2.sp),
        bodyMedium = TextStyle(color = Color.White, fontWeight = FontWeight.W400, fontSize = 14.sp, letterSpacing = 0.3.sp),
        labelMedium = TextStyle(color = Color.White, fontWeight = FontWeight.W600, fontSize = 12.sp, letterSpacing = 0.25.sp),
        labelSmall = TextStyle(color = Color.White, fontWeight = FontWeight.W600, fontSize = 11.sp, letterSpacing = 0.3.sp),
    )
    MaterialTheme(colorScheme = colors, typography = typography) {
        LilyBloomShell()
    }
}

@Composable
private fun LilyBloomShell() {
    val scope = rememberCoroutineScope()
    val prefs = remember { Preferences.userRoot().node("com/lilybloom/music/windows") }
    var destination by remember { mutableStateOf(Destination.Home) }
    var liquidGlass by remember { mutableStateOf(prefs.getBoolean("liquidGlass", false)) }
    var lyricLeadMs by remember { mutableStateOf(prefs.getLong("lyricLeadMs", 600L)) }

    var homeState by remember { mutableStateOf<UiState<HomeFeed>>(UiState.Loading) }
    var homeChips by remember { mutableStateOf<List<HomeChip>>(emptyList()) }
    var selectedChip by remember { mutableStateOf<HomeChip?>(null) }
    var exploreState by remember { mutableStateOf<UiState<List<MoodGenreSection>>>(UiState.Loading) }
    var libraryState by remember { mutableStateOf<UiState<LibraryPage>>(UiState.Loading) }
    var detailStack by remember { mutableStateOf<List<DetailState>>(emptyList()) }

    var searchQuery by remember { mutableStateOf("") }
    var submittedQuery by remember { mutableStateOf("") }
    var searchFilter by remember { mutableStateOf(SearchFilter.ALL) }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    var searchState by remember { mutableStateOf<UiState<List<SearchResult>>?>(null) }

    var localRoot by remember { mutableStateOf<File?>(null) }
    var localTracks by remember { mutableStateOf<List<LocalTrack>>(emptyList()) }
    var scanning by remember { mutableStateOf(false) }

    var queue by remember { mutableStateOf<List<QueueTrack>>(emptyList()) }
    var queueIndex by remember { mutableStateOf(-1) }
    var playerState by remember { mutableStateOf(PlayerState()) }
    var volume by remember { mutableStateOf(0.85f) }
    var repeat by remember { mutableStateOf(false) }
    var shuffle by remember { mutableStateOf(false) }
    var playbackStatus by remember { mutableStateOf("") }
    var playJob by remember { mutableStateOf<Job?>(null) }
    var handledFinish by remember { mutableStateOf("") }
    var liked by remember { mutableStateOf<Set<String>>(emptySet()) }
    var lyricsState by remember { mutableStateOf<UiState<List<LyricLine>>>(UiState.Loading) }

    var youtubeSession by remember { mutableStateOf(YouTubeSessionStore.load()) }
    var account by remember { mutableStateOf<Account?>(null) }
    var loginStatus by remember {
        mutableStateOf(if (youtubeSession != null) "Signed in to YouTube Music" else "Not signed in")
    }
    var signingIn by remember { mutableStateOf(false) }

    val current = queue.getOrNull(queueIndex)

    fun loadHome(chip: HomeChip? = selectedChip) {
        homeState = UiState.Loading
        scope.launch {
            YtMusicRepository.home(chip?.params)
                .onSuccess { feed ->
                    homeState = UiState.Success(feed)
                    if (feed.chips.isNotEmpty()) homeChips = feed.chips
                }
                .onFailure { homeState = UiState.Error(it.message ?: "Could not load Home") }
        }
    }

    fun loadExplore() {
        exploreState = UiState.Loading
        scope.launch {
            YtMusicRepository.moodAndGenres()
                .onSuccess { exploreState = UiState.Success(it) }
                .onFailure { exploreState = UiState.Error(it.message ?: "Could not load Explore") }
        }
    }

    fun loadLibrary() {
        if (youtubeSession == null) return
        libraryState = UiState.Loading
        scope.launch {
            YtMusicRepository.library()
                .onSuccess { page ->
                    libraryState = UiState.Success(page)
                    liked = page.likedSongs.mapTo(HashSet()) { it.videoId }
                }
                .onFailure { libraryState = UiState.Error(it.message ?: "Could not load Library") }
        }
    }

    fun loadAccount() {
        if (youtubeSession == null) return
        scope.launch {
            YtMusicRepository.account().onSuccess { account = it }
        }
    }

    fun openDetail(detail: DetailState) {
        detailStack = detailStack + detail
    }

    fun replaceDetail(detail: DetailState) {
        detailStack = detailStack.dropLast(1) + detail
    }

    fun openBrowse(
        browseId: String,
        title: String,
        subtitle: String,
        artworkUrl: String?,
        type: BrowseType = BrowseType.OTHER,
    ) {
        val initial = DetailState(browseId, title, subtitle, artworkUrl, type)
        openDetail(initial)
        scope.launch {
            if (type == BrowseType.ARTIST || browseId.startsWith("UC")) {
                YtMusicRepository.artistPage(browseId)
                    .onSuccess { page: ArtistPage ->
                        replaceDetail(
                            initial.copy(
                                title = page.name ?: title,
                                subtitle = listOfNotNull(
                                    page.monthlyListenerCount,
                                    page.subscriberCountText,
                                ).joinToString(" · ").ifBlank { subtitle },
                                artworkUrl = page.thumbnailUrl ?: artworkUrl,
                                songs = page.songs,
                                shelves = page.sections,
                                loading = false,
                            ),
                        )
                    }
                    .onFailure {
                        replaceDetail(initial.copy(loading = false, error = it.message ?: "Could not load artist"))
                    }
            } else {
                YtMusicRepository.browseSongs(browseId)
                    .onSuccess { page ->
                        replaceDetail(
                            initial.copy(
                                title = page.header?.title ?: title,
                                subtitle = page.header?.subtitle ?: subtitle,
                                artworkUrl = page.header?.thumbnailUrl ?: artworkUrl,
                                songs = page.songs,
                                loading = false,
                            ),
                        )
                    }
                    .onFailure {
                        replaceDetail(initial.copy(loading = false, error = it.message ?: "Could not load page"))
                    }
            }
        }
    }

    fun openCategory(category: MoodGenre) {
        val initial = DetailState(
            browseId = category.browseId,
            title = category.title,
            subtitle = "Moods, genres and moments",
            artworkUrl = category.thumbnailUrl,
        )
        openDetail(initial)
        scope.launch {
            YtMusicRepository.moodGenreShelves(category.browseId, category.params)
                .onSuccess { shelves ->
                    replaceDetail(
                        initial.copy(
                            artworkUrl = shelves.firstNotNullOfOrNull { shelf ->
                                shelf.items.firstNotNullOfOrNull { it.thumbnailUrl }
                            } ?: category.thumbnailUrl,
                            shelves = shelves,
                            loading = false,
                        ),
                    )
                }
                .onFailure {
                    replaceDetail(initial.copy(loading = false, error = it.message ?: "Could not load category"))
                }
        }
    }

    suspend fun prepareTrack(track: QueueTrack): File? {
        track.localPath?.let { return File(it).takeIf { file -> file.isFile } }
        val videoId = track.videoId ?: return null
        playbackStatus = "Resolving stream..."
        val url = StreamResolver.resolve(videoId)
        playbackStatus = "Buffering..."
        return withContext(Dispatchers.IO) {
            val dir = File(System.getProperty("java.io.tmpdir"), "lilybloom-stream-cache")
                .apply { mkdirs() }
            val existing = dir.listFiles()?.firstOrNull {
                it.name.startsWith(videoId.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".") && it.length() > 0
            }
            if (existing != null) return@withContext existing
            val builder = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofMinutes(3))
                .GET()
            StreamResolver.mediaHeadersFor(url).forEach { (name, value) ->
                runCatching { builder.header(name, value) }
            }
            val response = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(15))
                .build()
                .send(builder.build(), HttpResponse.BodyHandlers.ofInputStream())
            if (response.statusCode() !in 200..299) error("Stream request failed")
            val contentType = response.headers().firstValue("content-type").orElse("")
            val extension = when {
                "webm" in contentType || "opus" in contentType -> "webm"
                "mpeg" in contentType -> "mp3"
                "ogg" in contentType -> "ogg"
                else -> "m4a"
            }
            val safeId = videoId.replace(Regex("[^A-Za-z0-9_-]"), "_")
            val target = File(dir, "$safeId.$extension")
            val partial = File(dir, "$safeId.part")
            response.body().use { input ->
                partial.outputStream().use { output -> input.copyTo(output, 64 * 1024) }
            }
            if (partial.length() == 0L) error("Stream was empty")
            if (target.exists()) target.delete()
            check(partial.renameTo(target)) { "Could not store stream" }
            pruneStreamCache(dir, target)
            target
        }
    }

    fun playAt(index: Int, newQueue: List<QueueTrack> = queue) {
        if (newQueue.isEmpty() || index !in newQueue.indices) return
        queue = newQueue
        queueIndex = index
        handledFinish = ""
        playJob?.cancel()
        playJob = scope.launch {
            val track = newQueue[index]
            runCatching {
                val file = prepareTrack(track) ?: error("Track is unavailable")
                val started = withContext(Dispatchers.IO) {
                    RustCore.setVolume(volume)
                    RustCore.play(
                        LocalTrack(
                            path = file.absolutePath,
                            title = track.title,
                            artist = track.artist,
                            album = track.album,
                            durationMs = track.durationMs,
                            extension = file.extension,
                        ),
                    )
                }
                if (!started) error("Rust playback could not start")
                playbackStatus = ""
                playerState = RustCore.playerState()
                if (track.videoId != null && newQueue.size == 1) {
                    YtMusicRepository.radio(track.videoId).onSuccess { radio ->
                        val extra = radio.map { it.toQueueTrack() }
                            .filter { candidate -> queue.none { it.id == candidate.id } }
                        if (extra.isNotEmpty() && queue.getOrNull(queueIndex)?.id == track.id) {
                            queue = queue + extra
                        }
                    }
                }
            }.onFailure {
                playbackStatus = it.message ?: "Playback failed"
            }
        }
    }

    fun playSongs(songs: List<Song>, index: Int) =
        playAt(index, songs.map { it.toQueueTrack() })

    fun playShelfItem(item: ShelfItem, shelf: HomeShelf) {
        if (item.videoId != null) {
            val songs = shelf.items.filter { it.videoId != null }.map { it.toSong() }
            val index = songs.indexOfFirst { it.videoId == item.videoId }.coerceAtLeast(0)
            playSongs(songs, index)
        } else {
            item.browseId?.let { browseId ->
                openBrowse(browseId, item.title, item.subtitle, item.thumbnailUrl)
            }
        }
    }

    fun playRelative(offset: Int) {
        if (queue.isEmpty()) return
        val next = when {
            shuffle && queue.size > 1 -> {
                var candidate = queue.indices.random()
                while (candidate == queueIndex) candidate = queue.indices.random()
                candidate
            }
            else -> (queueIndex + offset).mod(queue.size)
        }
        playAt(next)
    }

    fun togglePlay() {
        scope.launch {
            withContext(Dispatchers.IO) {
                when {
                    playerState.playing -> RustCore.pause()
                    playerState.path.isNotBlank() -> RustCore.resume()
                    queueIndex in queue.indices -> Unit
                }
            }
            if (!playerState.playing && playerState.path.isBlank() && queueIndex in queue.indices) {
                playAt(queueIndex)
            } else {
                playerState = RustCore.playerState()
            }
        }
    }

    fun toggleLike(track: QueueTrack) {
        val videoId = track.videoId ?: return
        val nowLiked = videoId !in liked
        liked = if (nowLiked) liked + videoId else liked - videoId
        scope.launch {
            YtMusicRepository.rate(
                videoId,
                if (nowLiked) LikeStatus.LIKE else LikeStatus.INDIFFERENT,
            ).onFailure {
                liked = if (nowLiked) liked - videoId else liked + videoId
                playbackStatus = it.message ?: "Could not update Like"
            }
        }
    }

    fun submitSearch(query: String = searchQuery, filter: SearchFilter = searchFilter) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        submittedQuery = trimmed
        suggestions = emptyList()
        searchState = UiState.Loading
        scope.launch {
            YtMusicRepository.searchPage(trimmed, filter, anonymous = youtubeSession == null)
                .onSuccess { searchState = UiState.Success(it.rows) }
                .onFailure { searchState = UiState.Error(it.message ?: "Search failed") }
        }
    }

    fun chooseLocalFolder() {
        val chooser = JFileChooser().apply {
            dialogTitle = "Choose your music folder"
            fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
            isAcceptAllFileFilterUsed = false
        }
        if (chooser.showOpenDialog(null) != JFileChooser.APPROVE_OPTION) return
        val root = chooser.selectedFile ?: return
        localRoot = root
        scanning = true
        scope.launch {
            localTracks = withContext(Dispatchers.IO) { RustCore.scanLibrary(root) }
            scanning = false
        }
    }

    LaunchedEffect(Unit) {
        loadHome(null)
        loadExplore()
        loadAccount()
        loadLibrary()
    }

    LaunchedEffect(searchQuery, submittedQuery) {
        val query = searchQuery.trim()
        if (query.length < 2 || query == submittedQuery) {
            if (query == submittedQuery) suggestions = emptyList()
            return@LaunchedEffect
        }
        delay(300)
        YtMusicRepository.searchSuggestions(query)
            .onSuccess { suggestions = it.take(8) }
            .onFailure { suggestions = emptyList() }
    }

    LaunchedEffect(current?.id) {
        val track = current ?: run {
            lyricsState = UiState.Success(emptyList())
            return@LaunchedEffect
        }
        lyricsState = UiState.Loading
        val result = runCatching {
            LyricsRepository.lyrics(
                videoId = track.videoId ?: "local:${track.localPath.hashCode()}",
                title = track.title,
                artist = track.artist,
                durationMs = track.durationMs,
                album = track.album.ifBlank { null },
            )
        }.getOrNull()
        lyricsState = UiState.Success(result?.lines.orEmpty())
    }

    LaunchedEffect(queue, queueIndex, repeat, shuffle) {
        while (true) {
            delay(400)
            val state = withContext(Dispatchers.IO) { RustCore.playerState() }
            playerState = state
            val track = queue.getOrNull(queueIndex)
            val duration = state.durationMs.coerceAtLeast(track?.durationMs ?: 0)
            val finished = track != null && duration > 0 &&
                state.positionMs >= duration - 500 && !state.playing
            if (finished && handledFinish != track.id + state.path) {
                handledFinish = track.id + state.path
                if (repeat) playAt(queueIndex) else playRelative(1)
            }
        }
    }

    val rootFocus = remember { FocusRequester() }
    val glassBackdrop = rememberLiquidGlassBackdrop()
    LaunchedEffect(Unit) { runCatching { rootFocus.requestFocus() } }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocus)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when {
                    event.isCtrlPressed && event.key == Key.K -> {
                        destination = Destination.Search
                        detailStack = emptyList()
                        true
                    }
                    event.key == Key.Spacebar && destination != Destination.Search -> {
                        togglePlay()
                        true
                    }
                    event.key == Key.DirectionRight && event.isCtrlPressed -> {
                        playRelative(1)
                        true
                    }
                    event.key == Key.DirectionLeft && event.isCtrlPressed -> {
                        playRelative(-1)
                        true
                    }
                    else -> false
                }
            },
    ) {
        SharedGlassBackdrop(
            artworkUrl = current?.artworkUrl,
            enabled = liquidGlass,
        )
        Row(Modifier.fillMaxSize()) {
            Sidebar(
                destination = destination,
                account = account,
                signedIn = youtubeSession != null,
                liquidGlass = liquidGlass,
                onDestination = {
                    destination = it
                    detailStack = emptyList()
                },
            )
            Column(Modifier.weight(1f).fillMaxHeight()) {
                Box(Modifier.weight(1f).fillMaxWidth().liquidGlassBackdrop(glassBackdrop)) {
                    val detail = detailStack.lastOrNull()
                    if (detail != null) {
                        DetailPage(
                            detail = detail,
                            current = current,
                            playing = playerState.playing,
                            liquidGlass = liquidGlass,
                            onBack = { detailStack = detailStack.dropLast(1) },
                            onPlaySongs = ::playSongs,
                            onShelfItem = ::playShelfItem,
                            onShuffle = { songs ->
                                if (songs.isNotEmpty()) {
                                    playSongs(songs.shuffled(), 0)
                                    shuffle = true
                                }
                            },
                        )
                    } else {
                        when (destination) {
                            Destination.Home -> HomePage(
                                state = homeState,
                                chips = homeChips,
                                selectedChip = selectedChip,
                                signedIn = youtubeSession != null,
                                current = current,
                                playing = playerState.playing,
                                liquidGlass = liquidGlass,
                                onChip = { chip ->
                                    selectedChip = chip
                                    loadHome(chip)
                                },
                                onRetry = { loadHome() },
                                onSignIn = { destination = Destination.Settings },
                                onShelfItem = ::playShelfItem,
                            )
                            Destination.Explore -> ExplorePage(
                                state = exploreState,
                                onRetry = ::loadExplore,
                                onCategory = ::openCategory,
                            )
                            Destination.Search -> SearchPage(
                                query = searchQuery,
                                suggestions = suggestions,
                                filter = searchFilter,
                                state = searchState,
                                current = current,
                                playing = playerState.playing,
                                liquidGlass = liquidGlass,
                                onQuery = { searchQuery = it },
                                onSubmit = { submitSearch() },
                                onSuggestion = {
                                    searchQuery = it
                                    submitSearch(it)
                                },
                                onFilter = {
                                    searchFilter = it
                                    if (submittedQuery.isNotBlank()) submitSearch(submittedQuery, it)
                                },
                                onPlaySongs = ::playSongs,
                                onBrowse = { item ->
                                    openBrowse(item.browseId, item.title, item.subtitle, item.thumbnailUrl, item.type)
                                },
                                onAddToQueue = { song ->
                                    queue = queue + song.toQueueTrack()
                                    playbackStatus = "Added to queue"
                                },
                            )
                            Destination.Library -> LibraryPage(
                                signedIn = youtubeSession != null,
                                state = libraryState,
                                localRoot = localRoot,
                                localTracks = localTracks,
                                scanning = scanning,
                                current = current,
                                playing = playerState.playing,
                                liquidGlass = liquidGlass,
                                onChooseFolder = ::chooseLocalFolder,
                                onRetry = ::loadLibrary,
                                onSignIn = { destination = Destination.Settings },
                                onPlaySongs = ::playSongs,
                                onPlayLocal = { tracks, index ->
                                    playAt(index, tracks.map { it.toQueueTrack() })
                                },
                                onShelfItem = ::playShelfItem,
                            )
                            Destination.NowPlaying -> NowPlayingPage(
                                track = current,
                                queue = queue,
                                queueIndex = queueIndex,
                                playerState = playerState,
                                volume = volume,
                                repeat = repeat,
                                shuffle = shuffle,
                                liked = current?.videoId?.let { it in liked } == true,
                                lyricsState = lyricsState,
                                lyricLeadMs = lyricLeadMs,
                                status = playbackStatus,
                                liquidGlass = liquidGlass,
                                onToggle = ::togglePlay,
                                onPrevious = { playRelative(-1) },
                                onNext = { playRelative(1) },
                                onSeek = { scope.launch(Dispatchers.IO) { RustCore.seek(it) } },
                                onVolume = {
                                    volume = it
                                    scope.launch(Dispatchers.IO) { RustCore.setVolume(it) }
                                },
                                onRepeat = { repeat = !repeat },
                                onShuffle = { shuffle = !shuffle },
                                onLike = { current?.let(::toggleLike) },
                                onQueueClick = { playAt(it) },
                            )
                            Destination.Settings -> WindowsSettings(
                                youtubeSession = youtubeSession != null,
                                loginStatus = account?.let { "${it.name} · ${it.email}" } ?: loginStatus,
                                isSigningIn = signingIn,
                                liquidGlass = liquidGlass,
                                lyricLeadMs = lyricLeadMs.toInt(),
                                onLiquidGlass = {
                                    liquidGlass = it
                                    prefs.putBoolean("liquidGlass", it)
                                },
                                onLyricLead = {
                                    lyricLeadMs = it.toLong()
                                    prefs.putLong("lyricLeadMs", it.toLong())
                                },
                                memoryText = run {
                                    val runtime = Runtime.getRuntime()
                                    val usedMb = (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024)
                                    val maxMb = runtime.maxMemory() / (1024 * 1024)
                                    "JVM heap $usedMb MB of $maxMb MB · Rust core ${RustCore.version()}"
                                },
                                backdrop = glassBackdrop,
                                onSignIn = {
                                    if (!signingIn) {
                                        signingIn = true
                                        scope.launch {
                                            runCatching {
                                                withContext(Dispatchers.IO) {
                                                    YouTubeBrowserLogin.signIn { loginStatus = it }
                                                }
                                            }.onSuccess { session ->
                                                youtubeSession = session
                                                loginStatus = "Signed in to YouTube Music"
                                                loadAccount()
                                                loadLibrary()
                                                loadHome()
                                            }.onFailure {
                                                loginStatus = it.message ?: "YouTube Music sign-in failed"
                                            }
                                            signingIn = false
                                        }
                                    }
                                },
                                onSignOut = {
                                    YouTubeSessionStore.clear()
                                    youtubeSession = null
                                    account = null
                                    libraryState = UiState.Loading
                                    loginStatus = "Not signed in"
                                },
                            )
                        }
                    }
                }
                PlayerBar(
                    track = current,
                    state = playerState,
                    volume = volume,
                    repeat = repeat,
                    shuffle = shuffle,
                    status = playbackStatus,
                    liquidGlass = liquidGlass,
                    onOpen = {
                        destination = Destination.NowPlaying
                        detailStack = emptyList()
                    },
                    onToggle = ::togglePlay,
                    onPrevious = { playRelative(-1) },
                    onNext = { playRelative(1) },
                    onSeek = { scope.launch(Dispatchers.IO) { RustCore.seek(it) } },
                    onVolume = {
                        volume = it
                        scope.launch(Dispatchers.IO) { RustCore.setVolume(it) }
                    },
                    onRepeat = { repeat = !repeat },
                    onShuffle = { shuffle = !shuffle },
                )
            }
        }
    }
}

private fun pruneStreamCache(dir: File, keep: File) {
    val files = dir.listFiles()?.filter { it.isFile && it.extension != "part" }
        ?.sortedByDescending { it.lastModified() }.orEmpty()
    var total = 0L
    files.forEachIndexed { index, file ->
        total += file.length()
        if (file != keep && (index >= 8 || total > 512L * 1024 * 1024)) file.delete()
    }
}

@Composable
private fun SharedGlassBackdrop(artworkUrl: String?, enabled: Boolean) {
    if (!enabled) return
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (artworkUrl != null) {
            val bitmap = rememberCover(artworkUrl)
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().blur(64.dp).alpha(0.62f),
                )
            }
        }
        Box(
            Modifier.size(520.dp).align(Alignment.TopStart)
                .blur(90.dp)
                .background(LilyTeal.copy(alpha = 0.16f), CircleShape),
        )
        Box(
            Modifier.size(620.dp).align(Alignment.BottomEnd)
                .blur(100.dp)
                .background(LilyPurple.copy(alpha = 0.14f), CircleShape),
        )
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.42f)))
    }
}

@Composable
private fun Sidebar(
    destination: Destination,
    account: Account?,
    signedIn: Boolean,
    liquidGlass: Boolean,
    onDestination: (Destination) -> Unit,
) {
    Column(
        modifier = Modifier
            .width(248.dp)
            .fillMaxHeight()
            .padding(start = MobileGutter, top = MobileGutter, bottom = MobileGutter)
            .liquidGlassSurface(RoundedCornerShape(32.dp), liquidGlass)
            .padding(12.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LilyMark(Modifier.height(34.dp))
            Spacer(Modifier.width(10.dp))
            Column {
                Text("LilyBloom Music", style = MaterialTheme.typography.titleMedium, maxLines = 1)
                Text(
                    "Your sound in bloom",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        Destination.entries.forEach { item ->
            val selected = item == destination
            val background by animateColorAsState(
                if (selected) Color.White.copy(alpha = 0.14f) else Color.Transparent,
                label = "sidebar selection",
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(ChipShape)
                    .background(background)
                    .clickable { onDestination(item) }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    item.icon,
                    contentDescription = item.label,
                    tint = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    item.label,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(4.dp))
        }
        Spacer(Modifier.weight(1f))
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (account?.thumbnailUrl != null) {
                CoverImage(account.thumbnailUrl, Modifier.size(38.dp), circle = true)
            } else {
                Box(
                    Modifier.size(38.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Person, contentDescription = null, modifier = Modifier.size(20.dp))
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    account?.name ?: if (signedIn) "YouTube Music" else "Guest",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    if (signedIn) "Signed in" else "Not signed in",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun LilyMark(modifier: Modifier = Modifier) {
    val bitmap = remember {
        runCatching {
            CoverCache::class.java.getResourceAsStream("/ic_lily_white.png")
                ?.use { loadImageBitmap(it) }
        }.getOrNull()
    }
    if (bitmap != null) {
        Image(bitmap, contentDescription = null, modifier = modifier.aspectRatio(512f / 440f))
    } else {
        Icon(Icons.Filled.MusicNote, contentDescription = null, modifier = modifier)
    }
}

@Composable
private fun PageTitle(title: String, subtitle: String? = null) {
    Column(Modifier.padding(start = PageGutter, end = PageGutter, top = 24.dp, bottom = 14.dp)) {
        Text(title, style = MaterialTheme.typography.displayLarge)
        if (!subtitle.isNullOrBlank()) {
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SectionHeader(title: String, subtitle: String = "") {
    Row(
        modifier = Modifier.padding(horizontal = PageGutter, vertical = 10.dp).fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(width = 4.dp, height = 22.dp)
                .clip(ChipShape)
                .background(MaterialTheme.colorScheme.onBackground),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 26.sp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun MessageState(message: String, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = PageGutter, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(message, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        if (actionLabel != null && onAction != null) {
            Button(
                onClick = onAction,
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                shape = ChipShape,
            ) { Text(actionLabel) }
        }
    }
}

@Composable
private fun LoadingState(label: String = "Loading...") {
    Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            CircularProgressIndicator(color = Color.White)
            Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun HomePage(
    state: UiState<HomeFeed>,
    chips: List<HomeChip>,
    selectedChip: HomeChip?,
    signedIn: Boolean,
    current: QueueTrack?,
    playing: Boolean,
    liquidGlass: Boolean,
    onChip: (HomeChip?) -> Unit,
    onRetry: () -> Unit,
    onSignIn: () -> Unit,
    onShelfItem: (ShelfItem, HomeShelf) -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 28.dp)) {
        item {
            Column(Modifier.padding(start = PageGutter, end = PageGutter, top = 24.dp, bottom = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LilyMark(Modifier.height(44.dp))
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("LilyBloom Music", style = MaterialTheme.typography.headlineMedium)
                        Text(
                            "Your sound in bloom",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(18.dp))
                Text(
                    "Listen Now",
                    style = MaterialTheme.typography.displayLarge,
                )
            }
        }
        if (!signedIn) {
            item {
                Row(
                    modifier = Modifier
                        .padding(horizontal = PageGutter, vertical = 8.dp)
                        .fillMaxWidth()
                        .liquidGlassSurface(RoundedCornerShape(22.dp), liquidGlass, MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f))
                        .padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Sign in to YouTube Music", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Your library, likes and personal shelves will appear here.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Button(
                        onClick = onSignIn,
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                        shape = ChipShape,
                    ) { Text("Sign in") }
                }
            }
        }
        if (chips.isNotEmpty()) {
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = PageGutter),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(bottom = 14.dp),
                ) {
                    item {
                        HomeChipItem("All", selectedChip == null) { onChip(null) }
                    }
                    items(chips, key = { it.title + it.params }) { chip ->
                        HomeChipItem(chip.title, chip == selectedChip) {
                            onChip(if (chip == selectedChip) null else chip)
                        }
                    }
                }
            }
        }
        when (state) {
            UiState.Loading -> item { LoadingState("Loading Home...") }
            is UiState.Error -> item { MessageState(state.message, "Retry", onRetry) }
            is UiState.Success -> {
                val feed = state.data
                if (feed.shelves.isEmpty()) {
                    item { MessageState("Nothing here yet") }
                } else {
                    val heroShelf = feed.shelves.firstOrNull { it.items.isNotEmpty() }
                    val hero = heroShelf?.items?.firstOrNull()
                    if (heroShelf != null && hero != null && selectedChip == null) {
                        item(key = "hero") {
                            HomeHero(hero) { onShelfItem(hero, heroShelf) }
                        }
                    }
                    itemsIndexed(feed.shelves, key = { index, shelf -> "${shelf.title}#$index" }) { _, shelf ->
                        ShelfSection(shelf, current, playing, onShelfItem)
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeChipItem(title: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(ChipShape)
            .background(if (selected) Color.White else Color.White.copy(alpha = 0.10f))
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) Color.Black else Color.White,
            maxLines = 1,
        )
    }
}

@Composable
private fun HomeHero(item: ShelfItem, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PageGutter, vertical = 8.dp)
            .height(320.dp)
            .clip(HeroShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick),
    ) {
        CoverImage(item.thumbnailUrl.artworkAt(1080), Modifier.fillMaxSize(), HeroShape)
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))),
            ),
        )
        Column(Modifier.align(Alignment.BottomStart).padding(20.dp)) {
            Text(
                "FEATURED",
                style = MaterialTheme.typography.labelMedium,
                color = Color.Black,
                modifier = Modifier.clip(ChipShape).background(Color.White)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
            Spacer(Modifier.height(10.dp))
            Text(item.title, style = MaterialTheme.typography.headlineMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (item.subtitle.isNotBlank()) {
                Text(
                    item.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ShelfSection(
    shelf: HomeShelf,
    current: QueueTrack?,
    playing: Boolean,
    onShelfItem: (ShelfItem, HomeShelf) -> Unit,
) {
    if (shelf.items.isEmpty()) return
    Column(Modifier.padding(bottom = 26.dp)) {
        SectionHeader(shelf.title, shelf.subtitle)
        if (shelf.layout == ShelfLayout.LIST) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = PageGutter),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(shelf.items.chunked(4)) { column ->
                    Column(Modifier.width(400.dp)) {
                        column.forEach { item ->
                            CompactShelfRow(
                                item = item,
                                isCurrent = item.videoId != null && current?.videoId == item.videoId,
                                isPlaying = playing,
                                onClick = { onShelfItem(item, shelf) },
                            )
                        }
                    }
                }
            }
        } else {
            LazyRow(
                contentPadding = PaddingValues(horizontal = PageGutter),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(shelf.items, key = { (it.videoId ?: it.browseId ?: it.title) + it.title }) { item ->
                    ShelfCard(item, shelf.layout == ShelfLayout.VIDEO) { onShelfItem(item, shelf) }
                }
            }
        }
    }
}

@Composable
private fun ShelfCard(item: ShelfItem, video: Boolean, onClick: () -> Unit) {
    Column(
        modifier = Modifier.width(if (video) 240.dp else ShelfCardWidth).clickable(onClick = onClick),
    ) {
        CoverImage(
            item.thumbnailUrl.artworkAt(480),
            Modifier.fillMaxWidth().aspectRatio(if (video) 16f / 9f else 1f),
            ShelfCardShape,
        )
        Spacer(Modifier.height(10.dp))
        Text(item.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (item.subtitle.isNotBlank()) {
            Text(
                item.subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CompactShelfRow(item: ShelfItem, isCurrent: Boolean, isPlaying: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (isCurrent) Color.White.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            CoverImage(
                item.thumbnailUrl.artworkAt(192),
                if (item.isVideo) Modifier.size(width = 85.dp, height = 48.dp) else Modifier.size(48.dp),
                CompactRowArtShape,
            )
            if (isCurrent && isPlaying) {
                Icon(
                    Icons.Filled.GraphicEq,
                    contentDescription = "Now playing",
                    modifier = Modifier.align(Alignment.Center).size(22.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                item.subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ExplorePage(
    state: UiState<List<MoodGenreSection>>,
    onRetry: () -> Unit,
    onCategory: (MoodGenre) -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 28.dp)) {
        item { PageTitle("Explore in bloom", "Moods, genres and moments") }
        when (state) {
            UiState.Loading -> item { LoadingState("Loading Explore...") }
            is UiState.Error -> item { MessageState(state.message, "Retry", onRetry) }
            is UiState.Success -> {
                state.data.forEach { section ->
                    item(key = "section:${section.title}") {
                        Text(
                            section.title.uppercase(),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = PageGutter, end = PageGutter, top = 22.dp, bottom = 4.dp),
                        )
                    }
                    items(section.items, key = { it.browseId + it.params.orEmpty() }) { category ->
                        Column(Modifier.padding(horizontal = PageGutter)) {
                            Row(
                                modifier = Modifier.fillMaxWidth()
                                    .clickable { onCategory(category) }
                                    .padding(vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    category.title,
                                    style = MaterialTheme.typography.headlineMedium.copy(fontSize = 30.sp, lineHeight = 34.sp),
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(16.dp))
                                CoverImage(
                                    category.thumbnailUrl.artworkAt(192),
                                    Modifier.size(56.dp),
                                    RoundedCornerShape(16.dp),
                                )
                                Icon(
                                    Icons.Filled.ChevronRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchPage(
    query: String,
    suggestions: List<String>,
    filter: SearchFilter,
    state: UiState<List<SearchResult>>?,
    current: QueueTrack?,
    playing: Boolean,
    liquidGlass: Boolean,
    onQuery: (String) -> Unit,
    onSubmit: () -> Unit,
    onSuggestion: (String) -> Unit,
    onFilter: (SearchFilter) -> Unit,
    onPlaySongs: (List<Song>, Int) -> Unit,
    onBrowse: (BrowseItem) -> Unit,
    onAddToQueue: (Song) -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }
    Column(Modifier.fillMaxSize()) {
        Spacer(Modifier.height(24.dp))
        Row(
            modifier = Modifier
                .padding(horizontal = PageGutter)
                .fillMaxWidth()
                .liquidGlassSurface(
                    RoundedCornerShape(11.dp),
                    liquidGlass,
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f),
                )
                .padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text(
                        "Artists, Songs, Lyrics and More",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQuery,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color.White),
                    cursorBrush = SolidColor(Color.White),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                )
            }
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQuery("") }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "Clear search", modifier = Modifier.size(18.dp))
                }
            }
        }
        if (state != null && suggestions.isEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = PageGutter),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 12.dp, bottom = 10.dp),
            ) {
                items(SearchFilter.entries.filter { it != SearchFilter.LIBRARY }) { item ->
                    HomeChipItem(item.label, item == filter) { onFilter(item) }
                }
            }
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 28.dp),
        ) {
            when {
                suggestions.isNotEmpty() -> {
                    items(suggestions) { suggestion ->
                        Row(
                            modifier = Modifier.fillMaxWidth()
                                .clickable { onSuggestion(suggestion) }
                                .padding(horizontal = PageGutter, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(14.dp))
                            Text(suggestion, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            IconButton(onClick = { onQuery(suggestion) }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Filled.ChevronRight, contentDescription = "Fill search")
                            }
                        }
                        HorizontalDivider(
                            modifier = Modifier.padding(start = PageGutter + 34.dp, end = PageGutter),
                            color = Color.White.copy(alpha = 0.08f),
                        )
                    }
                }
                state == null -> item {
                    MessageState("Search YouTube Music")
                }
                state is UiState.Loading -> item { LoadingState("Searching...") }
                state is UiState.Error -> item { MessageState(state.message, "Retry", onSubmit) }
                state is UiState.Success -> {
                    val rows = state.data
                    val songs = rows.mapNotNull {
                        when (it) {
                            is SearchResult.TopTrack -> it.song
                            is SearchResult.Track -> it.song
                            is SearchResult.Browse -> null
                        }
                    }
                    val top = rows.filterIsInstance<SearchResult.TopTrack>().firstOrNull()
                    if (filter == SearchFilter.ALL && top != null) {
                        item(key = "top:${top.song.videoId}") {
                            Column(
                                modifier = Modifier
                                    .padding(horizontal = PageGutter, vertical = 10.dp)
                                    .fillMaxWidth()
                                    .liquidGlassSurface(
                                        RoundedCornerShape(24.dp),
                                        liquidGlass,
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                                    )
                                    .padding(18.dp),
                            ) {
                                Text("Top result", style = MaterialTheme.typography.titleMedium)
                                Spacer(Modifier.height(12.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CoverImage(top.song.artworkAt(320), Modifier.size(72.dp), RoundedCornerShape(16.dp))
                                    Spacer(Modifier.width(14.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(top.song.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            top.song.artist,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Spacer(Modifier.height(14.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(
                                        onClick = { onPlaySongs(songs, songs.indexOf(top.song).coerceAtLeast(0)) },
                                        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                                        shape = ChipShape,
                                    ) {
                                        Icon(Icons.Filled.PlayArrow, contentDescription = null)
                                        Spacer(Modifier.width(6.dp))
                                        Text("Play")
                                    }
                                    Button(
                                        onClick = { onAddToQueue(top.song) },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                            contentColor = Color.White,
                                        ),
                                        shape = ChipShape,
                                    ) {
                                        Icon(Icons.Filled.PlaylistPlay, contentDescription = null)
                                        Spacer(Modifier.width(6.dp))
                                        Text("Playlist")
                                    }
                                }
                            }
                        }
                    }
                    items(rows, key = {
                        when (it) {
                            is SearchResult.TopTrack -> "top-row:${it.song.videoId}"
                            is SearchResult.Track -> "song:${it.song.videoId}"
                            is SearchResult.Browse -> "browse:${it.item.browseId}"
                        }
                    }) { row ->
                        when (row) {
                            is SearchResult.TopTrack -> if (filter != SearchFilter.ALL) {
                                SongRow(row.song, current, playing) {
                                    onPlaySongs(songs, songs.indexOf(row.song).coerceAtLeast(0))
                                }
                            }
                            is SearchResult.Track -> SongRow(row.song, current, playing) {
                                onPlaySongs(songs, songs.indexOf(row.song).coerceAtLeast(0))
                            }
                            is SearchResult.Browse -> BrowseRow(row.item) { onBrowse(row.item) }
                        }
                    }
                    if (rows.isEmpty()) item { MessageState("No results") }
                }
            }
        }
    }
}

@Composable
private fun SongRow(
    song: Song,
    current: QueueTrack?,
    playing: Boolean,
    trackNumber: Int? = null,
    onClick: () -> Unit,
) {
    val isCurrent = current?.videoId == song.videoId
    Row(
        modifier = Modifier.fillMaxWidth()
            .background(if (isCurrent) Color.White.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = PageGutter, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (trackNumber != null) {
            Box(Modifier.width(24.dp).height(52.dp), contentAlignment = Alignment.Center) {
                if (isCurrent) {
                    Icon(
                        if (playing) Icons.Filled.GraphicEq else Icons.Filled.PlayArrow,
                        contentDescription = "Now playing",
                        modifier = Modifier.size(22.dp),
                    )
                } else {
                    Text(
                        trackNumber.toString(),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.width(MobileGutter))
        } else {
            Box {
                CoverImage(
                    song.artworkAt(192),
                    if (song.isVideo) Modifier.size(width = 92.dp, height = 52.dp) else Modifier.size(52.dp),
                    RowArtShape,
                )
                if (isCurrent && playing) {
                    Icon(
                        Icons.Filled.GraphicEq,
                        contentDescription = "Now playing",
                        modifier = Modifier.align(Alignment.Center).size(22.dp),
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(song.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text(
                song.artist,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        song.durationText?.let {
            Spacer(Modifier.width(8.dp))
            Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun BrowseRow(item: BrowseItem, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
            .padding(horizontal = PageGutter, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverImage(
            item.thumbnailUrl.artworkAt(192),
            Modifier.size(52.dp),
            RowArtShape,
            circle = item.type == BrowseType.ARTIST,
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                item.subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun LibraryPage(
    signedIn: Boolean,
    state: UiState<LibraryPage>,
    localRoot: File?,
    localTracks: List<LocalTrack>,
    scanning: Boolean,
    current: QueueTrack?,
    playing: Boolean,
    liquidGlass: Boolean,
    onChooseFolder: () -> Unit,
    onRetry: () -> Unit,
    onSignIn: () -> Unit,
    onPlaySongs: (List<Song>, Int) -> Unit,
    onPlayLocal: (List<LocalTrack>, Int) -> Unit,
    onShelfItem: (ShelfItem, HomeShelf) -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 28.dp)) {
        item { PageTitle("Library", "Your collection, in bloom") }
        item {
            val online = (state as? UiState.Success)?.data
            val stats = listOf(
                "Playlists" to (online?.shelves?.firstOrNull { it.title.equals("Playlists", true) }?.items?.size ?: 0),
                "Liked" to (online?.likedSongs?.size ?: 0),
                "On Device" to localTracks.size,
            )
            Row(
                modifier = Modifier.padding(horizontal = PageGutter).padding(bottom = 16.dp)
                    .fillMaxWidth()
                    .liquidGlassSurface(
                        LibraryCardShape,
                        liquidGlass,
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                    )
                    .padding(vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                stats.forEachIndexed { index, (label, count) ->
                    if (index > 0) {
                        Box(Modifier.width(1.dp).height(34.dp).background(MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)))
                    }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(count.toString(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item {
            Row(
                modifier = Modifier.padding(horizontal = PageGutter)
                    .fillMaxWidth()
                    .liquidGlassSurface(
                        LibraryCardShape,
                        liquidGlass,
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                    )
                    .clickable(onClick = onChooseFolder)
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(52.dp).clip(RoundedCornerShape(16.dp))
                        .background(Color.White.copy(alpha = 0.10f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.FolderOpen, contentDescription = null)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Local Music", style = MaterialTheme.typography.titleMedium)
                    Text(
                        when {
                            scanning -> "Scanning..."
                            localRoot != null -> "${localTracks.size} songs · ${localRoot.name}"
                            else -> "Choose a music folder"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (scanning) CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                else Icon(Icons.Filled.ChevronRight, contentDescription = null)
            }
            Spacer(Modifier.height(24.dp))
        }
        if (localTracks.isNotEmpty()) {
            item { SectionHeader("On Device", localRoot?.absolutePath.orEmpty()) }
            itemsIndexed(localTracks, key = { _, track -> track.path }) { index, track ->
                LocalTrackRow(track, current, playing) { onPlayLocal(localTracks, index) }
            }
        }
        if (!signedIn) {
            item {
                MessageState(
                    "Sign in to see your YouTube Music library, liked songs and playlists.",
                    "Sign in",
                    onSignIn,
                )
            }
        } else {
            when (state) {
                UiState.Loading -> item { LoadingState("Loading Library...") }
                is UiState.Error -> item { MessageState(state.message, "Retry", onRetry) }
                is UiState.Success -> {
                    val page = state.data
                    if (page.likedSongs.isNotEmpty()) {
                        item { SectionHeader("Liked songs") }
                        itemsIndexed(page.likedSongs, key = { _, song -> "liked:${song.videoId}" }) { index, song ->
                            SongRow(song, current, playing) { onPlaySongs(page.likedSongs, index) }
                        }
                    }
                    if (page.librarySongs.isNotEmpty()) {
                        item { SectionHeader("Library songs") }
                        itemsIndexed(page.librarySongs, key = { _, song -> "library:${song.videoId}" }) { index, song ->
                            SongRow(song, current, playing) { onPlaySongs(page.librarySongs, index) }
                        }
                    }
                    itemsIndexed(page.shelves, key = { index, shelf -> "${shelf.title}#$index" }) { _, shelf ->
                        ShelfSection(shelf, current, playing, onShelfItem)
                    }
                    if (page.isEmpty && localTracks.isEmpty()) {
                        item { MessageState("Your library is empty") }
                    }
                }
            }
        }
    }
}

@Composable
private fun LocalTrackRow(track: LocalTrack, current: QueueTrack?, playing: Boolean, onClick: () -> Unit) {
    val isCurrent = current?.localPath == track.path
    Row(
        modifier = Modifier.fillMaxWidth()
            .background(if (isCurrent) Color.White.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = PageGutter, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(52.dp).clip(RowArtShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (isCurrent && playing) Icons.Filled.GraphicEq else Icons.Filled.MusicNote,
                contentDescription = null,
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOf(track.artist, track.album).filter { it.isNotBlank() }.joinToString(" · ")
                    .ifBlank { track.extension.uppercase() },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (track.durationMs > 0) {
            Text(formatTime(track.durationMs), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun DetailPage(
    detail: DetailState,
    current: QueueTrack?,
    playing: Boolean,
    liquidGlass: Boolean,
    onBack: () -> Unit,
    onPlaySongs: (List<Song>, Int) -> Unit,
    onShelfItem: (ShelfItem, HomeShelf) -> Unit,
    onShuffle: (List<Song>) -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 28.dp)) {
        item {
            Row(
                modifier = Modifier.padding(horizontal = PageGutter, vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.size(44.dp)
                        .liquidGlassSurface(RoundedCornerShape(22.dp), liquidGlass, MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                }
            }
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = PageGutter),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CoverImage(
                    detail.artworkUrl.artworkAt(720),
                    Modifier.size(280.dp),
                    ShelfCardShape,
                    circle = detail.type == BrowseType.ARTIST,
                )
                Spacer(Modifier.height(20.dp))
                Text(
                    detail.title,
                    style = if (detail.type == BrowseType.ARTIST) {
                        MaterialTheme.typography.displayLarge
                    } else {
                        MaterialTheme.typography.headlineMedium
                    },
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (detail.subtitle.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        detail.subtitle,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Normal,
                            fontSize = 19.sp,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (detail.songs.isNotEmpty()) {
                    Spacer(Modifier.height(18.dp))
                    Row(
                        modifier = Modifier.width(520.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = { onShuffle(detail.songs) },
                            modifier = Modifier.size(52.dp)
                                .liquidGlassSurface(
                                    RoundedCornerShape(26.dp),
                                    liquidGlass,
                                    MaterialTheme.colorScheme.surfaceVariant,
                                ),
                        ) {
                            Icon(Icons.Filled.Shuffle, contentDescription = "Shuffle")
                        }
                        Spacer(Modifier.width(12.dp))
                        Button(
                            onClick = { onPlaySongs(detail.songs, 0) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                            shape = ChipShape,
                            modifier = Modifier.weight(1f).height(52.dp),
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Play")
                        }
                        Spacer(Modifier.width(12.dp))
                        Spacer(Modifier.size(52.dp))
                    }
                }
            }
            Spacer(Modifier.height(26.dp))
        }
        when {
            detail.loading -> item { LoadingState("Loading...") }
            detail.error != null -> item { MessageState(detail.error) }
            else -> {
                if (detail.songs.isNotEmpty()) {
                    item { SectionHeader(if (detail.type == BrowseType.ARTIST) "Top songs" else "Songs") }
                    itemsIndexed(detail.songs, key = { index, song -> "${song.videoId}#$index" }) { index, song ->
                        SongRow(song, current, playing, trackNumber = index + 1) {
                            onPlaySongs(detail.songs, index)
                        }
                    }
                }
                itemsIndexed(detail.shelves, key = { index, shelf -> "${shelf.title}#$index" }) { _, shelf ->
                    ShelfSection(shelf, current, playing, onShelfItem)
                }
                if (detail.songs.isEmpty() && detail.shelves.isEmpty()) {
                    item { MessageState("Nothing here yet") }
                }
            }
        }
    }
}

@Composable
private fun NowPlayingPage(
    track: QueueTrack?,
    queue: List<QueueTrack>,
    queueIndex: Int,
    playerState: PlayerState,
    volume: Float,
    repeat: Boolean,
    shuffle: Boolean,
    liked: Boolean,
    lyricsState: UiState<List<LyricLine>>,
    lyricLeadMs: Long,
    status: String,
    liquidGlass: Boolean,
    onToggle: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onVolume: (Float) -> Unit,
    onRepeat: () -> Unit,
    onShuffle: () -> Unit,
    onLike: () -> Unit,
    onQueueClick: (Int) -> Unit,
) {
    if (track == null) {
        Column(Modifier.fillMaxSize()) {
            PageTitle("Now playing")
            MessageState("Choose a song from Home, Search or Library")
        }
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 1120.dp
        if (wide) {
            Row(
                Modifier.fillMaxSize().padding(horizontal = PageGutter, vertical = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(28.dp),
            ) {
                NowPlayingMain(
                    track, playerState, volume, repeat, shuffle, liked, status, liquidGlass,
                    onToggle, onPrevious, onNext, onSeek, onVolume, onRepeat, onShuffle, onLike,
                    Modifier.width(400.dp).fillMaxHeight(),
                )
                LyricsPanel(
                    lyricsState, playerState.positionMs, lyricLeadMs, onSeek, liquidGlass,
                    Modifier.weight(1f).fillMaxHeight(),
                )
                QueuePanel(queue, queueIndex, playerState.playing, liquidGlass, onQueueClick, Modifier.width(330.dp).fillMaxHeight())
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = PageGutter, vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                item {
                    NowPlayingMain(
                        track, playerState, volume, repeat, shuffle, liked, status, liquidGlass,
                        onToggle, onPrevious, onNext, onSeek, onVolume, onRepeat, onShuffle, onLike,
                        Modifier.fillMaxWidth(),
                    )
                }
                item {
                    LyricsPanel(
                        lyricsState, playerState.positionMs, lyricLeadMs, onSeek, liquidGlass,
                        Modifier.fillMaxWidth().height(520.dp),
                    )
                }
                item {
                    QueuePanel(queue, queueIndex, playerState.playing, liquidGlass, onQueueClick, Modifier.fillMaxWidth().height(420.dp))
                }
            }
        }
    }
}

@Composable
private fun NowPlayingMain(
    track: QueueTrack,
    playerState: PlayerState,
    volume: Float,
    repeat: Boolean,
    shuffle: Boolean,
    liked: Boolean,
    status: String,
    liquidGlass: Boolean,
    onToggle: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onVolume: (Float) -> Unit,
    onRepeat: () -> Unit,
    onShuffle: () -> Unit,
    onLike: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .liquidGlassSurface(RoundedCornerShape(32.dp), liquidGlass, Color.Black)
            .padding(horizontal = 30.dp, vertical = 24.dp),
    ) {
        CoverImage(track.artworkUrl, Modifier.fillMaxWidth().aspectRatio(1f), RoundedCornerShape(24.dp))
        Spacer(Modifier.height(22.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(track.title, fontSize = 20.sp, fontWeight = FontWeight.W700, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    listOf(track.artist, track.album).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (track.videoId != null) {
                IconButton(onClick = onLike) {
                    Icon(
                        if (liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = if (liked) "Unlike" else "Like",
                        tint = if (liked) Color(0xFFFA2D48) else Color.White,
                    )
                }
            }
        }
        if (status.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(status, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(18.dp))
        SeekBar(playerState.positionMs, playerState.durationMs.coerceAtLeast(track.durationMs), onSeek)
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onShuffle) {
                Icon(Icons.Filled.Shuffle, contentDescription = "Shuffle", tint = if (shuffle) Color.White else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onPrevious, modifier = Modifier.size(52.dp)) {
                Icon(Icons.Filled.SkipPrevious, contentDescription = "Previous", modifier = Modifier.size(34.dp))
            }
            IconButton(
                onClick = onToggle,
                modifier = Modifier.size(68.dp).clip(CircleShape).background(Color.White),
            ) {
                Icon(
                    if (playerState.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (playerState.playing) "Pause" else "Play",
                    tint = Color.Black,
                    modifier = Modifier.size(38.dp),
                )
            }
            IconButton(onClick = onNext, modifier = Modifier.size(52.dp)) {
                Icon(Icons.Filled.SkipNext, contentDescription = "Next", modifier = Modifier.size(34.dp))
            }
            IconButton(onClick = onRepeat) {
                Icon(Icons.Filled.Repeat, contentDescription = "Repeat", tint = if (repeat) Color.White else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.VolumeUp, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Slider(
                value = volume,
                onValueChange = onVolume,
                modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
                colors = sliderColors(),
            )
            Text("${(volume * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun LyricsPanel(
    state: UiState<List<LyricLine>>,
    positionMs: Long,
    leadMs: Long,
    onSeek: (Long) -> Unit,
    liquidGlass: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .liquidGlassSurface(RoundedCornerShape(32.dp), liquidGlass, Color.Black)
            .padding(horizontal = 30.dp, vertical = 24.dp),
    ) {
        Text("Lyrics", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(16.dp))
        when (state) {
            UiState.Loading -> LoadingState("Loading lyrics...")
            is UiState.Error -> MessageState(state.message)
            is UiState.Success -> {
                val lines = state.data.filter { it.text.isNotBlank() }
                if (lines.isEmpty()) {
                    MessageState("No synced lyrics found")
                } else {
                    val active = lines.indexOfLast { it.timeMs <= positionMs + leadMs }.coerceAtLeast(0)
                    val listState = rememberLazyListState()
                    LaunchedEffect(active) {
                        listState.animateScrollToItem((active - 2).coerceAtLeast(0))
                    }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(vertical = 120.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        itemsIndexed(lines, key = { index, line -> "${line.timeMs}#$index" }) { index, line ->
                            val isActive = index == active
                            Text(
                                line.text,
                                fontSize = if (isActive) 30.sp else 24.sp,
                                lineHeight = if (isActive) 36.sp else 30.sp,
                                fontWeight = FontWeight.W700,
                                color = if (isActive) Color.White else Color.White.copy(alpha = 0.38f),
                                modifier = Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onSeek(line.timeMs) }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QueuePanel(
    queue: List<QueueTrack>,
    queueIndex: Int,
    playing: Boolean,
    liquidGlass: Boolean,
    onQueueClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .liquidGlassSurface(RoundedCornerShape(32.dp), liquidGlass, Color.Black)
            .padding(horizontal = 18.dp, vertical = 24.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.QueueMusic, contentDescription = null)
            Spacer(Modifier.width(10.dp))
            Text("Queue", style = MaterialTheme.typography.headlineMedium)
        }
        Spacer(Modifier.height(14.dp))
        if (queue.isEmpty()) {
            MessageState("Queue is empty")
        } else {
            LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                itemsIndexed(queue, key = { index, track -> "${track.id}#$index" }) { index, track ->
                    val isCurrent = index == queueIndex
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (isCurrent) Color.White.copy(alpha = 0.14f) else Color.Transparent)
                            .clickable { onQueueClick(index) }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CoverImage(track.artworkUrl, Modifier.size(48.dp), CompactRowArtShape)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                track.artist,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (isCurrent) {
                            Icon(
                                if (playing) Icons.Filled.GraphicEq else Icons.Filled.PlayArrow,
                                contentDescription = "Now playing",
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerBar(
    track: QueueTrack?,
    state: PlayerState,
    volume: Float,
    repeat: Boolean,
    shuffle: Boolean,
    status: String,
    liquidGlass: Boolean,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onVolume: (Float) -> Unit,
    onRepeat: () -> Unit,
    onShuffle: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MobileGutter, vertical = 10.dp)
            .liquidGlassSurface(RoundedCornerShape(32.dp), liquidGlass)
            .padding(horizontal = 18.dp, vertical = 10.dp),
    ) {
        SeekBar(state.positionMs, state.durationMs.coerceAtLeast(track?.durationMs ?: 0), onSeek, compact = true)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).clickable(onClick = onOpen)
                    .padding(end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CoverImage(track?.artworkUrl, Modifier.size(52.dp), CompactRowArtShape)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        track?.title ?: "Nothing playing",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        status.ifBlank { track?.artist ?: "Choose a track" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(onClick = onShuffle) {
                Icon(Icons.Filled.Shuffle, contentDescription = "Shuffle", tint = if (shuffle) Color.White else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onPrevious) {
                Icon(Icons.Filled.SkipPrevious, contentDescription = "Previous", modifier = Modifier.size(30.dp))
            }
            IconButton(
                onClick = onToggle,
                modifier = Modifier.size(52.dp).clip(CircleShape).background(Color.White),
            ) {
                Icon(
                    if (state.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (state.playing) "Pause" else "Play",
                    tint = Color.Black,
                    modifier = Modifier.size(30.dp),
                )
            }
            IconButton(onClick = onNext) {
                Icon(Icons.Filled.SkipNext, contentDescription = "Next", modifier = Modifier.size(30.dp))
            }
            IconButton(onClick = onRepeat) {
                Icon(Icons.Filled.Repeat, contentDescription = "Repeat", tint = if (repeat) Color.White else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(10.dp))
            Icon(Icons.Filled.VolumeUp, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Slider(
                value = volume,
                onValueChange = onVolume,
                modifier = Modifier.width(110.dp),
                colors = sliderColors(),
            )
        }
    }
}

@Composable
private fun SeekBar(positionMs: Long, durationMs: Long, onSeek: (Long) -> Unit, compact: Boolean = false) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val fraction = dragging ?: if (durationMs > 0) {
        (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
    } else {
        0f
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (!compact) {
            Text(formatTime(positionMs), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(
            value = fraction,
            onValueChange = { dragging = it },
            onValueChangeFinished = {
                dragging?.let { if (durationMs > 0) onSeek((it * durationMs).toLong()) }
                dragging = null
            },
            enabled = durationMs > 0,
            modifier = Modifier.weight(1f).padding(horizontal = if (compact) 0.dp else 10.dp),
            colors = sliderColors(),
        )
        if (!compact) {
            Text(formatTime(durationMs), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun sliderColors() = SliderDefaults.colors(
    thumbColor = Color.White,
    activeTrackColor = Color.White,
    inactiveTrackColor = Color.White.copy(alpha = 0.18f),
    disabledThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
    disabledActiveTrackColor = MaterialTheme.colorScheme.onSurfaceVariant,
    disabledInactiveTrackColor = Color.White.copy(alpha = 0.10f),
)

private fun formatTime(milliseconds: Long): String {
    val totalSeconds = (milliseconds / 1000).coerceAtLeast(0)
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}
