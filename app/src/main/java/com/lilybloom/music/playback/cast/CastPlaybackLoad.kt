package com.lilybloom.music.playback.cast

import android.os.SystemClock
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.MediaQueueData
import com.google.android.gms.cast.MediaQueueItem
import com.google.android.gms.cast.framework.media.RemoteMediaClient
import com.google.android.gms.common.images.WebImage
import com.lilybloom.music.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

/** Puts [item] on the receiver, replacing its queue. */
internal fun CastPlayback.loadImpl(item: MediaItem?, positionMs: Long, play: Boolean) {
    val remote = client ?: return
    loadJob?.cancel()
    val generation = ++loadGeneration
    wantsPlay = play
    loading = true
    finished = false
    requestedPositionMs = positionMs
    requestedAt = SystemClock.elapsedRealtime()
    sink?.onRemotePlaybackChanged()

    loadJob = scope.launch {
        try {
            loadNowImpl(item, positionMs, play, generation, remote)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(CastPlayback.TAG, "load threw", t)
            loading = false
            wantsPlay = false
            say(R.string.cast_connect_failed)
            sink?.onRemotePlaybackChanged()
        }
    }
}

internal suspend fun CastPlayback.loadNowImpl(item: MediaItem?, positionMs: Long, play: Boolean, generation: Int, remote: RemoteMediaClient) {
    run {
        val queueItem = item?.let { buildQueueItemImpl(it, play) }
        if (generation != loadGeneration || !active) return@run
        if (queueItem == null) {
            loading = false
            wantsPlay = false
            if (item != null) say(R.string.cast_track_unsupported)
            sink?.onRemotePlaybackChanged()
            return@run
        }
        val repeat = receiverRepeat(localPlayer()?.repeatMode ?: Player.REPEAT_MODE_OFF)
        val request = MediaLoadRequestData.Builder()
            .setQueueData(
                MediaQueueData.Builder()
                    .setItems(listOf(queueItem))
                    .setStartIndex(0)
                    .setRepeatMode(repeat)
                    .setStartTime(positionMs)
                    .build(),
            )
            .setAutoplay(play)
            .setCurrentTime(positionMs)
            .build()
        val result = remote.load(request).awaitResult()
        if (generation != loadGeneration || !active) return@run
        if (!result.status.isSuccess) {
            Log.w(CastPlayback.TAG, "load failed: ${result.status.statusCode}")
            loading = false
            wantsPlay = false
            say(R.string.cast_track_unsupported)
            sink?.onRemotePlaybackChanged()
            return@run
        }
        lastItemId = remote.mediaStatus?.currentItemId ?: lastItemId
        if (queueRestoreExpectedMediaId == item?.mediaId) queueRestoreLoadAccepted = true
        loading = false
        sink?.onRemotePlaybackChanged()
        if (queueRestoreExpectedMediaId != null) onStatus()
        scheduleReconcileImpl()
    }
}

internal fun CastPlayback.scheduleReconcileImpl() {
    if (!active) return
    if (queueRestoreExpectedMediaId != null) return
    if (reconcileJob?.isActive == true) {
        reconcileAgain = true
        return
    }
    reconcileJob = scope.launch {
        do {
            reconcileAgain = false
            delay(CastPlayback.RECONCILE_DELAY_MS)
            if (active && !loading) {
                try {
                    reconcileOnceImpl()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.e(CastPlayback.TAG, "reconcile threw", t)
                }
            }
        } while (reconcileAgain && active)
    }
}

/** Makes what the receiver has queued after the playing track match what the phone's queue. */
internal suspend fun CastPlayback.reconcileOnceImpl() {
    val remote = client ?: return
    val player = localPlayer() ?: return
    val status = remote.mediaStatus ?: return
    val queue = status.queueItems
    val here = queue.indexOfFirst { it.itemId == status.currentItemId }
    if (here < 0) return
    val remoteAhead = queue.drop(here + 1)

    val current = player.currentMediaItemIndex
    if (current == C.INDEX_UNSET) return
    val wanted = ((current + 1)..minOf(current + CastPlayback.AHEAD, player.mediaItemCount - 1))
        .map { player.getMediaItemAt(it) }

    var kept = 0
    while (kept < remoteAhead.size && kept < wanted.size && remoteAhead[kept].mediaId() == wanted[kept].mediaId) {
        kept++
    }
    if (kept == remoteAhead.size && kept == wanted.size) return

    if (kept < remoteAhead.size) {
        remote.queueRemoveItems(remoteAhead.drop(kept).map { it.itemId }.toIntArray(), null).awaitResult()
    }
    for (next in wanted.drop(kept)) {
        val queueItem = buildQueueItemImpl(next, autoplay = true) ?: break
        if (!active) return
        remote.queueInsertItems(arrayOf(queueItem), MediaQueueItem.INVALID_ITEM_ID, null).awaitResult()
    }
}

internal suspend fun CastPlayback.buildQueueItemImpl(item: MediaItem, autoplay: Boolean): MediaQueueItem? {
    val stream = try {
        resolve(item)
    } catch (e: Exception) {
        Log.w(CastPlayback.TAG, "could not resolve ${item.mediaId} for casting", e)
        null
    } ?: return null

    val metadata = item.mediaMetadata
    val music = MediaMetadata(MediaMetadata.MEDIA_TYPE_MUSIC_TRACK).apply {
        metadata.title?.let { putString(MediaMetadata.KEY_TITLE, it.toString()) }
        metadata.artist?.let { putString(MediaMetadata.KEY_ARTIST, it.toString()) }
        metadata.albumTitle?.let { putString(MediaMetadata.KEY_ALBUM_TITLE, it.toString()) }
        metadata.artworkUri?.takeIf { it.scheme == "http" || it.scheme == "https" }
            ?.let { addImage(WebImage(it)) }
    }
    val info = MediaInfo.Builder(stream.url)
        .setStreamType(MediaInfo.STREAM_TYPE_BUFFERED)
        .setContentType(stream.mimeType)
        .setMetadata(music)
        .setCustomData(JSONObject().put(CastPlayback.KEY_MEDIA_ID, item.mediaId))
        .apply { metadata.durationMs?.takeIf { it > 0 }?.let(::setStreamDuration) }
        .build()
    return MediaQueueItem.Builder(info).setAutoplay(autoplay).build()
}
