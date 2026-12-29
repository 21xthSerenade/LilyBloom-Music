package com.lilybloom.music

import androidx.compose.material.icons.rounded.History
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.model.DetailPage
import com.lilybloom.music.data.model.HomeShelf
import com.lilybloom.music.data.model.MoodGenre
import com.lilybloom.music.ui.navigation.AppRoute
import com.lilybloom.music.download.Downloads
import com.lilybloom.music.ui.components.BottomTab
import com.lilybloom.music.ui.screens.localizeRemoteLabel
import com.lilybloom.music.ui.screens.localizeShelfTitle
import com.lilybloom.music.sharedui.resources.Res as SharedRes

@Composable
internal fun topChromeTitle(
    route: AppRoute?,
    detail: DetailPage?,
    detailActiveShelf: HomeShelf?,
    selectedMoodGenre: MoodGenre?,
    tabs: List<BottomTab>,
    selectedTab: Int,
): String {
    return when (route) {
        AppRoute.Spotify -> stringResource(R.string.spotify)
        AppRoute.Downloads -> stringResource(R.string.downloads)
        AppRoute.Discord -> "Discord"
        AppRoute.History -> stringResource(R.string.history)
        is AppRoute.LibraryShowAll -> localizeShelfTitle(route.shelf.title)
        is AppRoute.ArtistShelf -> localizeShelfTitle(route.shelf.title)
        AppRoute.Moods -> stringResource(R.string.find_your_mood)
        AppRoute.AccountScrobbling -> stringResource(R.string.profile_title)
        AppRoute.Sources -> stringResource(R.string.sources)
        AppRoute.ListenTogether -> stringResource(R.string.listen_together)
        AppRoute.WearOs -> stringResource(R.string.wear_os_page_title)
        AppRoute.DriveBackup -> stringResource(R.string.drive_backup_title)
        AppRoute.DriveDevices -> stringResource(R.string.drive_devices_title)
        is AppRoute.Poster -> stringResource(R.string.poster_title)
        is AppRoute.LyricVideo -> stringResource(R.string.lyric_video_title)
        is AppRoute.SongGuess -> stringResource(R.string.song_guess_title)
        AppRoute.Equalizer -> stringResource(R.string.equalizer)
        AppRoute.Settings -> stringResource(R.string.settings)
        is AppRoute.SettingsSection -> stringResource(route.category.title)
        is AppRoute.SettingsChoice -> stringResource(route.choice.title)
        AppRoute.EqualizerPresets -> stringResource(R.string.equalizer_preset)
        AppRoute.Replay -> stringResource(R.string.replay)
        null -> when {
            detail != null && detailActiveShelf != null -> localizeShelfTitle(detailActiveShelf?.title.orEmpty())
            detail != null -> detail.title
            selectedMoodGenre != null -> localizeRemoteLabel(selectedMoodGenre?.title.orEmpty())
            else -> tabs[selectedTab].let {
                if (it.label == "Play") stringResource(R.string.listen_now) else it.label
            }
        }
    }
}

