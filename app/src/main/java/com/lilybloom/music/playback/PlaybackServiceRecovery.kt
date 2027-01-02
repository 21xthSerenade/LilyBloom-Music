package com.lilybloom.music.playback

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.exoplayer.ExoPlayer
import com.lilybloom.music.download.Downloads
import com.lilybloom.music.data.NerdStats
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.innertube.StreamResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Ends [upgradeJob] because the queue has moved on. */
internal fun PlaybackService.cancelStaleUpgradeJob() {
    if (QualityUpgrade.isAuditioning(upgradeFor)) return
    upgradeJob?.cancel()
}

/** Whether [error] was the connection's fault rather than the bytes'. */
internal fun PlaybackService.isNetworkFault(error: PlaybackException): Boolean =
    error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
        error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
        error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ||
        AudioCache.isOffline()

/** Puts a track that died mid-read back on its feet. */
internal fun PlaybackService.recoverFrom(error: PlaybackException, player: ExoPlayer) {
    val item = player.currentMediaItem ?: return
    val mediaId = item.mediaId
    val uri = item.localConfiguration?.uri
    val position = player.currentPosition.coerceAtLeast(0L)
    val attempts = recoveries.getOrDefault(mediaId, 0) + 1
    recoveries[mediaId] = attempts
    TrackLog.w(
        "LilyBloom Music",
        "playback failed for $mediaId at ${position}ms (${error.errorCodeName}), attempt $attempts",
        error,
        about = mediaId,
    )
    if (error.errorCode == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND &&
        restreamMissingLocalFile(player, item, uri, position)
    ) {
        return
    }
    if (error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED &&
        replayAsManifest(player, item, uri, position)
    ) {
        return
    }
    if (fallbackFailedAlternativeToYouTube(item, uri, position, error)) return
    val verdict = permanentReason(error)
    val givingUp = verdict != null || attempts > MAX_RECOVERIES
    val neverStarted = audibleMediaId != mediaId
    if (verdict != null) {
        TrackLog.w("LilyBloom Music", "$mediaId cannot be played: $verdict", about = mediaId)
    } else if (givingUp) {
        TrackLog.w("LilyBloom Music", "$mediaId has failed $attempts times; leaving it alone", about = mediaId)
    }
    QualityUpgrade.forget(mediaId)
    val diedOnModuleStream = uri?.let(QualityUpgrade::cacheTag)
        ?.let { it == "hifi" || it.startsWith("hifi-") } == true
    if (diedOnModuleStream) {
        QualityUpgrade.refuseUpgrades(mediaId)
    }
    NerdStats.clearDeclared(mediaId)
    uri?.getQueryParameter("v")
        ?.takeIf { diedOnModuleStream || StreamChoice.isSubstitute(it) }
        ?.let { videoId ->
            StreamChoice.refuseSubstitutes(videoId)
            TrackLog.w(
                "LilyBloom Music",
                "$videoId broke on a substituted stream; YouTube serves it for now",
                about = mediaId,
            )
            QualityUpgrade.refuseUpgrades(videoId)
        }
    uri?.getQueryParameter("v")?.let(StreamChoice::forget)
    val networkFault = isNetworkFault(error)
    scope.launch(TrackLog.about(mediaId)) {
        delay(RECOVERY_DELAY_MS)
        uri?.let { withContext(Dispatchers.IO) { AudioCache.discard(it, keepComplete = networkFault) } }
        if (givingUp) {
            skipReason(verdict, error, neverStarted, attempts)?.let { reason ->
                withContext(Dispatchers.Main) { skipPastUnplayable(mediaId, reason) }
            }
            return@launch
        }
        withContext(Dispatchers.Main) {
            val player = this@recoverFrom.player ?: return@withContext
            if (player.currentMediaItem?.mediaId != mediaId) return@withContext
            TrackLog.d("LilyBloom Music", "retrying $mediaId from ${position}ms")
            retryingMediaId = mediaId
            player.seekTo(player.currentMediaItemIndex, position)
            player.prepare()
        }
    }
}

/** Replaces a failed addon/JioSaavn/quality-upgrade rendition with YouTube audio and never. */
internal fun PlaybackService.fallbackFailedAlternativeToYouTube(
    item: MediaItem,
    uri: Uri?,
    position: Long,
    error: PlaybackException,
): Boolean {
    val playbackUri = uri ?: return false
    if (playbackUri.authority == "source") return false
    val videoId = playbackUri.getQueryParameter("v")
    val substituted = videoId?.let(StreamChoice::isSubstitute) == true
    if (!PlaybackFallback.isAlternative(playbackUri.toString(), substituted)) return false
    return replaceWithYouTube(
        item = item,
        playbackUri = playbackUri,
        position = position,
        keepComplete = isNetworkFault(error),
        why = "failed on a higher-quality source",
    )
}

