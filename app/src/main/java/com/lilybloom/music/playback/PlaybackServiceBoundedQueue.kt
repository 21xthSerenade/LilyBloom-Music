package com.lilybloom.music.playback

import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.lilybloom.music.playback.cast.CastController
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.model.QueueTier
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.isUnresolvedSpotify
import com.lilybloom.music.data.settings.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random
import java.util.UUID

internal fun PlaybackService.toggleShuffleFromSession() {
    if (ListenTogether.state.value.controlsLocked) {
        reportPartyLocked()
        return
    }
    crossfade?.cancelAutoMixVisual()
    val window = boundedContextWindow
    if (window != null && !ListenTogether.state.value.inParty) {
        val target = !(boundedEditState.desiredShuffle ?: window.isShuffleEnabled)
        boundedEditState = BoundedQueueEdits.requestShuffle(
            boundedEditState,
            desiredShuffle = target,
        )
        if (crossfade?.isTransitioning() != true) applyDeferredBoundedQueueEdit()
        return
    }
    if (ListenTogether.state.value.inParty) QueueShuffle.clearCanonicalContext()
    player?.let(QueueShuffle::toggle)
    refreshCustomLayouts()
}

/** Latest desired shuffle state wins. */
internal fun PlaybackService.applyDeferredBoundedQueueEdit() {
    val exoPlayer = player ?: return
    val window = boundedContextWindow ?: return
    if (ListenTogether.state.value.inParty || crossfade?.isTransitioning() == true) return
    val settlement = BoundedQueueEdits.settle(
        state = boundedEditState,
        settledGeneration = boundedEditState.contextGeneration,
    )
    val edit = settlement.edit ?: return
    boundedEditState = settlement.state
    boundedContextAnchor(exoPlayer)?.let { anchor ->
        if (window.currentCanonicalIndex != anchor) window.jumpTo(anchor)
    }
    if (edit.desiredShuffle != null) {
        window.setShuffle(edit.desiredShuffle, shuffleSeed = Random.nextLong())
        QueueShuffle.setEnabled(edit.desiredShuffle)
        AppSettings.setShuffleEnabled(edit.desiredShuffle)
        replaceBoundedUpcoming(exoPlayer, window)
    }
    if (edit.refresh) replaceBoundedUpcoming(exoPlayer, window)
    if (edit.topUp) {
        applyBoundedContextTopUp()
    }
    refreshCustomLayouts()
}

/** Replace only the bounded upcoming tail, retaining current/history and tiers. */
internal fun PlaybackService.replaceBoundedUpcoming(exoPlayer: ExoPlayer, window: QueueWindow) {
    val snapshot = boundedContextRegistry.snapshot() ?: return
    if (snapshot.contextToken != boundedContextToken) return
    window.extendTo(snapshot.songs.size)
    val from = exoPlayer.currentMediaItemIndex + 1
    if (from < 0) return
    val existing = (from until exoPlayer.mediaItemCount).map(exoPlayer::getMediaItemAt)
    val users = existing.filter { it.queueTier == QueueTier.USER_QUEUE }
    val autoplay = existing.filter { it.queueTier == QueueTier.AUTOPLAY }
    val existingContext = existing.filter { it.queueTier == QueueTier.CONTEXT }
        .associateBy { QueueWindowEntry(it.canonicalIndex ?: -1, it.contextCycleId ?: window.cycleId) }
    val context = BoundedQueuePlanner.physicalUpcoming(
        window = window,
        repeatAll = exoPlayer.repeatMode == Player.REPEAT_MODE_ALL &&
            BoundedQueuePlanner.canRepeat(snapshot.continuationState),
    ).map { entry ->
        existingContext[entry] ?: boundedMediaItem(
            snapshot.songs[entry.canonicalIndex], entry.canonicalIndex, entry.cycleId,
        )
    }
    QueueShuffle.replaceChanged(exoPlayer, from, exoPlayer.mediaItemCount, users + context + autoplay)
}

/** Installs the first bounded window for an album/playlist request. */
internal fun PlaybackService.startBoundedContext(args: Bundle) {
    val requestToken = args.getString(EXTRA_BOUNDED_CONTEXT_SONGS) ?: return
    val request = BoundedContextRequests.take(requestToken) ?: return
    val result = prepareBoundedContext(request) ?: return
    val exoPlayer = player ?: return
    crossfade?.cancelAutoMixVisual()
    exoPlayer.setMediaItems(result.mediaItems, result.startIndex, result.startPositionMs)
    saveBoundedContextSnapshot(exoPlayer)
    exoPlayer.prepare()
    exoPlayer.play()
}

