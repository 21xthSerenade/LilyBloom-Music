package com.lilybloom.music

import android.content.Intent
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.model.durationMillis
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.playback.AudioCache
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.OfflinePlaylists
import kotlinx.coroutines.launch
import android.widget.Toast
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lilybloom.music.floating.FloatingGuideRequest
import com.lilybloom.music.floating.FloatingLyricsController
import com.lilybloom.music.floating.FloatingLyricsPreferences
import com.lilybloom.music.floating.FloatingToggleResult
import com.lilybloom.music.lockscreen.AmbientFullScreen
import com.lilybloom.music.lockscreen.AmbientNotifications
import com.lilybloom.music.lockscreen.AmbientLockWatcher
import com.lilybloom.music.lockscreen.AmbientPermissionPopup
import com.lilybloom.music.lockscreen.AmbientPreferences
import com.lilybloom.music.widget.MediaWidget
import com.lilybloom.music.data.NerdStats
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.model.BrowseType
import com.lilybloom.music.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.lilybloom.music.ui.navigation.AppRoute
import com.lilybloom.music.ui.screens.CACHE_FOLDER_BROWSE_ID
import com.lilybloom.music.playback.hasYouTubeOriginal
import com.lilybloom.music.playback.upgradeQuality
import com.lilybloom.music.playback.revertToOriginal
import com.lilybloom.music.playback.swapToVersion
import com.lilybloom.music.playback.smart.VersionAudioAligner
import com.lilybloom.music.ui.components.SongActionsMenu
import com.lilybloom.music.ui.player.PlayerSurface
import com.lilybloom.music.ui.player.surfaceDisplayedSong
import com.lilybloom.music.ui.player.MixViewRequest
import androidx.compose.runtime.DisposableEffect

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
                original != null && (
                    convertedAudioId == song.videoId ||
                        convertedAudioId == versionEffectiveSong.videoId ||
                        convertedAudioId == optimisticVersionSong?.videoId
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
                originalAudio != null && (
                    convertedVideoId == song.videoId ||
                        convertedVideoId == versionEffectiveSong.videoId ||
                        convertedVideoId == optimisticVersionSong?.videoId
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
                        optimisticVersionSong = cached.copy(
                            isVideoOrigin = true,
                            queueTier = song.queueTier,
                            queueEntryId = song.queueEntryId,
                            radioName = song.radioName,
                            playbackSource = song.playbackSource,
                            playbackSourceType = song.playbackSourceType,
                            playbackSourceId = song.playbackSourceId,
                        )
                    }
                    scope.launch { playbackActions.switchToMusicOnly(song, pauseWhileResolving = false, PlayerSurface.Portrait) }
                }
                else -> {
                    val cached = YtMusicRepository.cachedVideoVersion(song.videoId)
                        ?: YtMusicRepository.cachedVideoVersion(versionEffectiveSong.videoId)
                    if (cached != null && cached.videoId != song.videoId &&
                        !versionAlignmentPending(cached.videoId)
                    ) {
                        versionOrigin = PlayerSurface.Portrait
                        optimisticVersionSong = cached.copy(
                            queueTier = song.queueTier,
                            queueEntryId = song.queueEntryId,
                            radioName = song.radioName,
                            playbackSource = song.playbackSource,
                            playbackSourceType = song.playbackSourceType,
                            playbackSourceId = song.playbackSourceId,
                        )
                    }
                    scope.launch { playbackActions.switchToVideo(song, pauseWhileResolving = false, PlayerSurface.Portrait) }
                }
            }
        }
    } else {
        null
    }
}

