@file:OptIn(androidx.media3.common.util.UnstableApi::class)
package com.lilybloom.music.ui.player

import android.content.Context
import android.view.TextureView
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal fun MusicVideoEngine.top(): TextureView? =
    surfaces.lastOrNull { s -> surfaces.none { it.priority > s.priority } }?.view

/** Puts the picture on [view] until the returned release is called. */
internal fun MusicVideoEngine.claim(view: TextureView, priority: Int): () -> Unit {
    releaseJob?.cancel()
    surfaces.removeAll { it.view === view }
    surfaces += MusicVideoEngine.Surface(view, priority)
    val app = view.context.applicationContext
    if (prefs == null) {
        prefs = app.getSharedPreferences("music_video", Context.MODE_PRIVATE).also { stored ->
            val held = stored.getInt(KEY_QUALITY, 0).takeIf { it > 0 }
            _quality.value = _quality.value.copy(held = held)
        }
    }
    val exo = ensurePlayer(app)
    if (top() === view) {
        _frameOn.value = null
        exo.setVideoTextureView(view)
        repaint()
        markFrameWhenReady(view, exo)
    }
    refresh()
    return release@{
        val wasTop = top() === view
        surfaces.removeAll { it.view === view }
        if (!wasTop) return@release
        if (_frameOn.value === view) _frameOn.value = null
        val next = top()
        if (next != null) {
            exo.setVideoTextureView(next)
            repaint()
            markFrameWhenReady(next, exo)
        } else {
            exo.clearVideoTextureView(view)
            releaseJob = scope.launch {
                delay(RELEASE_GRACE_MS)
                if (surfaces.isEmpty()) unload()
            }
        }
    }
}

/** A decoder handed a new surface mid-stream may not re-fire onRenderedFirstFrame. */
internal fun MusicVideoEngine.markFrameWhenReady(view: TextureView, exo: ExoPlayer) {
    val id = loadedId ?: return
    val generation = loadGeneration
    scope.launch {
        repeat(20) {
            delay(300L)
            if (top() !== view || _frameOn.value === view) return@launch
            if (loadedId != id || generation != loadGeneration || !sourceIsCurrent()) return@launch
            if (exo.playbackState == Player.STATE_READY && exo.videoSize.width > 0) {
                _frameOn.value = view
                _shownVideoId.value = id
                watchdogJob?.cancel()
                return@launch
            }
        }
    }
}

internal fun MusicVideoEngine.ensurePlayer(context: Context): ExoPlayer = player ?: ExoPlayer.Builder(
    context,
    DefaultRenderersFactory(context).setEnableDecoderFallback(true),
)
    .setLoadControl(
        DefaultLoadControl.Builder()
            .setBufferDurationsMs(15_000, 50_000, 1_000, 2_000)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build(),
    )
    .build()
    .apply {
        volume = 0f
        trackSelectionParameters = trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
            .build()
        addListener(playerListener)
        addAnalyticsListener(analyticsListener)
    }
    .also { player = it }

/** A paused decoder handed a new surface draws nothing until asked to. */
internal fun MusicVideoEngine.repaint() {
    val exo = player ?: return
    if (!exo.playWhenReady && exo.playbackState != Player.STATE_IDLE &&
        _shownVideoId.value == loadedId
    ) {
        exo.seekTo(exo.currentPosition)
    }
}
