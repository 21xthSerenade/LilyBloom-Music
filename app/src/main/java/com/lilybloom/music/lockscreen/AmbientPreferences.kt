package com.lilybloom.music.lockscreen

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** How the cover fills the ambient screen. Kept in step with [AmbientBackgroundStyle]. */
enum class AmbientArtworkStyle { FULL, BLUR }

/** What sits behind the ambient player. */
enum class AmbientBackgroundStyle { ARTWORK, BLUR, DIM, MONO, GRADIENT, SOLID, CARD }

/** The clock's character: plain, stacked, outlined, mono, rounded or minimal. */
enum class AmbientClockStyle { CLASSIC, STACKED, OUTLINE, MONO, ROUNDED, MINIMAL }

/** Horizontal placement of the clock block or the lyric window. */
enum class AmbientAlign { START, CENTER, END }

/** Clock stroke weight, lightest first. */
enum class AmbientClockWeight(val weight: Int) {
    LIGHT(300), REGULAR(400), MEDIUM(500), BOLD(700), BLACK(900)
}

/** Hour cycle: follow the phone, or pin it. */
enum class AmbientClockFormat { AUTO, H24, H12 }

/** How much of the date the line under (or over) the clock spells out. */
enum class AmbientDateStyle { FULL, SHORT, NUMERIC, WEEKDAY }

/** Treatment on the clock, title and lyric text. */
enum class AmbientTextEffect { NONE, SHADOW, GLOW }

/** How the lyric window moves when the sung line changes. */
enum class AmbientMotionStyle { ROLL, FADE, SLIDE, SCALE, NONE }

/** How ambient arrives when it opens. */
enum class AmbientEntranceStyle { NONE, FADE, RISE }

/** The shape behind the transport glyphs. */
enum class AmbientTransportStyle { CIRCLE, GLASS, PLAIN, SQUARE, PILL }

/** The progress track's build. */
enum class AmbientProgressStyle { BAR, THIN, THICK, HIDDEN }

/** How much work ambient may spend on motion and blur. */
enum class AmbientPerformanceMode { QUALITY, BALANCED, SAVER }

