package com.lilybloom.music.playback

import android.os.SystemClock
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.MixBlend
import com.lilybloom.music.playback.smart.TrackAnalysis
import com.lilybloom.music.playback.smart.TransitionPlan
import kotlin.math.roundToLong
import com.lilybloom.music.playback.CrossfadeController.Phase
import com.lilybloom.music.playback.CrossfadeController.Render
import com.lilybloom.music.playback.CrossfadeController.Companion.TAG
import com.lilybloom.music.playback.CrossfadeController.Companion.MEDIA3_READ_AHEAD_LIMIT_MS
import com.lilybloom.music.playback.CrossfadeController.Companion.HOLD_SAFETY_MS
import com.lilybloom.music.playback.CrossfadeController.Companion.HOLD_AHEAD_MS
import com.lilybloom.music.playback.CrossfadeController.Companion.ARM_TIMEOUT_MS
import com.lilybloom.music.playback.CrossfadeController.Companion.LOCK_START_MS

/** Loads the standby player with the queue, positioned on the incoming track at the plan's. */
internal fun CrossfadeController.begin(
    fade: Long,
    endMs: Long,
    smart: Boolean,
    cueTimeMs: Long = 0L,
    playbackRate: Double = 1.0,
    outgoingRate: Double = 1.0,
    beatMs: Long = 0L,
    renderStyle: Render = Render(),
    plan: TransitionPlan? = null,
    campurMode: com.lilybloom.music.data.settings.CampurMode? = null,
): Boolean {
    val out = active()
    val into = standby()
    if (out === into) return false
    val nextIndex = out.nextMediaItemIndex
    if (nextIndex == C.INDEX_UNSET) return false
    endEase(clickless = false)

    fadeMs = fade
    fadeEndMs = endMs
    smartFadeActive = smart
    campurModeActive = campurMode
    incomingCueTimeMs = cueTimeMs.coerceAtLeast(0L)
    incomingPlaybackRate = playbackRate
    outgoingPlaybackRate = outgoingRate
    rampSteps = if (beatMs > 0L) rampStepsFor(outgoingRate) else 0
    rampStepMs = beatMs
    rampStartMs = endMs - fade - rampSteps * beatMs
    rampStep = 0
    render = renderStyle
    planInFlight = plan
    armDeadline = SystemClock.elapsedRealtime() + ARM_TIMEOUT_MS + rampSteps * beatMs
    handedOff = false
    outgoing = out
    incoming = into
    outgoingItemIndex = out.currentMediaItemIndex

    val t0 = SystemClock.elapsedRealtimeNanos()
    val reused = StandbyQueueTransfer.prepare(out, into, nextIndex, incomingCueTimeMs)
    val transferDurationUs = (SystemClock.elapsedRealtimeNanos() - t0) / 1000L
    queuedItemCount = out.mediaItemCount
    Log.d(
        TAG,
        if (reused) {
            "begin() standby queue reused: ${out.mediaItemCount} tracks in ${transferDurationUs}µs"
        } else {
            "begin() queue transfer: ${out.mediaItemCount} tracks in ${transferDurationUs}µs"
        },
    )

    Log.d(
        TAG,
        "arm ${if (smart) "smart" else "standard"} fade=${fade}ms end=${endMs}ms " +
            "cue=${incomingCueTimeMs}ms rate=$incomingPlaybackRate at=${out.currentPosition}ms " +
            "style=${render.style} bassSwap=${render.bassSwap}@${render.swapAt} " +
            "advanced=${render.advanced} lock=${render.phaseLock} handoff=${render.handoffAt} " +
            "echo=${if (render.echo) "${render.echoSecondsF}s@${render.echoAt}" else "off"} " +
            "sweep=${render.filterSweep}",
    )

    holdAtEnd(out)

    into.skipSilenceEnabled = out.skipSilenceEnabled
    into.repeatMode = out.repeatMode
    into.shuffleModeEnabled = false
    into.setToneAwareSpeed((AppSettings.playbackSpeed.value * incomingPlaybackRate).toFloat())
    into.volume = 0f
    val inItem = out.getMediaItemAt(nextIndex)
    val after = into.nextMediaItemIndex
    val afterId = if (after in 0 until out.mediaItemCount) out.getMediaItemAt(after).mediaId else null
    onArmIncoming(inItem, afterId)
    into.playWhenReady = false
    into.prepare()
    if (smart && plan != null) {
        val outItem = if (outgoingItemIndex in 0 until out.mediaItemCount) {
            out.getMediaItemAt(outgoingItemIndex)
        } else {
            null
        }
        if (outItem != null) {
            val outDuration = out.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
            val geometry = mixGeometry()
            prefetchMixWaves(
                outItem, inItem, outDuration, queuedDurationMs(inItem),
                geometry.outStart, geometry.outEnd, geometry.inStart, geometry.ratio,
            )
        }
    }

    phase = Phase.ARMING
    if (smart) {
        val snapshot = List(out.mediaItemCount) { out.getMediaItemAt(it) }
        armAutoMixVisual(out, into, nextIndex, snapshot)
        onArmAutoMixIncoming(inItem)
    }
    return true
}

