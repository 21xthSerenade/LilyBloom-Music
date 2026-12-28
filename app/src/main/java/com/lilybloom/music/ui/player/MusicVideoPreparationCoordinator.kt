@file:OptIn(androidx.media3.common.util.UnstableApi::class)
package com.lilybloom.music.ui.player

import android.content.Context
import androidx.media3.common.Player
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.settings.AppSettings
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

internal fun MusicVideoEngine.isOfficialCandidateUnavailable(
    sourceVideoId: String,
    queueEntryId: String?,
): Boolean = preparationCandidateUnavailable?.let {
    it.sourceVideoId == sourceVideoId &&
        !com.lilybloom.music.playback.queueEntriesProveMismatch(it.queueEntryId, queueEntryId)
} == true

/** Explicit switch back to Video clears a stale unavailable verdict. */
internal fun MusicVideoEngine.clearOfficialCandidateUnavailable(
    sourceVideoId: String,
    queueEntryId: String?,
) {
    if (isOfficialCandidateUnavailable(sourceVideoId, queueEntryId)) {
        preparationCandidateUnavailable = null
    }
}

internal enum class VideoPreparationLevel {
    FULL,
    STREAM_AND_WARM,
    CACHE_ONLY,
    STOPPED,
}

internal fun videoPreparationLevel(
    lowRam: Boolean,
    playing: Boolean,
    pausedForMs: Long,
    foreground: Boolean,
): VideoPreparationLevel = when {
    foreground -> VideoPreparationLevel.FULL
    !playing && pausedForMs >= 60_000L -> VideoPreparationLevel.CACHE_ONLY
    !playing -> VideoPreparationLevel.STREAM_AND_WARM
    lowRam -> VideoPreparationLevel.STREAM_AND_WARM
    else -> VideoPreparationLevel.FULL
}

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
        val candidate = try {
            if (song.isVideo) song else YtMusicRepository.resolveVideo(song)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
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
            preparationCandidateUnavailable = identity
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
        preparationPausedAtMs = android.os.SystemClock.elapsedRealtime()
        recordPreparation(
            _preparation.value.readiness,
            "audio-paused",
            "warm downloads reduced",
        )
        onPreparationPaused()
        return
    }
    preparationPausedAtMs = 0L
    recordPreparation(
        _preparation.value.readiness,
        "audio-track-start",
        "positionMs=${player?.currentPosition ?: controller?.currentPosition ?: -1L}",
    )
    val candidate = preparationCandidate
    val identity = preparationIdentity
    if (candidate != null && identity != null) {
        continuePreparationAfterCandidate(preparationGeneration, identity, candidate)
    }
}

/**
 * Alignment runs beside stream preparation from the moment the
 * candidate is known and the track is playing, so a Video tap usually
 * lands on a measured offset instead of starting the measurement. The
 * measurement itself is the shared single flight a tap joins; failure
 * keeps the best estimate silently, with diagnostics only.
 */
