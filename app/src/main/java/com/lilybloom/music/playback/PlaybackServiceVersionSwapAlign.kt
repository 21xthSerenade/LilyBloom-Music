package com.lilybloom.music.playback

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.guava.await
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.innertube.PlaybackTracker
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.versionSwapTarget
import com.lilybloom.music.playback.smart.AutomixAnalysisSource
import com.lilybloom.music.playback.smart.VersionAudioAligner
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.CancellationException

internal fun PlaybackService.measureVersionAlignmentAsync(sourceSong: Song, targetSong: Song): Deferred<Long?> {
    val sourceId = sourceSong.videoId
    val targetId = targetSong.videoId
    val key = sourceId to targetId
    VersionAudioAligner.getCachedOffsetMs(sourceId, targetId)?.let { return CompletableDeferred(it) }
    versionAlignmentMeasurements[key]?.let { return it }
    val deferred = scope.async(Dispatchers.Main) {
        try {
            val sourceUri = Uri.parse(sourceSong.localUri ?: AutomixAnalysisSource.opusUri(sourceId))
            val targetUri = Uri.parse(targetSong.localUri ?: AutomixAnalysisSource.opusUri(targetId))
            withContext(Dispatchers.IO) {
                val sourceHead = async {
                    sourceSong.localUri != null ||
                        AudioCache.awaitAnalysisHead(sourceUri, ALIGNMENT_HEAD_TIMEOUT_MS)
                }
                val targetHead = async {
                    targetSong.localUri != null ||
                        AudioCache.awaitAnalysisHead(targetUri, ALIGNMENT_HEAD_TIMEOUT_MS)
                }
                val sourceReady = sourceHead.await()
                val targetReady = targetHead.await()
                if (!sourceReady || !targetReady) {
                    TrackLog.w(
                        "LilyBloom Music",
                        "version alignment head short on disk (source=$sourceReady, " +
                            "target=$targetReady) for '${sourceSong.title}'",
                        sourceId,
                    )
                }
            }
            withTimeoutOrNull(ALIGNMENT_MEASURE_TIMEOUT_MS) {
                VersionAudioAligner.findOffsetMs(
                    context = this@measureVersionAlignmentAsync,
                    sourceSong = sourceSong,
                    targetSong = targetSong,
                )
            }
        } finally {
            versionAlignmentMeasurements.remove(key)
        }
    }
    versionAlignmentMeasurements[key] = deferred
    return deferred
}

internal suspend fun PlaybackService.prepareVersionAlignment(
    sourceSong: Song,
    targetSong: Song,
    currentPosMs: Long,
): Long {
    val sourceId = sourceSong.videoId
    val targetId = targetSong.videoId

    VersionAudioAligner.getCachedOffsetMs(sourceId, targetId)?.let { cached ->
        val cachedToken = VersionAudioAligner.beginAttempt(sourceId, targetId)
        VersionAudioAligner.publishPhase(
            cachedToken,
            VersionAudioAligner.CutPhase.ALIGNED,
            cached,
            fromCache = true,
        )
        return cached
    }

    val token = VersionAudioAligner.beginAttempt(sourceId, targetId)
    try {
        VersionAudioAligner.publishPhase(token, VersionAudioAligner.CutPhase.FETCHING)
        val deferred = measureVersionAlignmentAsync(sourceSong, targetSong)
        VersionAudioAligner.publishPhase(token, VersionAudioAligner.CutPhase.MEASURING)
        val measured = deferred.await()
        if (measured == null) {
            TrackLog.w(
                "LilyBloom Music",
                "version alignment found nothing to measure for '${sourceSong.title}'; switching with no shift",
                sourceId,
            )
            VersionAudioAligner.publishPhase(token, VersionAudioAligner.CutPhase.FAILED)
            return 0L
        }
        VersionAudioAligner.publishPhase(token, VersionAudioAligner.CutPhase.ALIGNED, measured)
        return measured
    } catch (e: CancellationException) {
        VersionAudioAligner.publishPhase(token, VersionAudioAligner.CutPhase.FAILED)
        throw e
    }
}

