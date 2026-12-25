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
import com.lilybloom.music.playback.CrossfadeController.Companion.MIX_PREFETCH_MS
import com.lilybloom.music.playback.CrossfadeController.Companion.PAUSED_MARKER_STEP_MS
import com.lilybloom.music.playback.CrossfadeController.Companion.TAG
import com.lilybloom.music.playback.CrossfadeController.Companion.DEFAULT_SMART_FALLBACK_SECONDS
import com.lilybloom.music.playback.CrossfadeController.Companion.ARM_LEAD_MS
import com.lilybloom.music.playback.CrossfadeController.Companion.MEASURED_ENOUGH_TO_ENTER_ON
import com.lilybloom.music.playback.CrossfadeController.Companion.IDLE_STEP_MS
import com.lilybloom.music.playback.CrossfadeController.Companion.LOOP_ARM_LEAD_MS

/** Arms a crossfade as the playing track runs out. */
internal fun CrossfadeController.considerAutoTransition() {
    val player = active()
    if (!player.isPlaying) {
        refreshMarkerWhilePaused(player)
        return
    }
    holdWanted = false
    planAutoTransition(player)
    if (!holdWanted && phase == Phase.IDLE) releaseHold()
}

/** Nothing is blended while this holds: in a party every member would start the next track. */
internal fun CrossfadeController.mixingHeld(): Boolean =
    ListenTogether.state.value.inParty || AppSettings.karaokeEnabled.value

/** Puts the Automix window on the seek bar for a track that is not playing. */
internal fun CrossfadeController.refreshMarkerWhilePaused(player: ExoPlayer) {
    if (!AppSettings.smartFadeEnabled.value) return
    val now = SystemClock.elapsedRealtime()
    val step = if (AppSettings.mixViewOpen.value) IDLE_STEP_MS else PAUSED_MARKER_STEP_MS
    if (now - pausedMarkerAt < step) return
    pausedMarkerAt = now
    if (versionSwapActive() || mixingHeld()) return
    if (!player.hasNextMediaItem() || player.repeatMode == Player.REPEAT_MODE_ONE) return
    val item = player.currentMediaItem ?: return
    val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0L }
        ?: queuedDurationMs(item).takeIf { it > 0L }
        ?: (analysisFor(item).duration * 1000).roundToLong().takeIf { it > 0L }
        ?: return
    considerSmartTransition(duration, markerOnly = true)
}

internal fun CrossfadeController.planAutoTransition(player: ExoPlayer) {
    plannedTransition = null
    if (versionSwapActive()) return
    if (mixingHeld()) {
        AppSettings.smartTransitionWindow.value = null
        AppSettings.smartMixInProgress.value = false
        return
    }
    if (BitPerfectOutput.status.value.active) {
        AppSettings.smartTransitionWindow.value = null
        return
    }
    if (!player.hasNextMediaItem()) {
        AppSettings.smartTransitionWindow.value = null
        return
    }

    val duration = player.duration
    if (duration == C.TIME_UNSET || duration <= 0L) return

    if (player.repeatMode == Player.REPEAT_MODE_ONE) {
        if (AppSettings.smartFadeEnabled.value) requestAnalysisAround(player, duration)
        AppSettings.smartTransitionWindow.value = null
        return
    }

    if (AppSettings.smartFadeEnabled.value) {
        considerSmartTransition(duration)
        return
    }

    if (configuredFadeMs() <= 0L) return
    if (isSelfTransition(player.currentMediaItemIndex, player.nextMediaItemIndex)) return
    val fade = fadeFor(duration)
    if (fade <= 0L) return

    player.currentMediaItem?.mediaId?.let { plannedTransition = it to duration - fade }
    val remaining = duration - player.currentPosition
    if (SleepTimer.afterTrack.value) {
        if (remaining > fade) return
        beginSleepFadeOut(fade)
        return
    }
    holdAhead(player, duration)
    if (remaining > fade + ARM_LEAD_MS) return

    begin(fade, endMs = duration, smart = false)
}

