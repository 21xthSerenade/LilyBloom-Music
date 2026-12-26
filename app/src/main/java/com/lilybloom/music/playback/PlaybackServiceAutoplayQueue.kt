package com.lilybloom.music.playback

import kotlinx.coroutines.sync.withLock
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.listentogether.partyQueueIndexOf
import com.lilybloom.music.data.listentogether.partyUpcomingAfter
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.settings.AppSettings
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal fun PlaybackService.toggleAutoplayFromNotification() {
    val party = ListenTogether.state.value
    if (party.controlsLocked) {
        reportPartyLocked()
        return
    }
    val enabled = if (party.inParty) !party.playback.autoplayEnabled else !AppSettings.autoplay.value
    AppSettings.setAutoplay(enabled)
    if (party.inParty) {
        ListenTogether.setAutoplay(enabled)
        refreshCustomLayouts()
        return
    }
    if (enabled) {
        autoplayLoadJob?.cancel()
        autoplayLoadJob = null
        autoplaySeed = null
        loadAutoplayForCurrentTrack()
    } else {
        autoplayLoadJob?.cancel()
        autoplayLoadJob = null
        autoplaySeed = null
        dropAutoplayTracksFromQueue()
        repeatAllStash = emptyList()
        repeatAllStashSeed = null
    }
    refreshCustomLayouts()
}

/** Tops the queue back up to [MAX_QUEUED_AUTOPLAY] AutoPlay-suggested tracks ahead of. */
internal fun PlaybackService.loadAutoplayForCurrentTrack() {
    val exoPlayer = player ?: return
    if (isQueueUndoRestoring(exoPlayer)) return
    val party = ListenTogether.state.value
    if (!autoplayEnabled(party) ||
        exoPlayer.repeatMode == Player.REPEAT_MODE_ALL ||
        (party.inParty && autoplaySupplierId(party) != party.you?.memberId)
    ) {
        return
    }
    if (boundedContextWindow != null && !boundedAutoplayEligible(exoPlayer)) {
        return
    }
    val current = exoPlayer.currentMediaItem?.toSong() ?: return
    if (AppSettings.dontRepeatSuggestions.value) sessionSongHistory += current
    val queuedAutoplay = partyAutoplayWaiting(party, current.videoId)
        ?: (exoPlayer.currentMediaItemIndex + 1 until exoPlayer.mediaItemCount)
            .count { exoPlayer.getMediaItemAt(it).fromAutoplay }
    val needed = MAX_QUEUED_AUTOPLAY - queuedAutoplay
    if (needed <= 0) return
    if (autoplaySeed == current.videoId) return
    autoplaySeed = current.videoId
    autoplayLoadJob = scope.launch {
        var remaining = needed
        var emptyRefreshesRemaining = MAX_AUTOPLAY_EMPTY_REFRESHES
        var seedBack = 0
        while (isActive) {
            val activePlayer = player ?: return@launch
            val activeParty = ListenTogether.state.value
            if (!autoplayEnabled(activeParty) ||
                activePlayer.repeatMode == Player.REPEAT_MODE_ALL ||
                activePlayer.currentMediaItem?.mediaId != current.videoId ||
                (activeParty.inParty && autoplaySupplierId(activeParty) != activeParty.you?.memberId)
            ) {
                return@launch
            }
            val queueSongs = (0 until activePlayer.mediaItemCount)
                .map { activePlayer.getMediaItemAt(it).toSong() } +
                activeParty.queue.items.takeIf { activeParty.inParty }.orEmpty().map { it.toSong() }
            val existing = if (AppSettings.dontRepeatSuggestions.value) {
                queueSongs + sessionSongHistory
            } else {
                queueSongs
            }
            val seedSong = if (seedBack == 0) {
                current
            } else {
                val at = activePlayer.currentMediaItemIndex - seedBack
                if (at >= 0) activePlayer.getMediaItemAt(at).toSong() else current
            }
            val result = loadAutoplayTracks(existing, seedSong, remaining)
            val resolved = result.getOrElse {
                TrackLog.w(
                    "LilyBloom Music",
                    "notification autoplay failed: ${it.message}",
                    about = current.videoId,
                )
                emptyList()
            }
            val latestPlayer = player ?: return@launch
            val latestParty = ListenTogether.state.value
            if (!autoplayEnabled(latestParty) ||
                latestPlayer.repeatMode == Player.REPEAT_MODE_ALL ||
                latestPlayer.currentMediaItem?.mediaId != current.videoId ||
                (latestParty.inParty && autoplaySupplierId(latestParty) != latestParty.you?.memberId)
            ) {
                return@launch
            }
            if (resolved.isNotEmpty()) {
                if (latestParty.inParty) {
                    val landed = topUpPartyAutoplay(current.videoId, resolved)
                    if (!landed) {
                        TrackLog.w(
                            "LilyBloom Music",
                            "party did not take AutoPlay's tracks; releasing the seed to retry",
                            about = current.videoId,
                        )
                        autoplaySeed = null
                        return@launch
                    }
                } else {
                    val queuedNow = (0 until latestPlayer.mediaItemCount)
                        .map { latestPlayer.getMediaItemAt(it).toSong() }
                    val room = MAX_QUEUED_AUTOPLAY -
                        (latestPlayer.currentMediaItemIndex + 1 until latestPlayer.mediaItemCount)
                            .count { latestPlayer.getMediaItemAt(it).fromAutoplay }
                    val fresh = resolved
                        .filterNot { song -> queuedNow.any { QueueBuilder.isSameRecording(it, song) } }
                        .take(room.coerceAtLeast(0))
                    if (fresh.isNotEmpty()) latestPlayer.addMediaItems(fresh.map { it.toMediaItem() })
                }
                if (AppSettings.dontRepeatSuggestions.value) sessionSongHistory += resolved
                return@launch
            }

            // Empty and failed responses used to leave [autoplaySeed] latched to this track,
            // suppressing every later callback and leaving AutoPlay visibly on with no queue.
            // While the current item is genuinely the end of the queue, make a delayed fresh
            val at = latestPlayer.currentMediaItemIndex
            if (at < 0 || at != latestPlayer.mediaItemCount - 1) return@launch
            if (emptyRefreshesRemaining-- > 0) {
                delay(AUTOPLAY_EMPTY_REFRESH_DELAY_MS)
            } else {
                delay(AUTOPLAY_WATCHDOG_MS)
                while (isActive && player?.playWhenReady == false) delay(AUTOPLAY_WATCHDOG_MS)
                seedBack = if (at - (seedBack + 1) >= 0) seedBack + 1 else 0
            }
            remaining = MAX_QUEUED_AUTOPLAY
        }
    }
}

