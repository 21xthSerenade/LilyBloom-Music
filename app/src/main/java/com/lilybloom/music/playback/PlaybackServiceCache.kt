package com.lilybloom.music.playback

import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.OfflinePlaylists
import com.lilybloom.music.data.model.durationMillis
import com.lilybloom.music.data.model.QueueTier
import com.lilybloom.music.data.sources.SourceRegistry
import com.lilybloom.music.data.LikeState
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.model.LikeStatus
import com.lilybloom.music.data.settings.AudioQuality
import com.lilybloom.music.data.sources.SourceKind
import com.lilybloom.music.data.sources.SourceStream
import com.lilybloom.music.widget.MediaWidget
import com.lilybloom.music.widget.MediaWidgetSnapshot
import com.lilybloom.music.wear.WearBridge
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Make the newly installed radio queue the durable cold-start boundary. */
internal fun PlaybackService.saveQueueSnapshotImmediately(player: ExoPlayer) {
    if (ListenTogether.state.value.inParty) return
    if (player.mediaItemCount == 0) {
        persistedQueueStart = 0
        LastPlayed.clearImmediately()
        BoundedContextPersistence.clearImmediately()
        return
    }
    val range = LastPlayed.window(player.mediaItemCount, player.currentMediaItemIndex)
    persistedQueueStart = range.first
    LastPlayed.saveQueueImmediately(
        songs = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).toSong() },
        index = player.currentMediaItemIndex,
        positionMs = player.currentPosition,
    )
    saveBoundedContextSnapshot(player, immediately = true)
}

/** Capture logical state and only the materialized bounded projection. */
internal fun PlaybackService.saveBoundedContextSnapshot(player: ExoPlayer, immediately: Boolean = false) {
    if (ListenTogether.state.value.inParty) return
    val window = boundedContextWindow ?: return
    val context = boundedContextRegistry.snapshot() ?: return
    val source = boundedContextSource ?: return
    if (context.contextToken != boundedContextToken || context.songs.isEmpty()) return
    val currentIndex = safeCurrentIndex(player.currentMediaItemIndex, player.mediaItemCount)
    val range = LastPlayed.window(player.mediaItemCount, currentIndex)
    if (range.isEmpty()) return
    val entries = range.map { index ->
        val item = player.getMediaItemAt(index)
        BoundedContextPersistence.Entry(
            song = item.toSong(),
            canonicalIndex = if (item.queueTier == QueueTier.CONTEXT) item.canonicalIndex else null,
            cycleId = if (item.queueTier == QueueTier.CONTEXT) item.contextCycleId else null,
        )
    }
    val state = BoundedContextPersistence.State(
        context = context,
        source = source,
        window = window.snapshot(),
        entries = entries,
        currentIndex = currentIndex - range.first,
        positionMs = player.currentPosition,
    )
    if (immediately) BoundedContextPersistence.saveImmediately(state) else BoundedContextPersistence.save(state)
}

/** Drop every service-side reference that could resurrect the former queue. */
internal fun PlaybackService.beginRadioQueue() {
    crossfade?.onSkipRequested()
    clearBoundedContext()
    autoplayLoadJob?.cancel()
    autoplayLoadJob = null
    autoplaySeed = null
    repeatAllStash = emptyList()
    repeatAllStashSeed = null
    sessionSongHistory.clear()
    persistedQueueStart = 0
    LastPlayed.clearImmediately()
}

/** Persist index and position without touching or serializing queue contents. */
internal fun PlaybackService.savePlaybackState(player: ExoPlayer) {
    if (player.mediaItemCount == 0) return
    if (boundedContextWindow != null && !ListenTogether.state.value.inParty) {
        BoundedContextPersistence.savePlaybackState(
            currentEntryId = player.currentMediaItem?.queueEntryId,
            positionMs = player.currentPosition,
        )
    }
    LastPlayed.savePlaybackState(
        index = player.currentMediaItemIndex - persistedQueueStart,
        positionMs = player.currentPosition,
    )
}

/** Restore the bounded queue without preparing or resolving a stream. */
internal fun PlaybackService.restoreLastQueue(player: ExoPlayer): Boolean {
    val last = LastPlayed.load() ?: return false
    persistedQueueStart = 0
    player.setMediaItems(last.songs.map { it.toMediaItem() }, last.index, last.positionMs)
    return true
}

/** Restore the logical bounded context first. */
internal fun PlaybackService.restoreBoundedQueueOrLast(player: ExoPlayer): Boolean {
    val persisted = BoundedContextPersistence.load()
    if (persisted != null && restoreBoundedQueue(player, persisted)) return true
    if (persisted != null) BoundedContextPersistence.clearImmediately()
    return restoreLastQueue(player)
}

