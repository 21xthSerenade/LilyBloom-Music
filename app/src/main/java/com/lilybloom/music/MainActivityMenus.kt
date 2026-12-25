package com.lilybloom.music

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Upgrade
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.AppUpdateChecker
import com.lilybloom.music.data.model.HomeLayout
import com.lilybloom.music.data.model.HomeSectionPref
import com.lilybloom.music.data.model.HomeShelf
import com.lilybloom.music.data.model.UiState
import com.lilybloom.music.data.model.durationMillis
import com.lilybloom.music.data.scrobbling.LastFM
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.LibrarySort
import com.lilybloom.music.playback.AudioCache
import com.lilybloom.music.ui.screens.isSpeedDialSource
import com.lilybloom.music.download.Downloads
import androidx.media3.session.MediaController
import com.lilybloom.music.playback.QualityUpgrade
import com.lilybloom.music.ui.components.LastfmLoginAlert
import com.lilybloom.music.ui.components.optimizedHazeEffect
import com.lilybloom.music.ui.components.HomeLayoutDialog
import com.lilybloom.music.ui.components.UpdateAvailableDialog
import com.lilybloom.music.ui.icons.LilyBloomIcons
import com.lilybloom.music.data.YtMusicRepository
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.graphics.vector.ImageVector
import com.lilybloom.music.ui.screens.localizedLabel
import com.lilybloom.music.data.LocalGroups
import com.lilybloom.music.data.OfflinePlaylists
import com.lilybloom.music.data.settings.LibraryViewType
import com.lilybloom.music.data.settings.LocalMusicSort
import com.lilybloom.music.data.settings.SongSort
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import java.util.Locale
import android.widget.Toast
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lilybloom.music.floating.FloatingGuideRequest
import com.lilybloom.music.floating.FloatingLyricsController
import com.lilybloom.music.floating.FloatingLyricsPreferences
import com.lilybloom.music.floating.FloatingToggleResult
import com.lilybloom.music.lockscreen.AmbientFullScreen
import com.lilybloom.music.lockscreen.AmbientNotifications
import com.lilybloom.music.lockscreen.AmbientLockWatcher
import com.lilybloom.music.lockscreen.AmbientPermissionPopup
import com.lilybloom.music.lockscreen.AmbientPreferences
import com.lilybloom.music.widget.MediaWidget
import com.lilybloom.music.data.NerdStats
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.model.BrowseType
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.UserPlaylist
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.lilybloom.music.ui.navigation.AppRoute
import com.lilybloom.music.ui.screens.CACHE_FOLDER_BROWSE_ID
import com.lilybloom.music.playback.QueueShuffle
import com.lilybloom.music.playback.hasYouTubeOriginal
import com.lilybloom.music.playback.upgradeQuality
import com.lilybloom.music.playback.revertToOriginal
import com.lilybloom.music.playback.swapToVersion
import com.lilybloom.music.playback.smart.VersionAudioAligner
import com.lilybloom.music.download.DownloadTarget
import com.lilybloom.music.ui.components.BrowseActionsMenu
import com.lilybloom.music.ui.components.BrowseTarget
import com.lilybloom.music.data.PlaylistCoverStore
import com.lilybloom.music.ui.components.PlaylistCoverTarget
import com.lilybloom.music.ui.components.SongActionsMenu
import com.lilybloom.music.ui.player.PlayerSurface
import com.lilybloom.music.ui.player.surfaceDisplayedSong
import com.lilybloom.music.ui.player.MixViewRequest
import androidx.compose.runtime.DisposableEffect

/** A full first screen of a native YouTube Music radio before AutoPlay tops it up. */
/** How much of an artist page's header scrolls away before the top fade begins. */

internal val explainedDownloadExclusions = java.util.Collections.synchronizedSet(mutableSetOf<String>())

/** UIKit's sheet curve: leaves at once, settles long — a sheet let go of, not pushed. */
internal val OnboardingDismissEasing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

internal fun tween(durationMillis: Int) =
    androidx.compose.animation.core.tween<Float>(durationMillis)

@Composable
internal fun LibrarySort.localizedLabel(): String = when (this) {
    LibrarySort.DEFAULT -> stringResource(R.string.sort_default)
    LibrarySort.TITLE_ASC -> stringResource(R.string.sort_title_ascending)
    LibrarySort.TITLE_DESC -> stringResource(R.string.sort_title_descending)
}

/** The track-list sort menu, styled after the account switcher. */
@Composable
internal fun FrostedSortMenu(
    hazeState: HazeState,
    selected: SongSort,
    offerTrackNumber: Boolean,
    onSelect: (SongSort) -> Unit,
    onFlipDateDirection: () -> Unit,
    onDismiss: () -> Unit,
) {
    FrostedMenuPanel(hazeState = hazeState, onDismiss = onDismiss) {
        val dateActive = selected == SongSort.DATE_ADDED_ASC ||
            selected == SongSort.DATE_ADDED_DESC
        val arrowRotation by animateFloatAsState(
            targetValue = if (selected == SongSort.DATE_ADDED_ASC) 180f else 0f,
            animationSpec = tween(durationMillis = 200),
            label = "dateAddedArrow",
        )
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(role = Role.Button) { onFlipDateDirection() }
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.sort_date_added_toggle),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            if (dateActive) {
                Icon(
                    Icons.Rounded.ArrowUpward,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.rotate(arrowRotation),
                )
            }
        }
        SongSort.entries
            .filter { it != SongSort.DATE_ADDED_ASC && it != SongSort.DATE_ADDED_DESC }
            .filter { offerTrackNumber || it != SongSort.TRACK_NUMBER }
            .forEach { option ->
                FrostedMenuRow(
                    label = option.localizedLabel(),
                    checked = option == selected,
                    onClick = { onSelect(option) },
                )
            }
    }
}