internal fun MusicVideoEngine.startEagerAlignment(
    generation: Int,
    identity: VideoPreparationIdentity,
    candidate: Song,
) {
    if (!isCurrentVideoPreparation(generation, preparationGeneration, identity, preparationIdentity)) return
    val source = preparationSource ?: return
    if (source.isVideo || source.videoId == candidate.videoId) return
    val pair = source.videoId to candidate.videoId
    if (alignmentReadyPair == pair) return
    if (alignmentPair == pair && alignmentJob?.isActive == true) {
        if (preparationForeground && alignmentJoinRecordedPair != pair) {
            alignmentJoinRecordedPair = pair
            alignmentDiagnostics.onJoinedOnTap()
            recordPreparation(
                _preparation.value.readiness,
                "alignment-join-promote",
                "tap joins eager measurement",
                officialVideoId = candidate.videoId,
                sourceVideoId = source.videoId,
                queueEntryId = identity.queueEntryId,
                trackGeneration = generation,
            )
        }
        return
    }
    if (alignmentFailedPair == pair) {
        // One promoted retry on tap: heads may be on disk by then.
        if (!preparationForeground || alignmentRetriedAfterFailure) return
        alignmentRetriedAfterFailure = true
    }
    fun readyNow(detail: String) {
        alignmentPair = pair
        alignmentReadyPair = pair
        alignmentDiagnostics.onEagerStarted()
        val beforeTap = !preparationForeground &&
            alignmentTappedVideoId != candidate.videoId &&
            alignmentTappedVideoId != source.videoId
        alignmentDiagnostics.onReady(beforeTap)
        recordPreparation(
            _preparation.value.readiness,
            "alignment-ready",
            "$detail beforeTap=$beforeTap",
            officialVideoId = candidate.videoId,
            sourceVideoId = source.videoId,
            queueEntryId = identity.queueEntryId,
            trackGeneration = generation,
        )
    }
    val officialMap = YtMusicRepository.versionTimeMap(source.videoId, candidate.videoId)
    if (officialMap != null) {
        val first = officialMap.segments.first()
        readyNow(
            "source=official-map segments=${officialMap.segments.size} " +
                "firstFromMs=${first.fromStartMs} firstToMs=${first.toStartMs}",
        )
        return
    }
    VersionAudioAligner.getCachedOffsetMs(source.videoId, candidate.videoId)?.let { cached ->
        readyNow("source=cache offsetMs=$cached")
        return
    }
    if (!AppSettings.smartVersionAlignment.value) {
        if (alignmentPair != pair) {
            alignmentPair = pair
            alignmentDiagnostics.onEagerStarted()
            alignmentDiagnostics.onFallback()
            recordPreparation(
                _preparation.value.readiness,
                "alignment-fallback",
                "smart alignment off; best estimate",
                officialVideoId = candidate.videoId,
                sourceVideoId = source.videoId,
                queueEntryId = identity.queueEntryId,
                trackGeneration = generation,
            )
        }
        return
    }
    val context = appContext ?: return
    alignmentPair = pair
    alignmentDiagnostics.onEagerStarted()
    recordPreparation(
        _preparation.value.readiness,
        "alignment-eager-start",
        "parallel with stream preparation",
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
            return@launch
        }
        if (measured == null) {
            alignmentFailedPair = pair
            alignmentDiagnostics.onFailed()
            alignmentDiagnostics.onFallback()
            recordPreparation(
                _preparation.value.readiness,
                "alignment-failed-fallback",
                "no measured offset; best estimate kept",
                officialVideoId = candidate.videoId,
                sourceVideoId = source.videoId,
                queueEntryId = identity.queueEntryId,
                trackGeneration = generation,
            )
        } else {
            alignmentReadyPair = pair
            val beforeTap = !preparationForeground &&
                alignmentTappedVideoId != candidate.videoId &&
                alignmentTappedVideoId != source.videoId
            alignmentDiagnostics.onReady(beforeTap)
            recordPreparation(
                _preparation.value.readiness,
                "alignment-ready",
                "source=measured offsetMs=$measured beforeTap=$beforeTap",
                officialVideoId = candidate.videoId,
                sourceVideoId = source.videoId,
                queueEntryId = identity.queueEntryId,
                trackGeneration = generation,
            )
        }
    }
}

internal fun MusicVideoEngine.continuePreparationAfterCandidate(
    generation: Int,
    identity: VideoPreparationIdentity,
    candidate: Song,
) {
    if (!isCurrentVideoPreparation(generation, preparationGeneration, identity, preparationIdentity)) return
    startEagerAlignment(generation, identity, candidate)
    if (preparationStreamJob?.isActive == true &&
        preparationStreamVideoId == candidate.videoId
    ) {
        recordPreparation(
            VideoReadiness.RESOLVING_STREAM,
            "preparation-join",
            "stream job already active",
            officialVideoId = candidate.videoId,
            sourceVideoId = identity.sourceVideoId,
            queueEntryId = identity.queueEntryId,
            trackGeneration = generation,
        )
        return
    }
    preparationStreamVideoId = candidate.videoId
    val cap = capFor(candidate.videoId, ignoreMiniSurface = true)
    preparationStreamJob = scope.launch {
        recordPreparation(
            VideoReadiness.RESOLVING_STREAM,
            "stream-resolve-start",
            "eager=true cap=${cap}p",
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
            return@launch
        }
        if (stream == null || stream.aspect < MIN_VIDEO_ASPECT) {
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
            return@launch
        }
        if (loadedId == candidate.videoId && sourceGeneration == loadGeneration &&
            loadedStream != null
        ) {
            warmPreparedRange(stream, cap, force = false)
            return@launch
        }
        val lowRam = appContext?.getSystemService(ActivityManager::class.java)
            ?.isLowRamDevice == true
        if (videoPreparationLevel(
                lowRam = lowRam,
                playing = audioIsPlaying(),
                pausedForMs = 0L,
                foreground = preparationForeground,
            ) == VideoPreparationLevel.STREAM_AND_WARM && !preparationForeground
        ) {
            recordPreparation(
                VideoReadiness.STREAM_RESOLVED,
                "preparation-resource-level",
                "level=STREAM_AND_WARM lowRam=$lowRam",
                officialVideoId = candidate.videoId,
                cap = cap,
                trackGeneration = generation,
            )
            prefetchWarmHead(stream, cap)
            return@launch
        }
        // A foreground picture for another video owns the one player.
        if (surfaces.isNotEmpty() && loadedId != null && loadedId != candidate.videoId) {
            return@launch
        }
        unload()
        loadedId = candidate.videoId
        loadedCap = cap
        prepareResolvedStream(
            videoId = candidate.videoId,
            stream = stream,
            cap = cap,
            generation = loadGeneration,
            foreground = preparationForeground && surfaces.isNotEmpty(),
        )
    }
}