/** Arms a Automix transition once its plan says the playhead is close enough to start. */
internal fun CrossfadeController.considerSmartTransition(duration: Long, markerOnly: Boolean = false) {
    val player = active()
    val currentItem = player.currentMediaItem ?: return
    val nextIndex = player.nextMediaItemIndex
    if (nextIndex == C.INDEX_UNSET) return
    if (isSelfTransition(player.currentMediaItemIndex, nextIndex)) return
    val nextItem = player.getMediaItemAt(nextIndex)
    if (currentItem.isVideoOrigin || nextItem.isVideoOrigin) {
        AppSettings.smartTransitionWindow.value = null
        AppSettings.smartMixInProgress.value = false
        return
    }
    val nextDuration = nextItemDurationMs(nextIndex, nextItem)

    requestAnalysisAround(player, duration)

    val fallbackSeconds = configuredFadeMs().takeIf { it > 0L }
        ?.div(1000.0)
        ?: DEFAULT_SMART_FALLBACK_SECONDS

    val currentAnalysis = analysisFor(currentItem)
    val nextAnalysis = analysisFor(nextItem)
    val analysisState = AppSettings.smartAnalysis.value
    val advanced = true

    val plan = planTransition(
        analysis = currentAnalysis,
        nextAnalysis = nextAnalysis,
        currentTrack = currentItem.toTransitionInfo(duration),
        nextTrack = nextItem.toTransitionInfo(nextDuration),
        currentTime = player.currentPosition / 1000.0,
        duration = duration / 1000.0,
        fadeSeconds = fallbackSeconds,
        mode = CrossfadeMode.SMART,
        advanced = advanced,
    )
    val verdict = "${plan.reason}|${plan.transitionStyle}|fade=${plan.fadeMs}" +
        "|cue=${plan.incomingCueTime}|rate=${plan.incomingPlaybackRate}" +
        "|vocalOverlap=${"%.2f".format(Locale.ROOT, plan.vocalOverlap)}" +
        "|advanced=$advanced|lock=${plan.phaseLock}|variant=${plan.filterVariant}|echo=${plan.echoSeconds}" +
        "|blocked=${plan.blocked}|policy=${plan.policyReasons.joinToString(",")}"
    if (verdict != lastPlanVerdict) {
        lastPlanVerdict = verdict
        Log.d(
            TAG,
            "plan ${currentItem.mediaId}->${nextItem.mediaId}: $verdict " +
                "bpm=${currentAnalysis.bpm}/${nextAnalysis.bpm} " +
                "conf=${currentAnalysis.beatConfidence}/${nextAnalysis.beatConfidence}",
        )
    }

    lastSmartPlan = plan
    lastSmartPlanStartMs = (plan.transitionStart * 1000).roundToLong()
    publishMixPreview(currentItem, nextItem, duration, nextDuration, currentAnalysis, nextAnalysis, analysisState, plan, advanced)

    val loop = loopPlanFor(
        player, currentItem, nextItem, currentAnalysis, nextAnalysis, duration, nextDuration, analysisState,
    )
    if (loop != null && nextStreamReady(nextItem)) {
        val loopStartMs = (loop.out.loopStart * 1000).roundToLong()
        AppSettings.smartTransitionWindow.value = TransitionWindow(
            start = (loopStartMs.toFloat() / duration).coerceIn(0f, 1f),
            end = 1f,
        )
        if (markerOnly) return
        plannedTransition = currentItem.mediaId to loopStartMs
        holdAhead(player, duration)
        if (loopStartMs - player.currentPosition > LOOP_ARM_LEAD_MS) return
        beginLoop(player, loop, currentItem, nextItem, duration, nextDuration)
        return
    }

    val markable = !plan.blocked &&
        plan.markerVisible &&
        duration > 0L &&
        analysisState.current == TrackAnalysisState.ANALYSED &&
        analysisState.next in MEASURED_ENOUGH_TO_ENTER_ON &&
        nextStreamReady(nextItem)
    val markerVerdict = when {
        markable -> "shown"
        plan.blocked -> "hidden: plan blocked (${plan.reason})"
        !plan.markerVisible -> "hidden: plan has no marker (${plan.reason})"
        duration <= 0L -> "hidden: no duration"
        analysisState.current != TrackAnalysisState.ANALYSED -> "hidden: current is ${analysisState.current}"
        analysisState.next !in MEASURED_ENOUGH_TO_ENTER_ON -> "hidden: next is ${analysisState.next}"
        else -> "hidden: next stream not ready"
    }
    if (markerVerdict != lastMarkerVerdict) {
        lastMarkerVerdict = markerVerdict
        Log.d(
            TAG,
            "marker ${currentItem.mediaId} \"${currentItem.mediaMetadata.title}\" -> " +
                "${nextItem.mediaId} \"${nextItem.mediaMetadata.title}\": $markerVerdict",
        )
    }
    AppSettings.smartTransitionWindow.value = if (markable) {
        TransitionWindow(
            start = (plan.transitionStart * 1000.0 / duration).toFloat().coerceIn(0f, 1f),
            end = (plan.transitionEnd * 1000.0 / duration).toFloat().coerceIn(0f, 1f),
        )
    } else {
        null
    }

    if (plan.blocked || markerOnly) return

    val fade = plan.fadeMs
    if (fade <= 0L) return

    val transitionStartMs = (plan.transitionStart * 1000).roundToLong()
    plannedTransition = currentItem.mediaId to transitionStartMs
    val remaining = transitionStartMs - player.currentPosition
    if (remaining <= MIX_PREFETCH_MS && currentAnalysis.isUsable && nextAnalysis.isUsable) {
        prefetchMixWaves(
            currentItem, nextItem, duration, nextDuration,
            plan.transitionStart, plan.transitionEnd, plan.incomingCueTime,
            plan.incomingPlaybackRate / plan.outgoingPlaybackRate.coerceAtLeast(0.01),
        )
    }
    if (SleepTimer.afterTrack.value) {
        if (remaining > 0L) return
        beginSleepFadeOut(fade)
        return
    }
    holdAhead(player, duration)
    val beatMs = (plan.beatSeconds * 1000).roundToLong()
    val rampMs = if (beatMs > 0L) rampStepsFor(plan.outgoingPlaybackRate) * beatMs else 0L
    if (remaining > ARM_LEAD_MS + rampMs) return

    begin(
        fade,
        endMs = (plan.transitionEnd * 1000).roundToLong(),
        smart = true,
        cueTimeMs = (plan.incomingCueTime * 1000).roundToLong(),
        playbackRate = plan.incomingPlaybackRate,
        outgoingRate = plan.outgoingPlaybackRate,
        beatMs = beatMs,
        renderStyle = renderFor(plan, advanced),
        plan = plan,
    )
}