/** A device folder's menu, off the same button: list or grid for its tabs. */
@Composable
internal fun FrostedFolderMenu(
    hazeState: HazeState,
    sort: LocalMusicSort,
    viewType: LibraryViewType,
    onSort: (LocalMusicSort) -> Unit,
    onToggleViewType: () -> Unit,
    onDismiss: () -> Unit,
) {
    FrostedMenuPanel(hazeState = hazeState, onDismiss = onDismiss) {
        val grid = viewType == LibraryViewType.GRID
        FrostedMenuRow(
            label = stringResource(if (grid) R.string.switch_to_list_view else R.string.switch_to_grid_view),
            checked = false,
            onClick = onToggleViewType,
            icon = if (grid) LilyBloomIcons.ListView else LilyBloomIcons.GridView,
        )
        HorizontalDivider(
            modifier = Modifier.padding(vertical = 4.dp),
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
        )
        LocalMusicSort.entries.forEach { option ->
            FrostedMenuRow(
                label = option.localizedLabel(),
                checked = option == sort,
                onClick = { onSort(option) },
            )
        }
    }
}

/** The scrim and frosted panel both top-bar menus are drawn on. */
@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
internal fun FrostedMenuPanel(
    hazeState: HazeState,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val shape = MaterialTheme.shapes.extraLarge
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = .48f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.TopEnd,
    ) {
        Surface(
            color = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shape = shape,
            modifier = Modifier
                .padding(top = 56.dp, end = 20.dp)
                .width(IntrinsicSize.Max)
                .clip(shape)
                .then(
                    if (reduceDynamicBlur) {
                        Modifier.background(MaterialTheme.colorScheme.surface)
                    } else {
                        Modifier.optimizedHazeEffect(
                            state = hazeState,
                            style = HazeMaterials.thin(MaterialTheme.colorScheme.surface),
                        )
                    },
                )
                .clickable(onClick = {}),
        ) {
            Column(Modifier.padding(vertical = 8.dp), content = content)
        }
    }
}

/** One option on a frosted menu: its label, and a tick or [icon] at the end. */
@Composable
internal fun FrostedMenuRow(
    label: String,
    checked: Boolean,
    onClick: () -> Unit,
    icon: ImageVector? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        if (checked) {
            Icon(
                Icons.Rounded.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        } else if (icon != null) {
            Spacer(Modifier.width(16.dp))
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
internal fun SongSort.localizedLabel(): String = when (this) {
    SongSort.DEFAULT -> stringResource(R.string.sort_default)
    SongSort.TRACK_NUMBER -> stringResource(R.string.sort_track_number)
    SongSort.TITLE_ASC -> stringResource(R.string.sort_title_ascending)
    SongSort.TITLE_DESC -> stringResource(R.string.sort_title_descending)
    SongSort.DATE_ADDED_ASC -> stringResource(R.string.sort_date_added_oldest)
    SongSort.DATE_ADDED_DESC -> stringResource(R.string.sort_date_added)
}

/** Whether this page id is one of the device folders. */
internal fun String?.isDeviceFolder(): Boolean =
    this != null && startsWith("local:") &&
        !startsWith(Downloads.PLAYLIST_PREFIX) && !startsWith(LocalGroups.PREFIX) &&
        !startsWith(OfflinePlaylists.PREFIX)

/** Whether [videoId] is the track playing, and is known to be playing YouTube's own copy. */
internal fun playingYouTubesOwn(videoId: String, controller: MediaController?): Boolean {
    val item = controller?.currentMediaItem?.takeIf { it.mediaId == videoId } ?: return false
    val uri = item.localConfiguration?.uri
    return QualityUpgrade.isKnownToBePlayingYouTubesOwn(
        videoId,
        uri?.let(QualityUpgrade::cacheTag),
        uri?.let(AudioCache::originOf),
    )
}

/** `M:SS`/`H:MM:SS`, the same shape [String?.durationMillis] parses back. */
internal fun formatDurationText(ms: Long): String {
    val totalSeconds = ms / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "%d:%02d".format(Locale.ROOT, minutes, seconds)
}

/** How far short of the end a seek is allowed to land. */
internal const val SEEK_END_GUARD_MS = 1_000L

/** How far a detail page scrolls before its title moves up into the bar. */
internal val DETAIL_TITLE_DROP = 320.dp

/** How fast, a second, a mini-player pull has to be moving when the finger lifts to decide. */
internal val PLAYER_PULL_FLING_VELOCITY = 400.dp

/** M3's own scrim strength, which the player's dim stands in for. */
internal const val PLAYER_SCRIM_ALPHA = 0.32f

/** [content] in a recompose scope of its own. */
@Composable
internal fun Isolated(content: @Composable () -> Unit) = content()

/** Longer than the ⋯ menu's exit, so its panel keeps its frost on the way out. */
internal const val SNAPSHOT_RELEASE_DELAY_MS = 400L

/** The player sheet's shape: square, as [RectangleShape] was. */
internal object PlayerSheetShape : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rectangle(Rect(0f, -size.height, size.width, size.height))
}

internal const val TAB_HOME = 0
internal const val TAB_EXPLORE = 1
internal const val TAB_RADIO = 2
internal const val TAB_LIBRARY = 3
internal const val TAB_SEARCH = 4

/** Smoothly scroll a LazyList back to the top with eased deceleration. */
internal suspend fun LazyListState.scrollToTopEased() {
    val firstIndex = this.firstVisibleItemIndex
    val scrollOffset = this.firstVisibleItemScrollOffset
    if (firstIndex == 0 && scrollOffset == 0) return

    val visibleItems = this.layoutInfo.visibleItemsInfo
    if (visibleItems.isEmpty()) return

    val avgHeight: Float = visibleItems.sumOf { it.size }.toFloat() / visibleItems.size
    val estimatedDistance: Float = avgHeight * firstIndex + scrollOffset

    if (firstIndex > FAR_LIST_THRESHOLD) {
        val targetIndex = firstIndex - FAR_LIST_THRESHOLD.coerceAtMost(firstIndex)
        this.scrollToItem(targetIndex)
        kotlinx.coroutines.delay(16L)
        val remainingOffset: Float = this.firstVisibleItemScrollOffset.toFloat() +
            visibleItems.getOrNull(0)?.size?.toFloat().orZero()
        if (remainingOffset > 0) {
            this.animateScrollBy(
                value = -remainingOffset,
                animationSpec = tween(SCROLL_TO_TOP_DURATION_MS, easing = FastOutSlowInEasing),
            )
        }
    } else {
        if (estimatedDistance > 0) {
            this.animateScrollBy(
                value = -estimatedDistance,
                animationSpec = tween(SCROLL_TO_TOP_DURATION_MS, easing = FastOutSlowInEasing),
            )
        }
    }
    if (this.firstVisibleItemIndex != 0 || this.firstVisibleItemScrollOffset != 0) {
        this.animateScrollToItem(0)
    }
}

/** Safely converts a nullable Float to non-null, defaulting to 0f for null. */
internal fun Float?.orZero(): Float = this ?: 0f

/** The update sheet and its download / install actions. */
@Composable
internal fun UpdateDialogHost(
    update: AppUpdateChecker.UpdateInfo,
    hazeState: HazeState,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    UpdateAvailableDialog(
        version = update.version,
        notes = update.notes,
        hazeState = hazeState,
        onDismiss = onClose,
        onDownload = {
            if (update.apkUrl != null) {
                AppUpdateChecker.startDownload(context)
            } else {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(update.releaseUrl)))
                onClose()
            }
        },
        onCancelDownload = {
            AppUpdateChecker.cancelDownload()
        },
        onInstall = {
            val ready = AppUpdateChecker.download.value as? AppUpdateChecker.DownloadState.Ready
            ready?.let { AppUpdateChecker.installApk(context, it.file) }
        },
        onOpenReleasePage = {
            AppUpdateChecker.resetDownload()
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(update.releaseUrl)))
            onClose()
        },
    )
}

