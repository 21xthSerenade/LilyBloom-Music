package com.lilybloom.music.playback

import android.os.SystemClock
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.MixBlend
import com.lilybloom.music.data.settings.MixDeck
import com.lilybloom.music.data.settings.MixTransitionView
import com.lilybloom.music.playback.audio.bitperfect.BitPerfectOutput
import com.lilybloom.music.data.settings.SmartAnalysis
import com.lilybloom.music.data.settings.TrackAnalysisState
import com.lilybloom.music.data.settings.TransitionWindow
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.model.QueueEntryIdentity
import com.lilybloom.music.playback.loopmix.LoopMixPort
import com.lilybloom.music.playback.loopmix.LoopMixRenderer
import com.lilybloom.music.playback.loopmix.LoopMixSession
import com.lilybloom.music.playback.loopmix.LoopRegion
import com.lilybloom.music.playback.smart.CrossfadeMode
import com.lilybloom.music.playback.smart.LoopMix
import com.lilybloom.music.playback.smart.FILTER_ECHO_AT
import com.lilybloom.music.playback.smart.FilterTransitionVariant
import com.lilybloom.music.playback.smart.MixWaveform
import com.lilybloom.music.playback.smart.TrackAnalysis
import com.lilybloom.music.playback.smart.TransitionPlan
import com.lilybloom.music.playback.smart.TransitionStyle
import com.lilybloom.music.playback.smart.TransitionTrackInfo
import com.lilybloom.music.playback.smart.echoTailSeconds
import com.lilybloom.music.playback.smart.planTransition
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin
import java.util.Locale
import com.lilybloom.music.playback.CrossfadeController.Companion.MIX_VIEW_CONTEXT
import com.lilybloom.music.playback.CrossfadeController.Companion.TAG
import com.lilybloom.music.playback.CrossfadeController.Companion.IDLE_STEP_MS
import com.lilybloom.music.playback.CrossfadeController.Phase
import com.lilybloom.music.playback.CrossfadeController.Render
import com.lilybloom.music.playback.CrossfadeController.PositionClock
import com.lilybloom.music.playback.CrossfadeController.MixGeometry
import com.lilybloom.music.playback.CrossfadeController.DeckWave

/** Crossfade lifecycle: the ticker, the session listener, finishing and loop teardown. */
internal fun CrossfadeController.Render.onBeat(fraction: Double): Double =
    if (grid > 0) (round(fraction * grid) / grid).coerceIn(1.0 / grid, 1.0 - 1.0 / grid) else fraction

internal fun CrossfadeController.Render.onBar(fraction: Double): Double =
    if (grid >= 8.0) {
        (round(fraction * grid / 4.0) * 4.0 / grid).coerceIn(4.0 / grid, 1.0 - 4.0 / grid)
    } else {
        onBeat(fraction)
    }

internal fun CrossfadeController.PositionClock.reset() {
    player = null
}

/** [p]'s position now, in ms. */
internal fun CrossfadeController.PositionClock.read(p: ExoPlayer): Double {
    val now = System.nanoTime()
    val position = p.currentPosition
    if (p !== player || position != reported) {
        seenAt = if (p === player) now - HALF_TICK_NANOS else now
        player = p
        reported = position
    }
    if (!p.isPlaying) return position.toDouble()
    val since = (now - seenAt).coerceIn(0L, MAX_EXTRAPOLATION_NANOS)
    return position + since / 1e6 * p.playbackParameters.speed
}

/** [player]'s position through whichever clock follows its side of the blend. */
internal fun CrossfadeController.positionMs(player: ExoPlayer): Double =
    if (player === incoming) inClock.read(player) else outClock.read(player)

/** True while a transition is armed or running. */
internal fun CrossfadeController.isTransitioning(): Boolean = phase != Phase.IDLE

/** Applies the listener's speed without exposing AudioTrack's parameter-change click. */
internal fun CrossfadeController.applyPlaybackSpeed(speed: Float) {
    if (isTransitioning()) return
    for (player in listOf(active(), standby()).distinct()) {
        player.setToneAwareSpeed(speed)
    }
}