internal fun PlaybackService.prepareBoundedContext(
    request: BoundedContextRequests.Request,
): MediaSession.MediaItemsWithStartPosition? {
    val exoPlayer = player ?: return null
    if (CastController.state.value.casting || castPlayback.active) {
        request.handoffToken?.let(BoundedContextRequests::discard)
        return null
    }
    BoundedContextPersistence.clearImmediately()
    boundedEditState = BoundedQueueEdits.invalidateContext(boundedEditState)

    val source = request.source
    val requestedSongs = request.songs
        .filterNot { it.isUnresolvedSpotify }
        .map { it.copy(
            queueTier = QueueTier.CONTEXT,
            playbackSource = source.title,
            playbackSourceType = source.type,
            playbackSourceId = source.id,
        ) }
    if (requestedSongs.isEmpty()) return null

    val requestedIndex = request.songs.take(request.startIndex.coerceAtLeast(0))
        .count { !it.isUnresolvedSpotify }
        .coerceIn(requestedSongs.indices)
    val selectedKey = requestedSongs[requestedIndex].contextEntryKey()
    val contextToken = "${source.type.name}:${source.id.orEmpty()}:${UUID.randomUUID()}"
    val registered = boundedContextRegistry.register(
        contextToken = contextToken,
        sourceKey = "${source.type.name}:${source.id.orEmpty()}",
        browseId = source.id,
        songs = requestedSongs,
        continuationToken = request.continuationToken,
    )
    val selectedIndex = registered.songs.indexOfFirst { it.contextEntryKey() == selectedKey }
        .takeIf { it >= 0 } ?: 0
    val shuffle = request.shuffle
    val window = QueueWindow(registered.songs.size, shuffleSeed = Random.nextLong())
        .startAt(selectedIndex, shuffle)

    boundedContinuationJob?.cancel()
    boundedContextWindow = window
    boundedContextToken = contextToken
    boundedContextSource = source
    boundedContextRequest = request
    BoundedContextRequests.publish(request, registered)

    val currentIndex = exoPlayer.currentMediaItemIndex
    val upcoming = if (currentIndex in 0 until exoPlayer.mediaItemCount) {
        (currentIndex + 1 until exoPlayer.mediaItemCount).map { exoPlayer.getMediaItemAt(it) }
    } else {
        emptyList()
    }
    val userQueue = upcoming.filter { it.queueTier == QueueTier.USER_QUEUE }.map(MediaItem::toSong)
    repeatAllStash = emptyList()
    repeatAllStashSeed = null
    val repeatAll = exoPlayer.repeatMode == Player.REPEAT_MODE_ALL
    val plan = BoundedQueuePlanner.buildInitialPlan(
        contextSnapshot = registered,
        selectedIndex = selectedIndex,
        queueWindow = window,
        preservedUserQueue = userQueue,
        repeatAll = repeatAll,
    )

    boundedCanonicalJob?.cancel()
    QueueShuffle.clearCanonicalContext()
    boundedCanonicalJob = scope.launch(Dispatchers.Default) {
        val canonicalItems = registered.songs.mapIndexed { index, song ->
            val canonical = song.copy(queueEntryId = "context:$contextToken:$index")
            QueueShuffle.withQueueMetadata(
                canonical.toMediaItem(),
                newEntryId = canonical.queueEntryId,
                newCanonicalIndex = index,
                newTier = QueueTier.CONTEXT,
            )
        }
        if (isActive) QueueShuffle.setCanonicalContext(canonicalItems)
    }

    val items = boundedMediaItems(plan, window)
    val start = plan.history.size
    startBoundedContinuationLoading(contextToken)
    return MediaSession.MediaItemsWithStartPosition(
        ImmutableList.copyOf(items), start.coerceIn(items.indices), 0L,
    )
}

