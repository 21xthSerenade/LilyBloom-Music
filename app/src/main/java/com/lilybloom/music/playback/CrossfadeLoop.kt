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
import com.lilybloom.music.playback.CrossfadeController.LyricSpans
import com.lilybloom.music.playback.CrossfadeController.Companion.TAG
import com.lilybloom.music.playback.CrossfadeController.Companion.LOOP_SETUP_SECONDS
import com.lilybloom.music.playback.CrossfadeController.Companion.LOOP_ARM_LEAD_MS
import com.lilybloom.music.playback.CrossfadeController.Companion.LOOP_MIN_LEAD_MS
import com.lilybloom.music.playback.CrossfadeController.Companion.LOOP_BUILD_TIMEOUT_MS
import com.lilybloom.music.playback.CrossfadeController.Companion.LOOP_ALIGN_SETTLE_SECONDS
import com.lilybloom.music.playback.CrossfadeController.Companion.LOOP_ALIGN_ROUNDS
import com.lilybloom.music.playback.CrossfadeController.Companion.LOOP_ALIGN_SAMPLES
import com.lilybloom.music.playback.CrossfadeController.Companion.LOOP_ALIGN_SAMPLE_MS
import com.lilybloom.music.playback.CrossfadeController.Companion.LOOP_END_MARGIN_SECONDS
import com.lilybloom.music.playback.CrossfadeController.Companion.LOOP_WRAP_MS
import com.lilybloom.music.playback.CrossfadeController.Companion.LOOP_ANNOUNCE_MS

/** Asks for [item]'s synced lyrics once; a loop they vouch for needs no vocal mask. */
internal fun CrossfadeController.askLyrics(item: MediaItem, durationMs: Long) {
    val id = item.mediaId
    if (!lyricsAsked.add(id)) return
    scope.launch(Dispatchers.IO) {
        val lines = runCatching { syncedLines(item, durationMs) }.getOrNull()
        val spans = lines?.takeIf { found -> found.count { it.timeMs > 0 } >= 4 }?.let { found ->
            LoopMix.sungSpans(
                found.map { line ->
                    val end = line.sungUntilMs ?: line.words.lastOrNull()?.endMs
                    LoopMix.Line(line.timeMs, end, blank = line.isGap || line.text.isBlank())
                },
            )
        }
        lyricSpans[id] = LyricSpans(spans)
    }
}

/** Why [current] -> [next] can't be a loop mix right now, or null when it can. */
internal fun CrossfadeController.loopRefusalFor(player: ExoPlayer, current: MediaItem, next: MediaItem, state: SmartAnalysis): String? = when {
    !LoopMixRenderer.available -> "no renderer"
    AppSettings.playbackSpeed.value != 1f -> "playback speed is not 1x"
    player.skipSilenceEnabled -> "skip silence is on"
    SleepTimer.afterTrack.value -> "sleep timer"
    state.current != TrackAnalysisState.ANALYSED || state.next != TrackAnalysisState.ANALYSED -> "waiting on analysis"
    isSourceBacked(current) || isSourceBacked(next) -> "analysed off another recording"
    loopPortOf(player)?.supportsLoopMix != true -> "this output can't take it"
    loopPortOf(standby()) == null -> "no standby sink"
    else -> null
}

/** A track whose analysis reads a matched YouTube recording rather than what plays. */
internal fun CrossfadeController.isSourceBacked(item: MediaItem): Boolean {
    val uri = item.localConfiguration?.uri ?: return true
    return uri.getQueryParameter("v") == null && uri.authority == "source"
}

