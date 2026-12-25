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
import com.lilybloom.music.playback.CrossfadeController.Phase
import com.lilybloom.music.playback.CrossfadeController.Render
import com.lilybloom.music.playback.CrossfadeController.Companion.FILTER_ENTRY_HZ
import com.lilybloom.music.playback.CrossfadeController.Companion.FILTER_FLOOR_HZ
import com.lilybloom.music.playback.CrossfadeController.Companion.BASS_SWAP_HZ
import com.lilybloom.music.playback.CrossfadeController.Companion.FILTER_FALL_SHAPE
import com.lilybloom.music.playback.CrossfadeController.Companion.FILTER_RISE_SHAPE
import com.lilybloom.music.playback.CrossfadeController.Companion.FALLBACK_HANDOFF_ENTRY_HZ
import com.lilybloom.music.playback.CrossfadeController.Companion.FALLBACK_HANDOFF_FLOOR_HZ
import com.lilybloom.music.playback.CrossfadeController.Companion.FALLBACK_HANDOFF_SHAPE
import com.lilybloom.music.playback.CrossfadeController.Companion.VOCAL_SAFE_ENTRY_HIGH_PASS_HZ
import com.lilybloom.music.playback.CrossfadeController.Companion.VOCAL_SAFE_EXIT_SHAPE
import com.lilybloom.music.playback.CrossfadeController.Companion.VOCAL_SAFE_RISE_SHAPE
import com.lilybloom.music.playback.CrossfadeController.Companion.VOCAL_SAFE_FALL_SHAPE
import com.lilybloom.music.playback.CrossfadeController.Companion.ECHO_LEVEL
import com.lilybloom.music.playback.CrossfadeController.Companion.ECHO_DECAY
import com.lilybloom.music.playback.CrossfadeController.Companion.LOCK_SAMPLES
import com.lilybloom.music.playback.CrossfadeController.Companion.LOCK_DEADBAND_SECONDS
import com.lilybloom.music.playback.CrossfadeController.Companion.LOCK_SETTLE_MS
import com.lilybloom.music.playback.CrossfadeController.Companion.LOCK_IN_PHASE_MS
import com.lilybloom.music.playback.CrossfadeController.Companion.NUDGE
import com.lilybloom.music.playback.CrossfadeController.Companion.MAX_NUDGE_MS
import com.lilybloom.music.playback.CrossfadeController.Companion.LOCK_UNTIL
import com.lilybloom.music.playback.CrossfadeController.Companion.LOCK_MAX_BEATS
import com.lilybloom.music.playback.CrossfadeController.Companion.TEMPO_STEP_PER_BEAT
import com.lilybloom.music.playback.CrossfadeController.Companion.MAX_TOTAL_SPEED_UP
import com.lilybloom.music.playback.CrossfadeController.Companion.EASE_DONE
import com.lilybloom.music.playback.CrossfadeController.Companion.EASE_FALLBACK_STEP_MS
import com.lilybloom.music.playback.CrossfadeController.Companion.SPEED_NOTCH_STEPS
import com.lilybloom.music.playback.CrossfadeController.Companion.SPEED_NOTCH_STEP_MS
import com.lilybloom.music.playback.CrossfadeController.Companion.SPEED_NOTCH_HOLD_MS
import com.lilybloom.music.playback.CrossfadeController.Companion.SPEED_CHANGE_EPSILON
import com.lilybloom.music.playback.CrossfadeController.Companion.FILTER_SWEEP_SHAPE
import com.lilybloom.music.playback.CrossfadeController.Companion.ENTRY_HIGH_PASS_HZ
import com.lilybloom.music.playback.CrossfadeController.Companion.ENTRY_OPEN_BY
import com.lilybloom.music.playback.CrossfadeController.Companion.ENTRY_SHAPE
import com.lilybloom.music.playback.CrossfadeController.Companion.VOCAL_SEPARATION_FLOOR_HZ
import com.lilybloom.music.playback.CrossfadeController.Companion.VOCAL_SEPARATION_HIGH_PASS_HZ
import com.lilybloom.music.playback.CrossfadeController.Companion.BLEND_ENTRY_HIGH_PASS_HZ
import com.lilybloom.music.playback.CrossfadeController.Companion.BLEND_ENTRY_CLASH_HIGH_PASS_HZ
import com.lilybloom.music.playback.CrossfadeController.Companion.BLEND_EXIT_CLASH_LOW_PASS_HZ
import com.lilybloom.music.playback.CrossfadeController.Companion.BLEND_EXIT_LOW_PASS_HZ

