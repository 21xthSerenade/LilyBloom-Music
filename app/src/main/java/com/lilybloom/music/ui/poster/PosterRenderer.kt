package com.lilybloom.music.ui.poster

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.graphics.ColorUtils
import com.lilybloom.music.R
import com.lilybloom.music.ui.replay.Fonts
import com.lilybloom.music.ui.replay.ellipsised
import com.lilybloom.music.ui.replay.loadBitmap
import com.lilybloom.music.ui.watermark.WatermarkPosition
import com.lilybloom.music.ui.watermark.watermarkPillOrigin
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * Draws a [PosterScene] to a bitmap, at any size and at any moment of its
 * animation. The same drawing backs the editor preview, the saved image, the
 * moving photo and every frame of the exported video, so what the user sees
 * is what leaves the app, including where they dragged each card.
 *
 * The composition is one large player card floating at a tilt (a fanned deck
 * when several songs are picked), the person's cut-out standing in front of
 * it, and the chosen background behind both. Every card surface is dark
 * enough for white type, on every background and effect, so a title can
 * never land dark on dark.
 *
 * Drawn with a software canvas for the same reason the Replay poster and the
 * lyrics card are: it renders identically from API 26 up, including into the
 * overlay bitmap the video exporter hands to Media3.
 */
internal class PosterRenderer(
    private val context: Context,
    scene: PosterScene,
    /** Sleeve bitmaps by song video id; a missing one draws a lettered tile. */
    artwork: Map<String, Bitmap>,
) {
    /**
     * The scene being drawn. The editor updates this in place instead of
     * building a new renderer on every slider move and drag frame, so the
     * palette, the blurred backdrop and the cached background below survive
     * an edit that does not touch them. Exporters build their own renderer
     * and never update it.
     *
     * The preview renders on a background thread now, so an edit must
     * never queue behind a frame being drawn: the setter only publishes
     * the new immutable scene, and the frame in flight keeps the scene
     * it started with through [activeScene]. The palette catches up at
     * the start of the next frame, under the render lock, instead of on
     * the editor's thread in the middle of a drag.
     */
    @Volatile
    private var sceneState: PosterScene = scene

    @Volatile
    private var artworkState: Map<String, Bitmap> = artwork

    private val activeScene = ThreadLocal<PosterScene>()
    private val activeArtwork = ThreadLocal<Map<String, Bitmap>>()

    var scene: PosterScene
        get() = activeScene.get() ?: sceneState
        set(value) {
            sceneState = value
        }

    var artwork: Map<String, Bitmap>
        get() = activeArtwork.get() ?: artworkState
        set(value) {
            artworkState = value
        }

    /**
     * One lock for every cache below, held for a whole frame. The
     * preview draws on its own background thread and exporters take
     * [snapshot] with caches of their own, so the lock is never actually
     * contended for long; it exists so two frames can never walk the
     * shared caches at once and hand each other a half-built layer.
     * Edits and hit tests never take it.
     */
    private val lock = Any()

    /** Guards only the deck jitter roll, which hit tests also read. */
    private val deckLock = Any()

    /**
     * A renderer over the same scene and sleeves with caches of its own.
     * Exports render through a snapshot on background threads, so an
     * export never races the preview's per-frame drawing and never
     * evicts the preview's display-size layers with export-size ones.
     * The bitmaps themselves are shared and only ever read.
     */
    internal fun snapshot(): PosterRenderer =
        PosterRenderer(context, sceneState, artworkState)

    private val fonts = Fonts(context)
    private var palette: List<Int> = emptyList()
    /** The lead sleeve's palette before the hue turn, extracted once. */
    private var basePalette: List<Int> = emptyList()
    /** The sleeve colour lifted until it reads on a dark card. */
    private var accent: Int = Color.WHITE
    private var paletteLead: Bitmap? = null
    private var paletteHue: Float = Float.NaN
    private var paletteReady = false

    private var blurredArtwork: Bitmap? = null
    private var blurredArtworkFor: Bitmap? = null
    private var blurredArtworkSmallSide: Int = -1
    private var blurredArtworkOutW: Int = -1
    private var blurredArtworkOutH: Int = -1
    // One card's finished drawing, reused while only its bob, sway and
    // place in the frame change: redrawing every card's gradients, sleeve
    // shader, sheen clip and type sixty times a second was the preview's
    // main cost on a weak phone. The shadow and the 3D projection are
    // drawn outside this cache exactly as before, so a turned card keeps
    // its approved shape; only the card's own face is held. Bounded, and
    // an evicted bitmap is left for the collector rather than recycled,
    // because an export may still be drawing it on another thread.
    private val cardCache = LinkedHashMap<CardFaceKey, Bitmap>(16, 0.75f, true)
    // The watermark pill at one frame size, and the person scaled to the
    // height they are actually drawn at: both were rebuilt or resampled
    // from full resolution on every preview frame.
    // The watermark pill alone, at pill size. It used to be cached as a
    // transparent bitmap the size of the whole frame and blitted over
    // every preview frame: a full frame of overdraw for one small pill.
    private var watermarkCache: Bitmap? = null
    private var watermarkCacheW: Int = -1
    private var watermarkCacheH: Int = -1
    // The position the cached pill was placed for: a position change at
    // the same frame size must move the pill, not blit it where it was.
    private var watermarkCachePosition: WatermarkPosition? = null
    private var watermarkCacheLeft: Float = 0f
    private var watermarkCacheTop: Float = 0f
    // The person with halo and foot shadow, as one display-size layer:
    // three large gradient ovals plus the cut-out resample, drawn once
    // per size and choice, then one blit per frame.
    private var personLayer: Bitmap? = null
    private var personLayerKey: PersonLayerKey? = null
    // Card shadows as sprites, keyed by card size bucket and strength.
    private val shadowCache = LinkedHashMap<ShadowKey, Bitmap>(8, 0.75f, true)
    private var personScaled: Bitmap? = null
    private var personScaledFor: Bitmap? = null
    private var personScaledHeight: Int = -1
    // The split photo's subject at the size it stands on screen, held
    // per cut-out and size bucket: the layer blits over the moving
    // cards every frame, and resampling the full held cut-out in
    // software for each of those frames was the standing person's
    // cost all over again. The copy is held at a size rounded to
    // sixteen pixels, so a drag that only reframes the photo reuses
    // it while the exact rectangle it lands in follows the finger.
    private var splitSubjectScaled: Bitmap? = null
    private var splitSubjectScaledFor: Bitmap? = null
    private var splitSubjectScaledWidth: Int = -1
    private var splitSubjectScaledHeight: Int = -1
    // The subject blended into the background, held against the cut-out
    // it was made from, the blend amount in twentieths and the tint it
    // borrowed: feathering walks every pixel, so it runs once per
    // choice, never per preview frame.
    private var personBlended: Bitmap? = null
    private var personBlendedFor: Bitmap? = null
    private var personBlendedAmount: Int = -1
    private var personBlendedTint: Int = 0
    private var personBlendedHeight: Int = -1
    // Seeded effect layouts, rolled once per design instead of re-rolled
    // from a fresh Random on every frame.
    private var sparkleSeed: Long = Long.MIN_VALUE
    private var sparkles: List<Sparkle> = emptyList()
    private var bokehSeed: Long = Long.MIN_VALUE
    private var bokeh: List<BokehLight> = emptyList()
    private var blurredBackdrop: Bitmap? = null
    private var blurredBackdropFor: Bitmap? = null
    private var blurredBackdropAmount: Float = -1f
    // The split photo's blurred background layer in a slot of its
    // own: in split mode the chosen ground and the photo's
    // background layer blur in the same pass, and one shared slot
    // would evict the other at every slider step.
    private var blurredSplitPhoto: Bitmap? = null
    private var blurredSplitPhotoFor: Bitmap? = null
    private var blurredSplitPhotoAmount: Float = -1f
    private var grainTile: Bitmap? = null
    // The chosen face, resolved once per choice: building a typeface from
    // an imported file on every frame would stall the preview, and the
    // export must set type in exactly the face the preview showed.
    private var faceKey: Pair<PosterFont, String?>? = null
    private var faceRegular: Typeface? = null
    private var faceBold: Typeface? = null
    // The watermark mark pre-rendered at four times its drawn size,
    // held against that supersampled size: this renderer serves the
    // preview and, through a snapshot, the export, so the mark is
    // rebuilt when the frame size it was rendered for changes, the
    // same single slot the pill cache above keeps.
    private var watermarkLogo: Bitmap? = null
    private var watermarkLogoW: Int = -1
    private var watermarkLogoH: Int = -1
    private val watermarkLogoPaint = Paint(
        Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG,
    )
    // Paints and paths the per frame drawing reuses instead of
    // allocating sixty times a second. Each is only ever touched under
    // [lock], and none is held across a nested draw that reuses it.
    private val blitPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val facePaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val brightnessPaint = Paint()
    private val sparklePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sparklePath = Path()
    private val grainPaint = Paint()
    private var grainShader: BitmapShader? = null
    private var grainShift: Float = Float.NaN
    private val cardRect = RectF()
    private val clipPath = Path()
    // Static effect sprites, drawn once and blitted scaled and tinted
    // per frame: the glow, the bokeh lights and the shimmer band were
    // full-frame gradient shaders rasterised in software thirty times
    // a second in the preview and once per encoded frame in an export.
    // A scaled blit of a soft sprite is the same light for a fraction
    // of the per-pixel cost, and the pulse, drift and travel still run
    // on the poster's clock exactly as before.
    private var glowSprite: Bitmap? = null
    private var bokehSprite: Bitmap? = null
    private var shimmerSprite: Bitmap? = null
    private val spritePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val tintFilters = HashMap<Int, android.graphics.PorterDuffColorFilter>()
    // The vignette as a half-size static layer, and the matte card
    // finish (which never moves) as a cached overlay per card size.
    private var vignetteLayer: Bitmap? = null
    private var vignetteLayerKey: List<Any?>? = null
    private val matteCache = LinkedHashMap<List<Any?>, Bitmap>(4, 0.75f, true)
    // Paints the animated card finishes reuse instead of allocating
    // one per card per frame.
    private val effectPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val effectPaint2 = Paint(Paint.ANTI_ALIAS_FLAG)
    // The backdrop photo at a size the frame can actually show, held
    // per source and frame bucket: drawing cover from a 3072 or 4096
    // pixel original into a preview frame resampled sixteen
    // megapixels in software every time the background cache turned
    // over, which a person drag or a blur tick made constant.
    private var backdropDrawFor: Bitmap? = null
    private var backdropDrawCap: Int = -1
    private var backdropDraw: Bitmap? = null
    // The split photo's capped copy in a slot of its own: while the
    // layers are split it is drawn in the same background pass as the
    // chosen ground, whose photograph holds the slot above, and one
    // shared slot would re-shrink both pictures at every drag step.
    private var splitPhotoDrawFor: Bitmap? = null
    private var splitPhotoDrawCap: Int = -1
    private var splitPhotoDraw: Bitmap? = null
    // The blur pipeline's capped starting copy, held per source so a
    // blur slider drag does not re-shrink the original photo at every
    // fortieth step before the blur itself even starts.
    private var blurCappedFor: Bitmap? = null
    private var blurCapped: Bitmap? = null
    // The lead sleeve centre cropped to the frame shape, held per
    // sleeve and aspect for the blurred artwork ground.
    private var croppedArtworkFor: Bitmap? = null
    private var croppedArtworkAspect: Int = -1
    private var croppedArtwork: Bitmap? = null
    // The deck's seeded jitter and tilt per card, rolled once per
    // seed, scatter and count instead of from a fresh Random on every
    // frame the preview and the hit test place the cards.
    private var deckSeed: Long = Long.MIN_VALUE
    private var deckScatter: Float = Float.NaN
    private var deckJitter: List<FloatArray> = emptyList()

    /**
     * The drawn background at one size, reused frame to frame: it never
     * animates, so redrawing its gradients and photo cover sixty times a
     * second only heated the phone. The key names everything the background
     * reads; a card drag changes none of it and keeps the cache.
     */
    private var backgroundCache: Bitmap? = null
    private var backgroundCacheKey: BackgroundKey? = null

    /** Everything the drawn background reads, compared field by field. */
    private data class BackgroundKey(
        val width: Int,
        val height: Int,
        val background: PosterBackground,
        val customColor: Int,
        val customGradient: Boolean,
        // Quantised steps, never the raw slider floats: a drag fires
        // far more values than the eye can tell apart, and each raw
        // value used to redraw the whole background, photo cover,
        // colour filter and blur included, on the preview thread.
        val customGradientAngleStep: Int,
        val blurStep: Int,
        val hueStep: Int,
        val backdrop: Bitmap?,
        val lead: Bitmap?,
        val personSizeStep: Int,
        val personShiftStep: Int,
        // Split layers stand the whole photo over the chosen ground at
        // its own free size and place, with the ground's brightness
        // washed under it rather than over it, so the photo, its
        // transform and that brightness all name this background too.
        // Outside split they rest at their defaults and the brightness
        // rides outside the cache exactly as it always has.
        val splitActive: Boolean,
        val splitPhoto: Bitmap?,
        val splitScaleStep: Int,
        val splitOffsetXStep: Int,
        val splitOffsetYStep: Int,
        val splitBrightnessStep: Int,
    )

    private data class PersonLayerKey(
        val source: Bitmap,
        val width: Int,
        val height: Int,
        val blendStep: Int,
        val accent: Int,
    )

    private data class ShadowKey(
        val width: Int,
        val height: Int,
        val strengthStep: Int,
    )

    private data class CardFaceKey(
        val videoId: String,
        val index: Int,
        val width: Int,
        val height: Int,
        val style: PosterCardStyle,
        val tiltStep: Int,
        val sleeve: Bitmap?,
        val title: String,
        val artist: String,
        val durationText: String?,
        val font: PosterFont,
        val importedFontPath: String?,
        val accent: Int,
        val paletteColour: Int,
    )

    init {
        refreshPalette()
    }

    /**
     * Recomputes the artwork palette only when the lead sleeve or the hue
     * turn actually changed. Palette extraction walks the whole sleeve, so
     * running it per drag frame was the editor's worst stall.
     */
    private fun refreshPalette() {
        val lead = scene.songs.firstNotNullOfOrNull { artwork[it.videoId] }
        // The hue turn in whole degrees. A hue slider drag used to
        // re-turn the palette, repaint every card face (the accent is
        // in their cache key) and redraw the background on every tick
        // of the drag; a degree is below what the eye separates, and
        // the settled colour stands within half a degree of the
        // finger in preview and export alike.
        val hue = scene.design.hueShift.roundToInt().toFloat()
        if (paletteReady && lead === paletteLead && hue == paletteHue) return
        // Palette extraction quantises the whole sleeve. It runs once per
        // sleeve; a hue slider tick only re-turns the four held colours.
        // Re-extracting on every tick was a severe preview stall.
        if (!paletteReady || lead !== paletteLead) {
            basePalette = com.lilybloom.music.ui.replay.paletteOf(lead)
            blurredArtwork = null
            blurredArtworkFor = null
            backgroundCache = null
            backgroundCacheKey = null
        }
        paletteReady = true
        paletteLead = lead
        paletteHue = hue
        palette = basePalette.map { rotateHue(it, hue) }
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(palette[1], hsl)
        hsl[1] = hsl[1].coerceIn(0.45f, 0.9f)
        hsl[2] = hsl[2].coerceIn(0.62f, 0.78f)
        accent = ColorUtils.HSLToColor(hsl)
    }


    enum class Mode {
        /** Background, cards, person, effect and watermark: the finished poster. */
        FULL,

        /**
         * Only the background, as the still base under a video overlay.
         * Split layers leave both static layers here, the chosen ground
         * and the whole photo over it at its free size and place, ready
         * for the overlay's cards and subject over them, so a video
         * decomposed into this still plus the overlay stacks in the
         * same order as the full frame.
         */
        BACKGROUND,

        /** Cards, person, effect and watermark on transparency, over a video. */
        OVERLAY,
    }

    fun render(width: Int, height: Int, timeSeconds: Float = 0f, mode: Mode = Mode.FULL): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        renderInto(bitmap, timeSeconds, mode)
        return bitmap
    }

    fun renderInto(bitmap: Bitmap, timeSeconds: Float = 0f, mode: Mode = Mode.FULL) {
        synchronized(lock) { renderIntoLocked(bitmap, timeSeconds, mode) }
    }

    private fun renderIntoLocked(bitmap: Bitmap, timeSeconds: Float, mode: Mode) {
        // One scene for the whole frame, however many edits land while
        // it draws; the next frame picks the newest one up whole.
        activeScene.set(sceneState)
        activeArtwork.set(artworkState)
        try {
            renderFrame(bitmap, timeSeconds, mode)
        } finally {
            activeScene.remove()
            activeArtwork.remove()
        }
    }

    private fun renderFrame(bitmap: Bitmap, timeSeconds: Float, mode: Mode) {
        refreshPalette()
        val canvas = Canvas(bitmap)
        val w = bitmap.width.toFloat()
        val h = bitmap.height.toFloat()
        // Only the overlay starts from transparency. Every drawn
        // background is opaque, so clearing the whole frame first was
        // a full frame pass the background blit then painted over,
        // sixty times a second on the preview thread.
        if (mode == Mode.OVERLAY) {
            canvas.drawColor(Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR)
        }
        if (mode != Mode.OVERLAY) drawCachedBackground(canvas, bitmap.width, bitmap.height)
        if (mode == Mode.BACKGROUND) return
        if (mode == Mode.OVERLAY && scene.overlayBrightness) drawBrightness(canvas, w, h)
        if (scene.design.effect == PosterEffect.GLOW) drawGlow(canvas, w, h, timeSeconds)
        // One frame list for both layer passes, so the deck is placed once.
        val frames = cardFrames(w, h)
        // Only an explicit in-front layer choice puts a card over the
        // subject; behind and never-chosen both draw under them. That
        // one order serves every state: split layers put the chosen
        // ground and the whole photo over it behind these cards, with
        // the subject, locked into the photo, over them; the cut-out
        // puts the chosen background behind and the standing subject
        // over; restored, the photo itself is the ground and both card
        // passes stand over it. The background-only mode above returned
        // with just the static layers, ground and split photo included,
        // and the overlay mode reaches here with no ground at all, so
        // a video export decomposed into backdrop still plus overlay
        // stacks the same layers in the same order as the full frame:
        // ground, split photo, cards behind, subject, cards in front,
        // effect, watermark.
        drawCards(canvas, w, h, timeSeconds, frames, frontOfPhoto = false)
        if (scene.splitActive) {
            scene.person?.let { drawSplitSubject(canvas, it, w, h) }
        } else if (scene.personInFront) {
            scene.person?.let { drawPerson(canvas, it, w, h) }
        }
        drawCards(canvas, w, h, timeSeconds, frames, frontOfPhoto = true)
        drawEffect(canvas, w, h, timeSeconds)
        // The LilyBloom Music mark is mandatory on every finished poster.
        drawWatermark(canvas, w, h)
    }

    // ---- Background -------------------------------------------------------

    /** The background through its cache: drawn once, blitted every frame. */
    private fun drawCachedBackground(canvas: Canvas, width: Int, height: Int) {
        val design = scene.design
        val key = BackgroundKey(
            width, height, design.background, design.customColor, design.customGradient,
            design.customGradientAngle.roundToInt(),
            (quantisedBlur(design.backgroundBlur) * 40f).roundToInt(),
            design.hueShift.roundToInt(), scene.backdrop, paletteLead,
            if (scene.backdropIsOriginalPhoto) {
                (scene.personSize * 100f).roundToInt()
            } else {
                100
            },
            if (scene.backdropIsOriginalPhoto) {
                (scene.personShift * 200f).roundToInt()
            } else {
                0
            },
            scene.splitActive,
            if (scene.splitActive) scene.photo else null,
            if (scene.splitActive) splitScaleStep() else 200,
            if (scene.splitActive) splitOffsetXStep() else 0,
            if (scene.splitActive) splitOffsetYStep() else 0,
            if (scene.splitActive) {
                (scene.design.backgroundBrightness.coerceIn(-1f, 1f) * 100f).roundToInt()
            } else {
                0
            },
        )
        var cached = backgroundCache
        if (cached == null || backgroundCacheKey != key ||
            cached.width != width || cached.height != height
        ) {
            cached = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            drawBackground(Canvas(cached), width.toFloat(), height.toFloat())
            backgroundCache = cached
            backgroundCacheKey = key
        }
        canvas.drawBitmap(cached, 0f, 0f, null)
        // Brightness rides outside the cached background: it is one wash
        // of colour, and keeping it in the key redrew the whole ground,
        // photo cover and blur included, on every tick of its slider.
        // Split layers are the one exception: there the wash belongs to
        // the chosen ground alone, under the whole photo, so it is
        // drawn inside the cached background before the photo layer
        // and named in the key above; washing here would tint the
        // photo's background layer while its subject stood untinted
        // over it, and the picture would stop reading as one whole.
        if (!scene.splitActive) {
            drawBrightness(canvas, width.toFloat(), height.toFloat())
        }
    }

    /**
     * The split photo's transform in the quantised steps the background
     * cache key names, so the photo layer drawn into the cache and the
     * subject layer drawn over the cards land in the very same
     * rectangle: a drag step too small to redraw the ground is also
     * too small to move the subject off its photo.
     */
    private fun splitScaleStep(): Int =
        (scene.splitPhotoScale.coerceIn(SPLIT_PHOTO_MIN_SCALE, SPLIT_PHOTO_MAX_SCALE) * 200f)
            .roundToInt()

    private fun splitOffsetXStep(): Int =
        (scene.splitPhotoOffsetX.coerceIn(-SPLIT_PHOTO_MAX_OFFSET, SPLIT_PHOTO_MAX_OFFSET) *
            400f).roundToInt()

    private fun splitOffsetYStep(): Int =
        (scene.splitPhotoOffsetY.coerceIn(-SPLIT_PHOTO_MAX_OFFSET, SPLIT_PHOTO_MAX_OFFSET) *
            400f).roundToInt()

    /**
     * The blur slider in fortieths. A drag fires far more values than the
     * eye can tell apart, and each distinct one used to re-blur the
     * backdrop and redraw the background; the settled value lands within
     * half a step of where the finger left it.
     */
    private fun quantisedBlur(amount: Float): Float =
        (amount.coerceIn(0f, 1f) * 40f).roundToInt() / 40f

    private fun drawBackground(canvas: Canvas, w: Float, h: Float) {
        if (scene.splitActive) {
            // The ground the background tab chose, governed by that tab
            // alone: its preset, its photograph or artwork and its
            // brightness land here, behind the photo. Its blur lands
            // here and on the photo's background layer below, so the
            // slider the listener moves in that tab is the one that
            // softens the picture behind the subject.
            drawDesignBackground(canvas, w, h)
            drawBrightness(canvas, w, h)
            // The split photo's background layer: the original photo
            // whole and in its own shape, at the free size and place
            // its transform gives it. At rest that is the cover
            // framing it has always filled the frame with; shrunk,
            // the whole rectangle stands inside the frame over the
            // chosen ground. The background tab's blur lands on this
            // layer, governed by that tab alone: at zero the photo
            // stands sharp in its original shape, and as the slider
            // rises this layer softens while the subject layer over
            // the cards stays sharp, which is the depth the split
            // exists for. No brightness wash and no foot gradient
            // over it. The subject layer maps into this same
            // rectangle over the cards, so the two layers travel and
            // resize locked together. The capped copy grows a bucket
            // once the photo is zoomed well past the frame, so a deep
            // pinch does not soften this layer under a subject still
            // drawn from the held cut-out.
            val photo = scene.photo ?: return
            val frame = splitPhotoFrame(w, h) ?: return
            val capMultiplier = if (splitScaleStep() > 300) 3f else 1.5f
            val photoSource = if (quantisedBlur(scene.design.backgroundBlur) > 0.01f) {
                blurred(photo, scene.design.backgroundBlur, splitPhoto = true)
            } else {
                splitPhotoDrawSource(photo, w, h, capMultiplier)
            }
            drawCoverInto(canvas, photoSource, frame)
            return
        }
        val backdrop = scene.backdrop
        if (backdrop != null) {
            // The real photo, as picked: only the user's own blur and
            // brightness choices touch it, plus a foot gradient so the
            // watermark and the person's shadow sit on something. While
            // the backdrop is the original main photo, the photo tab's own
            // size and shift frame it, so the photo stays editable in its
            // restored state too; at their defaults it fills the frame
            // exactly as picked. A separate background photo is never
            // moved by the main photo's controls.
            val ground = if (quantisedBlur(scene.design.backgroundBlur) > 0.01f) {
                blurred(backdrop, scene.design.backgroundBlur)
            } else {
                backdropDrawSource(backdrop, w, h)
            }
            if (scene.backdropIsOriginalPhoto) {
                // The same quantised framing the cache key names, so
                // what is drawn is what the key promises.
                drawCover(
                    canvas, ground, w, h,
                    scale = (scene.personSize * 100f).roundToInt() / 100f,
                    shiftX = (scene.personShift * 200f).roundToInt() / 200f,
                )
            } else {
                drawCover(canvas, ground, w, h)
            }
            val paint = Paint().apply {
                shader = LinearGradient(
                    0f, h * 0.62f, 0f, h,
                    intArrayOf(0x00000000, 0x59000000),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRect(0f, h * 0.62f, w, h, paint)
            return
        }
        drawDesignBackground(canvas, w, h)
    }

    /**
     * The ground the background tab chose, drawn whole across the
     * frame: every preset exactly as that tab has always drawn it,
     * the photograph picked for the background alone on its photo
     * preset, and the blur slider over the photographic and artwork
     * grounds. This is the whole background while the cut-out stands,
     * and the ground behind the whole photo while the layers are
     * split, so one set of choices governs both and the split photo
     * is never the thing those choices land on. The restored photo
     * never reaches here: [drawBackground] frames it itself, ahead of
     * any design ground, exactly as it always has.
     */
    private fun drawDesignBackground(canvas: Canvas, w: Float, h: Float) {
        // The background tab's own photograph, held only while split
        // or while no main photo stands in front of it; the scene's
        // backdrop names it in exactly those states. Its blur is the
        // background tab's, over this ground alone.
        val backdrop = scene.backdrop
        if (backdrop != null) {
            val ground = if (quantisedBlur(scene.design.backgroundBlur) > 0.01f) {
                blurred(backdrop, scene.design.backgroundBlur)
            } else {
                backdropDrawSource(backdrop, w, h)
            }
            drawCover(canvas, ground, w, h)
            val paint = Paint().apply {
                shader = LinearGradient(
                    0f, h * 0.62f, 0f, h,
                    intArrayOf(0x00000000, 0x59000000),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRect(0f, h * 0.62f, w, h, paint)
            return
        }
        when (scene.design.background) {
            PosterBackground.GRADIENT, PosterBackground.PHOTO -> {
                val paint = Paint().apply {
                    shader = LinearGradient(
                        0f, 0f, w, h,
                        intArrayOf(dim(palette[0], 0.72f), dim(palette[2], 0.62f), dim(palette[1], 0.55f)),
                        floatArrayOf(0f, 0.55f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawRect(0f, 0f, w, h, paint)
            }
            PosterBackground.MESH -> {
                canvas.drawColor(dim(palette[0], 0.5f))
                val anchors = listOf(0.18f to 0.14f, 0.86f to 0.24f, 0.74f to 0.72f, 0.14f to 0.86f)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG)
                palette.forEachIndexed { index, color ->
                    val (fx, fy) = anchors[index % anchors.size]
                    paint.shader = RadialGradient(
                        w * fx, h * fy, maxOf(w, h) * 0.72f,
                        intArrayOf(ColorUtils.setAlphaComponent(color, 205), ColorUtils.setAlphaComponent(color, 0)),
                        floatArrayOf(0f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                    canvas.drawCircle(w * fx, h * fy, maxOf(w, h) * 0.72f, paint)
                }
                paint.shader = null
                canvas.drawColor(0x38000000)
            }
            PosterBackground.AURORA -> {
                canvas.drawColor(dim(palette[0], 0.30f))
                // Slow ribbons of sleeve colour over a deep sky, kept dim
                // enough that the dark cards and white type still lead.
                val ribbon = Paint(Paint.ANTI_ALIAS_FLAG)
                listOf(0.16f, 0.34f, 0.52f).forEachIndexed { index, fy ->
                    val colour = palette[index % palette.size]
                    ribbon.shader = LinearGradient(
                        0f, h * (fy - 0.16f), w, h * (fy + 0.20f),
                        intArrayOf(
                            ColorUtils.setAlphaComponent(colour, 0),
                            ColorUtils.setAlphaComponent(colour, 150),
                            ColorUtils.setAlphaComponent(accent, 90),
                            ColorUtils.setAlphaComponent(colour, 0),
                        ),
                        floatArrayOf(0f, 0.42f, 0.68f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                    val band = Path().apply {
                        moveTo(-w * 0.1f, h * fy)
                        quadTo(w * 0.35f, h * (fy - 0.13f), w * 1.1f, h * (fy + 0.05f))
                        lineTo(w * 1.1f, h * (fy + 0.20f))
                        quadTo(w * 0.4f, h * (fy + 0.02f), -w * 0.1f, h * (fy + 0.16f))
                        close()
                    }
                    canvas.drawPath(band, ribbon)
                }
                canvas.drawColor(0x30000000)
            }
            PosterBackground.SUNSET -> {
                val paint = Paint().apply {
                    shader = LinearGradient(
                        0f, 0f, 0f, h,
                        intArrayOf(
                            dim(palette[2], 0.42f),
                            0xFF6E2B45.toInt(),
                            0xFFB45A3C.toInt(),
                            dim(palette[1], 0.55f),
                        ),
                        floatArrayOf(0f, 0.45f, 0.78f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawRect(0f, 0f, w, h, paint)
                val sun = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        w * 0.5f, h * 0.82f, maxOf(w, h) * 0.52f,
                        intArrayOf(0x8CFFC98A.toInt(), 0x00FFC98A),
                        floatArrayOf(0f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawCircle(w * 0.5f, h * 0.82f, maxOf(w, h) * 0.52f, sun)
                canvas.drawColor(0x26000000)
            }
            PosterBackground.NOIR -> {
                canvas.drawColor(0xFF070708.toInt())
                val spot = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        w * 0.5f, h * 0.30f, maxOf(w, h) * 0.78f,
                        intArrayOf(0x59FFFFFF, 0x14FFFFFF, 0x00FFFFFF),
                        floatArrayOf(0f, 0.55f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawCircle(w * 0.5f, h * 0.30f, maxOf(w, h) * 0.78f, spot)
                val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        w * 0.88f, h * 0.92f, maxOf(w, h) * 0.55f,
                        intArrayOf(ColorUtils.setAlphaComponent(accent, 64), ColorUtils.setAlphaComponent(accent, 0)),
                        floatArrayOf(0f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawCircle(w * 0.88f, h * 0.92f, maxOf(w, h) * 0.55f, rim)
            }
            PosterBackground.DARK -> canvas.drawColor(0xFF0B0B10.toInt())
            PosterBackground.LIGHT -> canvas.drawColor(0xFFF6F4EF.toInt())
            PosterBackground.CUSTOM -> {
                val base = scene.design.customColor
                if (scene.design.customGradient) {
                    val radians = Math.toRadians(scene.design.customGradientAngle.roundToInt().toDouble())
                    val reach = maxOf(w, h)
                    val dx = (cos(radians) * reach).toFloat()
                    val dy = (sin(radians) * reach).toFloat()
                    val paint = Paint().apply {
                        shader = LinearGradient(
                            w / 2f - dx / 2f, h / 2f - dy / 2f,
                            w / 2f + dx / 2f, h / 2f + dy / 2f,
                            intArrayOf(
                                lighten(base, 1.25f),
                                base,
                                dim(base, 0.42f),
                            ),
                            floatArrayOf(0f, 0.52f, 1f),
                            Shader.TileMode.CLAMP,
                        )
                    }
                    canvas.drawRect(0f, 0f, w, h, paint)
                    val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader = RadialGradient(
                            w * 0.82f, h * 0.12f, maxOf(w, h) * 0.62f,
                            intArrayOf(
                                ColorUtils.setAlphaComponent(accent, 92),
                                ColorUtils.setAlphaComponent(accent, 0),
                            ),
                            floatArrayOf(0f, 1f),
                            Shader.TileMode.CLAMP,
                        )
                    }
                    canvas.drawCircle(w * 0.82f, h * 0.12f, maxOf(w, h) * 0.62f, glow)
                } else {
                    canvas.drawColor(base)
                }
            }
            PosterBackground.BLURRED_ARTWORK,
            PosterBackground.SHARP_ARTWORK,
            PosterBackground.MONO_ARTWORK -> drawArtworkBackground(canvas, w, h)
        }
    }

    /**
     * [backdrop] at a size the frame can show: capped at one and a
     * half times the frame's long side, held per source and cap. The
     * held photo itself is untouched and the export, whose frame is
     * the larger one, caps against its own size, so a zoomed crop
     * still draws from well past the pixels it lands on. What this
     * removes is the preview resampling a sixteen megapixel original
     * in software every time its background cache turned over.
     */
    private fun backdropDrawSource(backdrop: Bitmap, w: Float, h: Float): Bitmap {
        val cap = (maxOf(w, h) * 1.5f).roundToInt().coerceAtLeast(1)
        if (maxOf(backdrop.width, backdrop.height) <= cap) return backdrop
        val cached = backdropDraw
        if (cached != null && backdropDrawFor === backdrop && backdropDrawCap == cap) {
            return cached
        }
        val scale = cap.toFloat() / maxOf(backdrop.width, backdrop.height)
        val scaled = Bitmap.createScaledBitmap(
            backdrop,
            (backdrop.width * scale).roundToInt().coerceAtLeast(1),
            (backdrop.height * scale).roundToInt().coerceAtLeast(1),
            true,
        )
        backdropDrawFor = backdrop
        backdropDrawCap = cap
        backdropDraw = scaled
        return scaled
    }

    /**
     * The split photo at a size the frame can actually show, held in
     * its own slot per source and cap exactly as [backdropDrawSource]
     * holds the ground's photograph, so a drag redraws the cached
     * background from two held copies instead of re-shrinking either
     * original at every step.
     */
    private fun splitPhotoDrawSource(
        photo: Bitmap,
        w: Float,
        h: Float,
        capMultiplier: Float,
    ): Bitmap {
        val cap = (maxOf(w, h) * capMultiplier).roundToInt().coerceAtLeast(1)
        if (maxOf(photo.width, photo.height) <= cap) return photo
        val cached = splitPhotoDraw
        if (cached != null && splitPhotoDrawFor === photo && splitPhotoDrawCap == cap) {
            return cached
        }
        val scale = cap.toFloat() / maxOf(photo.width, photo.height)
        val scaled = Bitmap.createScaledBitmap(
            photo,
            (photo.width * scale).roundToInt().coerceAtLeast(1),
            (photo.height * scale).roundToInt().coerceAtLeast(1),
            true,
        )
        splitPhotoDrawFor = photo
        splitPhotoDrawCap = cap
        splitPhotoDraw = scaled
        return scaled
    }

    /**
     * The lead sleeve across the whole frame, centre cropped: blurred
     * smooth, sharp as photographed, or sharp in black and white. All
     * three start from the same high resolution sleeve the cards draw,
     * never from a thumbnail, and the same drawing backs the preview and
     * every export, so the ground cannot change quality between screen
     * and file. The blur slider still applies over the sharp grounds
     * when the user asks for it; at rest they are sharp. A wash and a
     * foot gradient settle the sleeve under the cards and watermark,
     * deeper under the blurred ground as it has always been. With no
     * sleeve loaded yet the palette ground stands in, and the real
     * sleeve replaces it the moment it lands.
     */
    private fun drawArtworkBackground(canvas: Canvas, w: Float, h: Float) {
        val lead = scene.songs.firstNotNullOfOrNull { artwork[it.videoId] }
        if (lead == null) {
            canvas.drawColor(dim(palette[0], 0.55f))
            return
        }
        val background = scene.design.background
        val amount = quantisedBlur(scene.design.backgroundBlur)
        val blurredGround = background == PosterBackground.BLURRED_ARTWORK
        val source: Bitmap
        val filter: ColorMatrixColorFilter?
        if (blurredGround || amount > 0.01f) {
            // The blurred ground is blurred even at rest, deepening with
            // the slider; the sharp grounds only blur as far as the
            // slider is pushed. Either way the small side the sleeve is
            // taken down to is what sets the softness.
            val smallSide = if (blurredGround) {
                (44f - amount * 34f).roundToInt().coerceAtLeast(10)
            } else {
                (180f - amount * 170f).roundToInt().coerceAtLeast(10)
            }
            source = blurredArtworkBitmap(lead, w, h, smallSide)
            filter = when {
                background == PosterBackground.MONO_ARTWORK ->
                    ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
                // Blurred colour goes grey at the edges; a little
                // saturation back keeps the sleeve's own mood.
                else -> ColorMatrixColorFilter(
                    ColorMatrix().apply { setSaturation(1.18f) },
                )
            }
        } else {
            source = lead
            filter = if (background == PosterBackground.MONO_ARTWORK) {
                ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
            } else {
                null
            }
        }
        drawCover(canvas, source, w, h, colorFilter = filter)
        canvas.drawColor(if (blurredGround) 0x66000000 else 0x40000000)
        val foot = Paint().apply {
            shader = LinearGradient(
                0f, h * 0.62f, 0f, h,
                intArrayOf(0x00000000, 0x59000000),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, h * 0.62f, w, h, foot)
    }

    /**
     * [lead] centre cropped to the frame and blurred smooth: taken down
     * to [smallSide] across in halving steps, then brought back up in
     * doubling steps, every step filtered. The old path shrank the
     * sleeve to a dozen pixels in one jump and stretched that straight
     * over the frame, which banded and broke into blocks; stepping the
     * scale keeps each resample inside what bilinear filtering does
     * cleanly, so the result is a smooth fall of colour at full colour
     * depth. Held at up to 960px on the long side, past which a blur
     * holds no more detail to show, and cached against the sleeve, the
     * softness and the frame shape, so it is computed once per choice
     * rather than once per frame or per slider tick.
     */
    private fun blurredArtworkBitmap(lead: Bitmap, w: Float, h: Float, smallSide: Int): Bitmap {
        val scale = minOf(1f, 960f / maxOf(w, h))
        val outW = (w * scale).roundToInt().coerceAtLeast(1)
        val outH = (h * scale).roundToInt().coerceAtLeast(1)
        val cached = blurredArtwork
        if (cached != null && blurredArtworkFor === lead &&
            blurredArtworkSmallSide == smallSide &&
            blurredArtworkOutW == outW && blurredArtworkOutH == outH
        ) {
            return cached
        }
        val frameAspect = w / h
        val aspectStep = (frameAspect * 100f).roundToInt()
        val heldCrop = croppedArtwork
        val cropped = if (heldCrop != null && croppedArtworkFor === lead &&
            croppedArtworkAspect == aspectStep
        ) {
            heldCrop
        } else {
            val leadAspect = lead.width.toFloat() / lead.height.toFloat()
            val fresh = if (leadAspect > frameAspect) {
                val cropW = (lead.height * frameAspect).roundToInt().coerceIn(1, lead.width)
                Bitmap.createBitmap(lead, (lead.width - cropW) / 2, 0, cropW, lead.height)
            } else {
                val cropH = (lead.width / frameAspect).roundToInt().coerceIn(1, lead.height)
                Bitmap.createBitmap(lead, 0, (lead.height - cropH) / 2, lead.width, cropH)
            }
            croppedArtworkFor = lead
            croppedArtworkAspect = aspectStep
            croppedArtwork = fresh
            fresh
        }
        val smallW = smallSide.coerceAtLeast(4)
        val smallH = (smallW * outH.toFloat() / outW).roundToInt().coerceAtLeast(4)
        val result = steppedScale(steppedScale(cropped, smallW, smallH), outW, outH)
        blurredArtwork = result
        blurredArtworkFor = lead
        blurredArtworkSmallSide = smallSide
        blurredArtworkOutW = outW
        blurredArtworkOutH = outH
        return result
    }

    /**
     * [source] resampled to [targetW] by [targetH] in steps of at most
     * two to one, each filtered, so neither a deep shrink nor a long
     * stretch ever asks one bilinear pass to do the whole journey.
     */
    private fun steppedScale(source: Bitmap, targetW: Int, targetH: Int): Bitmap {
        var current = source
        while (true) {
            val nextW = when {
                current.width > targetW * 2 -> current.width / 2
                current.width < targetW / 2 -> current.width * 2
                else -> targetW
            }
            val nextH = when {
                current.height > targetH * 2 -> current.height / 2
                current.height < targetH / 2 -> current.height * 2
                else -> targetH
            }
            if (nextW == current.width && nextH == current.height) return current
            current = Bitmap.createScaledBitmap(
                current, nextW.coerceAtLeast(1), nextH.coerceAtLeast(1), true,
            )
            if (current.width == targetW && current.height == targetH) return current
        }
    }

    /** The user's dark-to-light choice over whatever background was drawn. */
    private fun drawBrightness(canvas: Canvas, w: Float, h: Float) {
        val brightness = scene.design.backgroundBrightness
        if (brightness == 0f) return
        val colour = if (brightness > 0f) {
            ColorUtils.setAlphaComponent(Color.WHITE, (brightness * 140).roundToInt())
        } else {
            ColorUtils.setAlphaComponent(Color.BLACK, (-brightness * 170).roundToInt())
        }
        brightnessPaint.color = colour
        canvas.drawRect(0f, 0f, w, h, brightnessPaint)
    }

    /**
     * [source] blurred by [amount], cached against the quantised amount
     * so a slider drag re-blurs in fortieths rather than per tick. The
     * same stepped pipeline as the artwork ground: down in halving
     * steps from the held photo itself, back up in doubling steps, so
     * the blur is smooth instead of a blocky thumbnail stretched wide.
     */
    private fun blurred(
        source: Bitmap,
        amount: Float,
        splitPhoto: Boolean = false,
    ): Bitmap {
        val quantised = quantisedBlur(amount)
        if (quantised <= 0.01f) return source
        val cached = if (splitPhoto) blurredSplitPhoto else blurredBackdrop
        val cachedFor = if (splitPhoto) blurredSplitPhotoFor else blurredBackdropFor
        val cachedAmount = if (splitPhoto) {
            blurredSplitPhotoAmount
        } else {
            blurredBackdropAmount
        }
        if (cached != null && cachedFor === source &&
            cachedAmount == quantised
        ) {
            return cached
        }
        // The result is capped at 960px, so the walk starts from a copy
        // no larger than that needs: stepping a 4096px photo down on the
        // preview thread for every blur step was pure waste.
        val heldCapped = blurCapped
        val capped = if (maxOf(source.width, source.height) <= 1280) {
            source
        } else if (heldCapped != null && blurCappedFor === source) {
            heldCapped
        } else {
            val capScale = 1280f / maxOf(source.width, source.height)
            Bitmap.createScaledBitmap(
                source,
                (source.width * capScale).roundToInt().coerceAtLeast(1),
                (source.height * capScale).roundToInt().coerceAtLeast(1),
                true,
            ).also {
                blurCappedFor = source
                blurCapped = it
            }
        }
        val smallSide = (240f - quantised * 216f).roundToInt().coerceAtLeast(16)
        val downScale = smallSide.toFloat() / maxOf(capped.width, capped.height)
        val smallW = (capped.width * downScale).roundToInt().coerceAtLeast(1)
        val smallH = (capped.height * downScale).roundToInt().coerceAtLeast(1)
        val upScale = minOf(1f, 960f / maxOf(capped.width, capped.height).toFloat())
        val outW = (capped.width * upScale).roundToInt().coerceAtLeast(1)
        val outH = (capped.height * upScale).roundToInt().coerceAtLeast(1)
        val result = steppedScale(steppedScale(capped, smallW, smallH), outW, outH)
        if (splitPhoto) {
            blurredSplitPhoto = result
            blurredSplitPhotoFor = source
            blurredSplitPhotoAmount = quantised
        } else {
            blurredBackdrop = result
            blurredBackdropFor = source
            blurredBackdropAmount = quantised
        }
        return result
    }

    private fun drawCover(
        canvas: Canvas,
        bitmap: Bitmap,
        w: Float,
        h: Float,
        scale: Float = 1f,
        shiftX: Float = 0f,
        colorFilter: ColorMatrixColorFilter? = null,
    ) {
        // Cover, never letterboxed: the user's framing scale only ever
        // crops closer, and the shift slides the crop across the photo
        // without opening a gap at either edge.
        val frame = posterCoverFrame(w, h, bitmap.width, bitmap.height, scale, shiftX)
        drawCoverInto(canvas, bitmap, frame, colorFilter)
    }

    /** [bitmap] blitted into a cover [frame] of left, top, right, bottom. */
    private fun drawCoverInto(
        canvas: Canvas,
        bitmap: Bitmap,
        frame: FloatArray,
        colorFilter: ColorMatrixColorFilter? = null,
    ) {
        // Filtered at full colour depth. No dither: the blit lands in
        // an ARGB_8888 frame at the same depth it left, so dithering
        // only bought a per pixel noise pass in software.
        facePaint.colorFilter = colorFilter
        canvas.drawBitmap(
            bitmap, null,
            RectF(frame[0], frame[1], frame[2], frame[3]),
            facePaint,
        )
        facePaint.colorFilter = null
    }

    /**
     * The rectangle the split photo stands in at [w] by [h], under its
     * own free size and travel at the same quantised steps the
     * background cache key names. The split photo's two layers both
     * map through this one rectangle, the photo drawn into it whole
     * and the subject laid into its bounds inside it, so resizing or
     * carrying the photo moves both layers together and they can
     * never separate. Below the cover size the whole photo stands
     * inside the frame over the chosen ground; the restored photo
     * keeps its own cover framing and never reads this transform.
     */
    private fun splitPhotoFrame(w: Float, h: Float): FloatArray? {
        val photo = scene.photo ?: return null
        return posterSplitPhotoFrame(
            w, h, photo.width, photo.height,
            scale = splitScaleStep() / 200f,
            offsetX = splitOffsetXStep() / 400f,
            offsetY = splitOffsetYStep() / 400f,
        )
    }

    // ---- Cards ------------------------------------------------------------

    /**
     * One card's place in a frame of [width] by [height]: centre, size and
     * tilt, with the user's drag and pinch already applied. The editor hit
     * tests against these very frames, so a finger lands where the card is.
     */
    internal data class CardFrame(
        val videoId: String,
        val centerX: Float,
        val centerY: Float,
        val width: Float,
        val height: Float,
        val rotation: Float,
        /** The card's own turn around its vertical axis, in degrees. */
        val tilt3d: Float = 0f,
    )

    internal fun cardFrames(w: Float, h: Float): List<CardFrame> {
        // One scene snapshot for the whole placement: a hit test on the
        // editor thread and a frame on the render thread can interleave
        // freely and each still places one consistent deck.
        val scene = this.scene
        val count = scene.songs.size.coerceAtLeast(1)
        val wide = w > h * 1.05f
        // One tall player card at every count: a square sleeve over the
        // title, progress and transport, never a wide crop of the artwork.
        val aspect = 1.42f
        val widthShare = when {
            wide -> 0.40f
            count == 1 -> 0.84f
            count == 2 -> 0.78f
            else -> 0.72f
        }
        val heightShare = when (count) {
            1 -> 0.80f
            2 -> 0.74f
            else -> 0.68f
        }
        val cardW = minOf(w * widthShare, h * heightShare / aspect)
        val cardH = cardW * aspect
        val anchorX = if (wide && scene.personInFront) w * 0.40f else w * 0.50f
        val anchorY = when {
            wide -> h * 0.50f
            // The split photo stands where the restored photo stood, so
            // the deck keeps its anchor while the layers are split even
            // though the photo is no longer the backdrop itself.
            scene.personInFront || scene.splitActive || scene.backdrop != null -> h * 0.40f
            else -> h * 0.47f
        }
        // The seeded shares behind the jitter, rolled once per seed,
        // scatter and count. Placing the deck runs on every preview
        // frame and every hit test; a fresh Random and its three
        // rolls a card were small, constant and pointless.
        val jitter = synchronized(deckLock) {
            if (deckSeed != scene.design.seed || deckScatter != scene.design.scatter ||
                deckJitter.size < scene.songs.size
            ) {
                deckSeed = scene.design.seed
                deckScatter = scene.design.scatter
                val random = Random(scene.design.seed)
                deckJitter = List(scene.songs.size) {
                    floatArrayOf(random.nextFloat(), random.nextFloat(), random.nextFloat())
                }
            }
            deckJitter
        }
        return scene.songs.mapIndexed { index, song ->
            // A fanned deck: the lead card in front, the rest peeking out
            // behind it at alternating tilts, ready to be dragged apart.
            val fanSign = if (index % 2 == 0) 1f else -1f
            val shares = jitter[index]
            val jitterX = (shares[0] - 0.5f) * w * 0.05f * scene.design.scatter
            val jitterY = (shares[1] - 0.5f) * h * 0.03f * scene.design.scatter
            val tilt = fanSign * index * 2.6f * scene.design.scatter +
                (shares[2] - 0.5f) * 5f * scene.design.scatter -
                3.5f * scene.design.scatter
            val deckScale = 1f - index * 0.045f
            val transform = scene.cardTransforms[song.videoId] ?: PosterCardTransform()
            CardFrame(
                videoId = song.videoId,
                centerX = anchorX + fanSign * index * w * 0.045f + jitterX +
                    transform.offsetX * w,
                centerY = anchorY - index * h * 0.028f + jitterY + transform.offsetY * h,
                width = cardW * deckScale * transform.scale,
                height = cardH * deckScale * transform.scale,
                rotation = tilt + transform.rotation,
                tilt3d = transform.tilt3d,
            )
        }
    }

    private fun drawCards(
        canvas: Canvas,
        w: Float,
        h: Float,
        timeSeconds: Float,
        frames: List<CardFrame>,
        frontOfPhoto: Boolean,
    ) {
        // Back of the deck first, so the lead card floats in front.
        for (index in frames.indices.reversed()) {
            val frame = frames[index]
            val transform = scene.cardTransforms[frame.videoId] ?: PosterCardTransform()
            if (transform.resolvedFrontOfPhoto() != frontOfPhoto) continue
            val bob = sin(timeSeconds * (2f * PI.toFloat() / 3.6f) + index * 1.3f) * h * 0.006f
            val sway = sin(timeSeconds * 0.8f + index * 1.7f) * 0.55f
            canvas.save()
            canvas.translate(frame.centerX, frame.centerY + bob)
            canvas.rotate(frame.rotation + sway)
            // A soft shadow from translucent layers instead of a shadow
            // layer: a software blur under every card, every frame, was a
            // measurable share of the preview's cost. The layers are the
            // card's own rounded shape grown a little at a time and
            // lightening as they grow, so the shadow feathers out around
            // the silhouette it belongs to and never ends in a hard slab
            // leaking out below the card.
            // The shadow is a cached sprite of the card's own rounded
            // silhouette grown in feathered layers, blitted under the
            // card. Four full-card round rects per card per frame was
            // the preview's largest overdraw after the background.
            fun castShadow(offsetX: Float, offsetY: Float, strength: Float) {
                val sprite = shadowSprite(frame.width, frame.height, strength)
                val expand = frame.width * 0.034f
                cardRect.set(
                    -frame.width / 2f - expand + offsetX,
                    -frame.height / 2f - expand + offsetY,
                    frame.width / 2f + expand + offsetX,
                    frame.height / 2f + expand + offsetY,
                )
                canvas.drawBitmap(sprite, null, cardRect, blitPaint)
            }
            if (transform.tilt3d == 0f) {
                castShadow(0f, frame.height * 0.014f, 1f)
            }
            // The card's own 3D turn, projected for real: the near edge
            // stands taller, the far edge falls away, and the whole card
            // narrows as it turns. The focal length rides on the card width,
            // so the preview and the export project identically. This
            // projection, and where the card sits under it, is unchanged.
            if (transform.tilt3d != 0f) {
                canvas.concat(perspectiveMatrix(frame.width, frame.height, transform.tilt3d))
                // A turned card casts its shadow in its own projected
                // shape, thrown a little down and away from the edge that
                // stands toward the viewer, deepening as the turn grows.
                // Drawn inside the projection, behind the card itself, so
                // every layer is the turned silhouette: the shadow hugs
                // the shape the card actually occupies, near edge taller
                // and far edge fallen away, with no flat rectangle
                // escaping underneath it.
                val turnStrength = (kotlin.math.abs(transform.tilt3d) / 45f)
                    .coerceIn(0f, 1f)
                val castX = (if (transform.tilt3d > 0f) 1f else -1f) *
                    frame.width * (0.010f + 0.018f * turnStrength)
                val castY = frame.height * (0.012f + 0.010f * turnStrength)
                castShadow(castX, castY, 0.85f + 0.45f * turnStrength)
            }
            canvas.translate(-frame.width / 2f, -frame.height / 2f)
            // The card's face from its cache: the bob, sway, shadow and
            // 3D projection above still run every frame exactly as
            // before, but the gradients, sleeve, sheen and type inside
            // the card are drawn once per choice, not once per frame.
            val face = cardFace(index, frame)
            cardRect.set(0f, 0f, frame.width, frame.height)
            canvas.drawBitmap(face, null, cardRect, facePaint)
            // The card's animated finish over its face, inside the same
            // placement and 3D projection and on the same clock, so the
            // preview, still, GIF, motion photo and video all carry the
            // identical effect at the identical moment. It is never part
            // of the cached face: the face stands still, the finish moves.
            drawCardEffect(canvas, frame, index, timeSeconds)
            canvas.restore()
        }
    }

    /**
     * One card shadow at a size bucket: the card silhouette grown in
     * four lightening layers, widest and palest first, so the shadow
     * feathers around the shape it belongs to. Held in a small bounded
     * cache; the bob, sway and 3D projection still move it every frame.
     */
    private fun shadowSprite(cardW: Float, cardH: Float, strength: Float): Bitmap {
        val bucketW = ((cardW / 8f).roundToInt() * 8).coerceAtLeast(8)
        val bucketH = ((cardH / 8f).roundToInt() * 8).coerceAtLeast(8)
        val key = ShadowKey(bucketW, bucketH, (strength * 10f).roundToInt())
        shadowCache[key]?.let { return it }
        val expand = bucketW * 0.034f
        val sprite = Bitmap.createBitmap(
            (bucketW + expand * 2f).roundToInt().coerceAtLeast(1),
            (bucketH + expand * 2f).roundToInt().coerceAtLeast(1),
            Bitmap.Config.ARGB_8888,
        )
        val canvas = Canvas(sprite)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val radius = bucketW * 0.075f
        val layers = floatArrayOf(0.030f, 0.021f, 0.013f, 0.006f)
        val alphas = intArrayOf(0x14, 0x20, 0x2E, 0x3D)
        for (i in layers.indices) {
            val grow = bucketW * layers[i]
            val inset = expand - grow
            paint.color = ((alphas[i] * strength).roundToInt().coerceIn(0, 255) shl 24)
            canvas.drawRoundRect(
                RectF(inset, inset, sprite.width - inset, sprite.height - inset),
                radius + grow, radius + grow, paint,
            )
        }
        shadowCache[key] = sprite
        while (shadowCache.size > 8) {
            val eldest = shadowCache.entries.iterator()
            if (!eldest.hasNext()) break
            eldest.next()
            eldest.remove()
        }
        return sprite
    }

    /**
     * A turn of [tiltDegrees] around the vertical axis through the card's
     * centre, as a perspective mapping of its four corners. Positive turns
     * bring the left edge toward the viewer.
     */
    private fun perspectiveMatrix(cardW: Float, cardH: Float, tiltDegrees: Float): Matrix {
        val turn = Math.toRadians(tiltDegrees.toDouble())
        val cosTurn = cos(turn).toFloat()
        val sinTurn = sin(turn).toFloat()
        val focal = cardW * 2.4f
        val halfW = cardW / 2f
        val halfH = cardH / 2f
        fun project(x: Float, y: Float): Pair<Float, Float> {
            // Depth grows away from the viewer on the side turning back.
            val depth = -x * sinTurn
            val scale = focal / (focal + depth)
            return (x * cosTurn * scale) to (y * scale)
        }
        val corners = listOf(
            -halfW to -halfH, halfW to -halfH, halfW to halfH, -halfW to halfH,
        )
        val src = FloatArray(8)
        val dst = FloatArray(8)
        corners.forEachIndexed { index, (x, y) ->
            src[index * 2] = x
            src[index * 2 + 1] = y
            val (px, py) = project(x, y)
            dst[index * 2] = px
            dst[index * 2 + 1] = py
        }
        return Matrix().apply { setPolyToPoly(src, 0, dst, 0, 4) }
    }

    /**
     * One card's finished face at [frame]'s size, from the cache when
     * nothing it reads has changed. The key names everything the face
     * depends on: the song, its sleeve bitmap, the surface, the 3D
     * shading angle in half degrees, the typeface, the palette and the
     * size in eight pixel steps, so a pinch or a slider drag reuses
     * the face between steps instead of repainting it per tick; the
     * blit scales the held face to the exact frame either way, so a
     * step is a whisper of softness, never a jump in place. The 3D
     * shading angle steps by two degrees for the same reason. The
     * projection and the shadow are not part of the face and are
     * never cached.
     */
    private fun cardFace(index: Int, frame: CardFrame): Bitmap {
        val song = scene.songs[index]
        val transform = scene.cardTransforms[song.videoId] ?: PosterCardTransform()
        val style = transform.resolvedStyle(scene.design)
        val bucketW = ((frame.width / 8f).roundToInt() * 8).coerceAtLeast(8)
        val bucketH = ((frame.height / 8f).roundToInt() * 8).coerceAtLeast(8)
        val sleeve = artwork[song.videoId]
        // A structured key compared field by field: building a joined
        // string for every card on every frame was allocation the
        // preview paid sixty times a second for no new information.
        val key = CardFaceKey(
            song.videoId, index, bucketW, bucketH, style,
            (transform.tilt3d / 2f).roundToInt(),
            sleeve,
            song.title, song.artist, song.durationText,
            scene.design.font, scene.importedFontPath,
            accent, palette[index % palette.size],
        )
        cardCache[key]?.let { return it }
        val face = Bitmap.createBitmap(bucketW, bucketH, Bitmap.Config.ARGB_8888)
        drawCard(Canvas(face), bucketW.toFloat(), bucketH.toFloat(), index)
        cardCache[key] = face
        while (cardCache.size > 10) {
            val eldest = cardCache.entries.iterator()
            if (!eldest.hasNext()) break
            eldest.next()
            eldest.remove()
        }
        return face
    }

    private fun drawCard(canvas: Canvas, cardW: Float, cardH: Float, index: Int) {
        val song = scene.songs[index]
        val radius = cardW * 0.075f
        val rect = RectF(0f, 0f, cardW, cardH)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val style = (scene.cardTransforms[song.videoId] ?: PosterCardTransform())
            .resolvedStyle(scene.design)
        // The shading and slab edge in two degree steps, matching the
        // face cache key, so a tilt slider drag repaints the face in
        // steps instead of on every tick. The projection itself, drawn
        // outside the face, still turns continuously.
        val tilt3d = ((scene.cardTransforms[song.videoId]?.tilt3d ?: 0f) / 2f)
            .roundToInt() * 2f
        // The card's thickness, peeking out on the side turning away, so a
        // turned card reads as a slab floating over the poster.
        if (tilt3d != 0f) {
            val edge = cardW * 0.014f * kotlin.math.abs(sin(Math.toRadians(tilt3d.toDouble()))).toFloat()
            val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xE614141C.toInt() }
            val shift = if (tilt3d > 0f) edge else -edge
            canvas.drawRoundRect(
                RectF(rect.left + shift, rect.top, rect.right + shift, rect.bottom),
                radius, radius, edgePaint,
            )
        }
        when (style) {
            PosterCardStyle.PLAYER -> {
                paint.shader = LinearGradient(
                    0f, 0f, cardW * 0.35f, cardH,
                    intArrayOf(0xF72A2A35.toInt(), 0xF7121219.toInt()),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP,
                )
                canvas.drawRoundRect(rect, radius, radius, paint)
                paint.shader = null
            }
            PosterCardStyle.GLASS -> {
                // Liquid glass: a pale translucent wash at the top falling
                // into a dark tint at the foot, so the background glows
                // through the sleeve end while the white type at the bottom
                // keeps its contrast over any photo. The same drawing backs
                // the preview and every export, so the glass matches.
                paint.shader = LinearGradient(
                    0f, 0f, cardW * 0.25f, cardH,
                    intArrayOf(
                        0x59FFFFFF,
                        0x331E1E28,
                        0x8C0C0C12.toInt(),
                        0xB30A0A10.toInt(),
                    ),
                    floatArrayOf(0f, 0.38f, 0.72f, 1f),
                    Shader.TileMode.CLAMP,
                )
                canvas.drawRoundRect(rect, radius, radius, paint)
                paint.shader = null
                drawThickGlass(canvas, cardW, cardH, radius)
            }
            PosterCardStyle.SOLID -> {
                val base = dim(palette[index % palette.size], 0.34f)
                paint.shader = LinearGradient(
                    0f, 0f, cardW, cardH,
                    intArrayOf(lighten(base, 1.35f), base),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP,
                )
                canvas.drawRoundRect(rect, radius, radius, paint)
                paint.shader = null
            }
            PosterCardStyle.OUTLINE -> {
                paint.color = 0x8C0B0B12.toInt()
                canvas.drawRoundRect(rect, radius, radius, paint)
            }
            PosterCardStyle.MINIMAL -> {
                paint.color = 0x590B0B12.toInt()
                canvas.drawRoundRect(rect, radius, radius, paint)
            }
        }
        // The specular sweep liquid glass carries: a soft diagonal band of
        // light across the top, clipped to the card, strongest on glass and
        // a whisper on the other surfaces.
        run {
            val sheenAlpha = if (style == PosterCardStyle.GLASS) 64 else 26
            val sheen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, cardW, cardH * 0.62f,
                    intArrayOf(
                        ColorUtils.setAlphaComponent(Color.WHITE, sheenAlpha),
                        ColorUtils.setAlphaComponent(Color.WHITE, sheenAlpha / 3),
                        0x00FFFFFF,
                    ),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.save()
            val clip = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }
            canvas.clipPath(clip)
            canvas.drawRect(rect, sheen)
            canvas.restore()
        }
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = (cardW * 0.0045f).coerceAtLeast(1f)
        paint.color = when (style) {
            PosterCardStyle.OUTLINE -> 0xE6FFFFFF.toInt()
            PosterCardStyle.GLASS -> 0x99FFFFFF.toInt()
            PosterCardStyle.MINIMAL -> 0x40FFFFFF
            else -> 0x59FFFFFF
        }
        canvas.drawRoundRect(rect, radius, radius, paint)
        // The bright inner rim along the top edge, where glass catches light.
        if (style == PosterCardStyle.GLASS) {
            val inset = (cardW * 0.006f).coerceAtLeast(1f)
            paint.strokeWidth = (cardW * 0.0035f).coerceAtLeast(1f)
            paint.color = 0xB3FFFFFF.toInt()
            canvas.drawRoundRect(
                RectF(inset, inset, cardW - inset, cardH - inset),
                radius - inset, radius - inset, paint,
            )
        }
        paint.style = Paint.Style.FILL
        // Light falls across a turned card: the far edge shades down, the
        // near edge catches a soft highlight, so the 3D turn reads at once.
        if (tilt3d != 0f) {
            val strength = (kotlin.math.abs(tilt3d) / 45f).coerceIn(0f, 1f)
            val darkAlpha = (strength * 92).roundToInt()
            val lightAlpha = (strength * 54).roundToInt()
            val shade = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, cardW, 0f,
                    if (tilt3d > 0f) {
                        intArrayOf(
                            ColorUtils.setAlphaComponent(Color.WHITE, lightAlpha),
                            0x00000000,
                            ColorUtils.setAlphaComponent(Color.BLACK, darkAlpha),
                        )
                    } else {
                        intArrayOf(
                            ColorUtils.setAlphaComponent(Color.BLACK, darkAlpha),
                            0x00000000,
                            ColorUtils.setAlphaComponent(Color.WHITE, lightAlpha),
                        )
                    },
                    floatArrayOf(0f, 0.5f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRoundRect(rect, radius, radius, shade)
        }

        val pad = cardW * 0.065f
        val artW = cardW - pad * 2f
        // The sleeve keeps its own square shape, centre cropped, so faces
        // and type on the artwork are never squashed into a wide band. The
        // room under it is reserved first, so the square always fits.
        val belowArt = cardW * 0.485f
        val artH = minOf(artW, (cardH - pad - belowArt).coerceAtLeast(cardW * 0.30f))
        drawArtworkRect(canvas, artwork[song.videoId], song.title, pad, pad, artW, artH)

        val textW = cardW - pad * 2f
        var y = pad + artH + cardW * 0.108f
        val titlePaint = textPaint(cardW * 0.074f, Color.WHITE, bold = true)
        val artistPaint = textPaint(cardW * 0.056f, 0xD9FFFFFF.toInt())
        if (style == PosterCardStyle.GLASS || style == PosterCardStyle.MINIMAL ||
            style == PosterCardStyle.OUTLINE
        ) {
            // White type over a translucent surface gets a soft shadow, so it
            // reads over a bright photo as well as a dark one.
            titlePaint.setShadowLayer(cardW * 0.012f, 0f, cardW * 0.004f, 0x99000000.toInt())
            artistPaint.setShadowLayer(cardW * 0.010f, 0f, cardW * 0.003f, 0x99000000.toInt())
        }
        canvas.drawText(ellipsised(song.title, titlePaint, textW), pad, y, titlePaint)
        y += cardW * 0.080f
        val artistLine = song.artist.takeIf { it.isNotBlank() } ?: "LilyBloom Music"
        canvas.drawText(ellipsised(artistLine, artistPaint, textW), pad, y, artistPaint)

        // Progress stands still on the card, in the preview and in every
        // export alike: a poster is a moment in the song, not a player
        // counting through it. Each card rests at its own point, with the
        // song's own length beside it.
        y += cardW * 0.062f
        val duration = parseClock(song.durationText)
        val fraction = 0.22f + (index * 0.17f) % 0.5f
        val trackH = (cardW * 0.013f).coerceAtLeast(2f)
        paint.color = 0x47FFFFFF
        canvas.drawRoundRect(RectF(pad, y, pad + textW, y + trackH), trackH, trackH, paint)
        paint.color = accent
        canvas.drawRoundRect(
            RectF(pad, y, pad + textW * fraction, y + trackH), trackH, trackH, paint,
        )
        canvas.drawCircle(pad + textW * fraction, y + trackH / 2f, cardW * 0.016f, paint)
        y += cardW * 0.050f
        val timePaint = textPaint(cardW * 0.041f, 0xB3FFFFFF.toInt())
        canvas.drawText(formatClock(((duration ?: 210) * fraction).roundToInt()), pad, y, timePaint)
        val total = song.durationText?.takeIf { it.isNotBlank() } ?: formatClock(duration ?: 210)
        canvas.drawText(total, pad + textW - timePaint.measureText(total), y, timePaint)

        // Transport: previous, pause, next, drawn as shapes, never emoji.
        val controlsY = cardH - pad - cardW * 0.055f
        drawSkip(canvas, cardW * 0.30f, controlsY, cardW * 0.052f, forward = false)
        paint.color = accent
        canvas.drawCircle(cardW / 2f, controlsY, cardW * 0.075f, paint)
        paint.color = Color.WHITE
        val barW = cardW * 0.020f
        val barH = cardW * 0.068f
        canvas.drawRoundRect(
            RectF(cardW / 2f - barW * 1.55f, controlsY - barH / 2f,
                cardW / 2f - barW * 0.55f, controlsY + barH / 2f),
            barW / 2f, barW / 2f, paint,
        )
        canvas.drawRoundRect(
            RectF(cardW / 2f + barW * 0.55f, controlsY - barH / 2f,
                cardW / 2f + barW * 1.55f, controlsY + barH / 2f),
            barW / 2f, barW / 2f, paint,
        )
        drawSkip(canvas, cardW * 0.70f, controlsY, cardW * 0.052f, forward = true)
    }

    /**
     * The glass card inside thick glass: a deep bevelled rim the content
     * sits within, drawn once into the cached card face so the preview
     * and every export blit it for free. The rim catches light on its
     * top and left edges, falls into shade at the foot, refracts a
     * bright inner line where the glass thickness ends, and throws one
     * soft specular streak across the upper corner. Every layer is a
     * stroke or a clipped gradient inside the face cache; nothing here
     * runs per frame.
     */
    private fun drawThickGlass(canvas: Canvas, cardW: Float, cardH: Float, radius: Float) {
        val rect = RectF(0f, 0f, cardW, cardH)
        val clip = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(clip)
        // The thickness itself: a band of pale glass around the edge,
        // brighter where light enters at the top, deeper at the foot.
        val band = cardW * 0.030f
        val bandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = band * 2f
            shader = LinearGradient(
                0f, 0f, cardW * 0.4f, cardH,
                intArrayOf(0x66FFFFFF, 0x1AFFFFFF, 0x14000000, 0x40000000),
                floatArrayOf(0f, 0.35f, 0.72f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRoundRect(rect, radius, radius, bandPaint)
        // Refraction line where the thick rim ends and the face begins:
        // a bright inner edge with a hair of shade just inside it.
        val inner = band
        val refract = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (cardW * 0.004f).coerceAtLeast(1f)
            shader = LinearGradient(
                0f, 0f, cardW, cardH,
                intArrayOf(0xCCFFFFFF.toInt(), 0x33FFFFFF, 0x59FFFFFF),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRoundRect(
            RectF(inner, inner, cardW - inner, cardH - inner),
            (radius - inner).coerceAtLeast(1f), (radius - inner).coerceAtLeast(1f),
            refract,
        )
        val innerShade = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (cardW * 0.010f).coerceAtLeast(1f)
            color = 0x26000000
        }
        val shadeInset = inner + cardW * 0.008f
        canvas.drawRoundRect(
            RectF(shadeInset, shadeInset, cardW - shadeInset, cardH - shadeInset),
            (radius - shadeInset).coerceAtLeast(1f),
            (radius - shadeInset).coerceAtLeast(1f),
            innerShade,
        )
        // Specular streak across the upper corner of the rim, and a
        // caustic glow pooled along the foot where the glass bends light.
        val specular = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, cardW * 0.85f, cardH * 0.42f,
                intArrayOf(0x59FFFFFF, 0x14FFFFFF, 0x00FFFFFF),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, cardW, cardH * 0.42f, specular)
        val caustic = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cardW * 0.5f, cardH * 1.02f, cardW * 0.62f,
                intArrayOf(0x2EFFFFFF, 0x00FFFFFF),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(cardW * 0.5f, cardH * 1.02f, cardW * 0.62f, caustic)
        canvas.restore()
        // The outer rim light: brightest along the top edge, present all
        // the way round so the slab reads against any background.
        val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (cardW * 0.006f).coerceAtLeast(1f)
            shader = LinearGradient(
                0f, 0f, 0f, cardH,
                intArrayOf(0xE6FFFFFF.toInt(), 0x4DFFFFFF, 0x80FFFFFF.toInt()),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        val rimInset = rim.strokeWidth / 2f
        canvas.drawRoundRect(
            RectF(rimInset, rimInset, cardW - rimInset, cardH - rimInset),
            radius - rimInset, radius - rimInset, rim,
        )
    }

    /**
     * One card's animated finish over its face, clipped to the card's
     * own rounded shape and driven by [timeSeconds] at the card's own
     * intensity and speed. Every card in the deck runs a little out of
     * step with its neighbours, so the fan never pulses as one. At
     * speed zero the finish holds still at its resting pose; the still
     * image, GIF, motion photo and video read the same clock the
     * preview does, so the file matches the screen frame for frame.
     */
    private fun drawCardEffect(
        canvas: Canvas,
        frame: CardFrame,
        index: Int,
        timeSeconds: Float,
    ) {
        val transform = scene.cardTransforms[frame.videoId] ?: PosterCardTransform()
        val effect = transform.resolvedEffect(scene.design)
        if (effect == PosterCardEffect.NONE) return
        val intensity = transform.resolvedEffectIntensity(scene.design)
        if (intensity <= 0f) return
        val speed = transform.resolvedEffectSpeed(scene.design)
        val cardW = frame.width
        val cardH = frame.height
        val radius = cardW * 0.075f
        val rect = RectF(0f, 0f, cardW, cardH)
        // The card's own moment: neighbours offset, speed scales time.
        val t = timeSeconds * speed + index * 0.83f
        canvas.save()
        clipPath.reset()
        clipPath.addRoundRect(rect, radius, radius, Path.Direction.CW)
        canvas.clipPath(clipPath)
        when (effect) {
            PosterCardEffect.NONE -> Unit
            PosterCardEffect.GLASS_SHINE -> drawGlassShine(canvas, cardW, cardH, t, intensity)
            PosterCardEffect.BUBBLES -> drawCardBubbles(canvas, cardW, cardH, t, intensity, index)
            PosterCardEffect.HOLOGRAM -> drawHologram(canvas, cardW, cardH, t, intensity)
            PosterCardEffect.RIM -> drawRimLight(canvas, rect, radius, cardW, t, intensity)
            PosterCardEffect.MATTE -> drawMatte(canvas, rect, radius, cardW, cardH, intensity)
        }
        canvas.restore()
        // The rim's outer glow lives outside the clip, around the edge.
        if (effect == PosterCardEffect.RIM) {
            drawRimGlow(canvas, rect, radius, cardW, t, intensity)
        }
    }

    /**
     * A band of light looping diagonally across the card, bright at its
     * heart and feathered at both edges, with a thinner companion band
     * behind it: liquid glass catching the light as it floats.
     */
    private fun drawGlassShine(
        canvas: Canvas,
        cardW: Float,
        cardH: Float,
        t: Float,
        intensity: Float,
    ) {
        // One sweep every 3.2 seconds at speed one, resting off-card
        // for the last stretch of the loop so the shine breathes. The
        // loop starts a third in, so the still image and the motion
        // photo's key frame already carry the shine on the card.
        val phase = ((t / 3.2f + 0.35f) % 1f + 1f) % 1f
        val travel = -0.55f + phase * 2.1f
        val centerX = cardW * travel
        val band = cardW * 0.34f
        val peak = (120 * intensity).roundToInt().coerceIn(0, 255)
        canvas.save()
        canvas.rotate(-16f, cardW / 2f, cardH / 2f)
        val paint = effectPaint.apply {
            style = Paint.Style.FILL
            shader = LinearGradient(
                centerX - band, 0f, centerX + band, 0f,
                intArrayOf(
                    0x00FFFFFF,
                    ColorUtils.setAlphaComponent(Color.WHITE, peak / 3),
                    ColorUtils.setAlphaComponent(Color.WHITE, peak),
                    ColorUtils.setAlphaComponent(Color.WHITE, peak / 3),
                    0x00FFFFFF,
                ),
                floatArrayOf(0f, 0.34f, 0.5f, 0.66f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(centerX - band, -cardH * 0.35f, centerX + band, cardH * 1.35f, paint)
        val thinBand = cardW * 0.07f
        val thinX = centerX + band * 1.25f
        paint.shader = LinearGradient(
            thinX - thinBand, 0f, thinX + thinBand, 0f,
            intArrayOf(
                0x00FFFFFF,
                ColorUtils.setAlphaComponent(Color.WHITE, peak / 2),
                0x00FFFFFF,
            ),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(thinX - thinBand, -cardH * 0.35f, thinX + thinBand, cardH * 1.35f, paint)
        paint.shader = null
        canvas.restore()
    }

    /**
     * Soft bubbles rising inside the card and looping back to the foot,
     * each with a bright rim and a small highlight. Layout is a hash of
     * the bubble's number, so no list is built or held per frame and
     * every export frame places them exactly where the preview did.
     */
    private fun drawCardBubbles(
        canvas: Canvas,
        cardW: Float,
        cardH: Float,
        t: Float,
        intensity: Float,
        index: Int,
    ) {
        val count = (10 + 14 * intensity).roundToInt()
        val fill = effectPaint.apply { style = Paint.Style.FILL; shader = null }
        val rim = effectPaint2.apply { style = Paint.Style.STROKE; shader = null }
        for (i in 0 until count) {
            // Deterministic pseudo-random shares from the bubble number.
            val seedA = fract(sin((i * 127.1f + index * 311.7f)) * 43758.547f)
            val seedB = fract(sin((i * 269.5f + index * 183.3f)) * 28001.838f)
            val seedC = fract(sin((i * 113.5f + index * 271.9f)) * 12543.123f)
            val radius = cardW * (0.016f + seedC * 0.042f)
            val riseRate = 0.05f + seedB * 0.075f
            val yShare = 1f - fract(seedA + t * riseRate)
            val wobble = sin(t * (1.1f + seedB) + i * 1.7f) * cardW * 0.012f
            val x = cardW * (0.08f + seedB * 0.84f) + wobble
            val y = cardH * yShare
            // Bubbles fade in at the foot and out at the top of the loop.
            val fade = sin(yShare * PI.toFloat()).coerceIn(0f, 1f)
            val alpha = ((36 + 90 * seedC) * intensity * fade).roundToInt()
                .coerceIn(0, 255)
            if (alpha <= 0) continue
            fill.shader = RadialGradient(
                x - radius * 0.35f, y - radius * 0.35f, radius * 1.25f,
                intArrayOf(
                    ColorUtils.setAlphaComponent(Color.WHITE, alpha / 2),
                    ColorUtils.setAlphaComponent(accent, alpha / 3),
                    ColorUtils.setAlphaComponent(Color.WHITE, 0),
                ),
                floatArrayOf(0f, 0.72f, 1f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawCircle(x, y, radius, fill)
            rim.color = ColorUtils.setAlphaComponent(Color.WHITE, alpha)
            rim.strokeWidth = (cardW * 0.0035f).coerceAtLeast(1f)
            canvas.drawCircle(x, y, radius, rim)
            fill.shader = null
            fill.color = ColorUtils.setAlphaComponent(Color.WHITE, (alpha * 1.4f).roundToInt().coerceIn(0, 255))
            canvas.drawCircle(
                x - radius * 0.38f, y - radius * 0.42f,
                (radius * 0.20f).coerceAtLeast(1f), fill,
            )
        }
    }

    /**
     * Iridescent foil: a rainbow wash whose hues travel with time under
     * fine diagonal lines that drift the other way, the way a
     * holographic card turns in the hand. Kept translucent so the
     * sleeve and type stay legible under the foil.
     */
    private fun drawHologram(
        canvas: Canvas,
        cardW: Float,
        cardH: Float,
        t: Float,
        intensity: Float,
    ) {
        val alpha = (64 * intensity).roundToInt().coerceIn(0, 255)
        val hueBase = (t * 36f) % 360f
        val colours = IntArray(6) { step ->
            val hsl = floatArrayOf((hueBase + step * 60f) % 360f, 0.85f, 0.68f)
            ColorUtils.setAlphaComponent(ColorUtils.HSLToColor(hsl), alpha)
        }
        val paint = effectPaint.apply {
            style = Paint.Style.FILL
            shader = LinearGradient(
                // The wash sways rather than jumps, so the foil never
                // pops back to its start mid-loop.
                -cardW * 0.4f + (0.5f + 0.5f * sin(t * 0.35f)) * cardW * 0.8f, 0f,
                cardW * 1.2f, cardH,
                colours,
                floatArrayOf(0f, 0.2f, 0.4f, 0.6f, 0.8f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, cardW, cardH, paint)
        // Fine foil lines drifting against the wash.
        val linePaint = effectPaint2.apply {
            style = Paint.Style.STROKE
            shader = null
            color = ColorUtils.setAlphaComponent(
                Color.WHITE, (34 * intensity).roundToInt().coerceIn(0, 255),
            )
            strokeWidth = (cardW * 0.004f).coerceAtLeast(1f)
        }
        val spacing = cardW * 0.09f
        val drift = (t * cardW * 0.03f) % spacing
        var x = -cardH * 0.5f + drift
        while (x < cardW + cardH * 0.5f) {
            canvas.drawLine(x, cardH, x + cardH * 0.5f, 0f, linePaint)
            x += spacing
        }
        // A soft specular streak so the foil still reads as a surface.
        val streakX = cardW * (0.5f + 0.34f * sin(t * 0.7f))
        val streak = effectPaint.apply {
            style = Paint.Style.FILL
            shader = LinearGradient(
                streakX - cardW * 0.22f, 0f, streakX + cardW * 0.22f, 0f,
                intArrayOf(
                    0x00FFFFFF,
                    ColorUtils.setAlphaComponent(
                        Color.WHITE, (52 * intensity).roundToInt().coerceIn(0, 255),
                    ),
                    0x00FFFFFF,
                ),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, cardW, cardH, streak)
        streak.shader = null
    }

    /** The bright inner rim: accent light running around the edge. */
    private fun drawRimLight(
        canvas: Canvas,
        rect: RectF,
        radius: Float,
        cardW: Float,
        t: Float,
        intensity: Float,
    ) {
        val pulse = 0.78f + 0.22f * sin(t * 1.9f)
        val paint = effectPaint.apply {
            style = Paint.Style.STROKE
            shader = LinearGradient(
                0f, 0f, rect.width(), rect.height(),
                intArrayOf(
                    ColorUtils.setAlphaComponent(
                        Color.WHITE, (200 * intensity * pulse).roundToInt().coerceIn(0, 255),
                    ),
                    ColorUtils.setAlphaComponent(
                        accent, (170 * intensity * pulse).roundToInt().coerceIn(0, 255),
                    ),
                    ColorUtils.setAlphaComponent(
                        Color.WHITE, (90 * intensity * pulse).roundToInt().coerceIn(0, 255),
                    ),
                    ColorUtils.setAlphaComponent(
                        accent, (190 * intensity * pulse).roundToInt().coerceIn(0, 255),
                    ),
                ),
                floatArrayOf(0f, 0.38f, 0.68f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        val inset = cardW * 0.008f
        paint.strokeWidth = (cardW * 0.010f).coerceAtLeast(1.5f)
        canvas.drawRoundRect(
            RectF(inset, inset, rect.width() - inset, rect.height() - inset),
            radius - inset, radius - inset, paint,
        )
        val innerInset = cardW * 0.026f
        paint.strokeWidth = (cardW * 0.004f).coerceAtLeast(1f)
        canvas.drawRoundRect(
            RectF(innerInset, innerInset, rect.width() - innerInset, rect.height() - innerInset),
            radius - innerInset, radius - innerInset, paint,
        )
    }

    /** The rim's outer glow, feathered layers hugging the silhouette. */
    private fun drawRimGlow(
        canvas: Canvas,
        rect: RectF,
        radius: Float,
        cardW: Float,
        t: Float,
        intensity: Float,
    ) {
        val pulse = 0.78f + 0.22f * sin(t * 1.9f)
        val paint = effectPaint.apply {
            style = Paint.Style.STROKE
            shader = null
        }
        val layers = listOf(0.030f to 26, 0.020f to 44, 0.011f to 74)
        for ((grow, alpha) in layers) {
            val expand = cardW * grow
            paint.color = ColorUtils.setAlphaComponent(
                accent, (alpha * intensity * pulse).roundToInt().coerceIn(0, 255),
            )
            paint.strokeWidth = (cardW * 0.012f).coerceAtLeast(1.5f)
            canvas.drawRoundRect(
                RectF(-expand, -expand, rect.width() + expand, rect.height() + expand),
                radius + expand, radius + expand, paint,
            )
        }
    }

    /**
     * A matte laminate over the whole card: a flat soft veil that takes
     * the gloss down, a gentle inner shadow at the edges and no shine
     * anywhere, the way a matte print holds light instead of throwing
     * it back. Still on the clock only through its intensity.
     */
    private fun drawMatte(
        canvas: Canvas,
        rect: RectF,
        radius: Float,
        cardW: Float,
        cardH: Float,
        intensity: Float,
    ) {
        // The matte finish never moves: only its intensity speaks, and
        // that in fortieths. Held as an overlay per card size bucket
        // and blitted, instead of a full-card gradient and two stroked
        // rims re-rasterised on every preview and export frame.
        val bucketW = ((cardW / 8f).roundToInt() * 8).coerceAtLeast(8)
        val bucketH = ((cardH / 8f).roundToInt() * 8).coerceAtLeast(8)
        val key = listOf<Any?>(bucketW, bucketH, (intensity * 40f).roundToInt())
        var layer = matteCache[key]
        if (layer == null) {
            layer = Bitmap.createBitmap(bucketW, bucketH, Bitmap.Config.ARGB_8888)
            drawMatteLayer(
                Canvas(layer),
                RectF(0f, 0f, bucketW.toFloat(), bucketH.toFloat()),
                bucketW * 0.075f,
                bucketW.toFloat(),
                bucketH.toFloat(),
                (intensity * 40f).roundToInt() / 40f,
            )
            matteCache[key] = layer
            while (matteCache.size > 4) {
                val eldest = matteCache.entries.iterator()
                if (!eldest.hasNext()) break
                eldest.next()
                eldest.remove()
            }
        }
        cardRect.set(0f, 0f, cardW, cardH)
        canvas.drawBitmap(layer, null, cardRect, blitPaint)
    }

    private fun drawMatteLayer(
        canvas: Canvas,
        rect: RectF,
        radius: Float,
        cardW: Float,
        cardH: Float,
        intensity: Float,
    ) {
        val veil = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, cardW * 0.3f, cardH,
                intArrayOf(
                    ColorUtils.setAlphaComponent(
                        0xFFF2EDE4.toInt(),
                        (52 * intensity).roundToInt().coerceIn(0, 255),
                    ),
                    ColorUtils.setAlphaComponent(
                        0xFFD8D2C8.toInt(),
                        (30 * intensity).roundToInt().coerceIn(0, 255),
                    ),
                    ColorUtils.setAlphaComponent(
                        0xFF8E8A84.toInt(),
                        (44 * intensity).roundToInt().coerceIn(0, 255),
                    ),
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRoundRect(rect, radius, radius, veil)
        // Soft inner shadow so the matte surface sits into the poster.
        val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = ColorUtils.setAlphaComponent(
                Color.BLACK, (58 * intensity).roundToInt().coerceIn(0, 255),
            )
            strokeWidth = (cardW * 0.020f).coerceAtLeast(2f)
        }
        val inset = cardW * 0.010f
        canvas.drawRoundRect(
            RectF(inset, inset, cardW - inset, cardH - inset),
            radius - inset, radius - inset, edge,
        )
        val topLight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = ColorUtils.setAlphaComponent(
                Color.WHITE, (36 * intensity).roundToInt().coerceIn(0, 255),
            )
            strokeWidth = (cardW * 0.004f).coerceAtLeast(1f)
        }
        val topInset = cardW * 0.024f
        canvas.drawRoundRect(
            RectF(topInset, topInset, cardW - topInset, cardH - topInset),
            radius - topInset, radius - topInset, topLight,
        )
    }

    /** The fractional part, always in 0 to 1, for hash layouts. */
    private fun fract(value: Float): Float = value - kotlin.math.floor(value)

    /** A skip glyph: a bar and a triangle pointing the way it skips. */
    private fun drawSkip(canvas: Canvas, centerX: Float, centerY: Float, size: Float, forward: Boolean) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xF2FFFFFF.toInt() }
        val direction = if (forward) 1f else -1f
        val barX = centerX + direction * size * 0.72f
        canvas.drawRoundRect(
            RectF(barX - size * 0.13f, centerY - size * 0.78f,
                barX + size * 0.13f, centerY + size * 0.78f),
            size * 0.10f, size * 0.10f, paint,
        )
        val path = Path().apply {
            moveTo(centerX - direction * size * 0.62f, centerY - size * 0.78f)
            lineTo(centerX + direction * size * 0.48f, centerY)
            lineTo(centerX - direction * size * 0.62f, centerY + size * 0.78f)
            close()
        }
        canvas.drawPath(path, paint)
    }

    /** The sleeve cropped to a wide rounded frame, or a lettered tile. */
    private fun drawArtworkRect(
        canvas: Canvas,
        bitmap: Bitmap?,
        fallback: String,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
    ) {
        val bounds = RectF(x, y, x + width, y + height)
        val radius = width * 0.055f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        if (bitmap != null) {
            val scale = maxOf(width / bitmap.width, height / bitmap.height)
            val matrix = Matrix().apply {
                setScale(scale, scale)
                postTranslate(
                    x - (bitmap.width * scale - width) / 2f,
                    y - (bitmap.height * scale - height) / 2f,
                )
            }
            paint.shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                .apply { setLocalMatrix(matrix) }
            canvas.drawRoundRect(bounds, radius, radius, paint)
            paint.shader = null
        } else {
            val hue = (fallback.hashCode().toFloat() % 360f + 360f) % 360f
            paint.color = ColorUtils.HSLToColor(floatArrayOf(hue, 0.5f, 0.34f))
            canvas.drawRoundRect(bounds, radius, radius, paint)
            val letter = fallback.trim().firstOrNull()?.uppercase() ?: "L"
            val letterPaint = textPaint(height * 0.42f, Color.WHITE, bold = true)
            canvas.drawText(
                letter,
                x + (width - letterPaint.measureText(letter)) / 2f,
                y + height * 0.66f,
                letterPaint,
            )
        }
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = (width * 0.0035f).coerceAtLeast(1f)
        paint.color = 0x33FFFFFF
        canvas.drawRoundRect(bounds, radius, radius, paint)
        paint.style = Paint.Style.FILL
    }

    private fun parseClock(durationText: String?): Int? {
        val parts = durationText?.split(':')?.map { it.trim().toIntOrNull() ?: return null }
            ?: return null
        return when (parts.size) {
            2 -> parts[0] * 60 + parts[1]
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            else -> null
        }?.takeIf { it > 0 }
    }

    private fun formatClock(seconds: Int): String =
        "%d:%02d".format(seconds / 60, seconds % 60)

    // ---- Person, effects, watermark ----------------------------------------

    /** Where the person stands in a frame, for the editor's drag and pinch. */
    internal fun personFrame(w: Float, h: Float): RectF? {
        val scene = this.scene
        // While the layers are split the thing the photo tab drags is
        // the whole photo at its free size and place, subject locked
        // inside it, so its frame is that rectangle itself: a finger
        // on the shrunk photo takes it, and a finger on the chosen
        // ground around it misses and scrolls the setup instead. In
        // the restored state the original photo fills the frame and is
        // itself the thing the photo tab drags, so its frame is the
        // whole poster. The tab locking in the editor decides whether
        // a finger may take either; the renderer only says where it
        // stands.
        if (scene.splitActive) {
            val frame = splitPhotoFrame(w, h) ?: return null
            return RectF(frame[0], frame[1], frame[2], frame[3])
        }
        if (!scene.personInFront) {
            return if (scene.backdropIsOriginalPhoto) RectF(0f, 0f, w, h) else null
        }
        val person = scene.person ?: return null
        val wide = w > h * 1.05f
        var personH = h * (if (wide) 0.94f else 0.64f) * scene.personSize
        var personW = personH * person.width / person.height.coerceAtLeast(1)
        val maxW = w * 0.98f
        if (personW > maxW) {
            personW = maxW
            personH = personW * person.height / person.width.coerceAtLeast(1)
        }
        val centerX = w / 2f + scene.personShift * w + if (wide) w * 0.17f else 0f
        val top = h - personH + h * 0.012f
        return RectF(centerX - personW / 2f, top, centerX + personW / 2f, top + personH)
    }

    /**
     * The split photo's subject layer: the cut-out laid back into the
     * photo at exactly the place it occupies there, over the cards
     * behind it and under the cards in front. Nothing is added to the
     * subject, no halo, no foot shadow and no blend feather, because
     * anything added would stand between the subject and its own photo
     * and the picture would stop reading as whole where no card passes
     * behind it. The subject's colours are the photo's own under the
     * separation's alpha, so even the feathered edge rebuilds the
     * photo over the background layer.
     */
    private fun drawSplitSubject(canvas: Canvas, person: Bitmap, w: Float, h: Float) {
        val bounds = scene.subjectBounds ?: return
        // The same rectangle the photo layer was drawn into, at the
        // same quantised transform, so the subject stands in its photo
        // at every free size and place the photo was carried to.
        val photoFrame = splitPhotoFrame(w, h) ?: return
        val frame = posterSubjectFrame(photoFrame, bounds)
        val targetWidth = (frame[2] - frame[0]).roundToInt().coerceAtLeast(1)
        val targetHeight = (frame[3] - frame[1]).roundToInt().coerceAtLeast(1)
        val shown = if (targetWidth >= person.width && targetHeight >= person.height) {
            person
        } else {
            val bucketWidth = ((targetWidth / 16f).roundToInt() * 16).coerceAtLeast(16)
            val bucketHeight = ((targetHeight / 16f).roundToInt() * 16).coerceAtLeast(16)
            val cached = splitSubjectScaled
            if (cached != null && splitSubjectScaledFor === person &&
                splitSubjectScaledWidth == bucketWidth &&
                splitSubjectScaledHeight == bucketHeight
            ) {
                cached
            } else {
                Bitmap.createScaledBitmap(person, bucketWidth, bucketHeight, true).also {
                    splitSubjectScaled = it
                    splitSubjectScaledFor = person
                    splitSubjectScaledWidth = bucketWidth
                    splitSubjectScaledHeight = bucketHeight
                }
            }
        }
        canvas.drawBitmap(
            shown, null,
            RectF(frame[0], frame[1], frame[2], frame[3]),
            facePaint,
        )
    }

    private fun drawPerson(canvas: Canvas, person: Bitmap, w: Float, h: Float) {
        val frame = personFrame(w, h) ?: return
        // The optional subject blend: off, the crisp cut-out stands as
        // it always has; on, the feathered, light-matched copy stands
        // in the same frame over a soft halo of the background's own
        // colour, so the subject belongs to the scene behind them,
        // custom background included. Cards behind and in front of the
        // subject keep their layer order either way.
        val blendAmount = if (scene.design.subjectBlend) {
            scene.design.subjectBlendAmount.coerceIn(0f, 1f)
        } else {
            0f
        }
        // Halo, foot shadow and the cut-out itself are one cached layer
        // at the size on screen: three large gradient ovals and a
        // full cut-out resample per preview frame cost more than the
        // cards. The layer is rebuilt only when the person, the blend,
        // the accent or the display size bucket changes; a drag that
        // only moves the person blits the same layer at a new place.
        val layerLeft = frame.centerX() - frame.width() * 0.72f
        val layerTop = frame.top - frame.height() * 0.06f
        val layerW = frame.width() * 1.44f
        val layerH = maxOf(frame.bottom + frame.height() * 0.04f, h * 1.03f) - layerTop
        val bucketW = ((layerW / 16f).roundToInt() * 16).coerceAtLeast(16)
        val bucketH = ((layerH / 16f).roundToInt() * 16).coerceAtLeast(16)
        val key = PersonLayerKey(
            person, bucketW, bucketH, (blendAmount * 20f).roundToInt(), accent,
        )
        var layer = personLayer
        if (layer == null || personLayerKey != key) {
            layer = Bitmap.createBitmap(bucketW, bucketH, Bitmap.Config.ARGB_8888)
            val layerCanvas = Canvas(layer)
            layerCanvas.scale(bucketW / layerW, bucketH / layerH)
            layerCanvas.translate(-layerLeft, -layerTop)
            drawPersonLayer(layerCanvas, person, frame, h, blendAmount)
            personLayer = layer
            personLayerKey = key
        }
        cardRect.set(layerLeft, layerTop, layerLeft + layerW, layerTop + layerH)
        canvas.drawBitmap(layer, null, cardRect, blitPaint)
    }

    /** Halo, foot shadow and cut-out, drawn once into the person layer. */
    private fun drawPersonLayer(
        canvas: Canvas,
        person: Bitmap,
        frame: RectF,
        h: Float,
        blendAmount: Float,
    ) {
        val centerX = frame.centerX()
        // The blend walks pixels, so it runs at the height on screen,
        // never at the cut-out's full held resolution: the preview copy
        // is small and quick, the export copy is made at export height
        // on a background thread and keeps its detail.
        val targetHeight = ((frame.height() / 64f).roundToInt() * 64)
            .coerceIn(64, person.height)
        val source = if (blendAmount > 0f) {
            blendedPerson(person, blendAmount, targetHeight)
        } else {
            person
        }
        if (blendAmount > 0f) {
            val haloAlpha = (70 * blendAmount).roundToInt().coerceIn(0, 255)
            val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    centerX, frame.centerY(), frame.width() * 0.72f,
                    intArrayOf(
                        ColorUtils.setAlphaComponent(accent, haloAlpha),
                        ColorUtils.setAlphaComponent(accent, 0),
                    ),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawOval(
                RectF(
                    centerX - frame.width() * 0.72f, frame.top - frame.height() * 0.06f,
                    centerX + frame.width() * 0.72f, frame.bottom + frame.height() * 0.04f,
                ),
                halo,
            )
        }
        // A soft pool of shadow where they meet the foot of the poster,
        // softer still while the subject is blended into the scene.
        val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                centerX, h * 0.985f, frame.width() * 0.42f,
                intArrayOf(0x66000000, 0x00000000),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawOval(
            RectF(centerX - frame.width() * 0.42f, h * 0.94f,
                centerX + frame.width() * 0.42f, h * 1.03f),
            shadow,
        )
        val shown = if (targetHeight >= source.height) {
            source
        } else {
            val cached = personScaled
            if (cached != null && personScaledFor === source &&
                personScaledHeight == targetHeight
            ) {
                cached
            } else {
                val scaledW = (source.width.toFloat() * targetHeight / source.height)
                    .roundToInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(source, scaledW, targetHeight, true).also {
                    personScaled = it
                    personScaledFor = source
                    personScaledHeight = targetHeight
                }
            }
        }
        canvas.drawBitmap(shown, null, frame, facePaint)
    }

    /**
     * The blended subject, made once per cut-out, amount step, tint and
     * display height and held for every frame after. The amount is
     * quantised to twentieths so dragging its slider re-feathers in
     * steps the eye cannot tell apart instead of on every tick, and
     * the feather itself runs on a copy at the height on screen: it
     * used to walk every pixel of the full held cut-out, which froze
     * the preview the moment the blend was touched.
     */
    private fun blendedPerson(person: Bitmap, amount: Float, targetHeight: Int): Bitmap {
        val step = (amount * 20f).roundToInt()
        val cached = personBlended
        if (cached != null && personBlendedFor === person &&
            personBlendedAmount == step && personBlendedTint == accent &&
            personBlendedHeight == targetHeight
        ) {
            return cached
        }
        val sized = if (targetHeight >= person.height) {
            person
        } else {
            val scaledW = (person.width.toFloat() * targetHeight / person.height)
                .roundToInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(person, scaledW, targetHeight, true)
        }
        val blended = blendSubjectIntoBackground(sized, step / 20f, accent)
        personBlended = blended
        personBlendedFor = person
        personBlendedAmount = step
        personBlendedTint = accent
        personBlendedHeight = targetHeight
        return blended
    }

    /** A soft white disc sprite, [stops] of alpha from heart to rim. */
    private fun softDiscSprite(stops: FloatArray, alphas: IntArray): Bitmap {
        val size = 256
        val sprite = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                size / 2f, size / 2f, size / 2f,
                alphas.map { ColorUtils.setAlphaComponent(Color.WHITE, it) }
                    .toIntArray(),
                stops,
                Shader.TileMode.CLAMP,
            )
        }
        Canvas(sprite).drawCircle(size / 2f, size / 2f, size / 2f, paint)
        return sprite
    }

    /** [colour] as a cached SRC_IN tint for the white sprites. */
    private fun tintFilter(colour: Int): android.graphics.PorterDuffColorFilter {
        if (tintFilters.size > 16) tintFilters.clear()
        return tintFilters.getOrPut(colour) {
            android.graphics.PorterDuffColorFilter(
                colour, android.graphics.PorterDuff.Mode.SRC_IN,
            )
        }
    }

    /** One sprite blitted into [dst] at [alpha], tinted [colour]. */
    private fun drawSprite(canvas: Canvas, sprite: Bitmap, dst: RectF, colour: Int, alpha: Int) {
        spritePaint.alpha = alpha.coerceIn(0, 255)
        spritePaint.colorFilter = tintFilter(colour)
        canvas.drawBitmap(sprite, null, dst, spritePaint)
        spritePaint.colorFilter = null
        spritePaint.alpha = 255
    }

    private fun drawGlow(canvas: Canvas, w: Float, h: Float, timeSeconds: Float) {
        val pulse = 0.85f + 0.15f * sin(timeSeconds * 1.6f)
        val sprite = glowSprite ?: softDiscSprite(
            floatArrayOf(0f, 1f), intArrayOf(255, 0),
        ).also { glowSprite = it }
        val radius = maxOf(w, h) * 0.55f * pulse
        val centerX = w / 2f + scene.personShift * w
        val centerY = h * 0.72f
        cardRect.set(centerX - radius, centerY - radius, centerX + radius, centerY + radius)
        drawSprite(
            canvas, sprite, cardRect, palette[1],
            (120 * effectFactor()).roundToInt(),
        )
    }

    /** Effect strength around the settled default, so old designs hold. */
    private fun effectFactor(): Float =
        (scene.design.effectIntensity.coerceIn(0f, 1f) / 0.7f).coerceIn(0f, 1.45f)

    private fun drawEffect(canvas: Canvas, w: Float, h: Float, timeSeconds: Float) {
        when (scene.design.effect) {
            PosterEffect.NONE, PosterEffect.GLOW -> Unit
            PosterEffect.SHIMMER -> drawShimmer(canvas, w, h, timeSeconds)
            PosterEffect.BOKEH -> drawBokeh(canvas, w, h, timeSeconds)
            PosterEffect.VIGNETTE -> {
                // A static finish, held as a half-size layer and blitted
                // scaled: the gradient never moves, so rasterising it
                // full-frame on every frame was pure repetition. Half
                // size is invisible for a falloff this soft, in the
                // preview and in the export alike.
                val key = listOf<Any?>(w, h, (effectFactor() * 40f).roundToInt())
                var layer = vignetteLayer
                if (layer == null || vignetteLayerKey != key) {
                    val layerW = (w / 2f).roundToInt().coerceAtLeast(1)
                    val layerH = (h / 2f).roundToInt().coerceAtLeast(1)
                    layer = Bitmap.createBitmap(layerW, layerH, Bitmap.Config.ARGB_8888)
                    val paint = Paint().apply {
                        shader = RadialGradient(
                            layerW / 2f, layerH / 2f, maxOf(layerW, layerH) * 0.72f,
                            intArrayOf(
                                0x00000000,
                                ColorUtils.setAlphaComponent(
                                    Color.BLACK,
                                    (115 * effectFactor()).roundToInt().coerceIn(0, 255),
                                ),
                            ),
                            floatArrayOf(0.55f, 1f),
                            Shader.TileMode.CLAMP,
                        )
                    }
                    Canvas(layer).drawRect(
                        0f, 0f, layerW.toFloat(), layerH.toFloat(), paint,
                    )
                    vignetteLayer = layer
                    vignetteLayerKey = key
                }
                cardRect.set(0f, 0f, w, h)
                canvas.drawBitmap(layer, null, cardRect, blitPaint)
            }
            PosterEffect.GRAIN -> {
                // One repeating shader fill for the whole frame instead
                // of a grid of tile blits; the shift still animates it.
                // The shader and its matrix are held and only re-aimed
                // when the shift steps, twelve times a second, instead
                // of rebuilt on every preview frame.
                val tile = grainTile ?: makeGrainTile().also { grainTile = it }
                val shift = ((timeSeconds * 12).roundToInt() % 64).toFloat()
                var shader = grainShader
                if (shader == null) {
                    shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
                    grainShader = shader
                    grainShift = Float.NaN
                }
                if (grainShift != shift) {
                    grainShift = shift
                    shader.setLocalMatrix(Matrix().apply { setTranslate(-shift, -shift) })
                }
                grainPaint.shader = shader
                grainPaint.alpha = (26 * effectFactor()).roundToInt().coerceIn(0, 90)
                canvas.drawRect(0f, 0f, w, h, grainPaint)
            }
            PosterEffect.SPARKLES -> drawSparkles(canvas, w, h, timeSeconds)
        }
    }

    /**
     * Four-point stars in white and pale gold, twinkling on the poster's
     * clock: a finish, not confetti, so sizes stay small and alpha low.
     */
    private data class Sparkle(
        val xShare: Float, val yShare: Float, val baseShare: Float, val gold: Boolean,
    )

    private data class BokehLight(
        val xShare: Float, val yShare: Float, val radiusShare: Float,
        val colourIndex: Int, val alphaBase: Float,
    )

    private fun drawSparkles(canvas: Canvas, w: Float, h: Float, timeSeconds: Float) {
        // The layout is rolled once per design; only the twinkle is
        // per frame. Re-rolling forty-six stars from a fresh Random on
        // every frame was pure waste on the preview's clock.
        if (sparkleSeed != scene.design.seed) {
            sparkleSeed = scene.design.seed
            val random = Random(scene.design.seed + 99)
            sparkles = List(46) {
                Sparkle(
                    xShare = random.nextFloat(),
                    yShare = random.nextFloat(),
                    baseShare = 0.006f + random.nextFloat() * 0.011f,
                    gold = random.nextFloat() < 0.4f,
                )
            }
        }
        val paint = sparklePaint
        sparkles.forEachIndexed { index, sparkle ->
            val x = sparkle.xShare * w
            val y = sparkle.yShare * h
            val base = sparkle.baseShare * w
            val gold = sparkle.gold
            val twinkle = 0.5f + 0.5f * sin(timeSeconds * 2.2f + index * 1.9f)
            val r = base * (0.55f + twinkle * 0.75f)
            paint.color = if (gold) 0xFFFFD98A.toInt() else Color.WHITE
            // A translucent halo instead of a shadow layer: forty-six
            // software blurs a frame cost more than the stars themselves.
            paint.alpha = ((20 + 70 * twinkle) * effectFactor()).roundToInt().coerceIn(0, 255)
            canvas.drawCircle(x, y, r * 1.15f, paint)
            paint.alpha = ((36 + 190 * twinkle) * effectFactor()).roundToInt().coerceIn(0, 255)
            val waist = r * 0.16f
            // One held path, rewound per star: forty-six fresh paths
            // a frame was allocation churn on top of the drawing.
            sparklePath.reset()
            sparklePath.moveTo(x, y - r)
            sparklePath.quadTo(x + waist, y - waist, x + r, y)
            sparklePath.quadTo(x + waist, y + waist, x, y + r)
            sparklePath.quadTo(x - waist, y + waist, x - r, y)
            sparklePath.quadTo(x - waist, y - waist, x, y - r)
            sparklePath.close()
            canvas.drawPath(sparklePath, paint)
            if (index % 3 == 0) {
                paint.alpha = ((28 + 120 * twinkle) * effectFactor()).roundToInt().coerceIn(0, 255)
                canvas.drawCircle(x + r * 1.8f, y + r * 1.2f, r * 0.14f, paint)
            }
        }
    }

    /**
     * A slow band of light crossing the poster diagonally, pale gold at its
     * heart: a sheen over the finish, never a wash over the type.
     */
    private fun drawShimmer(canvas: Canvas, w: Float, h: Float, timeSeconds: Float) {
        val factor = effectFactor()
        if (factor <= 0f) return
        val travel = ((timeSeconds * 0.07f) % 1.6f) - 0.3f
        val centerX = w * travel
        val band = w * 0.34f
        // The band as one held sprite: white at the edges, pale gold at
        // the heart, alphas normalised so the paint alpha carries the
        // strength. Blitted rotated and scaled, it travels exactly as
        // the gradient did without re-rasterising a full frame of it.
        val sprite = shimmerSprite ?: run {
            val made = Bitmap.createBitmap(256, 8, Bitmap.Config.ARGB_8888)
            val paint = Paint().apply {
                shader = LinearGradient(
                    0f, 0f, 256f, 0f,
                    intArrayOf(
                        0x00FFFFFF,
                        ColorUtils.setAlphaComponent(Color.WHITE, 75),
                        ColorUtils.setAlphaComponent(0xFFFFD98A.toInt(), 128),
                        ColorUtils.setAlphaComponent(Color.WHITE, 75),
                        0x00FFFFFF,
                    ),
                    floatArrayOf(0f, 0.32f, 0.5f, 0.68f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            Canvas(made).drawRect(0f, 0f, 256f, 8f, paint)
            made.also { shimmerSprite = it }
        }
        canvas.save()
        canvas.rotate(-18f, w / 2f, h / 2f)
        spritePaint.alpha = (116f * factor).roundToInt().coerceIn(0, 255)
        cardRect.set(centerX - band, -h * 0.4f, centerX + band, h * 1.4f)
        canvas.drawBitmap(sprite, null, cardRect, spritePaint)
        spritePaint.alpha = 255
        canvas.restore()
    }

    /** Soft out of focus lights drifting behind the finish, seeded per design. */
    private fun drawBokeh(canvas: Canvas, w: Float, h: Float, timeSeconds: Float) {
        val factor = effectFactor()
        if (factor <= 0f) return
        if (bokehSeed != scene.design.seed) {
            bokehSeed = scene.design.seed
            val random = Random(scene.design.seed + 417)
            bokeh = List(26) { index ->
                BokehLight(
                    xShare = random.nextFloat(),
                    yShare = random.nextFloat(),
                    radiusShare = 0.025f + random.nextFloat() * 0.075f,
                    colourIndex = index,
                    alphaBase = 16f + random.nextFloat() * 40f,
                )
            }
        }
        val sprite = bokehSprite ?: softDiscSprite(
            floatArrayOf(0f, 0.72f, 1f), intArrayOf(255, 85, 0),
        ).also { bokehSprite = it }
        bokeh.forEachIndexed { index, light ->
            val baseX = light.xShare * w
            val baseY = light.yShare * h
            val radius = light.radiusShare * w
            val colour = when (index % 4) {
                0 -> Color.WHITE
                1 -> 0xFFFFD98A.toInt()
                else -> palette[index % palette.size]
            }
            val drift = sin(timeSeconds * 0.35f + index * 1.7f) * w * 0.012f
            val alpha = (light.alphaBase * factor).roundToInt().coerceIn(0, 255)
            cardRect.set(
                baseX + drift - radius, baseY - radius,
                baseX + drift + radius, baseY + radius,
            )
            drawSprite(canvas, sprite, cardRect, colour, alpha)
        }
    }

    private fun makeGrainTile(): Bitmap {
        val size = 256
        val pixels = IntArray(size * size)
        val random = Random(1234)
        for (i in pixels.indices) {
            val value = random.nextInt(256)
            pixels[i] = Color.argb(255, value, value, value)
        }
        return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
    }

    /**
     * The LilyBloom mark as a small dark pill, mandatory on every
     * poster: large enough to read after a social app recompresses the
     * poster, and the same on a bright background as on a dark one.
     * Its template position comes from the scene; bottom centre is the
     * default and lands exactly where it always has.
     */
    private fun drawWatermark(canvas: Canvas, w: Float, h: Float) {
        // The pill alone, cached at pill size and blitted at its place:
        // within one position it never moves, and the old full-frame
        // transparent cache cost a whole frame of overdraw on every
        // preview frame.
        val position = scene.watermarkPosition
        val cacheW = w.roundToInt().coerceAtLeast(1)
        val cacheH = h.roundToInt().coerceAtLeast(1)
        val cached = watermarkCache
        if (cached != null && watermarkCacheW == cacheW && watermarkCacheH == cacheH &&
            watermarkCachePosition == position
        ) {
            // Filtered, not a null paint: the pill lands on a
            // fractional offset, and nearest sampling there shimmers.
            canvas.drawBitmap(cached, watermarkCacheLeft, watermarkCacheTop, blitPaint)
            return
        }
        val textSize = minOf(w * 0.037f, h * 0.052f).coerceAtLeast(10f)
        val paint = textPaint(textSize, Color.WHITE, bold = true)
        val label = "LilyBloom Music"
        val textW = paint.measureText(label)
        val logoH = textSize * 1.28f
        // The mark keeps its own aspect (ic_lily_white is 512x440):
        // the guessed 1.5 box stretched the lily flat (gepeng), the
        // same fault the lyric video's footer carried.
        val logoW = logoH * (512f / 440f)
        val gap = textSize * 0.42f
        val padX = textSize * 0.78f
        val padY = textSize * 0.48f
        val pillW = padX * 2f + logoW + gap + textW
        val pillH = logoH + padY * 2f
        // The shared placement: bottom centre keeps this poster's own
        // settled bottom, every other template hugs the frame with the
        // same safe margin in every ratio. Preview and every export
        // run this renderer, so they place the pill identically.
        val (left, top) = watermarkPillOrigin(
            frameWidth = w,
            frameHeight = h,
            pillWidth = pillW,
            pillHeight = pillH,
            position = position,
            bottomCenterBottom = h - h * 0.026f,
        )
        val margin = textSize * 0.16f
        val pill = Bitmap.createBitmap(
            (pillW + margin * 2f).roundToInt().coerceAtLeast(1),
            (pillH + margin * 2f).roundToInt().coerceAtLeast(1),
            Bitmap.Config.ARGB_8888,
        )
        drawWatermarkPill(
            Canvas(pill), RectF(margin, margin, margin + pillW, margin + pillH),
            textSize, paint, label, logoW, logoH, gap, padX,
        )
        watermarkCache = pill
        watermarkCacheW = cacheW
        watermarkCacheH = cacheH
        watermarkCachePosition = position
        watermarkCacheLeft = left - margin
        watermarkCacheTop = top - margin
        canvas.drawBitmap(pill, watermarkCacheLeft, watermarkCacheTop, blitPaint)
    }

    private fun drawWatermarkPill(
        canvas: Canvas,
        pill: RectF,
        textSize: Float,
        paint: Paint,
        label: String,
        logoW: Float,
        logoH: Float,
        gap: Float,
        padX: Float,
    ) {
        val pillH = pill.height()
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x33000000 }
        canvas.drawRoundRect(
            RectF(pill.left, pill.top + textSize * 0.10f, pill.right, pill.bottom + textSize * 0.10f),
            pillH / 2f, pillH / 2f, fill,
        )
        fill.color = 0x8C0B0B12.toInt()
        canvas.drawRoundRect(pill, pillH / 2f, pillH / 2f, fill)
        fill.style = Paint.Style.STROKE
        fill.strokeWidth = (textSize * 0.045f).coerceAtLeast(1f)
        fill.color = 0x40FFFFFF
        canvas.drawRoundRect(pill, pillH / 2f, pillH / 2f, fill)
        val logoLeft = pill.left + padX
        watermarkLogoBitmap(logoW, logoH)?.let { logo ->
            // A float destination rect at the mark's true aspect,
            // centred in the pill, not integer drawable bounds:
            // rounding each edge on its own could shave a pixel off
            // one side of a mark only a few dozen pixels wide.
            canvas.drawBitmap(
                logo, null,
                RectF(
                    logoLeft, pill.centerY() - logoH / 2f,
                    logoLeft + logoW, pill.centerY() + logoH / 2f,
                ),
                watermarkLogoPaint,
            )
        }
        // The words centred on the same line as the mark, by the
        // face's own ascent and descent rather than a guessed offset.
        val metrics = paint.fontMetrics
        canvas.drawText(
            label,
            logoLeft + logoW + gap,
            pill.centerY() - (metrics.ascent + metrics.descent) / 2f,
            paint,
        )
    }

    /**
     * The watermark mark, pre-rendered once at four times its drawn
     * size for exactly this frame, the same fix the lyric video's
     * footer took. The source is a 512x440 line drawing whose strokes
     * are a few pixels wide; drawn straight into the pill as a
     * drawable it shrank roughly tenfold in one bilinear step, which
     * samples a handful of source pixels per output pixel, so the
     * fine lines broke up into grey mush and moire (burik/pecah)
     * however correct the bounds were. Stepping down by halves to a
     * 4x supersample averages every stroke's true coverage, and
     * mipmaps carry that averaging into the final draw.
     */
    private fun watermarkLogoBitmap(logoW: Float, logoH: Float): Bitmap? {
        val targetW = (logoW * 4f).roundToInt().coerceAtLeast(1)
        val targetH = (logoH * 4f).roundToInt().coerceAtLeast(1)
        if (watermarkLogoW == targetW && watermarkLogoH == targetH) {
            return watermarkLogo
        }
        watermarkLogoW = targetW
        watermarkLogoH = targetH
        watermarkLogo = runCatching {
            val source = BitmapFactory.decodeResource(
                context.resources,
                R.drawable.ic_lily_white,
                BitmapFactory.Options().apply {
                    // The drawable is nodpi; say so outright, so no
                    // density scaling ever reshapes the mark.
                    inScaled = false
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                },
            ) ?: return@runCatching null
            var current = source
            // Halve until within twice the supersampled size, then
            // land exactly on it: each filtered step averages its
            // neighbourhood, so no aliasing survives into the pill.
            while (current.width > targetW * 2 || current.height > targetH * 2) {
                val next = Bitmap.createScaledBitmap(
                    current,
                    (current.width / 2).coerceAtLeast(targetW),
                    (current.height / 2).coerceAtLeast(targetH),
                    true,
                )
                if (current !== source) current.recycle()
                current = next
            }
            if (current.width != targetW || current.height != targetH) {
                val next = Bitmap.createScaledBitmap(current, targetW, targetH, true)
                if (current !== source) current.recycle()
                current = next
            }
            if (current !== source) source.recycle()
            current.apply { setHasMipMap(true) }
        }.getOrNull()
        return watermarkLogo
    }

    /**
     * Type in the chosen face. The app face keeps the bundled display
     * cuts it has always used; every other choice, imported included, is
     * resolved once and cached, with a synthesised bold where the family
     * carries no true bold cut. A face that cannot be read falls back to
     * the app face rather than leaving the card untypeset. Preview and
     * export share this renderer, so they share the face.
     */
    private fun textPaint(size: Float, color: Int, bold: Boolean = false): Paint {
        if (scene.design.font == PosterFont.APP) return fonts.body(size, color, bold)
        resolveFace()
        val face = (if (bold) faceBold else faceRegular) ?: faceRegular ?: faceBold
            ?: return fonts.body(size, color, bold)
        return Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = face
            textSize = size
            this.color = color
            isFakeBoldText = bold && !face.isBold
        }
    }

    private fun resolveFace() {
        val key = scene.design.font to scene.importedFontPath
        if (faceKey == key) return
        faceKey = key
        faceRegular = posterTypeface(context, key.first, key.second, bold = false)
        faceBold = posterTypeface(context, key.first, key.second, bold = true)
            ?: faceRegular
    }

    private fun rotateHue(color: Int, degrees: Float): Int {
        if (degrees == 0f) return color
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(color, hsl)
        hsl[0] = (hsl[0] + degrees) % 360f
        return ColorUtils.HSLToColor(hsl)
    }

    private fun dim(color: Int, factor: Float): Int {
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(color, hsl)
        hsl[2] = (hsl[2] * factor).coerceIn(0f, 1f)
        return ColorUtils.HSLToColor(hsl)
    }

    private fun lighten(color: Int, factor: Float): Int {
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(color, hsl)
        hsl[2] = (hsl[2] * factor).coerceIn(0f, 1f)
        return ColorUtils.HSLToColor(hsl)
    }
}

/**
 * Sleeves for [songs], loaded side by side and shared by preview and export.
 * The editor asks only for sleeves it does not already hold, so picking a
 * fifth song never reloads the first four.
 */
internal suspend fun loadPosterArtwork(
    context: Context,
    songs: List<com.lilybloom.music.data.model.Song>,
    px: Int = com.lilybloom.music.data.model.POSTER_ART_PX,
): Map<String, Bitmap> = coroutineScope {
    songs.map { song ->
        async {
            val url = song.thumbnailUrl ?: return@async null
            loadBitmap(context, url, px)?.let { song.videoId to it }
        }
    }.awaitAll().filterNotNull().toMap()
}

/**
 * A soft placeholder from a sleeve already in hand: the small copy the
 * rows and player cached, blurred smooth, standing on the card and the
 * artwork ground until the full sleeve lands over it. The card never
 * waits on the network to show the song's own colours, and the swap to
 * sharp is the only change the eye sees.
 */
internal fun blurredPlaceholder(source: Bitmap): Bitmap {
    val smallSide = 40
    val scale = smallSide.toFloat() / maxOf(source.width, source.height)
    val smallW = (source.width * scale).roundToInt().coerceAtLeast(1)
    val smallH = (source.height * scale).roundToInt().coerceAtLeast(1)
    var current = source
    while (current.width > smallW * 2 || current.height > smallH * 2) {
        current = Bitmap.createScaledBitmap(
            current,
            (current.width / 2).coerceAtLeast(smallW),
            (current.height / 2).coerceAtLeast(smallH),
            true,
        )
    }
    val small = Bitmap.createScaledBitmap(current, smallW, smallH, true)
    var up = small
    while (up.width < source.width / 2 || up.height < source.height / 2) {
        up = Bitmap.createScaledBitmap(
            up,
            (up.width * 2).coerceAtMost(source.width),
            (up.height * 2).coerceAtMost(source.height),
            true,
        )
    }
    return Bitmap.createScaledBitmap(up, source.width, source.height, true)
}

/**
 * The user's photo with the chosen enhancement applied, on device. SHARP is a
 * plain unsharp convolution; HD first upscales smoothly, then sharpens and
 * lifts colour a little. Neither invents detail the photo does not hold.
 */
internal fun enhancePhoto(source: Bitmap, enhance: PosterEnhance): Bitmap {
    if (enhance == PosterEnhance.OFF) return source
    var bitmap = source
    if (enhance == PosterEnhance.HD) {
        val scale = minOf(1.5f, 2400f / maxOf(source.width, source.height).toFloat())
        if (scale > 1.02f) {
            bitmap = Bitmap.createScaledBitmap(
                source,
                (source.width * scale).roundToInt().coerceAtLeast(1),
                (source.height * scale).roundToInt().coerceAtLeast(1),
                true,
            )
        }
    }
    val sharpened = sharpen(bitmap, if (enhance == PosterEnhance.HD) 0.55f else 0.8f)
    return if (enhance == PosterEnhance.HD) liftColour(sharpened) else sharpened
}

private fun sharpen(source: Bitmap, amount: Float): Bitmap {
    val width = source.width
    val height = source.height
    if (width < 3 || height < 3) return source
    val pixels = IntArray(width * height)
    source.getPixels(pixels, 0, width, 0, 0, width, height)
    val out = pixels.copyOf()
    val centre = 1f + 4f * amount
    for (y in 1 until height - 1) {
        for (x in 1 until width - 1) {
            val i = y * width + x
            val c = pixels[i]
            val alpha = Color.alpha(c)
            if (alpha == 0) continue
            fun channel(shift: Int): Int {
                val value = centre * ((c shr shift) and 0xFF) -
                    amount * (((pixels[i - 1] shr shift) and 0xFF) + ((pixels[i + 1] shr shift) and 0xFF) +
                        ((pixels[i - width] shr shift) and 0xFF) + ((pixels[i + width] shr shift) and 0xFF))
                return value.roundToInt().coerceIn(0, 255)
            }
            out[i] = Color.argb(alpha, channel(16), channel(8), channel(0))
        }
    }
    return Bitmap.createBitmap(out, width, height, Bitmap.Config.ARGB_8888)
}

private fun liftColour(source: Bitmap): Bitmap {
    val result = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
    val matrix = android.graphics.ColorMatrix().apply { setSaturation(1.12f) }
    val paint = Paint().apply { colorFilter = android.graphics.ColorMatrixColorFilter(matrix) }
    Canvas(result).drawBitmap(source, 0f, 0f, paint)
    return result
}
