package com.lilybloom.music.playback.smart

import android.media.MediaDataSource
import android.util.Log
import kotlin.math.abs

/** Everything a decoded region contributes, once its audio has been let go of. */
internal class Region(
    val grid: BeatTracker.Grid?,
    val vocalMask: DoubleArray?,
    val seconds: Double,
    /** Only populated when the caller asked for it; see [region]'s `deriveFeatures`. */
    val features: TrackFeatures.Features? = null,
    /** Where the decode really began (the extractor seeks to a sync sample at or before the. */
    val start: Double = 0.0,
    /** The vocal model's raw output over this window, for the loop mix's vocal check. */
    val vocalWindow: CurveWindow? = null,
    /** RMS level over this window, for the loop mix's loudness check. */
    val levelWindow: CurveWindow? = null,
)


/** One beat list across the windows: at each overlap. */
internal class Beats(val beats: List<Double>, val downbeats: List<Double>, val confidence: Double)

internal fun TrackAnalyzer.seamBeats(regions: List<Region>): Beats {
    val graded = regions.filter { it.grid != null }.sortedBy { it.start }
    if (graded.isEmpty()) return Beats(emptyList(), emptyList(), 0.0)
    val beats = ArrayList<Double>()
    val downbeats = ArrayList<Double>()
    var weighted = 0.0
    var count = 0
    for ((index, region) in graded.withIndex()) {
        val grid = region.grid!!
        val previous = graded.getOrNull(index - 1)
        val next = graded.getOrNull(index + 1)
        val from = previous?.let { (it.start + it.seconds + region.start) / 2 }
            ?.takeIf { it > region.start } ?: Double.NEGATIVE_INFINITY
        val until = next?.let { (region.start + region.seconds + it.start) / 2 }
            ?.takeIf { it < region.start + region.seconds } ?: Double.POSITIVE_INFINITY
        val kept = grid.beats.filter { it >= from && it < until }
        beats += kept
        downbeats += grid.downbeats.filter { it >= from && it < until }
        weighted += grid.beatConfidence * kept.size
        count += kept.size
    }
    return Beats(beats.sorted(), downbeats.sorted(), if (count > 0) weighted / count else 0.0)
}

/** The model's grid over [from]..[to], or null where it found too few beats there. */
internal fun TrackAnalyzer.beatSide(all: Beats, from: Double, to: Double): BeatSide? {
    val beats = all.beats.filter { it >= from && it <= to }
    val bpm = BeatTracker.tempoFromBeats(beats)
    if (bpm <= 0) return null
    return BeatSide(
        beats = beats,
        downbeats = all.downbeats.filter { it >= from && it <= to },
        bpm = bpm,
        confidence = all.confidence,
    )
}

internal fun BeatSide.toGrid() = BeatTracker.Grid(
    beats = beats,
    downbeats = downbeats,
    bpm = bpm,
    beatInterval = 60 / bpm,
    firstBeat = beats.first(),
    beatConfidence = confidence,
)

/** Decodes one stereo region and runs both models over it, returning only their results. */
internal fun TrackAnalyzer.region(
    openSource: () -> MediaDataSource?,
    startSeconds: Double,
    endSeconds: Double,
    features: TrackFeatures.Features?,
    deriveFeatures: Boolean = false,
): Region? {
    val decoded = openSource()?.use { AudioDecoder.decodeRegionStereo(it, startSeconds, endSeconds) { stopped } }
        ?: run {
            Log.d(TAG, "Region [$startSeconds, $endSeconds) would not open")
            return null
        }
    val (stereo, actualStart) = decoded
    if (stereo.left.size < stereo.sampleRate) {
        Log.d(TAG, "Region [$startSeconds, $endSeconds) decoded ${stereo.left.size} frames; too few")
        return null
    }

    val seconds = stereo.left.size / stereo.sampleRate
    val inputs = regionInputs(stereo, seconds, deriveFeatures)

    val vocalValues = if (features != null) vocalValues(stereo) else null
    return Region(
        grid = inputs.forModel?.let { tracker.track(it, offsetSeconds = actualStart) },
        vocalMask = if (features != null && vocalValues != null) vocalMask(vocalValues, features, actualStart) else null,
        seconds = seconds,
        features = inputs.derived,
        start = actualStart,
        vocalWindow = vocalValues?.let { CurveWindow(actualStart, VocalSpectrogram.frameRate, it) },
        levelWindow = if (features != null) levelCurve(stereo, actualStart) else null,
    )
}

