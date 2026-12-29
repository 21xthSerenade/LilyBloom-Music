package com.lilybloom.music

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.listentogether.partyQueueIndexOf
import com.lilybloom.music.playback.PlayerState
import com.lilybloom.music.data.model.PlaybackSourceType
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.isUnresolvedSpotify
import kotlinx.coroutines.CoroutineScope
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.playback.VersionResolveOwner
import com.lilybloom.music.playback.QueueCoordinator
import com.lilybloom.music.playback.QueueCoordinator.asQueueEntry
import com.lilybloom.music.playback.QueueSource
import com.lilybloom.music.playback.cast.CastController
import com.lilybloom.music.data.model.QueueTier
import com.lilybloom.music.playback.beginRadioQueue
import com.lilybloom.music.playback.commitRadioQueue
import com.lilybloom.music.playback.fromAutoplay
import com.lilybloom.music.playback.loadAutoplayTracks
import com.lilybloom.music.playback.playSongs
import com.lilybloom.music.playback.BoundedQueuePlanner
import com.lilybloom.music.playback.playBoundedContext
import com.lilybloom.music.playback.toMediaItem
import com.lilybloom.music.playback.toSong
import androidx.media3.session.MediaController
import com.lilybloom.music.ui.MainViewModel
import com.lilybloom.music.data.TopPicks
import com.lilybloom.music.data.model.TopPick
import com.lilybloom.music.data.model.TopPickKind
import com.lilybloom.music.data.model.TopPickMood
import com.lilybloom.music.ui.player.PlayerSurface
import kotlinx.coroutines.launch

/**
 * Every action that drives playback: play, queue, radio, stations and the
 * audio/video version switch. The media controller and player state flow
 * remain the single source of playback truth; this class only issues
 * commands to them and mirrors the version-switch UI state it is handed
 * through getter/setter lambdas, rebuilt each recomposition.
 */
