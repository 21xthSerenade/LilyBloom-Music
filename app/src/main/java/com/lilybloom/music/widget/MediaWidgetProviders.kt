package com.lilybloom.music.widget

/** Grid spans, by the launcher's own arithmetic: a span of n cells is 70n − 30 dp. */
internal const val SQUARE_WIDTH_DP = 110

internal const val WIDE_WIDTH_DP = 250

internal const val FALLBACK_HEIGHT_DP = 110

internal const val LARGE_HEIGHT_DP = 250

/** The 2×2 entry in the picker. */
class MediaWidgetSquare : MediaWidget() {
    override val fallbackWidthDp = SQUARE_WIDTH_DP
}

/** The 4×2 entry in the picker. */
class MediaWidgetWide : MediaWidget() {
    override val fallbackWidthDp = WIDE_WIDTH_DP
}

/** The 4×4 entry in the picker. */
class MediaWidgetLarge : MediaWidget() {
    override val fallbackWidthDp = WIDE_WIDTH_DP
    override val fallbackHeightDp = LARGE_HEIGHT_DP
}
