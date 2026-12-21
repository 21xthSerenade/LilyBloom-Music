package com.lilybloom.music.lockscreen

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** How the cover fills the ambient screen. */
enum class AmbientArtworkStyle { FULL, BLUR }

/**
 * Everything about how the ambient player looks, in one value the
 * settings section edits and [AmbientActivity] reads live. Percent
 * fields are signed adjustments around the designed size: 0 is the
 * size ambient shipped with, the slider runs minus to plus either
 * side of it, and the drawn size is the base scaled by
 * `1 + percent / 100`.
 */
data class AmbientStyle(
    /** A built-in lyric face id, or [com.lilybloom.music.ui.fonts.ImportedFonts.CHOICE_IMPORTED]. */
    val fontChoice: String = DEFAULT_FONT_CHOICE,
    /** The imported TTF/OTF file, when [fontChoice] names one. */
    val fontImportedPath: String? = null,
    val lyricSizePercent: Int = 0,
    /** Lyric slots in the window; always odd, the sung line centred. */
    val lineCount: Int = 5,
    /** Word-by-word sweep where the provider timed the words. */
    val karaoke: Boolean = true,
    val artworkStyle: AmbientArtworkStyle = AmbientArtworkStyle.FULL,
    /** Blur strength adjustment, percent either side of the design. */
    val blurPercent: Int = 0,
    val showClock: Boolean = true,
    val clockSizePercent: Int = 0,
    val showDate: Boolean = true,
    val dateSizePercent: Int = 0,
    val showTranslateButton: Boolean = true,
    val showFavoriteButton: Boolean = true,
    val showShuffleButton: Boolean = true,
    val showRomanizationButton: Boolean = true,
    /** Base colour of the clock, title and lyric lines. */
    val textColorArgb: Int = Color.WHITE,
    /** Colour the karaoke sweep and the progress bar light up in. */
    val accentColorArgb: Int = Color.WHITE,
) {
    companion object {
        /**
         * The face ambient shipped with: the platform sans, medium at
         * the centre. Naming it as the default keeps the screen the
         * listener already approved until they pick another face.
         */
        const val DEFAULT_FONT_CHOICE = "sans-medium"

        const val MIN_PERCENT = -50
        const val MAX_PERCENT = 50

        /** Line counts on offer, smallest window first. */
        val LINE_COUNTS = listOf(1, 3, 5, 7)
    }

    /** A signed percent as the multiplier it applies to a base size. */
    fun scale(percent: Int): Float =
        1f + percent.coerceIn(MIN_PERCENT, MAX_PERCENT) / 100f

    fun sanitized(): AmbientStyle = copy(
        lyricSizePercent = lyricSizePercent.coerceIn(MIN_PERCENT, MAX_PERCENT),
        lineCount = LINE_COUNTS.minByOrNull { kotlin.math.abs(it - lineCount) } ?: 5,
        blurPercent = blurPercent.coerceIn(MIN_PERCENT, MAX_PERCENT),
        clockSizePercent = clockSizePercent.coerceIn(MIN_PERCENT, MAX_PERCENT),
        dateSizePercent = dateSizePercent.coerceIn(MIN_PERCENT, MAX_PERCENT),
    )
}

/**
 * The ambient lock-screen player's switch and style, in its own
 * preferences file the way the Dynamic Island keeps its own — nothing
 * here needs a permission, and switching it off only hides the entry
 * points (the widgets' ambient buttons) and stops [AmbientActivity]
 * from opening. Playback, the lock-screen media card and the widgets
 * are untouched either way: there is no gate on any of them. The
 * optional notification access for the icon row is separate, in
 * Settings.
 *
 * On by default: the player only ever appears when the listener asks
 * for it from a widget, so the switch is there to remove the button,
 * not to unlock the feature.
 */
object AmbientPreferences {

    private const val PREFS_NAME = "lilybloom_ambient"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_LYRIC_MODE = "lyric_mode"
    private const val KEY_TRANSLATE = "lyrics_translated"
    private const val KEY_ROMANIZE = "lyrics_romanized"

    private val _enabled = MutableStateFlow(true)

    /** Observed by a settings toggle; read directly by the widget. */
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _style = MutableStateFlow(AmbientStyle())

    /** Observed by the settings section; ambient re-reads on change. */
    val style: StateFlow<AmbientStyle> = _style.asStateFlow()

    fun isEnabled(context: Context): Boolean {
        val value = prefs(context).getBoolean(KEY_ENABLED, true)
        _enabled.value = value
        return value
    }