internal fun MusicVideoEngine.supersedePreparation(reason: String) {
    if (preparationIdentity == null && preparationJob == null) return
    preparationJob?.cancel()
    preparationJob = null
    preparationStreamJob?.cancel()
    preparationStreamJob = null
    preparationWarmJob?.cancel()
    preparationWarmJob = null
    preparationStreamVideoId = null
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
    alignmentPair = null
    alignmentReadyPair = null
    alignmentFailedPair = null
    alignmentRetriedAfterFailure = false
    alignmentTappedVideoId = null
    alignmentJoinRecordedPair = null
    if (surfaces.isEmpty() && loadedId != null && !preparationForeground) unload()
}

internal fun MusicVideoEngine.onPreparationPaused() {
    oneTimeWarmJob?.cancel()
    oneTimeWarmJob = null
    preparationWarmJob?.cancel()
    preparationWarmJob = null
    if (!preparationForeground) player?.playWhenReady = false
    preparationDowngradeJob?.cancel()
    val generation = preparationGeneration
    preparationDowngradeJob = scope.launch {
        delay(60_000L)
        if (generation != preparationGeneration || audioIsPlaying() || preparationForeground) {
            return@launch
        }
        recordPreparation(
            VideoReadiness.CANCELLED,
            "preparation-resource-level",
            "level=CACHE_ONLY pausedMs=60000",
        )
        if (surfaces.isEmpty()) unload()
    }
}

internal fun MusicVideoEngine.onPreparationTrimMemory(level: Int) {
    recordPreparation(
        _preparation.value.readiness,
        "preparation-trim-memory",
        "level=$level foreground=$preparationForeground",
    )
    oneTimeWarmJob?.cancel()
    oneTimeWarmJob = null
    preparationWarmJob?.cancel()
    preparationWarmJob = null
    if (!preparationForeground && surfaces.isEmpty()) {
        player?.playWhenReady = false
        unload()
    }
}

internal fun MusicVideoEngine.stopPreparation(reason: String) {
    supersedePreparation(reason)
    preparationDowngradeJob?.cancel()
    preparationDowngradeJob = null
    if (surfaces.isEmpty()) unload()
}

/** Video tap joins the running session and raises its priority. */
internal fun MusicVideoEngine.onVideoTap(videoId: String) {
    preparationForeground = true
    alignmentTappedVideoId = videoId
    recordPreparation(
        _preparation.value.readiness,
        "video-tap",
        "join preparation session",
        officialVideoId = videoId,
    )
    val candidate = preparationCandidate
    val identity = preparationIdentity
    if (candidate != null && identity != null &&
        (candidate.videoId == videoId || identity.sourceVideoId == videoId)
    ) {
        continuePreparationAfterCandidate(preparationGeneration, identity, candidate)
    }
}

/** Audio reversal drops foreground priority; bounded warm work continues. */
internal fun MusicVideoEngine.onAudioReversal() {
    preparationForeground = false
    alignmentTappedVideoId = null
    recordPreparation(
        _preparation.value.readiness,
        "audio-reversal",
        "foreground preparation reset",
        officialVideoId = preparationCandidate?.videoId,
    )
}