/** Aims the incoming filter at [incomingAt] and the outgoing one at [outgoingAt]. */
internal fun CrossfadeController.rideFilters(incomingAt: Float, outgoingAt: Float?) {
    if (outgoingAt == incomingAt) {
        rideStyle(incomingAt)
        return
    }
    aimOutgoing = false
    rideStyle(incomingAt)
    aimOutgoing = true
    if (outgoingAt == null) return
    aimIncoming = false
    rideStyle(outgoingAt)
    aimIncoming = true
}

/** Renders the plan's [TransitionStyle] as filtering across the blend. */
internal fun CrossfadeController.rideStyle(progress: Float) {
    when (render.style) {
        TransitionStyle.DJ_FILTER -> when (render.filterVariant) {
            FilterTransitionVariant.BASS_HANDOFF -> rideFallbackBassHandoff(progress)
            FilterTransitionVariant.SWEEP,
            FilterTransitionVariant.ECHO_RIDE,
            -> rideFilterSweep(progress)
        }
        TransitionStyle.DJ_BLEND ->
            if (render.bassSwap) rideBassSwap(progress) else rideVocalSeparation(progress)
        TransitionStyle.GAPLESS -> filters.open()
        TransitionStyle.EQUAL_POWER -> rideVocalSeparation(progress)
    }
    if (render.echo) rideEchoOut(progress)
}

/** Echo out, over whatever the style did to the outgoing side: that track stays open. */
internal fun CrossfadeController.rideEchoOut(progress: Float) {
    val p = progress.toDouble()
    val handover = ((p - (render.echoAt - render.swapWidth)) / render.swapWidth).coerceIn(0.0, 1.0)
    tracks.outgoing(TransitionFilterProcessor.OPEN_HZ, bassCutoff(handover))
    if (p < render.echoFrom) return
    val send = if (p >= render.echoAt) 0.0 else (p - render.echoFrom) / (render.echoAt - render.echoFrom)
    tracks.outgoingEcho(render.echoSecondsF, send.toFloat(), echoDry(progress))
}

/** The outgoing dry level in an echo out: whole until the echo beat. */
internal fun CrossfadeController.echoDry(progress: Float): Float =
    (1.0 - ((progress - render.echoAt) / render.echoKill).coerceIn(0.0, 1.0)).toFloat()

/** How loud the outgoing track actually is at [progress]. */
internal fun CrossfadeController.outgoingLevel(progress: Float, wallSpan: Float): Float {
    if (!render.echo) return mixFall(progress)
    val sinceEcho = (progress - render.echoAt.toFloat()) * wallSpan
    val repeats = if (sinceEcho > 0f) sinceEcho / (render.echoSecondsF * 1000f) else 0f
    val wet = if (sinceEcho > 0f) ECHO_LEVEL * ECHO_DECAY.pow(repeats) else 0f
    return maxOf(echoDry(progress), wet)
}

/** The minimum intervention: pull two colliding vocals apart. */
internal fun CrossfadeController.rideVocalSeparation(progress: Float) {
    val amount = render.vocalOverlap.coerceIn(0.0, 1.0)
    if (amount <= 0.0) {
        filters.open()
        return
    }
    val open = TransitionFilterProcessor.OPEN_HZ.toDouble()
    val floor = glide(open, VOCAL_SEPARATION_FLOOR_HZ, amount)
    tracks.outgoing(
        glide(open, floor, progress.toDouble().pow(FILTER_SWEEP_SHAPE)).toFloat(),
        TransitionFilterProcessor.OFF_HZ,
    )
    tracks.incoming(
        TransitionFilterProcessor.OPEN_HZ,
        entryHighPass(progress, amount, VOCAL_SEPARATION_HIGH_PASS_HZ, ENTRY_OPEN_BY),
    )
}

