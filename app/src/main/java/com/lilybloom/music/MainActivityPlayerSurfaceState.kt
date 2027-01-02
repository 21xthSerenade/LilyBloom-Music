package com.lilybloom.music

import android.content.Context
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.lilybloom.music.data.model.BrowseType
import com.lilybloom.music.data.stats.ReplayPeriod
import com.lilybloom.music.playback.PlayerState
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.model.Song
import kotlinx.coroutines.CoroutineScope
import com.lilybloom.music.download.DownloadTarget
import com.lilybloom.music.ui.components.BrowseTarget
import androidx.media3.session.MediaController
import com.lilybloom.music.ui.MainViewModel
import com.lilybloom.music.ui.SearchSource
import com.lilybloom.music.ui.components.BottomTab
import com.lilybloom.music.ui.components.QueueActionNotice
import com.lilybloom.music.ui.player.GlassStageUiState
import com.lilybloom.music.ui.player.LyricsTranslationStateHolder
import com.lilybloom.music.ui.player.PlayerSurface
import com.lilybloom.music.ui.player.QueueBulkAction
import com.lilybloom.music.ui.screens.LocalFolderState
import com.lilybloom.music.ui.replay.ReplayState
import com.lilybloom.music.data.lyrics.LyricsSource

@OptIn(ExperimentalMaterial3Api::class)
internal class PlayerPart(
    val controller: MediaController?,
    val player: PlayerState,
    val studioFullScreen: Boolean,
    val roomFullScreen: Boolean,
    private val queueUndoState: androidx.compose.runtime.State<com.lilybloom.music.playback.QueueUndoNotice?>,
    val playPauseBusy: Boolean,
    val controlsLocked: Boolean,
    private val queueNoticeState: androidx.compose.runtime.MutableState<QueueActionNotice?>,
    private val queueUndoNoticeState: androidx.compose.runtime.MutableState<QueueActionNotice?>,
    val showQueueNotice: (String) -> Unit,
    val showHostOnlyNotice: () -> Unit,
    val refusedByHost: () -> Boolean,
    val togglePlayPause: () -> Unit,
    private val shuffleEnabledState: androidx.compose.runtime.State<Boolean>,
    val versionContext: android.content.Context,
    val missingVersions: androidx.compose.runtime.snapshots.SnapshotStateList<String>,
    private val convertedFromVideoState: androidx.compose.runtime.MutableState<Song?>,
    private val convertedAudioIdState: androidx.compose.runtime.MutableState<String?>,
    private val switchingAudioVersionState: androidx.compose.runtime.MutableState<Boolean>,
    private val keepVideoIdState: androidx.compose.runtime.MutableState<String?>,
    private val convertedFromAudioState: androidx.compose.runtime.MutableState<Song?>,
    private val convertedVideoIdState: androidx.compose.runtime.MutableState<String?>,
    private val optimisticVersionSongState: androidx.compose.runtime.MutableState<Song?>,
    private val pendingVersionSourceIdState: androidx.compose.runtime.MutableState<String?>,
    private val pendingVersionTargetIdState: androidx.compose.runtime.MutableState<String?>,
    private val pendingVersionIsVideoState: androidx.compose.runtime.MutableState<Boolean?>,
    private val pendingVersionQueueEntryIdState: androidx.compose.runtime.MutableState<String?>,
    private val versionCheckingState: androidx.compose.runtime.MutableState<Boolean>,
    private val versionOriginState: androidx.compose.runtime.MutableState<PlayerSurface?>,
    val portraitLyricsState: LyricsTranslationStateHolder,
    val glassStageUiState: GlassStageUiState,
    val lyrics: List<com.lilybloom.music.data.lyrics.LyricLine>?,
    val lyricsSource: LyricsSource?,
    val lyricsChecked: Boolean,
    val lyricsProviderStates: Map<LyricsSource, com.lilybloom.music.ui.LyricsProviderState>,
    val lyricsIdentity: String?,
) {
    val queueUndo: com.lilybloom.music.playback.QueueUndoNotice? get() = queueUndoState.value
    var queueNotice: QueueActionNotice? get() = queueNoticeState.value; set(value) { queueNoticeState.value = value }
    var queueUndoNotice: QueueActionNotice? get() = queueUndoNoticeState.value; set(value) { queueUndoNoticeState.value = value }
    val shuffleEnabled: Boolean get() = shuffleEnabledState.value
    var convertedFromVideo: Song? get() = convertedFromVideoState.value; set(value) { convertedFromVideoState.value = value }
    var convertedAudioId: String? get() = convertedAudioIdState.value; set(value) { convertedAudioIdState.value = value }
    var switchingAudioVersion: Boolean get() = switchingAudioVersionState.value; set(value) { switchingAudioVersionState.value = value }
    var keepVideoId: String? get() = keepVideoIdState.value; set(value) { keepVideoIdState.value = value }
    var convertedFromAudio: Song? get() = convertedFromAudioState.value; set(value) { convertedFromAudioState.value = value }
    var convertedVideoId: String? get() = convertedVideoIdState.value; set(value) { convertedVideoIdState.value = value }
    var optimisticVersionSong: Song? get() = optimisticVersionSongState.value; set(value) { optimisticVersionSongState.value = value }
    var pendingVersionSourceId: String? get() = pendingVersionSourceIdState.value; set(value) { pendingVersionSourceIdState.value = value }
    var pendingVersionTargetId: String? get() = pendingVersionTargetIdState.value; set(value) { pendingVersionTargetIdState.value = value }
    var pendingVersionIsVideo: Boolean? get() = pendingVersionIsVideoState.value; set(value) { pendingVersionIsVideoState.value = value }
    var pendingVersionQueueEntryId: String? get() = pendingVersionQueueEntryIdState.value; set(value) { pendingVersionQueueEntryIdState.value = value }
    var versionChecking: Boolean get() = versionCheckingState.value; set(value) { versionCheckingState.value = value }
    var versionOrigin: PlayerSurface? get() = versionOriginState.value; set(value) { versionOriginState.value = value }
}

