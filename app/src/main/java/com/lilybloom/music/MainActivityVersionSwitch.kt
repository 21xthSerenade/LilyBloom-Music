package com.lilybloom.music

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.withAudioArtworkHierarchy
import com.lilybloom.music.data.model.withVideoArtworkHierarchy
import com.lilybloom.music.data.model.isOwnVideoItem
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.playback.VersionTapAction
import com.lilybloom.music.playback.canReturnToOriginal
import com.lilybloom.music.playback.versionTapAction
import com.lilybloom.music.playback.cancelVersionSwap
import com.lilybloom.music.playback.swapToVersion
import com.lilybloom.music.playback.smart.VersionAudioAligner
import androidx.media3.common.Player
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.ui.player.PlayerSurface
import com.lilybloom.music.ui.player.MusicVideoEngine
import com.lilybloom.music.ui.player.prefetch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** The audio/video version switch: resolving and applying the other rendition. */

/**
 * The in-flight counterpart resolve, shared across the rebuilt action
 * objects so a reverse tap can cancel it. A bumped [generation] makes a
 * late answer stale: it neither applies nor clears the newer switch.
 */
internal object VersionResolveState {
    var job: Job? = null
    var generation: Int = 0
}

/** Starts a counterpart resolve as the one cancellable version job. */
internal fun PlaybackActions.launchVersionResolve(
    toVideo: Boolean,
    song: Song,
    origin: PlayerSurface,
) {
    val generation = ++VersionResolveState.generation
    VersionResolveState.job?.cancel()
    VersionResolveState.job = scope.launch {
        if (toVideo) {
            switchToVideo(song, pauseWhileResolving = false, origin, generation)
        } else {
            switchToMusicOnly(song, pauseWhileResolving = false, origin, generation)
        }
    }
}

/** Cancels the resolve a reverse tap is undoing; its answer goes stale. */
internal fun cancelVersionResolve() {
    VersionResolveState.generation++
    VersionResolveState.job?.cancel()
    VersionResolveState.job = null
}

internal fun PlaybackActions.clearPendingVersion() {
    pendingVersionSourceId = null
    pendingVersionTargetId = null
    pendingVersionIsVideo = null
    versionChecking = false
    versionOrigin = null
}

internal fun PlaybackActions.versionAlignmentPending(fromId: String, targetId: String): Boolean =
    AppSettings.smartVersionAlignment.value &&
        VersionAudioAligner.getCachedOffsetMs(fromId, targetId) == null &&
        YtMusicRepository.versionTimeMap(fromId, targetId) == null

/** Resolve and apply the catalogue release without replacing the video row up front. */
internal suspend fun PlaybackActions.switchToMusicOnly(
    song: Song,
    pauseWhileResolving: Boolean,
    origin: PlayerSurface,
    generation: Int = VersionResolveState.generation,
) {
    val c = controller ?: return
    val index = c.currentMediaItemIndex
    if (index !in 0 until c.mediaItemCount ||
        c.currentMediaItem?.mediaId != song.videoId ||
        switchingAudioVersion
    ) return

    val resumeAfterResolution = pauseWhileResolving && c.playWhenReady
    switchingAudioVersion = true
    versionOrigin = origin
    val cachedAudio = YtMusicRepository.cachedAudioVersion(song.videoId)
    pendingVersionSourceId = song.videoId
    pendingVersionTargetId = cachedAudio?.videoId
    pendingVersionIsVideo = false
    versionChecking = cachedAudio == null
    keepVideoId = null
    val holdUntilAligned = AppSettings.smartVersionAlignment.value
    if (holdUntilAligned) AppSettings.versionAlignmentInProgress.value = true
    if (pauseWhileResolving) c.pause()
    try {
        TrackLog.d("Player", "audio switch requested for '${song.title}'", song.videoId)
        val audio = try {
            YtMusicRepository.resolveAudio(song)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            null
        }
        // A reverse tap superseded this resolve; it owns the state now.
        if (generation != VersionResolveState.generation) return
        val stillCurrent = c.currentMediaItemIndex == index &&
            c.currentMediaItem?.mediaId == song.videoId

        if (audio == null || (audio.videoId == song.videoId && audio.isVideo)) {
            TrackLog.w("Player", "audio switch found no distinct official song", song.videoId)
            if (song.videoId !in missingVersions) missingVersions += song.videoId
            clearPendingVersion()
            if (stillCurrent) showQueueNotice(versionContext.getString(R.string.no_audio_version))
            if (stillCurrent && resumeAfterResolution) c.play()
            return
        }
        if (!stillCurrent) {
            TrackLog.d("Player", "audio switch discarded; listener changed track", song.videoId)
            clearPendingVersion()
            return
        }

        convertedFromVideo = song
        convertedAudioId = audio.videoId
        // Same-id pair: the opposite stored original is this row in the
        // other direction, never a return target for the next tap.
        if (audio.videoId == song.videoId) {
            convertedFromAudio = null
            convertedVideoId = null
        }
        viewModel.rememberVersionPair(song, audio.videoId)
        TrackLog.d("Player", "audio switch applying '${audio.title}' (${audio.videoId})", song.videoId)
        // Labels stay; artwork follows the hierarchy: declared Audio
        // artwork wins, else the original item's thumbnail is the cover.
        val target = audio.withAudioArtworkHierarchy(song).copy(
            title = song.title,
            artist = song.artist,
            isVideoOrigin = true,
            queueTier = song.queueTier,
            queueEntryId = song.queueEntryId,
            setVideoId = song.setVideoId,
            feedbackToken = song.feedbackToken,
            radioName = song.radioName,
            playbackSource = song.playbackSource,
            playbackSourceType = song.playbackSourceType,
            playbackSourceId = song.playbackSourceId,
        )
        if (!holdUntilAligned ||
            VersionAudioAligner.getCachedOffsetMs(song.videoId, target.videoId) != null ||
            YtMusicRepository.versionTimeMap(song.videoId, target.videoId) != null
        ) {
            optimisticVersionSong = target
        }
        if (holdUntilAligned) AppSettings.versionAlignmentInProgress.value = false
        pendingVersionTargetId = target.videoId
        versionChecking = false
        c.swapToVersion(target)
    } finally {
        if (generation == VersionResolveState.generation) {
            if (holdUntilAligned) AppSettings.versionAlignmentInProgress.value = false
            switchingAudioVersion = false
            versionChecking = false
        }
    }
}

