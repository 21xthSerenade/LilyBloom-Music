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
    recordPreparation(
        if (exo.playbackState == Player.STATE_READY && exo.videoSize.width > 0) {
            VideoReadiness.READY_TO_RENDER
        } else {
            _preparation.value.readiness
        },
        "surface-attached",
        "priority=$priority state=${exo.playbackState}",
    )
    if (top() === view) {
        _frameOn.value = null
        exo.setVideoTextureView(view)
        repaint()
        markFrameWhenReady(view, exo)
    }
    val preparedId = loadedId
    if (preparedId == null || !activatePreparedVideo(preparedId)) refresh()
    return release@{
        recordPreparation(
            _preparation.value.readiness,
            "surface-detached",
            "priority=$priority",
        )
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
                if (surfaces.isEmpty()) {
                    val keepPrepared = preparationCandidate?.videoId == loadedId &&
                        audioIsPlaying()
                    if (keepPrepared) {
                        player?.playWhenReady = false
                        recordPreparation(
                            _preparation.value.readiness,
                            "prepared-video-retained",
                            "surface released while audio playing",
                            officialVideoId = loadedId,
                        )
                    } else {
                        unload()
                    }
                }
            }
        }
    }
}

/**
 * Exactly one rendered-frame confirmation per load generation, from the
 * decoder callback only. Ready-state polling never confirms. A stale
 * generation, or a different video than the one loaded, never confirms.
 */
internal class FirstFrameGate {
    private var confirmedGeneration = -1

    fun tryConfirm(generation: Int, currentGeneration: Int, loadedId: String?, id: String): Boolean {
        if (generation != currentGeneration || loadedId != id) return false
        if (confirmedGeneration == generation) return false
        confirmedGeneration = generation
        return true
    }

    fun isConfirmed(generation: Int): Boolean = confirmedGeneration == generation
}

/**
 * The one place a rendered frame becomes real: shown, one-time cache
 * ready, watchdog stood down. Only onRenderedFirstFrame may call this;
 * STATE_READY plus video size is readiness, not a presented frame.
 */
internal fun MusicVideoEngine.confirmRenderedFrame(
    view: TextureView?,
    id: String,
    generation: Int,
): Boolean {
    if (!sourceIsCurrent()) return false
    if (!firstFrameGate.tryConfirm(generation, loadGeneration, loadedId, id)) return false
    _frameOn.value = view ?: top()
    _shownVideoId.value = id
    firstFrameAtMs = android.os.SystemClock.elapsedRealtime()
    recordPreparation(
        VideoReadiness.FIRST_FRAME_RENDERED,
        "first-frame-rendered",
        "generation=$generation",
        officialVideoId = id,
    )
    oneTimeFirstFrame()
    diag(id, "first-frame", "rendered ${player?.videoSize?.width}x${player?.videoSize?.height}")
    watchdogRetried.remove(id)
    scheduleAdaptiveQualityUpgrade(id, generation)
    watchdogJob?.cancel()
    watchdogJob = null
    frameConfirmationJob?.cancel()
    frameConfirmationJob = null
    return true
}

/**
 * Poll readiness after a surface claim. STATE_READY and a video size
 * prove READY_TO_RENDER only: fallback, watchdog, one-time cache, and
 * the rendered gate all stay untouched until onRenderedFirstFrame.
 */
internal fun MusicVideoEngine.markFrameWhenReady(view: TextureView, exo: ExoPlayer) {
    val id = loadedId ?: return
    val generation = loadGeneration
    if (firstFrameGate.isConfirmed(generation)) {
        if (top() === view) _frameOn.value = view
        return
    }
    frameConfirmationJob?.cancel()
    frameConfirmationJob = scope.launch {
        repeat(40) {
            delay(300L)
            if (top() !== view) return@launch
            if (loadedId != id || generation != loadGeneration || !sourceIsCurrent()) {
                return@launch
            }
            if (exo.playbackState == Player.STATE_READY && exo.videoSize.width > 0) {
                recordPreparation(
                    VideoReadiness.READY_TO_RENDER,
                    "ready-to-render-poll",
                    "surfaceReady=${view.isAvailable} " +
                        "size=${exo.videoSize.width}x${exo.videoSize.height}",
                    officialVideoId = id,
                )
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
            .setBufferDurationsMs(15_000, 50_000, 500, 1_500)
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


/** 480p adaptive start may rise only after stable buffer and throughput. */
internal fun MusicVideoEngine.scheduleAdaptiveQualityUpgrade(id: String, generation: Int) {
    val targetCap = capFor(id)
    if (loadedCap != METERED_HEIGHT || targetCap <= loadedCap || qualityUpgradeAttempted == id to targetCap) return
    qualityUpgradeJob?.cancel()
    qualityUpgradeJob = scope.launch {
        delay(15_000L)
        val exo = player ?: return@launch
        if (generation != loadGeneration || loadedId != id || surfaces.isEmpty() || !preparationForeground) return@launch
        val throughput = freshWarmThroughputKbps(
            lastWarmThroughputKbps,
            lastWarmThroughputAtMs,
            android.os.SystemClock.elapsedRealtime(),
        ) ?: return@launch
        if (throughput < 5_000L || exo.totalBufferedDuration < 10_000L) return@launch
        recordPreparation(
            VideoReadiness.FIRST_FRAME_RENDERED,
            "quality-upgrade",
            "from=${loadedCap}p to=${AUTO_HEIGHT}p throughputKbps=$throughput bufferedDurationMs=${exo.totalBufferedDuration}",
            officialVideoId = id,
            cap = AUTO_HEIGHT,
        )
        stepDown.remove(id)
        // Bypass prepared activation for this one deliberate quality reload.
        loadedStream = null
        qualityUpgradeAttempted = id to targetCap
        load(id, requireExactCap = true)
    }
}