/** Pulls the outgoing track behind a closing low-pass while the incoming one arrives with. */
internal fun CrossfadeController.rideFilterSweep(progress: Float) {
    val sweep = render.filterSweep.coerceIn(0.0, 1.0)
    if (sweep <= 0.0) {
        filters.open()
        return
    }
    val open = TransitionFilterProcessor.OPEN_HZ.toDouble()
    val entry = glide(open, FILTER_ENTRY_HZ, sweep)
    val floor = glide(open, FILTER_FLOOR_HZ, sweep)
    val cutoff = glide(entry, floor, progress.toDouble().pow(FILTER_SWEEP_SHAPE))
    val entryCorner = entryHighPass(
        progress,
        sweep,
        glide(ENTRY_HIGH_PASS_HZ, VOCAL_SAFE_ENTRY_HIGH_PASS_HZ, render.clash),
        render.vocalEntryOpenBy,
    )
    val handover = ((progress - (render.filterSwapAt - render.swapWidth)) / render.swapWidth).coerceIn(0.0, 1.0)
    tracks.outgoing(cutoff.toFloat(), bassCutoff(handover))
    tracks.incoming(TransitionFilterProcessor.OPEN_HZ, maxOf(entryCorner, bassCutoff(1.0 - handover)))
}

/** A compact fallback move for unmatched grids: keep the mids recognisable. */
internal fun CrossfadeController.rideFallbackBassHandoff(progress: Float) {
    val p = progress.toDouble()
    val handover = ((p - (render.filterSwapAt - render.swapWidth)) / render.swapWidth).coerceIn(0.0, 1.0)
    val exitAmount = ((p - render.filterSwapAt) / (1.0 - render.filterSwapAt)).coerceIn(0.0, 1.0)
    val handoffTone = glide(
        TransitionFilterProcessor.OPEN_HZ.toDouble(),
        FALLBACK_HANDOFF_FLOOR_HZ,
        exitAmount.pow(FALLBACK_HANDOFF_SHAPE),
    )
    val vocalTone = glide(
        TransitionFilterProcessor.OPEN_HZ.toDouble(),
        VOCAL_SEPARATION_FLOOR_HZ,
        render.clash * p.pow(VOCAL_SAFE_EXIT_SHAPE),
    )
    val outgoingTone = minOf(handoffTone, vocalTone).toFloat()
    val incomingEntry = entryHighPass(
        progress,
        1.0,
        glide(FALLBACK_HANDOFF_ENTRY_HZ, VOCAL_SAFE_ENTRY_HIGH_PASS_HZ, render.clash),
        render.vocalEntryOpenBy,
    )
    tracks.outgoing(outgoingTone, bassCutoff(handover))
    tracks.incoming(TransitionFilterProcessor.OPEN_HZ, maxOf(incomingEntry, bassCutoff(1.0 - handover)))
}

/** Where the incoming track's high-pass sits at [progress]. */
internal fun CrossfadeController.entryHighPass(progress: Float, amount: Double, topHz: Double, openBy: Double): Float {
    val remaining = (1.0 - progress / openBy).coerceIn(0.0, 1.0)
    return glide(TransitionFilterProcessor.OFF_HZ.toDouble(), topHz, amount * remaining.pow(ENTRY_SHAPE))
        .toFloat()
}

/** Geometric interpolation between two cutoffs: [amount] 0 gives [from], 1 gives [to]. */
internal fun CrossfadeController.glide(from: Double, to: Double, amount: Double): Double =
    from * (to / from).pow(amount.coerceIn(0.0, 1.0))

/** Hands the low end from one track to the other, once, at the beat the planner chose. */
internal fun CrossfadeController.rideBassSwap(progress: Float) {
    val handover = ((progress - render.swapFrom) / render.swapWidth).coerceIn(0.0, 1.0)
    val clash = render.vocalOverlap.coerceIn(0.0, 1.0)
    val entry = maxOf(
        bassCutoff(1.0 - handover),
        entryHighPass(
            progress,
            1.0,
            glide(BLEND_ENTRY_HIGH_PASS_HZ, BLEND_ENTRY_CLASH_HIGH_PASS_HZ, clash),
            render.blendEntryOpenBy,
        ),
    )
    tracks.incoming(TransitionFilterProcessor.OPEN_HZ, entry)
    tracks.outgoing(blendExitLowPass(progress, clash), bassCutoff(handover))
}

