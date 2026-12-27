package com.lilybloom.music

import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.media3.session.MediaController
import com.lilybloom.music.data.LocalGroups
import com.lilybloom.music.data.OfflinePlaylist
import com.lilybloom.music.data.OfflinePlaylists
import com.lilybloom.music.data.innertube.InnertubeParser
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricsSource
import com.lilybloom.music.data.model.BrowseType
import com.lilybloom.music.data.model.DetailPage
import com.lilybloom.music.data.model.PlaybackSourceType
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.TopPick
import com.lilybloom.music.data.model.UiState
import com.lilybloom.music.data.model.durationMillis
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.download.Downloads
import com.lilybloom.music.download.SavedCollection
import com.lilybloom.music.playback.PlayerState
import com.lilybloom.music.playback.VersionResolveOwner
import com.lilybloom.music.playback.pendingSwapLanded
import com.lilybloom.music.playback.queueEntriesProveMismatch
import com.lilybloom.music.ui.player.MusicVideoEngine
import com.lilybloom.music.ui.player.refresh
import com.lilybloom.music.ui.MainViewModel
import com.lilybloom.music.ui.VersionPairState
import com.lilybloom.music.ui.components.BrowseTarget
import com.lilybloom.music.ui.player.PlayerSurface
import com.lilybloom.music.ui.screens.CACHE_FOLDER_BROWSE_ID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay

/**
 * Effect clusters and action builders lifted out of LilyBloomApp so the
 * composition itself stays under the method size limit. Each is called at
 * the point its code always ran, with the same keys and the same state;
 * nothing here owns new state.
 */

/** Reloads an open local page when the files behind it change. */
@Composable
internal fun LocalDetailReloadEffects(
    viewModel: MainViewModel,
    topDetail: DetailPage?,
    savedDownloads: Map<String, String>,
    savedCollections: Map<String, SavedCollection>,
    offlinePlaylists: List<OfflinePlaylist>,
    localMusicFolderUri: String,
    filterNonMusicAudio: Boolean,
    webdavUrl: String,
    smbHost: String,
) {
    LaunchedEffect(savedDownloads, savedCollections, topDetail?.browseId) {
        val openPage = topDetail ?: return@LaunchedEffect
        val open = openPage.browseId
        val folder = LocalGroups.folderOf(open) ?: open
        if (openPage.songs !is UiState.Loading &&
            (folder == "local:downloads" || folder == CACHE_FOLDER_BROWSE_ID || Downloads.recordIdOf(open) != null ||
                com.lilybloom.music.data.spotify.LocalPlaylistStore.getPlaylist(open) != null)
        ) {
            viewModel.reloadLocalDetail(open)
        }
    }
    LaunchedEffect(topDetail?.browseId, offlinePlaylists) {
        val openPage = topDetail ?: return@LaunchedEffect
        if (openPage.songs !is UiState.Loading && OfflinePlaylists.isOfflinePlaylist(openPage.browseId)) {
            viewModel.reloadLocalDetail(openPage.browseId)
        }
    }
    LaunchedEffect(localMusicFolderUri, filterNonMusicAudio) {
        val open = topDetail?.browseId
        if (open == "local:all" || LocalGroups.folderOf(open) == "local:all") {
            viewModel.reloadLocalDetail(open!!)
        }
    }
    LaunchedEffect(webdavUrl) {
        if (topDetail?.browseId == com.lilybloom.music.data.webdav.WebDavConfig.BROWSE_ID) {
            viewModel.reloadLocalDetail(com.lilybloom.music.data.webdav.WebDavConfig.BROWSE_ID)
        }
    }
    LaunchedEffect(smbHost) {
        if (topDetail?.browseId == com.lilybloom.music.data.smb.SmbConfig.BROWSE_ID) {
            viewModel.reloadLocalDetail(com.lilybloom.music.data.smb.SmbConfig.BROWSE_ID)
        }
    }
}

