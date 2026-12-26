@file:OptIn(androidx.media3.common.util.UnstableApi::class)
package com.lilybloom.music.ui.player

import android.content.Context
import androidx.media3.common.Player
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.model.Song
import kotlinx.coroutines.CancellationException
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
): Boolean = current != next || (!jobActive && !candidateKnown)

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

internal fun MusicVideoEngine.continuePreparationAfterCandidate(
    generation: Int,
    identity: VideoPreparationIdentity,
    candidate: Song,
) {
    if (!isCurrentVideoPreparation(generation, preparationGeneration, identity, preparationIdentity)) return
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
    // Commit 3 makes cap reuse explicit; commit 4 replaces this stream-only
    // warm-up with MediaSource preparation in the same session.
    prefetch(candidate.videoId)
}

internal fun MusicVideoEngine.supersedePreparation(reason: String) {
    if (preparationIdentity == null && preparationJob == null) return
    preparationJob?.cancel()
    preparationJob = null
    preparationStreamJob?.cancel()
    preparationStreamJob = null
    preparationStreamVideoId = null
    recordPreparation(
        VideoReadiness.SUPERSEDED,
        "preparation-superseded",
        reason,
    )
    preparationIdentity = null
    preparationSource = null
    preparationCandidate = null
}

internal fun MusicVideoEngine.onPreparationPaused() {
    // Resource downgrade is tightened in the resource-policy commit.
    oneTimeWarmJob?.cancel()
    oneTimeWarmJob = null
}

/** Video tap joins the running session and raises its priority. */
internal fun MusicVideoEngine.onVideoTap(videoId: String) {
    preparationForeground = true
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
