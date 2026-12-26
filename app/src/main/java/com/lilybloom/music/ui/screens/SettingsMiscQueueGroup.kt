package com.lilybloom.music.ui.screens


import com.lilybloom.music.ui.icons.SfIcons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlaylistPlay
import com.lilybloom.music.ui.components.IosSwitch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.R

@Composable
internal fun SettingsMiscQueueGroup(
    search: SettingsSearch,
    shows: (SettingsCategory) -> Boolean,
    swipeToPlayNext: Boolean,
    dontRepeatSuggestions: Boolean,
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
}

