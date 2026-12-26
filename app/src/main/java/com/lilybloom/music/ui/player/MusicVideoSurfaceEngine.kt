@file:OptIn(androidx.media3.common.util.UnstableApi::class)
package com.lilybloom.music.ui.player

import android.content.Context
import android.view.TextureView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** The surface in front: the highest priority, the latest of equals. */
internal fun MusicVideoEngine.top(): TextureView? = surfaces.lastOrNull { s -> surfaces.none { it.priority > s.priority } }?.view

/** Warm resume inside the grace window; the player is released after it. */
internal fun MusicVideoEngine.scheduleGraceRelease() {
    if (releaseJob?.isActive == true) return
    releaseJob = scope.launch {
        delay(RELEASE_GRACE_MS)
        if (surfaces.isEmpty() || rawWanted() == null) unload(releasePlayer = true)
    }
}

/** Puts the picture on [view] until the returned release is called. */
internal fun MusicVideoEngine.claim(view: TextureView, priority: Int): () -> Unit {
    releaseJob?.cancel()
    releaseJob = null
    surfaces.removeAll { it.view === view }
    surfaces += MusicVideoEngine.Surface(view, priority)
    val app = view.context.applicationContext
    appContext = app
    MusicVideoCache.init(app)
    if (prefs == null) {
        prefs = app.getSharedPreferences("music_video", Context.MODE_PRIVATE).also { stored ->
            val held = stored.getInt(KEY_QUALITY, 0).takeIf { it > 0 }
            _quality.value = _quality.value.copy(held = held)
        }
    }
    val exo = ensurePlayer(app)
    if (top() === view) {
        if (_frameOn.value !== view) _frameOn.value = null
        exo.setVideoTextureView(view)
        repaint()
        markFrameWhenReady(view, exo)
    }
    refresh()
    return release@{
        val wasTop = top() === view
        surfaces.removeAll { it.view === view }
        view.keepScreenOn = false
        if (!wasTop) return@release
        if (_frameOn.value === view) _frameOn.value = null
        val next = top()
        val current = player
        if (next != null) {
            current?.setVideoTextureView(next)
            repaint()
            current?.let { markFrameWhenReady(next, it) }
            // Collapse or handoff: re-evaluate the cap with hysteresis.
            scheduleCapReevaluation()
            sync()
        } else {
            current?.clearVideoTextureView(view)
            if (next == null) onLastSurfaceDetached()
        }
    }
}

/** Rebind the front surface once its texture exists again. */
internal fun MusicVideoEngine.reassertSurface(view: TextureView) {
    if (top() !== view) return
    val exo = player ?: return
    if (_frameOn.value !== view) _frameOn.value = null
    exo.setVideoTextureView(view)
    repaint()
    markFrameWhenReady(view, exo)
    refresh()
}

/** Main parity: READY plus video size proves a frame after handoff. */
internal fun MusicVideoEngine.markFrameWhenReady(view: TextureView, exo: ExoPlayer) {
    val id = loadedId ?: return
    val epoch = sourceEpoch
    frameProofJob?.cancel()
    frameProofJob = scope.launch {
        repeat(20) {
            delay(300L)
            if (top() !== view || _frameOn.value === view) return@launch
            if (loadedId != id || epoch != sourceEpoch || !sourceIsCurrent()) return@launch
            if (exo.playbackState == Player.STATE_READY && exo.videoSize.width > 0) {
                onFrameProven()
                return@launch
            }
        }
    }
}

/** Zero surfaces: cancel resolves, never prepare or play, keep one intent. */
internal fun MusicVideoEngine.onLastSurfaceDetached() {
    frameProofJob?.cancel()
    frameProofJob = null
    firstFrameWatchdogJob?.cancel()
    firstFrameWatchdogJob = null
    capChangeJob?.cancel()
    capChangeJob = null
    player?.playWhenReady = false
    syncJob?.cancel()
    syncJob = null
    val wantedId = rawWanted()?.videoId
    deferredLoadId = when {
        wantedId == null -> null
        // A prepared source resumes in place; anything else reloads once.
        wantedId == loadedId && sourceIsCurrent() -> null
        else -> wantedId
    }
    needsReload = deferredLoadId != null
    if (phase == VideoLifecyclePolicy.Phase.Resolving) {
        phase = VideoLifecyclePolicy.Phase.Deferred
    }
    releaseJob?.cancel()
    releaseJob = null
    scheduleGraceRelease()
}

internal fun MusicVideoEngine.ensurePlayer(context: Context): ExoPlayer = player ?: run {
    // Byte ceiling follows the held quality, not just Auto: a held
    // 1080p stream under the 720p ceiling rebuffers on size alone.
    val capHeight = maxOf(AUTO_HEIGHT, _quality.value.held ?: AUTO_HEIGHT)
    playerBufferBytes = VideoLifecyclePolicy.targetBufferBytes(capHeight)
    ExoPlayer.Builder(
        context,
        DefaultRenderersFactory(context).setEnableDecoderFallback(true),
    )
    .setLoadControl(
        DefaultLoadControl.Builder()
            .setBufferDurationsMs(5_000, 15_000, 1_000, 2_000)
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
        setVideoFrameMetadataListener(frameMetadataListener)
    }
    .also { player = it }
}

/** A paused decoder handed a new surface draws nothing until asked to. */
internal fun MusicVideoEngine.repaint() {
    val exo = player ?: return
    if (!exo.playWhenReady && exo.playbackState != Player.STATE_IDLE &&
        _shownVideoId.value == loadedId
    ) {
        exo.seekTo(exo.currentPosition)
    }
}
