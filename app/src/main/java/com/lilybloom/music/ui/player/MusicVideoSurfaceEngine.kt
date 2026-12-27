@file:OptIn(androidx.media3.common.util.UnstableApi::class)
package com.lilybloom.music.ui.player

import android.content.Context
import android.graphics.SurfaceTexture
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
    installTextureFrameListener(surface)
    beginFrameEpoch(surface)
    repaint()
    markFrameWhenReady(surface.view, exo)
}

/**
 * Starts the frame epoch for the installed load on [surface]. The
 * token is captured now, at bind/install time; callbacks never
 * borrow the then-current global load identity. No installed load
 * means no epoch, so stray texture updates confirm nothing.
 */
internal fun MusicVideoEngine.beginFrameEpoch(surface: MusicVideoEngine.Surface) {
    val listener = textureFrameListeners[surface.view] ?: return
    val id = loadedId
    if (id == null || sourceGeneration != loadGeneration) {
        listener.invalidateEpoch()
        return
    }
    listener.beginEpoch(
        FrameEpochToken(
            videoId = id,
            loadGeneration = loadGeneration,
            attachmentId = surface.attachmentId,
            texture = surface.view.surfaceTexture,
        ),
        media3FirstFrameSeen = media3FirstFrameLoad?.let {
            it.first == id && it.second == loadGeneration
        } == true,
    )
}

/** Begins an epoch for a load about to be installed on the top surface. */
internal fun MusicVideoEngine.beginFrameEpochForLoad(videoId: String, generation: Int) {
    textureFrameListeners.values.forEach { it.invalidateEpoch() }
    val surface = topSurface() ?: return
    val listener = textureFrameListeners[surface.view] ?: return
    listener.beginEpoch(
        FrameEpochToken(
            videoId = videoId,
            loadGeneration = generation,
            attachmentId = surface.attachmentId,
            texture = surface.view.surfaceTexture,
        ),
        media3FirstFrameSeen = false,
    )
}

/** Keeps a matching epoch; otherwise starts one for the top surface. */
internal fun MusicVideoEngine.ensureFrameEpoch() {
    val surface = topSurface() ?: return
    val listener = textureFrameListeners[surface.view] ?: return
    val token = listener.epochToken()
    if (token != null && token.videoId == loadedId &&
        token.loadGeneration == loadGeneration &&
        token.attachmentId == surface.attachmentId &&
        token.texture === surface.view.surfaceTexture
    ) {
        return
    }
    beginFrameEpoch(surface)
}

internal fun MusicVideoEngine.invalidateFrameEpochs() {
    textureFrameListeners.values.forEach { it.invalidateEpoch() }
    media3FirstFrameLoad = null
}

/**
 * Wraps the listener Media3 installed on [surface]'s view. Only an
 * update event carrying that view's own SurfaceTexture, while this
 * attachment is top, confirms a frame; every other callback is
 * forwarded to Media3's listener unchanged.
 */
private fun MusicVideoEngine.installTextureFrameListener(
    surface: MusicVideoEngine.Surface,
) {
    val view = surface.view
    val existing = textureFrameListeners[view]
    if (existing != null && view.surfaceTextureListener === existing) {
        existing.attachmentId = surface.attachmentId
        existing.invalidateEpoch()
        return
    }
    val listener = TextureFrameListener(
        view = view,
        attachmentId = surface.attachmentId,
        delegate = view.surfaceTextureListener,
    )
    textureFrameListeners[view] = listener
    view.surfaceTextureListener = listener
}

/**
 * Identity captured when a frame epoch begins: the load, its
 * generation, the surface attachment, and the exact texture.
 * Events carrying any other token are stale and confirm nothing.
 */
internal data class FrameEpochToken(
    val videoId: String,
    val loadGeneration: Int,
    val attachmentId: Long,
    val texture: Any?,
)

/** Unique MediaItem id binding a Media3 analytics event to one load. */
internal fun frameMediaId(videoId: String, loadGeneration: Int): String =
    "lilybloom-video-frame:$loadGeneration:$videoId"

