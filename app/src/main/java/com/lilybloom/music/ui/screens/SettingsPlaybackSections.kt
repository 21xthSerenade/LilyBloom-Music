package com.lilybloom.music.ui.screens

import com.lilybloom.music.playback.audio.bitperfect.usb.UsbVolume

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
        val exportDownloadsTitle = stringResource(R.string.export_compatible_downloads)
        row(exportDownloadsTitle, "music folder") {
            val exportDownloads by AppSettings.exportDownloads
                .collectAsStateWithLifecycle()
            SettingsSubRow(
                title = exportDownloadsTitle,
                checked = exportDownloads,
                onCheckedChange = AppSettings::setExportDownloads,
                subtitle = "Music/LilyBloom Music".takeIf { exportDownloads },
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

    if (shows(SettingsCategory.PLAYBACK)) SearchableSettingsGroup(
        search, header = stringResource(R.string.settings_group_transitions),
        category = stringResource(R.string.playback), subgroup = true,
    ) {
        if (!smartFade) {
            val crossfadeTitle = stringResource(R.string.crossfade)
            row(crossfadeTitle, "fade", "gapless") {
                BypassedByBitPerfect(bitPerfectReady) {
                    SliderRow(
                        icon = SfIcons.Waves,
                        title = crossfadeTitle,
                        subtitle = stringResource(R.string.crossfade_subtitle),
                        value = if (crossfade == 0) stringResource(R.string.off) else "${crossfade}s",
                        sliderValue = crossfade.toFloat(),
                        onSliderValue = { AppSettings.setCrossfadeSeconds(it.roundToInt()) },
                        valueRange = 0f..12f,
                        steps = 11,
                    )
                }
            }
        }
        val automixTitle = stringResource(R.string.automix)
        val artTransitionTitle = stringResource(R.string.automix_art_transition)
        val miniArtTransitionTitle = stringResource(R.string.automix_mini_art_transition)
        row(
            automixTitle, "crossfade", "smart fade", "mix", "beta",
            artTransitionTitle.takeIf { smartFade }, miniArtTransitionTitle.takeIf { smartFade },
        ) {
            BypassedByBitPerfect(bitPerfectReady) {
                SettingsRow(
                    icon = SfIcons.AutoAwesome,
                    title = automixTitle,
                    badge = stringResource(R.string.beta),
                    subtitle = stringResource(
                        if (smartFade) R.string.automix_enabled_subtitle else R.string.automix_disabled_subtitle,
                    ),
                    trailing = {
                        IosSwitch(
                            checked = smartFade,
                            onCheckedChange = AppSettings::setSmartFadeEnabled,
                        )
                    },
                    onClick = { AppSettings.setSmartFadeEnabled(!smartFade) },
                )
                if (smartFade) {
                    val artwork by AppSettings.autoMixArtwork.collectAsStateWithLifecycle()
                    SettingsSubRow(
                        title = artTransitionTitle,
                        subtitle = stringResource(R.string.automix_art_transition_subtitle),
                        checked = artwork.artTransition,
                        onCheckedChange = AppSettings::setAutoMixArtTransition,
                        enabled = !bitPerfectReady,
                        subtitleEndPadding = 12.dp,
                    )
                    SettingsSubRow(
                        title = miniArtTransitionTitle,
                        subtitle = stringResource(R.string.automix_mini_art_transition_subtitle),
                        checked = artwork.miniPlayerTransition,
                        onCheckedChange = AppSettings::setAutoMixMiniPlayerTransition,
                        enabled = !bitPerfectReady,
                        titleMaxLines = 2,
                        subtitleEndPadding = 12.dp,
                    )
                }
            }
        }
    }

    if (shows(SettingsCategory.PLAYBACK)) SearchableSettingsGroup(
        search, header = stringResource(R.string.settings_group_karaoke_models),
        category = stringResource(R.string.playback), subgroup = true,
    ) {
        val karaokeTitle = stringResource(R.string.karaoke_setting)
        row(karaokeTitle, "karaoke", "sing", "stems", "vocals", "beta") {
            val karaokeFeature by AppSettings.karaokeFeature.collectAsStateWithLifecycle()
            val setKaraoke = { on: Boolean ->
                if (on) KaraokeAlert.asking = true else AppSettings.setKaraokeFeature(false)
            }
            SettingsRow(
                icon = SfIcons.MusicMicrophone,
                title = karaokeTitle,
                badge = stringResource(R.string.beta),
                subtitle = stringResource(R.string.karaoke_setting_subtitle),
                trailing = { IosSwitch(checked = karaokeFeature, onCheckedChange = setKaraoke) },
                onClick = { setKaraoke(!karaokeFeature) },
            )
        }
        val automixModelTitle = stringResource(R.string.automix_model)
        row(automixModelTitle, "automix", "karaoke", "model", "download", "storage", "free space") {
            val modelMb = (AutomixModels.totalBytes / 1_000_000).toInt()
            when (val model = automixModels) {
                is AutomixModels.State.Downloading -> SettingsRow(
                    icon = SfIcons.Download,
                    title = automixModelTitle,
                    subtitle = stringResource(
                        R.string.automix_models_downloading,
                        modelMb,
                        (model.fraction * 100).toInt(),
                    ),
                )
                AutomixModels.State.Failed -> SettingsRow(
                    icon = SfIcons.Download,
                    title = automixModelTitle,
                    subtitleContent = {
                        SubtitleWithAction(
                            stringResource(R.string.automix_models_failed),
                            stringResource(R.string.retry),
                        )
                    },
                    onClick = AutomixModels::download,
                    trailing = {},
                )
                AutomixModels.State.Ready -> SettingsRow(
                    icon = SfIcons.Downloaded,
                    title = automixModelTitle,
                    subtitleContent = {
                        SubtitleWithAction(
                            stringResource(R.string.automix_model_ready, (AutomixModels.presentBytes / 1_000_000).toInt()),
                            stringResource(R.string.delete),
                            actionColor = MaterialTheme.colorScheme.error,
                        )
                    },
                    onClick = { onConfirmDeleteAutomixModelChange(true) },
                    trailing = {},
                )
                AutomixModels.State.Missing -> SettingsRow(
                    icon = SfIcons.Download,
                    title = automixModelTitle,
                    subtitleContent = {
                        SubtitleWithAction(
                            stringResource(R.string.automix_model_missing),
                            stringResource(R.string.automix_model_download, (AutomixModels.missingBytes / 1_000_000).toInt()),
                        )
                    },
                    onClick = AutomixModels::download,
                    trailing = {},
                )
            }
        }
        val automixPerformanceTitle = stringResource(R.string.automix_performance)
        row(automixPerformanceTitle, "cpu", "battery") {
            BypassedByBitPerfect(bitPerfectReady) {
                SettingsRow(
                    icon = SfIcons.Tune,
                    title = automixPerformanceTitle,
                    subtitle = stringResource(R.string.automix_performance_subtitle),
                    value = automixPerformance.localizedLabel(),
                    onClick = { onOpenChoice(SettingsChoiceKind.AUTOMIX_PERFORMANCE) },
                )
            }
        }
    }

    if (shows(SettingsCategory.PLAYBACK)) SearchableSettingsGroup(
        search, header = stringResource(R.string.settings_group_behaviour),
        category = stringResource(R.string.playback), subgroup = true,
    ) {
        val skipSilenceTitle = stringResource(R.string.skip_silence)
        row(skipSilenceTitle, "silence") {
            BypassedByBitPerfect(bitPerfectReady) {
                SettingsRow(
                    icon = SfIcons.VolumeOff,
                    title = skipSilenceTitle,
                    subtitle = if (outputStatus.actualEncoding == AudioFormat.ENCODING_PCM_FLOAT) {
                        stringResource(R.string.skip_silence_float_subtitle)
                    } else {
                        stringResource(R.string.skip_silence_subtitle)
                    },
                    trailing = {
                        IosSwitch(
                            checked = skipSilence,
                            onCheckedChange = AppSettings::setSkipSilence,
                        )
                    },
                    onClick = { AppSettings.setSkipSilence(!skipSilence) },
                )
            }
        }
        val hapticFeedbackTitle = stringResource(R.string.haptic_feedback)
        row(hapticFeedbackTitle, "haptic", "vibration", "feedback", "touch", "watch") {
            SettingsRow(
                icon = SfIcons.SmartButton,
                title = hapticFeedbackTitle,
                subtitle = stringResource(R.string.haptic_feedback_subtitle),
                trailing = {
                    IosSwitch(
                        checked = hapticFeedback,
                        onCheckedChange = AppSettings::setHapticFeedbackEnabled,
                    )
                },
                onClick = { AppSettings.setHapticFeedbackEnabled(!hapticFeedback) },
            )
        }
        val sleepTimerFadeOutTitle = stringResource(R.string.sleep_timer_fade_out)
        row(sleepTimerFadeOutTitle, "sleep", "timer", "fade") {
            SettingsRow(
                icon = SfIcons.SleepTimer,
                title = sleepTimerFadeOutTitle,
                subtitle = stringResource(R.string.sleep_timer_fade_out_subtitle),
                trailing = {
                    IosSwitch(
                        checked = sleepTimerFadeOut,
                        onCheckedChange = AppSettings::setSleepTimerFadeOut,
                    )
                },
                onClick = { AppSettings.setSleepTimerFadeOut(!sleepTimerFadeOut) },
            )
        }
        val autoPlayOnBluetoothConnectionTitle = stringResource(R.string.auto_play_on_bluetooth_connection)
        row(autoPlayOnBluetoothConnectionTitle, "bluetooth", "auto", "play") {
            SettingsRow(
                icon = LilyBloomIcons.BluetoothBroadcast,
                title = autoPlayOnBluetoothConnectionTitle,
                subtitle = stringResource(R.string.auto_play_on_bluetooth_connection_subtitle),
                trailing = {
                    IosSwitch(
                        checked = autoPlayOnBluetoothConnection,
                        onCheckedChange = AppSettings::setAutoPlayOnBluetoothConnection,
                    )
                },
                onClick = { AppSettings.setAutoPlayOnBluetoothConnection(!autoPlayOnBluetoothConnection) },
            )
        }
    }

    if (shows(SettingsCategory.PLAYBACK)) SearchableSettingsGroup(
        search, header = stringResource(R.string.settings_group_sound),
        category = stringResource(R.string.playback), subgroup = true,
    ) {
        val spatialAudioTitle = stringResource(R.string.spatial_audio)
        row(spatialAudioTitle, "surround", "3d") {
            BypassedByBitPerfect(bitPerfectReady) {
                SettingsRow(
                    icon = SfIcons.SurroundSound,
                    title = spatialAudioTitle,
                    subtitle = if (playingDolbyAtmos) {
                        stringResource(R.string.spatial_audio_atmos_subtitle)
                    } else {
                        stringResource(R.string.spatial_audio_subtitle)
                    },
                    trailing = {
                        IosSwitch(
                            checked = spatialAudio,
                            onCheckedChange = AppSettings::setSpatialAudio,
                        )
                    },
                    onClick = { AppSettings.setSpatialAudio(!spatialAudio) },
                )
            }
        }
        val equalizerTitle = stringResource(R.string.equalizer)
        row(equalizerTitle, "eq", "bass", "treble") {
            BypassedByBitPerfect(bitPerfectReady) {
                SettingsRow(
                    icon = SfIcons.Tune,
                    title = equalizerTitle,
                    subtitle = stringResource(R.string.equalizer_subtitle),
                    onClick = onEqualizer,
                )
            }
        }
    }
}