/** Loads lyrics for the playing track, keeping them across an audio/video switch. */
@Composable
internal fun LyricsLoadEffect(
    viewModel: MainViewModel,
    player: PlayerState,
    syncedLyricsEnabled: Boolean,
    lyricsSources: Set<LyricsSource>,
    lyricsSourceOrder: List<LyricsSource>,
    prioritizeSyllableSync: Boolean,
    lyrics: List<LyricLine>?,
    lyricsChecked: Boolean,
    lyricsPair: Pair<Song, String>?,
    lyricsOwnerIdState: MutableState<String?>,
    lyricsSettingsKeyState: MutableState<String?>,
    convertedFromAudioState: MutableState<Song?>,
    convertedVideoIdState: MutableState<String?>,
    convertedFromVideoState: MutableState<Song?>,
    convertedAudioIdState: MutableState<String?>,
) {
    LaunchedEffect(
        player.song?.videoId, player.durationMs, syncedLyricsEnabled, lyricsSources,
        lyricsSourceOrder, prioritizeSyllableSync,
    ) {
        val song = player.song ?: return@LaunchedEffect
        val owner = lyricsOwnerIdState.value
        val settingsKey = "$syncedLyricsEnabled|$lyricsSources|" +
            "$lyricsSourceOrder|$prioritizeSyllableSync"
        // Same owner with lyrics in hand: duration ticks never refetch.
        if (owner == song.videoId && lyrics != null &&
            lyricsSettingsKeyState.value == settingsKey
        ) {
            return@LaunchedEffect
        }
        // Audio/Video pair: keep the same lyrics when timers align. The
        // pair is isolated to its queue entry, duplicates never share it.
        val pair = lyricsPair
        val pairSource = when {
            owner == null || owner == song.videoId -> null
            pair != null && pair.first.queueEntryId != null &&
                pair.first.queueEntryId == song.queueEntryId &&
                pair.first.videoId == owner && pair.second == song.videoId ->
                pair.first
            pair != null && pair.first.queueEntryId != null &&
                pair.first.queueEntryId == song.queueEntryId &&
                pair.second == owner && pair.first.videoId == song.videoId ->
                pair.first
            convertedFromAudioState.value?.videoId == owner && convertedVideoIdState.value == song.videoId &&
                convertedFromAudioState.value?.queueEntryId != null &&
                convertedFromAudioState.value?.queueEntryId == song.queueEntryId ->
                convertedFromAudioState.value
            convertedFromVideoState.value?.videoId == owner && convertedAudioIdState.value == song.videoId &&
                convertedFromVideoState.value?.queueEntryId != null &&
                convertedFromVideoState.value?.queueEntryId == song.queueEntryId ->
                convertedFromVideoState.value
            else -> null
        }
        if (pairSource != null && (lyrics != null || !lyricsChecked) &&
            lyricsSettingsKeyState.value == settingsKey
        ) {
            // One logical track: mode never refetches or resets lyrics,
            // including while the source cut's fetch is still in flight.
            lyricsOwnerIdState.value = song.videoId
            return@LaunchedEffect
        }
        // Claim ownership only once the load is accepted; a durationless
        // ask leaves the old owner in place so stale lines are never
        // mistaken for this track's, and the duration tick retries.
        val accepted = viewModel.loadLyrics(
            song.videoId,
            song.title,
            song.artist,
            player.durationMs.takeIf { ms -> ms > 0L } ?: song.durationMillis(),
            song.albumName,
            song.localUri,
            song.queueEntryId,
        )
        if (accepted) {
            lyricsOwnerIdState.value = song.videoId
            lyricsSettingsKeyState.value = settingsKey
        }
    }
}

