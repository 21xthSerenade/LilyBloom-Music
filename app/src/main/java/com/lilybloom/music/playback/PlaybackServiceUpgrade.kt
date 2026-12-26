package com.lilybloom.music.playback

import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.media3.common.Format
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.sources.SourceRegistry
import com.lilybloom.music.download.Downloads
import com.lilybloom.music.data.NerdStats
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.sources.SourceResolver
import com.lilybloom.music.data.sources.SourceStream
import com.lilybloom.music.data.sources.StreamFormat
import com.lilybloom.music.data.sources.TrackMatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Goes looking for a better copy of the playing track because the listener asked for one. */
internal fun PlaybackService.upgradeQualityNow() {
    val player = player ?: return
    val mediaId = player.currentMediaItem?.mediaId ?: return
    if (mediaId in NerdStats.racingLossless.value ||
        (upgradeJob?.isActive == true && upgradeFor == mediaId)
    ) {
        TrackLog.d("LilyBloom Music", "manual upgrade ignored for $mediaId: upgrade already running", about = mediaId)
        return
    }
    val remaining = manualUpgradeThrottle.tryAcquire(SystemClock.elapsedRealtime())
    if (remaining > 0) {
        TrackLog.d(
            "LilyBloom Music",
            "manual upgrade ignored for $mediaId: ${remaining}ms cooldown remaining",
            about = mediaId,
        )
        return
    }
    OriginalVersion.unpin(mediaId)
    SourceRegistry.clearCompletedAddonTrackCalls()
    QualityUpgrade.askByHand(mediaId)
    TrackLog.d("LilyBloom Music", "upgrade asked for by hand for $mediaId", about = mediaId)
    lookForBetterCopy(player)
}

/** Decides whether a track nothing resolved is worth a second look. */
internal suspend fun PlaybackService.adoptCachedTrack(mediaId: String, uri: Uri, durationSec: Int?): Boolean {
    val format = withContext(Dispatchers.Main) {
        player
            ?.takeIf { it.currentMediaItem?.mediaId == mediaId && audioFormatFor == mediaId }
            ?.audioFormat
    } ?: return false
    val mime = format.sampleMimeType ?: return false
    val videoId = uri.getQueryParameter("v") ?: return false
    val downloaded = com.lilybloom.music.download.Downloads.savedUri(this, videoId) != null
    if (downloaded) return false
    val target = SourceResolver.targetIn(uri)
    val expectedSec = target.durationSec
    if (TrackMatcher.isSevereMismatch(expectedSec, durationSec)) {
        TrackLog.w(
            "LilyBloom Music",
            "cached rendition duration mismatch: playing ${durationSec}s vs catalogue ${expectedSec}s for $videoId; discarding cache rendition",
            about = mediaId,
        )
        withContext(Dispatchers.IO) { AudioCache.discardRendition(uri) }
    }
    return QualityUpgrade.adoptUnresolved(
        mediaId = mediaId,
        uri = uri,
        target = target,
        playingMime = mime,
        playing = withContext(Dispatchers.IO) { cachedFloor(uri, format, durationSec) },
    )
}

/** How good the bytes already on disk are, in the only terms a track nothing resolved can. */
internal fun PlaybackService.cachedFloor(uri: Uri, format: Format, durationSec: Int?): StreamFormat? {
    format.bitrate.takeIf { it != Format.NO_VALUE && it > 0 }?.let {
        return StreamFormat(kbps = it / 1000)
    }
    val seconds = durationSec?.takeIf { it > 0 } ?: return null
    val bytes = AudioCache.contentLengthOf(uri).takeIf { it > 0 } ?: return null
    return StreamFormat(kbps = (bytes * 8 / seconds / 1000).toInt())
}

