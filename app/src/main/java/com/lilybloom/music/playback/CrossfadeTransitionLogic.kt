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

/** Shared trim for two tracks overlapping. */
internal fun crossfadeHeadroom(incomingGain: Float, outgoingGain: Float): Float {
    val sum = incomingGain.coerceAtLeast(0f) + outgoingGain.coerceAtLeast(0f)
    return if (sum <= 1f) 1f else 1f / sum
}

/** A queue replacement or seek changes what the incoming item is. */
internal fun shouldBailOnTransition(reason: Int): Boolean =
    reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED ||
        reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK

/** True when the transition would pair the current item with itself. */
internal fun isSelfTransition(currentIndex: Int, nextIndex: Int): Boolean = currentIndex == nextIndex

/** Whether any surface can show a mix waveform, making prefetch worthwhile. */
internal fun shouldPrefetchMixWaves(view: Any?, preview: Any?): Boolean = view != null || preview != null

/** Closes a native renderer after a delay even when the service scope that scheduled it is. */
internal fun closeLoopRendererLater(scope: CoroutineScope, delayMs: Long, renderer: AutoCloseable) {
    CoroutineScope(scope.coroutineContext + NonCancellable).launch {
        delay(delayMs)
        renderer.close()
    }
}

/** Shortest fade worth starting late; below it the outgoing track just plays out. */
internal const val MIN_LATE_FADE_MS = 800L

/** Most a player's gain moves in one fade or bail tick, so no tick can jerk. */
internal const val GAIN_SLEW_PER_TICK = 0.08f

/** A fade frozen on a stall longer than this bails instead of holding forever. */
internal const val MAX_FROZEN_FADE_MS = 4_000L

/**
 * The fade length to actually run when the incoming track became ready
 * [remainingMs] before the fade was meant to end, or null when it is too
 * late to fade at all. Starting the planned fade late used to jump the
 * progress straight to where the outgoing track's end said it should be,
 * snapping both gains mid-word; rebasing runs a shorter fade from zero,
 * and a remainder too short to fade over bails instead.
 */
internal fun rebasedFadeMs(plannedMs: Long, remainingMs: Long): Long? = when {
    plannedMs <= 0L -> null
    remainingMs >= plannedMs -> plannedMs
    remainingMs < maxOf(MIN_LATE_FADE_MS, plannedMs / 8) -> null
    else -> remainingMs
}

/** [current] moved toward [target] by at most [maxDelta]. */
internal fun slewGain(current: Float, target: Float, maxDelta: Float): Float {
    val delta = (target - current).coerceIn(-maxDelta, maxDelta)
    return (current + delta).coerceIn(0f, 1f)
}

/**
 * Fade progress that only ever advances, and only so fast: at most three
 * ticks' worth per tick, so a clock correction or a stall ending cannot
 * teleport the blend forward in one step.
 */
internal fun cappedFadeProgress(
    last: Float,
    target: Float,
    elapsedMs: Long,
    spanMs: Long,
): Float {
    if (spanMs <= 0L) return target.coerceIn(last, 1f)
    val maxAdvance = elapsedMs.toFloat() / spanMs * 3f + 0.01f
    return target.coerceIn(last, minOf(1f, last + maxAdvance))
}

/** Progress holds while either side buffers, unless the outgoing track has ended. */
internal fun fadeProgressFrozen(buffering: Boolean, outgoingEnded: Boolean): Boolean =
    buffering && !outgoingEnded

/** The session player's gain partway through a bail, easing from [from] to full. */
internal fun bailSessionGain(from: Float, progress: Float): Float {
    val p = progress.coerceIn(0f, 1f)
    val eased = (1.0 - cos(PI * p)) / 2.0
    return (from + (1f - from) * eased.toFloat()).coerceIn(0f, 1f)
}

/** A skip to next mid-fade, before handoff, completes the transition instead of seeking. */
internal fun shouldCompleteSkipToNext(fading: Boolean, handedOff: Boolean): Boolean =
    fading && !handedOff