/** Settles the optimistic audio/video version switch once playback catches up. */
@Composable
internal fun PendingVersionEffects(
    playbackActions: PlaybackActions,
    viewModel: MainViewModel,
    player: PlayerState,
    pairStateState: androidx.compose.runtime.State<VersionPairState?>,
    pendingVersionTargetIdState: MutableState<String?>,
    pendingVersionSourceIdState: MutableState<String?>,
    pendingVersionIsVideoState: MutableState<Boolean?>,
    pendingVersionQueueEntryIdState: MutableState<String?>,
    versionResolveOwner: VersionResolveOwner,
    optimisticVersionSongState: MutableState<Song?>,
    activeRadioSeedState: MutableState<Pair<String, String>?>,
    keepVideoIdState: MutableState<String?>,
    convertedAudioIdState: MutableState<String?>,
    convertedVideoIdState: MutableState<String?>,
    convertedFromVideoState: MutableState<Song?>,
    convertedFromAudioState: MutableState<Song?>,
    switchingAudioVersionState: MutableState<Boolean>,
) {
    LaunchedEffect(Unit) {
        AppSettings.versionSwapRejected.collect { rejectedId ->
            if (rejectedId != null && rejectedId == pendingVersionTargetIdState.value) {
                // Service refused the swap: roll optimistic state back now,
                // but never a row owned by another queue entry.
                val pendingEntryId = pendingVersionQueueEntryIdState.value
                playbackActions.clearPendingVersion()
                val optimistic = optimisticVersionSongState.value
                if (optimistic == null ||
                    !queueEntriesProveMismatch(optimistic.queueEntryId, pendingEntryId)
                ) {
                    optimisticVersionSongState.value = null
                }
                // A refused return keeps the pair; a refused first swap drops it.
                if (pairStateState.value?.original?.videoId != rejectedId) {
                    viewModel.clearVersionPair(rejectedId)
                }
                AppSettings.versionSwapRejected.value = null
            }
        }
    }
    LaunchedEffect(
        pendingVersionTargetIdState.value,
        pendingVersionIsVideoState.value,
        pendingVersionQueueEntryIdState.value,
    ) {
        val targetId = pendingVersionTargetIdState.value ?: return@LaunchedEffect
        val targetIsVideo = pendingVersionIsVideoState.value
        val targetEntryId = pendingVersionQueueEntryIdState.value
        delay(90_000L)
        val landed = pendingSwapLanded(
            targetId, targetIsVideo, player.song?.videoId, player.song?.isVideo,
            targetEntryId, player.song?.queueEntryId,
        )
        if (pendingVersionTargetIdState.value == targetId &&
            pendingVersionIsVideoState.value == targetIsVideo &&
            pendingVersionQueueEntryIdState.value == targetEntryId && !landed
        ) {
            playbackActions.clearPendingVersion()
        }
    }
    LaunchedEffect(player.song?.videoId, player.song?.isVideo, player.song?.queueEntryId) {
        val actualId = player.song?.videoId
        val actualIsVideo = player.song?.isVideo
        val actualEntryId = player.song?.queueEntryId
        // A landed swap refreshes the picture engine from here, not only
        // from onMediaItemTransition: if that callback was missed, the
        // player state reporting the target row is still the landing, and
        // without this the new version never asks for its picture (or the
        // old picture never unloads on the way back to Audio). Landing is
        // rendition- and queue-aware: a same-id row in the old rendition
        // or a duplicate entry never settles the pending swap.
        val pendingTargetId = pendingVersionTargetIdState.value
        val pendingSourceId = pendingVersionSourceIdState.value
        val pendingIsVideo = pendingVersionIsVideoState.value
        val pendingEntryId = pendingVersionQueueEntryIdState.value
        val hasPending = pendingTargetId != null || pendingIsVideo != null
        val swapLanded = pendingSwapLanded(
            pendingTargetId, pendingIsVideo, actualId, actualIsVideo,
            pendingEntryId, actualEntryId,
        )
        // Track change: the pending swap or the resolve owner belongs to
        // a queue entry playback has left, or playback moved to a track
        // that is neither the pending source nor its target. Cleanup is
        // explicit here and identity-safe; it never relies on the stale
        // job's finally, and never touches state the new entry owns.
        val ownerRequest = versionResolveOwner.activeRequest()
        val ownerJobActive = versionResolveOwner.hasActiveJob()
        val pendingStale = hasPending && !swapLanded && (
            queueEntriesProveMismatch(pendingEntryId, actualEntryId) ||
                (actualId != null && actualId != pendingSourceId &&
                    actualId != pendingTargetId)
            )
        val ownerStale = ownerRequest != null && !swapLanded && (
            queueEntriesProveMismatch(ownerRequest.queueEntryId, actualEntryId) ||
                (ownerJobActive && actualId != null &&
                    actualId != ownerRequest.sourceVideoId &&
                    actualId != pendingTargetId)
            )
        if (pendingStale || ownerStale) {
            val cancelled = if (ownerRequest != null && (
                    ownerStale || ownerRequest.queueEntryId == pendingEntryId ||
                        pendingEntryId == null
                    )
            ) {
                versionResolveOwner.cancelIfOwnedBy(
                    ownerRequest.sourceVideoId,
                    ownerRequest.sourceIsVideo,
                    ownerRequest.queueEntryId,
                )
            } else {
                null
            }
            if (pendingStale) {
                playbackActions.clearPendingVersion()
                val optimistic = optimisticVersionSongState.value
                if (optimistic != null && (
                        optimistic.queueEntryId == pendingEntryId ||
                            (pendingEntryId == null &&
                                queueEntriesProveMismatch(
                                    optimistic.queueEntryId, actualEntryId,
                                ))
                        )
                ) {
                    optimisticVersionSongState.value = null
                }
            }
            // Busy flags belong to the cancelled resolve only while its
            // job was active or the stale pending still held them; a
            // dispatched service swap keeps its own alignment flag.
            if ((cancelled != null && ownerJobActive) ||
                (pendingStale && switchingAudioVersionState.value)
            ) {
                switchingAudioVersionState.value = false
                AppSettings.versionAlignmentInProgress.value = false
            }
        } else if (swapLanded) {
            playbackActions.clearPendingVersion()
            MusicVideoEngine.refresh()
        }
        val optimistic = optimisticVersionSongState.value
        val optimisticLanded = optimistic != null && pendingSwapLanded(
            optimistic.videoId, optimistic.isVideo, actualId, actualIsVideo,
            optimistic.queueEntryId, actualEntryId,
        )
        // Same id in the opposite rendition, or a duplicate entry with
        // the same id and rendition, never clears the optimistic row as
        // landed; only a proven other track does.
        val optimisticOtherTrack = optimistic != null && actualId != null &&
            optimistic.videoId != actualId &&
            actualId != convertedAudioIdState.value &&
            actualId != convertedVideoIdState.value &&
            actualId != keepVideoIdState.value
        if (optimisticLanded || optimisticOtherTrack) {
            optimisticVersionSongState.value = null
        }
        if (activeRadioSeedState.value?.first != player.song?.videoId) activeRadioSeedState.value = null
        if (keepVideoIdState.value != player.song?.videoId) keepVideoIdState.value = null
        // Busy state owned by the playing entry survives pair cleanup
        // of the entry playback left.
        val busyOwnedByPlaying =
            (pendingVersionQueueEntryIdState.value != null &&
                pendingVersionQueueEntryIdState.value == actualEntryId) ||
                (versionResolveOwner.hasActiveJob() &&
                    versionResolveOwner.activeRequest()?.queueEntryId == actualEntryId &&
                    actualEntryId != null)
        // A duplicate row with the same videoId is a different logical
        // track: the pair state of the old entry never carries over.
        if (player.song?.videoId != convertedAudioIdState.value ||
            (convertedFromVideoState.value?.queueEntryId != null && actualEntryId != null &&
                convertedFromVideoState.value?.queueEntryId != actualEntryId)
        ) {
            convertedFromVideoState.value = null
            convertedAudioIdState.value = null
            if (!busyOwnedByPlaying) switchingAudioVersionState.value = false
        }
        if (player.song?.videoId != convertedVideoIdState.value ||
            (convertedFromAudioState.value?.queueEntryId != null && actualEntryId != null &&
                convertedFromAudioState.value?.queueEntryId != actualEntryId)
        ) {
            convertedFromAudioState.value = null
            convertedVideoIdState.value = null
            if (!busyOwnedByPlaying) switchingAudioVersionState.value = false
        }
    }
}

