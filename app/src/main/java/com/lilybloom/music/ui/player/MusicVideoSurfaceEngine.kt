@file:OptIn(androidx.media3.common.util.UnstableApi::class)
package com.lilybloom.music.ui.player

import android.content.Context
import android.os.SystemClock
import android.view.TextureView
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal fun MusicVideoEngine.topSurface(): MusicVideoEngine.Surface? =
    surfaces.lastOrNull { s -> surfaces.none { it.priority > s.priority } }

internal fun MusicVideoEngine.top(): TextureView? = topSurface()?.view

/** A fresh attachment identity for [view]; a promoted surface is re-attached. */
private fun MusicVideoEngine.newSurface(
    view: TextureView,
    priority: Int,
): MusicVideoEngine.Surface = MusicVideoEngine.Surface(
    view = view,
    priority = priority,
    attachmentId = ++nextSurfaceAttachmentId,
    attachedAtElapsedMs = SystemClock.elapsedRealtime(),
)

/**
 * Binds the player to [surface] as the top surface. The previous
 * surface's confirmed frame proves nothing about this attachment:
 * frameOn stays empty until this attachment's own first-frame
 * callback. repaint() only asks the decoder to draw again.
 */
private fun MusicVideoEngine.bindTopSurface(surface: MusicVideoEngine.Surface, exo: ExoPlayer) {
    _frameOn.value = null
    exo.setVideoTextureView(surface.view)
    repaint()
    markFrameWhenReady(surface.view, exo)
}

