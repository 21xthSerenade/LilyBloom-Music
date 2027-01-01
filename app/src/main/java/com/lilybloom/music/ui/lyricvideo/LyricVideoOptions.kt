package com.lilybloom.music.ui.lyricvideo

import android.graphics.Bitmap

import com.lilybloom.music.data.lyrics.LyricMotionStyle
import com.lilybloom.music.ui.watermark.WatermarkPosition


/** The choices a lyric video is made from, gathered in one value so the sheet. */

/** How the words are staged in the frame. */
internal enum class LyricVideoStyle {
    /** One line large in the middle, its neighbours small and dim around it. */
    FOCUS,

    /** Every picked line on screen, the sung one lit word by word. */
    LYRICS,

    /** A player card (sleeve, title, progress) with the words beneath it. */
    PLAYER_CARD,

    /** One song as a single player card filling the frame. */
    CARD,

    /** A code editor filling the whole frame below an upright glass header pill. */
    CODE_EDITOR,
}

/** The language the code editor staging writes in. */
internal enum class LyricCodeLanguage(val label: String, val fileName: String) {
    JAVASCRIPT("JavaScript", "lyrics.js"),
    TYPESCRIPT("TypeScript", "lyrics.ts"),
    PYTHON("Python", "lyrics.py"),
    CSS("CSS", "lyrics.css"),
    RUST("Rust", "lyrics.rs"),
    KOTLIN("Kotlin", "lyrics.kt"),
    GO("Go", "lyrics.go"),
    JAVA("Java", "Lyrics.java"),
    CPP("C++", "lyrics.cpp"),
    PHP("PHP", "lyrics.php"),
    SWIFT("Swift", "lyrics.swift"),
    RUBY("Ruby", "lyrics.rb"),
    SQL("SQL", "lyrics.sql"),
    HTML("HTML", "lyrics.html"),
    BASH("Bash", "lyrics.sh"),
    C("C", "lyrics.c"),
    CSHARP("C#", "Lyrics.cs"),
    DART("Dart", "lyrics.dart"),
    LUA("Lua", "lyrics.lua"),
    HASKELL("Haskell", "Lyrics.hs"),
    ELIXIR("Elixir", "lyrics.ex"),
    ZIG("Zig", "lyrics.zig"),
    OBJC("Objective-C", "Lyrics.m"),
    SCSS("SCSS", "lyrics.scss"),
    GRAPHQL("GraphQL", "lyrics.graphql"),
    YAML("YAML", "lyrics.yaml"),
    ASSEMBLY("Assembly", "lyrics.asm"),
}


/** How the code editor's camera moves, chosen in the studio's GlassCard tab and persisted. */
enum class LyricCodeCamera {
    /** Twenty chained camera patterns, one per line. */
    FLEXIBLE,

    /** The final34 shot: horizontal follow, straight push-in. */
    HORIZONTAL,

    /** A deeper push-in holding the caret near the centre. */
    ZOOM_CARET,

    /** A slow, shallow push with a wide gentle drift. */
    CINEMATIC,

    /** A slow orbit around the panel, out and back per line. */
    BULLET_TIME,

    /** The sung line holds its size while the file warps behind it. */
    DOLLY_ZOOM,
    ;

    companion object {
        fun fromName(name: String?): LyricCodeCamera =
            entries.firstOrNull { it.name == name } ?: FLEXIBLE
    }
}

/** What one piece of generated code is, for syntax colouring. */
internal enum class CodeTokenKind {
    KEYWORD,
    VARIABLE,
    FUNCTION,
    STRING,
    PROPERTY,
    SELECTOR,
    TYPE,
    NUMBER,
    MACRO,
    PUNCTUATION,
}

/** One piece of a generated code line: a keyword, a name, a lyric word inside its string. */
internal data class CodeSegment(
    val text: String,
    val kind: CodeTokenKind,
    val spaceBefore: Boolean = true,
)

/** The frame's shape, as width to height. */
internal enum class LyricVideoRatio(val widthParts: Int, val heightParts: Int, val label: String) {
    SQUARE(1, 1, "1:1"),
    PORTRAIT(4, 5, "4:5"),
    STORY(9, 16, "9:16"),
    WIDE(16, 9, "16:9"),
}

/** What the card sits on. */
internal enum class LyricVideoBackground {
    /** Liquid glass over the sleeve's dominant colours. */
    GLASS,

    /** The sleeve's dominant colour, flat. */
    DOMINANT,

    /** A colour the listener picked. */
    CUSTOM,

    /** An image the listener picked. */
    CUSTOM_IMAGE,

    /** One flat colour, following the app's light or dark theme. */
    PLAIN,

    /** The sleeve's palette as a soft gradient. */
    GRADIENT,

    /** The sleeve itself, blurred soft across the whole frame. */
    ARTWORK_BLUR,

    /** The sleeve itself, sharp across the whole frame. */
    ARTWORK_SHARP,

    /** The sleeve itself in black and white, neutral under any card. */
    ARTWORK_MONO,

    /** Near black, with the palette kept to a whisper. */
    NOIR,

