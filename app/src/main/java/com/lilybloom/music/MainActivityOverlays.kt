package com.lilybloom.music

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lilybloom.music.auth.GoogleAccountSession
import com.lilybloom.music.auth.WebSessionMode
import com.lilybloom.music.auth.YtMusicLoginScreen
import com.lilybloom.music.data.AppUpdateChecker
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.model.Account
import com.lilybloom.music.data.model.DetailPage
import com.lilybloom.music.data.model.HomeShelf
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.UiState
import kotlinx.coroutines.CoroutineScope
import com.lilybloom.music.data.model.durationMillis
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.BitPerfectMode
import com.lilybloom.music.ui.components.AccountProfileSelector
import com.lilybloom.music.ui.navigation.AppRoute
import com.lilybloom.music.ui.screens.DriveBackupAlerts
import com.lilybloom.music.ui.screens.DiscordDialog
import com.lilybloom.music.ui.screens.SettingsChoiceKind
import com.lilybloom.music.ui.MainViewModel
import com.lilybloom.music.ui.navigation.AppNavigator
import com.lilybloom.music.data.sources.SourceConfig
import com.lilybloom.music.data.sources.SourceRegistry
import com.lilybloom.music.ui.components.ListenBrainzTokenAlert
import com.lilybloom.music.ui.components.ResonanceLoginDialog
import com.lilybloom.music.ui.components.AppLanguageDialog
import com.lilybloom.music.ui.components.TranslationLanguageDialog
import com.lilybloom.music.ui.components.VideoQualityPromptDialog
import com.lilybloom.music.ui.components.shouldShowVideoQualityPrompt
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.ui.components.LyricsSourcesDialog
import androidx.compose.ui.unit.IntOffset
import com.lilybloom.music.data.settings.LibraryViewType
import com.lilybloom.music.data.settings.LocalMusicSort
import com.lilybloom.music.data.settings.SongSort
import com.lilybloom.music.ui.onboarding.OnboardingScreen
import dev.chrisbanes.haze.HazeState

