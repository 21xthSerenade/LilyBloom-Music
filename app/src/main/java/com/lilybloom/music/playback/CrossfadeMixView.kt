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
import com.lilybloom.music.playback.CrossfadeController.MixGeometry
import com.lilybloom.music.playback.CrossfadeController.DeckWave
import com.lilybloom.music.playback.CrossfadeController.Companion.MIX_VIEW_CONTEXT
import com.lilybloom.music.playback.CrossfadeController.Companion.MIX_WAVE_BINS_PER_SECOND
import com.lilybloom.music.playback.CrossfadeController.Companion.MIX_WAVE_MAX_BINS
import com.lilybloom.music.playback.CrossfadeController.Companion.MIX_PREFETCH_PAD_SECONDS
import com.lilybloom.music.playback.CrossfadeController.Companion.MIX_VIEW_FADER_POINTS
import com.lilybloom.music.playback.CrossfadeController.Companion.MIX_WAVE_RETRY_MS
import com.lilybloom.music.playback.CrossfadeController.Companion.MIX_PREVIEW_STALE_MS
import com.lilybloom.music.playback.CrossfadeController.Companion.TAG
import com.lilybloom.music.playback.CrossfadeController.Companion.ANCHOR_TOLERANCE_NANOS
import com.lilybloom.music.playback.CrossfadeController.Companion.TEMPO_TOLERANCE


internal fun CrossfadeController.mixGeometry(): MixGeometry {
    val outEnd = fadeEndMs / 1000.0
    val outStart = outEnd - (fadeMs / 1000.0).coerceAtLeast(0.5)
    val ratio = if (render.advanced) mediaRatio else 1.0
    val inStart = incomingCueTimeMs / 1000.0
    return MixGeometry(outStart, outEnd, inStart, inStart + (outEnd - outStart) * ratio, ratio)
}

internal fun CrossfadeController.waveFailedRecently(id: String) =
    failedWaveAt[id]?.let { SystemClock.elapsedRealtime() - it < MIX_WAVE_RETRY_MS } == true

/** Decodes both waveforms the mix popup will draw. */
internal fun CrossfadeController.prefetchMixWaves(
    outItem: MediaItem,
    inItem: MediaItem,
    outDurationMs: Long,
    inDurationMs: Long,
    outStart: Double,
    outEnd: Double,
    inStart: Double,
    ratio: Double,
    /** Each side on its own: the popup's preview decodes a track as soon as that one is. */
    wantOut: Boolean = true,
    wantIn: Boolean = true,
) {
    if (!shouldPrefetchMixWaves(AppSettings.smartMixView.value, AppSettings.smartMixPreview.value)) return
    val span = (outEnd - outStart).coerceAtLeast(0.5)
    val pad = span * MIX_VIEW_CONTEXT + MIX_PREFETCH_PAD_SECONDS
    val outFrom = (outStart - pad).coerceAtLeast(0.0)
    val outTo = outEnd + pad
    val inFrom = (inStart - pad * ratio).coerceAtLeast(0.0)
    val inTo = inStart + (span + pad) * ratio
    val pair = "${outItem.mediaId}->${inItem.mediaId}"
    if (mixWavePair != null && mixWavePair != pair) failedWaveAt.clear()
    val outReady = !wantOut || waveFailedRecently(outItem.mediaId) ||
        outgoingWave?.covers(outItem.mediaId, outFrom + MIX_PREFETCH_PAD_SECONDS, outTo - MIX_PREFETCH_PAD_SECONDS) == true
    val inReady = !wantIn || waveFailedRecently(inItem.mediaId) ||
        incomingWave?.covers(inItem.mediaId, inFrom + MIX_PREFETCH_PAD_SECONDS, inTo - MIX_PREFETCH_PAD_SECONDS) == true
    if (outReady && inReady) return
    if (mixViewJob?.isActive == true && mixWavePair == pair) return
    mixViewJob?.cancel()
    mixWavePair = pair
    pendingWaveIds.clear()
    if (!outReady) pendingWaveIds += outItem.mediaId
    if (!inReady) pendingWaveIds += inItem.mediaId
    republishWaves()
    mixViewJob = scope.launch {
        suspend fun wave(item: MediaItem, durationMs: Long, from: Double, to: Double): DeckWave? =
            withContext(Dispatchers.IO) {
                val began = SystemClock.elapsedRealtime()
                val bins = ((to - from) * MIX_WAVE_BINS_PER_SECOND).toInt().coerceIn(64, MIX_WAVE_MAX_BINS)
                val bands = runCatching { mixWaveform(item, durationMs, from, to, bins) }
                    .onFailure { Log.w(TAG, "mix waveform failed for ${item.mediaId}", it) }
                    .getOrNull()
                Log.d(
                    TAG,
                    "mix waveform ${item.mediaId} " +
                        String.format(Locale.ROOT, "%.1f-%.1fs", from, to) +
                        ": ${if (bands == null) "none" else "ok"} in ${SystemClock.elapsedRealtime() - began}ms",
                )
                bands?.let { DeckWave(item.mediaId, from, to, it) }
            }
        if (!outReady) {
            outgoingWave = wave(outItem, outDurationMs, outFrom, outTo)
            if (outgoingWave == null) failedWaveAt[outItem.mediaId] = SystemClock.elapsedRealtime()
            pendingWaveIds -= outItem.mediaId
            republishWaves()
        }
        if (!inReady) {
            incomingWave = wave(inItem, inDurationMs, inFrom, inTo)
            if (incomingWave == null) failedWaveAt[inItem.mediaId] = SystemClock.elapsedRealtime()
            pendingWaveIds -= inItem.mediaId
            republishWaves()
        }
    }
}

