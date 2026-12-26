package com.lilybloom.music.ui.screens

import com.lilybloom.music.wear.WatchInstaller
import com.lilybloom.music.floating.FloatingSettingsRequest
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.ScrollState
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.ExperimentalMaterial3Api
import com.lilybloom.music.ui.fonts.ImportedFonts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import com.lilybloom.music.AppIcon
import com.lilybloom.music.AppIdentity
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.ui.components.isGlassSupported
import com.lilybloom.music.ui.performance.resolvePerformanceRefreshRate
import com.lilybloom.music.ui.performance.supportedPerformanceRefreshRates
import com.lilybloom.music.data.model.Account
import com.lilybloom.music.data.NerdStats
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.BitPerfectMode
import com.lilybloom.music.playback.AudioOutputStatus
import com.lilybloom.music.playback.audio.bitperfect.BitPerfectOutput
import com.lilybloom.music.playback.smart.AutomixModels
import com.lilybloom.music.R
import com.lilybloom.music.data.sources.DeviceCodecs
import com.lilybloom.music.data.stats.Backup
import kotlinx.coroutines.launch

/** Grouped settings, in the shape phones have taught people to expect. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable

fun SettingsScreen(
    /** The window's width, for the gates that depend on it. */
    windowWidth: Dp,
    signedIn: Boolean,
    account: Account?,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
    onAccountScrobbling: () -> Unit,
    onEqualizer: () -> Unit,
    onOpenReplay: () -> Unit,
    /** Opens [DriveBackupScreen], under Backup and Restore. */
    onDriveBackup: () -> Unit,
    onLyricsSources: () -> Unit,
    /** Opens the Home order and visibility editor. */
    onCustomizeHome: () -> Unit,
    onTranslationLanguage: () -> Unit,
    onSources: () -> Unit,
    onListenTogether: () -> Unit,
    onWearOs: () -> Unit,
    onSpotifyCanvasAuth: () -> Unit,
    onAppLanguage: () -> Unit,
    onEditSignatureApi: () -> Unit,
    /** Opens the app-wide proxy editor, under Network. */
    onEditProxy: () -> Unit = {},
    /** Asks before [mode] is turned on: it hands volume to the DAC at full scale. */
    onConfirmBitPerfect: (BitPerfectMode) -> Unit,
    /** Asks before a DAC with no settable volume may play at full scale. */
    onConfirmFixedVolume: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    /** The category this page is, or null for the main page. */
    section: SettingsCategory? = null,
    /** Opens one category as a page of its own. */
    onOpenSection: (SettingsCategory) -> Unit = {},
    /** Opens a choice with more options than its row can show, as a page. */
    onOpenChoice: (SettingsChoiceKind) -> Unit = {},
    /** Hands the shell the way back out of an Appearance sub-page while one is open. */
    onAppearanceSubPageBackChange: (Any, (() -> Boolean)?) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current

    val wifiQuality by AppSettings.audioQualityWifi.collectAsStateWithLifecycle()
    val cellularQuality by AppSettings.audioQualityCellular.collectAsStateWithLifecycle()
    val metered by AppSettings.meteredConnection.collectAsStateWithLifecycle()
    val crossfade by AppSettings.crossfadeSeconds.collectAsStateWithLifecycle()
    val smartFade by AppSettings.smartFadeEnabled.collectAsStateWithLifecycle()
    val hapticFeedback by AppSettings.hapticFeedbackEnabled.collectAsStateWithLifecycle()
    val automixModels by AutomixModels.state.collectAsStateWithLifecycle()
    val automixPerformance by AppSettings.automixPerformanceMode.collectAsStateWithLifecycle()
    val skipSilence by AppSettings.skipSilence.collectAsStateWithLifecycle()
    val sleepTimerFadeOut by AppSettings.sleepTimerFadeOut.collectAsStateWithLifecycle()
    val dolbyAtmos by AppSettings.dolbyAtmos.collectAsStateWithLifecycle()
    val directSourceStream by AppSettings.directSourceStream.collectAsStateWithLifecycle()
    val dolbyAtmosSupported = DeviceCodecs.playsDolbyAtmos
    val spatialAudio by AppSettings.spatialAudio.collectAsStateWithLifecycle()
    val nerdStats by AppSettings.showNerdStats.collectAsStateWithLifecycle()
    val bestPart by AppSettings.showBestPart.collectAsStateWithLifecycle()
    val listenTogetherButton by AppSettings.showListenTogetherButton.collectAsStateWithLifecycle()
    val keepScreenOn by AppSettings.keepScreenOn.collectAsStateWithLifecycle()
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val disableBlendEffects by AppSettings.disableBlendEffects.collectAsStateWithLifecycle()
    val liquidGlass by AppSettings.liquidGlass.collectAsStateWithLifecycle()
    val glassPerformance by AppSettings.glassPerformance.collectAsStateWithLifecycle()
    val progressiveBlur by AppSettings.progressiveBlur.collectAsStateWithLifecycle()
    val liquidGlassSupported = isGlassSupported()
    val lyricsBlur by AppSettings.lyricsBlur.collectAsStateWithLifecycle()
    val animatedCanvas by AppSettings.animatedCanvas.collectAsStateWithLifecycle()
    val disableArtistVideo by AppSettings.disableArtistVideo.collectAsStateWithLifecycle()
    val canvasOverCellular by AppSettings.canvasOverCellular.collectAsStateWithLifecycle()
    val signatureApiEnabled by AppSettings.signatureApiEnabled.collectAsStateWithLifecycle()
    val signatureApiUrl by AppSettings.signatureApiUrl.collectAsStateWithLifecycle()
    val proxyEnabled by AppSettings.proxyEnabled.collectAsStateWithLifecycle()
    val proxyProtocol by AppSettings.proxyProtocol.collectAsStateWithLifecycle()
    val proxyHost by AppSettings.proxyHost.collectAsStateWithLifecycle()
    val proxyPort by AppSettings.proxyPort.collectAsStateWithLifecycle()
    val fullBleedArtwork by AppSettings.fullBleedArtwork.collectAsStateWithLifecycle()
    val vinylArtwork by AppSettings.vinylArtwork.collectAsStateWithLifecycle()
    val vinylBeatPulse by AppSettings.vinylBeatPulse.collectAsStateWithLifecycle()
    val vinylRingShine by AppSettings.vinylRingShine.collectAsStateWithLifecycle()
    val vinylArtworkGlow by AppSettings.vinylArtworkGlow.collectAsStateWithLifecycle()
    val vinylRippleRings by AppSettings.vinylRippleRings.collectAsStateWithLifecycle()
    val fullBleedDetailArtwork by AppSettings.fullBleedDetailArtwork.collectAsStateWithLifecycle()
    val showTotalDuration by AppSettings.showTotalDuration.collectAsStateWithLifecycle()
    val playerTheme by AppSettings.playerTheme.collectAsStateWithLifecycle()
    val syncedLyrics by AppSettings.syncedLyrics.collectAsStateWithLifecycle()
    val hideLyricsPreview by AppSettings.hideLyricsPreview.collectAsStateWithLifecycle()
    val showPlayerVolume by AppSettings.showPlayerVolume.collectAsStateWithLifecycle()
    val lyricsSources by AppSettings.lyricsSources.collectAsStateWithLifecycle()
    val translationLanguage by AppSettings.translationLanguage.collectAsStateWithLifecycle()
    val theme by AppSettings.themeMode.collectAsStateWithLifecycle()
    val appFont by AppSettings.appFont.collectAsStateWithLifecycle()
    var showLyricsFontPicker by remember { mutableStateOf(false) }
    var lyricsFontChoice by remember { mutableStateOf(ImportedFonts.refreshChoice(context)) }
    var lyricsFontPath by remember { mutableStateOf(ImportedFonts.refreshSelected(context)) }
    val sessionId by AppSettings.audioSessionId.collectAsStateWithLifecycle()
    val outputPcmMode by AppSettings.outputPcmMode.collectAsStateWithLifecycle()
    val preferUsbDac by AppSettings.preferUsbDac.collectAsStateWithLifecycle()
    val bitPerfectMode by AppSettings.bitPerfectMode.collectAsStateWithLifecycle()
    val bitPerfectStatus by BitPerfectOutput.status.collectAsStateWithLifecycle()
    val bitPerfectReady by BitPerfectOutput.ready.collectAsStateWithLifecycle()
    val dacVolume by BitPerfectOutput.hardwareVolume.collectAsStateWithLifecycle()
    val usbAllowFixedVolume by AppSettings.usbAllowFixedVolume.collectAsStateWithLifecycle()
    val convertForLimitedDac by AppSettings.convertForLimitedDac.collectAsStateWithLifecycle()
    val loudnessNormalization by AppSettings.loudnessNormalization.collectAsStateWithLifecycle()
    val loudnessOffOnSpeaker by AppSettings.loudnessOffOnSpeaker.collectAsStateWithLifecycle()
    val outputStatus by AudioOutputStatus.current.collectAsStateWithLifecycle()
    val playingFormat by NerdStats.current.collectAsStateWithLifecycle()
    val playingDolbyAtmos = playingFormat?.isDolbyAtmos == true
    val stopOnTaskRemoved by AppSettings.stopOnTaskRemoved.collectAsStateWithLifecycle()
    val hidePlayerHandle by AppSettings.hidePlayerHandle.collectAsStateWithLifecycle()
    val hideStatusBarInPlayer by AppSettings.hideStatusBarInPlayer.collectAsStateWithLifecycle()
    val hideSongStatus by AppSettings.hideSongStatus.collectAsStateWithLifecycle()
    val autoPlayOnBluetoothConnection by AppSettings.autoPlayOnBluetoothConnection.collectAsStateWithLifecycle()
    val showQueueHistory by AppSettings.showQueueHistory.collectAsStateWithLifecycle()
    val swipeToPlayNext by AppSettings.swipeToPlayNext.collectAsStateWithLifecycle()
    val dontRepeatSuggestions by AppSettings.dontRepeatSuggestions.collectAsStateWithLifecycle()
    val preferMusicOnly by AppSettings.preferMusicOnly.collectAsStateWithLifecycle()
    val squareVideoThumbnails by AppSettings.squareVideoThumbnails.collectAsStateWithLifecycle()
    val hideRecents by AppSettings.hideRecents.collectAsStateWithLifecycle()
    val hideHomeVideos by AppSettings.hideHomeVideos.collectAsStateWithLifecycle()
    val hideTopPicks by AppSettings.hideTopPicks.collectAsStateWithLifecycle()
    val homeSpeedDial by AppSettings.homeSpeedDial.collectAsStateWithLifecycle()
    val hideHomeChips by AppSettings.hideHomeChips.collectAsStateWithLifecycle()
    val hideHomeMoods by AppSettings.hideHomeMoods.collectAsStateWithLifecycle()
    val smartVersionAlignment by AppSettings.smartVersionAlignment.collectAsStateWithLifecycle()
    val filterNonMusicAudio by AppSettings.filterNonMusicAudio.collectAsStateWithLifecycle()
    val localMusicFolderUri by AppSettings.localMusicFolderUri.collectAsStateWithLifecycle()
    val highPerformanceMode by AppSettings.highPerformanceMode.collectAsStateWithLifecycle()
    val performanceRefreshRate by AppSettings.performanceRefreshRate.collectAsStateWithLifecycle()
    val currentDisplay = LocalView.current.display
    val supportedRefreshRates = remember(currentDisplay) {
        currentDisplay.supportedPerformanceRefreshRates()
    }
    val selectedPerformanceRefreshRate = remember(currentDisplay, performanceRefreshRate) {
        currentDisplay.resolvePerformanceRefreshRate(performanceRefreshRate)
    }

    LaunchedEffect(selectedPerformanceRefreshRate, performanceRefreshRate) {
        if (selectedPerformanceRefreshRate != performanceRefreshRate) {
            AppSettings.setPerformanceRefreshRate(selectedPerformanceRefreshRate)
        }
    }

    // Scrobbling states
    val lastfmEnabled by AppSettings.lastfmEnabled.collectAsStateWithLifecycle()
    val lastfmUsername by AppSettings.lastfmUsername.collectAsStateWithLifecycle()
    val lastfmSessionKey by AppSettings.lastfmSessionKey.collectAsStateWithLifecycle()
    val lastfmScrobbleEnabled by AppSettings.lastfmScrobbleEnabled.collectAsStateWithLifecycle()
    val lastfmNowPlayingEnabled by AppSettings.lastfmNowPlaying.collectAsStateWithLifecycle()
    val scrobbleMinDuration by AppSettings.scrobbleMinDuration.collectAsStateWithLifecycle()
    val scrobbleDelayPercent by AppSettings.scrobbleDelayPercent.collectAsStateWithLifecycle()
    val scrobbleDelaySeconds by AppSettings.scrobbleDelaySeconds.collectAsStateWithLifecycle()
    val listenBrainzEnabled by AppSettings.listenBrainzEnabled.collectAsStateWithLifecycle()
    val listenBrainzToken by AppSettings.listenBrainzToken.collectAsStateWithLifecycle()

    val replayGenres by AppSettings.replayGenres.collectAsStateWithLifecycle()

    val party by ListenTogether.state.collectAsStateWithLifecycle()

    var searchQuery by rememberSaveable { mutableStateOf("") }
    // What the last export or import did, shown on the row that did it rather
    // than as a toast: a backup is the one action here whose outcome nobody can
    // check by looking at the app afterwards. Held per direction, or an import's
    // result reports itself under the word "Export".
    var exportStatus by remember { mutableStateOf<String?>(null) }
    var importStatus by remember { mutableStateOf<String?>(null) }
    var confirmImport by remember { mutableStateOf(false) }
    var confirmClearSongCache by remember { mutableStateOf(false) }
    var confirmDeleteAutomixModel by remember { mutableStateOf(false) }
    var showPerformanceWarning by remember { mutableStateOf(false) }
    var showPerformanceConfirmation by remember { mutableStateOf(false) }
    val backupScope = rememberCoroutineScope()

    val batterySettingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        showPerformanceConfirmation = true
    }
    val localMusicFolderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { folder ->
        if (folder == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                folder,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        AppSettings.setLocalMusicFolderUri(folder.toString())
    }

    /** Both halves go through the system document picker rather than a path of this app's own. */
    val exportPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { target ->
        if (target == null) return@rememberLauncherForActivityResult
        backupScope.launch {
            exportStatus = Backup.exportTo(context, target).fold(
                onSuccess = { months ->
                    context.getString(R.string.export_succeeded, context.countOfMonths(months))
                },
                onFailure = {
                    context.getString(R.string.export_failed, it.message ?: context.getString(R.string.unknown_error))
                },
            )
        }
    }
    val importPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { source ->
        if (source == null) return@rememberLauncherForActivityResult
        backupScope.launch {
            importStatus = Backup.importFrom(context, source).fold(
                onSuccess = {
                    context.getString(R.string.import_succeeded, context.countOfMonths(it.months), it.from)
                },
                onFailure = {
                    context.getString(R.string.import_failed, it.message ?: context.getString(R.string.unknown_error))
                },
            )
        }
    }
    var showListenBrainzTokenDialog by remember { mutableStateOf(false) }

    var showAppNameDialog by remember { mutableStateOf(false) }
    var customAppName by remember { mutableStateOf(AppIdentity.customName(context)) }
    var selectedAppIcon by remember { mutableStateOf(AppIcon.current(context)) }
    var usesCustomAppImage by remember { mutableStateOf(AppIdentity.usesCustomImage(context)) }
    var customAppImageVersion by remember { mutableStateOf(0) }
    var appShortcutPinned by remember { mutableStateOf(AppIdentity.isPinned(context)) }
    val identityScope = rememberCoroutineScope()
    val appImagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        identityScope.launch {
            if (AppIdentity.saveCustomImage(context, uri)) {
                AppIdentity.setUsesCustomImage(context, true)
                usesCustomAppImage = true
                customAppImageVersion++
            } else {
                Toast.makeText(
                    context,
                    context.getString(R.string.app_identity_image_failed),
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    val version = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "1.0"
    }

    var appearanceSubPage by rememberSaveable(section) {
        mutableStateOf<AppearanceSubPage?>(null)
    }
    var subPageFromMain by rememberSaveable(section) { mutableStateOf(false) }
    val search = SettingsSearch(
        if (section == null && appearanceSubPage == null) searchQuery else "",
        inPage = section != null || appearanceSubPage != null,
    )
    val searching = section == null && appearanceSubPage == null &&
        searchQuery.isNotBlank()
    fun shows(category: SettingsCategory) =
        appearanceSubPage == null && (section == category || searching)
    val watchAvailable = remember { WatchInstaller.available(context) }

    val scrollState = rememberSaveable(saver = ScrollState.Saver) { ScrollState(0) }
    var isFirstSearchComposition by remember { mutableStateOf(true) }
    LaunchedEffect(searchQuery) {
        if (isFirstSearchComposition) {
            isFirstSearchComposition = false
        } else {
            isFirstSearchComposition = false
            scrollState.scrollTo(0)
        }
    }

    val subPageScrollState = remember(appearanceSubPage) { ScrollState(0) }
    val activeScrollState =
        if (appearanceSubPage != null) subPageScrollState else scrollState
    fun closeAppearanceSubPage(): Boolean {
        if (appearanceSubPage == null) return false
        appearanceSubPage = null
        if (!subPageFromMain && section != SettingsCategory.APPEARANCE) {
            onOpenSection(SettingsCategory.APPEARANCE)
        }
        subPageFromMain = false
        return true
    }
    BackHandler(enabled = appearanceSubPage != null) {
        closeAppearanceSubPage()
    }
    val appearanceBackToken = remember { Any() }
    LaunchedEffect(appearanceSubPage) {
        onAppearanceSubPageBackChange(
            appearanceBackToken,
            if (appearanceSubPage != null) ::closeAppearanceSubPage else null,
        )
    }
    DisposableEffect(appearanceBackToken) {
        onDispose { onAppearanceSubPageBackChange(appearanceBackToken, null) }
    }
    fun openAppearanceSubPage(
        page: AppearanceSubPage,
        fromMain: Boolean = false,
    ) {
        subPageFromMain = fromMain
        appearanceSubPage = page
    }

    val floatingSettingsRequested by
        FloatingSettingsRequest.pending.collectAsStateWithLifecycle()
    LaunchedEffect(floatingSettingsRequested, section) {
        if (floatingSettingsRequested && section == null) {
            openAppearanceSubPage(AppearanceSubPage.FLOATING, fromMain = true)
            FloatingSettingsRequest.handled()
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(activeScrollState)
            .padding(contentPadding),
    ) {
        SettingsSheetTopAndMain(
            appearanceSubPage = appearanceSubPage,
            section = section,
            subPageFromMain = subPageFromMain,
            onCloseAppearanceSubPage = { closeAppearanceSubPage() },
            searchQuery = searchQuery,
            onSearchQueryChange = { searchQuery = it },
            search = search,
            signedIn = signedIn,
            account = account,
            onAccountScrobbling = onAccountScrobbling,
            party = party,
            onListenTogether = onListenTogether,
            directSourceStream = directSourceStream,
            metered = metered,
            wifiQuality = wifiQuality,
            cellularQuality = cellularQuality,
            dolbyAtmos = dolbyAtmos,
            dolbyAtmosSupported = dolbyAtmosSupported,
            bitPerfectReady = bitPerfectReady,
            onSources = onSources,
            onOpenChoice = onOpenChoice,
            onOpenAppearanceSubPage = { page, fromMain -> openAppearanceSubPage(page, fromMain) },
            searching = searching,
            watchAvailable = watchAvailable,
            onWearOs = onWearOs,
            onOpenSection = onOpenSection,
        )


        SettingsSheetSectionCalls(
            search = search,
            shows = { shows(it) },
            metered = metered,
            crossfade = crossfade,
            smartFade = smartFade,
            hapticFeedback = hapticFeedback,
            automixModels = automixModels,
            automixPerformance = automixPerformance,
            skipSilence = skipSilence,
            sleepTimerFadeOut = sleepTimerFadeOut,
            spatialAudio = spatialAudio,
            outputPcmMode = outputPcmMode,
            preferUsbDac = preferUsbDac,
            bitPerfectMode = bitPerfectMode,
            bitPerfectStatus = bitPerfectStatus,
            bitPerfectReady = bitPerfectReady,
            dacVolume = dacVolume,
            usbAllowFixedVolume = usbAllowFixedVolume,
            convertForLimitedDac = convertForLimitedDac,
            loudnessNormalization = loudnessNormalization,
            loudnessOffOnSpeaker = loudnessOffOnSpeaker,
            outputStatus = outputStatus,
            playingFormat = playingFormat,
            playingDolbyAtmos = playingDolbyAtmos,
            autoPlayOnBluetoothConnection = autoPlayOnBluetoothConnection,
            onConfirmDeleteAutomixModelChange = { confirmDeleteAutomixModel = it },
            onEqualizer = onEqualizer,
            onConfirmFixedVolume = onConfirmFixedVolume,
            onOpenChoice = onOpenChoice,
            context = context,
            windowWidth = windowWidth,
            appearanceSubPage = appearanceSubPage,
            reduceAnimation = reduceAnimation,
            reduceDynamicBlur = reduceDynamicBlur,
            disableBlendEffects = disableBlendEffects,
            liquidGlass = liquidGlass,
            glassPerformance = glassPerformance,
            progressiveBlur = progressiveBlur,
            liquidGlassSupported = liquidGlassSupported,
            lyricsBlur = lyricsBlur,
            animatedCanvas = animatedCanvas,
            disableArtistVideo = disableArtistVideo,
            canvasOverCellular = canvasOverCellular,
            signatureApiEnabled = signatureApiEnabled,
            signatureApiUrl = signatureApiUrl,
            fullBleedArtwork = fullBleedArtwork,
            vinylArtwork = vinylArtwork,
            vinylBeatPulse = vinylBeatPulse,
            vinylRingShine = vinylRingShine,
            vinylArtworkGlow = vinylArtworkGlow,
            vinylRippleRings = vinylRippleRings,
            fullBleedDetailArtwork = fullBleedDetailArtwork,
            showTotalDuration = showTotalDuration,
            playerTheme = playerTheme,
            syncedLyrics = syncedLyrics,
            hideLyricsPreview = hideLyricsPreview,
            lyricsSources = lyricsSources,
            translationLanguage = translationLanguage,
            theme = theme,
            appFont = appFont,
            showLyricsFontPicker = showLyricsFontPicker,
            onShowLyricsFontPickerChange = { showLyricsFontPicker = it },
            lyricsFontChoice = lyricsFontChoice,
            onLyricsFontChoiceChange = { lyricsFontChoice = it },
            lyricsFontPath = lyricsFontPath,
            onLyricsFontPathChange = { lyricsFontPath = it },
            preferMusicOnly = preferMusicOnly,
            squareVideoThumbnails = squareVideoThumbnails,
            hideRecents = hideRecents,
            hideHomeVideos = hideHomeVideos,
            hideTopPicks = hideTopPicks,
            homeSpeedDial = homeSpeedDial,
            hideHomeChips = hideHomeChips,
            hideHomeMoods = hideHomeMoods,
            onLyricsSources = onLyricsSources,
            onCustomizeHome = onCustomizeHome,
            onTranslationLanguage = onTranslationLanguage,
            onSpotifyCanvasAuth = onSpotifyCanvasAuth,
            onEditSignatureApi = onEditSignatureApi,
            searching = searching,
            watchAvailable = watchAvailable,
            nerdStats = nerdStats,
            bestPart = bestPart,
            listenTogetherButton = listenTogetherButton,
            keepScreenOn = keepScreenOn,
            proxyEnabled = proxyEnabled,
            proxyProtocol = proxyProtocol,
            proxyHost = proxyHost,
            proxyPort = proxyPort,
            showPlayerVolume = showPlayerVolume,
            stopOnTaskRemoved = stopOnTaskRemoved,
            hidePlayerHandle = hidePlayerHandle,
            hideStatusBarInPlayer = hideStatusBarInPlayer,
            hideSongStatus = hideSongStatus,
            showQueueHistory = showQueueHistory,
            swipeToPlayNext = swipeToPlayNext,
            dontRepeatSuggestions = dontRepeatSuggestions,
            smartVersionAlignment = smartVersionAlignment,
            filterNonMusicAudio = filterNonMusicAudio,
            localMusicFolderUri = localMusicFolderUri,
            highPerformanceMode = highPerformanceMode,
            supportedRefreshRates = supportedRefreshRates,
            selectedPerformanceRefreshRate = selectedPerformanceRefreshRate,
            replayGenres = replayGenres,
            party = party,
            exportStatus = exportStatus,
            importStatus = importStatus,
            onConfirmImportChange = { confirmImport = it },
            onConfirmClearSongCacheChange = { confirmClearSongCache = it },
            onShowPerformanceWarningChange = { showPerformanceWarning = it },
            localMusicFolderPicker = localMusicFolderPicker,
            exportPicker = exportPicker,
            onShowAppNameDialogChange = { showAppNameDialog = it },
            customAppName = customAppName,
            selectedAppIcon = selectedAppIcon,
            onSelectedAppIconChange = { selectedAppIcon = it },
            usesCustomAppImage = usesCustomAppImage,
            onUsesCustomAppImageChange = { usesCustomAppImage = it },
            customAppImageVersion = customAppImageVersion,
            appShortcutPinned = appShortcutPinned,
            onAppShortcutPinnedChange = { appShortcutPinned = it },
            appImagePicker = appImagePicker,
            onOpenReplay = onOpenReplay,
            onDriveBackup = onDriveBackup,
            onWearOs = onWearOs,
            onEditProxy = onEditProxy,
        )

        SettingsSheetFooter(
            shows = { shows(it) },
            search = search,
            onAppLanguage = onAppLanguage,
            searching = searching,
            searchQuery = searchQuery,
            section = section,
            appearanceSubPage = appearanceSubPage,
            version = version,
        )
    }

    SettingsDialogs(
        context = context,
        listenBrainzToken = listenBrainzToken,
        confirmClearSongCache = confirmClearSongCache,
        onConfirmClearSongCacheChange = { confirmClearSongCache = it },
        confirmDeleteAutomixModel = confirmDeleteAutomixModel,
        onConfirmDeleteAutomixModelChange = { confirmDeleteAutomixModel = it },
        confirmImport = confirmImport,
        onConfirmImportChange = { confirmImport = it },
        showPerformanceWarning = showPerformanceWarning,
        onShowPerformanceWarningChange = { showPerformanceWarning = it },
        showPerformanceConfirmation = showPerformanceConfirmation,
        onShowPerformanceConfirmationChange = { showPerformanceConfirmation = it },
        showListenBrainzTokenDialog = showListenBrainzTokenDialog,
        onShowListenBrainzTokenDialogChange = { showListenBrainzTokenDialog = it },
        showAppNameDialog = showAppNameDialog,
        onShowAppNameDialogChange = { showAppNameDialog = it },
        customAppName = customAppName,
        onCustomAppNameChange = { customAppName = it },
        batterySettingsLauncher = batterySettingsLauncher,
        importPicker = importPicker,
    )

}
