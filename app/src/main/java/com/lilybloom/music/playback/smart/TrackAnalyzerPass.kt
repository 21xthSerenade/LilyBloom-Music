@file:OptIn(androidx.media3.common.util.UnstableApi::class)
package com.lilybloom.music.playback.smart

import android.net.Uri
import android.os.Process
import android.util.Log
import androidx.media3.common.util.UnstableApi
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.AutomixPerformanceMode
import kotlin.math.abs
import kotlin.math.max
import java.util.Locale

/** Queues [trackId] (playing at [uri]) for analysis if it is not already done or in flight. */
internal fun TrackAnalyzer.requestImpl(trackId: String, uri: Uri, durationSeconds: Double) {
    if (trackId.isBlank()) return
    if (stopped) return
    if (trackId in running) return
    if (overheated) {
        restoreOnceImpl(trackId)
        return
    }
    val analysisUri = analysisUriFor(trackId, uri) ?: return

    restoreOnceImpl(trackId)

    val local = LocalAudioSource.isLocal(analysisUri)

    val complete = if (local) {
        emptyList()
    } else {
        cache.renditionsOf(analysisUri)
            .filter { AutomixAnalysisSource.isCanonicalYouTubeRendition(analysisUri.getQueryParameter("v"), it.key) }
            .filter { it.isComplete && it.key !in badRenditions }
    }
    val usableComplete = local || complete.isNotEmpty()

    val recorded = results[trackId]
    val untried = if (local) {
        uri.toString() !in triedRenditions
    } else {
        complete.any { it.key !in triedRenditions }
    }
    val supersedable = when {
        recorded == null -> false
        trackId in provisional -> usableComplete
        else -> !recorded.isUsable && untried
    }
    if (recorded != null && !supersedable) {
        if (trackId in provisional && !usableComplete) cache.requestAnalysisHead(analysisUri)
        return
    }
    if (recorded != null && !recorded.isUsable) shortDecodes.remove(trackId)
    val headRendition = if (usableComplete) null else headWorthTrying(trackId, analysisUri, durationSeconds)
    if (!usableComplete && headRendition == null) {
        cache.requestAnalysisHead(analysisUri)
        return
    }
    if (!running.add(trackId)) return

    executor.execute {
        try {
            Process.setThreadPriority(
                if (AppSettings.automixPerformanceMode.value == AutomixPerformanceMode.EFFICIENT) {
                    Process.THREAD_PRIORITY_BACKGROUND
                } else {
                    Process.THREAD_PRIORITY_DEFAULT
                },
            )
            val landed = results[trackId]
            if (landed != null && landed.isUsable && trackId !in provisional) return@execute
            if (stopped) return@execute
            if (usableComplete) {
                val outcome = analyzeImpl(trackId, analysisUri, durationSeconds)
                val whole = outcome.analysis
                if (whole != null) {
                    results[trackId] = whole
                    provisional.remove(trackId)
                    shortDecodes.remove(trackId)
                    store.save(trackId, whole)
                    restoreAttempted.add(trackId)
                } else if (outcome.decodedShort &&
                    shortDecodes.merge(trackId, 1, Int::plus)!! >= MAX_SHORT_DECODE_ATTEMPTS
                ) {
                    Log.w(TAG, "Giving up on $trackId after $MAX_SHORT_DECODE_ATTEMPTS short decodes")
                    if (trackId !in provisional) {
                        results[trackId] = TrackAnalysis(
                            status = TrackAnalysis.STATUS_READY,
                            trackId = trackId,
                            duration = durationSeconds,
                        )
                    }
                }
            } else {
                analyzeHead(trackId, analysisUri, durationSeconds, headRendition!!)?.let { head ->
                    provisional.add(trackId)
                    results[trackId] = head
                }
            }
        } catch (error: Throwable) {
            Log.w(TAG, "Analysis of $trackId failed", error)
            if (usableComplete) {
                results[trackId] = TrackAnalysis(
                    status = TrackAnalysis.STATUS_READY,
                    trackId = trackId,
                    duration = durationSeconds,
                )
                provisional.remove(trackId)
            }
        } finally {
            running.remove(trackId)
            if (running.isEmpty()) {
                tracker.release()
                vocals.release()
            }
        }
    }
}