internal fun CrossfadeController.renderFor(plan: TransitionPlan, advanced: Boolean) = Render(
    style = plan.transitionStyle,
    bassSwap = plan.bassSwap,
    bassSwapFraction = plan.bassSwapFraction,
    filterSweep = plan.filterSweep,
    filterVariant = plan.filterVariant,
    vocalOverlap = plan.vocalOverlap,
    advanced = advanced,
    beats = if (plan.beatSeconds > 0) plan.fadeSeconds / plan.beatSeconds else 0.0,
    lockPhase = plan.phaseLock,
    echoSeconds = plan.echoSeconds,
)

/** Queues the playing track and the one queued after it for analysis. */
internal fun CrossfadeController.requestAnalysisAround(player: ExoPlayer, duration: Long) {
    val currentItem = player.currentMediaItem ?: return
    val nextIndex = player.nextMediaItemIndex
    if (nextIndex == C.INDEX_UNSET) return
    val nextItem = player.getMediaItemAt(nextIndex)
    if (currentItem.isVideoOrigin || nextItem.isVideoOrigin) return
    requestAnalysis(currentItem, duration)
    requestAnalysis(nextItem, nextItemDurationMs(nextIndex, nextItem))
}

/** Keeps the stats line describing the pair that is actually playing. */
internal fun CrossfadeController.publishAnalysisState() {
    val player = active()
    val currentItem = player.currentMediaItem
    val nextIndex = player.nextMediaItemIndex
    val nextItem = if (nextIndex == C.INDEX_UNSET) null else player.getMediaItemAt(nextIndex)
    AppSettings.smartAnalysis.value = SmartAnalysis(
        current = currentItem?.let { stateOf(it, analysisFor(it)) } ?: TrackAnalysisState.WAITING,
        next = nextItem?.let { stateOf(it, analysisFor(it)) } ?: TrackAnalysisState.WAITING,
    )
}

/** Where one track stands, for the stats line. "Analysing" is asked for first because a. */
internal fun CrossfadeController.stateOf(item: MediaItem, analysis: TrackAnalysis): TrackAnalysisState = when {
    analysis.isUsable ->
        if (analysisRunningFor(item)) TrackAnalysisState.REFINING else TrackAnalysisState.ANALYSED
    analysisRunningFor(item) -> TrackAnalysisState.ANALYSING
    analysis.status == TrackAnalysis.STATUS_READY -> TrackAnalysisState.FAILED
    else -> TrackAnalysisState.WAITING
}

/** The next queue item's own duration. */
internal fun CrossfadeController.nextItemDurationMs(nextIndex: Int, item: MediaItem): Long {
    val timeline = active().currentTimeline
    if (!timeline.isEmpty) {
        timeline.getWindow(nextIndex, Timeline.Window()).durationMs
            .takeIf { it != C.TIME_UNSET && it > 0 }
            ?.let { return it }
    }
    return queuedDurationMs(item)
}

/** The runtime the queue row carried, in milliseconds. */
internal fun CrossfadeController.queuedDurationMs(item: MediaItem): Long {
    val uri = item.localConfiguration?.uri ?: return 0L
    val seconds = runCatching { uri.getQueryParameter("d") }.getOrNull()?.toLongOrNull() ?: return 0L
    return if (seconds > 0) seconds * 1000L else 0L
}
