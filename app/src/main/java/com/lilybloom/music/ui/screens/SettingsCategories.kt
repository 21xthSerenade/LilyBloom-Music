package com.lilybloom.music.ui.screens

import com.lilybloom.music.ui.icons.SfIcons
import androidx.annotation.StringRes
import android.app.Activity
import android.net.Uri
import android.provider.Settings
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.lilybloom.music.ui.haptics.HapticsSettings
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.BitPerfectMode
import com.lilybloom.music.data.settings.AutomixPerformanceMode
import com.lilybloom.music.R
import com.lilybloom.music.data.settings.AudioQuality
import com.lilybloom.music.data.settings.DownloadQuality
import com.lilybloom.music.data.settings.DownloadLocation
import com.lilybloom.music.download.DownloadStoreSaf
import com.lilybloom.music.data.settings.AppFont
import java.util.Locale

internal enum class AppearanceSubPage { DYNAMIC_ISLAND, AMBIENT, FLOATING }

/** The groups of Settings that are pages of their own. */
enum class SettingsCategory(@param:StringRes val title: Int) {
    DOWNLOADS(R.string.downloads),
    PLAYBACK(R.string.playback),
    CONTENT_PREFERENCES(R.string.content_preferences),
    APPEARANCE(R.string.appearance),
    PERFORMANCE(R.string.performance),
    LOCAL_MUSIC(R.string.local_music),
    STORAGE(R.string.storage),
    NETWORK(R.string.network),
    YOUR_DATA(R.string.your_data),
    MISCELLANEOUS(R.string.miscellaneous),
    LANGUAGE(R.string.language),
    HELP(R.string.settings_help),
    ;

    val icon: ImageVector
        get() = when (this) {
            DOWNLOADS -> SfIcons.Download
            PLAYBACK -> SfIcons.PlayCircle
            CONTENT_PREFERENCES -> SfIcons.Video
            APPEARANCE -> SfIcons.Appearance
            PERFORMANCE -> SfIcons.Performance
            LOCAL_MUSIC -> SfIcons.LibraryMusic
            STORAGE -> SfIcons.Storage
            NETWORK -> SfIcons.Dns
            YOUR_DATA -> SfIcons.YourData
            MISCELLANEOUS -> SfIcons.Miscellaneous
            LANGUAGE -> SfIcons.Language
            HELP -> SfIcons.Miscellaneous
        }
}

/** The settings whose options are a page of their own — see [SettingsChoicePage]. */
enum class SettingsChoiceKind(@param:StringRes val title: Int) {
    AUDIO_QUALITY_WIFI(R.string.on_wifi),
    AUDIO_QUALITY_CELLULAR(R.string.on_mobile_data),
    DOWNLOAD_QUALITY(R.string.download_quality),
    DOWNLOAD_LOCATION(R.string.download_location),
    AUTOMIX_PERFORMANCE(R.string.automix_performance),
    BIT_PERFECT(R.string.bit_perfect_output),
    FONT(R.string.font),
    REDUCE_BLUR(R.string.reduce_dynamic_blur),
}

internal fun SettingsCategory.subtitle(): Int = when (this) {
    SettingsCategory.PLAYBACK -> R.string.settings_subtitle_playback
    SettingsCategory.CONTENT_PREFERENCES -> R.string.settings_subtitle_content
    SettingsCategory.PERFORMANCE -> R.string.settings_subtitle_performance
    SettingsCategory.APPEARANCE -> R.string.settings_subtitle_appearance
    SettingsCategory.LANGUAGE -> R.string.settings_subtitle_language
    SettingsCategory.LOCAL_MUSIC -> R.string.settings_subtitle_local_music
    SettingsCategory.STORAGE -> R.string.settings_subtitle_storage
    SettingsCategory.DOWNLOADS -> R.string.settings_subtitle_downloads
    SettingsCategory.YOUR_DATA -> R.string.settings_subtitle_your_data
    SettingsCategory.NETWORK -> R.string.settings_subtitle_network
    SettingsCategory.MISCELLANEOUS -> R.string.settings_subtitle_miscellaneous
    SettingsCategory.HELP -> R.string.settings_subtitle_help
}