/** Resolve and apply the video version without replacing the audio row up front. */
internal suspend fun PlaybackActions.switchToVideo(
    song: Song,
    pauseWhileResolving: Boolean,
    origin: PlayerSurface,
    generation: Int = VersionResolveState.generation,
) {
    val c = controller ?: return
    val index = c.currentMediaItemIndex
    if (index !in 0 until c.mediaItemCount ||
        c.currentMediaItem?.mediaId != song.videoId ||
        switchingAudioVersion
    ) return

    if (!song.isOwnVideoItem() &&
        YtMusicRepository.isVideoVersionMissing(song.videoId)
    ) {
        if (song.videoId !in missingVersions) missingVersions += song.videoId
        showQueueNotice(versionContext.getString(R.string.no_video_version))
        return
    }
    val resumeAfterResolution = pauseWhileResolving && c.playWhenReady
    switchingAudioVersion = true
    versionOrigin = origin
    val cachedVideo = YtMusicRepository.cachedVideoVersion(song.videoId)
    pendingVersionSourceId = song.videoId
    pendingVersionTargetId = cachedVideo?.videoId
    pendingVersionIsVideo = true
    versionChecking = cachedVideo == null
    // Counterpart known: warm its picture beside the resolve/swap below,
    // so the engine load joins that flight instead of starting serially.
    cachedVideo?.let { MusicVideoEngine.prefetch(it.videoId) }
    // First Video swap never waits on an unmeasured alignment; the
    // service measures in the background for the next swap.
    val holdUntilAligned = AppSettings.smartVersionAlignment.value &&
        cachedVideo != null &&
        !versionAlignmentPending(song.videoId, cachedVideo.videoId)
    if (holdUntilAligned) AppSettings.versionAlignmentInProgress.value = true
    if (pauseWhileResolving) c.pause()
    try {
        TrackLog.d("Player", "video switch requested for '${song.title}'", song.videoId)
        val video = try {
            YtMusicRepository.resolveVideo(song)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            null
        }
        if (generation != VersionResolveState.generation) return
        val stillCurrent = c.currentMediaItemIndex == index &&
            c.currentMediaItem?.mediaId == song.videoId

        if (video == null || (video.videoId == song.videoId && !video.isVideo)) {
            TrackLog.w("Player", "video switch found no distinct video", song.videoId)
            if (song.videoId !in missingVersions) missingVersions += song.videoId
            clearPendingVersion()
            if (stillCurrent) showQueueNotice(versionContext.getString(R.string.no_video_version))
            if (stillCurrent && resumeAfterResolution) c.play()
            return
        }
        if (!stillCurrent) {
            TrackLog.d("Player", "video switch discarded; listener changed track", song.videoId)
            clearPendingVersion()
            return
        }

        // Counterpart just became known: prefetch beside the swap.
        MusicVideoEngine.prefetch(video.videoId)
        convertedFromAudio = song
        convertedVideoId = video.videoId
        if (video.videoId == song.videoId) {
            convertedFromVideo = null
            convertedAudioId = null
            keepVideoId = null
        }
        viewModel.rememberVersionPair(song, video.videoId)
        TrackLog.d("Player", "video switch applying '${video.title}' (${video.videoId})", song.videoId)
        // Declared Audio artwork rides onto the video row; the paired
        // MV thumbnail never overwrites it in Audio.
        val target = video.withVideoArtworkHierarchy(song).copy(
            title = song.title,
            artist = song.artist,
            queueTier = song.queueTier,
            queueEntryId = song.queueEntryId,
            setVideoId = song.setVideoId,
            feedbackToken = song.feedbackToken,
            radioName = song.radioName,
            playbackSource = song.playbackSource,
            playbackSourceType = song.playbackSourceType,
            playbackSourceId = song.playbackSourceId,
        )
        // Optimistic at once, measured or not: alignment is background.
        optimisticVersionSong = target
        if (holdUntilAligned) AppSettings.versionAlignmentInProgress.value = false
        pendingVersionTargetId = target.videoId
        versionChecking = false
        c.swapToVersion(target)
    } finally {
        if (generation == VersionResolveState.generation) {
            if (holdUntilAligned) AppSettings.versionAlignmentInProgress.value = false
            switchingAudioVersion = false
            versionChecking = false
        }
    }
}

