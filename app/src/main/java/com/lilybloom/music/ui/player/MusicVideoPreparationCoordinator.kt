@file:OptIn(androidx.media3.common.util.UnstableApi::class)
package com.lilybloom.music.ui.player

import android.content.Context
import androidx.media3.common.Player
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.VideoQualityMode
import com.lilybloom.music.playback.smart.VersionAudioAligner
import kotlinx.coroutines.CancellationException
import android.app.ActivityManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal data class VideoPreparationIdentity(
    val sourceVideoId: String,
    val queueEntryId: String?,
    val isVideo: Boolean,
)

internal fun videoPreparationIdentity(song: Song): VideoPreparationIdentity =
    VideoPreparationIdentity(song.videoId, song.queueEntryId, song.isVideo)

internal fun shouldStartVideoPreparation(
    current: VideoPreparationIdentity?,
    next: VideoPreparationIdentity,
    jobActive: Boolean,
    candidateKnown: Boolean,
    candidateUnavailable: Boolean = false,
): Boolean = current != next || (!jobActive && !candidateKnown && !candidateUnavailable)

internal fun MusicVideoEngine.clearOfficialCandidateUnavailable(
    sourceVideoId: String,
    queueEntryId: String?,
) {
    if (isOfficialCandidateUnavailable(sourceVideoId, queueEntryId)) {
        preparationCandidateUnavailable = null
    }
}

internal fun MusicVideoEngine.isOfficialCandidateUnavailable(
    sourceVideoId: String,
    queueEntryId: String?,
): Boolean = preparationCandidateUnavailable?.let {
    it.sourceVideoId == sourceVideoId &&
        !com.lilybloom.music.playback.queueEntriesProveMismatch(it.queueEntryId, queueEntryId)
} == true

internal fun isCurrentVideoPreparation(
    generation: Int,
    currentGeneration: Int,
    identity: VideoPreparationIdentity?,
    currentIdentity: VideoPreparationIdentity?,
): Boolean = generation == currentGeneration && identity != null && identity == currentIdentity

/**
 * Playback-owned eager preparation. The service reports transitions and
 * playing state; Portrait and Glass Stage only observe the same session.
 */
internal fun MusicVideoEngine.onPlaybackTransition(
    context: Context,
    player: Player?,
    song: Song?,
    reason: Int,
) {
    appContext = context.applicationContext
    playbackPlayer = player
    if (song == null || song.localUri != null || song.isPodcast) {
        supersedePreparation("no eligible track")
        return
    }
    val identity = videoPreparationIdentity(song)
    if (!shouldStartVideoPreparation(
            preparationIdentity,
            identity,
            preparationJob?.isActive == true,
            preparationCandidate != null,
            preparationCandidateUnavailable == identity,
        )
    ) {
        recordPreparation(
            _preparation.value.readiness,
            "preparation-idempotent",
            "reason=$reason",
            sourceVideoId = song.videoId,
            queueEntryId = song.queueEntryId,
        )
        return
    }
    supersedePreparation("track transition")
    preparationGeneration++
    val generation = preparationGeneration
    preparationIdentity = identity
    preparationSource = song
    preparationCandidate = null
    preparationCandidateUnavailable = null
    preparationForeground = false
    if (currentVideoQualityMode() == VideoQualityMode.OFF &&
        surfaces.none { it.priority > 0 }
    ) {
        preparationCandidate = song.takeIf { it.isVideo }
        recordPreparation(
            VideoReadiness.CANDIDATE_FOUND,
            "video-preparation-off",
            "no preparation before Video tap",
            officialVideoId = preparationCandidate?.videoId,
            sourceVideoId = song.videoId,
            queueEntryId = song.queueEntryId,
            trackGeneration = generation,
        )
        return
    }
    recordPreparation(
        VideoReadiness.SEARCHING,
        "video-candidate-search-start",
        "reason=$reason isVideo=${song.isVideo}",
        officialVideoId = null,
        sourceVideoId = song.videoId,
        queueEntryId = song.queueEntryId,
        trackGeneration = generation,
    )
    preparationJob = scope.launch {
        var resolveFailed = false
        val candidate = try {
            if (song.isVideo) song else YtMusicRepository.resolveVideo(song)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            resolveFailed = true
            if (isCurrentVideoPreparation(generation, preparationGeneration, identity, preparationIdentity)) {
                recordPreparation(
                    VideoReadiness.FAILED,
                    "video-candidate-search-failed",
                    failure.javaClass.simpleName,
                    officialVideoId = null,
                    sourceVideoId = song.videoId,
                    queueEntryId = song.queueEntryId,
                    trackGeneration = generation,
                )
            }
            null
        }
        if (!isCurrentVideoPreparation(generation, preparationGeneration, identity, preparationIdentity)) {
            TrackLog.d(TAG, "video preparation superseded before candidate", about = song.videoId)
            return@launch
        }
        if (candidate == null) {
            // Only a completed lookup may mark the candidate unavailable;
            // a transient failure must not lock out the explicit tap.
            if (!resolveFailed) preparationCandidateUnavailable = identity
            recordPreparation(
                VideoReadiness.FAILED,
                "video-candidate-not-found",
                "official candidate unavailable",
                officialVideoId = null,
                sourceVideoId = song.videoId,
                queueEntryId = song.queueEntryId,
                trackGeneration = generation,
            )
            return@launch
        }
        preparationCandidate = candidate
        recordPreparation(
            VideoReadiness.CANDIDATE_FOUND,
            "video-candidate-found",
            "official=${candidate.isOfficialMusicVideo}",
            officialVideoId = candidate.videoId,
            sourceVideoId = song.videoId,
            queueEntryId = song.queueEntryId,
            trackGeneration = generation,
        )
        if (playbackPlayer?.isPlaying == true || controller?.isPlaying == true) {
            continuePreparationAfterCandidate(generation, identity, candidate)
        }
    }
}