/** The outgoing track's low-pass through a beat-matched blend. */
internal fun CrossfadeController.blendExitLowPass(progress: Float, clash: Double): Float {
    val from = render.blendExitFrom
    val amount = ((progress - from) / (1.0 - from)).coerceIn(0.0, 1.0)
    val floor = glide(BLEND_EXIT_LOW_PASS_HZ, BLEND_EXIT_CLASH_LOW_PASS_HZ, clash)
    return glide(TransitionFilterProcessor.OPEN_HZ.toDouble(), floor, amount).toFloat()
}

/** [amount] 0 leaves the low end alone; 1 lifts it out entirely. */
internal fun CrossfadeController.bassCutoff(amount: Double): Float =
    glide(TransitionFilterProcessor.OFF_HZ.toDouble(), BASS_SWAP_HZ, amount).toFloat()

/** Whether the transition in flight is doing something a plain crossfade could not. */
internal fun CrossfadeController.isRealMix(): Boolean = smartFadeActive && (
    render.style == TransitionStyle.DJ_BLEND ||
        render.style == TransitionStyle.DJ_FILTER ||
        incomingCueTimeMs > 0L ||
        incomingPlaybackRate != 1.0 ||
        outgoingPlaybackRate != 1.0
    )

/** Equal-power pair: [riseGain]² + [fallGain]² = 1, so the blend never dips. */
internal fun CrossfadeController.riseGain(progress: Float): Float =
    sin(progress.coerceIn(0f, 1f) * PI.toFloat() / 2f)

internal fun CrossfadeController.fallGain(progress: Float): Float =
    cos(progress.coerceIn(0f, 1f) * PI.toFloat() / 2f)

/** The incoming fader for the blend in flight. */
internal fun CrossfadeController.mixRise(progress: Float): Float {
    if (!render.advanced) return riseGain(progress)
    val styled = when (render.style) {
        TransitionStyle.DJ_BLEND ->
            if (render.bassSwap) held(riseGain(progress), riseGain(progress / render.swapAtF)) else riseGain(progress)
        TransitionStyle.DJ_FILTER -> riseGain(progress.pow(FILTER_RISE_SHAPE))
        else -> riseGain(progress)
    }
    val vocalSafe = riseGain(progress.pow(VOCAL_SAFE_RISE_SHAPE))
    return styled + (vocalSafe - styled) * render.clash.toFloat()
}

/** The outgoing fader, [mixRise]'s partner: held at full in a blend until. */
internal fun CrossfadeController.mixFall(progress: Float): Float {
    if (!render.advanced) return fallGain(progress)
    if (render.echo) return 1f
    val styled = when (render.style) {
        TransitionStyle.DJ_BLEND -> {
            if (!render.bassSwap) {
                fallGain(progress)
            } else {
                val from = render.fallFrom
                held(fallGain(progress), if (progress <= from) 1f else fallGain((progress - from) / (1f - from)))
            }
        }
        TransitionStyle.DJ_FILTER -> fallGain(progress.pow(FILTER_FALL_SHAPE))
        else -> fallGain(progress)
    }
    val vocalSafe = fallGain(progress.pow(VOCAL_SAFE_FALL_SHAPE))
    return styled + (vocalSafe - styled) * render.clash.toFloat()
}

/** [dj] as far as [Render.holdFaders] allows, the rest of the way back toward [plain]. */
internal fun CrossfadeController.held(plain: Float, dj: Float): Float = plain + (dj - plain) * render.holdFaders