/** Parses [frameMediaId] back to video id and load generation. */
internal fun parseFrameMediaId(mediaId: String?): Pair<String, Int>? {
    val parts = mediaId?.split(":", limit = 3) ?: return null
    if (parts.size != 3 || parts[0] != "lilybloom-video-frame") return null
    val generation = parts[1].toIntOrNull() ?: return null
    return parts[2] to generation
}

/**
 * One bind/load epoch for a texture. Confirmation needs both
 * signals for this exact token: a Media3 first-frame analytics
 * event whose MediaItem id names this load, and a texture update
 * on this attachment's texture past the epoch baseline. A changed
 * timestamp alone proves only that some frame was queued; the
 * baseline timestamp is the last frame consumed before the epoch,
 * so an update still carrying it may be that queued frame.
 */
internal class TextureFrameEpoch(
    val token: FrameEpochToken,
    private val baselineTimestamp: Long,
    media3FirstFrameSeen: Boolean = false,
) {
    private var pendingTextureUpdate = false
    private var media3FirstFrameSeen = media3FirstFrameSeen
    private var confirmed = false

    /** True exactly once, when this update completes both signals. */
    fun onTextureUpdated(
        eventToken: FrameEpochToken,
        eventTexture: Any?,
        timestamp: Long,
    ): Boolean {
        if (confirmed || eventToken != token || eventTexture !== token.texture) {
            return false
        }
        if (timestamp == baselineTimestamp) return false
        pendingTextureUpdate = true
        return completeIfReady()
    }

    /** True exactly once, when this Media3 event completes both signals. */
    fun onMedia3FirstFrame(eventToken: FrameEpochToken): Boolean {
        if (confirmed || eventToken != token) return false
        media3FirstFrameSeen = true
        return completeIfReady()
    }

    private fun completeIfReady(): Boolean {
        if (!pendingTextureUpdate || !media3FirstFrameSeen) return false
        confirmed = true
        return true
    }
}

