package com.lilybloom.music

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.session.MediaController
import com.lilybloom.music.data.PlaylistCoverStore
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.canvas.AppleArtistArtRepository
import com.lilybloom.music.data.canvas.keyColors
import com.lilybloom.music.data.model.BrowseType
import com.lilybloom.music.data.model.DetailPage
import com.lilybloom.music.data.model.MoodGenre
import com.lilybloom.music.data.model.SearchFilter
import com.lilybloom.music.data.model.SearchResult
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.stats.ReplayPeriod
import com.lilybloom.music.playback.PlayerState
import com.lilybloom.music.ui.MainViewModel
import com.lilybloom.music.ui.components.topBarContentPadding
import com.lilybloom.music.ui.navigation.AppNavigator
import com.lilybloom.music.ui.navigation.AppRoute
import com.lilybloom.music.ui.player.GlassStageMode
import com.lilybloom.music.ui.player.findGlassStageActivity
import com.lilybloom.music.ui.player.rememberArtworkColors
import com.lilybloom.music.ui.player.storedPlayerMode
import com.lilybloom.music.ui.replay.ReplayHeroCard
import com.lilybloom.music.ui.replay.ReplayState
import com.lilybloom.music.ui.replay.ReplayStoryPage
import com.lilybloom.music.ui.replay.cards
import com.lilybloom.music.ui.replay.rememberReplayState
import com.lilybloom.music.ui.replay.year.ReplayYear
import com.lilybloom.music.ui.screens.ReplayYearBadge
import com.lilybloom.music.ui.theme.ArtworkPalette
import com.lilybloom.music.ui.theme.rememberArtworkPalette
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** The surface tail of the app composition: menus, downloads, replay, links. */
internal class SurfaceTailState(
    val browseMenuActions: BrowseMenuActions,
    val downloadActions: DownloadActions,
    val listPadding: PaddingValues,
    val detailPalette: ArtworkPalette,
    val replayYear: ReplayYear?,
    val replay: ReplayState,
    val setReplayPeriod: (ReplayPeriod) -> Unit,
    val replayYearBadge: ReplayYearBadge?,
    val replayCards: List<ReplayHeroCard>,
    val linksState: MutableState<Song?>,
    val auroraSongColors: List<Color>,
    val playerSong: Song?,
    val showGlassStageState: MutableState<Boolean>,
    val glassStageDirectState: MutableState<Boolean>,
    val appearanceSubPageBackState: MutableState<Pair<Any, () -> Boolean>?>,
    val canGoBack: Boolean,
    val goBack: () -> Unit,
)

