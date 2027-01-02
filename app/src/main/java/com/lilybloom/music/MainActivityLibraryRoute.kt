package com.lilybloom.music

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material.icons.rounded.History
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lilybloom.music.auth.WebSessionMode
import com.lilybloom.music.data.model.Account
import com.lilybloom.music.data.model.BrowseType
import com.lilybloom.music.data.stats.ReplayPeriod
import com.lilybloom.music.playback.PlayerState
import com.lilybloom.music.data.model.LikeStatus
import com.lilybloom.music.data.model.PlaybackSourceType
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.UiState
import com.lilybloom.music.ui.navigation.AppRoute
import com.lilybloom.music.ui.screens.AccountAndScrobblingScreen
import com.lilybloom.music.ui.screens.DiscordDialog
import com.lilybloom.music.ui.screens.DiscordScreen
import com.lilybloom.music.ui.screens.HistoryScreen
import com.lilybloom.music.ui.screens.HISTORY_BROWSE_ID
import com.lilybloom.music.ui.screens.SpotifyLibraryScreen
import com.lilybloom.music.data.spotify.SPOTIFY_PAGE_PREFIX
import com.lilybloom.music.playback.QueueShuffle
import com.lilybloom.music.playback.QueueSource
import com.lilybloom.music.data.PlaylistCoverStore
import com.lilybloom.music.ui.components.withPlaylistCovers
import com.lilybloom.music.ui.MainViewModel
import com.lilybloom.music.ui.navigation.AppNavigator
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.model.TopPickMood
import com.lilybloom.music.ui.screens.MoodGridPage
import com.lilybloom.music.ui.screens.LibraryGridPage
import com.lilybloom.music.ui.replay.ReplayScreen
import com.lilybloom.music.ui.replay.ReplayStoryPage
import com.lilybloom.music.ui.replay.ReplayState