/** The loop mix for [current] -> [next], planned once per pair and analysis. */
internal fun CrossfadeController.loopPlanFor(
    player: ExoPlayer,
    current: MediaItem,
    next: MediaItem,
    currentAnalysis: TrackAnalysis,
    nextAnalysis: TrackAnalysis,
    durationMs: Long,
    nextDurationMs: Long,
    state: SmartAnalysis,
): LoopMix.Plan? {
    val pair = "${current.mediaId}->${next.mediaId}"
    loopRefusalFor(player, current, next, state)?.let { why ->
        noteLoopVerdict(pair, null, why)
        return null
    }
    askLyrics(current, durationMs)
    askLyrics(next, nextDurationMs)
    val outLyrics = lyricSpans[current.mediaId]
    val inLyrics = lyricSpans[next.mediaId]
    if (outLyrics == null || inLyrics == null) {
        noteLoopVerdict(pair, null, "waiting on lyrics")
        return null
    }
    val key = "$pair|${System.identityHashCode(currentAnalysis)}|${System.identityHashCode(nextAnalysis)}"
    val cached = loopPlanned
    if (key == loopPlanKey && (cached == null || cached.out.loopStart * 1000 - player.currentPosition >= LOOP_MIN_LEAD_MS)) {
        return cached
    }
    val why = StringBuilder()
    val plan = LoopMix.plan(
        out = currentAnalysis,
        outDuration = durationMs / 1000.0,
        inn = nextAnalysis,
        inDuration = nextDurationMs / 1000.0,
        earliestOutSec = player.currentPosition / 1000.0 + LOOP_SETUP_SECONDS,
        sungOut = outLyrics.spans,
        sungIn = inLyrics.spans,
        why = why,
    )
    loopPlanKey = key
    loopPlanned = plan
    val lyricsNote = "lyrics ${if (outLyrics.spans != null) "out" else "-"}/${if (inLyrics.spans != null) "in" else "-"}"
    noteLoopVerdict(pair, plan, if (plan == null) "$why; $lyricsNote" else null)
    return plan
}

internal fun CrossfadeController.noteLoopVerdict(pair: String, plan: LoopMix.Plan?, refusal: String?) {
    loopRefusal = refusal
    val verdict = "$pair: " + (plan?.let { "loop mix at ${"%.2f".format(Locale.ROOT, it.out.loopStart)}s · ${describeLoop(it)}" } ?: "no loop mix ($refusal)")
    if (verdict == lastLoopVerdict) return
    lastLoopVerdict = verdict
    Log.d(TAG, "loop $verdict")
}

/** "out 4-bar, clear by lyrics · in 2-bar, clear by mask · 111 → 85 BPM over 11 bars". */
internal fun CrossfadeController.describeLoop(plan: LoopMix.Plan): String {
    val from = plan.out.bpm.roundToInt()
    val to = plan.targetBpm.roundToInt()
    val tempo = if (from == to) "$from BPM" else "$from → $to BPM over ${plan.rampBars} bars"
    val fold = when {
        plan.fold > 1 -> " (next in double time)"
        plan.fold < 1 -> " (next in half time)"
        else -> ""
    }
    fun side(pick: LoopMix.Pick): String {
        val by = when (pick.checkedBy) {
            LoopMix.Check.LYRICS -> "lyrics"
            LoopMix.Check.MASK -> "mask"
            LoopMix.Check.LYRICS_AND_MASK -> "lyrics + mask"
        }
        return "${pick.bars}-bar, clear by $by"
    }
    return "out ${side(plan.out)} · in ${side(plan.inn)} · $tempo$fold"
}

/** Starts building the decks, [LOOP_ARM_LEAD_MS] before the loop. */
internal fun CrossfadeController.beginLoop(
    out: ExoPlayer,
    plan: LoopMix.Plan,
    outItem: MediaItem,
    inItem: MediaItem,
    durationMs: Long,
    nextDurationMs: Long,
) {
    val into = standby()
    if (out === into) return
    val nextIndex = out.nextMediaItemIndex
    if (nextIndex == C.INDEX_UNSET) return
    val outPort = loopPortOf(out) ?: return
    val inPort = loopPortOf(into) ?: return
    endEase(clickless = false)
    phase = Phase.LOOP_ARMING
    smartFadeActive = true
    handedOff = false
    outgoing = out
    incoming = into
    outgoingItemIndex = out.currentMediaItemIndex
    armDeadline = SystemClock.elapsedRealtime() + LOOP_BUILD_TIMEOUT_MS
    armAutoMixVisual(out, into, nextIndex, (0 until out.mediaItemCount).map(out::getMediaItemAt))
    holdAtEnd(out)
    val sampleRate = outPort.sampleRate
    val inLevel = (loudnessGain(inItem.mediaId) / loudnessGain(outItem.mediaId))
        .takeIf { it.isFinite() && it > 0f } ?: 1f
    Log.d(
        TAG,
        "loop build ${outItem.mediaId}->${inItem.mediaId} at ${sampleRate}Hz, loop at " +
            "${"%.2f".format(Locale.ROOT, plan.out.loopStart)}s, playhead ${out.currentPosition}ms",
    )
    loopBuildJob = scope.launch {
        val began = SystemClock.elapsedRealtime()
        val session = withContext(Dispatchers.Default) {
            runCatching {
                LoopMixSession.build(plan, outItem.mediaId, inItem.mediaId, sampleRate, inLevel) { side, from, to ->
                    if (side == LoopMix.Side.OUT) {
                        loopRegion(outItem, durationMs, from, to, sampleRate)
                    } else {
                        loopRegion(inItem, nextDurationMs, from, to, sampleRate)
                    }
                }
            }.onFailure { Log.w(TAG, "loop build failed", it) }.getOrNull()
        }
        if (phase != Phase.LOOP_ARMING || outgoing !== out) {
            session?.close()
            return@launch
        }
        if (session == null) {
            loopFallBack("the decks would not build")
            return@launch
        }
        Log.d(TAG, "loop decks built in ${SystemClock.elapsedRealtime() - began}ms")
        armLoop(session, out, into, nextIndex, outPort, inPort)
    }
}

