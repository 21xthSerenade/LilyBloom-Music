package com.lilybloom.music.ui.screens

import com.lilybloom.music.ui.icons.LilyBloomIcons
import com.lilybloom.music.ui.icons.SfIcons
import com.lilybloom.music.wear.WatchInstaller
import com.lilybloom.music.floating.FloatingLyricsSettingsSection
import com.lilybloom.music.floating.FloatingSettingsRequest
import com.lilybloom.music.island.DynamicIslandSettingsSection
import com.lilybloom.music.lockscreen.AmbientSettingsSection
import android.content.Context
import androidx.annotation.StringRes
import android.content.Intent
import android.media.AudioFormat
import android.media.audiofx.AudioEffect
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.ScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BlurOff
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Brightness4
import androidx.compose.material.icons.rounded.Cached
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Gradient
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.MusicOff
import androidx.compose.material.icons.rounded.MotionPhotosOff
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SurroundSound
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.WebAssetOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material.icons.rounded.Wifi
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import com.lilybloom.music.data.lyrics.translationLanguageName
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import com.lilybloom.music.data.remoteconfig.RemoteConfig
import com.lilybloom.music.ui.components.IosSwitch
import com.lilybloom.music.ui.components.LiquidBubbleSlider
import com.lilybloom.music.ui.fonts.BuiltInLyricFonts
import com.lilybloom.music.ui.fonts.ImportedFonts
import com.lilybloom.music.ui.fonts.LyricFontPickerPopup
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChanged
import kotlin.math.abs
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import com.lilybloom.music.ui.haptics.HapticsSettings
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.viewinterop.AndroidView
import com.lilybloom.music.AppIcon
import com.lilybloom.music.AppIdentity
import com.lilybloom.music.ui.components.IosAlertPopup
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import com.lilybloom.music.ui.components.LocalLiquidGlassEnabled
import com.lilybloom.music.ui.components.PillSegmentedControl
import com.lilybloom.music.ui.components.isGlassSupported
import com.lilybloom.music.ui.components.lightweightLiquidGlass
import com.lilybloom.music.ui.components.liquidGlassRim
import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.ui.text.font.FontFamily
import com.lilybloom.music.ui.components.languageDisplayNameRes
import com.lilybloom.music.ui.components.MessageState
import com.lilybloom.music.ui.components.SearchField
import com.lilybloom.music.ui.components.thumbnailBorder
import com.lilybloom.music.ui.performance.resolvePerformanceRefreshRate
import com.lilybloom.music.ui.performance.supportedPerformanceRefreshRates
import com.lilybloom.music.data.model.Account
import com.lilybloom.music.data.LocalMediaRepository
import com.lilybloom.music.data.NerdStats
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.OutputPcmMode
import com.lilybloom.music.data.settings.BitPerfectMode
import com.lilybloom.music.playback.AudioOutputStatus
import com.lilybloom.music.playback.audio.bitperfect.BitPerfectOutput
import com.lilybloom.music.data.settings.AutomixPerformanceMode
import com.lilybloom.music.playback.smart.AutomixModels
import com.lilybloom.music.R
import com.lilybloom.music.data.sources.DeviceCodecs
import com.lilybloom.music.data.settings.AudioQuality
import com.lilybloom.music.data.settings.DownloadQuality
import com.lilybloom.music.data.settings.ThemeMode
import com.lilybloom.music.data.settings.AppFont
import com.lilybloom.music.data.settings.PlayerTheme
import com.lilybloom.music.data.stats.Backup
import com.lilybloom.music.playback.AudioCache
import com.lilybloom.music.ui.player.fullBleedArtworkAvailable
import com.lilybloom.music.data.model.AVATAR_ART_PX
import com.lilybloom.music.data.model.artworkAt
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import java.util.Locale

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
        SettingsPageTitle(
            stringResource(
                when (appearanceSubPage) {
                    AppearanceSubPage.DYNAMIC_ISLAND -> R.string.dynamic_island
                    AppearanceSubPage.AMBIENT -> R.string.ambient_display
                    AppearanceSubPage.FLOATING -> R.string.floating_lyrics
                    null -> section?.title ?: R.string.settings
                },
            ),
        )
        if (appearanceSubPage != null) {
            Row(
                modifier = Modifier
                    .padding(start = GROUP_INSET, end = GROUP_INSET, bottom = 4.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        MaterialTheme.colorScheme.onBackground.copy(alpha = 0.06f),
                    )
                    .clickable { closeAppearanceSubPage() }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    SfIcons.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.size(16.dp).scale(scaleX = -1f, scaleY = 1f),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = stringResource(
                        if (subPageFromMain) {
                            R.string.settings
                        } else {
                            R.string.appearance
                        },
                    ),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
        }
        if (section == null && appearanceSubPage == null) {
            SearchField(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                onSubmit = {},
                placeholder = stringResource(R.string.settings_search_hint),
                modifier = Modifier.padding(start = GROUP_INSET, end = GROUP_INSET),
                neutral = true,
            )
            Spacer(Modifier.height(12.dp))
            search.matches(
                stringResource(R.string.account_integrations),
                "scrobbling", "last.fm", "listenbrainz",
                stringResource(R.string.listen_together),
                "jam", "party", "sync", "friends",
            )
            SettingsProfileCard(
                signedIn = signedIn,
                account = account,
                onClick = onAccountScrobbling,
            )
            SettingsGroup(topSpacing = 4.dp) {
                SettingsRow(
                    icon = SfIcons.Groups,
                    title = stringResource(R.string.listen_together),
                    subtitle = party.code?.let {
                        stringResource(R.string.listen_together_in_party, it)
                    } ?: stringResource(R.string.listen_together_subtitle),
                    badge = party.members.size
                        .takeIf { party.inParty && it > 1 }?.toString(),
                    onClick = onListenTogether,
                )
            }

            SearchableSettingsGroup(search, header = stringResource(R.string.audio_quality)) {
                val sourceTitle = stringResource(R.string.source)
                val sourceSubtitle = stringResource(R.string.sources_subtitle)
                row(sourceTitle, sourceSubtitle, "addon", "lossless") {
                    SettingsRow(
                        icon = SfIcons.Extension,
                        title = sourceTitle,
                        subtitle = sourceSubtitle,
                        onClick = onSources,
                    )
                }
                val directSourceTitle = stringResource(R.string.direct_source_stream)
                row(directSourceTitle, "addon", "direct", "prefetch", "read-ahead", divided = false) {
                    SettingsSubRow(
                        title = directSourceTitle,
                        checked = directSourceStream && !party.inParty,
                        onCheckedChange = AppSettings::setDirectSourceStream,
                        subtitle = stringResource(R.string.direct_source_stream_in_party).takeIf { party.inParty },
                        enabled = !party.inParty,
                    )
                }
                val onWifiTitle = stringResource(R.string.on_wifi)
                row(onWifiTitle, "wi-fi", "streaming quality") {
                    SettingsRow(
                        icon = SfIcons.Wifi,
                        title = onWifiTitle,
                        badge = stringResource(R.string.in_use).takeIf { metered == false },
                        value = wifiQuality.localizedLabel(),
                        onClick = { onOpenChoice(SettingsChoiceKind.AUDIO_QUALITY_WIFI) },
                    )
                }
                val onMobileDataTitle = stringResource(R.string.on_mobile_data)
                row(onMobileDataTitle, "cellular", "streaming quality") {
                    SettingsRow(
                        icon = SfIcons.SignalCellularAlt,
                        title = onMobileDataTitle,
                        badge = stringResource(R.string.in_use).takeIf { metered == true },
                        value = cellularQuality.localizedLabel(),
                        onClick = { onOpenChoice(SettingsChoiceKind.AUDIO_QUALITY_CELLULAR) },
                    )
                }
                val dolbyAtmosTitle = stringResource(R.string.dolby_atmos)
                row(dolbyAtmosTitle, "surround", "e-ac-3") {
                    BypassedByBitPerfect(bitPerfectReady) {
                        SettingsRow(
                            iconPainter = painterResource(R.drawable.ic_dolby_atmos),
                            title = dolbyAtmosTitle,
                            subtitle = stringResource(
                                if (dolbyAtmosSupported) {
                                    R.string.dolby_atmos_subtitle
                                } else {
                                    R.string.dolby_atmos_unavailable
                                },
                            ),
                            enabled = dolbyAtmosSupported,
                            trailing = {
                                IosSwitch(
                                    checked = dolbyAtmos && dolbyAtmosSupported,
                                    onCheckedChange = AppSettings::setDolbyAtmos,
                                    enabled = dolbyAtmosSupported,
                                )
                            },
                            onClick = { AppSettings.setDolbyAtmos(!dolbyAtmos) },
                        )
                    }
                }
            }

            SearchableSettingsGroup(search) {
                val islandTitle = stringResource(R.string.dynamic_island)
                val islandSubtitle =
                    stringResource(R.string.dynamic_island_subtitle)
                row(
                    islandTitle, islandSubtitle, "island", "capsule",
                    "gradient", "aurora", "artwork gradient",
                    "automatic artwork", "expanded card", "mini pill",
                ) {
                    SettingsRow(
                        icon = SfIcons.Gradient,
                        title = islandTitle,
                        subtitle = islandSubtitle,
                        trailing = { Chevron() },
                        onClick = {
                            openAppearanceSubPage(
                                AppearanceSubPage.DYNAMIC_ISLAND,
                                fromMain = true,
                            )
                        },
                    )
                }
                val ambientTitle = stringResource(R.string.ambient_display)
                val ambientSubtitle =
                    stringResource(R.string.ambient_display_subtitle)
                row(
                    ambientTitle, ambientSubtitle, "ambient",
                    "ambient mode", "lock screen", "lockscreen",
                ) {
                    SettingsRow(
                        icon = SfIcons.Lock,
                        title = ambientTitle,
                        subtitle = ambientSubtitle,
                        trailing = { Chevron() },
                        onClick = {
                            openAppearanceSubPage(
                                AppearanceSubPage.AMBIENT,
                                fromMain = true,
                            )
                        },
                    )
                }
                val floatingTitle = stringResource(R.string.floating_lyrics)
                val floatingSubtitle =
                    stringResource(R.string.floating_lyrics_subtitle)
                row(
                    floatingTitle, floatingSubtitle, "floating",
                    "floating lyrics", "bubble", "overlay",
                    "draw over other apps",
                ) {
                    SettingsRow(
                        icon = SfIcons.Translate,
                        title = floatingTitle,
                        subtitle = floatingSubtitle,
                        trailing = { Chevron() },
                        onClick = {
                            openAppearanceSubPage(
                                AppearanceSubPage.FLOATING,
                                fromMain = true,
                            )
                        },
                    )
                }
            }

            if (!searching) {
                SettingsCategoryList(
                    onOpen = onOpenSection,
                    wearRow = if (watchAvailable) {
                        { WearOsSettingsRow(onClick = onWearOs) }
                    } else {
                        null
                    },
                )
            }
        }


        SettingsDownloadsPlaybackSections(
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
        )

        SettingsContentAppearanceSections(
            context = context,
            search = search,
            shows = { shows(it) },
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
            onOpenChoice = onOpenChoice,
        )

        SettingsSystemDataSections(
            context = context,
            search = search,
            searching = searching,
            shows = { shows(it) },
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

        if (shows(SettingsCategory.LANGUAGE)) SearchableSettingsGroup(
            search, header = "App",
            category = stringResource(R.string.language), subgroup = true,
        ) {
            val appLanguageTitle = stringResource(R.string.app_language)
            row(appLanguageTitle, "locale", "translate") {
                val selectedLanguage = AppCompatDelegate.getApplicationLocales().get(0)?.toLanguageTag()
                    ?: Locale.getDefault().toLanguageTag()
                SettingsRow(
                    icon = SfIcons.Language,
                    title = appLanguageTitle,
                    subtitle = stringResource(languageDisplayNameRes(selectedLanguage)),
                    onClick = onAppLanguage,
                )
            }
        }

        if (searching && !search.anyMatch) {
            MessageState(stringResource(R.string.settings_search_empty, searchQuery))
        }

        if (section == null && appearanceSubPage == null && searchQuery.isBlank()) {
        SettingsAboutCard(version)
        Text(
            text = buildAnnotatedString {
                append("LilyBloom Music $version  ")
                val linkStyles = TextLinkStyles(
                    style = SpanStyle(
                        color = MaterialTheme.colorScheme.primary,
                        textDecoration = TextDecoration.Underline,
                    ),
                )
                withLink(LinkAnnotation.Url("https://github.com/21xthSerenade", linkStyles)) {
                    append("GitHub")
                }
                append("  ")
                withLink(LinkAnnotation.Url("https://21xthserenade.github.io/", linkStyles)) {
                    append("Developer")
                }
                append("  Discord  Website")
                append("\nYour sound in bloom · Based on BitChord (GPL-3.0)")
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 24.dp, bottom = 8.dp),
        )
        }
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