internal fun MusicVideoEngine.onPlaybackPlayingChanged(
    context: Context,
    player: Player?,
    song: Song?,
    isPlaying: Boolean,
) {
    appContext = context.applicationContext
    playbackPlayer = player
    if (song != null && preparationIdentity != videoPreparationIdentity(song)) {
        onPlaybackTransition(context, player, song, reason = -1)
    }
    if (!isPlaying) {
        recordPreparation(
            _preparation.value.readiness,
            "audio-paused",
            "speculative work stopped immediately",
        )
        onPreparationPaused()
        return
    }
    recordPreparation(
        _preparation.value.readiness,
        "audio-track-start",
        "positionMs=${player?.currentPosition ?: controller?.currentPosition ?: -1L}",
    )
    val candidate = preparationCandidate
    val identity = preparationIdentity
    if (candidate != null && identity != null) {
        continuePreparationAfterCandidate(
            preparationGeneration,
            identity,
            candidate,
            foreground = preparationForeground && surfaces.isNotEmpty(),
        )
    } else if (identity != null && preparationCandidateUnavailable != identity &&
        !(currentVideoQualityMode() == VideoQualityMode.OFF &&
            surfaces.none { it.priority > 0 })
    ) {
        // Pause stopped the candidate search before it landed; resume
        // restarts it, while a known candidate above joins cached work.
        preparationSource?.let { source ->
            onPlaybackTransition(context, player, source, reason = -3)
        }
    }
}

/**
 * Alignment runs beside stream preparation from the moment the
 * candidate is known and the track is playing, so a Video tap usually
 * lands on a measured offset instead of starting the measurement. The
 * measurement itself is the shared single flight a tap joins. A tap
 * never waits for it: activation locks the best mapping known then
 * (map, cached offset, or raw fallback) for that load generation,
 * and a late result replaces a locked fallback with exactly one
 * controlled correction. Audio stays master; no lyric refetch.
 */
