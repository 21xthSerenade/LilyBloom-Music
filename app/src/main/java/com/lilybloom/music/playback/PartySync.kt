package com.lilybloom.music.playback

import android.os.SystemClock
import androidx.media3.common.Player
import com.lilybloom.music.data.DebugLog as Log
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.listentogether.PartyTrack
import com.lilybloom.music.data.listentogether.partyQueueIndexOf
import com.lilybloom.music.data.model.QueueTier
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

    /** Until when [reconcile] should keep its hands off. Set when this device's user does
     * something. */
    private var reconcileQuietUntilMs = 0L

    /** The party seq at which this device's own controls will have all landed. Not "the seq before
     * I published": choosing a track publishes *two* controls, a queue and a track, and the party
     * is in a torn state between them — new queue, old track. */
    private var awaitPlaybackSeq = Long.MAX_VALUE
    private var awaitQueueSeq = Long.MAX_VALUE

    /** Tracks last seen playback anchor properties to differentiate playback controls from queue updates. */
    private var lastAnchorMs = 0L
    private var lastPositionMs = 0L
    private var lastTrackId: String? = null
    private var lastIsPlaying = false

    /** Guards against re-issuing a load for a track already being loaded. */
    private var loadingVideoId: String? = null

    /** The last party control this device has put itself exactly on. A control is a discontinuity —
     * everybody is meant to land on the same instant, precisely — whereas the time between
     * controls is a slow drift worth tolerating. */
    private var alignedSeq = -1L

    /** A resume this device has accepted but not yet performed. Deferring the local `play()` hides
     * the user's intent from the player: [publish] reads `playWhenReady`, which is still false,
     * and would report "same track, still paused". */
    private var deferredPlayPending: Boolean
        get() = ListenTogether.awaitingStart.value
        set(value) = ListenTogether.setAwaitingStart(value)

    /** This device has been silenced by something its user did not ask for. Set when the player
     * gives up audio focus permanently, which is what another app starting playback looks like
     * from here. */
    @Volatile
    private var focusLost = false

    /** The user has asked to come back after [focusLost], and this device is behind by however long
     * it was away. */
    @Volatile
    private var rejoining = false

    /** Consecutive over-limit readings. See the drift branch of [reconcile]. */
    private var driftStrikes = 0

    /** When the player may next be seeked for drift, having just been. */
    private var driftCooldownUntilMs = 0L

    private var lastPartyCode: String? = null

    fun start() {
        jobs += scope.launch {
            ListenTogether.state
                // A new state, or leaving/joining. Not every field: this exists
                // to react promptly to a control, and the round-trip counter
                // changing is not one.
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
                    // Every control this device sent has come back around, so
                    // the party now describes the world the user made — or
                    // somebody else has moved it on past ours, which is equally
                    // a reason to stop holding reconcile off.
                    if (key.seq >= awaitPlaybackSeq && key.queueSeq >= awaitQueueSeq) {
                        reconcileQuietUntilMs = 0L
                    }
                    reconcile()
                }
        }
        jobs += scope.launch {
            while (true) {
                delay(TICK_MS)
                // The screen is the only thing that opens this socket otherwise, and a party
                // outlives the screen.
                if (ListenTogether.state.value.inParty) ListenTogether.ensureConnected()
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

    /** The user did something to playback on this device — or the queue moved on by itself, which
     * is the same thing as far as the party is concerned. */
    fun onLocalIntent() {
        val party = ListenTogether.state.value
        if (!party.inParty) return
        // Nothing this device does while the host holds control is the party's
        // business. [publish] works by diffing this player against the party's
        // state, so without this an unrelated intent arriving later would read
        // a locally paused player as a pause to send to everybody.
        if (party.controlsLocked) return
        // Whatever the user just pressed, they want this device in the party
        // again — so it follows from here, and this one publish is a catch-up
        // rather than a control. See [focusLost].
        if (focusLost) {
            Log.i(TAG, "rejoining the party after losing the audio")
            focusLost = false
            rejoining = true
        }
        // Protects the local queue from a reconcile stomping it mid-drag too,
        // so this is set on every call — including the ones parked below.
        reconcileQuietUntilMs = SystemClock.elapsedRealtime() + INTENT_QUIET_MS
        // Nothing has been published yet, so there is no seq to wait for and
        // the window must not clear on somebody else's control either — it is
        // protecting an action of ours that has not gone out.
        awaitPlaybackSeq = Long.MAX_VALUE
        awaitQueueSeq = Long.MAX_VALUE
        // A row being dragged through the queue calls this once per neighbour
        // it crosses — see [beginQueueDrag]. Parked here rather than published,
        // so the party hears about the reorder once, when the row lands.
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

    /** A queue row started dragging in the UI. See [onLocalIntent]. */
    private var queueDragActive = false

    /** Whether a move landed while [queueDragActive] was true, awaiting [endQueueDrag]. */
    private var queueDragDirty = false

    fun beginQueueDrag() {
        queueDragActive = true
    }

    /** The row was dropped (or the drag cancelled). Flushes anything parked by [onLocalIntent]. */
    fun endQueueDrag() {
        queueDragActive = false
        if (queueDragDirty) {
            queueDragDirty = false
            onLocalIntent()
        }
    }

    /** The player's `playWhenReady` moved, and why. The *why* is the whole reason this exists and
     * is only available here: [Player] has no getter for it, so a pause caused by another app
     * taking the audio is indistinguishable, a tick later. */
    fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        if (playWhenReady) {
            // Audible again by some route — a rejoin, a headset button, the
            // notification. Whatever it was, following the party is right.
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

    /** A listener in a locked party has paused their own device. The party plays on without them —
     * that is the whole point of the pause being local. */
    private var locallyPaused = false

    /** Play or pause for a listener whose party is locked to its host. */
    fun onLockedTransport(playing: Boolean): Boolean {
        val party = ListenTogether.state.value
        if (!party.controlsLocked) return false
        val exo = player() ?: return false
        if (playing) {
            locallyPaused = false
            // Nothing to join while the party itself is paused. Starting here
            // would play alone for the one tick it takes [reconcile] to notice
            // and pause again — which is what a listener saw as the music
            // starting and immediately stopping.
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

    /** Drops a local pause that has stopped meaning anything. Only the lock going away does that:
     * the host handing control back, this device becoming the host, or leaving the party. */
    private fun clearLocalPauseIfFreed(party: ListenTogether.State) {
        if (!locallyPaused) return
        if (!party.controlsLocked) locallyPaused = false
    }

    /** Whether a `play()` from this device should be held back for the party. True means the caller
     * must *not* start the player: this class will, at the instant the server schedules for
     * everyone. */
    fun shouldDeferPlay(): Boolean {
        val party = ListenTogether.state.value
        if (!party.inParty || party.connection != ListenTogether.Connection.LIVE) return false
        if (!party.clockSynced) return false
        // Already going, so there is nothing to hold back: `play()` on a player that never stopped
        // does nothing anywhere, and swallowing it here made it do one thing — arm a wait that
        // nothing can end.
        if (player()?.playWhenReady == true) return false
        deferredPlayPending = true
        deferredPlayFallback()
        return true
    }

    /** The press must do something even if the party cannot answer. A control can be lost, and a
     * socket can be up in name only. */
    private fun deferredPlayFallback() {
        startJob?.cancel()
        startJob = scope.launch {
            delay(DEFERRED_PLAY_TIMEOUT_MS)
            // Put down whatever happened, including the two outcomes that are not a failure: the
            // player is already going, or there is no player left to start.
            if (!deferredPlayPending) return@launch
            deferredPlayPending = false
            val exo = player() ?: return@launch
            if (!exo.playWhenReady) {
                Log.w(TAG, "party never acknowledged the resume; starting locally")
                exo.play()
            }
        }
    }

    // ------------------------------------------------------------ inbound --

    private fun reconcile() {
        val party = ListenTogether.state.value
        if (!party.inParty) {
            loadingVideoId = null
            focusLost = false
            rejoining = false
            // Nothing is going to schedule a start now, so a resume still
            // waiting on one is never answered — and the player screen would
            // draw that wait forever.
            deferredPlayPending = false
            locallyPaused = false
            lastAnchorMs = 0L
            lastPositionMs = 0L
            lastTrackId = null
            lastIsPlaying = false
            return
        }
        // Before any of the early returns below, so a local pause cannot
        // outlive the thing it was held against.
        clearLocalPauseIfFreed(party)
        if (SystemClock.elapsedRealtime() < reconcileQuietUntilMs) return
        // Another app has the audio. Following the party from here means seeking
        // this player into place and pressing play, which takes the audio back
        // off whatever the listener just started — so this device follows
        // nothing until its own user asks it to. See [focusLost].
        if (focusLost) return
        val target = party.playback
        val track = target.track ?: run {
            seedEmptyParty(party)
            return
        }
        val exo = player() ?: return

        // Suppressed, not stopped: a notification chime or a short clip holds the audio for a
        // moment and hands it straight back, with `playWhenReady` never going false.
        if (exo.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE) return

        // Playing something off this device. The party cannot follow a
        // content:// URI and this device should not be yanked off the file
        // somebody deliberately chose, so the two are simply left uncoupled
        // until playback returns to something with a catalogue id.
        if (exo.currentMediaItem?.toSong()?.isDeviceFile() == true) return

        if (exo.currentMediaItem?.mediaId != track.videoId) {
            load(party)
            return
        }
        loadingVideoId = null
        reconcileQueue(party, exo)

        // Muted by its own listener while the party plays on. Everything above
        // this line still applies — the track the party moved to is loaded, the
        // queue behind it is kept — and everything below it is sound: starting
        // the player, and chasing a playhead nobody here can hear.
        if (locallyPaused) {
            // Nothing below here will start this device while the pause holds,
            // so a resume still waiting on the party is never going to be
            // answered — and the transport would draw that wait for as long as
            // the listener stayed muted.
            deferredPlayPending = false
            return
        }

        if (!target.isPlaying) {
            deferredPlayPending = false
            if (exo.playWhenReady) exo.pause()
            // Held where the party paused it, so that everybody resumes from the
            // same place rather than from wherever their own playhead stopped.
            if (abs(exo.currentPosition - target.positionMs) > PAUSED_TOLERANCE_MS) {
                exo.seekTo(target.positionMs)
            }
            return
        }

        // A playing party cannot be joined *in time* without a measured clock:
        // [PartyPlayback.positionMs] is the position at an anchor that may be minutes old, so
        // seeking to it unsynced would land this device wherever the song was when the last
        if (!party.clockSynced) return

        // Safe to read as a real position from here down: the party is playing
        // and the clock has been measured, both checked above.
        val want = ListenTogether.partyPositionMs()
        if (!exo.playWhenReady) {
            val wait = ListenTogether.msUntilStart()
            if (wait > 0) {
                // The party's resume is scheduled, not immediate. Wake up for
                // it rather than waiting for the next tick, which could be most
                // of a tick late — and late is what this is here to avoid.
                startJob?.cancel()
                startJob = scope.launch {
                    delay(wait)
                    reconcile()
                }
                return
            }
            if (want != null) exo.seekTo(want)
            deferredPlayPending = false
            startJob?.cancel()
            exo.play()
            alignedSeq = target.seq
            return
        }

        // Playing, in a party that is playing: whatever start this device was waiting to be
        // allowed to make has been made.
        deferredPlayPending = false

        if (want == null) return

        // Only a settled player can be measured. While it is buffering,
        // `currentPosition` is where it will resume rather than where it is, so
        // the party runs on and this reads as drift that is not there.
        if (exo.playbackState != Player.STATE_READY) {
            driftStrikes = 0
            return
        }

        val drift = exo.currentPosition - want
        // A control this device has not yet put itself on. Everyone is meant to land on it
        // exactly, so it is matched without regard to the drift limit — including on the device
        // that issued it.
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
                Log.i(TAG, "aligning ${drift}ms onto party control ${target.seq}")
                exo.seekTo(want)
                return
            }
        }
        if (abs(drift) <= DRIFT_LIMIT_MS) {
            driftStrikes = 0
            return
        }
        // Seeking is not free, and on a slow device it is not cheap either: the re-buffer it costs
        // can be longer than the gap being closed, so the correction arrives already as far behind
        // as the error it was fixing, and does it again, forever.
        val now = SystemClock.elapsedRealtime()
        if (now < driftCooldownUntilMs) return
        if (++driftStrikes < DRIFT_STRIKES) return
        Log.i(TAG, "correcting ${drift}ms of drift against the party")
        driftStrikes = 0
        driftCooldownUntilMs = now + DRIFT_COOLDOWN_MS
        exo.seekTo(want)
    }

    /** Puts the party's running order on this player and starts at its position. */
    private fun load(party: ListenTogether.State) {
        val track = party.playback.track ?: return
        if (loadingVideoId == track.videoId) return
        loadingVideoId = track.videoId

        scope.launch {
            // The queue is only usable if the track is actually in it. It may not be: the queue
            // and the track are two controls, and between them the party holds a new running order
            // with the old song still current. `indexOfFirst(...).coerceAtLeast(0)` turned that.
            val partyQueue = party.queue.items
            val index = partyQueueIndexOf(party.queue, party.playback, track.videoId)
            val queue = if (index >= 0) partyQueue else listOf(track)
            val startIndex = if (index >= 0) index else 0
            // Off the main thread: building an item resolves artwork sizes and
            // asks [com.lilybloom.music.download.Downloads] whether each track is
            // already on disk, which is a stat per downloaded song. See
            // [MediaController.playSongs], which moves it for the same reason.
            val items = withContext(Dispatchers.Default) { queue.map { it.toSong().toMediaItem() } }
            val exo = player()
            if (exo == null) {
                // Nothing was applied, so the next tick has to be free to try
                // again rather than believing this track is already on its way.
                loadingVideoId = null
                return@launch
            }
            // Read after the build, not before: assembling a long queue takes
            // real time, and the party's playhead has moved on by exactly that
            // much. Taken beforehand, every track change would start this device
            // a little behind and then be hauled forward by a correcting seek.
            val startAt = ListenTogether.partyPositionMs() ?: party.playback.positionMs
            exo.setMediaItems(items, startIndex, startAt)
            exo.prepare()
            // Not started here even when the party is playing: the resume may be scheduled a
            // moment out, and [reconcile] owns that wait. Preparing now is what makes this device
            // ready to hit that instant.
            if (party.playback.isPlaying &&
                party.clockSynced &&
                ListenTogether.msUntilStart() <= 0L
            ) {
                exo.play()
            }
            reconcile()
        }
    }

    // ----------------------------------------------------------- outbound --

    private fun publish() {
        val party = ListenTogether.state.value
        if (!party.inParty) return
        // Coming back from having lost the audio. This device is behind, and possibly on a track
        // the party left minutes ago — everything it could say right now is stale, and every one
        // of those is a control that would move four other people backwards.
        if (rejoining) {
            rejoining = false
            reconcileQuietUntilMs = 0L
            return
        }
        val exo = player() ?: return
        val song = exo.currentMediaItem?.toSong() ?: return
        // A file on this device is not something a party can play: it is identified by a
        // content:// or file:// URI that means nothing anywhere else, and handing one out would
        // have every other member fail to resolve it.
        if (song.isDeviceFile()) return
        val track = song.toPartyTrack(exo.duration)
        val position = exo.currentPosition.coerceAtLeast(0L)
        // What the user asked for, which during a deferred resume is not what
        // the player is doing yet — that is the whole point of the deferral.
        val wantsPlaying = deferredPlayPending || exo.playWhenReady
        val basePlayback = party.playback.seq
        val baseQueue = party.queue.seq
        var playbackControls = 0
        var queueControls = 0

        // Compare only ids and tiers before building full PartyTracks. This
        // runs on every pause and seek, on a queue that can be hundreds long.
        val rawLocalItems = (0 until exo.mediaItemCount)
            .map { exo.getMediaItemAt(it) }
            .filterNot { it.mediaId.startsWith("content://") || it.mediaId.startsWith("file://") }

        val rawTrackIndex = rawLocalItems.indexOfFirst { it.mediaId == track.videoId }
        val localItems = if (rawTrackIndex >= 0) {
            val pastAndCurrent = rawLocalItems.subList(0, rawTrackIndex + 1)
            val upcoming = rawLocalItems.subList(rawTrackIndex + 1, rawLocalItems.size)
                .filter { it.queueTier != QueueTier.CONTEXT }
            pastAndCurrent + upcoming
        } else {
            rawLocalItems.filter { it.queueTier != QueueTier.CONTEXT }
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

        // Covers the ways a running order changes without the playhead moving —
        // Play next, Add to queue, removing a row, dragging one. Before this,
        // none of them reached the party and its copy of the queue silently went
        // stale until the next track change happened to rebuild it.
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
                    // queueMove carries no tiers. A move plus retiering needs
                    // setQueue, even when the ids alone describe one move.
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
                // After the queue, never before: a track change that arrives
                // pointing into a running order nobody has yet is the bug that
                // played the wrong song.
                ListenTogether.setTrack(track, position, wantsPlaying)
                playbackControls++
            }
            party.playback.isPlaying != wantsPlaying -> {
                if (wantsPlaying) ListenTogether.play(position) else ListenTogether.pause(position)
                playbackControls++
            }
            // Same track, same playing state — so what the user did was move the playhead. Unless
            // it did not move far, in which case this is not a seek at all.
            else -> {
                val partyPosition = ListenTogether.partyPositionMs()
                if (partyPosition == null || abs(position - partyPosition) > SEEK_REPORT_FLOOR_MS) {
                    ListenTogether.seek(position)
                    playbackControls++
                }
            }
        }

        // The party has caught up with this device once every control sent has
        // come back around. Nothing sent means nothing to wait for, and the
        // quiet window should stop holding reconcile off immediately.
        awaitPlaybackSeq = basePlayback + playbackControls
        awaitQueueSeq = baseQueue + queueControls
        if (playbackControls == 0 && queueControls == 0) reconcileQuietUntilMs = 0L
    }

    /** Hands a party with nothing in it the music this device is already playing. A party is
     * created empty, and [publish] only ever runs off something the user did — creating a party is
     * not one of those. */
    private fun seedEmptyParty(party: ListenTogether.State) {
        if (party.connection != ListenTogether.Connection.LIVE) return
        if (party.you?.isHost != true) return
        val exo = player() ?: return
        // The same two things [publish] would refuse to say anything about: an
        // empty player, and a file that only exists on this phone.
        val song = exo.currentMediaItem?.toSong() ?: return
        if (song.isDeviceFile()) return
        Log.i(TAG, "seeding the new party with what this device is already playing")
        val currentIndex = exo.currentMediaItemIndex
        if (currentIndex >= 0 && currentIndex + 1 < exo.mediaItemCount) {
            val toKeep = (currentIndex + 1 until exo.mediaItemCount)
                .map { exo.getMediaItemAt(it) }
                .filter { it.queueTier != QueueTier.CONTEXT }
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
            // The normal case (a listener or AutoPlay appending a song) must
            // never rewrite the timeline. Adding after the active item keeps
            // its decoder and audio renderer untouched on every device.
            if (desiredUpcomingIds.startsWith(localUpcomingIds)) {
                exo.addMediaItems(desiredUpcoming.drop(localUpcomingIds.size).map { it.toSong().toMediaItem() })
            } else if (localUpcomingIds.startsWith(desiredUpcomingIds)) {
                // Likewise, trimming only the tail leaves the active source alone.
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
                    // One atomic timeline edit. Removing and then adding the tail
                    // creates an empty intermediate timeline, which can briefly
                    // rebuffer or interrupt the current renderer on some devices.
                    // The active item is deliberately outside this replacement.
                    exo.replaceMediaItems(
                        currentIndex + 1,
                        exo.mediaItemCount,
                        desiredUpcoming.map { it.toSong().toMediaItem() },
                    )
                }
            }
        }

        // Run after every structural path, including unchanged ids, append,
        // trim and move: each can also carry a manual/AutoPlay tier change.
        // Keep native sources, entry ids and canonical metadata, and never
        // replace the active item just to synchronize an upcoming tier.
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

    /** The fields of the party that a reconcile actually turns on. [clockSynced] earns its place:
     * the first pong is what lets a device that joined a playing party seek and start, and without
     * it here that moment raises no state this collector can see. */
    private data class ReconcileKey(
        val seq: Long,
        val queueSeq: Long,
        val code: String?,
        val clockSynced: Boolean,
    )

    private companion object {
        const val TAG = "PartySync"

        /** How often the playhead is checked against the party's. Frequent enough that a device
         * coming back from a stall is corrected within about a second, and cheap: in-process field
         * reads off the ExoPlayer, no binder call and no allocation on the quiet path. */
        const val TICK_MS = 700L

        /** How far out of step is worth an audible seek. Above the jitter of two decoders on
         * different hardware, and at the level of a real desync. */
        const val DRIFT_LIMIT_MS = 1_200L

        /** Readings in a row above the limit before a correction is made. */
        const val DRIFT_STRIKES = 2

        /** How long the player is left alone after a corrective seek. Long enough to cover the
         * re-buffer a seek costs on a slow device plus room to show a settled position afterwards. */
        const val DRIFT_COOLDOWN_MS = 6_000L

        /** While paused there is nothing to hear, so the playhead can be exact. */
        const val PAUSED_TOLERANCE_MS = 400L

        /** How exactly a device lands on a control. Low enough that nobody keeps a head start worth
         * hearing, high enough not to seek over the few tens of milliseconds between asking the
         * player where it is and it acting. */
        const val ALIGN_TOLERANCE_MS = 120L

        /**
         * Below this, a difference from the party's playhead is not a seek
         * anybody performed — it is two devices being normally, slightly apart.
         */
        const val SEEK_REPORT_FLOOR_MS = 1_000L

        /** How long a deferred resume waits for the party before giving up on it. */
        const val DEFERRED_PLAY_TIMEOUT_MS = 1_800L

        /** Long enough to coalesce the burst one tap makes — choosing a track is `setMediaItems`,
         * `prepare`, `play` within a few milliseconds — and no longer. */
        const val PUBLISH_DEBOUNCE_MS = 120L

        /** How long a local action is protected from being reconciled away. Generous window
         * (4500ms) to accommodate high latency (800ms-1000ms+) before server WebSocket echoes
         * arrive. Cleared as soon as seq >= awaitPlaybackSeq && queueSeq >= awaitQueueSeq. */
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
    // The player's own figure when it has one, since it comes from the decoder;
    // otherwise what the row that queued the track claimed.
    durationMs = playerDurationMs.takeIf { it > 0L }
        ?: TrackMatcher.secondsOf(durationText)?.let { it * 1000L },
    fromAutoplay = fromAutoplay,
)

internal fun PartyTrack.toSong(): Song = Song(
    videoId = videoId,
    title = title,
    artist = artist,
    thumbnailUrl = thumbnailUrl,
    // Not cosmetic: this is what a cross-source match is made on, so a device
    // whose sources differ from the sender's needs it to find the same
    // recording. See [Song.matchQuery].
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

/** Detects if [newList] is the result of moving exactly one item in [oldList]. If so, returns the
 * from and to indices (offset by [baseOffset]) and the item's id. Returns null if the lists cannot
 * be explained by a single move. */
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