    /** Near white, whatever the theme: a porcelain ground. */
    PORCELAIN,

    /** Pale neutral pools of the palette, light in both themes. */
    MESH,
}

/** How a picked background image is treated; blurred until the listener chooses. */
internal enum class LyricVideoCustomImageStyle { BLUR, SHARP, MONO }

/** How the card or panel the words sit in is surfaced. */
internal enum class LyricVideoCardStyle {
    /** Translucent liquid glass: the ground glows through, edged in light. */
    GLASS,

    /** An opaque theme surface. */
    SOLID,

    /** Translucent, tinted with the sleeve's accent. */
    TINTED,

    /** Nearly clear, held by its outline alone. */
    OUTLINE,

    /** Opaque white in both themes, with near-black words. */
    PORCELAIN,

    /** Opaque near black in both themes, with white words. */
    NOIR,

    /** A strong white frost: the ground glows through, words stay dark. */
    FROST,

    /** A dark smoke scrim: the ground glows through, words stay white. */
    SMOKE,
}

/** How the word being sung is staged. */
internal enum class LyricVideoEffect {
    /** Bold ink, nothing more. */
    NONE,

    /** Bold ink with a soft glow and a small lift. */
    GLOW,

    /** Swept across in bold ink as it is sung, karaoke style. */
    KARAOKE,

    /** The sung line rides a gentle wave. */
    WAVE,

    /** The sung word swells as it lands. */
    PULSE,

    /** An ink rule draws itself under the sung word. */
    UNDERLINE,

    /** A marker pill sits behind the sung word, type flipped to match it. */
    HIGHLIGHT,

    /** The sung word rises into place as it fades in, no glow. */
    RISE,

    /** Everything unsung dims away; the sung word alone is lit. */
    SPOTLIGHT,

    /** The sung word catches a moving sheen of its own ink. */
    SHIMMER,
}

/** How long the finished video runs. */
internal enum class LyricVideoDuration(val seconds: Int?) {
    AUTO(null),
    S10(10),
    S15(15),
    S30(30),
    CUSTOM(null),
}

/** Export frame rates. Every rate is offered to everyone; none is gated. */
internal enum class LyricVideoFrameRate(val fps: Int) {
    FPS24(24),
    FPS30(30),
    FPS60(60),
    FPS90(90),
    FPS120(120),
}

/** The custom background colours on offer, as ARGB: neutrals first. */
internal val LYRIC_VIDEO_CUSTOM_COLORS: List<Int> = listOf(
    0xFFF8FAFC.toInt(),
    0xFFE7E2D9.toInt(),
    0xFFD6D3CE.toInt(),
    0xFF8A8D91.toInt(),
    0xFF3A3D42.toInt(),
    0xFF111114.toInt(),
    0xFF0F766E.toInt(),
    0xFF33546D.toInt(),
    0xFF5B6236.toInt(),
    0xFF8C4A32.toInt(),
)

/** The face the words are set in: the app's bundled faces. */
internal enum class LyricVideoFont {
    /** The app's own display face. */
    APP,

    /** The bundled serif, for a quieter card. */
    SERIF,

    /** Whatever sans the device ships. */
    SYSTEM,

    /** The system sans at its light cut. */
    SANS_LIGHT,

    /** The system sans at its medium cut. */
    SANS_MEDIUM,

    /** The condensed sans, for long lines in a narrow card. */
    CONDENSED,

    /** The condensed sans at its light cut. */
    CONDENSED_LIGHT,

    /** The system serif. */
    SYSTEM_SERIF,

    /** Monospace, typewriter style. */
    MONO,

    /** The system cursive hand. */
    CURSIVE,

    /** The casual hand Android ships. */
    CASUAL,

    /** Small caps, where the device carries them. */
    SMALL_CAPS,

    /** The listener's imported TTF/OTF, at [LyricVideoOptions.importedFontPath]. */
    IMPORTED,
}

/** This face's id in the shared lyric font catalog (see ImportedFonts). */
internal val LyricVideoFont.catalogId: String
    get() = when (this) {
        LyricVideoFont.APP -> "app"
        LyricVideoFont.SERIF -> "serif"
        LyricVideoFont.SYSTEM -> "system"
        LyricVideoFont.SANS_LIGHT -> "sans-light"
        LyricVideoFont.SANS_MEDIUM -> "sans-medium"
        LyricVideoFont.CONDENSED -> "condensed"
        LyricVideoFont.CONDENSED_LIGHT -> "condensed-light"
        LyricVideoFont.SYSTEM_SERIF -> "system-serif"
        LyricVideoFont.MONO -> "mono"
        LyricVideoFont.CURSIVE -> "cursive"
        LyricVideoFont.CASUAL -> "casual"
        LyricVideoFont.SMALL_CAPS -> "small-caps"
        LyricVideoFont.IMPORTED -> "imported"
    }

/** The lyric video face for a shared catalog id, app face when unknown. */
internal fun lyricVideoFontForCatalogId(id: String): LyricVideoFont =
    LyricVideoFont.entries.firstOrNull { it.catalogId == id } ?: LyricVideoFont.APP

