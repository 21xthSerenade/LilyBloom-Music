package com.lilybloom.music

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.withAudioArtworkHierarchy
import com.lilybloom.music.data.model.withVideoArtworkHierarchy
import com.lilybloom.music.playback.canReturnToOriginal
import com.lilybloom.music.playback.queueEntriesProveMismatch
import com.lilybloom.music.playback.swapToVersion
import com.lilybloom.music.ui.player.MusicVideoEngine
import com.lilybloom.music.ui.player.PlayerSurface
import com.lilybloom.music.ui.player.onAudioReversal

internal fun LilyBloomAppState.songMenuToggleVersion(
    song: Song,
    versionEffectiveSong: Song,
    versionAlignmentPending: (String) -> Boolean,
): (() -> Unit)? {
    return if (
        controller?.currentMediaItem?.mediaId == song.videoId
    ) {
        toggle@{
            songActions = null
            if (partyState.inParty) {
                showQueueNotice(versionContext.getString(R.string.version_switch_in_party))
                return@toggle
            }
            controller ?: return@toggle
            // Stored originals are direction-checked: convertedFromVideo
            // holds the original Video row, convertedFromAudio the
            // original Audio row, each bound to this queue entry.
            val videoOriginal = convertedFromVideo?.takeIf { original ->
                (convertedAudioId == song.videoId ||
                    convertedAudioId == versionEffectiveSong.videoId ||
                    convertedAudioId == optimisticVersionSong?.videoId) &&
                    canReturnToOriginal(
                        original.isVideo, toVideo = true,
                        original.queueEntryId, song.queueEntryId,
                    )
            }
            val audioOriginal = convertedFromAudio?.takeIf { original ->
                (convertedVideoId == song.videoId ||
                    convertedVideoId == versionEffectiveSong.videoId ||
                    convertedVideoId == optimisticVersionSong?.videoId) &&
                    canReturnToOriginal(
                        original.isVideo, toVideo = false,
                        original.queueEntryId, song.queueEntryId,
                    )
            }
            // Toggle direction mirrors the menu label: the effective
            // (possibly optimistic) row decides which way back is.
            val menuIsAudioVersion = if (versionEffectiveSong !== song) {
                !versionEffectiveSong.isVideo
            } else {
                !song.isVideo && convertedVideoId != song.videoId
            }
            val toVideo = menuIsAudioVersion
            val hasPending = pendingVersionTargetId != null ||
                pendingVersionIsVideo != null
            if (hasPending &&
                queueEntriesProveMismatch(pendingVersionQueueEntryId, song.queueEntryId)
            ) {
                // Pending belongs to the queue entry playback left:
                // clear only that entry's state, then process this tap.
                playbackActions.cancelPendingVersionResolve()
            } else if (switchingAudioVersion || hasPending) {
                // One reversal action is allowed: pending in the opposite
                // direction with a valid stored original for the way
                // back. Same-direction pending stays blocked so no
                // duplicate resolve is launched.
                val reversalOriginal = if (toVideo) videoOriginal else audioOriginal
                val canReverse = pendingVersionIsVideo != null &&
                    pendingVersionIsVideo != toVideo && reversalOriginal != null
                if (!canReverse) return@toggle
                playbackActions.cancelPendingVersionResolve(keepSong = song)
                if (!toVideo) MusicVideoEngine.onAudioReversal()
                // Playback already holds the asked rendition; cancelling
                // the pending swap is the whole reversal.
                if (song.isVideo == toVideo) return@toggle
            }
            when {
                toVideo && videoOriginal != null -> {
                    keepVideoId = videoOriginal.videoId
                    returnToStoredOriginal(videoOriginal, song)
                }
                !toVideo && audioOriginal != null ->
                    returnToStoredOriginal(audioOriginal, song)
                !toVideo -> {
                    val cached = YtMusicRepository.cachedAudioVersion(song.videoId)
                        ?: YtMusicRepository.cachedAudioVersion(versionEffectiveSong.videoId)
                    if (cached != null && cached.videoId != song.videoId &&
                        !versionAlignmentPending(cached.videoId)
                    ) {
                        versionOrigin = PlayerSurface.Portrait
                        optimisticVersionSong = cached.withAudioArtworkHierarchy(song).copy(
                            isVideoOrigin = true,
                            convertedFromVideoId =
                                song.videoId.takeIf { it != cached.videoId },
                            queueTier = song.queueTier,
                            queueEntryId = song.queueEntryId,
                            radioName = song.radioName,
                            playbackSource = song.playbackSource,
                            playbackSourceType = song.playbackSourceType,
                            playbackSourceId = song.playbackSourceId,
                        )
                    }
                    playbackActions.launchVersionResolve(
                        song, toVideo = false, PlayerSurface.Portrait,
                    )
                }
                else -> {
                    val cached = YtMusicRepository.cachedVideoVersion(song.videoId)
                        ?: YtMusicRepository.cachedVideoVersion(versionEffectiveSong.videoId)
                    if (cached != null && cached.videoId != song.videoId &&
                        !versionAlignmentPending(cached.videoId)
                    ) {
                        versionOrigin = PlayerSurface.Portrait
                        optimisticVersionSong = cached.withVideoArtworkHierarchy(song).copy(
                            queueTier = song.queueTier,
                            queueEntryId = song.queueEntryId,
                            radioName = song.radioName,
                            playbackSource = song.playbackSource,
                            playbackSourceType = song.playbackSourceType,
                            playbackSourceId = song.playbackSourceId,
                        )
                    }
                    playbackActions.launchVersionResolve(
                        song, toVideo = true, PlayerSurface.Portrait,
                    )
                }
            }
        }
    } else {
        null
    }
}

/**
 * Returns to a stored original from Song Menu: its row and artwork show
 * at once, while the service still aligns the playback swap itself.
 */
private fun LilyBloomAppState.returnToStoredOriginal(original: Song, song: Song) {
    val c = controller ?: return
    val active = playbackActions.versionResolveOwner.activeRequest()
    if (active == null ||
        !queueEntriesProveMismatch(active.queueEntryId, song.queueEntryId)
    ) {
        playbackActions.versionResolveOwner.cancelCurrent()
        switchingAudioVersion = false
    }
    versionOrigin = PlayerSurface.Portrait
    pendingVersionSourceId = song.videoId
    pendingVersionTargetId = original.videoId
    pendingVersionIsVideo = original.isVideo
    pendingVersionQueueEntryId = original.queueEntryId ?: song.queueEntryId
    versionChecking = false
    optimisticVersionSong = original
    c.swapToVersion(original)
}
