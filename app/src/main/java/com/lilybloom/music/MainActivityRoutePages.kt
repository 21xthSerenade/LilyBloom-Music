package com.lilybloom.music

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lilybloom.music.auth.WebSessionMode
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.model.Account
import com.lilybloom.music.data.model.BrowseType
import com.lilybloom.music.data.model.DetailPage
import com.lilybloom.music.data.LocalGroup
import com.lilybloom.music.data.model.HomeShelf
import com.lilybloom.music.data.model.LibraryState
import com.lilybloom.music.data.stats.ReplayPeriod
import com.lilybloom.music.download.SavedCollection
import com.lilybloom.music.playback.PlayerState
import com.lilybloom.music.data.model.LikeStatus
import com.lilybloom.music.data.model.PlaybackSourceType
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.UiState
import com.lilybloom.music.data.model.UserPlaylist
import kotlinx.coroutines.CoroutineScope
import com.lilybloom.music.data.model.durationMillis
import com.lilybloom.music.data.settings.BitPerfectMode
import com.lilybloom.music.ui.navigation.AppRoute
import com.lilybloom.music.ui.lyricvideo.LyricVideoScreen
import com.lilybloom.music.ui.poster.PosterScreen
import com.lilybloom.music.ui.screens.EqualizerPresetPage
import com.lilybloom.music.ui.screens.SettingsChoicePage
import com.lilybloom.music.ui.screens.WearOsScreen
import com.lilybloom.music.ui.screens.DriveBackupScreen
import com.lilybloom.music.ui.screens.DriveDevicesScreen
import com.lilybloom.music.ui.screens.DriveBackupAlerts
import com.lilybloom.music.ui.screens.AccountAndScrobblingScreen
import com.lilybloom.music.ui.screens.DiscordDialog
import com.lilybloom.music.ui.screens.DiscordScreen
import com.lilybloom.music.ui.screens.EqualizerScreen
import com.lilybloom.music.ui.screens.HistoryScreen
import com.lilybloom.music.ui.screens.CACHE_FOLDER_BROWSE_ID
import com.lilybloom.music.ui.screens.HISTORY_BROWSE_ID
import com.lilybloom.music.ui.screens.ListenTogetherScreen
import com.lilybloom.music.ui.screens.SettingsCategory
import com.lilybloom.music.ui.screens.SettingsScreen
import com.lilybloom.music.ui.screens.SourcesScreen
import com.lilybloom.music.ui.screens.SpotifyLibraryScreen
import com.lilybloom.music.data.spotify.SPOTIFY_PAGE_PREFIX
import com.lilybloom.music.playback.QueueShuffle
import com.lilybloom.music.playback.QueueSource
import com.lilybloom.music.playback.cast.CastController
import com.lilybloom.music.playback.contextEntryKey
import com.lilybloom.music.download.Downloads
import com.lilybloom.music.ui.components.BrowseTarget
import com.lilybloom.music.ui.components.DownloadManagerPage
import com.lilybloom.music.data.PlaylistCoverStore
import com.lilybloom.music.ui.components.withPlaylistCovers
import com.lilybloom.music.ui.components.ReorderPlaylistPage
import com.lilybloom.music.ui.MainViewModel
import com.lilybloom.music.ui.navigation.AppNavigator
import com.lilybloom.music.data.sources.SourceConfig
import com.lilybloom.music.ui.components.topBarHeight
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.model.TopPickMood
import com.lilybloom.music.ui.screens.MoodGridPage
import com.lilybloom.music.ui.screens.DetailScreen
import com.lilybloom.music.ui.screens.LocalFolder
import com.lilybloom.music.ui.screens.LocalFolderState
import com.lilybloom.music.ui.screens.LocalFolderTab
import com.lilybloom.music.data.settings.LibraryViewType
import com.lilybloom.music.data.settings.LocalMusicSort
import com.lilybloom.music.ui.screens.LibraryGridPage
import com.lilybloom.music.data.settings.SongSort
import com.lilybloom.music.ui.replay.ReplayScreen
import com.lilybloom.music.ui.replay.ReplayStoryPage
import com.lilybloom.music.ui.replay.ReplayState
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.launch