internal class PlaybackActions(
    private val context: android.content.Context,
    internal val versionContext: android.content.Context,
    internal val scope: CoroutineScope,
    internal val viewModel: MainViewModel,
    internal val missingVersions: androidx.compose.runtime.snapshots.SnapshotStateList<String>,
    private val refusedByHost: () -> Boolean,
    internal val showQueueNotice: (String) -> Unit,
    private val getController: () -> MediaController?,
    private val getPlayer: () -> PlayerState,
    private val getPartyState: () -> ListenTogether.State,
    private val getTopPicks: () -> List<TopPick>?,
    private val getQueueLabel: () -> String,
    private val getActiveRadioSeed: () -> Pair<String, String>?,
    private val setActiveRadioSeed: (Pair<String, String>?) -> Unit,
    private val getConvertedAudioId: () -> String?,
    private val setConvertedAudioId: (String?) -> Unit,
    private val getConvertedFromAudio: () -> Song?,
    private val setConvertedFromAudio: (Song?) -> Unit,
    private val getConvertedFromVideo: () -> Song?,
    private val setConvertedFromVideo: (Song?) -> Unit,
    private val getConvertedVideoId: () -> String?,
    private val setConvertedVideoId: (String?) -> Unit,
    private val getKeepVideoId: () -> String?,
    private val setKeepVideoId: (String?) -> Unit,
    private val getOptimisticVersionSong: () -> Song?,
    private val setOptimisticVersionSong: (Song?) -> Unit,
    private val getPendingVersionIsVideo: () -> Boolean?,
    private val setPendingVersionIsVideo: (Boolean?) -> Unit,
    private val getPendingVersionSourceId: () -> String?,
    private val setPendingVersionSourceId: (String?) -> Unit,
    private val getPendingVersionTargetId: () -> String?,
    private val setPendingVersionTargetId: (String?) -> Unit,
    private val getPendingVersionQueueEntryId: () -> String?,
    private val setPendingVersionQueueEntryId: (String?) -> Unit,
    internal val versionResolveOwner: VersionResolveOwner,
    private val getPlayRequestGeneration: () -> Int,
    private val setPlayRequestGeneration: (Int) -> Unit,
    private val getSwitchingAudioVersion: () -> Boolean,
    private val setSwitchingAudioVersion: (Boolean) -> Unit,
    private val getVersionChecking: () -> Boolean,
    private val setVersionChecking: (Boolean) -> Unit,
    private val getVersionOrigin: () -> PlayerSurface?,
    private val setVersionOrigin: (PlayerSurface?) -> Unit,
) {
    internal val controller: MediaController? get() = getController()
    internal val player: PlayerState get() = getPlayer()
    internal val partyState: ListenTogether.State get() = getPartyState()
    private val topPicks: List<TopPick>? get() = getTopPicks()
    private val queueLabel: String get() = getQueueLabel()
    private var activeRadioSeed: Pair<String, String>? get() = getActiveRadioSeed(); set(value) = setActiveRadioSeed(value)
    internal var convertedAudioId: String? get() = getConvertedAudioId(); set(value) = setConvertedAudioId(value)
    internal var convertedFromAudio: Song? get() = getConvertedFromAudio(); set(value) = setConvertedFromAudio(value)
    internal var convertedFromVideo: Song? get() = getConvertedFromVideo(); set(value) = setConvertedFromVideo(value)
    internal var convertedVideoId: String? get() = getConvertedVideoId(); set(value) = setConvertedVideoId(value)
    internal var keepVideoId: String? get() = getKeepVideoId(); set(value) = setKeepVideoId(value)
    internal var optimisticVersionSong: Song? get() = getOptimisticVersionSong(); set(value) = setOptimisticVersionSong(value)
    internal var pendingVersionIsVideo: Boolean? get() = getPendingVersionIsVideo(); set(value) = setPendingVersionIsVideo(value)
    internal var pendingVersionSourceId: String? get() = getPendingVersionSourceId(); set(value) = setPendingVersionSourceId(value)
    internal var pendingVersionTargetId: String? get() = getPendingVersionTargetId(); set(value) = setPendingVersionTargetId(value)
    internal var pendingVersionQueueEntryId: String? get() = getPendingVersionQueueEntryId(); set(value) = setPendingVersionQueueEntryId(value)
    private var playRequestGeneration: Int get() = getPlayRequestGeneration(); set(value) = setPlayRequestGeneration(value)
    internal var switchingAudioVersion: Boolean get() = getSwitchingAudioVersion(); set(value) = setSwitchingAudioVersion(value)
    internal var versionChecking: Boolean get() = getVersionChecking(); set(value) = setVersionChecking(value)
    internal var versionOrigin: PlayerSurface? get() = getVersionOrigin(); set(value) = setVersionOrigin(value)

    fun playFrom(
        allSongs: List<Song>,
        allIndex: Int,
        source: QueueSource,
        boundedContext: Boolean = false,
        continuationToken: String? = null,
    ) {
        if (allSongs.getOrNull(allIndex)?.isUnresolvedSpotify == true) return
        val songs = allSongs.filterNot { it.isUnresolvedSpotify }
        val index = songs.indexOf(allSongs.getOrNull(allIndex)).coerceAtLeast(0)
        playRequestGeneration++
        com.lilybloom.music.playback.AudioStartupTelemetry.begin(songs.getOrNull(index)?.videoId, "playFrom")
        activeRadioSeed = null
        scope.launch {
            if (refusedByHost()) return@launch
            val c = controller ?: return@launch
            val currentTimeline = player.queue.takeIf { it.size == c.mediaItemCount }
                ?: (0 until c.mediaItemCount).map { c.getMediaItemAt(it).toSong() }
            val currentIndex = c.currentMediaItemIndex

            if (ListenTogether.state.value.inParty) {
                val selectedSong = songs.getOrNull(index) ?: return@launch
                val party = ListenTogether.state.value
                val partyQueue = party.queue.items
                val partyIndex = partyQueueIndexOf(party.queue, party.playback, party.playback.track?.videoId)
                val upcomingPartyTracks = if (partyIndex >= 0) {
                    partyQueue.drop(partyIndex + 1)
                } else {
                    emptyList()
                }
                val timeline = QueueCoordinator.buildPartyPlaybackQueue(
                    tappedSong = selectedSong,
                    source = source,
                    upcomingPartyTracks = upcomingPartyTracks,
                )
                c.playSongs(timeline, 0)
            } else {
                val bounded = boundedContext || songs.size > BoundedQueuePlanner.MAX_PHYSICAL_CONTEXT
                if (bounded && !CastController.state.value.casting) {
                    c.playBoundedContext(songs, index, source, continuationToken)
                } else {
                    val result = QueueCoordinator.buildContextQueue(
                        currentTimeline = currentTimeline,
                        currentIndex = currentIndex,
                        newContextSongs = songs,
                        selectedIndex = index,
                        contextSource = source,
                    )
                    c.playSongs(result.timeline, result.startIndex)
                }
            }
        }
    }

    fun play(songs: List<Song>, index: Int) {
        val first = songs.getOrNull(index)
        val source = QueueSource(
            title = first?.playbackSource ?: first?.albumName ?: queueLabel,
            type = first?.playbackSourceType ?: PlaybackSourceType.QUEUE,
            id = first?.playbackSourceId,
        )
        playFrom(songs, index, source)
    }

    /** A song picked on its own — off a home card or a search hit. */
    fun playRadio(song: Song, source: QueueSource) {
        playRequestGeneration++
        com.lilybloom.music.playback.AudioStartupTelemetry.begin(song.videoId, "playRadio")
        activeRadioSeed = null
        scope.launch {
            if (refusedByHost()) return@launch
            val c = controller ?: return@launch
            val currentTimeline = player.queue.takeIf { it.size == c.mediaItemCount }
                ?: (0 until c.mediaItemCount).map { c.getMediaItemAt(it).toSong() }
            val currentIndex = c.currentMediaItemIndex
            val oneOffQueue = QueueCoordinator.buildOneOffQueue(
                currentTimeline = currentTimeline,
                currentIndex = currentIndex,
                tappedSong = song,
                source = source,
            )
            c.playSongs(oneOffQueue, 0)
        }
    }

    /** Starts the explicit station offered by every song overflow menu. */
    fun startRadio(song: Song) {
        val originalController = controller
        if (originalController != null && !refusedByHost()) {
            val request = ++playRequestGeneration
            val originalManualQueue = (0 until originalController.mediaItemCount)
                .map { originalController.getMediaItemAt(it) }
                .filterNot { it.fromAutoplay }
                .map { it.mediaId }
            scope.launch {
                val seed = song.copy(
                    radioName = song.title,
                    playbackSource = song.title,
                    playbackSourceType = PlaybackSourceType.SHARED_LINK,
                    playbackSourceId = song.videoId,
                )
                val related = loadAutoplayTracks(
                    existing = listOf(seed),
                    seedSong = seed,
                    limit = INITIAL_RADIO_TRACKS,
                ).getOrElse {
                    if (request == playRequestGeneration) {
                        Toast.makeText(context, R.string.couldnt_load_tracks, Toast.LENGTH_SHORT).show()
                    }
                    return@launch
                }
                if (related.isEmpty()) {
                    if (request == playRequestGeneration) {
                        Toast.makeText(context, R.string.couldnt_load_tracks, Toast.LENGTH_SHORT).show()
                    }
                    return@launch
                }
                val activeController = controller ?: return@launch
                val activeManualQueue = (0 until activeController.mediaItemCount)
                    .map { activeController.getMediaItemAt(it) }
                    .filterNot { it.fromAutoplay }
                    .map { it.mediaId }
                if (request != playRequestGeneration || activeManualQueue != originalManualQueue) {
                    return@launch
                }
                activeController.beginRadioQueue()
                val currentIndex = activeController.currentMediaItemIndex
                val currentItem = activeController.currentMediaItem
                if (currentIndex >= 0 && currentItem?.mediaId == song.videoId) {
                    activeController.addMediaItems(currentIndex + 1, related.map { it.toMediaItem() })
                    val oldTail = currentIndex + 1 + related.size
                    if (oldTail < activeController.mediaItemCount) {
                        activeController.removeMediaItems(oldTail, activeController.mediaItemCount)
                    }
                    if (currentIndex > 0) activeController.removeMediaItems(0, currentIndex)
                    activeRadioSeed = song.videoId to song.title
                } else {
                    activeRadioSeed = null
                    activeController.playSongs(listOf(seed) + related, 0)
                }
                activeController.commitRadioQueue()
                Toast.makeText(
                    context,
                    context.getString(R.string.radio_started, song.title),
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    /** A Top Picks card: opens the release, or starts the station behind it. */
    fun openTopPick(pick: TopPick, label: String) {
        val browseId = pick.browseId
        if (pick.kind == TopPickKind.LATEST_RELEASE && browseId != null) {
            viewModel.openDetail(
                browseId = browseId,
                title = pick.title,
                subtitle = pick.artistName.orEmpty(),
                thumbnailUrl = pick.images.firstOrNull(),
            )
        } else if (controller != null && !refusedByHost()) {
            val request = ++playRequestGeneration
            scope.launch {
                val songs = TopPicks.queue(pick).getOrNull().orEmpty()
                if (request != playRequestGeneration) return@launch
                val activeController = controller ?: return@launch
                if (songs.isEmpty()) {
                    Toast.makeText(context, R.string.couldnt_load_tracks, Toast.LENGTH_SHORT).show()
                    return@launch
                }
                val sourceId = pick.watch?.playlistId ?: pick.mood?.name
                val station = songs.map {
                    it.copy(
                        radioName = label,
                        playbackSource = label,
                        playbackSourceType = PlaybackSourceType.HOME,
                        playbackSourceId = sourceId,
                    )
                }
                activeRadioSeed = null
                activeController.beginRadioQueue()
                activeController.playSongs(station, 0)
                activeController.commitRadioQueue()
            }
        }
    }

    /** A Find Your Mood tile, on Home or on its Show all grid: that mood's station. */
    fun playMood(mood: TopPickMood, title: String) {
        val hints = topPicks?.firstOrNull { it.kind == TopPickKind.MOOD }?.hints
        openTopPick(
            if (hints != null) TopPicks.moodStation(mood, hints) else TopPicks.moodStation(mood),
            title,
        )
    }

    fun addToQueue(song: Song) {
        scope.launch {
            if (refusedByHost()) return@launch
            controller?.let {
                if (ListenTogether.state.value.inParty) {
                    val upcoming = (it.mediaItemCount - (it.currentMediaItemIndex + 1)).coerceAtLeast(0)
                    if (upcoming >= 25) {
                        showQueueNotice(context.getString(R.string.party_queue_full, 25))
                        return@launch
                    }
                }
                val current = it.currentMediaItem?.toSong()
                val timeline = player.queue.takeIf { q -> q.size == it.mediaItemCount }
                    ?: (0 until it.mediaItemCount).map { idx -> it.getMediaItemAt(idx).toSong() }
                val at = QueueCoordinator.findUserQueueInsertionIndex(
                    timeline = timeline,
                    currentIndex = it.currentMediaItemIndex,
                    isNext = false,
                )
                val queued = song.copy(
                    radioName = current?.radioName,
                    playbackSource = current?.playbackSource ?: queueLabel,
                    playbackSourceType = current?.playbackSourceType ?: PlaybackSourceType.QUEUE,
                    playbackSourceId = current?.playbackSourceId,
                ).asQueueEntry(QueueTier.USER_QUEUE)
                it.addMediaItem(at, queued.toMediaItem())
                showQueueNotice(context.getString(R.string.song_added_to_queue))
            }
        }
    }

    fun playNext(song: Song) {
        scope.launch {
            if (refusedByHost()) return@launch
            controller?.let {
                if (ListenTogether.state.value.inParty) {
                    val upcoming = (it.mediaItemCount - (it.currentMediaItemIndex + 1)).coerceAtLeast(0)
                    if (upcoming >= 25) {
                        showQueueNotice(context.getString(R.string.party_queue_full, 25))
                        return@launch
                    }
                }
                val current = it.currentMediaItem?.toSong()
                val timeline = player.queue.takeIf { q -> q.size == it.mediaItemCount }
                    ?: (0 until it.mediaItemCount).map { idx -> it.getMediaItemAt(idx).toSong() }
                val at = QueueCoordinator.findUserQueueInsertionIndex(
                    timeline = timeline,
                    currentIndex = it.currentMediaItemIndex,
                    isNext = true,
                )
                val queued = song.copy(
                    radioName = current?.radioName,
                    playbackSource = current?.playbackSource ?: queueLabel,
                    playbackSourceType = current?.playbackSourceType ?: PlaybackSourceType.QUEUE,
                    playbackSourceId = current?.playbackSourceId,
                ).asQueueEntry(QueueTier.USER_QUEUE)
                it.addMediaItem(at, queued.toMediaItem())
                showQueueNotice(context.getString(R.string.song_will_play_next))
            }
        }
    }

    fun onSongSwipe(song: Song) {
        if (AppSettings.swipeToPlayNext.value) playNext(song) else addToQueue(song)
    }

    /** A whole album, playlist or library list onto the queue in one go. */
    fun queueSongs(songs: List<Song>, next: Boolean) {
        if (songs.isNotEmpty()) {
            scope.launch {
                if (refusedByHost()) return@launch
                val c = controller
                if (c == null || c.mediaItemCount == 0) {
                    play(songs, 0)
                } else {
                    val toAdd = if (ListenTogether.state.value.inParty) {
                        val upcoming = (c.mediaItemCount - (c.currentMediaItemIndex + 1)).coerceAtLeast(0)
                        val slotsLeft = (25 - upcoming).coerceAtLeast(0)
                        if (slotsLeft <= 0) {
                            showQueueNotice(context.getString(R.string.party_queue_full, 25))
                            return@launch
                        }
                        songs.take(slotsLeft)
                    } else {
                        songs
                    }
                    val timeline = player.queue.takeIf { q -> q.size == c.mediaItemCount }
                        ?: (0 until c.mediaItemCount).map { idx -> c.getMediaItemAt(idx).toSong() }
                    val at = QueueCoordinator.findUserQueueInsertionIndex(
                        timeline = timeline,
                        currentIndex = c.currentMediaItemIndex,
                        isNext = next,
                    )
                    val current = c.currentMediaItem?.toSong()
                    c.addMediaItems(
                        at,
                        toAdd.map {
                            it.copy(
                                radioName = current?.radioName,
                                playbackSource = current?.playbackSource ?: queueLabel,
                                playbackSourceType = current?.playbackSourceType
                                    ?: PlaybackSourceType.QUEUE,
                                playbackSourceId = current?.playbackSourceId,
                            ).asQueueEntry(QueueTier.USER_QUEUE).toMediaItem()
                        },
                    )
                    val message = context.resources.getQuantityString(
                        if (next) R.plurals.songs_will_play_next else R.plurals.songs_added_to_queue,
                        toAdd.size,
                        toAdd.size,
                    )
                    showQueueNotice(message)
                }
            }
        }
    }

    fun addSongsToQueue(songs: List<Song>) { queueSongs(songs, false) }

    fun playSongsNext(songs: List<Song>) { queueSongs(songs, true) }
}