/** Replaces the playing track's audio with [stream], keeping the position. */
internal suspend fun PlaybackService.swapIn(mediaId: String, stream: SourceStream) {
    if (!SourceRegistry.permitsForPlayback(stream.sourceConfigId)) {
        TrackLog.d("LilyBloom Music", "upgrade dropped: the quality ceiling no longer allows its source", about = mediaId)
        return
    }
    val at = withContext(Dispatchers.Main) { swapPointFor(mediaId) } ?: return
    if (at.duration > 0 && at.duration - at.position < UPGRADE_MIN_REMAINING_MS) {
        TrackLog.d("LilyBloom Music", "upgrade abandoned: only ${at.duration - at.position}ms of the track left")
        return
    }

    val upgradedUri = QualityUpgrade.upgradedUri(at.uri)
    val alreadyFilled = QualityUpgrade.forcedStream(Uri.parse(upgradedUri))?.url == stream.url
    QualityUpgrade.force(mediaId, stream)
    val warmedThrough = auditionUpgrade(mediaId, at, upgradedUri, stream, alreadyFilled)
        ?.takeIf { SourceRegistry.permitsForPlayback(stream.sourceConfigId) }
    if (warmedThrough == null) {
        QualityUpgrade.forget(mediaId)
        withContext(Dispatchers.IO) { AudioCache.discardRendition(Uri.parse(upgradedUri)) }
        return
    }

    var waitedForCrossfade = 0L
    while (withContext(Dispatchers.Main) { crossfade?.isTransitioning() } == true &&
        waitedForCrossfade < UPGRADE_CROSSFADE_WAIT_TIMEOUT_MS
    ) {
        delay(UPGRADE_CROSSFADE_POLL_MS)
        waitedForCrossfade += UPGRADE_CROSSFADE_POLL_MS
    }

    withContext(Dispatchers.Main) { crossfade?.msSinceTransition() }?.let { since ->
        if (since < UPGRADE_AFTER_CROSSFADE_MS) {
            val settle = UPGRADE_AFTER_CROSSFADE_MS - since
            TrackLog.d("LilyBloom Music", "upgrade for $mediaId holding ${settle}ms; a transition just ended")
            delay(settle)
        }
    }

    withContext(Dispatchers.Main) {
        val now = swapPointFor(mediaId)
        if (crossfade?.isTransitioning() == true) {
            QualityUpgrade.shelve(mediaId, stream)
            TrackLog.d("LilyBloom Music", "upgrade for $mediaId shelved: a crossfade was still running")
            return@withContext
        }
        if (now == null) {
            QualityUpgrade.shelve(mediaId, stream)
            TrackLog.d("LilyBloom Music", "upgrade for $mediaId proved but the queue moved on; shelved")
            return@withContext
        }
        val player = player ?: return@withContext
        if (now.duration > 0 && now.duration - now.position < UPGRADE_MIN_REMAINING_MS) {
            TrackLog.d("LilyBloom Music", "upgrade abandoned: only ${now.duration - now.position}ms of the track left")
            QualityUpgrade.forget(mediaId)
            return@withContext
        }
        if (QualityUpgrade.forcedStream(Uri.parse(upgradedUri)) == null) {
            TrackLog.d("LilyBloom Music", "upgrade abandoned: its stream was dropped while it was being proved")
            return@withContext
        }
        if (now.position > warmedThrough) {
            TrackLog.d(
                "LilyBloom Music",
                "upgrade landing at ${now.position}ms, past the ${warmedThrough}ms warmed for it",
            )
        }

        val previousFormat = NerdStats.declaredFormat(mediaId)
        swappingMediaId = mediaId
        swapCutAt = SystemClock.elapsedRealtime()
        val upgradedMetadata = now.item.mediaMetadata.buildUpon()
            .setExtras(Bundle(now.item.mediaMetadata.extras ?: Bundle()).apply {
                putBoolean(EXTRA_QUALITY_UPGRADED, true)
            })
            .build()
        player.replaceMediaItem(
            player.currentMediaItemIndex,
            now.item.buildUpon()
                .setUri(upgradedUri)
                .setMediaMetadata(upgradedMetadata)
                .withResolvedStreamType(stream.url)
                .build(),
        )
        val upgradedSourceName = stream.sourceConfigId?.let { SourceRegistry.config(it)?.displayName }
            ?: "Upgrade"
        NerdStats.onSourceStream(mediaId, stream.format, upgradedSourceName)
        NerdStats.recordSource(mediaId, upgradedSourceName)
        player.seekTo(player.currentMediaItemIndex, now.position)
        player.prepare()
        QualityUpgrade.unshelve(mediaId)
        TrackLog.d("LilyBloom Music", "upgraded to ${stream.format.summary} at ${now.position}ms ($upgradedSourceName)")
        watchUpgrade(mediaId, now.uri, now.position, now.duration, previousFormat)
        if (QualityUpgrade.continueAfterLossySwap(mediaId)) {
            val firstPass = upgradeJob
            scope.launch {
                firstPass?.join()
                lookForBetterCopy(player)
            }
        }
        if (!ListenTogether.state.value.inParty) {
            launch(Dispatchers.IO) {
                AudioCache.warmRange(Uri.parse(upgradedUri), 0, ANALYSIS_HEAD_BYTES)
            }
        }
    }
}

/** Main thread. */
internal fun PlaybackService.swapPointFor(mediaId: String): SwapPoint? {
    val player = player ?: return null
    val item = player.currentMediaItem ?: return null
    if (item.mediaId != mediaId) return null
    val uri = item.localConfiguration?.uri?.toString() ?: return null
    if (uri.contains("${QualityUpgrade.MARKER}=hifi-")) return null
    if (OriginalVersion.isPinned(mediaId)) {
        TrackLog.d("LilyBloom Music", "no swap for $mediaId: it is held on the original", about = mediaId)
        return null
    }
    return SwapPoint(item, uri, player.currentPosition, player.duration)
}
