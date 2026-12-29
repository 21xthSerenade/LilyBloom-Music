package com.lilybloom.music.playback

import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.innertube.StreamResolver
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.sources.SourceStream
import com.lilybloom.music.playback.smart.VersionAudioAligner
import com.lilybloom.music.ui.player.MusicVideoEngine
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException


/** Where the playing track stands, read off the player in one hop. */
internal class SwapPoint(
    val item: MediaItem,
    val uri: String,
    val position: Long,
    val duration: Long,
)

/** How an audition in progress is coming along — see [auditionUpgrade]. */
internal sealed interface Audition {
    data object Waiting : Audition

    /** Good, and buffered through this position in the track. */
    class Ready(val bufferedTo: Long) : Audition

    class Rejected(val why: String) : Audition
}

/** What [resolveWithModulePriority] settled on. */
internal sealed interface Resolved {
    data class Module(val stream: SourceStream) : Resolved
    data class YouTube(val url: String) : Resolved
}

/** Depth, rate and channel count for one stream, taken from the stream. */
internal class Measured(
    val sampleRateHz: Int?,
    val channels: Int?,
    val bitDepth: Int?,
) {
    /** What the samples cost per second once decoded. */
    val pcmBitrateKbps: Int?
        get() {
            val depth = bitDepth ?: return null
            val rate = sampleRateHz ?: return null
            val ch = channels ?: return null
            return (depth.toLong() * rate * ch / 1000).toInt().takeIf { it > 0 }
        }
}

/** Sample rate, channel count and bit depth as a FLAC STREAMINFO block states them. */
internal class FlacStreamInfo(val sampleRateHz: Int, val channels: Int, val bitDepth: Int)

/** The live queue as a swap fingerprint; see [QueueFingerprint]. */
internal fun PlaybackService.queueFingerprintOf(deck: Player): QueueFingerprint = QueueFingerprint(
    entries = (0 until deck.mediaItemCount).map { index ->
        val item = deck.getMediaItemAt(index)
        QueueFingerprintEntry(
            mediaId = item.mediaId,
            queueEntryId = item.queueEntryId,
            tier = item.queueTier,
            canonicalIndex = item.canonicalIndex,
            contextCycleId = item.contextCycleId,
        )
    },
    currentIndex = deck.currentMediaItemIndex,
    repeatMode = deck.repeatMode,
)

internal fun PlaybackService.publishSwapRejection(targetId: String, generation: Int, reason: String) {
    if (generation == versionSwapSuppressedRejectionGeneration) return
    if (!shouldPublishSwapRejection(generation, versionSwapGeneration)) return
    AppSettings.versionSwapRejection.value =
        VersionSwapRejection(targetId, generation, reason)
    AppSettings.versionSwapRejected.value = targetId
}

/** Moves service lyric ownership across a committed version swap. */
internal fun PlaybackService.transferServiceLyrics(sourceId: String, targetId: String) {
    when {
        serviceLyricsFor == sourceId -> {
            // The document origin stays put across repeated swaps;
            // swapping back home makes the lines native again.
            serviceLyricsPairFrom = when (serviceLyricsPairFrom) {
                targetId -> null
                null -> sourceId
                else -> serviceLyricsPairFrom
            }
            serviceLyricsFor = targetId
        }
        // Fetch still in flight for the source cut: ownership crosses
        // now, and the completion lands on the target, not a refetch.
        serviceLyricsJobFor == sourceId &&
            serviceLyricsJob?.isActive == true -> {
            serviceLyricsPairFrom = sourceId
            serviceLyricsFor = targetId
        }
        else -> Unit
    }
}

