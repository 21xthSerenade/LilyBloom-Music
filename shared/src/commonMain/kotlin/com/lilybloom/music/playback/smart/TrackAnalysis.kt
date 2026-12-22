/*
 * Ported from Orchard (https://github.com/SFG5453/Orchard).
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

import kotlin.math.log10
import kotlin.math.pow

/** Stored offline analysis for one track, in that track's own timeline seconds. */
data class TrackAnalysis(
    /** Blank means "no status was reported", which counts as ready. */
    val status: String = "",
    /** Guards against a stale analysis being paired with the wrong track. */
    val trackId: String = "",
    val duration: Double = 0.0,

    val bpm: Double = 0.0,
    /** Seconds per beat. */
    val beatInterval: Double = 0.0,
    /** How far the beat grid can be trusted, 0..1. */
    val beatConfidence: Double = 0.0,
    val downbeats: List<Double> = emptyList(),
    val phraseBoundaries: List<Double> = emptyList(),
    val firstBeat: Double = 0.0,

    val key: String = "",
    val keyConfidence: Double = 0.0,

    /** Where the file starts making sound, and where the first musical event lands. */
    val audibleStartTime: Double? = null,
    val pickupTime: Double? = null,
    val introEndTime: Double = 0.0,
    /** Where the content actually ends, excluding trailing silence. */
    val contentEndTime: Double = 0.0,
    val outroStartTime: Double = 0.0,

    val mixInTime: Double = 0.0,
    val mixOutTime: Double = 0.0,
    val mixInCandidates: List<MixCandidate> = emptyList(),
    val mixOutCandidates: List<MixCandidate> = emptyList(),

    val energyCurve: List<EnergySample> = emptyList(),
    /** Low-band energy, present only when the analyzer ran a band split. */
    val lowEnergyCurve: List<EnergySample> = emptyList(),
    /** Per-sample vocal activity, indexed against [energyCurve] sample times. */
    val vocalActivityMask: List<Double> = emptyList(),
    /** Whole-track vocal likelihood, distinct from the per-sample [vocalActivityMask]. */
    val vocalProbability: Double = 0.0,

    /** Beat This!'s grid over the opening (what the track is mixed *in* on) and over its last. */
    val headBeats: BeatSide? = null,
    val tailBeats: BeatSide? = null,
    /** The open-unmix model's own output over each window it ran on, unresampled. */
    val vocalWindows: List<CurveWindow> = emptyList(),
    /** RMS level over the same windows, at [LEVEL_FRAME_RATE]. */
    val levelWindows: List<CurveWindow> = emptyList(),
) {
    /** Whether this analysis actually describes a track. */
    val isUsable: Boolean get() = status == STATUS_READY && bpm > 0

    companion object {
        const val STATUS_READY = "ready"
    }
}

/** One point on an energy curve. */
data class EnergySample(val time: Double, val energy: Double)

/** A candidate point for a transition to enter or leave on. */
data class MixCandidate(val time: Double, val score: Double, val type: String)

/** A ranked [MixCandidate], carrying the score the policy actually ordered it by. */
data class RankedMixCandidate(
    val time: Double,
    val score: Double,
    val type: String,
    val rankScore: Double,
    /** Seconds of audible music this candidate would skip by ending the transition before the. */
    val discardedMusicSeconds: Double = 0.0,
    /** False when there was no energy curve and [discardedMusicSeconds] is the raw gap instead. */
    val measured: Boolean = true,
)

/** Where a transition should end on the outgoing track, and what it costs to end there. */
data class MixOutAnchor(
    val time: Double,
    val type: String,
    val discardedMusicSeconds: Double,
)

/** The verdict on how ambitious a transition the stored evidence supports. */
data class TransitionPolicyVerdict(
    val tier: TransitionTier,
    /** Ordered most-disqualifying first, so `reasons.first()` is the routing verdict. */
    val reasons: List<String>,
    val beatConfidence: Double,
)

/** The degradation ladder. */
enum class TransitionTier {
    /** Both grids trusted and the tempi sit within the transparent stretch window. */
    BEATMATCHED,

    /** Beat-quantized anchors and EQ handoffs are allowed; time-stretching is not. */
    DJ_ASSISTED,

    /** The evidence supports nothing beyond an equal-power fade at the analyzed anchor. */
    PLAIN_CROSSFADE,
}

/** The model's beats over one stretch of a track, in its own seconds. */
data class BeatSide(
    val beats: List<Double>,
    val downbeats: List<Double>,
    val bpm: Double,
    val confidence: Double,
)

/** Frames per second of [TrackAnalysis.levelWindows]. */
const val LEVEL_FRAME_RATE = 10.0

/** One curve over one analysed window: [values] at [frameRate] per second from [startTime]. */
class CurveWindow(
    val startTime: Double,
    val frameRate: Double,
    val values: FloatArray,
) {
    val endTime: Double get() = startTime + values.size / frameRate
}

/** A level window's value for an RMS: -60..0 dBFS onto 0..1. */
fun levelFromRms(rms: Double): Double =
    if (rms <= 1e-3) 0.0 else ((20 * log10(rms) + 60) / 60).coerceIn(0.0, 1.0)

/** The RMS a [levelFromRms] value stands for. */
fun rmsFromLevel(level: Double): Double = if (level <= 0) 0.0 else 10.0.pow((level * 60 - 60) / 20)
