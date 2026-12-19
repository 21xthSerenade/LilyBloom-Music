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

/** How the floating song cards themselves are drawn. */
internal enum class PosterCardStyle { GLASS, SOLID, OUTLINE, MINIMAL }

/** What sits behind the cards and the person. */
internal enum class PosterBackground { GRADIENT, MESH, BLURRED_ARTWORK, DARK, LIGHT, PHOTO }

/** One finishing treatment over the whole poster. */
internal enum class PosterEffect { NONE, GRAIN, VIGNETTE, GLOW, SPARKLES }

/** On-device quality enhancement for the user's photo. */
internal enum class PosterEnhance { OFF, SHARP, HD }

/** What the export button produces. */
internal enum class PosterExportKind { IMAGE, MOVING, VIDEO }

/**
 * The arrangement the randomiser rolls and the tabs then adjust. [seed] drives
 * every per-card tilt and offset, so a design the user likes stays exactly as
 * rolled while they change one tab at a time.
 */
internal data class PosterDesign(
    val seed: Long = 1L,
    val cardStyle: PosterCardStyle = PosterCardStyle.GLASS,
    val background: PosterBackground = PosterBackground.MESH,
    val effect: PosterEffect = PosterEffect.GLOW,
    /** Hue rotation applied to the artwork palette, in degrees. */
    val hueShift: Float = 0f,
    /** How far the cards tilt and scatter, 0 (tidy) to 1 (playful). */
    val scatter: Float = 0.5f,
) {
    companion object {
        /** A fresh roll: style, background, effect, palette turn and scatter. */
        fun random(random: Random = Random.Default): PosterDesign = PosterDesign(
            seed = random.nextLong(),
            cardStyle = PosterCardStyle.entries[random.nextInt(PosterCardStyle.entries.size)],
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
    /** The original photo, for the PHOTO background and a restored background. */
    val photo: android.graphics.Bitmap? = null,
    /** True while the cut-out is in front of the cards; false restores the photo. */
    val cutout: Boolean = true,
    /** Person scale, 0.6 to 1.4. */
    val personSize: Float = 1f,
    /** Person horizontal shift as a share of the width, -0.3 to 0.3. */
    val personShift: Float = 0f,
    val watermark: Boolean = true,
) {
    /** The person is drawn in front only when a cut-out exists and is switched on. */
    val personInFront: Boolean get() = cutout && person != null

    /** The photo fills the frame when asked for, or when the background is restored. */
    val photoBehind: Boolean
        get() = photo != null && (design.background == PosterBackground.PHOTO || !cutout)
}

/** The most songs one poster carries. */
internal const val POSTER_MAX_SONGS = 5

/** Export lengths the user can pick, in seconds. No gate: their choice stands. */
internal val POSTER_DURATIONS = listOf(8, 10, 12, 15)

/** Export frame rates the user can pick. */
internal val POSTER_FRAME_RATES = listOf(24, 30)
