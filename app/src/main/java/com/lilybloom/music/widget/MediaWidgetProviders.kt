package com.lilybloom.music.widget

/** Grid spans, by the launcher's own arithmetic: a span of n cells is 70n - 30 dp. */
internal const val SQUARE_WIDTH_DP = 110

internal const val WIDE_WIDTH_DP = 250

internal const val FALLBACK_HEIGHT_DP = 110

internal const val LARGE_HEIGHT_DP = 250

/** Which of the five widget designs an instance draws. */
internal enum class WidgetVariant { LYRIC, SQUARE, WIDE, CIRCLE, VERTICAL }

/** The large lyric entry in the picker. */
class MediaWidgetLyric : MediaWidget() {
    override val variant = WidgetVariant.LYRIC
    override val fallbackWidthDp = WIDE_WIDTH_DP
    override val fallbackHeightDp = LARGE_HEIGHT_DP
}

/** The square artwork entry in the picker. */
class MediaWidgetSquare : MediaWidget() {
    override val variant = WidgetVariant.SQUARE
    override val fallbackWidthDp = SQUARE_WIDTH_DP
}

/** The wide artwork entry in the picker. */
class MediaWidgetWide : MediaWidget() {
    override val variant = WidgetVariant.WIDE
    override val fallbackWidthDp = WIDE_WIDTH_DP
}

/** The circular artwork entry in the picker. */
class MediaWidgetCircle : MediaWidget() {
    override val variant = WidgetVariant.CIRCLE
    override val fallbackWidthDp = SQUARE_WIDTH_DP
}

/** The tall artwork entry in the picker. */
class MediaWidgetVertical : MediaWidget() {
    override val variant = WidgetVariant.VERTICAL
    override val fallbackWidthDp = SQUARE_WIDTH_DP
    override val fallbackHeightDp = LARGE_HEIGHT_DP
}