/** Stops [out] reading on into the next track. */
internal fun CrossfadeController.holdAtEnd(out: ExoPlayer) {
    if (heldAtEnd === out) return
    val duration = out.duration
    if (duration == C.TIME_UNSET || duration <= 0L) return
    val left = duration - out.currentPosition
    if (left <= maxReadAheadMs(out)) {
        Log.d(TAG, "end not held: ${left}ms left, may already be reading on (${maxReadAheadMs(out)}ms)")
        return
    }
    releaseHold()
    out.pauseAtEndOfMediaItems = true
    heldAtEnd = out
    Log.d(TAG, "end held at ${left}ms left")
}

/** Holds the playing track's end for the transition an idle tick has found coming. */
internal fun CrossfadeController.holdAhead(player: ExoPlayer, duration: Long) {
    val left = duration - player.currentPosition
    val limit = maxReadAheadMs(player)
    if (left > limit + HOLD_AHEAD_MS) return
    holdWanted = true
    if (left > limit) holdAtEnd(player)
}

/** Undoes [holdAtEnd]. */
internal fun CrossfadeController.releaseHold() {
    heldAtEnd?.pauseAtEndOfMediaItems = false
    heldAtEnd = null
}

/** The furthest before its track's end, in media ms. */
internal fun CrossfadeController.maxReadAheadMs(player: ExoPlayer): Long {
    val speed = player.playbackParameters.speed.coerceAtLeast(1f)
    return (MEDIA3_READ_AHEAD_LIMIT_MS * speed).roundToLong() + HOLD_SAFETY_MS
}

/** Whether [out], left unheld, has run on from its own track into the one after it. */
internal fun CrossfadeController.ranOn(out: ExoPlayer): Boolean =
    handedOff && outgoingItemIndex != C.INDEX_UNSET && out.currentMediaItemIndex != outgoingItemIndex

/** Waits for the standby to have the incoming track ready at its cue point. */
internal fun CrossfadeController.driveArming() {
    val out = outgoing ?: return bail()
    val into = incoming ?: return bail()
    if (!stillWorthFading()) return bail()
    if (!out.playWhenReady) return bail()

    val expired = SystemClock.elapsedRealtime() > armDeadline
    val ready = into.playbackState == Player.STATE_READY

    if (expired && !ready) return bail()

    val outgoingAt = if (fadeMs > 0L && fadeEndMs > 0L) {
        (out.currentPosition + tracks.outgoingLeadMs() - (fadeEndMs - fadeMs)).toFloat() / fadeMs
    } else {
        0f
    }
    rideFilters(0f, outgoingAt.takeIf { it > 0f }?.coerceAtMost(1f))
    if (rampSteps > 0) rampOutgoing(out)

    val atFadePoint = fadeEndMs <= 0L || fadeEndMs - out.currentPosition <= fadeMs
    if (!atFadePoint || !ready) return
    // Ready late: run the fade that still fits before the planned end,
    // from zero, or bail when too little is left. Starting the planned
    // length here jumped progress to the end-driven value in one tick.
    val remainingMs = if (fadeEndMs > 0L) fadeEndMs - out.currentPosition else fadeMs
    val rebased = rebasedFadeMs(fadeMs, remainingMs) ?: return bail()
    if (rebased != fadeMs) {
        Log.d(TAG, "fade rebased ${fadeMs}ms to ${rebased}ms: incoming ready late")
        fadeMs = rebased
    }
    startFade()
}

/** Starts the incoming track under the outgoing one. */
internal fun CrossfadeController.startFade() {
    val out = outgoing ?: return bail()
    val into = incoming ?: return bail()

    into.volume = 0f
    into.playWhenReady = true
    lastFadeProgress = 0f
    fadeFrozenSinceMs = 0L
    lastFadeTickAt = SystemClock.elapsedRealtime()
    fadeStartedAt = lastFadeTickAt
    nudgeUntil = 0L
    lockCount = 0
    outClock.reset()
    inClock.reset()
    lockQuietUntil = fadeStartedAt + LOCK_START_MS
    if (rampSteps > 0 && rampStep < rampSteps) {
        rampStep = rampSteps
        out.setToneAwareSpeed((AppSettings.playbackSpeed.value * outgoingPlaybackRate).toFloat())
    }
    outgoingAnalysis = out.currentMediaItem?.let(analysisFor) ?: TrackAnalysis()
    incomingAnalysis = into.currentMediaItem?.let(analysisFor) ?: TrackAnalysis()

    Log.d(TAG, "blend start at cue=${into.currentPosition}ms out=${out.currentPosition}ms")

    publishBlend(out, into, force = true)
    AppSettings.smartMixInProgress.value = isRealMix()
    if (isRealMix()) publishMixView(out, into)
    AppSettings.smartTransitionWindow.value = null
    phase = Phase.FADING
    AutoMixVisualFeed.start(visualGeneration, audioSeconds = 0.0)
}