/** Sources, downloads, Wear OS, Drive backup and Listen Together routes. */
@Composable
internal fun ServiceRoutesPage(
    pageRoute: AppRoute,
    navigator: AppNavigator,
    signedIn: Boolean,
    activeJamInviteCode: String?,
    activeJamInviteServer: String?,
    driveAlerts: DriveBackupAlerts,
    contentPadding: PaddingValues,
    onEditingSource: (SourceConfig?) -> Unit,
    onChoosingSourceQuality: (SourceConfig?) -> Unit,
    onEditingSourceProxy: (SourceConfig?) -> Unit,
    onShowWebDavEditor: () -> Unit,
    onShowSmbEditor: () -> Unit,
    onConfirmJioSaavn: () -> Unit,
    onInviteHandled: () -> Unit,
    onWebSessionChange: (WebSessionMode?) -> Unit,
    onEditingPartyServer: () -> Unit,
) {
    if (pageRoute == AppRoute.Sources) {
        SourcesScreen(
            contentPadding = contentPadding,
            onEditSource = onEditingSource,
            onChooseSourceQuality = onChoosingSourceQuality,
            onEditSourceProxy = onEditingSourceProxy,
            onEditWebDav = onShowWebDavEditor,
            onEditSmb = onShowSmbEditor,
            onConfirmJioSaavn = onConfirmJioSaavn,
        )
    } else if (pageRoute == AppRoute.Downloads) {
        DownloadManagerPage(
            onCleared = { navigator.pop() },
            contentPadding = contentPadding,
        )
    } else if (pageRoute == AppRoute.WearOs) {
        WearOsScreen(contentPadding = contentPadding)
    } else if (pageRoute == AppRoute.DriveBackup) {
        DriveBackupScreen(
            contentPadding = contentPadding,
            onOpenDevices = { navigator.push(AppRoute.DriveDevices) },
            onConfirmDisconnect = { driveAlerts.disconnect = true },
            onConfirmRemove = { driveAlerts.remove = it },
            onRename = { driveAlerts.renaming = it },
        )
    } else if (pageRoute == AppRoute.DriveDevices) {
        DriveDevicesScreen(
            contentPadding = contentPadding,
            onConfirmRestore = { driveAlerts.restore = it },
            onDone = { navigator.pop() },
        )
    } else if (pageRoute == AppRoute.ListenTogether) {
        ListenTogetherScreen(
            signedIn = signedIn,
            inviteCode = activeJamInviteCode,
            inviteServer = activeJamInviteServer,
            onInviteHandled = onInviteHandled,
            onSignIn = {
                navigator.clear()
                onWebSessionChange(WebSessionMode.SIGN_IN)
            },
            onBack = { navigator.pop() },
            contentPadding = contentPadding,
            onEditServer = onEditingPartyServer,
        )
    }
}

/** Poster, lyric-video, equalizer and settings-choice routes. */
@Composable
internal fun StudioRoutesPage(
    pageRoute: AppRoute,
    playerSong: Song?,
    recent: List<Song>,
    library: List<Song>,
    hazeState: HazeState,
    navigator: AppNavigator,
    contentPadding: PaddingValues,
    onConfirmBitPerfect: (BitPerfectMode) -> Unit,
) {
    if (pageRoute is AppRoute.Poster) {
        PosterScreen(
            seed = pageRoute.seed ?: playerSong,
            seeds = pageRoute.seeds,
            recent = recent,
            library = library,
            // The studio is full-screen: no room is reserved under it for the tab bar and mini
            // player, which are not drawn while it is up — that reserved band was the empty block
            // cutting the export and share buttons off.
            contentPadding = PaddingValues(
                top = topBarHeight() + 4.dp,
                bottom = WindowInsets.navigationBars
                    .asPaddingValues()
                    .calculateBottomPadding(),
            ),
        )
    } else if (pageRoute is AppRoute.LyricVideo) {
        LyricVideoScreen(
            song = pageRoute.song,
            durationMs = pageRoute.durationMs,
            positionMs = pageRoute.positionMs,
            hazeState = hazeState,
            contentPadding = PaddingValues(
                top = topBarHeight() + 4.dp,
            ),
            onClose = { navigator.pop() },
        )
    } else if (pageRoute == AppRoute.Equalizer) {
        EqualizerScreen(
            contentPadding = contentPadding,
            onOpenPresets = { navigator.push(AppRoute.EqualizerPresets) },
        )
    } else if (pageRoute == AppRoute.EqualizerPresets) {
        EqualizerPresetPage(
            onChosen = { navigator.pop() },
            contentPadding = contentPadding,
        )
    } else if (pageRoute is AppRoute.SettingsChoice) {
        SettingsChoicePage(
            choice = pageRoute.choice,
            onChosen = { navigator.pop() },
            onConfirmBitPerfect = onConfirmBitPerfect,
            contentPadding = contentPadding,
        )
    }
}

