package com.lilybloom.music.ui.poster

import com.lilybloom.music.data.model.Song
import com.lilybloom.music.ui.watermark.WatermarkPosition
import kotlin.random.Random

/** The song poster editor's own model: what the user picked and how it is arranged. */

/** The shapes a poster can be cut to. */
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
internal enum class PosterCardStyle { PLAYER, GLASS, SOLID, OUTLINE, MINIMAL }

/** What sits behind the cards and the person. */
internal enum class PosterBackground {
    GRADIENT, MESH,

    /** The lead sleeve blurred smooth across the whole frame. */
    BLURRED_ARTWORK,

    /** The lead sleeve itself, sharp across the whole frame. */
    SHARP_ARTWORK,

    /** The lead sleeve in black and white, sharp, neutral under any card. */
    MONO_ARTWORK,

    AURORA, SUNSET, NOIR, DARK, LIGHT, PHOTO, CUSTOM,
}

/** One finishing treatment over the whole poster. */
internal enum class PosterEffect { NONE, GRAIN, VIGNETTE, GLOW, SPARKLES, SHIMMER, BOKEH }

/** One animated finish on a song card itself. */
internal enum class PosterCardEffect { NONE, GLASS_SHINE, BUBBLES, HOLOGRAM, RIM, MATTE }

/** On-device quality enhancement for the user's photo. */
internal enum class PosterEnhance { OFF, SHARP, HD }

/** The face the poster's card type is set in. */
internal enum class PosterFont {
    APP, SERIF,
    SYSTEM_SANS, SYSTEM_LIGHT, SYSTEM_MEDIUM, SYSTEM_BLACK,
    SYSTEM_SERIF, MONO, CONDENSED, CURSIVE, CASUAL,
    IMPORTED,
}

/** What the export button produces. [MOTION] is a motion photo: a JPEG still with the rendered MP4
 * appended and described by XMP, the format Android galleries play on a long press. */
internal enum class PosterExportKind { IMAGE, MOTION, GIF, VIDEO }

/** Which cards a card-tab change lands on: one, every card, or a picked set. */
internal enum class PosterBulkScope { THIS_CARD, ALL_CARDS, SELECTED_CARDS }

/** Where the user dragged one card away from its rolled place. */
internal data class PosterCardTransform(
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val scale: Float = 1f,
    val rotation: Float = 0f,
    /** Turn around the vertical axis, in degrees, drawn with perspective. */
    val tilt3d: Float = 0f,
    /** The layer the user chose against the person's photo: true in front, false behind. */
    val frontOfPhoto: Boolean? = null,
    /** This card's own surface, or null to follow the poster's card style. */
    val style: PosterCardStyle? = null,
    /** This card's own finish, or null to follow the poster's card effect. */
    val effect: PosterCardEffect? = null,
    /** This card's own effect strength, 0 to 1, or null to follow the poster. */
    val effectIntensity: Float? = null,
    /** This card's own effect speed multiplier, or null to follow the poster. */
    val effectSpeed: Float? = null,
)

/** True only when the user explicitly put this card in front of the photo. */
internal fun PosterCardTransform.resolvedFrontOfPhoto(): Boolean = frontOfPhoto == true

/** Every card back to its rolled place with its layer choice kept whole. */
internal fun resetPosterPlacementKeepingLayer(
    transforms: Map<String, PosterCardTransform>,
): Map<String, PosterCardTransform> =
    transforms.mapValues { (_, transform) ->
        PosterCardTransform(frontOfPhoto = transform.frontOfPhoto)
    }

/** The surface this card actually wears: its override, else the poster's. */
internal fun PosterCardTransform.resolvedStyle(design: PosterDesign): PosterCardStyle =
    style ?: design.cardStyle

/** The finish this card actually wears: its override, else the poster's. */
internal fun PosterCardTransform.resolvedEffect(design: PosterDesign): PosterCardEffect =
    effect ?: design.cardEffect

/** The effect strength this card actually uses, held to 0 to 1. */
internal fun PosterCardTransform.resolvedEffectIntensity(design: PosterDesign): Float =
    (effectIntensity ?: design.cardEffectIntensity).coerceIn(0f, 1f)

/** The effect speed this card actually uses, held to a sane multiplier. */
internal fun PosterCardTransform.resolvedEffectSpeed(design: PosterDesign): Float =
    (effectSpeed ?: design.cardEffectSpeed).coerceIn(0f, 3f)

