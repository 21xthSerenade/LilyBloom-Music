package com.lilybloom.music.playback

import android.os.SystemClock
import androidx.media3.common.Player
import com.lilybloom.music.data.DebugLog as Log
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.listentogether.PartyTrack
import com.lilybloom.music.data.listentogether.partyQueueIndexOf
import com.lilybloom.music.data.model.QueueTier
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.sources.TrackMatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import com.lilybloom.music.playback.PartySync.Companion.TAG
import com.lilybloom.music.playback.PartySync.Companion.END_EPSILON_MS
import com.lilybloom.music.playback.PartySync.Companion.SEEK_END_GUARD_MS
import com.lilybloom.music.playback.PartySync.Companion.FLIP_FLOP_WINDOW_MS
import com.lilybloom.music.playback.PartySync.Companion.DRIFT_LIMIT_MS
import com.lilybloom.music.playback.PartySync.Companion.DRIFT_STRIKES
import com.lilybloom.music.playback.PartySync.Companion.DRIFT_COOLDOWN_MS
import com.lilybloom.music.playback.PartySync.Companion.PAUSED_TOLERANCE_MS
import com.lilybloom.music.playback.PartySync.Companion.ALIGN_TOLERANCE_MS
import com.lilybloom.music.playback.PartySync.Companion.SEEK_REPORT_FLOOR_MS
import com.lilybloom.music.playback.PartySync.Companion.MAX_PARTY_UPCOMING_QUEUE

