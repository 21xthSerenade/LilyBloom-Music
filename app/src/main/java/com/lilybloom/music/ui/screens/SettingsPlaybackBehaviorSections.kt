package com.lilybloom.music.ui.screens

import com.lilybloom.music.playback.audio.bitperfect.usb.UsbVolume

import com.lilybloom.music.ui.icons.LilyBloomIcons
import com.lilybloom.music.ui.icons.SfIcons
import android.media.AudioFormat
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.SurroundSound
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.MaterialTheme
import com.lilybloom.music.ui.components.IosSwitch
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.NerdStats
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.OutputPcmMode
import com.lilybloom.music.data.settings.BitPerfectMode
import com.lilybloom.music.playback.AudioOutputStatus
import com.lilybloom.music.playback.audio.bitperfect.BitPerfectOutput
import com.lilybloom.music.data.settings.AutomixPerformanceMode
import com.lilybloom.music.data.settings.CampurMode
import com.lilybloom.music.playback.smart.AutomixModels
import com.lilybloom.music.R
import kotlin.math.roundToInt


@Composable
internal fun SettingsPlaybackBehaviorSections(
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
    if (shows(SettingsCategory.PLAYBACK)) SearchableSettingsGroup(
        search, header = stringResource(R.string.settings_group_transitions),
        category = stringResource(R.string.playback), subgroup = true,
    ) {
        val campurEnabled by AppSettings.campurEnabled.collectAsStateWithLifecycle()
        if (!smartFade && !campurEnabled) {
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
        val campurTitle = stringResource(R.string.campur)
        row(campurTitle, "campur", "mix", "overlap", "sambung", "tumpuk", "crossfade") {
            BypassedByBitPerfect(bitPerfectReady) {
                val campurMode by AppSettings.campurMode.collectAsStateWithLifecycle()
                val campurDuration by AppSettings.campurDurationSeconds.collectAsStateWithLifecycle()
                SettingsRow(
                    icon = SfIcons.Waves,
                    title = campurTitle,
                    subtitle = stringResource(R.string.campur_subtitle),
                    trailing = {
                        IosSwitch(
                            checked = campurEnabled,
                            onCheckedChange = AppSettings::setCampurEnabled,
                        )
                    },
                    onClick = { AppSettings.setCampurEnabled(!campurEnabled) },
                )
                if (campurEnabled) {
                    SettingsRow(
                        title = stringResource(R.string.campur_mode),
                        subtitle = stringResource(
                            if (campurMode == CampurMode.SAMBUNG) {
                                R.string.campur_sambung_subtitle
                            } else {
                                R.string.campur_tumpuk_subtitle
                            },
                        ),
                    )
                    SegmentedControl(
                        options = listOf(
                            stringResource(R.string.campur_sambung),
                            stringResource(R.string.campur_tumpuk),
                        ),
                        selectedIndex = CampurMode.entries.indexOf(campurMode),
                        onSelect = { AppSettings.setCampurMode(CampurMode.entries[it]) },
                        modifier = Modifier.padding(start = TEXT_INSET, end = ROW_INSET, bottom = 14.dp),
                    )
                    SettingsRow(title = stringResource(R.string.campur_duration))
                    SegmentedControl(
                        options = listOf("3s", "5s", "8s", "12s"),
                        selectedIndex = listOf(3, 5, 8, 12).indexOf(campurDuration).coerceAtLeast(0),
                        onSelect = {
                            AppSettings.setCampurDurationSeconds(listOf(3, 5, 8, 12)[it])
                        },
                        modifier = Modifier.padding(start = TEXT_INSET, end = ROW_INSET, bottom = 14.dp),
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
