package com.lilybloom.music.ui.player

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.lilybloom.music.data.Http
import com.lilybloom.music.data.canvas.CanvasCache
import kotlinx.coroutines.awaitCancellation
import java.util.Locale


/** Apple serves HLS, Tidal and the community index serve MP4. */
internal fun mimeTypeOf(url: String): String? {
    val path = url.substringBefore('?').lowercase(Locale.ROOT)
    return when {
        path.endsWith(".m3u8") -> MimeTypes.APPLICATION_M3U8
        path.endsWith(".mp4") -> MimeTypes.VIDEO_MP4
        else -> null
    }
}

/** Shared by the displayed clip and the AutoMix standby; silent and no audio focus. */
internal fun newCanvasDecoder(context: Context): ExoPlayer {
    val player = ExoPlayer.Builder(context)
        .setMediaSourceFactory(
            DefaultMediaSourceFactory(CanvasCache.dataSourceFactory(OkHttpDataSource.Factory(Http.client))),
        )
        .build()
    try {
        player.volume = 0f
        player.repeatMode = Player.REPEAT_MODE_ONE
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
            .apply { CanvasPlaybackLimits.maxFrameRate?.let(::setMaxVideoFrameRate) }
            .build()
        return player
    } catch (e: Exception) {
        runCatching { player.release() }
        throw e
    }
}

@Composable
internal fun rememberNowPlayingDecoder(context: Context, teardown: Teardown): NowPlayingCanvasDecoders.Lease? {
    var lease by remember(context) { mutableStateOf<NowPlayingCanvasDecoders.Lease?>(null) }
    LaunchedEffect(context) {
        NowPlayingCanvasDecoders.awaitCapacity()
        val opened = NowPlayingCanvasDecoders.open(context) ?: return@LaunchedEffect
        try {
            lease = opened
            awaitCancellation()
        } finally {
            teardown.disposed = true
            opened.close { teardown.releaseOrphan() }
        }
    }
    return lease
}

/** The phone's decoder behind [CanvasArtworkPlayer] — see [PlayerHost.CanvasVideo]. */
@Composable
internal fun AndroidCanvasVideo(spec: CanvasVideoSpec, modifier: Modifier) {
    key(spec.canvas.url.takeIf { spec.nowPlaying }) {
        AndroidCanvasVideoContents(spec, modifier)
    }
}

@Composable
private fun AndroidCanvasVideoContents(spec: CanvasVideoSpec, modifier: Modifier) {
    AndroidCanvasArtworkPlayer(
        canvas = spec.canvas,
        isPlaying = spec.isPlaying,
        modifier = modifier,
        contentMode = spec.contentMode,
        alignPortraitTop = spec.alignPortraitTop,
        onAspectRatioChanged = spec.onAspectRatioChanged,
        portraitRevealBounds = spec.portraitRevealBounds,
        presentationAlpha = spec.presentationAlpha,
        organicReveal = spec.organicReveal,
        onRenderedChanged = spec.onRenderedChanged,
        onFrameCaptured = spec.onFrameCaptured,
        refreshFrameEveryMs = spec.refreshFrameEveryMs,
        frameCapturePx = spec.frameCapturePx,
        onCoverChanged = spec.onCoverChanged,
        bottomFade = spec.bottomFade,
        bottomFadeEndPx = spec.bottomFadeEndPx,
        pausedForTransition = spec.pausedForTransition,
        resumeDelayMs = spec.resumeDelayMs,
        startPositionMs = spec.startPositionMs,
        revealInstantly = spec.revealInstantly,
        captureStill = spec.captureStill,
        onStillCaptured = spec.onStillCaptured,
        onResumed = spec.onResumed,
        nowPlaying = spec.nowPlaying,
    )
}

/** A ceiling on the frame rate canvas videos are decoded at, or null for none. */
object CanvasPlaybackLimits {
    @Volatile
    var maxFrameRate: Int? = null
}