/** How many AutoPlay tracks the party already has waiting after [videoId]. */
internal fun PlaybackService.partyAutoplayWaiting(party: ListenTogether.State, videoId: String): Int? {
    if (!party.inParty) return null
    if (partyQueueIndexOf(party.queue, party.playback, videoId) < 0) return null
    return partyUpcomingAfter(party.queue, party.playback, videoId).count { it.fromAutoplay }
}

/** Sends [suggestions] to the party and waits for them to come back. */
internal suspend fun PlaybackService.topUpPartyAutoplay(currentId: String, suggestions: List<Song>): Boolean =
    partyAutoplayLock.withLock {
        withContext(NonCancellable) {
            val party = ListenTogether.state.value
            val waiting = partyUpcomingAfter(party.queue, party.playback, currentId)
            val waitingIds = waiting.mapTo(HashSet()) { it.videoId }
            val room = MAX_QUEUED_AUTOPLAY - waiting.count { it.fromAutoplay }
            val fresh = suggestions.filterNot { it.videoId in waitingIds }.take(room.coerceAtLeast(0))
            if (fresh.isEmpty()) return@withContext true
            ListenTogether.queueAdd(fresh.map { it.toPartyTrack(0L) })
            val added = fresh.first().videoId
            withTimeoutOrNull(PARTY_QUEUE_ECHO_TIMEOUT_MS) {
                ListenTogether.state.first { state -> state.queue.items.any { it.videoId == added } }
            } != null
        }
    }

