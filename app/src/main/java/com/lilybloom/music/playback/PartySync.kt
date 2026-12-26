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
    internal val scope: CoroutineScope,
    /** Read fresh every time: the service swaps players at a crossfade. */
    internal val player: () -> Player?,
) {

    private val jobs = mutableListOf<Job>()
    private var publishJob: Job? = null
    internal var startJob: Job? = null

    /** Until when [reconcile] should keep its hands off. */
    internal var reconcileQuietUntilMs = 0L

    /** The party seq at which this device's own controls will have all landed. */
    internal var awaitPlaybackSeq = Long.MAX_VALUE
    internal var awaitQueueSeq = Long.MAX_VALUE

    /** Tracks last seen playback anchor properties to differentiate playback controls from. */
    internal var lastAnchorMs = 0L
    internal var lastPositionMs = 0L
    internal var lastTrackId: String? = null
    internal var lastIsPlaying = false

    /** Guards against re-issuing a load for a track already being loaded. */
    internal var loadingVideoId: String? = null

    /** The last party control this device has put itself exactly on. */
    internal var alignedSeq = -1L

    /** A resume this device has accepted but not yet performed. */
    internal var deferredPlayPending: Boolean
        get() = ListenTogether.awaitingStart.value
        set(value) = ListenTogether.setAwaitingStart(value)

    /** This device has been silenced by something its user did not ask for. */
    @Volatile
    internal var focusLost = false

    /** The user has asked to come back after [focusLost]. */
    @Volatile
    internal var rejoining = false

    /** Consecutive over-limit readings. */
    internal var driftStrikes = 0

    /** When the player may next be seeked for drift, having just been. */
    internal var driftCooldownUntilMs = 0L

    private var lastPartyCode: String? = null

    /** Party seq whose end this device last tried to advance past, and when. */
    internal var endedSeq = -1L
    private var endedAttemptAtMs = 0L

    /** True once per retry window, so a lost advance is retried instead of latched. */
    internal fun claimEndAdvance(seq: Long): Boolean {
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
    internal fun safeSeekTarget(want: Long, durationMs: Long): Long =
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
    internal var lastIntentUserInitiated = true

    /** Last automatic end-of-track advance, for the cascade breaker below. */
    private var lastEndAdvanceAtMs = 0L

    /** Last track this device published, and when, for the flip-flop breaker. */
    internal var lastPublishedTrackId: String? = null
    internal var lastPublishedTrackAtMs = 0L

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
    internal var locallyPaused = false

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
    internal fun clearLocalPauseIfFreed(party: ListenTogether.State) {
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


    internal fun reconcileQueue(party: ListenTogether.State, exo: Player) {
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

    internal fun <T> List<T>.startsWith(prefix: List<T>): Boolean =
        size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }

    /** The fields of the party that a reconcile actually turns on. */
    private data class ReconcileKey(
        val seq: Long,
        val queueSeq: Long,
        val code: String?,
        val clockSynced: Boolean,
    )

    internal companion object {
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
internal fun Song.isDeviceFile(): Boolean =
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
