package com.lilybloom.music

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.withAudioArtworkHierarchy
import com.lilybloom.music.data.model.withVideoArtworkHierarchy
import com.lilybloom.music.playback.canReturnToOriginal
import com.lilybloom.music.playback.swapToVersion
import com.lilybloom.music.ui.player.PlayerSurface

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
            if (switchingAudioVersion || pendingVersionTargetId != null) return@toggle
            val c = controller
            val original = convertedFromVideo
            val originalAudio = convertedFromAudio
            when {
                c == null -> Unit
                original != null && canReturnToOriginal(
                    toVideo = !versionEffectiveSong.isVideo,
                    originalIsVideo = original.isVideo,
                    counterpartId = convertedAudioId,
                    displayedId = versionEffectiveSong.videoId,
                    playingId = song.videoId,
                ) -> {
                    keepVideoId = original.videoId
                    versionOrigin = PlayerSurface.Portrait
                    pendingVersionSourceId = song.videoId
                    pendingVersionTargetId = original.videoId
                    pendingVersionIsVideo = original.isVideo
                    versionChecking = false
                    if (!versionAlignmentPending(original.videoId)) optimisticVersionSong = original
                    c.swapToVersion(original)
                }
                originalAudio != null && canReturnToOriginal(
                    toVideo = !versionEffectiveSong.isVideo,
                    originalIsVideo = originalAudio.isVideo,
                    counterpartId = convertedVideoId,
                    displayedId = versionEffectiveSong.videoId,
                    playingId = song.videoId,
                ) -> {
                    versionOrigin = PlayerSurface.Portrait
                    pendingVersionSourceId = song.videoId
                    pendingVersionTargetId = originalAudio.videoId
                    pendingVersionIsVideo = originalAudio.isVideo
                    versionChecking = false
                    if (!versionAlignmentPending(originalAudio.videoId)) optimisticVersionSong = originalAudio
                    c.swapToVersion(originalAudio)
                }
                versionEffectiveSong.isVideo || song.isVideo -> {
                    val cached = YtMusicRepository.cachedAudioVersion(song.videoId)
                        ?: YtMusicRepository.cachedAudioVersion(versionEffectiveSong.videoId)
                    if (cached != null && cached.videoId != song.videoId &&
                        !versionAlignmentPending(cached.videoId)
                    ) {
                        versionOrigin = PlayerSurface.Portrait
                        optimisticVersionSong = cached.withAudioArtworkHierarchy(song).copy(
                            isVideoOrigin = true,
                            queueTier = song.queueTier,
                            queueEntryId = song.queueEntryId,
                            radioName = song.radioName,
                            playbackSource = song.playbackSource,
                            playbackSourceType = song.playbackSourceType,
                            playbackSourceId = song.playbackSourceId,
                        )
                    }
                    playbackActions.launchVersionResolve(toVideo = false, song, PlayerSurface.Portrait)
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
                    playbackActions.launchVersionResolve(toVideo = true, song, PlayerSurface.Portrait)
                }
            }
        }
    } else {
        null
    }
}

