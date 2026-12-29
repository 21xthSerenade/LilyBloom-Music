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
import com.lilybloom.music.playback.queueEntriesProveMismatch
import com.lilybloom.music.playback.toSong
import com.lilybloom.music.playback.versionTapAction
import com.lilybloom.music.playback.cancelVersionSwap
import com.lilybloom.music.playback.swapToVersion
import com.lilybloom.music.playback.smart.VersionAudioAligner
import androidx.media3.common.Player
import com.lilybloom.music.data.VersionLookupMiss
import com.lilybloom.music.data.VideoResolveResult
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.ui.player.PlayerSurface
import com.lilybloom.music.ui.player.MusicVideoEngine
import com.lilybloom.music.ui.player.clearOfficialCandidateUnavailable
import com.lilybloom.music.ui.player.onAudioReversal
import com.lilybloom.music.ui.player.onVideoTap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import com.lilybloom.music.ui.player.isOfficialCandidateUnavailable

/** The audio/video version switch: resolving and applying the other rendition. */
internal fun PlaybackActions.clearPendingVersion() {
    pendingVersionSourceId = null
    pendingVersionTargetId = null
    pendingVersionIsVideo = null
    pendingVersionQueueEntryId = null
    versionChecking = false
    versionOrigin = null
}

/**
 * Launches a resolve under the stable owner: the token is taken before
 * launch and the job is attached right after, so a reversal, a newer
 * request, or a track change cancels the coroutine for real. Portrait,
 * Glass Stage, and Song Menu all resolve through here.
 */
internal fun PlaybackActions.launchVersionResolve(
    song: Song,
    toVideo: Boolean,
    origin: PlayerSurface,
) {
    val token = versionResolveOwner.begin(
        song.videoId, song.isVideo, song.queueEntryId, toVideo,
    )
    val job = scope.launch {
        if (toVideo) {
            switchToVideo(song, pauseWhileResolving = false, origin, token)
        } else {
            switchToMusicOnly(song, pauseWhileResolving = false, origin, token)
        }
    }
    versionResolveOwner.attach(token, job)
}

/**
 * Cancels the pending resolve/swap identity-safely: the owner job of
 * the pending entry is cancelled, pending and its optimistic row are
 * cleared, and busy state the resolve held is reset. State owned by a
 * different queue entry is never touched. [keepSong], when given, also
 * cancels a dispatched service swap, keeping that row playing.
 */
