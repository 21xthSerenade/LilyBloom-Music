package com.lilybloom.music.ui.player

/**
 * The one geometry contract every knob slider follows, in whatever unit the
 * caller draws in (dp or px, as long as width and knob diameter agree):
 * an 18 dp knob whose centre travels from 9 to width - 9, a track spanning
 * exactly that travel, and fill that ends at the knob centre. At the minimum
 * there is no fill; at the maximum the fill covers the whole track. A
 * centre-zero slider fills between its explicit zero position and the centre
 * instead of from the track start.
 */
object SliderGeometry {
    const val KNOB_DIAMETER_DP = 18f
    const val KNOB_RADIUS_DP = KNOB_DIAMETER_DP / 2f

    /** The wavy bar's slim vertical divider: no thumb, on every surface. */
    const val WAVY_DIVIDER_WIDTH_DP = 3.5f
    const val WAVY_DIVIDER_MAX_HEIGHT_DP = 16f

    /** Divider bounds in the caller's unit; centre clamped inside the bar. */
    data class WavyDivider(
        val centreX: Float,
        val left: Float,
        val top: Float,
        val width: Float,
        val height: Float,
        val cornerRadius: Float,
    )

    /**
     * The divider at [fillEnd], separating the wavy played stretch from
     * the flat remainder: [WAVY_DIVIDER_WIDTH_DP] wide, as tall as the
     * bar up to [WAVY_DIVIDER_MAX_HEIGHT_DP], vertically centred.
     */
    fun wavyDivider(
        fillEnd: Float,
        width: Float,
        height: Float,
        dividerWidth: Float,
        maxDividerHeight: Float,
    ): WavyDivider {
        val dividerHeight = minOf(height, maxDividerHeight).coerceAtLeast(0f)
        val centreX = fillEnd.coerceIn(
            dividerWidth / 2f,
            (width - dividerWidth / 2f).coerceAtLeast(dividerWidth / 2f),
        )
        return WavyDivider(
            centreX = centreX,
            left = centreX - dividerWidth / 2f,
            top = (height - dividerHeight) / 2f,
            width = dividerWidth,
            height = dividerHeight,
            cornerRadius = dividerWidth / 2f,
        )
    }

    /** Value as a 0..1 fraction of its range; a degenerate range reads as 0. */
    fun fraction(value: Float, start: Float, end: Float): Float =
        if (end > start) ((value - start) / (end - start)).coerceIn(0f, 1f) else 0f

    /**
     * Fraction of an explicit zero value, or null when zero is not strictly
     * inside the range (a zero at either end is an ordinary slider).
     */
    fun zeroFraction(zeroValue: Float?, start: Float, end: Float): Float? {
        if (zeroValue == null || end <= start) return null
        if (zeroValue <= start || zeroValue >= end) return null
        return (zeroValue - start) / (end - start)
    }

    fun trackStart(knobDiameter: Float): Float = knobDiameter / 2f

    fun trackEnd(width: Float, knobDiameter: Float): Float =
        (width - knobDiameter / 2f).coerceAtLeast(knobDiameter / 2f)

    /** Knob centre for [fraction]: radius + fraction * (width - diameter). */
    fun centre(width: Float, fraction: Float, knobDiameter: Float): Float {
        val radius = knobDiameter / 2f
        val travel = (width - knobDiameter).coerceAtLeast(0f)
        return radius + fraction.coerceIn(0f, 1f) * travel
    }

    /** Inverse of [centre]: the fraction under a touch at [x]. */
    fun fractionAt(width: Float, x: Float, knobDiameter: Float): Float {
        val travel = (width - knobDiameter).coerceAtLeast(1f)
        return ((x - knobDiameter / 2f) / travel).coerceIn(0f, 1f)
    }

    /** A fill span along the track; empty when start >= end. */
    data class FillSpan(val start: Float, val end: Float) {
        val isEmpty: Boolean get() = end <= start
        val width: Float get() = (end - start).coerceAtLeast(0f)
    }

    /**
     * Fill for [fraction]: track start to centre, or zero position to centre
     * when [zeroFraction] is given. Empty at the minimum and at zero.
     */
    fun fillSpan(
        width: Float,
        fraction: Float,
        knobDiameter: Float,
        zeroFraction: Float? = null,
    ): FillSpan {
        val centre = centre(width, fraction, knobDiameter)
        val anchor = if (zeroFraction != null) {
            centre(width, zeroFraction, knobDiameter)
        } else {
            trackStart(knobDiameter)
        }
        return FillSpan(minOf(anchor, centre), maxOf(anchor, centre))
    }
}