/** Puts whatever waveforms have arrived into the views the popup can be showing. */
internal fun CrossfadeController.republishWaves() {
    AppSettings.smartMixView.value?.let { AppSettings.smartMixView.value = withWaves(it, mixViewIds) }
    AppSettings.smartMixPreview.value?.let { AppSettings.smartMixPreview.value = withWaves(it, mixPreviewIds) }
}

/** [view] with the decoded waveforms of [ids] in. */
internal fun CrossfadeController.withWaves(view: MixTransitionView, ids: Pair<String, String>?): MixTransitionView {
    fun MixDeck.with(wave: DeckWave?, id: String?): MixDeck {
        val decoded = if (wave != null && wave.mediaId == id) {
            withWave(wave.bands.low, wave.bands.mid, wave.bands.high, wave.from, wave.to)
        } else {
            this
        }
        return decoded.withDecoding(id != null && id in pendingWaveIds)
    }
    return view.withDecks(
        view.outgoing.with(outgoingWave, ids?.first),
        view.incoming.with(incomingWave, ids?.second),
    )
}

/** Lays the next transition out for a mix popup opened by hand between blends. */
internal fun CrossfadeController.publishMixPreview(
    currentItem: MediaItem,
    nextItem: MediaItem,
    duration: Long,
    nextDuration: Long,
    currentAnalysis: TrackAnalysis,
    nextAnalysis: TrackAnalysis,
    state: SmartAnalysis,
    plan: TransitionPlan,
    advanced: Boolean,
) {
    if (!AppSettings.mixViewOpen.value || AppSettings.smartMixView.value != null) return
    mixPreviewAt = SystemClock.elapsedRealtime()
    val outStart = plan.transitionStart
    val outEnd = maxOf(plan.transitionEnd, outStart + 0.5)
    val inStart = plan.incomingCueTime
    val ratio = plan.incomingPlaybackRate / plan.outgoingPlaybackRate.coerceAtLeast(0.01)
    val geometry = MixGeometry(outStart, outEnd, inStart, inStart + (outEnd - outStart) * ratio, ratio)
    val currentAnalysing = state.current == TrackAnalysisState.WAITING || state.current == TrackAnalysisState.ANALYSING
    val nextAnalysing = state.next == TrackAnalysisState.WAITING || state.next == TrackAnalysisState.ANALYSING
    val beatSeconds = if (currentAnalysis.isUsable) plan.beatSeconds else 0.0
    val beats = if (beatSeconds > 0) (geometry.outSpan / beatSeconds).roundToInt() else 0

    prefetchMixWaves(
        currentItem, nextItem, duration, nextDuration, outStart, outEnd, inStart, ratio,
        wantOut = currentAnalysis.isUsable,
        wantIn = nextAnalysis.isUsable,
    )

    val ids = currentItem.mediaId to nextItem.mediaId
    val key = "${ids.first}|${ids.second}|${round(outStart * 20)}|${round(outEnd * 20)}|${round(inStart * 20)}|" +
        "$beats|$currentAnalysing|$nextAnalysing|${currentAnalysis.bpm}|${nextAnalysis.bpm}|" +
        "${currentAnalysis.key}|${nextAnalysis.key}|${plan.transitionStyle}|${plan.bassSwap}"
    if (key == mixPreviewKey && mixPreviewIds == ids && AppSettings.smartMixPreview.value != null) return
    mixPreviewKey = key

    val planned = renderFor(plan, advanced)
    val running = render
    render = planned
    val samples = MIX_VIEW_FADER_POINTS
    val wallSpan = (plan.fadeMs * if (planned.advanced) ratio else 1.0).toFloat()
    val fadeOut: FloatArray
    val fadeIn: FloatArray
    try {
        fadeOut = FloatArray(samples) { outgoingLevel(it / (samples - 1f), wallSpan).coerceIn(0f, 1f) }
        fadeIn = FloatArray(samples) { mixRise(it / (samples - 1f)).coerceIn(0f, 1f) }
    } finally {
        render = running
    }

    fun deck(item: MediaItem, analysis: TrackAnalysis, durationMs: Long, analysing: Boolean, from: Double, to: Double) = MixDeck(
        title = item.mediaMetadata.title?.toString().orEmpty(),
        artist = item.mediaMetadata.artist?.toString().orEmpty(),
        artworkUrl = item.mediaMetadata.artworkUri?.toString(),
        bpm = if (analysis.isUsable) analysis.bpm else 0.0,
        key = if (analysis.isUsable) analysis.key else "",
        durationMs = durationMs.takeIf { it > 0L } ?: (analysis.duration * 1000).roundToLong(),
        waveStart = from,
        waveEnd = to,
        analysing = analysing,
    )

    mixPreviewIds = ids
    AppSettings.smartMixPreview.value = withWaves(
        MixTransitionView(
            outgoing = deck(currentItem, currentAnalysis, duration, currentAnalysing, geometry.outFrom, geometry.outTo),
            incoming = deck(nextItem, nextAnalysis, nextDuration, nextAnalysing, geometry.inFrom, geometry.inTo),
            outStart = outStart,
            outEnd = outEnd,
            inStart = geometry.inStart,
            inEnd = geometry.inEnd,
            beats = beats,
            beatMarks = beatMarks(currentAnalysis, outStart, outEnd, beatSeconds),
            fadeOut = fadeOut,
            fadeIn = fadeIn,
            bassSwapAt = when {
                plan.transitionStyle == TransitionStyle.DJ_FILTER &&
                    plan.filterVariant == FilterTransitionVariant.BASS_HANDOFF -> planned.filterSwapAtF
                planned.bassSwap -> planned.swapAtF
                else -> -1f
            },
        ),
        ids,
    )
}

