package com.lilybloom.music.ui.screens

import androidx.activity.compose.ManagedActivityResultLauncher
import com.lilybloom.music.data.proxy.ProxyProtocol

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

@Composable
internal fun SettingsSystemDataSections(
    context: Context,
    search: SettingsSearch,
    searching: Boolean,
    shows: (SettingsCategory) -> Boolean,
    watchAvailable: Boolean,
    nerdStats: Boolean,
    bestPart: Boolean,
    listenTogetherButton: Boolean,
    keepScreenOn: Boolean,
    proxyEnabled: Boolean,
    proxyProtocol: ProxyProtocol,
    proxyHost: String,
    proxyPort: Int,
    showPlayerVolume: Boolean,
    stopOnTaskRemoved: Boolean,
    hidePlayerHandle: Boolean,
    hideStatusBarInPlayer: Boolean,
    hideSongStatus: Boolean,
    showQueueHistory: Boolean,
    swipeToPlayNext: Boolean,
    dontRepeatSuggestions: Boolean,
    smartVersionAlignment: Boolean,
    filterNonMusicAudio: Boolean,
    localMusicFolderUri: String,
    highPerformanceMode: Boolean,
    supportedRefreshRates: List<Int>,
    selectedPerformanceRefreshRate: Int,
    replayGenres: Boolean,
    party: ListenTogether.State,
    exportStatus: String?,
    importStatus: String?,
    onConfirmImportChange: (Boolean) -> Unit,
    onConfirmClearSongCacheChange: (Boolean) -> Unit,
    onShowPerformanceWarningChange: (Boolean) -> Unit,
    localMusicFolderPicker: ManagedActivityResultLauncher<Uri?, Uri?>,
    exportPicker: ManagedActivityResultLauncher<String, Uri?>,
    onShowAppNameDialogChange: (Boolean) -> Unit,
    customAppName: String?,
    selectedAppIcon: AppIcon,
    onSelectedAppIconChange: (AppIcon) -> Unit,
    usesCustomAppImage: Boolean,
    onUsesCustomAppImageChange: (Boolean) -> Unit,
    customAppImageVersion: Int,
    appShortcutPinned: Boolean,
    onAppShortcutPinnedChange: (Boolean) -> Unit,
    appImagePicker: ManagedActivityResultLauncher<Array<String>, Uri?>,
    onOpenReplay: () -> Unit,
    onDriveBackup: () -> Unit,
    onWearOs: () -> Unit,
    onEditProxy: () -> Unit,
) {
    if (shows(SettingsCategory.PERFORMANCE)) SearchableSettingsGroup(
        search, header = stringResource(R.string.settings_group_frame_rate),
        category = stringResource(R.string.performance), subgroup = true,
    ) {
        val highPerformanceModeTitle = stringResource(R.string.high_performance_mode)
        row(highPerformanceModeTitle, "frame rate", "refresh rate", "hz", "battery", "smooth") {
            SettingsRow(
                icon = SfIcons.Performance,
                title = highPerformanceModeTitle,
                subtitle = if (highPerformanceMode) {
                    stringResource(R.string.high_performance_active, selectedPerformanceRefreshRate)
                } else {
                    stringResource(R.string.high_performance_subtitle)
                },
                trailing = {
                    IosSwitch(
                        checked = highPerformanceMode,
                        onCheckedChange = { enabled ->
                            if (enabled) {
                                onShowPerformanceWarningChange(true)
                            } else {
                                AppSettings.setHighPerformanceMode(false)
                            }
                        },
                    )
                },
                onClick = {
                    if (highPerformanceMode) {
                        AppSettings.setHighPerformanceMode(false)
                    } else {
                        onShowPerformanceWarningChange(true)
                    }
                },
            )
        }
        if (highPerformanceMode) {
            val refreshRateTitle = stringResource(R.string.refresh_rate)
            row(refreshRateTitle, "hz", "frame rate") {
                SettingsRow(
                    icon = SfIcons.FrameRate,
                    title = refreshRateTitle,
                )
                SegmentedControl(
                    options = supportedRefreshRates.map { "$it Hz" },
                    selectedIndex = supportedRefreshRates.indexOf(selectedPerformanceRefreshRate),
                    onSelect = { index ->
                        AppSettings.setPerformanceRefreshRate(supportedRefreshRates[index])
                    },
                    modifier = Modifier.padding(
                        start = TEXT_INSET,
                        end = ROW_INSET,
                        bottom = 14.dp,
                    ),
                )
            }
        }
    }

    if (shows(SettingsCategory.LOCAL_MUSIC)) SearchableSettingsGroup(
        search, header = stringResource(R.string.settings_group_folders),
        category = stringResource(R.string.local_music), subgroup = true,
    ) {
        val localMusicFolderTitle = stringResource(R.string.local_music_folder)
        row(localMusicFolderTitle, "folder", "offline", "files") {
            SettingsRow(
                icon = SfIcons.Folder,
                title = localMusicFolderTitle,
                subtitle = LocalMediaRepository.selectedFolderLabel(localMusicFolderUri)
                    ?: stringResource(R.string.all_audio_folders),
                onClick = { localMusicFolderPicker.launch(null) },
            )
        }
        if (localMusicFolderUri.isNotBlank()) {
            val useAllAudioFoldersTitle = stringResource(R.string.use_all_audio_folders)
            row(useAllAudioFoldersTitle, "folder") {
                SettingsRow(
                    icon = SfIcons.LibraryMusic,
                    title = useAllAudioFoldersTitle,
                    subtitle = stringResource(R.string.use_all_audio_folders_subtitle),
                    onClick = { AppSettings.setLocalMusicFolderUri("") },
                )
            }
        }
    }

    if (shows(SettingsCategory.LOCAL_MUSIC)) SearchableSettingsGroup(
        search, header = stringResource(R.string.settings_group_filtering),
        category = stringResource(R.string.local_music), subgroup = true,
    ) {
        val filterNonMusicAudioTitle = stringResource(R.string.filter_non_music_audio)
        row(filterNonMusicAudioTitle, "podcast", "recording") {
            SettingsRow(
                icon = SfIcons.FilterAlt,
                title = filterNonMusicAudioTitle,
                subtitle = stringResource(R.string.filter_non_music_audio_subtitle),
                trailing = {
                    IosSwitch(
                        checked = filterNonMusicAudio,
                        onCheckedChange = AppSettings::setFilterNonMusicAudio,
                    )
                },
                onClick = { AppSettings.setFilterNonMusicAudio(!filterNonMusicAudio) },
            )
        }
    }

    if (shows(SettingsCategory.STORAGE)) SearchableSettingsGroup(
        search, header = stringResource(R.string.settings_group_cache),
        category = stringResource(R.string.storage), subgroup = true,
    ) {
        val showCacheFolderTitle = stringResource(R.string.show_cache_folder)
        row(showCacheFolderTitle, "cache", "cached songs", "library", "folder") {
            val showCacheFolder by AppSettings.showCacheFolder
                .collectAsStateWithLifecycle()
            SettingsRow(
                icon = SfIcons.Cached,
                title = showCacheFolderTitle,
                subtitle = stringResource(R.string.show_cache_folder_subtitle),
                trailing = {
                    IosSwitch(
                        checked = showCacheFolder,
                        onCheckedChange = AppSettings::setShowCacheFolder,
                    )
                },
                onClick = { AppSettings.setShowCacheFolder(!showCacheFolder) },
            )
        }
        val songCacheLimitTitle = stringResource(R.string.song_cache_limit)
        row(songCacheLimitTitle, "cache", "space", "unlimited") {
            val cacheLimitBytes by AppSettings.audioCacheLimitBytes
                .collectAsStateWithLifecycle()
            val cacheUnlimited =
                cacheLimitBytes == AppSettings.UNLIMITED_CACHE_LIMIT_BYTES
            val cacheLimitMb = if (cacheUnlimited) {
                CACHE_UNLIMITED_STOP_MB
            } else {
                (cacheLimitBytes / (1024 * 1024)).toInt()
            }
            val cacheLimitLabel = if (cacheUnlimited) {
                stringResource(R.string.song_cache_unlimited)
            } else {
                formatCacheSize(cacheLimitMb)
            }
            SliderRow(
                icon = SfIcons.Storage,
                title = songCacheLimitTitle,
                subtitle = when {
                    cacheUnlimited -> stringResource(R.string.song_cache_unlimited_subtitle)
                    cacheLimitMb > CACHE_WARNING_MB ->
                        stringResource(R.string.song_cache_large_subtitle, cacheLimitLabel)
                    else -> stringResource(R.string.song_cache_limit_subtitle)
                },
                value = cacheLimitLabel,
                sliderValue = cacheLimitMb.toFloat(),
                onSliderValue = {
                    AppSettings.setAudioCacheLimitBytes(it.roundToInt().toLong() * 1024 * 1024)
                },
                valueRange = (AppSettings.DEFAULT_CACHE_LIMIT_BYTES / (1024 * 1024)).toFloat()..
                    CACHE_UNLIMITED_STOP_MB.toFloat(),
                steps = 19,
            )
        }
        val clearSongCacheTitle = stringResource(R.string.clear_song_cache)
        row(clearSongCacheTitle, "cache", "free space") {
            SettingsRow(
                icon = SfIcons.DeleteSweep,
                title = clearSongCacheTitle,
                subtitle = stringResource(R.string.clear_song_cache_subtitle),
                onClick = { onConfirmClearSongCacheChange(true) },
            )
        }
        val clearImageCacheTitle = stringResource(R.string.clear_image_cache)
        row(clearImageCacheTitle, "cache", "artwork", "free space") {
            SettingsRow(
                icon = SfIcons.DeleteSweep,
                title = clearImageCacheTitle,
                subtitle = stringResource(R.string.clear_image_cache_subtitle),
                onClick = {
                    val loader = SingletonImageLoader.get(context)
                    loader.memoryCache?.clear()
                    loader.diskCache?.clear()
                    Toast.makeText(context, context.getString(R.string.image_cache_cleared), Toast.LENGTH_SHORT).show()
                },
            )
        }
    }

    if (searching && watchAvailable) {
        SearchableSettingsGroup(
            search, header = "Wear OS",
            category = stringResource(R.string.storage), subgroup = true,
        ) {
            row(stringResource(R.string.wear_os_section), "watch", "wear os", "galaxy watch", "pixel watch", "install") {
                WearOsSettingsRow(onClick = onWearOs)
            }
        }
    }

    if (shows(SettingsCategory.NETWORK)) SearchableSettingsGroup(
        search, header = stringResource(R.string.settings_group_connection),
        category = stringResource(R.string.network), subgroup = true,
    ) {
        val proxyTitle = stringResource(R.string.proxy)
        row(proxyTitle, "proxy", "http", "https", "socks5", "network", "connection") {
            SettingsRow(
                icon = SfIcons.Dns,
                title = proxyTitle,
                subtitle = when {
                    !proxyEnabled -> stringResource(R.string.proxy_off)
                    proxyHost.isBlank() || proxyPort == 0 -> stringResource(R.string.proxy_not_configured)
                    else -> {
                        val host = if (proxyHost.contains(':')) "[$proxyHost]" else proxyHost
                        "${proxyProtocol.name} · $host:$proxyPort"
                    }
                },
                value = stringResource(if (proxyEnabled) R.string.proxy_on else R.string.off),
                onClick = onEditProxy,
            )
        }
    }

    if (shows(SettingsCategory.YOUR_DATA)) SearchableSettingsGroup(
        search, header = stringResource(R.string.settings_group_replay),
        category = stringResource(R.string.your_data), subgroup = true,
    ) {
        val replayTitle = stringResource(R.string.replay)
        row(replayTitle, "stats", "history", "wrapped") {
            SettingsRow(
                icon = SfIcons.BarChart,
                title = replayTitle,
                subtitle = stringResource(R.string.replay_subtitle),
                onClick = onOpenReplay,
            )
        }
        val workOutGenresTitle = stringResource(R.string.work_out_genres)
        row(workOutGenresTitle, "genre", "replay") {
            SettingsRow(
                icon = SfIcons.LocalOffer,
                title = workOutGenresTitle,
                subtitle = if (replayGenres) {
                    stringResource(R.string.replay_genres_enabled_subtitle)
                } else {
                    stringResource(R.string.replay_genres_disabled_subtitle)
                },
                trailing = {
                    IosSwitch(
                        checked = replayGenres,
                        onCheckedChange = AppSettings::setReplayGenres,
                    )
                },
                onClick = { AppSettings.setReplayGenres(!replayGenres) },
            )
        }
    }

    if (shows(SettingsCategory.YOUR_DATA)) SearchableSettingsGroup(
        search, header = stringResource(R.string.settings_group_remote),
        category = stringResource(R.string.your_data), subgroup = true,
    ) {
        val remoteTitle = stringResource(R.string.remote_stats)
        row(remoteTitle, "remote", "config", "stats", "privacy", "announcement") {
            val remote by RemoteConfig.state.collectAsStateWithLifecycle()
            SettingsRow(
                icon = SfIcons.BarChart,
                title = remoteTitle,
                subtitle = if (remote.totalUsers > 0) {
                    stringResource(R.string.remote_stats_total, remote.totalUsers)
                } else {
                    stringResource(R.string.remote_stats_subtitle)
                },
                trailing = {
                    IosSwitch(
                        checked = !remote.statsOptOut,
                        onCheckedChange = { RemoteConfig.setStatsOptOut(!it) },
                    )
                },
                onClick = { RemoteConfig.setStatsOptOut(!remote.statsOptOut) },
            )
        }
        val resetTitle = stringResource(R.string.remote_reset_id)
        row(resetTitle, "remote", "install", "id", "reset", "privacy") {
            SettingsRow(
                icon = SfIcons.History,
                title = resetTitle,
                subtitle = stringResource(R.string.remote_reset_id_subtitle),
                onClick = { RemoteConfig.resetInstallId() },
            )
        }
    }

    if (shows(SettingsCategory.YOUR_DATA)) SearchableSettingsGroup(
        search, header = stringResource(R.string.settings_group_backup_restore),
        category = stringResource(R.string.your_data), subgroup = true,
    ) {
        val exportDataTitle = stringResource(R.string.export_data)
        row(exportDataTitle, "backup") {
            SettingsRow(
                icon = SfIcons.FileUpload,
                title = exportDataTitle,
                subtitle = exportStatus ?: stringResource(R.string.export_data_subtitle),
                onClick = { exportPicker.launch(Backup.suggestedName()) },
            )
        }
        val importDataTitle = stringResource(R.string.import_data)
        row(importDataTitle, "backup", "restore") {
            SettingsRow(
                icon = SfIcons.FileDownload,
                title = importDataTitle,
                subtitle = importStatus ?: stringResource(R.string.import_data_subtitle),
                onClick = { onConfirmImportChange(true) },
            )
        }
        val driveBackupTitle = stringResource(R.string.drive_backup_title)
        row(driveBackupTitle, "backup", "restore", "google", "drive", "cloud") {
            DriveBackupSettingsRow(title = driveBackupTitle, onClick = onDriveBackup)
        }
    }

    if (shows(SettingsCategory.MISCELLANEOUS)) SearchableSettingsGroup(
        search, header = stringResource(R.string.settings_group_queue_radio),
        category = stringResource(R.string.miscellaneous), subgroup = true,
    ) {
        val playNextOnSwipeTitle = stringResource(R.string.play_next_on_swipe)
        row(playNextOnSwipeTitle, "swipe", "queue") {
            SettingsRow(
                icon = SfIcons.PlaylistPlay,
                title = playNextOnSwipeTitle,
                subtitle = if (swipeToPlayNext) {
                    stringResource(R.string.swipe_plays_next)
                } else {
                    stringResource(R.string.swipe_adds_to_queue)
                },
                trailing = {
                    IosSwitch(
                        checked = swipeToPlayNext,
                        onCheckedChange = AppSettings::setSwipeToPlayNext,
                    )
                },
                onClick = { AppSettings.setSwipeToPlayNext(!swipeToPlayNext) },
            )
        }
        val dontRepeatSongsTitle = stringResource(R.string.dont_repeat_songs)
        row(dontRepeatSongsTitle, "radio", "suggestions") {
            SettingsRow(
                icon = SfIcons.History,
                title = dontRepeatSongsTitle,
                subtitle = stringResource(R.string.dont_repeat_songs_subtitle),
                trailing = {
                    IosSwitch(
                        checked = dontRepeatSuggestions,
                        onCheckedChange = AppSettings::setDontRepeatSuggestions,
                    )
                },
                onClick = { AppSettings.setDontRepeatSuggestions(!dontRepeatSuggestions) },
            )
        }
    }

    if (shows(SettingsCategory.MISCELLANEOUS)) SearchableSettingsGroup(
        search, header = stringResource(R.string.settings_group_app_behaviour),
        category = stringResource(R.string.miscellaneous), subgroup = true,
    ) {
        val stopMusicOnCloseTitle = stringResource(R.string.stop_music_on_close)
        row(stopMusicOnCloseTitle, "notification", "background") {
            SettingsRow(
                icon = SfIcons.MusicOff,
                title = stopMusicOnCloseTitle,
                subtitle = stringResource(R.string.stop_music_on_close_subtitle),
                trailing = {
                    IosSwitch(
                        checked = stopOnTaskRemoved,
                        onCheckedChange = AppSettings::setStopOnTaskRemoved,
                    )
                },
                onClick = { AppSettings.setStopOnTaskRemoved(!stopOnTaskRemoved) },
            )
        }
    }

    if (shows(SettingsCategory.MISCELLANEOUS)) SearchableSettingsGroup(
        search, header = stringResource(R.string.settings_group_player_chrome),
        category = stringResource(R.string.miscellaneous), subgroup = true,
    ) {
        val hidePlayerHandleTitle = stringResource(R.string.hide_player_handle)
        row(hidePlayerHandleTitle, "handle", "dash", "pill", "grabber", "player") {
            SettingsRow(
                icon = SfIcons.DragHandle,
                title = hidePlayerHandleTitle,
                subtitle = stringResource(R.string.hide_player_handle_subtitle),
                trailing = {
                    IosSwitch(
                        checked = hidePlayerHandle,
                        onCheckedChange = AppSettings::setHidePlayerHandle,
                    )
                },
                onClick = { AppSettings.setHidePlayerHandle(!hidePlayerHandle) },
            )
        }
        val playerVolumeTitle = stringResource(R.string.show_player_volume)
        row(playerVolumeTitle, "volume", "slider", "speaker", "player") {
            SettingsRow(
                icon = SfIcons.VolumeUp,
                title = playerVolumeTitle,
                subtitle = stringResource(R.string.show_player_volume_subtitle),
                trailing = {
                    IosSwitch(
                        checked = showPlayerVolume,
                        onCheckedChange = AppSettings::setShowPlayerVolume,
                    )
                },
                onClick = { AppSettings.setShowPlayerVolume(!showPlayerVolume) },
            )
        }
        val listenTogetherButtonTitle = stringResource(R.string.show_listen_together_button)
        row(listenTogetherButtonTitle, "party", "jam", "output", "headphones", "player") {
            SettingsRow(
                icon = SfIcons.Groups,
                title = listenTogetherButtonTitle,
                subtitle = stringResource(R.string.show_listen_together_button_subtitle),
                trailing = {
                    IosSwitch(
                        checked = listenTogetherButton,
                        onCheckedChange = AppSettings::setShowListenTogetherButton,
                    )
                },
                onClick = { AppSettings.setShowListenTogetherButton(!listenTogetherButton) },
            )
        }
        val keepScreenOnTitle = stringResource(R.string.keep_screen_on)
        row(keepScreenOnTitle, "screen", "awake", "display", "timeout", "player") {
            SettingsRow(
                icon = SfIcons.Brightness,
                title = keepScreenOnTitle,
                subtitle = stringResource(R.string.keep_screen_on_subtitle),
                trailing = {
                    IosSwitch(
                        checked = keepScreenOn,
                        onCheckedChange = AppSettings::setKeepScreenOn,
                    )
                },
                onClick = { AppSettings.setKeepScreenOn(!keepScreenOn) },
            )
        }
        val hideStatusBarTitle = stringResource(R.string.hide_status_bar_in_player)
        row(hideStatusBarTitle, "status bar", "immersive", "fullscreen", "player") {
            SettingsRow(
                icon = SfIcons.WebAssetOff,
                title = hideStatusBarTitle,
                subtitle = stringResource(R.string.hide_status_bar_in_player_subtitle),
                trailing = {
                    IosSwitch(
                        checked = hideStatusBarInPlayer,
                        onCheckedChange = AppSettings::setHideStatusBarInPlayer,
                    )
                },
                onClick = { AppSettings.setHideStatusBarInPlayer(!hideStatusBarInPlayer) },
            )
        }
    }

    if (shows(SettingsCategory.MISCELLANEOUS)) SearchableSettingsGroup(
        search, header = stringResource(R.string.settings_group_player_extras),
        category = stringResource(R.string.miscellaneous), subgroup = true,
    ) {
        val showQueueHistoryTitle = stringResource(R.string.show_queue_history)
        row(showQueueHistoryTitle, "player", "queue", "history", "previously played") {
            SettingsRow(
                icon = SfIcons.History,
                title = showQueueHistoryTitle,
                subtitle = stringResource(R.string.show_queue_history_subtitle),
                trailing = {
                    IosSwitch(
                        checked = showQueueHistory,
                        onCheckedChange = AppSettings::setShowQueueHistory,
                    )
                },
                onClick = { AppSettings.setShowQueueHistory(!showQueueHistory) },
            )
        }
        val hideSongStatusTitle = stringResource(R.string.hide_song_status)
        row(hideSongStatusTitle, "player", "playing from", "played by") {
            SettingsRow(
                icon = SfIcons.VisibilityOff,
                title = hideSongStatusTitle,
                subtitle = stringResource(R.string.hide_song_status_subtitle),
                trailing = {
                    IosSwitch(
                        checked = hideSongStatus,
                        onCheckedChange = AppSettings::setHideSongStatus,
                    )
                },
                onClick = { AppSettings.setHideSongStatus(!hideSongStatus) },
            )
        }
        val smartAlignmentTitle = stringResource(R.string.smart_version_alignment)
        row(smartAlignmentTitle, "alignment", "sync", "waveform", "video", "audio", "skit", "intro") {
            SettingsRow(
                icon = SfIcons.GraphicEq,
                title = smartAlignmentTitle,
                subtitle = stringResource(R.string.smart_version_alignment_subtitle),
                trailing = {
                    IosSwitch(
                        checked = smartVersionAlignment,
                        onCheckedChange = AppSettings::setSmartVersionAlignment,
                    )
                },
                onClick = { AppSettings.setSmartVersionAlignment(!smartVersionAlignment) },
            )
        }
        val bestPartTitle = stringResource(R.string.show_best_part)
        row(bestPartTitle, "best part", "chorus", "skip", "replayed", "highlight") {
            SettingsRow(
                icon = SfIcons.MusicNote,
                title = bestPartTitle,
                subtitle = stringResource(R.string.show_best_part_subtitle),
                trailing = {
                    IosSwitch(
                        checked = bestPart,
                        onCheckedChange = AppSettings::setShowBestPart,
                    )
                },
                onClick = { AppSettings.setShowBestPart(!bestPart) },
            )
        }
        val showNerdStatsTitle = stringResource(R.string.show_nerd_stats)
        row(showNerdStatsTitle, "debug", "bitrate", "codec") {
            SettingsRow(
                icon = SfIcons.BarChart,
                title = showNerdStatsTitle,
                subtitle = stringResource(R.string.show_nerd_stats_subtitle),
                trailing = {
                    IosSwitch(
                        checked = nerdStats,
                        onCheckedChange = AppSettings::setShowNerdStats,
                    )
                },
                onClick = { AppSettings.setShowNerdStats(!nerdStats) },
            )
        }
    }

    if (shows(SettingsCategory.MISCELLANEOUS)) SearchableSettingsGroup(
        search, header = stringResource(R.string.app_name_custom),
        category = stringResource(R.string.miscellaneous), subgroup = true,
    ) {
        val appNameTitle = stringResource(R.string.app_name_custom_row)
        row(appNameTitle, "name", "rename", "label", "launcher", "shortcut") {
            SettingsRow(
                icon = SfIcons.Label,
                title = appNameTitle,
                subtitle = customAppName ?: stringResource(
                    R.string.app_identity_default_value,
                    stringResource(R.string.app_name),
                ),
                onClick = { onShowAppNameDialogChange(true) },
            )
        }
    }

    if (shows(SettingsCategory.MISCELLANEOUS)) SearchableSettingsGroup(
        search, header = stringResource(R.string.settings_group_app_icon),
        category = stringResource(R.string.miscellaneous), subgroup = true,
    ) {
        val appIconTitle = stringResource(R.string.app_icon)
        row(appIconTitle, "icon", "launcher", "logo", "image", "shortcut") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ROW_INSET, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.app_icon_custom_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val customBitmap = remember(usesCustomAppImage, customAppImageVersion) {
                    AppIdentity.customImageBitmap(context)
                }
                val customTile: @Composable (Modifier) -> Unit = { tileModifier ->
                    AppIconGridTile(
                        modifier = tileModifier,
                        selected = usesCustomAppImage,
                        label = stringResource(R.string.app_icon_custom_image),
                        onClick = {
                            when {
                                customBitmap == null ->
                                    appImagePicker.launch(arrayOf("image/*"))
                                usesCustomAppImage ->
                                    appImagePicker.launch(arrayOf("image/*"))
                                else -> {
                                    AppIdentity.setUsesCustomImage(context, true)
                                    onUsesCustomAppImageChange(true)
                                }
                            }
                        },
                    ) {
                        if (customBitmap != null) {
                            Box(contentAlignment = Alignment.TopEnd) {
                                Image(
                                    bitmap = customBitmap.asImageBitmap(),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(CircleShape),
                                )
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = SfIcons.Add,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(13.dp),
                                    )
                                }
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .border(
                                        1.5.dp,
                                        MaterialTheme.colorScheme.outline
                                            .copy(alpha = 0.55f),
                                        CircleShape,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = SfIcons.Add,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                        }
                    }
                }
                val lilyTile: @Composable (AppIcon, Modifier) -> Unit = { option, tileModifier ->
                    AppIconGridTile(
                        modifier = tileModifier,
                        selected = !usesCustomAppImage && option == selectedAppIcon,
                        label = stringResource(option.labelRes),
                        onClick = {
                            onSelectedAppIconChange(option)
                            onUsesCustomAppImageChange(false)
                            AppIcon.apply(context, option)
                            AppIdentity.setUsesCustomImage(context, false)
                        },
                    ) {
                        AndroidView(
                            factory = { ctx ->
                                android.widget.ImageView(ctx).apply {
                                    setImageResource(option.iconRes)
                                }
                            },
                            modifier = Modifier
                                .size(56.dp)
                                .clip(RoundedCornerShape(16.dp)),
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    customTile(Modifier.weight(1f))
                    AppIcon.entries.take(3).forEach { option ->
                        lilyTile(option, Modifier.weight(1f))
                    }
                }
                AppIcon.entries.drop(3).chunked(4).forEach { icons ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        icons.forEach { option -> lilyTile(option, Modifier.weight(1f)) }
                        repeat(4 - icons.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        val appShortcutTitle = stringResource(R.string.app_identity_shortcut)
        row(appShortcutTitle, "shortcut", "home screen", "launcher", "pin") {
            SettingsRow(
                icon = SfIcons.Pin,
                title = appShortcutTitle,
                subtitle = stringResource(
                    if (appShortcutPinned) {
                        R.string.app_identity_shortcut_pinned_subtitle
                    } else {
                        R.string.app_identity_shortcut_subtitle
                    },
                ),
                onClick = {
                    val message = when (AppIdentity.pinOrUpdate(context)) {
                        AppIdentity.PinResult.Requested ->
                            R.string.app_identity_shortcut_requested
                        AppIdentity.PinResult.Updated ->
                            R.string.app_identity_shortcut_updated
                        AppIdentity.PinResult.Unsupported ->
                            R.string.app_identity_shortcut_unsupported
                    }
                    onAppShortcutPinnedChange(AppIdentity.isPinned(context))
                    Toast.makeText(context, context.getString(message), Toast.LENGTH_LONG)
                        .show()
                },
            )
        }
    }
}
