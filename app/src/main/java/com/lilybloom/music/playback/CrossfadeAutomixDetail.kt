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
import com.lilybloom.music.playback.CrossfadeController.Companion.TAG
import com.lilybloom.music.playback.CrossfadeController.Companion.LOOP_ARM_LEAD_MS

/** The detailed Automix line under the stream stats: both songs' analysis while it waits. */
internal fun CrossfadeController.publishAutomixDetail() {
    val player = active()
    val item = player.currentMediaItem
    val text = when {
        !AppSettings.smartFadeEnabled.value || item == null || mixingHeld() -> null
        else -> describeAutomix(player, item)
    }
    if (AppSettings.automixDetail.value != text) AppSettings.automixDetail.value = text
}

internal fun CrossfadeController.describeAutomix(player: ExoPlayer, item: MediaItem): String {
    val session = loopSession
    if (session != null) {
        val m = session.mixSeconds(System.nanoTime(), outgoing?.isPlaying ?: false)
        val stage = when {
            phase == Phase.LOOP_ARMING || m == null || m < 0 ->
                "loop mix in ${ceil(-(m ?: -LOOP_ARM_LEAD_MS / 1000.0)).toInt().coerceAtLeast(0)} s"
            m < session.clock.releaseAt -> "looping"
            else -> "letting go"
        }
        val aligned = session.alignedErrorMs.takeIf { it.isFinite() }
            ?.let { " · handover ${"%+.1f".format(Locale.ROOT, it)} ms" }.orEmpty()
        return "Automix · $stage · ${describeLoop(session.plan)}$aligned"
    }
    val nextIndex = player.nextMediaItemIndex
    val next = if (nextIndex == C.INDEX_UNSET) null else player.getMediaItemAt(nextIndex)
    val planned = loopPlanned
    if (planned != null && next != null && loopPlanKey?.startsWith("${item.mediaId}->${next.mediaId}|") == true) {
        val inSeconds = (planned.out.loopStart - player.currentPosition / 1000.0).coerceAtLeast(0.0)
        return "Automix · loop mix in ${ceil(inSeconds).toInt()} s · ${describeLoop(planned)}"
    }
    val plan = lastSmartPlan
    if (plan != null && !plan.blocked && next != null && AppSettings.smartTransitionWindow.value != null) {
        val inSeconds = ((lastSmartPlanStartMs - player.currentPosition) / 1000.0).coerceAtLeast(0.0)
        val whenText = if (inSeconds > 0) "in ${ceil(inSeconds).toInt()} s" else "now"
        val bars = if (plan.beatSeconds > 0) (plan.fadeSeconds / (4 * plan.beatSeconds)).roundToInt() else 0
        val length = if (bars > 0) "$bars bars" else "${"%.1f".format(Locale.ROOT, plan.fadeSeconds)} s"
        val why = plan.policyReasons.firstOrNull()?.let { " · $it" }.orEmpty()
        val noLoop = loopRefusal?.let { " · no loop: $it" }.orEmpty()
        return when (plan.transitionStyle) {
            TransitionStyle.EQUAL_POWER -> "Automix · crossfading $whenText · ${"%.0f".format(Locale.ROOT, plan.fadeSeconds)} s$why$noLoop"
            TransitionStyle.DJ_FILTER -> "Automix · filter mix $whenText · $length$why$noLoop"
            else -> {
                val rate = plan.incomingPlaybackRate
                val stretch = if (abs(rate - 1) < 0.0005) "same tempo" else "next at ${"%.3f".format(Locale.ROOT, rate)}×"
                "Automix · mixing $whenText · $length · $stretch$noLoop"
            }
        }
    }
    fun label(target: MediaItem?, outgoing: Boolean): String {
        if (target == null) return "none"
        val analysis = analysisFor(target)
        val state = stateOf(target, analysis)
        if (state == TrackAnalysisState.ANALYSING) return "analysing…"
        if (state == TrackAnalysisState.WAITING) return "waiting"
        if (state == TrackAnalysisState.FAILED || !analysis.isUsable) return "failed"
        val side = if (outgoing) analysis.tailBeats else analysis.headBeats
        val bpm = side?.bpm ?: analysis.bpm
        val confidence = side?.confidence ?: analysis.beatConfidence
        val key = analysis.key.takeIf { it.isNotBlank() }?.let { " $it" }.orEmpty()
        val grid = if (side != null) "model grid" else "dsp grid"
        val refining = if (state == TrackAnalysisState.REFINING) ", refining" else ""
        return "analysed (${bpm.roundToInt()} BPM$key, $grid ${"%.2f".format(Locale.ROOT, confidence)}$refining)"
    }
    return "Automix · this song: ${label(item, true)} · next: ${label(next, false)}"
}

/** Abandons whatever is in flight. */
internal fun CrossfadeController.bail() {
    cancelAutoMixVisual()
    if (phase == Phase.IDLE || phase == Phase.BAILING) return
    if (phase == Phase.LOOP_ARMING || phase == Phase.LOOP_RUNNING) {
        loopBail("interrupted", settle = false)
        return
    }
    Log.d(TAG, "bail from $phase")
    AppSettings.smartMixInProgress.value = false
    AppSettings.smartMixBlend.value = null
    clearMixView()
    if (!handedOff && phase != Phase.FADING) {
        finish()
        return
    }
    filters.open()
    if (handedOff) incoming?.volume = 1f else outgoing?.volume = 1f
    bailFromGain = leavingOnBail()?.volume ?: 0f
    bailStartedAt = SystemClock.elapsedRealtime()
    phase = Phase.BAILING
}

internal fun CrossfadeController.leavingOnBail(): ExoPlayer? = if (handedOff) outgoing else incoming

/** Still a next track, still playing, still switched on. */
internal fun CrossfadeController.stillWorthFading(): Boolean {
    val stillOn = if (smartFadeActive) AppSettings.smartFadeEnabled.value else configuredFadeMs() > 0L
    return stillOn && (outgoing ?: active()).hasNextMediaItem()
}

internal fun CrossfadeController.configuredFadeMs(): Long = AppSettings.crossfadeSeconds.value * 1000L

/** The configured length, kept off tracks too short to spend it on. */
internal fun CrossfadeController.fadeFor(duration: Long): Long {
    val configured = configuredFadeMs()
    if (duration == C.TIME_UNSET || duration <= 0L) return configured
    return minOf(configured, duration / 3).coerceAtLeast(0L)
}
