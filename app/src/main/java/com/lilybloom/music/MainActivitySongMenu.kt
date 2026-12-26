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

/** The held song's menu body, shared by the page, player and queue menus. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LilyBloomAppState.SongMenuBody(heldSong: Song) {
    val fromPlayer = menuFromPlayer
    val fromQueue = menuFromQueue
    val needsLinks = (!fromPlayer || fromQueue) && heldSong.localUri == null &&
        heldSong.videoId.isNotBlank() &&
        (heldSong.albumId == null || heldSong.artistId == null)
    var menuLinks by remember(heldSong.videoId) { mutableStateOf<Song?>(null) }
    var menuLinksLoading by remember(heldSong.videoId) { mutableStateOf(needsLinks) }
    LaunchedEffect(heldSong.videoId, needsLinks) {
        if (!needsLinks) return@LaunchedEffect
        menuLinksLoading = true
        menuLinks = YtMusicRepository.trackLinks(heldSong.videoId).getOrNull()
        menuLinksLoading = false
    }
    val song = menuLinks?.takeIf { needsLinks && it.videoId == heldSong.videoId }?.let { extra ->
        heldSong.copy(
            artistId = heldSong.artistId ?: extra.artistId,
            artists = if (heldSong.artists.size >= extra.artists.size) {
                heldSong.artists
            } else {
                extra.artists
            },
            artist = heldSong.artist.ifBlank { extra.artist },
            albumId = heldSong.albumId ?: extra.albumId,
            albumName = heldSong.albumName ?: extra.albumName,
        )
    } ?: heldSong
    val share: () -> Unit = {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "https://music.youtube.com/watch?v=${song.videoId}")
        }
        context.startActivity(Intent.createChooser(sendIntent, song.title))
        songActions = null
    }
    val openPage: (String, String, String, BrowseType) -> Unit = { id, title, sub, type ->
        songActions = null
        dismissPlayer()
        val art = song.thumbnailUrl.takeUnless { type == BrowseType.ARTIST }
        viewModel.openDetail(id, title, sub, art, type)
    }
    val versionEffectiveSong = surfaceDisplayedSong(
        surface = PlayerSurface.Portrait,
        origin = versionOrigin,
        optimistic = optimisticVersionSong,
        fallback = song,
        convertedAudioId = convertedAudioId,
        convertedVideoId = convertedVideoId,
        keepVideoId = keepVideoId,
        cachedAudioId = YtMusicRepository.cachedAudioVersion(song.videoId)?.videoId,
        cachedVideoId = YtMusicRepository.cachedVideoVersion(song.videoId)?.videoId,
    )
    fun versionAlignmentPending(targetId: String): Boolean =
        AppSettings.smartVersionAlignment.value &&
            VersionAudioAligner.getCachedOffsetMs(song.videoId, targetId) == null &&
            YtMusicRepository.versionTimeMap(song.videoId, targetId) == null
    val menuIsAudioVersion = if (versionEffectiveSong !== song) {
        !versionEffectiveSong.isVideo
    } else {
        !song.isVideo && convertedVideoId != song.videoId
    }
    val onToggleVersion: (() -> Unit)? =
        songMenuToggleVersion(song, versionEffectiveSong, ::versionAlignmentPending)
    LaunchedEffect(song.videoId) { viewModel.loadSongMenu(song.videoId) }
    val editable = viewModel.editablePlaylist(detail?.browseId)
        ?.takeIf { !fromPlayer && song.setVideoId != null }
    val automixOn by AppSettings.smartFadeEnabled.collectAsStateWithLifecycle()
    remember(context) { AmbientPreferences.isEnabled(context) }
    val ambientOn by AmbientPreferences.enabled.collectAsStateWithLifecycle()
    remember(context) { FloatingLyricsPreferences.isEnabled(context) }
    val floatingOn by
        FloatingLyricsPreferences.enabled.collectAsStateWithLifecycle()
    var showAmbientGuide by remember { mutableStateOf(false) }
    var ambientGuideAwaitingReturn by remember { mutableStateOf(false) }
    var ambientGuideTick by remember { mutableStateOf(0) }
    val ambientLifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(ambientLifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME &&
                ambientGuideAwaitingReturn
            ) {
                ambientGuideAwaitingReturn = false
                ambientGuideTick++
                if (AmbientPreferences.isEnabled(context)) {
                    showAmbientGuide = true
                }
            }
        }
        ambientLifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            ambientLifecycleOwner.lifecycle.removeObserver(observer)
        }
    }
    if (showAmbientGuide) {
        val ambientBlocked = remember(ambientGuideTick) {
            AmbientFullScreen.blocked(context)
        }
        val ambientAccessibility = remember(ambientGuideTick) {
            AmbientLockWatcher.isServiceEnabled(context)
        }
        val ambientNotifications = remember(ambientGuideTick) {
            AmbientNotifications.isAccessEnabled(context)
        }
        val ambientAlerts = ambientBlocked ==
            AmbientFullScreen.Blocked.NONE ||
            ambientBlocked ==
            AmbientFullScreen.Blocked.FULL_SCREEN_NOT_ALLOWED
        val ambientFullScreen = ambientBlocked !=
            AmbientFullScreen.Blocked.FULL_SCREEN_NOT_ALLOWED &&
            AmbientFullScreen.canUse(context)
        AmbientPermissionPopup(
            blocked = ambientBlocked,
            fullScreenGranted = ambientFullScreen,
            onOpenSettings = {
                val intent = when {
                    !ambientAlerts ->
                        AmbientFullScreen.channelSettingsIntent(context)
                    !ambientFullScreen ->
                        AmbientFullScreen.settingsIntent(context)
                            ?: AmbientFullScreen
                                .channelSettingsIntent(context)
                    else -> null
                }
                if (intent == null) {
                    showAmbientGuide = false
                    ambientGuideAwaitingReturn = false
                    songActions = null
                } else {
                    showAmbientGuide = false
                    ambientGuideAwaitingReturn = true
                    val opened = runCatching {
                        context.startActivity(intent)
                    }.isSuccess
                    if (!opened) {
                        ambientGuideAwaitingReturn = false
                        showAmbientGuide = true
                    }
                }
            },
            onDismiss = {
                showAmbientGuide = false
                ambientGuideAwaitingReturn = false
            },
        )
    }
    val cacheVersion by AudioCache.contentsChanged.collectAsStateWithLifecycle()
    val inCache by produceState(false, song.videoId, cacheVersion) {
        value = song.localUri == null &&
            withContext(Dispatchers.IO) { AudioCache.holds(song.videoId) }
    }
    SongActionsMenu(
        song = song,
        fromQueue = fromQueue,
        signedIn = signedIn,
        likeStatus = likeStatusOf(song),
        onPlayNext = { playNext(song); songActions = null },
        onAddToQueue = { addToQueue(song); songActions = null },
        onStartRadio = { startRadio(song); songActions = null },
        onDownload = {
            if (!fromPlayer && detail?.browseId == CACHE_FOLDER_BROWSE_ID) {
                downloadFromCache(listOf(song))
            } else {
                downloadSong(song)
            }
        },
        onUploadToWebDav =
            if (com.lilybloom.music.data.webdav.WebDavConfig.isConfigured(webdavUrl) &&
                com.lilybloom.music.data.webdav.WebDavUploads.isUploadable(song)
            ) {
                {
                    songActions = null
                    uploadToWebDav(listOf(song))
                }
            } else {
                null
            },
        onToggleLike = { toggleLikeOf(song) },
        onToggleDislike = {
            val previousStatus = viewModel.toggleDislike(song.videoId)
            if (
                previousStatus != null &&
                shouldSkipAfterDislike(
                    previousStatus = previousStatus,
                    targetVideoId = song.videoId,
                    currentVideoId = player.song?.videoId,
                )
            ) {
                controller?.seekToNextMediaItem()
            }
        },
        onAddToPlaylist = {
            songActions = null
            if (song.localUri != null && (song.videoId.startsWith("content://") || song.videoId.startsWith("file://"))) {
                offlinePlaylistTarget = song
            } else {
                viewModel.loadPlaylists()
                playlistTarget = song
            }
        },
        onRemoveFromPlaylist = editable?.let {
            {
                songActions = null
                viewModel.removeFromPlaylist(it.browseId, song)
            }
        } ?: detail?.browseId
            ?.takeIf { !fromPlayer && song.localUri != null && OfflinePlaylists.isOfflinePlaylist(it) }
            ?.let { id ->
                {
                    songActions = null
                    OfflinePlaylists.remove(id, song)
                }
            } ?: detail?.browseId
            ?.takeIf { id -> !fromPlayer && localPlaylists.any { it.browseId == id } }
            ?.let { id ->
                {
                    songActions = null
                    com.lilybloom.music.data.spotify.LocalPlaylistStore.removeSong(id, song)
                    viewModel.reloadLocalDetail(id)
                }
            },
        onRemoveFromCache = if (inCache) {
            {
                songActions = null
                removeFromCache(listOf(song))
            }
        } else {
            null
        },
        onRemoveFromHistory = song.feedbackToken?.takeIf { menuFromHistory }?.let { token ->
            {
                songActions = null
                viewModel.removeFromHistory(token, onFailure = {
                    Toast.makeText(context, R.string.remove_from_history_failed, Toast.LENGTH_SHORT).show()
                })
            }
        },
        onOpenAlbum = { id ->
            openPage(
                id,
                song.albumName ?: song.title,
                song.artist,
                BrowseType.ALBUM,
            )
        },
        onOpenArtist = { credited ->
            if (credited.size > 1) {
                songActions = null
                artistPickerTarget = song
            } else {
                credited.firstOrNull()?.let { only ->
                    only.browseId?.let { id ->
                        openPage(id, only.name, context.getString(R.string.artist), BrowseType.ARTIST)
                    }
                }
            }
        },
        resolvingLinks = if (fromPlayer && !fromQueue) linksLoading else needsLinks && menuLinksLoading,
        showSleepTimer = fromPlayer && !fromQueue,
        onRollbackToOriginal = if (fromPlayer &&
            song.hasYouTubeOriginal() &&
            song.localUri == null &&
            song.videoId !in pinnedToOriginal &&
            !playingYouTubesOwn(song.videoId, controller) &&
            controller?.currentMediaItem?.mediaId == song.videoId
        ) {
            {
                controller?.revertToOriginal()
                songActions = null
            }
        } else {
            null
        },
        onUpgradeQuality = if (fromPlayer &&
            (
                song.videoId in pinnedToOriginal ||
                    playingYouTubesOwn(song.videoId, controller)
                ) &&
            song.localUri == null &&
            controller?.currentMediaItem?.mediaId == song.videoId
        ) {
            {
                val activeController = controller
                activeController?.upgradeQuality()
                songActions = null
            }
        } else {
            null
        },
        upgradeQualityInProgress = fromPlayer && song.videoId in qualityUpgradesInFlight,
        onToggleAudioVersion = onToggleVersion,
        isAudioVersion = menuIsAudioVersion,
        audioVersionMissing = song.videoId in missingVersions,
        onShare = share.takeIf { song.videoId.isNotBlank() },
        onCopyLog = if (fromPlayer && !fromQueue) {
            {
                songActions = null
                scope.launch {
                    val text = TrackLog.forTrack(song, NerdStats.current.value)
                    clipboard.setText(AnnotatedString(text))
                    Toast.makeText(
                        context,
                        context.resources.getQuantityString(
                            R.plurals.log_copied_line_count,
                            text.lineSequence().count(),
                            text.lineSequence().count(),
                        ),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        } else {
            null
        },
        onLyricsOffset = if (fromPlayer && !fromQueue) {
            {
                songActions = null
                showLyricsOffset = true
            }
        } else {
            null
        },
        onOpenEqualizer = if (fromPlayer && !fromQueue) {
            {
                songActions = null
                dismissPlayer()
                navigator.push(AppRoute.Equalizer)
            }
        } else {
            null
        },
        onOpenPoster = if (fromPlayer && !fromQueue) {
            {
                songActions = null
                dismissPlayer()
                navigator.push(AppRoute.Poster(song))
                viewModel.loadHistory()
            }
        } else {
            null
        },
        onOpenLyricVideo = if (fromPlayer && !fromQueue) {
            {
                songActions = null
                val durationMs = controller?.duration?.takeIf { it > 0L }
                    ?: song.durationMillis()
                val positionMs = controller?.currentPosition?.coerceAtLeast(0L) ?: 0L
                dismissPlayer()
                openLyricVideoStudio(song, durationMs, positionMs)
            }
        } else {
            null
        },
        onAutomixOverview = if (fromPlayer && !fromQueue && automixOn) {
            {
                songActions = null
                MixViewRequest.open = true
            }
        } else {
            null
        },
        ambientEnabled = if (fromPlayer && !fromQueue) ambientOn else null,
        onToggleAmbient = if (fromPlayer && !fromQueue) {
            {
                val turningOn = !ambientOn
                AmbientPreferences.setEnabled(context, turningOn)
                MediaWidget.refresh(context)
                if (turningOn) {
                    AmbientFullScreen.ensureChannel(context)
                    val blockedNow = AmbientFullScreen.blocked(context)
                    val alertsNow = blockedNow ==
                        AmbientFullScreen.Blocked.NONE ||
                        blockedNow == AmbientFullScreen.Blocked
                            .FULL_SCREEN_NOT_ALLOWED
                    val fullScreenNow = blockedNow !=
                        AmbientFullScreen.Blocked
                            .FULL_SCREEN_NOT_ALLOWED &&
                        AmbientFullScreen.canUse(context)
                    if (!alertsNow || !fullScreenNow) {
                        ambientGuideTick++
                        showAmbientGuide = true
                    }
                } else {
                    AmbientFullScreen.cancel(context)
                }
            }
        } else {
            null
        },
        floatingEnabled = if (fromPlayer && !fromQueue) floatingOn else null,
        onToggleFloating = if (fromPlayer && !fromQueue) {
            {
                val result = FloatingLyricsController.toggle(context)
                if (result == FloatingToggleResult.NEEDS_PERMISSION) {
                    FloatingGuideRequest.request()
                }
            }
        } else {
            null
        },
    )
}

/** The held album or playlist card's menu body. */