/** Keeps the incoming track's beats on the outgoing track's. */
internal fun CrossfadeController.holdPhase(out: ExoPlayer, into: ExoPlayer, progress: Float) {
    val now = SystemClock.elapsedRealtime()
    if (nudgeUntil != 0L) {
        if (now < nudgeUntil && into.isPlaying) return
        nudgeUntil = 0L
        into.setToneAwareSpeed(incomingBaseSpeed())
        lockQuietUntil = now + LOCK_SETTLE_MS
        lockCount = 0
        return
    }
    if (progress >= LOCK_UNTIL || now < lockQuietUntil) return
    if (!out.isPlaying || !into.isPlaying) {
        lockCount = 0
        return
    }
    val error = phaseError(out, into)
    if (error.isNaN()) return
    lockErrors[lockCount++] = error
    if (lockCount < LOCK_SAMPLES) return
    lockCount = 0
    lockErrors.sort()
    val median = lockErrors[LOCK_SAMPLES / 2]
    if (abs(median) < LOCK_DEADBAND_SECONDS) {
        lockQuietUntil = now + LOCK_IN_PHASE_MS
        return
    }
    val base = incomingBaseSpeed()
    val factor = if (median > 0) {
        1f - NUDGE
    } else {
        minOf(1f + NUDGE, (MAX_TOTAL_SPEED_UP / incomingPlaybackRate).toFloat())
    }
    if (factor <= 1f && median < 0) return
    into.setToneAwareSpeed(base * factor)
    nudgeUntil = now + (abs(median) / (base * abs(factor - 1f)) * 1000).roundToLong().coerceIn(1L, MAX_NUDGE_MS)
}

internal fun CrossfadeController.incomingBaseSpeed(): Float = (AppSettings.playbackSpeed.value * incomingPlaybackRate).toFloat()

/** How far the incoming beat sits ahead (positive) or behind the outgoing one. */
internal fun CrossfadeController.phaseError(out: ExoPlayer, into: ExoPlayer): Double {
    if (!beatAt(outgoingAnalysis, positionMs(out) / 1000.0)) return Double.NaN
    val outSince = beatScratch[0]
    val outBeat = beatScratch[1]
    if (!beatAt(incomingAnalysis, positionMs(into) / 1000.0)) return Double.NaN
    val rate = mediaRatio
    val period = minOf(outBeat, beatScratch[1] / rate)
    var diff = (beatScratch[0] / rate - outSince) % period
    if (diff > period / 2) diff -= period else if (diff < -period / 2) diff += period
    if (abs(diff) > period * LOCK_MAX_BEATS) return Double.NaN
    return diff * rate
}

/** Where [positionSec] falls in [analysis]'s beat. */
internal fun CrossfadeController.beatAt(analysis: TrackAnalysis, positionSec: Double): Boolean {
    val fromTempo = if (analysis.bpm > 0.0) 60.0 / analysis.bpm else 0.0
    val interval = analysis.beatInterval
    val nominal = when {
        interval > 0.0 && (fromTempo <= 0.0 || abs(interval / fromTempo - 1.0) < 0.25) -> interval
        fromTempo > 0.0 -> fromTempo
        else -> return false
    }
    val downbeats = analysis.downbeats
    val next = downbeats.binarySearch(positionSec).let { if (it >= 0) it + 1 else -it - 1 }
    val origin: Double
    var beat = nominal
    if (next in 1 until downbeats.size) {
        origin = downbeats[next - 1]
        val bar = downbeats[next] - origin
        val beatsInBar = (bar / nominal).roundToInt()
        if (beatsInBar in 1..8) beat = bar / beatsInBar
    } else {
        origin = if (next >= 1) downbeats[next - 1] else analysis.firstBeat
    }
    if (beat <= 0.0 || !beat.isFinite()) return false
    beatScratch[0] = ((positionSec - origin) % beat + beat) % beat
    beatScratch[1] = beat
    return true
}