/** Next registered Appearance sub-page back handler, or null when cleared. */
internal fun nextAppearanceBack(
    current: Pair<Any, () -> Boolean>?,
    token: Any,
    handler: (() -> Boolean)?,
): Pair<Any, () -> Boolean>? = when {
    handler != null -> token to handler
    current?.first == token -> null
    else -> current
}

/** The Settings route, main page and category pages alike. */
@Composable
internal fun SettingsRoutePage(
    section: SettingsCategory?,
    navigator: AppNavigator,
    viewModel: MainViewModel,
    windowWidth: Dp,
    signedIn: Boolean,
    account: Account?,
    contentPadding: PaddingValues,
    onAppearanceSubPageBackChange: (Any, (() -> Boolean)?) -> Unit,
    onWebSessionChange: (WebSessionMode?) -> Unit,
    onReplayLandingPageChange: (ReplayStoryPage) -> Unit,
    onShowLyricsSources: () -> Unit,
    onShowHomeLayoutEditor: () -> Unit,
    onShowTranslationLanguage: () -> Unit,
    onShowSpotifyCanvasAuth: () -> Unit,
    onShowAppLanguage: () -> Unit,
    onEditingSignatureApi: () -> Unit,
    onShowProxyEditor: () -> Unit,
    onConfirmBitPerfect: (BitPerfectMode) -> Unit,
    onConfirmFixedVolume: () -> Unit,
) {
    SettingsScreen(
        section = section,
        onOpenSection = { navigator.push(AppRoute.SettingsSection(it)) },
        onAppearanceSubPageBackChange = onAppearanceSubPageBackChange,
        onOpenChoice = { navigator.push(AppRoute.SettingsChoice(it)) },
        windowWidth = windowWidth,
        signedIn = signedIn,
        account = account,
        onSignIn = {
            navigator.clear()
            onWebSessionChange(WebSessionMode.SIGN_IN)
        },
        onSignOut = { viewModel.signOut() },
        onAccountScrobbling = { navigator.push(AppRoute.AccountScrobbling) },
        onEqualizer = { navigator.push(AppRoute.Equalizer) },
        onOpenReplay = {
            onReplayLandingPageChange(ReplayStoryPage.INTRO)
            navigator.push(AppRoute.Replay)
        },
        onDriveBackup = { navigator.push(AppRoute.DriveBackup) },
        onLyricsSources = onShowLyricsSources,
        onCustomizeHome = onShowHomeLayoutEditor,
        onTranslationLanguage = onShowTranslationLanguage,
        onSources = { navigator.push(AppRoute.Sources) },
        onListenTogether = { navigator.push(AppRoute.ListenTogether) },
        onWearOs = { navigator.push(AppRoute.WearOs) },
        onSpotifyCanvasAuth = onShowSpotifyCanvasAuth,
        onAppLanguage = onShowAppLanguage,
        onEditSignatureApi = onEditingSignatureApi,
        onEditProxy = onShowProxyEditor,
        onConfirmBitPerfect = onConfirmBitPerfect,
        onConfirmFixedVolume = onConfirmFixedVolume,
        contentPadding = contentPadding,
    )
}