/** Moves the session onto the incoming player, halfway through the blend. */
internal fun CrossfadeController.handOff(
    out: ExoPlayer,
    into: ExoPlayer,
    visualAudioSeconds: Double? = null,
    visualEndSeconds: Double? = null,
) {
    if (handedOff) return
    reconcileQueue(out, into)

    Log.d(TAG, "handoff at in=${into.currentPosition}ms out=${out.currentPosition}ms")

    listenTo(into)
    handedOff = true
    AutoMixVisualFeed.pending(visualGeneration)?.let { visual ->
        val expected = visualQueue.getOrNull(visual.incoming.armedIndex)
        if (expected == null || into.currentMediaItemIndex != visual.incoming.armedIndex ||
            !sameVisualQueueItem(expected, into.currentMediaItem)
        ) {
            cancelAutoMixVisual()
        } else {
            visualQueue = (0 until into.mediaItemCount).map(into::getMediaItemAt)
            visualCurrentIndex = into.currentMediaItemIndex
        }
    }
    val endOfItemSample = if (visualAudioSeconds == null && AutoMixVisualFeed.pending(visualGeneration) != null) {
        val span = effectiveFadeSpan(into)
        val axisMs = if (render.advanced) span * mediaRatio.toFloat() else span.toFloat()
        val elapsed = (into.currentPosition - incomingCueTimeMs).coerceAtLeast(0L).toFloat()
        val remaining = out.duration.takeIf { it != C.TIME_UNSET && it > 0L }?.minus(out.currentPosition)
        val endProgress = remaining?.let { (span - it).toFloat() / span } ?: 0f
        val progress = maxOf(elapsed / axisMs, endProgress).coerceIn(0f, 1f)
        (progress * axisMs / 1000.0) to (axisMs / 1000.0)
    } else null
    onHandoff(out, into)
    val swap = visualAudioSeconds ?: endOfItemSample?.first
    val end = visualEndSeconds ?: endOfItemSample?.second
    if (swap != null && end != null) AutoMixVisualFeed.swap(visualGeneration, swap, end)

    if (heldAtEnd === out && out.mediaItemCount > out.currentMediaItemIndex + 1) {
        out.removeMediaItems(out.currentMediaItemIndex + 1, out.mediaItemCount)
    }
}

/** Copies onto the standby anything appended to the queue while it was arming. */
internal fun CrossfadeController.reconcileQueue(out: ExoPlayer, into: ExoPlayer) {
    val appended = (queuedItemCount until out.mediaItemCount).map { out.getMediaItemAt(it) }
    if (appended.isEmpty()) return
    into.addMediaItems(appended)
    queuedItemCount = out.mediaItemCount
    Log.d(TAG, "reconciled ${appended.size} appended item(s) onto the incoming player")
}

internal fun CrossfadeController.effectiveFadeSpan(player: ExoPlayer): Long {
    val remainingIncoming = player.duration
        .takeIf { it != C.TIME_UNSET && it > 0L }
        ?.minus(incomingCueTimeMs)
        ?.coerceAtLeast(0L)
    val incomingCap = remainingIncoming?.div(3) ?: Long.MAX_VALUE
    return minOf(fadeMs, incomingCap).coerceAtLeast(1L)
}

