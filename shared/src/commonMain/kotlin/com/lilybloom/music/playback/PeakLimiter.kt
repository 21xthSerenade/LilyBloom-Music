package com.lilybloom.music.playback

import kotlin.math.exp

/** The catch under the equaliser's partial make-up — see [EqCurve.preampDb]. */
class PeakLimiter {

    private var releaseCoef = 1f
    private var reduction = 1f

    fun configure(sampleRate: Int) {
        releaseCoef = if (sampleRate <= 0) {
            1f
        } else {
            (1.0 - exp(-1.0 / (RELEASE_SECONDS * sampleRate))).toFloat()
        }
        reduction = 1f
    }

    /** Lets go at once, for a seek or a bypass: there is nothing left to be continuous with. */
    fun reset() {
        reduction = 1f
    }

    /** What to multiply a frame by, given the magnitude of its loudest channel. */
    fun gainFor(peak: Float): Float {
        val wanted = if (peak > CEILING) CEILING / peak else 1f
        reduction = if (wanted < reduction) wanted else reduction + (wanted - reduction) * releaseCoef
        return reduction
    }

    companion object {
        /** Just under full scale, matching `LoudnessProcessor`. */
        const val CEILING = 0.985f

        /** How quickly it lets go after a peak. */
        private const val RELEASE_SECONDS = 0.1
    }
}