/** How long since the last transition finished, or null while none has. */
internal fun CrossfadeController.msSinceTransition(): Long? =
    settledAt.takeIf { it != 0L }?.let { SystemClock.elapsedRealtime() - it }

internal fun CrossfadeController.cancelAutoMixVisual() = AutoMixVisualFeed.cancel(visualGeneration)

/** Raw playlist mutations can bypass the session wrapper. */
internal fun CrossfadeController.checkAutoMixVisualTimeline(player: ExoPlayer) {
    val visual = AutoMixVisualFeed.pending(visualGeneration) ?: return
    val index = player.currentMediaItemIndex
    val trim = visualCurrentIndex - index
    val retained = visualQueue.size - trim
    if (index !in 0 until player.mediaItemCount || trim < 0 || (!handedOff && trim != 0) ||
        retained > player.mediaItemCount || (0 until retained).any {
            !sameVisualQueueItem(visualQueue[it + trim], player.getMediaItemAt(it))
        } || (!handedOff && player.nextMediaItemIndex != visual.incoming.armedIndex)
    ) {
        cancelAutoMixVisual()
    } else {
        visualQueue = (0 until player.mediaItemCount).map(player::getMediaItemAt)
        visualCurrentIndex = index
    }
}

internal fun CrossfadeController.createListener(): Player.Listener = object : Player.Listener {
    override fun onPositionDiscontinuity(
        oldPosition: Player.PositionInfo,
        newPosition: Player.PositionInfo,
        reason: Int,
    ) {
        if (reason == Player.DISCONTINUITY_REASON_SEEK) bail()
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        if (shouldBailOnTransition(reason)) {
            bail()
            return
        }
        when (reason) {
            Player.MEDIA_ITEM_TRANSITION_REASON_AUTO -> {
                cancelAutoMixVisual()
                ranOutBeforeHandoff()
            }
            Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT -> cancelAutoMixVisual()
        }
    }

    override fun onPlayerError(error: PlaybackException) = bail()

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        if (playWhenReady || reason != Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) return
        val held = heldAtEnd ?: return
        if (held !== listeningTo) return
        val into = incoming
        if (phase == Phase.FADING && !handedOff && into != null) {
            handOff(held, into)
            return
        }
        releaseHold()
        if (phase == Phase.ARMING) bail()
        held.play()
    }
}

/** Keeps [listener] on whichever player is the session. */
internal fun CrossfadeController.listenTo(target: ExoPlayer) {
    if (listeningTo === target) return
    listeningTo?.removeListener(listener)
    target.addListener(listener)
    listeningTo = target
}

internal fun CrossfadeController.start() {
    listenTo(active())
    tickerJob?.cancel()
    tickerJob = scope.launch {
        while (isActive) {
            tick()
            delay(
                when (phase) {
                    Phase.IDLE -> IDLE_STEP_MS
                    Phase.ARMING -> ARM_STEP_MS
                    Phase.FADING -> FADE_STEP_MS
                    Phase.SLEEP_FADE -> FADE_STEP_MS
                    Phase.BAILING -> BAIL_STEP_MS
                    Phase.LOOP_ARMING -> ARM_STEP_MS
                    Phase.LOOP_RUNNING -> LOOP_STEP_MS
                },
            )
        }
    }
}

internal fun CrossfadeController.release() {
    clearAutoMixVisual()
    tickerJob?.cancel()
    tickerJob = null
    loopBuildJob?.cancel()
    loopAlignJob?.cancel()
    loopSession?.let {
        it.outPort.disarm()
        it.inPort.disarm()
        closeLater(it.renderer)
    }
    loopSession = null
    endEase(clickless = false)
    releaseHold()
    listeningTo?.removeListener(listener)
    listeningTo = null
    active().volume = 1f
    AppSettings.smartMixInProgress.value = false
    AppSettings.smartMixBlend.value = null
    clearMixView()
    AppSettings.smartMixPreview.value = null
    filters.open()
    filters.parkEchoes()
    onBlendHeadroom(1f)
}

/** A skip the listener asked for: drop any blend in flight and get out of the way. */
internal fun CrossfadeController.onSkipRequested() {
    cancelAutoMixVisual()
    if (phase != Phase.IDLE) bail()
}