internal fun MusicVideoEngine.startEagerAlignment(
    generation: Int,
    identity: VideoPreparationIdentity,
    candidate: Song,
    allowMeasurement: Boolean = true,
) {
    if (!isCurrentVideoPreparation(generation, preparationGeneration, identity, preparationIdentity)) return
    val source = preparationSource ?: return
    val pair = source.videoId to candidate.videoId
    val key = VideoAlignmentKey(
        preparationGeneration = generation,
        sourceVideoId = source.videoId,
        candidateVideoId = candidate.videoId,
        queueEntryId = identity.queueEntryId,
    )
    val existing = videoAlignment.snapshot?.takeIf { it.key == key }
    val officialMap = YtMusicRepository.versionTimeMap(source.videoId, candidate.videoId)
    // A late official map outranks an in-flight measurement; joining
    // that measurement must not hide it from controlled correction.
    if (officialMap == null &&
        existing?.measurementInFlight == true && alignmentJob?.isActive == true
    ) {
        if (preparationForeground && alignmentJoinRecordedPair != pair) {
            alignmentJoinRecordedPair = pair
            alignmentDiagnostics.onJoinedOnTap()
            videoAlignment.markTapped(key)
            publishVideoAlignment()
            recordPreparation(
                _preparation.value.readiness,
                "alignment-join-promote",
                "tap joins eager measurement state=${existing.state} " +
                    "strategy=locked-fallback-one-correction",
                officialVideoId = candidate.videoId,
                sourceVideoId = source.videoId,
                queueEntryId = identity.queueEntryId,
                trackGeneration = generation,
            )
        }
        return
    }
    if (existing?.measurementInFlight == true) {
        // The watcher died with a pause or downgrade; the snapshot
        // falls back honestly so this call can restart measurement.
        videoAlignment.onMeasurementCancelled(key)
        publishVideoAlignment()
    }
    val cachedOffset = VersionAudioAligner.getCachedOffsetMs(source.videoId, candidate.videoId)
    var begin = videoAlignment.begin(
        key = key,
        officialMap = officialMap,
        cachedOffsetMs = cachedOffset,
        measurementAllowed = allowMeasurement,
        smartAlignmentEnabled = AppSettings.smartVersionAlignment.value,
        masterPositionMs = masterPositionMs(),
    )
    publishVideoAlignment()
    if (begin.correction.kind != VideoAlignmentCorrectionKind.NONE) {
        val beforeTap = !begin.snapshot.isLocked && !begin.snapshot.tapped &&
            !preparationForeground
        alignmentDiagnostics.onReady(beforeTap)
        recordPreparation(
            _preparation.value.readiness,
            "alignment-ready",
            "state=${begin.snapshot.state} offsetMs=${begin.snapshot.offsetMs} " +
                "beforeTap=$beforeTap correction=${begin.correction.kind}",
            officialVideoId = candidate.videoId,
            sourceVideoId = source.videoId,
            queueEntryId = identity.queueEntryId,
            trackGeneration = generation,
        )
        if (begin.snapshot.state == VideoAlignmentState.MAP_READY) {
            alignmentJob?.cancel()
            alignmentJob = null
        }
        applyAlignmentCorrection(begin.correction)
        return
    }
    if (begin.snapshot.state == VideoAlignmentState.FAILED) {
        // One promoted retry on tap: heads may be on disk by then.
        if (!preparationForeground || alignmentRetriedAfterFailure) return
        if (!videoAlignment.beginRetry(key)) return
        alignmentRetriedAfterFailure = true
        publishVideoAlignment()
        begin = VideoAlignmentBegin(
            snapshot = videoAlignment.snapshot!!,
            shouldMeasure = true,
            correction = VideoAlignmentCorrection(
                VideoAlignmentCorrectionKind.NONE,
                videoAlignment.snapshot,
            ),
            isNewSession = false,
        )
    }
    val snapshot = begin.snapshot
    val recordedKey = key to snapshot.state
    fun recordStateOnce(stage: String, detail: String) {
        if (alignmentRecordedState == recordedKey) return
        alignmentRecordedState = recordedKey
        recordPreparation(
            _preparation.value.readiness,
            stage,
            detail,
            officialVideoId = candidate.videoId,
            sourceVideoId = source.videoId,
            queueEntryId = identity.queueEntryId,
            trackGeneration = generation,
        )
    }
    when {
        snapshot.isReady -> {
            if (begin.isNewSession) {
                alignmentDiagnostics.onEagerStarted()
                val beforeTap = !preparationForeground &&
                    alignmentTappedVideoId != candidate.videoId &&
                    alignmentTappedVideoId != source.videoId
                alignmentDiagnostics.onReady(beforeTap)
            }
            recordStateOnce(
                "alignment-ready",
                "state=${snapshot.state} offsetMs=${snapshot.offsetMs} " +
                    "detail=${snapshot.detail}",
            )
            return
        }
        !begin.shouldMeasure -> {
            if (begin.isNewSession) {
                alignmentDiagnostics.onEagerStarted()
                alignmentDiagnostics.onFallback()
            }
            recordStateOnce(
                if (allowMeasurement) {
                    "alignment-fallback"
                } else {
                    "alignment-deferred-data-saver"
                },
                "state=${snapshot.state} detail=${snapshot.detail}; " +
                    "locked fallback on tap, one controlled correction",
            )
            return
        }
    }
    val context = appContext ?: run {
        videoAlignment.onMeasurementCancelled(key)
        publishVideoAlignment()
        return
    }
    if (begin.isNewSession) alignmentDiagnostics.onEagerStarted()
    recordPreparation(
        _preparation.value.readiness,
        "alignment-eager-start",
        "state=${snapshot.state} parallel with stream preparation",
        officialVideoId = candidate.videoId,
        sourceVideoId = source.videoId,
        queueEntryId = identity.queueEntryId,
        trackGeneration = generation,
    )
    val deferred = VersionAudioAligner.measureAsync(context, source, candidate)
    alignmentJob = scope.launch {
        val measured = try {
            deferred.await()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            null
        }
        if (!isCurrentVideoPreparation(generation, preparationGeneration, identity, preparationIdentity)) {
            // Song changed while measuring: the stale result is
            // ignored by key, and the new pair owns its own snapshot.
            recordPreparation(
                _preparation.value.readiness,
                "alignment-result-stale-ignored",
                "source=${source.videoId} candidate=${candidate.videoId} " +
                    "measuredOffsetMs=$measured",
                officialVideoId = candidate.videoId,
                sourceVideoId = source.videoId,
                queueEntryId = identity.queueEntryId,
                trackGeneration = generation,
            )
            return@launch
        }
        val correction = videoAlignment.onMeasured(key, measured)
        publishVideoAlignment()
        val settled = videoAlignment.snapshot
        if (measured == null) {
            alignmentDiagnostics.onFailed()
            alignmentDiagnostics.onFallback()
            recordPreparation(
                _preparation.value.readiness,
                "alignment-failed-fallback",
                "state=${settled?.state} lockedGeneration=" +
                    "${settled?.lockedLoadGeneration}; locked fallback kept, " +
                    "no correction",
                officialVideoId = candidate.videoId,
                sourceVideoId = source.videoId,
                queueEntryId = identity.queueEntryId,
                trackGeneration = generation,
            )
        } else {
            val beforeTap = settled?.isLocked != true && settled?.tapped != true &&
                !preparationForeground &&
                alignmentTappedVideoId != candidate.videoId &&
                alignmentTappedVideoId != source.videoId
            alignmentDiagnostics.onReady(beforeTap)
            recordPreparation(
                _preparation.value.readiness,
                "alignment-ready",
                "state=${settled?.state} source=measured offsetMs=$measured " +
                    "beforeTap=$beforeTap correction=${correction.kind} " +
                    "lockedGeneration=${settled?.lockedLoadGeneration}",
                officialVideoId = candidate.videoId,
                sourceVideoId = source.videoId,
                queueEntryId = identity.queueEntryId,
                trackGeneration = generation,
            )
            applyAlignmentCorrection(correction)
        }
    }
}

