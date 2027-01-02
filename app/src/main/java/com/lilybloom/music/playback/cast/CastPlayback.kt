package com.lilybloom.music.playback.cast

import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.google.android.gms.cast.MediaQueueItem
import com.google.android.gms.cast.MediaSeekOptions
import com.google.android.gms.cast.MediaStatus
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.media.RemoteMediaClient
import com.google.android.gms.common.api.PendingResult
import com.google.android.gms.common.api.Result
import com.lilybloom.music.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.roundToInt

/** A stream the receiver can open by itself: a URL and what it holds. */
class CastStream(val url: String, val mimeType: String)

/** Told when the receiver changes something the session player reports as its own. */
interface CastSink {
    /** Play state, buffering, or the playhead moved. */
    fun onRemotePlaybackChanged()

    /** The music moved to a receiver, or back. */
    fun onRemoteRouteChanged()

    /** The receiver's volume changed, from here or from its own remote. */
    fun onRemoteVolumeChanged()
}

/** What plays on the receiver while a Cast session is up. */
class CastPlayback(
    internal val scope: CoroutineScope,
    internal val localPlayer: () -> ExoPlayer?,
    internal val resolve: suspend (MediaItem) -> CastStream?,
    internal val say: (Int) -> Unit,
) : RemoteSpeaker {
    override var sink: CastSink? = null

    init {
        scope.launch {
            CastController.volume.drop(1).collect { if (active) sink?.onRemoteVolumeChanged() }
        }
    }

    /** Whether the receiver is the speaker. */
    override var active = false
        private set

    /** Set by [CastController.disconnect]: the listener chose this phone. */
    var resumeHereOnEnd = false

    private var session: CastSession? = null
    internal var client: RemoteMediaClient? = null

    /** The listener wants sound; what [playWhenReady] reports. */
    internal var wantsPlay = false

    /** A track is on its way to the receiver and nothing has come back yet. */
    internal var loading = false

    /** The receiver ran out of queue. */
    internal var finished = false

    /** Where a load or a seek asked the receiver to be, until it says where it is. */
    internal var requestedPositionMs = 0L
    internal var requestedAt = 0L

    internal var loadGeneration = 0
    /** Queue-only loads must not let an old receiver frame seek the phone back. */
    internal var queueRestoreExpectedMediaId: String? = null
    internal var queueRestoreLoadAccepted = false
    internal var loadJob: Job? = null
    internal var reconcileJob: Job? = null
    internal var reconcileAgain = false

    internal var lastItemId = MediaQueueItem.INVALID_ITEM_ID

    /** What the receiver was doing when its session started to end. */
    private var endPositionMs = 0L
    private var endMediaId: String? = null
    private var endWasPlaying = false

    override val isPlaying: Boolean
        get() = active && !loading && queueRestoreExpectedMediaId == null &&
            client?.mediaStatus?.playerState == MediaStatus.PLAYER_STATE_PLAYING

    override val playWhenReady: Boolean get() = wantsPlay

    /** In [Player]'s own terms, so the session player can answer with it directly. */
    override val playbackState: Int
        get() = when {
            loading || !queueRestoreExpectedMediaId.isNullOrEmpty() -> Player.STATE_BUFFERING
            finished -> Player.STATE_ENDED
            else -> when (client?.mediaStatus?.playerState) {
                MediaStatus.PLAYER_STATE_BUFFERING, MediaStatus.PLAYER_STATE_LOADING -> Player.STATE_BUFFERING
                else -> Player.STATE_READY
            }
        }

    override val positionMs: Long
        get() {
            val live = client?.takeIf { !loading && queueRestoreExpectedMediaId == null }?.approximateStreamPosition
            val asked = requestedPositionMs
            return if (live == null || SystemClock.elapsedRealtime() - requestedAt < SEEK_GRACE_MS) {
                asked
            } else {
                live.coerceAtLeast(0L)
            }
        }

    override val durationMs: Long
        get() = client?.streamDuration?.takeIf { it > 0 } ?: C.TIME_UNSET

    /** The receiver's own volume as the whole number 0..100 a [Player] device expects. */
    override val deviceVolume: Int get() = (CastController.volume.value * 100f).roundToInt()

    override fun setVolume(fraction: Float) = CastController.setVolume(fraction)

    override fun play() {
        if (!active) return
        wantsPlay = true
        finished = false
        client?.play()
        sink?.onRemotePlaybackChanged()
    }

    override fun pause() {
        if (!active) return
        wantsPlay = false
        client?.pause()
        sink?.onRemotePlaybackChanged()
    }

    override fun seekTo(positionMs: Long) {
        val client = client ?: return
        if (!active) return
        requestedPositionMs = positionMs.coerceAtLeast(0L)
        requestedAt = SystemClock.elapsedRealtime()
        client.seek(MediaSeekOptions.Builder().setPosition(requestedPositionMs).build())
        sink?.onRemotePlaybackChanged()
    }

    override fun restoreQueueCurrent(item: MediaItem?, positionMs: Long, playWhenReady: Boolean): Boolean {
        val remote = client ?: return false
        if (!active) return false
        reconcileJob?.cancel()
        reconcileJob = null
        reconcileAgain = false
        queueRestoreExpectedMediaId = item?.mediaId.orEmpty()
        queueRestoreLoadAccepted = false
        if (item != null) {
            load(item, positionMs.coerceAtLeast(0L), playWhenReady)
        } else {
            loadJob?.cancel()
            ++loadGeneration
            wantsPlay = false
            loading = false
            finished = true
            requestedPositionMs = 0L
            requestedAt = SystemClock.elapsedRealtime()
            remote.stop()
            sink?.onRemotePlaybackChanged()
        }
        return true
    }

    private val callback = object : RemoteMediaClient.Callback() {
        override fun onStatusUpdated() = onStatus()
    }

    fun onSessionBegan(newSession: CastSession, resumed: Boolean) {
        try {
            beginSession(newSession, resumed)
        } catch (t: Throwable) {
            Log.e(TAG, "onSessionBegan threw", t)
            release()
            say(R.string.cast_connect_failed)
        }
    }

    private fun beginSession(newSession: CastSession, resumed: Boolean) {
        val remote = newSession.remoteMediaClient ?: return
        if (active && remote === client) return
        release()
        session = newSession
        client = remote
        remote.registerCallback(callback)
        active = true
        finished = false

        val player = localPlayer()
        if (player != null) {
            val wasPlaying = player.playWhenReady && player.playbackState != Player.STATE_ENDED
            val position = player.currentPosition.coerceAtLeast(0L)
            val currentId = player.currentMediaItem?.mediaId
            player.pause()
            val onReceiver = remote.mediaStatus?.queueItems
                ?.firstOrNull { it.itemId == remote.mediaStatus?.currentItemId }
                ?.mediaId()
            if (resumed && currentId != null && currentId == onReceiver) {
                lastItemId = remote.mediaStatus?.currentItemId ?: MediaQueueItem.INVALID_ITEM_ID
                wantsPlay = remote.mediaStatus?.playerState == MediaStatus.PLAYER_STATE_PLAYING
                scheduleReconcile()
            } else {
                load(player.currentMediaItem, position, play = wasPlaying)
            }
        }
        sink?.onRemoteRouteChanged()
        sink?.onRemotePlaybackChanged()
    }

    fun onSessionEnding(ending: CastSession) {
        val remote = ending.remoteMediaClient ?: client ?: return
        endPositionMs = remote.approximateStreamPosition.coerceAtLeast(0L)
        endMediaId = remote.mediaStatus?.let { status ->
            status.queueItems.firstOrNull { it.itemId == status.currentItemId }?.mediaId()
        }
        endWasPlaying = wantsPlay && remote.mediaStatus?.playerState == MediaStatus.PLAYER_STATE_PLAYING
    }

    /** The receiver let go. */
    fun onSessionEnded(error: Int) {
        if (!active) return
        val resume = resumeHereOnEnd && endWasPlaying
        resumeHereOnEnd = false
        release()
        val player = localPlayer()
        if (player != null) {
            val index = indexOfMediaId(player, endMediaId)
            if (index != null) player.seekTo(index, endPositionMs) else player.seekTo(endPositionMs)
            if (player.playbackState == Player.STATE_IDLE && player.mediaItemCount > 0) player.prepare()
            if (resume) player.play()
        }
        Log.i(TAG, "session ended: error=$error resumeHere=$resume")
        sink?.onRemoteRouteChanged()
        sink?.onRemotePlaybackChanged()
    }

    fun onConnectFailed() = say(R.string.cast_connect_failed)

    /** Lets go of the receiver without touching the phone's player. */
    fun release() {
        queueRestoreExpectedMediaId = null
        loadJob?.cancel()
        reconcileJob?.cancel()
        client?.unregisterCallback(callback)
        client = null
        session = null
        active = false
        loading = false
        wantsPlay = false
        finished = false
        lastItemId = MediaQueueItem.INVALID_ITEM_ID
    }

    /** A new track became the phone's current one. */
    override fun onLocalTransition(item: MediaItem?, reason: Int) {
        queueRestoreExpectedMediaId = null
        if (!active || item == null) return
        val remote = client ?: return
        if (item.mediaId == remoteMediaId()) {
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) scheduleReconcile()
            return
        }
        val queued = remote.mediaStatus?.queueItems?.firstOrNull { it.mediaId() == item.mediaId }
        if (queued != null && !loading) {
            wantsPlay = true
            finished = false
            requestedPositionMs = 0L
            requestedAt = SystemClock.elapsedRealtime()
            remote.queueJumpToItem(queued.itemId, null)
            sink?.onRemotePlaybackChanged()
        } else {
            load(item, 0L, play = true)
        }
    }

    /** The phone's queue changed under the playing track. */
    override fun onLocalQueueChanged() = scheduleReconcile()

    override fun onLocalRepeatChanged(repeatMode: Int) {
        if (!active) return
        client?.queueSetRepeatMode(receiverRepeat(repeatMode), null)
    }

    /** Something other than the session player started the phone's own player while the. */
    override fun onLocalStartedPlaying(player: Player) {
        if (!active) return
        player.pause()
        play()
    }

    internal fun onStatus() {
        val remote = client ?: return
        val status = remote.mediaStatus ?: return
        val state = status.playerState
        queueRestoreExpectedMediaId?.let { expected ->
            if (expected.isEmpty()) {
                if (state != MediaStatus.PLAYER_STATE_IDLE) return
                queueRestoreExpectedMediaId = null
                sink?.onRemotePlaybackChanged()
                return
            }
            if (!queueRestoreLoadAccepted || remoteMediaId() != expected) return
            if (state == MediaStatus.PLAYER_STATE_IDLE ||
                (state == MediaStatus.PLAYER_STATE_PAUSED && wantsPlay) ||
                (state == MediaStatus.PLAYER_STATE_PLAYING && !wantsPlay)
            ) return
            val advance = remote.approximateStreamPosition - requestedPositionMs
            val elapsed = (SystemClock.elapsedRealtime() - requestedAt).coerceAtLeast(0L)
            if (advance < -SEEK_GRACE_MS || advance > elapsed + SEEK_GRACE_MS) return
            queueRestoreExpectedMediaId = null
            scheduleReconcile()
        }
        requestedAt = 0L

        when (state) {
            MediaStatus.PLAYER_STATE_PLAYING -> {
                wantsPlay = true
                loading = false
                finished = false
            }
            MediaStatus.PLAYER_STATE_PAUSED -> {
                wantsPlay = false
                loading = false
            }
            MediaStatus.PLAYER_STATE_IDLE -> {
                if (!loading && status.idleReason == MediaStatus.IDLE_REASON_FINISHED) {
                    wantsPlay = false
                    onReceiverFinished()
                } else if (status.idleReason == MediaStatus.IDLE_REASON_ERROR) {
                    wantsPlay = false
                    loading = false
                    say(R.string.cast_track_unsupported)
                }
            }
        }

        val itemId = status.currentItemId
        if (itemId != MediaQueueItem.INVALID_ITEM_ID && itemId != lastItemId) {
            lastItemId = itemId
            val mediaId = status.getQueueItemById(itemId)?.mediaId()
            val player = localPlayer()
            if (mediaId != null && player != null && player.currentMediaItem?.mediaId != mediaId) {
                indexOfMediaId(player, mediaId)?.let { player.seekTo(it, 0L) }
            }
            scheduleReconcile()
        }
        sink?.onRemotePlaybackChanged()
    }

    /** The receiver played its last queued track to the end. */
    private fun onReceiverFinished() {
        val player = localPlayer() ?: return
        when {
            player.hasNextMediaItem() -> player.seekToNextMediaItem()
            player.repeatMode == Player.REPEAT_MODE_ALL && player.mediaItemCount > 0 -> player.seekTo(0, 0L)
            else -> finished = true
        }
    }

    /** Puts [item] on the receiver, replacing its queue. */
    private fun load(item: MediaItem?, positionMs: Long, play: Boolean) = loadImpl(item, positionMs, play)

    private fun scheduleReconcile() = scheduleReconcileImpl()

    internal fun MediaQueueItem.mediaId(): String? = media?.customData?.optString(KEY_MEDIA_ID)?.ifEmpty { null }

    internal fun remoteMediaId(): String? {
        val status = client?.mediaStatus ?: return null
        return status.getQueueItemById(status.currentItemId)?.mediaId()
    }

    /** The row of [mediaId] nearest the one playing. */
    private fun indexOfMediaId(player: Player, mediaId: String?): Int? {
        if (mediaId == null) return null
        val at = player.currentMediaItemIndex.coerceAtLeast(0)
        return (0 until player.mediaItemCount)
            .filter { player.getMediaItemAt(it).mediaId == mediaId }
            .minByOrNull { kotlin.math.abs(it - at) }
    }

    internal fun receiverRepeat(repeatMode: Int): Int =
        if (repeatMode == Player.REPEAT_MODE_ONE) {
            MediaStatus.REPEAT_MODE_REPEAT_SINGLE
        } else {
            MediaStatus.REPEAT_MODE_REPEAT_OFF
        }

    /** Not named `await`: [PendingResult] has a blocking member of that name. */
    internal suspend fun <R : Result> PendingResult<R>.awaitResult(): R =
        suspendCancellableCoroutine { continuation ->
            setResultCallback { continuation.resume(it) }
            continuation.invokeOnCancellation { cancel() }
        }

    companion object {
        internal const val TAG = "LilyBloomCast"
        internal const val KEY_MEDIA_ID = "mediaId"

        /** Tracks kept queued on the receiver after the playing one. */
        internal const val AHEAD = 3
        internal const val RECONCILE_DELAY_MS = 300L
        private const val SEEK_GRACE_MS = 1_500L

        /** What a stream is, for a receiver that is told rather than left to guess. googlevideo. */
        fun mimeTypeOf(uri: Uri): String {
            uri.getQueryParameter("mime")?.takeIf { it.isNotBlank() }?.let { return it }
            val path = uri.lastPathSegment?.lowercase().orEmpty()
            return when {
                path.endsWith(".flac") -> "audio/flac"
                path.endsWith(".mp3") -> "audio/mpeg"
                path.endsWith(".ogg") || path.endsWith(".opus") -> "audio/ogg"
                path.endsWith(".wav") -> "audio/wav"
                path.endsWith(".mpd") -> "application/dash+xml"
                path.endsWith(".m3u8") -> "application/x-mpegurl"
                else -> "audio/mp4"
            }
        }
    }
}
