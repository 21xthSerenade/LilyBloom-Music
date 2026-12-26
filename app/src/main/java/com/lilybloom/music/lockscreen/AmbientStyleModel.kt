package com.lilybloom.music.lockscreen

import android.graphics.Color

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

/** The screen's structural layout: the standard column or the iOS lock-screen card. */
enum class AmbientLayoutStyle { STANDARD, IOS }

/** How much work ambient may spend on motion and blur. */
enum class AmbientPerformanceMode { QUALITY, BALANCED, SAVER }

/** Everything about how the ambient player looks. */
data class AmbientStyle(
    /** The template this look came from; manual edits turn it custom. */
    val templateId: String = AmbientTemplates.CUSTOM_ID,
    /** Structural layout; the iOS template sets [AmbientLayoutStyle.IOS], edits keep it. */
    val layoutStyle: AmbientLayoutStyle = AmbientLayoutStyle.STANDARD,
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

    fun sanitized(): AmbientStyle {
        val resolvedTemplateId = AmbientTemplates.byId(templateId)?.id
            ?: AmbientTemplates.CUSTOM_ID
        return copy(
            templateId = resolvedTemplateId,
            // A named template owns its layout (this also migrates a
            // saved iOS look from before the field existed); a custom
            // look keeps whichever layout it was edited from.
            layoutStyle = when (resolvedTemplateId) {
                "ios" -> AmbientLayoutStyle.IOS
                AmbientTemplates.CUSTOM_ID -> layoutStyle
                else -> AmbientLayoutStyle.STANDARD
            },
            vignette = false,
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
}