internal fun CrossfadeController.tick() {
    if (visualGeneration != null && !AppSettings.smartFadeEnabled.value) cancelAutoMixVisual()
    if (phase == Phase.FADING || phase == Phase.BAILING) {
        if (handedOff) {
            outgoing?.playWhenReady = incoming?.playWhenReady ?: true
        } else {
            outgoing?.playWhenReady?.let { incoming?.playWhenReady = it }
        }
    }

    publishAnalysisState()
    publishAutomixDetail()
    expireMixPreview()

    if (easing != null && phase == Phase.IDLE) driveEase()

    when (phase) {
        Phase.IDLE -> considerAutoTransition()
        Phase.ARMING -> driveArming()
        Phase.FADING -> driveFade()
        Phase.SLEEP_FADE -> driveSleepFade()
        Phase.BAILING -> driveBail()
        Phase.LOOP_ARMING -> driveLoopArming()
        Phase.LOOP_RUNNING -> driveLoopMix()
    }
}

/** Where the next transition out of a track starts, in media ms. */
internal fun CrossfadeController.plannedTransitionFor(mediaId: String): Long? =
    plannedTransition?.takeIf { it.first == mediaId }?.second

/** LilyBloom Music doesn't carry album metadata on [MediaMetadata] yet. */
internal fun MediaItem.toTransitionInfo(durationMs: Long) = TransitionTrackInfo(
    id = mediaId,
    durationMs = durationMs,
    title = mediaMetadata.title?.toString().orEmpty(),
    artist = mediaMetadata.artist?.toString().orEmpty(),
)

internal val CrossfadeController.MixGeometry.outSpan get() = outEnd - outStart
internal val CrossfadeController.MixGeometry.context get() = outSpan * MIX_VIEW_CONTEXT
internal val CrossfadeController.MixGeometry.outFrom get() = outStart - context
internal val CrossfadeController.MixGeometry.outTo get() = outEnd + context
internal val CrossfadeController.MixGeometry.inFrom get() = inStart - context * ratio
internal val CrossfadeController.MixGeometry.inTo get() = inEnd + context * ratio

internal fun CrossfadeController.DeckWave.covers(id: String, start: Double, end: Double) = id == mediaId && from <= start + 0.05 && to >= end - 0.05

/** Where the session's song is during a loop mix, from the mix's own clock: looping. */
internal fun CrossfadeController.loopPositionMs(): Long? {
    if (phase != Phase.LOOP_RUNNING) return null
    val session = loopSession ?: return null
    val playing = outgoing?.isPlaying ?: return null
    val m = session.mixSeconds(System.nanoTime(), playing) ?: return null
    if (m < 0) return null
    val side = if (handedOff) LoopMix.Side.IN else LoopMix.Side.OUT
    val position = LoopMix.positionAt(session.clock, side, m) ?: return null
    return (position * 1000).roundToLong()
}

/** The mix played out: the incoming player is the song, the outgoing one is retired. */
internal fun CrossfadeController.finishLoop() {
    val session = loopSession
    Log.d(
        TAG,
        "loop mix done: incoming ${"%+.2f".format(Locale.ROOT, session?.alignedErrorMs ?: Double.NaN)}ms " +
            "against the deck at the handover",
    )
    loopAlignJob?.cancel()
    loopAlignJob = null
    loopSession = null
    session?.outPort?.disarm()
    session?.inPort?.disarm()
    finish()
    session?.renderer?.let(::closeLater)
}