/** Everything about how the ambient player looks. */
data class AmbientStyle(
    /** The template this look came from; manual edits turn it custom. */
    val templateId: String = AmbientTemplates.CUSTOM_ID,
    /** A built-in lyric face id, or the imported face. */
    val fontChoice: String = DEFAULT_FONT_CHOICE,
    /** The imported TTF/OTF file, when [fontChoice] names one. */
    val fontImportedPath: String? = null,
    /** A built-in face id for the clock. */
    val clockFontChoice: String = DEFAULT_CLOCK_FONT_CHOICE,
    val lyricSizePercent: Int = 0,
    /** Lyric slots in the window; always odd, the sung line centred. */
    val lineCount: Int = 5,
    /** Extra air between lyric slots, percent either side of the design. */
    val lyricLineSpacingPercent: Int = 0,
    /** Letter spacing adjustment, percent either side of the design. */
    val letterSpacingPercent: Int = 0,
    val lyricBold: Boolean = false,
    val uppercaseLyrics: Boolean = false,
    val lyricAlign: AmbientAlign = AmbientAlign.CENTER,
    /** Word-by-word sweep where the provider timed the words. */
    val karaoke: Boolean = true,
    /** Blurs the lines around the sung one (Android 12 and up). */
    val unfocusedLyricBlur: Boolean = false,
    val artworkStyle: AmbientArtworkStyle = AmbientArtworkStyle.FULL,
    val backgroundStyle: AmbientBackgroundStyle = AmbientBackgroundStyle.ARTWORK,
    /** Blur strength adjustment, percent either side of the design. */
    val blurPercent: Int = 0,
    /** Gradient preset id for [AmbientBackgroundStyle.GRADIENT]. */
    val gradientId: String = AmbientGradients.DEFAULT_ID,
    /** The solid backdrop colour, also the card's surround. */
    val backgroundColorArgb: Int = Color.BLACK,
    /** Dark overlay strength adjustment, percent either side of the design. */
    val scrimPercent: Int = 0,
    val vignette: Boolean = false,
    /** Slow drift of the artwork while ambient is up. */
    val kenBurns: Boolean = false,
    val showClock: Boolean = true,
    val clockStyle: AmbientClockStyle = AmbientClockStyle.CLASSIC,
    val clockAlign: AmbientAlign = AmbientAlign.CENTER,
    val clockWeight: AmbientClockWeight = AmbientClockWeight.LIGHT,
    val clockFormat: AmbientClockFormat = AmbientClockFormat.AUTO,
    val showSeconds: Boolean = false,
    val showAmPm: Boolean = false,
    val clockSizePercent: Int = 0,
    val showDate: Boolean = true,
    val dateStyle: AmbientDateStyle = AmbientDateStyle.FULL,
    val dateAboveClock: Boolean = false,
    val dateSizePercent: Int = 0,
    val showBattery: Boolean = false,
    /** Translucent panels behind the clock, lyrics and transport. */
    val glassEnabled: Boolean = false,
    /** Panel opacity adjustment, percent either side of the design. */
    val glassOpacityPercent: Int = 0,
    /** Panel corner adjustment, percent either side of the design. */
    val glassCornerPercent: Int = 0,
    val textEffect: AmbientTextEffect = AmbientTextEffect.SHADOW,
    val motionStyle: AmbientMotionStyle = AmbientMotionStyle.ROLL,
    /** Line-change pace adjustment, percent either side of the design. */
    val motionSpeedPercent: Int = 0,
    val entranceStyle: AmbientEntranceStyle = AmbientEntranceStyle.NONE,
    val transportStyle: AmbientTransportStyle = AmbientTransportStyle.CIRCLE,
    val progressStyle: AmbientProgressStyle = AmbientProgressStyle.BAR,
    val showProgress: Boolean = true,
    val showTitle: Boolean = true,
    val showArtist: Boolean = true,
    val showNotifications: Boolean = true,
    val showCloseButton: Boolean = true,
    /** Side padding adjustment, percent either side of the design. */
    val edgePaddingPercent: Int = 0,
    /** Window brightness while ambient is up, 5 to 100. */
    val brightnessPercent: Int = DEFAULT_BRIGHTNESS_PERCENT,
    val showTranslateButton: Boolean = true,
    val showFavoriteButton: Boolean = true,
    val showShuffleButton: Boolean = true,
    val showRomanizationButton: Boolean = true,
    /** Base colour of the title and lyric lines. */
    val textColorArgb: Int = Color.WHITE,
    /** Colour the karaoke sweep and the progress bar light up in. */
    val accentColorArgb: Int = Color.WHITE,
    /** Clock colour; zero follows [textColorArgb]. */
    val clockColorArgb: Int = 0,
    /** Long-press on empty area opens the full-screen customizer. */
    val longPressCustomize: Boolean = true,
    /** Double tap hands the phone back to the keyguard. */
    val doubleTapToKeyguard: Boolean = true,
    val haptics: Boolean = true,
    val performanceMode: AmbientPerformanceMode = AmbientPerformanceMode.BALANCED,
) {
    companion object {
        /** The face ambient shipped with: the platform sans, medium at the centre. */
        const val DEFAULT_FONT_CHOICE = "sans-medium"

        /** The clock face ambient shipped with. */
        const val DEFAULT_CLOCK_FONT_CHOICE = "sans-light"

        const val MIN_PERCENT = -50
        const val MAX_PERCENT = 50

        const val MIN_BRIGHTNESS_PERCENT = 5
        const val MAX_BRIGHTNESS_PERCENT = 100
        const val DEFAULT_BRIGHTNESS_PERCENT = 20

        /** Line counts on offer, smallest window first. */
        val LINE_COUNTS = listOf(1, 3, 5, 7)
    }

    /** A signed percent as the multiplier it applies to a base size. */
    fun scale(percent: Int): Float =
        1f + percent.coerceIn(MIN_PERCENT, MAX_PERCENT) / 100f

    /** The clock's colour, resolved against the text colour. */
    fun resolvedClockColorArgb(): Int =
        if (clockColorArgb == 0) textColorArgb else clockColorArgb

    /** Whether motion and blur extras may run at all. */
    fun extrasAllowed(): Boolean = performanceMode != AmbientPerformanceMode.SAVER

    fun sanitized(): AmbientStyle = copy(
        templateId = AmbientTemplates.byId(templateId)?.id
            ?: AmbientTemplates.CUSTOM_ID,
        lyricSizePercent = lyricSizePercent.coerceIn(MIN_PERCENT, MAX_PERCENT),
        lineCount = LINE_COUNTS.minByOrNull { kotlin.math.abs(it - lineCount) } ?: 5,
        lyricLineSpacingPercent =
            lyricLineSpacingPercent.coerceIn(MIN_PERCENT, MAX_PERCENT),
        letterSpacingPercent =
            letterSpacingPercent.coerceIn(MIN_PERCENT, MAX_PERCENT),
        blurPercent = blurPercent.coerceIn(MIN_PERCENT, MAX_PERCENT),
        gradientId = AmbientGradients.byId(gradientId)?.id
            ?: AmbientGradients.DEFAULT_ID,
        scrimPercent = scrimPercent.coerceIn(MIN_PERCENT, MAX_PERCENT),
        clockSizePercent = clockSizePercent.coerceIn(MIN_PERCENT, MAX_PERCENT),
        dateSizePercent = dateSizePercent.coerceIn(MIN_PERCENT, MAX_PERCENT),
        glassOpacityPercent =
            glassOpacityPercent.coerceIn(MIN_PERCENT, MAX_PERCENT),
        glassCornerPercent =
            glassCornerPercent.coerceIn(MIN_PERCENT, MAX_PERCENT),
        motionSpeedPercent =
            motionSpeedPercent.coerceIn(MIN_PERCENT, MAX_PERCENT),
        edgePaddingPercent =
            edgePaddingPercent.coerceIn(MIN_PERCENT, MAX_PERCENT),
        brightnessPercent = brightnessPercent.coerceIn(
            MIN_BRIGHTNESS_PERCENT, MAX_BRIGHTNESS_PERCENT,
        ),
        artworkStyle = if (backgroundStyle == AmbientBackgroundStyle.BLUR) {
            AmbientArtworkStyle.BLUR
        } else {
            AmbientArtworkStyle.FULL
        },
    )
}

