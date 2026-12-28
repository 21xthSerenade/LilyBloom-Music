package com.lilybloom.music.playback

import android.os.Bundle
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.innertube.PlaybackTracker
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.versionSwapTarget
import com.lilybloom.music.playback.smart.VersionAudioAligner
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.lilybloom.music.ui.player.MusicVideoEngine

/**
 * Joins the shared single-flight measurement: eager preparation may
 * already be running it, and a tap promotes that same work instead of
 * decoding the heads a second time.
 */
internal fun PlaybackService.measureVersionAlignmentAsync(
    sourceSong: Song,
    targetSong: Song,
): Deferred<Long?> = VersionAudioAligner.measureAsync(this, sourceSong, targetSong)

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

/**
 * Applies a background measurement to the swap that joined it. Before
 * commit the pending swap reads the offset through [state]; after
 * commit the active deck is seeked by the correction, or held paused
 * when the musical target has not begun yet. Failure keeps the best
 * estimate silently: diagnostics only, never a toast.
 */
internal fun PlaybackService.watchAlignmentCorrection(
    deferred: Deferred<Long?>,
    state: AlignmentCorrectionState,
    generation: Int,
    sourceSong: Song,
    targetSong: Song,
    targetQueueEntryId: String?,
    countOutcome: Boolean,
) {
    scope.launch {
        val measured = try {
            deferred.await()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            null
        }
        fun record(stage: String, detail: String) {
            MusicVideoEngine.recordPreparation(
                MusicVideoEngine.preparation.value.readiness,
                stage,
                detail,
                officialVideoId = targetSong.videoId,
                sourceVideoId = sourceSong.videoId,
                queueEntryId = targetQueueEntryId,
            )
        }
        if (measured == null) {
            // Eager preparation counts its own outcome; count here only
            // when no eager watcher is running for the pair.
            if (countOutcome) {
                MusicVideoEngine.alignmentDiagnostics.onFailed()
                MusicVideoEngine.alignmentDiagnostics.onFallback()
            }
            record(
                "alignment-failed-fallback",
                "active swap keeps best estimate offsetMs=${state.effectiveOffsetMs}",
            )
            return@launch
        }
        state.measuredOffsetMs = measured
        if (countOutcome) {
            MusicVideoEngine.alignmentDiagnostics.onReady(beforeTap = false)
        }
        val applied = state.appliedOffsetMs
        if (applied == null) {
            record(
                "alignment-ready",
                "source=measured offsetMs=$measured beforeTap=false " +
                    "appliedTo=${if (state.aborted) "cache-only" else "pending-swap"}",
            )
            return@launch
        }
        val active = player ?: return@launch
        val current = active.currentMediaItem
        if (!shouldApplyAlignmentCorrection(
                generation = generation,
                currentGeneration = versionSwapGeneration,
                activeMediaId = current?.mediaId,
                targetMediaId = targetSong.videoId,
                activeQueueEntryId = current?.queueEntryId,
                targetQueueEntryId = targetQueueEntryId,
            )
        ) {
            record(
                "alignment-ready",
                "source=measured offsetMs=$measured beforeTap=false appliedTo=cache-only-stale",
            )
            return@launch
        }
        val target = alignmentCorrectionTargetMs(
            currentPositionMs = active.currentPosition,
            appliedOffsetMs = applied,
            measuredOffsetMs = measured,
        )
        if (target == null &&
            kotlin.math.abs(measured - applied) > ALIGNMENT_CORRECTION_MAX_MS
        ) {
            // Keep the landed mapping: an implausible delta must not
            // rewind the deck or the lyric timeline with it.
            state.measuredOffsetMs = applied
            record(
                "alignment-applied-active",
                "offsetMs=$measured implausible delta ${measured - applied}ms; ignored",
            )
            return@launch
        }
        state.appliedOffsetMs = measured
        if (target == null) {
            record(
                "alignment-applied-active",
                "offsetMs=$measured correction within ${ALIGNMENT_CORRECTION_MIN_MS}ms; no seek",
            )
            return@launch
        }
        MusicVideoEngine.alignmentDiagnostics.onAppliedToActiveSwap()
        if (target < -1_000L && active.currentPosition > 20_000L) {
            // A correction that would rewind a song already well
            // underway to 0 is a bad measurement, not an intro hold.
            record(
                "alignment-applied-active",
                "offsetMs=$measured implausible hold at ${active.currentPosition}ms; ignored",
            )
            return@launch
        }
        if (target < -1_000L) {
            // The swap landed before the target content begins: hold it
            // at its first frame until the musical boundary, instead of
            // playing the shared stretch early.
            val holdMs = -target
            val wasPlaying = active.playWhenReady
            active.seekTo(active.currentMediaItemIndex, 0L)
            if (wasPlaying) active.pause()
            record(
                "alignment-applied-active",
                "offsetMs=$measured holdMs=$holdMs held at target start",
            )
            if (wasPlaying) {
                delay(holdMs)
                val resumed = player
                if (resumed === active &&
                    generation == versionSwapGeneration &&
                    resumed.currentMediaItem?.mediaId == targetSong.videoId &&
                    !resumed.playWhenReady && !manuallyPaused &&
                    resumed.currentPosition <= 500L
                ) {
                    resumed.play()
                }
            }
        } else {
            val duration = active.duration
            val clamped = if (duration > 500L) {
                target.coerceIn(0L, duration - 250L)
            } else {
                target.coerceAtLeast(0L)
            }
            active.seekTo(active.currentMediaItemIndex, clamped)
            record(
                "alignment-applied-active",
                "offsetMs=$measured seekToMs=${target.coerceAtLeast(0L)}",
            )
        }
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
    // The picture engine must never keep reading the outgoing deck,
    // which is stopped and cleared below.
    MusicVideoEngine.playbackPlayer = incoming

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