internal class TextureFrameListener(
    private val view: TextureView,
    var attachmentId: Long,
    private val delegate: TextureView.SurfaceTextureListener?,
) : TextureView.SurfaceTextureListener {
    var boundTexture: SurfaceTexture? = view.surfaceTexture
    private var epoch: TextureFrameEpoch? = null

    fun epochToken(): FrameEpochToken? = epoch?.token

    fun beginEpoch(token: FrameEpochToken, media3FirstFrameSeen: Boolean) {
        boundTexture = token.texture as? SurfaceTexture
        epoch = TextureFrameEpoch(
            token = token,
            baselineTimestamp = boundTexture?.timestamp ?: Long.MIN_VALUE,
            media3FirstFrameSeen = media3FirstFrameSeen,
        )
    }

    fun invalidateEpoch() {
        epoch = null
    }

    /** Routes a Media3 event only to the epoch it names. */
    fun onMedia3FirstFrame(videoId: String, loadGeneration: Int) {
        val current = epoch ?: return
        val token = current.token
        if (token.videoId != videoId || token.loadGeneration != loadGeneration) return
        if (current.onMedia3FirstFrame(token)) confirm(token)
    }

    private fun confirm(token: FrameEpochToken) {
        val texture = token.texture as? SurfaceTexture ?: return
        if (token.attachmentId != attachmentId) return
        if (texture !== boundTexture || texture !== view.surfaceTexture) return
        MusicVideoEngine.confirmRenderedFrame(
            view = view,
            id = token.videoId,
            generation = token.loadGeneration,
            surfaceAttachmentId = token.attachmentId,
            texture = texture,
        )
    }

    override fun onSurfaceTextureAvailable(
        surface: SurfaceTexture,
        width: Int,
        height: Int,
    ) {
        delegate?.onSurfaceTextureAvailable(surface, width, height)
        if (boundTexture === surface && epoch != null) return
        boundTexture = surface
        // A replacement texture has shown nothing yet, even on the
        // same view and attachment: a fresh epoch for the same load.
        val engine = MusicVideoEngine
        val top = engine.topSurface()
        if (top?.view === view && top.attachmentId == attachmentId) {
            engine._frameOn.value = null
            engine.beginFrameEpoch(top)
            engine.player?.let { engine.markFrameWhenReady(view, it) }
        } else {
            invalidateEpoch()
        }
    }

    override fun onSurfaceTextureSizeChanged(
        surface: SurfaceTexture,
        width: Int,
        height: Int,
    ) {
        delegate?.onSurfaceTextureSizeChanged(surface, width, height)
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        if (surface === boundTexture) {
            invalidateEpoch()
            boundTexture = null
        }
        return delegate?.onSurfaceTextureDestroyed(surface) ?: true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {
        delegate?.onSurfaceTextureUpdated(surface)
        if (surface !== boundTexture || surface !== view.surfaceTexture) return
        val current = epoch ?: return
        if (current.onTextureUpdated(current.token, surface, surface.timestamp)) {
            confirm(current.token)
        }
    }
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
            "frameConfirmed=${firstFrameGate.isConfirmed(loadGeneration, surface.attachmentId, surface.view.surfaceTexture)}",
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
            val listener = textureFrameListeners.remove(view)
            listener?.invalidateEpoch()
            if (view.surfaceTextureListener === listener) {
                view.surfaceTextureListener = null
            }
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
    private var confirmedTexture: Any? = null

    fun tryConfirm(
        generation: Int,
        currentGeneration: Int,
        loadedId: String?,
        id: String,
        surfaceAttachmentId: Long,
        currentSurfaceAttachmentId: Long?,
        texture: Any? = null,
    ): Boolean {
        if (generation != currentGeneration || loadedId != id) return false
        if (currentSurfaceAttachmentId == null ||
            surfaceAttachmentId != currentSurfaceAttachmentId
        ) {
            return false
        }
        if (isConfirmed(generation, surfaceAttachmentId, texture)) return false
        confirmedGeneration = generation
        confirmedAttachmentId = surfaceAttachmentId
        confirmedTexture = texture
        return true
    }

    /**
     * A texture-update event confirms only when the event texture is
     * the bound texture and still the view's current texture. A late
     * event for surface A therefore cannot confirm surface B.
     */
    fun tryConfirmTextureUpdate(
        generation: Int,
        currentGeneration: Int,
        loadedId: String?,
        id: String,
        surfaceAttachmentId: Long,
        currentSurfaceAttachmentId: Long?,
        eventTexture: Any?,
        boundTexture: Any?,
        currentTexture: Any?,
    ): Boolean {
        if (eventTexture == null || eventTexture !== boundTexture ||
            eventTexture !== currentTexture
        ) {
            return false
        }
        return tryConfirm(
            generation,
            currentGeneration,
            loadedId,
            id,
            surfaceAttachmentId,
            currentSurfaceAttachmentId,
            texture = eventTexture,
        )
    }

    fun isConfirmed(
        generation: Int,
        surfaceAttachmentId: Long,
        texture: Any? = null,
    ): Boolean =
        confirmedGeneration == generation &&
            confirmedAttachmentId == surfaceAttachmentId &&
            (texture == null || confirmedTexture === texture)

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
    texture: SurfaceTexture?,
): Boolean {
    if (!sourceIsCurrent()) return false
    val surface = topSurface() ?: return false
    if (view !== surface.view) return false
    val boundTexture = textureFrameListeners[surface.view]?.boundTexture
    val firstForGeneration = !firstFrameGate.isGenerationConfirmed(generation)
    if (!firstFrameGate.tryConfirmTextureUpdate(
            generation = generation,
            currentGeneration = loadGeneration,
            loadedId = loadedId,
            id = id,
            surfaceAttachmentId = surfaceAttachmentId,
            currentSurfaceAttachmentId = surface.attachmentId,
            eventTexture = texture,
            boundTexture = boundTexture,
            currentTexture = surface.view.surfaceTexture,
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
 * attachment's texture update, even if another surface already
 * confirmed a frame for the same load generation.
 */
internal fun MusicVideoEngine.markFrameWhenReady(view: TextureView, exo: ExoPlayer) {
    val id = loadedId ?: return
    val generation = loadGeneration
    val surface = topSurface()?.takeIf { it.view === view } ?: return
    if (firstFrameGate.isConfirmed(generation, surface.attachmentId, surface.view.surfaceTexture)) {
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
            if (firstFrameGate.isConfirmed(generation, surface.attachmentId, surface.view.surfaceTexture)) {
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