/** Player surfaces share the same original-row and cache paths. */
internal fun PlaybackActions.selectGlassVersion(
    displayed: Song,
    toVideo: Boolean,
    origin: PlayerSurface = PlayerSurface.GlassStage,
) {
    val current = player.song ?: displayed
    when (
        versionTapAction(
            toVideo = toVideo,
            shownIsVideo = displayed.isVideo,
            playingIsVideo = current.isVideo,
            switching = switchingAudioVersion,
            checking = versionChecking,
            pendingTargetId = pendingVersionTargetId,
            pendingIsVideo = pendingVersionIsVideo,
            playingId = current.videoId,
        )
    ) {
        VersionTapAction.Blocked -> return
        VersionTapAction.AlreadyThere -> {
            // Already on video: an explicit Video tap retries a
            // failed/unavailable engine instead of doing nothing.
            if (toVideo) {
                if (partyState.inParty) {
                    showQueueNotice(
                        versionContext.getString(R.string.version_switch_in_party),
                    )
                } else {
                    MusicVideoEngine.retryExplicit(current.videoId)
                }
            }
            return
        }
        VersionTapAction.ClearLandedAndProceed -> clearPendingVersion()
        VersionTapAction.ReversePendingAndProceed -> {
            if (partyState.inParty) {
                showQueueNotice(versionContext.getString(R.string.version_switch_in_party))
                return
            }
            cancelVersionResolve()
            clearPendingVersion()
            optimisticVersionSong = null
            switchingAudioVersion = false
            AppSettings.versionAlignmentInProgress.value = false
            controller?.cancelVersionSwap(current)
            // Playback still holds the asked version; cancelling the
            // pending swap is the whole reversal, in this one tap.
            if (current.isVideo == toVideo) return
        }
        VersionTapAction.Proceed -> Unit
    }
    if (current.isVideo == toVideo) {
        // Playing row already is the asked version; only the shown
        // label was stale, so drop it instead of swapping again.
        if (versionOrigin == origin) optimisticVersionSong = null
        if (toVideo) {
            if (partyState.inParty) {
                showQueueNotice(
                    versionContext.getString(R.string.version_switch_in_party),
                )
            } else {
                MusicVideoEngine.retryExplicit(current.videoId)
            }
        }
        return
    }
    if (partyState.inParty) {
        showQueueNotice(versionContext.getString(R.string.version_switch_in_party))
        return
    }
    val c = controller ?: return
    fun returnToOriginal(original: Song) {
        // Direction is validated by the branch; never swap to the
        // version already playing under a same-id original's name.
        if (original.isVideo != toVideo) return
        versionOrigin = origin
        pendingVersionSourceId = current.videoId
        pendingVersionTargetId = original.videoId
        pendingVersionIsVideo = original.isVideo
        versionChecking = false
        if (toVideo) MusicVideoEngine.prefetch(original.videoId)
        if (toVideo ||
            !versionAlignmentPending(current.videoId, original.videoId)
        ) {
            optimisticVersionSong = original
        }
        c.swapToVersion(original)
    }
    when {
        canReturnToOriginal(
            toVideo, convertedFromVideo?.isVideo, convertedAudioId,
            displayed.videoId, current.videoId,
        ) -> {
            val original = convertedFromVideo!!
            keepVideoId = original.videoId
            // Pair stays until the swap lands or is refused.
            returnToOriginal(original)
        }
        canReturnToOriginal(
            toVideo, convertedFromAudio?.isVideo, convertedVideoId,
            displayed.videoId, current.videoId,
        ) -> {
            val original = convertedFromAudio!!
            returnToOriginal(original)
        }
        else -> launchVersionResolve(toVideo, current, origin)
    }
}