/** How heavy the words are set. */
internal enum class LyricVideoWeight(val cssWeight: Int) {
    REGULAR(400),
    MEDIUM(500),
    SEMIBOLD(600),
    BOLD(700),
    HEAVY(800),
}

/** Output size, named by its short side the way story tools name it. */
internal enum class LyricVideoQuality(val shortSide: Int, val label: String, val bitrate: Int) {
    P720(720, "720p", 3_000_000),
    P1080(1080, "1080p", 6_000_000),
}

/** The video lyric offset's ends, the same reach as the player's. */
internal const val MIN_LYRIC_VIDEO_OFFSET_MS = -5_000
internal const val MAX_LYRIC_VIDEO_OFFSET_MS = 5_000

internal data class LyricVideoOptions(
    val style: LyricVideoStyle = LyricVideoStyle.FOCUS,
    val ratio: LyricVideoRatio = LyricVideoRatio.STORY,
    val background: LyricVideoBackground = LyricVideoBackground.GLASS,
    val cardStyle: LyricVideoCardStyle = LyricVideoCardStyle.GLASS,
    val effect: LyricVideoEffect = LyricVideoEffect.GLOW,

    /** How the sung line moves, the same shared choice the player and the floating lyrics. */
    val motionStyle: LyricMotionStyle = LyricMotionStyle.KaraokeSweep,

    /** How far the code editor screen leans, as a signed percent: 0 upright. */
    val codeTiltPercent: Int = DEFAULT_CODE_TILT_PERCENT,

    /** How strongly the code editor screen is staged in depth, as a signed percent: 0 flat. */
    val codeDepthPercent: Int = DEFAULT_CODE_DEPTH_PERCENT,

    /** The language the code editor staging writes its syntax in. */
    val codeLanguage: LyricCodeLanguage = LyricCodeLanguage.JAVASCRIPT,

    /** How the code camera moves; persisted, preview and export alike. */
    val codeCamera: LyricCodeCamera = LyricCodeCamera.FLEXIBLE,
    /** How strongly the effect stages the sung word, 0 to 2. The middle, 1, is the strength the
     * effects were tuned at; the slider shows it as a signed percent with that middle at 0%, left
     * weaker, right stronger. Preview and export read the same value. */
    val effectIntensity: Float = 1f,
    val font: LyricVideoFont = LyricVideoFont.APP,
    /** The imported font's file, when [font] is IMPORTED. */
    val importedFontPath: String? = null,
    val weight: LyricVideoWeight = LyricVideoWeight.BOLD,
    val quality: LyricVideoQuality = LyricVideoQuality.P1080,
    val duration: LyricVideoDuration = LyricVideoDuration.AUTO,
    /**
     * This video's own lyric offset, LRC convention: positive shows
     * lyrics sooner, negative later. It never touches the player's
     * global offset, whose sign runs the other way.
     */
    val lyricsOffsetMs: Int = 0,
    /** The listener's own length in seconds, when [duration] is CUSTOM. */
    val customDurationSeconds: Int = 20,
    val frameRate: LyricVideoFrameRate = LyricVideoFrameRate.FPS60,
    /** The picked ground colour, when [background] is CUSTOM. */
    val customColor: Int = LYRIC_VIDEO_CUSTOM_COLORS.first(),
    /** The picked ground image, when [background] is CUSTOM_IMAGE. */
    val customImage: Bitmap? = null,
    /** Its treatment, blurred by default so a picked image previews at once. */
    val customImageStyle: LyricVideoCustomImageStyle? = LyricVideoCustomImageStyle.BLUR,
    /** Where the mandatory LilyBloom Music watermark pill stands. */
    val watermarkPosition: WatermarkPosition = WatermarkPosition.BOTTOM_CENTER,
) {
    /** The painter's delay-positive form of [lyricsOffsetMs]. */
    val painterLyricsOffsetMs: Int get() = -lyricsOffsetMs

    /** The length asked for, or null when the passage sets it. */
    val targetDurationMs: Long?
        get() = when (duration) {
            LyricVideoDuration.AUTO -> null
            LyricVideoDuration.CUSTOM ->
                customDurationSeconds.coerceAtLeast(MIN_CUSTOM_SECONDS) * 1000L
            else -> duration.seconds!! * 1000L
        }

    /** Encoder bitrate for the quality, scaled with the frame rate. */
    val bitrate: Int
        get() = (quality.bitrate.toLong() * frameRate.fps / 60L)
            .coerceIn(2_000_000L, 40_000_000L).toInt()

    /** Frame width in pixels for [quality] (even, as H.264 requires). */
    val width: Int get() = frameSize().first

    /** Frame height in pixels for [quality] (even, as H.264 requires). */
    val height: Int get() = frameSize().second

    private fun frameSize(): Pair<Int, Int> {
        val short = quality.shortSide
        val w: Int
        val h: Int
        if (ratio.widthParts <= ratio.heightParts) {
            w = short
            h = short * ratio.heightParts / ratio.widthParts
        } else {
            h = short
            w = short * ratio.widthParts / ratio.heightParts
        }
        return (w and 1.inv()) to (h and 1.inv())
    }
}
