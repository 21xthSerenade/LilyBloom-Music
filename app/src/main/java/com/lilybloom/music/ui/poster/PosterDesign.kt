package com.lilybloom.music.ui.poster

import com.lilybloom.music.data.model.Song
import kotlin.random.Random

/**
 * The song poster editor's own model: what the user picked and how it is
 * arranged. Everything here is plain data so the renderer can draw the same
 * poster at preview size, at export size, and frame by frame for a video
 * without any of those paths knowing about the editor's UI state.
 */

/** The shapes a poster can be cut to. [widthRatio] over [heightRatio]. */
internal enum class PosterRatio(val widthRatio: Int, val heightRatio: Int, val label: String) {
    STORY(9, 16, "9:16"),
    SQUARE(1, 1, "1:1"),
    PORTRAIT(4, 5, "4:5"),
    WIDE(16, 9, "16:9"),
    ;

    /** Pixel size with the short side at [shortSide], both sides even for H.264. */
    fun size(shortSide: Int): Pair<Int, Int> {
        val w: Int
        val h: Int
        if (widthRatio <= heightRatio) {
            w = shortSide
            h = shortSide * heightRatio / widthRatio
        } else {
            h = shortSide
            w = shortSide * widthRatio / heightRatio
        }
        return (w and 1.inv()) to (h and 1.inv())
    }
}

/**
 * How the floating song cards themselves are drawn. Every style is the same
 * large player card (big sleeve, title, artist, progress, transport); the
 * styles differ only in the surface under that content, and every surface
 * carries white type so a title can never land dark on dark.
 */
internal enum class PosterCardStyle { PLAYER, GLASS, SOLID, OUTLINE, MINIMAL }

/** What sits behind the cards and the person. */
internal enum class PosterBackground {
    GRADIENT, MESH, BLURRED_ARTWORK, AURORA, SUNSET, NOIR, DARK, LIGHT, PHOTO, CUSTOM,
}

/** One finishing treatment over the whole poster. */
internal enum class PosterEffect { NONE, GRAIN, VIGNETTE, GLOW, SPARKLES, SHIMMER, BOKEH }

/** On-device quality enhancement for the user's photo. */
internal enum class PosterEnhance { OFF, SHARP, HD }

/** What the export button produces. */
internal enum class PosterExportKind { IMAGE, MOVING, VIDEO }

/**
 * Where the user dragged one card away from its rolled place: offsets as
 * shares of the frame, a pinch scale, and a pinch rotation in degrees. The
 * renderer applies it identically in the preview and in every export.
 */
internal data class PosterCardTransform(
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val scale: Float = 1f,
    val rotation: Float = 0f,
    /** Turn around the vertical axis, in degrees, drawn with perspective. */
    val tilt3d: Float = 0f,
    /**
     * True when this card floats in front of the person's photo. The deck
     * starts behind the photo, exactly as it always has.
     */
    val frontOfPhoto: Boolean = false,
    /** This card's own surface, or null to follow the poster's card style. */
    val style: PosterCardStyle? = null,
)

/**
 * The arrangement the randomiser rolls and the tabs then adjust. [seed] drives
 * every per-card tilt and offset, so a design the user likes stays exactly as
 * rolled while they change one tab at a time.
 */
internal data class PosterDesign(
    val seed: Long = 1L,
    val cardStyle: PosterCardStyle = PosterCardStyle.PLAYER,
    val background: PosterBackground = PosterBackground.MESH,
    val effect: PosterEffect = PosterEffect.GLOW,
    /** Hue rotation applied to the artwork palette, in degrees. */
    val hueShift: Float = 0f,
    /** How far the cards tilt and scatter, 0 (tidy) to 1 (playful). */
    val scatter: Float = 0.5f,
    /** The custom background's colour, ARGB. */
    val customColor: Int = 0xFF123B3C.toInt(),
    /** True when the custom colour falls into a gradient instead of flat. */
    val customGradient: Boolean = true,
    /** How far a photographic background is blurred, 0 (sharp) to 1. */
    val backgroundBlur: Float = 0f,
    /** Background brightness, -1 (black) through 0 to 1 (white). */
    val backgroundBrightness: Float = 0f,
    /** Direction of the custom gradient, in degrees. */
    val customGradientAngle: Float = 45f,
    /** Finishing effect strength, 0 (barely there) to 1 (full). */
    val effectIntensity: Float = 0.7f,
) {
    companion object {
        /** A fresh roll: style, background, effect, palette turn and scatter. */
        fun random(random: Random = Random.Default): PosterDesign = PosterDesign(
            seed = random.nextLong(),
            cardStyle = PosterCardStyle.entries[random.nextInt(PosterCardStyle.entries.size)],
            // PHOTO needs a picture the user picked for the background alone,
            // so the roll never lands on it unasked.
            background = PosterBackground.entries
                .filter { it != PosterBackground.PHOTO }
                .let { it[random.nextInt(it.size)] },
            effect = PosterEffect.entries[random.nextInt(PosterEffect.entries.size)],
            hueShift = random.nextFloat() * 360f,
            scatter = 0.25f + random.nextFloat() * 0.75f,
        )
    }
}

/**
 * Everything the renderer needs for one poster. Bitmaps are attached by the
 * editor once loaded; the renderer itself never fetches anything.
 */
internal data class PosterScene(
    val songs: List<Song>,
    val ratio: PosterRatio = PosterRatio.STORY,
    val design: PosterDesign = PosterDesign(),
    /** The person's cut-out, transparent around them, or null without a photo. */
    val person: android.graphics.Bitmap? = null,
    /** The original main photo, shown whole only when its background is restored. */
    val photo: android.graphics.Bitmap? = null,
    /**
     * A separate picture picked for the background alone. It is never the
     * main photo: the person appears once, as the cut-out in front, and this
     * picture only replaces what is behind them.
     */
    val backgroundPhoto: android.graphics.Bitmap? = null,
    /** True while the cut-out is in front of the cards; false restores the photo. */
    val cutout: Boolean = true,
    /** Person scale, 0.6 to 1.4. */
    val personSize: Float = 1f,
    /** Person horizontal shift as a share of the width, -0.3 to 0.3. */
    val personShift: Float = 0f,
    /** Per-song card placement the user dragged, keyed by video id. */
    val cardTransforms: Map<String, PosterCardTransform> = emptyMap(),
    /**
     * True when the background is the user's own video under an overlay, so
     * the brightness choice tints the overlay instead of a drawn background.
     */
    val overlayBrightness: Boolean = false,
    val watermark: Boolean = true,
) {
    /** The person is drawn in front only when a cut-out exists and is switched on. */
    val personInFront: Boolean get() = cutout && person != null

    /**
     * Which picture, if any, fills the frame behind everything. A picked
     * background photo wins and only ever replaces the background; the main
     * photo fills the frame only when its own background is restored, in
     * which case the cut-out is off and the person still appears once.
     */
    val backdrop: android.graphics.Bitmap?
        get() = when {
            design.background == PosterBackground.PHOTO -> backgroundPhoto
            !cutout -> backgroundPhoto ?: photo
            else -> null
        }
}

/** The most songs one poster carries. */
internal const val POSTER_MAX_SONGS = 5

/**
 * Export length presets, in seconds. A custom length of any positive number
 * of seconds sits beside them; no gate caps either choice.
 */
internal val POSTER_DURATIONS = listOf(10, 15, 30)

/** Export frame rates the user can pick, all offered on every device. */
internal val POSTER_FRAME_RATES = listOf(24, 30, 60, 90, 120)