/** Decodes the whole track and reduces it to DSP features. */
internal fun TrackAnalyzer.structureImpl(
    trackId: String,
    uri: Uri,
    copy: TrackAnalyzer.Copy,
    effectiveDuration: Double,
): TrackAnalyzer.Structural {
    val structRate = TrackFeatures.sampleRate
    val decoded = copy.open()?.use { AudioDecoder.decodeRegion(it, 0.0, effectiveDuration) { stopped } }
        ?: return TrackAnalyzer.Structural(null)
    val (pcm, _) = decoded

    val decodedSeconds = if (pcm.sampleRate > 0) pcm.samples.size / pcm.sampleRate else 0.0
    if (decodedSeconds < effectiveDuration * MIN_DECODED_FRACTION) {
        Log.w(
            TAG,
            "Analysis of $trackId refused: ${copy.key} decoded " +
                "${"%.1f".format(Locale.ROOT, decodedSeconds)}s of a " +
                "${"%.1f".format(Locale.ROOT, effectiveDuration)}s " +
                if (copy.rendition != null) "container — cached with holes?" else "container — truncated file?",
        )
        copy.rendition?.let { rendition ->
            badRenditions.add(rendition.key)
            if (rendition.isComplete && discardsOf(rendition.key) < MAX_RENDITION_DISCARDS &&
                cache.discardBadRendition(uri, rendition.key)
            ) {
                discarded.merge(rendition.key, 1, Int::plus)
                badRenditions.remove(rendition.key)
                triedRenditions.remove(rendition.key)
                shortDecodes.remove(trackId)
            }
        }
        return TrackAnalyzer.Structural(null, decodedShort = true)
    }

    val samples = if (abs(pcm.sampleRate - structRate) > 1.0) {
        TrackFeatures.resample(pcm.samples, pcm.sampleRate, structRate) ?: return TrackAnalyzer.Structural(null)
    } else {
        pcm.samples
    }

    return TrackAnalyzer.Structural(TrackFeatures.analyze(samples, effectiveDuration))
}

