package com.lilybloom.music.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.lilybloom.music.R
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.AudioQuality
import com.lilybloom.music.data.sources.SourceRegistry
import com.lilybloom.music.ui.components.InfoAlert
import com.lilybloom.music.ui.screens.localizedDisplayName
import dev.chrisbanes.haze.HazeState

/** Says why an addon row in the search results won't play. */
@Composable
fun AddonBlockedAlert(hazeState: HazeState, song: Song, onDismiss: () -> Unit) {
    val addon = SourceRegistry.parseTrackKey(song.videoId)
        ?.let { (configId, _) -> SourceRegistry.config(configId)?.localizedDisplayName() }
        ?: stringResource(R.string.search_source_addons)
    val metered = AppSettings.meteredConnection.value == true
    val chosen = if (metered) AppSettings.audioQualityCellular.value else AppSettings.audioQualityWifi.value
    val message = if (chosen == AudioQuality.LOSSLESS) {
        stringResource(R.string.addon_blocked_watch, addon)
    } else {
        stringResource(
            R.string.addon_blocked_quality,
            stringResource(if (metered) R.string.mobile_data else R.string.wifi),
            stringResource(chosen.labelRes),
            addon,
        )
    }
    InfoAlert(
        hazeState = hazeState,
        title = stringResource(R.string.addon_blocked_title),
        description = message,
        onDismiss = onDismiss,
    )
}

private val AudioQuality.labelRes: Int
    get() = when (this) {
        AudioQuality.LOW -> R.string.low
        AudioQuality.MEDIUM -> R.string.medium
        AudioQuality.HIGH -> R.string.high
        AudioQuality.LOSSLESS -> R.string.lossless
    }
