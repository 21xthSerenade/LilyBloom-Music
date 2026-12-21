package com.lilybloom.music.ui.watermark

import android.content.Context
import com.lilybloom.music.R
import kotlin.math.min

/**
 * Where the mandatory LilyBloom Music watermark pill stands in a finished
 * frame. The poster studio and the lyric video studio offer the same six
 * template positions, in this order, and share one persisted choice, so a
 * position picked in either studio is the position the other opens with.
 * There is deliberately no off choice and no gate: every position still
 * draws the mark, only its place in the frame changes.
 */
internal enum class WatermarkPosition {
    /** The settled default: centred at the foot of the frame. */
    BOTTOM_CENTER,
    TOP_CENTER,
    BOTTOM_LEFT,
    BOTTOM_RIGHT,
    TOP_LEFT,
    TOP_RIGHT,
}

/** This position's name in the studios' dropdowns. */
internal val WatermarkPosition.labelRes: Int
    get() = when (this) {
        WatermarkPosition.BOTTOM_CENTER -> R.string.watermark_position_bottom_center
        WatermarkPosition.TOP_CENTER -> R.string.watermark_position_top_center
        WatermarkPosition.BOTTOM_LEFT -> R.string.watermark_position_bottom_left
        WatermarkPosition.BOTTOM_RIGHT -> R.string.watermark_position_bottom_right
        WatermarkPosition.TOP_LEFT -> R.string.watermark_position_top_left
        WatermarkPosition.TOP_RIGHT -> R.string.watermark_position_top_right
    }

/**
 * The one watermark position both studios read and write. Stored by enum
 * name in its own preferences file; an absent or unknown value reads as
 * [WatermarkPosition.BOTTOM_CENTER], the place the mark has always sat,
 * so an install that never opens the dropdown exports exactly as before.
 */
internal object WatermarkPreference {

    private const val PREFS_NAME = "watermark"
    private const val KEY_POSITION = "position"

    fun read(context: Context): WatermarkPosition {
        val stored = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_POSITION, null)
        return WatermarkPosition.entries.firstOrNull { it.name == stored }
            ?: WatermarkPosition.BOTTOM_CENTER
    }

    fun write(context: Context, position: WatermarkPosition) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_POSITION, position.name)
            .apply()
    }
}

/**
 * The pill's top-left corner for [position] in a [frameWidth] by
 * [frameHeight] frame, as a left/top pair.
 *
 * [bottomCenterBottom] is the caller's own settled pill bottom for the
 * default, so [WatermarkPosition.BOTTOM_CENTER] lands pixel for pixel
 * where each studio has always drawn it (the lyric video's full card
 * keeps its pill inside the card that way). Every other position is
 * placed against the frame itself with a safe margin of 3.5% of the
 * frame's short side on the side it hugs: the same inset in 9:16, 1:1,
 * 4:5 and 16:9, since the short side is what the pill's size already
 * follows, and always inside the canvas even once the pill's soft
 * shadow is counted. The result is clamped into the frame, so a pill
 * wider than the frame can never be pushed off an edge.
 *
 * One function for the poster renderer and the lyric video painter, at
 * preview size and export size alike, so the two studios and the two
 * sizes can never disagree about where the mark stands.
 */
internal fun watermarkPillOrigin(
    frameWidth: Float,
    frameHeight: Float,
    pillWidth: Float,
    pillHeight: Float,
    position: WatermarkPosition,
    bottomCenterBottom: Float,
): Pair<Float, Float> {
    val margin = min(frameWidth, frameHeight) * 0.035f
    val left = when (position) {
        WatermarkPosition.BOTTOM_CENTER,
        WatermarkPosition.TOP_CENTER,
        -> (frameWidth - pillWidth) / 2f
        WatermarkPosition.BOTTOM_LEFT,
        WatermarkPosition.TOP_LEFT,
        -> margin
        WatermarkPosition.BOTTOM_RIGHT,
        WatermarkPosition.TOP_RIGHT,
        -> frameWidth - margin - pillWidth
    }
    val top = when (position) {
        WatermarkPosition.BOTTOM_CENTER -> bottomCenterBottom - pillHeight
        WatermarkPosition.TOP_CENTER,
        WatermarkPosition.TOP_LEFT,
        WatermarkPosition.TOP_RIGHT,
        -> margin
        WatermarkPosition.BOTTOM_LEFT,
        WatermarkPosition.BOTTOM_RIGHT,
        -> frameHeight - margin - pillHeight
    }
    return left.coerceIn(0f, (frameWidth - pillWidth).coerceAtLeast(0f)) to
        top.coerceIn(0f, (frameHeight - pillHeight).coerceAtLeast(0f))
}
