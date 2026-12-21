package com.lilybloom.music.ui.poster

import com.lilybloom.music.data.model.Song
import com.lilybloom.music.ui.watermark.WatermarkPosition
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

/**
 * One animated finish on a song card itself, drawn by the renderer over
 * the card's face on the poster's own clock. The same drawing backs the
 * preview, the still image, the GIF, the motion photo and the video, so
 * an effect can never look one way on screen and another in the file.
 * [GLASS_SHINE] is a band of light looping across the card, [BUBBLES]
 * rises inside it, [HOLOGRAM] is iridescent foil shifting hue,
 * [RIM] lights the card's edge, and [MATTE] lays a flat matte finish
 * over the gloss. Intensity and speed ride beside the choice, on the
 * design as the shared default and on a card as its own override.
 */
internal enum class PosterCardEffect { NONE, GLASS_SHINE, BUBBLES, HOLOGRAM, RIM, MATTE }

/** On-device quality enhancement for the user's photo. */
internal enum class PosterEnhance { OFF, SHARP, HD }

/**
 * The face the poster's card type is set in. The built-ins ship with the
 * app or the system; [IMPORTED] is a TTF or OTF the user brought in, held
 * under filesDir/imported_fonts with the shared selection in the
 * 'imported_fonts' preferences under 'selected_font_path', so every studio
 * that offers imported type reads the same choice.
 */
internal enum class PosterFont {
    APP, SERIF,
    SYSTEM_SANS, SYSTEM_LIGHT, SYSTEM_MEDIUM, SYSTEM_BLACK,
    SYSTEM_SERIF, MONO, CONDENSED, CURSIVE, CASUAL,
    IMPORTED,
}

/**
 * What the export button produces. [MOTION] is a motion photo: a JPEG
 * still with the rendered MP4 appended and described by XMP, the format
 * Android galleries play on a long press. [GIF] is the animated GIF the
 * moving photo choice used to be; both stay on offer beside the still
 * image and the plain video.
 */
internal enum class PosterExportKind { IMAGE, MOTION, GIF, VIDEO }

/** Which cards a card-tab change lands on: one, every card, or a picked set. */
internal enum class PosterBulkScope { THIS_CARD, ALL_CARDS, SELECTED_CARDS }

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
     * The layer the user chose against the person's photo: true in front,
     * false behind, and null while they have chosen neither, so both
     * layer buttons stand off by default. An unchosen card still has to
     * draw somewhere; it draws behind the subject, exactly where the old
     * default put it, until the user picks a side.
     */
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

/**
 * Every card back to its rolled place with its layer choice kept whole:
 * the shuffle re-rolls the poster, it does not un-choose a layer the
 * user picked, and a card that never chose stays unchosen.
 */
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

/**
 * Bulk apply to every card: the shared style and effect become the
 * poster's defaults. A card carrying its own override keeps it exactly
 * as set, because the transforms are not touched at all; only cards
 * following the shared look change. That preservation is the point of
 * the split between the design default and the per-card override.
 */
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

/**
 * Bulk apply to the selected cards only: each selected card gains the
 * look as its own explicit override, with its position, size, angles
 * and layer in front of or behind the subject preserved whole. Cards
 * outside the selection, and their overrides, are untouched.
 */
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

/**
 * Drops the look overrides on [videoIds] so those cards follow the
 * shared style and effect again. Placement and layer stay as dragged;
 * only the surface and finish return to the poster's defaults.
 */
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
    /** The shared card finish every card without its own override wears. */
    val cardEffect: PosterCardEffect = PosterCardEffect.NONE,
    /** Shared card effect strength, 0 (barely there) to 1 (full). */
    val cardEffectIntensity: Float = 0.7f,
    /** Shared card effect speed multiplier; 1 is the settled pace. */
    val cardEffectSpeed: Float = 1f,
    /**
     * True when the cut-out subject is blended into the background:
     * feathered edge and a touch of the background's own light, instead
     * of the crisp cut. Off by default; the remove and restore background
     * choices and any custom background work exactly as before either way.
     */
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
 * Where the cut-out subject stands inside the original photo, as shares
 * of the photo's own width and height: [left] and [top] inclusive,
 * [right] and [bottom] exclusive, each 0 to 1. Shares rather than pixels
 * so the bounds stay true whatever copy of the photo or the subject is
 * being drawn: the enhanced copies may stand at another size, and the
 * preview and export frames certainly do. Mapped through the very cover
 * frame the photo itself is drawn into, these shares put the subject
 * back at exactly the place it occupies in the photo, which is what
 * lets the split-layer poster keep the photo whole with cards between
 * its background and its subject.
 */
internal data class PosterSubjectBounds(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
)

/**
 * The rectangle a [bitmapWidth] by [bitmapHeight] picture covers in a
 * [frameWidth] by [frameHeight] frame: cover, never letterboxed, the
 * framing [scale] only ever cropping closer (never below 1, so no gap
 * opens at an edge) and [shiftX], a share of the frame width, sliding
 * the crop across the picture within the overflow. Returns
 * left, top, right, bottom. One function for the photo and for the
 * subject layer mapped into it, so the two can never drift apart.
 */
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