/** The mix can't go on (a pause, a seek, a skip. */
internal fun CrossfadeController.loopBail(reason: String, settle: Boolean = true) {
    cancelAutoMixVisual()
    val session = loopSession
    Log.d(TAG, "loop mix stops ($phase): $reason")
    loopBuildJob?.cancel()
    loopBuildJob = null
    loopAlignJob?.cancel()
    loopAlignJob = null
    loopSession = null
    val out = outgoing
    val into = incoming
    val wasHandedOff = handedOff
    val m = session?.mixSeconds(System.nanoTime(), playing = false)
    val tookOver = session?.outPort?.tookOver == true
    session?.outPort?.disarm()
    session?.inPort?.disarm()
    val target: Long? = when {
        session == null -> null
        wasHandedOff -> m?.let { LoopMix.positionAt(session.clock, LoopMix.Side.IN, it) }?.let { (it * 1000).roundToLong() }
        tookOver -> (m?.takeIf { it >= 0 }?.let { LoopMix.positionAt(session.clock, LoopMix.Side.OUT, it) }
            ?: session.plan.out.loopStart).let { (it * 1000).roundToLong() }
        else -> null
    }
    finish()
    session?.renderer?.let(::closeLater)
    val sessionPlayer = if (wasHandedOff) into else out
    if (sessionPlayer != null && target != null && (settle || (!wasHandedOff && tookOver))) {
        sessionPlayer.seekTo(target)
    }
}

/** Frees the renderer once the retired sink is certain to have stopped calling it. */
internal fun CrossfadeController.closeLater(renderer: LoopMixRenderer) {
    closeLoopRendererLater(scope, LOOP_RENDERER_CLOSE_DELAY_MS, renderer)
}

internal fun CrossfadeController.finish() {
    clearAutoMixVisual()
    val wasTransitioning = phase != Phase.IDLE
    if (phase != Phase.IDLE) {
        Log.d(TAG, "finish from $phase")
        settledAt = SystemClock.elapsedRealtime()
    }
    AppSettings.smartMixInProgress.value = false
    AppSettings.smartMixBlend.value = null
    clearMixView()
    releaseHold()
    if (handedOff && render.echo) outgoing?.volume = 0f
    filters.open()
    filters.parkEchoes()
    onBlendHeadroom(1f)
    render = Render()
    nudgeUntil = 0L

    if (handedOff) {
        incoming?.let {
            it.volume = 1f
            beginEase(it, incomingPlaybackRate, incomingAnalysis)
        }
        outgoing?.let(::retire)
    } else {
        outgoing?.let { out ->
            out.volume = 1f
            if (outgoingPlaybackRate != 1.0) {
                beginEase(out, outgoingPlaybackRate, out.currentMediaItem?.let(analysisFor) ?: TrackAnalysis())
            }
        }
        incoming?.let(::retire)
    }

    outgoing = null
    incoming = null
    handedOff = false
    outgoingItemIndex = C.INDEX_UNSET
    queuedItemCount = 0
    incomingCueTimeMs = 0L
    incomingPlaybackRate = 1.0
    outgoingPlaybackRate = 1.0
    rampSteps = 0
    outgoingAnalysis = TrackAnalysis()
    incomingAnalysis = TrackAnalysis()
    phase = Phase.IDLE
    if (wasTransitioning) onSettled()
}

/** Puts a player back in the drawer: emptied, silent no longer. */
internal fun CrossfadeController.retire(player: ExoPlayer) {
    player.stop()
    player.pauseAtEndOfMediaItems = false
    player.volume = 1f
    player.setToneAwareSpeed(AppSettings.playbackSpeed.value)
}

/** [filters] addressed by track rather than by session role. */
internal fun CrossfadeController.createTracks(): TransitionFilters = object : TransitionFilters {
    override fun incoming(lowPassHz: Float, highPassHz: Float) {
        if (!aimIncoming) return
        if (handedOff) filters.incoming(lowPassHz, highPassHz) else filters.outgoing(lowPassHz, highPassHz)
    }

    override fun outgoing(lowPassHz: Float, highPassHz: Float) {
        if (!aimOutgoing) return
        if (handedOff) filters.outgoing(lowPassHz, highPassHz) else filters.incoming(lowPassHz, highPassHz)
    }

    override fun incomingLeadMs(): Long =
        if (handedOff) filters.incomingLeadMs() else filters.outgoingLeadMs()

    override fun outgoingLeadMs(): Long =
        if (handedOff) filters.outgoingLeadMs() else filters.incomingLeadMs()

    override fun outgoingEcho(delaySeconds: Float, send: Float, dry: Float) {
        if (!aimOutgoing) return
        if (handedOff) {
            filters.outgoingEcho(delaySeconds, send, dry)
        } else {
            filters.incomingEcho(delaySeconds, send, dry)
        }
    }
}
