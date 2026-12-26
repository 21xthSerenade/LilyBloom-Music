package com.lilybloom.music

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lilybloom.music.data.model.BrowseType
import com.lilybloom.music.data.model.openableArtists
import com.lilybloom.music.data.model.UserPlaylist
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.components.DacVolumeKeys
import com.lilybloom.music.ui.components.SpotifyImportAlert
import com.lilybloom.music.ui.components.ArtistPickerDialog
import com.lilybloom.music.data.PlaylistCoverStore
import com.lilybloom.music.ui.components.PlaylistCoverFlow
import com.lilybloom.music.ui.components.PlaylistCoverTarget
import com.lilybloom.music.ui.components.PlaylistPickerSheet
import com.lilybloom.music.ui.components.QueuePlaylistPicker
import com.lilybloom.music.ui.components.IosMenuPopover
import com.lilybloom.music.ui.components.HeldContextMenu
import com.lilybloom.music.ui.components.LocalLiquidGlassEnabled
import com.lilybloom.music.ui.components.liquidGlass
import com.lilybloom.music.ui.components.backdrop.backdrops.layerBackdrop
import com.lilybloom.music.ui.components.backdrop.backdrops.snapshotBackdropSource
import com.lilybloom.music.ui.components.isGlassSupported
import com.lilybloom.music.ui.components.RemoteBannerHost
import com.lilybloom.music.ui.components.IdentifySongHost
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.layout.onSizeChanged
import com.lilybloom.music.ui.player.LocalPlayerDock
import com.lilybloom.music.data.OfflinePlaylists
import com.lilybloom.music.ui.replay.ReplayShareSheet
import com.lilybloom.music.ui.replay.ReplayStories
import com.lilybloom.music.ui.utils.guardSheetFromContentTouches
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

