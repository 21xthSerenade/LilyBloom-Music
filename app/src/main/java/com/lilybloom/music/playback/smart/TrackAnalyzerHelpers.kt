package com.lilybloom.music.playback.smart

import com.lilybloom.music.playback.AudioCache
import kotlin.math.ceil

internal const val TAG = "LilyBloomTrackAnalyzer"

/** What an unmeasured instant reads as. */
internal const val NEUTRAL_VOCAL = 0.2

/** Model windows over the opening (~45 s) and the ending (~68 s); see [modelWindowSeconds]. */
internal const val HEAD_MODEL_WINDOWS = 2
internal const val TAIL_MODEL_WINDOWS = 3

/** Overlap between neighbouring model windows, so a beat on a seam is seen from both sides. */
internal const val WINDOW_OVERLAP_SECONDS = 1.0

/** How much more than the average-bitrate estimate of the opening window to insist on. */
internal const val HEAD_BYTES_MARGIN = 1.35

/** Floor under the computed threshold, and the whole requirement when the duration is. */
internal const val MIN_HEAD_BYTES = 256L * 1024L

/** How much of the container's stated duration must actually decode before the whole-track. */
internal const val MIN_DECODED_FRACTION = 0.95

/** Refusals before a track is written off as truncated rather than still filling in. */
internal const val MAX_SHORT_DECODE_ATTEMPTS = 3

/** Clean-slate retries per rendition. */
internal const val MAX_RENDITION_DISCARDS = 1

/** How far two renditions' container durations may differ and still count as the same cut. */
internal const val RENDITION_DURATION_TOLERANCE = 1.0

/** Stand-in bitrate for a rendition whose real length isn't recorded yet. */
internal const val ASSUMED_BYTES_PER_SECOND = 20_000.0

/** The least decoded audio a head-only tempo estimate is allowed to rest on. */
internal const val MIN_HEAD_SECONDS = 12.0

/** How much more of the file has to be cached before the head is worth decoding again. */
internal const val HEAD_RETRY_GROWTH = 2

/** Roughly how many seconds of audio a rendition's cached prefix holds. */
internal fun headSecondsOf(rendition: AudioCache.Rendition, durationSeconds: Double): Double =
    if (rendition.contentLength > 0 && durationSeconds.isFinite() && durationSeconds > 0) {
        rendition.cachedPrefix * durationSeconds / rendition.contentLength
    } else {
        rendition.cachedPrefix / ASSUMED_BYTES_PER_SECOND
    }

/** Seconds of audio one model window covers: the vocal model's fixed input. */
internal fun modelWindowSeconds(): Double =
    if (VocalSpectrogram.available) {
        (VocalTracker.FIXED_FRAMES - 2) * VocalSpectrogram.hop / VocalSpectrogram.sampleRate
    } else {
        BeatTracker.WINDOW_SECONDS
    }

/** The windows the models run over: [HEAD_MODEL_WINDOWS] from the start and. */
internal fun modelWindows(headEnd: Double, tailStart: Double, duration: Double, span: Double): List<Pair<Double, Double>> {
    val spans = if (tailStart <= headEnd) {
        listOf(0.0 to duration)
    } else {
        listOf(0.0 to headEnd, tailStart to duration)
    }
    val windows = ArrayList<Pair<Double, Double>>()
    for ((from, to) in spans) {
        val length = to - from
        if (length < 1.0) continue
        if (length <= span) {
            windows += from to to
            continue
        }
        val count = ceil((length - WINDOW_OVERLAP_SECONDS) / (span - WINDOW_OVERLAP_SECONDS) - 1e-6).toInt()
        val stride = (length - span) / (count - 1)
        for (index in 0 until count) {
            val start = from + index * stride
            windows += start to minOf(to, start + span)
        }
    }
    return windows
}

/** Overlays the head and tail masks onto one full-length curve, or null when neither ran. */
internal fun mergeMasks(size: Int, masks: List<DoubleArray>): List<Double>? {
    if (size <= 0 || masks.isEmpty()) return null
    val merged = DoubleArray(size) { NEUTRAL_VOCAL }
    for (source in masks) {
        for (index in merged.indices) {
            if (index < source.size && source[index] != NEUTRAL_VOCAL) merged[index] = source[index]
        }
    }
    return merged.toList()
}