/** The main page's categories, grouped the way people look for them. */
@Composable
internal fun SettingsCategoryList(
    onOpen: (SettingsCategory) -> Unit,
    wearRow: (@Composable () -> Unit)? = null,
) {
    val groups = listOf(
        R.string.playback to listOf(
            SettingsCategory.PLAYBACK,
            SettingsCategory.CONTENT_PREFERENCES,
            SettingsCategory.PERFORMANCE,
        ),
        R.string.appearance to listOf(
            SettingsCategory.APPEARANCE,
            SettingsCategory.LANGUAGE,
            SettingsCategory.MISCELLANEOUS,
        ),
        R.string.library to listOf(
            SettingsCategory.LOCAL_MUSIC,
            SettingsCategory.STORAGE,
        ),
        R.string.downloads to listOf(SettingsCategory.DOWNLOADS),
        R.string.settings_group_privacy to listOf(
            SettingsCategory.YOUR_DATA,
            SettingsCategory.NETWORK,
        ),
        R.string.settings_help to listOf(SettingsCategory.HELP),
    )
    groups.forEach { (header, categories) ->
        SettingsGroup(header = stringResource(header)) {
            categories.forEachIndexed { index, category ->
                if (index > 0) RowDivider()
                SettingsCategoryRow(category, onOpen)
            }
            if (header == R.string.playback && wearRow != null) {
                RowDivider()
                wearRow()
            }
        }
    }
}

@Composable
internal fun SettingsCategoryRow(
    category: SettingsCategory,
    onOpen: (SettingsCategory) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpen(category) }
            .heightIn(min = 64.dp)
            .padding(horizontal = ROW_INSET, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(ICON_TILE)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.06f))
                .border(
                    1.dp,
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                    RoundedCornerShape(12.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = category.icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(ICON_SIZE),
            )
        }
        Spacer(Modifier.width(ICON_GAP))
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(category.title),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(category.subtitle()),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(12.dp))
        Chevron()
    }
}

