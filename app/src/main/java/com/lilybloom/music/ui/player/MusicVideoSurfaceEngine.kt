@file:OptIn(androidx.media3.common.util.UnstableApi::class)
package com.lilybloom.music.ui.player

import android.content.Context
import android.graphics.SurfaceTexture
import android.os.Looper
import android.os.SystemClock
import android.view.Surface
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
 * callback. The one redraw seek only asks the decoder to draw
 * again into the fresh epoch; it confirms nothing by itself.
 */
private fun MusicVideoEngine.bindTopSurface(surface: MusicVideoEngine.Surface, exo: ExoPlayer) {
    _frameOn.value = null
    // Own the output Surface so the analytics event can be matched
    // to this exact texture; Media3's TextureView surface is opaque.
    exo.clearVideoSurface()
    installTextureFrameListener(surface)
    val listener = textureFrameListeners[surface.view]
    val output = listener?.bindOutput(surface.view.surfaceTexture) {
        videoOutput = it
        exo.setVideoSurface(it)
    }
    beginFrameEpoch(surface)
    redrawReattachedSurface(exo, "surface-reattach-redraw")
    markFrameWhenReady(surface.view, exo)
}

/**
 * A reattached surface whose video already showed elsewhere owes
 * one redraw: without it a paused decoder draws nothing, and a
 * playing one may never re-fire the analytics first-frame event
 * the new epoch's barrier waits for. A frame already confirmed on
 * this surface, or a load that never showed, needs no redraw here.
 */
internal fun shouldRedrawReattachedSurface(
    shownVideoId: String?,
    loadedId: String?,
    frameOnThisSurface: Boolean,
    playbackState: Int,
): Boolean = loadedId != null && shownVideoId == loadedId &&
    !frameOnThisSurface &&
    playbackState != Player.STATE_IDLE &&
    playbackState != Player.STATE_ENDED

/**
 * The one redraw seek for this attachment and texture. Claim then
 * activation, or promotion alone, therefore seek exactly once;
 * a replacement texture on the same attachment earns its own.
 * Confirmation still needs the epoch's analytics barrier plus a
 * texture update, exactly as before.
 */
internal fun MusicVideoEngine.redrawReattachedSurface(
    exo: ExoPlayer,
    stage: String,
): Boolean {
    val surface = topSurface() ?: return false
    if (!shouldRedrawReattachedSurface(
            shownVideoId = _shownVideoId.value,
            loadedId = loadedId,
            frameOnThisSurface = _frameOn.value === surface.view,
            playbackState = exo.playbackState,
        )
    ) {
        return false
    }
    val texture = surface.view.surfaceTexture
    if (attachmentRedrawAttachmentId == surface.attachmentId &&
        attachmentRedrawTexture === texture
    ) {
        return false
    }
    attachmentRedrawAttachmentId = surface.attachmentId
    attachmentRedrawTexture = texture
    recordPreparation(
        _preparation.value.readiness,
        stage,
        "attachment=${surface.attachmentId} positionMs=${exo.currentPosition} " +
            "state=${exo.playbackState} playWhenReady=${exo.playWhenReady}",
        officialVideoId = loadedId,
    )
    seek(exo, exo.currentPosition)
    return true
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
            output = listener.outputSurface,
        ),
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
            output = listener.outputSurface,
        ),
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
        token.texture === surface.view.surfaceTexture &&
        token.output === listener.outputSurface
    ) {
        return
    }
    // A fresh output object asks Media3 for a fresh first-frame
    // event for this epoch; re-setting the same Surface may not.
    listener.bindOutput(surface.view.surfaceTexture) { output ->
        videoOutput = output
        player?.setVideoSurface(output)
    }
    beginFrameEpoch(surface)
}

internal fun MusicVideoEngine.invalidateFrameEpochs() {
    textureFrameListeners.values.forEach { it.invalidateEpoch() }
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
        existing.delegate = null
        existing.invalidateEpoch()
        return
    }
    // No delegate: the engine owns the output Surface and handles
    // texture available/destroyed itself. A stale Media3 texture
    // listener must not install its own opaque surface.
    val listener = TextureFrameListener(
        view = view,
        attachmentId = surface.attachmentId,
        delegate = null,
    )
    textureFrameListeners[view] = listener
    view.surfaceTextureListener = listener
}

/**
 * Identity captured when a frame epoch begins: the load, its
 * generation, the surface attachment, the exact texture, and the
 * exact output Surface the engine handed to Media3.
 */