/**
 * The split photo's own rectangle in a [frameWidth] by [frameHeight]
 * frame, under the free transform the photo tab's drag, pinch and
 * sliders set: the cover rectangle the photo fills the frame with at
 * rest, scaled about the frame's centre by [scale] and carried by
 * [offsetX] and [offsetY], shares of the frame's width and height.
 * Unlike the cover framing the restored photo keeps, the scale may
 * fall below 1: the whole photo, in its own shape and aspect, then
 * stands inside the frame with the background the background tab
 * chose showing around it, and a drag carries it across that ground
 * in either direction. The background layer of the split photo is
 * drawn into this rectangle whole and the subject layer maps into
 * the same rectangle through [posterSubjectFrame], so the two layers
 * keep their places against each other at every size and position.
 * Returns left, top, right, bottom.
 */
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

/**
 * The subject's rectangle inside the photo's frame [coverFrame] (left,
 * top, right, bottom, from [posterCoverFrame] or
 * [posterSplitPhotoFrame]): the bounds shares laid over that frame,
 * so the subject lands pixel for pixel where it stands in the photo
 * however the photo is framed. Returns left, top, right, bottom.
 */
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
    /**
     * True while the photo is split into its two layers: the original
     * photo whole, sharp and in its own shape, standing over the
     * background the background tab chose, and the cut-out subject as
     * a layer of its own locked to the place it occupies in that
     * photo, with the song cards drawn between the two photo layers.
     * A card the user put in front still stands over the subject; a
     * card behind, or one that never chose, slips behind the subject
     * while the photo around it stays whole, because nothing was
     * removed. The background tab's choices, its blur and brightness
     * included, belong to the ground behind the photo alone and never
     * touch the photo itself. Split stands apart from [cutout] rather
     * than replacing it: switching split off returns to whichever
     * resting state, removed or restored, was chosen before, with
     * that state's own size and shift exactly as they were left.
     */
    val splitLayers: Boolean = false,
    /** Where the subject stands in the photo; null without a cut-out. */
    val subjectBounds: PosterSubjectBounds? = null,
    /**
     * The split photo's free size against its cover framing, 0.25 to
     * 2.5: below 1 the whole photo stands inside the frame over the
     * chosen background. Held apart from [personSize] so resizing the
     * split photo never resizes the standing cut-out, and the other
     * way round.
     */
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
    /**
     * True when the background is the user's own video under an overlay, so
     * the brightness choice tints the overlay instead of a drawn background.
     */
    val overlayBrightness: Boolean = false,
    /**
     * Where the mandatory LilyBloom Music watermark pill stands. The
     * mark itself is not a choice and the renderer always draws it;
     * only its template position can move, shared with the lyric video
     * studio through one persisted preference. It rides on the scene,
     * so the preview, the image, the GIF, the motion photo and the
     * video overlay (which copies this scene) all draw it in the same
     * place.
     */
    val watermarkPosition: WatermarkPosition = WatermarkPosition.BOTTOM_CENTER,
    /**
     * The imported font file for [PosterFont.IMPORTED], by absolute path
     * inside filesDir/imported_fonts, or null when none is selected. The
     * preview renderer and every exporter read the same path, so the type
     * cannot change between screen and file.
     */
    val importedFontPath: String? = null,
) {
    /**
     * True while the split layers can actually stand: the choice is on
     * and the photo, its cut-out subject and the subject's place in the
     * photo are all held. Anything missing, a video behind the cards
     * included, and the poster falls back to the resting states below
     * exactly as they were, never to a half-split frame.
     */
    val splitActive: Boolean
        get() = splitLayers && photo != null && person != null && subjectBounds != null

    /**
     * The person is drawn standing alone in front only when a cut-out
     * exists, is switched on, and the photo is not split: while split,
     * the subject is drawn locked into the photo instead, and the deck
     * anchors and the photo drag follow the restored photo, not the
     * standing cut-out.
     */
    val personInFront: Boolean get() = !splitActive && cutout && person != null

    /**
     * Which picture, if any, fills the frame behind everything. The photo
     * state machine has exactly two resting states and this is where they
     * are told apart:
     *
     * Restored (cut-out off): the original main photo object itself fills
     * the frame, exactly as picked, ahead of any separate background photo
     * — restoring the background can never land on a different picture.
     *
     * Removed (cut-out on, person held): the person stands in front and
     * the chosen design background sits behind them; a picked background
     * photo fills it only on the photo background, and if that picture was
     * removed the design gradient stands in rather than the main photo,
     * which would draw the person twice.
     *
     * Between the two — cut-out asked for but not ready or not possible —
     * the original photo fills the frame whole. The frame is never left
     * with its background vanished while a photo is held.
     *
     * Split layers stand over both resting states, but the photo is
     * not the backdrop there: it is a layer of its own over the ground
     * the background tab chose, so the backdrop while split is only
     * that tab's own picture, on its photo background, and nothing on
     * any other. The design background, its blur and its brightness
     * then govern the ground behind the photo alone, and the photo
     * itself stands whole and sharp over it at whatever size and
     * place its own transform gives it.
     */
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

    /**
     * True while the backdrop is the original main photo itself, which
     * is the restored state alone: while split, the photo is a layer
     * over the backdrop, never the backdrop.
     */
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