/** The crossfade proper. */
internal fun CrossfadeController.driveFade() {
    val out = outgoing ?: return bail()
    val player = incoming ?: return bail()
    val span = effectiveFadeSpan(player)
    val elapsed = (inClock.read(player) - incomingCueTimeMs).coerceAtLeast(0.0).toFloat()
    val wallSpan = if (render.advanced) span * mediaRatio.toFloat() else span.toFloat()
    val incomingProgress = (elapsed / wallSpan).coerceIn(0f, 1f)
    val outRemaining = out.duration.takeIf { it != C.TIME_UNSET && it > 0L }
        ?.minus(outClock.read(out).toLong())
    val endDrivenProgress = outRemaining?.let {
        ((span - it).toFloat() / span).coerceIn(0f, 1f)
    } ?: 0f
    if (!handedOff && player.playbackState == Player.STATE_IDLE) return bail()

    // While either side buffers, progress holds: the end-driven term used
    // to keep advancing over a stalled incoming track, so it resumed at
    // full gain with the outgoing track already gone, mid-word. When the
    // outgoing track has actually ended there is nothing left to hold for.
    val buffering = player.playbackState == Player.STATE_BUFFERING ||
        out.playbackState == Player.STATE_BUFFERING
    val frozen = fadeProgressFrozen(buffering, outRemaining != null && outRemaining <= 0L)
    val nowMs = SystemClock.elapsedRealtime()
    if (frozen) {
        if (fadeFrozenSinceMs == 0L) fadeFrozenSinceMs = nowMs
        if (nowMs - fadeFrozenSinceMs > MAX_FROZEN_FADE_MS) return bail()
    } else {
        fadeFrozenSinceMs = 0L
    }
    val tickMs = if (lastFadeTickAt == 0L) FADE_STEP_MS else (nowMs - lastFadeTickAt).coerceAtLeast(1L)
    lastFadeTickAt = nowMs
    val computed = maxOf(incomingProgress, endDrivenProgress)
    val progress = if (frozen) {
        lastFadeProgress
    } else {
        cappedFadeProgress(lastFadeProgress, computed, tickMs, span)
    }
    lastFadeProgress = progress

    val incomingAt = ((elapsed + tracks.incomingLeadMs()) / wallSpan).coerceIn(0f, 1f)
    val outgoingAt = (progress + tracks.outgoingLeadMs() / span.toFloat()).coerceIn(0f, 1f)

    val rise = mixRise(progress)
    val fall = mixFall(progress)
    player.volume = slewGain(player.volume, rise, GAIN_SLEW_PER_TICK)
    out.volume = if (ranOn(out)) 0f else slewGain(out.volume, fall, GAIN_SLEW_PER_TICK)
    onBlendHeadroom(
        headroomFor(mixRise(outgoingAt), outgoingLevel(elapsed / wallSpan + tracks.outgoingLeadMs() / span.toFloat(), wallSpan)),
    )
    if (render.phaseLock) holdPhase(out, player, progress)

    val visualEnd = wallSpan / 1000.0
    val visualTime = progress * wallSpan / 1000.0
    if (!frozen && !handedOff && (progress >= render.handoffAt || (outRemaining != null && outRemaining <= HANDOFF_GUARD_MS))) {
        handOff(out, player, visualTime, visualEnd)
    }
    AutoMixVisualFeed.advance(visualGeneration, visualTime, visualEnd)
    if (progress >= 1f) AutoMixVisualFeed.complete(visualGeneration)
    publishBlend(out, player)
    if (AppSettings.smartMixView.value != null) AppSettings.smartMixProgress.value = progress
    rideFilters(incomingAt, outgoingAt)

    val settingSwitchedOff = when {
        campurModeActive != null -> !AppSettings.campurEnabled.value || mixingHeld()
        smartFadeActive -> !AppSettings.smartFadeEnabled.value
        else -> configuredFadeMs() <= 0L
    }
    // Switching the setting off mid-fade bails like any other interrupt:
    // both gains ramp instead of the session snapping to full and the
    // other track cutting out in the same tick.
    if (settingSwitchedOff) return bail()
    val tailDone = !render.echo || elapsed / wallSpan >= render.echoAt + render.echoTailMs / wallSpan
    if (!frozen && progress >= 1f && tailDone) {
        handOff(out, player)
        finish()
    }
}

/** Tells the scrubber where the blend's beats fall, and whether it is moving. */
internal fun CrossfadeController.publishBlend(out: ExoPlayer, into: ExoPlayer, force: Boolean = false) {
    if (!smartFadeActive) return
    val session = if (handedOff) into else out
    val playing = session.isPlaying
    val last = AppSettings.smartMixBlend.value
    if (!force && last != null && !playing && !last.playing) return

    val sides = if (handedOff) {
        listOf(incomingAnalysis to into, outgoingAnalysis to out)
    } else {
        listOf(outgoingAnalysis to out, incomingAnalysis to into)
    }
    var beatMs = 0f
    var anchor = 0L
    for ((analysis, player) in sides) {
        if (!beatAt(analysis, positionMs(player) / 1000.0)) continue
        val rate = player.playbackParameters.speed.toDouble().takeIf { it > 0.0 } ?: 1.0
        val sinceBeat = beatScratch[0]
        beatMs = (beatScratch[1] * 1000.0 / rate).toFloat()
        anchor = System.nanoTime() - (sinceBeat / rate * 1e9).toLong()
        break
    }
    if (!force && last != null && last.playing == playing && sameGrid(last, beatMs, anchor)) return
    AppSettings.smartMixBlend.value = MixBlend(
        beatMs = beatMs,
        beatAnchorNanos = anchor,
        playing = playing,
    )
}