/** One of [SettingsChoiceKind]'s settings as a page: its options in a card. */
@Composable
fun SettingsChoicePage(
    choice: SettingsChoiceKind,
    onChosen: () -> Unit,
    /** Asks before a bit-perfect mode is turned on — see [SettingsScreen]. */
    onConfirmBitPerfect: (BitPerfectMode) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding),
    ) {
        SettingsPageTitle(stringResource(choice.title))
        when (choice) {
            SettingsChoiceKind.AUDIO_QUALITY_WIFI, SettingsChoiceKind.AUDIO_QUALITY_CELLULAR -> {
                val wifi = choice == SettingsChoiceKind.AUDIO_QUALITY_WIFI
                val wifiQuality by AppSettings.audioQualityWifi.collectAsStateWithLifecycle()
                val cellularQuality by AppSettings.audioQualityCellular.collectAsStateWithLifecycle()
                ChoiceGroup(
                    options = AudioQuality.entries.reversed(),
                    selected = if (wifi) wifiQuality else cellularQuality,
                    label = { it.localizedLabel() },
                    detail = { stringResource(R.string.quality_hourly, it.detail, it.hourly) },
                    footer = stringResource(
                        R.string.audio_quality_connection,
                        stringResource(if (wifi) R.string.wifi else R.string.mobile_data).lowercase(Locale.getDefault()),
                    ),
                ) { quality ->
                    if (wifi) AppSettings.setAudioQualityWifi(quality) else AppSettings.setAudioQualityCellular(quality)
                    onChosen()
                }
            }

            SettingsChoiceKind.DOWNLOAD_QUALITY -> {
                val selected by AppSettings.downloadQuality.collectAsStateWithLifecycle()
                ChoiceGroup(
                    options = DownloadQuality.entries.reversed(),
                    selected = selected,
                    label = { it.localizedLabel() },
                    detail = { stringResource(R.string.quality_per_track, it.detail, it.perTrack) },
                    footer = stringResource(R.string.download_quality_dialog_subtitle),
                ) { quality ->
                    AppSettings.setDownloadQuality(quality)
                    onChosen()
                }
            }

            SettingsChoiceKind.DOWNLOAD_LOCATION -> {
                val context = LocalContext.current
                val selected by AppSettings.downloadLocation.collectAsStateWithLifecycle()
                val customFolderName by AppSettings.customDownloadFolderName
                    .collectAsStateWithLifecycle()
                val customFolderUri by AppSettings.customDownloadTreeUri
                    .collectAsStateWithLifecycle()
                val folderPicker = rememberLauncherForActivityResult(
                    ActivityResultContracts.StartActivityForResult(),
                ) { result ->
                    if (result.resultCode != Activity.RESULT_OK) {
                        return@rememberLauncherForActivityResult
                    }
                    val folder = result.data?.data
                        ?: return@rememberLauncherForActivityResult
                    fun unavailable() {
                        Toast.makeText(
                            context,
                            context.getString(R.string.download_location_unavailable),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                    // The tree must be a writable folder that is reachable now, checked
                    // before the grant is persisted so a rejected pick never replaces a
                    val label = DownloadStoreSaf.validateTree(context, folder)
                    if (label == null) {
                        unavailable()
                        return@rememberLauncherForActivityResult
                    }
                    val granted = runCatching {
                        context.contentResolver.takePersistableUriPermission(
                            folder,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION or
                                Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                        )
                    }.isSuccess
                    if (!granted) {
                        unavailable()
                        return@rememberLauncherForActivityResult
                    }
                    AppSettings.setCustomDownloadFolder(folder.toString(), label)
                    onChosen()
                }
                ChoiceGroup(
                    options = DownloadLocation.entries,
                    selected = selected,
                    label = {
                        stringResource(
                            when (it) {
                                DownloadLocation.PRIVATE -> R.string.download_location_private
                                DownloadLocation.MUSIC -> R.string.download_location_music
                                DownloadLocation.CUSTOM_FOLDER -> R.string.download_location_custom
                            },
                        )
                    },
                    detail = {
                        when (it) {
                            DownloadLocation.PRIVATE ->
                                stringResource(R.string.download_location_private_detail)
                            DownloadLocation.MUSIC ->
                                stringResource(R.string.download_location_music_detail)
                            DownloadLocation.CUSTOM_FOLDER ->
                                if (customFolderUri.isBlank()) {
                                    stringResource(R.string.download_location_custom_detail)
                                } else {
                                    // Named from the tree itself, so a folder chosen
                                    // before labels were honest is corrected without
                                    DownloadStoreSaf.displayName(
                                        Uri.parse(customFolderUri),
                                        customFolderName,
                                    )
                                }
                        }
                    },
                    footer = stringResource(R.string.download_location_footer),
                ) { location ->
                    when {
                        location == DownloadLocation.CUSTOM_FOLDER &&
                            (customFolderUri.isBlank() || selected == DownloadLocation.CUSTOM_FOLDER) ->
                            // A device without a documents picker must not
                            // crash Settings for tapping this row.
                            runCatching {
                                folderPicker.launch(DownloadStoreSaf.sdMusicPickerIntent(context))
                            }.onFailure {
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.download_location_unavailable),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        else -> {
                            AppSettings.setDownloadLocation(location)
                            onChosen()
                        }
                    }
                }
            }

            SettingsChoiceKind.AUTOMIX_PERFORMANCE -> {
                val selected by AppSettings.automixPerformanceMode.collectAsStateWithLifecycle()
                ChoiceGroup(
                    options = AutomixPerformanceMode.entries,
                    selected = selected,
                    label = { it.localizedLabel() },
                    detail = {
                        stringResource(
                            when (it) {
                                AutomixPerformanceMode.EFFICIENT -> R.string.automix_mode_efficient_subtitle
                                AutomixPerformanceMode.BALANCED -> R.string.automix_mode_balanced_subtitle
                                AutomixPerformanceMode.PERFORMANCE -> R.string.automix_mode_performance_subtitle
                            },
                        )
                    },
                    footer = stringResource(R.string.automix_performance_warning),
                ) { mode ->
                    AppSettings.setAutomixPerformanceMode(mode)
                    onChosen()
                }
            }

            SettingsChoiceKind.BIT_PERFECT -> {
                val selected by AppSettings.bitPerfectMode.collectAsStateWithLifecycle()
                ChoiceGroup(
                    options = BitPerfectMode.entries,
                    selected = selected,
                    label = { it.localizedLabel() },
                    detail = { it.description() },
                    footer = stringResource(R.string.bit_perfect_sheet_warning),
                    enabled = { it.isSupported },
                ) { mode ->
                    onChosen()
                    if (mode == BitPerfectMode.OFF) AppSettings.setBitPerfectMode(mode) else onConfirmBitPerfect(mode)
                }
            }

            SettingsChoiceKind.REDUCE_BLUR -> {
                ReduceBlurGroup()
            }

            SettingsChoiceKind.FONT -> {
                val selected by AppSettings.appFont.collectAsStateWithLifecycle()
                ChoiceGroup(
                    options = AppFont.entries,
                    selected = selected,
                    label = { it.localizedLabel() },
                    detail = { it.description() },
                    footer = stringResource(R.string.font_footer),
                ) { font ->
                    AppSettings.setAppFont(font)
                    onChosen()
                }
            }
        }
        Spacer(Modifier.height(32.dp))
    }
}

/** A card of options, one of them ticked: the body of every choice page. */
@Composable
internal fun <T> ChoiceGroup(
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    footer: String?,
    detail: (@Composable (T) -> String)? = null,
    enabled: (T) -> Boolean = { true },
    /** Set where the card is one of several on its page rather than the whole of it. */
    header: String? = null,
    onSelect: (T) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    SettingsGroup(header = header, footer = footer, topSpacing = 0.dp) {
        options.forEachIndexed { index, option ->
            if (index > 0) {
                HorizontalDivider(
                    modifier = Modifier.padding(start = ROW_INSET),
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
            val available = enabled(option)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        if (option == selected) {
                            MaterialTheme.colorScheme.onBackground.copy(alpha = 0.06f)
                        } else {
                            Color.Transparent
                        },
                    )
                    .clickable(enabled = available) {
                        if (HapticsSettings.enabled) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        onSelect(option)
                    }
                    .alpha(if (available) 1f else 0.45f)
                    .heightIn(min = 52.dp)
                    .padding(horizontal = ROW_INSET, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = label(option),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    detail?.let {
                        Text(
                            text = it(option),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (option == selected) {
                    Spacer(Modifier.width(12.dp))
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onBackground),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            SfIcons.Check,
                            contentDescription = stringResource(R.string.selected),
                            tint = MaterialTheme.colorScheme.background,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

/** The reduce-blur submenu: one toggle per glass surface, blur on by default. */
@Composable
private fun ReduceBlurGroup() {
    val bottomBar by AppSettings.reduceBlurBottomBar.collectAsStateWithLifecycle()
    val bubbleAlive by AppSettings.bubbleGlassAlive.collectAsStateWithLifecycle()
    val dialog by AppSettings.reduceBlurDialog.collectAsStateWithLifecycle()
    val menu by AppSettings.reduceBlurMenu.collectAsStateWithLifecycle()
    val topBar by AppSettings.reduceBlurTopBar.collectAsStateWithLifecycle()
    val popup by AppSettings.reduceBlurPopup.collectAsStateWithLifecycle()
    val aurora by AppSettings.reduceBlurAurora.collectAsStateWithLifecycle()
    val subtitle = stringResource(R.string.reduce_blur_surface_subtitle)
    SettingsGroup(footer = stringResource(R.string.reduce_dynamic_blur_subtitle)) {
        SettingsRow(
            title = stringResource(R.string.reduce_blur_bottom_bar),
            subtitle = subtitle,
            trailing = {
                com.lilybloom.music.ui.components.IosSwitch(
                    checked = bottomBar,
                    onCheckedChange = AppSettings::setReduceBlurBottomBar,
                )
            },
            onClick = { AppSettings.setReduceBlurBottomBar(!bottomBar) },
        )
        RowDivider()
        SettingsRow(
            title = stringResource(R.string.bubble_glass_alive),
            subtitle = stringResource(R.string.bubble_glass_alive_subtitle),
            trailing = {
                com.lilybloom.music.ui.components.IosSwitch(
                    checked = bubbleAlive,
                    onCheckedChange = AppSettings::setBubbleGlassAlive,
                )
            },
            onClick = { AppSettings.setBubbleGlassAlive(!bubbleAlive) },
        )
        RowDivider()
        SettingsRow(
            title = stringResource(R.string.reduce_blur_dialog),
            subtitle = subtitle,
            trailing = {
                com.lilybloom.music.ui.components.IosSwitch(
                    checked = dialog,
                    onCheckedChange = AppSettings::setReduceBlurDialog,
                )
            },
            onClick = { AppSettings.setReduceBlurDialog(!dialog) },
        )
        RowDivider()
        SettingsRow(
            title = stringResource(R.string.reduce_blur_menu),
            subtitle = subtitle,
            trailing = {
                com.lilybloom.music.ui.components.IosSwitch(
                    checked = menu,
                    onCheckedChange = AppSettings::setReduceBlurMenu,
                )
            },
            onClick = { AppSettings.setReduceBlurMenu(!menu) },
        )
        RowDivider()
        SettingsRow(
            title = stringResource(R.string.reduce_blur_top_bar),
            subtitle = subtitle,
            trailing = {
                com.lilybloom.music.ui.components.IosSwitch(
                    checked = topBar,
                    onCheckedChange = AppSettings::setReduceBlurTopBar,
                )
            },
            onClick = { AppSettings.setReduceBlurTopBar(!topBar) },
        )
        RowDivider()
        SettingsRow(
            title = stringResource(R.string.reduce_blur_popup),
            subtitle = subtitle,
            trailing = {
                com.lilybloom.music.ui.components.IosSwitch(
                    checked = popup,
                    onCheckedChange = AppSettings::setReduceBlurPopup,
                )
            },
            onClick = { AppSettings.setReduceBlurPopup(!popup) },
        )
        RowDivider()
        SettingsRow(
            title = stringResource(R.string.reduce_blur_aurora),
            subtitle = stringResource(R.string.reduce_blur_aurora_subtitle),
            trailing = {
                com.lilybloom.music.ui.components.IosSwitch(
                    checked = aurora,
                    onCheckedChange = AppSettings::setReduceBlurAurora,
                )
            },
            onClick = { AppSettings.setReduceBlurAurora(!aurora) },
        )
    }
}