/** Lets the preview go once the popup is closed, a blend has taken over. */
internal fun CrossfadeController.expireMixPreview() {
    if (AppSettings.smartMixPreview.value == null) return
    val stale = phase == Phase.IDLE && SystemClock.elapsedRealtime() - mixPreviewAt > MIX_PREVIEW_STALE_MS
    if (AppSettings.mixViewOpen.value && AppSettings.smartMixView.value == null && !stale) return
    AppSettings.smartMixPreview.value = null
    mixPreviewIds = null
    mixPreviewKey = ""
}

/** Beats inside [outStart]..[outEnd] on [analysis]'s grid, as fractions of it. */
internal fun CrossfadeController.beatMarks(analysis: TrackAnalysis, outStart: Double, outEnd: Double, beatSeconds: Double): FloatArray {
    if (beatSeconds <= 0) return FloatArray(0)
    val span = outEnd - outStart
    val anchor = analysis.downbeats.lastOrNull { it <= outStart } ?: outStart
    val first = anchor + ceil((outStart - anchor) / beatSeconds) * beatSeconds
    return generateSequence(first) { it + beatSeconds }
        .takeWhile { it <= outEnd + 1e-6 }
        .map { ((it - outStart) / span).toFloat() }
        .toList().toFloatArray()
}