/** The top bar's update button. */
@Composable
internal fun UpdateAvailableAction(version: String, onClick: () -> Unit) {
    val download by AppUpdateChecker.download.collectAsStateWithLifecycle()
    val downloading = download as? AppUpdateChecker.DownloadState.Downloading
    IconButton(onClick = onClick) {
        if (downloading != null) {
            val percent = (downloading.fraction * 100).toInt()
            Box(contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    progress = { downloading.fraction },
                    modifier = Modifier.size(26.dp),
                    strokeWidth = 2.5.dp,
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                )
                Text(
                    text = "$percent",
                    fontSize = 9.sp,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        } else {
            Icon(
                Icons.Rounded.Upgrade,
                contentDescription = stringResource(R.string.update_available, version),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/** The Last.fm sign-in alert and the web-auth flow behind it. */
@Composable
internal fun LastfmSignInHost(hazeState: HazeState, onClose: () -> Unit) {
    val context = LocalContext.current
    val loginScope = rememberCoroutineScope()
    var lastfmToken by remember { mutableStateOf<String?>(null) }
    var lastfmError by remember { mutableStateOf<String?>(null) }
    var lastfmStarting by remember { mutableStateOf(false) }
    fun openLastfmPage(token: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(LastFM.getAuthUrl(token))))
        }.onFailure { lastfmError = it.message ?: context.getString(R.string.login_failed) }
    }
    LastfmLoginAlert(
        hazeState = hazeState,
        waiting = lastfmToken != null,
        error = lastfmError,
        onSignIn = {
            lastfmError = null
            lastfmToken?.let { openLastfmPage(it); return@LastfmLoginAlert }
            if (lastfmStarting) return@LastfmLoginAlert
            lastfmStarting = true
            loginScope.launch {
                val token = runCatching {
                    LastFM.initialize(
                        apiKey = AppSettings.lastfmApiKey.value,
                        secret = AppSettings.lastfmSecret.value,
                    )
                    LastFM.getToken().getOrThrow().token
                }.getOrElse { e ->
                    lastfmError = e.message ?: context.getString(R.string.login_failed)
                    lastfmStarting = false
                    return@launch
                }
                lastfmStarting = false
                lastfmToken = token
                openLastfmPage(token)
                LastFM.awaitSession(token)
                    .onSuccess { auth ->
                        AppSettings.setLastfmSessionKey(auth.session.key)
                        AppSettings.setLastfmUsername(auth.session.name)
                        AppSettings.setLastfmEnabled(true)
                        onClose()
                    }
                    .onFailure { e ->
                        lastfmToken = null
                        lastfmError =
                            if ((e as? LastFM.LastFmException)?.code == LastFM.ERROR_TOKEN_EXPIRED) {
                                context.getString(R.string.lastfm_sign_in_expired)
                            } else {
                                e.message ?: context.getString(R.string.login_failed)
                            }
                    }
            }
        },
        onDismiss = { onClose() },
    )
}

/** [HomeLayoutDialog] with the rows it edits, worked out only while it is open. */
/** The stream ceiling addon rows in search are dimmed against. */
@Composable
internal fun collectAddonCeiling() = AppSettings.ceilingFor(
    wifi = AppSettings.audioQualityWifi.collectAsStateWithLifecycle().value,
    cellular = AppSettings.audioQualityCellular.collectAsStateWithLifecycle().value,
    metered = AppSettings.meteredConnection.collectAsStateWithLifecycle().value,
    override = AppSettings.streamCeilingOverride.collectAsStateWithLifecycle().value,
)

@Composable
internal fun HomeLayoutEditorHost(
    state: UiState<List<HomeShelf>>,
    includeTopPicks: Boolean,
    includeMoods: Boolean,
    hazeState: HazeState,
    onDismiss: () -> Unit,
) {
    val topPicksTitle = stringResource(R.string.home_section_top_picks)
    val moodsTitle = stringResource(R.string.find_your_mood)
    val recentsTitle = stringResource(R.string.shelf_recents)
    val speedDialTitle = stringResource(R.string.speed_dial)
    val speedDial by AppSettings.homeSpeedDial.collectAsStateWithLifecycle()
    val sections = remember(state, includeTopPicks, includeMoods, speedDial, topPicksTitle, moodsTitle, recentsTitle, speedDialTitle) {
        homeSectionsFor(
            state = state,
            topPicksTitle = topPicksTitle,
            moodsTitle = moodsTitle,
            recentsTitle = recentsTitle,
            includeTopPicks = includeTopPicks,
            includeMoods = includeMoods,
            speedDialTitle = speedDialTitle.takeIf { speedDial },
        )
    }
    BackHandler(onBack = onDismiss)
    HomeLayoutDialog(sections = sections, hazeState = hazeState, onDismiss = onDismiss)
}

/** The Home rows as the feed would draw them, for [HomeLayoutDialog]. */
internal fun homeSectionsFor(
    state: UiState<List<HomeShelf>>,
    topPicksTitle: String,
    moodsTitle: String,
    recentsTitle: String,
    includeTopPicks: Boolean,
    includeMoods: Boolean,
    /** Speed dial's title while it is switched on, else null. */
    speedDialTitle: String? = null,
): List<HomeSectionPref> = buildList {
    if (includeTopPicks) add(HomeSectionPref(HomeLayout.TOP_PICKS, topPicksTitle))
    val shelves = (state as? UiState.Success)?.data.orEmpty()
    val speedDialShelf = speedDialTitle?.let {
        shelves.firstOrNull { shelf -> isSpeedDialSource(shelf.title) && shelf.items.isNotEmpty() }
    }
    shelves.forEachIndexed { index, shelf ->
        val key = HomeLayout.keyForShelf(shelf.title, YtMusicRepository.RECENT_TITLE)
        val title = when {
            key == HomeLayout.RECENTS -> recentsTitle
            shelf === speedDialShelf -> speedDialTitle
            else -> shelf.title
        }
        add(HomeSectionPref(key, title))
        if (index == 0 && includeMoods) {
            add(HomeSectionPref(HomeLayout.FIND_YOUR_MOOD, moodsTitle))
        }
    }
    if (shelves.isEmpty() && includeMoods) {
        add(HomeSectionPref(HomeLayout.FIND_YOUR_MOOD, moodsTitle))
    }
}.distinctBy { it.key }

/** The held song's menu body, shared by the page, player and queue menus. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LilyBloomAppState.SongMenuBody(heldSong: Song) {
    val fromPlayer = menuFromPlayer
    val fromQueue = menuFromQueue
    val needsLinks = (!fromPlayer || fromQueue) && heldSong.localUri == null &&
        heldSong.videoId.isNotBlank() &&
        (heldSong.albumId == null || heldSong.artistId == null)
    var menuLinks by remember(heldSong.videoId) { mutableStateOf<Song?>(null) }
    var menuLinksLoading by remember(heldSong.videoId) { mutableStateOf(needsLinks) }
    LaunchedEffect(heldSong.videoId, needsLinks) {
        if (!needsLinks) return@LaunchedEffect
        menuLinksLoading = true
        menuLinks = YtMusicRepository.trackLinks(heldSong.videoId).getOrNull()
        menuLinksLoading = false
    }
    val song = menuLinks?.takeIf { needsLinks && it.videoId == heldSong.videoId }?.let { extra ->
        heldSong.copy(
            artistId = heldSong.artistId ?: extra.artistId,
            artists = if (heldSong.artists.size >= extra.artists.size) {
                heldSong.artists
            } else {
                extra.artists
            },
            artist = heldSong.artist.ifBlank { extra.artist },
            albumId = heldSong.albumId ?: extra.albumId,
            albumName = heldSong.albumName ?: extra.albumName,
        )
    } ?: heldSong
    val share: () -> Unit = {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "https://music.youtube.com/watch?v=${song.videoId}")
        }
        context.startActivity(Intent.createChooser(sendIntent, song.title))
        songActions = null
    }
    val openPage: (String, String, String, BrowseType) -> Unit = { id, title, sub, type ->
        songActions = null
        dismissPlayer()
        val art = song.thumbnailUrl.takeUnless { type == BrowseType.ARTIST }
        viewModel.openDetail(id, title, sub, art, type)
    }
    val versionEffectiveSong = surfaceDisplayedSong(
        surface = PlayerSurface.Portrait,
        origin = versionOrigin,
        optimistic = optimisticVersionSong,
        fallback = song,
        convertedAudioId = convertedAudioId,
        convertedVideoId = convertedVideoId,
        keepVideoId = keepVideoId,
        cachedAudioId = YtMusicRepository.cachedAudioVersion(song.videoId)?.videoId,
        cachedVideoId = YtMusicRepository.cachedVideoVersion(song.videoId)?.videoId,
    )
    fun versionAlignmentPending(targetId: String): Boolean =
        AppSettings.smartVersionAlignment.value &&
            VersionAudioAligner.getCachedOffsetMs(song.videoId, targetId) == null &&
            YtMusicRepository.versionTimeMap(song.videoId, targetId) == null
    val menuIsAudioVersion = if (versionEffectiveSong !== song) {
        !versionEffectiveSong.isVideo
    } else {
        !song.isVideo && convertedVideoId != song.videoId
    }
    val onToggleVersion: (() -> Unit)? = if (
        controller?.currentMediaItem?.mediaId == song.videoId
    ) {
        toggle@{
            songActions = null
            if (partyState.inParty) {
                showQueueNotice(versionContext.getString(R.string.version_switch_in_party))
                return@toggle
            }
            if (switchingAudioVersion || pendingVersionTargetId != null) return@toggle
            val c = controller
            val original = convertedFromVideo
            val originalAudio = convertedFromAudio
            when {
                c == null -> Unit
                original != null && (
                    convertedAudioId == song.videoId ||
                        convertedAudioId == versionEffectiveSong.videoId ||
                        convertedAudioId == optimisticVersionSong?.videoId
                    ) -> {
                    keepVideoId = original.videoId
                    versionOrigin = PlayerSurface.Portrait
                    pendingVersionSourceId = song.videoId
                    pendingVersionTargetId = original.videoId
                    pendingVersionIsVideo = original.isVideo
                    versionChecking = false
                    if (!versionAlignmentPending(original.videoId)) optimisticVersionSong = original
                    c.swapToVersion(original)
                }
                originalAudio != null && (
                    convertedVideoId == song.videoId ||
                        convertedVideoId == versionEffectiveSong.videoId ||
                        convertedVideoId == optimisticVersionSong?.videoId
                    ) -> {
                    versionOrigin = PlayerSurface.Portrait
                    pendingVersionSourceId = song.videoId
                    pendingVersionTargetId = originalAudio.videoId
                    pendingVersionIsVideo = originalAudio.isVideo
                    versionChecking = false
                    if (!versionAlignmentPending(originalAudio.videoId)) optimisticVersionSong = originalAudio
                    c.swapToVersion(originalAudio)
                }
                versionEffectiveSong.isVideo || song.isVideo -> {
                    val cached = YtMusicRepository.cachedAudioVersion(song.videoId)
                        ?: YtMusicRepository.cachedAudioVersion(versionEffectiveSong.videoId)
                    if (cached != null && cached.videoId != song.videoId &&
                        !versionAlignmentPending(cached.videoId)
                    ) {
                        versionOrigin = PlayerSurface.Portrait
                        optimisticVersionSong = cached.copy(
                            isVideoOrigin = true,
                            queueTier = song.queueTier,
                            queueEntryId = song.queueEntryId,
                            radioName = song.radioName,
                            playbackSource = song.playbackSource,
                            playbackSourceType = song.playbackSourceType,
                            playbackSourceId = song.playbackSourceId,
                        )
                    }
                    scope.launch { playbackActions.switchToMusicOnly(song, pauseWhileResolving = false, PlayerSurface.Portrait) }
                }
                else -> {
                    val cached = YtMusicRepository.cachedVideoVersion(song.videoId)
                        ?: YtMusicRepository.cachedVideoVersion(versionEffectiveSong.videoId)
                    if (cached != null && cached.videoId != song.videoId &&
                        !versionAlignmentPending(cached.videoId)
                    ) {
                        versionOrigin = PlayerSurface.Portrait
                        optimisticVersionSong = cached.copy(
                            queueTier = song.queueTier,
                            queueEntryId = song.queueEntryId,
                            radioName = song.radioName,
                            playbackSource = song.playbackSource,
                            playbackSourceType = song.playbackSourceType,
                            playbackSourceId = song.playbackSourceId,
                        )
                    }
                    scope.launch { playbackActions.switchToVideo(song, pauseWhileResolving = false, PlayerSurface.Portrait) }
                }
            }
        }
    } else {
        null
    }
    LaunchedEffect(song.videoId) { viewModel.loadSongMenu(song.videoId) }
    val editable = viewModel.editablePlaylist(detail?.browseId)
        ?.takeIf { !fromPlayer && song.setVideoId != null }
    val automixOn by AppSettings.smartFadeEnabled.collectAsStateWithLifecycle()
    remember(context) { AmbientPreferences.isEnabled(context) }
    val ambientOn by AmbientPreferences.enabled.collectAsStateWithLifecycle()
    remember(context) { FloatingLyricsPreferences.isEnabled(context) }
    val floatingOn by
        FloatingLyricsPreferences.enabled.collectAsStateWithLifecycle()
    var showAmbientGuide by remember { mutableStateOf(false) }
    var ambientGuideAwaitingReturn by remember { mutableStateOf(false) }
    var ambientGuideTick by remember { mutableStateOf(0) }
    val ambientLifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(ambientLifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME &&
                ambientGuideAwaitingReturn
            ) {
                ambientGuideAwaitingReturn = false
                ambientGuideTick++
                if (AmbientPreferences.isEnabled(context)) {
                    showAmbientGuide = true
                }
            }
        }
        ambientLifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            ambientLifecycleOwner.lifecycle.removeObserver(observer)
        }
    }
    if (showAmbientGuide) {
        val ambientBlocked = remember(ambientGuideTick) {
            AmbientFullScreen.blocked(context)
        }
        val ambientAccessibility = remember(ambientGuideTick) {
            AmbientLockWatcher.isServiceEnabled(context)
        }
        val ambientNotifications = remember(ambientGuideTick) {
            AmbientNotifications.isAccessEnabled(context)
        }
        val ambientAlerts = ambientBlocked ==
            AmbientFullScreen.Blocked.NONE ||
            ambientBlocked ==
            AmbientFullScreen.Blocked.FULL_SCREEN_NOT_ALLOWED
        val ambientFullScreen = ambientBlocked !=
            AmbientFullScreen.Blocked.FULL_SCREEN_NOT_ALLOWED &&
            AmbientFullScreen.canUse(context)
        AmbientPermissionPopup(
            blocked = ambientBlocked,
            fullScreenGranted = ambientFullScreen,
            onOpenSettings = {
                val intent = when {
                    !ambientAlerts ->
                        AmbientFullScreen.channelSettingsIntent(context)
                    !ambientFullScreen ->
                        AmbientFullScreen.settingsIntent(context)
                            ?: AmbientFullScreen
                                .channelSettingsIntent(context)
                    else -> null
                }
                if (intent == null) {
                    showAmbientGuide = false
                    ambientGuideAwaitingReturn = false
                    songActions = null
                } else {
                    showAmbientGuide = false
                    ambientGuideAwaitingReturn = true
                    val opened = runCatching {
                        context.startActivity(intent)
                    }.isSuccess
                    if (!opened) {
                        ambientGuideAwaitingReturn = false
                        showAmbientGuide = true
                    }
                }
            },
            onDismiss = {
                showAmbientGuide = false
                ambientGuideAwaitingReturn = false
            },
        )
    }
    val cacheVersion by AudioCache.contentsChanged.collectAsStateWithLifecycle()
    val inCache by produceState(false, song.videoId, cacheVersion) {
        value = song.localUri == null &&
            withContext(Dispatchers.IO) { AudioCache.holds(song.videoId) }
    }
    SongActionsMenu(
        song = song,
        fromQueue = fromQueue,
        signedIn = signedIn,
        likeStatus = likeStatusOf(song),
        onPlayNext = { playNext(song); songActions = null },
        onAddToQueue = { addToQueue(song); songActions = null },
        onStartRadio = { startRadio(song); songActions = null },
        onDownload = {
            if (!fromPlayer && detail?.browseId == CACHE_FOLDER_BROWSE_ID) {
                downloadFromCache(listOf(song))
            } else {
                downloadSong(song)
            }
        },
        onUploadToWebDav =
            if (com.lilybloom.music.data.webdav.WebDavConfig.isConfigured(webdavUrl) &&
                com.lilybloom.music.data.webdav.WebDavUploads.isUploadable(song)
            ) {
                {
                    songActions = null
                    uploadToWebDav(listOf(song))
                }
            } else {
                null
            },
        onToggleLike = { toggleLikeOf(song) },
        onToggleDislike = {
            val previousStatus = viewModel.toggleDislike(song.videoId)
            if (
                previousStatus != null &&
                shouldSkipAfterDislike(
                    previousStatus = previousStatus,
                    targetVideoId = song.videoId,
                    currentVideoId = player.song?.videoId,
                )
            ) {
                controller?.seekToNextMediaItem()
            }
        },
        onAddToPlaylist = {
            songActions = null
            if (song.localUri != null && (song.videoId.startsWith("content://") || song.videoId.startsWith("file://"))) {
                offlinePlaylistTarget = song
            } else {
                viewModel.loadPlaylists()
                playlistTarget = song
            }
        },
        onRemoveFromPlaylist = editable?.let {
            {
                songActions = null
                viewModel.removeFromPlaylist(it.browseId, song)
            }
        } ?: detail?.browseId
            ?.takeIf { !fromPlayer && song.localUri != null && OfflinePlaylists.isOfflinePlaylist(it) }
            ?.let { id ->
                {
                    songActions = null
                    OfflinePlaylists.remove(id, song)
                }
            } ?: detail?.browseId
            ?.takeIf { id -> !fromPlayer && localPlaylists.any { it.browseId == id } }
            ?.let { id ->
                {
                    songActions = null
                    com.lilybloom.music.data.spotify.LocalPlaylistStore.removeSong(id, song)
                    viewModel.reloadLocalDetail(id)
                }
            },
        onRemoveFromCache = if (inCache) {
            {
                songActions = null
                removeFromCache(listOf(song))
            }
        } else {
            null
        },
        onRemoveFromHistory = song.feedbackToken?.takeIf { menuFromHistory }?.let { token ->
            {
                songActions = null
                viewModel.removeFromHistory(token, onFailure = {
                    Toast.makeText(context, R.string.remove_from_history_failed, Toast.LENGTH_SHORT).show()
                })
            }
        },
        onOpenAlbum = { id ->
            openPage(
                id,
                song.albumName ?: song.title,
                song.artist,
                BrowseType.ALBUM,
            )
        },
        onOpenArtist = { credited ->
            if (credited.size > 1) {
                songActions = null
                artistPickerTarget = song
            } else {
                credited.firstOrNull()?.let { only ->
                    only.browseId?.let { id ->
                        openPage(id, only.name, context.getString(R.string.artist), BrowseType.ARTIST)
                    }
                }
            }
        },
        resolvingLinks = if (fromPlayer && !fromQueue) linksLoading else needsLinks && menuLinksLoading,
        showSleepTimer = fromPlayer && !fromQueue,
        onRollbackToOriginal = if (fromPlayer &&
            song.hasYouTubeOriginal() &&
            song.localUri == null &&
            song.videoId !in pinnedToOriginal &&
            !playingYouTubesOwn(song.videoId, controller) &&
            controller?.currentMediaItem?.mediaId == song.videoId
        ) {
            {
                controller?.revertToOriginal()
                songActions = null
            }
        } else {
            null
        },
        onUpgradeQuality = if (fromPlayer &&
            (
                song.videoId in pinnedToOriginal ||
                    playingYouTubesOwn(song.videoId, controller)
                ) &&
            song.localUri == null &&
            controller?.currentMediaItem?.mediaId == song.videoId
        ) {
            {
                val activeController = controller
                activeController?.upgradeQuality()
                songActions = null
            }
        } else {
            null
        },
        upgradeQualityInProgress = fromPlayer && song.videoId in qualityUpgradesInFlight,
        onToggleAudioVersion = onToggleVersion,
        isAudioVersion = menuIsAudioVersion,
        audioVersionMissing = song.videoId in missingVersions,
        onShare = share.takeIf { song.videoId.isNotBlank() },
        onCopyLog = if (fromPlayer && !fromQueue) {
            {
                songActions = null
                scope.launch {
                    val text = TrackLog.forTrack(song, NerdStats.current.value)
                    clipboard.setText(AnnotatedString(text))
                    Toast.makeText(
                        context,
                        context.resources.getQuantityString(
                            R.plurals.log_copied_line_count,
                            text.lineSequence().count(),
                            text.lineSequence().count(),
                        ),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        } else {
            null
        },
        onLyricsOffset = if (fromPlayer && !fromQueue) {
            {
                songActions = null
                showLyricsOffset = true
            }
        } else {
            null
        },
        onOpenEqualizer = if (fromPlayer && !fromQueue) {
            {
                songActions = null
                dismissPlayer()
                navigator.push(AppRoute.Equalizer)
            }
        } else {
            null
        },
        onOpenPoster = if (fromPlayer && !fromQueue) {
            {
                songActions = null
                dismissPlayer()
                navigator.push(AppRoute.Poster(song))
                viewModel.loadHistory()
            }
        } else {
            null
        },
        onOpenLyricVideo = if (fromPlayer && !fromQueue) {
            {
                songActions = null
                val durationMs = controller?.duration?.takeIf { it > 0L }
                    ?: song.durationMillis()
                val positionMs = controller?.currentPosition?.coerceAtLeast(0L) ?: 0L
                dismissPlayer()
                openLyricVideoStudio(song, durationMs, positionMs)
            }
        } else {
            null
        },
        onAutomixOverview = if (fromPlayer && !fromQueue && automixOn) {
            {
                songActions = null
                MixViewRequest.open = true
            }
        } else {
            null
        },
        ambientEnabled = if (fromPlayer && !fromQueue) ambientOn else null,
        onToggleAmbient = if (fromPlayer && !fromQueue) {
            {
                val turningOn = !ambientOn
                AmbientPreferences.setEnabled(context, turningOn)
                MediaWidget.refresh(context)
                if (turningOn) {
                    AmbientFullScreen.ensureChannel(context)
                    val blockedNow = AmbientFullScreen.blocked(context)
                    val alertsNow = blockedNow ==
                        AmbientFullScreen.Blocked.NONE ||
                        blockedNow == AmbientFullScreen.Blocked
                            .FULL_SCREEN_NOT_ALLOWED
                    val fullScreenNow = blockedNow !=
                        AmbientFullScreen.Blocked
                            .FULL_SCREEN_NOT_ALLOWED &&
                        AmbientFullScreen.canUse(context)
                    if (!alertsNow || !fullScreenNow) {
                        ambientGuideTick++
                        showAmbientGuide = true
                    }
                } else {
                    AmbientFullScreen.cancel(context)
                }
            }
        } else {
            null
        },
        floatingEnabled = if (fromPlayer && !fromQueue) floatingOn else null,
        onToggleFloating = if (fromPlayer && !fromQueue) {
            {
                val result = FloatingLyricsController.toggle(context)
                if (result == FloatingToggleResult.NEEDS_PERMISSION) {
                    FloatingGuideRequest.request()
                }
            }
        } else {
            null
        },
    )
}

/** The held album or playlist card's menu body. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LilyBloomAppState.BrowseMenuBody(target: BrowseTarget) {
    val act: ((List<Song>) -> Unit) -> () -> Unit = { action ->
        {
            browseActions = null
            withBrowseSongs(target, action)
        }
    }
    LaunchedEffect(target.browseId) {
        viewModel.resolvePlaylistOwnership(target.browseId)
    }
    val ownedPlaylists by viewModel.playlistOwned.collectAsStateWithLifecycle()
    val playlist = target.browseId
        ?.takeIf { signedIn && ownedPlaylists[it] == true }
        ?.let { id -> playlists.firstOrNull { it.browseId == id } }
    val remote = target.browseId?.startsWith("local:") == false
    val downloadable = remote ||
        target.browseId?.startsWith("local:playlist:sp_local_") == true
    val pinnedPlaylists by AppSettings.pinnedPlaylists.collectAsStateWithLifecycle()
    val pinnableId = target.browseId?.takeIf {
        target.type == BrowseType.PLAYLIST &&
            !it.startsWith(OfflinePlaylists.PREFIX) && !it.startsWith(LocalGroups.PREFIX)
    }
    val offlineEditable = OfflinePlaylists.get(target.browseId)?.takeUnless { it.isLiked }
    val importEditable = localPlaylists.firstOrNull { it.browseId == target.browseId }
    BrowseActionsMenu(
        target = target.copy(
            playlist = playlist ?: offlineEditable?.let {
                UserPlaylist(playlistId = it.id, title = it.title, subtitle = "", thumbnailUrl = null)
            } ?: importEditable?.let {
                UserPlaylist(playlistId = it.id, title = it.title, subtitle = "", thumbnailUrl = null)
            },
        ),
        onRenameInSheet = {
            browseRenameInSheet = true
            browseMenuOrigin = null
        },
        startRenaming = browseRenameInSheet,
        onPlayNext = act(playSongsNext),
        onAddToQueue = act(addSongsToQueue),
        onPlay = act { songs ->
            QueueShuffle.disableForNextQueue()
            play(songs, 0)
        }.takeIf { target.fromCard },
        onShuffle = act { songs ->
            QueueShuffle.enableForNextQueue()
            play(songs, songs.indices.random())
        }.takeIf { target.fromCard },
        onAddToPlaylists = if (target.type == BrowseType.ALBUM && target.browseId != null && signedIn) {
            {
                browseActions = null
                viewModel.loadPlaylists()
                withBrowseSongs(target) { songs ->
                    if (songs.isNotEmpty()) albumPlaylistTarget = target.copy(songs = songs)
                }
            }
        } else {
            null
        },
        onOpen = target.browseId
            ?.takeIf { target.fromCard }
            ?.let { id ->
                {
                    browseActions = null
                    viewModel.openDetail(
                        browseId = id,
                        title = target.title,
                        subtitle = target.subtitle,
                        thumbnailUrl = target.thumbnailUrl,
                        type = target.type,
                    )
                }
            },
        onDownloadAll = act { songs ->
            startDownload(
                songs,
                target.browseId
                    ?.takeIf { target.type != BrowseType.ARTIST }
                    ?.let { id ->
                        DownloadTarget(
                            id = id,
                            title = target.title,
                            subtitle = target.subtitle,
                            thumbnailUrl = target.thumbnailUrl,
                            playlist = target.type == BrowseType.PLAYLIST,
                        )
                    },
            )
        }.takeIf { downloadable },
        onShare = target.browseId
            ?.takeIf { remote && (target.type == BrowseType.ALBUM || target.type == BrowseType.PLAYLIST) }
            ?.let { id ->
                {
                    val url = if (target.type == BrowseType.PLAYLIST) {
                        "https://music.youtube.com/playlist?list=${id.removePrefix("VL")}"
                    } else {
                        "https://music.youtube.com/browse/$id"
                    }
                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, url)
                    }
                    context.startActivity(Intent.createChooser(sendIntent, target.title))
                    browseActions = null
                }
            },
        isPinned = pinnableId != null && pinnableId in pinnedPlaylists,
        onTogglePin = pinnableId?.let { id ->
            {
                val nowPinned = AppSettings.togglePinnedPlaylist(id)
                if (!nowPinned && id !in pinnedPlaylists) {
                    Toast.makeText(
                        context,
                        context.getString(
                            R.string.pinned_playlist_limit,
                            AppSettings.MAX_PINNED_PLAYLISTS,
                        ),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
                browseActions = null
            }
        },
        onRename = playlist?.let { p ->
            { name: String ->
                browseActions = null
                viewModel.renamePlaylist(p, name)
            }
        } ?: offlineEditable?.let { p ->
            { name: String ->
                browseActions = null
                OfflinePlaylists.rename(p.browseId, name)
                viewModel.retitleDetail(p.browseId, name.trim())
            }
        } ?: importEditable?.let { p ->
            { name: String ->
                browseActions = null
                com.lilybloom.music.data.spotify.LocalPlaylistStore.renamePlaylist(p.browseId, name.trim())
                viewModel.retitleDetail(p.browseId, name.trim())
            }
        },
        onReorder = playlist?.let { p ->
            {
                browseActions = null
                if (detail?.browseId != p.browseId) {
                    viewModel.openDetail(
                        browseId = p.browseId,
                        title = p.title,
                        subtitle = p.subtitle,
                        thumbnailUrl = p.thumbnailUrl,
                        type = BrowseType.PLAYLIST,
                    )
                }
                detailSearching = false
                reorderTarget = p
                reorderEntries = UiState.Loading
                reorderSaving = false
                viewModel.loadPlaylistEntries(p) { result ->
                    if (reorderTarget != p) return@loadPlaylistEntries
                    reorderEntries = result.fold(
                        onSuccess = { UiState.Success(it) },
                        onFailure = { UiState.Error(context.getString(R.string.failed)) },
                    )
                }
            }
        },
        onChangeCover = target.browseId
            ?.takeIf { playlist != null || offlineEditable != null || importEditable != null }
            ?.let { browseId ->
                {
                    browseActions = null
                    coverTarget = PlaylistCoverTarget(
                        rawId = browseId,
                        title = target.title,
                        fallbackThumbnailUrl = target.thumbnailUrl,
                    )
                }
            },
        onDelete = playlist?.let { p ->
            {
                browseActions = null
                viewModel.deletePlaylist(p)
                scope.launch { PlaylistCoverStore.reset(context, p.browseId) }
            }
        } ?: offlineEditable?.let { p ->
            {
                browseActions = null
                if (detail?.browseId == p.browseId) viewModel.closeDetail()
                OfflinePlaylists.delete(p.browseId)
                scope.launch { PlaylistCoverStore.reset(context, p.browseId) }
            }
        } ?: importEditable?.let { p ->
            {
                browseActions = null
                if (detail?.browseId == p.browseId) viewModel.closeDetail()
                com.lilybloom.music.data.spotify.LocalPlaylistStore.deletePlaylist(p.browseId)
                scope.launch { PlaylistCoverStore.reset(context, p.browseId) }
            }
        },
        onDeleteDownload = target.downloadId?.let { id ->
            {
                browseActions = null
                scope.launch { Downloads.deleteCollection(context, id) }
            }
        },
    )
}