/** Reconciling this player with the party, and publishing local changes back to it. */
internal fun PartySync.reconcile() {
    val party = ListenTogether.state.value
    if (!party.inParty) {
        loadingVideoId = null
        focusLost = false
        rejoining = false
        deferredPlayPending = false
        locallyPaused = false
        lastAnchorMs = 0L
        lastPositionMs = 0L
        lastTrackId = null
        lastIsPlaying = false
        return
    }
    clearLocalPauseIfFreed(party)
    if (SystemClock.elapsedRealtime() < reconcileQuietUntilMs) return
    if (focusLost) return
    val target = party.playback
    // An empty room stays empty: the local player's song is never
    // seeded into it. Music starts only from the room queue.
    val track = target.track ?: return
    val exo = player() ?: return

    // The party is the only repeat authority. The local player's persisted
    // repeat mode must never loop or wrap a party track on its own: party
    // repeat one/all are performed by advancing the party at the end, so
    // every member moves together and repeat off really means off.
    if (exo.repeatMode != Player.REPEAT_MODE_OFF) {
        exo.repeatMode = Player.REPEAT_MODE_OFF
    }

    // Suppressed, not stopped: a notification chime or a short clip holds the audio for a
    // moment and hands it straight back, with `playWhenReady` never going false.
    if (exo.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE) return

    if (exo.currentMediaItem?.toSong()?.isDeviceFile() == true) return

    if (exo.currentMediaItem?.mediaId != track.videoId) {
        // Local player already rolled into the next queue track at the end
        // of the party track: publish that instead of reloading the old
        // track at its end, which looped the ending.
        val localId = exo.currentMediaItem?.mediaId
        val partyIndex = partyQueueIndexOf(party.queue, party.playback, track.videoId)
        val nextTrack = party.queue.items.getOrNull(partyIndex + 1)
        val duration = track.durationMs ?: 0L
        val partyPos = ListenTogether.partyPositionMs() ?: 0L
        val atEnd = duration > 0L && partyPos >= duration - 2_000L
        if (nextTrack != null && localId == nextTrack.videoId && atEnd) {
            // Rolled into the next track at the end. A locked member keeps
            // playing it locally and waits for the host to advance the
            // party; reloading the finished track at its clamped end is
            // what replayed the ending. The driver publishes the advance.
            if (!party.controlsLocked && claimEndAdvance(target.seq)) {
                ListenTogether.setTrack(nextTrack, exo.currentPosition.coerceAtLeast(0L), true)
            }
            return
        }
        load(party)
        return
    }
    // End of track with nowhere local to roll to. The driver advances the
    // party (next, repeat-all wrap, or repeat-one restart performed as a
    // party setTrack so members restart together); repeat off at the last
    // track pauses the party. A locked member just stops locally and
    // waits for the host instead of seeking back to the clamped end.
    val localDuration = exo.duration.takeIf { it > 0L } ?: track.durationMs ?: 0L
    val atLocalEnd = exo.playbackState == Player.STATE_ENDED ||
        (localDuration > 0L && exo.currentPosition >= localDuration - END_EPSILON_MS &&
            (ListenTogether.partyPositionMs() ?: 0L) >= localDuration - END_EPSILON_MS)
    if (target.isPlaying && atLocalEnd) {
        if (party.controlsLocked) {
            if (exo.playWhenReady) exo.pause()
            return
        }
        if (claimEndAdvance(target.seq)) {
            val partyIndex = partyQueueIndexOf(party.queue, party.playback, track.videoId)
            val nextTrack = party.queue.items.getOrNull(partyIndex + 1)
                ?: if (target.repeatMode == "all") party.queue.items.firstOrNull() else null
            if (nextTrack != null && target.repeatMode != "one") {
                ListenTogether.setTrack(nextTrack, 0L, true)
            } else if (target.repeatMode == "one") {
                ListenTogether.setTrack(track, 0L, true)
            } else {
                ListenTogether.pause()
            }
        }
        return
    }
    loadingVideoId = null
    reconcileQueue(party, exo)

    if (locallyPaused) {
        deferredPlayPending = false
        return
    }

    if (!target.isPlaying) {
        deferredPlayPending = false
        if (exo.playWhenReady) exo.pause()
        if (abs(exo.currentPosition - target.positionMs) > PAUSED_TOLERANCE_MS) {
            exo.seekTo(target.positionMs)
        }
        return
    }

    if (!party.clockSynced) return

    val want = ListenTogether.partyPositionMs()
    if (!exo.playWhenReady) {
        val wait = ListenTogether.msUntilStart()
        if (wait > 0) {
            startJob?.cancel()
            startJob = scope.launch {
                delay(wait)
                reconcile()
            }
            return
        }
        // Party playhead clamped at the end and this device already there:
        // playing again would replay the tail. Wait for the advance.
        val endDuration = track.durationMs ?: exo.duration.takeIf { it > 0L } ?: 0L
        if (want != null && endDuration > 0L && want >= endDuration - END_EPSILON_MS &&
            exo.currentPosition >= endDuration - END_EPSILON_MS
        ) {
            return
        }
        if (want != null) exo.seekTo(safeSeekTarget(want, endDuration))
        deferredPlayPending = false
        startJob?.cancel()
        exo.play()
        alignedSeq = target.seq
        return
    }

    deferredPlayPending = false

    if (want == null) return

    if (exo.playbackState != Player.STATE_READY) {
        driftStrikes = 0
        return
    }

    val drift = exo.currentPosition - want
    if (target.seq != alignedSeq) {
        val isPlaybackAnchorChanged = lastAnchorMs != target.anchorMs ||
            lastPositionMs != target.positionMs ||
            lastTrackId != track.videoId ||
            lastIsPlaying != target.isPlaying

        alignedSeq = target.seq
        lastAnchorMs = target.anchorMs
        lastPositionMs = target.positionMs
        lastTrackId = track.videoId
        lastIsPlaying = target.isPlaying

        if (isPlaybackAnchorChanged && abs(drift) > ALIGN_TOLERANCE_MS) {
            // A stale anchor or clock jump can put want at the clamped
            // end; seeking there ends the track and cascades advances.
            val seekDuration = track.durationMs ?: exo.duration.takeIf { it > 0L } ?: 0L
            if (seekDuration > 0L && want >= seekDuration - END_EPSILON_MS &&
                exo.currentPosition < seekDuration - SEEK_END_GUARD_MS
            ) {
                return
            }
            Log.i(TAG, "aligning ${drift}ms onto party control ${target.seq}")
            exo.seekTo(safeSeekTarget(want, seekDuration))
            return
        }
    }
    if (abs(drift) <= DRIFT_LIMIT_MS) {
        driftStrikes = 0
        return
    }
    val now = SystemClock.elapsedRealtime()
    if (now < driftCooldownUntilMs) return
    if (++driftStrikes < DRIFT_STRIKES) return
    val seekDuration = track.durationMs ?: exo.duration.takeIf { it > 0L } ?: 0L
    if (seekDuration > 0L && want >= seekDuration - END_EPSILON_MS &&
        exo.currentPosition < seekDuration - SEEK_END_GUARD_MS
    ) {
        driftStrikes = 0
        return
    }
    Log.i(TAG, "correcting ${drift}ms of drift against the party")
    driftStrikes = 0
    driftCooldownUntilMs = now + DRIFT_COOLDOWN_MS
    exo.seekTo(safeSeekTarget(want, seekDuration))
}