@Composable
internal fun rememberSurfaceTailState(
    viewModel: MainViewModel,
    context: Context,
    menus: MenuDialogStates,
    downloadIdFor: (String?) -> String?,
    navigator: AppNavigator,
    player: PlayerState,
    controller: MediaController?,
    scope: CoroutineScope,
    showQueueNotice: (String) -> Unit,
    topDetail: DetailPage?,
    route: AppRoute?,
    detail: DetailPage?,
    replayStory: ReplayStoryPage?,
    showReplayShare: Boolean,
    selectedTab: Int,
    replayEntryId: Long?,
    yearStoryOpen: Boolean,
    onYearStoryOpen: () -> Unit,
    showNowPlaying: Boolean,
    detailStack: List<DetailPage>,
    selectedMoodGenre: MoodGenre?,
    onSelectedTabChange: (Int) -> Unit,
): SurfaceTailState {
    // ---- Album / playlist menu ----
    val browseMenuActions = BrowseMenuActions(
        viewModel = viewModel,
        context = context,
        openBrowseMenu = menus.openBrowseMenu,
        openSongMenu = menus.openSongMenu,
        downloadIdFor = downloadIdFor,
    )

    val downloadActions = rememberDownloadActions(
        viewModel = viewModel,
        navigator = navigator,
        player = player,
        controller = controller,
        scope = scope,
        showQueueNotice = showQueueNotice,
        onAddonLeftOut = { menus.addonLeftOutOfDownload = it },
        queuePlaylistSongs = { menus.queuePlaylistSongs },
        onQueuePlaylistSongsChange = { menus.queuePlaylistSongs = it },
        queuePlaylistCompletion = { menus.queuePlaylistCompletion },
        onQueuePlaylistCompletionChange = { menus.queuePlaylistCompletion = it },
    )

    val listPadding = PaddingValues(
        top = topBarContentPadding(),
        bottom = if (player.song != null) 210.dp else 140.dp,
    )

    val appleArtVersion by AppleArtistArtRepository.updates.collectAsStateWithLifecycle()
    val disableArtistVideo by AppSettings.disableArtistVideo.collectAsStateWithLifecycle()
    val detailApple = remember(topDetail?.browseId, topDetail?.type, appleArtVersion) {
        topDetail?.takeIf { it.type == BrowseType.ARTIST }
            ?.let { AppleArtistArtRepository.cached(it.browseId) }
    }
    val detailPalette = rememberArtworkPalette(
        imageUrl = detailApple?.heroUrl
            ?: PlaylistCoverStore.modelFor(topDetail?.browseId, topDetail?.thumbnailUrl),
        keyColors = if (disableArtistVideo) detailApple?.stillKeyColors else detailApple?.keyColors(),
    )

    val replayOpen = route == AppRoute.Replay || replayStory != null || showReplayShare ||
        (selectedTab == TAB_LIBRARY && detail == null && route == null)
    val replayPageOpen = replayEntryId != null || replayStory != null || showReplayShare
    val (replay, setReplayPeriod) = rememberReplayState(replayOpen, replayPageOpen)
    val replayYear = com.lilybloom.music.ui.replay.year.rememberReplayYear(
        active = selectedTab == TAB_HOME || yearStoryOpen,
    )
    val replayYearDescription = replayYear?.let {
        stringResource(R.string.replay_year_open, it.year.toString())
    }
    val replayYearBadge = remember(replayYear, replayYearDescription) {
        replayYear?.let { year ->
            com.lilybloom.music.ui.screens.ReplayYearBadge(
                year = year.year,
                artworkUrl = year.data.summary.songs.firstOrNull()?.song?.thumbnailUrl,
                contentDescription = replayYearDescription.orEmpty(),
                onOpen = { onYearStoryOpen() },
            )
        }
    }
    LaunchedEffect(yearStoryOpen, replayStory) {
        if (yearStoryOpen || replayStory != null) controller?.pause()
    }
    val replayCards = remember(replay.summary) {
        replay.summary?.takeUnless { it.isEmpty }?.cards(context).orEmpty()
    }

    val playerShowing = showNowPlaying
    val linksState = remember { mutableStateOf<Song?>(null) }
    var links by linksState
    LaunchedEffect(player.song?.videoId, playerShowing) {
        links = null
        menus.linksLoading = false
        if (!playerShowing) return@LaunchedEffect
        val current = player.song ?: return@LaunchedEffect
        if (current.albumId != null && current.artistId != null && current.artists.isNotEmpty()) {
            return@LaunchedEffect
        }
        menus.linksLoading = true
        links = YtMusicRepository.trackLinks(current.videoId).getOrNull()
        menus.linksLoading = false
    }
    val auroraSongColors = rememberArtworkColors(player.song?.artworkAt(256)).colors
    val playerSong = player.song?.let { current ->
        val extra = links?.takeIf { it.videoId == current.videoId } ?: return@let current
        current.copy(
            artistId = current.artistId ?: extra.artistId,
            artists = if (current.artists.size >= extra.artists.size) {
                current.artists
            } else {
                extra.artists
            },
            artist = current.artist.ifBlank { extra.artist },
            albumId = current.albumId ?: extra.albumId,
            albumName = current.albumName ?: extra.albumName,
        )
    }
    LaunchedEffect(playerSong) {
        if (playerSong != null && menus.songActions?.videoId == playerSong.videoId) {
            menus.songActions = playerSong
        }
    }

    val showGlassStageState = remember { mutableStateOf(false) }
    var showGlassStage by showGlassStageState
    val glassStageDirectState = remember { mutableStateOf(false) }
    var glassStageDirect by glassStageDirectState
    // The forced player orientation belongs to the player alone:
    // expanding reapplies the remembered mode, and closing the player
    // (with Glass Stage not up) hands orientation back to the sensor,
    // so Classic or Portrait never leaks into the rest of the app.
    LaunchedEffect(showNowPlaying) {
        val activity = context.findGlassStageActivity()
        if (showNowPlaying) {
            when (storedPlayerMode(
                context.getSharedPreferences("glass_stage", android.content.Context.MODE_PRIVATE)
                    .getString("last_mode", null),
            )) {
                GlassStageMode.GlassStage -> {
                    glassStageDirect = true
                    showGlassStage = true
                }
                GlassStageMode.Classic -> activity?.requestedOrientation =
                    android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                GlassStageMode.Portrait -> activity?.requestedOrientation =
                    android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                null -> Unit
            }
        } else if (!showGlassStage) {
            activity?.requestedOrientation =
                android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
    LaunchedEffect(showGlassStage) {
        if (!showGlassStage && !showNowPlaying) {
            context.findGlassStageActivity()?.requestedOrientation =
                android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    val appearanceSubPageBackState = remember {
        mutableStateOf<Pair<Any, () -> Boolean>?>(null)
    }
    var appearanceSubPageBack by appearanceSubPageBackState

    val canGoBack = navigator.entries.isNotEmpty() || detailStack.isNotEmpty() ||
        selectedMoodGenre != null || selectedTab != TAB_HOME
    val goBack: () -> Unit = {
        if (appearanceSubPageBack?.second?.invoke() != true &&
            !navigator.pop() && !viewModel.closeMoodGenre()
        ) {
            onSelectedTabChange(TAB_HOME)
        }
    }

    return SurfaceTailState(
        browseMenuActions, downloadActions, listPadding, detailPalette,
        replayYear, replay, setReplayPeriod, replayYearBadge, replayCards,
        linksState, auroraSongColors, playerSong, showGlassStageState,
        glassStageDirectState, appearanceSubPageBackState, canGoBack, goBack,
    )
}

internal fun uploadSongsToWebDav(
    context: Context,
    scope: CoroutineScope,
    showQueueNotice: (String) -> Unit,
    topDetail: DetailPage?,
    viewModel: MainViewModel,
    songs: List<Song>,
) {
    scope.launch {
        val summary = com.lilybloom.music.data.webdav.WebDavUploads.upload(context, songs)
        if (summary.total > 0) {
            showQueueNotice(
                context.getString(
                    R.string.webdav_upload_summary,
                    summary.uploaded,
                    summary.skipped,
                    summary.failed,
                ),
            )
        }
        if (summary.uploaded > 0 &&
            topDetail?.browseId == com.lilybloom.music.data.webdav.WebDavConfig.BROWSE_ID
        ) {
            viewModel.reloadLocalDetail(com.lilybloom.music.data.webdav.WebDavConfig.BROWSE_ID)
        }
    }
}

/** Opens an artist or release page given its browse id — or, failing that, its name. */
internal fun openDetailByName(
    context: Context,
    viewModel: MainViewModel,
    scope: CoroutineScope,
    browseId: String?,
    name: String,
    subtitle: String?,
    type: BrowseType,
    artwork: String? = null,
) {
    if (browseId != null) {
        val credit = subtitle ?: context.getString(
            if (type == BrowseType.ARTIST) R.string.artist else R.string.album,
        )
        viewModel.openDetail(browseId, name, credit, artwork, type)
        return
    }
    scope.launch {
        val filter = if (type == BrowseType.ARTIST) {
            SearchFilter.ARTISTS
        } else {
            SearchFilter.ALBUMS
        }
        val query = listOfNotNull(name, subtitle).joinToString(" ")
        val hit = YtMusicRepository.search(query, filter).getOrNull()
            ?.filterIsInstance<SearchResult.Browse>()
            ?.firstOrNull()
            ?.item
        if (hit == null) {
            Toast.makeText(
                context,
                context.getString(R.string.couldnt_find, name),
                Toast.LENGTH_SHORT,
            ).show()
        } else {
            viewModel.openDetail(
                hit.browseId,
                hit.title,
                hit.subtitle,
                hit.thumbnailUrl ?: artwork,
                hit.type,
            )
        }
    }
}