/** The whole-track pass. */
internal fun TrackAnalyzer.analyzeImpl(trackId: String, uri: Uri, durationSeconds: Double): TrackAnalyzer.WholeTrack {
    val copy = copyToRead(trackId, uri, durationSeconds) ?: return TrackAnalyzer.WholeTrack(null)
    triedRenditions.add(copy.key)
    val openSource = copy.open

    var effectiveDuration = durationSeconds
    if (!effectiveDuration.isFinite() || effectiveDuration <= 0) {
        effectiveDuration = openSource()?.use(AudioDecoder::containerDurationSeconds) ?: 0.0
    }
    if (effectiveDuration <= 0) {
        Log.d(TAG, "Skipping $trackId: ${copy.key} has no readable duration")
        return TrackAnalyzer.WholeTrack(emptyImpl(trackId, 0.0))
    }

    val structural = structureImpl(trackId, uri, copy, effectiveDuration)
    if (stopped) return TrackAnalyzer.WholeTrack(null)
    if (structural.decodedShort) return TrackAnalyzer.WholeTrack(null, decodedShort = true)
    val features = structural.features ?: return TrackAnalyzer.WholeTrack(emptyImpl(trackId, effectiveDuration))

    val span = modelWindowSeconds()
    val headEnd = minOf(effectiveDuration, HEAD_MODEL_WINDOWS * span - (HEAD_MODEL_WINDOWS - 1) * WINDOW_OVERLAP_SECONDS)
    val tailStart = max(0.0, effectiveDuration - (TAIL_MODEL_WINDOWS * span - (TAIL_MODEL_WINDOWS - 1) * WINDOW_OVERLAP_SECONDS))
    val regions = ArrayList<Region>()
    for ((from, to) in modelWindows(headEnd, tailStart, effectiveDuration, span)) {
        if (stopped) return TrackAnalyzer.WholeTrack(null)
        region(openSource, from, to, features)?.let(regions::add)
    }
    if (stopped) return TrackAnalyzer.WholeTrack(null)

    val beats = seamBeats(regions)
    val headSide = beatSide(beats, 0.0, headEnd)
    val tailSide = beatSide(beats, tailStart, effectiveDuration)
    val headGrid = headSide?.toGrid()
    val tailGrid = tailSide?.toGrid()

    val leading = tailGrid ?: headGrid

    Log.d(
        TAG,
        "Analysed $trackId: bpm=${leading?.bpm ?: features.bpm} " +
            "conf=${leading?.beatConfidence ?: features.beatConfidence} " +
            "key=${features.key} contentEnd=${features.contentEndTime} " +
            "mixOutCandidates=${features.mixOutCandidates.size} " +
            "grid=${if (leading != null) "model" else "dsp"} " +
            "beats=${headGrid?.beats?.size ?: 0}+${tailGrid?.beats?.size ?: 0} " +
            "downbeats=${headGrid?.downbeats?.size ?: 0}+${tailGrid?.downbeats?.size ?: 0} " +
            "vocalMask=${if (regions.any { it.vocalMask != null }) "model" else "dsp"} " +
            "windows=${regions.size} vocalWindows=${regions.count { it.vocalWindow != null }}",
    )

    return TrackAnalyzer.WholeTrack(
            TrackAnalysis(
                status = TrackAnalysis.STATUS_READY,
                trackId = trackId,
                duration = effectiveDuration,
                contentEndTime = features.contentEndTime.takeIf { it > 0 } ?: effectiveDuration,
                bpm = leading?.bpm ?: features.bpm,
            beatInterval = leading?.beatInterval ?: features.beatInterval,
            beatConfidence = leading?.beatConfidence ?: features.beatConfidence,
            downbeats = (headGrid?.downbeats.orEmpty() + tailGrid?.downbeats.orEmpty())
                .ifEmpty { features.downbeats }
                .sorted(),
            firstBeat = headGrid?.firstBeat ?: features.firstBeat,
            phraseBoundaries = features.phraseBoundaries,
            key = features.key,
            keyConfidence = features.keyConfidence,
            audibleStartTime = features.audibleStartTime,
            pickupTime = features.pickupTime,
            introEndTime = features.introEndTime,
            outroStartTime = features.outroStartTime,
            mixInTime = features.mixInTime,
            mixOutTime = features.mixOutTime,
            mixInCandidates = features.mixInCandidates,
            mixOutCandidates = features.mixOutCandidates,
            energyCurve = features.energyCurve,
            lowEnergyCurve = features.lowEnergyCurve,
            vocalActivityMask = mergeMasks(features.energyCurve.size, regions.mapNotNull { it.vocalMask })
                ?: features.vocalActivityMask.map(::heuristicVocalOnModelScale),
            vocalProbability = features.vocalProbability,
            headBeats = headSide,
            tailBeats = tailSide,
            vocalWindows = regions.mapNotNull { it.vocalWindow },
            levelWindows = regions.mapNotNull { it.levelWindow },
        ),
    )
}

/** Recorded ready-but-empty so a track that cannot be decoded is not retried every tick. */
internal fun TrackAnalyzer.emptyImpl(trackId: String, durationSeconds: Double) = TrackAnalysis(
    status = TrackAnalysis.STATUS_READY,
    trackId = trackId,
    duration = durationSeconds,
)

/** Looks [trackId] up on disk, once, off the playback thread. */
internal fun TrackAnalyzer.restoreOnceImpl(trackId: String) {
    if (results.containsKey(trackId)) return
    if (!restoreAttempted.add(trackId)) return
    executor.execute {
        val stored = store.load(trackId) ?: return@execute
        Log.d(TAG, "Restored analysis for $trackId: bpm=${stored.bpm} conf=${stored.beatConfidence}")
        results.putIfAbsent(trackId, stored)
    }
}
