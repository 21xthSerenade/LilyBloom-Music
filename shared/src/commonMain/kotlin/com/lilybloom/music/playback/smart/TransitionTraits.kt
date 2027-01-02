/*
 * Ported from Orchard (https://github.com/SFG5453/Orchard), merging its
 * TransitionPlanner.kt and WsolaPlanner.kt into one file.
 *
 * Copyright (C) 2026 SFG545 (original Orchard implementation)
 * Copyright (C) 2026 Kushagra Singh (LilyBloom Music adaptation)
 *
 * Orchard's original source is licensed under the GNU Affero General Public
 * License, version 3 or later. Per AGPLv3 section 13, this file is combined
 * here into LilyBloom Music -- a work licensed under the GNU General Public
 * License, version 3 or later -- and remains itself governed by the AGPLv3
 * as part of that combination.
 *
 * This program is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU Affero
 * General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package com.lilybloom.music.playback.smart

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.round
import kotlin.math.roundToInt

/** What an advanced plan needs to know about a pair beyond its tempo. */
internal class PairTraits(analysis: TrackAnalysis, nextAnalysis: TrackAnalysis) {
    private val currentBpm = analysis.bpm.orZero()
    private val nextBpm = nextAnalysis.bpm.orZero()

    /** Too far apart for either to be sped up to the other, so both kicks would flam. */
    val tempoFar = currentBpm > 0 && nextBpm > 0 && !stretchReachable(currentBpm, nextBpm)
    val keyClash: Boolean = run {
        val left = trustedKey(analysis)
        val right = trustedKey(nextAnalysis)
        left.isNotEmpty() && right.isNotEmpty() && !harmonicallyCompatible(left, right)
    }
    val vocalConflict = analysis.vocalProbability >= VOCAL_CONFLICT_PROBABILITY &&
        nextAnalysis.vocalProbability >= VOCAL_CONFLICT_PROBABILITY

    /** Both grids trusted and the stretch will match the tempi. */
    val phaseLockable = currentBpm > 0 && nextBpm > 0 && !tempoFar &&
        analysis.beatConfidence.orZero() >= MIN_BEATMATCH_CONFIDENCE &&
        nextAnalysis.beatConfidence.orZero() >= MIN_BEATMATCH_CONFIDENCE

    /** Whether the outgoing grid is trusted enough to place a transition's edges on. */
    val outgoingGrid = currentBpm > 0 && analysis.beatConfidence.orZero() >= MIN_DJ_CONFIDENCE
    val outgoingMeanEnergy = meanEnergy(analysis.energyCurve)
    val incomingMeanEnergy = meanEnergy(nextAnalysis.energyCurve)
}

private fun meanEnergy(curve: List<EnergySample>): Double {
    var sum = 0.0
    var count = 0
    for (point in curve) {
        if (point.energy.isFinite() && point.energy >= 0) {
            sum += point.energy
            count++
        }
    }
    return if (count > 0) sum / count else 0.0
}

/** How the energy either side of the join scales the overlap. */
internal fun energyScale(
    analysis: TrackAnalysis,
    nextAnalysis: TrackAnalysis,
    traits: PairTraits,
    exitAt: Double,
    beatSeconds: Double,
): Double {
    if (beatSeconds <= 0 || traits.outgoingMeanEnergy <= 0 || traits.incomingMeanEnergy <= 0) return 1.0
    val window = ENERGY_WINDOW_BEATS * beatSeconds
    val entry = incomingStartPoint(nextAnalysis)
    val out = averageEnergy(analysis.energyCurve, exitAt - window, exitAt) ?: return 1.0
    val into = averageEnergy(nextAnalysis.energyCurve, entry, entry + window) ?: return 1.0
    val outLevel = out / traits.outgoingMeanEnergy
    val inLevel = into / traits.incomingMeanEnergy
    return if (outLevel < CALM_ENERGY && inLevel < CALM_ENERGY) 2.0 else 1.0
}

/** [seconds] rounded to the nearest whole bar. */
internal fun wholeBars(seconds: Double, beatSeconds: Double, maximum: Double): Double {
    if (beatSeconds <= 0) return seconds
    val bar = 4 * beatSeconds
    var bars = round(seconds / bar)
    if (bars * bar > maximum + 1e-6) bars = floor(maximum / bar + 1e-6)
    return if (bars >= 1) bars * bar else seconds
}

/** The outgoing downbeat at or up to [tolerance] before [time]. */
internal fun onDownbeatBefore(analysis: TrackAnalysis, time: Double, tolerance: Double): Double =
    timedValueNearOrBefore(analysis.downbeats, time, tolerance) ?: time

/** How long a mix should run when the tracks are related but not phrase-switchable. */
internal fun adaptiveOverlap(
    analysis: TrackAnalysis,
    nextAnalysis: TrackAnalysis,
    traits: PairTraits? = null,
    energy: Double = 1.0,
    filterVariant: FilterTransitionVariant = FilterTransitionVariant.SWEEP,
): Overlap {
    val currentBpm = analysis.bpm.orZero()
    val nextBpm = nextAnalysis.bpm.orZero()
    if (currentBpm <= 0 || nextBpm <= 0) {
        return Overlap(AUTO_FALLBACK_SECONDS, 0, 1.0)
    }

    val ratio = normalizedTempoRatio(currentBpm, nextBpm)
    val transitionBeats = if (traits == null) {
        val distance = keyDistance(trustedKey(analysis), trustedKey(nextAnalysis))
        val vocalConflict = analysis.vocalProbability >= VOCAL_CONFLICT_PROBABILITY &&
            nextAnalysis.vocalProbability >= VOCAL_CONFLICT_PROBABILITY
        if (!vocalConflict && (abs(1 - ratio) > 0.07 || (distance != null && distance > 4))) 16 else 8
    } else {
        val base = if (traits.tempoFar) {
            when (filterVariant) {
                FilterTransitionVariant.SWEEP -> 12
                FilterTransitionVariant.BASS_HANDOFF,
                FilterTransitionVariant.ECHO_RIDE -> 8
            }
        } else if (traits.keyClash || traits.vocalConflict) {
            8
        } else {
            16
        }
        (base * energy).roundToInt().coerceIn(MIN_FADE_BEATS, MAX_ADVANCED_BEATS)
    }
    val beatSeconds = 60 / currentBpm
    val minimumOverlap = if (currentBpm >= 140) AUTO_FAST_TRACK_MIN_SECONDS else AUTO_MIN_SECONDS
    val maximumOverlap = if (traits != null && energy > 1) CALM_MAX_SECONDS else AUTO_TRANSITION_MAX_SECONDS
    val overlap = clamp(transitionBeats * beatSeconds, minimumOverlap, maximumOverlap)

    return Overlap(
        overlap = if (traits != null) wholeBars(overlap, beatSeconds, maximumOverlap) else overlap,
        transitionBeats = transitionBeats,
        incomingPlaybackRate = when {
            traits != null -> if (traits.tempoFar) 1.0 else roundRate(1 / ratio)
            1 / ratio in MIN_INCOMING_RATE..MAX_INCOMING_RATE -> roundRate(1 / ratio)
            else -> 1.0
        },
    )
}

