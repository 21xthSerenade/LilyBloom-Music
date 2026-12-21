package com.lilybloom.music.floating

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What fills the floating popup behind its words. */
enum class FloatingBackground {
    /** Pure AMOLED black, the resting look in light and dark mode alike. */
    AMOLED,

    /** A deepened wash of the playing artwork's own dominant colour. */
    AUTOMATIC_ARTWORK,

    /** The playing artwork itself, blurred and darkened under the words. */
    ARTWORK_BLUR,

    /** One of [FloatingStyle.PRESETS]. */
    PRESET,

    /** The listener's own colour, picked with sliders. */
    CUSTOM,
}

/**
 * Everything about how the floating lyrics look and behave, in one value
 * the in-popup settings and the Settings sub-page both edit and the
 * overlay engine reads live. Positions are fractions of the usable
 * screen (0 at the left or top edge, 1 at the right or bottom), so a
 * place chosen in portrait still means the same corner after a rotation
 * or on a different display. The bubble and the popup remember their
 * places separately: expanding never moves the bubble, and folding
 * never moves the popup.
 */
data class FloatingStyle(
    /** Popup width in dp; the widen toggle in settings flips the ends. */
    val widthDp: Int = DEFAULT_WIDTH_DP,
    /**
     * Popup height in dp, set by dragging the corner handle. Zero
     * keeps the resting behaviour: the card wraps its content, so a
     * listener who never resizes sees exactly the shipped card.
     */
    val heightDp: Int = 0,
    val background: FloatingBackground = FloatingBackground.AMOLED,
    /** The chosen preset's colour, when [background] is PRESET. */
    val presetColorArgb: Int = PRESETS.first(),
    /** The listener's own colour, when [background] is CUSTOM. */
    val customColorArgb: Int = 0xFF1C1E24.toInt(),
    /** Popup opacity, percent. The bubble always stays fully opaque. */
    val opacityPercent: Int = 100,
    /** Artwork blur strength, percent, for ARTWORK_BLUR. */
    val blurPercent: Int = 60,
    /**
     * Touches pass straight through the open popup to the app beneath.
     * The bubble stays touchable, so the way back is always in reach:
     * tap it to fold, or long-press it to unlock in place.
     */
    val lockTouchThrough: Boolean = false,
    /** The bubble and popup step aside while playback is paused. */
    val hideWhenPaused: Boolean = false,
    /** Bubble centre as a fraction of the screen, remembered on drop. */
    val bubbleXFraction: Float = 0.92f,
    val bubbleYFraction: Float = 0.42f,
    /** Popup centre as a fraction of the screen, remembered on drop. */
    val popupXFraction: Float = 0.5f,
    val popupYFraction: Float = 0.38f,
) {
    fun sanitized(): FloatingStyle = copy(
        widthDp = widthDp.coerceIn(MIN_WIDTH_DP, MAX_WIDTH_DP),
        heightDp = if (heightDp <= 0) {
            0
        } else {
            heightDp.coerceIn(MIN_HEIGHT_DP, MAX_HEIGHT_DP)
        },
        opacityPercent = opacityPercent.coerceIn(MIN_OPACITY_PERCENT, 100),
        blurPercent = blurPercent.coerceIn(0, 100),
        bubbleXFraction = bubbleXFraction.coerceIn(0f, 1f),
        bubbleYFraction = bubbleYFraction.coerceIn(0f, 1f),
        popupXFraction = popupXFraction.coerceIn(0f, 1f),
        popupYFraction = popupYFraction.coerceIn(0f, 1f),
    )

    companion object {
        const val MIN_WIDTH_DP = 260
        const val MAX_WIDTH_DP = 440
        const val DEFAULT_WIDTH_DP = 340
        // The smallest explicit card that holds the resting
        // three lines whole at the shipped type sizes, sung line
        // 24sp in its 64dp row and context 18sp in 26dp rows,
        // conversion row included: chrome about 197, the sung
        // row 64, two context rows 52 and the conversion pair 36
        // come to 349, rounded up. Below this the rows the card
        // promises would be clipped by its own foot.
        const val MIN_HEIGHT_DP = 372
        const val MAX_HEIGHT_DP = 760
        const val MIN_OPACITY_PERCENT = 35

        /**
         * The background presets, deep enough for white words in either
         * theme, in the order both settings surfaces offer them.
         */
        val PRESETS: List<Int> = listOf(
            0xFF0B3B34.toInt(), // Lily
            0xFF2A1B4D.toInt(), // Violet
            0xFF4A1028.toInt(), // Rose
            0xFF3D2A08.toInt(), // Amber
            0xFF0A1128.toInt(), // Midnight
            0xFF063B4D.toInt(), // Ocean
            0xFF142E1B.toInt(), // Forest
            0xFF4A1E0B.toInt(), // Sunset
            0xFF350B4D.toInt(), // Grape
            0xFF334155.toInt(), // Slate
            0xFF4C0519.toInt(), // Crimson
            0xFF042F2E.toInt(), // Teal
        )
    }
}