/** The decks are built: the incoming player loads its song, and both sinks are armed. */
internal fun CrossfadeController.armLoop(
    session: LoopMixSession,
    out: ExoPlayer,
    into: ExoPlayer,
    nextIndex: Int,
    outPort: LoopMixPort,
    inPort: LoopMixPort,
) {
    val items = (0 until out.mediaItemCount).map { out.getMediaItemAt(it) }
    queuedItemCount = items.size
    into.skipSilenceEnabled = false
    into.repeatMode = out.repeatMode
    into.shuffleModeEnabled = false
    into.setToneAwareSpeed(AppSettings.playbackSpeed.value)
    into.volume = 1f
    out.volume = 1f
    filters.open()
    onBlendHeadroom(1f)
    into.setMediaItems(items, nextIndex, (session.inStartTrack * 1000).roundToLong())
    items.getOrNull(nextIndex)?.let { item ->
        val after = into.nextMediaItemIndex
        val afterId = if (after == C.INDEX_UNSET) null else items.getOrNull(after)?.mediaId
        onArmIncoming(item, afterId)
    }
    into.playWhenReady = false
    inPort.armIncoming(LoopMixPort.InArm((session.handoverTrack * 1_000_000).roundToLong()))
    into.prepare()
    session.attach(outPort, inPort)
    loopSession = session
    loopIncomingStarted = false
    lastLoopPositionMs = -1L
    lastLoopBeat = -1
    Log.d(
        TAG,
        "loop armed: takeover at ${session.takeoverUs}us (stream offset ${outPort.streamOffsetUs}us), " +
            "incoming from ${"%.3f".format(Locale.ROOT, session.inStartTrack)}s, handover at " +
            "${"%.3f".format(Locale.ROOT, session.handoverTrack)}s, mix ${"%.1f".format(Locale.ROOT, session.clock.elementAt)}s",
    )
    items.getOrNull(nextIndex)?.let(onArmAutoMixIncoming)
}

/** Waits for the outgoing sink to splice over to the renderer. */
internal fun CrossfadeController.driveLoopArming() {
    val out = outgoing ?: return loopBail("no outgoing player")
    if (!out.playWhenReady) return loopBail("paused before the loop")
    val session = loopSession
    if (session == null) {
        if (SystemClock.elapsedRealtime() > armDeadline) loopFallBack("the decks took too long")
        return
    }
    if (session.outPort.interrupted) return loopBail("the outgoing sink was flushed", settle = false)
    if (session.outPort.tookOver) {
        phase = Phase.LOOP_RUNNING
        AppSettings.smartTransitionWindow.value = null
        AppSettings.smartMixInProgress.value = true
        scope.launch(Dispatchers.Default) {
            session.outPort.spliceLag()?.let { (lag, score) ->
                Log.d(
                    TAG,
                    "loop splice: deck ${"%+.2f".format(Locale.ROOT, lag * 1000.0 / session.sampleRate)}ms " +
                        "against its song (r=${"%.3f".format(Locale.ROOT, score)})",
                )
            }
        }
        return
    }
    val m = session.mixSeconds(System.nanoTime(), out.isPlaying) ?: return
    if (m > 1.0) loopBail("the sink never reached the loop")
}