/** Seamlessly transitions between two versions/sources of the same track (e.g. switching. */
internal fun PlaybackService.smoothSwapCurrentTrackVersion(
    targetMediaItem: MediaItem,
    onSwapCommitted: (() -> Unit)? = null,
): Boolean {
    val activePlayer = player ?: return false
    val currentIndex = activePlayer.currentMediaItemIndex
    if (currentIndex !in 0 until activePlayer.mediaItemCount) return false
    val currentItem = activePlayer.currentMediaItem ?: return false
    if (ListenTogether.state.value.inParty) {
        TrackLog.d("LilyBloom Music", "version swap ignored: in a Listen Together party", about = currentItem.mediaId)
        return false
    }
    if (crossfade?.isTransitioning() == true) {
        TrackLog.d("LilyBloom Music", "version swap deferred: Automix is mid-transition", about = currentItem.mediaId)
        return false
    }
    if (shouldDeferVersionSwap(remoteSpeakerActive = speakers.active)) {
        TrackLog.d("LilyBloom Music", "version swap deferred: remote speaker is active", about = currentItem.mediaId)
        return false
    }

    val sourceSong = currentItem.toSong()
    // Same logical track: queue identity and playlist-slot identity move
    // as one transaction; the target row's own values never leak in.
    val stampedTarget = QueueShuffle.withQueueMetadata(
        targetMediaItem,
        newEntryId = currentItem.queueEntryId,
        newCanonicalIndex = currentItem.canonicalIndex,
        newTier = currentItem.queueTier,
        newContextCycleId = currentItem.contextCycleId,
        newSetVideoId = sourceSong.setVideoId,
        newFeedbackToken = sourceSong.feedbackToken,
    )
    val targetSong = stampedTarget.toSong()
    if (sourceSong.videoId == targetSong.videoId &&
        sourceSong.isVideo != targetSong.isVideo
    ) {
        val position = activePlayer.currentPosition
        val wasPlaying = activePlayer.isPlaying
        val volume = activePlayer.volume
        activePlayer.replaceMediaItem(currentIndex, stampedTarget)
        activePlayer.seekTo(currentIndex, position)
        activePlayer.volume = volume
        if (wasPlaying) activePlayer.play()
        setupLoudness(targetSong.videoId)
        return true
    }
    val fingerprint = queueFingerprintOf(activePlayer)
    // Keep the first-heard cut as anchor so returning to it is exact.
    val pair = versionPairLoudness
    val samePair = pair != null &&
        setOf(pair.anchorId, pair.otherId) == setOf(sourceSong.videoId, targetSong.videoId)
    if (!samePair) {
        versionPairLoudness = VersionPairLoudness(
            anchorId = sourceSong.videoId,
            anchorDb = StreamResolver.loudnessDbFor(sourceSong.videoId),
            otherId = targetSong.videoId,
        )
    }
    val officialMap = YtMusicRepository.versionTimeMap(sourceSong.videoId, targetSong.videoId)
    val measureAlignment = officialMap == null && AppSettings.smartVersionAlignment.value
    // First Video swap, unmeasured: land now, measure in the background.
    val backgroundAlignment = measureAlignment && !versionAlignmentBlocksSwap(
        toVideo = targetSong.isVideo,
        smartAlignment = true,
        hasOfficialMap = false,
        hasCachedOffset = VersionAudioAligner
            .getCachedOffsetMs(sourceSong.videoId, targetSong.videoId) != null,
    )
    val holdsSwitchBar = (measureAlignment && !backgroundAlignment) || officialMap != null

    versionSwapJob?.cancel()
    val generation = ++versionSwapGeneration
    logVersionSwapVolume(
        "accepted", generation, sourceSong.videoId, sourceSong.isVideo,
        targetSong.videoId, targetSong.isVideo, "pending",
    )
    versionSwapJob = scope.launch(Dispatchers.Main) {
        val mediaId = stampedTarget.mediaId
        swappingMediaId = mediaId
        if (holdsSwitchBar) {
            AppSettings.versionAlignmentInProgress.value = true
        }
        var standbyPlayer: ExoPlayer? = null
        var adopted = false
        var committed = false
        var abortReason: String? = null
        var activeVolumeBeforeFade = versionSwapBaselineVolume(
            versionSwapBaselineVolume,
            activePlayer.volume,
        )
        var standbyVolumeBeforeFade = 1f
        var standbyTouched = false
        var fadeStarted = false
        val alignmentCorrection = AlignmentCorrectionState()
        var landedOffsetMs = 0L

        fun recordAlignment(stage: String, detail: String) {
            MusicVideoEngine.recordPreparation(
                MusicVideoEngine.preparation.value.readiness,
                stage,
                detail,
                officialVideoId = targetSong.videoId,
                sourceVideoId = sourceSong.videoId,
                queueEntryId = stampedTarget.queueEntryId,
            )
        }

        // A measurement that landed during the fade was seen by the
        // watcher before commit; correct from the landed offset now.
        fun correctIfMeasuredAfterCommit() {
            val measured = alignmentCorrection.measuredOffsetMs ?: return
            val applied = alignmentCorrection.appliedOffsetMs ?: return
            if (measured == applied) return
            watchAlignmentCorrection(
                deferred = CompletableDeferred(measured),
                state = alignmentCorrection,
                generation = generation,
                sourceSong = sourceSong,
                targetSong = targetSong,
                targetQueueEntryId = stampedTarget.queueEntryId,
                countOutcome = false,
            )
        }

        fun queueStillMatches(): Boolean =
            player === activePlayer &&
                fingerprint.matches(queueFingerprintOf(activePlayer))

        // Poll loops check the O(1) anchor; commit points keep the
        // full O(queue) fingerprint, so no edit slips through.
        fun queueAnchorMatches(): Boolean {
            if (player !== activePlayer) return false
            val index = activePlayer.currentMediaItemIndex
            val current = activePlayer.currentMediaItem?.let { item ->
                QueueFingerprintEntry(
                    mediaId = item.mediaId,
                    queueEntryId = item.queueEntryId,
                    tier = item.queueTier,
                    canonicalIndex = item.canonicalIndex,
                    contextCycleId = item.contextCycleId,
                )
            }
            return fingerprint.matchesAnchor(
                mediaItemCount = activePlayer.mediaItemCount,
                currentIndex = index,
                repeatMode = activePlayer.repeatMode,
                current = current,
            )
        }

        try {
            val startPosition = activePlayer.currentPosition
            when {
                backgroundAlignment -> {
                    // Join the eager measurement if it is already
                    // running; land on the best estimate now and let
                    // the watcher correct this same swap when it lands.
                    val eagerRunning = MusicVideoEngine.alignmentPair ==
                        (sourceSong.videoId to targetSong.videoId) &&
                        MusicVideoEngine.alignmentJob?.isActive == true
                    val deferred = measureVersionAlignmentAsync(sourceSong, targetSong)
                    MusicVideoEngine.alignmentDiagnostics.onFallback()
                    recordAlignment(
                        "alignment-fallback-pending",
                        "joinedEager=$eagerRunning bestEstimateOffsetMs=0",
                    )
                    watchAlignmentCorrection(
                        deferred = deferred,
                        state = alignmentCorrection,
                        generation = generation,
                        sourceSong = sourceSong,
                        targetSong = targetSong,
                        targetQueueEntryId = stampedTarget.queueEntryId,
                        countOutcome = !eagerRunning,
                    )
                }
                measureAlignment -> alignmentCorrection.measuredOffsetMs =
                    prepareVersionAlignment(sourceSong, targetSong, startPosition)
                else -> Unit
            }
            // Musical position in the target cut, extrapolated outside
            // shared stretches; negative while the target has no
            // content for the source position yet.
            fun musicalPosition(pos: Long): Long =
                officialMap?.mapMusical(pos)
                    ?: pos + alignmentCorrection.effectiveOffsetMs
            // Seek target: the held first frame while waiting, else the
            // musical position itself. Never a locked playing 0.
            fun alignedPosition(pos: Long): Long =
                officialMap?.holdPositionMsAt(pos)
                    ?: (pos + alignmentCorrection.effectiveOffsetMs).coerceAtLeast(0L)
            fun alignmentHoldMs(): Long =
                officialMap?.holdMsAt(activePlayer.currentPosition)
                    ?: alignmentHoldMs(
                        activePlayer.currentPosition,
                        alignmentCorrection.effectiveOffsetMs,
                    )

            /**
             * Holds the swap on the Audio master clock until the target
             * content begins (instrumental intro or exhausted gap), so
             * the shared stretch never starts early. False when the
             * queue moved on while holding.
             */
            suspend fun awaitMusicalBoundary(): Boolean {
                var recorded = false
                while (isActive) {
                    if (!queueAnchorMatches()) return false
                    val hold = alignmentHoldMs()
                    if (hold <= 0L) return true
                    if (!recorded) {
                        recorded = true
                        recordAlignment(
                            "alignment-hold",
                            "holdMs=$hold sourceMs=${activePlayer.currentPosition} " +
                                "musicalMs=${musicalPosition(activePlayer.currentPosition)}",
                        )
                    }
                    delay(hold.coerceIn(50L, 250L))
                }
                return false
            }
            if (officialMap != null) {
                val mapped = musicalPosition(startPosition)
                VersionAudioAligner.publishPhase(
                    VersionAudioAligner.beginAttempt(sourceSong.videoId, targetSong.videoId),
                    VersionAudioAligner.CutPhase.ALIGNED,
                    mapped - startPosition,
                )
                TrackLog.d(
                    "LilyBloom Music",
                    "version swap using YouTube's time map: ${startPosition}ms -> ${mapped}ms",
                    about = sourceSong.videoId,
                )
            }

            if (!isActive || !queueStillMatches()) {
                abortReason = "queue changed before prepare"
                return@launch
            }

            standbyPlayer = spare
            val canCrossfade = standbyPlayer != null &&
                (activePlayer.isPlaying || activePlayer.playbackState == Player.STATE_READY)

            if (!canCrossfade || standbyPlayer == null) {
                if (!awaitMusicalBoundary()) {
                    abortReason = "queue changed during alignment hold"
                    return@launch
                }
                val pos = alignedPosition(activePlayer.currentPosition)
                val wasPlaying = activePlayer.playWhenReady
                alignmentCorrection.appliedOffsetMs =
                    alignmentCorrection.effectiveOffsetMs
                activePlayer.replaceMediaItem(currentIndex, stampedTarget)
                activePlayer.seekTo(currentIndex, pos)
                if (wasPlaying) activePlayer.play()
                transferServiceLyrics(sourceSong.videoId, targetSong.videoId)
                committed = true
                correctIfMeasuredAfterCommit()
                onSwapCommitted?.invoke()
                onTrackBecameCurrent(
                    stampedTarget,
                    previousEnded = false,
                    reason = Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED,
                    alreadyAudible = true,
                )
                refreshCustomLayouts()
                return@launch
            }
            val standby = standbyPlayer

            // Build replacement playlist for standby player
            val newItems = (0 until activePlayer.mediaItemCount).map { i ->
                if (i == currentIndex) stampedTarget else activePlayer.getMediaItemAt(i)
            }
            val alignedStartPos = alignedPosition(activePlayer.currentPosition)

            standbyVolumeBeforeFade = versionSwapBaselineVolume(
                versionSwapBaselineVolume,
                standby.volume,
            )
            standbyTouched = true
            standby.stop()
            standby.clearMediaItems()
            standby.skipSilenceEnabled = activePlayer.skipSilenceEnabled
            standby.repeatMode = activePlayer.repeatMode
            standby.shuffleModeEnabled = false
            standby.setToneAwareSpeed(AppSettings.playbackSpeed.value)
            standby.volume = 0f
            standby.setMediaItems(newItems, currentIndex, alignedStartPos)
            spareLoudness().track(mediaId, nextMediaIdOf(standby))
            standby.playWhenReady = false
            standby.prepare()

            val timeoutAt = SystemClock.elapsedRealtime() + 7_000L
            var isReady = false
            while (isActive && SystemClock.elapsedRealtime() < timeoutAt) {
                if (!queueAnchorMatches()) {
                    abortReason = "queue changed during prepare"
                    return@launch
                }
                if (standby.playbackState == Player.STATE_READY) {
                    isReady = true
                    break
                }
                if (standby.playbackState == Player.STATE_IDLE && standby.playerError != null) {
                    break
                }
                delay(20)
            }

            if (!isReady) {
                if (!isActive || !queueStillMatches()) {
                    abortReason = "queue changed before direct apply"
                    return@launch
                }
                TrackLog.w("LilyBloom Music", "version swap standby player failed to prepare, applying directly", about = mediaId)
                standby.stop()
                standby.clearMediaItems()
                standby.volume = standbyVolumeBeforeFade
                if (!awaitMusicalBoundary()) {
                    abortReason = "queue changed during alignment hold"
                    return@launch
                }
                val pos = alignedPosition(activePlayer.currentPosition)
                alignmentCorrection.appliedOffsetMs =
                    alignmentCorrection.effectiveOffsetMs
                activePlayer.replaceMediaItem(currentIndex, stampedTarget)
                activePlayer.seekTo(currentIndex, pos)
                if (activePlayer.playWhenReady) activePlayer.play()
                transferServiceLyrics(sourceSong.videoId, targetSong.videoId)
                committed = true
                correctIfMeasuredAfterCommit()
                onSwapCommitted?.invoke()
                onTrackBecameCurrent(
                    stampedTarget,
                    previousEnded = false,
                    reason = Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED,
                    alreadyAudible = true,
                )
                refreshCustomLayouts()
                return@launch
            }

            if (!awaitMusicalBoundary()) {
                abortReason = "queue changed during alignment hold"
                return@launch
            }
            standby.seekTo(currentIndex, alignedPosition(activePlayer.currentPosition))
            landedOffsetMs = alignmentCorrection.effectiveOffsetMs

            val willPlay = activePlayer.playWhenReady
            if (willPlay) {
                standby.play()
                val runningTimeout = SystemClock.elapsedRealtime() + 600L
                while (isActive && !standby.isPlaying && SystemClock.elapsedRealtime() < runningTimeout) {
                    delay(10)
                }
                if (standby.isPlaying) {
                    standby.seekTo(currentIndex, alignedPosition(activePlayer.currentPosition))
                    landedOffsetMs = alignmentCorrection.effectiveOffsetMs
                    val resyncTimeout = SystemClock.elapsedRealtime() + 300L
                    while (isActive && standby.playbackState != Player.STATE_READY && SystemClock.elapsedRealtime() < resyncTimeout) {
                        delay(10)
                    }
                }
            } else {
                val seekTimeout = SystemClock.elapsedRealtime() + 400L
                while (isActive && standby.playbackState != Player.STATE_READY && SystemClock.elapsedRealtime() < seekTimeout) {
                    delay(10)
                }
            }

            if (!isActive || !queueStillMatches()) {
                abortReason = "queue changed before fade"
                return@launch
            }

            val swapCrossfadeMs = 550L
            val fadeStart = SystemClock.elapsedRealtime()
            activeVolumeBeforeFade = versionSwapBaselineVolume(
                versionSwapBaselineVolume,
                activePlayer.volume,
            )
            versionSwapBaselineVolume = activeVolumeBeforeFade
            fadeStarted = true
            logVersionSwapVolume(
                "fade-start", generation, sourceSong.videoId, sourceSong.isVideo,
                targetSong.videoId, targetSong.isVideo, "crossfade",
            )
            if (!holdsSwitchBar) {
                AppSettings.smartMixInProgress.value = true
            }

            while (isActive) {
                val elapsed = SystemClock.elapsedRealtime() - fadeStart
                val progress = (elapsed.toFloat() / swapCrossfadeMs).coerceIn(0f, 1f)

                if (!queueAnchorMatches()) {
                    abortReason = "queue changed during fade"
                    return@launch
                }

                if (standby.playWhenReady != activePlayer.playWhenReady) {
                    standby.playWhenReady = activePlayer.playWhenReady
                }

                // Same track on both decks: linear fade keeps amplitude flat.
                standby.volume = progress * activeVolumeBeforeFade
                activePlayer.volume = (1f - progress) * activeVolumeBeforeFade
                loudnessA.setBlendTrim(1f)
                loudnessB.setBlendTrim(1f)

                if (progress >= 1f) break
                delay(16)
            }

            if (!isActive || !queueStillMatches()) {
                abortReason = "queue changed before adopt"
                return@launch
            }
            transferServiceLyrics(sourceSong.videoId, targetSong.videoId)
            // The offset this deck actually landed with; a measurement
            // finishing after adopt corrects from exactly this figure.
            alignmentCorrection.appliedOffsetMs = landedOffsetMs
            // Adopt incoming player cleanly
            adopted = true
            adoptPlayerForVersionSwap(outgoing = activePlayer, incoming = standby)
            committed = true
            correctIfMeasuredAfterCommit()
            onSwapCommitted?.invoke()
        } catch (cancelled: CancellationException) {
            if (!committed) abortReason = "cancelled"
            throw cancelled
        } catch (failure: Exception) {
            if (!committed) abortReason = "failed: ${failure.message}"
            TrackLog.w(
                "LilyBloom Music",
                "version swap failed: ${failure.message}",
                about = sourceSong.videoId,
            )
        } finally {
            if (!committed) alignmentCorrection.aborted = true
            if (shouldRestoreSwapVolume(generation, versionSwapGeneration, adopted)) {
                // Every non-adopt exit restores the audible deck; a newer
                // swap owns both decks and is never touched from here.
                if (fadeStarted) activePlayer.volume = activeVolumeBeforeFade
                standbyPlayer?.takeIf { standbyTouched }?.let { standby ->
                    if (!committed) {
                        standby.stop()
                        standby.clearMediaItems()
                    }
                    standby.volume = standbyVolumeBeforeFade
                }
                loudnessA.setBlendTrim(1f)
                loudnessB.setBlendTrim(1f)
                if (swappingMediaId == mediaId) swappingMediaId = null
            }
            if (generation == versionSwapGeneration) {
                versionSwapBaselineVolume = null
            }
            if (shouldClearVersionSwapUiState(generation, versionSwapGeneration)) {
                if (!holdsSwitchBar) {
                    AppSettings.smartMixInProgress.value = false
                }
                AppSettings.versionAlignmentInProgress.value = false
            }
            logVersionSwapVolume(
                "finished", generation, sourceSong.videoId, sourceSong.isVideo,
                targetSong.videoId, targetSong.isVideo,
                if (committed) "committed" else abortReason ?: "not-committed",
            )
            if (committed && generation == versionSwapGeneration) {
                scope.launch {
                    delay(600L)
                    if (generation == versionSwapGeneration) {
                        logVersionSwapVolume(
                            "settled", generation, sourceSong.videoId, sourceSong.isVideo,
                            targetSong.videoId, targetSong.isVideo, "committed",
                        )
                    }
                }
            }
            abortReason?.let { reason ->
                if (!committed) publishSwapRejection(mediaId, generation, reason)
            }
        }
    }
    return true
}