/** Bulk apply to every card: the shared style and effect become the poster's defaults. */
internal fun applyCardLookToAll(
    design: PosterDesign,
    style: PosterCardStyle,
    effect: PosterCardEffect,
    effectIntensity: Float,
    effectSpeed: Float,
): PosterDesign = design.copy(
    cardStyle = style,
    cardEffect = effect,
    cardEffectIntensity = effectIntensity.coerceIn(0f, 1f),
    cardEffectSpeed = effectSpeed.coerceIn(0f, 3f),
)

/** Bulk apply to the selected cards only: each selected card gains the look as its own. */
internal fun applyCardLookToCards(
    transforms: Map<String, PosterCardTransform>,
    videoIds: Collection<String>,
    style: PosterCardStyle,
    effect: PosterCardEffect,
    effectIntensity: Float,
    effectSpeed: Float,
): Map<String, PosterCardTransform> {
    if (videoIds.isEmpty()) return transforms
    val next = transforms.toMutableMap()
    for (videoId in videoIds) {
        next[videoId] = (next[videoId] ?: PosterCardTransform()).copy(
            style = style,
            effect = effect,
            effectIntensity = effectIntensity.coerceIn(0f, 1f),
            effectSpeed = effectSpeed.coerceIn(0f, 3f),
        )
    }
    return next
}

/** Drops the look overrides on [videoIds] so those cards follow the shared style and. */
internal fun clearCardLookOverrides(
    transforms: Map<String, PosterCardTransform>,
    videoIds: Collection<String>,
): Map<String, PosterCardTransform> {
    if (videoIds.isEmpty()) return transforms
    val next = transforms.toMutableMap()
    for (videoId in videoIds) {
        next[videoId]?.let { current ->
            next[videoId] = current.copy(
                style = null,
                effect = null,
                effectIntensity = null,
                effectSpeed = null,
            )
        }
    }
    return next
}

/** The arrangement the randomiser rolls and the tabs then adjust. */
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
    /** The shared card finish every card without its own override wears. */
    val cardEffect: PosterCardEffect = PosterCardEffect.NONE,
    /** Shared card effect strength, 0 (barely there) to 1 (full). */
    val cardEffectIntensity: Float = 0.7f,
    /** Shared card effect speed multiplier; 1 is the settled pace. */
    val cardEffectSpeed: Float = 1f,
    /** True when the cut-out subject is blended into the background. */
    val subjectBlend: Boolean = false,
    /** How far the subject blend goes, 0 (a whisper) to 1 (full). */
    val subjectBlendAmount: Float = 0.6f,
    /** The face card type is set in; the imported file rides on the scene. */
    val font: PosterFont = PosterFont.APP,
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

/** Where the cut-out subject stands inside the original photo. */
internal data class PosterSubjectBounds(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
)

/** The rectangle a [bitmapWidth] by [bitmapHeight] picture covers in a [frameWidth] by. */
internal fun posterCoverFrame(
    frameWidth: Float,
    frameHeight: Float,
    bitmapWidth: Int,
    bitmapHeight: Int,
    scale: Float = 1f,
    shiftX: Float = 0f,
): FloatArray {
    val cover = maxOf(
        frameWidth / bitmapWidth.coerceAtLeast(1),
        frameHeight / bitmapHeight.coerceAtLeast(1),
    ) * scale.coerceAtLeast(1f)
    val drawnWidth = bitmapWidth * cover
    val drawnHeight = bitmapHeight * cover
    val maxShift = ((drawnWidth - frameWidth) / 2f).coerceAtLeast(0f)
    val shift = (shiftX * frameWidth).coerceIn(-maxShift, maxShift)
    return floatArrayOf(
        (frameWidth - drawnWidth) / 2f + shift,
        (frameHeight - drawnHeight) / 2f,
        (frameWidth + drawnWidth) / 2f + shift,
        (frameHeight + drawnHeight) / 2f,
    )
}

/** How small the split photo may shrink against its cover framing. */
internal const val SPLIT_PHOTO_MIN_SCALE = 0.25f

/** How far the split photo may grow against its cover framing. */
internal const val SPLIT_PHOTO_MAX_SCALE = 2.5f

/** How far the split photo may travel, as a share of the frame. */
internal const val SPLIT_PHOTO_MAX_OFFSET = 0.65f