/** Re-arms AutoPlay when an external queue edit empties or shrinks its tail. */
internal fun PlaybackService.refreshAutoplayIfQueueEmpty() {
    val exoPlayer = player ?: return
    if (isQueueUndoRestoring(exoPlayer)) return
    val aheadNow = (exoPlayer.currentMediaItemIndex + 1 until exoPlayer.mediaItemCount)
        .count { exoPlayer.getMediaItemAt(it).fromAutoplay }
    val tailShrank = aheadNow < autoplayAheadSeen
    autoplayAheadSeen = aheadNow
    if (!autoplayQueueNeedsRefresh(
            enabled = autoplayEnabled(ListenTogether.state.value),
            repeatAll = exoPlayer.repeatMode == Player.REPEAT_MODE_ALL,
            currentIndex = exoPlayer.currentMediaItemIndex,
            itemCount = exoPlayer.mediaItemCount,
            loadInProgress = autoplayLoadJob?.isActive == true,
        ) && !(tailShrank && aheadNow < MAX_QUEUED_AUTOPLAY &&
            autoplayEnabled(ListenTogether.state.value) &&
            exoPlayer.repeatMode != Player.REPEAT_MODE_ALL &&
            autoplayLoadJob?.isActive != true)
    ) {
        return
    }
    autoplayLoadJob = null
    autoplaySeed = null
    loadAutoplayForCurrentTrack()
}

internal fun PlaybackService.boundedAutoplayEligible(exoPlayer: ExoPlayer): Boolean {
    val window = boundedContextWindow ?: return true
    val snapshot = boundedContextRegistry.snapshot() ?: return false
    if (snapshot.contextToken != boundedContextToken) return false
    boundedContextAnchor(exoPlayer)?.let { anchor ->
        if (window.currentCanonicalIndex != anchor) window.jumpTo(anchor)
    }
    return BoundedQueuePlanner.autoplayEligible(
        window = window,
        continuationState = snapshot.continuationState,
        repeatAll = exoPlayer.repeatMode == Player.REPEAT_MODE_ALL,
    )
}

/** @see autoplayEnabledFor — shared with the player, which draws the toggle. */
internal fun PlaybackService.autoplayEnabled(party: ListenTogether.State): Boolean =
    autoplayEnabledFor(party, AppSettings.autoplay.value)

/** Takes back what AutoPlay queued and hasn't played yet. */
internal fun PlaybackService.dropAutoplayTracksFromQueue(): List<MediaItem> {
    val exoPlayer = player ?: return emptyList()
    val dropped = mutableListOf<MediaItem>()
    for (index in exoPlayer.mediaItemCount - 1 downTo exoPlayer.currentMediaItemIndex + 1) {
        val item = exoPlayer.getMediaItemAt(index)
        if (!item.fromAutoplay) continue
        dropped += item
        exoPlayer.removeMediaItem(index)
    }
    return dropped.reversed()
}

/** Clears the queue's AutoPlay tail for the duration of repeat-all, keeping it to put back. */
internal fun PlaybackService.stashAutoplayTracks() {
    val exoPlayer = player ?: return
    if (repeatAllStash.isNotEmpty()) return
    val dropped = dropAutoplayTracksFromQueue()
    if (dropped.isEmpty()) return
    repeatAllStash = dropped
    repeatAllStashSeed = exoPlayer.currentMediaItem?.mediaId
}

/** Puts the stashed AutoPlay tracks back when repeat-all ends. */
internal fun PlaybackService.restoreAutoplayTracks() {
    val exoPlayer = player ?: return
    val stashed = repeatAllStash
    val seed = repeatAllStashSeed
    repeatAllStash = emptyList()
    repeatAllStashSeed = null
    autoplayLoadJob?.cancel()
    autoplayLoadJob = null
    autoplaySeed = null
    if (stashed.isEmpty() || !autoplayEnabled(ListenTogether.state.value)) return
    if (exoPlayer.currentMediaItem?.mediaId != seed) return
    val present = (0 until exoPlayer.mediaItemCount)
        .mapTo(mutableSetOf()) { exoPlayer.getMediaItemAt(it).mediaId }
    val restored = stashed.filter { it.mediaId !in present }
    if (restored.isEmpty()) return
    exoPlayer.addMediaItems(restored)
}