/**
 * Stops speculative work prepared under another mode/cap, including a
 * prepared player whose stream job already finished. Shown picture is
 * left alone; only an empty-surface preparation is unloaded.
 */
internal fun MusicVideoEngine.stopStalePreparation(
    candidate: Song,
    mode: VideoQualityMode,
    cap: Int,
): Boolean {
    val staleMode = preparationStreamMode != null &&
        (preparationStreamMode != mode || preparationStreamCap != cap)
    val staleLoaded = surfaces.isEmpty() && loadedId == candidate.videoId &&
        loadedCap != cap
    if (!staleMode && !staleLoaded) return false
    preparationSourceClaim?.takeIf { !it.installed }?.let {
        sourceOwnership.invalidate(it)
        preparationSourceClaim = null
    }
    preparationStreamJob?.cancel()
    preparationStreamJob = null
    preparationWarmJob?.cancel()
    preparationWarmJob = null
    // Downgrade stops the writer now; a stale cap's bytes are pruned,
    // a same-cap partial/full generation survives for the new mode.
    cancelVideoPrefetch(
        "mode or cap changed",
        pruneSpeculative = videoPrefetch.session.cap != cap ||
            mode == VideoQualityMode.OFF,
    )
    cancelVideoResolve(candidate.videoId)
    if (surfaces.isEmpty() && loadedId == candidate.videoId) unload()
    return true
}