/** Credits [incoming]'s configured audio format to its own current track. */
internal fun PlaybackService.adoptFormatOf(incoming: ExoPlayer) {
    if (incoming.audioFormat == null) return
    audioFormatFor = incoming.currentMediaItem?.mediaId
}

internal fun PlaybackService.adoptPlayerForVersionSwap(outgoing: ExoPlayer, incoming: ExoPlayer) {
    setSessionOwner(outgoing, owns = false)
    setSessionOwner(incoming, owns = true)

    outgoing.removeListener(playbackListener)
    outgoing.removeAnalyticsListener(formatListener)

    player = incoming
    spare = outgoing

    val heldFilter = activeFilter
    activeFilter = spareFilter
    spareFilter = heldFilter

    incoming.addListener(playbackListener)
    incoming.addAnalyticsListener(formatListener)
    adoptFormatOf(incoming)

    switchSessionPlayer(incoming, requireNotNull(crossfade))
    crossfade?.listenTo(incoming)

    outgoing.stop()
    outgoing.clearMediaItems()
    outgoing.volume = 1f

    swappingMediaId = null
    refreshCustomLayouts()

    onTrackBecameCurrent(
        incoming.currentMediaItem,
        previousEnded = false,
        reason = Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED,
        alreadyAudible = true,
    )
}

/** Reopens the current song through YouTube and remembers that choice. */
internal fun PlaybackService.revertCurrentToOriginal() {
    val activePlayer = player ?: return
    val index = activePlayer.currentMediaItemIndex
    if (index !in 0 until activePlayer.mediaItemCount) return
    val song = activePlayer.currentMediaItem?.toSong() ?: return
    if (!song.hasYouTubeOriginal() ||
        song.localUri != null ||
        OriginalVersion.isPinned(song.videoId)
    ) {
        return
    }

    OriginalVersion.pin(song.videoId)
    val position = activePlayer.currentPosition
    val wasPlaying = activePlayer.isPlaying
    swappingMediaId = song.videoId
    activePlayer.replaceMediaItem(index, song.toDirectYouTubeMediaItem())
    activePlayer.seekTo(index, position)
    if (wasPlaying) activePlayer.play()
    refreshCustomLayouts()
}

/** Swaps the current track to an alternate version (video/audio). */
internal fun PlaybackService.swapCurrentToVersion(args: Bundle) {
    val activePlayer = player ?: return
    val index = activePlayer.currentMediaItemIndex
    if (index !in 0 until activePlayer.mediaItemCount) return
    val song = activePlayer.currentMediaItem?.toSong() ?: return

    val targetVideoId = args.getString("targetVideoId")
    val targetIsVideo = args.getBoolean("targetIsVideo", false)

    if (targetVideoId == null) return
    if (targetVideoId == song.videoId && targetIsVideo == song.isVideo) return

    val position = activePlayer.currentPosition
    val wasPlaying = activePlayer.isPlaying
    if (ListenTogether.state.value.inParty ||
        crossfade?.isTransitioning() == true ||
        shouldDeferVersionSwap(remoteSpeakerActive = speakers.active)
    ) {
        publishSwapRejection(targetVideoId, versionSwapGeneration, "refused")
        return
    }
    swappingMediaId = targetVideoId
    PlaybackTracker.onVersionSwapped(song.videoId, targetVideoId)

    // Artwork hierarchy rides the swap: declared Audio artwork is
    // carried both ways, an original still only into Audio as proven.
    val targetSong = song.versionSwapTarget(targetVideoId, targetIsVideo)
    val currentItem = activePlayer.getMediaItemAt(index)
    val stamped = QueueShuffle.withQueueMetadata(
        targetSong.toMediaItem(),
        newEntryId = currentItem.queueEntryId,
        newCanonicalIndex = currentItem.canonicalIndex,
        newTier = currentItem.queueTier,
        newContextCycleId = currentItem.contextCycleId,
        newSetVideoId = song.setVideoId,
        newFeedbackToken = song.feedbackToken,
    )

    activePlayer.replaceMediaItem(index, stamped)
    transferServiceLyrics(song.videoId, targetVideoId)
    activePlayer.seekTo(index, position)
    if (wasPlaying) activePlayer.play()
    refreshCustomLayouts()
}