/**
 * The floating lyrics switch and style, in their own preferences file
 * the way the Dynamic Island and Ambient keep theirs. Off by default:
 * the bubble only ever appears when the listener asks for it, and
 * switching it off, from Settings, the player menu, the island card, a
 * widget or the drag-to-dismiss target, only removes the overlay.
 * Playback, the island, ambient and the widgets are untouched either
 * way; nothing in the app is gated on this or on the draw-over-apps
 * permission it needs.
 *
 * The lyric conversion choice is deliberately not kept here: floating
 * lyrics share the ambient player's persisted mode
 * ([com.lilybloom.music.lockscreen.AmbientPreferences.lyricMode]), so
 * translate and romanization lit in one place are lit in the other.
 */
object FloatingLyricsPreferences {

    private const val PREFS_NAME = "lilybloom_floating_lyrics"
    private const val KEY_ENABLED = "enabled"

    private val _enabled = MutableStateFlow(false)

    /** Observed by every entry point; read directly by the widgets. */
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _style = MutableStateFlow(FloatingStyle())

    /** Observed by the overlay engine and both settings surfaces. */
    val style: StateFlow<FloatingStyle> = _style.asStateFlow()

    fun isEnabled(context: Context): Boolean {
        val value = prefs(context).getBoolean(KEY_ENABLED, false)
        _enabled.value = value
        return value
    }

    fun setEnabled(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, value).apply()
        _enabled.value = value
    }

    /** The persisted style, refreshed into [style] for observers. */
    fun style(context: Context): FloatingStyle {
        val prefs = prefs(context)
        val fallback = FloatingStyle()
        val loaded = FloatingStyle(
            widthDp = prefs.getInt("style_width_dp", fallback.widthDp),
            heightDp = prefs.getInt("style_height_dp", fallback.heightDp),
            background = runCatching {
                FloatingBackground.valueOf(
                    prefs.getString("style_background", null)
                        ?: fallback.background.name,
                )
            }.getOrDefault(fallback.background),
            presetColorArgb = prefs.getInt(
                "style_preset_color", fallback.presetColorArgb,
            ),
            customColorArgb = prefs.getInt(
                "style_custom_color", fallback.customColorArgb,
            ),
            opacityPercent = prefs.getInt(
                "style_opacity_percent", fallback.opacityPercent,
            ),
            blurPercent = prefs.getInt("style_blur_percent", fallback.blurPercent),
            lockTouchThrough = prefs.getBoolean(
                "style_lock_touch_through", fallback.lockTouchThrough,
            ),
            hideWhenPaused = prefs.getBoolean(
                "style_hide_when_paused", fallback.hideWhenPaused,
            ),
            bubbleXFraction = prefs.getFloat(
                "style_bubble_x", fallback.bubbleXFraction,
            ),
            bubbleYFraction = prefs.getFloat(
                "style_bubble_y", fallback.bubbleYFraction,
            ),
            popupXFraction = prefs.getFloat(
                "style_popup_x", fallback.popupXFraction,
            ),
            popupYFraction = prefs.getFloat(
                "style_popup_y", fallback.popupYFraction,
            ),
        ).sanitized()
        _style.value = loaded
        return loaded
    }

    /** Persists [style] whole and publishes it to observers. */
    fun setStyle(context: Context, style: FloatingStyle) {
        val kept = style.sanitized()
        prefs(context).edit()
            .putInt("style_width_dp", kept.widthDp)
            .putInt("style_height_dp", kept.heightDp)
            .putString("style_background", kept.background.name)
            .putInt("style_preset_color", kept.presetColorArgb)
            .putInt("style_custom_color", kept.customColorArgb)
            .putInt("style_opacity_percent", kept.opacityPercent)
            .putInt("style_blur_percent", kept.blurPercent)
            .putBoolean("style_lock_touch_through", kept.lockTouchThrough)
            .putBoolean("style_hide_when_paused", kept.hideWhenPaused)
            .putFloat("style_bubble_x", kept.bubbleXFraction)
            .putFloat("style_bubble_y", kept.bubbleYFraction)
            .putFloat("style_popup_x", kept.popupXFraction)
            .putFloat("style_popup_y", kept.popupYFraction)
            .apply()
        _style.value = kept
    }

    /** One settings edit: transform the current style and persist it. */
    fun updateStyle(context: Context, transform: (FloatingStyle) -> FloatingStyle) {
        setStyle(context, transform(style(context)))
    }

    /** Back to the shipped look, keeping the remembered places. */
    fun resetStyle(context: Context) {
        val current = style(context)
        setStyle(
            context,
            FloatingStyle(
                bubbleXFraction = current.bubbleXFraction,
                bubbleYFraction = current.bubbleYFraction,
                popupXFraction = current.popupXFraction,
                popupYFraction = current.popupYFraction,
            ),
        )
    }

    fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Whether words on [backgroundArgb] read better white or near-black. */
    internal fun isLight(backgroundArgb: Int): Boolean {
        val red = Color.red(backgroundArgb) / 255f
        val green = Color.green(backgroundArgb) / 255f
        val blue = Color.blue(backgroundArgb) / 255f
        return 0.2126f * red + 0.7152f * green + 0.0722f * blue > 0.62f
    }
}