/** Everything drawn over the whole window at the root. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RootOverlaysHost(
    onboardingShown: MutableTransitionState<Boolean>,
    signedIn: Boolean,
    account: Account?,
    webSession: WebSessionMode?,
    onWebSessionChange: (WebSessionMode?) -> Unit,
    googleAccounts: List<GoogleAccountSession>,
    activeAccountId: String?,
    viewModel: MainViewModel,
    navigator: AppNavigator,
    onSelectedTabChange: (Int) -> Unit,
    showUpdateDialog: Boolean,
    onShowUpdateDialogChange: (Boolean) -> Unit,
    onboardingComplete: Boolean,
    playerIsPlaying: Boolean,
    playerHasSong: Boolean,
    onOpenVideoQualitySettings: () -> Unit,
    updateNotice: AppUpdateChecker.UpdateInfo?,
    hazeState: HazeState,
    showLyricsSources: Boolean,
    onShowLyricsSourcesChange: (Boolean) -> Unit,
    showHomeLayoutEditor: Boolean,
    onShowHomeLayoutEditorChange: (Boolean) -> Unit,
    visibleHomeState: UiState<List<HomeShelf>>,
    hideTopPicks: Boolean,
    hideHomeMoods: Boolean,
    songSortMenuOpen: Boolean,
    onSongSortMenuOpenChange: (Boolean) -> Unit,
    songSort: SongSort,
    detail: DetailPage?,
    folderMenuOpen: Boolean,
    onFolderMenuOpenChange: (Boolean) -> Unit,
    folderSortOf: (String) -> LocalMusicSort,
    folderViewTypeOf: (String) -> LibraryViewType,
    showAccountSelector: Boolean,
    onShowAccountSelectorChange: (Boolean) -> Unit,
    activeProfileId: String?,
    showAppLanguage: Boolean,
    onShowAppLanguageChange: (Boolean) -> Unit,
    showTranslationLanguage: Boolean,
    onShowTranslationLanguageChange: (Boolean) -> Unit,
    showListenBrainzLogin: Boolean,
    onShowListenBrainzLoginChange: (Boolean) -> Unit,
    listenBrainzToken: String,
    showResonanceLogin: Boolean,
    onShowResonanceLoginChange: (Boolean) -> Unit,
    showLastfmLogin: Boolean,
    onShowLastfmLoginChange: (Boolean) -> Unit,
    showWebDavEditor: Boolean,
    onShowWebDavEditorChange: (Boolean) -> Unit,
    showSmbEditor: Boolean,
    onShowSmbEditorChange: (Boolean) -> Unit,
    showDiscordLogin: Boolean,
    onShowDiscordLoginChange: (Boolean) -> Unit,
    showSpotifyLogin: Boolean,
    onShowSpotifyLoginChange: (Boolean) -> Unit,
    showSpotifyCanvasAuth: Boolean,
    onShowSpotifyCanvasAuthChange: (Boolean) -> Unit,
    discordDialog: DiscordDialog?,
    onDiscordDialogChange: (DiscordDialog?) -> Unit,
    editingPartyServer: Boolean,
    onEditingPartyServerChange: (Boolean) -> Unit,
    editingSignatureApi: Boolean,
    onEditingSignatureApiChange: (Boolean) -> Unit,
    editingSource: SourceConfig?,
    onEditingSourceChange: (SourceConfig?) -> Unit,
    scope: CoroutineScope,
    showProxyEditor: Boolean,
    onShowProxyEditorChange: (Boolean) -> Unit,
    editingSourceProxy: SourceConfig?,
    onEditingSourceProxyChange: (SourceConfig?) -> Unit,
    choosingSourceQuality: SourceConfig?,
    onChoosingSourceQualityChange: (SourceConfig?) -> Unit,
    confirmJioSaavn: Boolean,
    onConfirmJioSaavnChange: (Boolean) -> Unit,
    confirmBitPerfect: BitPerfectMode?,
    onConfirmBitPerfectChange: (BitPerfectMode?) -> Unit,
    driveAlerts: DriveBackupAlerts,
    confirmFixedVolume: Boolean,
    onConfirmFixedVolumeChange: (Boolean) -> Unit,
    blockedAddonSong: Song?,
    onBlockedAddonSongChange: (Song?) -> Unit,
    addonLeftOutOfDownload: Pair<String, SourceRegistry.DownloadExclusion>?,
    onAddonLeftOutOfDownloadChange: (Pair<String, SourceRegistry.DownloadExclusion>?) -> Unit,
    inOwnWindow: Boolean,
) {
    AnimatedVisibility(
        visibleState = onboardingShown,
        enter = EnterTransition.None,
        exit = slideOutVertically(
            tween<IntOffset>(durationMillis = 560, easing = OnboardingDismissEasing),
        ) { it },
    ) {
        OnboardingScreen(
            signedIn = signedIn,
            initialName = remember {
                ListenTogether.nickname().ifBlank { account?.name.orEmpty() }
            },
            onNameChosen = ListenTogether::setNickname,
            onSignIn = { onWebSessionChange(WebSessionMode.SIGN_IN) },
            onFinish = AppSettings::setOnboardingComplete,
        )
    }

    // ---- Google sign-in (full screen WebView) ----
    webSession?.let { mode ->
        BackHandler { onWebSessionChange(null) }
        var captureRequest by remember(mode) { mutableIntStateOf(0) }
        var captureFailed by remember(mode) { mutableStateOf(false) }
        var pageReady by remember(mode) { mutableStateOf(false) }
        var confirmingProfile by remember(mode) { mutableStateOf(false) }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { onWebSessionChange(null) }) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.close),
                            tint = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = when (mode) {
                                WebSessionMode.SIGN_IN -> stringResource(R.string.sign_in_youtube_music)
                                WebSessionMode.SWITCH_CHANNEL -> stringResource(R.string.choose_profile)
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        if (pageReady) {
                            Text(
                                text = if (captureFailed) {
                                     stringResource(R.string.profile_unavailable)
                                 } else {
                                     stringResource(R.string.switch_profile_hint)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                            )
                        }
                    }
                    if (pageReady) {
                        TextButton(onClick = {
                            captureFailed = false
                            confirmingProfile = true
                            captureRequest++
                        }, enabled = !confirmingProfile) {
                            Text(
                                if (confirmingProfile) stringResource(R.string.checking)
                                else stringResource(R.string.use_this_profile),
                            )
                        }
                    }
                }
                YtMusicLoginScreen(
                    mode = mode,
                    initialCookie = if (mode == WebSessionMode.SWITCH_CHANNEL) {
                        googleAccounts.firstOrNull { it.accountId == activeAccountId }?.cookie
                    } else null,
                    captureRequest = captureRequest,
                    onPageReady = { pageReady = it },
                    onCaptureUnavailable = {
                        confirmingProfile = false
                        captureFailed = true
                    },
                    onCaptured = { session ->
                        viewModel.onWebSession(session, mode) { accepted ->
                            confirmingProfile = false
                            if (accepted) {
                                onWebSessionChange(null)
                                if (mode == WebSessionMode.SIGN_IN) {
                                    navigator.clear()
                                    onSelectedTabChange(TAB_LIBRARY)
                                }
                            } else {
                                captureFailed = true
                            }
                        }
                    },
                )
            }
        }
    }

    if (showUpdateDialog && onboardingComplete) {
        updateNotice?.let { update ->
            UpdateDialogHost(update, hazeState, onClose = { onShowUpdateDialogChange(false) })
        }
    }

    // One-time metered Video choice on first play; the song keeps playing
    // behind the card and Settings can change the saved mode anytime.
    val videoQualityChosen by AppSettings.videoQualityPromptChosen
        .collectAsStateWithLifecycle()
    val meteredConnection by AppSettings.meteredConnection
        .collectAsStateWithLifecycle()
    val videoQualityMode by AppSettings.videoQualityCellular
        .collectAsStateWithLifecycle()
    var videoQualityPromptShown by remember { mutableStateOf(false) }
    val videoQualityPromptDue = shouldShowVideoQualityPrompt(
        chosen = videoQualityChosen,
        onboardingComplete = onboardingComplete,
        metered = meteredConnection,
        isPlaying = playerIsPlaying,
        hasSong = playerHasSong,
        updateDialogShown = showUpdateDialog,
    )
    LaunchedEffect(videoQualityPromptDue) {
        if (videoQualityPromptDue) videoQualityPromptShown = true
    }
    if (videoQualityPromptShown && !videoQualityChosen &&
        onboardingComplete && !showUpdateDialog
    ) {
        BackHandler { AppSettings.markVideoQualityPromptSeen() }
        VideoQualityPromptDialog(
            hazeState = hazeState,
            current = videoQualityMode,
            onSetUpNow = {
                AppSettings.markVideoQualityPromptSeen()
                onOpenVideoQualitySettings()
            },
            onLater = { AppSettings.markVideoQualityPromptSeen() },
        )
    }

    if (showLyricsSources) {
        BackHandler { onShowLyricsSourcesChange(false) }
        LyricsSourcesDialog(
            hazeState = hazeState,
            onDismiss = { onShowLyricsSourcesChange(false) },
        )
    }

    if (showHomeLayoutEditor) {
        HomeLayoutEditorHost(
            state = visibleHomeState,
            includeTopPicks = !hideTopPicks,
            includeMoods = !hideHomeMoods,
            hazeState = hazeState,
            onDismiss = { onShowHomeLayoutEditorChange(false) },
        )
    }

    if (songSortMenuOpen) {
        BackHandler { onSongSortMenuOpenChange(false) }
        FrostedSortMenu(
            hazeState = hazeState,
            selected = songSort,
            offerTrackNumber = (detail?.songs as? UiState.Success)?.data
                .orEmpty()
                .any { it.trackNumber != null },
            onSelect = { option ->
                detail?.browseId?.let { AppSettings.setDetailSongSort(it, option) }
                onSongSortMenuOpenChange(false)
            },
            onFlipDateDirection = {
                detail?.browseId?.let { browseId ->
                    val next = when (songSort) {
                        SongSort.DATE_ADDED_DESC -> SongSort.DATE_ADDED_ASC
                        SongSort.DATE_ADDED_ASC -> SongSort.DATE_ADDED_DESC
                        else -> SongSort.DATE_ADDED_DESC
                    }
                    AppSettings.setDetailSongSort(browseId, next)
                }
            },
            onDismiss = { onSongSortMenuOpenChange(false) },
        )
    }

    val menuFolder = detail?.browseId?.takeIf { it.isDeviceFolder() }
    if (folderMenuOpen && menuFolder != null) {
        BackHandler { onFolderMenuOpenChange(false) }
        val downloadsFolder = menuFolder == "local:downloads"
        val viewType = folderViewTypeOf(menuFolder)
        FrostedFolderMenu(
            hazeState = hazeState,
            sort = folderSortOf(menuFolder),
            viewType = viewType,
            onSort = { option ->
                if (downloadsFolder) AppSettings.setDownloadedMusicSort(option)
                else AppSettings.setLocalMusicSort(option)
                onFolderMenuOpenChange(false)
            },
            onToggleViewType = {
                val next = if (viewType == LibraryViewType.GRID) LibraryViewType.LIST else LibraryViewType.GRID
                if (downloadsFolder) AppSettings.setDownloadedMusicViewType(next)
                else AppSettings.setLocalMusicViewType(next)
                onFolderMenuOpenChange(false)
            },
            onDismiss = { onFolderMenuOpenChange(false) },
        )
    }

    if (showAccountSelector) {
        BackHandler { onShowAccountSelectorChange(false) }
        AccountProfileSelector(
            accounts = googleAccounts,
            activeAccountId = activeAccountId,
            activeProfileId = activeProfileId,
            hazeState = hazeState,
            onSelect = { selected, profile -> viewModel.selectProfile(selected.accountId, profile.profileId) },
            onAddAccount = {
                onShowAccountSelectorChange(false)
                onWebSessionChange(WebSessionMode.SIGN_IN)
            },
            onRemoveAccount = { selected ->
                viewModel.removeAccount(selected.accountId)
                onShowAccountSelectorChange(false)
            },
            onOpenSettings = {
                onShowAccountSelectorChange(false)
                navigator.push(AppRoute.Settings)
            },
            onDismiss = { onShowAccountSelectorChange(false) },
        )
    }

    if (showAppLanguage) {
        BackHandler { onShowAppLanguageChange(false) }
        AppLanguageDialog(
            hazeState = hazeState,
            onDismiss = { onShowAppLanguageChange(false) },
        )
    }

    if (showTranslationLanguage) {
        BackHandler { onShowTranslationLanguageChange(false) }
        TranslationLanguageDialog(
            hazeState = hazeState,
            onDismiss = { onShowTranslationLanguageChange(false) },
        )
    }

    if (showListenBrainzLogin) {
        var tokenInput by remember { mutableStateOf(listenBrainzToken) }
        ListenBrainzTokenAlert(
            hazeState = hazeState,
            tokenInput = tokenInput,
            onTokenInputChange = { tokenInput = it },
            onSave = {
                AppSettings.setListenBrainzToken(tokenInput.trim())
                onShowListenBrainzLoginChange(false)
            },
            onDismiss = { onShowListenBrainzLoginChange(false) },
        )
    }

    if (showResonanceLogin) {
        ResonanceLoginDialog(
            hazeState = hazeState,
            onClose = { onShowResonanceLoginChange(false) },
        )
    }

    if (showLastfmLogin) {
        LastfmSignInHost(hazeState = hazeState, onClose = { onShowLastfmLoginChange(false) })
    }

    RootServerAndDiscordOverlays(
        hazeState = hazeState,
        showWebDavEditor = showWebDavEditor,
        onShowWebDavEditorChange = onShowWebDavEditorChange,
        showSmbEditor = showSmbEditor,
        onShowSmbEditorChange = onShowSmbEditorChange,
        showDiscordLogin = showDiscordLogin,
        onShowDiscordLoginChange = onShowDiscordLoginChange,
    )

    RootOverlaysTail(
        navigator = navigator,
        hazeState = hazeState,
        showSpotifyLogin = showSpotifyLogin,
        onShowSpotifyLoginChange = onShowSpotifyLoginChange,
        showSpotifyCanvasAuth = showSpotifyCanvasAuth,
        onShowSpotifyCanvasAuthChange = onShowSpotifyCanvasAuthChange,
        discordDialog = discordDialog,
        onDiscordDialogChange = onDiscordDialogChange,
        editingPartyServer = editingPartyServer,
        onEditingPartyServerChange = onEditingPartyServerChange,
        editingSignatureApi = editingSignatureApi,
        onEditingSignatureApiChange = onEditingSignatureApiChange,
        editingSource = editingSource,
        onEditingSourceChange = onEditingSourceChange,
        scope = scope,
        showProxyEditor = showProxyEditor,
        onShowProxyEditorChange = onShowProxyEditorChange,
        editingSourceProxy = editingSourceProxy,
        onEditingSourceProxyChange = onEditingSourceProxyChange,
        choosingSourceQuality = choosingSourceQuality,
        onChoosingSourceQualityChange = onChoosingSourceQualityChange,
        confirmJioSaavn = confirmJioSaavn,
        onConfirmJioSaavnChange = onConfirmJioSaavnChange,
        confirmBitPerfect = confirmBitPerfect,
        onConfirmBitPerfectChange = onConfirmBitPerfectChange,
        driveAlerts = driveAlerts,
        confirmFixedVolume = confirmFixedVolume,
        onConfirmFixedVolumeChange = onConfirmFixedVolumeChange,
        blockedAddonSong = blockedAddonSong,
        onBlockedAddonSongChange = onBlockedAddonSongChange,
        addonLeftOutOfDownload = addonLeftOutOfDownload,
        onAddonLeftOutOfDownloadChange = onAddonLeftOutOfDownloadChange,
        inOwnWindow = inOwnWindow,
    )
}