/**
 * Builds the one [PlaybackActions] every surface presses, wired to the
 * composition's version-switch state. Rebuilt each recomposition, as it
 * always was, so it captures the current controller, player and party.
 */
internal fun buildPlaybackActions(
    context: Context,
    versionContext: Context,
    scope: CoroutineScope,
    viewModel: MainViewModel,
    missingVersions: SnapshotStateList<String>,
    refusedByHost: () -> Boolean,
    showQueueNotice: (String) -> Unit,
    controller: MediaController?,
    player: PlayerState,
    partyState: ListenTogether.State,
    topPicks: List<TopPick>?,
    queueLabel: String,
    activeRadioSeedState: MutableState<Pair<String, String>?>,
    convertedAudioIdState: MutableState<String?>,
    convertedFromAudioState: MutableState<Song?>,
    convertedFromVideoState: MutableState<Song?>,
    convertedVideoIdState: MutableState<String?>,
    keepVideoIdState: MutableState<String?>,
    optimisticVersionSongState: MutableState<Song?>,
    pendingVersionIsVideoState: MutableState<Boolean?>,
    pendingVersionSourceIdState: MutableState<String?>,
    pendingVersionTargetIdState: MutableState<String?>,
    pendingVersionQueueEntryIdState: MutableState<String?>,
    versionResolveOwner: VersionResolveOwner,
    playRequestGenerationState: MutableIntState,
    switchingAudioVersionState: MutableState<Boolean>,
    versionCheckingState: MutableState<Boolean>,
    versionOriginState: MutableState<PlayerSurface?>,
): PlaybackActions = PlaybackActions(
    context = context, versionContext = versionContext,
    scope = scope, viewModel = viewModel,
    missingVersions = missingVersions, refusedByHost = refusedByHost,
    showQueueNotice = showQueueNotice, getController = { controller },
    getPlayer = { player }, getPartyState = { partyState },
    getTopPicks = { topPicks }, getQueueLabel = { queueLabel },
    getActiveRadioSeed = { activeRadioSeedState.value },
    setActiveRadioSeed = { activeRadioSeedState.value = it },
    getConvertedAudioId = { convertedAudioIdState.value },
    setConvertedAudioId = { convertedAudioIdState.value = it },
    getConvertedFromAudio = { convertedFromAudioState.value },
    setConvertedFromAudio = { convertedFromAudioState.value = it },
    getConvertedFromVideo = { convertedFromVideoState.value },
    setConvertedFromVideo = { convertedFromVideoState.value = it },
    getConvertedVideoId = { convertedVideoIdState.value },
    setConvertedVideoId = { convertedVideoIdState.value = it },
    getKeepVideoId = { keepVideoIdState.value },
    setKeepVideoId = { keepVideoIdState.value = it },
    getOptimisticVersionSong = { optimisticVersionSongState.value },
    setOptimisticVersionSong = { optimisticVersionSongState.value = it },
    getPendingVersionIsVideo = { pendingVersionIsVideoState.value },
    setPendingVersionIsVideo = { pendingVersionIsVideoState.value = it },
    getPendingVersionSourceId = { pendingVersionSourceIdState.value },
    setPendingVersionSourceId = { pendingVersionSourceIdState.value = it },
    getPendingVersionTargetId = { pendingVersionTargetIdState.value },
    setPendingVersionTargetId = { pendingVersionTargetIdState.value = it },
    getPendingVersionQueueEntryId = { pendingVersionQueueEntryIdState.value },
    setPendingVersionQueueEntryId = { pendingVersionQueueEntryIdState.value = it },
    versionResolveOwner = versionResolveOwner,
    getPlayRequestGeneration = { playRequestGenerationState.intValue },
    setPlayRequestGeneration = { playRequestGenerationState.intValue = it },
    getSwitchingAudioVersion = { switchingAudioVersionState.value },
    setSwitchingAudioVersion = { switchingAudioVersionState.value = it },
    getVersionChecking = { versionCheckingState.value },
    setVersionChecking = { versionCheckingState.value = it },
    getVersionOrigin = { versionOriginState.value },
    setVersionOrigin = { versionOriginState.value = it },
)

