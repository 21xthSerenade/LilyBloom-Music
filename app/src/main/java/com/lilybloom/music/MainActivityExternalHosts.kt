package com.lilybloom.music

import android.content.Intent
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lilybloom.music.floating.FloatingGuideRequest
import com.lilybloom.music.floating.FloatingLyricsController
import com.lilybloom.music.floating.FloatingLyricsPreferences
import com.lilybloom.music.floating.FloatingPermissionPopup
import com.lilybloom.music.data.LocalMediaRepository
import com.lilybloom.music.data.model.PlaybackSourceType
import com.lilybloom.music.data.model.SearchFilter
import com.lilybloom.music.data.model.SearchResult
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.playback.LinkRequest
import com.lilybloom.music.playback.MusicLink
import com.lilybloom.music.playback.QueueSource
import androidx.media3.session.MediaController
import com.lilybloom.music.ui.MainViewModel
import com.lilybloom.music.ui.navigation.AppNavigator
import com.lilybloom.music.data.YtMusicRepository
import androidx.compose.runtime.DisposableEffect

/** The floating lyrics permission guide, asked for from outside the composition. */
@Composable
internal fun FloatingGuideHost() {
    val context = LocalContext.current
    var showFloatingGuide by remember { mutableStateOf(false) }
    var floatingGuideAwaitingReturn by remember { mutableStateOf(false) }
    var floatingPermissionGranted by remember {
        mutableStateOf(FloatingLyricsController.canDrawOverlays(context))
    }
    val floatingGuideRequested by
        FloatingGuideRequest.pending.collectAsStateWithLifecycle()
    LaunchedEffect(floatingGuideRequested) {
        if (floatingGuideRequested) {
            floatingPermissionGranted =
                FloatingLyricsController.canDrawOverlays(context)
            showFloatingGuide = true
            FloatingGuideRequest.handled()
        }
    }
    val floatingLifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(floatingLifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                floatingPermissionGranted =
                    FloatingLyricsController.onPermissionMaybeGranted(context)
                if (floatingGuideAwaitingReturn) {
                    floatingGuideAwaitingReturn = false
                    if (FloatingLyricsPreferences.isEnabled(context)) {
                        showFloatingGuide = true
                    }
                }
            }
        }
        floatingLifecycleOwner.lifecycle.addObserver(observer)
        onDispose { floatingLifecycleOwner.lifecycle.removeObserver(observer) }
    }
    if (showFloatingGuide) {
        FloatingPermissionPopup(
            permissionGranted = floatingPermissionGranted,
            onOpenSettings = {
                if (floatingPermissionGranted) {
                    showFloatingGuide = false
                } else {
                    showFloatingGuide = false
                    floatingGuideAwaitingReturn = true
                    val opened = runCatching {
                        context.startActivity(
                            FloatingLyricsController.overlaySettingsIntent(context),
                        )
                    }.isSuccess
                    if (!opened) {
                        floatingGuideAwaitingReturn = false
                        showFloatingGuide = true
                    }
                }
            },
            onDismiss = {
                showFloatingGuide = false
                floatingGuideAwaitingReturn = false
            },
        )
    }
}

/** Links from outside the app: a YouTube Music link tapped elsewhere. */
@Composable
internal fun ExternalLinksHost(
    controller: MediaController?,
    viewModel: MainViewModel,
    navigator: AppNavigator,
    dismissPlayer: () -> Unit,
    playRadio: (Song, QueueSource) -> Unit,
    playFrom: (List<Song>, Int, QueueSource) -> Unit,
    sharedLinkLabel: String,
    searchLabel: String,
    openedFileLabel: String,
    onOpenSearchTab: () -> Unit,
    onShowNowPlaying: () -> Unit,
) {
    val context = LocalContext.current
    /** A YouTube Music link tapped elsewhere on the device. */
    val linkRequest by MusicLink.pending.collectAsStateWithLifecycle()
    LaunchedEffect(linkRequest, controller) {
        val request = linkRequest ?: return@LaunchedEffect
        val session = controller ?: return@LaunchedEffect
        when (request) {
            is LinkRequest.Track -> {
                val song = YtMusicRepository.trackLinks(request.videoId).getOrNull()
                if (song == null) {
                    Toast.makeText(
                        context,
                        context.getString(R.string.couldnt_open_link),
                        Toast.LENGTH_SHORT,
                    ).show()
                } else {
                    playRadio(
                        song,
                        QueueSource(sharedLinkLabel, PlaybackSourceType.SHARED_LINK, song.videoId),
                    )
                }
            }
            is LinkRequest.Page -> {
                dismissPlayer()
                viewModel.openDetail(request.browseId, title = "")
            }
            is LinkRequest.Search -> {
                val songs = if (!request.play) null else {
                    YtMusicRepository.search(request.query, SearchFilter.SONGS).getOrNull()
                        ?.filterIsInstance<SearchResult.Track>()
                }
                val top = songs?.firstOrNull()?.song
                if (top != null) {
                    playRadio(top, QueueSource(searchLabel, PlaybackSourceType.SEARCH))
                } else {
                    dismissPlayer()
                    navigator.clear()
                    onOpenSearchTab()
                    viewModel.searchFor(request.query)
                }
            }
            LinkRequest.Resume -> if (session.mediaItemCount > 0) session.play()
            is LinkRequest.LocalFile -> {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        request.uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                }
                val song = LocalMediaRepository.songFromUri(context, request.uri)
                playFrom(
                    listOf(song),
                    0,
                    QueueSource(openedFileLabel, PlaybackSourceType.SHARED_LINK, song.localUri),
                )
                onShowNowPlaying()
            }
        }
        MusicLink.handled()
    }
}