/** The split photo's own rectangle in a [frameWidth] by [frameHeight] frame. */
internal fun posterSplitPhotoFrame(
    frameWidth: Float,
    frameHeight: Float,
    bitmapWidth: Int,
    bitmapHeight: Int,
    scale: Float = 1f,
    offsetX: Float = 0f,
    offsetY: Float = 0f,
): FloatArray {
    val cover = posterCoverFrame(frameWidth, frameHeight, bitmapWidth, bitmapHeight)
    val heldScale = scale.coerceIn(SPLIT_PHOTO_MIN_SCALE, SPLIT_PHOTO_MAX_SCALE)
    val halfWidth = (cover[2] - cover[0]) / 2f * heldScale
    val halfHeight = (cover[3] - cover[1]) / 2f * heldScale
    val centerX = frameWidth / 2f +
        offsetX.coerceIn(-SPLIT_PHOTO_MAX_OFFSET, SPLIT_PHOTO_MAX_OFFSET) * frameWidth
    val centerY = frameHeight / 2f +
        offsetY.coerceIn(-SPLIT_PHOTO_MAX_OFFSET, SPLIT_PHOTO_MAX_OFFSET) * frameHeight
    return floatArrayOf(
        centerX - halfWidth,
        centerY - halfHeight,
        centerX + halfWidth,
        centerY + halfHeight,
    )
}

/** The subject's rectangle inside the photo's frame [coverFrame] (left, top, right. */
internal fun posterSubjectFrame(
    coverFrame: FloatArray,
    bounds: PosterSubjectBounds,
): FloatArray {
    val width = coverFrame[2] - coverFrame[0]
    val height = coverFrame[3] - coverFrame[1]
    return floatArrayOf(
        coverFrame[0] + bounds.left * width,
        coverFrame[1] + bounds.top * height,
        coverFrame[0] + bounds.right * width,
        coverFrame[1] + bounds.bottom * height,
    )
}

/** Everything the renderer needs for one poster. */
internal data class PosterScene(
    val songs: List<Song>,
    val ratio: PosterRatio = PosterRatio.STORY,
    val design: PosterDesign = PosterDesign(),
    /** The person's cut-out, transparent around them, or null without a photo. */
    val person: android.graphics.Bitmap? = null,
    /** The original main photo, shown whole only when its background is restored. */
    val photo: android.graphics.Bitmap? = null,
    /** A separate picture picked for the background alone. */
    val backgroundPhoto: android.graphics.Bitmap? = null,
    /** True while the cut-out is in front of the cards; false restores the photo. */
    val cutout: Boolean = true,
    /** True while the photo is split into its two layers: the original photo whole. */
    val splitLayers: Boolean = false,
    /** Where the subject stands in the photo; null without a cut-out. */
    val subjectBounds: PosterSubjectBounds? = null,
    /** The split photo's free size against its cover framing. */
    val splitPhotoScale: Float = 1f,
    /** The split photo's horizontal travel, a share of the frame width. */
    val splitPhotoOffsetX: Float = 0f,
    /** The split photo's vertical travel, a share of the frame height. */
    val splitPhotoOffsetY: Float = 0f,
    /** Person scale, 0.6 to 1.4. */
    val personSize: Float = 1f,
    /** Person horizontal shift as a share of the width, -0.3 to 0.3. */
    val personShift: Float = 0f,
    /** Per-song card placement the user dragged, keyed by video id. */
    val cardTransforms: Map<String, PosterCardTransform> = emptyMap(),
    /** True when the background is the user's own video under an overlay. */
    val overlayBrightness: Boolean = false,
    /** Where the mandatory LilyBloom Music watermark pill stands. */
    val watermarkPosition: WatermarkPosition = WatermarkPosition.BOTTOM_CENTER,
    /** The imported font file for [PosterFont.IMPORTED]. */
    val importedFontPath: String? = null,
) {
    /** True while the split layers can actually stand: the choice is on and the photo. */
    val splitActive: Boolean
        get() = splitLayers && photo != null && person != null && subjectBounds != null

    /** The person is drawn standing alone in front only when a cut-out exists, is switched on. */
    val personInFront: Boolean get() = !splitActive && cutout && person != null

    /** Which picture, if any, fills the frame behind everything. */
    val backdrop: android.graphics.Bitmap?
        get() = when {
            splitActive ->
                backgroundPhoto?.takeIf { design.background == PosterBackground.PHOTO }
            !cutout -> photo ?: backgroundPhoto
            person == null -> photo
                ?: backgroundPhoto?.takeIf { design.background == PosterBackground.PHOTO }
            design.background == PosterBackground.PHOTO -> backgroundPhoto
            else -> null
        }

    /** True while the backdrop is the original main photo itself. */
    val backdropIsOriginalPhoto: Boolean
        get() = !splitActive && backdrop != null && backdrop === photo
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
