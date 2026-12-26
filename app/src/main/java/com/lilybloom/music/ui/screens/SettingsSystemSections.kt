package com.lilybloom.music.ui.screens

import androidx.activity.compose.ManagedActivityResultLauncher
import com.lilybloom.music.data.proxy.ProxyProtocol

import com.lilybloom.music.ui.icons.SfIcons
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.view.View
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Cached
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.Storage
import com.lilybloom.music.data.remoteconfig.RemoteConfig
import com.lilybloom.music.ui.components.IosSwitch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import com.lilybloom.music.AppIcon
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.SingletonImageLoader
import com.lilybloom.music.data.LocalMediaRepository
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.R
import com.lilybloom.music.data.stats.Backup
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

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
        // Always visible: hiding the rate until the toggle is on made
        // the dependency invisible. Disabled with its reason stated
        // while high performance is off, so the battery choice stays
        // the toggle and the rate is never a silent no-op.
        val refreshRateTitle = stringResource(R.string.refresh_rate)
        // Requested and actual are different numbers: the panel can
        // already sit at its native rate while the app renders slower,
        // or Android can cap the request below what was selected.
        // Read the live display mode so the row shows both, plus the
        // panel maximum at this resolution, instead of implying the
        // selected number is what the screen is doing.
        val settingsView = LocalView.current
        var actualRefreshRate by remember(settingsView) {
            mutableIntStateOf(
                settingsView.display?.refreshRate?.roundToInt()
                    ?: settingsView.context.getSystemService(DisplayManager::class.java)
                        ?.getDisplay(android.view.Display.DEFAULT_DISPLAY)
                        ?.refreshRate?.roundToInt()
                    ?: 0,
            )
        }
        DisposableEffect(settingsView) {
            fun refreshActual() {
                val display = settingsView.display
                    ?: settingsView.context.getSystemService(DisplayManager::class.java)
                        ?.getDisplay(android.view.Display.DEFAULT_DISPLAY)
                display?.refreshRate?.roundToInt()?.let {
                    actualRefreshRate = it
                }
            }
            refreshActual()
            val attachListener = object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(view: View) = refreshActual()
                override fun onViewDetachedFromWindow(view: View) = Unit
            }
            settingsView.addOnAttachStateChangeListener(attachListener)
            val displayManager =
                settingsView.context.getSystemService(DisplayManager::class.java)
            val displayListener = object : DisplayManager.DisplayListener {
                override fun onDisplayAdded(displayId: Int) = Unit
                override fun onDisplayRemoved(displayId: Int) = Unit
                override fun onDisplayChanged(displayId: Int) {
                    // Any change: the view may have moved displays, in
                    // which case filtering on its old display id would
                    // leave the row showing that display's rate.
                    refreshActual()
                }
            }
            displayManager?.registerDisplayListener(
                displayListener,
                Handler(Looper.getMainLooper()),
            )
            onDispose {
                settingsView.removeOnAttachStateChangeListener(attachListener)
                displayManager?.unregisterDisplayListener(displayListener)
            }
        }
        row(refreshRateTitle, "hz", "frame rate") {
            SettingsRow(
                icon = SfIcons.FrameRate,
                title = refreshRateTitle,
                subtitle = if (highPerformanceMode) {
                    stringResource(
                        R.string.refresh_rate_subtitle,
                        selectedPerformanceRefreshRate,
                        actualRefreshRate,
                        supportedRefreshRates.maxOrNull()
                            ?: selectedPerformanceRefreshRate,
                    )
                } else {
                    stringResource(
                        R.string.refresh_rate_requires_high_performance,
                        actualRefreshRate,
                    )
                },
            )
            SegmentedControl(
                options = supportedRefreshRates.map { "$it Hz" },
                selectedIndex = supportedRefreshRates.indexOf(selectedPerformanceRefreshRate),
                enabled = highPerformanceMode,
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

    SettingsMiscellaneousSections(
        context = context,
        search = search,
        searching = searching,
        shows = shows,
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
        onConfirmImportChange = onConfirmImportChange,
        onConfirmClearSongCacheChange = onConfirmClearSongCacheChange,
        onShowPerformanceWarningChange = onShowPerformanceWarningChange,
        localMusicFolderPicker = localMusicFolderPicker,
        exportPicker = exportPicker,
        onShowAppNameDialogChange = onShowAppNameDialogChange,
        customAppName = customAppName,
        selectedAppIcon = selectedAppIcon,
        onSelectedAppIconChange = onSelectedAppIconChange,
        usesCustomAppImage = usesCustomAppImage,
        onUsesCustomAppImageChange = onUsesCustomAppImageChange,
        customAppImageVersion = customAppImageVersion,
        appShortcutPinned = appShortcutPinned,
        onAppShortcutPinnedChange = onAppShortcutPinnedChange,
        appImagePicker = appImagePicker,
        onOpenReplay = onOpenReplay,
        onDriveBackup = onDriveBackup,
        onWearOs = onWearOs,
        onEditProxy = onEditProxy,
    )
}
