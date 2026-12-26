package com.lilybloom.music

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Sort
import com.lilybloom.music.data.listentogether.ServerConnectionState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lilybloom.music.data.AppUpdateChecker
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.model.Account
import com.lilybloom.music.data.model.BrowseType
import com.lilybloom.music.data.model.DetailPage
import com.lilybloom.music.data.model.HomeShelf
import com.lilybloom.music.data.model.MoodGenre
import com.lilybloom.music.data.model.UiState
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.LibrarySort
import com.lilybloom.music.ui.navigation.AppRoute
import com.lilybloom.music.download.Downloads
import com.lilybloom.music.ui.components.BrowseTarget
import com.lilybloom.music.ui.components.menuAnchor
import com.lilybloom.music.ui.MainViewModel
import com.lilybloom.music.ui.navigation.AppNavigator
import com.lilybloom.music.ui.SearchSource
import com.lilybloom.music.ui.components.BottomFadeScrim
import com.lilybloom.music.ui.components.TopFadeBlur
import com.lilybloom.music.ui.components.BottomTab
import com.lilybloom.music.ui.components.FrostedTopBar
import com.lilybloom.music.ui.components.TopBarAccountButton
import com.lilybloom.music.ui.icons.SfIcons
import com.lilybloom.music.ui.components.SearchField
import com.lilybloom.music.sharedui.resources.Res as SharedRes
import com.lilybloom.music.sharedui.resources.search_hint
import com.lilybloom.music.sharedui.resources.search_addons_hint
import com.lilybloom.music.sharedui.resources.search_library_hint
import com.lilybloom.music.ui.components.TopBarDownloadButton
import com.lilybloom.music.ui.icons.LilyBloomIcons
import com.lilybloom.music.ui.screens.sortedForDetail
import com.lilybloom.music.ui.screens.localizedLabel
import com.lilybloom.music.data.settings.SongSort
import dev.chrisbanes.haze.HazeState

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
        is AppRoute.LibraryShowAll -> route.shelf.title
        is AppRoute.ArtistShelf -> route.shelf.title
        AppRoute.Moods -> stringResource(R.string.find_your_mood)
        AppRoute.AccountScrobbling -> stringResource(R.string.profile_title)
        AppRoute.Sources -> stringResource(R.string.sources)
        AppRoute.ListenTogether -> stringResource(R.string.listen_together)
        AppRoute.WearOs -> stringResource(R.string.wear_os_page_title)
        AppRoute.DriveBackup -> stringResource(R.string.drive_backup_title)
        AppRoute.DriveDevices -> stringResource(R.string.drive_devices_title)
        is AppRoute.Poster -> stringResource(R.string.poster_title)
        is AppRoute.LyricVideo -> stringResource(R.string.lyric_video_title)
        AppRoute.Equalizer -> stringResource(R.string.equalizer)
        AppRoute.Settings -> stringResource(R.string.settings)
        is AppRoute.SettingsSection -> stringResource(route.category.title)
        is AppRoute.SettingsChoice -> stringResource(route.choice.title)
        AppRoute.EqualizerPresets -> stringResource(R.string.equalizer_preset)
        AppRoute.Replay -> stringResource(R.string.replay)
        null -> when {
            detail != null && detailActiveShelf != null -> detailActiveShelf?.title.orEmpty()
            detail != null -> detail.title
            selectedMoodGenre != null -> selectedMoodGenre?.title.orEmpty()
            else -> tabs[selectedTab].let {
                if (it.label == "Play") stringResource(R.string.listen_now) else it.label
            }
        }
    }
}

