package com.lilybloom.music.ui.performance

import android.os.Build
import android.view.Display
import kotlin.math.abs
import kotlin.math.roundToInt

private const val MIN_PERFORMANCE_REFRESH_RATE = 50
private const val MAX_REASONABLE_REFRESH_RATE = 240

/** One display mode as reported by the panel, kept Android-free so the resolution logic below is unit-testable. */
internal data class PerformanceDisplayMode(
    val modeId: Int,
    val physicalWidth: Int,
    val physicalHeight: Int,
    val refreshRateHz: Float,
    val alternativeRefreshRatesHz: List<Float> = emptyList(),
) {
    /** Every rate this mode can run at, primary first, duplicates removed. */
    val ratesHz: List<Float>
        get() = (listOf(refreshRateHz) + alternativeRefreshRatesHz)
            .filter { it.roundToInt() in MIN_PERFORMANCE_REFRESH_RATE..MAX_REASONABLE_REFRESH_RATE }
            .distinctBy { it.roundToInt() }
}

/** A concrete mode plus the exact rate to request inside it. */
internal data class ResolvedPerformanceDisplayMode(
    val modeId: Int,
    val refreshRateHz: Float,
    val alternativeRate: Boolean = false,
) {
    val refreshRateLabel: Int get() = refreshRateHz.roundToInt()
}

private data class RateCandidate(
    val mode: PerformanceDisplayMode,
    val rateHz: Float,
)

/** Modes the refresh-rate setting may pick from. */
private fun candidateModes(
    modes: List<PerformanceDisplayMode>,
    currentModeId: Int?,
): List<PerformanceDisplayMode> {
    val current = modes.firstOrNull { it.modeId == currentModeId } ?: return modes
    return modes.filter {
        it.physicalWidth == current.physicalWidth &&
            it.physicalHeight == current.physicalHeight
    }
}

/** Rates selectable at the current resolution, normalized for UI labels. */
internal fun supportedPerformanceRefreshRates(
    modes: List<PerformanceDisplayMode>,
    currentModeId: Int?,
): List<Int> = candidateModes(modes, currentModeId)
    .flatMap { it.ratesHz }
    .map { it.roundToInt() }
    .distinct()
    .sorted()

/** Maps a saved preference to a concrete display mode. */
internal fun resolvePerformanceDisplayMode(
    modes: List<PerformanceDisplayMode>,
    currentModeId: Int?,
    preferredRateHz: Int,
): ResolvedPerformanceDisplayMode? {
    val candidates = candidateModes(modes, currentModeId)
        .flatMap { mode -> mode.ratesHz.map { RateCandidate(mode, it) } }
    val best = candidates.minWithOrNull(
        compareBy<RateCandidate> { abs(it.rateHz.roundToInt() - preferredRateHz) }
            .thenBy { it.rateHz.roundToInt() }
            .thenBy { if (it.mode.modeId == currentModeId) 0 else 1 }
            .thenByDescending { it.mode.physicalWidth.toLong() * it.mode.physicalHeight }
            .thenBy { it.mode.modeId },
    ) ?: return null
    return ResolvedPerformanceDisplayMode(
        modeId = best.mode.modeId,
        refreshRateHz = best.rateHz,
        alternativeRate = best.rateHz.roundToInt() != best.mode.refreshRateHz.roundToInt(),
    )
}

private fun Display?.performanceDisplayModes(): List<PerformanceDisplayMode> =
    this?.supportedModes?.map { mode ->
        PerformanceDisplayMode(
            modeId = mode.modeId,
            physicalWidth = mode.physicalWidth,
            physicalHeight = mode.physicalHeight,
            refreshRateHz = mode.refreshRate,
            alternativeRefreshRatesHz =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    mode.alternativeRefreshRates.toList()
                } else {
                    emptyList()
                },
        )
    } ?: emptyList()

/** Refresh rates the current display can select without changing resolution. */
fun Display?.supportedPerformanceRefreshRates(): List<Int> {
    val rates = supportedPerformanceRefreshRates(
        performanceDisplayModes(),
        this?.mode?.modeId,
    )
    if (rates.isNotEmpty()) return rates
    val fallback = this?.refreshRate?.roundToInt()
        ?.coerceAtLeast(MIN_PERFORMANCE_REFRESH_RATE) ?: 60
    return listOf(fallback)
}

/** The display mode to request for [preferred], or null when this display reports no usable mode at its current resolution. */
internal fun Display?.resolvePerformanceDisplayMode(
    preferred: Int,
): ResolvedPerformanceDisplayMode? = resolvePerformanceDisplayMode(
    performanceDisplayModes(),
    this?.mode?.modeId,
    preferred,
)

/** Maps a saved preference to a real rate, including one restored on another phone. */
fun Display?.resolvePerformanceRefreshRate(preferred: Int): Int =
    resolvePerformanceDisplayMode(preferred)?.refreshRateLabel
        ?: supportedPerformanceRefreshRates().minBy { abs(it - preferred) }