@OptIn(ExperimentalMaterial3Api::class)
internal class SurfacePart(
    val homeListState: LazyListState,
    val exploreListState: LazyListState,
    val moodGenreListState: LazyListState,
    val libraryListState: LazyListState,
    val historyListState: LazyListState,
    val libraryShowAllGridState: LazyGridState,
    val moodsGridState: LazyGridState,
    val searchListState: LazyListState,
    val mixesListState: LazyListState,
    val currentListState: LazyListState,
    val homePull: PullToRefreshState,
    val explorePull: PullToRefreshState,
    val libraryPull: PullToRefreshState,
    val mixesPull: PullToRefreshState,
    val refreshing: Set<MainViewModel.Feed>,
    val currentFeed: MainViewModel.Feed?,
    val currentPull: PullToRefreshState?,
    val scrolled: Boolean,
    val replayListState: LazyListState,
    val replayScrolled: Boolean,
    val detailListStates: MutableMap<String, LazyListState>,
    val localFolderStates: MutableMap<String, LocalFolderState>,
    val pageStates: androidx.compose.runtime.saveable.SaveableStateHolder,
    val pageKeysSeen: MutableSet<String>,
    val detailScrolled: Boolean,
    val radioLabel: String,
    val searchLabel: String,
    val historyLabel: String,
    val replayLabel: String,
    val queueLabel: String,
    val tabs: List<BottomTab>,
    val scope: CoroutineScope,
    val uploadToWebDav: (List<Song>) -> Unit,
    val openByName: (String?, String, String?, BrowseType, String?) -> Unit,
    val onBrowseLongPress: (ShelfItem) -> Unit,
    val shelfSong: (ShelfItem) -> Song?,
    val onShelfLongPress: (ShelfItem) -> Unit,
    val withBrowseSongs: (BrowseTarget, (List<Song>) -> Unit) -> Unit,
    val onSearchSourceChange: (SearchSource) -> Unit,
    val openLyricVideoStudio: (Song, Long, Long) -> Unit,
    val onLibraryItemClick: (ShelfItem) -> Unit,
    val startDownload: (List<Song>, DownloadTarget?) -> Unit,
    val downloadFromCache: (List<Song>) -> Unit,
    val removeFromCache: (List<Song>) -> Unit,
    val downloadSong: (Song) -> Unit,
    val performQueueBulkAction: suspend (List<Song>, QueueBulkAction) -> Boolean,
    val listPadding: PaddingValues,
    val detailPalette: com.lilybloom.music.ui.theme.ArtworkPalette,
    val replayYear: com.lilybloom.music.ui.replay.year.ReplayYear?,
    val replay: com.lilybloom.music.ui.replay.ReplayState,
    val setReplayPeriod: (ReplayPeriod) -> Unit,
    val replayYearBadge: com.lilybloom.music.ui.screens.ReplayYearBadge?,
    val replayCards: List<com.lilybloom.music.ui.replay.ReplayHeroCard>,
    private val linksState: androidx.compose.runtime.MutableState<Song?>,
    val auroraSongColors: List<Color>,
    val playerSong: Song?,
    private val showGlassStageState: androidx.compose.runtime.MutableState<Boolean>,
    private val glassStageDirectState: androidx.compose.runtime.MutableState<Boolean>,
    private val appearanceSubPageBackState: androidx.compose.runtime.MutableState<Pair<Any, () -> Boolean>?>,
    val canGoBack: Boolean,
    val goBack: () -> Unit,
) {
    var links: Song? get() = linksState.value; set(value) { linksState.value = value }
    var showGlassStage: Boolean get() = showGlassStageState.value; set(value) { showGlassStageState.value = value }
    var glassStageDirect: Boolean get() = glassStageDirectState.value; set(value) { glassStageDirectState.value = value }
    var appearanceSubPageBack: Pair<Any, () -> Boolean>? get() = appearanceSubPageBackState.value; set(value) { appearanceSubPageBackState.value = value }
}
