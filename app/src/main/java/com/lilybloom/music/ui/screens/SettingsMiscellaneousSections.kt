package com.lilybloom.music.ui.screens

import androidx.activity.compose.ManagedActivityResultLauncher
import com.lilybloom.music.data.proxy.ProxyProtocol

import com.lilybloom.music.ui.icons.SfIcons
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.MusicOff
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.WebAssetOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.lilybloom.music.ui.components.IosSwitch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.viewinterop.AndroidView
import com.lilybloom.music.AppIcon
import com.lilybloom.music.AppIdentity
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.R
import kotlinx.coroutines.launch


@Composable
internal fun SettingsMiscellaneousSections(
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
