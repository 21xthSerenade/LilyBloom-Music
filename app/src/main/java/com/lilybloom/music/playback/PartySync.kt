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

/** Makes the player obey the party, and the party obey this player. */
class PartySync(
    private val scope: CoroutineScope,
    /** Read fresh every time: the service swaps players at a crossfade. */
    private val player: () -> Player?,
) {

    private val jobs = mutableListOf<Job>()
    private var publishJob: Job? = null
    private var startJob: Job? = null

    /** Until when [reconcile] should keep its hands off. */
    private var reconcileQuietUntilMs = 0L

    /** The party seq at which this device's own controls will have all landed. */
    private var awaitPlaybackSeq = Long.MAX_VALUE
    private var awaitQueueSeq = Long.MAX_VALUE

    /** Tracks last seen playback anchor properties to differentiate playback controls from. */
    private var lastAnchorMs = 0L
    private var lastPositionMs = 0L
    private var lastTrackId: String? = null
    private var lastIsPlaying = false

    /** Guards against re-issuing a load for a track already being loaded. */
    private var loadingVideoId: String? = null

    /** The last party control this device has put itself exactly on. */
    private var alignedSeq = -1L

    /** A resume this device has accepted but not yet performed. */
    private var deferredPlayPending: Boolean
        get() = ListenTogether.awaitingStart.value
        set(value) = ListenTogether.setAwaitingStart(value)

    /** This device has been silenced by something its user did not ask for. */
    @Volatile
    private var focusLost = false

    /** The user has asked to come back after [focusLost]. */
    @Volatile
    private var rejoining = false

    /** Consecutive over-limit readings. */
    private var driftStrikes = 0

    /** When the player may next be seeked for drift, having just been. */
    private var driftCooldownUntilMs = 0L

    private var lastPartyCode: String? = null

    /** Party seq whose end this device last tried to advance past, and when. */
    private var endedSeq = -1L
    private var endedAttemptAtMs = 0L

    /** True once per retry window, so a lost advance is retried instead of latched. */
    private fun claimEndAdvance(seq: Long): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (endedSeq == seq && now - endedAttemptAtMs < END_ADVANCE_RETRY_MS) return false
        // Cascade breaker: genuine tracks do not end seconds apart. A second
        // automatic advance inside the window waits instead of skipping
        // through the queue; the retry window lets it through afterwards.
        if (endedSeq != seq && now - lastEndAdvanceAtMs < END_ADVANCE_MIN_GAP_MS) return false
        endedSeq = seq
        endedAttemptAtMs = now
        lastEndAdvanceAtMs = now
        return true
    }

    /** A reconcile seek target, kept out of the final moments of the track. */
    private fun safeSeekTarget(want: Long, durationMs: Long): Long =
        if (durationMs > SEEK_END_GUARD_MS) {
            want.coerceAtMost(durationMs - SEEK_END_GUARD_MS)
        } else {
            want
        }

    /** The local player reached the end: check now instead of on the next tick. */
    fun onTrackEnded() {
        if (!ListenTogether.state.value.inParty) return
        reconcileQuietUntilMs = 0L
        reconcile()
    }

    fun start() {
        jobs += scope.launch {
            ListenTogether.state
                .map { ReconcileKey(it.playback.seq, it.queue.seq, it.code, it.clockSynced) }
                .distinctUntilChanged()
                .collect { key ->
                    if (key.code != lastPartyCode) {
                        val wasInParty = lastPartyCode != null
                        val nowInParty = key.code != null
                        lastPartyCode = key.code
                        if (!wasInParty && nowInParty) {
                            onEnteredParty()
                        } else if (wasInParty && !nowInParty) {
                            onLeftParty()
                        }
                    }
                    if (key.seq >= awaitPlaybackSeq && key.queueSeq >= awaitQueueSeq) {
                        reconcileQuietUntilMs = 0L
                    }
                    reconcile()
                }
        }
        jobs += scope.launch {
            while (true) {
                delay(TICK_MS)
                if (ListenTogether.state.value.inParty) ListenTogether.ensureConnected()
                player()?.let { exo ->
                    ListenTogether.reportLocalTrackDuration(
                        exo.currentMediaItem?.mediaId,
                        exo.duration.takeIf { it > 0L } ?: 0L,
                    )
                }
                reconcile()
            }
        }
    }

    fun stop() {
        jobs.forEach(Job::cancel)
        jobs.clear()
        publishJob?.cancel()
        startJob?.cancel()
    }

    /** Whether the pending publish came from the user, not an automatic transition. */
    private var lastIntentUserInitiated = true

    /** Last automatic end-of-track advance, for the cascade breaker below. */
    private var lastEndAdvanceAtMs = 0L

    /** Last track this device published, and when, for the flip-flop breaker. */
    private var lastPublishedTrackId: String? = null
    private var lastPublishedTrackAtMs = 0L

    /**
     * Something did something to playback on this device. Automatic media
     * transitions pass [userInitiated] false so a reconcile/publish loop
     * cannot impersonate the user tapping through the queue.
     */
    fun onLocalIntent(userInitiated: Boolean = true) {
        lastIntentUserInitiated = userInitiated
        val party = ListenTogether.state.value
        if (!party.inParty) return
        if (party.controlsLocked) return
        if (focusLost) {
            Log.i(TAG, "rejoining the party after losing the audio")
            focusLost = false
            rejoining = true
        }
        reconcileQuietUntilMs = SystemClock.elapsedRealtime() + INTENT_QUIET_MS
        awaitPlaybackSeq = Long.MAX_VALUE
        awaitQueueSeq = Long.MAX_VALUE
        if (queueDragActive) {
            queueDragDirty = true
            publishJob?.cancel()
            return
        }
        publishJob?.cancel()
        publishJob = scope.launch {
            delay(PUBLISH_DEBOUNCE_MS)
            publish()
        }
    }

    /** A queue row started dragging in the UI. */
    private var queueDragActive = false

    /** Whether a move landed while [queueDragActive] was true, awaiting [endQueueDrag]. */
    private var queueDragDirty = false

    fun beginQueueDrag() {
        queueDragActive = true
    }

    /** The row was dropped (or the drag cancelled). */
    fun endQueueDrag() {
        queueDragActive = false
        if (queueDragDirty) {
            queueDragDirty = false
            onLocalIntent()
        }
    }

    /** The player's `playWhenReady` moved, and why. */
    fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        if (playWhenReady) {
            focusLost = false
            return
        }
        if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS &&
            ListenTogether.state.value.inParty
        ) {
            Log.i(TAG, "another app took the audio; dropping out of the party until asked back")
            focusLost = true
            deferredPlayPending = false
            startJob?.cancel()
        }
    }

    /** A listener in a locked party has paused their own device. */
    private var locallyPaused = false

    /** Play or pause for a listener whose party is locked to its host. */
    fun onLockedTransport(playing: Boolean): Boolean {
        val party = ListenTogether.state.value
        if (!party.controlsLocked) return false
        val exo = player() ?: return false
        if (playing) {
            locallyPaused = false
            if (!party.playback.isPlaying) return true
            ListenTogether.partyPositionMs()
                ?.takeIf { party.clockSynced }
                ?.let(exo::seekTo)
            exo.play()
        } else {
            locallyPaused = true
            exo.pause()
        }
        return true
    }

    /** Drops a local pause that has stopped meaning anything. */
    private fun clearLocalPauseIfFreed(party: ListenTogether.State) {
        if (!locallyPaused) return
        if (!party.controlsLocked) locallyPaused = false
    }

    /** Whether a `play()` from this device should be held back for the party. */
    fun shouldDeferPlay(): Boolean {
        val party = ListenTogether.state.value
        if (!party.inParty || party.connection != ListenTogether.Connection.LIVE) return false
        if (!party.clockSynced) return false
        if (player()?.playWhenReady == true) return false
        deferredPlayPending = true
        deferredPlayFallback()
        return true
    }

    /** The press must do something even if the party cannot answer. */
    private fun deferredPlayFallback() {
        startJob?.cancel()
        startJob = scope.launch {
            delay(DEFERRED_PLAY_TIMEOUT_MS)
            if (!deferredPlayPending) return@launch
            deferredPlayPending = false
            val exo = player() ?: return@launch
            if (!exo.playWhenReady) {
                Log.w(TAG, "party never acknowledged the resume; starting locally")
                exo.play()
            }
        }
    }

    private fun reconcile() {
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
        val track = target.track ?: run {
            seedEmptyParty(party)
            return
        }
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
    private fun load(party: ListenTogether.State) {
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

    private fun publish() {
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

    /** Hands a party with nothing in it the music this device is already playing. */
    private fun seedEmptyParty(party: ListenTogether.State) {
        if (party.connection != ListenTogether.Connection.LIVE) return
        if (party.you?.isHost != true) return
        val exo = player() ?: return
        val song = exo.currentMediaItem?.toSong() ?: return
        if (song.isDeviceFile()) return
        Log.i(TAG, "seeding the new party with what this device is already playing")
        val currentIndex = exo.currentMediaItemIndex
        if (currentIndex >= 0 && currentIndex + 1 < exo.mediaItemCount) {
            val toKeep = (currentIndex + 1 until exo.mediaItemCount)
                .map { exo.getMediaItemAt(it) }
                .filter { it.queueTier != QueueTier.CONTEXT && it.queueTier != QueueTier.AUTOPLAY && !it.fromAutoplay }
            if (toKeep.size != exo.mediaItemCount - (currentIndex + 1)) {
                exo.replaceMediaItems(currentIndex + 1, exo.mediaItemCount, toKeep)
            }
        }
        publish()
    }

    private fun onEnteredParty() {
        val exo = player() ?: return
        Log.i(TAG, "entered party, stashing personal queue")
        PartyPersonalQueueStash.stashFromPlayer(exo)
    }

    private fun onLeftParty() {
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

    private fun reconcileQueue(party: ListenTogether.State, exo: Player) {
        val partyQueue = party.queue.items
        if (partyQueue.isEmpty()) return

        val currentIndex = exo.currentMediaItemIndex
        val currentMediaId = exo.currentMediaItem?.mediaId ?: return
        val partyIndex = partyQueueIndexOf(party.queue, party.playback, currentMediaId)
        if (partyIndex < 0) return

        val desiredUpcoming = partyQueue.subList(partyIndex + 1, partyQueue.size).take(MAX_PARTY_UPCOMING_QUEUE)
        val desiredUpcomingIds = desiredUpcoming.map { it.videoId }

        val localUpcomingIds = (currentIndex + 1 until exo.mediaItemCount).map {
            exo.getMediaItemAt(it).mediaId
        }

        if (localUpcomingIds != desiredUpcomingIds) {
            if (desiredUpcomingIds.startsWith(localUpcomingIds)) {
                exo.addMediaItems(desiredUpcoming.drop(localUpcomingIds.size).map { it.toSong().toMediaItem() })
            } else if (localUpcomingIds.startsWith(desiredUpcomingIds)) {
                exo.removeMediaItems(currentIndex + 1 + desiredUpcomingIds.size, exo.mediaItemCount)
            } else {
                val singleMove = if (localUpcomingIds.size == desiredUpcomingIds.size) {
                    detectSingleMove(localUpcomingIds, desiredUpcomingIds)
                } else {
                    null
                }

                if (singleMove != null) {
                    exo.moveMediaItem(
                        currentIndex + 1 + singleMove.fromIndex,
                        currentIndex + 1 + singleMove.toIndex,
                    )
                } else {
                    exo.replaceMediaItems(
                        currentIndex + 1,
                        exo.mediaItemCount,
                        desiredUpcoming.map { it.toSong().toMediaItem() },
                    )
                }
            }
        }

        desiredUpcoming.forEachIndexed { index, track ->
            val localIndex = currentIndex + 1 + index
            val item = exo.getMediaItemAt(localIndex)
            val tier = if (track.fromAutoplay) QueueTier.AUTOPLAY else QueueTier.USER_QUEUE
            if (item.queueTier != tier) {
                exo.replaceMediaItems(
                    localIndex,
                    localIndex + 1,
                    listOf(QueueShuffle.withQueueMetadata(item, newTier = tier)),
                )
            }
        }
    }

    private fun <T> List<T>.startsWith(prefix: List<T>): Boolean =
        size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }

    /** The fields of the party that a reconcile actually turns on. */
    private data class ReconcileKey(
        val seq: Long,
        val queueSeq: Long,
        val code: String?,
        val clockSynced: Boolean,
    )

    private companion object {
        const val TAG = "PartySync"

        /** How often the playhead is checked against the party's. */
        const val TICK_MS = 700L

        /** How close to the duration counts as the end of the track. */
        const val END_EPSILON_MS = 750L

        /** A lost end-of-track advance may be retried after this long. */
        const val END_ADVANCE_RETRY_MS = 3_000L

        /** Automatic end-of-track advances closer together than this wait. */
        const val END_ADVANCE_MIN_GAP_MS = 8_000L

        /** Reconcile never seeks into this final stretch of a track. */
        const val SEEK_END_GUARD_MS = 1_500L

        /** Automatic setTrack back to a just-published track inside this is a loop. */
        const val FLIP_FLOP_WINDOW_MS = 15_000L

        /** How far out of step is worth an audible seek. */
        const val DRIFT_LIMIT_MS = 1_200L

        /** Readings in a row above the limit before a correction is made. */
        const val DRIFT_STRIKES = 2

        /** How long the player is left alone after a corrective seek. */
        const val DRIFT_COOLDOWN_MS = 6_000L

        /** While paused there is nothing to hear, so the playhead can be exact. */
        const val PAUSED_TOLERANCE_MS = 400L

        /** How exactly a device lands on a control. */
        const val ALIGN_TOLERANCE_MS = 120L

        /** Below this, a difference from the party's playhead is not a seek anybody performed. */
        const val SEEK_REPORT_FLOOR_MS = 1_000L

        /** How long a deferred resume waits for the party before giving up on it. */
        const val DEFERRED_PLAY_TIMEOUT_MS = 1_800L

        /** Long enough to coalesce the burst one tap makes. */
        const val PUBLISH_DEBOUNCE_MS = 120L

        /** How long a local action is protected from being reconciled away. */
        const val INTENT_QUIET_MS = 4_500L

        /** Maximum upcoming tracks in a party queue excluding the currently playing one. */
        const val MAX_PARTY_UPCOMING_QUEUE = 25

        /** The server's own ceiling; publishing more would only be truncated. */
        const val MAX_PUBLISHED_QUEUE = 1 + MAX_PARTY_UPCOMING_QUEUE
    }
}

/** What the party needs to know about a track: enough to name it and show it. */
/** Whether this is a file on the device rather than a track from a catalogue. */
private fun Song.isDeviceFile(): Boolean =
    videoId.startsWith("content://") || videoId.startsWith("file://")

internal fun Song.toPartyTrack(playerDurationMs: Long): PartyTrack = PartyTrack(
    videoId = videoId,
    title = title,
    artist = artist,
    thumbnailUrl = thumbnailUrl,
    durationMs = playerDurationMs.takeIf { it > 0L }
        ?: TrackMatcher.secondsOf(durationText)?.let { it * 1000L },
    fromAutoplay = fromAutoplay,
)

internal fun PartyTrack.toSong(): Song = Song(
    videoId = videoId,
    title = title,
    artist = artist,
    thumbnailUrl = thumbnailUrl,
    durationText = durationMs?.let { ms ->
        val total = ms / 1000
        "%d:%02d".format(total / 60, total % 60)
    },
    queueTier = if (fromAutoplay) QueueTier.AUTOPLAY else QueueTier.USER_QUEUE,
)

internal data class QueueMoveDelta(
    val fromIndex: Int,
    val toIndex: Int,
    val videoId: String,
)

/** Detects if [newList] is the result of moving exactly one item in [oldList]. */
internal fun detectSingleMove(
    oldList: List<String>,
    newList: List<String>,
    baseOffset: Int = 0,
): QueueMoveDelta? {
    if (oldList.size != newList.size || oldList == newList || oldList.isEmpty()) return null
    if (oldList.groupingBy { it }.eachCount() != newList.groupingBy { it }.eachCount()) return null

    for (from in oldList.indices) {
        val item = oldList[from]
        val withoutItem = oldList.toMutableList().apply { removeAt(from) }
        for (to in oldList.indices) {
            if (from == to) continue
            val simulated = withoutItem.toMutableList().apply { add(to, item) }
            if (simulated == newList) {
                return QueueMoveDelta(
                    fromIndex = baseOffset + from,
                    toIndex = baseOffset + to,
                    videoId = item,
                )
            }
        }
    }
    return null
}
