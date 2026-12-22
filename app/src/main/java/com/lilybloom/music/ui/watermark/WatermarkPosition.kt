package com.lilybloom.music.ui.watermark

import android.content.Context
import com.lilybloom.music.R
import kotlin.math.min

/** Where the mandatory LilyBloom Music watermark pill stands in a finished frame. */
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

/** The one watermark position both studios read and write. Stored by enum name in its own
 * preferences file; an absent or unknown value reads as [WatermarkPosition.BOTTOM_CENTER], the
 * place the mark has always sat. */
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

/** The pill's top-left corner for [position] in a [frameWidth] by [frameHeight] frame, as a
 * left/top pair. */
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