/** Lays the blend just started out for the mix popup: both tracks' cards. */
internal fun CrossfadeController.publishMixView(out: ExoPlayer, into: ExoPlayer) {
    val plan = planInFlight ?: return
    val outItem = out.currentMediaItem ?: return
    val inItem = into.currentMediaItem ?: return
    val geometry = mixGeometry()
    val outStart = geometry.outStart
    val outEnd = geometry.outEnd
    val outSpan = geometry.outSpan
    val beatSeconds = plan.beatSeconds
    val beats = if (beatSeconds > 0) (outSpan / beatSeconds).roundToInt() else 0
    val marks = beatMarks(outgoingAnalysis, outStart, outEnd, beatSeconds)
    val wallSpan = (fadeMs * if (render.advanced) mediaRatio else 1.0).toFloat()
    val samples = MIX_VIEW_FADER_POINTS
    val fadeOut = FloatArray(samples) { outgoingLevel(it / (samples - 1f), wallSpan).coerceIn(0f, 1f) }
    val fadeIn = FloatArray(samples) { mixRise(it / (samples - 1f)).coerceIn(0f, 1f) }

    fun deck(item: MediaItem, player: ExoPlayer, analysis: TrackAnalysis, from: Double, to: Double) = MixDeck(
        title = item.mediaMetadata.title?.toString().orEmpty(),
        artist = item.mediaMetadata.artist?.toString().orEmpty(),
        artworkUrl = item.mediaMetadata.artworkUri?.toString(),
        bpm = analysis.bpm,
        key = analysis.key,
        durationMs = player.duration.takeIf { it != C.TIME_UNSET && it > 0L }
            ?: (analysis.duration * 1000).roundToLong(),
        waveStart = from,
        waveEnd = to,
    )

    AppSettings.smartMixProgress.value = 0f
    mixViewIds = outItem.mediaId to inItem.mediaId
    AppSettings.smartMixPreview.value = null
    mixPreviewIds = null
    mixPreviewKey = ""
    AppSettings.smartMixView.value = MixTransitionView(
        outgoing = deck(outItem, out, outgoingAnalysis, geometry.outFrom, geometry.outTo),
        incoming = deck(inItem, into, incomingAnalysis, geometry.inFrom, geometry.inTo),
        outStart = outStart,
        outEnd = outEnd,
        inStart = geometry.inStart,
        inEnd = geometry.inEnd,
        beats = beats,
        beatMarks = marks,
        fadeOut = fadeOut,
        fadeIn = fadeIn,
        bassSwapAt = when {
            render.style == TransitionStyle.DJ_FILTER && render.filterVariant == FilterTransitionVariant.BASS_HANDOFF ->
                render.filterSwapAtF
            render.bassSwap -> render.swapAtF
            else -> -1f
        },
    )
    republishWaves()
}

internal fun CrossfadeController.clearMixView() {
    mixViewJob?.cancel()
    mixViewJob = null
    mixWavePair = null
    mixViewIds = null
    outgoingWave = null
    incomingWave = null
    pendingWaveIds.clear()
    failedWaveAt.clear()
    AppSettings.smartMixView.value = null
}

/** Whether [beatMs] and [anchor] describe the grid [last] already published. */
internal fun CrossfadeController.sameGrid(last: MixBlend, beatMs: Float, anchor: Long): Boolean {
    if (beatMs <= 0f || last.beatMs <= 0f) return beatMs <= 0f && last.beatMs <= 0f
    if (abs(beatMs - last.beatMs) > beatMs * TEMPO_TOLERANCE) return false
    val beatNanos = (beatMs * 1_000_000.0).toLong().coerceAtLeast(1L)
    val offset = Math.floorMod(anchor - last.beatAnchorNanos, beatNanos)
    return minOf(offset, beatNanos - offset) <= ANCHOR_TOLERANCE_NANOS
}