internal fun PlaybackActions.cancelPendingVersionResolve(keepSong: Song? = null) {
    val pendingEntryId = pendingVersionQueueEntryId
    val active = versionResolveOwner.activeRequest()
    if (active == null || pendingEntryId == null || active.queueEntryId == null ||
        active.queueEntryId == pendingEntryId
    ) {
        versionResolveOwner.cancelCurrent()
    } else {
        versionResolveOwner.cancelIfOwnedByEntry(pendingEntryId)
    }
    val wasSwitching = switchingAudioVersion
    val optimistic = optimisticVersionSong
    clearPendingVersion()
    if (optimistic == null ||
        !queueEntriesProveMismatch(optimistic.queueEntryId, pendingEntryId)
    ) {
        optimisticVersionSong = null
    }
    if (keepSong != null) controller?.cancelVersionSwap(keepSong)
    // The alignment flag is the resolve's only while it was switching;
    // a dispatched service swap clears its own flag on cancel.
    val busyOwnedByOther = active != null &&
        queueEntriesProveMismatch(active.queueEntryId, pendingEntryId)
    if (!busyOwnedByOther) {
        if (wasSwitching) AppSettings.versionAlignmentInProgress.value = false
        switchingAudioVersion = false
        versionChecking = false
    }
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
    token: Long,
) {
    val c = controller ?: return
    val index = c.currentMediaItemIndex
    if (index !in 0 until c.mediaItemCount ||
        c.currentMediaItem?.mediaId != song.videoId ||
        switchingAudioVersion ||
        !versionResolveOwner.isCurrent(
            token, song.videoId, song.isVideo, song.queueEntryId,
        )
    ) return

    val resumeAfterResolution = pauseWhileResolving && c.playWhenReady
    switchingAudioVersion = true
    versionOrigin = origin
    val cachedAudio = YtMusicRepository.cachedAudioVersion(song.videoId)
    pendingVersionSourceId = song.videoId
    pendingVersionTargetId = cachedAudio?.videoId
    pendingVersionIsVideo = false
    pendingVersionQueueEntryId = song.queueEntryId
    versionChecking = cachedAudio == null
    keepVideoId = null
    val holdUntilAligned = AppSettings.smartVersionAlignment.value
    if (holdUntilAligned) AppSettings.versionAlignmentInProgress.value = true
    if (pauseWhileResolving) c.pause()
    try {
        TrackLog.d("Player", "audio switch requested for '${song.title}'", song.videoId)
        val audio = try {
            YtMusicRepository.resolveAudio(song)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        // A superseded resolve applies nothing: no notice, no missing
        // mark, no pending or optimistic change for the newer request.
        if (!versionResolveOwner.isCurrent(
                token, song.videoId, song.isVideo, song.queueEntryId,
            )
        ) return
        val stillCurrent = c.currentMediaItemIndex == index &&
            c.currentMediaItem?.mediaId == song.videoId &&
            !queueEntriesProveMismatch(
                song.queueEntryId, c.currentMediaItem?.toSong()?.queueEntryId,
            ) &&
            !queueEntriesProveMismatch(song.queueEntryId, player.song?.queueEntryId)
        if (!stillCurrent) {
            TrackLog.d("Player", "audio switch discarded; listener changed track", song.videoId)
            clearPendingVersion()
            return
        }
        if (audio == null || (audio.videoId == song.videoId && audio.isVideo)) {
            TrackLog.w("Player", "audio switch found no distinct official song", song.videoId)
            if (song.videoId !in missingVersions) missingVersions += song.videoId
            clearPendingVersion()
            showQueueNotice(versionContext.getString(R.string.no_audio_version))
            if (resumeAfterResolution) c.play()
            return
        }

        convertedFromVideo = song
        convertedAudioId = audio.videoId
        viewModel.rememberVersionPair(
            song, audio.videoId,
            persist = YtMusicRepository.cachedAudioVersion(song.videoId)?.videoId == audio.videoId,
        )
        TrackLog.d("Player", "audio switch applying '${audio.title}' (${audio.videoId})", song.videoId)
        // Labels stay; artwork follows the hierarchy: declared Audio
        // artwork wins, else the original item's thumbnail is the cover.
        val target = audio.withAudioArtworkHierarchy(song).copy(
            title = song.title,
            artist = song.artist,
            isVideoOrigin = true,
            convertedFromVideoId = song.videoId.takeIf { it != audio.videoId },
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
        pendingVersionQueueEntryId = song.queueEntryId
        versionChecking = false
        c.swapToVersion(target)
    } finally {
        // Only the owning request clears busy state; a stale finally
        // never switches off the newer request's indicators.
        if (versionResolveOwner.isCurrent(
                token, song.videoId, song.isVideo, song.queueEntryId,
            )
        ) {
            if (holdUntilAligned) AppSettings.versionAlignmentInProgress.value = false
            switchingAudioVersion = false
            versionChecking = false
        }
        versionResolveOwner.finish(token)
    }
}

/** Resolve and apply the video version without replacing the audio row up front. */
internal suspend fun PlaybackActions.switchToVideo(
    song: Song,
    pauseWhileResolving: Boolean,
    origin: PlayerSurface,
    token: Long,
) {
    val c = controller ?: return
    val index = c.currentMediaItemIndex
    if (index !in 0 until c.mediaItemCount ||
        c.currentMediaItem?.mediaId != song.videoId ||
        switchingAudioVersion ||
        !versionResolveOwner.isCurrent(
            token, song.videoId, song.isVideo, song.queueEntryId,
        )
    ) return

    // Explicit tap: clear any negative verdict from eager preparation and
    // resolve fresh once. The gate only applies to automatic paths.
    if (!song.isOwnVideoItem()) {
        YtMusicRepository.clearVideoVersionMissing(song.videoId)
        MusicVideoEngine.clearOfficialCandidateUnavailable(song.videoId, song.queueEntryId)
        missingVersions -= song.videoId
    }
    val resumeAfterResolution = pauseWhileResolving && c.playWhenReady
    switchingAudioVersion = true
    versionOrigin = origin
    val cachedVideo = YtMusicRepository.cachedVideoVersion(song.videoId)
    pendingVersionSourceId = song.videoId
    pendingVersionTargetId = cachedVideo?.videoId
    pendingVersionIsVideo = true
    pendingVersionQueueEntryId = song.queueEntryId
    versionChecking = cachedVideo == null
    val holdUntilAligned = AppSettings.smartVersionAlignment.value
    if (holdUntilAligned) AppSettings.versionAlignmentInProgress.value = true
    if (pauseWhileResolving) c.pause()
    try {
        TrackLog.d("Player", "video switch requested for '${song.title}'", song.videoId)
        val result = try {
            YtMusicRepository.resolveVideoResult(song)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            VideoResolveResult.Failed(VersionLookupMiss.TRANSIENT)
        }
        val video = result.songOrNull
        if (result is VideoResolveResult.PartialFound) {
            TrackLog.w("Player", "video switch using partial search result: ${result.miss}", song.videoId)
        }
        // A superseded resolve applies nothing: no notice, no missing
        // mark, no pending or optimistic change for the newer request.
        if (!versionResolveOwner.isCurrent(
                token, song.videoId, song.isVideo, song.queueEntryId,
            )
        ) return
        val stillCurrent = c.currentMediaItemIndex == index &&
            c.currentMediaItem?.mediaId == song.videoId &&
            !queueEntriesProveMismatch(
                song.queueEntryId, c.currentMediaItem?.toSong()?.queueEntryId,
            ) &&
            !queueEntriesProveMismatch(song.queueEntryId, player.song?.queueEntryId)
        if (!stillCurrent) {
            TrackLog.d("Player", "video switch discarded; listener changed track", song.videoId)
            clearPendingVersion()
            return
        }
        if (video == null || (video.videoId == song.videoId && !video.isVideo)) {
            val searchFailed = result is VideoResolveResult.Failed
            TrackLog.w(
                "Player",
                if (searchFailed) "video switch search failed" else "video switch found no distinct video",
                song.videoId,
            )
            if (!searchFailed && song.videoId !in missingVersions) missingVersions += song.videoId
            clearPendingVersion()
            android.widget.Toast.makeText(
                versionContext,
                if (searchFailed) R.string.something_went_wrong else R.string.no_video_version,
                android.widget.Toast.LENGTH_SHORT,
            ).show()
            if (resumeAfterResolution) c.play()
            return
        }

        convertedFromAudio = song
        convertedVideoId = video.videoId
        val evidence = YtMusicRepository.cachedVideoEvidence(song.videoId)
        viewModel.rememberVersionPair(
            song, video.videoId,
            persist = evidence?.substringAfterLast(':') in setOf("dominance", "views"),
        )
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
        if (!holdUntilAligned ||
            VersionAudioAligner.getCachedOffsetMs(song.videoId, target.videoId) != null ||
            YtMusicRepository.versionTimeMap(song.videoId, target.videoId) != null
        ) {
            optimisticVersionSong = target
        }
        if (holdUntilAligned) AppSettings.versionAlignmentInProgress.value = false
        pendingVersionTargetId = target.videoId
        pendingVersionQueueEntryId = song.queueEntryId
        versionChecking = false
        c.swapToVersion(target)
    } finally {
        // Only the owning request clears busy state; a stale finally
        // never switches off the newer request's indicators.
        if (versionResolveOwner.isCurrent(
                token, song.videoId, song.isVideo, song.queueEntryId,
            )
        ) {
            if (holdUntilAligned) AppSettings.versionAlignmentInProgress.value = false
            switchingAudioVersion = false
            versionChecking = false
        }
        versionResolveOwner.finish(token)
    }
}

/** Player surfaces share the same original-row and cache paths. */
internal fun PlaybackActions.selectGlassVersion(
    displayed: Song,
    toVideo: Boolean,
    origin: PlayerSurface = PlayerSurface.GlassStage,
) {
    val current = player.song ?: displayed
    if (toVideo) MusicVideoEngine.onVideoTap(displayed.videoId)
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
            pendingQueueEntryId = pendingVersionQueueEntryId,
            playingQueueEntryId = current.queueEntryId,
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
        VersionTapAction.ClearStalePendingAndProceed -> {
            // Pending belongs to the queue entry playback left: cancel
            // and clear only that entry's state, then evaluate this tap
            // against the playing entry in the same action.
            cancelPendingVersionResolve()
        }
        VersionTapAction.ReversePendingAndProceed -> {
            if (partyState.inParty) {
                showQueueNotice(versionContext.getString(R.string.version_switch_in_party))
                return
            }
            cancelPendingVersionResolve(keepSong = current)
            if (!toVideo) MusicVideoEngine.onAudioReversal()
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
        // A return supersedes any resolve still running for this entry.
        val active = versionResolveOwner.activeRequest()
        if (active == null ||
            !queueEntriesProveMismatch(active.queueEntryId, current.queueEntryId)
        ) {
            versionResolveOwner.cancelCurrent()
            if (switchingAudioVersion) {
                AppSettings.versionAlignmentInProgress.value = false
            }
            switchingAudioVersion = false
        }
        versionOrigin = origin
        pendingVersionSourceId = current.videoId
        pendingVersionTargetId = original.videoId
        pendingVersionIsVideo = original.isVideo
        pendingVersionQueueEntryId = original.queueEntryId ?: current.queueEntryId
        versionChecking = false
        // Stored original row and artwork return at once; the service
        // still runs its alignment for the playback swap itself.
        optimisticVersionSong = original
        c.swapToVersion(original)
    }
    // Stored originals are direction-checked: convertedFromVideo holds
    // the original Video row, convertedFromAudio the original Audio
    // row. A wrong-direction or other-entry original is never used.
    val videoOriginal = convertedFromVideo?.takeIf { original ->
        toVideo &&
            (convertedAudioId == displayed.videoId ||
                convertedAudioId == current.videoId) &&
            canReturnToOriginal(
                original.isVideo, toVideo,
                original.queueEntryId, current.queueEntryId,
            )
    }
    val audioOriginal = convertedFromAudio?.takeIf { original ->
        !toVideo &&
            (convertedVideoId == displayed.videoId ||
                convertedVideoId == current.videoId) &&
            canReturnToOriginal(
                original.isVideo, toVideo,
                original.queueEntryId, current.queueEntryId,
            )
    }
    when {
        videoOriginal != null -> {
            keepVideoId = videoOriginal.videoId
            // Pair stays until the swap lands or is refused.
            returnToOriginal(videoOriginal)
        }
        audioOriginal != null -> returnToOriginal(audioOriginal)
        else -> launchVersionResolve(current, toVideo, origin)
    }
}