/** History, library show-all, moods, Replay, Spotify. */
@Composable
internal fun LibraryRoutesPage(
    pageRoute: AppRoute?,
    darkTheme: Boolean,
    auroraSongColors: List<Color>,
    reducePlayerMotion: Boolean,
    showNowPlaying: Boolean,
    appForeground: Boolean,
    historyState: UiState<List<Song>>,
    historyListState: LazyListState,
    player: PlayerState,
    historyLabel: String,
    onMenuFromHistory: () -> Unit,
    openSongMenu: (Song) -> Unit,
    onSongSwipe: (Song) -> Unit,
    viewModel: MainViewModel,
    libraryShowAllGridState: LazyGridState,
    onLibraryItemClick: (ShelfItem) -> Unit,
    onBrowseLongPress: (ShelfItem) -> Unit,
    onCreatingPlaylist: () -> Unit,
    moodsGridState: LazyGridState,
    playMood: (TopPickMood, String) -> Unit,
    replay: ReplayState,
    account: Account?,
    setReplayPeriod: (ReplayPeriod) -> Unit,
    onReplayStoryChange: (ReplayStoryPage?) -> Unit,
    playRadio: (Song, QueueSource) -> Unit,
    replayLabel: String,
    openByName: (String?, String, String?, BrowseType, String?) -> Unit,
    onReplaySharePageChange: (ReplayStoryPage?) -> Unit,
    onShowReplayShare: () -> Unit,
    replayListState: LazyListState,
    replayLandingPage: ReplayStoryPage,
    onShowSpotifyLogin: () -> Unit,
    onShowSpotifyCanvasAuth: () -> Unit,
    onShowDiscordLogin: () -> Unit,
    onDiscordDialogChange: (DiscordDialog?) -> Unit,
    signedIn: Boolean,
    selectedChannelName: String?,
    navigator: AppNavigator,
    onWebSessionChange: (WebSessionMode?) -> Unit,
    onShowAccountSelector: () -> Unit,
    onShowListenBrainzLogin: () -> Unit,
    onShowLastfmLogin: () -> Unit,
    onShowResonanceLogin: () -> Unit,
    onShowWebDavEditor: () -> Unit,
    onShowSmbEditor: () -> Unit,
    playFrom: (List<Song>, Int, QueueSource) -> Unit,
    onCollectionImageMenu: (ShelfItem) -> Unit,
    contentPadding: PaddingValues,
) {
    val context = LocalContext.current
    val listPadding = contentPadding
    if (pageRoute == AppRoute.History) {
        // Outer content already draws the ambient background.
        Box(Modifier.fillMaxSize()) {
        HistoryScreen(
            state = historyState,
            listState = historyListState,
            currentSong = player.song,
            isPlaying = player.isPlaying,
            onSongClick = { songs, index ->
                playFrom(songs, index, QueueSource(historyLabel, PlaybackSourceType.HISTORY))
            },
            onSongLongPress = { song ->
                onMenuFromHistory()
                openSongMenu(song)
            },
            onSongSwipe = onSongSwipe,
            onPlay = { songs ->
                if (songs.isNotEmpty()) {
                    QueueShuffle.disableForNextQueue()
                    playFrom(songs, 0, QueueSource(historyLabel, PlaybackSourceType.HISTORY))
                }
            },
            onShuffle = { songs ->
                if (songs.isNotEmpty()) {
                    QueueShuffle.enableForNextQueue()
                    playFrom(
                        songs, songs.indices.random(),
                        QueueSource(historyLabel, PlaybackSourceType.HISTORY),
                    )
                }
            },
            onArtistClick = { id, name ->
                openByName(id, name, null, BrowseType.ARTIST, null)
            },
            onCollectionImageMenu = {
                onCollectionImageMenu(
                    ShelfItem(
                        title = historyLabel,
                        subtitle = context.getString(R.string.listening_history),
                        thumbnailUrl = null,
                        videoId = null,
                        browseId = HISTORY_BROWSE_ID,
                    ),
                )
            },
            contentPadding = listPadding,
        )
        }
    } else if (pageRoute is AppRoute.LibraryShowAll) {
        val coverVersions by PlaylistCoverStore.versions.collectAsStateWithLifecycle()
        val shelfWithCovers = remember(pageRoute.shelf, coverVersions) {
            pageRoute.shelf.withPlaylistCovers()
        }
        shelfWithCovers.let { shelf ->
            LibraryGridPage(
                shelf = shelf,
                gridState = libraryShowAllGridState,
                onItemClick = onLibraryItemClick,
                onItemLongPress = onBrowseLongPress,
                onNewPlaylist = if (shelf.title == YtMusicRepository.PLAYLISTS_SHELF) {
                    { onCreatingPlaylist() }
                } else {
                    null
                },
                contentPadding = listPadding,
            )
        }
    } else if (pageRoute == AppRoute.Moods) {
        MoodGridPage(
            gridState = moodsGridState,
            onClick = playMood,
            contentPadding = listPadding,
        )
    } else if (pageRoute == AppRoute.Replay) {
        ReplayScreen(
            state = replay,
            holder = account?.name.orEmpty(),
            onPeriodChange = setReplayPeriod,
            onOpenStory = { onReplayStoryChange(it) },
            onPlaySong = { song ->
                playRadio(song, QueueSource(replayLabel, PlaybackSourceType.REPLAY))
            },
            onOpenArtist = { id, name ->
                openByName(id, name, null, BrowseType.ARTIST, null)
            },
            onOpenAlbum = { id, title, artist, art ->
                openByName(id, title, artist, BrowseType.ALBUM, art)
            },
            onShare = {
                onReplaySharePageChange(null)
                onShowReplayShare()
            },
            contentPadding = listPadding,
            listState = replayListState,
            landingPage = replayLandingPage,
        )
    } else if (pageRoute == AppRoute.Spotify) {
        SpotifyLibraryScreen(
            onOpenPlaylist = { playlist ->
                viewModel.openDetail(
                    browseId = SPOTIFY_PAGE_PREFIX + playlist.id,
                    title = playlist.name,
                    subtitle = playlist.owner ?: context.getString(R.string.spotify),
                    thumbnailUrl = playlist.imageUrl,
                    type = BrowseType.PLAYLIST,
                )
            },
            onOpenLogin = { onShowSpotifyLogin() },
            onOpenTokenSetup = { onShowSpotifyCanvasAuth() },
            contentPadding = listPadding,
        )
    } else if (pageRoute == AppRoute.Discord) {
        DiscordScreen(
            song = player.song,
            positionMs = player.position.positionMs,
            durationMs = player.durationMs,
            onOpenLogin = { onShowDiscordLogin() },
            onOpenDialog = { onDiscordDialogChange(it) },
            contentPadding = listPadding,
        )
    } else if (pageRoute == AppRoute.AccountScrobbling) {
        val libraryState by viewModel.library.collectAsStateWithLifecycle()
        val likeStatuses by viewModel.likeStatuses.collectAsStateWithLifecycle()
        val accountPlaylists by viewModel.playlists.collectAsStateWithLifecycle()
        val accountPlaylistsLoading by viewModel.playlistsLoading.collectAsStateWithLifecycle()
        AccountAndScrobblingScreen(
            signedIn = signedIn,
            account = account,
            channelName = selectedChannelName,
            likedCount = when {
                !signedIn -> 0
                libraryState is UiState.Success ->
                    likeStatuses.values.count { it == LikeStatus.LIKE }
                else -> null
            },
            playlistCount = when {
                !signedIn -> 0
                accountPlaylistsLoading && accountPlaylists.isEmpty() -> null
                else -> accountPlaylists.size
            },
            onSignIn = {
                navigator.clear()
                onWebSessionChange(WebSessionMode.SIGN_IN)
            },
            onSwitchChannel = {
                viewModel.loadChannels()
                onShowAccountSelector()
            },
            onSignOut = { viewModel.signOut() },
            onOpenListenBrainzLogin = { onShowListenBrainzLogin() },
            onOpenLastfmLogin = { onShowLastfmLogin() },
            onOpenResonanceLogin = { onShowResonanceLogin() },
            onOpenDiscord = { navigator.push(AppRoute.Discord) },
            onOpenSpotify = { navigator.push(AppRoute.Spotify) },
            onOpenWebDav = onShowWebDavEditor,
            onOpenSmb = onShowSmbEditor,
            contentPadding = listPadding,
        )
    }
}