/** Clears local bounded state before a non-context queue replaces the player. */
internal fun PlaybackService.clearBoundedContext() {
    boundedEditState = BoundedQueueEdits.invalidateContext(boundedEditState)
    boundedContextRequest?.handoffToken?.let(BoundedContextRequests::discard)
    boundedCanonicalJob?.cancel()
    boundedCanonicalJob = null
    boundedContinuationJob?.cancel()
    boundedContinuationJob = null
    boundedTopUpJob?.cancel()
    boundedTopUpJob = null
    boundedContextRegistry.register(
        contextToken = "cleared:${UUID.randomUUID()}",
        sourceKey = "cleared",
        browseId = null,
        songs = emptyList(),
        continuationToken = null,
    )
    BoundedContextPersistence.clearImmediately()
    boundedContextWindow = null
    boundedContextToken = null
    boundedContextSource = null
    boundedContextRequest = null
    QueueShuffle.clearCanonicalContext()
}

/** Follows the continuation independently of the detail-page lifecycle. */
internal fun PlaybackService.startBoundedContinuationLoading(contextToken: String) {
    boundedContinuationJob?.cancel()
    boundedContinuationJob = scope.launch {
        var failures = 0
        while (isActive && boundedContextToken == contextToken) {
            val request = boundedContextRegistry.claimContinuation(contextToken) ?: return@launch
            val page = withContext(Dispatchers.IO) {
                YtMusicRepository.moreSongs(request.continuationToken).getOrNull()
            }
            if (page == null) {
                boundedContextRegistry.fail(request)
                if (++failures > BOUNDED_CONTINUATION_RETRIES_MS.size) {
                    boundedContextRequest?.handoffToken?.let(BoundedContextRequests::release)
                    return@launch
                }
                delay(BOUNDED_CONTINUATION_RETRIES_MS[failures - 1])
                continue
            }
            failures = 0
            val source = boundedContextSource
            val songs = page.songs.map { song ->
                if (source == null) song else song.copy(
                    queueTier = QueueTier.CONTEXT,
                    playbackSource = source.title,
                    playbackSourceType = source.type,
                    playbackSourceId = source.id,
                )
            }
            val result = boundedContextRegistry.complete(
                request,
                ContinuationPage(songs = songs, continuationToken = page.continuation),
            )
            if (result.status != ContinuationResultStatus.COMPLETED) return@launch
        }
    }
}

internal fun PlaybackService.scheduleBoundedContextTopUp() {
    if (player?.let({ isQueueUndoRestoring(it) }) == true) return
    if (boundedContextWindow == null || boundedContextToken == null) return
    boundedEditState = BoundedQueueEdits.requestTopUp(boundedEditState)
    if (boundedTopUpJob?.isActive == true) return
    boundedTopUpJob = scope.launch {
        if (ListenTogether.state.value.inParty) return@launch
        if (crossfade?.isTransitioning() == true) {
            return@launch
        }
        applyBoundedContextTopUp()
        boundedEditState = boundedEditState.copy(topUpPending = false)
    }
}

internal fun PlaybackService.applyBoundedContextTopUp() {
    val exoPlayer = player ?: return
    val window = boundedContextWindow ?: return
    val snapshot = boundedContextRegistry.snapshot() ?: return
    if (snapshot.contextToken != boundedContextToken) return
    window.extendTo(snapshot.songs.size)
    val currentIndex = boundedContextAnchor(exoPlayer) ?: window.currentCanonicalIndex ?: return
    if (window.currentCanonicalIndex != currentIndex) {
        window.jumpTo(currentIndex)
    }
    val now = exoPlayer.currentMediaItemIndex
    val afterCurrent = if (now in 0 until exoPlayer.mediaItemCount) {
        (now + 1 until exoPlayer.mediaItemCount).map { exoPlayer.getMediaItemAt(it) }
    } else emptyList()
    val existingEntries = afterCurrent
        .filter { it.queueTier == QueueTier.CONTEXT }
        .mapNotNull { item ->
            val canonicalIndex = QueueShuffle.getCanonicalIndex(item) ?: return@mapNotNull null
            QueueWindowEntry(canonicalIndex, item.contextCycleId ?: window.cycleId)
        }
    val repeatAll = exoPlayer.repeatMode == Player.REPEAT_MODE_ALL &&
        BoundedQueuePlanner.canRepeat(snapshot.continuationState)
    val additions = BoundedQueuePlanner.topUpEntries(
        window = window,
        materialized = existingEntries,
        repeatAll = repeatAll,
    )
    if (additions.isEmpty()) return
    val autoplayIndex = (now + 1 until exoPlayer.mediaItemCount)
        .firstOrNull { exoPlayer.getMediaItemAt(it).queueTier == QueueTier.AUTOPLAY }
        ?: exoPlayer.mediaItemCount
    val items = additions.map { entry ->
        boundedMediaItem(snapshot.songs[entry.canonicalIndex], entry.canonicalIndex, entry.cycleId)
    }
    exoPlayer.addMediaItems(autoplayIndex, items)
}