/**
 * Holding a card on a feed, and handing a collection's tracks to an
 * action. Rebuilt each recomposition with the current menu openers and
 * download lookup, as the lambdas it replaces were.
 */
internal class BrowseMenuActions(
    private val viewModel: MainViewModel,
    private val context: Context,
    private val openBrowseMenu: (BrowseTarget) -> Unit,
    private val openSongMenu: (Song) -> Unit,
    private val downloadIdFor: (String?) -> String?,
) {
    /** Holding an album or playlist card, wherever one is drawn. */
    val onBrowseLongPress: (ShelfItem) -> Unit = { item ->
        val id = item.browseId
        val type = id?.let { viewModel.browseTypeOf(it) }
        if (id != null && type != BrowseType.ARTIST) {
            openBrowseMenu(
                BrowseTarget(
                    browseId = id,
                    title = item.title,
                    subtitle = item.subtitle,
                    thumbnailUrl = item.thumbnailUrl,
                    type = type ?: BrowseType.OTHER,
                    downloadId = downloadIdFor(id),
                ),
            )
        }
    }

    /** The track a song card stands for, or null if the card is a collection. */
    val shelfSong: (ShelfItem) -> Song? = { item ->
        item.videoId?.let { videoId ->
            Song(
                videoId = videoId,
                title = item.title,
                artist = InnertubeParser.artistFromSubtitle(item.subtitle),
                thumbnailUrl = item.thumbnailUrl,
                durationText = item.durationText,
                artistId = item.artistId,
                albumId = item.albumId,
                albumName = item.albumName,
                isVideo = item.isVideo,
                isVideoOrigin = item.isVideoOrigin,
                isOfficialMusicVideo = item.isOfficialMusicVideo,
                thumbnailFromOriginalVideo = item.thumbnailFromOriginalVideo,
                viewCount = item.viewCount,
                isOfficialSource = item.isOfficialSource,
            )
        }
    }

    /** Holding a card on a feed whose shelves mix tracks with collections. */
    val onShelfLongPress: (ShelfItem) -> Unit = { item ->
        val song = shelfSong(item)
        if (song != null) openSongMenu(song) else onBrowseLongPress(item)
    }

    /** Hands [action] the target's whole track list. */
    val withBrowseSongs: (BrowseTarget, (List<Song>) -> Unit) -> Unit = { target, action ->
        val stamp: (List<Song>) -> Unit = { songs ->
            action(
                songs.map { song ->
                    song.copy(
                        albumName = if (target.type == BrowseType.ALBUM) {
                            song.albumName ?: target.title
                        } else {
                            song.albumName
                        },
                        playbackSource = target.title,
                        playbackSourceType = PlaybackSourceType.BROWSE,
                        playbackSourceId = target.browseId,
                    )
                },
            )
        }
        when {
            target.songs.isNotEmpty() -> stamp(target.songs)
            target.browseId == null ->
                Toast.makeText(context, context.getString(R.string.no_tracks_here), Toast.LENGTH_SHORT).show()
            else -> viewModel.collectSongs(target.browseId, target.thumbnailUrl) { result ->
                result.fold(
                    onSuccess = stamp,
                    onFailure = {
                        val message = it.message ?: context.getString(R.string.couldnt_load_tracks)
                        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                    },
                )
            }
        }
    }
}