internal fun MusicVideoEngine.continuePreparationAfterCandidate(
    generation: Int,
    identity: VideoPreparationIdentity,
    candidate: Song,
    foreground: Boolean = preparationForeground && surfaces.isNotEmpty(),
) {
    if (!isCurrentVideoPreparation(generation, preparationGeneration, identity, preparationIdentity)) return
    val lowRam = appContext?.getSystemService(ActivityManager::class.java)
        ?.isLowRamDevice == true
    val mode = currentVideoQualityMode(lowRam = lowRam)
    if (!foreground && mode == VideoQualityMode.OFF &&
        surfaces.none { it.priority > 0 }
    ) {
        if (videoPrefetch.session.videoId == candidate.videoId) {
            cancelVideoPrefetch("mode off", pruneSpeculative = true)
        }
        recordPreparation(
            VideoReadiness.CANDIDATE_FOUND,
            "video-preparation-off",
            "no preparation before Video tap; no prefetch",
            officialVideoId = candidate.videoId,
            sourceVideoId = identity.sourceVideoId,
            queueEntryId = identity.queueEntryId,
            trackGeneration = generation,
        )
        return
    }
    startEagerAlignment(
        generation,
        identity,
        candidate,
        allowMeasurement = foreground ||
            (mode != VideoQualityMode.DATA_SAVER && mode != VideoQualityMode.OFF),
    )
    val cap = preparationCapFor(candidate.videoId, mode)
    if (!foreground) stopStalePreparation(candidate, mode, cap)
    if (preparationStreamJob?.isActive == true &&
        preparationStreamVideoId == candidate.videoId
    ) {
        if (preparationStreamMode == mode && preparationStreamCap == cap) {
            // Joining promotes (or demotes) the running session itself;
            // its completion reads this, not the captured launch value.
            preparationSourceClaim?.let {
                sourceOwnership.setPreparationForeground(it, foreground, desiredCap = cap)
            }
            recordPreparation(
                VideoReadiness.RESOLVING_STREAM,
                "preparation-join",
                "stream job already active mode=$mode cap=${cap}p foreground=$foreground",
                officialVideoId = candidate.videoId,
                sourceVideoId = identity.sourceVideoId,
                queueEntryId = identity.queueEntryId,
                cap = cap,
                trackGeneration = generation,
            )
            return
        }
        if (!foreground) {
            preparationSourceClaim?.takeIf { !it.installed }?.let {
                sourceOwnership.invalidate(it)
                preparationSourceClaim = null
            }
            preparationStreamJob?.cancel()
            preparationWarmJob?.cancel()
            cancelVideoPrefetch(
                "stale preparation cap",
                pruneSpeculative = videoPrefetch.session.cap != cap,
            )
            cancelVideoResolve(candidate.videoId)
            if (surfaces.isEmpty() && loadedId == candidate.videoId) unload()
        } else {
            // Tap joins the running fetch at a different cap: the
            // stale-cap preparation is invalidated so it cannot
            // install first; the foreground load owns the desired cap.
            preparationSourceClaim?.let {
                sourceOwnership.setPreparationForeground(it, true, desiredCap = cap)
            }
            if (videoPrefetch.session.cap != cap) {
                cancelVideoPrefetch("tap at a different cap", pruneSpeculative = true)
            }
            recordPreparation(
                VideoReadiness.RESOLVING_STREAM,
                "preparation-join",
                "tap joins fetch; foreground load owns cap=${cap}p",
                officialVideoId = candidate.videoId,
                sourceVideoId = identity.sourceVideoId,
                queueEntryId = identity.queueEntryId,
                cap = cap,
                trackGeneration = generation,
            )
            return
        }
    }
    preparationStreamVideoId = candidate.videoId
    preparationStreamCap = cap
    preparationStreamMode = mode
    val claim = sourceOwnership.beginPreparation(
        VideoSourceClaimKey(generation, identity.sourceVideoId, candidate.videoId, cap),
        foreground = foreground,
    )
    preparationSourceClaim = claim
    preparationStreamJob = scope.launch {
        recordPreparation(
            VideoReadiness.RESOLVING_STREAM,
            "stream-resolve-start",
            "eager=${!claim.foreground} mode=$mode cap=${cap}p",
            officialVideoId = candidate.videoId,
            sourceVideoId = identity.sourceVideoId,
            queueEntryId = identity.queueEntryId,
            cap = cap,
            trackGeneration = generation,
        )
        val stream = try {
            reusableCachedStream(candidate.videoId, cap)
                ?: resolveSingleFlight(candidate.videoId, cap).await()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            resolveFailed = true
            if (isCurrentVideoPreparation(generation, preparationGeneration, identity, preparationIdentity)) {
                recordPreparation(
                    VideoReadiness.FAILED,
                    "stream-resolve-failed",
                    failure.javaClass.simpleName,
                    officialVideoId = candidate.videoId,
                    sourceVideoId = identity.sourceVideoId,
                    queueEntryId = identity.queueEntryId,
                    cap = cap,
                    trackGeneration = generation,
                )
            }
            null
        }
        if (!isCurrentVideoPreparation(generation, preparationGeneration, identity, preparationIdentity)) {
            if (!claim.installed) sourceOwnership.release(claim)
            return@launch
        }
        if (stream == null || stream.aspect < MIN_VIDEO_ASPECT ||
            stream.height < BASE_VIDEO_HEIGHT
        ) {
            recordPreparation(
                VideoReadiness.FAILED,
                "stream-resolved-unusable",
                "stream=${stream != null} aspect=${stream?.aspect}",
                officialVideoId = candidate.videoId,
                sourceVideoId = identity.sourceVideoId,
                queueEntryId = identity.queueEntryId,
                cap = cap,
                trackGeneration = generation,
            )
            if (!claim.installed) sourceOwnership.release(claim)
            return@launch
        }
        // Installation ownership is decided at completion, after the
        // shared fetch: a foreground load that claimed the player
        // while this job resolved makes this continuation yield
        // without unload/install, whichever continuation runs first.
        var decision = sourceOwnership.preparationDecision(claim, surfaces.isNotEmpty())
        if (decision == VideoSourceInstallDecision.YIELD) {
            recordPreparation(
                VideoReadiness.RESOLVING_STREAM,
                "preparation-yield",
                "foreground owner installs; background does not unload",
                officialVideoId = candidate.videoId,
                sourceVideoId = identity.sourceVideoId,
                queueEntryId = identity.queueEntryId,
                cap = cap,
                trackGeneration = generation,
            )
            return@launch
        }
        if (decision == VideoSourceInstallDecision.WARM_INSTALLED) {
            warmPreparedRange(stream, cap, force = claim.foreground)
            return@launch
        }
        if (decision == VideoSourceInstallDecision.INSTALL_BACKGROUND) {
            val modeNow = currentVideoQualityMode(lowRam = lowRam)
            if (modeNow == VideoQualityMode.OFF) {
                sourceOwnership.release(claim)
                return@launch
            }
            if (modeNow == VideoQualityMode.DATA_SAVER) {
                if (audioIsPlaying() && !audioBuffering()) {
                    warmStreamHead(stream, cap, small = true)
                }
                recordPreparation(
                    VideoReadiness.STREAM_RESOLVED,
                    "video-preparation-data-saver",
                    if (isProgressiveVideoStream(stream)) {
                        "partial ${cap}p prefetch; remainder continues on Video tap"
                    } else {
                        "segmented ${cap}p stream; no partial cache, buffer on Video tap"
                    },
                    officialVideoId = candidate.videoId,
                    cap = cap,
                    trackGeneration = generation,
                )
                sourceOwnership.release(claim)
                return@launch
            }
            if (!audioIsPlaying()) {
                recordPreparation(
                    VideoReadiness.STREAM_RESOLVED,
                    "preparation-resource-level",
                    "level=CACHE_ONLY paused=true mode=$modeNow",
                    officialVideoId = candidate.videoId,
                    cap = cap,
                    trackGeneration = generation,
                )
                sourceOwnership.release(claim)
                return@launch
            }
            while (audioBuffering()) {
                delay(1_000L)
                if (!isCurrentVideoPreparation(
                        generation,
                        preparationGeneration,
                        identity,
                        preparationIdentity,
                    )) {
                    sourceOwnership.release(claim)
                    return@launch
                }
                // Promotion or a foreground claim during the wait is
                // honoured by re-deciding below, not by abandoning
                // the session to a paused background install.
                if (claim.foreground && surfaces.isNotEmpty()) break
                if (!sourceOwnership.isCurrent(claim)) break
                if (!audioIsPlaying()) {
                    sourceOwnership.release(claim)
                    return@launch
                }
            }
            val settledMode = currentVideoQualityMode(lowRam = lowRam)
            if (!(claim.foreground && surfaces.isNotEmpty()) &&
                sourceOwnership.isCurrent(claim) &&
                (settledMode == VideoQualityMode.DATA_SAVER ||
                    settledMode == VideoQualityMode.OFF)
            ) {
                sourceOwnership.release(claim)
                return@launch
            }
        }
        // Re-decide after any wait: ownership may have moved.
        decision = sourceOwnership.preparationDecision(claim, surfaces.isNotEmpty())
        if (decision == VideoSourceInstallDecision.YIELD) {
            recordPreparation(
                VideoReadiness.RESOLVING_STREAM,
                "preparation-yield",
                "foreground owner installs; background does not unload",
                officialVideoId = candidate.videoId,
                sourceVideoId = identity.sourceVideoId,
                queueEntryId = identity.queueEntryId,
                cap = cap,
                trackGeneration = generation,
            )
            return@launch
        }
        if (decision == VideoSourceInstallDecision.WARM_INSTALLED) {
            warmPreparedRange(stream, cap, force = claim.foreground)
            return@launch
        }
        if (loadedId == candidate.videoId && sourceGeneration == loadGeneration &&
            loadedStream != null && loadedCap == cap
        ) {
            sourceOwnership.markInstalled(claim, loadGeneration)
            warmPreparedRange(stream, cap, force = claim.foreground)
            return@launch
        }
        // A foreground picture for another video owns the one player.
        if (surfaces.isNotEmpty() && loadedId != null && loadedId != candidate.videoId) {
            sourceOwnership.release(claim)
            return@launch
        }
        unload(preserveOwnership = claim)
        loadedId = candidate.videoId
        loadedCap = cap
        val installed = prepareResolvedStream(
            videoId = candidate.videoId,
            stream = stream,
            cap = cap,
            generation = loadGeneration,
            foreground = decision == VideoSourceInstallDecision.INSTALL_FOREGROUND,
        )
        if (installed) {
            sourceOwnership.markInstalled(claim, loadGeneration)
        } else {
            sourceOwnership.release(claim)
        }
    }
}

