package com.lilybloom.music.island

import kotlin.math.abs

/** Where the open card settles, in window px from the screen's top. */
internal fun expandedCardTopPx(
    statusBarPx: Int,
    shadeTouchBottomPx: Int,
    cutoutBottomPx: Int,
    gapPx: Int,
    minGapPx: Int,
    offsetPx: Int,
): Int {
    val statusBarBottomPx = maxOf(statusBarPx, shadeTouchBottomPx, cutoutBottomPx)
    return maxOf(statusBarBottomPx + gapPx + offsetPx, statusBarBottomPx + minGapPx)
}

/** Morph length: 350ms open, 300ms close, scaled by travel and system scale. */
internal fun islandMorphDurationMs(
    from: Float,
    target: Float,
    systemScale: Float,
): Float {
    val baseMs = if (target > from) 350f else 300f
    return baseMs * abs(target - from).coerceIn(0f, 1f) *
        systemScale.coerceAtLeast(0f)
}

/** Cubic-bezier (0.32, 0.72, 0, 1): monotonic, no overshoot. */
internal fun islandMorphEasing(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    if (x == 0f || x == 1f) return x
    var low = 0f
    var high = 1f
    repeat(24) {
        val mid = (low + high) / 2f
        val curveX = 3f * (1f - mid) * (1f - mid) * mid * 0.32f + mid * mid * mid
        if (curveX < x) low = mid else high = mid
    }
    val u = (low + high) / 2f
    return 3f * (1f - u) * (1f - u) * u * 0.72f +
        3f * (1f - u) * u * u + u * u * u
}