internal data class FrameEpochToken(
    val videoId: String,
    val loadGeneration: Int,
    val attachmentId: Long,
    val texture: Any?,
    val output: Any?,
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
 * Fail-closed first-frame epoch.
 *
 * A texture update carries no load identity, so it is never paired
 * retroactively and never trusted on timestamp. Confirmation needs,
 * in order: a Media3 analytics first-frame event naming this load
 * and this exact output Surface, a UI-thread barrier posted after
 * that event, then a texture update on this texture. Analytics and
 * the texture listener both run on the UI thread, and the listener
 * runs synchronously while TextureView consumes a buffer, so an
 * update consumed before the barrier is ignored here; an update
 * consumed after it takes the newest queued buffer, which is at or
 * after the frame Media3 already rendered into this output.
 */
internal class TextureFrameEpoch(val token: FrameEpochToken) {
    private var awaitingBarrier = false
    private var armed = false
    private var confirmed = false

    val isConfirmed: Boolean get() = confirmed
    val isArmed: Boolean get() = armed && !confirmed

    /** True when this analytics event should post the barrier. */
    fun onMedia3FirstFrame(
        videoId: String,
        loadGeneration: Int,
        output: Any?,
    ): Boolean {
        if (confirmed || awaitingBarrier || armed) return false
        if (token.videoId != videoId || token.loadGeneration != loadGeneration) {
            return false
        }
        if (output == null || output !== token.output) return false
        awaitingBarrier = true
        return true
    }

    /** Opens the gate to the next texture update; barrier only. */
    fun openBarrier() {
        if (!awaitingBarrier || confirmed) return
        awaitingBarrier = false
        armed = true
    }

    /** True exactly once, for an armed update on this texture. */
    fun onTextureUpdated(eventTexture: Any?): Boolean {
        if (!armed || confirmed || eventTexture !== token.texture) return false
        confirmed = true
        return true
    }
}

/**
 * Production callback adapter core, generic over the Android
 * texture/output objects so unit tests drive the real routing.
 * The texture callback supplies only the texture; identity comes
 * from the epoch state machine, never from a borrowed token.
 */
internal class TextureFrameAdapter(
    private val postBarrier: (Runnable) -> Unit,
    private val currentTexture: () -> Any?,
    private val confirm: (FrameEpochToken) -> Unit,
    private val scheduleRedraw: (Runnable) -> Unit = {},
    private val requestRedraw: (FrameEpochToken) -> Unit = {},
) {
    var boundTexture: Any? = null
        private set
    private var epoch: TextureFrameEpoch? = null

    fun epochToken(): FrameEpochToken? = epoch?.token

    fun beginEpoch(token: FrameEpochToken) {
        boundTexture = token.texture
        epoch = TextureFrameEpoch(token)
    }

    fun invalidateEpoch() {
        epoch = null
    }

    fun onMedia3FirstFrame(videoId: String, loadGeneration: Int, output: Any?) {
        val current = epoch ?: return
        if (!current.onMedia3FirstFrame(videoId, loadGeneration, output)) return
        postBarrier(Runnable {
            // A barrier for a superseded epoch opens nothing.
            if (epoch !== current) return@Runnable
            current.openBarrier()
            // One rendered frame then buffering leaves no second
            // update to confirm with. Ask for a redraw into the
            // already-armed epoch; identity proof is unchanged.
            scheduleRedraw(Runnable {
                if (epoch === current && current.isArmed) {
                    requestRedraw(current.token)
                }
            })
        })
    }

    fun onTextureUpdated(surface: Any?) {
        if (surface == null || surface !== boundTexture) return
        if (surface !== currentTexture()) return
        val current = epoch ?: return
        if (current.onTextureUpdated(surface)) confirm(current.token)
    }
}

internal class TextureFrameListener(
    private val view: TextureView,
    var attachmentId: Long,
    var delegate: TextureView.SurfaceTextureListener?,
) : TextureView.SurfaceTextureListener {
    var outputSurface: Surface? = null
        private set

    private val adapter = TextureFrameAdapter(
        postBarrier = { barrier -> view.post(barrier) },
        currentTexture = { view.surfaceTexture },
        confirm = { token -> confirm(token) },
        scheduleRedraw = { redraw -> view.postDelayed(redraw, 600L) },
        requestRedraw = { token -> requestRedraw(token) },
    )

    val boundTexture: SurfaceTexture?
        get() = adapter.boundTexture as? SurfaceTexture

    fun epochToken(): FrameEpochToken? = adapter.epochToken()

    /**
     * Binds a fresh output Surface for [texture]. [install] hands it
     * to the player before the old output is released.
     */
    fun bindOutput(
        texture: SurfaceTexture?,
        install: (Surface?) -> Unit = {},
    ): Surface? {
        val old = outputSurface
        outputSurface = texture?.let { Surface(it) }
        install(outputSurface)
        if (old !== outputSurface) old?.release()
        return outputSurface
    }

    fun releaseOutput() {
        outputSurface?.release()
        outputSurface = null
    }

    fun beginEpoch(token: FrameEpochToken) = adapter.beginEpoch(token)

    fun invalidateEpoch() = adapter.invalidateEpoch()

    fun onMedia3FirstFrame(videoId: String, loadGeneration: Int, output: Any?) =
        adapter.onMedia3FirstFrame(videoId, loadGeneration, output)

    private fun requestRedraw(token: FrameEpochToken) {
        val texture = token.texture as? SurfaceTexture ?: return
        if (token.attachmentId != attachmentId) return
        if (token.output !== outputSurface) return
        if (texture !== boundTexture || texture !== view.surfaceTexture) return
        val engine = MusicVideoEngine
        if (engine.loadedId != token.videoId ||
            engine.loadGeneration != token.loadGeneration ||
            engine.topSurface()?.attachmentId != token.attachmentId
        ) {
            return
        }
        val exo = engine.player ?: return
        if (exo.playbackState == Player.STATE_IDLE ||
            exo.playbackState == Player.STATE_ENDED
        ) {
            return
        }
        exo.seekTo(exo.currentPosition)
    }

    private fun confirm(token: FrameEpochToken) {
        val texture = token.texture as? SurfaceTexture ?: return
        if (token.attachmentId != attachmentId) return
        if (token.output !== outputSurface) return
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
        if (boundTexture === surface && epochToken() != null) return
        // A replacement texture has shown nothing yet, even on the
        // same view and attachment: fresh output and fresh epoch.
        val engine = MusicVideoEngine
        val top = engine.topSurface()
        if (top?.view === view && top.attachmentId == attachmentId) {
            engine._frameOn.value = null
            bindOutput(surface) { output ->
                engine.videoOutput = output
                engine.player?.setVideoSurface(output)
            }
            engine.beginFrameEpoch(top)
            engine.player?.let { exo ->
                engine.redrawReattachedSurface(exo, "surface-texture-redraw")
                engine.markFrameWhenReady(view, exo)
            }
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
            val engine = MusicVideoEngine
            if (engine.videoOutput === outputSurface) {
                engine.player?.clearVideoSurface()
                engine.videoOutput = null
            }
            releaseOutput()
        }
        return delegate?.onSurfaceTextureDestroyed(surface) ?: true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {
        delegate?.onSurfaceTextureUpdated(surface)
        val engine = MusicVideoEngine
        if (surface === boundTexture && surface === view.surfaceTexture &&
            engine.topSurface()?.attachmentId == attachmentId
        ) {
            engine.lastTextureUpdateAtMs = SystemClock.elapsedRealtime()
            engine.lastTextureAttachmentId = attachmentId
        }
        adapter.onTextureUpdated(surface)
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
            // Promotion is an activation, not just a bind: sync
            // must be running for the surface that took over.
            startSync()
        } else {
            exo.clearVideoSurface()
            videoOutput = null
            val listener = textureFrameListeners.remove(view)
            listener?.invalidateEpoch()
            listener?.releaseOutput()
            if (view.surfaceTextureListener === listener) {
                view.surfaceTextureListener = null
            }
            // The grace keeps the load, not the sync loop: no
            // drift seeks or stall recovery without a surface.
            // The next claim restarts sync through activation.
            stopSync()
            recordPreparation(
                _preparation.value.readiness,
                "surface-release-grace",
                "graceMs=$RELEASE_GRACE_MS syncStopped=true",
                officialVideoId = loadedId,
            )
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
 * and a redraw seek never confirm.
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
    lastTextureUpdateAtMs = SystemClock.elapsedRealtime()
    lastTextureAttachmentId = surfaceAttachmentId
    lastVideoPositionMs = player?.currentPosition ?: Long.MIN_VALUE
    lastVideoPositionAtMs = lastTextureUpdateAtMs
    _frameOn.value = surface.view
    _shownVideoId.value = id
    // Replacement frame is real: retained visual and recovery budget end.
    clearRetainedVisual(id)
    recoveryAttempts.remove(id)
    stallRecoveries.remove(id)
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
    .setLooper(Looper.getMainLooper())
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
