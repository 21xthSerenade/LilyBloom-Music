package com.lilybloom.music.ui.poster

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import com.lilybloom.music.R
import com.lilybloom.music.ui.replay.Fonts
import com.lilybloom.music.ui.replay.ellipsised
import com.lilybloom.music.ui.replay.loadBitmap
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
     */
    var scene: PosterScene = scene
        set(value) {
            field = value
            refreshPalette()
        }

    var artwork: Map<String, Bitmap> = artwork
        set(value) {
            field = value
            refreshPalette()
        }

    private val fonts = Fonts(context)
    private var palette: List<Int> = emptyList()
    /** The sleeve colour lifted until it reads on a dark card. */
    private var accent: Int = Color.WHITE
    private var paletteLead: Bitmap? = null
    private var paletteHue: Float = Float.NaN
    private var paletteReady = false

    private var blurredArtwork: Bitmap? = null
    private var blurredArtworkAmount: Float = -1f
    private var blurredBackdrop: Bitmap? = null
    private var blurredBackdropFor: Bitmap? = null
    private var blurredBackdropAmount: Float = -1f
    private var grainTile: Bitmap? = null
    // The chosen face, resolved once per choice: building a typeface from
    // an imported file on every frame would stall the preview, and the
    // export must set type in exactly the face the preview showed.
    private var faceKey: Pair<PosterFont, String?>? = null
    private var faceRegular: Typeface? = null
    private var faceBold: Typeface? = null
    private var watermarkLogo: android.graphics.drawable.Drawable? = null
    private var watermarkLogoLoaded = false

    /**
     * The drawn background at one size, reused frame to frame: it never
     * animates, so redrawing its gradients and photo cover sixty times a
     * second only heated the phone. The key names everything the background
     * reads; a card drag changes none of it and keeps the cache.
     */
    private var backgroundCache: Bitmap? = null
    private var backgroundCacheKey: List<Any?>? = null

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
        if (paletteReady && lead === paletteLead && scene.design.hueShift == paletteHue) return
        paletteReady = true
        paletteLead = lead
        paletteHue = scene.design.hueShift
        palette = com.lilybloom.music.ui.replay.paletteOf(lead)
            .map { rotateHue(it, scene.design.hueShift) }
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(palette[1], hsl)
        hsl[1] = hsl[1].coerceIn(0.45f, 0.9f)
        hsl[2] = hsl[2].coerceIn(0.62f, 0.78f)
        accent = ColorUtils.HSLToColor(hsl)
        blurredArtwork = null
        backgroundCache = null
        backgroundCacheKey = null
    }


    enum class Mode {
        /** Background, cards, person, effect and watermark: the finished poster. */
        FULL,

        /** Only the background, as the still base under a video overlay. */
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
        val canvas = Canvas(bitmap)
        val w = bitmap.width.toFloat()
        val h = bitmap.height.toFloat()
        canvas.drawColor(Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR)
        if (mode != Mode.OVERLAY) drawCachedBackground(canvas, bitmap.width, bitmap.height)
        if (mode == Mode.BACKGROUND) return
        if (mode == Mode.OVERLAY && scene.overlayBrightness) drawBrightness(canvas, w, h)
        if (scene.design.effect == PosterEffect.GLOW) drawGlow(canvas, w, h, timeSeconds)
        // One frame list for both layer passes, so the deck is placed once.
        val frames = cardFrames(w, h)
        // Cards sit behind the person's photo unless their own layer choice
        // brings them in front of it.
        drawCards(canvas, w, h, timeSeconds, frames, frontOfPhoto = false)
        if (scene.personInFront) scene.person?.let { drawPerson(canvas, it, w, h) }
        drawCards(canvas, w, h, timeSeconds, frames, frontOfPhoto = true)
        drawEffect(canvas, w, h, timeSeconds)
        if (scene.watermark) drawWatermark(canvas, w, h)
    }

    // ---- Background -------------------------------------------------------

    /** The background through its cache: drawn once, blitted every frame. */
    private fun drawCachedBackground(canvas: Canvas, width: Int, height: Int) {
        val design = scene.design
        val key = listOf<Any?>(
            width, height, design.background, design.customColor, design.customGradient,
            design.customGradientAngle, design.backgroundBlur, design.backgroundBrightness,
            design.hueShift, scene.backdrop, paletteLead,
            if (scene.backdropIsOriginalPhoto) scene.personSize else 1f,
            if (scene.backdropIsOriginalPhoto) scene.personShift else 0f,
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
    }

    private fun drawBackground(canvas: Canvas, w: Float, h: Float) {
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
            if (scene.backdropIsOriginalPhoto) {
                drawCover(
                    canvas, blurred(backdrop, scene.design.backgroundBlur), w, h,
                    scale = scene.personSize, shiftX = scene.personShift,
                )
            } else {
                drawCover(canvas, blurred(backdrop, scene.design.backgroundBlur), w, h)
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
            drawBrightness(canvas, w, h)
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
            PosterBackground.BLURRED_ARTWORK -> {
                if (blurredArtworkAmount != scene.design.backgroundBlur) {
                    blurredArtwork = null
                    blurredArtworkAmount = scene.design.backgroundBlur
                }
                val blurred = blurredArtwork ?: makeBlurredArtwork()?.also { blurredArtwork = it }
                if (blurred != null) {
                    drawCover(canvas, blurred, w, h)
                    canvas.drawColor(0x66000000)
                } else {
                    canvas.drawColor(dim(palette[0], 0.55f))
                }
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
                    val radians = Math.toRadians(scene.design.customGradientAngle.toDouble())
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
        }
        drawBrightness(canvas, w, h)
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
        canvas.drawRect(0f, 0f, w, h, Paint().apply { color = colour })
    }

    /** [source] blurred by [amount] through a thumbnail round trip, cached. */
    private fun blurred(source: Bitmap, amount: Float): Bitmap {
        if (amount <= 0.01f) return source
        val cached = blurredBackdrop
        if (cached != null && blurredBackdropFor === source && blurredBackdropAmount == amount) {
            return cached
        }
        val smallSide = (240f - amount.coerceIn(0f, 1f) * 216f).roundToInt().coerceAtLeast(16)
        val scale = smallSide.toFloat() / maxOf(source.width, source.height)
        val small = Bitmap.createScaledBitmap(
            source,
            (source.width * scale).roundToInt().coerceAtLeast(1),
            (source.height * scale).roundToInt().coerceAtLeast(1),
            true,
        )
        val result = Bitmap.createScaledBitmap(
            small,
            (small.width * 4).coerceAtMost(960),
            (small.height * 4).coerceAtMost(960),
            true,
        )
        blurredBackdrop = result
        blurredBackdropFor = source
        blurredBackdropAmount = amount
        return result
    }

    /** The lead sleeve shrunk and stretched back: a blur the slider deepens. */
    private fun makeBlurredArtwork(): Bitmap? {
        val lead = scene.songs.firstNotNullOfOrNull { artwork[it.videoId] } ?: return null
        val smallSide = (64f - scene.design.backgroundBlur.coerceIn(0f, 1f) * 48f)
            .roundToInt().coerceAtLeast(12)
        val small = Bitmap.createScaledBitmap(lead, smallSide, smallSide, true)
        return Bitmap.createScaledBitmap(small, 360, 360, true)
    }

    private fun drawCover(
        canvas: Canvas,
        bitmap: Bitmap,
        w: Float,
        h: Float,
        scale: Float = 1f,
        shiftX: Float = 0f,
    ) {
        // Cover, never letterboxed: the user's framing scale only ever
        // crops closer, and the shift slides the crop across the photo
        // without opening a gap at either edge.
        val cover = maxOf(w / bitmap.width, h / bitmap.height) * scale.coerceAtLeast(1f)
        val dw = bitmap.width * cover
        val dh = bitmap.height * cover
        val maxShift = ((dw - w) / 2f).coerceAtLeast(0f)
        val shift = (shiftX * w).coerceIn(-maxShift, maxShift)
        val dst = RectF(
            (w - dw) / 2f + shift, (h - dh) / 2f,
            (w + dw) / 2f + shift, (h + dh) / 2f,
        )
        // Filtered and dithered at full colour depth: the held photo is
        // the original-resolution decode, and neither the preview nor the
        // export steps it down to a banded, posterised copy.
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
            isDither = true
        }
        canvas.drawBitmap(bitmap, null, dst, paint)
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
            scene.personInFront || scene.backdrop != null -> h * 0.40f
            else -> h * 0.47f
        }
        val random = Random(scene.design.seed)
        return scene.songs.mapIndexed { index, song ->
            // A fanned deck: the lead card in front, the rest peeking out
            // behind it at alternating tilts, ready to be dragged apart.
            val fanSign = if (index % 2 == 0) 1f else -1f
            val jitterX = (random.nextFloat() - 0.5f) * w * 0.05f * scene.design.scatter
            val jitterY = (random.nextFloat() - 0.5f) * h * 0.03f * scene.design.scatter
            val tilt = fanSign * index * 2.6f * scene.design.scatter +
                (random.nextFloat() - 0.5f) * 5f * scene.design.scatter -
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
            if (transform.frontOfPhoto != frontOfPhoto) continue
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
            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            val shadowRadius = frame.width * 0.075f
            fun castShadow(offsetX: Float, offsetY: Float, strength: Float) {
                // Widest and palest first, tightest and darkest last, each
                // layer the card shape itself: expansion is measured in
                // card widths on both axes, so the foot of the shadow
                // follows the card's bottom edge instead of dropping a
                // rectangle beneath it.
                val layers = listOf(
                    0.030f to 0x14, 0.021f to 0x20, 0.013f to 0x2E, 0.006f to 0x3D,
                )
                for ((grow, alpha) in layers) {
                    val expand = frame.width * grow
                    shadowPaint.color =
                        ((alpha * strength).roundToInt().coerceIn(0, 255) shl 24)
                    canvas.drawRoundRect(
                        RectF(
                            -frame.width / 2f - expand + offsetX,
                            -frame.height / 2f - expand + offsetY,
                            frame.width / 2f + expand + offsetX,
                            frame.height / 2f + expand + offsetY,
                        ),
                        shadowRadius + expand, shadowRadius + expand, shadowPaint,
                    )
                }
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
            drawCard(canvas, frame.width, frame.height, index)
            canvas.restore()
        }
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

    private fun drawCard(canvas: Canvas, cardW: Float, cardH: Float, index: Int) {
        val song = scene.songs[index]
        val radius = cardW * 0.075f
        val rect = RectF(0f, 0f, cardW, cardH)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val style = scene.cardTransforms[song.videoId]?.style ?: scene.design.cardStyle
        val tilt3d = scene.cardTransforms[song.videoId]?.tilt3d ?: 0f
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
        // In the restored state the original photo fills the frame and is
        // itself the thing the photo tab drags, so its frame is the whole
        // poster. The tab locking in the editor decides whether a finger
        // may take it; the renderer only says where it stands.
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

    private fun drawPerson(canvas: Canvas, person: Bitmap, w: Float, h: Float) {
        val frame = personFrame(w, h) ?: return
        val centerX = frame.centerX()
        // A soft pool of shadow where they meet the foot of the poster.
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
        canvas.drawBitmap(
            person, null, frame,
            Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply { isDither = true },
        )
    }

    private fun drawGlow(canvas: Canvas, w: Float, h: Float, timeSeconds: Float) {
        val pulse = 0.85f + 0.15f * sin(timeSeconds * 1.6f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w / 2f + scene.personShift * w, h * 0.72f, maxOf(w, h) * 0.55f * pulse,
                intArrayOf(ColorUtils.setAlphaComponent(palette[1], (120 * effectFactor()).roundToInt().coerceIn(0, 255)), ColorUtils.setAlphaComponent(palette[1], 0)),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(w / 2f + scene.personShift * w, h * 0.72f, maxOf(w, h) * 0.55f * pulse, paint)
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
                val paint = Paint().apply {
                    shader = RadialGradient(
                        w / 2f, h / 2f, maxOf(w, h) * 0.72f,
                        intArrayOf(
                            0x00000000,
                            ColorUtils.setAlphaComponent(
                                Color.BLACK, (115 * effectFactor()).roundToInt().coerceIn(0, 255),
                            ),
                        ),
                        floatArrayOf(0.55f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawRect(0f, 0f, w, h, paint)
            }
            PosterEffect.GRAIN -> {
                val tile = grainTile ?: makeGrainTile().also { grainTile = it }
                val paint = Paint().apply { alpha = (26 * effectFactor()).roundToInt().coerceIn(0, 90) }
                val shift = ((timeSeconds * 12).roundToInt() % 64)
                var y = -shift
                while (y < h) {
                    var x = -shift
                    while (x < w) {
                        canvas.drawBitmap(tile, x.toFloat(), y.toFloat(), paint)
                        x += tile.width
                    }
                    y += tile.height
                }
            }
            PosterEffect.SPARKLES -> drawSparkles(canvas, w, h, timeSeconds)
        }
    }

    /**
     * Four-point stars in white and pale gold, twinkling on the poster's
     * clock: a finish, not confetti, so sizes stay small and alpha low.
     */
    private fun drawSparkles(canvas: Canvas, w: Float, h: Float, timeSeconds: Float) {
        val random = Random(scene.design.seed + 99)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        repeat(46) { index ->
            val x = random.nextFloat() * w
            val y = random.nextFloat() * h
            val base = (0.006f + random.nextFloat() * 0.011f) * w
            val gold = random.nextFloat() < 0.4f
            val twinkle = 0.5f + 0.5f * sin(timeSeconds * 2.2f + index * 1.9f)
            val r = base * (0.55f + twinkle * 0.75f)
            paint.color = if (gold) 0xFFFFD98A.toInt() else Color.WHITE
            // A translucent halo instead of a shadow layer: forty-six
            // software blurs a frame cost more than the stars themselves.
            paint.alpha = ((20 + 70 * twinkle) * effectFactor()).roundToInt().coerceIn(0, 255)
            canvas.drawCircle(x, y, r * 1.15f, paint)
            paint.alpha = ((36 + 190 * twinkle) * effectFactor()).roundToInt().coerceIn(0, 255)
            val waist = r * 0.16f
            val star = Path().apply {
                moveTo(x, y - r)
                quadTo(x + waist, y - waist, x + r, y)
                quadTo(x + waist, y + waist, x, y + r)
                quadTo(x - waist, y + waist, x - r, y)
                quadTo(x - waist, y - waist, x, y - r)
                close()
            }
            canvas.drawPath(star, paint)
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
        canvas.save()
        canvas.rotate(-18f, w / 2f, h / 2f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                centerX - band, 0f, centerX + band, 0f,
                intArrayOf(
                    0x00FFFFFF,
                    ColorUtils.setAlphaComponent(Color.WHITE, (34 * factor).roundToInt().coerceIn(0, 255)),
                    ColorUtils.setAlphaComponent(0xFFFFD98A.toInt(), (58 * factor).roundToInt().coerceIn(0, 255)),
                    ColorUtils.setAlphaComponent(Color.WHITE, (34 * factor).roundToInt().coerceIn(0, 255)),
                    0x00FFFFFF,
                ),
                floatArrayOf(0f, 0.32f, 0.5f, 0.68f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(centerX - band, -h * 0.4f, centerX + band, h * 1.4f, paint)
        canvas.restore()
    }

    /** Soft out of focus lights drifting behind the finish, seeded per design. */
    private fun drawBokeh(canvas: Canvas, w: Float, h: Float, timeSeconds: Float) {
        val factor = effectFactor()
        if (factor <= 0f) return
        val random = Random(scene.design.seed + 417)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        repeat(26) { index ->
            val baseX = random.nextFloat() * w
            val baseY = random.nextFloat() * h
            val radius = (0.025f + random.nextFloat() * 0.075f) * w
            val colour = when (index % 4) {
                0 -> Color.WHITE
                1 -> 0xFFFFD98A.toInt()
                else -> palette[index % palette.size]
            }
            val drift = sin(timeSeconds * 0.35f + index * 1.7f) * w * 0.012f
            val alpha = ((16 + random.nextFloat() * 40) * factor).roundToInt().coerceIn(0, 255)
            paint.shader = RadialGradient(
                baseX + drift, baseY, radius,
                intArrayOf(
                    ColorUtils.setAlphaComponent(colour, alpha),
                    ColorUtils.setAlphaComponent(colour, alpha / 3),
                    ColorUtils.setAlphaComponent(colour, 0),
                ),
                floatArrayOf(0f, 0.72f, 1f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawCircle(baseX + drift, baseY, radius, paint)
        }
        paint.shader = null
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
     * The LilyBloom mark as a small dark pill at the foot, centred: large
     * enough to read after a social app recompresses the poster, and the
     * same on a bright background as on a dark one.
     */
    private fun drawWatermark(canvas: Canvas, w: Float, h: Float) {
        val textSize = minOf(w * 0.037f, h * 0.052f).coerceAtLeast(10f)
        val paint = textPaint(textSize, Color.WHITE, bold = true)
        val label = "LilyBloom Music"
        val textW = paint.measureText(label)
        val logoH = textSize * 1.28f
        val logoW = logoH * 1.5f
        val gap = textSize * 0.42f
        val padX = textSize * 0.78f
        val padY = textSize * 0.48f
        val pillW = padX * 2f + logoW + gap + textW
        val pillH = logoH + padY * 2f
        val left = (w - pillW) / 2f
        val bottom = h - h * 0.026f
        val pill = RectF(left, bottom - pillH, left + pillW, bottom)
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
        // Loaded once per renderer, not once per frame.
        if (!watermarkLogoLoaded) {
            watermarkLogoLoaded = true
            watermarkLogo = runCatching {
                ResourcesCompat.getDrawable(context.resources, R.drawable.ic_lily_white, null)
            }.getOrNull()
        }
        val logo = watermarkLogo
        val logoLeft = left + padX
        val logoTop = pill.centerY() - logoH / 2f
        logo?.let {
            it.alpha = 255
            it.setBounds(
                logoLeft.roundToInt(), logoTop.roundToInt(),
                (logoLeft + logoW).roundToInt(), (logoTop + logoH).roundToInt(),
            )
            it.draw(canvas)
        }
        canvas.drawText(
            label,
            logoLeft + logoW + gap,
            pill.centerY() + textSize * 0.36f,
            paint,
        )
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
): Map<String, Bitmap> = coroutineScope {
    songs.map { song ->
        async {
            val url = song.thumbnailUrl ?: return@async null
            loadBitmap(context, url)?.let { song.videoId to it }
        }
    }.awaitAll().filterNotNull().toMap()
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

/** Trims fully transparent borders, so the person fills their own frame. */
internal fun trimTransparent(source: Bitmap): Bitmap {
    val width = source.width
    val height = source.height
    val pixels = IntArray(width * height)
    source.getPixels(pixels, 0, width, 0, 0, width, height)
    var left = width
    var right = -1
    var top = height
    var bottom = -1
    for (y in 0 until height) {
        for (x in 0 until width) {
            if (Color.alpha(pixels[y * width + x]) > 12) {
                if (x < left) left = x
                if (x > right) right = x
                if (y < top) top = y
                if (y > bottom) bottom = y
            }
        }
    }
    if (right < left || bottom < top) return source
    val pad = 4
    left = (left - pad).coerceAtLeast(0)
    top = (top - pad).coerceAtLeast(0)
    right = (right + pad).coerceAtMost(width - 1)
    bottom = (bottom + pad).coerceAtMost(height - 1)
    return Bitmap.createBitmap(source, left, top, right - left + 1, bottom - top + 1)
}