/** RMS of the stereo mix in frames of 1 / [LEVEL_FRAME_RATE] s. */
internal fun TrackAnalyzer.levelCurve(stereo: AudioDecoder.StereoPcm, actualStart: Double): CurveWindow? {
    val frame = (stereo.sampleRate / LEVEL_FRAME_RATE).toInt()
    if (frame <= 0) return null
    val count = stereo.left.size / frame
    if (count <= 0) return null
    val values = FloatArray(count)
    for (index in 0 until count) {
        var sum = 0.0
        var n = 0
        var sample = index * frame
        val end = sample + frame
        while (sample < end) {
            val mixed = (stereo.left[sample] + stereo.right[sample]) * 0.5f
            sum += mixed * mixed
            n++
            sample += 4
        }
        values[index] = levelFromRms(kotlin.math.sqrt(sum / n)).toFloat()
    }
    return CurveWindow(actualStart, LEVEL_FRAME_RATE, values)
}

/** A region's model input, and its DSP features when the caller asked for them. */
internal class RegionInputs(val forModel: FloatArray?, val derived: TrackFeatures.Features?)

/** Reduces a decoded region to the buffers the models and the DSP actually read. */
internal fun TrackAnalyzer.regionInputs(
    stereo: AudioDecoder.StereoPcm,
    seconds: Double,
    deriveFeatures: Boolean,
): RegionInputs {
    val mono = FloatArray(stereo.left.size) { index -> (stereo.left[index] + stereo.right[index]) * 0.5f }
    val forModel = if (abs(stereo.sampleRate - MelSpectrogram.sampleRate) > 1.0) {
        MelSpectrogram.resample(mono, stereo.sampleRate, MelSpectrogram.sampleRate)
    } else {
        mono
    }

    val derived = if (deriveFeatures) {
        val forFeatures = if (abs(stereo.sampleRate - TrackFeatures.sampleRate) > 1.0) {
            TrackFeatures.resample(mono, stereo.sampleRate, TrackFeatures.sampleRate)
        } else {
            mono
        }
        forFeatures?.let { TrackFeatures.analyze(it, seconds) }
    } else {
        null
    }

    return RegionInputs(forModel, derived)
}

/** A vocal-presence value for every point on the energy curve. */
internal fun TrackAnalyzer.vocalValues(stereo: AudioDecoder.StereoPcm): FloatArray? {
    if (!VocalSpectrogram.available) return null
    val maxSeconds = (VocalTracker.FIXED_FRAMES - 2) * VocalSpectrogram.hop / VocalSpectrogram.sampleRate
    val maxSamples = (maxSeconds * stereo.sampleRate).toInt().coerceAtMost(stereo.left.size)
    if (maxSamples <= 0) return null
    val left = if (maxSamples < stereo.left.size) stereo.left.copyOf(maxSamples) else stereo.left
    val right = if (maxSamples < stereo.right.size) stereo.right.copyOf(maxSamples) else stereo.right
    return vocals.track(left, right, stereo.sampleRate)
}

internal fun TrackAnalyzer.vocalMask(
    values: FloatArray,
    features: TrackFeatures.Features,
    actualStart: Double,
): DoubleArray? {
    val curve = features.energyCurve
    if (curve.isEmpty()) return null

    val mask = DoubleArray(curve.size) { NEUTRAL_VOCAL }
    for (index in curve.indices) {
        val frame = ((curve[index].time - actualStart) * VocalSpectrogram.frameRate).toInt()
        if (frame in values.indices) mask[index] = values[frame].toDouble()
    }
    return mask
}