/** Puts [item] back on YouTube's own audio at [position]. */
internal fun PlaybackService.replaceWithYouTube(
    item: MediaItem,
    playbackUri: Uri,
    position: Long,
    keepComplete: Boolean,
    why: String,
): Boolean {
    val videoId = playbackUri.getQueryParameter("v")
    val fallback = item.toYouTubeFallbackMediaItem() ?: return false
    val mediaId = item.mediaId

    QualityUpgrade.forget(mediaId)
    QualityUpgrade.refuseUpgrades(mediaId)
    videoId?.let {
        StreamChoice.refuseSubstitutes(it)
        StreamChoice.forget(it)
    }
    NerdStats.clearDeclared(mediaId)
    recoveries.remove(mediaId)
    TrackLog.w(
        "LilyBloom Music",
        "$mediaId $why; falling back to YouTube audio",
        about = mediaId,
    )

    scope.launch(TrackLog.about(mediaId)) {
        delay(RECOVERY_DELAY_MS)
        withContext(Dispatchers.IO) { AudioCache.discard(playbackUri, keepComplete = keepComplete) }
        withContext(Dispatchers.Main) {
            val live = this@replaceWithYouTube.player ?: return@withContext
            if (live.currentMediaItem?.mediaId != mediaId) return@withContext
            swappingMediaId = mediaId
            live.replaceMediaItem(live.currentMediaItemIndex, fallback)
            live.seekTo(live.currentMediaItemIndex, position)
            live.prepare()
        }
    }
    return true
}

/** Swaps a track whose downloaded file has gone missing back onto a stream. */
internal fun PlaybackService.restreamMissingLocalFile(
    player: ExoPlayer,
    item: MediaItem,
    uri: Uri?,
    position: Long,
): Boolean {
    val scheme = uri?.scheme
    if (scheme != "file" && scheme != "content") return false
    val mediaId = item.mediaId

    // A removed SD card reports file-not-found exactly like a deletion;
    // forgetMissing keeps the record unless the storage proves it is gone.
    Downloads.forgetMissing(mediaId, uri)
    val restreamed = item.toSong().copy(localUri = null, localPath = null).toMediaItem()
    if (restreamed.localConfiguration?.uri == uri) {
        TrackLog.w(
            "LilyBloom Music",
            "$mediaId is a local file that is gone and has no stream behind it",
            about = mediaId,
        )
        return false
    }

    TrackLog.w(
        "LilyBloom Music",
        "$mediaId was downloaded but $uri is gone; streaming it instead",
        about = mediaId,
    )
    recoveries.remove(mediaId)
    player.replaceMediaItem(player.currentMediaItemIndex, restreamed)
    player.seekTo(player.currentMediaItemIndex, position)
    player.prepare()
    return true
}

/** Reopens a track whose stream turned out to be a manifest. */
internal fun PlaybackService.replayAsManifest(
    player: ExoPlayer,
    item: MediaItem,
    uri: Uri?,
    position: Long,
): Boolean {
    val mediaId = item.mediaId
    if (item.localConfiguration?.mimeType != null) return false
    val mime = StreamContainer.manifestServing(mediaId) ?: return false
    val playbackUri = uri ?: return false
    val reopenedUri = StreamContainer.markedForManifestReopen(playbackUri.toString(), mime)
    if (reopenedUri == playbackUri.toString()) return false

    TrackLog.w(
        "LilyBloom Music",
        "$mediaId was served a manifest through a progressive source; reopening it as $mime",
        about = mediaId,
    )
    recoveries.remove(mediaId)
    val declared = item.buildUpon()
        .setUri(reopenedUri)
        .setMimeType(mime)
        .build()
    scope.launch(TrackLog.about(mediaId)) {
        withContext(Dispatchers.IO) { AudioCache.discard(playbackUri) }
        withContext(Dispatchers.Main) {
            val live = this@replayAsManifest.player ?: return@withContext
            if (live.currentMediaItem?.mediaId != mediaId) return@withContext
            live.replaceMediaItem(live.currentMediaItemIndex, declared)
            live.seekTo(live.currentMediaItemIndex, position)
            live.prepare()
        }
    }
    return true
}

/** Why a track that has run out of attempts should be left behind. */
internal fun PlaybackService.skipReason(
    verdict: String?,
    error: PlaybackException,
    neverStarted: Boolean,
    attempts: Int,
): String? {
    if (verdict != null) return verdict
    if (!neverStarted) return null
    if (consecutiveErrorSkips >= MAX_CONSECUTIVE_SKIPS) {
        TrackLog.w(
            "LilyBloom Music",
            "$MAX_CONSECUTIVE_SKIPS tracks in a row failed to start; " +
                "this is the queue or the connection, not the track — stopping here",
        )
        return null
    }
    consecutiveErrorSkips++
    return "failed to start after $attempts attempts (${error.errorCodeName})"
}

/** Leave a track the resolver has ruled out and carry on down the queue. */
internal fun PlaybackService.skipPastUnplayable(mediaId: String, reason: String) {
    val exoPlayer = player ?: return
    if (exoPlayer.currentMediaItem?.mediaId != mediaId) return
    if (!exoPlayer.hasNextMediaItem()) {
        TrackLog.w("LilyBloom Music", "$reason — and nothing after it in the queue", about = mediaId)
        return
    }
    TrackLog.w("LilyBloom Music", "$reason — skipping to the next track", about = mediaId)
    exoPlayer.seekToNextMediaItem()
    exoPlayer.prepare()
}

/** Why [error] means "never", or null if it only means "not just now". */
internal fun PlaybackService.permanentReason(error: Throwable?): String? {
    var cause = error
    var depth = 0
    while (cause != null && depth++ < PERMANENT_CAUSE_DEPTH) {
        if (cause is StreamResolver.PermanentlyUnplayableException) {
            return cause.message ?: "This track cannot be played"
        }
        cause = cause.cause?.takeIf { it !== cause }
    }
    return null
}
