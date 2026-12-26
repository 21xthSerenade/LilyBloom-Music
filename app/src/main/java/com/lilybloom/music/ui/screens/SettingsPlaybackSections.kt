package com.lilybloom.music.ui.screens

import com.lilybloom.music.playback.audio.bitperfect.usb.UsbVolume

import com.lilybloom.music.ui.icons.SfIcons
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.MaterialTheme
import com.lilybloom.music.ui.components.IosSwitch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.NerdStats
import com.lilybloom.music.data.settings.AppSettings
import android.net.Uri
import com.lilybloom.music.data.settings.DownloadLocation
import com.lilybloom.music.download.DownloadStoreSaf
import com.lilybloom.music.data.settings.OutputPcmMode
import com.lilybloom.music.data.settings.BitPerfectMode
import com.lilybloom.music.playback.AudioOutputStatus
import com.lilybloom.music.playback.audio.bitperfect.BitPerfectOutput
import com.lilybloom.music.data.settings.AutomixPerformanceMode
import com.lilybloom.music.playback.smart.AutomixModels
import com.lilybloom.music.R
import java.util.Locale

@Composable
internal fun SettingsDownloadsPlaybackSections(
    search: SettingsSearch,
    shows: (SettingsCategory) -> Boolean,
    metered: Boolean?,
    crossfade: Int,
    smartFade: Boolean,
    hapticFeedback: Boolean,
    automixModels: AutomixModels.State,
    automixPerformance: AutomixPerformanceMode,
    skipSilence: Boolean,
    sleepTimerFadeOut: Boolean,
    spatialAudio: Boolean,
    outputPcmMode: OutputPcmMode,
    preferUsbDac: Boolean,
    bitPerfectMode: BitPerfectMode,
    bitPerfectStatus: BitPerfectOutput.Status,
    bitPerfectReady: Boolean,
    dacVolume: UsbVolume.Snapshot?,
    usbAllowFixedVolume: Boolean,
    convertForLimitedDac: Boolean,
    loudnessNormalization: Boolean,
    loudnessOffOnSpeaker: Boolean,
    outputStatus: AudioOutputStatus.Snapshot,
    playingFormat: NerdStats.Snapshot?,
    playingDolbyAtmos: Boolean,
    autoPlayOnBluetoothConnection: Boolean,
    onConfirmDeleteAutomixModelChange: (Boolean) -> Unit,
    onEqualizer: () -> Unit,
    onConfirmFixedVolume: () -> Unit,
    onOpenChoice: (SettingsChoiceKind) -> Unit,
) {
    if (shows(SettingsCategory.DOWNLOADS)) SearchableSettingsGroup(
        search, header = stringResource(R.string.settings_group_quality_connection),
        category = stringResource(R.string.downloads), subgroup = true,
    ) {
        val downloadQualityTitle = stringResource(R.string.download_quality)
        row(downloadQualityTitle, "offline", "lossless") {
            val downloadQuality by AppSettings.downloadQuality
                .collectAsStateWithLifecycle()
            SettingsRow(
                icon = SfIcons.Download,
                title = downloadQualityTitle,
                subtitle = stringResource(R.string.download_quality_subtitle, downloadQuality.perTrack),
                value = downloadQuality.localizedLabel(),
                onClick = { onOpenChoice(SettingsChoiceKind.DOWNLOAD_QUALITY) },
            )
        }
        val downloadWifiOnlyTitle = stringResource(R.string.download_wifi_only)
        row(downloadWifiOnlyTitle, "wi-fi", "cellular", divided = false) {
            val wifiOnlyDownloads by AppSettings.wifiOnlyDownloads
                .collectAsStateWithLifecycle()
            SettingsSubRow(
                title = downloadWifiOnlyTitle,
                checked = wifiOnlyDownloads,
                onCheckedChange = AppSettings::setWifiOnlyDownloads,
                badge = stringResource(R.string.blocking).takeIf { wifiOnlyDownloads && metered == true },
            )
        }
    }

    if (shows(SettingsCategory.DOWNLOADS)) SearchableSettingsGroup(
        search, header = stringResource(R.string.settings_group_library_sync),
        category = stringResource(R.string.downloads), subgroup = true,
    ) {
        val downloadLocationTitle = stringResource(R.string.download_location)
        row(downloadLocationTitle, "music folder", "sd card", "custom folder", "storage") {
            val downloadLocation by AppSettings.downloadLocation
                .collectAsStateWithLifecycle()
            val customFolderName by AppSettings.customDownloadFolderName
                .collectAsStateWithLifecycle()
            val customFolderUri by AppSettings.customDownloadTreeUri
                .collectAsStateWithLifecycle()
            val locationLabel = stringResource(
                when (downloadLocation) {
                    DownloadLocation.PRIVATE -> R.string.download_location_private
                    DownloadLocation.MUSIC -> R.string.download_location_music
                    DownloadLocation.CUSTOM_FOLDER -> R.string.download_location_custom
                },
            )
            SettingsRow(
                icon = SfIcons.Download,
                title = downloadLocationTitle,
                subtitle = when (downloadLocation) {
                    DownloadLocation.PRIVATE ->
                        stringResource(R.string.download_location_private_detail)
                    DownloadLocation.MUSIC -> stringResource(R.string.download_location_music_detail)
                    DownloadLocation.CUSTOM_FOLDER ->
                        if (customFolderUri.isBlank()) {
                            stringResource(R.string.download_location_unavailable)
                        } else {
                            DownloadStoreSaf.displayName(
                                Uri.parse(customFolderUri),
                                customFolderName,
                            )
                        }
                },
                value = locationLabel,
                onClick = { onOpenChoice(SettingsChoiceKind.DOWNLOAD_LOCATION) },
            )
        }
        val syncPlaylistsTitle = stringResource(R.string.sync_downloaded_playlists)
        row(syncPlaylistsTitle, "playlist", "new songs", "background", "automatic") {
            val syncDownloadedPlaylists by AppSettings.syncDownloadedPlaylists
                .collectAsStateWithLifecycle()
            SettingsSubRow(
                title = syncPlaylistsTitle,
                checked = syncDownloadedPlaylists,
                onCheckedChange = AppSettings::setSyncDownloadedPlaylists,
                subtitle = stringResource(R.string.sync_downloaded_playlists_subtitle),
            )
        }
        val downloadLikedTitle = stringResource(R.string.download_liked_songs)
        row(downloadLikedTitle, "liked", "favorites", "offline", "automatic") {
            val downloadLikedSongs by AppSettings.downloadLikedSongs
                .collectAsStateWithLifecycle()
            SettingsSubRow(
                title = downloadLikedTitle,
                checked = downloadLikedSongs,
                onCheckedChange = AppSettings::setDownloadLikedSongs,
                subtitle = stringResource(R.string.download_liked_songs_subtitle),
            )
        }
    }

    if (shows(SettingsCategory.PLAYBACK)) SearchableSettingsGroup(
        search, header = stringResource(R.string.settings_group_output),
        category = stringResource(R.string.playback), subgroup = true,
        footer = stringResource(R.string.bit_perfect_bypassed_footer).takeIf { bitPerfectReady },
    ) {
        val nowPlayingFormatTitle = stringResource(R.string.now_playing_format)
        row(nowPlayingFormatTitle, "codec", "bitrate", "sample rate", "bit depth", "hi-res", "lossless", "opus", "flac") {
            SettingsRow(
                icon = SfIcons.MusicNote,
                title = nowPlayingFormatTitle,
                subtitle = playingFormat?.let { format ->
                    listOfNotNull(
                        NerdStats.codecLabel(format.mimeType)
                            ?.let { codec ->
                                when {
                                    format.container == null -> codec
                                    codec == "PCM" -> format.container
                                    else -> "$codec (${format.container})"
                                }
                            },
                        format.bitDepth?.takeIf { format.isLossless }?.let { "$it-bit" },
                        format.sampleRateHz?.let { rate ->
                            NerdStats.megahertzLabel(rate)
                                ?: "${"%.1f".format(java.util.Locale.ROOT, rate / 1000f).removeSuffix(".0")} kHz"
                        },
                        format.bitrateKbps?.let { "$it kbps" },
                        format.channels?.let { channels ->
                            when (channels) {
                                1 -> stringResource(R.string.mono)
                                2 -> stringResource(R.string.stereo)
                                else -> "$channels ch"
                            }
                        },
                    ).joinToString(" · ").ifEmpty { null }
                } ?: stringResource(R.string.now_playing_format_none),
                value = when {
                    playingFormat?.isHiRes == true -> stringResource(R.string.hi_res_lossless)
                    playingFormat?.isLossless == true -> stringResource(R.string.lossless)
                    playingFormat?.isDolbyAtmos == true -> stringResource(R.string.dolby_atmos)
                    playingFormat?.isHiQuality == true -> stringResource(R.string.high_quality)
                    else -> null
                },
            )
        }
        val outputPrecisionTitle = stringResource(R.string.output_precision)
        row(outputPrecisionTitle, "pcm", "bit depth", "sample rate", "dac") {
            SettingsRow(
                icon = SfIcons.GraphicEq,
                title = outputPrecisionTitle,
                subtitle = buildString {
                    append(outputStatus.sink)
                    append(" · ")
                    append(outputStatus.deviceName)
                    (outputStatus.actualSampleRateHz ?: outputStatus.sampleRatesHz.firstOrNull())
                        ?.let { append(" · ${it / 1000.0} kHz") }
                    append(" · ")
                    append(AudioOutputStatus.encodingLabel(outputStatus))
                },
            )
            SegmentedControl(
                options = OutputPcmMode.entries.map(OutputPcmMode::label),
                selectedIndex = OutputPcmMode.entries.indexOf(outputPcmMode),
                onSelect = { AppSettings.setOutputPcmMode(OutputPcmMode.entries[it]) },
                modifier = Modifier.padding(start = TEXT_INSET, end = ROW_INSET, bottom = 14.dp),
            )
        }
        val preferUsbDacTitle = stringResource(R.string.prefer_usb_dac)
        row(preferUsbDacTitle, "headphone", "output") {
            SettingsSubRow(
                title = preferUsbDacTitle,
                checked = preferUsbDac,
                onCheckedChange = AppSettings::setPreferUsbDac,
                badge = stringResource(R.string.connected).takeIf { outputStatus.isUsb },
            )
        }
        val bitPerfectTitle = stringResource(R.string.bit_perfect_output)
        row(bitPerfectTitle, "usb", "dac", "exclusive", "hi-res", "bitperfect") {
            SettingsRow(
                icon = SfIcons.Usb,
                title = bitPerfectTitle,
                subtitleContent = {
                    Column {
                        Text(
                            text = bitPerfectSubtitle(bitPerfectMode, bitPerfectStatus),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = bitPerfectMode.localizedLabel(),
                            modifier = Modifier.padding(top = 2.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                },
                onClick = { onOpenChoice(SettingsChoiceKind.BIT_PERFECT) },
            )
        }
        dacVolume?.let { volume ->
            val dacVolumeTitle = stringResource(R.string.dac_volume)
            row(dacVolumeTitle, "volume", "usb", "dac", divided = false) {
                SliderRow(
                    icon = SfIcons.VolumeUp,
                    title = dacVolumeTitle,
                    subtitle = stringResource(R.string.dac_volume_subtitle),
                    value = "%.1f dB".format(volume.currentDb),
                    sliderValue = volume.currentDb.toFloat(),
                    onSliderValue = { BitPerfectOutput.setHardwareVolume(it.toDouble()) },
                    valueRange = volume.minDb.toFloat()..volume.maxDb.toFloat(),
                    steps = 0,
                )
            }
        }
        if (bitPerfectMode == BitPerfectMode.USB_DIRECT) {
            val fixedVolumeTitle = stringResource(R.string.usb_allow_fixed_volume)
            row(fixedVolumeTitle, "volume", "usb", "dac", divided = false) {
                SettingsSubRow(
                    title = fixedVolumeTitle,
                    subtitle = stringResource(R.string.usb_allow_fixed_volume_subtitle),
                    checked = usbAllowFixedVolume,
                    onCheckedChange = { on ->
                        if (on) onConfirmFixedVolume() else AppSettings.setUsbAllowFixedVolume(false)
                    },
                )
            }
        }
        if (bitPerfectMode != BitPerfectMode.OFF && bitPerfectMode.isSupported) {
            val convertTitle = stringResource(R.string.convert_for_limited_dac)
            row(convertTitle, "convert", "resample", "usb", "dac", "bitperfect", divided = false) {
                SettingsSubRow(
                    title = convertTitle,
                    subtitle = stringResource(R.string.convert_for_limited_dac_subtitle),
                    checked = convertForLimitedDac,
                    onCheckedChange = AppSettings::setConvertForLimitedDac,
                )
            }
        }
    }

    if (shows(SettingsCategory.PLAYBACK)) SearchableSettingsGroup(
        search, header = stringResource(R.string.settings_group_loudness),
        category = stringResource(R.string.playback), subgroup = true,
    ) {
        val loudnessTitle = stringResource(R.string.loudness_normalization)
        row(loudnessTitle, "loudness", "volume", "normalize", "replaygain", "lufs") {
            BypassedByBitPerfect(bitPerfectReady) {
                SettingsRow(
                    icon = SfIcons.VolumeUp,
                    title = loudnessTitle,
                    subtitle = stringResource(R.string.loudness_normalization_subtitle),
                    trailing = {
                        IosSwitch(
                            checked = loudnessNormalization,
                            onCheckedChange = AppSettings::setLoudnessNormalization,
                        )
                    },
                    onClick = { AppSettings.setLoudnessNormalization(!loudnessNormalization) },
                )
            }
        }
        val loudnessSpeakerTitle = stringResource(R.string.loudness_off_on_speaker)
        row(loudnessSpeakerTitle, "loudness", "speaker", "normalize") {
            BypassedByBitPerfect(bitPerfectReady) {
                SettingsSubRow(
                    title = loudnessSpeakerTitle,
                    checked = loudnessOffOnSpeaker,
                    onCheckedChange = AppSettings::setLoudnessOffOnSpeaker,
                )
            }
        }
    }

    SettingsPlaybackBehaviorSections(
        search = search,
        shows = shows,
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
        onConfirmDeleteAutomixModelChange = onConfirmDeleteAutomixModelChange,
        onEqualizer = onEqualizer,
        onConfirmFixedVolume = onConfirmFixedVolume,
        onOpenChoice = onOpenChoice,
    )
}