internal fun PlaybackService.restoreBoundedQueue(
    exoPlayer: ExoPlayer,
    persisted: BoundedContextPersistence.State,
): Boolean {
    val projected = BoundedContextPersistence.restoreProjection(
        persisted,
        repeatAll = exoPlayer.repeatMode == Player.REPEAT_MODE_ALL,
    ) ?: return false
    val restoredWindow = runCatching { QueueWindow.restore(projected.window) }.getOrNull()
        ?: return false
    if (restoredWindow.canonicalSize != projected.context.songs.size) return false
    val restoredCurrent = restoredWindow.currentCanonicalIndex ?: return false
    if (projected.currentIndex !in projected.entries.indices) return false

    val restoredContext = runCatching {
        boundedContextRegistry.restore(projected.context)
    }.getOrNull() ?: return false
    if (restoredContext.songs.isEmpty()) return false

    val contextToken = restoredContext.contextToken
    val canonicalMediaItems = restoredContext.songs.mapIndexed { index, song ->
        val canonical = song.copy(queueEntryId = "context:$contextToken:$index")
        QueueShuffle.withQueueMetadata(
            canonical.toMediaItem(),
            newEntryId = canonical.queueEntryId,
            newCanonicalIndex = index,
            newTier = QueueTier.CONTEXT,
        )
    }
    QueueShuffle.setCanonicalContext(canonicalMediaItems)

    val items = projected.entries.map { entry ->
        val canonicalIndex = entry.canonicalIndex
        if (canonicalIndex == null) {
            entry.song.toMediaItem()
        } else {
            boundedMediaItem(
                entry.song.copy(queueTier = QueueTier.CONTEXT),
                canonicalIndex,
                entry.cycleId ?: restoredWindow.cycleId,
            )
        }
    }
    if (items.size != projected.entries.size) return false

    boundedContextWindow = restoredWindow
    boundedContextToken = contextToken
    boundedContextSource = persisted.source
    boundedContextRequest = BoundedContextRequests.restore(
        BoundedContextRequests.Request(
            songs = restoredContext.songs,
            startIndex = restoredCurrent,
            source = persisted.source,
            continuationToken = restoredContext.continuationToken,
            shuffle = restoredWindow.isShuffleEnabled,
        ),
    )
    boundedEditState = BoundedQueueEdits.invalidateContext(boundedEditState)
    persistedQueueStart = 0
    exoPlayer.setMediaItems(items, projected.currentIndex, projected.positionMs)
    startBoundedContinuationLoading(contextToken)
    return true
}

/** Tell the home-screen widgets what is playing. */
internal fun PlaybackService.publishWidgetState(playing: Boolean? = null) {
    val exoPlayer = player
    val song = exoPlayer?.currentMediaItem?.toSong()
    if (song == null) {
        MediaWidgetSnapshot.save(this, MediaWidgetSnapshot.EMPTY)
        MediaWidget.refresh(this)
        return
    }
    val liked = (if (song.localUri != null) OfflinePlaylists.isLiked(song) else null)
        ?: LikeState.overrides.value[song.videoId]?.let { it == LikeStatus.LIKE }
        ?: MediaWidgetSnapshot.load(this).takeIf { it.mediaId == song.videoId }?.isLiked
        ?: false
    val reported: Player = mediaSession?.player ?: exoPlayer
    val snapshot = MediaWidgetSnapshot(
        mediaId = song.videoId,
        title = song.title,
        artist = song.artist,
        artworkUrl = song.thumbnailUrl,
        isPlaying = playing ?: reported.playWhenReady,
        hasPrevious = exoPlayer.hasPreviousMediaItem(),
        hasNext = exoPlayer.hasNextMediaItem(),
        isLiked = liked,
        canLike = canLike(exoPlayer.currentMediaItem),
        shuffleEnabled = QueueShuffle.enabled.value,
        lyricLine = if (widgetLyricFor == song.videoId) widgetLyricLine else "",
        positionMs = reported.currentPosition.coerceAtLeast(0L),
        positionAtElapsedMs = SystemClock.elapsedRealtime(),
        durationMs = reported.duration.takeIf { it > 0L } ?: 0L,
        albumName = song.albumName,
        localUri = song.localUri,
        catalogueDurationMs = song.durationMillis(),
    )
    MediaWidgetSnapshot.save(this, snapshot)
    MediaWidget.refresh(this)
    WearBridge.publish(this, snapshot, reported, playing)
}

/** Lets go of what an addon or module served that cannot be kept. */
internal fun PlaybackService.scheduleForeignCachePurge() {
    foreignCachePurgeJob?.cancel()
    foreignCachePurgeJob = scope.launch {
        delay(FOREIGN_CACHE_PURGE_DELAY_MS)
        val exoPlayer = player ?: return@launch
        val keep = buildSet {
            exoPlayer.currentMediaItem?.mediaId?.let(::add)
            val current = exoPlayer.currentMediaItemIndex
            if (current != C.INDEX_UNSET) {
                val window = (current - 1)..(current + FOREIGN_CACHE_KEEP_AHEAD)
                for (index in window) {
                    if (index in 0 until exoPlayer.mediaItemCount) add(exoPlayer.getMediaItemAt(index).mediaId)
                }
            }
            spare?.currentMediaItem?.mediaId?.let(::add)
        }
        AudioCache.dropForeignEntries(keep)
    }
}

/** The quality ceiling just stopped paying for [lost]. */
internal fun PlaybackService.onCeilingLowered(ceiling: AudioQuality, lost: List<SourceKind>) {
    val exoPlayer = player ?: return
    val keep = buildSet {
        exoPlayer.currentMediaItem?.mediaId?.let(::add)
        spare?.currentMediaItem?.mediaId?.let(::add)
        val duration = exoPlayer.duration
        val next = exoPlayer.nextMediaItemIndex
        if (duration != C.TIME_UNSET && next != C.INDEX_UNSET &&
            exoPlayer.totalBufferedDuration >= duration - exoPlayer.currentPosition
        ) {
            add(exoPlayer.getMediaItemAt(next).mediaId)
        }
    }
    TrackLog.d(
        "LilyBloom Music",
        "quality ceiling now ${ceiling.name}; letting go of ${lost.joinToString { it.label }} " +
            "except for ${keep.joinToString()}",
    )
    val permitted = { stream: SourceStream -> SourceRegistry.permitsForPlayback(stream.sourceConfigId) }
    cancelStaleUpgradeJob()
    cancelPrefetch()
    StreamChoice.forgetWhere(keep) { !permitted(it) }
    QualityUpgrade.onCeilingLowered(keep, permitted)
    AudioCache.dropForeignEntries(keep, keepAnalysis = true)
    prefetchAround(exoPlayer)
    lookForBetterCopy(exoPlayer)
}