    fun setEnabled(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, value).apply()
        _enabled.value = value
    }

    /**
     * Which small line hangs under the ambient window's sung line —
     * none, romanized or translated, the original words always
     * standing — kept across openings and tracks, so the buttons
     * are set once rather than tapped on every lock. Translate and
     * romanization are separate toggles on the player row; one small
     * line hangs there at a time, so lighting one puts the other
     * out. The single cycling mode ambient shipped with migrates
     * into whichever toggle it named.
     */
    fun lyricMode(context: Context): AmbientLyricMode {
        val prefs = prefs(context)
        if (!prefs.contains(KEY_TRANSLATE) && !prefs.contains(KEY_ROMANIZE)) {
            return runCatching {
                AmbientLyricMode.valueOf(
                    prefs.getString(KEY_LYRIC_MODE, null)
                        ?: AmbientLyricMode.ORIGINAL.name,
                )
            }.getOrDefault(AmbientLyricMode.ORIGINAL)
        }
        return when {
            prefs.getBoolean(KEY_TRANSLATE, false) -> AmbientLyricMode.TRANSLATED
            prefs.getBoolean(KEY_ROMANIZE, false) -> AmbientLyricMode.ROMANIZED
            else -> AmbientLyricMode.ORIGINAL
        }
    }

    fun setLyricMode(context: Context, mode: AmbientLyricMode) {
        prefs(context).edit()
            .putBoolean(KEY_TRANSLATE, mode == AmbientLyricMode.TRANSLATED)
            .putBoolean(KEY_ROMANIZE, mode == AmbientLyricMode.ROMANIZED)
            .putString(KEY_LYRIC_MODE, mode.name)
            .apply()
    }

    /** The persisted style, refreshed into [style] for observers. */
    fun style(context: Context): AmbientStyle {
        val prefs = prefs(context)
        val fallback = AmbientStyle()
        val loaded = AmbientStyle(
            fontChoice = prefs.getString("style_font_choice", null)
                ?: fallback.fontChoice,
            fontImportedPath = prefs.getString("style_font_path", null),
            lyricSizePercent = prefs.getInt(
                "style_lyric_size_percent", fallback.lyricSizePercent,
            ),
            lineCount = prefs.getInt("style_line_count", fallback.lineCount),
            karaoke = prefs.getBoolean("style_karaoke", fallback.karaoke),
            artworkStyle = runCatching {
                AmbientArtworkStyle.valueOf(
                    prefs.getString("style_artwork", null)
                        ?: fallback.artworkStyle.name,
                )
            }.getOrDefault(fallback.artworkStyle),
            blurPercent = prefs.getInt("style_blur_percent", fallback.blurPercent),
            showClock = prefs.getBoolean("style_show_clock", fallback.showClock),
            clockSizePercent = prefs.getInt(
                "style_clock_size_percent", fallback.clockSizePercent,
            ),
            showDate = prefs.getBoolean("style_show_date", fallback.showDate),
            dateSizePercent = prefs.getInt(
                "style_date_size_percent", fallback.dateSizePercent,
            ),
            showTranslateButton = prefs.getBoolean(
                "style_show_translate", fallback.showTranslateButton,
            ),
            showFavoriteButton = prefs.getBoolean(
                "style_show_favorite", fallback.showFavoriteButton,
            ),
            showShuffleButton = prefs.getBoolean(
                "style_show_shuffle", fallback.showShuffleButton,
            ),
            showRomanizationButton = prefs.getBoolean(
                "style_show_romanization", fallback.showRomanizationButton,
            ),
            textColorArgb = prefs.getInt("style_text_color", fallback.textColorArgb),
            accentColorArgb = prefs.getInt(
                "style_accent_color", fallback.accentColorArgb,
            ),
        ).sanitized()
        _style.value = loaded
        return loaded
    }

    /** Persists [style] whole and publishes it to observers. */
    fun setStyle(context: Context, style: AmbientStyle) {
        val kept = style.sanitized()
        prefs(context).edit()
            .putString("style_font_choice", kept.fontChoice)
            .putString("style_font_path", kept.fontImportedPath)
            .putInt("style_lyric_size_percent", kept.lyricSizePercent)
            .putInt("style_line_count", kept.lineCount)
            .putBoolean("style_karaoke", kept.karaoke)
            .putString("style_artwork", kept.artworkStyle.name)
            .putInt("style_blur_percent", kept.blurPercent)
            .putBoolean("style_show_clock", kept.showClock)
            .putInt("style_clock_size_percent", kept.clockSizePercent)
            .putBoolean("style_show_date", kept.showDate)
            .putInt("style_date_size_percent", kept.dateSizePercent)
            .putBoolean("style_show_translate", kept.showTranslateButton)
            .putBoolean("style_show_favorite", kept.showFavoriteButton)
            .putBoolean("style_show_shuffle", kept.showShuffleButton)
            .putBoolean("style_show_romanization", kept.showRomanizationButton)
            .putInt("style_text_color", kept.textColorArgb)
            .putInt("style_accent_color", kept.accentColorArgb)
            .apply()
        _style.value = kept
    }

    /** One settings edit: transform the current style and persist it. */
    fun updateStyle(context: Context, transform: (AmbientStyle) -> AmbientStyle) {
        setStyle(context, transform(style(context)))
    }

    /** Watched by [AmbientLockWatcher] so toggling ambient re-arms it. */
    fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