internal fun MusicVideoEngine.supersedePreparation(reason: String) {
    if (preparationIdentity == null && preparationJob == null) {
        // A successor prefetch can outlive its preparation session;
        // a skip still stops and prunes it.
        if (oneTimeWarmJob?.isActive == true) {
            cancelVideoPrefetch(reason, pruneSpeculative = true)
        }
        return
    }
    preparationCandidate?.videoId?.let { cancelVideoResolve(it) }
    val alignmentSource = preparationSource
    val alignmentCandidate = preparationCandidate
    if (alignmentSource != null && alignmentCandidate != null) {
        VersionAudioAligner.cancelMeasurement(
            alignmentSource.videoId,
            alignmentCandidate.videoId,
        )
    }
    preparationJob?.cancel()
    preparationJob = null
    preparationStreamJob?.cancel()
    preparationStreamJob = null
    // The superseded session's preparation token dies with it; a
    // foreground owner for the shown picture is not preparation's.
    sourceOwnership.invalidatePreparationSession(preparationGeneration)
    preparationSourceClaim = null
    preparationWarmJob?.cancel()
    preparationWarmJob = null
    // Skip/supersede: the old song's writer stops and its speculative
    // bytes are pruned before the new song prepares its own.
    cancelVideoPrefetch(reason, pruneSpeculative = true)
    preparationStreamVideoId = null
    preparationStreamCap = 0
    preparationStreamMode = null
    recordPreparation(
        VideoReadiness.SUPERSEDED,
        "preparation-superseded",
        reason,
    )
    preparationIdentity = null
    preparationSource = null
    preparationCandidate = null
    preparationCandidateUnavailable = null
    // The shared measurement may still finish into the offset cache;
    // only this session's watcher and bookkeeping are dropped.
    alignmentJob?.cancel()
    alignmentJob = null
    // Song change: the old pair's mapping, lock, and correction die
    // with it; a stale measurement result is ignored by key.
    videoAlignment.clear()
    publishVideoAlignment()
    alignmentRecordedState = null
    alignmentRetriedAfterFailure = false
    alignmentTappedVideoId = null
    alignmentJoinRecordedPair = null
    if (surfaces.isEmpty() && loadedId != null && !preparationForeground) unload()
}