/** Puts the party's running order on this player and starts at its position. */
internal fun PartySync.load(party: ListenTogether.State) {
    val track = party.playback.track ?: return
    if (loadingVideoId == track.videoId) return
    loadingVideoId = track.videoId

    scope.launch {
        val partyQueue = party.queue.items
        val index = partyQueueIndexOf(party.queue, party.playback, track.videoId)
        val queue = if (index >= 0) partyQueue else listOf(track)
        val startIndex = if (index >= 0) index else 0
        val items = withContext(Dispatchers.Default) { queue.map { it.toSong().toMediaItem() } }
        val exo = player()
        if (exo == null) {
            loadingVideoId = null
            return@launch
        }
        val rawStartAt = ListenTogether.partyPositionMs() ?: party.playback.positionMs
        val startAt = safeSeekTarget(rawStartAt, track.durationMs ?: 0L)
        exo.setMediaItems(items, startIndex, startAt)
        exo.prepare()
        if (party.playback.isPlaying &&
            party.clockSynced &&
            ListenTogether.msUntilStart() <= 0L
        ) {
            exo.play()
        }
        reconcile()
    }
}

internal fun PartySync.publish() {
    val party = ListenTogether.state.value
    if (!party.inParty) return
    if (rejoining) {
        rejoining = false
        reconcileQuietUntilMs = 0L
        return
    }
    val exo = player() ?: return
    val song = exo.currentMediaItem?.toSong() ?: return
    if (song.isDeviceFile()) return
    val track = song.toPartyTrack(exo.duration)
    val position = exo.currentPosition.coerceAtLeast(0L)
    val wantsPlaying = deferredPlayPending || exo.playWhenReady
    val basePlayback = party.playback.seq
    val baseQueue = party.queue.seq
    var playbackControls = 0
    var queueControls = 0

    val rawLocalItems = (0 until exo.mediaItemCount)
        .map { exo.getMediaItemAt(it) }
        .filterNot { it.mediaId.startsWith("content://") || it.mediaId.startsWith("file://") }

    val rawTrackIndex = rawLocalItems.indexOfFirst { it.mediaId == track.videoId }
    val localItems = if (rawTrackIndex >= 0) {
        val pastAndCurrent = rawLocalItems.subList(0, rawTrackIndex + 1)
        val upcoming = rawLocalItems.subList(rawTrackIndex + 1, rawLocalItems.size)
            .filter { it.queueTier != QueueTier.CONTEXT && it.queueTier != QueueTier.AUTOPLAY && !it.fromAutoplay }
        pastAndCurrent + upcoming
    } else {
        rawLocalItems.filter { it.queueTier != QueueTier.CONTEXT && it.queueTier != QueueTier.AUTOPLAY && !it.fromAutoplay }
    }

    val localIds = localItems.map { it.mediaId }
    val trackIndex = localIds.indexOf(track.videoId)
    val clampedIds = if (trackIndex >= 0) {
        val upcomingEnd = (trackIndex + 1 + MAX_PARTY_UPCOMING_QUEUE).coerceAtMost(localIds.size)
        localIds.subList(0, upcomingEnd)
    } else {
        localIds.take(1 + MAX_PARTY_UPCOMING_QUEUE)
    }
    val localSignatures = clampedIds.indices.map { clampedIds[it] to localItems[it].fromAutoplay }

    val partyIndex = partyQueueIndexOf(party.queue, party.playback, party.playback.track?.videoId)
    val upcomingPartyTracks = if (partyIndex >= 0) {
        party.queue.items.drop(partyIndex + 1)
    } else {
        emptyList()
    }

    val partyIds = party.queue.items.map(PartyTrack::videoId)
    val partySignatures = party.queue.items.map { it.videoId to it.fromAutoplay }
    if (party.playback.track?.videoId != track.videoId && clampedIds.size == 1 && upcomingPartyTracks.isNotEmpty()) {
        val toPreserve = upcomingPartyTracks
            .filterNot { it.fromAutoplay }
            .take(MAX_PARTY_UPCOMING_QUEUE)
        if (exo.mediaItemCount == 1 && toPreserve.isNotEmpty()) {
            exo.addMediaItems(toPreserve.map { it.toSong().toMediaItem() })
        }
        val queue = listOf(track) + toPreserve
        ListenTogether.setQueue(queue, 0)
        queueControls++
    } else if (localSignatures != partySignatures) {
        val singleMove = if (partyIds.size == clampedIds.size && trackIndex >= 0 && trackIndex < partyIds.size && partyIds[trackIndex] == clampedIds[trackIndex]) {
            detectSingleMove(partyIds, clampedIds)?.takeIf { move ->
                val movedSignatures = partySignatures.toMutableList()
                movedSignatures.add(move.toIndex, movedSignatures.removeAt(move.fromIndex))
                movedSignatures == localSignatures
            }
        } else {
            null
        }

        if (singleMove != null && singleMove.fromIndex > trackIndex && singleMove.toIndex > trackIndex) {
            ListenTogether.queueMove(singleMove.fromIndex, singleMove.toIndex, singleMove.videoId)
            queueControls++
        } else {
            val countToTake = clampedIds.size
            val queue = (0 until countToTake)
                .map { localItems[it].toSong() }
                .filterNot(Song::isDeviceFile)
                .map { it.toPartyTrack(0L) }
            ListenTogether.setQueue(queue, trackIndex)
            queueControls++
        }
    }

    when {
        party.playback.track?.videoId != track.videoId -> {
            val nowMs = SystemClock.elapsedRealtime()
            val flipFlop = !lastIntentUserInitiated &&
                lastPublishedTrackId == track.videoId &&
                nowMs - lastPublishedTrackAtMs < FLIP_FLOP_WINDOW_MS
            if (flipFlop) {
                // Automatic transition bouncing back to a track this
                // device just published: a loop, not a user skip. Drop
                // the publish and let reconcile pull us to the party.
                Log.w(TAG, "suppressing automatic setTrack flip-flop to ${track.videoId}")
                reconcileQuietUntilMs = 0L
            } else {
                lastPublishedTrackId = track.videoId
                lastPublishedTrackAtMs = nowMs
                ListenTogether.setTrack(track, position, wantsPlaying)
                playbackControls++
            }
        }
        party.playback.isPlaying != wantsPlaying -> {
            if (wantsPlaying) ListenTogether.play(position) else ListenTogether.pause(position)
            playbackControls++
        }
        else -> {
            val partyPosition = ListenTogether.partyPositionMs()
            val seekDuration = exo.duration.takeIf { it > 0L } ?: track.durationMs ?: 0L
            val nearEnd = seekDuration > 0L && position >= seekDuration - SEEK_END_GUARD_MS
            if (!nearEnd &&
                (partyPosition == null || abs(position - partyPosition) > SEEK_REPORT_FLOOR_MS)
            ) {
                ListenTogether.seek(position)
                playbackControls++
            }
        }
    }

    awaitPlaybackSeq = basePlayback + playbackControls
    awaitQueueSeq = baseQueue + queueControls
    if (playbackControls == 0 && queueControls == 0) reconcileQuietUntilMs = 0L
}

internal fun PartySync.onEnteredParty() {
    val exo = player() ?: return
    Log.i(TAG, "entered party, stashing personal queue")
    PartyPersonalQueueStash.stashFromPlayer(exo)
    // The room starts empty; personal playback does not follow in.
    if (ListenTogether.state.value.playback.track == null) exo.pause()
}

internal fun PartySync.onLeftParty() {
    Log.i(TAG, "left party, restoring personal queue if stashed")
    // Party forced local repeat off; hand the personal setting back.
    player()?.repeatMode = AppSettings.repeatMode.value
    endedSeq = -1L
    loadingVideoId = null
    focusLost = false
    rejoining = false
    val stashed = PartyPersonalQueueStash.load()
    if (stashed != null) {
        val exo = player() ?: return
        val items = stashed.songs.map { it.toMediaItem() }
        exo.setMediaItems(items, stashed.index, stashed.positionMs)
        exo.prepare()
        if (stashed.wasPlaying) {
            exo.play()
        } else {
            exo.pause()
        }
        PartyPersonalQueueStash.clear()
    }
}
