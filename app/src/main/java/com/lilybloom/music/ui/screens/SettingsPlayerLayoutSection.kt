package com.lilybloom.music.ui.screens

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.R
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.ArtworkCornerStyle
import com.lilybloom.music.data.settings.CoverSize
import com.lilybloom.music.data.settings.PlayerTitleAlignment
import com.lilybloom.music.data.settings.PlayerTitleSize
import com.lilybloom.music.data.settings.SeekBarStyle
import com.lilybloom.music.data.settings.TransportIconStyle
import com.lilybloom.music.data.settings.VolumeBarStyle
import com.lilybloom.music.ui.components.IosSwitch
import com.lilybloom.music.ui.icons.SfIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The Appearance player-layout group: cover size, a listener-picked cover
 * image, and the custom layout choices the portrait player applies.
 */
@Composable
internal fun SettingsPlayerLayoutSection(
    context: Context,
    search: SettingsSearch,
    shows: (SettingsCategory) -> Boolean,
) {
    if (!shows(SettingsCategory.APPEARANCE)) return
    val coverSize by AppSettings.coverSize.collectAsStateWithLifecycle()
    val customArtworkEnabled by AppSettings.customArtworkEnabled.collectAsStateWithLifecycle()
    val customArtworkPath by AppSettings.customArtworkPath.collectAsStateWithLifecycle()
    val seekBarStyle by AppSettings.seekBarStyle.collectAsStateWithLifecycle()
    val volumeBarStyle by AppSettings.volumeBarStyle.collectAsStateWithLifecycle()
    val transportIconStyle by AppSettings.transportIconStyle.collectAsStateWithLifecycle()
    val titleAlignment by AppSettings.playerTitleAlignment.collectAsStateWithLifecycle()
    val titleSize by AppSettings.playerTitleSize.collectAsStateWithLifecycle()
    val cornerStyle by AppSettings.artworkCornerStyle.collectAsStateWithLifecycle()
    val showShuffleRepeat by AppSettings.showShuffleRepeatButtons.collectAsStateWithLifecycle()
    val showPlayerStats by AppSettings.showPlayerStats.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var cropBitmap by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            cropBitmap = withContext(Dispatchers.IO) {
                decodeCustomArtwork(context, uri)
            }
        }
    }
    cropBitmap?.let { bitmap ->
        CustomArtworkCropDialog(
            bitmap = bitmap,
            onCancel = { cropBitmap = null },
            onSave = { cropped ->
                cropBitmap = null
                scope.launch {
                    val saved = withContext(Dispatchers.IO) {
                        saveCustomArtwork(context, cropped)
                    }
                    if (saved != null) {
                        AppSettings.setCustomArtworkPath(saved)
                        AppSettings.setCustomArtworkEnabled(true)
                    }
                }
            },
        )
    }

    SearchableSettingsGroup(
        search,
        header = stringResource(R.string.settings_group_player_layout),
        category = stringResource(R.string.appearance),
        subgroup = true,
    ) {
        val coverTitle = stringResource(R.string.cover_size)
        row(coverTitle, "cover", "artwork", "size", "player", "layout") {
            SettingsRow(icon = SfIcons.Apps, title = coverTitle)
            SegmentedControl(
                options = listOf(
                    stringResource(R.string.cover_size_small),
                    stringResource(R.string.cover_size_medium),
                    stringResource(R.string.cover_size_large),
                ),
                selectedIndex = CoverSize.entries.indexOf(coverSize),
                onSelect = { AppSettings.setCoverSize(CoverSize.entries[it]) },
                modifier = Modifier.padding(start = ROW_INSET, end = ROW_INSET, bottom = 14.dp),
            )
        }
        val customTitle = stringResource(R.string.custom_artwork)
        row(customTitle, "custom", "artwork", "cover", "image", "photo", "player") {
            SettingsRow(
                icon = SfIcons.Apps,
                title = customTitle,
                subtitle = stringResource(R.string.custom_artwork_subtitle),
                trailing = {
                    IosSwitch(
                        checked = customArtworkEnabled,
                        onCheckedChange = { enabled ->
                            if (enabled && customArtworkPath.isBlank()) {
                                imagePicker.launch("image/*")
                            } else {
                                AppSettings.setCustomArtworkEnabled(enabled)
                            }
                        },
                    )
                },
                onClick = {
                    if (customArtworkPath.isBlank()) {
                        imagePicker.launch("image/*")
                    } else {
                        AppSettings.setCustomArtworkEnabled(!customArtworkEnabled)
                    }
                },
            )
        }
        val chooseTitle = stringResource(R.string.choose_custom_artwork)
        row(chooseTitle, "custom", "artwork", "image", "choose", "photo") {
            SettingsRow(
                icon = SfIcons.Apps,
                title = chooseTitle,
                onClick = { imagePicker.launch("image/*") },
            )
        }
        val seekTitle = stringResource(R.string.seek_bar_style)
        row(seekTitle, "seek", "scrubber", "progress", "bar", "player", "layout") {
            SettingsRow(icon = SfIcons.Apps, title = seekTitle)
            SegmentedControl(
                options = listOf(
                    stringResource(R.string.style_wavy),
                    stringResource(R.string.style_straight),
                    stringResource(R.string.style_thick),
                ),
                selectedIndex = SeekBarStyle.entries.indexOf(seekBarStyle),
                onSelect = { AppSettings.setSeekBarStyle(SeekBarStyle.entries[it]) },
                modifier = Modifier.padding(start = ROW_INSET, end = ROW_INSET, bottom = 14.dp),
            )
        }
        val volumeTitle = stringResource(R.string.volume_bar_style)
        row(volumeTitle, "volume", "bar", "player", "layout") {
            SettingsRow(icon = SfIcons.Apps, title = volumeTitle)
            SegmentedControl(
                options = listOf(
                    stringResource(R.string.style_glass),
                    stringResource(R.string.style_thin),
                    stringResource(R.string.style_compact),
                ),
                selectedIndex = VolumeBarStyle.entries.indexOf(volumeBarStyle),
                onSelect = { AppSettings.setVolumeBarStyle(VolumeBarStyle.entries[it]) },
                modifier = Modifier.padding(start = ROW_INSET, end = ROW_INSET, bottom = 14.dp),
            )
        }
        val transportTitle = stringResource(R.string.transport_icon_style)
        row(transportTitle, "transport", "icon", "play", "pause", "player", "layout") {
            SettingsRow(icon = SfIcons.Apps, title = transportTitle)
            SegmentedControl(
                options = listOf(
                    stringResource(R.string.style_default),
                    stringResource(R.string.style_compact),
                    stringResource(R.string.cover_size_large),
                ),
                selectedIndex = TransportIconStyle.entries.indexOf(transportIconStyle),
                onSelect = { AppSettings.setTransportIconStyle(TransportIconStyle.entries[it]) },
                modifier = Modifier.padding(start = ROW_INSET, end = ROW_INSET, bottom = 14.dp),
            )
        }
        val alignmentTitle = stringResource(R.string.player_title_alignment)
        row(alignmentTitle, "title", "alignment", "center", "player", "layout") {
            SettingsRow(icon = SfIcons.Apps, title = alignmentTitle)
            SegmentedControl(
                options = listOf(
                    stringResource(R.string.align_start),
                    stringResource(R.string.align_center),
                ),
                selectedIndex = PlayerTitleAlignment.entries.indexOf(titleAlignment),
                onSelect = { AppSettings.setPlayerTitleAlignment(PlayerTitleAlignment.entries[it]) },
                modifier = Modifier.padding(start = ROW_INSET, end = ROW_INSET, bottom = 14.dp),
            )
        }
        val titleSizeTitle = stringResource(R.string.player_title_size)
        row(titleSizeTitle, "title", "size", "font", "player", "layout") {
            SettingsRow(icon = SfIcons.Apps, title = titleSizeTitle)
            SegmentedControl(
                options = listOf(
                    stringResource(R.string.cover_size_small),
                    stringResource(R.string.cover_size_medium),
                    stringResource(R.string.cover_size_large),
                ),
                selectedIndex = PlayerTitleSize.entries.indexOf(titleSize),
                onSelect = { AppSettings.setPlayerTitleSize(PlayerTitleSize.entries[it]) },
                modifier = Modifier.padding(start = ROW_INSET, end = ROW_INSET, bottom = 14.dp),
            )
        }
        val cornerTitle = stringResource(R.string.artwork_corner_style)
        row(cornerTitle, "artwork", "corner", "rounded", "square", "player", "layout") {
            SettingsRow(icon = SfIcons.Apps, title = cornerTitle)
            SegmentedControl(
                options = listOf(
                    stringResource(R.string.corner_rounded),
                    stringResource(R.string.corner_square),
                    stringResource(R.string.corner_soft),
                ),
                selectedIndex = ArtworkCornerStyle.entries.indexOf(cornerStyle),
                onSelect = { AppSettings.setArtworkCornerStyle(ArtworkCornerStyle.entries[it]) },
                modifier = Modifier.padding(start = ROW_INSET, end = ROW_INSET, bottom = 14.dp),
            )
        }
        val shuffleTitle = stringResource(R.string.show_shuffle_repeat)
        row(shuffleTitle, "shuffle", "repeat", "buttons", "player", "layout") {
            SettingsRow(
                icon = SfIcons.Apps,
                title = shuffleTitle,
                trailing = {
                    IosSwitch(
                        checked = showShuffleRepeat,
                        onCheckedChange = AppSettings::setShowShuffleRepeatButtons,
                    )
                },
                onClick = { AppSettings.setShowShuffleRepeatButtons(!showShuffleRepeat) },
            )
        }
        val statsTitle = stringResource(R.string.show_player_stats)
        row(statsTitle, "stats", "stream", "quality", "player", "layout") {
            SettingsRow(
                icon = SfIcons.Apps,
                title = statsTitle,
                trailing = {
                    IosSwitch(
                        checked = showPlayerStats,
                        onCheckedChange = AppSettings::setShowPlayerStats,
                    )
                },
                onClick = { AppSettings.setShowPlayerStats(!showPlayerStats) },
            )
        }
    }
}