internal fun PlaybackService.boundedContextAnchor(exoPlayer: ExoPlayer): Int? {
    val current = exoPlayer.currentMediaItem
    if (current?.queueTier == QueueTier.CONTEXT) {
        QueueShuffle.getCanonicalIndex(current)?.let { return it }
    }
    val currentIndex = exoPlayer.currentMediaItemIndex
    for (index in currentIndex - 1 downTo 0) {
        val item = exoPlayer.getMediaItemAt(index)
        if (item.queueTier == QueueTier.CONTEXT) {
            QueueShuffle.getCanonicalIndex(item)?.let { return it }
        }
    }
    return null
}

internal fun PlaybackService.syncBoundedContextCursor(exoPlayer: ExoPlayer, mediaItem: MediaItem?) {
    if (isQueueUndoRestoring(exoPlayer)) return
    val window = boundedContextWindow ?: return
    if (ListenTogether.state.value.inParty) return
    if (mediaItem?.queueTier != QueueTier.CONTEXT) return
    val canonicalIndex = QueueShuffle.getCanonicalIndex(mediaItem) ?: return
    val cycle = mediaItem.contextCycleId
    if (cycle != null) {
        window.commit(QueueWindowEntry(canonicalIndex, cycle))
    } else if (window.currentCanonicalIndex != canonicalIndex) {
        window.jumpTo(canonicalIndex)
    }
}

/** Re-establishes the local bounded projection after PartySync gives up ownership. */
internal fun PlaybackService.rebuildBoundedContextAfterParty() {
    val exoPlayer = player ?: return
    val window = boundedContextWindow ?: return
    val snapshot = boundedContextRegistry.snapshot() ?: return
    if (snapshot.contextToken != boundedContextToken) return
    val anchor = boundedContextAnchor(exoPlayer)
    if (anchor == null || anchor !in snapshot.songs.indices) {
        clearBoundedContext()
        return
    }
    if (window.currentCanonicalIndex != anchor) window.jumpTo(anchor)
    QueueShuffle.setCanonicalContext(
        snapshot.songs.mapIndexed { index, song ->
            val canonical = song.copy(queueEntryId = "context:${snapshot.contextToken}:$index")
            QueueShuffle.withQueueMetadata(
                canonical.toMediaItem(),
                newEntryId = canonical.queueEntryId,
                newCanonicalIndex = index,
                newTier = QueueTier.CONTEXT,
            )
        },
    )
    boundedEditState = BoundedQueueEdits.requestRefresh(boundedEditState)
    if (crossfade?.isTransitioning() != true) applyDeferredBoundedQueueEdit()
}

internal fun PlaybackService.boundedMediaItems(plan: BoundedContextPlan, window: QueueWindow): List<MediaItem> {
    val canonical = plan.canonicalContext
    val history = plan.history.map { song ->
        boundedMediaItem(song, canonical.indexOfFirst { it.contextEntryKey() == song.contextEntryKey() }, window.cycleId)
    }
    val current = boundedMediaItem(plan.current, plan.currentCanonicalIndex, window.cycleId)
    val user = plan.userQueue.map { it.copy(queueEntryId = it.queueEntryId ?: UUID.randomUUID().toString()).toMediaItem() }
    val context = plan.contextUpcoming.map { entry ->
        boundedMediaItem(canonical[entry.canonicalIndex], entry.canonicalIndex, entry.cycleId)
    }
    val autoplay = plan.autoplay.map { it.copy(queueEntryId = it.queueEntryId ?: UUID.randomUUID().toString()).toMediaItem() }
    return history + listOf(current) + user + context + autoplay
}

internal fun PlaybackService.boundedMediaItem(song: Song, canonicalIndex: Int, cycleId: Long): MediaItem {
    val entry = song.copy(
        queueTier = QueueTier.CONTEXT,
        queueEntryId = "window:${UUID.randomUUID()}",
    )
    return QueueShuffle.withQueueMetadata(
        entry.toMediaItem(),
        newEntryId = entry.queueEntryId,
        newCanonicalIndex = canonicalIndex,
        newTier = QueueTier.CONTEXT,
        newContextCycleId = cycleId,
    )
}