/** Starts walking [player] off a beatmatch stretch of [rate]. */
internal fun CrossfadeController.beginEase(player: ExoPlayer, rate: Double, analysis: TrackAnalysis) {
    val stretch = rate - 1.0
    if (abs(stretch) < EASE_DONE) {
        player.setToneAwareSpeed(AppSettings.playbackSpeed.value)
        return
    }
    val beat = when {
        analysis.beatInterval > 0.0 -> analysis.beatInterval
        analysis.bpm > 0.0 -> 60.0 / analysis.bpm
        else -> 0.0
    }
    val steps = rampStepsFor(rate)
    easeStep = stretch / steps
    easeRate = rate
    easeStepMs = if (beat > 0.0) (beat * 1000).roundToLong() else EASE_FALLBACK_STEP_MS
    easeItemIndex = player.currentMediaItemIndex
    easeNextAtMs = player.currentPosition + easeStepMs
    easing = player
    player.setToneAwareSpeed((AppSettings.playbackSpeed.value * rate).toFloat())
}

/** One step of the ease, when the playhead has crossed the next bar. */
internal fun CrossfadeController.driveEase() {
    val player = easing ?: return
    val position = player.currentPosition
    if (player !== active() ||
        player.currentMediaItemIndex != easeItemIndex ||
        position < easeNextAtMs - 2 * easeStepMs ||
        mixingHeld()
    ) {
        endEase()
        return
    }
    if (position < easeNextAtMs) return
    easeRate -= easeStep
    if (abs(easeRate - 1.0) < EASE_DONE) {
        endEase(clickless = false)
        return
    }
    player.setToneAwareSpeed((AppSettings.playbackSpeed.value * easeRate).toFloat())
    easeNextAtMs += easeStepMs
}

/** Brings the outgoing track up to [outgoingPlaybackRate] over its last [rampSteps] beats. */
internal fun CrossfadeController.rampOutgoing(out: ExoPlayer) {
    val due = ((out.currentPosition - rampStartMs) / rampStepMs + 1).toInt().coerceIn(0, rampSteps)
    if (due <= rampStep) return
    rampStep = due
    val rate = 1.0 + (outgoingPlaybackRate - 1.0) * due / rampSteps
    out.setToneAwareSpeed((AppSettings.playbackSpeed.value * rate).toFloat())
}

/** Beats a tempo change of [rate] takes at [TEMPO_STEP_PER_BEAT]; 0 for none. */
internal fun CrossfadeController.rampStepsFor(rate: Double): Int {
    val stretch = abs(rate - 1.0)
    return if (stretch < EASE_DONE) 0 else ceil(stretch / TEMPO_STEP_PER_BEAT).toInt()
}

/** Puts the easing player on the listener's own speed and forgets it. */
internal fun CrossfadeController.endEase(clickless: Boolean = true) {
    val player = easing ?: return
    easing = null
    if (clickless) {
        setPlaybackSpeedClickless(player, AppSettings.playbackSpeed.value)
    } else {
        softSpeedJob?.cancel()
        softSpeedJob = null
        player.volume = 1f
        player.setToneAwareSpeed(AppSettings.playbackSpeed.value)
    }
}

/** Changes speed behind a very short gain notch. */
internal fun CrossfadeController.setPlaybackSpeedClickless(player: ExoPlayer, target: Float) {
    val effectiveTarget = target * currentToneFactors().first
    if (abs(player.playbackParameters.speed - effectiveTarget) < SPEED_CHANGE_EPSILON) return
    if (!player.isPlaying || player !== active() || player.volume <= 0f) {
        player.setToneAwareSpeed(target)
        return
    }
    softSpeedJob?.cancel()
    softSpeedJob = scope.launch {
        val level = player.volume
        try {
            for (step in 1..SPEED_NOTCH_STEPS) {
                player.volume = level * (1f - step.toFloat() / SPEED_NOTCH_STEPS)
                delay(SPEED_NOTCH_STEP_MS)
            }
            player.setToneAwareSpeed(target)
            delay(SPEED_NOTCH_HOLD_MS)
            for (step in 1..SPEED_NOTCH_STEPS) {
                player.volume = level * step.toFloat() / SPEED_NOTCH_STEPS
                delay(SPEED_NOTCH_STEP_MS)
            }
        } finally {
            if (player === active() && phase == Phase.IDLE) player.volume = level
        }
    }
}

/** See [onBlendHeadroom]. */
internal fun CrossfadeController.headroomFor(incomingGain: Float, outgoingGain: Float): Float =
    crossfadeHeadroom(incomingGain, outgoingGain)