/** The root window: pages under the player sheet, menus and overlays. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LilyBloomAppState.RootBox() {
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .drawWithContent {
                if (!coveredByPlayer) drawContent()
            },
    ) {
        BackHandler(enabled = canGoBack, onBack = goBack)
        val replayDrawable = replay.summary?.isEmpty == false
        BackHandler(enabled = replayDrawable && replayStory != null && !showReplayShare) { replayStory = null }
        BackHandler(enabled = replayDrawable && showReplayShare) { showReplayShare = false }
        BackHandler(enabled = showUpdateDialog) { showUpdateDialog = false }
        BackHandler(enabled = showListenBrainzLogin) { showListenBrainzLogin = false }
        BackHandler(enabled = showLastfmLogin) { showLastfmLogin = false }
        BackHandler(enabled = showResonanceLogin) { showResonanceLogin = false }
        BackHandler(enabled = discordDialog != null) { discordDialog = null }
        BackHandler(enabled = editingSource != null) { editingSource = null }
        BackHandler(enabled = choosingSourceQuality != null) { choosingSourceQuality = null }
        BackHandler(enabled = editingPartyServer) { editingPartyServer = false }
        BackHandler(enabled = editingSignatureApi) { editingSignatureApi = false }

        RootRow()

        RemoteBannerHost(
            Modifier.align(Alignment.TopCenter),
            enabled = !showUpdateDialog,
        )

        val currentPlayerSong = playerSong
        val playerRaised = showNowPlaying && currentPlayerSong != null

        Isolated {
            val pageMenuUp =
                (songActions != null && songMenuOrigin == null && !(menuFromPlayer && playerRaised)) ||
                    (browseActions != null && browseMenuOrigin == null && !browseRenameInSheet)
            LaunchedEffect(pageMenuUp, reduceDynamicBlur) {
                if (pageMenuUp && !reduceDynamicBlur && isGlassSupported()) {
                    pageBackdrop.capture()
                } else {
                    delay(SNAPSHOT_RELEASE_DELAY_MS)
                    pageBackdrop.release()
                }
            }
        }

        // ---- Now Playing ----
        if (playerRaised) {
            val keepScreenOn by AppSettings.keepScreenOn.collectAsStateWithLifecycle()
            val sheetDensity = LocalDensity.current
            val confirmSheetValue: (SheetValue) -> Boolean = { value ->
                if (value == SheetValue.Hidden && !reducePlayerMotion) {
                    playerSheetMotion.close()
                    false
                } else {
                    true
                }
            }
            val nowPlayingSheetState = rememberSaveable(
                saver = SheetState.Saver(
                    skipPartiallyExpanded = true,
                    confirmValueChange = confirmSheetValue,
                    density = sheetDensity,
                    skipHiddenState = false,
                ),
            ) {
                SheetState(
                    skipPartiallyExpanded = true,
                    density = sheetDensity,
                    initialValue = if (playerSheetMotion.holding) SheetValue.Expanded else SheetValue.Hidden,
                    confirmValueChange = confirmSheetValue,
                )
            }
            DisposableEffect(nowPlayingSheetState) {
                playerSheetMotion.sheet = nowPlayingSheetState
                playerDock.sheetOffset = playerSheetMotion::position
                onDispose {
                    playerDock.sheetOffset = null
                    playerSheetMotion.onSheetGone()
                }
            }
            ModalBottomSheet(
                onDismissRequest = { showNowPlaying = false },
                sheetState = nowPlayingSheetState,
                scrimColor = if (reducePlayerMotion) BottomSheetDefaults.ScrimColor else Color.Transparent,
                shape = PlayerSheetShape,
                containerColor = Color.Transparent,
                dragHandle = null,
                contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
                sheetMaxWidth = Dp.Unspecified,
                properties = ModalBottomSheetProperties(shouldDismissOnBackPress = reducePlayerMotion),
            ) {
                val playerView = LocalView.current
                DisposableEffect(playerView, keepScreenOn) {
                    playerView.keepScreenOn = keepScreenOn
                    onDispose { playerView.keepScreenOn = false }
                }
                BackHandler(enabled = !reducePlayerMotion) { playerSheetMotion.close() }
                val sheetWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
                DacVolumeKeys()
                DisposableEffect(sheetWindow, reducePlayerMotion) {
                    if (!reducePlayerMotion) playerSheetMotion.attachWindow(sheetWindow)
                    onDispose { }
                }
                val playerMenuHaze = remember { HazeState() }
                Box(
                    Modifier
                        .offset { IntOffset(0, playerSheetMotion.contentOffsetPx()) }
                        .drawBehind {
                            val open = playerDock.openFraction()
                            if (!reducePlayerMotion && open > 0f && !(open >= 1f && playerDock.attached)) {
                                val top = playerSheetMotion.position().takeUnless { it.isNaN() } ?: 0f
                                drawRect(
                                    color = Color.Black.copy(alpha = PLAYER_SCRIM_ALPHA * open),
                                    topLeft = Offset(0f, -top.toInt().toFloat()),
                                    size = Size(size.width, size.height),
                                )
                            }
                        }
                        .guardSheetFromContentTouches(nowPlayingSheetState)
                        .onSizeChanged {
                            playerDock.sheetTravel = it.height.toFloat()
                            playerSheetMotion.laidOut = true
                        },
                ) {
                    val playerMenuUp = songActions != null && songMenuOrigin == null && menuFromPlayer
                    LaunchedEffect(playerMenuUp, reduceDynamicBlur) {
                        if (!playerMenuUp || reduceDynamicBlur) {
                            delay(SNAPSHOT_RELEASE_DELAY_MS)
                            playerBackdrop.release()
                        }
                    }
                    Box(
                        when {
                            reduceDynamicBlur -> Modifier
                            playerLiveCanvas -> Modifier.layerBackdrop(livePlayerBackdrop)
                            else -> Modifier.snapshotBackdropSource(playerBackdrop)
                        }.then(
                            if (reduceDynamicBlur) Modifier else Modifier.hazeSource(playerMenuHaze),
                        ),
                    ) {
                        CompositionLocalProvider(LocalPlayerDock provides activeDock) {
                            NowPlayingContent(currentPlayerSong)
                        }
                    }
                    IosMenuPopover(
                        item = songActions?.takeIf { songMenuOrigin == null && menuFromPlayer },
                        anchor = songMenuAnchor,
                        onDismiss = { songActions = null },
                        backdrop = if (playerLiveCanvas) livePlayerBackdrop else playerBackdrop,
                    ) { song ->
                        SongMenuBody(song)
                    }
                    HeldContextMenu(
                        item = songActions?.takeIf { menuFromPlayer },
                        held = songMenuOrigin,
                        hazeState = playerMenuHaze,
                        inPlayerSheet = true,
                        preview = if (menuFromQueue) {
                            { song -> com.lilybloom.music.ui.player.QueueSongPreview(song) }
                        } else null,
                        onDismiss = { songActions = null },
                        onPreviewClick = { song ->
                            song.albumId?.let { id ->
                                songActions = null
                                dismissPlayer()
                                viewModel.openDetail(id, song.albumName ?: song.title, song.artist, song.thumbnailUrl, BrowseType.ALBUM)
                            }
                        },
                    ) { song ->
                        SongMenuBody(song)
                    }
                }
            }
        }

        RootDialogs(playerRaised)

        RootOverlaysHost(
            onboardingShown = onboardingShown,
            signedIn = signedIn,
            account = account,
            webSession = webSession,
            onWebSessionChange = { webSession = it },
            googleAccounts = googleAccounts,
            activeAccountId = activeAccountId,
            viewModel = viewModel,
            navigator = navigator,
            onSelectedTabChange = { selectedTab = it },
            showUpdateDialog = showUpdateDialog,
            onShowUpdateDialogChange = { showUpdateDialog = it },
            onboardingComplete = onboardingComplete,
            updateNotice = updateNotice,
            hazeState = hazeState,
            showLyricsSources = showLyricsSources,
            onShowLyricsSourcesChange = { showLyricsSources = it },
            showHomeLayoutEditor = showHomeLayoutEditor,
            onShowHomeLayoutEditorChange = { showHomeLayoutEditor = it },
            visibleHomeState = visibleHomeState,
            hideTopPicks = hideTopPicks,
            hideHomeMoods = hideHomeMoods,
            songSortMenuOpen = songSortMenuOpen,
            onSongSortMenuOpenChange = { songSortMenuOpen = it },
            songSort = songSort,
            detail = detail,
            folderMenuOpen = folderMenuOpen,
            onFolderMenuOpenChange = { folderMenuOpen = it },
            folderSortOf = folderSortOf,
            folderViewTypeOf = folderViewTypeOf,
            showAccountSelector = showAccountSelector,
            onShowAccountSelectorChange = { showAccountSelector = it },
            activeProfileId = activeProfileId,
            showAppLanguage = showAppLanguage,
            onShowAppLanguageChange = { showAppLanguage = it },
            showTranslationLanguage = showTranslationLanguage,
            onShowTranslationLanguageChange = { showTranslationLanguage = it },
            showListenBrainzLogin = showListenBrainzLogin,
            onShowListenBrainzLoginChange = { showListenBrainzLogin = it },
            listenBrainzToken = listenBrainzToken,
            showResonanceLogin = showResonanceLogin,
            onShowResonanceLoginChange = { showResonanceLogin = it },
            showLastfmLogin = showLastfmLogin,
            onShowLastfmLoginChange = { showLastfmLogin = it },
            showWebDavEditor = showWebDavEditor,
            onShowWebDavEditorChange = { showWebDavEditor = it },
            showSmbEditor = showSmbEditor,
            onShowSmbEditorChange = { showSmbEditor = it },
            showDiscordLogin = showDiscordLogin,
            onShowDiscordLoginChange = { showDiscordLogin = it },
            showSpotifyLogin = showSpotifyLogin,
            onShowSpotifyLoginChange = { showSpotifyLogin = it },
            showSpotifyCanvasAuth = showSpotifyCanvasAuth,
            onShowSpotifyCanvasAuthChange = { showSpotifyCanvasAuth = it },
            discordDialog = discordDialog,
            onDiscordDialogChange = { discordDialog = it },
            editingPartyServer = editingPartyServer,
            onEditingPartyServerChange = { editingPartyServer = it },
            editingSignatureApi = editingSignatureApi,
            onEditingSignatureApiChange = { editingSignatureApi = it },
            editingSource = editingSource,
            onEditingSourceChange = { editingSource = it },
            scope = scope,
            showProxyEditor = showProxyEditor,
            onShowProxyEditorChange = { showProxyEditor = it },
            editingSourceProxy = editingSourceProxy,
            onEditingSourceProxyChange = { editingSourceProxy = it },
            choosingSourceQuality = choosingSourceQuality,
            onChoosingSourceQualityChange = { choosingSourceQuality = it },
            confirmJioSaavn = confirmJioSaavn,
            onConfirmJioSaavnChange = { confirmJioSaavn = it },
            confirmBitPerfect = confirmBitPerfect,
            onConfirmBitPerfectChange = { confirmBitPerfect = it },
            driveAlerts = driveAlerts,
            confirmFixedVolume = confirmFixedVolume,
            onConfirmFixedVolumeChange = { confirmFixedVolume = it },
            blockedAddonSong = blockedAddonSong,
            onBlockedAddonSongChange = { blockedAddonSong = it },
            addonLeftOutOfDownload = addonLeftOutOfDownload,
            onAddonLeftOutOfDownloadChange = { addonLeftOutOfDownload = it },
            inOwnWindow = playerRaised || songActions != null || browseActions != null,
        )

        IdentifySongHost(identifySong, hazeState, viewModel::searchFor)
    }
}