/** The ambient lock-screen player's switch and style. */
object AmbientPreferences {

    private const val PREFS_NAME = "lilybloom_ambient"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_LYRIC_MODE = "lyric_mode"
    private const val KEY_TRANSLATE = "lyrics_translated"
    private const val KEY_ROMANIZE = "lyrics_romanized"
    private const val KEY_HINT_SHOWN = "customize_hint_shown"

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

    /** Which small line hangs under the ambient window's sung line. */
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

    /** How many times the gesture hint has been shown; capped by the caller. */
    fun hintShownCount(context: Context): Int =
        prefs(context).getInt(KEY_HINT_SHOWN, 0)

    fun markHintShown(context: Context) {
        prefs(context).edit()
            .putInt(KEY_HINT_SHOWN, hintShownCount(context) + 1)
            .apply()
    }

    /** The persisted style, refreshed into [style] for observers. */
    fun style(context: Context): AmbientStyle {
        val prefs = prefs(context)
        val fallback = AmbientStyle()
        val legacyArtwork = enumOr(
            prefs.getString("style_artwork", null), fallback.artworkStyle,
        )
        val loaded = AmbientStyle(
            templateId = prefs.getString("style_template", null)
                ?: fallback.templateId,
            fontChoice = prefs.getString("style_font_choice", null)
                ?: fallback.fontChoice,
            fontImportedPath = prefs.getString("style_font_path", null),
            clockFontChoice = prefs.getString("style_clock_font_choice", null)
                ?: fallback.clockFontChoice,
            lyricSizePercent = prefs.getInt(
                "style_lyric_size_percent", fallback.lyricSizePercent,
            ),
            lineCount = prefs.getInt("style_line_count", fallback.lineCount),
            lyricLineSpacingPercent = prefs.getInt(
                "style_lyric_line_spacing", fallback.lyricLineSpacingPercent,
            ),
            letterSpacingPercent = prefs.getInt(
                "style_letter_spacing", fallback.letterSpacingPercent,
            ),
            lyricBold = prefs.getBoolean("style_lyric_bold", fallback.lyricBold),
            uppercaseLyrics = prefs.getBoolean(
                "style_uppercase_lyrics", fallback.uppercaseLyrics,
            ),
            lyricAlign = enumOr(
                prefs.getString("style_lyric_align", null), fallback.lyricAlign,
            ),
            karaoke = prefs.getBoolean("style_karaoke", fallback.karaoke),
            unfocusedLyricBlur = prefs.getBoolean(
                "style_unfocused_blur", fallback.unfocusedLyricBlur,
            ),
            artworkStyle = legacyArtwork,
            backgroundStyle = enumOr(
                prefs.getString("style_background", null),
                if (legacyArtwork == AmbientArtworkStyle.BLUR) {
                    AmbientBackgroundStyle.BLUR
                } else {
                    AmbientBackgroundStyle.ARTWORK
                },
            ),
            blurPercent = prefs.getInt("style_blur_percent", fallback.blurPercent),
            gradientId = prefs.getString("style_gradient", null)
                ?: fallback.gradientId,
            backgroundColorArgb = prefs.getInt(
                "style_background_color", fallback.backgroundColorArgb,
            ),
            scrimPercent = prefs.getInt(
                "style_scrim_percent", fallback.scrimPercent,
            ),
            vignette = prefs.getBoolean("style_vignette", fallback.vignette),
            kenBurns = prefs.getBoolean("style_ken_burns", fallback.kenBurns),
            showClock = prefs.getBoolean("style_show_clock", fallback.showClock),
            clockStyle = enumOr(
                prefs.getString("style_clock_style", null), fallback.clockStyle,
            ),
            clockAlign = enumOr(
                prefs.getString("style_clock_align", null), fallback.clockAlign,
            ),
            clockWeight = enumOr(
                prefs.getString("style_clock_weight", null), fallback.clockWeight,
            ),
            clockFormat = enumOr(
                prefs.getString("style_clock_format", null), fallback.clockFormat,
            ),
            showSeconds = prefs.getBoolean(
                "style_show_seconds", fallback.showSeconds,
            ),
            showAmPm = prefs.getBoolean("style_show_ampm", fallback.showAmPm),
            clockSizePercent = prefs.getInt(
                "style_clock_size_percent", fallback.clockSizePercent,
            ),
            showDate = prefs.getBoolean("style_show_date", fallback.showDate),
            dateStyle = enumOr(
                prefs.getString("style_date_style", null), fallback.dateStyle,
            ),
            dateAboveClock = prefs.getBoolean(
                "style_date_above_clock", fallback.dateAboveClock,
            ),
            dateSizePercent = prefs.getInt(
                "style_date_size_percent", fallback.dateSizePercent,
            ),
            showBattery = prefs.getBoolean(
                "style_show_battery", fallback.showBattery,
            ),
            glassEnabled = prefs.getBoolean(
                "style_glass_enabled", fallback.glassEnabled,
            ),
            glassOpacityPercent = prefs.getInt(
                "style_glass_opacity", fallback.glassOpacityPercent,
            ),
            glassCornerPercent = prefs.getInt(
                "style_glass_corner", fallback.glassCornerPercent,
            ),
            textEffect = enumOr(
                prefs.getString("style_text_effect", null), fallback.textEffect,
            ),
            motionStyle = enumOr(
                prefs.getString("style_motion_style", null), fallback.motionStyle,
            ),
            motionSpeedPercent = prefs.getInt(
                "style_motion_speed", fallback.motionSpeedPercent,
            ),
            entranceStyle = enumOr(
                prefs.getString("style_entrance_style", null),
                fallback.entranceStyle,
            ),
            transportStyle = enumOr(
                prefs.getString("style_transport_style", null),
                fallback.transportStyle,
            ),
            progressStyle = enumOr(
                prefs.getString("style_progress_style", null),
                fallback.progressStyle,
            ),
            showProgress = prefs.getBoolean(
                "style_show_progress", fallback.showProgress,
            ),
            showTitle = prefs.getBoolean("style_show_title", fallback.showTitle),
            showArtist = prefs.getBoolean(
                "style_show_artist", fallback.showArtist,
            ),
            showNotifications = prefs.getBoolean(
                "style_show_notifications", fallback.showNotifications,
            ),
            showCloseButton = prefs.getBoolean(
                "style_show_close", fallback.showCloseButton,
            ),
            edgePaddingPercent = prefs.getInt(
                "style_edge_padding", fallback.edgePaddingPercent,
            ),
            brightnessPercent = prefs.getInt(
                "style_brightness", fallback.brightnessPercent,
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
            clockColorArgb = prefs.getInt(
                "style_clock_color", fallback.clockColorArgb,
            ),
            longPressCustomize = prefs.getBoolean(
                "style_long_press_customize", fallback.longPressCustomize,
            ),
            doubleTapToKeyguard = prefs.getBoolean(
                "style_double_tap_keyguard", fallback.doubleTapToKeyguard,
            ),
            haptics = prefs.getBoolean("style_haptics", fallback.haptics),
            performanceMode = enumOr(
                prefs.getString("style_performance_mode", null),
                fallback.performanceMode,
            ),
        ).sanitized()
        _style.value = loaded
        return loaded
    }

    /** Persists [style] whole and publishes it to observers. */
    fun setStyle(context: Context, style: AmbientStyle) {
        val kept = style.sanitized()
        prefs(context).edit()
            .putString("style_template", kept.templateId)
            .putString("style_font_choice", kept.fontChoice)
            .putString("style_font_path", kept.fontImportedPath)
            .putString("style_clock_font_choice", kept.clockFontChoice)
            .putInt("style_lyric_size_percent", kept.lyricSizePercent)
            .putInt("style_line_count", kept.lineCount)
            .putInt("style_lyric_line_spacing", kept.lyricLineSpacingPercent)
            .putInt("style_letter_spacing", kept.letterSpacingPercent)
            .putBoolean("style_lyric_bold", kept.lyricBold)
            .putBoolean("style_uppercase_lyrics", kept.uppercaseLyrics)
            .putString("style_lyric_align", kept.lyricAlign.name)
            .putBoolean("style_karaoke", kept.karaoke)
            .putBoolean("style_unfocused_blur", kept.unfocusedLyricBlur)
            .putString("style_artwork", kept.artworkStyle.name)
            .putString("style_background", kept.backgroundStyle.name)
            .putInt("style_blur_percent", kept.blurPercent)
            .putString("style_gradient", kept.gradientId)
            .putInt("style_background_color", kept.backgroundColorArgb)
            .putInt("style_scrim_percent", kept.scrimPercent)
            .putBoolean("style_vignette", kept.vignette)
            .putBoolean("style_ken_burns", kept.kenBurns)
            .putBoolean("style_show_clock", kept.showClock)
            .putString("style_clock_style", kept.clockStyle.name)
            .putString("style_clock_align", kept.clockAlign.name)
            .putString("style_clock_weight", kept.clockWeight.name)
            .putString("style_clock_format", kept.clockFormat.name)
            .putBoolean("style_show_seconds", kept.showSeconds)
            .putBoolean("style_show_ampm", kept.showAmPm)
            .putInt("style_clock_size_percent", kept.clockSizePercent)
            .putBoolean("style_show_date", kept.showDate)
            .putString("style_date_style", kept.dateStyle.name)
            .putBoolean("style_date_above_clock", kept.dateAboveClock)
            .putInt("style_date_size_percent", kept.dateSizePercent)
            .putBoolean("style_show_battery", kept.showBattery)
            .putBoolean("style_glass_enabled", kept.glassEnabled)
            .putInt("style_glass_opacity", kept.glassOpacityPercent)
            .putInt("style_glass_corner", kept.glassCornerPercent)
            .putString("style_text_effect", kept.textEffect.name)
            .putString("style_motion_style", kept.motionStyle.name)
            .putInt("style_motion_speed", kept.motionSpeedPercent)
            .putString("style_entrance_style", kept.entranceStyle.name)
            .putString("style_transport_style", kept.transportStyle.name)
            .putString("style_progress_style", kept.progressStyle.name)
            .putBoolean("style_show_progress", kept.showProgress)
            .putBoolean("style_show_title", kept.showTitle)
            .putBoolean("style_show_artist", kept.showArtist)
            .putBoolean("style_show_notifications", kept.showNotifications)
            .putBoolean("style_show_close", kept.showCloseButton)
            .putInt("style_edge_padding", kept.edgePaddingPercent)
            .putInt("style_brightness", kept.brightnessPercent)
            .putBoolean("style_show_translate", kept.showTranslateButton)
            .putBoolean("style_show_favorite", kept.showFavoriteButton)
            .putBoolean("style_show_shuffle", kept.showShuffleButton)
            .putBoolean("style_show_romanization", kept.showRomanizationButton)
            .putInt("style_text_color", kept.textColorArgb)
            .putInt("style_accent_color", kept.accentColorArgb)
            .putInt("style_clock_color", kept.clockColorArgb)
            .putBoolean("style_long_press_customize", kept.longPressCustomize)
            .putBoolean("style_double_tap_keyguard", kept.doubleTapToKeyguard)
            .putBoolean("style_haptics", kept.haptics)
            .putString("style_performance_mode", kept.performanceMode.name)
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

    private inline fun <reified T : Enum<T>> enumOr(
        name: String?,
        fallback: T,
    ): T = runCatching { enumValueOf<T>(name ?: fallback.name) }
        .getOrDefault(fallback)
}