/** Applies a metered-mode or network change to the current candidate. */
internal fun MusicVideoEngine.reapplyVideoPreparationPolicy() {
    if (preparationForeground && surfaces.isNotEmpty()) {
        // The shown picture is left alone, but a downgrade still
        // stops a speculative successor/full-file writer it no
        // longer allows, and prunes that generation.
        val candidate = preparationCandidate
        val mode = currentVideoQualityMode()
        val desiredCap = candidate?.let { preparationCapFor(it.videoId, mode) } ?: 0
        val session = videoPrefetch.session
        if (session.isRunning &&
            (mode == VideoQualityMode.OFF ||
                (mode == VideoQualityMode.DATA_SAVER &&
                    session.kind == VideoPrefetchKind.FULL_FILE) ||
                (desiredCap > 0 && session.cap != desiredCap))
        ) {
            cancelVideoPrefetch("mode downgrade", pruneSpeculative = true)
        }
        return
    }
    val candidate = preparationCandidate ?: run {
        val context = appContext ?: return
        val source = preparationSource ?: return
        if (currentVideoQualityMode() == VideoQualityMode.OFF) {
            // Downgrading before the candidate lands still stops the
            // search; Off prepares nothing before a Video tap.
            preparationJob?.cancel()
            preparationJob = null
            cancelVideoPrefetch("mode off", pruneSpeculative = true)
        } else {
            onPlaybackTransition(context, playbackPlayer, source, reason = -2)
        }
        return
    }
    val identity = preparationIdentity ?: return
    val lowRam = appContext?.getSystemService(ActivityManager::class.java)
        ?.isLowRamDevice == true
    val mode = currentVideoQualityMode(lowRam = lowRam)
    if (mode == VideoQualityMode.OFF) {
        preparationJob?.cancel()
        preparationJob = null
        preparationSourceClaim?.takeIf { !it.installed }?.let {
            sourceOwnership.invalidate(it)
            preparationSourceClaim = null
        }
        preparationStreamJob?.cancel()
        preparationStreamJob = null
        preparationWarmJob?.cancel()
        preparationWarmJob = null
        cancelVideoPrefetch("mode off", pruneSpeculative = true)
        cancelVideoResolve(candidate.videoId)
        preparationSource?.let { source ->
            VersionAudioAligner.cancelMeasurement(source.videoId, candidate.videoId)
        }
        cancelAlignmentMeasurement("mode off")
        alignmentJob?.cancel()
        alignmentJob = null
        if (surfaces.isEmpty() && loadedId == candidate.videoId) unload()
        recordPreparation(
            VideoReadiness.CANDIDATE_FOUND,
            "video-preparation-off",
            "speculative picture work stopped",
            officialVideoId = candidate.videoId,
            sourceVideoId = identity.sourceVideoId,
            queueEntryId = identity.queueEntryId,
            trackGeneration = preparationGeneration,
        )
        return
    }
    stopStalePreparation(
        candidate,
        mode,
        preparationCapFor(candidate.videoId, mode),
    )
    if (audioIsPlaying()) {
        continuePreparationAfterCandidate(
            preparationGeneration,
            identity,
            candidate,
            foreground = false,
        )
    }
}