/** Puts the picture on [view] until the returned release is called. */
internal fun MusicVideoEngine.claim(view: TextureView, priority: Int): () -> Unit {
    releaseJob?.cancel()
    // Re-claiming the same view is a new attachment with a new token;
    // the superseded claim's release must not remove this one.
    surfaces.removeAll { it.view === view }
    val surface = newSurface(view, priority)
    surfaces += surface
    val app = view.context.applicationContext
    if (prefs == null) {
        prefs = app.getSharedPreferences("music_video", Context.MODE_PRIVATE).also { stored ->
            val held = stored.getInt(KEY_QUALITY, 0).takeIf { it > 0 }
            _quality.value = _quality.value.copy(held = held)
        }
    }
    val exo = ensurePlayer(app)
    if (exo.playbackState == Player.STATE_READY && exo.videoSize.width > 0) {
        noteReadyToRender()
    }
    recordPreparation(
        if (exo.playbackState == Player.STATE_READY && exo.videoSize.width > 0) {
            VideoReadiness.READY_TO_RENDER
        } else {
            _preparation.value.readiness
        },
        "surface-attached",
        "priority=$priority attachment=${surface.attachmentId} state=${exo.playbackState} " +
            "frameConfirmed=${firstFrameGate.isConfirmed(loadGeneration, surface.attachmentId)}",
    )
    if (topSurface() === surface) {
        bindTopSurface(surface, exo)
    } else if (_frameOn.value === view) {
        // Demoted by this re-claim: the player is bound elsewhere.
        _frameOn.value = null
    }
    val preparedId = loadedId
    if (preparedId == null || !activatePreparedVideo(preparedId)) refresh()
    return release@{
        val index = surfaces.indexOfFirst { it.attachmentId == surface.attachmentId }
        // A stale release for a superseded attachment changes nothing.
        if (index < 0) return@release
        recordPreparation(
            _preparation.value.readiness,
            "surface-detached",
            "priority=$priority attachment=${surface.attachmentId}",
        )
        val wasTop = topSurface()?.attachmentId == surface.attachmentId
        surfaces.removeAt(index)
        if (!wasTop) return@release
        _frameOn.value = null
        val next = topSurface()
        if (next != null) {
            // Promotion re-attaches the player to that view, so it gets
            // a new token and must confirm its own first frame again.
            val promoted = newSurface(next.view, next.priority)
            surfaces[surfaces.indexOf(next)] = promoted
            recordPreparation(
                _preparation.value.readiness,
                "surface-promoted",
                "priority=${promoted.priority} attachment=${promoted.attachmentId} " +
                    "frameConfirmed=false",
            )
            bindTopSurface(promoted, exo)
        } else {
            exo.clearVideoTextureView(view)
            releaseJob = scope.launch {
                delay(RELEASE_GRACE_MS)
                if (surfaces.isEmpty()) {
                    val keepPrepared = preparationCandidate?.videoId == loadedId &&
                        audioIsPlaying()
                    if (keepPrepared) {
                        player?.playWhenReady = false
                        sourceOwnership.demoteCurrent()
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

/** Decoder progress for this load; distinct from buffer and frame. */
internal fun MusicVideoEngine.noteDecoderInitialized() {
    if (!sourceIsCurrent()) return
    if (decoderInitializedGeneration != loadGeneration) {
        decoderInitializedGeneration = loadGeneration
        decoderInitializedAtMs = SystemClock.elapsedRealtime()
    }
}

/** Ready-to-render progress for this load; still not a frame. */
internal fun MusicVideoEngine.noteReadyToRender() {
    if (!sourceIsCurrent() || topSurface() == null) return
    if (readyToRenderGeneration != loadGeneration) {
        readyToRenderGeneration = loadGeneration
        readyToRenderAtMs = SystemClock.elapsedRealtime()
    }
}

/**
 * Rendered-frame confirmation for one load generation on one surface
 * attachment, from the decoder callback only. A frame confirmed on
 * surface A never confirms surface B in the same generation, and a
 * callback carrying A's token cannot confirm B. Ready-state polling
 * and repaint() never confirm.
 */
internal class FirstFrameGate {
    private var confirmedGeneration = -1
    private var confirmedAttachmentId = -1L

    fun tryConfirm(
        generation: Int,
        currentGeneration: Int,
        loadedId: String?,
        id: String,
        surfaceAttachmentId: Long,
        currentSurfaceAttachmentId: Long?,
    ): Boolean {
        if (generation != currentGeneration || loadedId != id) return false
        if (currentSurfaceAttachmentId == null ||
            surfaceAttachmentId != currentSurfaceAttachmentId
        ) {
            return false
        }
        if (isConfirmed(generation, surfaceAttachmentId)) return false
        confirmedGeneration = generation
        confirmedAttachmentId = surfaceAttachmentId
        return true
    }

    fun isConfirmed(generation: Int, surfaceAttachmentId: Long): Boolean =
        confirmedGeneration == generation && confirmedAttachmentId == surfaceAttachmentId

    /** Whether any surface has confirmed a frame for [generation]. */
    fun isGenerationConfirmed(generation: Int): Boolean =
        confirmedGeneration == generation
}

/**
 * The one place a rendered frame becomes real: shown on this surface
 * with the watchdog stood down, and, for the generation's first
 * surface only, one-time cache ready. Only onRenderedFirstFrame may call
 * this; STATE_READY plus video size is readiness, not a frame.
 */
internal fun MusicVideoEngine.confirmRenderedFrame(
    view: TextureView?,
    id: String,
    generation: Int,
    surfaceAttachmentId: Long,
): Boolean {
    if (!sourceIsCurrent()) return false
    val surface = topSurface() ?: return false
    if (view !== surface.view) return false
    val firstForGeneration = !firstFrameGate.isGenerationConfirmed(generation)
    if (!firstFrameGate.tryConfirm(
            generation = generation,
            currentGeneration = loadGeneration,
            loadedId = loadedId,
            id = id,
            surfaceAttachmentId = surfaceAttachmentId,
            currentSurfaceAttachmentId = surface.attachmentId,
        )
    ) {
        return false
    }
    // First frame reads the same locked alignment snapshot as the
    // initial seek and sync; only the generation label may follow a
    // recovery load, the mapping itself never moves here.
    val alignment = ensureAlignmentLockedForLoad()
    _frameOn.value = surface.view
    _shownVideoId.value = id
    // Replacement frame is real: retained visual and recovery budget end.
    clearRetainedVisual(id)
    recoveryAttempts.remove(id)
    recordPreparation(
        VideoReadiness.FIRST_FRAME_RENDERED,
        "first-frame-rendered",
        "generation=$generation attachment=$surfaceAttachmentId " +
            "firstForGeneration=$firstForGeneration " +
            "alignmentState=${alignment?.state} " +
            "alignmentOffsetMs=${alignment?.offsetMs} " +
            "alignmentLockedGeneration=${alignment?.lockedLoadGeneration} " +
            "alignmentCorrectionApplied=${alignment?.correctionApplied}",
        officialVideoId = id,
    )
    diag(
        id, "first-frame",
        "rendered ${player?.videoSize?.width}x${player?.videoSize?.height} " +
            "attachment=$surfaceAttachmentId",
    )
    frameConfirmationJob?.cancel()
    frameConfirmationJob = null
    watchdogRetried.remove(id)
    watchdogJob?.cancel()
    watchdogJob = null
    watchdogVideoId = null
    watchdogGeneration = -1
    watchdogAttachmentId = null
    if (firstForGeneration) {
        firstFrameAtMs = SystemClock.elapsedRealtime()
        oneTimeFirstFrame()
    }
    return true
}

/**
 * Poll readiness after a surface claim. STATE_READY and a video size
 * prove READY_TO_RENDER only: frameOn, fallback, watchdog, one-time
 * cache, and the rendered gate all stay untouched until this
 * attachment's onRenderedFirstFrame, even if another surface already
 * confirmed a frame for the same load generation.
 */
internal fun MusicVideoEngine.markFrameWhenReady(view: TextureView, exo: ExoPlayer) {
    val id = loadedId ?: return
    val generation = loadGeneration
    val surface = topSurface()?.takeIf { it.view === view } ?: return
    if (firstFrameGate.isConfirmed(generation, surface.attachmentId)) {
        _frameOn.value = view
        loadedId?.let {
            clearRetainedVisual(it)
            recoveryAttempts.remove(it)
        }
        if (watchdogAttachmentId != surface.attachmentId) {
            watchdogJob?.cancel()
            watchdogJob = null
            watchdogVideoId = null
            watchdogGeneration = -1
            watchdogAttachmentId = null
        }
        return
    }
    // This attachment owes a first frame: the watchdog guards it even
    // when another surface already showed this generation.
    startWatchdog(id, generation)
    frameConfirmationJob?.cancel()
    frameConfirmationJob = scope.launch {
        repeat(40) {
            delay(300L)
            if (topSurface()?.attachmentId != surface.attachmentId) return@launch
            if (loadedId != id || generation != loadGeneration || !sourceIsCurrent()) {
                return@launch
            }
            if (firstFrameGate.isConfirmed(generation, surface.attachmentId)) {
                return@launch
            }
            if (exo.playbackState == Player.STATE_READY && exo.videoSize.width > 0) {
                noteReadyToRender()
                recordPreparation(
                    VideoReadiness.READY_TO_RENDER,
                    "ready-to-render-poll",
                    "attachment=${surface.attachmentId} surfaceReady=${view.isAvailable} " +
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

/**
 * A paused decoder handed a new surface draws nothing until asked to.
 * This only requests a redraw; it is never proof a frame landed.
 */
internal fun MusicVideoEngine.repaint() {
    val exo = player ?: return
    if (!exo.playWhenReady && exo.playbackState != Player.STATE_IDLE &&
        _shownVideoId.value == loadedId
    ) {
        exo.seekTo(exo.currentPosition)
    }
}