/** The mix is running: starts the incoming player, aligns it, hands the session over. */
internal fun CrossfadeController.driveLoopMix() {
    val session = loopSession ?: return finish()
    val out = outgoing ?: return loopBail("no outgoing player")
    val into = incoming ?: return loopBail("no incoming player")
    val sessionPlayer = if (handedOff) into else out
    if (session.outPort.interrupted || (loopIncomingStarted && session.inPort.interrupted)) {
        return loopBail("a sink was flushed", settle = false)
    }
    if (!sessionPlayer.playWhenReady) return loopBail("paused", settle = true)
    val now = System.nanoTime()
    val m = session.mixSeconds(now, out.isPlaying) ?: return
    if (!loopIncomingStarted && m >= session.inStartAt) {
        into.playWhenReady = true
        loopIncomingStarted = true
    }
    if (loopIncomingStarted && loopAlignJob == null && into.isPlaying &&
        session.inPort.positionUs != C.TIME_UNSET && m >= session.inStartAt + LOOP_ALIGN_SETTLE_SECONDS
    ) {
        startLoopAlignment(session)
    }
    val visualEnd = session.clock.releaseAt
    if (m >= 0.0) AutoMixVisualFeed.start(visualGeneration, m.coerceAtMost(visualEnd))
    if (!handedOff && m >= session.clock.handoffAt) {
        handOff(out, into, m, visualEnd)
    }
    if (m >= 0.0) {
        AutoMixVisualFeed.advance(visualGeneration, m.coerceAtMost(visualEnd), visualEnd)
        if (m >= visualEnd) AutoMixVisualFeed.complete(visualGeneration)
    }
    publishLoopBeat(session, m, now)
    announceLoopPosition()
    if (m >= session.clock.elementAt + LOOP_END_MARGIN_SECONDS) finishLoop()
}

/** Puts the incoming player exactly in step with the deck it takes over from. */
internal fun CrossfadeController.startLoopAlignment(session: LoopMixSession) {
    loopAlignJob = scope.launch {
        repeat(LOOP_ALIGN_ROUNDS) { round ->
            val samples = ArrayList<Double>(LOOP_ALIGN_SAMPLES)
            repeat(LOOP_ALIGN_SAMPLES) {
                session.offsetNow(System.nanoTime())?.let(samples::add)
                delay(LOOP_ALIGN_SAMPLE_MS)
            }
            if (samples.size < LOOP_ALIGN_SAMPLES / 2) return@launch
            samples.sort()
            val error = samples[samples.size / 2]
            val spread = samples.last() - samples.first()
            Log.d(
                TAG,
                "loop align $round: incoming ${"%+.2f".format(Locale.ROOT, error * 1000)}ms against the deck " +
                    "(spread ${"%.2f".format(Locale.ROOT, spread * 1000)}ms)",
            )
            session.recordAligned(error)
            if (LoopMixSession.aligned(error)) return@launch
            val port = session.inPort
            val lead = if (port.processedUs != C.TIME_UNSET && port.positionUs != C.TIME_UNSET) {
                ((port.processedUs - port.positionUs).coerceAtLeast(0L)) / 1e6
            } else {
                1.0
            }
            session.correct(error)
            delay(((lead + abs(error) + 0.4) * 1000).roundToLong().coerceIn(300L, 12_000L))
        }
        session.offsetNow(System.nanoTime())?.let {
            session.recordAligned(it)
            Log.d(TAG, "loop align: left at ${"%+.2f".format(Locale.ROOT, it * 1000)}ms")
        }
    }
}

/** The scrubber's beat pulse, on the mix's own beats (they move through the ramp). */
internal fun CrossfadeController.publishLoopBeat(session: LoopMixSession, m: Double, now: Long) {
    if (m < 0) return
    val (beat, _) = session.clock.beatAt(m)
    val times = session.clock.beatTimes
    if (beat == lastLoopBeat || beat !in 0 until times.size - 1) return
    lastLoopBeat = beat
    val beatMs = ((times[beat + 1] - times[beat]) * 1000).toFloat()
    val anchor = now - ((m - times[beat]) * 1e9).roundToLong()
    AppSettings.smartMixBlend.value = MixBlend(beatMs = beatMs, beatAnchorNanos = anchor, playing = true)
}

/** Re-anchors the session's controllers on the mix's playhead. */
internal fun CrossfadeController.announceLoopPosition() {
    val position = loopPositionMs() ?: return
    val now = SystemClock.elapsedRealtime()
    val wrapped = lastLoopPositionMs >= 0 && position < lastLoopPositionMs - LOOP_WRAP_MS
    lastLoopPositionMs = position
    if (wrapped || now - lastLoopAnnounceAt >= LOOP_ANNOUNCE_MS) {
        lastLoopAnnounceAt = now
        onMixPositionJump(wrapped)
    }
}

/** The loop mix isn't happening after all: the pair takes the planner's blend instead. */
internal fun CrossfadeController.loopFallBack(reason: String) {
    Log.d(TAG, "loop mix falls back to a blend: $reason")
    loopPlanned = null
    loopRefusal = reason
    loopBail(reason, settle = false)
}