internal fun MusicVideoEngine.onPreparationPaused() {
    val shown = preparationForeground && surfaces.isNotEmpty()
    // Speculative bytes stop now, not after a grace period. Partial
    // one-time bytes, resolved stream metadata, candidate identity, and
    // alignment head cache stay put so resume joins instead of restarting.
    cancelVideoPrefetch("audio paused", suspend = true)
    preparationWarmJob?.cancel()
    preparationWarmJob = null
    if (!shown) {
        preparationJob?.cancel()
        preparationJob = null
        preparationSourceClaim?.takeIf { !it.installed }?.let {
            sourceOwnership.invalidate(it)
            preparationSourceClaim = null
        }
        preparationStreamJob?.cancel()
        preparationStreamJob = null
        preparationCandidate?.videoId?.let { cancelVideoResolve(it) }
        val source = preparationSource
        val candidate = preparationCandidate
        if (source != null && candidate != null) {
            VersionAudioAligner.cancelMeasurement(source.videoId, candidate.videoId)
        }
        cancelAlignmentMeasurement("audio paused")
        alignmentJob?.cancel()
        alignmentJob = null
    }
    player?.playWhenReady = false
    recordPreparation(
        VideoReadiness.CANCELLED,
        "preparation-paused",
        "speculative work stopped shown=$shown",
        officialVideoId = preparationCandidate?.videoId,
        sourceVideoId = preparationSource?.videoId,
        trackGeneration = preparationGeneration,
    )
    if (surfaces.isEmpty()) unload()
}

internal fun MusicVideoEngine.onPreparationTrimMemory(level: Int) {
    recordPreparation(
        _preparation.value.readiness,
        "preparation-trim-memory",
        "level=$level foreground=$preparationForeground",
    )
    cancelVideoPrefetch("trim memory", suspend = true)
    preparationWarmJob?.cancel()
    preparationWarmJob = null
    if (!preparationForeground && surfaces.isEmpty()) {
        player?.playWhenReady = false
        unload(clearPendingOwnership = true)
    }
}

internal fun MusicVideoEngine.stopPreparation(reason: String) {
    supersedePreparation(reason)
    if (surfaces.isEmpty()) unload(clearPendingOwnership = true)
}

/** Video tap joins the running session and raises its priority. */
internal fun MusicVideoEngine.onVideoTap(videoId: String) {
    preparationForeground = true
    alignmentTappedVideoId = videoId
    alignmentKey()?.let { key ->
        videoAlignment.markTapped(key)
        publishVideoAlignment()
    }
    recordPreparation(
        _preparation.value.readiness,
        "video-tap",
        "join preparation session alignmentState=" +
            "${videoAlignment.snapshot?.state} " +
            "strategy=locked-fallback-one-correction no tap wait",
        officialVideoId = videoId,
    )
    val candidate = preparationCandidate
    val identity = preparationIdentity
    if (candidate != null && identity != null &&
        (candidate.videoId == videoId || identity.sourceVideoId == videoId)
    ) {
        // Promote the active session itself; its completion reads
        // foreground from the claim, not from its launch capture.
        sourceOwnership.promotePreparation(preparationGeneration, videoId)
        continuePreparationAfterCandidate(
            preparationGeneration,
            identity,
            candidate,
            foreground = true,
        )
    }
}


/** Audio reversal returns the session to speculative policy for its mode. */
internal fun MusicVideoEngine.onAudioReversal() {
    preparationForeground = false
    sourceOwnership.demoteCurrent()
    alignmentTappedVideoId = null
    recordPreparation(
        _preparation.value.readiness,
        "audio-reversal",
        "foreground preparation reset",
        officialVideoId = preparationCandidate?.videoId,
    )
    reapplyVideoPreparationPolicy()
}
